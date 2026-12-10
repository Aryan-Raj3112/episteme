package com.aryan.reader.shared.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import com.aryan.reader.shared.LIBRARY_COVER_LOG_TAG
import com.aryan.reader.shared.reader.writeSharedReaderDiagnostic
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Safety cap for a single displayed cover. Views larger than this are downscaled. */
internal const val BookCoverMaxDecodeDimensionPx = 2048

/** Roughly two screens of a dense grid. */
internal const val BookCoverMaxEntries = 160

/** Decoded cover budget. At 480x720 a slot is ~1.4MB, so this holds a useful working set. */
internal const val BookCoverCacheBudgetBytes = 64L * 1024L * 1024L

/**
 * Decode requests are bucketed to this edge. Cells move within a few pixels as a layout settles;
 * keying on every exact pixel would decode and store the same cover repeatedly.
 */
internal const val BookCoverSizeBucketPx = 64

/**
 * Decoding is CPU+IO bound; more slots than this just trades memory for latency.
 */
private const val BookCoverMaxConcurrentDecodes = 2

/**
 * Identity of the bytes currently at [path], or null when nothing is there.
 *
 * Cover files are rewritten *in place* (iOS persists to `Covers/<bookId>.<ext>`),
 * so a path alone does not identify its contents. Keying a cache on the path
 * alone makes a replaced cover unreachable until the process restarts, which is
 * the iOS/Android divergence this cache removes.
 */
internal expect fun bookCoverFileStamp(path: String): String?

/**
 * Decodes [path] into a bitmap that at least covers [targetWidthPx] x [targetHeightPx],
 * without upscaling past the source and without decoding the full original when a
 * sampled decode can satisfy the request.
 */
internal expect fun decodeBookCoverBitmap(
    path: String,
    targetWidthPx: Int,
    targetHeightPx: Int,
): ImageBitmap?

/**
 * The draw size, in physical pixels, a cover should be decoded for.
 *
 * The decoder chooses the exact output aspect from the source, so this only needs
 * to be the view box. Values are rounded up to [BookCoverSizeBucketPx] and capped at
 * [maxDimensionPx] to keep one very large hero from allocating a full-screen bitmap.
 */
internal data class BookCoverDecodeTarget(val widthPx: Int, val heightPx: Int)

internal fun coverDecodeTarget(
    widthPx: Int,
    heightPx: Int,
    maxDimensionPx: Int = BookCoverMaxDecodeDimensionPx,
): BookCoverDecodeTarget {
    val safeWidth = when {
        widthPx > 0 -> widthPx
        heightPx > 0 -> (heightPx * 2 / 3).coerceAtLeast(1)
        else -> 512
    }
    val safeHeight = when {
        heightPx > 0 -> heightPx
        widthPx > 0 -> (widthPx * 3 / 2).coerceAtLeast(1)
        else -> 512
    }
    val cap = maxDimensionPx.coerceAtLeast(BookCoverSizeBucketPx)
    val scale = min(1f, cap.toFloat() / max(safeWidth, safeHeight).toFloat())
    return BookCoverDecodeTarget(
        widthPx = bucket((safeWidth * scale).roundToInt().coerceAtLeast(1)),
        heightPx = bucket((safeHeight * scale).roundToInt().coerceAtLeast(1)),
    )
}

private fun bucket(value: Int): Int =
    ((value + BookCoverSizeBucketPx - 1) / BookCoverSizeBucketPx) * BookCoverSizeBucketPx

/**
 * In-memory cover cache shared by every platform, so iOS, Android and desktop all
 * get the behaviour Android's Coil pipeline provides: a decoded bitmap that
 * survives scrolling, is reused across screens, downsampled to the size it is
 * drawn at, re-read when the file on disk changes, and decoded off the
 * composition thread.
 *
 * Entries are keyed by path *and* decode target, because the same 1200px source is
 * a 44dp thumbnail in one place and a full-width hero in another. The table is
 * immutable and swapped wholesale on write, so [peek] is a lock-free read on the
 * composition thread and a decode racing another decode cannot corrupt it.
 * Copy-on-write is affordable because a write only happens on a cache miss, which
 * is immediately preceded by a far more expensive decode.
 *
 * Eviction is oldest-insertion-first, but bounded by decoded bytes as well as
 * entries. A byte budget is what actually prevents a tablet grid of large covers
 * from retaining hundreds of megabytes; an entry count alone cannot.
 */
internal object BookCoverImageCache {
    private data class Key(val path: String, val widthPx: Int, val heightPx: Int)

    private class Entry(val stamp: String, val bitmap: ImageBitmap) {
        val byteCount: Long = bitmap.width.toLong() * bitmap.height.toLong() * 4L
    }

    private val decodeSlots = Semaphore(BookCoverMaxConcurrentDecodes)
    private val cacheLock = Mutex()
    private var entries by mutableStateOf<Map<Key, Entry>>(emptyMap())
    private val revisionState = mutableStateOf(0)

