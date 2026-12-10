package com.aryan.reader.shared.docparse

import com.aryan.reader.shared.reader.decodeEpubEntities

/**
 * The document's own outline, turned into reader chapters and a table of contents.
 *
 * Office and single-file imports render to one HTML fragment, so the heading structure is the
 * only navigation the document carries. Splitting there is what makes the drawer show the
 * author's chapters and TOC instead of one 8 MB page or the old one-chapter-per-heading split
 * that stranded every heading without its body.
 *
 * Rules, matching what dedicated readers and converters do:
 * - Chapters break only at the highest heading level the document uses (an all-`h2` document
 *   still splits). Deeper headings stay inside their section and become nested TOC rows.
 * - Content before the first top-level heading becomes an untitled leading chapter.
 * - Every heading gets a stable anchor: its existing `id`, the `id` of an `<a>` inside it (a
 *   Word `_Toc` bookmark), or a generated `sec-N` injected into the opening tag. TOC rows point
 *   at that anchor, so a tap lands on the heading's page rather than the chapter start.
 * - The fragment is never re-serialized beyond that one attribute injection: engine output
 *   (data-URI images, `<hr />`, inline spans) passes through byte-for-byte.
 *
 * [maxChapterChars] is a safety valve for hosts that paginate a chapter in one WebView: an
 * oversized section is cut at a block boundary and its continuation keeps the heading title
 * with a `(cont.)` suffix. TOC rows always point at the first piece.
 */
public object SharedDocumentOutline {

    public data class Chapter(
        val title: String?,
        /** Anchor of the heading that opened this chapter; null for the leading chapter. */
        val anchorId: String?,
        val html: String,
    )

    public data class Entry(
        val label: String,
        /** 1..6, the source heading level. */
        val level: Int,
        val anchorId: String,
        /** Index into [Result.chapters] whose HTML contains this heading. */
        val chapterIndex: Int,
    )

    public data class Result(
        val chapters: List<Chapter>,
        /** One row per non-blank heading, in document order. */
        val entries: List<Entry>,
    )

    private data class Heading(
        val level: Int,
        val start: Int,
        val label: String,
        val anchorId: String,
        val isSectionStart: Boolean,
    )

    public fun split(fragment: String, maxChapterChars: Int = Int.MAX_VALUE): Result {
        require(maxChapterChars > 0) { "maxChapterChars must be positive" }
        val matches = HEADING_REGEX.findAll(fragment).toList()
        if (matches.isEmpty()) {
            return Result(
                chapters = listOf(Chapter(title = null, anchorId = null, html = fragment)),
                entries = emptyList(),
            )
        }

        val minLevel = matches.minOf { it.groupValues[1].toInt() }
        val usedIds = ID_ATTRIBUTE_REGEX.findAll(fragment).map { it.groupValues[1] }.toMutableSet()
        var generatedCount = 0
        val headings = ArrayList<Heading>(matches.size)
        val html = StringBuilder(fragment.length + matches.size * 12)
        var cursor = 0

        matches.forEach { match ->
            html.append(fragment, cursor, match.range.first)
            cursor = match.range.last + 1
            val level = match.groupValues[1].toInt()
            val inner = match.groupValues[3]
            val label = headingText(inner)
            val innerAnchor = INNER_ANCHOR_REGEX.find(inner)?.groupValues?.get(1)
            val existingId = HEADING_ID_REGEX.find(match.groupValues[2])?.groupValues?.get(1)
            val anchorId = when {
                !existingId.isNullOrBlank() -> existingId
                !innerAnchor.isNullOrBlank() -> innerAnchor
                // A blank heading still breaks a section, but has nothing safe to anchor.
                label.isBlank() -> ""
                else -> {
                    var candidate: String
                    do {
                        generatedCount++
                        candidate = "sec-$generatedCount"
                    } while (candidate in usedIds)
                    usedIds += candidate
                    candidate
                }
            }
            val start = html.length
            val insertAt = match.value.indexOf('>')
            if (existingId.isNullOrBlank() && innerAnchor.isNullOrBlank() && anchorId.isNotEmpty()) {
                html.append(match.value, 0, insertAt)
                html.append(" id=\"").append(anchorId).append('"')
                html.append(match.value, insertAt, match.value.length)
            } else {
                html.append(match.value)
            }
            headings += Heading(
                level = level,
                start = start,
                label = label,
                anchorId = anchorId,
                isSectionStart = level == minLevel,
            )
        }
        html.append(fragment, cursor, fragment.length)
        val document = html.toString()

        val sectionStarts = headings.filter { it.isSectionStart }
        val hasLeading = sectionStarts.firstOrNull()?.let { document.hasVisibleTextBefore(it.start) } == true

        // Chapter slices before the size cap; each slice remembers the heading that opened it.
        val slices = mutableListOf<Slice>()
        if (hasLeading) {
            slices += Slice(start = 0, end = sectionStarts.first().start, title = null, anchorId = null)
        }
        sectionStarts.forEachIndexed { index, heading ->
            slices += Slice(
                start = heading.start,
                end = sectionStarts.getOrNull(index + 1)?.start ?: document.length,
                title = heading.label.takeIf(String::isNotBlank),
                anchorId = heading.anchorId.takeIf(String::isNotBlank),
            )
        }

        val pieces = if (maxChapterChars >= document.length) {
            slices.map { slice ->
                listOf(
                    Slice(slice.start, slice.end, slice.title, slice.anchorId),
                )
            }
        } else {
            slices.map { slice ->
                splitOversized(document, slice, maxChapterChars)
            }
        }

        val chapters = pieces.flatten().map { piece ->
            Chapter(
                title = piece.title,
                anchorId = piece.anchorId,
                html = document.substring(piece.start, piece.end),
            )
        }

        // Headings arrive in document order and the pieces tile the document, so one
        // forward cursor maps every heading to its chapter in O(chapters + headings).
        val flatPieces = pieces.flatten()
        var pieceCursor = 0
        fun chapterIndexOf(position: Int): Int {
            while (pieceCursor < flatPieces.lastIndex && position >= flatPieces[pieceCursor].end) {
                pieceCursor++
            }
            return pieceCursor
        }

        val entries = headings.mapNotNull { heading ->
            if (heading.label.isBlank() || heading.anchorId.isBlank()) return@mapNotNull null
            Entry(
                label = heading.label,
                level = heading.level,
                anchorId = heading.anchorId,
                chapterIndex = chapterIndexOf(heading.start),
            )
        }

        return Result(chapters, entries)
    }

