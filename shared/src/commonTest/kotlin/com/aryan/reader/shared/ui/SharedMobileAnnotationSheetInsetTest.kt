package com.aryan.reader.shared.ui

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

/**
 * Pins the inset contract behind #626.
 *
 * The note field sat *behind* the keyboard because the annotation sheets were handed only
 * `navigationBars` as their content insets. `ModalBottomSheet` renders in its own dialog window,
 * which Material3 creates with `decorFitsSystemWindows = false` — that window never resizes for the
 * keyboard, and the activity's `adjustResize` does not reach it. The keyboard therefore has to be one
 * of the sheet's own content insets, or nothing downstream can lift the field above it.
 */
class SharedMobileAnnotationSheetInsetTest {

    @Test
    fun theKeyboardIsAmongTheInsetsTheSheetConsumes() {
        assertContains(SharedMobileAnnotationSheetInset.all, SharedMobileAnnotationSheetInset.IME)
    }

    @Test
    fun theRestingGapIsKeptSoTheClosedKeyboardLayoutDoesNotRegress() {
        assertContains(SharedMobileAnnotationSheetInset.all, SharedMobileAnnotationSheetInset.NAVIGATION_BARS)
    }

    @Test
    fun theSheetConsumesExactlyTheKeyboardAndTheNavigationBars() {
        // A third inset would mean a new padding nobody asked for; dropping either of these two is
        // #626 or the resting gap coming back.
        assertEquals(
            setOf(
                SharedMobileAnnotationSheetInset.NAVIGATION_BARS,
                SharedMobileAnnotationSheetInset.IME,
            ),
            SharedMobileAnnotationSheetInset.all,
        )
    }
}
