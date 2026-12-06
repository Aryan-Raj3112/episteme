package com.aryan.reader.shared.ui

import com.aryan.reader.paginatedreader.CssStyle
import com.aryan.reader.paginatedreader.SemanticParagraph
import com.aryan.reader.paginatedreader.SemanticSpan
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.SharedEpubChapter
import com.aryan.reader.shared.reader.SharedEpubTocEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SharedEpubLinkResolutionTest {

    @Test
    fun `link with fragment resolves to the exact page holding the anchor`() {
        val book = anchorBook()
        val pages = listOf(
            page(0, chapterIndex = 0, startOffset = 0, endOffset = 50, text = "Chapter one opening."),
            page(1, chapterIndex = 0, startOffset = 51, endOffset = 100, text = "Second page of the chapter."),
            page(2, chapterIndex = 0, startOffset = 101, endOffset = 150, text = "Final page holding the anchor.")
        )

        val (locator, fragment) = assertNotNull(book.locatorForLink("one.xhtml#anchor-three", "one.xhtml", pages))

        assertEquals(0, locator.chapterIndex)
        assertEquals(2, locator.pageIndex)
        assertEquals("anchor-three", fragment)
        assertEquals(101, locator.startOffset)
        assertEquals(101, locator.endOffset)
    }

    @Test
    fun `link without fragment resolves to the chapter first page`() {
        val book = anchorBook()
        val pages = listOf(
            page(0, chapterIndex = 0, startOffset = 0, endOffset = 50, text = "Chapter one opening."),
            page(1, chapterIndex = 0, startOffset = 51, endOffset = 100, text = "Second page.")
        )

        val (locator, fragment) = assertNotNull(book.locatorForLink("one.xhtml", "one.xhtml", pages))

        assertEquals(0, locator.pageIndex)
        assertEquals(0, locator.startOffset)
        assertNull(fragment)
    }

    @Test
    fun `toc entry with fragment resolves to the exact page`() {
        val book = anchorBook()
        val pages = listOf(
            page(0, chapterIndex = 0, startOffset = 0, endOffset = 50, text = "Chapter one opening."),
            page(1, chapterIndex = 0, startOffset = 51, endOffset = 100, text = "Second page.")
        )
        val entry = SharedEpubTocEntry(
            label = "Anchor Two",
            href = "one.xhtml#anchor-two",
            fragmentId = "anchor-two",
            depth = 1
        )

        val locator = assertNotNull(book.locatorForTocEntry(entry, pages))

        assertEquals(0, locator.chapterIndex)
        assertEquals(1, locator.pageIndex)
        assertEquals(51, locator.startOffset)
    }

    @Test
    fun `relative link resolves against the owner chapter directory`() {
        val book = anchorBook()
        val pages = listOf(
            page(0, chapterIndex = 0, startOffset = 0, endOffset = 50, text = "Chapter one opening."),
            page(1, chapterIndex = 1, startOffset = 51, endOffset = 100, text = "Chapter two.")
        )

        val (locator, _) = assertNotNull(book.locatorForLink("chapters/two.xhtml#anchor-three", "one.xhtml", pages))

        assertEquals(1, locator.chapterIndex)
        assertEquals(1, locator.pageIndex)
    }

    @Test
    fun `unknown fragment falls back to the chapter first page`() {
        val book = anchorBook()
        val pages = listOf(
            page(0, chapterIndex = 0, startOffset = 0, endOffset = 50, text = "Chapter one opening."),
            page(1, chapterIndex = 0, startOffset = 51, endOffset = 100, text = "Second page.")
        )

        val (locator, _) = assertNotNull(book.locatorForLink("one.xhtml#missing-anchor", "one.xhtml", pages))

        assertEquals(0, locator.pageIndex)
        assertEquals(0, locator.startOffset)
    }

    @Test
    fun `link to unknown chapter returns null`() {
        val book = anchorBook()
        val pages = listOf(
            page(0, chapterIndex = 0, startOffset = 0, endOffset = 50, text = "Chapter one opening.")
        )

        assertNull(book.locatorForLink("missing.xhtml", "one.xhtml", pages))
    }

    @Test
    fun `toc tap falls back to the parent row when the tapped row names a missing document`() {
        val book = anchorBook()
        val pages = listOf(
            page(0, chapterIndex = 0, startOffset = 0, endOffset = 50, text = "Chapter one opening."),
            page(1, chapterIndex = 0, startOffset = 51, endOffset = 100, text = "Second page."),
            page(2, chapterIndex = 1, startOffset = 0, endOffset = 20, text = "Chapter two text.")
        )
        val entries = listOf(
            SharedEpubTocEntry(label = "Part One", href = "one.xhtml", fragmentId = null, depth = 0),
            SharedEpubTocEntry(label = "Missing scene", href = "missing.xhtml#scene", fragmentId = "scene", depth = 1)
        )

        val jump = assertNotNull(book.resolveTocJump(entries, 1, pages))

        assertEquals(0, jump.rowIndex)
        assertEquals(0, jump.locator.chapterIndex)
        assertEquals(0, jump.locator.pageIndex)
    }

    @Test
    fun `toc tap with no resolvable row or neighbour reports nothing to jump to`() {
        val book = anchorBook()
        val pages = listOf(page(0, chapterIndex = 0, startOffset = 0, endOffset = 50, text = "Chapter one opening."))
        val entries = listOf(
            SharedEpubTocEntry(label = "Ghost", href = "ghost.xhtml", fragmentId = null, depth = 0)
        )

        assertNull(book.resolveTocJump(entries, 0, pages))
    }

    @Test
    fun `bare fragment resolves across chapters when the owner chapter does not define it`() {
        val book = tocPageBook()
        val pages = listOf(
            page(0, chapterIndex = 0, startOffset = 0, endOffset = 20, text = "Contents"),
            page(1, chapterIndex = 1, startOffset = 0, endOffset = 40, text = "Chapter One text"),
            page(2, chapterIndex = 2, startOffset = 0, endOffset = 40, text = "Chapter Two text")
        )

        // A Word TOC page links `#_Toc1002` while the heading it names was split into
        // another chapter and neither chapter has a baseHref to match a path against.
        val (locator, fragment) = assertNotNull(
            book.locatorForLink("#_Toc1002", ownerHref = null, pages = pages, ownerChapterIndex = 0)
        )

        assertEquals(2, locator.chapterIndex)
        assertEquals(2, locator.pageIndex)
        assertEquals("_Toc1002", fragment)
    }

    @Test
    fun `link follows the anchor when its path names a chapter without it`() {
        val book = tocPageBook()
        val pages = listOf(
            page(0, chapterIndex = 0, startOffset = 0, endOffset = 20, text = "Contents"),
            page(1, chapterIndex = 1, startOffset = 0, endOffset = 40, text = "Chapter One text"),
            page(2, chapterIndex = 2, startOffset = 0, endOffset = 40, text = "Chapter Two text")
        )

        val (locator, _) = assertNotNull(
            book.locatorForLink("page_1.html#_Toc1001", "page_1.html", pages, ownerChapterIndex = 0)
        )

        assertEquals(1, locator.chapterIndex)
        assertEquals(1, locator.pageIndex)
    }

    /** An office import: the TOC is its own page, the headings became separate pages, no baseHref. */
    private fun tocPageBook(): SharedEpubBook = SharedEpubBook(
        id = "toc-page-book",
        fileName = "toc.docx",
        title = "TOC Page Book",
        author = null,
        chapters = listOf(
            SharedEpubChapter(
                id = "page-one",
                title = "Page 1",
                plainText = "Contents Chapter One Chapter Two",
                htmlContent = """
                    <html><body>
                    <p><a href="#_Toc1001">Chapter One</a></p>
                    <p><a href="#_Toc1002">Chapter Two</a></p>
                    </body></html>
                """.trimIndent(),
                baseHref = "page_1.html"
            ),
            SharedEpubChapter(
                id = "page-two",
                title = "Chapter One",
                plainText = "Chapter One text",
                htmlContent = """<html><body><h1><a id="_Toc1001"></a>Chapter One</h1><p>Chapter One text</p></body></html>""",
                baseHref = null
            ),
            SharedEpubChapter(
                id = "page-three",
                title = "Chapter Two",
                plainText = "Chapter Two text",
                htmlContent = """<html><body><h1><a id="_Toc1002"></a>Chapter Two</h1><p>Chapter Two text</p></body></html>""",
                baseHref = null
            )
        )
    )

    private fun anchorBook(): SharedEpubBook {
        val first = SemanticParagraph(
            text = "Chapter one opening.",
            spans = emptyList(),
            style = CssStyle(),
            elementId = "anchor-one",
            cfi = "epubcfi(/6/4!/4/2)",
            startCharOffsetInSource = 0
        )
        val second = SemanticParagraph(
            text = "Middle section text.",
            spans = emptyList(),
            style = CssStyle(),
            elementId = "anchor-two",
            cfi = "epubcfi(/6/4!/4/6)",
            startCharOffsetInSource = 51
        )
        val third = SemanticParagraph(
            text = "Final anchored section.",
            spans = emptyList(),
            style = CssStyle(),
            elementId = "anchor-three",
            cfi = "epubcfi(/6/4!/4/10)",
            startCharOffsetInSource = 101
        )
        return SharedEpubBook(
            id = "anchor-book",
            fileName = "anchor.epub",
            title = "Anchor Book",
            author = "Author",
            chapters = listOf(
                SharedEpubChapter(
                    id = "chapter-one",
                    title = "One",
                    plainText = "Chapter one opening. Middle section text. Final anchored section.",
                    htmlContent = """
                        <html><body>
                        <p id="anchor-one">Chapter one opening.</p>
                        <p id="anchor-two">Middle section text.</p>
                        <p id="anchor-three">Final anchored section.</p>
                        </body></html>
                    """.trimIndent(),
                    baseHref = "one.xhtml",
                    semanticBlocks = listOf(first, second, third)
                ),
                SharedEpubChapter(
                    id = "chapter-two",
                    title = "Two",
                    plainText = "Chapter two text.",
                    htmlContent = "<html><body><p id=\"anchor-three\">Chapter two text.</p></body></html>",
                    baseHref = "chapters/two.xhtml",
                    semanticBlocks = listOf(
                        SemanticParagraph(
                            text = "Chapter two text.",
                            spans = emptyList(),
                            style = CssStyle(),
                            elementId = "anchor-three",
                            cfi = "epubcfi(/6/6!/4/2)",
                            startCharOffsetInSource = 0
                        )
                    )
                )
            )
        )
    }

    private fun page(
        pageIndex: Int,
        chapterIndex: Int,
        startOffset: Int,
        endOffset: Int,
        text: String
    ): ReaderPage {
        return ReaderPage(
            pageIndex = pageIndex,
            chapterIndex = chapterIndex,
            chapterTitle = "Chapter",
            text = text,
            startOffset = startOffset,
            endOffset = endOffset
        )
    }
}