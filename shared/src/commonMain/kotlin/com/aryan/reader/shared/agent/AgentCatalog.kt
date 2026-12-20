package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.currentTimestamp
import com.aryan.reader.shared.SharedLibrarySnapshot
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * What an op may read: the snapshot it started from, the platform it runs on, and the
 * clock. Everything an op changes to the stored state is returned in [AgentOutcome];
 * nothing is written here, which is what makes dry runs and atomic batches possible.
 *
 * [reader] and [jobs] are the host's surfaces beyond the stored state: a headless host
 * supplies the defaults, and the ops that need a reading surface refuse to run there.
 */
class AgentContext(
    val snapshot: SharedLibrarySnapshot,
    val platform: ReaderPlatform,
    val store: AgentSnapshotStore,
    val nowMillis: () -> Long = { currentTimestamp() },
    val appVersion: String? = null,
    val reader: AgentReaderHost = HeadlessAgentReaderHost,
    val books: AgentBookResolver = AgentBookResolver.Unavailable,
    val jobs: AgentJobExecutor? = null,
    /** The screen the app is showing, for the ops that look at and press things. */
    val ui: AgentUiSurface? = null,
    /** The OPDS catalogue, for the ops that browse it. */
    val opds: AgentOpdsHost? = null,
)

/**
 * What an op produced. [snapshot] carries every state change (null means "unchanged"), so
 * the session decides whether anything is saved at all. [extra] adds fields to the
 * response next to `result`, for outcomes that outlive the request (a job, a context).
 */
class AgentOutcome(
    val result: JsonElement,
    val snapshot: SharedLibrarySnapshot? = null,
    val extra: JsonObject = JsonObject(emptyMap()),
)

/**
 * What an op controls, so discovery says which ops are plain reads and writes, which drive
 * the reading surface, which start long-running work, and which only listen.
 */
enum class AgentOpAspect(val wireName: String) {
    STATE("state"),
    SURFACE("surface"),
    WORK("work"),
    EVENTS("events"),
}

/** One agent op: its contract and its implementation, declared together. */
class AgentCommandSpec(
    val id: String,
    val summary: String,
    val domain: String,
    val mutating: Boolean,
    /** What verbs the op controls, for discovery: "state", "surface", "work", "events". */
    val aspect: AgentOpAspect = AgentOpAspect.STATE,
    val platforms: Set<ReaderPlatform> = ReaderPlatform.entries.toSet(),
    val args: List<AgentArg> = emptyList(),
    /**
     * Checks this host can actually perform the op before it runs, for ops whose answer is
     * "this host cannot" rather than "this platform cannot": a reader effect with no surface,
     * a job with no app running. Runs before argument validation, so the message is about the
     * host, not the arguments.
     */
    val available: (suspend (AgentContext) -> Unit)? = null,
    private val run: suspend (AgentContext, AgentArguments) -> AgentOutcome,
) {

    /** Fails with the host's own reason when the op cannot run here. */
    suspend fun requireAvailable(context: AgentContext) {
        available?.invoke(context)
    }

    suspend fun execute(context: AgentContext, arguments: AgentArguments): AgentOutcome =
        run(context, arguments)

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("domain", domain)
        put("summary", summary)
        put("mutating", mutating)
        put("aspect", aspect.wireName)
        put(
            "platforms",
            JsonArray(platforms.sortedBy { it.name }.map { JsonPrimitive(it.name) }),
        )
        if (args.isNotEmpty()) {
            put(
                "args",
                JsonArray(args.map { arg -> arg.toJson() }),
            )
        }
    }
}

/**
 * The single source of truth for what an agent can do. The CLI, the loopback HTTP
 * endpoint, the MCP bridge, and (later) the in-app AI tool layer all read this list, so
 * discovery can never describe a capability the executor does not have.
 */
object AgentCatalog {

    val specs: List<AgentCommandSpec> = buildList {
        addAll(AgentAppCommands.specs)
        addAll(AgentStateCommands.specs)
        addAll(AgentSettingsCommands.specs)
        addAll(AgentLibraryCommands.specs)
        addAll(AgentShelfCommands.specs)
        addAll(AgentTagCommands.specs)
        addAll(AgentReaderCommands.specs)
        addAll(AgentReaderReadCommands.specs)
        addAll(AgentReaderNavigationCommands.specs)
        addAll(AgentAnnotationCommands.specs)
        addAll(AgentJobCommands.specs)
        addAll(AgentUiCommands.specs)
        addAll(AgentLogCommands.specs)
        addAll(AgentOpdsCommands.specs)
        AgentJobKinds.register(AgentJobCatalog.specs)
    }

    private val specsById: Map<String, AgentCommandSpec> = specs.associateBy { it.id }

    fun find(op: String): AgentCommandSpec? = specsById[op.trim()]

    fun require(op: String): AgentCommandSpec = find(op) ?: throw AgentFailure(
        code = AgentErrorCode.UnknownOp,
        message = "Unknown op \"$op\".",
    )

    fun domains(): List<String> = specs.map { it.domain }.distinct().sorted()

    fun capabilitiesJson(platform: ReaderPlatform): JsonObject = buildJsonObject {
        put("v", AgentProtocolVersion)
        put("platform", platform.name)
        put(
            "ops",
            JsonArray(
                specs.map { spec ->
                    spec.toJson().let { json ->
                        val supported = platform in spec.platforms
                        JsonObject(json + ("supported" to JsonPrimitive(supported)))
                    }
                },
            ),
        )
        put("settings", AgentSettingsRegistry.capabilitiesJson())
        put("jobs", AgentJobKinds.capabilitiesJson())
        put(
            "events",
            JsonArray(
                listOf(
                    AgentEventType.ReaderOpened,
                    AgentEventType.ReaderClosed,
                    AgentEventType.ReaderPageChanged,
                    AgentEventType.ReaderPositionChanged,
                    AgentEventType.BookmarkChanged,
                    AgentEventType.HighlightChanged,
                    AgentEventType.CatalogChanged,
                    AgentEventType.JobFinished,
                ).map { JsonPrimitive(it.wireName) },
            ),
        )
        put("patchableStateKeys", JsonArray(AgentStatePatch.patchableKeys.sorted().map { JsonPrimitive(it) }))
    }
}
