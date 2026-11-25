package com.aryan.reader.shared.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BookCoverDecodeTargetTest {

    @Test
    fun roundsTheViewBoxUpToStableSizeBuckets() {
        assertEquals(
            BookCoverDecodeTarget(widthPx = 512, heightPx = 768),
            coverDecodeTarget(widthPx = 480, heightPx = 705),
        )
    }

    @Test
    fun capsVeryLargeViewsBeforeTheyBecomeFullScreenBitmaps() {
        val target = coverDecodeTarget(widthPx = 3000, heightPx = 4000)

        assertTrue(maxOf(target.widthPx, target.heightPx) <= BookCoverMaxDecodeDimensionPx)
        assertEquals(1536, target.widthPx)
        assertEquals(2048, target.heightPx)
    }

    @Test
    fun fallsBackToAUsefulSquareWhenConstraintsAreUnbounded() {
        assertEquals(
            BookCoverDecodeTarget(widthPx = 512, heightPx = 512),
            coverDecodeTarget(widthPx = 0, heightPx = 0),
        )
    }

    @Test
    fun usesTheKnownEdgeWhenOnlyOneConstraintIsBounded() {
        val target = coverDecodeTarget(widthPx = 0, heightPx = 600)

        assertEquals(448, target.widthPx)
        assertEquals(640, target.heightPx)
    }
}
