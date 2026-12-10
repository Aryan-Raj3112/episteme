package com.aryan.reader.epub

import com.aryan.reader.shared.docparse.SharedDocumentOutline
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Office imports used to produce one chapter per 8 MB chunk and no TOC, so the drawer fell back
 * to "Page 1..N" (issue #632). [SharedDocumentOutline] now chapters at Word's own headings;
 * this pins the Android contract: each TOC row names the file it lives in plus the heading anchor.
 */
class OfficeTocProjectionTest {

    @Test
    fun `word headings become page-file toc rows with relative depth`() {
        val html = """
            <p>Front matter</p>
            <h1><a id="_Toc1001"></a>Chapter One</h1>
            <p>body</p>
            <h2><a id="_Toc1002"></a>Section A</h2>
            <p>more</p>
            <h1>Chapter Two</h1>
            <p>end</p>
        """.trimIndent()

        val toc = SharedDocumentOutline.split(html).toEpubTocEntries()

        assertEquals(listOf("Chapter One", "Section A", "Chapter Two"), toc.map { it.label })
        assertEquals(listOf(0, 1, 0), toc.map { it.depth })
        assertEquals(listOf("page_2.html", "page_2.html", "page_3.html"), toc.map { it.absolutePath })
        assertEquals(listOf("_Toc1001", "_Toc1002", "sec-1"), toc.map { it.fragmentId })
    }

    @Test
    fun `all-h2 document stays flat and points at each chapter file`() {
        val html = "<h2>One</h2><p>a</p><h3>One.A</h3><p>b</p><h2>Two</h2><p>c</p>"

        val toc = SharedDocumentOutline.split(html).toEpubTocEntries()

        assertEquals(listOf(0, 1, 0), toc.map { it.depth })
        assertEquals(listOf("page_1.html", "page_1.html", "page_2.html"), toc.map { it.absolutePath })
    }
}
