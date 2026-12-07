package com.aryan.reader.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.aryan.reader.shared.sharedNativeFontSizeSp
import com.aryan.reader.shared.sharedPaginationBaseLineHeightSp
import com.aryan.reader.paginatedreader.EpubChapterTextIndex
import com.aryan.reader.paginatedreader.CssStyle
import com.aryan.reader.paginatedreader.resolveReaderLineHeight
import com.aryan.reader.paginatedreader.sharedPublicationLineHeight
import com.aryan.reader.paginatedreader.nativeFlexColumnHorizontalAlignment
import com.aryan.reader.paginatedreader.nativeFlexColumnVerticalArrangement
import com.aryan.reader.paginatedreader.nativeFlexRowHorizontalArrangement
import com.aryan.reader.paginatedreader.nativeFlexRowVerticalAlignment
import com.aryan.reader.paginatedreader.MATH_PLACEHOLDER_CHAR
import com.aryan.reader.paginatedreader.BlockStyle
import com.aryan.reader.paginatedreader.BorderStyle
import com.aryan.reader.paginatedreader.CssParser
import com.aryan.reader.paginatedreader.SemanticHeader
import com.aryan.reader.paginatedreader.SemanticTextBlock
import com.aryan.reader.paginatedreader.isVerticalWriting
import com.aryan.reader.paginatedreader.lineHeightWithRubyReserve
import com.aryan.reader.paginatedreader.resolveReaderBlockFontFamily
import com.aryan.reader.paginatedreader.flexMainAxisGap
import com.aryan.reader.paginatedreader.isVisuallyHidden
import com.aryan.reader.paginatedreader.resolveReaderBlockFontWeight
import com.aryan.reader.shared.UserHighlight
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.sharedHeadingFontScale
import com.aryan.reader.shared.reader.resolveSharedReaderFontFeatureSettings
import com.aryan.reader.shared.reader.resolveSharedReaderTextAlign
import kotlin.math.abs

@Composable
internal fun SharedSemanticTextView(
    block: SemanticTextBlock,
    page: ReaderPage,
    modifier: Modifier,
    imageContent: (@Composable (com.aryan.reader.paginatedreader.SemanticImage, Modifier) -> Unit)?,
    background: Color,
    foreground: Color,
    searchQuery: String,
    searchHighlight: Color,
    highlights: List<UserHighlight>,
    activeSelection: SharedNativeReaderTextSelection?,
    selectionHighlight: Color,
    fallbackTextAlign: TextAlign,
    fallbackFontFamily: FontFamily,
    settings: ReaderSettings,
    fontWeight: FontWeight? = null,
    onReaderTap: () -> Unit,
    onReaderHorizontalTap: ((horizontalFraction: Float, touchY: Float) -> Unit)? = null,
    immediateDragSelectEnabled: Boolean = true,
    onSelectionChange: (SharedNativeReaderTextSelection?) -> Unit,
    onSelectionGestureActiveChange: (Boolean) -> Unit,
    onHighlightSelected: (String) -> Unit,
    onLinkClicked: (SharedNativeReaderLinkClick) -> Unit,
    selectionLayouts: MutableMap<String, SharedNativeTextLayoutInfo>,
    onTextLaidOut: ((SharedNativeTextFit) -> Unit)? = null,
    /** See [toAnnotatedString]. Null keeps the legacy per-block chain. */
    chapterTextIndex: EpubChapterTextIndex? = null
) {
    val textStyle = block.renderedTextStyle(
        settings = settings,
        fallbackFontFamily = fallbackFontFamily,
        fallbackTextAlign = fallbackTextAlign,
        fontWeight = fontWeight,
        background = background,
        foreground = foreground
    )
    val textColor = textStyle.color.takeIf { it.isSpecified } ?: foreground
    val inlineMathContent = block.sharedNativeInlineMathContents(
        blockFontSizeSp = textStyle.fontSize.value,
        imageContent = imageContent
    )
    SharedNativeInteractiveText(
        text = block.toAnnotatedString(
            query = searchQuery,
                highlightColor = searchHighlight,
                highlights = highlights,
                activeSelection = activeSelection,
                selectionHighlight = selectionHighlight,
                fallbackTextAlign = fallbackTextAlign,
                blockFontSizeSp = textStyle.fontSize.value,
                chapterIndex = page.chapterIndex,
            pageIndex = page.pageIndex,
            blockCfi = block.cfi,
            blockIndex = block.blockIndex,
            blockCharOffset = block.startCharOffsetInSource,
            background = background,
            foreground = foreground,
            isDarkTheme = settings.darkMode,
            chapterTextIndex = chapterTextIndex
        ),
        page = page,
        textBlock = SharedNativeTextBlockDescriptor(
            chapterIndex = page.chapterIndex,
            pageIndex = page.pageIndex,
            blockIndex = block.blockIndex,
            blockCharOffset = block.startCharOffsetInSource,
            baseCfi = block.cfi,
            textStartOffset = block.startCharOffsetInSource,
            text = block.text
        ),
        textStartOffset = block.startCharOffsetInSource,
        color = textColor,
        modifier = modifier,
        textAlign = resolveSharedReaderTextAlign(
            cssTextAlign = block.style.paragraphStyle.textAlign,
            fallbackTextAlign = fallbackTextAlign
        ),
        style = textStyle,
        activeSelection = activeSelection,
        onReaderTap = onReaderTap,
        onReaderHorizontalTap = onReaderHorizontalTap,
        immediateDragSelectEnabled = immediateDragSelectEnabled,
        onSelectionChange = onSelectionChange,
        onSelectionGestureActiveChange = onSelectionGestureActiveChange,
        onHighlightSelected = onHighlightSelected,
        onLinkClicked = onLinkClicked,
        selectionLayouts = selectionLayouts,
        onTextLaidOut = onTextLaidOut,
        inlineContent = inlineMathContent,
        fitLabel = SharedNativeTextFitLabel(
            page = page,
            blockIndex = block.blockIndex,
            kind = block.sharedNativeKindName(),
            sourceRange = block.sharedNativeSourceRangeLabel(),
            textChars = block.text.length
        )
    )
}

