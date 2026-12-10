package com.aryan.reader.shared.ui

internal const val SharedReaderImageMaxDecodeDimensionPx = 2048
private const val SharedReaderImageMinDecodeDimensionPx = 256
private const val SharedReaderImageDecodeDimensionStepPx = 256

/**
 * Quantizes the requested display size so small viewport changes do not cause a
 * fresh decode, while still keeping the decoded bitmap close to the draw size.
 */
internal fun sharedReaderImageDecodeDimension(maxWidthPx: Int, maxHeightPx: Int): Int {
    val largest = maxOf(maxWidthPx, maxHeightPx)
        .coerceAtMost(SharedReaderImageMaxDecodeDimensionPx)
        .coerceAtLeast(SharedReaderImageMinDecodeDimensionPx)
    val buckets = (largest + SharedReaderImageDecodeDimensionStepPx - 1) / SharedReaderImageDecodeDimensionStepPx
    return (buckets * SharedReaderImageDecodeDimensionStepPx)
        .coerceAtMost(SharedReaderImageMaxDecodeDimensionPx)
}
