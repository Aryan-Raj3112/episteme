package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.currentTimestamp
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class AgentLogLevel(val wireName: String, val severity: Int) {
    VERBOSE("verbose", 0),
    DEBUG("debug", 1),
    INFO("info", 2),
    WARN("warn", 3),
    ERROR("error", 4);

    companion object {
        fun fromWire(name: String?): AgentLogLevel? =
            entries.firstOrNull { it.wireName.equals(name?.trim(), ignoreCase = true) }

        fun requireWire(name: String): AgentLogLevel = fromWire(name)
            ?: throw AgentFailure.invalidArgument(
                field = "level",
                expected = "one of ${entries.joinToString(", ") { it.wireName }}",
            )
    }
}

data class AgentLogEntry(
    val sequence: Long,
    val atMillis: Long,
    val level: AgentLogLevel,
    val tag: String,
    val message: String,
    /** The stack trace, when the line carried a throwable. */
    val error: String? = null,
) {

    fun toJson(): JsonObject = buildJsonObject {
        put("seq", sequence)
        put("at", atMillis)
        put("level", level.wireName)
        put("tag", tag)
        put("message", message)
        error?.let { put("error", it) }
    }
}

/**
 * The app's own log, in memory.
 *
 * Android will not let an ordinary app read logcat — `READ_LOGS` is a system permission — so
 * a host records what it chooses to instead. What is worth recording is what explains a
 * failure an agent can see but not diagnose: the crash that did not take the process down,
 * the warning the reader logged while opening a book.
 *
 * Bounded on purpose: a log that grows without limit is a leak, and the newest lines are the
 * ones that explain what just went wrong.
 */
class AgentLogBuffer(private val capacity: Int = 500) {

    private val entries = ArrayDeque<AgentLogEntry>(capacity)
    private var sequence = 0L

    val size: Int get() = synchronized(this) { entries.size }

    fun record(
        level: AgentLogLevel,
        tag: String,
        message: String,
        error: String? = null,
        atMillis: Long = currentTimestamp(),
    ) {
        synchronized(this) {
            sequence += 1
            entries.addLast(
                AgentLogEntry(
                    sequence = sequence,
                    atMillis = atMillis,
                    level = level,
                    tag = tag,
                    message = message,
                    error = error,
                ),
            )
            while (entries.size > capacity) entries.removeFirst()
        }
    }

    /** Oldest first. [sinceSequence] tails after a cursor; [minimum] drops quieter lines. */
    fun tail(
        sinceSequence: Long = 0,
        minimum: AgentLogLevel = AgentLogLevel.VERBOSE,
        tag: String? = null,
        limit: Int = 200,
    ): List<AgentLogEntry> = synchronized(this) {
        entries
            .filter { it.sequence > sinceSequence }
            .filter { it.level.severity >= minimum.severity }
            .filter { tag == null || it.tag.contains(tag, ignoreCase = true) }
            .takeLast(limit.coerceIn(1, 500))
    }

    fun latest(): Long = synchronized(this) { sequence }
}

/**
 * The one log an agent can read.
 *
 * A global keeps every caller from threading a buffer through the whole app: a host plants a
 * sink that writes here, and anything that already logs reaches it for free.
 */
object AgentLog {

    private val buffer = AgentLogBuffer()

    val entries: AgentLogBuffer get() = buffer

    fun record(level: AgentLogLevel, tag: String, message: String, error: String? = null) {
        buffer.record(level = level, tag = tag, message = message, error = error)
    }

    fun d(tag: String, message: String) = record(AgentLogLevel.DEBUG, tag, message)

    fun i(tag: String, message: String) = record(AgentLogLevel.INFO, tag, message)

    fun w(tag: String, message: String, error: String? = null) =
        record(AgentLogLevel.WARN, tag, message, error)

    fun e(tag: String, message: String, error: String? = null) =
        record(AgentLogLevel.ERROR, tag, message, error)
}

/**
 * `logs.tail` and `logs.wait`, shaped like `events.tail` and `events.wait` on purpose: an
 * agent that has learned one has learned both.
 */
object AgentLogCommands {

