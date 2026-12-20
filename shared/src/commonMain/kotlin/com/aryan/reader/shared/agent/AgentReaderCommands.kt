package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.BookItem
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Opening, showing, moving, and closing readers: the ops that drive the app's own surface.
 *
 * They are separated from the reads ([AgentReaderReadCommands]) on purpose. A read
 * (`reader.text`) answers from the book file and works anywhere; a surface op needs a host
 * with the app running, and says so when it does not have one instead of pretending.
 */
object AgentReaderCommands {

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "reader.open",
            summary = "Open a book in the reader (or focus it when it is already open).",
            domain = "reader",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = setOf(ReaderPlatform.DESKTOP, ReaderPlatform.IOS),
            available = surfaceGate("reader.open"),
            args = listOf(
                agentBookRefArg(),
                AgentArg(
                    name = "surface",
                    kind = AgentValueKind.ENUM,
                    summary = "auto opens the full reader; window insists on it over an inline sheet.",
                    values = AgentReaderSurface.entries.map { it.wireName },
                ),
                AgentArg(
                    name = "focusOnly",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Only show what is already open; do not open anything new.",
                ),
                AgentArg(
                    name = "force",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Open even when another reader is already in front.",
                ),
                AgentArg(
                    name = "password",
                    kind = AgentValueKind.STRING,
                    summary = "For a book that needs a password to open.",
                ),
                AgentArg(
                    name = "wait",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Return once the book is laid out and the reader can be read (default true).",
                ),
            ),
        ) { context, arguments ->
            val (bookId, book) = context.resolveAgentBook(arguments)
            val request = AgentReaderOpenRequest(
                surface = AgentReaderSurface.fromWire(arguments.string("surface")),
                focusOnly = arguments.boolean("focusOnly", false),
                force = arguments.boolean("force", false),
                password = arguments.string("password"),
            )
            val record = context.reader.open(bookId, request)
            AgentOutcome(
                result = buildJsonObject {
                    put("opened", true)
                    put("reader", record.toAgentJson())
                    put("bookId", book.id)
                },
            )
        },
        AgentCommandSpec(
            id = "reader.present",
            summary = "Bring an open reader to the front: by its id, or the first reader of a book.",
            domain = "reader",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = setOf(ReaderPlatform.DESKTOP, ReaderPlatform.IOS),
            available = surfaceGate("reader.present"),
            args = listOf(
                AgentArg(
                    name = "readerId",
                    kind = AgentValueKind.STRING,
                    summary = "Reader id from reader.state or reader.open.",
                ),
                agentBookRefArg(),
                AgentArg(
                    name = "surface",
                    kind = AgentValueKind.ENUM,
                    summary = "auto shows the in-front reader; window insists on a window.",
                    values = AgentReaderSurface.entries.map { it.wireName },
                ),
            ),
        ) { context, arguments ->
            val requestedId = arguments.string("readerId")?.trim()?.takeIf { it.isNotEmpty() }
            val bookId = arguments.string("book")?.let { resolveBookRef(context, it) }
            if (requestedId.isNullOrEmpty() && bookId == null) {
                throw AgentFailure.invalidArgument("readerId", "a reader id, or a bookId")
            }
            val contextRecords = context.reader.context().records
            val match = contextRecords.firstOrNull { record ->
                (requestedId != null && record.id == requestedId) || (bookId != null && record.bookId == bookId)
            }
            match ?: throw AgentFailure.notFound(
                if (requestedId != null) "reader" else "open reader for this book",
                (requestedId ?: bookId).orEmpty(),
            )
            val record = context.reader.present(
                AgentReaderPresentRequest(
                    readerId = match.id,
                    bookId = match.bookId,
                    surface = AgentReaderSurface.fromWire(arguments.string("surface")),
                ),
            )
            AgentOutcome(
                result = buildJsonObject {
                    put("reader", record.toAgentJson())
                    put("readers", JsonArray(context.reader.context().records.map { it.toAgentJson() }))
                },
            )
        },
        AgentCommandSpec(
            id = "reader.close",
            summary = "Close a reader window (or every open reader).",
            domain = "reader",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = setOf(ReaderPlatform.DESKTOP, ReaderPlatform.IOS),
            available = surfaceGate("reader.close"),
            args = listOf(
                AgentArg(
                    name = "readerId",
                    kind = AgentValueKind.STRING,
                    summary = "Reader id from reader.state.",
                ),
                agentBookRefArg(),
                AgentArg(
                    name = "all",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Close every open reader.",
                ),
            ),
        ) { context, arguments ->
            val readerId = arguments.string("readerId")?.trim()
            val all = arguments.boolean("all", false)
            val bookId = if (readerId.isNullOrEmpty() && !all) {
                context.resolveAgentBook(arguments).first
            } else {
                null
            }
            if (readerId.isNullOrEmpty() && bookId == null && !all) {
                throw AgentFailure.invalidArgument("readerId", "a reader id, a bookId, or all: true")
            }
            val closed = context.reader.close(
                AgentReaderCloseRequest(readerId = readerId?.takeIf { it.isNotEmpty() }, bookId = bookId, all = all),
            )
            AgentOutcome(
                result = buildJsonObject {
                    put("closedCount", closed.size)
                    put("closed", JsonArray(closed.map { it.toAgentJson() }))
                    put("readers", JsonArray(context.reader.context().records.map { it.toAgentJson() }))
                },
            )
        },
        AgentCommandSpec(
            id = "reader.state",
            summary = "What is open, and where each reader is: the reading surface at a glance.",
            domain = "reader",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
        ) { context, _ ->
            val readerContext = context.reader.context()
            AgentOutcome(
                result = buildJsonObject {
                    put("readers", JsonArray(readerContext.records.map { it.toAgentJson() }))
                    put("count", readerContext.records.size)
                },
            )
        },
        AgentCommandSpec(
            id = "reader.goto",
            summary = "Move an open reader: to a page, a chapter, a locator, a fraction, or a position.",
            domain = "reader",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = setOf(ReaderPlatform.DESKTOP, ReaderPlatform.IOS),
            available = surfaceGate("reader.goto"),
            args = readTargetArgs() + listOf(
                AgentArg(
                    name = "readerId",
                    kind = AgentValueKind.STRING,
                    summary = "Reader id from reader.state.",
                ),
                agentBookRefArg(),
            ),
        ) { context, arguments ->
            val target = readNavigationTarget(arguments)
            if (target.isEmpty) {
                throw AgentFailure.invalidArgument(
                    "pageIndex",
                    "a target: pageIndex, pageNumber, chapterIndex, href, cfi, locator, or fraction",
                )
            }
            val readerId = arguments.string("readerId")?.trim()?.takeIf { it.isNotEmpty() }
            val bookId = if (readerId == null) {
                arguments.string("book")?.let { ref -> resolveBookRef(context, ref) }
            } else {
                null
            }
            val known = context.reader.context().records.firstOrNull { record ->
                (readerId != null && record.id == readerId) || (bookId != null && record.bookId == bookId)
            } ?: throw AgentFailure.notFound(
                if (readerId != null) "reader" else "open reader for this book",
                (readerId ?: bookId).orEmpty(),
            )
            val record = context.reader.navigate(
                AgentReaderNavigateRequest(
                    readerId = known.id,
                    bookId = known.bookId,
                    target = target,
                ),
            )
            AgentOutcome(
                result = buildJsonObject {
                    put("reader", record.toAgentJson())
                },
            )
        },
    )
}

