package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.reader.ReaderBookmark
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.ReaderPaginationMode
import com.aryan.reader.shared.reader.ReaderSearchResult
import com.aryan.reader.shared.reader.ReaderSessionState
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.ReaderViewportSpec
import com.aryan.reader.shared.reader.SharedEpubBook

import com.aryan.reader.shared.AnnotationExportFormat
import com.aryan.reader.shared.AnnotationExportFormatter
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.HighlightColor
import com.aryan.reader.shared.HighlightStyle
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.UserHighlight
import com.aryan.reader.shared.reader.ReaderEngine
import com.aryan.reader.shared.reader.findPageIndexForLocator
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Bookmarks, highlights, and the notes written on them, kept in the library entry a book
 * already carries on every platform ([BookItem.readerBookmarks], [BookItem.readerHighlights]),
 * so they sync and back up like any other annotation.
 *
 * A highlight's identity is a stretch of text, not an offset: offsets move when the font size
 * changes or the book is re-paginated. Writes therefore resolve the quote against the book's
 * own chapters and store the chapter-relative range plus the chapter href.
 */
object AgentAnnotations {

    /** The viewport annotations are laid out on; the same as a headless text read. */
    private val viewport = ReaderViewportSpec(
        AgentReaderEngine.DefaultViewportWidthPx,
        AgentReaderEngine.DefaultViewportHeightPx,
    )

    // ---- bookmarks -------------------------------------------------------------------

    fun bookmarkJson(bookmark: ReaderBookmark): JsonObject = buildJsonObject {
        put("bookmarkId", bookmark.id)
        put("pageIndex", bookmark.pageIndex)
        put("pageNumber", bookmark.pageIndex + 1)
        put("chapterTitle", bookmark.chapterTitle)
        put("preview", bookmark.preview)
        bookmark.label?.let { put("label", it) }
        put("locator", bookmark.locator.toAgentPositionJson())
    }

    fun bookmarksJson(book: BookItem): JsonArray = JsonArray(book.readerBookmarks.map { bookmarkJson(it) })

    /**
     * Bookmarks the current location, or the page named by [target]. Paging a bookmark by id
     * is idempotent: the same place is one bookmark.
     */
    fun addBookmark(
        book: SharedEpubBook,
        bookItem: BookItem,
        target: AgentReaderNavigationTarget?,
        label: String?,
    ): Pair<BookItem, JsonObject> {
        val session = AgentReaderEngine.anchor(book = book, bookItem = bookItem, target = target).session
        val page = session.reader.currentPage
            ?: throw AgentFailure.notFound("page", "this book has none to bookmark")
        val locator = session.navigationLocator ?: page.toLocatorForBook(book)
        val existing = bookItem.readerBookmarks.firstOrNull { it.locator.sameLocation(locator) }
        val bookmark = ReaderBookmark(
            id = existing?.id ?: "bm-${bookItem.id}-${page.pageIndex}-${locator.startOffset ?: 0}",
            pageIndex = page.pageIndex,
            chapterTitle = page.chapterTitle,
            preview = page.text.trim().take(BookmarkPreviewChars),
            label = label?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.label,
            locator = locator,
        )
        val updated = (bookItem.readerBookmarks.filterNot { it.id == bookmark.id } + bookmark)
            .sortedWith(compareBy({ it.pageIndex }, { it.locator.startOffset ?: -1 }))
        return bookItem.copy(readerBookmarks = updated) to buildJsonObject {
            put("created", existing == null)
            put("bookmark", bookmarkJson(bookmark))
            put("bookmarks", updated.size)
        }
    }

    fun removeBookmark(book: BookItem, bookmarkId: String): Pair<BookItem, JsonObject> {
        val removed = book.readerBookmarks.firstOrNull { it.id == bookmarkId }
            ?: throw AgentFailure.notFound("bookmark", bookmarkId)
        val updated = book.readerBookmarks.filterNot { it.id == bookmarkId }
        return book.copy(readerBookmarks = updated) to buildJsonObject {
            put("removed", bookmarkJson(removed))
            put("bookmarks", updated.size)
        }
    }

    // ---- highlights ------------------------------------------------------------------

    fun highlightJson(highlight: UserHighlight): JsonObject = buildJsonObject {
        put("highlightId", highlight.id)
        put("text", highlight.text)
        put("color", highlight.color.id)
        highlight.colorArgb?.let { put("colorArgb", it) }
        put("style", highlight.style.name.lowercase())
        put("chapterIndex", highlight.chapterIndex)
        highlight.note?.takeIf { it.isNotBlank() }?.let { put("note", it) }
        put("locator", highlight.locator.toAgentPositionJson())
    }

