package com.aryan.reader.desktop.agent

import com.aryan.reader.desktop.DesktopReaderOpening
import com.aryan.reader.desktop.DesktopReaderWindowContent
import com.aryan.reader.desktop.DesktopReaderWindowState
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.agent.AgentReaderNavigateRequest
import com.aryan.reader.shared.agent.AgentReaderNavigationTarget
import com.aryan.reader.shared.agent.anchoredToChapter
import com.aryan.reader.shared.reader.ReaderEngine
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.SharedEpubChapter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopAgentSurfaceTest {

    @Test
    fun `records name the open book and where the reader is`() {
        val window = textWindowState()

        val context = desktopAgentReaderContext(listOf(window), focusedWindowId = window.id)

        val record = context.records.single()
        assertEquals(window.id, record.id)
        assertEquals("book-1", record.bookId)
        assertEquals("text", record.status)
        assertTrue(record.focused)
        assertEquals(0, record.position?.pageIndex)
        assertEquals(1, record.position?.pageNumber)
        assertTrue((record.position?.pageCount ?: 0) > 0)
    }

    @Test
    fun `an opening window reports that it is opening, not a position`() {
        val opening = DesktopReaderWindowState(
            id = "book-1",
            opening = DesktopReaderOpening(
                requestId = 1,
                bookId = "book-1",
                title = "A Book",
                formatLabel = "EPUB",
                returnTab = com.aryan.reader.shared.ui.SharedAppTab.LIBRARY,
            ),
        )

        val record = desktopAgentReaderContext(listOf(opening), focusedWindowId = null).records.single()

        assertEquals(DesktopReaderRecordOpening, record.status)
        assertNull(record.position)
    }

    @Test
    fun `a positioned window is the one marked focused`() {
        val first = textWindowState(bookId = "book-1")
        val second = textWindowState(bookId = "book-2")

        val records = desktopAgentReaderContext(listOf(first, second), focusedWindowId = "book-2").records

        assertEquals(listOf(false, true), records.map { it.focused })
    }

    @Test
    fun `going to a page moves the reader there`() {
        val content = textWindow()
        val session = content.applyAgentNavigation(
            AgentReaderNavigateRequest(target = AgentReaderNavigationTarget(pageNumber = 2)),
            engine,
        )

        assertEquals(1, session.reader.currentPageIndex)
        // The engine records where it went, so a later `reader.state` is not guesswork.
        assertEquals(1, session.navigationLocator?.pageIndex)
    }

    @Test
    fun `a chapter target lands inside that chapter`() {
        val content = textWindow()
        val session = content.applyAgentNavigation(
            AgentReaderNavigateRequest(target = AgentReaderNavigationTarget(chapterIndex = 1)),
            engine,
        )

        assertEquals(1, session.reader.currentPage?.chapterIndex)
        assertEquals("Beta", session.reader.currentPage?.chapterTitle)
    }

    @Test
    fun `a fraction target stays inside the book`() {
        val content = textWindow()

        val start = content.applyAgentNavigation(
            AgentReaderNavigateRequest(target = AgentReaderNavigationTarget(fraction = 0f)),
            engine,
        )
        val end = content.applyAgentNavigation(
            AgentReaderNavigateRequest(target = AgentReaderNavigationTarget(fraction = 1f)),
            engine,
        )

        assertEquals(0, start.reader.currentPageIndex)
        assertEquals(end.reader.pages.lastIndex, end.reader.currentPageIndex)
    }

    @Test
    fun `a href target finds the chapter by its file`() {
        val content = textWindow()

        val session = content.applyAgentNavigation(
            AgentReaderNavigateRequest(target = AgentReaderNavigationTarget(href = "ch1.xhtml")),
            engine,
        )

        assertEquals(1, session.reader.currentPage?.chapterIndex)
    }

    @Test
    fun `an unknown chapter is ignored rather than throwing`() {
        val content = textWindow()

        val session = content.applyAgentNavigation(
            AgentReaderNavigateRequest(target = AgentReaderNavigationTarget(chapterIndex = 99)),
            engine,
        )

        assertEquals(content.session.reader.currentPageIndex, session.reader.currentPageIndex)
    }

    @Test
    fun `turning pages stops at the ends instead of wrapping`() {
        val content = textWindow()

        assertEquals(
            content.session.reader.pages.lastIndex,
            content.pageAfterTurns(999),
        )
        assertEquals(0, content.pageAfterTurns(-999))
    }

    @Test
    fun `dismissing search only clears an active search`() {
        val idle = textWindow()
        val searching = idle.copy(session = engine.openSearch(idle.session))
        assertTrue(searching.session.isSearchActive)

        val cleared = searching.applyAgentNavigation(AgentReaderNavigateRequest(dismissSearch = true), engine)
        val untouched = idle.applyAgentNavigation(AgentReaderNavigateRequest(dismissSearch = true), engine)

        assertFalse(cleared.isSearchActive)
        assertEquals(idle.session, untouched)
    }

    @Test
    fun `a navigation request with nothing in it changes nothing`() {
        val content = textWindow()

        val session = content.applyAgentNavigation(AgentReaderNavigateRequest(), engine)

        assertEquals(content.session, session)
    }

    @Test
    fun `a locator with only a chapter gains that chapter's first page`() {
        val session = textWindow().session
        val pages = session.reader.pages
        val anchored = com.aryan.reader.shared.ReaderLocator(chapterIndex = 1).anchoredToChapter(pages)

        val page = assertNotNull(anchored.pageIndex)
        assertEquals(1, pages[page].chapterIndex)
    }

    private val engine = ReaderEngine()

    private fun textWindowState(bookId: String = "book-1"): DesktopReaderWindowState =
        DesktopReaderWindowState(
            id = bookId,
            opening = DesktopReaderOpening(
                requestId = 1,
                bookId = bookId,
                title = "A Book",
                formatLabel = "EPUB",
                returnTab = com.aryan.reader.shared.ui.SharedAppTab.LIBRARY,
            ),
            content = textWindow(bookId),
        )

    private fun textWindow(bookId: String = "book-1"): DesktopReaderWindowContent.Text {
        val book = book()
        val session = engine.createSession(book = book, settings = ReaderSettings())
        return DesktopReaderWindowContent.Text(
            book = BookItem(
                id = bookId,
                path = "/tmp/book.epub",
                type = FileType.EPUB,
                displayName = "book.epub",
                timestamp = 1L,
                title = book.title,
            ),
            session = session,
        )
    }

    private fun book(): SharedEpubBook = SharedEpubBook(
        id = "book-1",
        fileName = "book.epub",
        title = "A Book",
        author = "An Author",
        chapters = listOf(
            SharedEpubChapter(
                id = "ch0",
                title = "Alpha",
                plainText = "Alpha beta gamma delta epsilon.",
                htmlContent = "<p>Alpha beta gamma delta epsilon.</p>",
                baseHref = "ch0.xhtml",
            ),
            SharedEpubChapter(
                id = "ch1",
                title = "Beta",
                plainText = "Beta chapter has its own words to lay out.",
                htmlContent = "<p>Beta chapter has its own words to lay out.</p>",
                baseHref = "ch1.xhtml",
            ),
        ),
    )
}
