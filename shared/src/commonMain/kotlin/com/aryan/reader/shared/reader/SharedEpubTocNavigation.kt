package com.aryan.reader.shared.reader

/**
 * One chapter's navigation identity: the resource path its content came from and, for a logical
 * section cut out of a larger document, the fragment that opened it.
 */
data class MobileEpubTocChapterRef(
    val path: String,
    val fragmentId: String? = null
)

/**
 * Resolves a table-of-contents row to a chapter index, or -1 when the book holds no chapter for
 * the row's document.
 *
 * A TOC row names a *document* plus a fragment, while a chapter may be one section of that
 * document. Matching therefore tries, in order: the section opened by the row's fragment, the
 * document itself (its first section), and finally a case-insensitive pass over both. That
 * mirrors how EPUB readers are expected to resolve `href#fragment` and keeps every row landing
 * on readable content even when a producer's NCX and OPF disagree about casing or escaping.
 */
fun resolveMobileEpubTocChapterIndex(
    chapters: List<MobileEpubTocChapterRef>,
    entryPath: String,
    entryFragmentId: String? = null
): Int {
    if (chapters.isEmpty()) return -1
    val entryKey = mobileEpubTocPathKey(entryPath)
    if (entryKey.isEmpty()) return -1
    val fragmentKey = mobileEpubTocFragmentKey(entryFragmentId)
    val pathKeys = chapters.map { mobileEpubTocPathKey(it.path) }

    fun firstMatching(ignoreCase: Boolean, requireFragment: Boolean): Int =
        chapters.indices.firstOrNull { index ->
            val pathMatches = if (ignoreCase) pathKeys[index].equals(entryKey, ignoreCase = true) else pathKeys[index] == entryKey
            pathMatches && (
                !requireFragment ||
                    mobileEpubTocFragmentKey(chapters[index].fragmentId) == fragmentKey
                )
        } ?: -1

    if (fragmentKey != null) {
        firstMatching(ignoreCase = false, requireFragment = true).takeIf { it >= 0 }?.let { return it }
    }
    firstMatching(ignoreCase = false, requireFragment = false).takeIf { it >= 0 }?.let { return it }
    if (fragmentKey != null) {
        firstMatching(ignoreCase = true, requireFragment = true).takeIf { it >= 0 }?.let { return it }
    }
    return firstMatching(ignoreCase = true, requireFragment = false)
}

/**
 * TOC rows to try when [index] cannot be resolved, most specific first: the row's parent heading,
 * then the previous row, then the next row. A reader must never answer a tap with silence, and a
 * parent heading still lands the reader in the right part of the book when the row itself points at
 * a document the spine does not contain.
 */
fun <T> mobileEpubTocFallbackRows(
    entries: List<T>,
    index: Int,
    depthOf: (T) -> Int
): List<Int> {
    if (index !in entries.indices) return emptyList()
    val depth = depthOf(entries[index])
    val parentIndex = (index - 1 downTo 0).firstOrNull { depthOf(entries[it]) < depth } ?: -1
    return buildList {
        if (parentIndex >= 0) add(parentIndex)
        if (index - 1 >= 0) add(index - 1)
        if (index + 1 < entries.size) add(index + 1)
    }.distinct()
}