@Composable
internal fun SemanticTextBlock.renderedTextStyle(
    settings: ReaderSettings,
    fallbackFontFamily: FontFamily,
    fallbackTextAlign: TextAlign,
    fontWeight: FontWeight? = null,
    background: Color,
    foreground: Color
): TextStyle {
    val fontSize = (style.fontSize.takeIfSpecified()
        ?: style.spanStyle.fontSize.takeIfSpecified())
        ?.resolveFontSizeSp(settings.sharedNativeFontSizeSp())
        ?: when (this) {
            is SemanticHeader -> (settings.sharedNativeFontSizeSp() * sharedHeadingFontScale(level)).sp
            else -> settings.sharedNativeFontSizeSp().sp
        }
    val headerScale = if (this is SemanticHeader) sharedHeadingFontScale(level) else 1f
    // The publication's own leading, scaled to the size this block is drawn at, beats
    // Episteme's base leading — and beats it after a font-size change too, because the
    // ratio is captured per block. The reader's own choice, when one was made, still wins.
    val readerLineHeight = style.paragraphStyle.lineHeight
        .takeIfSpecified()
        ?.resolveLineHeightSp(fontSize.value)
        ?.let { if (this is SemanticHeader) (it.value * headerScale).sp else it }
    val lineHeight = resolveReaderLineHeight(
        publicationLineHeight = style.sharedPublicationLineHeight(fontSize),
        readerLineHeight = readerLineHeight,
        // Android benchmark parity: headers draw `createHeaderTextStyle`'s
        // level-scaled base leading, so the fallback scales identically here —
        // drawn lines must match measured lines (see textStyle()).
        fallbackLineHeight = (settings.sharedPaginationBaseLineHeightSp() * headerScale).sp
    )
    // Same vertical-ruby reserve as measurement: furigana consumes real column
    // pitch in vertical writing, so the drawn leading must reserve it exactly
    // like the measured leading or pages mismatch.
    val rubyAwareLineHeight = lineHeightWithRubyReserve(
        lineHeight,
        fontSize,
        rubies.isNotEmpty(),
        style.isVerticalWriting()
    )
    return MaterialTheme.typography.bodyLarge.copy(
        color = style.spanStyle.color.sharedNativeThemeColor(
            isDarkTheme = settings.darkMode,
            isBackground = false,
            background = background,
            foreground = foreground
        ).takeIf { it.isSpecified } ?: foreground,
        fontSize = fontSize,
        lineHeight = rubyAwareLineHeight,
        // Android benchmark parity (`resolveReaderBlockFontFamily`): a picked
        // reader typeface wins over publication families (monospace excepted).
        fontFamily = resolveReaderBlockFontFamily(
            style.spanStyle.fontFamily,
            fallbackFontFamily
        ) ?: fallbackFontFamily,
        // Android benchmark parity (`resolveReaderBlockFontWeight`): publication
        // weight wins, the user weight fills silence, headers ignore the user
        // weight and fall back to Bold (the call-site Bold param below only
        // survives when CSS is silent on headers).
        fontWeight = resolveReaderBlockFontWeight(
            cssWeight = style.spanStyle.fontWeight,
            userWeight = settings.fontWeight.takeIf { it > 0 }?.let(::FontWeight),
            isHeader = this is SemanticHeader
        ) ?: fontWeight
            ?: if (this is SemanticHeader) FontWeight.Bold else MaterialTheme.typography.bodyLarge.fontWeight,
        fontStyle = style.spanStyle.fontStyle ?: MaterialTheme.typography.bodyLarge.fontStyle,
        textDecoration = style.spanStyle.textDecoration ?: MaterialTheme.typography.bodyLarge.textDecoration,
        textAlign = resolveSharedReaderTextAlign(
            cssTextAlign = style.paragraphStyle.textAlign,
            fallbackTextAlign = fallbackTextAlign
        )
    ).withAndroidPaginationTextMetrics(settings.letterSpacing)
}

