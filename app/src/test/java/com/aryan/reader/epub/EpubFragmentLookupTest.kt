package com.aryan.reader.epub

import com.aryan.reader.shared.reader.MobileEpubChapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EpubFragmentLookupTest {

    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun `finds the anchor in a later chapter`() {
        val chapters = listOf(
            chapter("page_1.html", "<p>Contents</p>"),
            chapter("page_2.html", """<h1><a id="_Toc1001"></a>Chapter One</h1>""")
        )

        assertEquals(
            1,
            EpubFragmentLookup.findChapterIndexContainingAnchor(chapters, temp.root.path, "_Toc1001", preferredIndex = 0)
        )
    }

    @Test
    fun `prefers the chapter the link came from`() {
        val chapters = listOf(
            chapter("page_1.html", """<p id="_Toc1001">Contents</p>"""),
            chapter("page_2.html", """<h1><a id="_Toc1001"></a>Chapter One</h1>""")
        )

        assertEquals(
            1,
            EpubFragmentLookup.findChapterIndexContainingAnchor(chapters, temp.root.path, "_Toc1001", preferredIndex = 1)
        )
    }

    @Test
    fun `returns null when no chapter defines the anchor`() {
        val chapters = listOf(chapter("page_1.html", "<p>Contents</p>"))

        assertNull(EpubFragmentLookup.findChapterIndexContainingAnchor(chapters, temp.root.path, "_Toc404", preferredIndex = 0))
    }

    @Test
    fun `reads the chapter file when html content was not kept in memory`() {
        // Extracted EPUB chapters live in files; the reader only loads the current one.
        temp.newFile("page_2.html").writeText("""<h1><a id="_Toc1002"></a>Chapter Two</h1>""")
        val chapters = listOf(
            chapter("page_1.html", "<p>Contents</p>"),
            chapter("page_2.html", "")
        )

        assertEquals(
            1,
            EpubFragmentLookup.findChapterIndexContainingAnchor(chapters, temp.root.path, "_Toc1002", preferredIndex = 0)
        )
    }

    private fun chapter(fileName: String, html: String): EpubChapter = MobileEpubChapter(
        chapterId = fileName,
        absPath = fileName,
        title = fileName,
        htmlFilePath = fileName,
        plainTextContent = "",
        htmlContent = html
    )
}
