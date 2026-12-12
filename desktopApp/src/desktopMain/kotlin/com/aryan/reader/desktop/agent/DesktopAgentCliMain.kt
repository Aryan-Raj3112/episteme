package com.aryan.reader.desktop.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.agent.AgentCatalog
import com.aryan.reader.shared.agent.AgentEndpoint
import com.aryan.reader.shared.agent.AgentSettingsRegistry
import com.aryan.reader.shared.agent.AgentRequest
import com.aryan.reader.shared.agent.SharedJvmAgentDiscovery
import com.aryan.reader.shared.agent.SharedJvmAgentLock
import java.io.File
import kotlin.system.exitProcess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put

private const val CliFailureExit = 1
private const val CliUsageExit = 2
private const val CliTransportExit = 3

fun main(args: Array<String>) {
    exitProcess(DesktopAgentCli.run(args))
}

/**
 * `readerctl`: the agent-facing command line.
 *
 * It talks to the running app's loopback endpoint when agent access is on, and edits the
 * library file itself when the app is closed — under the same lock the app holds while it
 * runs, so the two writers can never race.
 */
internal object DesktopAgentCli {

    private val pretty = Json { prettyPrint = true }

    fun run(args: Array<String>): Int {
        val parsed = ParsedArgs.parse(args)
        val command = parsed.words.firstOrNull()
        return when {
            command == null || command == "help" || command == "--help" -> {
                printHelp()
                if (command == null) CliUsageExit else 0
            }
            command == "capabilities" -> {
                printJson(AgentCatalog.capabilitiesJson(ReaderPlatform.DESKTOP))
                0
            }
            command == "mcp" -> DesktopAgentMcp.run(
                System.`in`.bufferedReader(),
                java.io.PrintWriter(System.out, true),
            )
            command == "doctor" -> doctor(parsed)
            command == "batch" -> batch(parsed)
            else -> invoke(parsed)
        }
    }

    private fun invoke(parsed: ParsedArgs): Int {
        val request = parsed.toRequest() ?: run {
            System.err.println("readerctl: unknown or incomplete command. Run `readerctl help`.")
            return CliUsageExit
        }
        return when (val result = DesktopAgentTransport.dispatch(request, offline = parsed.offline)) {
            is AgentTransportResult.Unavailable -> {
                System.err.println("readerctl: ${result.message}")
                CliTransportExit
            }
            is AgentTransportResult.Response -> printResponse(result.body)
        }
    }

    private fun batch(parsed: ParsedArgs): Int {
        val raw = parsed.flag("json") ?: parsed.words.getOrNull(1) ?: run {
            System.err.println("readerctl: batch needs --json '<ops array>'.")
            return CliUsageExit
        }
        val ops = runCatching { Json.parseToJsonElement(raw) as JsonArray }.getOrNull() ?: run {
            System.err.println("readerctl: --json must be a JSON array of {op, args} objects.")
            return CliUsageExit
        }
        val requests = ops.mapNotNull { AgentRequest.fromJson(it) }
        if (requests.isEmpty()) {
            System.err.println("readerctl: the batch has no parsable ops.")
            return CliUsageExit
        }
        val atomic = !parsed.switch("non-atomic")
        return when (val result = DesktopAgentTransport.dispatchBatch(requests, atomic, parsed.offline)) {
            is AgentTransportResult.Unavailable -> {
                System.err.println("readerctl: ${result.message}")
                CliTransportExit
            }
            is AgentTransportResult.Response -> printResponse(result.body)
        }
    }

    private fun doctor(parsed: ParsedArgs): Int {
        val discovery = DesktopAgentTransport.discovery()
        val lock = SharedJvmAgentLock(DesktopAgentPaths.lockFile())
        val lockFree = lock.tryAcquire()
        lock.close()
        val report = buildJsonObject {
            put("dataRoot", DesktopAgentPaths.dataRoot().absolutePath)
            put("discoveryFile", DesktopAgentPaths.discoveryFile().absolutePath)
            put("lockFile", DesktopAgentPaths.lockFile().absolutePath)
            put("backupsDir", DesktopAgentPaths.backupsDir().absolutePath)
            put("appRunning", !lockFree)
            put("debugBuild", DesktopAgentAccess.isDebugBuild)
            put("agentAccessEnabled", DesktopAgentAccess.isEnabled())
            put("endpoint", discovery?.toJson() ?: JsonNull)
            put("ops", AgentCatalog.specs.size)
            put("settings", AgentSettingsRegistry.fields.size)
        }
        printJson(report)
        if (parsed.switch("ping") && discovery != null) {
            val ping = DesktopAgentTransport.post(discovery, AgentRequest(op = "app.ping").toJson())
            if (ping != null) printJson(ping)
        }
        return 0
    }