    /**
     * Bumped whenever a *displayed* cover is invalidated, so mounted composables
     * re-read instead of holding a bitmap decoded from the previous contents.
     */
    val revision: Int get() = revisionState.value

    /** Instant first paint for an already-cached cover. Never blocks on IO. */
    fun peek(path: String, widthPx: Int, heightPx: Int): ImageBitmap? =
        entries[Key(path, widthPx, heightPx)]?.bitmap

    suspend fun load(path: String, widthPx: Int, heightPx: Int): ImageBitmap? {
        val targetWidth = widthPx.coerceAtLeast(1)
        val targetHeight = heightPx.coerceAtLeast(1)
        val key = Key(path, targetWidth, targetHeight)
        val stamp = bookCoverFileStamp(path)
        if (stamp == null) {
            // The renderer was handed a path with no file behind it. Either the
            // cover was never written, or it was written somewhere else.
            writeSharedReaderDiagnostic(
                LIBRARY_COVER_LOG_TAG,
                "cache.load.miss-no-file path=${path.coverLogPath()}",
            )
            return null
        }
        val cached = entries[key]
        if (cached != null) {
            // Cache hits are the steady state and repeat on every recomposition of
            // every visible cell, so only the interesting outcomes are logged.
            if (cached.stamp == stamp) return cached.bitmap
            writeSharedReaderDiagnostic(
                LIBRARY_COVER_LOG_TAG,
                "cache.load.stale path=${path.coverLogPath()} cachedStamp=${cached.stamp} diskStamp=$stamp",
            )
        }
        val bitmap = decodeSlots.withPermit {
            decodeBookCoverBitmap(path, targetWidth, targetHeight)
        }
        if (bitmap == null) {
            writeSharedReaderDiagnostic(
                LIBRARY_COVER_LOG_TAG,
                "cache.load.decode-failed path=${path.coverLogPath()} " +
                    "target=${targetWidth}x$targetHeight stamp=$stamp",
            )
            return null
        }
        writeSharedReaderDiagnostic(
            LIBRARY_COVER_LOG_TAG,
            "cache.load.decoded path=${path.coverLogPath()} " +
                "size=${bitmap.width}x${bitmap.height} target=${targetWidth}x$targetHeight storedStamp=$stamp",
        )
        cacheLock.withLock {
            val updated = LinkedHashMap<Key, Entry>(entries.size + 1)
            updated.putAll(entries)
            updated.remove(key)
            updated[key] = Entry(stamp, bitmap)
            entries = evict(updated)
        }
        return bitmap
    }

    private fun evict(updated: LinkedHashMap<Key, Entry>): Map<Key, Entry> {
        var totalBytes = updated.values.sumOf { it.byteCount }
        if (updated.size <= BookCoverMaxEntries && totalBytes <= BookCoverCacheBudgetBytes) {
            return updated
        }
        val iterator = updated.entries.iterator()
        while (
            iterator.hasNext() &&
            (updated.size > BookCoverMaxEntries || totalBytes > BookCoverCacheBudgetBytes)
        ) {
            // Always keep the entry just decoded: evicting it would make the caller
            // hold a bitmap that is no longer reusable.
            if (updated.size == 1) break
            val removed = iterator.next()
            totalBytes -= removed.value.byteCount
            iterator.remove()
        }
        return updated
    }

    /**
     * Drops every size variant of [path] after its file was rewritten, so the next
     * draw shows the new bytes.
     *
     * The revision only moves when something was actually cached: bulk extraction
     * writes a cover for every imported book, and bumping per write would make
     * every mounted cover re-read once per imported book.
     *
     * A write racing a concurrent [load] can drop that load's entry. That is
     * harmless — the entry's stamp no longer matches, so the next [load] decodes
     * again.
     */
    fun invalidate(path: String) {
        val wasCached = entries.keys.any { it.path == path }
        if (!wasCached) return
        entries = entries.filterKeys { it.path != path }
        revisionState.value = revisionState.value + 1
        writeSharedReaderDiagnostic(
            LIBRARY_COVER_LOG_TAG,
            "cache.invalidate path=${path.coverLogPath()} revision=$revision",
        )
    }

    internal fun cacheEntryCountForTests(): Int = entries.size

    internal fun cacheByteCountForTests(): Long = entries.values.sumOf { it.byteCount }

    fun clearForTests() {
        entries = emptyMap()
    }
}

/**
 * Full paths are logged, but the container UUID and the user's folder names are
 * not something to copy into a bug report by accident. The tail is enough to tell
 * two covers apart and to match against the extraction log.
 */
internal fun String.coverLogPath(): String {
    val segments = split('/').filter(String::isNotBlank)
    if (segments.size <= 2) return this
    return ".../${segments.takeLast(2).joinToString("/")}"
}
