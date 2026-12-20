package com.aryan.reader.shared.agent

import com.aryan.reader.shared.AnnotationExportFormat
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.HighlightColor
import com.aryan.reader.shared.HighlightStyle
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Bookmarks, highlights, and notes. They are stored in the book's library entry, which every
 * platform already syncs and backs up, so a note written here is the same note the person
 * sees when they open the book.
 *
 * Reading a quote back needs the book's text; writing a highlight therefore wants the app
 * (or a library file with the book present). A bookmark needs only the stored position.
 */
object AgentAnnotationCommands {

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "bookmarks.list",
            summary = "Every bookmark in a book, in reading order.",
            domain = "annotations",
            mutating = false,
            args = listOf(agentBookRefArg()),
        ) { context, arguments ->
            val (_, book) = context.resolveAgentBook(arguments)
            AgentOutcome(
                result = buildJsonObject {
                    put("bookId", book.id)
                    put("title", book.readerTitle())
                    put("bookmarks", AgentAnnotations.bookmarksJson(book))
                },
            )
        },
        AgentCommandSpec(
            id = "bookmarks.add",
            summary = "Bookmark the reader's page, or the page a target names.",
            domain = "annotations",
            mutating = true,
            args = listOf(
                agentBookRefArg(),
                AgentArg(
                    name = "label",
                    kind = AgentValueKind.STRING,
                    summary = "A short name for the bookmark.",
                ),
            ) + readTargetArgs(),
        ) { context, arguments ->
            val (bookId, book) = context.resolveAgentBook(arguments)
            val epub = context.requireTextBook(bookId, book)
            val (updated, result) = AgentAnnotations.addBookmark(
                book = epub,
                bookItem = book,
                target = readNavigationTarget(arguments).takeIf { !it.isEmpty },
                label = arguments.string("label"),
            )
            AgentOutcome(result = result, snapshot = context.snapshot.withBook(bookId, updated))
        },
        AgentCommandSpec(
            id = "bookmarks.remove",
            summary = "Remove a bookmark by its id.",
            domain = "annotations",
            mutating = true,
            args = listOf(
                agentBookRefArg(),
                AgentArg("bookmarkId", AgentValueKind.STRING, "Bookmark id from bookmarks.list.", required = true),
            ),
        ) { context, arguments ->
            val (bookId, book) = context.resolveAgentBook(arguments)
            val (updated, result) = AgentAnnotations.removeBookmark(book, arguments.requireString("bookmarkId"))
            AgentOutcome(result = result, snapshot = context.snapshot.withBook(bookId, updated))
        },
        AgentCommandSpec(
            id = "highlights.list",
            summary = "Every highlight in a book, or only the ones with notes.",
            domain = "annotations",
            mutating = false,
            args = listOf(
                agentBookRefArg(),
                AgentArg("notesOnly", AgentValueKind.BOOLEAN, "Return only highlights that carry a note."),
            ),
        ) { context, arguments ->
            val (_, book) = context.resolveAgentBook(arguments)
            AgentOutcome(
                result = buildJsonObject {
                    put("bookId", book.id)
                    put("title", book.readerTitle())
                    put("highlights", AgentAnnotations.highlightsJson(book, arguments.boolean("notesOnly", false)))
                },
            )
        },
        AgentCommandSpec(
            id = "highlights.add",
            summary = "Highlight a passage, optionally with a note; the passage must be in the book.",
            domain = "annotations",
            mutating = true,
            args = listOf(
                agentBookRefArg(),
                AgentArg("text", AgentValueKind.STRING, "The exact passage to highlight.", required = true),
                AgentArg("note", AgentValueKind.STRING, "A note to keep with the highlight."),
                AgentArg(
                    name = "color",
                    kind = AgentValueKind.ENUM,
                    summary = "Highlight colour.",
                    values = HighlightColor.entries.map { it.id },
                ),
                AgentArg(
                    name = "style",
                    kind = AgentValueKind.ENUM,
                    summary = "How the passage is marked.",
                    values = HighlightStyle.entries.map { it.name.lowercase() },
                ),
            ) + readTargetArgs(),
        ) { context, arguments ->
            val (bookId, book) = context.resolveAgentBook(arguments)
            val epub = context.requireTextBook(bookId, book)
            val color = arguments.string("color")?.let { raw ->
                HighlightColor.entries.firstOrNull { it.id == raw.trim().lowercase() }
                    ?: throw AgentFailure.invalidArgument("color", HighlightColor.entries.joinToString(", ") { it.id })
            } ?: HighlightColor.YELLOW
            val style = arguments.string("style")?.let { raw ->
                HighlightStyle.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
                    ?: throw AgentFailure.invalidArgument("style", HighlightStyle.entries.joinToString(", ") { it.name.lowercase() })
            } ?: HighlightStyle.BACKGROUND
            val (updated, result) = AgentAnnotations.addHighlight(
                book = epub,
                bookItem = book,
                target = readNavigationTarget(arguments).takeIf { !it.isEmpty },
                quote = arguments.requireString("text"),
                note = arguments.string("note"),
                color = color,
                style = style,
            )
            AgentOutcome(result = result, snapshot = context.snapshot.withBook(bookId, updated))
        },
        AgentCommandSpec(
            id = "highlights.update",
            summary = "Change a highlight's note, colour, or style.",
            domain = "annotations",
            mutating = true,
            args = listOf(
                agentBookRefArg(),
                AgentArg("highlightId", AgentValueKind.STRING, "Highlight id from highlights.list.", required = true),
                AgentArg("note", AgentValueKind.STRING, "New note; an empty string removes the note.", nullable = true),
                AgentArg(
                    name = "color",
                    kind = AgentValueKind.ENUM,
                    summary = "New colour.",
                    values = HighlightColor.entries.map { it.id },
                ),
            ),
        ) { context, arguments ->
            val (bookId, book) = context.resolveAgentBook(arguments)
            val color = arguments.string("color")?.let { raw ->
                HighlightColor.entries.firstOrNull { it.id == raw.trim().lowercase() }
                    ?: throw AgentFailure.invalidArgument("color", HighlightColor.entries.joinToString(", ") { it.id })
            }
            val (updated, result) = AgentAnnotations.updateHighlight(
                book = book,
                highlightId = arguments.requireString("highlightId"),
                note = arguments.string("note"),
                color = color,
                colorArgb = null,
                style = null,
            )
            AgentOutcome(result = result, snapshot = context.snapshot.withBook(bookId, updated))
        },
        AgentCommandSpec(
            id = "highlights.remove",
            summary = "Remove a highlight (and its note).",
            domain = "annotations",
            mutating = true,
            args = listOf(
                agentBookRefArg(),
                AgentArg("highlightId", AgentValueKind.STRING, "Highlight id from highlights.list.", required = true),
            ),
        ) { context, arguments ->
            val (bookId, book) = context.resolveAgentBook(arguments)
            val (updated, result) = AgentAnnotations.removeHighlight(book, arguments.requireString("highlightId"))
            AgentOutcome(result = result, snapshot = context.snapshot.withBook(bookId, updated))
        },
        AgentCommandSpec(
            id = "notes.list",
            summary = "What the reader wrote down: every note with the passage it is on.",
            domain = "annotations",
            mutating = false,
            args = listOf(agentBookRefArg()),
        ) { context, arguments ->
            val (_, book) = context.resolveAgentBook(arguments)
            AgentOutcome(
                result = buildJsonObject {
                    put("bookId", book.id)
                    put("title", book.readerTitle())
                    put("notes", AgentAnnotations.notesJson(book))
                },
            )
        },
        AgentCommandSpec(
            id = "annotations.export",
            summary = "Export a book's highlights and notes in markdown, text, JSON, or CSV.",
            domain = "annotations",
            mutating = false,
            args = listOf(
                agentBookRefArg(),
                AgentArg(
                    name = "format",
                    kind = AgentValueKind.ENUM,
                    summary = "File format (default markdown).",
                    values = AnnotationExportFormat.entries.map { it.name.lowercase() },
                ),
            ),
        ) { context, arguments ->
            val (_, book) = context.resolveAgentBook(arguments)
            if (book.type == FileType.PDF) {
                throw AgentFailure.unsupported(
                    "PDF annotations live in ${book.path?.substringAfterLast('/') ?: "the document"} and are " +
                        "exported by the PDF viewer.",
                    field = "book",
                )
            }
            val format = AnnotationExportFormat.entries.firstOrNull {
                it.name.equals(arguments.string("format")?.trim(), ignoreCase = true)
            } ?: AnnotationExportFormat.MARKDOWN
            val exported = AgentAnnotations.export(book, format)
                ?: throw AgentFailure.conflict(
                    "${book.readerTitle()} has no highlights to export yet.",
                    field = "book",
                )
            val (fileName, content) = exported
            AgentOutcome(
                result = buildJsonObject {
                    put("fileName", fileName)
                    put("mimeType", format.mimeType)
                    put("format", format.name.lowercase())
                    put("chars", content.length)
                    put("content", content)
                },
            )
        },
    )
}
