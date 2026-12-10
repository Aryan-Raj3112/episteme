package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal const val BookCoverOriginalMaxBytes = 1_572_864L
internal const val BookCoverOriginalMaxDimension = 3000
internal const val BookCoverReencodeMaxDimension = 1600
internal const val BookCoverJpegQuality = 90

/**
 * Keeps a cover's original bytes only when they are already a sane display source.
 * Anything larger is decoded once at the re-encode size and written as JPEG, so a
 * library of scans or comic pages cannot turn the cover directory into gigabytes.
 */
internal fun normalizeBookCoverBytesWithSkia(bytes: ByteArray): ByteArray? {
    if (bytes.isEmpty()) return null
    val data = runCatching { Data.makeFromBytes(bytes) }.getOrNull() ?: return null
    try {
        val codec = runCatching { Codec.makeFromData(data) }.getOrNull() ?: return null
        try {
            val sourceWidth = codec.width
            val sourceHeight = codec.height
            if (sourceWidth <= 0 || sourceHeight <= 0) return null
            if (
                bytes.size.toLong() <= BookCoverOriginalMaxBytes &&
                sourceWidth <= BookCoverOriginalMaxDimension &&
                sourceHeight <= BookCoverOriginalMaxDimension
            ) {
                return bytes
            }
            val scale = min(
                BookCoverReencodeMaxDimension.toFloat() / sourceWidth.toFloat(),
                BookCoverReencodeMaxDimension.toFloat() / sourceHeight.toFloat(),
            ).coerceAtMost(1f)
            val outputWidth = (sourceWidth * scale).roundToInt().coerceAtLeast(1)
            val outputHeight = (sourceHeight * scale).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap()
            if (!bitmap.allocN32Pixels(outputWidth, outputHeight, false)) {
                bitmap.close()
                return reencodeFullSizeCover(bytes)
            }
            val read = runCatching { codec.readPixels(bitmap) }.isSuccess
            val encoded = if (read) {
                runCatching {
                    Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.JPEG, BookCoverJpegQuality)
                }.getOrNull()
            } else {
                null
            }
            bitmap.close()
            if (encoded != null) return encoded.bytes
        } finally {
            codec.close()
        }
    } finally {
        data.close()
    }
    return reencodeFullSizeCover(bytes)
}

private fun reencodeFullSizeCover(bytes: ByteArray): ByteArray? {
    val image = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return null
    val sourceWidth = image.width
    val sourceHeight = image.height
    if (sourceWidth <= 0 || sourceHeight <= 0) return null
    val scale = min(
        BookCoverReencodeMaxDimension.toFloat() / sourceWidth.toFloat(),
        BookCoverReencodeMaxDimension.toFloat() / sourceHeight.toFloat(),
    ).coerceAtMost(1f)
    val outputWidth = (sourceWidth * scale).roundToInt().coerceAtLeast(1)
    val outputHeight = (sourceHeight * scale).roundToInt().coerceAtLeast(1)
    val surface = Surface.makeRasterN32Premul(outputWidth, outputHeight)
    return try {
        surface.canvas.scale(outputWidth.toFloat() / sourceWidth, outputHeight.toFloat() / sourceHeight)
        surface.canvas.drawImage(image, 0f, 0f)
        surface.makeImageSnapshot()
            .encodeToData(EncodedImageFormat.JPEG, BookCoverJpegQuality)
            ?.bytes
    } catch (_: Exception) {
        null
    } finally {
        surface.close()
    }
}

/**
 * Decodes an encoded cover into at least the requested view box.
 *
 * Skia's codec can read scaled pixels directly, so a 3000px original does not have
 * to become a 3000px bitmap just to fill a 480px cell. If a codec refuses the
 * scaled read, the fallback still downsizes before handing the result to Compose.
 * The result is never upscaled beyond the source.
 */
internal fun decodeBookCoverBytesWithSkia(
    bytes: ByteArray,
    targetWidthPx: Int,
    targetHeightPx: Int,
): ImageBitmap? {
    if (bytes.isEmpty()) return null
    val targetWidth = targetWidthPx.coerceAtLeast(1)
    val targetHeight = targetHeightPx.coerceAtLeast(1)
    val data = runCatching { Data.makeFromBytes(bytes) }.getOrNull() ?: return null
    try {
        val codec = runCatching { Codec.makeFromData(data) }.getOrNull() ?: return null
        try {
            val sourceWidth = codec.width
            val sourceHeight = codec.height
            if (sourceWidth <= 0 || sourceHeight <= 0) return null
            val scale = max(
                targetWidth.toFloat() / sourceWidth.toFloat(),
                targetHeight.toFloat() / sourceHeight.toFloat(),
            ).coerceAtMost(1f)
            val outputWidth = (sourceWidth * scale).roundToInt().coerceAtLeast(1)
            val outputHeight = (sourceHeight * scale).roundToInt().coerceAtLeast(1)
            val bitmap = Bitmap()
            if (!bitmap.allocN32Pixels(outputWidth, outputHeight, false)) {
                bitmap.close()
                return null
            }
            val scaled = runCatching {
                codec.readPixels(bitmap)
                bitmap.asComposeImageBitmap()
            }.getOrNull()
            if (scaled != null) return scaled
            bitmap.close()
            return decodeFullSizeCover(bytes, outputWidth, outputHeight)
        } finally {
            codec.close()
        }
    } finally {
        data.close()
    }
}

private fun decodeFullSizeCover(
    bytes: ByteArray,
    targetWidthPx: Int,
    targetHeightPx: Int,
): ImageBitmap? {
    val image = runCatching { Image.makeFromEncoded(bytes) }.getOrNull() ?: return null
    val sourceWidth = image.width
    val sourceHeight = image.height
    if (sourceWidth <= 0 || sourceHeight <= 0) return null
    val scale = min(
        1f,
        min(
            targetWidthPx.toFloat() / sourceWidth.toFloat(),
            targetHeightPx.toFloat() / sourceHeight.toFloat(),
        ),
    )
    val outputWidth = (sourceWidth * scale).roundToInt().coerceAtLeast(1)
    val outputHeight = (sourceHeight * scale).roundToInt().coerceAtLeast(1)
    if (outputWidth == sourceWidth && outputHeight == sourceHeight) {
        return runCatching { image.toComposeImageBitmap() }.getOrNull()
    }
    val surface = Surface.makeRasterN32Premul(outputWidth, outputHeight)
    return try {
        surface.canvas.scale(outputWidth.toFloat() / sourceWidth, outputHeight.toFloat() / sourceHeight)
        surface.canvas.drawImage(image, 0f, 0f)
        surface.makeImageSnapshot().toComposeImageBitmap()
    } catch (_: Exception) {
        null
    } finally {
        surface.close()
    }
}
