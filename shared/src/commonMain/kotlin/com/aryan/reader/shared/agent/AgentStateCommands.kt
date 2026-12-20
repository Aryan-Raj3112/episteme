package com.aryan.reader.shared.agent

import com.aryan.reader.shared.SharedLibrarySnapshotJson
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

/**
 * Whole-state access: read everything, patch any patchable value, and undo. These are the
 * escape hatch for the long tail, so an agent never has to wait for a bespoke op.
 */
object AgentStateCommands {

    private val json = Json { ignoreUnknownKeys = true }

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "state.get",
            summary = "The whole persisted state as JSON, in the same shape the app stores.",
            domain = "state",
            mutating = false,
        ) { context, arguments ->
            val encoded = SharedLibrarySnapshotJson.encode(context.snapshot)
            val parsed = runCatching { json.parseToJsonElement(encoded).jsonObject }.getOrNull()
            val section = arguments.string("section")?.trim()
            if (section.isNullOrEmpty()) {
                AgentOutcome(result = parsed ?: buildJsonObject { })
            } else {
                val value = parsed?.get(section)
                    ?: throw AgentFailure.notFound("state section", section)
                AgentOutcome(
                    result = buildJsonObject {
                        put("section", section)
                        put("value", value)
                    },
                )
            }
        },
        AgentCommandSpec(
            id = "state.patch",
            summary = "Merge-patch any patchable top-level state value, e.g. {\"readerDefaultSettings\": {\"fontSize\": 22}}.",
            domain = "state",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "patch",
                    kind = AgentValueKind.JSON,
                    summary = "An RFC 7396 merge patch over patchable state keys.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val patch = arguments.objectOrNull("patch")
                ?: throw AgentFailure.invalidArgument("patch", "a JSON object")
            val applied = AgentStatePatch.apply(context.snapshot, patch)
            AgentOutcome(
                result = buildJsonObject {
                    put("changed", applied.changed)
                    put(
                        "changedPaths",
                        JsonArray(applied.changedPaths.map { JsonPrimitive(it) }),
                    )
                },
                snapshot = applied.snapshot,
            )
        },
        AgentCommandSpec(
            id = "state.backups",
            summary = "List the stored pre-change snapshots, newest first.",
            domain = "state",
            mutating = false,
            args = listOf(
                AgentArg(
                    name = "limit",
                    kind = AgentValueKind.INT,
                    summary = "How many backups to list.",
                    minimum = 1.0,
                    maximum = 50.0,
                ),
            ),
        ) { context, arguments ->
            val limit = arguments.int("limit", 10)
            val backups = context.store.backups(limit)
            AgentOutcome(
                result = buildJsonObject {
                    put(
                        "backups",
                        JsonArray(
                            backups.map { backup ->
                                buildJsonObject {
                                    put("id", backup.id)
                                    put("reason", backup.reason)
                                    put("savedAt", backup.savedAtMillis)
                                }
                            },
                        ),
                    )
                },
            )
        },
        AgentCommandSpec(
            id = "state.undo",
            summary = "Restore the state from a backup (the newest one when no id is given).",
            domain = "state",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "backupId",
                    kind = AgentValueKind.STRING,
                    summary = "Backup to restore; omit for the newest.",
                ),
            ),
        ) { context, arguments ->
            val backupId = arguments.string("backupId")?.trim()?.takeIf { it.isNotEmpty() }
            val restored: com.aryan.reader.shared.SharedLibrarySnapshot =
                context.store.restoreBackup(backupId)
            AgentOutcome(
                result = buildJsonObject {
                    put("restored", backupId ?: "newest")
                    put("books", restored.books.size)
                    put("shelves", restored.shelfRecords.count { !it.isDeleted })
                },
                snapshot = restored,
            )
        },
    )
}