    private fun printResponse(response: JsonObject): Int {
        printJson(response)
        return if (response["ok"].toString() == "true") 0 else CliFailureExit
    }

    private fun printJson(element: JsonElement) {
        println(pretty.encodeToString(JsonElement.serializer(), element))
    }

    private fun printHelp() {
        println(
            """
            readerctl — drive Episteme without the UI.

            It talks to the running app's loopback endpoint when agent access is on, and edits
            the library file itself when the app is closed (under the app's own lock).

            Usage: readerctl [--offline] [--strict] [--token T] [--port P] <command> [args]

            Whole state
              state [--section KEY]             the persisted state as JSON
              state patch --json '<patch>'      merge-patch any patchable value
              backups [--limit N]               pre-change snapshots, newest first
              undo [--backup ID]                restore a backup

            Settings
              settings [list] [--prefix P]      every setting id with its value
              settings get <id>                 one value, e.g. reader.epub.fontSize
              settings set <id> <value>         set it; ranges are enforced
              settings reset <id>               back to its default

            Library
              library [--query Q] [--type PDF,EPUB] [--status UNREAD]
                      [--tag ID] [--folder URI] [--sort TITLE_ASC] [--limit N] [--offset N]
              search <query> [--limit N]
              book <bookId>                     one book with its tags and shelves
              book update <bookId> [--title T] [--author A]
              book remove <bookId>[,<id>...]

            Shelves
              shelves [list]
              shelves get <shelf>
              shelves create <name> [--books id,id]
                             or --smart --rule FIELD:OP:VALUE [--rule ...] [--any]
              shelves rename <shelf> <newName>
              shelves delete <shelf>
              shelves add <shelf> <bookId,id>
              shelves remove <shelf> <bookId,id>

            Tags
              tags [list]
              tags create <name> [--color ARGB]
              tags assign <tag> <bookId,id>
              tags unassign <tag> <bookId,id>
              tags delete <tag>

            Anything else
              capabilities                      every op and setting this build supports
              op <opId> [--json '<args>']       call an op directly
              batch --json '<ops>' [--non-atomic]
              doctor [--ping]                   where the app is, and whether it answers
              mcp                               speak MCP over stdin/stdout
            """.trimIndent(),
        )
    }
}

