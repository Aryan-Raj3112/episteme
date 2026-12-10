package com.aryan.reader.shared.reader

import androidx.compose.ui.text.style.TextAlign

/**
 * Alignment of a body paragraph.
 *
 * The publication's own alignment is the baseline. Android pagination deliberately
 * renders "justified" text left-aligned, because the Compose paginator measures and
 * breaks lines differently from a justified layout; a reader who explicitly picks
 * justify is the one case that is honoured.
 */
fun resolvePaginatedReaderTextAlign(
    cssTextAlign: TextAlign,
    userTextAlign: TextAlign? = null
): TextAlign = when {
    userTextAlign != null -> userTextAlign
    cssTextAlign == TextAlign.Justify -> TextAlign.Left
    else -> cssTextAlign
}

internal fun resolveSharedReaderTextAlign(
    cssTextAlign: TextAlign,
    fallbackTextAlign: TextAlign
): TextAlign {
    return when {
        fallbackTextAlign.isExplicitSharedReaderTextAlign() -> fallbackTextAlign
        cssTextAlign == TextAlign.Unspecified -> fallbackTextAlign
        cssTextAlign == TextAlign.Justify -> TextAlign.Left
        else -> cssTextAlign
    }
}

private fun TextAlign.isExplicitSharedReaderTextAlign(): Boolean {
    return this != TextAlign.Start &&
        this != TextAlign.Unspecified
}

internal fun resolveSharedReaderFontFeatureSettings(
    existingSettings: String?,
    fontVariantNumeric: String?
): String? {
    val existing = existingSettings
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val numericFeatures = fontVariantNumeric
        ?.lowercase()
        ?.split(Regex("\\s+"))
        ?.mapNotNull { token ->
            when (token) {
                "lining-nums" -> "lnum"
                "oldstyle-nums" -> "onum"
                "proportional-nums" -> "pnum"
                "tabular-nums" -> "tnum"
                "diagonal-fractions" -> "frac"
                "stacked-fractions" -> "afrc"
                "ordinal" -> "ordn"
                "slashed-zero" -> "zero"
                else -> null
            }
        }
        ?.distinct()
        ?.map { feature -> "\"$feature\" on" }
        ?.takeIf { it.isNotEmpty() }
        ?.joinToString(", ")

    return listOfNotNull(existing, numericFeatures)
        .joinToString(", ")
        .takeIf { it.isNotBlank() }
}
