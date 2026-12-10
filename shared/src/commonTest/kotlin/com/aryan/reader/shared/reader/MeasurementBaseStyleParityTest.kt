package com.aryan.reader.shared.reader

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.aryan.reader.paginatedreader.CssStyle
import com.aryan.reader.paginatedreader.SemanticParagraph
import com.aryan.reader.shared.AndroidEpubFormatBenchmark
import com.aryan.reader.shared.SharedNativePaginationBaseFontSizeSp
import com.aryan.reader.shared.SharedNativePaginationNormalLineHeightMultiplier
import com.aryan.reader.shared.sharedNativeFontSizeSp
import com.aryan.reader.shared.sharedNativeParagraphGapMultiplier
import com.aryan.reader.shared.sharedPaginationBaseLineHeightSp
import com.aryan.reader.shared.sharedPaginationLineHeightMultiplier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Android-parity guards for the shared measured paginator (iOS paginated
 * EPUB path): measurement must use the same text metrics as rendering, and
 * both must match the Android benchmark (`PaginatedReader.layoutTextStyle`).
 */
class MeasurementBaseStyleParityTest {

    @Test
    fun `measurement paragraph style uses android simple line breaking`() {
        val paragraph = SemanticParagraph(
            text = "Breaking parity",
            spans = emptyList(),
            style = CssStyle(),
            elementId = null,
            cfi = null,
            startCharOffsetInSource = 0,
            blockIndex = 1
        )

        assertEquals(
            LineBreak.Simple,
            paragraph.toMeasurementParagraphStyleForPagination(TextAlign.Start).lineBreak
        )
    }

    @Test
    fun `measurement base style carries user spacing weight and android breaking`() {
        val base = measurementBaseStyle(
            settings = ReaderSettings(
                fontSize = 20,
                lineSpacing = 1.5f,
                fontWeight = 600,
                letterSpacing = 0.04f,
                readingMode = ReaderReadingMode.PAGINATED
            ),
            fontFamily = FontFamily.Serif
        )

        // Native base: stored 20 measures as Android's 16sp bodyLarge scaled by the
        // 20/18 slider position, not as 20sp.
        val native20 = SharedNativePaginationBaseFontSizeSp * (20f / AndroidEpubFormatBenchmark.baseFontSizeSp)
        assertEquals(native20.sp, base.fontSize)
        // Native pagination leading: 1.5x stores as the slider position, not the CSS
        // value, exactly as Android's Compose pagination renders it.
        assertEquals(
            native20 * sharedPaginationLineHeightMultiplier(1.5f),
            base.lineHeight.value,
            0.0001f
        )
        assertEquals(FontFamily.Serif, base.fontFamily)
        assertEquals(FontWeight(600), base.fontWeight)
        assertEquals(0.04f.em, base.letterSpacing)
        assertEquals(LineBreak.Simple, base.lineBreak)
    }

    @Test
    fun `measurement base style uses android normal pagination leading at the default spacing`() {
        // Stored 1.45 (the reader's normal CSS line height) must measure as the 1.2x
        // Compose multiplier Android's native pagination draws with, or shared
        // pagination fits about a fifth fewer lines per page than Android.
        // The size base is Android's 16sp bodyLarge: stored 20 -> 16 * (20/18).
        val native20 = SharedNativePaginationBaseFontSizeSp * (20f / AndroidEpubFormatBenchmark.baseFontSizeSp)
        val base = measurementBaseStyle(
            settings = ReaderSettings(fontSize = 20, readingMode = ReaderReadingMode.PAGINATED),
            fontFamily = FontFamily.Default
        )

        assertEquals((native20 * SharedNativePaginationNormalLineHeightMultiplier).sp, base.lineHeight)
        assertEquals(native20 * SharedNativePaginationNormalLineHeightMultiplier, base.lineHeight.value, 0.0001f)
        // The same base leading feeds the fallbacks measurement and rendering use
        // when a block's own style carries no line height.
        val scaled = ReaderSettings(fontSize = 36, readingMode = ReaderReadingMode.PAGINATED)
        val native36 = SharedNativePaginationBaseFontSizeSp * (36f / AndroidEpubFormatBenchmark.baseFontSizeSp)
        assertEquals(native36 * 1.2f, scaled.sharedPaginationBaseLineHeightSp(), 0.0001f)
    }

    @Test
    fun `measurement base style defaults to no weight and zero spacing`() {
        val base = measurementBaseStyle(
            settings = ReaderSettings(readingMode = ReaderReadingMode.PAGINATED),
            fontFamily = FontFamily.Default
        )

        assertEquals(null, base.fontWeight)
        assertEquals(0f.em, base.letterSpacing)
        assertEquals(LineBreak.Simple, base.lineBreak)
    }


