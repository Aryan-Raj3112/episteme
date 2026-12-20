package com.aryan.reader.shared.agent

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** App-level reads: the first thing an agent calls to learn where it is. */
object AgentAppCommands {

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "app.ping",
            summary = "Check that the app answers, and which protocol it speaks.",
            domain = "app",
            mutating = false,
        ) { context, _ ->
            AgentOutcome(
                result = buildJsonObject {
                    put("pong", true)
                    put("v", AgentProtocolVersion)
                    put("platform", context.platform.name)
                    put("at", context.nowMillis())
                },
            )
        },
        AgentCommandSpec(
            id = "app.info",
            summary = "App version, platform, and what the loaded library currently holds.",
            domain = "app",
            mutating = false,
        ) { context, _ ->
            val snapshot = context.snapshot
            AgentOutcome(
                result = buildJsonObject {
                    put("v", AgentProtocolVersion)
                    put("platform", context.platform.name)
                    context.appVersion?.let { put("appVersion", JsonPrimitive(it)) }
                    put("books", snapshot.books.size)
                    put("shelves", snapshot.shelfRecords.count { !it.isDeleted })
                    put("tags", snapshot.tags.size)
                    put("openTabs", snapshot.openTabIds.size + snapshot.textOpenTabIds.size)
                    put("ops", AgentCatalog.specs.size)
                    put("settings", AgentSettingsRegistry.fields.size)
                },
            )
        },
    )
}