/**
 * Reading without a window: the book file answers these, so they work in the app, in the
 * CLI, and against a library file alike.
 */
object AgentReaderReadCommands {

    val specs: List<AgentCommandSpec> = listOf(
        readSpec(
            id = "reader.toc",
            summary = "The book's table of contents: chapters in order, with their sizes.",
        ) { context, bookId, book, arguments ->
            val epub = context.requireTextBook(bookId, book)
            AgentOutcome(
                result = buildJsonObject {
                    put("bookId", bookId)
                    put("title", book.readerTitle())
                    put("chapterCount", epub.chapters.size)
                    put("toc", AgentReaderEngine.toc(epub))
                },
            )
        },
        readSpec(
            id = "reader.text",
            summary = "Read the current page, or the page a target names. Use pageIndex for another.",
            extraArgs = readTargetArgs() + listOf(
                AgentArg(
                    name = "maxChars",
                    kind = AgentValueKind.INT,
                    summary = "Cap on the text returned per page.",
                    minimum = 200.0,
                    maximum = 60_000.0,
                ),
                AgentArg(
                    name = "toPageIndex",
                    kind = AgentValueKind.INT,
                    summary = "Read a run of pages, from the resolved page to this one.",
                    minimum = 0.0,
                ),
            ),
        ) { context, bookId, book, arguments ->
            val epub = context.requireTextBook(bookId, book)
            val anchor = AgentReaderEngine.anchor(
                book = epub,
                bookItem = book,
                target = readNavigationTarget(arguments).takeIf { !it.isEmpty },
            )
            val maxChars = arguments.int("maxChars", 6_000).coerceIn(200, 60_000)
            val toPageIndex = arguments.element("toPageIndex")?.let { arguments.int("toPageIndex", anchor.pageIndex) }
            val result = if (toPageIndex != null) {
                AgentReaderEngine.pagesJson(anchor.session, anchor.pageIndex, toPageIndex, maxChars = maxChars)
            } else {
                buildJsonObject {
                    put("bookId", bookId)
                    put("title", book.readerTitle())
                    put("explicit", anchor.explicit)
                    AgentReaderEngine.pageJson(anchor.session, anchor.pageIndex, maxChars = maxChars).forEach { (key, value) ->
                        put(key, value)
                    }
                }
            }
            AgentOutcome(result = result)
        },
        readSpec(
            id = "reader.search",
            summary = "Search the book's text: every match, with a preview and where to go.",
            extraArgs = listOf(
                AgentArg(
                    name = "query",
                    kind = AgentValueKind.STRING,
                    summary = "What to look for.",
                    required = true,
                ),
                AgentArg(
                    name = "limit",
                    kind = AgentValueKind.INT,
                    summary = "How many matches to return.",
                    minimum = 1.0,
                    maximum = 100.0,
                ),
                AgentArg(
                    name = "matchCase",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Match the query's letter case exactly.",
                ),
                AgentArg(
                    name = "wholeWords",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Match whole words only.",
                ),
            ),
        ) { context, bookId, book, arguments ->
            val outcome = run block@{
            val query = arguments.requireString("query")
            val limit = arguments.int("limit", 25).coerceIn(1, 100)
            if (!AgentReaderEngine.handles(book.type)) {
                val matches = context.reader.searchBookText(book, query, limit)
                return@block AgentOutcome(
                    result = buildJsonObject {
                        put("bookId", bookId)
                        put("title", book.readerTitle())
                        put("query", query)
                        put("matchCount", matches.size)
                        put(
                            "matches",
                            buildJsonArray {
                                matches.take(limit).forEach { match ->
                                    add(
                                        buildJsonObject {
                                            put("pageIndex", match.pageIndex)
                                            put("pageNumber", match.pageNumber)
                                            put("preview", match.preview)
                                            put("matchOffsetInPreview", match.matchOffsetInPreview)
                                            put("matchLength", match.matchLength)
                                        }
                                    )
                                }
                            },
                        )
                    },
                )
            }
            val epub = context.requireTextBook(bookId, book)
            AgentOutcome(
                result = AgentReaderEngine.searchJson(
                    book = epub,
                    bookItem = book,
                    query = query,
                    limit = limit,
                    matchCase = arguments.boolean("matchCase", false),
                    wholeWords = arguments.boolean("wholeWords", false),
                ),
            )
            }
            outcome
        },
        readSpec(
            id = "reader.progress",
            summary = "How far through the book the reader is, with the locator it would resume from. " +
                "A target answers where that target is instead.",
            extraArgs = readTargetArgs(),
        ) { context, bookId, book, arguments ->
            val epub = context.requireTextBook(bookId, book)
            val target = readNavigationTarget(arguments).takeIf { !it.isEmpty }
            val anchor = AgentReaderEngine.anchor(book = epub, bookItem = book, target = target)
            AgentOutcome(
                result = buildJsonObject {
                    put("bookId", bookId)
                    put("title", book.readerTitle())
                    if (target != null) {
                        put("explicit", true)
                        put("locator", anchor.session.navigationLocator.toAgentPositionJson())
                    }
                    put("lastPageIndex", book.lastPageIndex)
                    put("storedLocator", (book.readerPosition ?: anchor.session.navigationLocator).toAgentPositionJson())
                    AgentReaderEngine.progressJson(anchor.session).forEach { (key, value) -> put(key, value) }
                },
            )
        },
    )