    @Test
    fun `the publication is measured as written and only the readers own choices layer on top`() {
        val untouched = ReaderSettings(
            fontSize = 24,
            readingMode = ReaderReadingMode.PAGINATED
        )
        val neutral = measurementBaseStyle(untouched, FontFamily.Default)

        // The reader's font size is the base every published `em` resolves against, so the
        // book's own sizes scale instead of being replaced; nothing else is asserted.
        assertEquals(untouched.sharedNativeFontSizeSp().sp, neutral.fontSize)
        assertEquals(null, neutral.fontWeight)
        assertEquals(0f.em, neutral.letterSpacing)
        assertEquals(LineBreak.Simple, neutral.lineBreak)
        // Every decision is neutral, so the layer carries nothing the renderer would
        // apply over the publication's own rules.
        assertEquals(ReaderTypographyLayer(), untouched.readerTypographyLayer())
        // With nothing chosen, the book's own paragraph spacing stands untouched.
        assertEquals(1f, untouched.sharedNativeParagraphGapMultiplier())
        // ...and its own leading is what the book gets, not a replacement for it.
        assertEquals(
            untouched.sharedPaginationBaseLineHeightSp().sp,
            neutral.lineHeight,
            "the base leading is the fallback a book with no leading of its own is measured in"
        )

        val customized = untouched.copy(
            lineSpacing = 1.2f,
            paragraphSpacing = 2.0f,
            fontWeight = 600,
            letterSpacing = 0.05f
        )
        val layered = measurementBaseStyle(customized, FontFamily.Default)

        // A reader that did choose keeps its choices, and they ride on top of the base
        // size rather than replacing it.
        assertEquals(customized.sharedNativeFontSizeSp().sp, layered.fontSize)
        assertEquals(FontWeight.SemiBold, layered.fontWeight)
        assertEquals(0.05f.em, layered.letterSpacing)
        assertTrue(customized.readerTypographyLayer().forcesReaderLineHeight)
        assertEquals(2.0f, customized.sharedNativeParagraphGapMultiplier())
    }

    @Test
    fun `typographic overrides are empty until the reader leaves a neutral value`() {
        val neutral = ReaderSettings(fontSize = SharedNativePaginationBaseFontSizeSp.toInt())
        assertEquals(ReaderTypographicOverrides(), neutral.readerTypographicOverrides())
        assertEquals(null, neutral.readerFontFamilyOverride())

        // Each control is independent: moving one leaves every other preference empty.
        assertEquals(
            ReaderTypographicOverrides(lineSpacing = 1.9f),
            neutral.copy(lineSpacing = 1.9f).readerTypographicOverrides()
        )
        assertEquals(
            ReaderTypographicOverrides(paragraphSpacing = 2.5f),
            neutral.copy(paragraphSpacing = 2.5f).readerTypographicOverrides()
        )
        assertEquals(
            ReaderTypographicOverrides(textAlign = SharedReaderTextAlign.JUSTIFY),
            neutral.copy(textAlign = SharedReaderTextAlign.JUSTIFY).readerTypographicOverrides()
        )
        assertEquals(
            ReaderTypographicOverrides(fontWeight = 700),
            neutral.copy(fontWeight = 700).readerTypographicOverrides()
        )
        assertEquals(
            ReaderTypographicOverrides(letterSpacing = -0.02f),
            neutral.copy(letterSpacing = -0.02f).readerTypographicOverrides()
        )
        assertEquals(
            ReaderTypographicOverrides(imageScale = 1.6f),
            neutral.copy(imageScale = 1.6f).readerTypographicOverrides()
        )

        // "Original" is the book's own face, so it is not a choice; a named or custom font is.
        assertEquals(null, neutral.copy(fontFamily = "Original").readerFontFamilyOverride())
        assertEquals("Lora", neutral.copy(fontFamily = "Lora").readerTypographyLayer().fontFamily)
        assertEquals("Lora", neutral.copy(fontFamily = "Lora").readerTypographicOverrides().fontFamily)
    }

    @Test
    fun `measurement keeps android justify downgrade unless explicitly forced`() {
        val paragraph = SemanticParagraph(
            text = "Justified paragraph",
            spans = emptyList(),
            style = CssStyle(
                paragraphStyle = androidx.compose.ui.text.ParagraphStyle(
                    textAlign = TextAlign.Justify
                )
            ),
            elementId = null,
            cfi = null,
            startCharOffsetInSource = 0,
            blockIndex = 1
        )

        assertEquals(
            TextAlign.Left,
            paragraph.toMeasurementParagraphStyleForPagination(TextAlign.Start).textAlign
        )
        assertEquals(
            TextAlign.Justify,
            paragraph.toMeasurementParagraphStyleForPagination(TextAlign.Justify).textAlign
        )
    }
}