internal fun TextStyle.withAndroidPaginationTextMetrics(readerLetterSpacing: Float = 0f): TextStyle {
    return copy(
        // Android benchmark (PaginatedReader layoutTextStyle): Simple breaking.
        lineBreak = LineBreak.Simple,
        letterSpacing = readerLetterSpacing.em,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Proportional,
            trim = LineHeightStyle.Trim.None
        )
    )
}

internal fun SemanticTextBlock.toAnnotatedString(
    query: String,
    highlightColor: Color,
    highlights: List<UserHighlight>,
    activeSelection: SharedNativeReaderTextSelection?,
    selectionHighlight: Color,
    fallbackTextAlign: TextAlign,
    blockFontSizeSp: Float,
    chapterIndex: Int,
    pageIndex: Int,
    blockCfi: String?,
    blockIndex: Int,
    blockCharOffset: Int,
    background: Color,
    foreground: Color,
    isDarkTheme: Boolean,
    /**
     * The chapter's text laid out in one coordinate space, when the caller has one.
     *
     * Passing it makes highlight placement use the shared resolver, which is the same rule Android
     * uses. Null keeps the legacy per-block chain, which desktop still depends on.
     */
    chapterTextIndex: EpubChapterTextIndex? = null
): AnnotatedString {
    val normalized = query.trim()
    val mathSpans = spans.filter { it.isInlineMath }
    return buildAnnotatedString {
        withStyle(sharedNativeParagraphStyle(fallbackTextAlign)) {
            // The parser embeds one MATH_PLACEHOLDER_CHAR per inline equation in
            // `text`; re-register each position via appendInlineContent so the
            // layout reserves placeholder space and the composable map matches.
            if (mathSpans.isEmpty()) {
                append(text)
            } else {
                var cursor = 0
                mathSpans.forEachIndexed { index, span ->
                    val start = span.start.coerceIn(0, text.length)
                    val end = span.end.coerceIn(start, text.length)
                    if (start > cursor) append(text, cursor, start)
                    appendInlineContent(
                        id = sharedNativeInlineMathId(index),
                        alternateText = MATH_PLACEHOLDER_CHAR
                    )
                    cursor = end.coerceAtLeast(cursor)
                }
                if (cursor < text.length) append(text, cursor, text.length)
            }
        }
        spans.forEach { span ->
            val start = span.start.coerceIn(0, text.length)
            val end = span.end.coerceIn(start, text.length)
            if (start < end) {
                val linkHref = span.linkHref?.takeIf { it.isNotBlank() }
                val spanStyle = span.style.toRenderedSpanStyle(blockFontSizeSp, span.tag)
                    .sharedNativeThemeSpanStyle(
                        isDarkTheme = isDarkTheme,
                        background = background,
                        foreground = foreground
                    )
                    .let { renderedStyle ->
                        if (linkHref != null) {
                            renderedStyle.withSharedNativeReaderLinkStyle(
                                isDarkTheme = isDarkTheme,
                                themeBackgroundColor = background,
                                themeTextColor = foreground
                            )
                        } else {
                            renderedStyle
                        }
                    }
                addStyle(
                    // Inline `visibility:hidden` keeps its space but paints nothing.
                    if (span.style.blockStyle.isVisuallyHidden()) {
                        spanStyle.copy(color = Color.Transparent)
                    } else {
                        spanStyle
                    },
                    start,
                    end
                )
                addSharedNativeWordSpacing(
                    text = text,
                    start = start,
                    end = end,
                    wordSpacing = span.style.wordSpacing
                )
                linkHref?.let { href ->
                    addStringAnnotation(ReaderNativeAnnotationUrl, href, start, end)
                }
            }
        }
        applyHighlightsToTextRanges(
            highlights = highlights,
            chapterIndex = chapterIndex,
            pageIndex = pageIndex,
            blockCfi = blockCfi,
            blockIndex = blockIndex,
            blockCharOffset = blockCharOffset,
            textStartOffset = startCharOffsetInSource,
            textLength = text.length,
            text = text,
            chapterTextIndex = chapterTextIndex
        )
        applySelectionToTextRange(
            selection = activeSelection,
            pageIndex = pageIndex,
            blockIndex = blockIndex,
            blockCharOffset = blockCharOffset,
            textStartOffset = startCharOffsetInSource,
            textLength = text.length,
            color = selectionHighlight
        )
        if (normalized.length >= 2) {
            var startIndex = 0
            while (startIndex < text.length) {
                val index = text.indexOf(normalized, startIndex, ignoreCase = true)
                if (index < 0) break
                addStyle(SpanStyle(background = highlightColor), index, index + normalized.length)
                startIndex = index + normalized.length
            }
        }
    }
}

