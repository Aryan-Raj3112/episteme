package com.aryan.reader.desktop.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.agent.AgentErrorCode
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.agent.AgentReaderCloseRequest
import com.aryan.reader.shared.agent.AgentReaderContext
import com.aryan.reader.shared.agent.AgentReaderNavigateRequest
import com.aryan.reader.shared.agent.AgentReaderOpenRequest
import com.aryan.reader.shared.agent.AgentReaderPresentRequest
import com.aryan.reader.shared.agent.AgentReaderPosition
import com.aryan.reader.shared.agent.AgentReaderRecord
import com.aryan.reader.shared.agent.AgentReaderSurface
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The host is where an agent's request meets the app's own state. These checks pin the
 * answers that matter to an agent more than the plumbing: which error it gets, and whether
 * the record it is handed is where the reader actually is.
 */
class DesktopAgentReaderHostTest {

    @Test
    fun `open reports the record once the book is laid out`() = runBlocking {
        val state = State(records = listOf(record(status = DesktopReaderRecordOpening)))
        state.coRead = {
            if (state.records.single().status == DesktopReaderRecordOpening) {
                state.records = listOf(record(status = "text"))
            }
        }

        val opened = DesktopAgentReaderHost(FakeSurface(state)).open(
            bookId = "book-1",
            request = AgentReaderOpenRequest(),
        )

        assertEquals("text", opened.status)
        assertTrue(state.opened)
    }

    @Test
    fun `a book that asks for a password says the app must ask`() = runBlocking {
        val state = State(records = listOf(record(status = "password")))

        val failure = assertFailsWith<AgentFailure> {
            DesktopAgentReaderHost(FakeSurface(state)).open(bookId = "book-1", request = AgentReaderOpenRequest())
        }

        assertEquals(AgentErrorCode.UiRequired, failure.code)
    }

    @Test
    fun `focus-only open refuses a book that is not open`() = runBlocking {
        val state = State(records = emptyList())

        val failure = assertFailsWith<AgentFailure> {
            DesktopAgentReaderHost(FakeSurface(state)).open(
                bookId = "book-1",
                request = AgentReaderOpenRequest(focusOnly = true),
            )
        }

        assertEquals(AgentErrorCode.Conflict, failure.code)
        assertFalse(state.opened)
    }

    @Test
    fun `navigate answers with where the reader landed`() = runBlocking {
        val state = State(records = listOf(record(pageIndex = 0)))
        state.onNavigate = { _, request ->
            state.records = listOf(record(pageIndex = request.pages ?: 0))
            state.records.first()
        }

        val moved = DesktopAgentReaderHost(FakeSurface(state)).navigate(
            AgentReaderNavigateRequest(readerId = "book-1", pages = 3),
        )

        assertEquals(3, moved.position?.pageIndex)
    }

    @Test
    fun `a reader that does not move within the wait says it is busy`() = runBlocking {
        val state = State(records = listOf(record(pageIndex = 0)))

        val failure = assertFailsWith<AgentFailure> {
            DesktopAgentReaderHost(FakeSurface(state)).navigate(
                AgentReaderNavigateRequest(readerId = "book-1", pages = 1),
            )
        }

        assertEquals(AgentErrorCode.Busy, failure.code)
    }

    @Test
    fun `closing everything reports what was closed`() = runBlocking {
        val state = State(records = listOf(record(), record()))

        val closed = DesktopAgentReaderHost(FakeSurface(state)).close(AgentReaderCloseRequest(all = true))

        assertEquals(2, closed.size)
        assertEquals(listOf("book-1", "book-1"), state.closed)
        assertEquals(emptyList(), state.records)
    }

    @Test
    fun `presenting an unknown reader is a not-found`() = runBlocking {
        val failure = assertFailsWith<AgentFailure> {
            DesktopAgentReaderHost(FakeSurface(State(records = emptyList()))).present(
                AgentReaderPresentRequest(readerId = "nope", surface = AgentReaderSurface.WINDOW),
            )
        }

        assertEquals(AgentErrorCode.NotFound, failure.code)
    }

    /** A surface whose state the test moves by hand, the way the app would. */
    private class FakeSurface(
        private val state: State,
    ) : DesktopAgentSurface(
        contextProvider = { AgentReaderContext(records = state.onRead()) },
        openAction = { _, _, _ -> state.opened = true },
        focusAction = { readerId -> state.onFocus(readerId) },
        navigateAction = { readerId, request -> state.onNavigate(readerId, request) },
        closeAction = { readerIds -> state.onClose(readerIds) },
        openBookProvider = { null },
    )

    private class State(
        var records: List<AgentReaderRecord>,
        /** Runs before every read, the way the app finishes opening between two reads. */
        var coRead: () -> Unit = {},
        var onNavigate: (String, AgentReaderNavigateRequest) -> AgentReaderRecord? = { _, _ -> null },
    ) {
        var opened: Boolean = false
        var closed: List<String> = emptyList()

        fun onRead(): List<AgentReaderRecord> {
            coRead()
            return records
        }

        fun onFocus(readerId: String) {
            records = records.map { record -> record.copy(focused = record.id == readerId) }
        }

        fun onClose(readerIds: List<String>) {
            closed = closed + readerIds
            records = records.filterNot { it.id in readerIds }
        }
    }

    private fun record(pageIndex: Int = 0, status: String = "text"): AgentReaderRecord = AgentReaderRecord(
        id = "book-1",
        bookId = "book-1",
        format = FileType.EPUB.name,
        title = "A Book",
        status = status,
        position = if (status == "text") {
            AgentReaderPosition(
                pageIndex = pageIndex,
                pageNumber = pageIndex + 1,
                pageCount = 10,
            )
        } else {
            null
        },
    )

    private fun book(): BookItem = BookItem(
        id = "book-1",
        path = "/tmp/book.epub",
        type = FileType.EPUB,
        displayName = "book.epub",
        timestamp = 1L,
    )
}