private class ParsedArgs(
    val words: List<String>,
    private val flags: Map<String, String>,
    private val repeated: Map<String, List<String>>,
    private val switches: Set<String>,
    val offline: Boolean,
    val strict: Boolean,
) {

    fun flag(name: String): String? = flags[name]

    fun switch(name: String): Boolean = name in switches

    fun repeated(name: String): List<String> = repeated[name].orEmpty()

    fun endpointOrNull(): AgentEndpoint? {
        val port = flag("port")?.toIntOrNull()
        val token = flag("token")
        if (port != null && !token.isNullOrBlank()) {
            return AgentEndpoint(port = port, token = token, pid = 0L, startedAt = 0L)
        }
        SharedJvmAgentDiscovery.read(DesktopAgentPaths.discoveryFile())?.let { return it }
        if (port != null) {
            val fileToken = runCatching {
                File(DesktopAgentPaths.dataRoot(), "agent-token").readText().trim()
            }.getOrNull()
            if (!fileToken.isNullOrBlank()) {
                return AgentEndpoint(port = port, token = fileToken, pid = 0L, startedAt = 0L)
            }
        }
        return null
    }

    fun toRequest(): AgentRequest? {
        val command = words.firstOrNull() ?: return null
        val sub = words.getOrNull(1)
        return when (command) {
            "info" -> AgentRequest(op = "app.info")
            "state" -> {
                if (sub == "patch") {
                    val patch = flag("json")?.let(::parseJsonObject) ?: return null
                    AgentRequest(op = "state.patch", args = buildJsonObject { put("patch", patch) })
                } else {
                    AgentRequest(
                        op = "state.get",
                        args = buildJsonObject { flag("section")?.let { put("section", it) } },
                    )
                }
            }
            "backups" -> AgentRequest(
                op = "state.backups",
                args = buildJsonObject { flag("limit")?.toIntOrNull()?.let { put("limit", it) } },
            )
            "undo" -> AgentRequest(
                op = "state.undo",
                args = buildJsonObject { flag("backup")?.let { put("backupId", it) } },
            )
            "settings" -> settingsRequest(sub)
            "library" -> AgentRequest(
                op = "library.list",
                args = buildJsonObject {
                    flag("query")?.let { put("query", it) }
                    flag("type")?.let { put("fileTypes", csv(it)) }
                    flag("status")?.let { put("readStatus", it.uppercase()) }
                    flag("tag")?.let { put("tagIds", csv(it)) }
                    flag("folder")?.let { put("sourceFolders", csv(it)) }
                    flag("sort")?.let { put("sortOrder", it.uppercase()) }
                    flag("limit")?.toIntOrNull()?.let { put("limit", it) }
                    flag("offset")?.toIntOrNull()?.let { put("offset", it) }
                },
            )
            "search" -> {
                val query = words.drop(1).joinToString(" ").trim()
                if (query.isEmpty()) return null
                AgentRequest(
                    op = "library.search",
                    args = buildJsonObject {
                        put("query", query)
                        flag("limit")?.toIntOrNull()?.let { put("limit", it) }
                    },
                )
            }
            "book" -> bookRequest(sub)
            "shelves" -> shelvesRequest(sub)
            "tags" -> tagsRequest(sub)
            "op" -> {
                val opId = sub ?: return null
                AgentRequest(
                    op = opId,
                    args = flag("json")?.let(::parseJsonObject) ?: JsonObject(emptyMap()),
                )
            }
            else -> null
        }
    }

    private fun settingsRequest(sub: String?): AgentRequest? = when (sub) {
        null, "list" -> AgentRequest(
            op = "settings.list",
            args = buildJsonObject { flag("prefix")?.let { put("prefix", it) } },
        )
        "get", "reset" -> {
            val id = words.getOrNull(2) ?: return null
            AgentRequest(op = if (sub == "get") "settings.get" else "settings.reset", args = buildJsonObject {
                put("id", id)
            })
        }
        "set" -> {
            val id = words.getOrNull(2) ?: return null
            val rawValue = words.drop(3).joinToString(" ").trim()
            if (rawValue.isEmpty()) return null
            AgentRequest(
                op = "settings.set",
                args = buildJsonObject {
                    put("id", id)
                    put("value", parseValue(rawValue))
                },
            )
        }
        else -> null
    }

    private fun bookRequest(sub: String?): AgentRequest? = when (sub) {
        "update" -> {
            val bookId = words.getOrNull(2) ?: return null
            if (flag("title") == null && flag("author") == null) return null
            AgentRequest(
                op = "library.update",
                args = buildJsonObject {
                    put("bookId", bookId)
                    flag("title")?.let { put("title", it) }
                    flag("author")?.let { put("author", it) }
                },
            )
        }
        "remove" -> {
            val bookIds = words.getOrNull(2) ?: return null
            AgentRequest(op = "library.remove", args = buildJsonObject { put("bookIds", csv(bookIds)) })
        }
        else -> {
            val bookId = sub ?: return null
            AgentRequest(op = "library.get", args = buildJsonObject { put("bookId", bookId) })
        }
    }

    private fun shelvesRequest(sub: String?): AgentRequest? = when (sub) {
        null, "list" -> AgentRequest(op = "shelves.list")
        "get" -> {
            val shelf = words.getOrNull(2) ?: return null
            AgentRequest(
                op = "shelves.get",
                args = buildJsonObject {
                    put("shelf", shelf)
                    flag("limit")?.toIntOrNull()?.let { put("limit", it) }
                },
            )
        }
        "create" -> {
            val name = words.getOrNull(2) ?: return null
            val smart = switch("smart")
            AgentRequest(
                op = "shelves.create",
                args = buildJsonObject {
                    put("name", name)
                    flag("books")?.let { put("bookIds", csv(it)) }
                    if (smart) {
                        put("smart", true)
                        put("matchAll", !switch("any"))
                        val rules = repeated("rule").mapNotNull(::parseRule)
                        if (rules.isEmpty()) return null
                        put("rules", JsonArray(rules))
                    }
                },
            )
        }
        "rename" -> {
            val shelf = words.getOrNull(2) ?: return null
            val name = words.getOrNull(3) ?: return null
            AgentRequest(
                op = "shelves.rename",
                args = buildJsonObject {
                    put("shelf", shelf)
                    put("name", name)
                },
            )
        }
        "delete" -> {
            val shelf = words.getOrNull(2) ?: return null
            AgentRequest(op = "shelves.delete", args = buildJsonObject { put("shelf", shelf) })
        }
        "add", "remove" -> {
            val shelf = words.getOrNull(2) ?: return null
            val bookIds = words.getOrNull(3) ?: return null
            AgentRequest(
                op = if (sub == "add") "shelves.add" else "shelves.remove",
                args = buildJsonObject {
                    put("shelf", shelf)
                    put("bookIds", csv(bookIds))
                },
            )
        }
        else -> null
    }

    private fun tagsRequest(sub: String?): AgentRequest? = when (sub) {
        null, "list" -> AgentRequest(op = "tags.list")
        "create" -> {
            val name = words.getOrNull(2) ?: return null
            AgentRequest(
                op = "tags.create",
                args = buildJsonObject {
                    put("name", name)
                    flag("color")?.toIntOrNull()?.let { put("color", it) }
                },
            )
        }
        "assign", "unassign" -> {
            val tag = words.getOrNull(2) ?: return null
            val bookIds = words.getOrNull(3) ?: return null
            AgentRequest(
                op = if (sub == "assign") "tags.assign" else "tags.unassign",
                args = buildJsonObject {
                    put("tag", tag)
                    put("bookIds", csv(bookIds))
                },
            )
        }
        "delete" -> {
            val tag = words.getOrNull(2) ?: return null
            AgentRequest(op = "tags.delete", args = buildJsonObject { put("tag", tag) })
        }
        else -> null
    }

    companion object {

        fun parse(args: Array<String>): ParsedArgs {
            val words = mutableListOf<String>()
            val flags = mutableMapOf<String, String>()
            val repeated = mutableMapOf<String, MutableList<String>>()
            val switches = mutableSetOf<String>()
            var offline = false
            var strict = false
            var index = 0
            while (index < args.size) {
                val arg = args[index]
                when {
                    arg == "--offline" -> offline = true
                    arg == "--strict" -> strict = true
                    arg.startsWith("--") && arg.contains('=') -> {
                        val name = arg.substring(2, arg.indexOf('='))
                        flags[name] = arg.substring(arg.indexOf('=') + 1)
                    }
                    arg.startsWith("--") -> {
                        val name = arg.substring(2)
                        val next = args.getOrNull(index + 1)
                        if (next == null || next.startsWith("--")) {
                            switches += name
                        } else if (name == "rule" || name == "tag" || name == "rule-all") {
                            repeated.getOrPut(name) { mutableListOf() } += next
                            index++
                        } else {
                            flags[name] = next
                            index++
                        }
                    }
                    else -> words += arg
                }
                index++
            }
            return ParsedArgs(
                words = words,
                flags = flags,
                repeated = repeated,
                switches = switches,
                offline = offline,
                strict = strict,
            )
        }
    }
}

