package com.aryan.reader.shared

data class ReaderTocSearchItem<T>(
    val originalIndex: Int,
    val entry: T,
    val matchesQuery: Boolean
)

fun <T> filterReaderTocEntries(
    entries: List<T>,
    query: String,
    labelOf: (T) -> String,
    depthOf: (T) -> Int
): List<ReaderTocSearchItem<T>> {
    val normalizedQuery = query.trim()
    if (normalizedQuery.isBlank()) {
        return entries.mapIndexed { index, entry ->
            ReaderTocSearchItem(originalIndex = index, entry = entry, matchesQuery = true)
        }
    }

    val includedIndices = linkedSetOf<Int>()
    val matchingIndices = mutableSetOf<Int>()
    entries.forEachIndexed { index, entry ->
        if (labelOf(entry).contains(normalizedQuery, ignoreCase = true)) {
            matchingIndices += index
            includedIndices += ancestorIndicesForTocEntry(entries, index, depthOf)
            includedIndices += index
        }
    }

    return includedIndices.sorted().map { index ->
        ReaderTocSearchItem(
            originalIndex = index,
            entry = entries[index],
            matchesQuery = index in matchingIndices
        )
    }
}

/**
 * Ancestor indices of [indices] plus the indices themselves: what a TOC tree has to expand for the
 * given entries to become visible.
 *
 * Android benchmark (`PdfDrawer.onScrollToCurrent` walks indent levels upwards): Locate and
 * "reveal the current chapter" expand the chain first, otherwise the target is still hidden under
 * a collapsed parent and the scroll silently does nothing.
 */
fun <T> chainsForTocEntries(
    entries: List<T>,
    indices: Collection<Int>,
    depthOf: (T) -> Int,
): Set<Int> {
    val expanded = mutableSetOf<Int>()
    indices.forEach { index ->
        if (index !in entries.indices) return@forEach
        expanded += ancestorIndicesForTocEntry(entries, index, depthOf)
        expanded += index
    }
    return expanded
}

private fun <T> ancestorIndicesForTocEntry(
    entries: List<T>,
    originalIndex: Int,
    depthOf: (T) -> Int
): Set<Int> {
    val targetDepth = entries.getOrNull(originalIndex)?.let(depthOf) ?: return emptySet()
    val ancestors = mutableSetOf<Int>()
    var currentDepth = targetDepth
    for (index in originalIndex downTo 0) {
        val entryDepth = depthOf(entries[index])
        if (entryDepth < currentDepth) {
            ancestors += index
            currentDepth = entryDepth
        }
        if (currentDepth == 0) break
    }
    return ancestors
}