internal fun SemanticTextBlock.sharedNativeParagraphStyle(fallbackTextAlign: TextAlign): ParagraphStyle {
    return ParagraphStyle(
        textAlign = resolveSharedReaderTextAlign(
            cssTextAlign = style.paragraphStyle.textAlign,
            fallbackTextAlign = fallbackTextAlign
        ),
        textIndent = style.paragraphStyle.textIndent,
        // Android benchmark parity (`resolveReaderParagraphStyle`): Simple.
        // Paragraph breaking wraps CJK/hyphenated text differently from the
        // measured layout, so pages mismatched what was drawn.
        lineBreak = LineBreak.Simple,
        hyphens = style.sharedNativeHyphens()
    )
}

internal fun AnnotatedString.Builder.addSharedNativeWordSpacing(
    text: String,
    start: Int,
    end: Int,
    wordSpacing: TextUnit
) {
    if (!wordSpacing.isSpecified || wordSpacing.value == 0f) return
    for (index in start until end) {
        if (text[index] == ' ') {
            addStyle(SpanStyle(letterSpacing = wordSpacing), index, index + 1)
        }
    }
}

internal fun CssStyle.sharedNativeHyphens(): Hyphens {
    return if (hyphens == "auto") Hyphens.Auto else Hyphens.None
}

internal fun BlockStyle.isSharedNativeVisibilityHidden(): Boolean = isVisuallyHidden()

internal fun Modifier.sharedNativeVisibility(blockStyle: BlockStyle): Modifier {
    return if (blockStyle.isSharedNativeVisibilityHidden()) {
        graphicsLayer(alpha = 0f)
    } else {
        this
    }
}

internal fun TextUnit.takeIfSpecified(): TextUnit? = if (isSpecified) this else null

internal fun Color.blendWith(other: Color, foregroundWeight: Float): Color {
    val weight = foregroundWeight.coerceIn(0f, 1f)
    val baseWeight = 1f - weight
    return Color(
        red * baseWeight + other.red * weight,
        green * baseWeight + other.green * weight,
        blue * baseWeight + other.blue * weight,
        alpha
    )
}

internal fun TextUnit.resolveFontSizeSp(baseFontSizeSp: Float): TextUnit {
    return when {
        isEm -> (baseFontSizeSp * value).sp
        else -> value.sp
    }
}

internal fun TextUnit.resolveLineHeightSp(fontSizeSp: Float): TextUnit {
    return when {
        isEm -> (fontSizeSp * value).sp
        else -> value.sp
    }
}

/**
 * CSS background + border box painter both native stacks share. Android's
 * `drawCssBorders` delegates to this (B1 step 3, border kind) — the two were
 * token-identical copies (background fill, dashed/dotted effects, four edges,
 * four corner arcs). Draw helpers cannot be unit-tested in this stack (no
 * `Path` equality, empty bounds off-device); the single copy is the guard.
 */
