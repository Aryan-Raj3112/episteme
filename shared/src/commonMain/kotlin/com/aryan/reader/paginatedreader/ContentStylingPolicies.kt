package com.aryan.reader.paginatedreader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isUnspecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.isSpecified
import com.aryan.reader.shared.reader.resolvePaginatedReaderTextAlign
import com.aryan.reader.shared.ui.sharedNativeBaselineShift

/**
 * The paragraph style a block is laid out with.
 *
 * The publication is the baseline: [cssStyle] carries its alignment, leading and indent,
 * and [typography] holds the reader's choices, which arrive unspecified when it has not
 * made one. See [ReaderTypographicOverrides].
 */
/** The reader's choices for a paragraph, already resolved to their "chosen or nothing" form. */
data class ReaderParagraphTypography(
    val textAlign: TextAlign? = null,
    val forcesLineHeight: Boolean = false,
    /**
     * The leading the reader chose, when [forcesLineHeight]; the style measured and
     * laid out with. Null leaves the publication's own `line-height` standing.
     */
    val lineHeight: TextUnit? = null,
    /**
     * How much larger this block is than the body text, when it is a heading. A body
     * `line-height` that a heading *inherits* scales with the heading, exactly as the
     * fallback leading does, so wrapping header lines never collide.
     */
    val headingScale: Float = 1f
)

/**
 * The leading a paragraph is finally set in: the reader's when it chose one, else the
 * publication's, else the reader's base leading as the fallback for a book that declares
 * none.
 *
 * Measurement and rendering both call this, which is what keeps a page measured with one
 * leading from being drawn with another.
 */
fun resolveReaderLineHeight(
    publicationLineHeight: TextUnit,
    readerLineHeight: TextUnit?,
    fallbackLineHeight: TextUnit
): TextUnit = readerLineHeight.orPublication(publicationLineHeight, fallbackLineHeight)

private fun TextUnit?.orPublication(publication: TextUnit, fallback: TextUnit): TextUnit = when {
    this?.isSpecified == true -> this
    publication.isSpecified -> publication
    else -> fallback
}

/** [resolveReaderParagraphStyle] over the reader's choices as one layer. */
fun resolveReaderParagraphStyle(
    baseTextStyle: TextStyle,
    cssStyle: CssStyle,
    isParagraph: Boolean,
    typography: ReaderParagraphTypography
): ParagraphStyle {
    val userTextAlign = typography.textAlign
    val honorUserLineHeight = typography.forcesLineHeight
    val merged = baseTextStyle.toParagraphStyle().merge(cssStyle.paragraphStyle)
    return ParagraphStyle(
        textAlign = resolvePaginatedReaderTextAlign(
            cssTextAlign = merged.textAlign,
            userTextAlign = userTextAlign.takeIf { isParagraph }
        ),
        textDirection = merged.textDirection.takeUnless { it == TextDirection.Unspecified }
            ?: TextDirection.ContentOrLtr,
        // The publication's own `line-height` is the leading it was typeset with and
        // wins, even after the reader changed the font size — it is recorded on the
        // block for exactly this. A reader who moved the leading slider replaces it.
        //
        // The base style's leading is Episteme's fallback for a book that declares none,
        // and it belongs in the same place as the book's. Resolving it here rather than
        // letting the CSS merge supply it is what keeps a book that declares no
        // `line-height` from collapsing onto the smallest leading Compose allows.
        lineHeight = resolveReaderLineHeight(
            // A book's `line-height` is a ratio to the element that declared it, so it
            // resolves against this block's own size: a 48.6sp heading with
            // `line-height: 1.2` is set on 58.3sp lines, not on 1.2 of the body size.
            publicationLineHeight = cssStyle.sharedPublicationLineHeight(
                cssStyle.fontSize.takeIf { it.isSpecified } ?: baseTextStyle.fontSize
            ),
            readerLineHeight = if (isParagraph && honorUserLineHeight) typography.lineHeight else null,
            fallbackLineHeight = baseTextStyle.lineHeight.takeIf { it.isSpecified }
                ?.let { (it.value * typography.headingScale).sp }
                ?: TextUnit.Unspecified
        ),
        // The reader's paragraph indent is expressed as first-line indent, so a
        // publication that says "no indent" (`text-indent: 0` on the paragraph or
        // `!important` on any ancestor) must win outright: re-applying the reader's
        // indent on top drew indented openings in books that print flush ones.
        textIndent = merged.textIndent.takeUnless { it?.firstLine?.value == 0f }
            ?: cssStyle.paragraphStyle.textIndent,
        platformStyle = merged.platformStyle,
        lineHeightStyle = merged.lineHeightStyle,
        lineBreak = LineBreak.Simple,
        hyphens = if (cssStyle.hyphens == "auto") Hyphens.Auto else Hyphens.None,
        textMotion = merged.textMotion
    )
}

