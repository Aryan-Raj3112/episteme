package com.aryan.reader.shared.agent

import com.aryan.reader.shared.currentTimestamp
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What happened in the app while an agent was busy: a page turned, a book opened, a job
 * finished. Hosts publish; agents tail with a cursor (`events.tail`) or block for the next
 * one (`events.wait`). Publishing is cheap and never throws — a lost event must not fail a
 * UI action.
 */
object AgentEventBus {

    private const val MaxBufferedEvents = 500

    private val buffered = ArrayDeque<AgentEvent>()
    private var sequence = 0L

    fun publish(type: AgentEventType, data: JsonObject = JsonObject(emptyMap()), atMillis: Long = currentTimestamp()) {
        val event = synchronized(this) {
            sequence += 1
            AgentEvent(type = type.wireName, atMillis = atMillis, sequence = sequence, data = data)
        }
        synchronized(this) {
            buffered.addLast(event)
            while (buffered.size > MaxBufferedEvents) buffered.removeFirst()
        }
    }

    /** Events after [cursor], oldest first, with the cursor to use next. */
    fun tail(cursor: Long, limit: Int, types: Set<String>?): JsonObject = synchronized(this) {
        val matching = buffered.filter { it.sequence > cursor && (types == null || it.type in types) }
        val window = matching.take(limit.coerceIn(1, 200))
        buildJsonObject {
            put("cursor", window.lastOrNull()?.sequence ?: latestSequenceAfter(cursor, types))
            put("latest", sequence)
            put("events", JsonArray(window.map { it.toJson() }))
            val dropped = matching.size - window.size
            if (dropped > 0) put("more", dropped)
            put("subscribed", JsonArray(AgentEventType.wireNames().sorted().map { JsonPrimitive(it) }))
        }
    }

    /**
     * Blocks until an event after [cursor] arrives, or [timeoutMillis] passes. Returns
     * `timedOut` with the cursor unchanged when nothing happened, so a caller can poll again.
     */
    suspend fun wait(cursor: Long, timeoutMillis: Long, types: Set<String>?): JsonObject {
        val deadline = currentTimestamp() + timeoutMillis.coerceIn(0L, MaxWaitMillis)
        while (true) {
            val page = synchronized(this) {
                buffered.firstOrNull { it.sequence > cursor && (types == null || it.type in types) }
            }
            if (page != null) {
                val tail = tail(cursor = cursor, limit = 1, types = types)
                return buildJsonObject {
                    put("timedOut", false)
                    put("cursor", page.sequence)
                    put("latest", tail["latest"]!!)
                    put("events", JsonArray(listOf(page.toJson())))
                }
            }
            if (currentTimestamp() >= deadline) {
                return buildJsonObject {
                    put("timedOut", true)
                    put("cursor", cursor)
                    put("latest", synchronized(this) { sequence })
                    put("events", JsonArray(emptyList()))
                }
            }
            delay(PollIntervalMillis)
        }
    }

    /** Test seam: forgets everything buffered. */
    fun reset() = synchronized(this) { buffered.clear() }

    private fun latestSequenceAfter(cursor: Long, types: Set<String>?): Long = synchronized(this) {
        buffered.lastOrNull { it.sequence > cursor && (types == null || it.type in types) }?.sequence ?: cursor
    }

    private const val PollIntervalMillis = 120L
    private const val MaxWaitMillis = 30_000L
}

/** One thing that happened. [sequence] is the cursor: it only grows within a session. */
data class AgentEvent(
    val type: String,
    val atMillis: Long,
    val sequence: Long,
    val data: JsonObject = JsonObject(emptyMap()),
) {

    fun toJson(): JsonObject = buildJsonObject {
        put("seq", sequence)
        put("type", type)
        put("at", atMillis)
        if (data.isNotEmpty()) put("data", data)
    }
}

/** The event types hosts publish; agents can filter on these names. */
enum class AgentEventType(val wireName: String) {
    ReaderOpened("reader.opened"),
    ReaderClosed("reader.closed"),
    ReaderPageChanged("reader.page"),
    ReaderPositionChanged("reader.position"),
    ReaderSearchFinished("reader.search"),
    BookmarkChanged("bookmark.changed"),
    HighlightChanged("highlight.changed"),
    AnnotationChanged("annotation.changed"),
    CatalogChanged("catalog.changed"),
    JobFinished("job.finished");

    companion object {

        fun wireNames(): Set<String> = entries.map { it.wireName }.toSet()

        /** Throws `invalid_argument` for an unknown type, so a typo does not silently wait forever. */
        fun requireWireNames(types: List<String>): Set<String> {
            val unknown = types.filter { it !in wireNames() }
            if (unknown.isNotEmpty()) {
                throw AgentFailure.invalidArgument(
                    "types",
                    unknown.joinToString(", ") { "\"$it\"" } + "; known: " + wireNames().sorted().joinToString(", "),
                )
            }
            return types.toSet()
        }
    }
}

/** Small helper so a host does not repeat `buildJsonObject` at every call site. */
fun agentEventData(vararg pairs: Pair<String, JsonElement>): JsonObject =
    buildJsonObject { pairs.forEach { (key, value) -> put(key, value) } }