fun Modifier.sharedNativeCssBox(blockStyle: BlockStyle): Modifier = drawBehind {
    val borderTop = blockStyle.borderTop
    val borderRight = blockStyle.borderRight
    val borderBottom = blockStyle.borderBottom
    val borderLeft = blockStyle.borderLeft
    val topWidth = borderTop?.width?.toPx() ?: 0f
    val rightWidth = borderRight?.width?.toPx() ?: 0f
    val bottomWidth = borderBottom?.width?.toPx() ?: 0f
    val leftWidth = borderLeft?.width?.toPx() ?: 0f

    val topLeftRadius = blockStyle.borderTopLeftRadius.toPx()
    val topRightRadius = blockStyle.borderTopRightRadius.toPx()
    val bottomRightRadius = blockStyle.borderBottomRightRadius.toPx()
    val bottomLeftRadius = blockStyle.borderBottomLeftRadius.toPx()

    if (blockStyle.backgroundColor.isSpecified && blockStyle.backgroundColor != Color.Transparent) {
        val backgroundPath = Path().apply {
            addRoundRect(
                RoundRect(
                    rect = size.toRect(),
                    topLeft = CornerRadius(topLeftRadius, topLeftRadius),
                    topRight = CornerRadius(topRightRadius, topRightRadius),
                    bottomRight = CornerRadius(bottomRightRadius, bottomRightRadius),
                    bottomLeft = CornerRadius(bottomLeftRadius, bottomLeftRadius)
                )
            )
        }
        drawPath(backgroundPath, color = blockStyle.backgroundColor, style = Fill)
    }

    fun pathEffect(style: String?, width: Float): PathEffect? {
        return when (style) {
            "dashed" -> PathEffect.dashPathEffect(floatArrayOf(width * 3f, width * 2f), 0f)
            "dotted" -> PathEffect.dashPathEffect(floatArrayOf(width, width), 0f)
            else -> null
        }
    }

    if (topWidth > 0f && borderTop != null) {
        drawLine(
            color = borderTop.color,
            start = Offset(if (topLeftRadius > 0f) topLeftRadius else 0f, topWidth / 2f),
            end = Offset(if (topRightRadius > 0f) size.width - topRightRadius else size.width, topWidth / 2f),
            strokeWidth = topWidth,
            pathEffect = pathEffect(borderTop.style, topWidth)
        )
    }

    if (bottomWidth > 0f && borderBottom != null) {
        val y = size.height - (bottomWidth / 2f)
        drawLine(
            color = borderBottom.color,
            start = Offset(if (bottomLeftRadius > 0f) bottomLeftRadius else 0f, y),
            end = Offset(if (bottomRightRadius > 0f) size.width - bottomRightRadius else size.width, y),
            strokeWidth = bottomWidth,
            pathEffect = pathEffect(borderBottom.style, bottomWidth)
        )
    }

    if (leftWidth > 0f && borderLeft != null) {
        drawLine(
            color = borderLeft.color,
            start = Offset(leftWidth / 2f, if (topLeftRadius > 0f) topLeftRadius else 0f),
            end = Offset(leftWidth / 2f, if (bottomLeftRadius > 0f) size.height - bottomLeftRadius else size.height),
            strokeWidth = leftWidth,
            pathEffect = pathEffect(borderLeft.style, leftWidth)
        )
    }

    if (rightWidth > 0f && borderRight != null) {
        val x = size.width - (rightWidth / 2f)
        drawLine(
            color = borderRight.color,
            start = Offset(x, if (topRightRadius > 0f) topRightRadius else 0f),
            end = Offset(x, if (bottomRightRadius > 0f) size.height - bottomRightRadius else size.height),
            strokeWidth = rightWidth,
            pathEffect = pathEffect(borderRight.style, rightWidth)
        )
    }

    if (topLeftRadius > 0f && topWidth > 0f && leftWidth > 0f && borderTop != null) {
        drawArc(
            color = borderTop.color,
            startAngle = 180f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(leftWidth / 2f, topWidth / 2f),
            size = Size(topLeftRadius * 2 - leftWidth, topLeftRadius * 2 - topWidth),
            style = Stroke(width = topWidth)
        )
    }

    if (topRightRadius > 0f && topWidth > 0f && rightWidth > 0f && borderTop != null) {
        drawArc(
            color = borderTop.color,
            startAngle = 270f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(size.width - (topRightRadius * 2) + (rightWidth / 2f), topWidth / 2f),
            size = Size(topRightRadius * 2 - rightWidth, topRightRadius * 2 - topWidth),
            style = Stroke(width = topWidth)
        )
    }

    if (bottomRightRadius > 0f && bottomWidth > 0f && rightWidth > 0f && borderBottom != null) {
        drawArc(
            color = borderBottom.color,
            startAngle = 0f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(
                size.width - (bottomRightRadius * 2) + (rightWidth / 2f),
                size.height - (bottomRightRadius * 2) + (bottomWidth / 2f)
            ),
            size = Size(bottomRightRadius * 2 - rightWidth, bottomRightRadius * 2 - bottomWidth),
            style = Stroke(width = bottomWidth)
        )
    }

    if (bottomLeftRadius > 0f && bottomWidth > 0f && leftWidth > 0f && borderBottom != null) {
        drawArc(
            color = borderBottom.color,
            startAngle = 90f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = Offset(leftWidth / 2f, size.height - (bottomLeftRadius * 2) + (bottomWidth / 2f)),
            size = Size(bottomLeftRadius * 2 - leftWidth, bottomLeftRadius * 2 - bottomWidth),
            style = Stroke(width = bottomWidth)
        )
    }
}

/**
 * Whether an `hr` spacer with this (themed) style would draw nothing at all.
 *
 * Browsers render even an unstyled `<hr>` as a visible rule, and the WebView
 * surfaces inherit that for free — but a native box with no border and no
 * background is a blank gap. The ReadBeyond sonnets style `hr` with margins
 * and width only (`hr { margin-left: 5%; width: 90% }`), so without a default
 * the rules around the nav vanish on native while both WebViews show them.
 * Deliberately native-only: Android's own native spacer stays a blank 8.dp
 * box (benchmark untouched — see the parity doc), this only closes the gap
 * toward the WebView behavior users compare against.
 */
internal fun BlockStyle.needsDefaultHrRule(): Boolean =
    borderTop == null && borderBottom == null && !backgroundColor.isSpecified

/**
 * The default `hr` rule color, matching the WebView theme override
 * (`epub_reader.js`: `#CCCCCC` light, `#444444` dark).
 */
internal fun defaultHrRuleColor(isDarkTheme: Boolean): Color =
    if (isDarkTheme) Color(0xFF444444) else Color(0xFFCCCCCC)

