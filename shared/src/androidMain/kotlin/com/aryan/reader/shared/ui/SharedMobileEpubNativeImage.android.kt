package com.aryan.reader.shared.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import coil.ImageLoader
import coil.decode.SvgDecoder
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual suspend fun decodeSharedMobileEpubImage(
    bytes: ByteArray,
    isSvg: Boolean,
    targetDimensionPx: Int,
): ImageBitmap? {
    val target = targetDimensionPx.coerceAtLeast(1)
    if (isSvg) {
        val context = sharedAndroidMobileApplicationContext() ?: return null
        return withContext(Dispatchers.IO) {
            val loader = ImageLoader.Builder(context)
                .components { add(SvgDecoder.Factory()) }
                .build()
            try {
                val result = loader.execute(
                    ImageRequest.Builder(context)
                        .data(bytes)
                        .size(target, target)
                        .allowHardware(false)
                        .build(),
                ) as? SuccessResult
                result?.drawable?.toBitmap()?.asImageBitmap()
            } finally {
                loader.shutdown()
            }
        }
    }
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = BitmapFactory.Options().apply {
            inSampleSize = sharedAndroidImageSampleSize(bounds.outWidth, bounds.outHeight, target)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }.getOrNull()
}

internal fun sharedAndroidImageSampleSize(width: Int, height: Int, targetDimensionPx: Int): Int {
    if (width <= 0 || height <= 0) return 1
    val target = targetDimensionPx.coerceAtLeast(1)
    var sample = 1
    while (maxOf(width, height) / sample > target) {
        sample *= 2
    }
    return sample
}
