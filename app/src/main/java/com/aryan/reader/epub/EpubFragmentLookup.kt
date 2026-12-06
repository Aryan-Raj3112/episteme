package com.aryan.reader.epub

import java.io.File

/**
 * Locates a fragment anchor inside one of the book's chapter documents.
 *
 * A renderer can only jump to an anchor that the chapter it is showing actually defines.
 * EPUB chapters keep their HTML in files rather than in memory and an office import gives
 * none of its pages a `baseHref`, so when a link's path resolves to a chapter that does not
 * contain the anchor, the anchor itself is the only identity left to follow.
 */
internal object EpubFragmentLookup {

    /**
     * Index of the chapter that defines [anchor]: [preferredIndex] when it does, otherwise
     * the first chapter that does. Null when no chapter defines it, which leaves the caller
     * free to keep its existing fallback.
     */
    fun findChapterIndexContainingAnchor(
        chapters: List<EpubChapter>,
        extractionBasePath: String,
        anchor: String,
        preferredIndex: Int? = null,
    ): Int? {
        if (anchor.isBlank()) return null
        preferredIndex?.let { index ->
            if (chapterContainsAnchor(chapters.getOrNull(index), extractionBasePath, anchor)) return index
        }
        chapters.forEachIndexed { index, chapter ->
            if (index == preferredIndex) return@forEachIndexed
            if (chapterContainsAnchor(chapter, extractionBasePath, anchor)) return index
        }
        return null
    }

    fun chapterContainsAnchor(chapter: EpubChapter?, extractionBasePath: String, anchor: String): Boolean {
        if (chapter == null || anchor.isBlank()) return false
        val html = chapter.htmlContent.takeIf(String::isNotEmpty)
            ?: runCatching { File(extractionBasePath, chapter.htmlFilePath).readText() }.getOrNull()
            ?: return false
        return containsAnchor(html, anchor)
    }

    fun containsAnchor(html: String, anchor: String): Boolean {
        val escaped = Regex.escape(anchor)
        return Regex("""\bid\s*=\s*([\"'])$escaped\1""", RegexOption.IGNORE_CASE).containsMatchIn(html) ||
            Regex("""<a\b[^>]*\bname\s*=\s*([\"'])$escaped\1""", RegexOption.IGNORE_CASE).containsMatchIn(html)
    }
}