internal fun BlockStyle.sharedNativeThemeBlockStyle(
    isDarkTheme: Boolean,
    background: Color,
    foreground: Color
): BlockStyle {
    return copy(
        backgroundColor = backgroundColor.sharedNativeThemeColor(
            isDarkTheme = isDarkTheme,
            isBackground = true,
            background = background,
            foreground = foreground
        ),
        borderTop = borderTop?.sharedNativeThemeBorderStyle(isDarkTheme, background, foreground),
        borderRight = borderRight?.sharedNativeThemeBorderStyle(isDarkTheme, background, foreground),
        borderBottom = borderBottom?.sharedNativeThemeBorderStyle(isDarkTheme, background, foreground),
        borderLeft = borderLeft?.sharedNativeThemeBorderStyle(isDarkTheme, background, foreground)
    )
}

internal fun BorderStyle.sharedNativeThemeBorderStyle(
    isDarkTheme: Boolean,
    background: Color,
    foreground: Color
): BorderStyle {
    return copy(
        color = color.sharedNativeThemeColor(
            isDarkTheme = isDarkTheme,
            isBackground = false,
            background = background,
            foreground = foreground
        )
    )
}

internal fun SpanStyle.sharedNativeThemeSpanStyle(
    isDarkTheme: Boolean,
    background: Color,
    foreground: Color
): SpanStyle {
    return copy(
        color = color.sharedNativeThemeColor(
            isDarkTheme = isDarkTheme,
            isBackground = false,
            background = background,
            foreground = foreground
        ),
        background = this.background.sharedNativeThemeColor(
            isDarkTheme = isDarkTheme,
            isBackground = true,
            background = background,
            foreground = foreground
        )
    )
}

internal fun sharedNativeReaderLinkSpanStyle(
    isDarkTheme: Boolean,
    themeBackgroundColor: Color,
    themeTextColor: Color,
    existingDecoration: TextDecoration? = null
): SpanStyle {
    val background = themeBackgroundColor.takeIf { it.isSpecified }
        ?: if (isDarkTheme) Color.Black else Color.White
    val text = themeTextColor.takeIf { it.isSpecified }
        ?: if (isDarkTheme) Color.White else Color.Black
    val linkColor = sharedNativeReaderLinkColorForTheme(isDarkTheme, background, text)
    val backgroundAlpha = if (background.sharedNativeSafeLuminance() < 0.45f) 0.24f else 0.16f
    return SpanStyle(
        color = linkColor,
        background = linkColor.copy(alpha = backgroundAlpha),
        textDecoration = existingDecoration.withSharedNativeUnderline()
    )
}

internal fun SpanStyle.withSharedNativeReaderLinkStyle(
    isDarkTheme: Boolean,
    themeBackgroundColor: Color,
    themeTextColor: Color
): SpanStyle {
    val linkStyle = sharedNativeReaderLinkSpanStyle(
        isDarkTheme = isDarkTheme,
        themeBackgroundColor = themeBackgroundColor,
        themeTextColor = themeTextColor,
        existingDecoration = textDecoration
    )
    return copy(
        color = linkStyle.color,
        background = linkStyle.background,
        textDecoration = linkStyle.textDecoration
    )
}

internal fun sharedNativeReaderLinkColorForTheme(
    isDarkTheme: Boolean,
    background: Color,
    text: Color
): Color {
    val backgroundLuminance = background.sharedNativeSafeLuminance()
    val textLuminance = text.sharedNativeSafeLuminance()
    val candidates = if (isDarkTheme || backgroundLuminance < 0.45f) {
        listOf(
            Color(0xFF7DD3FC),
            Color(0xFF5EEAD4),
            Color(0xFFA5B4FC),
            Color(0xFFFDE68A),
            Color.White
        )
    } else {
        listOf(
            Color(0xFF005FCC),
            Color(0xFF006D75),
            Color(0xFF7A1E52),
            Color(0xFF4A148C),
            Color(0xFF111827)
        )
    }
    return candidates.firstOrNull { candidate ->
        candidate.sharedNativeContrastRatio(background) >= 4.5f &&
            abs(candidate.sharedNativeSafeLuminance() - textLuminance) >= 0.08f
    } ?: candidates.maxByOrNull { it.sharedNativeContrastRatio(background) }
        ?: if (isDarkTheme) Color(0xFF7DD3FC) else Color(0xFF005FCC)
}

internal fun TextDecoration?.withSharedNativeUnderline(): TextDecoration {
    val current = this ?: TextDecoration.None
    val decorations = mutableListOf<TextDecoration>()
    if (current.contains(TextDecoration.LineThrough)) decorations += TextDecoration.LineThrough
    decorations += TextDecoration.Underline
    return TextDecoration.combine(decorations)
}

internal fun Color.sharedNativeContrastRatio(other: Color): Float {
    val lighter = maxOf(sharedNativeSafeLuminance(), other.sharedNativeSafeLuminance())
    val darker = minOf(sharedNativeSafeLuminance(), other.sharedNativeSafeLuminance())
    return (lighter + 0.05f) / (darker + 0.05f)
}

