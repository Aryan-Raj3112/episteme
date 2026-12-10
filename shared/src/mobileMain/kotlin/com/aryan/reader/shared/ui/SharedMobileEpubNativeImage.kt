package com.aryan.reader.shared.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import com.aryan.reader.paginatedreader.SemanticImage
import com.aryan.reader.shared.LocalEInkDisplay
import com.aryan.reader.shared.reader.parseSharedEpubResourceUrl
import com.aryan.reader.shared.reader.resolveSharedEpubResourceBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * A small byte-budgeted LRU for decoded reader images. The old cache capped the
 * entry count only, so a book full of full-resolution images could retain
 * hundreds of megabytes.
 */
private object SharedMobileEpubNativeImageLoader {
    private const val MaxConcurrentDecodes = 2

    private val cache = SharedReaderImageBitmapCache()
    private val decodePermits = Semaphore(MaxConcurrentDecodes)

    /**
     * Serializes work for the same path. A reader page can be recomposed (and
     * re-launched) while its first decode is still running; without this, both
     * callers read and decode the same bytes and only one result survives.
     *
     * Entries are kept for the process lifetime. There is one small mutex per
     * image path, which is bounded by the number of images a session opens.
     */
    private val locksMutex = Mutex()
    private val pathLocks = mutableMapOf<Int, Mutex>()

    fun peek(path: String, targetDimensionPx: Int): ImageBitmap? =
        cache.peek(path, targetDimensionPx)

    suspend fun load(path: String, targetDimensionPx: Int): ImageBitmap? {
        cache.peek(path, targetDimensionPx)?.let { return it }
        // Hash collisions only serialize unrelated decodes; they can never return
        // the wrong bitmap because the cache itself is keyed by the full path.
        val pathLock = pathLocks.forPath(path.hashCode())
        return pathLock.withLock {
            // Another caller may have completed the decode while this one waited.
            cache.peek(path, targetDimensionPx)?.let { return@withLock it }
            val source = SharedMobileEpubNativeImageSource.from(path) ?: return@withLock null
            val bitmap = decodePermits.withPermit {
                val bytes = withContext(Dispatchers.Default) { source.readBytes() }
                    ?: return@withPermit null
                withContext(Dispatchers.Default) {
                    decodeSharedMobileEpubImage(
                        bytes = bytes,
                        isSvg = source.isSvg,
                        targetDimensionPx = targetDimensionPx,
                    )
                }
            } ?: return@withLock null
            cache.put(path, bitmap, targetDimensionPx)
            bitmap
        }
    }

    private suspend fun MutableMap<Int, Mutex>.forPath(pathHash: Int): Mutex =
        locksMutex.withLock { getOrPut(pathHash) { Mutex() } }
}

internal expect suspend fun decodeSharedMobileEpubImage(
    bytes: ByteArray,
    isSvg: Boolean,
    targetDimensionPx: Int,
): ImageBitmap?

private class SharedMobileEpubNativeImageSource(
    val key: String,
    private val isSvgValue: Boolean,
    private val readBytesBlock: () -> ByteArray?,
) {
    fun readBytes(): ByteArray? = readBytesBlock()

    val isSvg: Boolean
        get() = isSvgValue

    companion object {
        @OptIn(ExperimentalEncodingApi::class)
        fun from(path: String): SharedMobileEpubNativeImageSource? {
            val reference = parseSharedEpubResourceUrl(path)
            if (reference != null) {
                return SharedMobileEpubNativeImageSource(
                    key = path,
                    isSvgValue = reference.entryPath.substringBefore('?').substringBefore('#')
                        .endsWith(".svg", ignoreCase = true),
                    readBytesBlock = { resolveSharedEpubResourceBytes(path) },
                )
            }
            if (!path.startsWith("data:image/", ignoreCase = true)) return null
            val comma = path.indexOf(',')
            if (comma <= 5) return null
            val metadata = path.substring(5, comma)
            if (!metadata.contains(";base64", ignoreCase = true)) return null
            val payload = path.substring(comma + 1)
            return SharedMobileEpubNativeImageSource(
                key = path,
                isSvgValue = metadata.substringBefore(';').equals("image/svg+xml", ignoreCase = true),
                readBytesBlock = { runCatching { Base64.Default.decode(payload) }.getOrNull() },
            )
        }
    }
}

@Composable
fun SharedMobileEpubNativeImage(
    image: SemanticImage,
    modifier: Modifier = Modifier,
    decodeMaxWidthPx: Int = SharedReaderImageMaxDecodeDimensionPx,
    decodeMaxHeightPx: Int = SharedReaderImageMaxDecodeDimensionPx,
) {
    // The cache is keyed by path and uses a byte budget. Figuring out the target
    // size from the caller's viewport lets the decoder throw away pixels the
    // reader will never draw instead of allocating the full-resolution bitmap.
    val targetDimension = remember(decodeMaxWidthPx, decodeMaxHeightPx) {
        sharedReaderImageDecodeDimension(decodeMaxWidthPx, decodeMaxHeightPx)
    }
    var bitmap by remember(image.path, targetDimension) {
        mutableStateOf(SharedMobileEpubNativeImageLoader.peek(image.path, targetDimension))
    }

    LaunchedEffect(image.path, targetDimension) {
        if (bitmap == null) {
            bitmap = SharedMobileEpubNativeImageLoader.load(image.path, targetDimension)
        }
    }

    val eInk = LocalEInkDisplay.current.monochromeContent
    val currentBitmap = bitmap
    val isDecorative = image.altText != null && image.altText.isBlank()
    if (currentBitmap != null) {
        Image(
            bitmap = currentBitmap,
            contentDescription = image.altText
                ?.takeIf { it.isNotBlank() }
                ?: if (isDecorative) null else "Image from EPUB",
            modifier = modifier,
            contentScale = image.sharedNativeImageContentScale(),
            colorFilter = image.sharedNativeImageColorFilter(eInk)
        )
    } else if (isDecorative) {
        Spacer(modifier = modifier)
    } else {
        Text(
            text = image.altText?.takeIf { it.isNotBlank() } ?: image.path.substringAfterLast('/').substringAfterLast('\\'),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier,
            style = MaterialTheme.typography.bodySmall
        )
    }
}
