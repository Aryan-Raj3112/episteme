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
 * clock. Everything an op changes is returned in [AgentOutcome]; nothing is written here,
 * which is what makes dry runs and atomic batches possible.
 */
class AgentContext(
    val snapshot: SharedLibrarySnapshot,
    val platform: ReaderPlatform,
    val store: AgentSnapshotStore,
    val nowMillis: () -> Long = { currentTimestamp() },
    val appVersion: String? = null,
)

/**
 * What an op produced. [snapshot] carries every data change (null means "unchanged"), so
 * the session decides whether anything is saved at all.
 */
class AgentOutcome(
    val result: JsonElement,
    val snapshot: SharedLibrarySnapshot? = null,
)

/** One agent op: its contract and its implementation, declared together. */
class AgentCommandSpec(
    val id: String,
    val summary: String,
    val domain: String,
    val mutating: Boolean,
    val platforms: Set<ReaderPlatform> = ReaderPlatform.entries.toSet(),
    val args: List<AgentArg> = emptyList(),
    private val run: suspend (AgentContext, AgentArguments) -> AgentOutcome,
) {

    suspend fun execute(context: AgentContext, arguments: AgentArguments): AgentOutcome =
        run(context, arguments)

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("domain", domain)
        put("summary", summary)
        put("mutating", mutating)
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
        put("patchableStateKeys", JsonArray(AgentStatePatch.patchableKeys.sorted().map { JsonPrimitive(it) }))
    }
}
