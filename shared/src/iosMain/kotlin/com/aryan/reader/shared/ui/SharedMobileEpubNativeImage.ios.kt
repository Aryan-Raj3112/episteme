package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Color
import org.jetbrains.skia.Data
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM
import org.jetbrains.skia.svg.SVGLengthContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal actual suspend fun decodeSharedMobileEpubImage(
    bytes: ByteArray,
    isSvg: Boolean,
    targetDimensionPx: Int,
): ImageBitmap? {
    val target = targetDimensionPx.coerceAtLeast(1)
    if (isSvg) decodeIosSvg(bytes, target)?.let { return it }
    return decodeIosBitmap(bytes, target)
}

/**
 * Decodes straight to the largest dimension the page can draw. Skia's codec can
 * read scaled pixels, so a 3000px scan does not become a 3000px bitmap just to
 * fill a phone-width page.
 */
private fun decodeIosBitmap(bytes: ByteArray, targetDimensionPx: Int): ImageBitmap? {
    var data: Data? = null
    var codec: Codec? = null
    var bitmap: Bitmap? = null
    return runCatching {
        data = Data.makeFromBytes(bytes)
        codec = Codec.makeFromData(data!!)
        val sourceWidth = codec!!.width
        val sourceHeight = codec.height
        if (sourceWidth <= 0 || sourceHeight <= 0) return@runCatching null
        val scale = min(
            1f,
            targetDimensionPx.toFloat() / max(sourceWidth.toFloat(), sourceHeight.toFloat()).toFloat(),
        )
        val outputWidth = (sourceWidth * scale).roundToInt().coerceAtLeast(1)
        val outputHeight = (sourceHeight * scale).roundToInt().coerceAtLeast(1)
        bitmap = Bitmap().apply {
            if (!allocN32Pixels(outputWidth, outputHeight, opaque = false)) return@runCatching null
        }
        codec!!.readPixels(bitmap!!)
        bitmap!!.asComposeImageBitmap()
    }.getOrNull().also {
        // The returned ImageBitmap wraps the Skia bitmap, so only release the codec/data here.
        codec?.close()
        data?.close()
    }
}

private fun decodeIosSvg(bytes: ByteArray, targetDimensionPx: Int): ImageBitmap? {
    var data: Data? = null
    var dom: SVGDOM? = null
    var surface: Surface? = null
    return runCatching {
        data = Data.makeFromBytes(bytes)
        dom = SVGDOM(data!!)
        val root = dom?.root
        val viewBox = root?.viewBox
        val intrinsic = root?.getIntrinsicSize(SVGLengthContext(DefaultSvgViewportPx, DefaultSvgViewportPx))
        val intrinsicWidth = (intrinsic?.x?.takeIf { it.isFinite() && it > 0f }
            ?: viewBox?.width?.takeIf { it.isFinite() && it > 0f }
            ?: DefaultSvgViewportPx)
        val intrinsicHeight = (intrinsic?.y?.takeIf { it.isFinite() && it > 0f }
            ?: viewBox?.height?.takeIf { it.isFinite() && it > 0f }
            ?: DefaultSvgViewportPx)
        val scale = min(
            1f,
            targetDimensionPx.toFloat() / max(intrinsicWidth, intrinsicHeight).toFloat(),
        )
        val width = (intrinsicWidth * scale).roundToInt().coerceIn(1, MaxSvgRasterDimensionPx)
        val height = (intrinsicHeight * scale).roundToInt().coerceIn(1, MaxSvgRasterDimensionPx)
        dom?.setContainerSize(width.toFloat(), height.toFloat())
        surface = Surface.makeRasterN32Premul(width, height)
        surface!!.canvas.clear(Color.TRANSPARENT)
        dom?.render(surface!!.canvas)
        surface!!.makeImageSnapshot().toComposeImageBitmap()
    }.getOrNull().also {
        surface?.close()
        dom?.close()
        data?.close()
    }
}

private const val DefaultSvgViewportPx = 512f
private const val MaxSvgRasterDimensionPx = 4096
