package com.aryan.reader.shared.reader

import kotlin.math.ceil
import kotlin.math.max

/** Android-benchmark heuristic used before a chapter has been measured by the paginator. */
fun estimateSharedChapterPageCount(
    htmlLength: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    fontSizePx: Float,
    lineHeightPx: Float,
    plainTextLength: Int = 0,
): Int {
    val viewportArea = viewportWidthPx * viewportHeightPx
    if (viewportArea <= 0) return 1

    val averageCharacterWidthPx = fontSizePx * 0.6f
    val characterArea = averageCharacterWidthPx * lineHeightPx
    val rawCharactersPerPage = viewportArea / characterArea
    val estimatedVisibleCharactersPerPage = (rawCharactersPerPage * 0.75f).toInt()
    if (estimatedVisibleCharactersPerPage <= 0) return 1

    // Prefer the stored plain-text count when the chapter HTML has been
    // evicted from the extraction cache. Lazy chapter lists only carry
    // `plainTextLength`; without it every unloaded chapter looked like one
    // page, so background measurement corrected the whole book by dozens of
    // pages immediately after opening a chapter. HTML is still the fallback
    // for cold/freshly imported books whose text length has not been indexed.
    val estimatedTextLength = if (plainTextLength > 0) {
        plainTextLength
    } else {
        (htmlLength * 0.6f).toInt()
    }
    return max(
        1,
        ceil(estimatedTextLength.toFloat() / estimatedVisibleCharactersPerPage).toInt(),
    )
}
