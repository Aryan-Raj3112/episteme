package com.aryan.reader.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfTtsPageChainTest {

    @Test
    fun `next page advances one page while inside the document`() {
        assertEquals(1, resolveNextPdfTtsPage(lastPlayedPage = 0, totalPages = 5))
        assertEquals(4, resolveNextPdfTtsPage(lastPlayedPage = 3, totalPages = 5))
    }

    @Test
    fun `last page and invalid documents have no next page`() {
        assertNull(resolveNextPdfTtsPage(lastPlayedPage = 4, totalPages = 5))
        assertNull(resolveNextPdfTtsPage(lastPlayedPage = 9, totalPages = 5))
        assertNull(resolveNextPdfTtsPage(lastPlayedPage = 0, totalPages = 0))
    }
}