    /** The phone and iOS app run the code that logs; the desktop console is its own sink. */
    private val Platforms = setOf(ReaderPlatform.ANDROID, ReaderPlatform.IOS)

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "logs.tail",
            summary = "What the app logged, oldest first, from a cursor to keep it incremental.",
            domain = "logs",
            aspect = AgentOpAspect.EVENTS,
            mutating = false,
            platforms = Platforms,
            args = listOf(
                AgentArg(
                    name = "cursor",
                    kind = AgentValueKind.LONG,
                    summary = "Only lines after this seq; the response returns the next one.",
                ),
                AgentArg(
                    name = "level",
                    kind = AgentValueKind.ENUM,
                    summary = "Minimum severity to return.",
                    values = AgentLogLevel.entries.map { it.wireName },
                ),
                AgentArg(
                    name = "tag",
                    kind = AgentValueKind.STRING,
                    summary = "Only lines whose tag contains this.",
                ),
                AgentArg(
                    name = "limit",
                    kind = AgentValueKind.INT,
                    summary = "How many lines at most; the newest are kept.",
                    minimum = 1.0,
                    maximum = 500.0,
                ),
            ),
        ) { _, args ->
            val entries = AgentLog.entries.tail(
                sinceSequence = args.long("cursor", 0L).coerceAtLeast(0L),
                minimum = args.string("level")?.let(AgentLogLevel::requireWire) ?: AgentLogLevel.VERBOSE,
                tag = args.string("tag"),
                limit = args.int("limit", 200),
            )
            AgentOutcome(
                buildJsonObject {
                    put("cursor", entries.lastOrNull()?.sequence ?: AgentLog.entries.latest())
                    put("latest", AgentLog.entries.latest())
                    put("entries", JsonArray(entries.map { it.toJson() }))
                },
            )
        },

        AgentCommandSpec(
            id = "logs.wait",
            summary = "Block until the app logs something matching, instead of polling.",
            domain = "logs",
            aspect = AgentOpAspect.EVENTS,
            mutating = false,
            platforms = Platforms,
            args = listOf(
                AgentArg(
                    name = "cursor",
                    kind = AgentValueKind.LONG,
                    summary = "Where to start looking; 0 means the whole buffer.",
                ),
                AgentArg(
                    name = "level",
                    kind = AgentValueKind.ENUM,
                    summary = "Minimum severity to match.",
                    values = AgentLogLevel.entries.map { it.wireName },
                ),
                AgentArg(
                    name = "tag",
                    kind = AgentValueKind.STRING,
                    summary = "Only lines whose tag contains this.",
                ),
                AgentArg(
                    name = "contains",
                    kind = AgentValueKind.STRING,
                    summary = "Only lines whose message contains this.",
                ),
                AgentArg(
                    name = "timeoutMs",
                    kind = AgentValueKind.LONG,
                    summary = "How long to wait before giving up.",
                    minimum = 1.0,
                    maximum = 120_000.0,
                ),
            ),
        ) { _, args ->
            val match = awaitLog(
                cursor = args.long("cursor", 0L).coerceAtLeast(0L),
                minimum = args.string("level")?.let(AgentLogLevel::requireWire) ?: AgentLogLevel.VERBOSE,
                tag = args.string("tag"),
                contains = args.string("contains"),
                timeoutMillis = args.long("timeoutMs", 10_000L).coerceIn(1L, 120_000L),
            )
            AgentOutcome(
                buildJsonObject {
                    put("entry", match.toJson())
                    put("cursor", match.sequence)
                },
            )
        },
    )

    /** Looks until a line matches or the clock runs out; one loop, one failure, one wording. */
    private suspend fun awaitLog(
        cursor: Long,
        minimum: AgentLogLevel,
        tag: String?,
        contains: String?,
        timeoutMillis: Long,
    ): AgentLogEntry {
        val deadline = currentTimestamp() + timeoutMillis
        while (true) {
            val match = AgentLog.entries.tail(cursor, minimum, tag, limit = 500)
                .firstOrNull { contains == null || it.message.contains(contains, ignoreCase = true) }
            if (match != null) return match
            if (currentTimestamp() >= deadline) {
                throw AgentFailure(
                    code = AgentErrorCode.Internal,
                    message = "Nothing matching was logged within ${timeoutMillis}ms.",
                    field = "contains",
                )
            }
            delay(120)
        }
    }
}
