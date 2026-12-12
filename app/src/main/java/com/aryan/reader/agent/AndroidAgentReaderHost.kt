package com.aryan.reader.agent

import com.aryan.reader.MainViewModel
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.agent.AgentBookMatch
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.agent.AgentReaderCloseRequest
import com.aryan.reader.shared.agent.AgentReaderContext
import com.aryan.reader.shared.agent.AgentReaderHost
import com.aryan.reader.shared.agent.AgentReaderNavigateRequest
import com.aryan.reader.shared.agent.AgentReaderOpenRequest
import com.aryan.reader.shared.agent.AgentReaderPresentRequest
import com.aryan.reader.shared.agent.AgentReaderRecord
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The phone's reader as an agent sees it.
 *
 * Reads need nothing from here: the table of contents, page text, search, progress, and the
 * annotations all answer from the book file. What this reports is which reader is on screen,
 * so `reader.state` is truthful about the phone instead of claiming none is open.
 *
 * Opening and moving a phone reader is not wired yet. The reader is a Compose surface owned
 * by the screen and accepts a locator only when a screen opens it, so an effect issued here
 * would be a guess. Until that host exists the effects say exactly that rather than failing
 * as if the phone had no reader at all.
 */
internal class AndroidAgentReaderHost(
    private val screen: () -> MainViewModel?,
) : AgentReaderHost {

    override suspend fun requireSurface(op: String) {
        throw unaddressable(op)
    }

    override suspend fun context(): AgentReaderContext {
        val model = screen() ?: return AgentReaderContext.None
        val state = withTimeoutOrNull(ReadTimeoutMillis) { model.uiState.first() }
            ?: return AgentReaderContext.None
        val session = state.readerSession
        val bookId = session.bookId?.takeIf { session.hasActiveReader && session.fileType != null }
            ?: return AgentReaderContext.None
        val book = state.rawLibraryFiles.firstOrNull { it.bookId == bookId }
        return AgentReaderContext(
            records = listOf(
                AgentReaderRecord(
                    // One reader is on screen at a time on a phone.
                    id = MobileReaderId,
                    bookId = bookId,
                    format = (session.fileType ?: book?.type)?.name ?: "UNKNOWN",
                    title = book?.customName ?: book?.displayName ?: bookId,
                    status = if (session.isLoading) "opening" else "open",
                    focused = true,
                ),
            ),
        )
    }

    override suspend fun open(bookId: String, request: AgentReaderOpenRequest): AgentReaderRecord =
        throw unaddressable("reader.open")

    override suspend fun present(request: AgentReaderPresentRequest): AgentReaderRecord =
        throw unaddressable("reader.present")

    override suspend fun navigate(request: AgentReaderNavigateRequest): AgentReaderRecord =
        throw unaddressable("reader.goto")

    override suspend fun close(request: AgentReaderCloseRequest): List<AgentReaderRecord> =
        throw unaddressable("reader.close")

    override suspend fun searchBookText(book: BookItem, query: String, limit: Int): List<AgentBookMatch> =
        throw AgentFailure.unsupported(
            "Searching ${book.type.name} books on the phone is not wired to the viewer yet.",
            field = "book",
        )

    private fun unaddressable(op: String): AgentFailure = AgentFailure.unsupported(
        "\"$op\" cannot drive the phone's reader yet: it is opened from the screen, not by a " +
            "request. The library, settings, annotations, and every read work here; on desktop " +
            "the reader takes these ops.",
    )

    private companion object {
        const val MobileReaderId = "mobile-reader"
        const val ReadTimeoutMillis = 2_000L
    }
}