internal fun Color.sharedNativeSafeLuminance(): Float {
    return if (isSpecified) luminance() else 0f
}

internal fun BlockStyle.sharedNativeFlexHorizontalArrangement(): Arrangement.Horizontal =
    nativeFlexRowHorizontalArrangement(justifyContent, flexMainAxisGap)

internal fun BlockStyle.sharedNativeFlexVerticalArrangement(): Arrangement.Vertical =
    nativeFlexColumnVerticalArrangement(justifyContent, flexMainAxisGap)

internal fun BlockStyle.sharedNativeFlexVerticalAlignment(): Alignment.Vertical =
    nativeFlexRowVerticalAlignment(alignItems)

internal fun BlockStyle.sharedNativeFlexHorizontalAlignment(): Alignment.Horizontal =
    nativeFlexColumnHorizontalAlignment(alignItems)

internal fun Color.sharedNativeThemeColor(
    isDarkTheme: Boolean,
    isBackground: Boolean,
    background: Color,
    foreground: Color
): Color {
    return CssParser.adaptColorForTheme(
        color = this,
        isDarkTheme = isDarkTheme,
        isBackground = isBackground,
        themeBackground = background,
        themeText = foreground
    )
}

internal fun CssStyle.toRenderedSpanStyle(parentFontSizeSp: Float, tag: String? = null): SpanStyle {
    val resolvedFontSize = (spanStyle.fontSize.takeIfSpecified() ?: fontSize.takeIfSpecified())
        ?.resolveFontSizeSp(parentFontSizeSp)
    return spanStyle.copy(
        fontSize = resolvedFontSize ?: spanStyle.fontSize,
        fontFeatureSettings = resolveSharedReaderFontFeatureSettings(
            existingSettings = spanStyle.fontFeatureSettings,
            fontVariantNumeric = fontVariantNumeric
        ),
        baselineShift = sharedNativeBaselineShift(tag, verticalAlign?.let(::sharedNativeVerticalAlignEm))
            ?: spanStyle.baselineShift
    )
}

/**
 * The raise/lower an inline run needs, from `<sub>`/`<sup>` or from CSS
 * `vertical-align`.
 *
 * Callers pass the em ratio [verticalAlignEm] rather than the raw declaration:
 * the two units are not interchangeable (see [sharedNativeVerticalAlignEm]).
 */
internal fun sharedNativeBaselineShift(tag: String?, verticalAlignEm: Float?): BaselineShift? {
    return when (tag?.lowercase()) {
        "sub", "subscript" -> BaselineShift.Subscript
        "sup", "super", "superscript" -> BaselineShift.Superscript
        else -> verticalAlignEm?.let(::sharedNativeLengthBaselineShift)
    }
}

/**
 * Raise given as raw CSS `vertical-align`, for callers that still hold the text.
 */
internal fun sharedNativeBaselineShift(tag: String?, verticalAlign: String?): BaselineShift? =
    sharedNativeBaselineShift(tag, verticalAlign?.let(::sharedNativeVerticalAlignEm))

/**
 * CSS `vertical-align` length reduced to ems of the run's own font size.
 *
 * The two units both *look* like ems but are not: CSS measures the length
 * against the *line box*, Compose's [BaselineShift] against the run's own
 * ascent, and the difference is what a drop cap is made of. `.dropcap {
 * font-size: 2em; vertical-align: -0.12em }` — a sink of a tenth of a line,
 * which is how drop caps are authored — asks for that glyph to hang from the
 * baseline by about half its own height; taking -0.12 at face value moved it by
 * a sliver, invisible next to a cap the size of a line.
 */
internal fun sharedNativeVerticalAlignEm(value: String): Float? {
    val trimmed = value.trim().lowercase()
    return when {
        trimmed.endsWith("rem") -> trimmed.removeSuffix("rem").toFloatOrNull()?.times(SHARED_REM_TO_EM)
        trimmed.endsWith("em") -> trimmed.removeSuffix("em").toFloatOrNull()
        trimmed.endsWith("%") -> trimmed.removeSuffix("%").toFloatOrNull()?.div(100f)
        // Any other keyword (baseline, middle, top) leaves the run where it is.
        else -> null
    }?.takeUnless { it == 0f }
}

/**
 * `1rem` is the root font size, which this reader serves as the base text size,
 * so a rem length carries over as the same number of ems of the run.
 */
private const val SHARED_REM_TO_EM: Float = 1f

private fun sharedNativeLengthBaselineShift(verticalAlignEm: Float): BaselineShift? =
    BaselineShift(verticalAlignEm.coerceIn(-1f, 1f))

private const val SHARED_NATIVE_INLINE_MATH_ID_PREFIX = "shared-native-math:"

internal fun sharedNativeInlineMathId(index: Int): String = "$SHARED_NATIVE_INLINE_MATH_ID_PREFIX$index"

