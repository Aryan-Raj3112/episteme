package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.aryan.reader.shared.HighlightColor
import com.aryan.reader.shared.UserHighlight
import com.aryan.reader.shared.debugMarketingHighlightFillCssOrNull
import com.aryan.reader.shared.fillCssColor
import com.aryan.reader.shared.reader.readerLinkCssColors
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Locks the debug marketing palette to the "Episteme / Night Shift" reference.
 *
 * The values are hand-picked rather than generated, so a well-meaning refactor
 * to `sharedAppColorScheme` would silently change every store screenshot. The
 * contrast checks cover the pairs that carry body copy or icon glyphs.
 */
class DebugMarketingThemeTest {

    @Test
    fun `app scheme keeps the literal night shift roles`() {
        val scheme = DebugMarketingTheme.colorScheme

        assertColor(0xFF13140D, scheme.background)
        assertColor(0xFFEAE9DC, scheme.onBackground)
        assertColor(0xFFD8FF3E, scheme.primary)
        assertColor(0xFF07080A, scheme.onPrimary)
        assertColor(0xFF22D3EE, scheme.secondary)
        assertColor(0xFFFF2D55, scheme.tertiary)
        assertColor(0xFF272921, scheme.surfaceVariant)
        assertColor(0xFF0A0C06, scheme.surfaceContainerLowest)
        assertColor(0xFF272921, scheme.surfaceContainerHighest)
        assertColor(0x00000000, scheme.surfaceTint)
        assertTrue(scheme.background.luminance() < 0.05f)
    }

    @Test
    fun `reader theme uses the page tokens and never a texture`() {
        val theme = DebugMarketingTheme.readerTheme

        assertEquals("debug_marketing_night_shift", theme.id)
        assertColor(0xFF0A0B09, theme.backgroundColor)
        assertColor(0xFFD6D4C6, theme.textColor)
        assertTrue(theme.isDark)
        assertNull(theme.textureId)
        assertEquals(false, theme.isCustom)
    }

    @Test
    fun `marketing override repaints highlights and links without touching stored data`() {
        val highlight = UserHighlight(
            id = "highlight-1",
            cfi = "epubcfi(/6/2!/4/2)",
            text = "A highlighted paragraph.",
            color = HighlightColor.YELLOW,
            chapterIndex = 0,
            colorArgb = HighlightColor.YELLOW.color.toArgb(),
        )

        DebugMarketingThemeState.setEnabled(true)
        try {
            val rendered = highlight.renderColor(legacyAlpha = 0.4f)
            assertColor(0xFFD8FF3E, rendered.copy(alpha = 1f))
            assertEquals(0.4f, rendered.alpha, 0.001f)
            assertEquals("rgba(216,255,62,0.4)", highlight.fillCssColor())
            assertEquals("rgba(216,255,62,0.4)", debugMarketingHighlightFillCssOrNull())
            assertEquals(DebugMarketingTheme.readerLink, debugMarketingReaderLinkColorOrNull())
            assertEquals(
                "#22d3ee",
                readerLinkCssColors(0xFF0A0B09, 0xFFD6D4C6, darkMode = true).color
            )
            // The annotation model keeps its stored colour; only the painter is overridden.
            assertEquals(HighlightColor.YELLOW, highlight.color)
            assertEquals(HighlightColor.YELLOW.color.toArgb(), highlight.colorArgb)
        } finally {
            DebugMarketingThemeState.setEnabled(false)
        }

        assertNull(debugMarketingHighlightColorOrNull())
        assertNull(debugMarketingReaderLinkColorOrNull())
    }

    @Test
    fun `body and glyph pairs meet wcag aa`() {
        val scheme = DebugMarketingTheme.colorScheme
        val pairs = listOf(
            "onBackground/background" to (scheme.onBackground to scheme.background),
            "onSurfaceVariant/surface" to (scheme.onSurfaceVariant to scheme.surface),
            "onPrimary/primary" to (scheme.onPrimary to scheme.primary),
            "onSecondary/secondary" to (scheme.onSecondary to scheme.secondary),
            "onTertiary/tertiary" to (scheme.onTertiary to scheme.tertiary),
            "onPrimaryContainer/primaryContainer" to
                (scheme.onPrimaryContainer to scheme.primaryContainer),
            "onSecondaryContainer/secondaryContainer" to
                (scheme.onSecondaryContainer to scheme.secondaryContainer),
            "onTertiaryContainer/tertiaryContainer" to
                (scheme.onTertiaryContainer to scheme.tertiaryContainer),
            "pageText/pageBackground" to
                (DebugMarketingTheme.pageText to DebugMarketingTheme.pageBackground),
            "annotation/background" to
                (DebugMarketingTheme.annotation to DebugMarketingTheme.background),
        )

        for ((label, colors) in pairs) {
            val ratio = contrastRatio(colors.first, colors.second)
            assertTrue(ratio >= 4.5f, "$label contrast was $ratio, expected >= 4.5")
        }
    }

    private fun assertColor(expectedArgb: Long, actual: Color) {
        assertEquals(Color(expectedArgb), actual)
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val a = first.luminance()
        val b = second.luminance()
        return (max(a, b) + 0.05f) / (min(a, b) + 0.05f)
    }
}
