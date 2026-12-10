package com.aryan.reader.shared.reader

/** One on-disk book-load cache record, used by the shared eviction policy. */
internal data class SharedBookLoadCacheFile(
    val name: String,
    val lastModifiedMillis: Long,
    val sizeBytes: Long,
)

internal const val SharedBookLoadCacheMaxEntries = 80
internal const val SharedBookLoadCacheMaxBytes = 128L * 1024L * 1024L

/**
 * Returns the cache files to delete so the on-disk book cache stays within both
 * an entry count and a byte budget. Entries are kept newest-first; the oldest
 * records are removed first when either budget is exceeded.
 */
internal fun sharedBookLoadCacheFilesToDelete(
    files: List<SharedBookLoadCacheFile>,
    maxEntries: Int = SharedBookLoadCacheMaxEntries,
    maxBytes: Long = SharedBookLoadCacheMaxBytes,
): Set<String> {
    if (files.isEmpty()) return emptySet()
    val newestFirst = files.sortedByDescending { it.lastModifiedMillis }
    val toDelete = mutableSetOf<String>()
    var totalBytes = files.sumOf { it.sizeBytes }

    // Count cap: everything after the newest maxEntries records goes first.
    newestFirst.drop(maxEntries).forEach { file ->
        toDelete += file.name
        totalBytes -= file.sizeBytes
    }

    // Byte cap: continue with the oldest survivors until the budget fits.
    for (file in newestFirst.take(maxEntries).asReversed()) {
        if (totalBytes <= maxBytes) break
        toDelete += file.name
        totalBytes -= file.sizeBytes
    }
    return toDelete
}
