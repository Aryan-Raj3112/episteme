package com.aryan.reader.epubreader

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InteractiveWebViewSelectionTapTest {

    @Test
    fun `down of the dismissing touch is suppressed`() {
        assertTrue(selectionMenuDismissTapMatches(downTimeUptimeMillis = 1_000L, dismissUptimeMillis = 1_004L))
    }

    @Test
    fun `a later touch is not suppressed`() {
        assertFalse(selectionMenuDismissTapMatches(downTimeUptimeMillis = 1_500L, dismissUptimeMillis = 1_004L))
    }

    @Test
    fun `no dismissal timestamp never suppresses a tap`() {
        assertFalse(selectionMenuDismissTapMatches(downTimeUptimeMillis = 1_000L, dismissUptimeMillis = 0L))
    }
}
