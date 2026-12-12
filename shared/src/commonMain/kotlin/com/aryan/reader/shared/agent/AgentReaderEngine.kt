package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.reader.ReaderPage
import com.aryan.reader.shared.reader.ReaderPaginationMode
import com.aryan.reader.shared.reader.ReaderSearchOptions
import com.aryan.reader.shared.reader.ReaderSessionState
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.ReaderViewportSpec
import com.aryan.reader.shared.reader.SharedEpubBook

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.ReaderFeatureSurface
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.SharedFileCapabilities
import com.aryan.reader.shared.reader.ReaderEngine
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Reads a text book without a window: a page, a page range, the table of contents, a
 * search. It lays the book out with the same [ReaderEngine] the windows use, on a fixed
 * desktop viewport, so a page number here means what it means there.
 *
 * Everything is resolved the same way: an explicit target wins, then the stored locator,
 * then the last page the book was left on. A chapter target lands at the chapter's first
 * page, which is what "take me to chapter 4" means even mid-chapter elsewhere.
 */
object AgentReaderEngine {

    /** The viewport a headless read assumes: a typical desktop page, one column. */
    const val DefaultViewportWidthPx: Int = 760

    const val DefaultViewportHeightPx: Int = 1100

    /** Where a read starts. [explicit] says whether a target named it or the stored position did. */
    class Anchor(
        val session: ReaderSessionState,
        val explicit: Boolean,
    ) {
        val reader get() = session.reader
        val pages: List<ReaderPage> get() = reader.pages
        val pageIndex: Int get() = reader.currentPageIndex
        val currentPage: ReaderPage? get() = reader.currentPage
    }

    fun settingsFor(book: BookItem): ReaderSettings = book.readerSettings ?: ReaderSettings()

    fun anchor(
        book: SharedEpubBook,
        bookItem: BookItem,
        target: AgentReaderNavigationTarget? = null,
        settings: ReaderSettings = settingsFor(bookItem),
    ): Anchor {
        val engine = ReaderEngine()
        val viewport = ReaderViewportSpec(DefaultViewportWidthPx, DefaultViewportHeightPx)
        if (target == null || target.isEmpty) {
            val session = engine.createSession(
                book = book,
                settings = settings,
                initialPageIndex = bookItem.lastPageIndex?.coerceAtLeast(0) ?: 0,
                initialLocator = bookItem.readerPosition,
                paginationMode = ReaderPaginationMode.FULL,
                viewport = viewport,
            )
            return Anchor(session = session, explicit = false)
        }
        val locator = explicitLocator(book = book, target = target)
        val requestedPage = target.pageIndex
            ?: target.pageNumber?.minus(1)
            ?: 0
        val session = engine.createSession(
            book = book,
            settings = settings,
            initialPageIndex = requestedPage.coerceAtLeast(0),
            initialLocator = locator,
            paginationMode = ReaderPaginationMode.FULL,
            viewport = viewport,
        )
        return Anchor(
            session = locator?.let { engine.goToLocator(session, it.withChapterPage(pages = session.reader.pages)) }
                ?: session,
            explicit = true,
        )
    }

    /**
     * A chapter-only locator gains the page its chapter starts on. The engine resolves a
     * locator by text range, then page index; neither alone can answer "chapter 4" on a book
     * that was laid out starting somewhere else.
     */
    internal fun ReaderLocator.withChapterPage(pages: List<ReaderPage>): ReaderLocator {
        val chapterIndex = chapterIndex ?: return this
        if (pageIndex != null || hasTextRange || blockIndex != null) return this
        val page = pages.firstOrNull { it.chapterIndex == chapterIndex } ?: return this
        return copy(chapterIndex = chapterIndex, pageIndex = page.pageIndex)
    }

