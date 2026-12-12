package com.aryan.reader.shared.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.ShelfRecord
import com.aryan.reader.shared.SmartCollectionEngine
import com.aryan.reader.shared.SmartField
import com.aryan.reader.shared.SmartOperator
import com.aryan.reader.shared.SmartRule
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Shelves, including smart shelves: a shelf defined by rules ("unread sci-fi over 300 pages")
 * is exactly what an agent can build faster than a person can click through filters.
 */
object AgentShelfCommands {

    private const val shelfIdPrefix = "shelf_agent_"
    private const val smartShelfIdPrefix = "smart_agent_"

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "shelves.list",
            summary = "Every shelf with its book count; smart shelves are marked.",
            domain = "shelves",
            mutating = false,
        ) { context, _ ->
            val snapshot = context.snapshot
            val shelves = snapshot.shelfRecords.filterNot { it.isDeleted }
            AgentOutcome(
                result = buildJsonObject {
                    put(
                        "shelves",
                        JsonArray(
                            shelves.map { record ->
                                record.toAgentJson().let { json ->
                                    JsonObject(
                                        json + ("bookCount" to JsonPrimitive(shelfBooks(snapshot, record).size)),
                                    )
                                }
                            },
                        ),
                    )
                },
            )
        },
        AgentCommandSpec(
            id = "shelves.get",
            summary = "One shelf and the books it holds, by id or by name.",
            domain = "shelves",
            mutating = false,
            args = listOf(
                AgentArg(
                    name = "shelf",
                    kind = AgentValueKind.STRING,
                    summary = "Shelf id or name.",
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
            val shelfRef = arguments.requireString("shelf")
            val record = AgentLibraryEditor.shelfByRef(context.snapshot, shelfRef)
                ?: throw AgentFailure.notFound("shelf", shelfRef)
            val books = shelfBooks(context.snapshot, record)
            val limit = arguments.int("limit", 100).coerceIn(1, 500)
            AgentOutcome(
                result = buildJsonObject {
                    put("shelf", record.toAgentJson())
                    put("total", books.size)
                    put("books", JsonArray(books.take(limit).map { book -> book.toAgentJson() }))
                },
            )
        },
        AgentCommandSpec(
            id = "shelves.create",
            summary = "Create a plain shelf, or a smart shelf from rules when smart is true.",
            domain = "shelves",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "name",
                    kind = AgentValueKind.STRING,
                    summary = "Shelf name.",
                    required = true,
                ),
                AgentArg(
                    name = "bookIds",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Books to put in a plain shelf.",
                ),
                AgentArg(
                    name = "smart",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Create a smart shelf defined by rules instead of a list.",
                ),
                AgentArg(
                    name = "matchAll",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "For a smart shelf: require every rule (default) or any of them.",
                ),
                AgentArg(
                    name = "rules",
                    kind = AgentValueKind.JSON,
                    summary = "For a smart shelf: [{\"field\": \"TAG\", \"operator\": \"EQUALS\", \"value\": \"sci-fi\"}].",
                ),
            ),
        ) { context, arguments ->
            val name = arguments.requireString("name")
            val createdAt = context.nowMillis()
            val next: SharedLibrarySnapshot
            val record: ShelfRecord
            if (arguments.boolean("smart", false)) {
                val rules = parseRules(arguments.element("rules"))
                val id = "$smartShelfIdPrefix$createdAt"
                next = AgentLibraryEditor.createSmartShelf(
                    snapshot = context.snapshot,
                    id = id,
                    name = name,
                    matchAll = arguments.boolean("matchAll", true),
                    rules = rules,
                    nowMillis = createdAt,
                )
                record = next.shelfRecords.last { it.id == id }
            } else {
                val id = "$shelfIdPrefix$createdAt"
                next = AgentLibraryEditor.createShelf(
                    snapshot = context.snapshot,
                    id = id,
                    name = name,
                    bookIds = arguments.stringList("bookIds"),
                    nowMillis = createdAt,
                )
                record = next.shelfRecords.last { it.id == id }
            }
            AgentOutcome(
                result = buildJsonObject {
                    put("shelf", record.toAgentJson())
                    put("bookCount", shelfBooks(next, record).size)
                },
                snapshot = next,
            )
        },
        AgentCommandSpec(
            id = "shelves.rename",
            summary = "Rename a shelf.",
            domain = "shelves",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "shelf",
                    kind = AgentValueKind.STRING,
                    summary = "Shelf id or name.",
                    required = true,
                ),
                AgentArg(
                    name = "name",
                    kind = AgentValueKind.STRING,
                    summary = "New shelf name.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val shelfRef = arguments.requireString("shelf")
            val next = AgentLibraryEditor.renameShelf(
                snapshot = context.snapshot,
                shelfRef = shelfRef,
                name = arguments.requireString("name"),
                nowMillis = context.nowMillis(),
            )
            val record = AgentLibraryEditor.shelfByRef(next, shelfRef)
            AgentOutcome(
                result = buildJsonObject {
                    put("shelf", record?.toAgentJson() ?: buildJsonObject { })
                },
                snapshot = next,
            )
        },
        AgentCommandSpec(
            id = "shelves.delete",
            summary = "Delete a shelf; its books stay in the library.",
            domain = "shelves",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "shelf",
                    kind = AgentValueKind.STRING,
                    summary = "Shelf id or name.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val shelfRef = arguments.requireString("shelf")
            val record = AgentLibraryEditor.shelfByRef(context.snapshot, shelfRef)
                ?: throw AgentFailure.notFound("shelf", shelfRef)
            val next = AgentLibraryEditor.deleteShelf(context.snapshot, shelfRef)
            AgentOutcome(
                result = buildJsonObject {
                    put("deleted", record.toAgentJson())
                },
                snapshot = next,
            )
        },
        AgentCommandSpec(
            id = "shelves.add",
            summary = "Add books to a plain shelf.",
            domain = "shelves",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "shelf",
                    kind = AgentValueKind.STRING,
                    summary = "Shelf id or name.",
                    required = true,
                ),
                AgentArg(
                    name = "bookIds",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Book ids to add.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val shelfRef = arguments.requireString("shelf")
            val next = AgentLibraryEditor.addBooksToShelf(
                snapshot = context.snapshot,
                shelfRef = shelfRef,
                bookIds = arguments.stringList("bookIds"),
                nowMillis = context.nowMillis(),
            )
            val record = AgentLibraryEditor.shelfByRef(next, shelfRef)
            AgentOutcome(
                result = buildJsonObject {
                    put("shelf", record?.toAgentJson() ?: buildJsonObject { })
                    put("bookCount", record?.let { shelfBooks(next, it).size } ?: 0)
                },
                snapshot = next,
            )
        },
        AgentCommandSpec(
            id = "shelves.remove",
            summary = "Remove books from a plain shelf.",
            domain = "shelves",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "shelf",
                    kind = AgentValueKind.STRING,
                    summary = "Shelf id or name.",
                    required = true,
                ),
                AgentArg(
                    name = "bookIds",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Book ids to remove from the shelf.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val shelfRef = arguments.requireString("shelf")
            val next = AgentLibraryEditor.removeBooksFromShelf(
                snapshot = context.snapshot,
                shelfRef = shelfRef,
                bookIds = arguments.stringList("bookIds"),
                nowMillis = context.nowMillis(),
            )
            val record = AgentLibraryEditor.shelfByRef(next, shelfRef)
            AgentOutcome(
                result = buildJsonObject {
                    put("shelf", record?.toAgentJson() ?: buildJsonObject { })
                    put("bookCount", record?.let { shelfBooks(next, it).size } ?: 0)
                },
                snapshot = next,
            )
        },
    )

    /** The books a shelf holds: the refs it owns, or the books its rules match. */
    fun shelfBooks(snapshot: SharedLibrarySnapshot, record: ShelfRecord): List<BookItem> {
        val libraryBooks = snapshot.books.filter { it.type != FileType.AUDIOBOOK }
        if (record.isSmart) {
            val definition = SmartCollectionEngine.fromJson(record.smartRulesJson) ?: return emptyList()
            return libraryBooks.filter { book -> SmartCollectionEngine.evaluate(book, definition) }
        }
        val ids = snapshot.shelfRefs
            .filter { it.shelfId == record.id }
            .sortedBy { it.addedAt }
            .mapTo(mutableSetOf()) { it.bookId }
        return libraryBooks.filter { it.id in ids }
    }

    private fun parseRules(element: kotlinx.serialization.json.JsonElement?): List<SmartRule> {
        val array = element as? JsonArray
            ?: throw AgentFailure.invalidArgument(
                "rules",
                "an array of {\"field\", \"operator\", \"value\"} objects",
            )
        if (array.isEmpty()) throw AgentFailure.invalidArgument("rules", "at least one rule")
        return array.map { entry ->
            val rule = entry as? JsonObject
                ?: throw AgentFailure.invalidArgument("rules", "an array of rule objects")
            val field = (rule["field"] as? JsonPrimitive)?.content
                ?.let { raw -> runCatching { SmartField.valueOf(raw.uppercase()) }.getOrNull() }
                ?: throw AgentFailure.invalidArgument("rules.field", "one of ${SmartField.entries.joinToString(", ")}")
            val operator = (rule["operator"] as? JsonPrimitive)?.content
                ?.let { raw -> runCatching { SmartOperator.valueOf(raw.uppercase()) }.getOrNull() }
                ?: throw AgentFailure.invalidArgument(
                    "rules.operator",
                    "one of ${SmartOperator.entries.joinToString(", ")}",
                )
            val value = (rule["value"] as? JsonPrimitive)?.content?.trim().orEmpty()
            if (value.isEmpty()) throw AgentFailure.invalidArgument("rules.value", "a non-blank value")
            SmartRule(field = field, operator = operator, value = value)
        }
    }
}