    private fun readSpec(
        id: String,
        summary: String,
        extraArgs: List<AgentArg> = emptyList(),
        run: suspend (AgentContext, String, BookItem, AgentArguments) -> AgentOutcome,
    ): AgentCommandSpec = AgentCommandSpec(
        id = id,
        summary = summary,
        domain = "reader",
        mutating = false,
        args = listOf(agentBookRefArg()) + extraArgs,
    ) { context, arguments ->
        val (bookId, book) = context.resolveAgentBook(arguments)
        run(context, bookId, book, arguments)
    }
}

/** The book a `book` argument names: its library id, and its entry. */
internal fun AgentContext.resolveAgentBook(arguments: AgentArguments): Pair<String, BookItem> {
    val ref = arguments.requireString("book")
    val book = AgentLibraryEditor.bookByRef(snapshot, ref)
        ?: throw AgentFailure.notFound("book", ref)
    return book.id to book
}

internal suspend fun AgentContext.requireTextBook(
    bookId: String,
    book: BookItem,
): SharedEpubBook {
    if (!AgentReaderEngine.handles(book.type)) {
        throw AgentFailure.unsupported(
            "\"$bookId\" is ${book.type.name}; its pages come from its own viewer, not the text reader.",
            field = "book",
        )
    }
    return books.loadBook(bookId, book)
}