    /** Resolves a target to the locator the engine can find, or null when only a page is named. */
    fun explicitLocator(book: SharedEpubBook, target: AgentReaderNavigationTarget): ReaderLocator? {
        target.cfi?.trim()?.takeIf { it.isNotEmpty() }?.let { cfi -> return ReaderLocator(cfi = cfi) }
        target.locator?.let { return it }
        val chapterIndex = when {
            target.chapterIndex != null -> {
                if (target.chapterIndex !in book.chapters.indices) {
                    throw AgentFailure.invalidArgument(
                        "chapterIndex",
                        "a chapter of this book: 0..${(book.chapters.size - 1).coerceAtLeast(0)}",
                    )
                }
                target.chapterIndex
            }
            target.href != null -> {
                val href = target.href.trim()
                book.chapters.indexOfFirst { it.baseHref == href || it.baseHref?.endsWith(href) == true }
                    .takeIf { it >= 0 }
                    ?: throw AgentFailure.notFound("chapter with href", href)
            }
            else -> null
        }
        if (chapterIndex != null) {
            val chapter = book.chapters[chapterIndex]
            return ReaderLocator(
                chapterIndex = chapterIndex,
                chapterId = chapter.id,
                href = chapter.baseHref,
                // Null offsets mean "wherever this chapter starts", which is the chapter's first
                // page. A non-null pair would resolve by offset and could land on a page of
                // another chapter that happens to contain that offset.
                textQuote = target.locator?.textQuote,
            )
        }
        target.href?.trim()?.takeIf { it.isNotEmpty() }?.let { return ReaderLocator(href = it) }
        if (target.fraction != null) {
            val fraction = target.fraction.coerceIn(0f, 1f)
            val probe = ReaderEngine().createSession(
                book = book,
                paginationMode = ReaderPaginationMode.FULL,
                viewport = ReaderViewportSpec(DefaultViewportWidthPx, DefaultViewportHeightPx),
            )
            val character = (book.chapters.sumOf { it.plainText.length } * fraction).toInt()
            val chapterIndex = probe.reader.pages.lastOrNull { page ->
                book.chapters.take(page.chapterIndex).sumOf { it.plainText.length } <= character
            }?.chapterIndex ?: 0
            return ReaderLocator(
                chapterIndex = chapterIndex,
                chapterId = book.chapters.getOrNull(chapterIndex)?.id,
                startOffset = character,
            )
        }
        return null
    }

    /** `reader.open`/`reader.present` record for a text book: where it is, how much is left. */
    fun record(
        readerId: String,
        bookItem: BookItem,
        session: ReaderSessionState,
        focused: Boolean = false,
    ): AgentReaderRecord {
        val reader = session.reader
        val page = reader.currentPage
        val chapterCount = reader.book.chapters.size
        return AgentReaderRecord(
            id = readerId,
            bookId = bookItem.id,
            format = bookItem.type.name,
            title = bookItem.readerTitle(),
            status = "text",
            focused = focused,
            position = AgentReaderPosition(
                pageIndex = reader.currentPageIndex,
                pageNumber = reader.currentPageIndex + 1,
                pageCount = reader.pages.size,
                chapterIndex = page?.chapterIndex,
                chapterTitle = page?.chapterTitle,
                progressPercent = reader.progress,
                locator = session.navigationLocator ?: bookItem.readerPosition,
                readingMode = reader.settings.readingMode.name.lowercase(),
            ),
            bookmarks = bookItem.readerBookmarks.size,
            highlights = bookItem.readerHighlights.size,
        )
    }

    /** The chapter list, flattened: what the app shows in its table of contents. */
    fun toc(book: SharedEpubBook): JsonArray = JsonArray(
        book.chapters.mapIndexed { index, chapter ->
            buildJsonObject {
                put("chapterIndex", index)
                put("title", chapter.title.takeIf { it.isNotBlank() } ?: "Chapter ${index + 1}")
                chapter.baseHref?.let { put("href", it) }
                put("depth", chapter.depth)
                put("chars", chapter.plainText.length)
            }
        },
    )

    /**
     * One page of text. [maxChars] caps the payload so an agent reading a dense page does
     * not drown; the response says how much was cut.
     */
    fun pageJson(
        session: ReaderSessionState,
        index: Int,
        maxChars: Int = DefaultMaxChars,
        label: String = "page",
    ): JsonObject {
        val pages = session.reader.pages
        val page = pages.getOrNull(index) ?: throw AgentFailure.notFound(
            label,
            "$index (this book has ${pages.size} pages, 0-based)",
        )
        val text = page.text
        val clipped = text.length > maxChars
        return buildJsonObject {
            put("pageIndex", page.pageIndex)
            put("pageNumber", page.pageIndex + 1)
            put("pageCount", pages.size)
            put("chapterIndex", page.chapterIndex)
            put("chapterTitle", page.chapterTitle)
            put("startOffset", page.startOffset)
            put("endOffset", page.endOffset)
            put("chars", text.length)
            put("text", if (clipped) text.take(maxChars) else text)
            if (clipped) {
                put("truncated", true)
                put("remainingChars", text.length - maxChars)
            }
            val chapter = session.reader.book.chapters.getOrNull(page.chapterIndex)
            put(
                "locator",
                ReaderLocator(
                    chapterIndex = page.chapterIndex,
                    chapterId = chapter?.id,
                    href = chapter?.baseHref,
                    pageIndex = page.pageIndex,
                    startOffset = page.startOffset,
                    endOffset = page.endOffset,
                ).toAgentPositionJson(),
            )
        }
    }

