package com.aryan.reader.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopPdfTextPageCacheTest {
    @Test
    fun `cache never grows past its cap`() {
        val cache = boundedTextPageCache()

        repeat(DesktopPdfTextPageCacheMaxEntries + 10) { page ->
            cache[page] = DesktopPdfTextPageData(text = "page $page")
        }

        assertEquals(DesktopPdfTextPageCacheMaxEntries, cache.size)
    }

    @Test
    fun `least recently read page is evicted first`() {
        val cache = boundedTextPageCache()
        repeat(DesktopPdfTextPageCacheMaxEntries) { page ->
            cache[page] = DesktopPdfTextPageData(text = "page $page")
        }

        // Reading page 0 makes it the most recent, so page 1 is now the eldest.
        assertTrue(cache[0] != null)
        cache[DesktopPdfTextPageCacheMaxEntries] = DesktopPdfTextPageData(text = "new")

        assertNull(cache[1])
        assertEquals("page 0", cache[0]?.text)
    }
}