    private data class Slice(
        val start: Int,
        val end: Int,
        val title: String?,
        val anchorId: String?,
    )

    private fun splitOversized(document: String, slice: Slice, maxChapterChars: Int): List<Slice> {
        if (slice.end - slice.start <= maxChapterChars) return listOf(slice)
        val pieces = mutableListOf<Slice>()
        var start = slice.start
        var first = true
        while (start < slice.end) {
            if (slice.end - start <= maxChapterChars) {
                pieces += Slice(start, slice.end, pieceTitle(slice.title, first), slice.anchorId.takeIf { first })
                break
            }
            val limit = start + maxChapterChars
            val breakAt = blockBoundaryAt(document, start, limit)
            pieces += Slice(start, breakAt, pieceTitle(slice.title, first), slice.anchorId.takeIf { first })
            first = false
            start = breakAt
        }
        return pieces
    }

    private fun pieceTitle(title: String?, first: Boolean): String? =
        if (first || title == null) title else "$title (cont.)"

    /** Cut at the end of the last block that starts before [limit]; never inside a tag. */
    private fun blockBoundaryAt(document: String, start: Int, limit: Int): Int {
        val closeTag = document.lastIndexOf("</", limit - 1)
        if (closeTag > start) {
            val closeEnd = document.indexOf('>', closeTag)
            if (closeEnd in start until limit + MAX_BLOCK_LOOKAHEAD) return closeEnd + 1
        }
        val tagEnd = document.lastIndexOf('>', limit - 1)
        if (tagEnd >= start) return tagEnd + 1
        return limit.coerceAtMost(document.length)
    }

    private fun String.hasVisibleTextBefore(endExclusive: Int): Boolean {
        for (index in 0 until endExclusive) {
            if (!this[index].isWhitespace()) return true
        }
        return false
    }

    private fun headingText(innerHtml: String): String =
        TAG_STRIP_REGEX.replace(innerHtml, " ")
            .decodeEpubEntities()
            .replace(WHITESPACE_REGEX, " ")
            .trim()

    private const val MAX_BLOCK_LOOKAHEAD = 4_096

    private val HEADING_REGEX =
        // `(?is)` inline flags, not RegexOption: DOT_MATCHES_ALL is absent from
        // the common stdlib and breaks compileIosMainKotlinMetadata.
        Regex("""(?is)<h([1-6])(\s[^>]*)?>(.*?)</h\1\s*>""")
    // `(?:^|\s)` keeps `data-id`/`xml:id` from being mistaken for an element's own id.
    private val HEADING_ID_REGEX = Regex("""(?:^|\s)id\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val INNER_ANCHOR_REGEX = Regex("""<a\b[^>]*(?:^|\s)id\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val ID_ATTRIBUTE_REGEX = Regex("""(?:^|\s)id\s*=\s*["']([^"']*)["']""", RegexOption.IGNORE_CASE)
    private val TAG_STRIP_REGEX = Regex("""<[^>]+>""")
    private val WHITESPACE_REGEX = Regex("""\s+""")
}
