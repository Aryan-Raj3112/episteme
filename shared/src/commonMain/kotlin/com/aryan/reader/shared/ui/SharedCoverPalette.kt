package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.min

/**
 * Two characteristic tones sampled from a book cover.
 *
 * The player tints its own surface with these instead of the theme's generic
 * containers, so two books do not open the same-looking player. They are only
 * ever used as low-alpha washes and as a 3dp ring, never as text or button
 * colours, which is what keeps them safe against any cover palette.
 */
internal data class SharedCoverPalette(
    val primary: Color,
    val secondary: Color,
)

private const val CoverHueBuckets = 12
private const val MinimumOpaqueAlpha = 128
private const val DeadPixelValue = 0.08f
private const val DeadPixelChroma = 0.06f
private const val PaperWhiteValue = 0.95f
private const val PaperWhiteSaturation = 0.10f
private const val MinimumHueWeightRatio = 0.02f
private const val SecondaryHueSeparation = 35f
private const val CompanionHueShift = 38f

/**
 * Picks the dominant and the most distinct secondary hue out of a decoded
 * cover.
 *
 * Pixels carry a weight of `saturation * value`, so a large flat white margin
 * or a black border cannot outvote the artwork, and dead (near-black,
 * paper-white) pixels are skipped outright. A cover with no usable hue at all
 * still yields a palette built from its average tone, so callers never have to
 * special-case greyscale art.
 *
 * Returns null only when there is nothing opaque to sample.
 */
internal fun sharedCoverPaletteFromPixels(
    pixels: IntArray,
    width: Int,
    height: Int,
): SharedCoverPalette? {
    val pixelCount = min(pixels.size, width * height)
    if (pixelCount <= 0) return null

    val bucketWeight = FloatArray(CoverHueBuckets)
    val bucketRed = FloatArray(CoverHueBuckets)
    val bucketGreen = FloatArray(CoverHueBuckets)
    val bucketBlue = FloatArray(CoverHueBuckets)
    var averageRed = 0f
    var averageGreen = 0f
    var averageBlue = 0f
    var opaquePixels = 0

    for (index in 0 until pixelCount) {
        val argb = pixels[index]
        if (((argb ushr 24) and 0xFF) < MinimumOpaqueAlpha) continue
        val red = ((argb shr 16) and 0xFF) / 255f
        val green = ((argb shr 8) and 0xFF) / 255f
        val blue = (argb and 0xFF) / 255f

        opaquePixels += 1
        averageRed += red
        averageGreen += green
        averageBlue += blue

        val hsv = Color(red, green, blue).toSharedHsvColor()
        val chroma = hsv.saturation * hsv.value
        if (hsv.value < DeadPixelValue || chroma < DeadPixelChroma) continue
        if (hsv.value > PaperWhiteValue && hsv.saturation < PaperWhiteSaturation) continue

        val bucket = (hsv.hue / 360f * CoverHueBuckets).toInt().coerceIn(0, CoverHueBuckets - 1)
        bucketWeight[bucket] += chroma
        bucketRed[bucket] += red * chroma
        bucketGreen[bucket] += green * chroma
        bucketBlue[bucket] += blue * chroma
    }

    if (opaquePixels == 0) return null

    val average = Color(averageRed / opaquePixels, averageGreen / opaquePixels, averageBlue / opaquePixels)
    if (bucketWeight.sum() < opaquePixels * MinimumHueWeightRatio) {
        return SharedCoverPalette(primary = average, secondary = sharedCoverCompanion(average))
    }

    val ranked = bucketWeight.indices
        .filter { bucketWeight[it] > 0f }
        .sortedByDescending { bucketWeight[it] }
    val primary = ranked.first().toBucketColor(bucketRed, bucketGreen, bucketBlue, bucketWeight)
    val primaryHue = primary.toSharedHsvColor().hue
    val secondary = ranked
        .drop(1)
        .map { it.toBucketColor(bucketRed, bucketGreen, bucketBlue, bucketWeight) }
        .firstOrNull { sharedHueDistance(primaryHue, it.toSharedHsvColor().hue) >= SecondaryHueSeparation }
        ?: sharedCoverCompanion(primary)

    return SharedCoverPalette(primary = primary, secondary = secondary)
}

private fun Int.toBucketColor(
    redSum: FloatArray,
    greenSum: FloatArray,
    blueSum: FloatArray,
    weight: FloatArray,
): Color {
    val total = weight[this].coerceAtLeast(0.0001f)
    return Color(redSum[this] / total, greenSum[this] / total, blueSum[this] / total)
}

/** A second tone that stays in the cover's family when it only has one hue. */
private fun sharedCoverCompanion(seed: Color): Color {
    val hsv = seed.toSharedHsvColor()
    return SharedHsvColor(
        hue = (hsv.hue + CompanionHueShift) % 360f,
        saturation = (hsv.saturation + 0.16f).coerceIn(0.18f, 0.78f),
        value = hsv.value.coerceIn(0.30f, 0.88f),
    ).toComposeColor()
}

private fun sharedHueDistance(first: Float, second: Float): Float {
    val raw = abs(first - second) % 360f
    return if (raw > 180f) 360f - raw else raw
}

/**
 * Softens a cover tone into something paintable behind text: pale and muted in
 * light mode, deep and slightly desaturated in dark mode. Hue is preserved so
 * the wash still reads as this book.
 */
internal fun sharedCoverWashColor(color: Color, isDark: Boolean): Color {
    val hsv = color.toSharedHsvColor()
    return if (isDark) {
        SharedHsvColor(
            hue = hsv.hue,
            saturation = hsv.saturation.coerceIn(0.28f, 0.62f),
            value = 0.36f,
        ).toComposeColor()
    } else {
        SharedHsvColor(
            hue = hsv.hue,
            saturation = hsv.saturation.coerceIn(0.20f, 0.48f),
            value = 0.90f,
        ).toComposeColor()
    }
}

/**
 * The saturated version of a cover tone, used for the progress ring and ticks.
 * Pushed dark in light mode and light in dark mode so a 3dp stroke keeps its
 * contrast against the wash.
 */
internal fun sharedCoverAccentColor(color: Color, isDark: Boolean): Color {
    val hsv = color.toSharedHsvColor()
    return SharedHsvColor(
        hue = hsv.hue,
        saturation = hsv.saturation.coerceIn(0.55f, 0.95f),
        value = if (isDark) 0.80f else 0.52f,
    ).toComposeColor()
}
