package com.aryan.reader.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopPdfRenderCacheTest {
    @Test
    fun `pages outside the render window are evicted first`() {
        val evicted = desktopPdfRenderCachePagesToEvict(
            cachedPagePixels = mapOf(1 to 10L, 4 to 10L, 5 to 10L, 6 to 10L, 9 to 10L),
            activePageIndex = 5,
            radius = 2,
            pixelBudget = Long.MAX_VALUE
        )

        assertEquals(setOf(1, 9), evicted)
    }

    @Test
    fun `farthest pages are evicted until the pixel budget fits`() {
        val evicted = desktopPdfRenderCachePagesToEvict(
            cachedPagePixels = mapOf(3 to 60L, 4 to 60L, 5 to 60L, 6 to 60L, 7 to 60L),
            activePageIndex = 5,
            radius = 2,
            pixelBudget = 130L
        )

        assertEquals(setOf(3, 6, 7), evicted)
    }

    @Test
    fun `the active page render is kept even when it alone exceeds the budget`() {
        val evicted = desktopPdfRenderCachePagesToEvict(
            cachedPagePixels = mapOf(4 to 10L, 5 to 500L, 6 to 10L),
            activePageIndex = 5,
            radius = 2,
            pixelBudget = 100L
        )

        assertEquals(setOf(4, 6), evicted)
    }
}
