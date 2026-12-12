package com.aryan.reader.shared.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Tags: create, assign, unassign, delete. */
object AgentTagCommands {

    private const val tagIdPrefix = "tag_agent_"

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "tags.list",
            summary = "Every tag with how many books carry it.",
            domain = "tags",
            mutating = false,
        ) { context, _ ->
            val snapshot = context.snapshot
            AgentOutcome(
                result = buildJsonObject {
                    put(
                        "tags",
                        JsonArray(
                            snapshot.tags.map { tag ->
                                buildJsonObject {
                                    put("id", tag.id)
                                    put("name", tag.name)
                                    tag.color?.let { color -> put("color", color) }
                                    put("bookCount", snapshot.books.count { book -> book.tags.any { it.id == tag.id } })
                                }
                            },
                        ),
                    )
                },
            )
        },
        AgentCommandSpec(
            id = "tags.create",
            summary = "Create a tag, or return the existing tag with the same name.",
            domain = "tags",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "name",
                    kind = AgentValueKind.STRING,
                    summary = "Tag name.",
                    required = true,
                ),
                AgentArg(
                    name = "color",
                    kind = AgentValueKind.INT,
                    summary = "Tag colour as a signed ARGB integer.",
                ),
            ),
        ) { context, arguments ->
            val name = arguments.requireString("name")
            val createdAt = context.nowMillis()
            val (next, tag) = AgentLibraryEditor.createTag(
                snapshot = context.snapshot,
                id = "$tagIdPrefix$createdAt",
                name = name,
                colorArgb = runCatching {
                    arguments.element("color")?.jsonPrimitive?.intOrNull
                }.getOrNull(),
            )
            AgentOutcome(
                result = buildJsonObject {
                    put("tag", tag.toAgentJson())
                    put("created", context.snapshot.tags.none { it.id == tag.id })
                },
                snapshot = next,
            )
        },
        AgentCommandSpec(
            id = "tags.assign",
            summary = "Put a tag on books, by tag id or name.",
            domain = "tags",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "tag",
                    kind = AgentValueKind.STRING,
                    summary = "Tag id or name.",
                    required = true,
                ),
                AgentArg(
                    name = "bookIds",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Book ids to tag.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val tagRef = arguments.requireString("tag")
            val next = AgentLibraryEditor.assignTag(
                snapshot = context.snapshot,
                tagRef = tagRef,
                bookIds = arguments.stringList("bookIds"),
            )
            val tag = AgentLibraryEditor.tagByRef(next, tagRef)
            AgentOutcome(
                result = buildJsonObject {
                    put("tag", tag?.toAgentJson() ?: buildJsonObject { })
                    put(
                        "bookCount",
                        tag?.let { current -> next.books.count { it.tags.any { it.id == current.id } } } ?: 0,
                    )
                },
                snapshot = next,
            )
        },
        AgentCommandSpec(
            id = "tags.unassign",
            summary = "Remove a tag from books.",
            domain = "tags",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "tag",
                    kind = AgentValueKind.STRING,
                    summary = "Tag id or name.",
                    required = true,
                ),
                AgentArg(
                    name = "bookIds",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Book ids to untag.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val tagRef = arguments.requireString("tag")
            val next = AgentLibraryEditor.unassignTag(
                snapshot = context.snapshot,
                tagRef = tagRef,
                bookIds = arguments.stringList("bookIds"),
            )
            val tag = AgentLibraryEditor.tagByRef(next, tagRef)
            AgentOutcome(
                result = buildJsonObject {
                    put("tag", tag?.toAgentJson() ?: buildJsonObject { })
                    put(
                        "bookCount",
                        tag?.let { current -> next.books.count { it.tags.any { it.id == current.id } } } ?: 0,
                    )
                },
                snapshot = next,
            )
        },
        AgentCommandSpec(
            id = "tags.delete",
            summary = "Delete a tag and remove it from every book.",
            domain = "tags",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "tag",
                    kind = AgentValueKind.STRING,
                    summary = "Tag id or name.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val tagRef = arguments.requireString("tag")
            val tag = AgentLibraryEditor.tagByRef(context.snapshot, tagRef)
                ?: throw AgentFailure.notFound("tag", tagRef)
            val next = AgentLibraryEditor.deleteTag(context.snapshot, tagRef)
            AgentOutcome(
                result = buildJsonObject {
                    put("deleted", tag.toAgentJson())
                },
                snapshot = next,
            )
        },
    )
}
