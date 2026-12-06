package com.aryan.reader.shared.docparse

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SharedDocumentOutlineTest {

    @Test
    fun splitsAtTopLevelHeadingsAndNestsDeeperOnes() {
        val fragment = "<p>Intro</p>\n" +
            "<h1><span style=\"font-family:'Liberation Serif'\">Alpha</span></h1>\n" +
            "<p>alpha body</p>\n" +
            "<H2 CLASS=\"x\">Beta &amp; Co</H2>\n" +
            "<p>beta body</p>"

        val result = SharedDocumentOutline.split(fragment)

        assertEquals(listOf(null, "Alpha"), result.chapters.map { it.title })
        assertTrue("<p>Intro</p>" in result.chapters[0].html)
        assertTrue("<p>alpha body</p>" in result.chapters[1].html)
        assertTrue("<p>beta body</p>" in result.chapters[1].html)
        // Engine output passes through untouched apart from the injected anchor.
        assertTrue("<span style=\"font-family:'Liberation Serif'\">Alpha</span>" in result.chapters[1].html)
        assertEquals(listOf("Alpha", "Beta & Co"), result.entries.map { it.label })
        assertEquals(listOf(1, 2), result.entries.map { it.level })
        assertEquals(listOf(1, 1), result.entries.map { it.chapterIndex })
        assertEquals(listOf("sec-1", "sec-2"), result.entries.map { it.anchorId })
        assertTrue("<h1 id=\"sec-1\"><span" in result.chapters[1].html)
        assertTrue("<H2 CLASS=\"x\" id=\"sec-2\">" in result.chapters[1].html)
    }

    @Test
    fun fragmentWithoutHeadingsIsOneUntitledChapter() {
        val fragment = "<p>Just body</p><hr /><p>More</p>"

        val result = SharedDocumentOutline.split(fragment)

        assertEquals(1, result.chapters.size)
        assertEquals(null, result.chapters.single().title)
        assertEquals(fragment, result.chapters.single().html)
        assertTrue(result.entries.isEmpty())
    }

    @Test
    fun unclosedHeadingStaysBodyText() {
        val fragment = "<p>Before</p><h1>Oops<p>After</p>"

        val result = SharedDocumentOutline.split(fragment)

        assertEquals(1, result.chapters.size)
        assertEquals(fragment, result.chapters.single().html)
    }

    @Test
    fun reusesExistingHeadingIdAndWordBookmarkAnchor() {
        val fragment = "<h1 id=\"intro\">Intro</h1><p>a</p>" +
            "<h1><a id=\"_Toc1001\"></a>Chapter One</h1><p>b</p>"

        val result = SharedDocumentOutline.split(fragment)

        assertEquals(listOf("intro", "_Toc1001"), result.entries.map { it.anchorId })
        assertTrue("<h1 id=\"intro\">Intro</h1>" in result.chapters[0].html)
        assertTrue("<a id=\"_Toc1001\"></a>Chapter One" in result.chapters[1].html)
        // No duplicate id was injected next to the bookmark target.
        assertTrue("<h1 id=\"_Toc1001\">" !in result.chapters[1].html)
    }

    @Test
    fun splitsAtTheHighestHeadingLevelTheDocumentUses() {
        val fragment = "<h2>A</h2><p>a</p><h3>B</h3><p>b</p><h2>C</h2><p>c</p>"

        val result = SharedDocumentOutline.split(fragment)

        assertEquals(listOf("A", "C"), result.chapters.map { it.title })
        assertEquals(listOf(2, 3, 2), result.entries.map { it.level })
        assertEquals(listOf(0, 0, 1), result.entries.map { it.chapterIndex })
        assertTrue("<h3 id=\"sec-2\">B</h3>" in result.chapters[0].html)
    }

    @Test
    fun generatedAnchorIdsNeverCollideWithExistingIds() {
        val fragment = "<p id=\"sec-1\">x</p><h1>One</h1><h1>Two</h1>"

        val result = SharedDocumentOutline.split(fragment)

        assertEquals(listOf("sec-2", "sec-3"), result.entries.map { it.anchorId })
    }

    @Test
    fun ignoresDataIdAttributesWhenAnchoringHeadings() {
        val fragment = "<h1 data-id=\"fake\">One</h1><p>x</p>"

        val result = SharedDocumentOutline.split(fragment)

        assertEquals(listOf("sec-1"), result.entries.map { it.anchorId })
        assertTrue("<h1 data-id=\"fake\" id=\"sec-1\">" in result.chapters[0].html)
    }

    @Test
    fun barrenHeadingKeepsItsOwnChapter() {
        val fragment = "<h1>Solo</h1><h1>Next</h1><p>body</p>"

        val result = SharedDocumentOutline.split(fragment)

        assertEquals(listOf("Solo", "Next"), result.chapters.map { it.title })
        assertTrue("<p>body</p>" in result.chapters[1].html)
    }

    @Test
    fun oversizedSectionIsCutAtBlockBoundariesAndKeepsEntriesAddressable() {
        val body = (1..40).joinToString("") { "<p>paragraph $it with some words</p>" }
        val fragment = "<h1>Big</h1>$body<h2>Deep</h2>$body"

        val result = SharedDocumentOutline.split(fragment, maxChapterChars = 200)

        assertTrue(result.chapters.size > 2, "expected the section to be cut, got ${result.chapters.size}")
        result.entries.forEach { entry ->
            val chapter = result.chapters.getOrNull(entry.chapterIndex)
            assertNotNull(chapter, "entry '${entry.label}' points at chapter ${entry.chapterIndex}")
            assertTrue(
                "id=\"${entry.anchorId}\"" in chapter.html,
                "anchor ${entry.anchorId} for '${entry.label}' must live in chapter ${entry.chapterIndex}",
            )
        }
        assertTrue(result.chapters.all { it.html.length <= 200 + 4_096 })
    }
}