fun resolveReaderBlockFontFamily(
    resolvedCssFamily: FontFamily?,
    baseFontFamily: FontFamily?
): FontFamily? = when {
    resolvedCssFamily == FontFamily.Monospace -> FontFamily.Monospace
    baseFontFamily != null && baseFontFamily != FontFamily.Default -> baseFontFamily
    else -> resolvedCssFamily ?: baseFontFamily
}

/**
 * Block-level font-weight priority for measured pagination and rendering.
 *
 * Android benchmark parity (`SharedContentStyler.buildAnnotatedString` merges
 * the block CSS over the reader base as a whole-text span, and
 * `createHeaderTextStyle` forces Bold over the user setting): publication
 * weight wins wherever it speaks; the reader's user weight applies only where
 * CSS is silent; headers ignore the user weight entirely and fall back to
 * Bold. Callers keep their own final fallback (theme weight at render, null
 * at measurement) after this returns null.
 */
fun resolveReaderBlockFontWeight(
    cssWeight: FontWeight?,
    userWeight: FontWeight?,
    isHeader: Boolean
): FontWeight? = when {
    cssWeight != null -> cssWeight
    isHeader -> FontWeight.Bold
    else -> userWeight
}

fun resolveReaderSpanFontFamily(
    resolvedCssFamily: FontFamily?,
    baseFontFamily: FontFamily?
): FontFamily? = when {
    resolvedCssFamily == FontFamily.Monospace -> FontFamily.Monospace
    baseFontFamily != null && baseFontFamily != FontFamily.Default -> baseFontFamily
    else -> resolvedCssFamily
}

/** Raise/lower for an inline run; see [sharedNativeBaselineShift] for the rules. */
fun readerBaselineShift(tag: String, verticalAlign: String? = null): BaselineShift? =
    sharedNativeBaselineShift(tag, verticalAlign)

data class ReaderCustomUnderlinePolicy(
    val spanStyle: SpanStyle,
    val annotationData: String?
)

fun readerCustomUnderlinePolicy(
    spanStyle: SpanStyle,
    cssStyle: CssStyle
): ReaderCustomUnderlinePolicy {
    val hasCustomDecoration = cssStyle.textDecorationStyle != null ||
        cssStyle.textDecorationColor.isSpecified ||
        cssStyle.textUnderlineOffset.isSpecified
    val decoration = spanStyle.textDecoration ?: TextDecoration.None
    if (!hasCustomDecoration || !decoration.contains(TextDecoration.Underline)) {
        return ReaderCustomUnderlinePolicy(spanStyle, null)
    }
    val remainingDecorations = buildList {
        if (decoration.contains(TextDecoration.LineThrough)) add(TextDecoration.LineThrough)
    }
    val adjustedStyle = spanStyle.copy(
        textDecoration = if (remainingDecorations.isEmpty()) {
            TextDecoration.None
        } else {
            TextDecoration.combine(remainingDecorations)
        }
    )
    val style = cssStyle.textDecorationStyle ?: "solid"
    val color = if (cssStyle.textDecorationColor.isSpecified) {
        cssStyle.textDecorationColor.value.toString()
    } else {
        "Unspecified"
    }
    val offset = if (cssStyle.textUnderlineOffset.isSpecified) {
        cssStyle.textUnderlineOffset.value.toString()
    } else {
        "0"
    }
    return ReaderCustomUnderlinePolicy(adjustedStyle, "$style|$color|$offset")
}

