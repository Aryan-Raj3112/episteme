package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderPlatform
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Turning pages as the reader does: the surface decides what a page is (a spread of two
 * counts as one turn), so these name a count of turns, not a target page.
 */
object AgentReaderNavigationCommands {

    val specs: List<AgentCommandSpec> = listOf(
        step(id = "reader.next", summary = "Turn to the next page.", forwards = true),
        step(id = "reader.previous", summary = "Turn back to the previous page.", forwards = false),
        AgentCommandSpec(
            id = "reader.dismiss",
            summary = "Close the reader's own chrome: its search bar and results.",
            domain = "reader",
            aspect = AgentOpAspect.SURFACE,
            mutating = false,
            platforms = setOf(ReaderPlatform.DESKTOP, ReaderPlatform.IOS),
            available = surfaceGate("reader.dismiss"),
            args = listOf(
                AgentArg("readerId", AgentValueKind.STRING, "Reader id from reader.state."),
                agentBookRefArg().copy(required = false),
            ),
        ) { context, arguments ->
            val known = context.openRecord(arguments, "reader.dismiss")
            val record = context.reader.navigate(
                AgentReaderNavigateRequest(
                    readerId = known.id,
                    bookId = known.bookId,
                    dismissSearch = true,
                ),
            )
            AgentOutcome(result = buildJsonObject { put("reader", record.toAgentJson()) })
        },
    )

    private fun step(id: String, summary: String, forwards: Boolean): AgentCommandSpec = AgentCommandSpec(
        id = id,
        summary = summary,
        domain = "reader",
        aspect = AgentOpAspect.SURFACE,
        mutating = false,
        platforms = setOf(ReaderPlatform.DESKTOP, ReaderPlatform.IOS),
        available = surfaceGate(id),
        args = listOf(
            AgentArg("readerId", AgentValueKind.STRING, "Reader id from reader.state."),
            agentBookRefArg().copy(required = false),
            AgentArg(
                name = "pages",
                kind = AgentValueKind.INT,
                summary = "How many pages to turn (a spread counts as one).",
                minimum = 1.0,
                maximum = 200.0,
            ),
        ),
    ) { context, arguments ->
        val known = context.openRecord(arguments, id)
        val pages = arguments.int("pages", 1).coerceIn(1, 200) * if (forwards) 1 else -1
        val record = context.reader.navigate(
            AgentReaderNavigateRequest(readerId = known.id, bookId = known.bookId, pages = pages),
        )
        AgentOutcome(
            result = buildJsonObject {
                put("reader", record.toAgentJson())
                put("turned", if (forwards) pages else -pages)
            },
        )
    }
}

/** The open record a reader op acts on: by reader id, by book, or the one in front. */
internal suspend fun AgentContext.openRecord(arguments: AgentArguments, op: String): AgentReaderRecord {
    val readerId = arguments.string("readerId")?.trim()?.takeIf { it.isNotEmpty() }
    val bookRef = arguments.string("book")?.trim()?.takeIf { it.isNotEmpty() }
    val records = reader.context().records
    if (readerId == null && bookRef == null) {
        return records.firstOrNull { it.focused } ?: records.firstOrNull()
            ?: throw AgentFailure.conflict(
                "No reader is open, so there is nothing to turn. Use reader.open first.",
                field = "readerId",
            )
    }
    val bookId = bookRef?.let { AgentLibraryEditor.bookByRef(snapshot, it)?.id ?: it }
    return records.firstOrNull { record ->
        (readerId != null && record.id == readerId) || (bookId != null && record.bookId == bookId)
    } ?: throw AgentFailure.notFound(
        if (readerId != null) "reader" else "open reader for \"$bookRef\"",
        readerId ?: bookRef ?: op,
    )
}
