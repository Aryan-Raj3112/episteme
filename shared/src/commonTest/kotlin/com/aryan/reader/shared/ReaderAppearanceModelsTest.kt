package com.aryan.reader.shared

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.aryan.reader.shared.pdf.PdfInkTool
import com.aryan.reader.shared.pdf.SharedPdfAndroidHighlightColors
import com.aryan.reader.shared.pdf.SharedPdfAnnotationDefaults
import com.aryan.reader.shared.pdf.SharedPdfHighlighterPalette
import com.aryan.reader.shared.reader.ReaderPageSpreadMode
import com.aryan.reader.shared.reader.ReaderReadingMode
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.readerWebFontCss
import com.aryan.reader.shared.reader.SharedReaderTextAlign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReaderAppearanceModelsTest {
    @Test
    fun `epub page info visibility and reserved space match Android`() {
        assertTrue(shouldShowEpubPageInfoBar(PageInfoMode.DEFAULT, showReaderChrome = false))
        assertFalse(shouldShowEpubPageInfoBar(PageInfoMode.SYNC, showReaderChrome = false))
        assertTrue(shouldShowEpubPageInfoBar(PageInfoMode.SYNC, showReaderChrome = true))
        assertFalse(shouldShowEpubPageInfoBar(PageInfoMode.HIDDEN, showReaderChrome = true))
        assertTrue(shouldReserveEpubPageInfoBarSpace(PageInfoMode.DEFAULT, false, false))
        assertFalse(shouldReserveEpubPageInfoBarSpace(PageInfoMode.SYNC, true, false))
        assertFalse(shouldReserveEpubPageInfoBarSpace(PageInfoMode.DEFAULT, true, true))
    }

    @Test
    fun `webview bottom reserve covers the full page info bar height`() {
        // iOS chrome-hidden bar grows a bottom safe pad: the WebView must reserve
        // content row + pad, otherwise the page shows through below the bar.
        assertEquals(
            51.dp,
            pageInfoBarBottomReserve(PageInfoPosition.BOTTOM, PageInfoMode.DEFAULT, false, true, 25.dp, 26.dp)
        )
        // Android benchmark (no safe pad) reserves exactly the content row.
        assertEquals(
            25.dp,
            pageInfoBarBottomReserve(PageInfoPosition.BOTTOM, PageInfoMode.DEFAULT, false, true, 25.dp, 0.dp)
        )
        assertEquals(
            0.dp,
            pageInfoBarBottomReserve(PageInfoPosition.TOP, PageInfoMode.DEFAULT, false, true, 25.dp, 26.dp)
        )
        assertEquals(
            0.dp,
            pageInfoBarBottomReserve(PageInfoPosition.BOTTOM, PageInfoMode.HIDDEN, false, true, 25.dp, 0.dp)
        )
        assertEquals(
            0.dp,
            pageInfoBarBottomReserve(PageInfoPosition.BOTTOM, PageInfoMode.SYNC, true, true, 25.dp, 0.dp)
        )
        assertEquals(
            0.dp,
            pageInfoBarBottomReserve(PageInfoPosition.BOTTOM, PageInfoMode.DEFAULT, false, false, 25.dp, 26.dp)
        )
    }

    @Test
    fun `paginated top reserve includes the tab strip independently of chrome`() {
        // Toolbar 55 + strip 48 - page margin 16 + 4dp clearance = 91dp.
        assertEquals(
            91.dp,
            epubPaginatedTopReserve(
                pageInfoReserveTop = 0.dp,
                verticalMargin = 16.dp,
                tabStripVisible = true
            )
        )
        assertEquals(
            132.dp,
            epubPaginatedTopReserve(
                pageInfoReserveTop = 25.dp,
                verticalMargin = 0.dp,
                tabStripVisible = true
            )
        )
        // Without tabs only the toolbar overlays the page.
        assertEquals(
            68.dp,
            epubPaginatedTopReserve(
                pageInfoReserveTop = 25.dp,
                verticalMargin = 16.dp,
                tabStripVisible = false
            )
        )
    }

    @Test
    fun `epub format stepping and font weights match Android`() {
        assertEquals(0.5f, stepEpubFormatValue(0.49f, 0.01f, -0.1f, 0.5f, 100f))
        assertEquals(-0.1f, stepEpubFormatValue(-0.1f, -0.01f, -0.1f, 0.5f, 100f))
        assertEquals(500, nextEpubFontWeight(0))
        assertEquals(600, nextEpubFontWeight(500))
        assertEquals(1000, nextEpubFontWeight(1000))
        assertEquals(0, previousEpubFontWeight(100))
        assertEquals(500, previousEpubFontWeight(600))
    }

    @Test
    fun `mobile native reader maps selectable font families`() {
        assertEquals(FontFamily.Serif, ReaderSettings(fontFamily = "Merriweather").toSharedReaderFontFamily())
        assertEquals(FontFamily.Serif, ReaderSettings(fontFamily = "Lora").toSharedReaderFontFamily())
        assertEquals(FontFamily.SansSerif, ReaderSettings(fontFamily = "Lato").toSharedReaderFontFamily())
        assertEquals(FontFamily.SansSerif, ReaderSettings(fontFamily = "Lexend").toSharedReaderFontFamily())
        assertEquals(FontFamily.Monospace, ReaderSettings(fontFamily = "Roboto Mono").toSharedReaderFontFamily())
        assertEquals(FontFamily.Default, ReaderSettings(fontFamily = "Original").toSharedReaderFontFamily())
    }

    @Test
    fun `webview font css matches native mapping for concrete family names`() {
        // Regression: the sheet stores "Lora"/"Merriweather"/... while
        // FormatSettings maps to "Serif"/"Sans"/"Mono". readerFontFamilyCss
        // only matched the canonical names, so Original->Lora stayed on
        // system-ui in the WebView while the native preview changed.
        // source = null exercises the no-file fallback identically on every
        // platform; a platform that can supply the bundled face uses
        // 'ReaderBundledFont' instead (see ReaderWebFontCssTest).
        fun family(fontFamily: String) = ReaderSettings(fontFamily = fontFamily)
            .readerWebFontCss(source = null)
            .familyCss
        val serif = family("Serif")
        assertEquals(serif, family("Merriweather"))
        assertEquals(serif, family("Lora"))
        val sans = family("Sans")
        assertEquals(sans, family("Lato"))
        assertEquals(sans, family("Lexend"))
        val mono = family("Mono")
        assertEquals(mono, family("Roboto Mono"))
        val default = family("Default")
        assertEquals(default, family("Original"))
        assertTrue(serif.contains("Georgia"))
        assertTrue(sans.contains("Inter"))
        assertTrue(mono.contains("Roboto Mono"))
        assertTrue(default.contains("system-ui"))
        assertTrue(serif != default)
    }

    @Test
    fun `default and explicit left alignment remain distinct in shared settings`() {
        assertEquals(SharedReaderTextAlign.START, ReaderTextAlign.DEFAULT.toSharedReaderTextAlign())
        assertEquals(SharedReaderTextAlign.LEFT, ReaderTextAlign.LEFT.toSharedReaderTextAlign())
    }

    @Test
    fun `reader format replacement preserves navigation and visual settings`() {
        val base = ReaderSettings(
            fontSize = 18,
            readingMode = ReaderReadingMode.PAGINATED,
            rightToLeftPagination = true,
            themeId = "sepia",
            systemUiMode = SystemUiMode.HIDDEN
        )
        val format = ReaderSettings(
            fontSize = 26,
            lineSpacing = 2f,
            textAlign = SharedReaderTextAlign.LEFT,
            fontFamily = "Lora",
            readingMode = ReaderReadingMode.VERTICAL,
            themeId = "dark"
        )

        val result = base.withReaderFormatFrom(format)

        assertEquals(26, result.fontSize)
        assertEquals(SharedReaderTextAlign.LEFT, result.textAlign)
        assertEquals("Lora", result.fontFamily)
        assertEquals(ReaderReadingMode.PAGINATED, result.readingMode)
        assertTrue(result.rightToLeftPagination)
        assertEquals("sepia", result.themeId)
        assertEquals(SystemUiMode.HIDDEN, result.systemUiMode)
    }

    @Test
    fun `reader theme replacement preserves format and visual settings`() {
        val base = ReaderSettings(
            fontSize = 26,
            fontFamily = "Lora",
            textAlign = SharedReaderTextAlign.LEFT,
            readingMode = ReaderReadingMode.PAGINATED,
            themeId = "sepia",
            textureAlpha = 0.3f,
        )
        val theme = ReaderSettings(
            fontSize = 12,
            fontFamily = "Mono",
            textAlign = SharedReaderTextAlign.RIGHT,
            themeId = "dark",
            textureAlpha = 0.8f,
            darkMode = true,
            backgroundColorArgb = 1L,
            textColorArgb = 2L,
        )

        val result = base.withReaderThemeFrom(theme)

        assertEquals(26, result.fontSize)
        assertEquals("Lora", result.fontFamily)
        assertEquals(SharedReaderTextAlign.LEFT, result.textAlign)
        assertEquals(ReaderReadingMode.PAGINATED, result.readingMode)
        assertEquals("dark", result.themeId)
        assertEquals(0.8f, result.textureAlpha)
        assertTrue(result.darkMode)
        assertEquals(1L, result.backgroundColorArgb)
        assertEquals(2L, result.textColorArgb)
    }


    @Test
    fun `pdf built in themes include android pdf defaults and textured presets`() {
        assertEquals("no_theme", BuiltInPdfReaderThemes.first().id)
        assertNotNull(BuiltInPdfReaderThemes.firstOrNull { it.id == "reverse" })

        val texturedThemeIds = BuiltInPdfReaderThemes
            .filter { it.textureId != null }
            .mapTo(mutableSetOf()) { it.id }

        assertEquals(
            setOf(
                "pdf_natural_white_texture",
                "pdf_retina_texture",
                "pdf_veneer_texture",
                "pdf_grey_wash_texture",
                "pdf_fabric_texture",
                "pdf_retro_texture"
            ),
            texturedThemeIds
        )
    }

    @Test
    fun `pdf and epub built in themes share the standard reader palette`() {
        data class ThemeToken(
            val name: String,
            val backgroundArgb: Int,
            val textArgb: Int,
            val isDark: Boolean,
            val textureId: String?
        )

        val epubPalette = BuiltInReaderThemes
            .drop(1)
            .map { theme ->
                ThemeToken(
                    name = theme.name,
                    backgroundArgb = theme.backgroundColor.toArgb(),
                    textArgb = theme.textColor.toArgb(),
                    isDark = theme.isDark,
                    textureId = theme.textureId
                )
            }
        val pdfPalette = BuiltInPdfReaderThemes
            .drop(2)
            .map { theme ->
                ThemeToken(
                    name = theme.name,
                    backgroundArgb = theme.backgroundColor.toArgb(),
                    textArgb = theme.textColor.toArgb(),
                    isDark = theme.isDark,
                    textureId = theme.textureId
                )
            }

        assertEquals(epubPalette, pdfPalette)
    }

    @Test
    fun `pdf highlighter defaults follow android pdf highlight slots`() {
        val expectedPdfColors = SharedPdfAndroidHighlightColors.palette.take(5)

        assertEquals(5, SharedPdfHighlighterPalette.MaxColors)
        assertEquals(expectedPdfColors, SharedPdfHighlighterPalette.defaultColors)
        assertEquals(expectedPdfColors[0], SharedPdfAnnotationDefaults.configFor(PdfInkTool.HIGHLIGHTER).colorArgb)
        assertEquals(expectedPdfColors[1], SharedPdfAnnotationDefaults.configFor(PdfInkTool.HIGHLIGHTER_ROUND).colorArgb)

        val custom = SharedPdfHighlighterPalette(
            colors = expectedPdfColors + listOf(0xFFFF00FF.toInt())
        ).sanitized()
        assertEquals(5, custom.colors.size)
        assertEquals(expectedPdfColors, custom.colors)
    }

    @Test
    fun `custom reader themes keep android persisted shape`() {
        val first = ReaderTheme(
            id = "custom",
            name = "Custom",
            backgroundColor = Color(0xFFF5F5F5),
            textColor = Color(0xFF111111),
            isDark = false,
            isCustom = true
        )
        val replacement = first.copy(name = "Replacement")
        val builtIn = BuiltInReaderThemes.first().copy(isCustom = false)

        assertEquals(listOf(replacement), listOf(first, builtIn, replacement).sanitizeCustomReaderThemes())
    }

    @Test
    fun `reader theme resolution includes valid custom themes and falls back safely`() {
        val fallback = BuiltInPdfReaderThemes.first()
        val custom = ReaderTheme(
            id = "custom_pdf",
            name = "Custom PDF",
            backgroundColor = Color(0xFF102030),
            textColor = Color(0xFFF0E0D0),
            isDark = true,
            isCustom = true,
        )
        val invalid = custom.copy(id = "invalid", isCustom = false)

        assertEquals(custom, resolveReaderTheme(custom.id, BuiltInPdfReaderThemes, listOf(custom)))
        assertEquals(fallback, resolveReaderTheme(invalid.id, BuiltInPdfReaderThemes, listOf(invalid)))
        assertEquals(fallback, resolveReaderTheme("missing", BuiltInPdfReaderThemes, listOf(custom)))
    }

    @Test
    fun `reader textures expose shared desktop resource paths`() {
        assertTrue(ReaderTexture.entries.all { it.assetPath.startsWith("textures/") })
        assertEquals("textures/ep_naturalwhite.webp", ReaderTexture.NATURAL_WHITE.assetPath)
        assertEquals("textures/texture_paper.png", ReaderTexture.PAPER.assetPath)
    }

    @Test
    fun `file texture display names use imported file names`() {
        assertEquals("custom-paper", readerTextureDisplayName("${ReaderTextureFilePrefix}C:\\textures\\custom-paper.png"))
    }

    @Test
    fun `reader texture helpers normalize extensions and resolve mime types`() {
        assertEquals("jpg", normalizeReaderTextureExtension("JPEG"))
        assertEquals("webp", normalizeReaderTextureExtension(" webp "))
        assertNull(normalizeReaderTextureExtension("svg"))

        assertEquals("image/jpeg", readerTextureMimeTypeForExtension("jpg"))
        assertEquals("image/webp", readerTextureMimeTypeForExtension("webp"))
        assertEquals("image/png", readerTextureMimeTypeForExtension("unknown"))
    }

    @Test
    fun `pdf textured theme maps into reader settings`() {
        val theme = BuiltInPdfReaderThemes.first { it.id == "pdf_fabric_texture" }
        val settings = theme.toReaderSettings()

        assertEquals("pdf_fabric_texture", settings.themeId)
        assertEquals(ReaderTexture.CLASSY_FABRIC.id, settings.textureId)
        assertTrue(settings.darkMode)
        assertEquals(theme.backgroundColor.toArgb().toLong(), settings.backgroundColorArgb)
        assertEquals(theme.textColor.toArgb().toLong(), settings.textColorArgb)
    }

    @Test
    fun `reset reader format settings keeps reader mode and appearance choices`() {
        val settings = ReaderSettings(
            fontSize = 26,
            lineSpacing = 2.0f,
            margin = 96,
            horizontalMargin = 128,
            verticalMargin = 72,
            textAlign = SharedReaderTextAlign.RIGHT,
            pageWidth = 1040,
            fontFamily = "Imported",
            customFontPath = "C:\\fonts\\Imported.ttf",
            paragraphSpacing = 2.2f,
            imageScale = 1.8f,
            readingMode = ReaderReadingMode.PAGINATED,
            pageSpreadMode = ReaderPageSpreadMode.TWO_PAGE,
            themeId = "sepia",
            textureId = ReaderTexture.PAPER.id,
            textureAlpha = 0.35f,
            darkMode = true,
            backgroundColorArgb = 0xFF101010,
            textColorArgb = 0xFFEAEAEA
        )

        val reset = settings.resetReaderFormatSettings()
        val defaults = ReaderSettings()

        assertEquals(defaults.fontSize, reset.fontSize)
        assertEquals(defaults.lineSpacing, reset.lineSpacing)
        assertEquals(defaults.margin, reset.margin)
        assertEquals(defaults.horizontalMargin, reset.horizontalMargin)
        assertEquals(defaults.verticalMargin, reset.verticalMargin)
        assertEquals(defaults.textAlign, reset.textAlign)
        assertEquals(defaults.pageWidth, reset.pageWidth)
        assertEquals(defaults.fontFamily, reset.fontFamily)
        assertEquals(defaults.customFontPath, reset.customFontPath)
        assertEquals(defaults.paragraphSpacing, reset.paragraphSpacing)
        assertEquals(defaults.imageScale, reset.imageScale)

        assertEquals(ReaderReadingMode.PAGINATED, reset.readingMode)
        assertEquals(ReaderPageSpreadMode.TWO_PAGE, reset.pageSpreadMode)
        assertEquals("sepia", reset.themeId)
        assertEquals(ReaderTexture.PAPER.id, reset.textureId)
        assertEquals(0.35f, reset.textureAlpha)
        assertEquals(true, reset.darkMode)
        assertEquals(0xFF101010, reset.backgroundColorArgb)
        assertEquals(0xFFEAEAEA, reset.textColorArgb)
    }

    @Test
    fun `axis margin updates keep the opposite axis fixed`() {
        val defaultSettings = ReaderSettings()

        val horizontalOnly = defaultSettings.withHorizontalReaderMargin(96)
        assertEquals(96, horizontalOnly.resolvedHorizontalMargin)
        assertEquals(defaultSettings.resolvedVerticalMargin, horizontalOnly.resolvedVerticalMargin)
        assertEquals(96, horizontalOnly.margin)
        assertEquals(defaultSettings.resolvedVerticalMargin, horizontalOnly.verticalMargin)

        val verticalOnly = horizontalOnly.withVerticalReaderMargin(24)
        assertEquals(96, verticalOnly.resolvedHorizontalMargin)
        assertEquals(24, verticalOnly.resolvedVerticalMargin)
        assertEquals(96, verticalOnly.margin)
        assertEquals(96, verticalOnly.horizontalMargin)
    }

    @Test
    fun `page width format control is only shown for paginated mode`() {
        assertEquals(
            false,
            ReaderSettings(readingMode = ReaderReadingMode.VERTICAL).shouldShowPageWidthFormatControl()
        )
        assertEquals(
            true,
            ReaderSettings(readingMode = ReaderReadingMode.PAGINATED).shouldShowPageWidthFormatControl()
        )
    }
}
