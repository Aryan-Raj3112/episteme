package com.aryan.reader.agent

import com.aryan.reader.MainViewModel
import com.aryan.reader.shared.AppReaderSessionPhase
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.agent.AgentErrorCode
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.agent.AgentReaderCloseRequest
import com.aryan.reader.shared.agent.AgentReaderContext
import com.aryan.reader.shared.agent.AgentReaderHost
import com.aryan.reader.shared.agent.AgentReaderNavigateRequest
import com.aryan.reader.shared.agent.AgentReaderNavigationTarget
import com.aryan.reader.shared.agent.AgentReaderOpenRequest
import com.aryan.reader.shared.agent.AgentReaderPresentRequest
import com.aryan.reader.shared.agent.AgentReaderRecord
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The phone's reader as an agent sees it.
 *
 * There is one reader on a phone, so there is one record. Opening a book goes through
 * [MainViewModel.onRecentFileClicked], the same call a tap on a library row makes, and closing
 * goes through [MainViewModel.clearSelectedFile], the same path the back gesture takes.
 *
 * What it cannot do yet: turn a page of an already-open reader. That reader keeps its position
 * in Compose state with no address to write to, so `reader.next` and `reader.previous` (and a
 * `reader.goto` on an open book) refuse with [AgentErrorCode.Unsupported] and say why. Reads —
 * the table of contents, text, search, progress — need no reader at all.
 */
internal class AndroidAgentReaderHost(
    private val screen: () -> MainViewModel?,
    private val progressStore: suspend (bookId: String, chapterIndex: Int, cfi: String?) -> Unit = { _, _, _ -> },
) : AgentReaderHost {

    override suspend fun requireSurface(op: String) {
        when (op) {
            // These are answered by the screen; the others need a live one.
            "reader.open", "reader.present", "reader.close", "reader.goto", "reader.next",
            "reader.previous", "reader.dismiss", "reader.state" -> screenOrFail(op)
            else -> Unit
        }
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

    override suspend fun open(bookId: String, request: AgentReaderOpenRequest): AgentReaderRecord {
        val model = screenOrFail("reader.open")
        val state = model.uiState.first()
        val book = state.rawLibraryFiles.firstOrNull { it.bookId == bookId }
            ?: throw AgentFailure.notFound("book", bookId)
        if (state.selectedBookId == bookId) return context().records.first()

        // The same call a tap on a library row makes: it opens where the book was left.
        model.onRecentFileClicked(book)
        return awaitActiveReader(model, bookId)
    }

    override suspend fun present(request: AgentReaderPresentRequest): AgentReaderRecord =
        throw unsupported("reader.present")

    override suspend fun navigate(request: AgentReaderNavigateRequest): AgentReaderRecord {
        val model = screenOrFail("reader.goto")
        val state = model.uiState.first()
        val bookId = state.selectedBookId
            ?: throw AgentFailure.conflict("No book is open.", field = "readerId")
        val position = positionFor(bookId, request.target)
            ?: throw unsupported(
                "Moving the reader that is already open needs a page address the phone's reader " +
                    "does not publish yet. Close it and open with a target instead.",
            )
        progressStore(position.bookId, position.chapterIndex, position.cfi)
        return context().records.first()
    }

    override suspend fun close(request: AgentReaderCloseRequest): List<AgentReaderRecord> {
        val model = screenOrFail("reader.close")
        model.clearSelectedFile()
        return emptyList()
    }

    /**
     * Where a target lands, as the progress row stores it.
     *
     * Only a chapter or a CFI names a position the phone's reader can resume from; a page
     * number means nothing until the book has been laid out against this screen.
     */
    private fun positionFor(bookId: String, target: AgentReaderNavigationTarget?): SavedPosition? {
        if (target == null) return null
        val chapterIndex = target.chapterIndex ?: return null
        return SavedPosition(
            bookId = bookId,
            chapterIndex = chapterIndex,
            cfi = target.cfi?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    private suspend fun awaitActiveReader(model: MainViewModel, bookId: String): AgentReaderRecord =
        withTimeoutOrNull(OpenTimeoutMillis) {
        while (true) {
            val state = model.uiState.first()
            val session = state.readerSession
            if (session.bookId == bookId && session.phase == AppReaderSessionPhase.READY) {
                val book = state.rawLibraryFiles.firstOrNull { it.bookId == bookId }
                return@withTimeoutOrNull AgentReaderRecord(
                    id = MobileReaderId,
                    bookId = bookId,
                    format = session.fileType?.name ?: book?.type?.name ?: "UNKNOWN",
                    title = book?.customName ?: book?.displayName ?: bookId,
                    status = "open",
                    focused = true,
                )
            }
            val error = session.errorMessage
            if (error != null && session.bookId == bookId) throw AgentFailure.internal(error)
            delay(OpenPollMillis)
        }
        null
    } ?: throw AgentFailure.busy(
        "The book did not finish opening in ${OpenTimeoutMillis / 1000}s.",
        field = "bookId",
    )

    private fun screenOrFail(op: String): MainViewModel = screen()
        ?: throw AgentFailure.uiRequired(
            "\"$op\" needs the app on screen; open the app and try again.",
        )

    private fun unsupported(detail: String): AgentFailure = AgentFailure.unsupported(detail)

    private data class SavedPosition(val bookId: String, val chapterIndex: Int, val cfi: String?)

    private companion object {
        const val MobileReaderId = "mobile-reader"
        const val ReadTimeoutMillis = 2_000L
        const val OpenTimeoutMillis = 20_000L
        const val OpenPollMillis = 100L
    }
}
