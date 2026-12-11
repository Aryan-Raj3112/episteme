package com.aryan.reader.paginatedreader

import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Test

class PaginatedTtsChunksTest {
    private fun page(text: String, start: Int, block: Int = 1) = Page(listOf(ParagraphBlock(
        content = AnnotatedString(text), blockIndex = block, cfi = "/4/$block",
        startCharOffsetInSource = start, endCharOffsetInSource = start + text.length
    )))

    @Test
    fun layoutBreaksDoNotChangeSpeechOrItsAnchor() {
        val pages = listOf(page("A boundary", 0), page("mid", 12), page("word.", 15), page("Next.", 0, 2))
        val blocks = page("A boundary  midword.", 0).content + pages.last().content
        val chunks = paginatedTtsChunks(blocks, pages)
        assertEquals(listOf("A boundary  midword.", "Next."), chunks.map { it.text })
        assertEquals(listOf("/4/1", "/4/2"), chunks.map { it.sourceCfi })
        assertEquals(listOf(0, 0), chunks.map { it.startOffsetInSource })
    }

    @Test
    fun manualTurnSlicesFirstChunkAndPreservesNextChunk() {
        val first = "A sentence begins"
        val tail = "and continues."
        val second = "another ".repeat(29) + "sentence."
        val source = "$first $tail $second"
        val pages = listOf(page(first, 0), page("$tail $second", first.length + 1))
        val blocks = page(source, 0).content
        assertEquals(paginatedTtsChunks(blocks, listOf(Page(blocks))), paginatedTtsChunks(blocks, pages))
        val resumed = paginatedTtsChunks(blocks, pages, 1)
        assertEquals(listOf(tail, second), resumed.map { it.text })
        assertEquals(listOf(source.indexOf(tail), source.indexOf(second)), resumed.map { it.startOffsetInSource })
    }
}