fun readerWordSpacingOffsets(
    text: String,
    start: Int,
    end: Int,
    cssStyle: CssStyle
): List<Int> {
    val boundedStart = start.coerceIn(0, text.length)
    val boundedEnd = end.coerceIn(boundedStart, text.length)
    val spacing = cssStyle.wordSpacing
    if (!spacing.isSpecified || spacing.value == 0f || boundedStart >= boundedEnd) return emptyList()
    // CSS word-spacing applies to every word-separator character; restricting the synthetic
    // letter-spacing spans to separators keeps Arabic/Latin shaping intact.
    return (boundedStart until boundedEnd).filter { offset ->
        val char = text[offset]
        char == ' ' || char == '\u00A0' || char == '\u2009' || char == '\u2005' || char == '\t'
    }
}

fun readerContentBlockStyle(
    style: CssStyle,
    isParagraph: Boolean,
    paragraphGapMultiplier: Float
): BlockStyle {
    if (!isParagraph) return style.blockStyle
    val margin = style.blockStyle.margin
    return style.blockStyle.copy(
        margin = margin.copy(
            top = margin.top * paragraphGapMultiplier,
            bottom = margin.bottom * paragraphGapMultiplier
        )
    )
}

fun SemanticRuby.toRubyAnnotation(): RubyAnnotation =
    RubyAnnotation(
        baseStart = baseStart,
        baseEnd = baseEnd,
        reading = reading,
        readingScale = readingScale
    )

/**
 * Moves a pagination split offset out of any ruby base range. Ruby runs are
 * atomic: a page must never break between a base character and its reading.
 * Prefers moving the split before the run; when the run starts at 0 the split
 * is impossible and null is returned.
 */
fun adjustPaginationSplitForRubies(rubies: List<RubyAnnotation>, splitOffset: Int): Int? {
    var adjusted = splitOffset
    for (ruby in rubies) {
        if (adjusted > ruby.baseStart && adjusted < ruby.baseEnd) {
            adjusted = ruby.baseStart
        }
    }
    return adjusted.takeIf { it > 0 }
}

/** Parser-level overload of [adjustPaginationSplitForRubies]. */
fun adjustPaginationSplitForSemanticRubies(rubies: List<SemanticRuby>, splitOffset: Int): Int? {
    var adjusted = splitOffset
    for (ruby in rubies) {
        if (adjusted > ruby.baseStart && adjusted < ruby.baseEnd) {
            adjusted = ruby.baseStart
        }
    }
    return adjusted.takeIf { it > 0 }
}

/** Clips ruby runs to [start, end) and shifts them to slice-relative offsets. */
fun sliceRubyAnnotations(rubies: List<RubyAnnotation>, start: Int, end: Int): List<RubyAnnotation> {
    if (rubies.isEmpty()) return emptyList()
    return rubies.mapNotNull { ruby ->
        val clippedStart = ruby.baseStart.coerceAtLeast(start)
        val clippedEnd = ruby.baseEnd.coerceAtMost(end)
        if (clippedEnd <= clippedStart) {
            null
        } else {
            ruby.copy(baseStart = clippedStart - start, baseEnd = clippedEnd - start)
        }
    }
}

/** Same as [sliceRubyAnnotations] for parser-level [SemanticRuby] runs. */
fun sliceSemanticRubies(rubies: List<SemanticRuby>, start: Int, end: Int): List<SemanticRuby> {
    if (rubies.isEmpty()) return emptyList()
    return rubies.mapNotNull { ruby ->
        val clippedStart = ruby.baseStart.coerceAtLeast(start)
        val clippedEnd = ruby.baseEnd.coerceAtMost(end)
        if (clippedEnd <= clippedStart) {
            null
        } else {
            ruby.copy(baseStart = clippedStart - start, baseEnd = clippedEnd - start)
        }
    }
}

