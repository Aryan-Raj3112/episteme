package com.aryan.reader.shared.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.SharedLibrarySnapshot
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What the reading surface has on screen right now: the windows and tabs a host has open,
 * with where each one is. Ops plan against this, so an agent reads one picture instead of
 * guessing, and effects are given the same picture to act on.
 */
data class AgentReaderContext(
    val records: List<AgentReaderRecord>,
    /** Protocol version of the context: additive only, like the protocol itself. */
    val v: Int = AgentProtocolVersion,
) {

    companion object {
        val None: AgentReaderContext = AgentReaderContext(records = emptyList())
    }
}

/** One open reading surface: a reader window on desktop, an open reader on mobile. */
data class AgentReaderRecord(
    val id: String,
    val bookId: String,
    /** The book's file type name, e.g. "EPUB" or "PDF". */
    val format: String,
    val title: String,
    /** "opening", "text", "pdf", "password", or whatever else a host shows. */
    val status: String,
    val focused: Boolean = false,
    val position: AgentReaderPosition? = null,
    val bookmarks: Int = 0,
    val highlights: Int = 0,
)

data class AgentReaderPosition(
    val pageIndex: Int? = null,
    val pageCount: Int? = null,
    /** One-based, as the reader shows it. */
    val pageNumber: Int? = null,
    val chapterIndex: Int? = null,
    val chapterTitle: String? = null,
    val progressPercent: Float? = null,
    val locator: ReaderLocator? = null,
    val readingMode: String? = null,
)

/** A locator as JSON, and back; the same fields the library stores and syncs. */
internal fun ReaderLocator?.toAgentPositionJson(): JsonObject {
    val locator = this ?: return JsonObject(emptyMap())
    return buildJsonObject {
        locator.chapterIndex?.let { put("chapterIndex", it) }
        locator.chapterId?.let { put("chapterId", it) }
        locator.href?.let { put("href", it) }
        locator.pageIndex?.let { put("pageIndex", it) }
        locator.startOffset?.let { put("startOffset", it) }
        locator.endOffset?.let { put("endOffset", it) }
        locator.blockIndex?.let { put("blockIndex", it) }
        locator.charOffset?.let { put("charOffset", it) }
        locator.textQuote?.let { put("textQuote", it) }
        locator.cfi?.let { put("cfi", it) }
    }
}

internal fun AgentReaderPosition.toAgentJson(): JsonObject = buildJsonObject {
    pageIndex?.let { put("pageIndex", it) }
    pageNumber?.let { put("pageNumber", it) }
    pageCount?.let { put("pageCount", it) }
    chapterIndex?.let { put("chapterIndex", it) }
    chapterTitle?.let { put("chapterTitle", it) }
    progressPercent?.let { put("progressPercent", it) }
    readingMode?.let { put("readingMode", it) }
    locator?.let { put("locator", it.toAgentPositionJson()) }
}

internal fun AgentReaderRecord.toAgentJson(): JsonObject = buildJsonObject {
        put("readerId", id)
        put("bookId", bookId)
        put("format", format)
        put("title", title)
        put("status", status)
        if (focused) put("focused", true)
        if (bookmarks > 0) put("bookmarks", bookmarks)
        if (highlights > 0) put("highlights", highlights)
        position?.let { put("position", it.toAgentJson()) }
    }

/**
 * The host's reading surface: what is open, and how to open, show, move, and close it.
 *
 * Every effect is something the host performs on its own UI state, exactly as a click would;
 * any library change an op needs is returned through [AgentOutcome.snapshot] instead. A host
 * that has no surface (the offline library-file path) supplies [HeadlessAgentReaderHost], and
 * the reader ops report `unsupported` there rather than pretending.
 */
interface AgentReaderHost {

    /**
     * Checks that [op] can run here, and fails with the reason when it cannot: `unsupported`
     * when this host performs no reader effects, `ui_required` when it needs the app in front.
     */
    suspend fun requireSurface(op: String)

    suspend fun context(): AgentReaderContext

    /** Opens (or focuses) [bookId]; the record is what is now on screen for it. */
    suspend fun open(bookId: String, request: AgentReaderOpenRequest): AgentReaderRecord

    /** Brings the matching record to the front. */
    suspend fun present(request: AgentReaderPresentRequest): AgentReaderRecord

    /**
     * Moves the reader to [request.target]. The returned record is read back after the
     * surface settles, so it reflects where the reader actually landed.
     */
    suspend fun navigate(request: AgentReaderNavigateRequest): AgentReaderRecord

    /** Closes the matching record; null when nothing matched (an already-closed reader). */
    suspend fun close(request: AgentReaderCloseRequest): List<AgentReaderRecord>

    /**
     * Searches a book the text reader cannot open (a PDF, a comic), through the viewer's own
     * text index. The default is honest: this host does not search such books.
     */
    suspend fun searchBookText(book: BookItem, query: String, limit: Int): List<AgentBookMatch> =
        throw AgentFailure.unsupported(
            "This host cannot search ${book.type.name} books.",
            field = "book",
        )
}

/** One match inside a book the text reader cannot open. */
data class AgentBookMatch(
    /** Zero-based page the match is on. */
    val pageIndex: Int,
    val pageNumber: Int,
    /** A little text around the match. */
    val preview: String,
    val matchOffsetInPreview: Int = -1,
    val matchLength: Int = 0,
)

