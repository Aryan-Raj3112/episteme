package com.aryan.reader.shared.reader

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SharedEpubTocNavigationTest {

    /** iOS keeps the source document in [MobileEpubTocChapterRef.path]; sections differ by fragment. */
    private val documentChapters = listOf(
        MobileEpubTocChapterRef("OEBPS/Text/chapter1.xhtml", "s2"),
        MobileEpubTocChapterRef("OEBPS/Text/chapter1.xhtml", "s3")
    )

    /** Android extracts each section to its own file and rewrites the TOC rows to match. */
    private val extractedSectionChapters = listOf(
        MobileEpubTocChapterRef("OEBPS/Text/chapter1.episteme-section-1.xhtml", "s2"),
        MobileEpubTocChapterRef("OEBPS/Text/chapter1.episteme-section-2.xhtml", "s3")
    )

    @Test
    fun `toc rows resolve to the section that holds their fragment and to the first section without one`() {
        assertEquals(1, resolveMobileEpubTocChapterIndex(documentChapters, "OEBPS/Text/chapter1.xhtml", "s3"))
        // A row for the document without a fragment starts at its first section.
        assertEquals(0, resolveMobileEpubTocChapterIndex(documentChapters, "OEBPS/Text/chapter1.xhtml", null))
        // An unknown fragment still lands on the row's document instead of nowhere.
        assertEquals(0, resolveMobileEpubTocChapterIndex(documentChapters, "OEBPS/Text/chapter1.xhtml", "missing"))
        // Android rows name an extracted section directly and keep their fragment.
        assertEquals(
            1,
            resolveMobileEpubTocChapterIndex(
                extractedSectionChapters,
                "OEBPS/Text/chapter1.episteme-section-2.xhtml",
                null
            )
        )
        assertEquals(
            1,
            resolveMobileEpubTocChapterIndex(
                extractedSectionChapters,
                "OEBPS/Text/chapter1.episteme-section-2.xhtml",
                "s3"
            )
        )
    }

    @Test
    fun `toc rows tolerate escaping separators and casing differences in the book`() {
        assertEquals(
            1,
            resolveMobileEpubTocChapterIndex(
                extractedSectionChapters,
                ".\\OEBPS\\Text\\chapter1.episteme-section-2.xhtml",
                "s3"
            )
        )
        assertEquals(
            1,
            resolveMobileEpubTocChapterIndex(
                extractedSectionChapters,
                "oebps/text/chapter1.episteme-section-2.xhtml",
                "s3"
            )
        )
        assertEquals(
            0,
            resolveMobileEpubTocChapterIndex(
                listOf(MobileEpubTocChapterRef("OEBPS/Text/chapter 1.xhtml")),
                "OEBPS/Text/chapter%201.xhtml",
                null
            )
        )
    }

    @Test
    fun `chapters outside the book and empty rows stay unresolved instead of guessing`() {
        assertEquals(-1, resolveMobileEpubTocChapterIndex(documentChapters, "OEBPS/Text/missing.xhtml", "s2"))
        // A row still naming the source document of an extracted book has no chapter to land on.
        assertEquals(-1, resolveMobileEpubTocChapterIndex(extractedSectionChapters, "OEBPS/Text/chapter1.xhtml", null))
        assertEquals(-1, resolveMobileEpubTocChapterIndex(documentChapters, "", null))
        assertEquals(-1, resolveMobileEpubTocChapterIndex(emptyList(), "OEBPS/Text/chapter1.xhtml", null))
    }

    @Test
    fun `fallback rows walk parent then neighbours without repeating the tapped row`() {
        data class Row(val depth: Int)
        val rows = listOf(Row(0), Row(1), Row(2), Row(2), Row(0), Row(1))

        assertEquals(listOf(1, 2, 4), mobileEpubTocFallbackRows(rows, 3) { it.depth })
        assertEquals(listOf(0, 2), mobileEpubTocFallbackRows(rows, 1) { it.depth })
        assertEquals(listOf(4), mobileEpubTocFallbackRows(rows, 5) { it.depth })
        assertTrue(mobileEpubTocFallbackRows(rows, 99) { it.depth }.isEmpty())
    }
}