/**
 * Extra line height reserved for furigana in vertical (`tategaki`) layout,
 * where readings consume real column pitch beside their base.
 *
 * Horizontal text intentionally reserves nothing: browsers never grow the
 * paragraph pitch for `<rt>` (measured: pitch stays exactly `line-height`
 * even at 1.2, the annotation overhangs into the leading), and our overlay
 * readings do the same. Only grows the height, never shrinks publication
 * spacing.
 */
fun lineHeightWithRubyReserve(lineHeight: androidx.compose.ui.unit.TextUnit, fontSize: androidx.compose.ui.unit.TextUnit, hasRuby: Boolean, isVertical: Boolean): androidx.compose.ui.unit.TextUnit {
    if (!hasRuby || !isVertical) return lineHeight
    if (!lineHeight.isSpecified || !fontSize.isSpecified) return lineHeight
    val minimum = fontSize.value * RubyReserveLineHeightEm
    if (lineHeight.isEm) {
        return maxOf(lineHeight.value, minimum).em
    }
    if (lineHeight.isSp) {
        return maxOf(lineHeight.value, fontSize.value * RubyReserveLineHeightEm).sp
    }
    return lineHeight
}

/** Minimum line height (in em) for lines carrying furigana: base em + ruby reserve. */
const val RubyReserveLineHeightEm = 1.55f

/** Ruby reading size relative to its base text. Matches browser `rt` defaults. */
const val RubyReadingFontScale = 0.5f

/**
 * Propagates the inherited paragraph alignment to standalone images so they
 * honor the publication intent instead of always centering. Lone images in a
 * start/left-aligned (or single-item justified) block sit at the start edge;
 * only centered content centers. `justify` maps to `start` for images: a lone
 * image cannot justify, and browsers start-align it.
 */
fun readerImageBlockStyle(style: CssStyle): BlockStyle {
    if (style.blockStyle.horizontalAlign?.isNotBlank() == true) return style.blockStyle
    val horizontalAlign = when (style.paragraphStyle.textAlign) {
        androidx.compose.ui.text.style.TextAlign.Center -> "center"
        androidx.compose.ui.text.style.TextAlign.End,
        androidx.compose.ui.text.style.TextAlign.Right -> "end"
        androidx.compose.ui.text.style.TextAlign.Start,
        androidx.compose.ui.text.style.TextAlign.Left,
        androidx.compose.ui.text.style.TextAlign.Justify -> "start"
        else -> null
    } ?: return style.blockStyle
    return style.blockStyle.copy(horizontalAlign = horizontalAlign)
}

fun shouldInvertReaderImage(style: CssStyle): Boolean = style.blockStyle.filter == "invert(100%)"

fun readerMathSvgContent(
    svgContent: String?,
    isFromMathJax: Boolean,
    adaptThemeColors: Boolean,
    applyTheme: (String) -> String,
    embedImages: (String) -> String
): String? {
    val nonBlankSvgContent = svgContent?.takeIf(String::isNotBlank)
    return when {
        isFromMathJax || nonBlankSvgContent == null -> svgContent
        !adaptThemeColors -> embedImages(nonBlankSvgContent)
        else -> embedImages(applyTheme(nonBlankSvgContent))
    }
}