private fun resolveBookRef(context: AgentContext, ref: String): String? {
    val book = AgentLibraryEditor.bookByRef(context.snapshot, ref)
        ?: throw AgentFailure.notFound("book", ref)
    return book.id
}

/** The gate every surface op shares: this host must be able to drive a reader at all. */
internal fun surfaceGate(op: String): suspend (AgentContext) -> Unit = { context ->
    context.reader.requireSurface(op)
}

internal fun agentBookRefArg(): AgentArg = AgentArg(
    name = "book",
    kind = AgentValueKind.STRING,
    summary = "Book id, title, or file name.",
    required = true,
)

/** Where a read or a navigation lands; shared so both name the same thing the same way. */
internal fun readTargetArgs(): List<AgentArg> = listOf(
    AgentArg(
        name = "pageIndex",
        kind = AgentValueKind.INT,
        summary = "Zero-based page.",
        minimum = 0.0,
    ),
    AgentArg(
        name = "pageNumber",
        kind = AgentValueKind.INT,
        summary = "One-based page, as the reader shows it.",
        minimum = 1.0,
    ),
    AgentArg(
        name = "chapterIndex",
        kind = AgentValueKind.INT,
        summary = "Zero-based chapter, from reader.toc.",
        minimum = 0.0,
    ),
    AgentArg(
        name = "href",
        kind = AgentValueKind.STRING,
        summary = "Chapter href (a spine item path).",
    ),
    AgentArg(
        name = "cfi",
        kind = AgentValueKind.STRING,
        summary = "An EPUB CFI, as the readers store it.",
    ),
    AgentArg(
        name = "fraction",
        kind = AgentValueKind.FLOAT,
        summary = "Position through the book, 0.0 to 1.0.",
        minimum = 0.0,
        maximum = 1.0,
    ),
    AgentArg(
        name = "locate",
        kind = AgentValueKind.ENUM,
        summary = "near lands close to the target; exact lands on its first character.",
        values = AgentReaderNavigationLocate.entries.map { it.wireName },
    ),
)

internal fun readNavigationTarget(arguments: AgentArguments): AgentReaderNavigationTarget =
    AgentReaderNavigationTarget(
        pageIndex = arguments.element("pageIndex")?.let { arguments.int("pageIndex", 0) },
        pageNumber = arguments.element("pageNumber")?.let { arguments.int("pageNumber", 1) },
        chapterIndex = arguments.element("chapterIndex")?.let { arguments.int("chapterIndex", 0) },
        href = arguments.string("href")?.trim()?.takeIf { it.isNotEmpty() },
        cfi = arguments.string("cfi")?.trim()?.takeIf { it.isNotEmpty() },
        fraction = arguments.floatOrNull("fraction"),
        locate = AgentReaderNavigationLocate.fromWire(arguments.string("locate")),
    )