/** One registered inline-math position: id, placeholder geometry and svg source. */
internal data class SharedNativeInlineMathPlacement(
    val id: String,
    val placeholder: Placeholder,
    val svg: String
)

/**
 * Placeholder geometry for every inline-math span. MathJax SVGs carry ex-based
 * width/height/vertical-align; 1ex ~= 0.5em against the current font size.
 */
internal fun SemanticTextBlock.sharedNativeInlineMathPlacements(
    blockFontSizeSp: Float
): List<SharedNativeInlineMathPlacement> {
    val placements = mutableListOf<SharedNativeInlineMathPlacement>()
    spans.forEachIndexed { index, span ->
        val svg = span.mathSvg?.takeIf(String::isNotBlank) ?: return@forEachIndexed
        val metrics = svg.sharedNativeInlineMathMetrics(blockFontSizeSp)
        placements += SharedNativeInlineMathPlacement(
            id = sharedNativeInlineMathId(index),
            placeholder = Placeholder(
                width = metrics.widthSp.sp,
                height = metrics.heightSp.sp,
                placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
            ),
            svg = svg
        )
    }
    return placements
}

internal data class SharedNativeInlineMathMetrics(
    val widthSp: Float,
    val heightSp: Float
)

internal val inlineMathWidthRegex = Regex("""\bwidth="([0-9.]+)(ex|px|pt|em)"""")
internal val inlineMathHeightRegex = Regex("""\bheight="([0-9.]+)(ex|px|pt|em)"""")

internal fun String.sharedNativeInlineMathMetrics(fontSizeSp: Float): SharedNativeInlineMathMetrics {
    fun toEm(valueText: String, unit: String): Float {
        val value = valueText.toFloatOrNull() ?: return Float.NaN
        return when (unit) {
            "em" -> value
            "ex" -> value * 0.5f
            "px" -> value / 16f
            "pt" -> value / 12f
            else -> Float.NaN
        }
    }
    val width = inlineMathWidthRegex.find(this)?.groupValues
    val height = inlineMathHeightRegex.find(this)?.groupValues
    val widthEm = width?.let { toEm(it[1], it[2]) }?.takeUnless(Float::isNaN) ?: 2f
    val heightEm = height?.let { toEm(it[1], it[2]) }?.takeUnless(Float::isNaN) ?: 1f
    return SharedNativeInlineMathMetrics(
        widthSp = (widthEm * fontSizeSp).coerceAtLeast(4f),
        heightSp = (heightEm * fontSizeSp).coerceAtLeast(6f)
    )
}


/**
 * Draws one inline math SVG inside the text line. Uses the platform
 * `imageContent` renderer (Coil on Android) exactly like block-level math.
 */
@OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)
@Composable
internal fun SharedNativeInlineMathImage(
    svg: String,
    fontSizeSp: Float,
    imageContent: (@Composable (com.aryan.reader.paginatedreader.SemanticImage, Modifier) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val metrics = svg.sharedNativeInlineMathMetrics(fontSizeSp)
    if (imageContent == null) {
        androidx.compose.foundation.layout.Box(modifier = modifier)
        return
    }
    val image = remember(svg) {
        val encoded = with(kotlin.io.encoding.Base64.Default) {
            encode(svg.encodeToByteArray())
        }
        com.aryan.reader.paginatedreader.SemanticImage(
            path = "data:image/svg+xml;base64,$encoded",
            altText = null,
            intrinsicWidth = metrics.widthSp,
            intrinsicHeight = metrics.heightSp,
            style = com.aryan.reader.paginatedreader.CssStyle(),
            elementId = null,
            cfi = null,
            blockIndex = 0
        )
    }
    imageContent(image, modifier)
}

/**
 * `id -> InlineTextContent` map for this block's inline math spans. The ids
 * match [sharedNativeInlineMathId] used while building the annotated string.
 */
@Composable
internal fun SemanticTextBlock.sharedNativeInlineMathContents(
    blockFontSizeSp: Float,
    imageContent: (@Composable (com.aryan.reader.paginatedreader.SemanticImage, Modifier) -> Unit)?
): Map<String, InlineTextContent> {
    return remember(spans, blockFontSizeSp, imageContent) {
        val map = mutableMapOf<String, InlineTextContent>()
        spans.forEachIndexed { index, span ->
            val svg = span.mathSvg?.takeIf(String::isNotBlank) ?: return@forEachIndexed
            val metrics = svg.sharedNativeInlineMathMetrics(blockFontSizeSp)
            map[sharedNativeInlineMathId(index)] = InlineTextContent(
                placeholder = Placeholder(
                    width = metrics.widthSp.sp,
                    height = metrics.heightSp.sp,
                    placeholderVerticalAlign = PlaceholderVerticalAlign.TextCenter
                )
            ) { _ ->
                SharedNativeInlineMathImage(
                    svg = svg,
                    fontSizeSp = blockFontSizeSp,
                    imageContent = imageContent,
                    modifier = Modifier
                )
            }
        }
        map
    }
}
