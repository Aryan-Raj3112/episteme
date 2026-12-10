package com.aryan.reader.shared.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

internal actual fun bookCoverFileStamp(path: String): String? {
    val file = File(path)
    if (!file.isFile) return null
    return "${file.length()}:${file.lastModified()}"
}

internal actual fun decodeBookCoverBitmap(
    path: String,
    targetWidthPx: Int,
    targetHeightPx: Int,
): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val targetWidth = targetWidthPx.coerceAtLeast(1)
    val targetHeight = targetHeightPx.coerceAtLeast(1)
    val scale = max(
        targetWidth.toFloat() / bounds.outWidth.toFloat(),
        targetHeight.toFloat() / bounds.outHeight.toFloat(),
    ).coerceAtMost(1f)
    val outputWidth = (bounds.outWidth * scale).roundToInt().coerceAtLeast(1)
    val outputHeight = (bounds.outHeight * scale).roundToInt().coerceAtLeast(1)

    var sampleSize = 1
    while (
        bounds.outWidth / (sampleSize * 2) >= outputWidth &&
        bounds.outHeight / (sampleSize * 2) >= outputHeight
    ) {
        sampleSize *= 2
    }

    val decoded = BitmapFactory.decodeFile(
        path,
        BitmapFactory.Options().apply { inSampleSize = sampleSize },
    ) ?: return null
    if (decoded.width == outputWidth && decoded.height == outputHeight) {
        return decoded.asImageBitmap()
    }

    val scaled = runCatching {
        Bitmap.createScaledBitmap(decoded, outputWidth, outputHeight, true)
    }.getOrNull()
    if (scaled == null) {
        decoded.recycle()
        return null
    }
    if (scaled !== decoded) decoded.recycle()
    return scaled.asImageBitmap()
}
