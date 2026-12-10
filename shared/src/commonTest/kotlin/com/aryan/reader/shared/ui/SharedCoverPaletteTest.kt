package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedCoverPaletteTest {

    @Test
    fun `dominant hue wins over a smaller secondary hue`() {
        val pixels = pixelGrid(teal = 12, coral = 4)

        val palette = assertNotNull(sharedCoverPaletteFromPixels(pixels, 4, 4))

        assertHueNear(174f, palette.primary.toSharedHsvColor().hue, tolerance = 12f)
        assertHueNear(10f, palette.secondary.toSharedHsvColor().hue, tolerance = 15f)
    }

    @Test
    fun `white margins and black bars do not become the palette`() {
        val pixels = IntArray(16) { argb(24, 24, 24) }
        for (index in 4 until 8) pixels[index] = argb(255, 255, 255)
        for (index in 8 until 12) pixels[index] = argb(214, 51, 160)

        val palette = assertNotNull(sharedCoverPaletteFromPixels(pixels, 4, 4))

        val primary = palette.primary.toSharedHsvColor()
        assertHueNear(312f, primary.hue, tolerance = 12f)
        assertTrue(primary.value > 0.5f, "primary should come from the artwork, not the black bars")
    }

    @Test
    fun `greyscale cover still yields a usable palette`() {
        val pixels = IntArray(16) { argb(128, 128, 128) }

        val palette = assertNotNull(sharedCoverPaletteFromPixels(pixels, 4, 4))

        assertTrue(palette.primary.toSharedHsvColor().saturation < 0.05f)
        assertNotEquals(palette.primary, palette.secondary)
        assertTrue(sharedCoverWashColor(palette.primary, isDark = false).toSharedHsvColor().saturation < 0.25f)
    }

    @Test
    fun `empty or fully transparent input has no palette`() {
        assertNull(sharedCoverPaletteFromPixels(IntArray(0), 0, 0))
        assertNull(sharedCoverPaletteFromPixels(IntArray(4) { argb(255, 0, 0, alpha = 0) }, 2, 2))
        assertNull(sharedCoverPaletteFromPixels(IntArray(4), 0, 4))
    }

    @Test
    fun `wash keeps the hue and lightens in light mode`() {
        val cover = Color(0xFF176B62)
        val light = sharedCoverWashColor(cover, isDark = false).toSharedHsvColor()
        val dark = sharedCoverWashColor(cover, isDark = true).toSharedHsvColor()

        assertTrue(light.value > dark.value)
        assertHueNear(174f, light.hue, tolerance = 3f)
        assertHueNear(174f, dark.hue, tolerance = 3f)
    }

    @Test
    fun `grey washes stay neutral so text contrast is not invented`() {
        val grey = Color(0xFF7F7F7F)

        assertTrue(sharedCoverWashColor(grey, isDark = false).toSharedHsvColor().saturation < 0.2f)
        assertTrue(sharedCoverWashColor(grey, isDark = true).toSharedHsvColor().saturation < 0.3f)
    }

    @Test
    fun `accent is more saturated than the wash behind it`() {
        val cover = Color(0xFFE8674C)
        val wash = sharedCoverWashColor(cover, isDark = false).toSharedHsvColor()
        val accent = sharedCoverAccentColor(cover, isDark = false).toSharedHsvColor()

        assertTrue(accent.saturation > wash.saturation)
        assertHueNear(wash.hue, accent.hue, tolerance = 3f)
    }

    @Test
    fun `palette samples only the opaque part of a translucent cover`() {
        val pixels = IntArray(16) { argb(255, 0, 0, alpha = 0) }
        for (index in 0 until 4) pixels[index] = argb(23, 107, 98)

        val palette = assertNotNull(sharedCoverPaletteFromPixels(pixels, 4, 4))

        assertHueNear(174f, palette.primary.toSharedHsvColor().hue, tolerance = 12f)
    }

    @Test
    fun `width and height clamp the number of sampled pixels`() {
        val pixels = IntArray(16) { argb(23, 107, 98) }

        val palette = assertNotNull(sharedCoverPaletteFromPixels(pixels, 2, 2))

        assertHueNear(174f, palette.primary.toSharedHsvColor().hue, tolerance = 12f)
    }

    @Test
    fun `secondary never duplicates the primary`() {
        val pixels = IntArray(16) { argb(23, 107, 98) }

        val palette = assertNotNull(sharedCoverPaletteFromPixels(pixels, 4, 4))

        assertNotEquals(palette.primary, palette.secondary)
    }

    private fun pixelGrid(teal: Int, coral: Int): IntArray {
        val pixels = IntArray(teal + coral)
        for (index in 0 until teal) pixels[index] = argb(23, 107, 98)
        for (index in teal until teal + coral) pixels[index] = argb(232, 103, 76)
        return pixels
    }

    private fun argb(red: Int, green: Int, blue: Int, alpha: Int = 0xFF): Int {
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    private fun assertHueNear(expected: Float, actual: Float, tolerance: Float) {
        val raw = abs(expected - actual) % 360f
        val distance = if (raw > 180f) 360f - raw else raw
        assertTrue(distance <= tolerance, "expected hue near $expected, was $actual")
    }
}
