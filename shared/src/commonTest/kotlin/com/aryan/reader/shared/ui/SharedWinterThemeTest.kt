package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SharedWinterThemeTest {

    @Test
    fun `snow cycle accumulates slowly, slides off with progress, rests, and repeats`() {
        val offset = sharedWinterCardCyclePhaseOffsetMillis(seed = 0)
        // Drive straight through one full cycle anchored at phaseT = 0.
        val cycleBase = SharedWinterCycleDurationMillis - offset
        val start = sharedWinterSnowCycleState(seed = 0, elapsedMillis = cycleBase)
        assertEquals(SharedWinterSnowPhase.ACCUMULATING, start.phase)
        assertEquals(SharedWinterResidualSnowLevel, start.snowLoad, 0.001f)
        assertEquals(0f, start.slideProgress)

        var previousLoad = start.snowLoad
        for (step in 1..6) {
            val t = cycleBase + (SharedWinterCycleDurationMillis * (SharedWinterAccumulateEndFraction * step / 6f)).toLong() - 10L
            val state = sharedWinterSnowCycleState(seed = 0, elapsedMillis = t)
            assertEquals(SharedWinterSnowPhase.ACCUMULATING, state.phase)
            assertTrue(state.snowLoad >= previousLoad, "snow should build up steadily before sliding")
            assertTrue(state.snowLoad in SharedWinterResidualSnowLevel..1f)
            previousLoad = state.snowLoad
        }

        val slideMid = sharedWinterSnowCycleState(
            seed = 0,
            elapsedMillis = cycleBase + (SharedWinterCycleDurationMillis * 0.80f).toLong(),
        )
        assertEquals(SharedWinterSnowPhase.SLIDING, slideMid.phase)
        assertTrue(slideMid.slideProgress in 0.1f..0.9f)
        assertTrue(slideMid.slideDirection == 1f || slideMid.slideDirection == -1f)

        val resting = sharedWinterSnowCycleState(
            seed = 0,
            elapsedMillis = cycleBase + (SharedWinterCycleDurationMillis * 0.94f).toLong(),
        )
        assertEquals(SharedWinterSnowPhase.RESTING, resting.phase)
        assertEquals(SharedWinterResidualSnowLevel, resting.snowLoad, 0.001f)
        assertEquals(0f, resting.slideProgress)

        val nextCycle = sharedWinterSnowCycleState(
            seed = 0,
            elapsedMillis = cycleBase + SharedWinterCycleDurationMillis + 100L,
        )
        assertEquals(SharedWinterSnowPhase.ACCUMULATING, nextCycle.phase)
        assertEquals(start.cycleIndex + 1L, nextCycle.cycleIndex)
    }

    @Test
    fun `static mode holds a balanced resting snow ridge and cards share uniform frost`() {
        val state = sharedWinterSnowCycleState(seed = 4, elapsedMillis = 99_999L, staticMode = true)
        assertEquals(SharedWinterSnowPhase.ACCUMULATING, state.phase)
        assertEquals(SharedWinterStaticSnowLevel, state.snowLoad)
        assertEquals(0f, state.slideProgress)
        assertEquals(0f, state.quiverOffset)

        assertTrue(sharedWinterHeroFrostIntensity() > 0.7f)
        assertTrue(sharedWinterCardFrostIntensity() > 0.8f)

        val thinRidge = sharedWinterSnowRidgeHeightDp(SharedWinterResidualSnowLevel)
        val fullRidge = sharedWinterSnowRidgeHeightDp(1f)
        assertTrue(thinRidge > 0f && thinRidge < fullRidge)
        assertTrue(fullRidge <= 6.5f, "peak ridge should stay sleek and fit inside card gaps")
    }

    @Test
    fun `cards stagger their slide phases so they do not slide in lockstep`() {
        val offsets = (1..8).map { sharedWinterCardCyclePhaseOffsetMillis(it) }.toSet()
        assertTrue(offsets.size > 4, "cards should stagger across the accumulation cycle")
        assertTrue(offsets.all { it in 0L until SharedWinterCycleDurationMillis })
    }

    @Test
    fun `winter sheet tint cools both light and dark surfaces subtly`() {
        val darkBase = Color(0xFF1A1C16)
        val darkTinted = sharedWinterSheetColor(darkBase, dark = true)
        assertTrue(darkTinted.blue > darkBase.blue, "dark sheet should shift cooler")
        assertTrue(darkTinted.red < 0.2f && darkTinted.green < 0.2f)

        val lightBase = Color(0xFFF3F4E9)
        val lightTinted = sharedWinterSheetColor(lightBase, dark = false)
        assertTrue(lightTinted.blue > lightBase.blue, "light sheet should shift cooler")
        assertTrue(lightTinted.red > 0.85f && lightTinted.green > 0.85f)
    }

    @Test
    fun `snowflakes are deterministic, minimal, and fade at viewport edges`() {
        val first = sharedWinterSnowflakeSample(4, 12_000L)
        assertEquals(first, sharedWinterSnowflakeSample(4, 12_000L))
        assertTrue(first != sharedWinterSnowflakeSample(5, 12_000L))

        var previousY = sharedWinterSnowflakeSample(4, 0L).yFraction
        var sawFadedEdge = false
        for (step in 1..60) {
            val sample = sharedWinterSnowflakeSample(4, step * 500L)
            assertTrue(sample.xFraction in 0f..1f)
            assertTrue(sample.yFraction in 0f..1f)
            assertTrue(sample.radiusDp in 0.5f..2.2f, "flakes should stay crisp and minimal")
            assertTrue(sample.alpha in 0f..1f)
            assertTrue(sample.edgeFade in 0f..1f)
            if (sample.yFraction < 0.06f || sample.yFraction > 0.92f) {
                sawFadedEdge = sawFadedEdge || sample.edgeFade < 1f
            }
            if (sample.yFraction >= previousY) {
                assertTrue(sample.yFraction > previousY)
            }
            previousY = sample.yFraction
        }
        assertTrue(sawFadedEdge, "flakes near top/bottom edges should fade smoothly")
    }
}
