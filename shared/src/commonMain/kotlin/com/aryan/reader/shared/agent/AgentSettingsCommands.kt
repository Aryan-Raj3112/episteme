package com.aryan.reader.shared.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Every setting value an agent can change without the UI, plus the reading of it. The
 * listing is generated from the same registry the setters come from, so an agent can
 * discover a value and set it in one place.
 */
object AgentSettingsCommands {

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "settings.list",
            summary = "Every setting id with its current, default, and declared values.",
            domain = "settings",
            mutating = false,
            args = listOf(
                AgentArg(
                    name = "prefix",
                    kind = AgentValueKind.STRING,
                    summary = "Only ids starting with this prefix, e.g. reader.epub.",
                ),
            ),
        ) { context, arguments ->
            val prefix = arguments.string("prefix")?.trim()?.takeIf { it.isNotEmpty() }
            val fields = AgentSettingsRegistry.fields.filter { field ->
                prefix == null || field.id.startsWith(prefix)
            }
            AgentOutcome(
                result = buildJsonObject {
                    put("count", fields.size)
                    put(
                        "settings",
                        JsonArray(
                            fields.map { field ->
                                buildJsonObject {
                                    put("id", field.id)
                                    put("scope", field.scope.name.lowercase())
                                    put("kind", field.kind.name.lowercase())
                                    put("summary", field.summary)
                                    put("value", field.readValue(context.snapshot))
                                    put("default", field.defaultValue)
                                    if (field.values.isNotEmpty()) {
                                        put(
                                            "values",
                                            JsonArray(field.values.map { JsonPrimitive(it) }),
                                        )
                                    }
                                }
                            },
                        ),
                    )
                },
            )
        },
        AgentCommandSpec(
            id = "settings.get",
            summary = "One setting's current value.",
            domain = "settings",
            mutating = false,
            args = listOf(
                AgentArg(
                    name = "id",
                    kind = AgentValueKind.STRING,
                    summary = "Setting id, e.g. reader.epub.fontSize.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val id = arguments.requireString("id")
            val field = AgentSettingsRegistry.require(id)
            AgentOutcome(
                result = buildJsonObject {
                    put("id", field.id)
                    put("value", field.readValue(context.snapshot))
                    put("default", field.defaultValue)
                },
            )
        },
        AgentCommandSpec(
            id = "settings.set",
            summary = "Set one setting value; the same ranges and values the settings UI enforces apply.",
            domain = "settings",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "id",
                    kind = AgentValueKind.STRING,
                    summary = "Setting id, e.g. reader.epub.fontSize.",
                    required = true,
                ),
                AgentArg(
                    name = "value",
                    kind = AgentValueKind.JSON,
                    summary = "The new value; its kind must match the setting's declared kind.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val id = arguments.requireString("id")
            val field = AgentSettingsRegistry.require(id)
            val value = arguments.element("value") ?: JsonNull
            val next = field.writeValue(context.snapshot, value)
            AgentOutcome(
                result = buildJsonObject {
                    put("id", field.id)
                    put("value", field.readValue(next))
                },
                snapshot = next,
            )
        },
        AgentCommandSpec(
            id = "settings.reset",
            summary = "Restore one setting to its default.",
            domain = "settings",
            mutating = true,
            args = listOf(
                AgentArg(
                    name = "id",
                    kind = AgentValueKind.STRING,
                    summary = "Setting id, e.g. reader.epub.fontSize.",
                    required = true,
                ),
            ),
        ) { context, arguments ->
            val id = arguments.requireString("id")
            val field = AgentSettingsRegistry.require(id)
            val next = field.writeValue(context.snapshot, field.defaultValue)
            AgentOutcome(
                result = buildJsonObject {
                    put("id", field.id)
                    put("value", field.readValue(next))
                },
                snapshot = next,
            )
        },
    )
}