private fun csv(value: String): JsonArray = JsonArray(
    value.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { JsonPrimitive(it) },
)

private fun parseRule(spec: String): JsonElement? {
    val parts = spec.split(':')
    if (parts.size < 3) return null
    return buildJsonObject {
        put("field", parts[0].trim().uppercase())
        put("operator", parts[1].trim().uppercase())
        put("value", parts.drop(2).joinToString(":").trim())
    }
}

/** The request a command line maps to; exposed so the mapping is unit-tested without I/O. */
internal fun desktopAgentRequestForArgs(args: Array<String>): AgentRequest? =
    ParsedArgs.parse(args).toRequest()

private fun parseJsonObject(raw: String): JsonObject? =
    runCatching { Json.parseToJsonElement(raw) as JsonObject }.getOrNull()

private fun parseValue(raw: String): JsonElement {
    val trimmed = raw.trim()
    return when {
        trimmed.isEmpty() -> JsonPrimitive("")
        trimmed.equals("null", ignoreCase = true) -> JsonNull
        trimmed.equals("true", ignoreCase = true) -> JsonPrimitive(true)
        trimmed.equals("false", ignoreCase = true) -> JsonPrimitive(false)
        trimmed.toIntOrNull() != null -> JsonPrimitive(trimmed.toInt())
        trimmed.toLongOrNull() != null -> JsonPrimitive(trimmed.toLong())
        trimmed.toDoubleOrNull() != null -> JsonPrimitive(trimmed.toDouble())
        trimmed.startsWith("{") || trimmed.startsWith("[") ->
            runCatching { Json.parseToJsonElement(trimmed) }.getOrDefault(JsonPrimitive(trimmed))
        else -> JsonPrimitive(trimmed)
    }
}