fun readerChantUnits(
    block: SemanticFlexContainer,
    styleTextBlock: (SemanticBlock) -> TextContentBlock?
): List<ChantUnitBlock> {
    val units = mutableListOf<ChantUnitBlock>()
    fun addUnit(unit: SemanticFlexContainer, keepWithNext: Boolean) {
        val rows = unit.children.mapNotNull(styleTextBlock)
        val marker = unit.style.blockStyle.display.orEmpty()
        val isDropCap = marker == "reader-chant-dropcap"
        units += ChantUnitBlock(
            neume = if (isDropCap) AnnotatedString("") else rows.getOrNull(0)?.content ?: AnnotatedString(""),
            lyric = if (isDropCap) rows.getOrNull(0)?.content ?: AnnotatedString("") else rows.getOrNull(1)?.content ?: AnnotatedString(""),
            keepWithNext = keepWithNext,
            underlineBefore = ":before" in marker,
            underlineAfter = ":after" in marker,
            isDropCap = isDropCap
        )
    }
    block.children.filterIsInstance<SemanticFlexContainer>().forEach { container ->
        if (container.style.blockStyle.display == "reader-chant-nonbreaking") {
            val nestedUnits = container.children.filterIsInstance<SemanticFlexContainer>()
            nestedUnits.forEachIndexed { index, unit -> addUnit(unit, index < container.children.lastIndex) }
        } else {
            addUnit(container, keepWithNext = false)
        }
    }
    return units
}

/**
 * Reserves headroom for furigana in vertical (`tategaki`) paragraphs, where
 * readings consume real column pitch beside their base and need at least
 * [RubyReserveLineHeightEm]. Horizontal paragraphs are left alone: browsers
 * never grow the pitch for `<rt>`, so neither do we; the overlay readings
 * overhang into the leading exactly like the reference rendering. Only ever
 * grows the height, so publication spacing and reader overrides are preserved
 * whenever they already leave room.
 */
fun AnnotatedString.adjustReaderLineHeightForRuby(fontSize: androidx.compose.ui.unit.TextUnit, hasRuby: Boolean, isVertical: Boolean): AnnotatedString {
    if (!hasRuby || !isVertical) return this
    if (!fontSize.isSpecified || fontSize.value <= 0f) return this
    val currentLineHeight = paragraphStyles.firstOrNull()?.item?.lineHeight
        ?: androidx.compose.ui.unit.TextUnit.Unspecified
    val currentFactor = when {
        currentLineHeight.isUnspecified || currentLineHeight.value == 0f -> 0f
        currentLineHeight.isEm -> currentLineHeight.value
        currentLineHeight.isSp -> currentLineHeight.value / fontSize.value
        else -> 0f
    }
    if (currentFactor >= RubyReserveLineHeightEm) return this
    return buildAnnotatedString {
        withStyle(ParagraphStyle(lineHeight = RubyReserveLineHeightEm.em)) {
            append(this@adjustReaderLineHeightForRuby)
        }
    }
}

fun AnnotatedString.adjustReaderLineHeightForEmphasis(): AnnotatedString {
    if (getStringAnnotations("TextEmphasis", 0, length).isEmpty()) return this
    val currentLineHeight = paragraphStyles.firstOrNull()?.item?.lineHeight ?: androidx.compose.ui.unit.TextUnit.Unspecified
    val adjustedLineHeight = when {
        currentLineHeight.isUnspecified || currentLineHeight.value == 0f -> 1.8.em
        currentLineHeight.isEm -> (currentLineHeight.value * 1.3f).em
        currentLineHeight.isSp -> (currentLineHeight.value * 1.3f).sp
        else -> 1.8.em
    }
    return buildAnnotatedString {
        withStyle(ParagraphStyle(lineHeight = adjustedLineHeight)) {
            append(this@adjustReaderLineHeightForEmphasis)
        }
    }
}

