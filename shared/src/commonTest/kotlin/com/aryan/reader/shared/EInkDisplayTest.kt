package com.aryan.reader.shared

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.aryan.reader.shared.reader.ReaderHtmlDocumentBuilder
import com.aryan.reader.shared.reader.ReaderReadingMode
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.SharedEpubChapter
import com.aryan.reader.shared.reader.toDocumentAppearanceCss
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EInkDisplayTest {

    private val mono = EInkDisplayProfile(enabled = true)

    private fun Color.channels(): Triple<Int, Int, Int> {
        val argb = toArgb()
        return Triple((argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF)
    }

    @Test
    fun `greyscale mapping emits neutral grid colours`() {
        val sampled = listOf(
            0xFF2E7D32, // green primary
            0xFF7B1FA2, // purple tertiary
            0xFFC62828, // error red
            0xFFF5F5F5, // near-white surface
            0xFF101010, // near-black ink
        ).map { Color(it.toInt()) }

        for (color in sampled) {
            val grey = color.toEInkGrey()
            val (r, g, b) = grey.channels()
            assertEquals(r, g, "R and G must match for ${color.channels()}")
            assertEquals(g, b, "G and B must match for ${color.channels()}")
            assertEquals(0, r % 17, "$r is not a 16-level panel value")
            assertEquals(1f, grey.alpha)
            // Idempotent: quantising a value already on the grid changes nothing.
            assertEquals(grey, grey.toEInkGrey())
        }
    }

    @Test
    fun `paper and ink palettes stay on the grid and keep text legible`() {
        for (appearance in EInkAppearance.entries) {
            val scheme = eInkColorScheme(appearance)
            val tokens = listOf(
                scheme.background, scheme.surface, scheme.surfaceVariant,
                scheme.surfaceContainerLowest, scheme.surfaceContainerLow,
                scheme.surfaceContainer, scheme.surfaceContainerHigh,
                scheme.surfaceContainerHighest, scheme.surfaceDim, scheme.surfaceBright,
                scheme.outline, scheme.outlineVariant, scheme.onSurface, scheme.onSurfaceVariant,
                scheme.primary, scheme.onPrimary, scheme.primaryContainer, scheme.onPrimaryContainer,
                scheme.secondaryContainer, scheme.onSecondaryContainer,
                scheme.tertiaryContainer, scheme.onTertiaryContainer,
                scheme.error, scheme.onError, scheme.errorContainer, scheme.onErrorContainer,
            )
            for (token in tokens) {
                val (r, g, b) = token.channels()
                assertTrue(r == g && g == b, "$appearance token ${token.channels()} is not grey")
                assertEquals(0, r % 17, "$appearance token $r is off the 16-level grid")
            }
            // Text on every text-bearing surface needs more than the ~4.5:1 AA floor; the
            // panel's greys are coarse enough that a token move can silently break this.
            val textSurfaces = listOf(
                scheme.background, scheme.surface, scheme.surfaceVariant,
                scheme.surfaceContainerLow, scheme.surfaceContainerHigh,
            )
            for (surface in textSurfaces) {
                assertTrue(
                    contrastRatio(scheme.onSurface, surface) >= 7.0,
                    "$appearance onSurface on ${surface.channels()} is below AAA contrast",
                )
                assertTrue(
                    contrastRatio(scheme.onSurfaceVariant, surface) >= 4.5,
                    "$appearance onSurfaceVariant on ${surface.channels()} is below AA contrast",
                )
            }
            assertEquals(0f, scheme.surfaceTint.alpha, "tinted surfaces dither; $appearance must not tint")
        }
    }

    @Test
    fun `reader settings are mapped without being rewritten`() {
        val saved = ReaderSettings(
            darkMode = true,
            textureId = "paper-grain",
            textureAlpha = 0.4f,
            pageTurnAnimationEnabled = true,
            backgroundColorArgb = 0xFF1A1A1A,
            textColorArgb = 0xFFE0E0E0,
            pdfPreserveImageColors = true,
            fontSize = 21,
            themeId = "sepia",
        )

        val paper = saved.forEInk(mono)
        assertFalse(paper.darkMode)
        assertEquals(null, paper.textureId)
        assertEquals(0f, paper.textureAlpha)
        assertFalse(paper.pageTurnAnimationEnabled)
        assertFalse(paper.pdfPreserveImageColors)
        // Typography and theme identity are the reader's, not the panel's.
        assertEquals(21, paper.fontSize)
        assertEquals("sepia", paper.themeId)
        assertTextColorsAreGrey(paper)

        val ink = saved.forEInk(mono.copy(appearance = EInkAppearance.INK))
        assertTrue(ink.darkMode)

        val colorPanel = saved.forEInk(mono.copy(panel = EInkPanelType.COLOR))
        assertFalse(colorPanel.darkMode, "a colour panel still follows the paper/ink choice")
        assertEquals(0xFF1A1A1A, colorPanel.backgroundColorArgb)
        assertTrue(colorPanel.pdfPreserveImageColors)
        assertEquals(null, colorPanel.textureId, "textures never survive on e-ink")
        assertFalse(colorPanel.pageTurnAnimationEnabled)

        // The saved value is untouched, which is what makes switching the mode off exact.
        assertEquals(true, saved.darkMode)
        assertEquals("paper-grain", saved.textureId)
        assertEquals(0xFF1A1A1A, saved.backgroundColorArgb)
    }

    @Test
    fun `mapping already mapped settings changes nothing further`() {
        val saved = ReaderSettings(darkMode = true, backgroundColorArgb = 0xFF2E7D32, textColorArgb = 0xFFEEEEEE)
        val once = saved.forEInk(mono)
        assertEquals(once, once.forEInk(mono))
    }

    @Test
    fun `disabled profile returns the settings object unchanged`() {
        val saved = ReaderSettings(darkMode = true, textureId = "dust")
        assertEquals(saved, saved.forEInk(EInkDisplayProfile(enabled = false)))
    }

    @Test
    fun `e-ink document drops texture and marks the root for paper rules`() {
        val book = SharedEpubBook(
            id = "eink-book",
            fileName = "eink.epub",
            title = "E-ink",
            chapters = listOf(SharedEpubChapter("c1", "Chapter", "Paragraph", htmlContent = "<p>Hello</p>")),
        )
        val chunks = ReaderHtmlDocumentBuilder.verticalChapterChunks(book, chapterIndex = 0)
        val html = ReaderHtmlDocumentBuilder.verticalDocument(
            book = book,
            settings = ReaderSettings(readingMode = ReaderReadingMode.VERTICAL, textureId = "paper-grain"),
            renderedChapterRange = 0..0,
            virtualizedChapterChunks = mapOf(0 to chunks),
            eInk = true,
        )

        assertTrue(html.contains("reader-eink"))
        assertTrue(html.contains("filter: grayscale(1)"))
        assertTrue(html.contains("reader-highlight"))
        // The paper grain is a texture over the page; an e-ink panel would dither it.
        assertFalse(html.contains("paper-grain"))
        // Selection is an inverted solid block, not a translucent colour wash.
        assertTrue(html.contains("::selection"))
        assertTrue(html.contains("html.reader-eink .reader-highlight"))
        // Document-scoped, not content-wrapper scoped: a cover page is an <svg> outside any
        // reader-content wrapper, and a wrapper-scoped rule left it in full colour.
        assertTrue(html.contains("html.reader-eink svg"))
        assertTrue(html.contains("html.reader-eink img"))
    }

    @Test
    fun `the display profile is device-local and never reaches a stored or synced model`() {
        // The profile is a device fact: the same library must render colour on a phone and
        // grey on a panel, so it can never be written into a book, a setting or a snapshot.
        // A data class toString() lists every member, so this fails the day a syncable or
        // library-owned field (a book id, a snapshot key) is folded into the profile.
        val profileShape = EInkDisplayProfile(ghostRefreshIntervalPages = 5).toString().lowercase()
        assertFalse(profileShape.contains("sync"))
        assertFalse(profileShape.contains("library"))
        assertFalse(profileShape.contains("snapshot"))
        assertFalse(profileShape.contains("book"))
        // A saved appearance is the reader's, not the panel's: mapping is a paint-time view.
        val saved = ReaderSettings(backgroundColorArgb = 0xFFFFFCF5L, textColorArgb = 0xFF24231FL)
        val mapped = saved.forEInk(EInkDisplayProfile(enabled = true))
        assertEquals(0xFFFFFCF5L, saved.backgroundColorArgb)
        assertEquals(0xFF24231FL, saved.textColorArgb)
        assertTrue(mapped.backgroundColorArgb != saved.backgroundColorArgb || !EInkDisplayProfile(enabled = true).monochromeContent)
    }

    @Test
    fun `highlight fill is a flat level a step away from the page`() {
        // Never hue-derived: a saturated fill is a mid-tone that dithers on a 16-level panel.
        assertEquals("#DDDDDD", eInkHighlightCssColor(darkPage = false))
        assertEquals("#333333", eInkHighlightCssColor(darkPage = true))
        assertEquals(
            eInkHighlightCssColor(darkPage = true),
            ReaderSettings(darkMode = true).toDocumentAppearanceCss(null, eInk = true).highlight,
        )
        assertEquals(
            eInkHighlightCssColor(darkPage = false),
            ReaderSettings(darkMode = false).toDocumentAppearanceCss(null, eInk = true).highlight,
        )
    }

    @Test
    fun `profile edits persist so a relaunch restores the same display`() {
        var saved = EInkDisplayProfile()
        val controller = EInkDisplayController(persist = { profile -> saved = profile })

        controller.setEnabled(true)
        controller.setPanel(EInkPanelType.COLOR)
        controller.setAppearance(EInkAppearance.INK)

        assertEquals(EInkDisplayProfile(true, EInkPanelType.COLOR, EInkAppearance.INK), saved)
    }

    @Test
    fun `a repeated edit does not persist or notify again`() {
        var writes = 0
        val controller = EInkDisplayController(persist = { writes++ })
        controller.setEnabled(true)
        controller.setEnabled(true)
        assertEquals(1, writes)
    }

    @Test
    fun `the refresh cadence is a saved preference and survives a relaunch`() {
        // The cadence belongs to the reader, so it lives with the other settings and comes
        // back after a restart; availability is the device's and never is persisted.
        var saved = EInkDisplayProfile()
        val controller = EInkDisplayController(persist = { profile -> saved = profile })
        controller.setEnabled(true)
        controller.update { it.copy(ghostRefreshIntervalPages = 20) }

        assertEquals(20, saved.ghostRefreshIntervalPages)
        assertEquals(0, saved.ghostRefreshIntervalPages % 10)
        val relaunched = EInkDisplayController(saved)
        assertEquals(20, relaunched.profile.ghostRefreshIntervalPages)
        assertFalse(relaunched.fullRefreshAvailable)
    }

    @Test
    fun `motion scheme snaps every spatial and effects spec`() {
        val scheme = EInkMotionScheme
        val specs: List<FiniteAnimationSpec<*>> = listOf(
            scheme.defaultSpatialSpec<Float>(),
            scheme.fastSpatialSpec<Float>(),
            scheme.slowSpatialSpec<Float>(),
            scheme.defaultEffectsSpec<Float>(),
            scheme.fastEffectsSpec<Float>(),
            scheme.slowEffectsSpec<Float>(),
        )
        assertEquals(6, specs.size)
        // Every spec must be the instant one; a tween of any length would repaint the panel.
        for (spec in specs) assertTrue(spec is SnapSpec<*>, "$spec is not a snap")
    }

    @Test
    fun `motion policy turns off reader animation`() {
        val policy = ReaderMotionPolicy(reduceMotion = false, eInk = true)
        assertFalse(policy.animationsEnabled)
        assertFalse(policy.shouldAnimate(requested = true))
        assertEquals(0, policy.durationMillis(normalDurationMillis = 360))
        // Without the profile the reader keeps the user's own request.
        val normal = ReaderMotionPolicy(reduceMotion = false, eInk = false)
        assertTrue(normal.animationsEnabled)
        assertTrue(normal.shouldAnimate(requested = true))
    }

    @Test
    fun `image matrix removes every colour channel difference`() {
        val matrix = eInkImageColorMatrix()
        assertEquals(20, matrix.size)
        // Every output row must be the same luma weighting, so R, G and B collapse to one
        // neutral value; alpha passes through untouched.
        val lumaRow = matrix.take(3)
        assertEquals(listOf(0.2126f, 0.7152f, 0.0722f), lumaRow)
        for (row in 1..2) {
            assertEquals(lumaRow, matrix.drop(row * 5).take(3))
        }
        assertEquals(floatArrayOf(0f, 0f, 0f, 1f, 0f).toList(), matrix.drop(15))
    }

    @Test
    fun `full refresh fires on the interval and not between`() {
        assertTrue(shouldFullRefresh(turnedPages = 10, intervalPages = 10))
        assertTrue(shouldFullRefresh(turnedPages = 30, intervalPages = 10))
        assertFalse(shouldFullRefresh(turnedPages = 11, intervalPages = 10))
        // The first page turn must not be treated as a refresh: a reader that sits on one
        // page should never see a flash, and 0 % n == 0 would.
        assertFalse(shouldFullRefresh(turnedPages = 0, intervalPages = 10))
        assertFalse(shouldFullRefresh(turnedPages = 10, intervalPages = 0))
    }

    @Test
    fun `panel availability is published by the host and never saved`() {
        var saved = EInkDisplayProfile()
        val controller = EInkDisplayController(persist = { profile -> saved = profile })
        controller.setEnabled(true)
        // No driver in this build, so nothing offers a refresh and nothing is scheduled
        // however the reader has configured the cadence.
        assertFalse(controller.fullRefreshAvailable)
        controller.reportFullRefreshAvailability(true)
        assertTrue(controller.fullRefreshAvailable)
        assertEquals(0, saved.ghostRefreshIntervalPages)
    }

    @Test
    fun `a refresh request survives being raised twice before it is serviced`() {
        val controller = EInkDisplayController()
        assertEquals(0, controller.fullRefreshRequests)
        controller.requestFullRefresh()
        controller.requestFullRefresh()
        assertEquals(2, controller.fullRefreshRequests)
    }

    private fun assertTextColorsAreGrey(settings: ReaderSettings) {
        for (argb in listOfNotNull(settings.backgroundColorArgb, settings.textColorArgb)) {
            val r = ((argb shr 16) and 0xFF).toInt()
            val g = ((argb shr 8) and 0xFF).toInt()
            val b = (argb and 0xFF).toInt()
            assertTrue(r == g && g == b, "argb=$argb is not grey")
            assertEquals(0, r % 17, "argb=$argb is off the 16-level grid")
        }
    }

    private fun contrastRatio(a: Color, b: Color): Float {
        val la = a.luminance()
        val lb = b.luminance()
        val lighter = maxOf(la, lb)
        val darker = minOf(la, lb)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
