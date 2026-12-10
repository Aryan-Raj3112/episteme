package com.aryan.reader.shared.ui

import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.isReaderExternalHref
import com.aryan.reader.shared.reader.MobileEpubTocChapterRef
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.SharedEpubTocEntry
import com.aryan.reader.shared.reader.findChapterContainingElement
import com.aryan.reader.shared.reader.findElementOffset
import com.aryan.reader.shared.reader.mobileEpubTocFallbackRows
import com.aryan.reader.shared.reader.normalizeMobileEpubPath
import com.aryan.reader.shared.reader.percentDecodeMobileEpubPath
import com.aryan.reader.shared.reader.resolveMobileEpubTocChapterIndex

internal fun String.isExternalEpubLink(): Boolean {
    return isReaderExternalHref(this)
}

internal fun String.containsReaderFragment(fragment: String): Boolean {
    val escaped = Regex.escape(fragment)
    return Regex("""\bid\s*=\s*([\"'])$escaped\1""", RegexOption.IGNORE_CASE).containsMatchIn(this) ||
        Regex("""<a\b[^>]*\bname\s*=\s*([\"'])$escaped\1""", RegexOption.IGNORE_CASE).containsMatchIn(this)
}

internal fun resolveMobileEpubPath(owner: String, reference: String): String {
    if (reference.startsWith('/')) return reference.removePrefix("/").normalizeMobileEpubPath()
    val base = owner.substringBeforeLast('/', missingDelimiterValue = "")
    return (if (base.isBlank()) reference else "$base/$reference").normalizeMobileEpubPath()
}

/**
 * Resolves a TOC entry to the exact page holding its fragment anchor, mirroring
 * [com.aryan.reader.shared.reader.ReaderEngine.resolveLink] on desktop. Falls back
 * to the chapter's first page when no fragment or offset is found.
 */
internal fun SharedEpubBook.locatorForTocEntry(entry: SharedEpubTocEntry, pages: List<ReaderPage>): ReaderLocator? {
    val chapterIndex = resolveMobileEpubTocChapterIndex(
        chapters = chapters.map { MobileEpubTocChapterRef(it.baseHref.orEmpty(), it.fragmentId) },
        entryPath = entry.href,
        entryFragmentId = entry.fragmentId
    )
    if (chapterIndex < 0) return null
    val fragment = entry.fragmentId
        ?.percentDecodeMobileEpubPath()
        ?.takeIf(String::isNotBlank)
    return buildEpubAnchorLocator(chapterIndex, fragment, pages)
}

/** A TOC row resolved to a renderable locator, together with the row that actually resolved. */
internal data class SharedEpubTocJump(
    val rowIndex: Int,
    val locator: ReaderLocator,
    val fragmentId: String?
)

/**
 * Resolves a TOC tap to a locator, falling back to the row's parent heading and neighbours when
 * the tapped row names a document the spine does not contain. A tap must always move the reader
 * somewhere sensible rather than closing the drawer over an unchanged page.
 */
internal fun SharedEpubBook.resolveTocJump(
    entries: List<SharedEpubTocEntry>,
    index: Int,
    pages: List<ReaderPage>
): SharedEpubTocJump? {
    val candidates = buildList {
        add(index)
        addAll(mobileEpubTocFallbackRows(entries, index) { it.depth })
    }
    for (candidate in candidates) {
        val row = entries.getOrNull(candidate) ?: continue
        val locator = locatorForTocEntry(row, pages) ?: continue
        return SharedEpubTocJump(candidate, locator, row.fragmentId)
    }
    return null
}

/**
 * Resolves an internal EPUB link (with optional fragment anchor) to the exact
 * page holding the anchor, mirroring
 * [com.aryan.reader.shared.reader.ReaderEngine.resolveLink] on desktop. Falls back
 * to the chapter's first page when no fragment or offset is found.
 *
 * [ownerChapterIndex] is the link's source chapter. It matters for documents that
 * have no per-chapter href at all (office imports each page is a bare `page_N.html`
 * with no `baseHref`): a bare `#anchor` then has no path to match and only the
 * fragment itself can name the destination. The fragment is searched across the
 * book, not only in the owner chapter, because a Word TOC entry and its heading
 * can land in different chapters once the import splits at headings.
 */
