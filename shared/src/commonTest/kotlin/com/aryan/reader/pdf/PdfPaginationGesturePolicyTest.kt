package com.aryan.reader.pdf

import androidx.compose.ui.input.pointer.PointerType
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PdfPaginationGesturePolicyTest {
    @Test
    fun `two touch pointers can turn the page`() {
        assertTrue(
            sharedPdfPaginationTwoFingerPageTurnEligible(
                pointerTypes = listOf(PointerType.Touch, PointerType.Touch),
                gestureHadStylus = false,
            ),
        )
    }

    @Test
    fun `stylus or eraser contacts never count as a page turn`() {
        assertFalse(
            sharedPdfPaginationTwoFingerPageTurnEligible(
                pointerTypes = listOf(PointerType.Stylus, PointerType.Touch),
                gestureHadStylus = true,
            ),
        )
        assertFalse(
            sharedPdfPaginationTwoFingerPageTurnEligible(
                pointerTypes = listOf(PointerType.Touch, PointerType.Touch),
                gestureHadStylus = true,
            ),
        )
        assertFalse(
            sharedPdfPaginationTwoFingerPageTurnEligible(
                pointerTypes = listOf(PointerType.Eraser, PointerType.Touch),
                gestureHadStylus = false,
            ),
        )
    }

    @Test
    fun `page turns need exactly two pressed touch pointers`() {
        assertFalse(
            sharedPdfPaginationTwoFingerPageTurnEligible(
                pointerTypes = listOf(PointerType.Touch),
                gestureHadStylus = false,
            ),
        )
        assertFalse(
            sharedPdfPaginationTwoFingerPageTurnEligible(
                pointerTypes = List(3) { PointerType.Touch },
                gestureHadStylus = false,
            ),
        )
    }
}
