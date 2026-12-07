package com.aryan.reader.paginatedreader

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.aryan.reader.shared.reader.ReaderTypographyLayer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ContentStylingPoliciesTest {
    @Test
    fun thePublicationLeadingSurvivesAFontSizeChange() {
        // The parser runs at the reader's live size, so a block's own size is the size it is
        // read at; the reader base leading is Episteme's fallback, not the book's.
        val readerBase = TextStyle(fontSize = 24.sp, lineHeight = 24.sp * 1.45f)
        fun paragraphOf(size: TextUnit, declared: TextUnit?, inherited: TextUnit = TextUnit.Unspecified) =
            CssStyle(
                fontSize = size,
                paragraphStyle = ParagraphStyle(lineHeight = declared ?: TextUnit.Unspecified)
            ).withPublicationLineHeight(inheritedLineHeight = inherited, fontSize = size)

        // The book's own 1.5 sets the leading, at the size the block is actually read at —
        // not the reader's 1.45 base, which is what used to squash the lines.
        assertEquals(
            24.sp * 1.5f,
            resolveReaderParagraphStyle(
                baseTextStyle = readerBase,
                cssStyle = paragraphOf(size = 24.sp, declared = 1.5.em),
                isParagraph = true,
                typography = ReaderParagraphTypography()
            ).lineHeight
        )

        // A heading's own `line-height: 1.2` is a ratio to the heading, so a 64.8sp heading
        // gets 77.8sp lines — not 1.2 of the body size, which would collide its wraps.
        assertEquals(
            64.8.sp * 1.2f,
            resolveReaderParagraphStyle(
                baseTextStyle = readerBase.copy(lineHeight = 120.sp),
                cssStyle = paragraphOf(size = 64.8.sp, declared = 1.2.em, inherited = 1.5.em),
                isParagraph = false,
                typography = ReaderParagraphTypography(headingScale = 2.7f)
            ).lineHeight
        )

        // A block that declares nothing inherits the body's ratio, as CSS does.
        assertEquals(
            24.sp * 1.5f,
            resolveReaderParagraphStyle(
                baseTextStyle = readerBase,
                cssStyle = paragraphOf(size = 24.sp, declared = null, inherited = 1.5.em),
                isParagraph = true,
                typography = ReaderParagraphTypography()
            ).lineHeight
        )

        // A book that declares no line-height at all still gets the reader's leading, rather
        // than collapsing onto the empty value the CSS merge would hand over.
        val untouched = CssStyle(fontSize = 18.sp)
            .withPublicationLineHeight(inheritedLineHeight = TextUnit.Unspecified, fontSize = 18.sp)
        assertEquals(
            24.sp * 1.45f,
            resolveReaderParagraphStyle(
                baseTextStyle = readerBase,
                cssStyle = untouched,
                isParagraph = true,
                typography = ReaderParagraphTypography()
            ).lineHeight
        )
    }

    @Test
    fun paragraphAndFontPoliciesMatchAndroidPrecedence() {
        val paragraph = resolveReaderParagraphStyle(
            baseTextStyle = TextStyle(fontSize = 10.sp, lineHeight = 12.sp),
            cssStyle = CssStyle(
                paragraphStyle = ParagraphStyle(
                    textAlign = TextAlign.Justify,
                    textDirection = TextDirection.Unspecified,
                    lineHeight = 12.sp
                ),
                hyphens = "auto",
                // The ratio the parser records, which is what marks this as the book's own.
                blockStyle = BlockStyle(publicationLineHeight = 12.sp)
            ),
            isParagraph = true,
            typography = ReaderParagraphTypography()
        )
        assertEquals(TextAlign.Left, paragraph.textAlign)
        assertEquals(TextDirection.ContentOrLtr, paragraph.textDirection)
        // Publication line-height wins unless the reader explicitly overrides it.
        assertEquals(12.sp, paragraph.lineHeight)
        // The recorded ratio is what lands, never the raw CSS value: a longhand `1.5em`
        // resolves against the size the block is read at (12sp here, not the base's 40sp).
        assertEquals(
            18.sp,
            resolveReaderParagraphStyle(
                baseTextStyle = TextStyle(fontSize = 12.sp, lineHeight = 40.sp),
                cssStyle = CssStyle(
                    fontSize = 12.sp,
                    blockStyle = BlockStyle(publicationLineHeight = 1.5.em)
                ),
                isParagraph = true,
                typography = ReaderParagraphTypography()
            ).lineHeight
        )
        assertEquals(Hyphens.Auto, paragraph.hyphens)
        assertEquals(LineBreak.Simple, paragraph.lineBreak)

        // A reader who moved the leading slider replaces the publication's.
        val overriddenParagraph = resolveReaderParagraphStyle(
            baseTextStyle = TextStyle(lineHeight = 20.sp),
            cssStyle = CssStyle(
                paragraphStyle = ParagraphStyle(
                    textAlign = TextAlign.Justify,
                    textDirection = TextDirection.Unspecified,
                    lineHeight = 12.sp
                ),
                hyphens = "auto"
            ),
            isParagraph = true,
            typography = ReaderParagraphTypography(forcesLineHeight = true, lineHeight = 20.sp)
        )
        assertEquals(20.sp, overriddenParagraph.lineHeight)

        // The reader's own leading is that one value, whatever base style it is measured
        // through: a book that declares no line-height still reads with the reader's.
        val undeclaredLineHeight = resolveReaderParagraphStyle(
            baseTextStyle = TextStyle(lineHeight = 20.sp),
            cssStyle = CssStyle(),
            isParagraph = true,
            typography = ReaderParagraphTypography(forcesLineHeight = true, lineHeight = 20.sp)
        )
        assertEquals(20.sp, undeclaredLineHeight.lineHeight)

        assertEquals(FontFamily.Monospace, resolveReaderBlockFontFamily(FontFamily.Monospace, FontFamily.Serif))
        assertEquals(FontFamily.Serif, resolveReaderBlockFontFamily(FontFamily.SansSerif, FontFamily.Serif))
        assertEquals(FontFamily.SansSerif, resolveReaderBlockFontFamily(FontFamily.SansSerif, FontFamily.Default))
        assertEquals(null, resolveReaderSpanFontFamily(null, FontFamily.Default))
        assertEquals(BaselineShift.Subscript, readerBaselineShift("sub"))
        assertEquals(BaselineShift.Superscript, readerBaselineShift("sup"))
        assertEquals(null, readerBaselineShift("span"))
        // A drop cap hangs from the baseline through a length `vertical-align`;
        // keyword-only support left it flat on the first line. The length is a
        // share of the line box, which is the run's own font size, so it carries
        // over to Compose's own font-size-relative shift unchanged.
        assertEquals(BaselineShift(-0.12f), readerBaselineShift("span", "-0.12em"))
        assertEquals(BaselineShift(0.4f), readerBaselineShift("span", "0.4em"))
        assertEquals(BaselineShift(0.4f), readerBaselineShift("span", "40%"))
        assertEquals(null, readerBaselineShift("span", "0em"))
        // `<sub>` wins over a line-length `vertical-align` on the same run.
        assertEquals(BaselineShift.Subscript, readerBaselineShift("sub", "-0.12em"))
        assertEquals(null, readerBaselineShift("span", "baseline"))
        assertEquals(null, readerBaselineShift("span", "middle"))
        assertEquals(null, readerBaselineShift("span", "inherit"))
    }
}