    /** A run of pages, each capped so a range read stays a reasonable payload. */
    fun pagesJson(
        session: ReaderSessionState,
        fromIndex: Int,
        toIndex: Int,
        maxChars: Int = DefaultMaxChars,
    ): JsonObject {
        val pages = session.reader.pages
        if (pages.isEmpty()) throw AgentFailure.notFound("pages", "this book has none")
        val from = fromIndex.coerceIn(0, pages.lastIndex)
        val to = toIndex.coerceIn(from, pages.lastIndex)
        return buildJsonObject {
            put("fromPageIndex", from)
            put("toPageIndex", to)
            put("pageCount", pages.size)
            put(
                "pages",
                JsonArray((from..to).map { pageJson(session, it, maxChars = maxChars) }),
            )
        }
    }

    /** Progress through the book, the same numbers the reader's footer shows. */
    fun progressJson(session: ReaderSessionState): JsonObject {
        val reader = session.reader
        val page = reader.currentPage
        return buildJsonObject {
            put("pageIndex", reader.currentPageIndex)
            put("pageNumber", reader.currentPageIndex + 1)
            put("pageCount", reader.pages.size)
            put("progressPercent", reader.progress)
            page?.let {
                put("chapterIndex", it.chapterIndex)
                put("chapterTitle", it.chapterTitle)
            }
            put("readingMode", reader.settings.readingMode.name.lowercase())
            put("visiblePageIndices", JsonArray(reader.visiblePages.map { JsonPrimitive(it.pageIndex) }))
            put("canGoNext", reader.canGoNext)
            put("canGoPrevious", reader.canGoPrevious)
        }
    }

    /** Every match for [query], with a preview and the locator to land on. */
    fun searchJson(
        book: SharedEpubBook,
        bookItem: BookItem,
        query: String,
        limit: Int,
        matchCase: Boolean = false,
        wholeWords: Boolean = false,
    ): JsonObject {
        val normalized = query.trim()
        if (normalized.isEmpty()) throw AgentFailure.invalidArgument("query", "a non-empty search term")
        val settings = settingsFor(bookItem)
        val engine = ReaderEngine()
        val session = anchor(book = book, bookItem = bookItem, settings = settings).session
        val searched = engine.search(
            session.copy(searchOptions = ReaderSearchOptions(matchCase = matchCase, wholeWords = wholeWords)),
            normalized,
        )
        val results = searched.searchResults
        val window = results.take(limit.coerceIn(1, MaxSearchResults))
        return buildJsonObject {
            put("query", normalized)
            put("matchCount", results.size)
            put("pageCount", session.reader.pages.size)
            put(
                "matches",
                JsonArray(
                    window.map { result ->
                        buildJsonObject {
                            put("pageIndex", result.pageIndex)
                            put("pageNumber", result.pageIndex + 1)
                            put("chapterIndex", result.chapterIndex)
                            put("chapterTitle", result.chapterTitle)
                            put("preview", result.preview)
                            put("locator", result.locator.toAgentPositionJson())
                        }
                    },
                ),
            )
            if (results.size > window.size) put("more", results.size - window.size)
        }
    }

    private const val DefaultMaxChars = 6_000

    private const val MaxSearchResults = 100

    /** Whether pages of [type] are pages of text, which is what this engine lays out. */
    fun handles(type: FileType): Boolean = SharedFileCapabilities.surfaceFor(type, ReaderPlatform.DESKTOP)
        .let { it == ReaderFeatureSurface.EPUB_READER || it == ReaderFeatureSurface.TEXT_READER }
}

/** The title an agent sees: the user's title, the file's, or the file name without extension. */
internal fun BookItem.readerTitle(): String = title?.takeIf { it.isNotBlank() }
    ?: path?.substringAfterLast('/')?.substringBeforeLast('.')?.takeIf { it.isNotBlank() }
    ?: displayName