fun applyReaderThemeDuringContentStyling(
    style: CssStyle,
    adaptThemeColors: Boolean,
    isDarkTheme: Boolean,
    themeBackgroundColor: Color,
    themeTextColor: Color
): CssStyle {
    if (!adaptThemeColors) return style
    val spanStyle = style.spanStyle.let { original ->
        val color = if (original.color.isSpecified) {
            CssParser.adaptColorForTheme(original.color, isDarkTheme, false, themeBackgroundColor, themeTextColor)
        } else {
            original.color
        }
        original.copy(color = color)
    }
    fun BorderStyle?.themed(): BorderStyle? = this?.copy(
        color = CssParser.adaptColorForTheme(color, isDarkTheme, false, themeBackgroundColor, themeTextColor)
    )
    val blockStyle = style.blockStyle.let { original ->
        val background = if (original.backgroundColor.isSpecified) {
            CssParser.adaptColorForTheme(original.backgroundColor, isDarkTheme, true, themeBackgroundColor, themeTextColor)
        } else {
            original.backgroundColor
        }
        original.copy(
            backgroundColor = background,
            borderTop = original.borderTop.themed(),
            borderRight = original.borderRight.themed(),
            borderBottom = original.borderBottom.themed(),
            borderLeft = original.borderLeft.themed()
        )
    }
    val decorationColor = if (style.textDecorationColor.isSpecified) {
        CssParser.adaptColorForTheme(style.textDecorationColor, isDarkTheme, false, themeBackgroundColor, themeTextColor)
    } else {
        style.textDecorationColor
    }
    return style.copy(
        spanStyle = spanStyle,
        blockStyle = blockStyle,
        textDecorationColor = decorationColor
    )
}

fun groupReaderFloatingBlocks(blocks: List<ContentBlock>): List<ContentBlock> {
    if (blocks.isEmpty()) return emptyList()
    val result = mutableListOf<ContentBlock>()
    val processingQueue = blocks.toMutableList()
    while (processingQueue.isNotEmpty()) {
        val currentBlock = processingQueue.removeAt(0)
        val floatDirection = (currentBlock as? ImageBlock)?.style?.float
        if (currentBlock is ImageBlock && floatDirection in listOf("left", "right")) {
            val paragraphsToWrap = mutableListOf<ParagraphBlock>()
            while (processingQueue.isNotEmpty()) {
                val nextBlock = processingQueue.first()
                val shouldClear = nextBlock.style.clear in listOf("both", floatDirection)
                if (nextBlock is ParagraphBlock && !shouldClear) {
                    paragraphsToWrap += processingQueue.removeAt(0) as ParagraphBlock
                } else {
                    break
                }
            }
            result += WrappingContentBlock(
                floatedImage = currentBlock,
                paragraphsToWrap = paragraphsToWrap,
                elementId = currentBlock.elementId,
                cfi = currentBlock.cfi,
                blockIndex = currentBlock.blockIndex
            )
        } else {
            result += currentBlock
        }
    }
    return result
}

fun readerListMarker(
    listStyleType: String?,
    counter: Int,
    isOrdered: Boolean
): String? {
    val finalType = listStyleType?.trim()?.lowercase() ?: if (isOrdered) "decimal" else "disc"
    return when (finalType) {
        "none" -> null
        "disc" -> "• "
        "circle" -> "◦ "
        "square" -> "■ "
        "decimal" -> "$counter. "
        "decimal-leading-zero" -> "${counter.toString().padStart(2, '0')}. "
        "lower-roman" -> toReaderRoman(counter).lowercase() + ". "
        "upper-roman" -> toReaderRoman(counter).uppercase() + ". "
        "lower-latin", "lower-alpha" -> toReaderAlpha(counter) + ". "
        "upper-latin", "upper-alpha" -> toReaderAlpha(counter).uppercase() + ". "
        else -> if (isOrdered) "$counter. " else "• "
    }
}

private fun toReaderRoman(number: Int): String {
    if (number !in 1..3999) return number.toString()
    val values = listOf(1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1)
    val symbols = listOf("M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I")
    val result = StringBuilder()
    var remaining = number
    for (index in values.indices) {
        while (remaining >= values[index]) {
            remaining -= values[index]
            result.append(symbols[index])
        }
    }
    return result.toString()
}

private fun toReaderAlpha(number: Int): String {
    if (number < 1) return number.toString()
    var remaining = number
    val result = StringBuilder()
    while (remaining > 0) {
        remaining--
        result.insert(0, ('a' + remaining % 26))
        remaining /= 26
    }
    return result.toString()
}
