package com.aryan.reader.shared.pdf

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PdfPageAspectRatiosPolicyTest {

    @Test
    fun `stored ratios matching the page count skip the refinement scan`() {
        assertFalse(shouldRefinePdfPageAspectRatios(listOf(0.7f, 0.7f, 0.7f), 3))
    }

    @Test
    fun `missing or stale ratio cache requires a refinement pass`() {
        assertTrue(shouldRefinePdfPageAspectRatios(null, 3))
        assertTrue(shouldRefinePdfPageAspectRatios(listOf(0.7f, 0.7f), 3))
        assertFalse(shouldRefinePdfPageAspectRatios(null, 0))
    }
}
