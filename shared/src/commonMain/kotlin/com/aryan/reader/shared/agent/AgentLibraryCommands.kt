package com.aryan.reader.shared.agent

import com.aryan.reader.shared.SortOrder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Reading and shaping the library: list, search, inspect, rename, remove. */
object AgentLibraryCommands {

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "library.list",
            summary = "Books after the same search, filters, and sort the library screen uses.",
            domain = "library",
            mutating = false,
            args = listOf(
                AgentArg(
                    name = "query",
                    kind = AgentValueKind.STRING,
                    summary = "Text matched against title, author, display name, and tag names.",
                ),
                AgentArg(
                    name = "fileTypes",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "File types to keep, e.g. [\"PDF\", \"EPUB\"].",
                ),
                AgentArg(
                    name = "readStatus",
                    kind = AgentValueKind.ENUM,
                    summary = "Read status to keep.",
                    values = listOf("ALL", "UNREAD", "IN_PROGRESS", "COMPLETED"),
                ),
                AgentArg(
                    name = "tagIds",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Only books carrying one of these tag ids.",
                ),
                AgentArg(
                    name = "sourceFolders",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Only books from these source folders.",
                ),
                AgentArg(
                    name = "sortOrder",
                    kind = AgentValueKind.ENUM,
                    summary = "Order; defaults to the library's own sort order.",
                    values = SortOrder.entries.map { it.name },
                ),
                AgentArg(
                    name = "limit",
                    kind = AgentValueKind.INT,
                    summary = "How many books to return.",
                    minimum = 1.0,
                    maximum = 500.0,
                ),
                AgentArg(
                    name = "offset",
                    kind = AgentValueKind.INT,
                    summary = "How many books to skip.",
                    minimum = 0.0,
                ),
            ),
        ) { context, arguments ->
            val snapshot = context.snapshot
            val page = snapshot.queryBooks(
                text = arguments.string("query"),
                filters = agentLibraryFilters(
                    fileTypes = arguments.stringList("fileTypes"),
                    readStatus = arguments.string("readStatus"),
                    tagIds = arguments.stringList("tagIds"),
                    sourceFolders = arguments.stringList("sourceFolders"),
                ),
                sortOrder = arguments.string("sortOrder")
                    ?.let { name -> runCatching { SortOrder.valueOf(name) }.getOrNull() }
                    ?: snapshot.sortOrder,
                limit = arguments.int("limit", 50),
                offset = arguments.int("offset", 0),
            )
            AgentOutcome(
                result = buildJsonObject {
                    put("total", page.total)
                    put("count", page.books.size)
                    put("books", page.books.toAgentJsonArray())
                },
            )
        },
        AgentCommandSpec(
            id = "library.search",
            summary = "Search the library's metadata; same matching as the search box.",
            domain = "library",
            mutating = false,
            args = listOf(
                AgentArg(
                    name = "query",
                    kind = AgentValueKind.STRING,
                    summary = "Search text.",
                    required = true,
                ),
                AgentArg(
                    name = "limit",
                    kind = AgentValueKind.INT,
                    summary = "How many books to return.",
                    minimum = 1.0,
                    maximum = 500.0,
                ),
            ),
        ) { context, arguments ->
            val query = arguments.requireString("query")
            val page = context.snapshot.queryBooks(
                text = query,
                filters = com.aryan.reader.shared.LibraryFilters(),
                sortOrder = context.snapshot.sortOrder,
                limit = arguments.int("limit", 50),
                offset = 0,
            )
            AgentOutcome(
                result = buildJsonObject {
                    put("query", query)
                    put("total", page.total)
                    put("books", page.books.toAgentJsonArray())
                },
            )
        },
        AgentCommandSpec(
            id = "library.get",
            summary = "One book with its shelves and tags.",
            domain = "library",
            mutating = false,
            args = listOf(
                AgentArg(
                    name = "bookId",
                    kind = AgentValueKind.STRING,
                    summary = "Book id.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val bookId = arguments.requireString("bookId")
            val snapshot = context.snapshot
            val book = snapshot.findBook(bookId) ?: throw AgentFailure.notFound("book", bookId)
            val shelfIds = snapshot.shelfRefs
                .filter { it.bookId == book.id }
                .map { it.shelfId }
            AgentOutcome(
                result = buildJsonObject {
                    put("book", book.toAgentJson())
                    put("tags", JsonArray(snapshot.tagsForBook(book).map { tag -> tag.toAgentJson() }))
                    put("shelfIds", JsonArray(shelfIds.map { JsonPrimitive(it) }))
                },
            )
        },
        AgentCommandSpec(
            id = "library.update",
            summary = "Change a book's title or author.",
            domain = "library",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "bookId",
                    kind = AgentValueKind.STRING,
                    summary = "Book id.",
                    required = true,
                ),
                AgentArg(
                    name = "title",
                    kind = AgentValueKind.STRING,
                    summary = "New title.",
                ),
                AgentArg(
                    name = "author",
                    kind = AgentValueKind.STRING,
                    summary = "New author.",
                ),
            ),
        ) { context, arguments ->
            val bookId = arguments.requireString("bookId")
            val next = AgentLibraryEditor.updateBook(
                snapshot = context.snapshot,
                bookId = bookId,
                title = arguments.string("title"),
                author = arguments.string("author"),
            )
            AgentOutcome(
                result = buildJsonObject {
                    put("book", next.findBook(bookId)?.toAgentJson() ?: buildJsonObject { })
                },
                snapshot = next,
            )
        },
        AgentCommandSpec(
            id = "library.remove",
            summary = "Remove books from the library (their files stay on disk).",
            domain = "library",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "bookIds",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Book ids to remove.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val bookIds = arguments.stringList("bookIds")
            if (bookIds.isEmpty()) throw AgentFailure.invalidArgument("bookIds", "at least one book id")
            val next = AgentLibraryEditor.removeBooks(context.snapshot, bookIds)
            AgentOutcome(
                result = buildJsonObject {
                    put("removed", bookIds.size)
                    put("books", next.books.size)
                },
                snapshot = next,
            )
        },
    )
}
