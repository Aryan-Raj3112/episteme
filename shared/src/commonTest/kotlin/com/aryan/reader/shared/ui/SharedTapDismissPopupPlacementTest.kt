package com.aryan.reader.shared.ui

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals

class SharedTapDismissPopupPlacementTest {

    @Test
    fun `center alignment centers content on the anchor plus offset`() {
        val result = sharedAlignmentPopupPositionProvider(
            alignment = Alignment.Center,
            offset = IntOffset(4, -8),
        ).calculatePosition(
            anchorBounds = IntRect(100, 200, 300, 400),
            windowSize = IntSize(1000, 2000),
            layoutDirection = LayoutDirection.Ltr,
            popupContentSize = IntSize(80, 40),
        )

        assertEquals(IntOffset(164, 272), result)
    }

    @Test
    fun `rtl mirrors the horizontal offset like Popup placement`() {
        val provider = sharedAlignmentPopupPositionProvider(
            alignment = Alignment.TopStart,
            offset = IntOffset(10, 0),
        )

        assertEquals(
            IntOffset(110, 200),
            provider.calculatePosition(
                anchorBounds = IntRect(100, 200, 300, 400),
                windowSize = IntSize(1000, 2000),
                layoutDirection = LayoutDirection.Ltr,
                popupContentSize = IntSize(80, 40),
            )
        )
        assertEquals(
            IntOffset(210, 200),
            provider.calculatePosition(
                anchorBounds = IntRect(100, 200, 300, 400),
                windowSize = IntSize(1000, 2000),
                layoutDirection = LayoutDirection.Rtl,
                popupContentSize = IntSize(80, 40),
            )
        )
    }
}