    fun highlightsJson(book: BookItem, notesOnly: Boolean = false): JsonArray = JsonArray(
        book.readerHighlights
            .filter { !notesOnly || it.note?.isNotBlank() == true }
            .sortedBy { it.chapterIndex }
            .map { highlightJson(it) },
    )

    /**
     * Highlights [quote] wherever the book has it: on the page the reader is on, else in its
     * chapter, else anywhere in the book. A highlight is an annotation on the text, so it does
     * not matter where the reader happens to be standing when it is made.
     */
    fun addHighlight(
        book: SharedEpubBook,
        bookItem: BookItem,
        target: AgentReaderNavigationTarget?,
        quote: String,
        note: String?,
        color: HighlightColor = HighlightColor.YELLOW,
        colorArgb: Int? = null,
        style: HighlightStyle = HighlightStyle.BACKGROUND,
    ): Pair<BookItem, JsonObject> {
        val session = AgentReaderEngine.anchor(book = book, bookItem = bookItem, target = target).session
        val page = session.reader.currentPage
            ?: throw AgentFailure.notFound("page", "this book has none")
        val locator = resolveQuote(book, session, page, quote)
        val existing = bookItem.readerHighlights.firstOrNull {
            it.locator.sameLocation(locator) || (it.chapterIndex == locator.chapterIndex && it.text == locator.textQuote)
        }
        val highlight = UserHighlight(
            id = existing?.id ?: "hl-${bookItem.id}-${locator.chapterIndex ?: 0}-${locator.startOffset ?: 0}",
            cfi = locator.cfi ?: existing?.cfi ?: "",
            text = locator.textQuote.orEmpty(),
            color = color,
            colorArgb = colorArgb ?: existing?.colorArgb,
            style = style,
            chapterIndex = locator.chapterIndex ?: page.chapterIndex,
            note = note?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.note,
            locator = locator,
        )
        val updated = (bookItem.readerHighlights.filterNot { it.id == highlight.id } + highlight)
            .distinctBy { it.id }
        return bookItem.copy(readerHighlights = updated) to buildJsonObject {
            put("created", existing == null)
            put("highlight", highlightJson(highlight))
            put("highlights", updated.size)
        }
    }

    fun updateHighlight(
        book: BookItem,
        highlightId: String,
        note: String?,
        color: HighlightColor?,
        colorArgb: Int?,
        style: HighlightStyle?,
    ): Pair<BookItem, JsonObject> {
        val existing = book.readerHighlights.firstOrNull { it.id == highlightId }
            ?: throw AgentFailure.notFound("highlight", highlightId)
        val updated = existing.copy(
            color = color ?: existing.color,
            colorArgb = colorArgb ?: existing.colorArgb,
            style = style ?: existing.style,
            note = if (note != null) note.trim().takeIf { it.isNotEmpty() } else existing.note,
        )
        val highlights = book.readerHighlights.map { if (it.id == highlightId) updated else it }
        return book.copy(readerHighlights = highlights) to buildJsonObject {
            put("highlight", highlightJson(updated))
        }
    }

    fun removeHighlight(book: BookItem, highlightId: String): Pair<BookItem, JsonObject> {
        val removed = book.readerHighlights.firstOrNull { it.id == highlightId }
            ?: throw AgentFailure.notFound("highlight", highlightId)
        val highlights = book.readerHighlights.filterNot { it.id == highlightId }
        return book.copy(readerHighlights = highlights) to buildJsonObject {
            put("removed", highlightJson(removed))
            put("highlights", highlights.size)
        }
    }

    /** Every note in the book, as a reading list of what was worth writing down. */
    fun notesJson(book: BookItem): JsonArray = JsonArray(
        book.readerHighlights
            .filter { it.note?.isNotBlank() == true }
            .sortedBy { it.chapterIndex }
            .map { highlight ->
                buildJsonObject {
                    put("highlightId", highlight.id)
                    put("note", highlight.note!!)
                    put("quote", highlight.text)
                    put("chapterIndex", highlight.chapterIndex)
                    highlight.locator.href?.let { put("href", it) }
                    put("locator", highlight.locator.toAgentPositionJson())
                }
            },
    )

    // ---- export ----------------------------------------------------------------------