internal fun SharedEpubBook.locatorForLink(
    rawHref: String,
    ownerHref: String?,
    pages: List<ReaderPage>,
    ownerChapterIndex: Int? = null,
): Pair<ReaderLocator, String?>? {
    val fragment = rawHref.substringAfter('#', missingDelimiterValue = "")
        .substringBefore('?')
        .percentDecodeMobileEpubPath()
        .takeIf(String::isNotBlank)
    val reference = rawHref.substringBefore('#').substringBefore('?').percentDecodeMobileEpubPath()
    val targetPath = if (reference.isBlank()) ownerHref.orEmpty() else resolveMobileEpubPath(ownerHref.orEmpty(), reference)
    val ownerIndex = ownerChapterIndex?.takeIf { it in chapters.indices }
    val pathChapterIndex = chapters.indexOfFirst {
        it.baseHref?.normalizeMobileEpubPath() == targetPath.normalizeMobileEpubPath() &&
            it.fragmentId == fragment
    }.takeIf { it >= 0 } ?: chapters.indexOfFirst {
        it.baseHref?.normalizeMobileEpubPath() == targetPath.normalizeMobileEpubPath()
    }.takeIf { it >= 0 }

    val chapterIndex = when {
        // A bare link with no fragment points at the chapter that owns it.
        reference.isBlank() && fragment == null -> ownerIndex ?: pathChapterIndex ?: return null
        // A path match is only a hint: when the fragment lives in a different chapter
        // (TOC page ahead of the headings, split spine documents, office import pages)
        // the fragment is the identity that must win.
        else -> pathChapterIndex?.let { resolveFragmentChapter(fragment, it) ?: it }
            ?: resolveFragmentChapter(fragment, ownerIndex)
            ?: return null
    }
    return buildEpubAnchorLocator(chapterIndex, fragment, pages)?.let { locator -> locator to fragment }
}

/**
 * The chapter that defines [fragment], if any: semantic blocks first (they carry the
 * exact text offset), then raw chapter HTML — office imports have no semantic blocks,
 * only the rendered `<a id>`.
 */
private fun SharedEpubBook.resolveFragmentChapter(fragment: String?, preferredIndex: Int?): Int? {
    if (fragment == null) return null
    if (preferredIndex != null) {
        val preferred = chapters[preferredIndex]
        if (preferred.fragmentId == fragment ||
            preferred.semanticBlocks.findElementOffset(fragment) != null ||
            preferred.htmlContent.containsReaderFragment(fragment)
        ) {
            return preferredIndex
        }
    }
    findChapterContainingElement(chapters, preferredIndex, fragment)?.let { return it }
    return chapters.indices.firstOrNull { chapters[it].htmlContent.containsReaderFragment(fragment) }
}

private fun SharedEpubBook.buildEpubAnchorLocator(
    chapterIndex: Int,
    fragment: String?,
    pages: List<ReaderPage>
): ReaderLocator? {
    val chapter = chapters.getOrNull(chapterIndex) ?: return null
    val targetOffset = fragment?.let { chapter.semanticBlocks.findElementOffset(it) }
    val page = targetOffset?.let { offset ->
        pages.firstOrNull { it.chapterIndex == chapterIndex && offset in it.startOffset..it.endOffset }
    } ?: pages.firstOrNull { it.chapterIndex == chapterIndex }
    return ReaderLocator(
        chapterIndex = chapterIndex,
        chapterId = chapter.id,
        href = chapter.baseHref,
        pageIndex = page?.pageIndex,
        startOffset = targetOffset ?: page?.startOffset ?: 0,
        endOffset = targetOffset ?: page?.startOffset ?: 0,
        textQuote = page?.text?.take(120)
    )
}