/**
 * Loads a book's content for reads that never touch a surface (text, table of contents).
 *
 * A host answers with what it already has on screen when the book is open, and from the file
 * otherwise, so an agent reading an open book sees the very pages the person does.
 */
fun interface AgentBookResolver {

    suspend fun loadBook(bookId: String, book: BookItem): SharedEpubBook

    companion object {
        /** The honest default: the platform-neutral layer has no file system to read books from. */
        val Unavailable: AgentBookResolver = AgentBookResolver { _, book ->
            throw AgentFailure.headless(
                "No book content is available for ${book.readerTitle()} on this host.",
            )
        }
    }
}

/** A host without a reading surface: every reader effect is reported, never simulated. */
object HeadlessAgentReaderHost : AgentReaderHost {

    override suspend fun requireSurface(op: String): Unit = throw AgentFailure.headless(
        "\"$op\" drives the reading surface, and this host has none. " +
            "Run it against the app (agent server or MCP) instead of the library file.",
    )

    override suspend fun context(): AgentReaderContext = AgentReaderContext.None

    override suspend fun open(bookId: String, request: AgentReaderOpenRequest): AgentReaderRecord =
        throw AgentFailure.headless("This host cannot open a reader.")

    override suspend fun present(request: AgentReaderPresentRequest): AgentReaderRecord =
        throw AgentFailure.headless("This host has no reader to show.")

    override suspend fun navigate(request: AgentReaderNavigateRequest): AgentReaderRecord =
        throw AgentFailure.headless("This host has no reader to move.")

    override suspend fun close(request: AgentReaderCloseRequest): List<AgentReaderRecord> =
        throw AgentFailure.headless("This host has no reader to close.")
}

/** How a reader should be opened or focused. */
data class AgentReaderOpenRequest(
    /** "auto" opens the full reader, "window" insists on it even when a sheet is open. */
    val surface: AgentReaderSurface = AgentReaderSurface.AUTO,
    /** Only show what is already open; do not open anything. */
    val focusOnly: Boolean = false,
    val force: Boolean = false,
    val password: String? = null,
)

/** Which record [AgentReaderHost.present] should show. */
data class AgentReaderPresentRequest(
    /** Record id from the context the request was planned against. */
    val readerId: String? = null,
    val bookId: String? = null,
    val surface: AgentReaderSurface = AgentReaderSurface.AUTO,
)

/**
 * Where [AgentReaderHost.navigate] should take a reader. A host resolves this with its own
 * engine, so "next" respects the surface's spread layout: two pages at a time stays two.
 */
data class AgentReaderNavigateRequest(
    val readerId: String? = null,
    val bookId: String? = null,
    val surface: AgentReaderSurface = AgentReaderSurface.AUTO,
    /** Null means "stay on the same page": a highlight, say, lands inside the current page. */
    val target: AgentReaderNavigationTarget? = null,
    /** Pages to turn from wherever the reader is; negative turns back. */
    val pages: Int? = null,
    /** Close the reader's own chrome (search) as well as moving. */
    val dismissSearch: Boolean = false,
)

data class AgentReaderCloseRequest(
    val readerId: String? = null,
    val bookId: String? = null,
    /** Close every open reader. */
    val all: Boolean = false,
)

/**
 * Where a navigation lands. Every field is optional and they combine: a page wins over a
 * chapter, a chapter over a fraction, and a locator is resolved by the reader's own rules.
 * [chapterIndex] is zero-based; [pageNumber] is one-based, as the reader shows it.
 */
data class AgentReaderNavigationTarget(
    val pageIndex: Int? = null,
    val pageNumber: Int? = null,
    val chapterIndex: Int? = null,
    val href: String? = null,
    val cfi: String? = null,
    val locator: ReaderLocator? = null,
    /** Fraction through the book, 0.0–1.0 (0.25 is a quarter of the way in). */
    val fraction: Float? = null,
    val locate: AgentReaderNavigationLocate = AgentReaderNavigationLocate.NEAR,
) {

    val isEmpty: Boolean
        get() = pageIndex == null && pageNumber == null && chapterIndex == null && href == null &&
            cfi == null && locator == null && fraction == null
}

/** How exact a landing should be: the approximate spot ("near") or the exact one ("exact"). */
enum class AgentReaderNavigationLocate(val wireName: String) {
    NEAR("near"),
    EXACT("exact");

    companion object {
        fun fromWire(raw: String?): AgentReaderNavigationLocate =
            entries.firstOrNull { it.wireName == raw?.trim()?.lowercase() } ?: NEAR
    }
}

/** Whether a host should open its own full surface or reuse what is already in front. */
enum class AgentReaderSurface(val wireName: String) {
    AUTO("auto"),
    WINDOW("window");

    companion object {
        fun fromWire(raw: String?): AgentReaderSurface =
            entries.firstOrNull { it.wireName == raw?.trim()?.lowercase() } ?: AUTO
    }
}

/**
 * The snapshot with [bookId]'s persisted copy replaced by [book] — position, bookmarks,
 * highlights, and settings all travel in that one entry — and every other field kept.
 */
fun SharedLibrarySnapshot.withBook(bookId: String, book: BookItem): SharedLibrarySnapshot {
    if (books.none { it.id == bookId }) throw AgentFailure.notFound("book", bookId)
    return copy(books = books.map { existing -> if (existing.id == bookId) book else existing })
}
