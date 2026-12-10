package com.aryan.reader.paginatedreader

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

fun measuredTextHeightForPagination(
    layoutHeightPx: Int,
    lastLineBottomPx: Float
): Int = maxOf(layoutHeightPx, ceil(lastLineBottomPx.toDouble()).toInt())

/**
 * The top margin a block contributes when it is placed on a page.
 *
 * A page that only exists because the previous one filled up drops the margin: browsers do not
 * carry a block's top margin across a break, and reserving it would make the measured page
 * disagree with the rendered one. A chapter's first page is not such a break — it is the top
 * of a new document, so its first block keeps the margin the book asked for, exactly as the
 * WebView draws it (Exhalation's copyright page opens with the book's 10% top pad).
 */
fun effectiveTopMarginPxForPagination(
    isAfterPageBreak: Boolean,
    currentTopMarginPx: Float
): Float = if (isAfterPageBreak) 0f else currentTopMarginPx

fun collapsedVerticalMarginPxForPagination(
    previousBottomMarginPx: Float?,
    currentTopMarginPx: Float
): Int {
    val currentTop = currentTopMarginPx.coerceAtLeast(0f)
    val collapsed = previousBottomMarginPx?.let { previousBottom ->
        maxOf(previousBottom.coerceAtLeast(0f), currentTop)
    } ?: currentTop
    return collapsed.roundToInt()
}

fun availableBlockWidthPxForPagination(
    containerWidthPx: Int,
    marginLeftPx: Float,
    marginRightPx: Float,
    isCenterAligned: Boolean
): Float {
    if (isCenterAligned) return containerWidthPx.toFloat().coerceAtLeast(0f)
    return (containerWidthPx.toFloat() - marginLeftPx.coerceAtLeast(0f) - marginRightPx.coerceAtLeast(0f))
        .coerceAtLeast(0f)
}

fun parseSvgDimension(
    dimension: String?,
    fontSizePx: Float,
    containerWidthPx: Int,
    density: Density
): Float? {
    if (dimension.isNullOrBlank()) return null
    // Results are consumed as physical pixels (callers pass px-space font sizes and
    // container widths), so density-independent CSS units are scaled up here.
    return when {
        dimension.endsWith("ex") -> dimension.removeSuffix("ex").toFloatOrNull()?.let { it * 0.5f * fontSizePx }
        dimension.endsWith("em") -> dimension.removeSuffix("em").toFloatOrNull()?.let { it * fontSizePx }
        dimension.endsWith("px") -> dimension.removeSuffix("px").toFloatOrNull()?.let { it * density.density }
        dimension.endsWith("pt") -> dimension.removeSuffix("pt").toFloatOrNull()?.let { it * 1.333f * density.density }
        dimension.endsWith("%") -> dimension.removeSuffix("%").toFloatOrNull()?.let { (it / 100f) * containerWidthPx }
        else -> dimension.toFloatOrNull()?.let { it * density.density }
    }
}

fun centeredTextSafetyPaddingPx(
    style: TextStyle,
    density: Density,
    enabled: Boolean = true
): Int {
    if (!enabled || style.textAlign != TextAlign.Center) return 0

    val fallbackLineHeight = if (style.fontSize.isSpecified) {
        style.fontSize * 1.2f
    } else {
        16.sp * 1.2f
    }
    val effectiveLineHeight = if (style.lineHeight.isSpecified) style.lineHeight else fallbackLineHeight
    return with(density) { effectiveLineHeight.toPx().roundToInt() }
}

/**
 * CSS that asks for the image's declared size rather than "grow past it".
 *
 * `max-width: 100%`/`auto` (or a px cap) only bounds an image; the book's own
 * `width: 60%` or `width: 240px` is a request the publisher spelled out, and
 * pagination honours it as a fixed size. This is also how
 * [isProportionalImageWidth] tells a width constraint from a size request.
 */
private val imageWidthContainKeywords = setOf("max-content", "min-content", "fit-content")

/**
 * Whether a resolved CSS `width` is a *proportion* of the available width
 * (`60%`, `66.66%`) rather than an absolute length.
 *
 * The width is already resolved to dp against the same container width the
 * image is laid out in, so the container width can be recovered from it
 * within rounding error. Image sizing keys off this: a percentage width is the
 * publisher saying "this picture takes 60% of the measure", which relative to
 * the image's own intrinsic size is *larger* than the default contain-fit only
 * when the picture is narrower than the page. Capping such an image at its
 * intrinsic dp size, as [intrinsicImageWidthPx] does for a bare `<img>`, drew
 * it far smaller than the book asked for.
 */
fun isProportionalImageWidth(widthPx: Float, containerWidthPx: Float): Boolean {
    val container = containerWidthPx.takeIf { it > 0f } ?: return false
    val fraction = widthPx / container
    if (fraction <= 0f || fraction > 1.001f) return false
    return abs(widthPx / (fraction.roundToHundredthsOrSelf() * container) - 1f) <= 0.01f
}

private fun Float.roundToHundredthsOrSelf(): Float = (this * 10_000f).roundToInt() / 10_000f

fun intrinsicImageWidthPx(
    intrinsicWidth: Float,
    density: Density,
    maxWidthPx: Float
): Float {
    if (intrinsicWidth <= 0f || maxWidthPx <= 0f) return 0f
    return with(density) { intrinsicWidth.dp.toPx() }.coerceAtMost(maxWidthPx)
}

/**
 * Fraction of the page height an image may occupy.
 *
 * Shared by the paginator's measure pass (`measureImageSize`) and the reader's render pass
 * (`sharedNativeImageRenderSizePx`), which is the whole point: if the two disagree about the
 * bound, a tall image is measured into one box and rendered into another and overflows the page.
 * Android gets the same guarantee from `ImageBlock.expectedHeight`, which the paginator fills
 * with its contain-fit height and the renderer reads back.
 */
const val ImagePageHeightFraction = 0.86f

/** The contain-fit height budget for an image on a page of [pageHeightPx]. */
fun imagePageHeightBudgetPx(pageHeightPx: Int): Float =
    (pageHeightPx * ImagePageHeightFraction).roundToInt().coerceAtLeast(24).toFloat()
