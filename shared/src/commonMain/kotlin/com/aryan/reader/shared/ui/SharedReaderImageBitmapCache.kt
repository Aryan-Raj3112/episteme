package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A byte-budgeted LRU for decoded reader images. A count-only cap lets a book
 * with full-resolution scans retain hundreds of megabytes of bitmaps.
 */
internal class SharedReaderImageBitmapCache(
    private val maxBytes: Long = 64L * 1024L * 1024L,
    private val maxEntries: Int = 64,
) {
    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, Entry>()
    private var totalBytes: Long = 0L

    private data class Entry(
        val bitmap: ImageBitmap,
        val bytes: Long,
        val targetDimensionPx: Int,
    )

    /**
     * Called from composition. It must not read the EPUB or wait on an
     * in-flight decode, so a contended lock reports a miss.
     */
    fun peek(path: String, targetDimensionPx: Int = 0): ImageBitmap? {
        if (!mutex.tryLock()) return null
        return try {
            val entry = entries.remove(path) ?: return null
            if (entry.targetDimensionPx < targetDimensionPx) {
                totalBytes -= entry.bytes
                return null
            }
            entries[path] = entry
            entry.bitmap
        } finally {
            mutex.unlock()
        }
    }

    suspend fun put(path: String, bitmap: ImageBitmap, targetDimensionPx: Int = 0) {
        mutex.withLock {
            entries.remove(path)?.let { previous ->
                totalBytes -= previous.bytes
            }
            val decodedBytes = bitmap.width.toLong() * bitmap.height.toLong() * 4L
            entries[path] = Entry(bitmap, decodedBytes, targetDimensionPx)
            totalBytes += decodedBytes
            trim()
        }
    }

    internal fun cachedEntryCount(): Int = entries.size
    internal fun cachedBytes(): Long = totalBytes

    private fun trim() {
        while ((totalBytes > maxBytes || entries.size > maxEntries) && entries.isNotEmpty()) {
            val eldest = entries.entries.first()
            entries.remove(eldest.key)
            totalBytes -= eldest.value.bytes
        }
    }
}
