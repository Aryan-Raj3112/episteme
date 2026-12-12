package com.aryan.reader.desktop.agent

import com.aryan.reader.desktop.DesktopPdfium
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.agent.AgentBookMatch
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.agent.AgentReaderCloseRequest
import com.aryan.reader.shared.agent.AgentReaderContext
import com.aryan.reader.shared.agent.AgentReaderHost
import com.aryan.reader.shared.agent.AgentReaderNavigateRequest
import com.aryan.reader.shared.agent.AgentReaderOpenRequest
import com.aryan.reader.shared.agent.AgentReaderPresentRequest
import com.aryan.reader.shared.agent.AgentReaderRecord
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.swing.SwingUtilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The live reading surface, as the agent host sees it.
 *
 * The composition owns the reader windows and that state belongs to the AWT thread, so every
 * touch goes through [DesktopAgentSurface], which hops there and returns a plain copy. An
 * effect that starts work (opening a book) returns as soon as the app has begun it; the
 * agent's answer then waits for the window to settle, off the AWT thread, so the UI is never
 * blocked by an agent and the agent never sees a half-open reader.
 */
internal class DesktopAgentReaderHost(
    private val surface: DesktopAgentSurface,
) : AgentReaderHost {

    override suspend fun requireSurface(op: String) = Unit

    override suspend fun context(): AgentReaderContext = surface.context()

    override suspend fun open(bookId: String, request: AgentReaderOpenRequest): AgentReaderRecord {
        val existing = surface.context().records.firstOrNull { it.bookId == bookId }
        if (request.focusOnly) {
            if (existing == null) {
                throw AgentFailure.conflict(
                    "This request only shows what is already open, and \"$bookId\" is not.",
                    field = "book",
                )
            }
            surface.focus(existing.id)
            return existing
        }
        surface.open(bookId = bookId, password = request.password, force = request.force)
        return awaitRecord(bookId = bookId, readerId = existing?.id)
    }

    override suspend fun present(request: AgentReaderPresentRequest): AgentReaderRecord {
        val target = surface.context().records.firstOrNull { record ->
            (request.readerId != null && record.id == request.readerId) ||
                (request.readerId == null && request.bookId != null && record.bookId == request.bookId)
        } ?: throw AgentFailure.notFound(
            if (request.readerId != null) "reader" else "open reader for this book",
            (request.readerId ?: request.bookId).orEmpty(),
        )
        surface.focus(target.id)
        return surface.context().records.firstOrNull { it.id == target.id } ?: target
    }

    override suspend fun navigate(request: AgentReaderNavigateRequest): AgentReaderRecord {
        val target = surface.context().records.firstOrNull { record ->
            (request.readerId != null && record.id == request.readerId) ||
                (request.readerId == null && request.bookId != null && record.bookId == request.bookId)
        } ?: throw AgentFailure.notFound(
            if (request.readerId != null) "reader" else "open reader for this book",
            (request.readerId ?: request.bookId).orEmpty(),
        )
        if (target.status == RecordStatusPassword) {
            throw AgentFailure.uiRequired("This reader is waiting for its password.", field = "readerId")
        }
        val moved = surface.navigate(target.id, request)
            ?: throw AgentFailure.busy(
                "The reader has not finished laying the book out yet (${target.status}).",
                field = "readerId",
            )
        val settled = awaitUntil(NavigationTimeoutMillis) {
            val current = surface.context().records.firstOrNull { it.id == target.id }
            current == null || current.position != target.position
        }
        val current = surface.context().records.firstOrNull { it.id == target.id } ?: moved
        if (!settled && current.position == target.position) {
            throw AgentFailure.busy(
                "The reader did not finish moving within ${NavigationTimeoutMillis / 1000}s.",
                field = "readerId",
            )
        }
        return current
    }

    override suspend fun close(request: AgentReaderCloseRequest): List<AgentReaderRecord> {
        val open = surface.context().records
        val closing = when {
            request.all -> open
            request.readerId != null -> open.filter { it.id == request.readerId }
            request.bookId != null -> open.filter { it.bookId == request.bookId }
            else -> throw AgentFailure.invalidArgument("readerId", "a reader id, a bookId, or all: true")
        }
        val readerId = request.readerId
        if (closing.isEmpty() && readerId != null) {
            throw AgentFailure.notFound("reader", readerId)
        }
        surface.close(closing.map { it.id })
        return closing
    }

    /** A PDF or comic: the viewer's own text index answers, so search still works there. */
    override suspend fun searchBookText(book: BookItem, query: String, limit: Int): List<AgentBookMatch> {
        val open = surface.pagesForPdf(book.id)
        val results = open?.let { document -> DesktopPdfium.search(document, query) }
            ?: surface.searchClosedPdf(book, query)
        return results.take(limit).map { result ->
            AgentBookMatch(
                pageIndex = result.pageIndex,
                pageNumber = result.pageIndex + 1,
                preview = result.preview,
                matchOffsetInPreview = result.matchIndexInPreview,
                matchLength = result.matchLength,
            )
        }
    }

    /** Waits for a window's book to be laid out, or to ask for a password. */
    private suspend fun awaitRecord(bookId: String, readerId: String?): AgentReaderRecord {
        val settled = awaitUntil(OpenTimeoutMillis) {
            val record = surface.context().records.firstOrNull { record ->
                (readerId != null && record.id == readerId) ||
                    (readerId == null && record.bookId == bookId)
            }
            record == null || record.status != RecordStatusOpening
        }
        val record = surface.context().records.firstOrNull { record ->
            (readerId != null && record.id == readerId) ||
                (readerId == null && record.bookId == bookId)
        } ?: throw AgentFailure.internal("The reader closed before \"$bookId\" was ready.", field = "book")
        when {
            record.status == RecordStatusPassword -> throw AgentFailure.uiRequired(
                "\"${record.title}\" needs a password; pass it as \"password\", or open it in the app.",
                field = "password",
            )
            !settled -> throw AgentFailure.busy(
                "\"${record.title}\" is still opening after ${OpenTimeoutMillis / 1000}s.",
                field = "book",
            )
            else -> return record
        }
    }

    private suspend fun awaitUntil(timeoutMillis: Long, condition: suspend () -> Boolean): Boolean =
        withTimeoutOrNull(timeoutMillis) {
            while (!condition()) delay(PollIntervalMillis)
            true
        } ?: false

    private companion object {
        const val OpenTimeoutMillis = 60_000L
    /**
         * The app moves the reader on the AWT thread, so a turn is already applied when
         * `navigate` returns; this only covers the layout that follows a cross-chapter jump.
         */
        const val NavigationTimeoutMillis = 3_000L
        const val PollIntervalMillis = 90L
        const val RecordStatusOpening = "opening"
        const val RecordStatusPassword = "password"
    }
}