    /**
     * [format] as the app's own exporter renders it, so an agent exporting a book writes the
     * same file the person would get from the share sheet. Returns null when the book has no
     * annotations to export.
     */
    fun export(book: BookItem, format: AnnotationExportFormat): Pair<String, String>? {
        val document = AnnotationExportFormatter.fromEpubBook(book)
        if (!document.hasAnnotations) return null
        return AnnotationExportFormatter.suggestedFileName(document.bookTitle, format) to
            AnnotationExportFormatter.render(document, format)
    }

    // ---- locating a quote ------------------------------------------------------------

    /**
     * Where [quote] lives: on the reader's page first, since that is the page they are
     * looking at when the text repeats, then through the rest of the book.
     *
     * The locator's offsets are chapter-relative — the coordinates the readers store and
     * resolve — so a match on any page of a chapter is converted back to its chapter offset.
     */
    private fun resolveQuote(
        book: SharedEpubBook,
        session: ReaderSessionState,
        page: ReaderPage,
        quote: String,
    ): ReaderLocator {
        val text = quote.trim()
        if (text.isEmpty()) throw AgentFailure.invalidArgument("text", "the passage to highlight")
        val pages = session.reader.pages
        val ordered = listOf(page) + pages.filter { it !== page }
        ordered.forEach { candidate ->
            val found = findQuote(candidate.text, text) ?: return@forEach
            val chapter = book.chapters.getOrNull(candidate.chapterIndex)
            val base = pages.firstOrNull { it.chapterIndex == candidate.chapterIndex }?.startOffset ?: candidate.startOffset
            return ReaderLocator(
                chapterIndex = candidate.chapterIndex,
                chapterId = chapter?.id,
                href = chapter?.baseHref,
                pageIndex = candidate.pageIndex,
                startOffset = base + found.start,
                endOffset = base + found.end,
                textQuote = found.text,
            )
        }
        throw AgentFailure.notFound("quoted text", "\"${text.take(80)}\" in ${book.title}")
    }

    private data class QuoteExtent(val start: Int, val end: Int, val text: String)

    /**
     * The quote's extent in [pageText], and the book's own spelling of it. People type text
     * without the book's line breaks and sometimes without its exact case, so a whitespace-
     * and case-tolerant pass runs when the exact text is not there.
     */
    private fun findQuote(pageText: String, quote: String): QuoteExtent? {
        val direct = pageText.indexOf(quote)
        if (direct >= 0) return QuoteExtent(direct, direct + quote.length, quote)
        val words = quote.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return null
        val pattern = words.joinToString("\\s+") { Regex.escape(it) }
        val match = Regex(pattern, RegexOption.IGNORE_CASE).find(pageText) ?: return null
        return QuoteExtent(match.range.first, match.range.last + 1, match.value)
    }

    /** The page of a locator, laid out the same way a headless read does. */
    fun pageFor(book: SharedEpubBook, bookItem: BookItem, locator: ReaderLocator): Pair<ReaderSessionState, Int> {
        val settings: ReaderSettings = AgentReaderEngine.settingsFor(bookItem)
        val session = ReaderEngine().createSession(
            book = book,
            settings = settings,
            initialLocator = locator,
            paginationMode = ReaderPaginationMode.FULL,
            viewport = viewport,
        )
        return session to (session.reader.pages.findPageIndexForLocator(locator).coerceAtLeast(0))
    }

    /** Index of the page a search match lands on. */
    fun pageIndexOf(session: ReaderSessionState, result: ReaderSearchResult): Int =
        session.reader.pages.findPageIndexForLocator(result.locator).takeIf { it >= 0 } ?: result.pageIndex

    private const val BookmarkPreviewChars = 160
}

/** The book entry with these annotations replaced; the only write path for annotations. */
fun SharedLibrarySnapshot.withBookAnnotations(
    bookId: String,
    update: (BookItem) -> BookItem,
): SharedLibrarySnapshot {
    val book = books.firstOrNull { it.id == bookId } ?: throw AgentFailure.notFound("book", bookId)
    return withBook(bookId, update(book))
}

private fun ReaderPage.toLocatorForBook(book: SharedEpubBook): ReaderLocator {
    val chapter = book.chapters.getOrNull(chapterIndex)
    return ReaderLocator(
        chapterIndex = chapterIndex,
        chapterId = chapter?.id,
        href = chapter?.baseHref,
        pageIndex = pageIndex,
        startOffset = startOffset,
        endOffset = endOffset,
        textQuote = text.take(80),
    )
}
