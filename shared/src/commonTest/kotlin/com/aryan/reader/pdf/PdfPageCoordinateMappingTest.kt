package com.aryan.reader.pdf

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PdfPageCoordinateMappingTest {
    private val centering = Offset(100f, 50f)

    @Test
    fun `screen to content follows the current zoom and pan`() {
        val screen = Offset(750f, 450f)

        // Unzoomed: the pointer lands on the bitmap after letterboxing is removed.
        assertEquals(
            Offset(650f, 400f),
            pdfPageScreenToContentPoint(screen, 1000f, 800f, centering, 1f, Offset.Zero),
        )

        // 2x around the canvas centre: the same finger now hits content closer
        // to the centre. A detector that cached scale=1 would keep returning
        // (650, 400) and the stroke would land outside the finger.
        assertEquals(
            Offset(525f, 375f),
            pdfPageScreenToContentPoint(screen, 1000f, 800f, centering, 2f, Offset.Zero),
        )

        // Panning the camera right/down moves the content under the finger.
        assertEquals(
            Offset(475f, 395f),
            pdfPageScreenToContentPoint(screen, 1000f, 800f, centering, 2f, Offset(100f, -40f)),
        )
    }

    @Test
    fun `content and screen mappings are inverses`() {
        val cases = listOf(
            Triple(1f, Offset.Zero, Offset(120f, 80f)),
            Triple(2.5f, Offset(-80f, 45f), Offset(700f, 500f)),
            Triple(4f, Offset(130f, -25f), Offset(310f, 210f)),
        )
        for ((scale, cameraOffset, content) in cases) {
            val screen = pdfPageContentToScreenPoint(
                content, 1000f, 800f, centering, scale, cameraOffset,
            )
            val roundTrip = pdfPageScreenToContentPoint(
                screen, 1000f, 800f, centering, scale, cameraOffset,
            )
            assertTrue(
                (roundTrip - content).getDistance() < 0.001f,
                "round trip failed at scale=$scale offset=$cameraOffset: $content -> $screen -> $roundTrip",
            )
        }
    }

    @Test
    fun `invalid camera scale falls back to identity`() {
        val screen = Offset(750f, 450f)
        val expected = Offset(650f, 400f)
        assertEquals(expected, pdfPageScreenToContentPoint(screen, 1000f, 800f, centering, Float.NaN, Offset.Zero))
        assertEquals(expected, pdfPageScreenToContentPoint(screen, 1000f, 800f, centering, 0f, Offset.Zero))
        assertEquals(expected, pdfPageScreenToContentPoint(screen, 1000f, 800f, centering, -2f, Offset.Zero))
    }
}