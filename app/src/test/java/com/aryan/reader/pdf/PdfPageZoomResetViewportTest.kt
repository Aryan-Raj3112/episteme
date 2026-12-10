package com.aryan.reader.pdf

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PdfPageZoomResetViewportTest {

    @Test
    fun `paginated page keeps the pager viewport while its turn sheet changes size`() {
        val pagerViewport = 800.dp to 400.dp
        val fittedTurnSheet = 200.dp to 400.dp
        val fullSlot = 800.dp to 400.dp

        assertEquals(
            pagerViewport,
            resolvePdfPageZoomResetViewport(pagerViewport, fittedTurnSheet)
        )
        assertEquals(
            pagerViewport,
            resolvePdfPageZoomResetViewport(pagerViewport, fullSlot)
        )
    }

    @Test
    fun `page bounds remain the fallback when no host viewport is supplied`() {
        val pageViewport = 400.dp to 800.dp

        assertEquals(
            pageViewport,
            resolvePdfPageZoomResetViewport(null, pageViewport)
        )
    }

    @Test
    fun `a real host viewport change still reaches the reset path`() {
        val portraitHost = 400.dp to 800.dp
        val landscapeHost = 800.dp to 400.dp
        val fittedTurnSheet = 200.dp to 400.dp

        assertNotEquals(
            resolvePdfPageZoomResetViewport(portraitHost, fittedTurnSheet),
            resolvePdfPageZoomResetViewport(landscapeHost, fittedTurnSheet)
        )
    }
}
