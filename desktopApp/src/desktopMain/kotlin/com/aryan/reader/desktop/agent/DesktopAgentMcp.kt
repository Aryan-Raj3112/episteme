package com.aryan.reader.desktop.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.agent.AgentCatalog
import com.aryan.reader.shared.agent.AgentCommandSpec
import com.aryan.reader.shared.agent.AgentRequest
import com.aryan.reader.shared.agent.AgentSettingsRegistry
import com.aryan.reader.shared.agent.AgentValueKind
import java.io.BufferedReader
import java.io.PrintWriter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

private const val McpProtocolVersion = "2024-11-05"

/**
 * MCP over stdio: every catalog op becomes a tool, so an MCP client sees the same
 * capabilities the CLI does, and a call runs through the same transport.
 */
internal object DesktopAgentMcp {

    private val json = Json { ignoreUnknownKeys = true }

    fun run(reader: BufferedReader, writer: PrintWriter): Int {
        while (true) {
            val line = reader.readLine() ?: return 0
            if (line.isBlank()) continue
            val message = runCatching { json.parseToJsonElement(line).jsonObject }.getOrNull()
                ?: continue
            val id = message["id"]
            val method = message["method"]?.jsonPrimitive?.contentOrNull ?: continue
            val params = message["params"] as? JsonObject
            val result = handle(method, params)
            if (id == null) continue
            val response = when (result) {
                is McpResult.Success -> buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("id", id)
                    put("result", result.body)
                }
                is McpResult.Failure -> buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("id", id)
                    put("error", buildJsonObject {
                        put("code", result.code)
                        put("message", result.message)
                    })
                }
            }
            writer.println(response.toString())
            writer.flush()
        }
    }

    private fun handle(method: String, params: JsonObject?): McpResult = when (method) {
        "initialize" -> McpResult.Success(
            buildJsonObject {
                put("protocolVersion", McpProtocolVersion)
                put("capabilities", buildJsonObject {
                    put("tools", buildJsonObject { put("listChanged", false) })
                })
                put("serverInfo", buildJsonObject {
                    put("name", "episteme")
                    put("version", "1")
                })
            },
        )
        "notifications/initialized" -> McpResult.Success(JsonObject(emptyMap()))
        "ping" -> McpResult.Success(JsonObject(emptyMap()))
        "tools/list" -> McpResult.Success(
            buildJsonObject {
                put(
                    "tools",
                    JsonArray(
                        AgentCatalog.specs.map { spec -> toolJson(spec) },
                    ),
                )
            },
        )
        "tools/call" -> callTool(params)
        else -> McpResult.Failure(code = -32601, message = "Unknown method \"$method\".")
    }

    private fun callTool(params: JsonObject?): McpResult {
        val name = params?.get("name")?.jsonPrimitive?.contentOrNull
            ?: return McpResult.Failure(-32602, "tools/call needs a tool name.")
        val spec = AgentCatalog.specs.firstOrNull { toolName(it.id) == name }
            ?: return McpResult.Failure(-32602, "Unknown tool \"$name\".")
        val arguments = params["arguments"] as? JsonObject ?: JsonObject(emptyMap())
        val request = AgentRequest(op = spec.id, args = arguments)
        return when (val result = DesktopAgentTransport.dispatch(request, offline = false)) {
            is AgentTransportResult.Unavailable -> McpResult.Failure(-32000, result.message)
            is AgentTransportResult.Response -> {
                val ok = result.body["ok"]?.jsonPrimitive?.contentOrNull == "true"
                val text = if (ok) {
                    result.body["result"]?.let { pretty(it) } ?: "{}"
                } else {
                    result.body["error"]?.let { pretty(it) } ?: "The op failed."
                }
                McpResult.Success(
                    buildJsonObject {
                        put(
                            "content",
                            JsonArray(
                                listOf(
                                    buildJsonObject {
                                        put("type", "text")
                                        put("text", text)
                                    },
                                ),
                            ),
                        )
                        if (!ok) put("isError", true)
                    },
                )
            }
        }
    }

    private fun toolJson(spec: AgentCommandSpec): JsonObject = buildJsonObject {
        put("name", toolName(spec.id))
        put("description", spec.summary)
        put(
            "inputSchema",
            buildJsonObject {
                put("type", "object")
                put(
                    "properties",
                    buildJsonObject {
                        spec.args.forEach { arg ->
                            put(arg.name, argSchema(arg))
                        }
                    },
                )
                val required = spec.args.filter { it.required }.map { it.name }
                if (required.isNotEmpty()) {
                    put("required", JsonArray(required.map { JsonPrimitive(it) }))
                }
                put("additionalProperties", false)
            },
        )
    }

    private fun argSchema(arg: com.aryan.reader.shared.agent.AgentArg): JsonObject = buildJsonObject {
        when (arg.kind) {
            AgentValueKind.STRING, AgentValueKind.ENUM -> {
                put("type", "string")
                if (arg.values.isNotEmpty()) {
                    put("enum", JsonArray(arg.values.map { JsonPrimitive(it) }))
                }
            }
            AgentValueKind.INT, AgentValueKind.LONG -> {
                put("type", "integer")
                arg.minimum?.let { put("minimum", it.toLong()) }
                arg.maximum?.let { put("maximum", it.toLong()) }
            }
            AgentValueKind.FLOAT -> {
                put("type", "number")
                arg.minimum?.let { put("minimum", it) }
                arg.maximum?.let { put("maximum", it) }
            }
            AgentValueKind.BOOLEAN -> put("type", "boolean")
            AgentValueKind.STRING_LIST -> put("type", "array").let {
                put(
                    "items",
                    buildJsonObject { put("type", "string") },
                )
            }
            AgentValueKind.INT_LIST -> {
                put("type", "array")
                put("items", buildJsonObject { put("type", "integer") })
            }
            AgentValueKind.JSON -> {
                // Any JSON value: the op validates it.
            }
        }
        put("description", arg.summary)
        if (arg.nullable) put("nullable", true)
    }

    private fun toolName(opId: String): String = opId.replace('.', '_')

    private fun pretty(element: JsonElement): String =
        Json { prettyPrint = true }.encodeToString(JsonElement.serializer(), element)

    private sealed interface McpResult {
        data class Success(val body: JsonObject) : McpResult
        data class Failure(val code: Int, val message: String) : McpResult
    }
}
