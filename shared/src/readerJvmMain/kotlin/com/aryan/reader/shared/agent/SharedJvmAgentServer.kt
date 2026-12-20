package com.aryan.reader.shared.agent

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** The fixed port every host binds on loopback; agents read it from the discovery file. */
const val DefaultAgentPort: Int = 47615

private const val MaxAgentRequestBytes = 1_000_000
private const val MaxAgentHeaderBytes = 16 * 1024

/**
 * The loopback HTTP transport. It shares one protocol with the CLI and the MCP bridge, binds
 * only to 127.0.0.1, and refuses a request without the per-install token, so nothing on the
 * network can drive the app.
 */
class SharedJvmAgentServer(
    private val session: AgentSession,
    private val token: String,
    private val port: Int = DefaultAgentPort,
    private val host: String = "127.0.0.1",
) {

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val running = AtomicBoolean(false)

    var boundPort: Int = port
        private set

    val isRunning: Boolean get() = running.get()

    fun start(): Int {
        if (running.get()) return boundPort
        val socket = ServerSocket(port, 16, InetAddress.getByName(host))
        socket.reuseAddress = true
        serverSocket = socket
        boundPort = socket.localPort
        running.set(true)
        acceptThread = Thread({ acceptLoop(socket) }, "episteme-agent-server").apply {
            isDaemon = true
            start()
        }
        return boundPort
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread = null
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running.get() && !socket.isClosed) {
            val client = runCatching { socket.accept() }.getOrNull() ?: break
            runCatching { handle(client) }
            runCatching { client.close() }
        }
    }

    private fun handle(client: Socket) {
        client.soTimeout = 15_000
        val request = readRequest(client.getInputStream())
            ?: return respondText(client, 400, "application/json", errorBody("invalid_request", "Malformed HTTP request."))
        if (!isLoopbackHost(request.headers["host"])) {
            return respondText(client, 403, "application/json", errorBody("forbidden_host", "Only 127.0.0.1 and localhost are served."))
        }
        val origin = request.headers["origin"]
        if (origin != null && !isLoopbackOrigin(origin)) {
            return respondText(client, 403, "application/json", errorBody("forbidden_origin", "Cross-origin requests are refused."))
        }
        val provided = request.headers["authorization"]?.removePrefix("Bearer ")?.trim()
            ?: request.headers[AgentTokenHeader.lowercase()]
        if (provided != token) {
            return respondText(
                client,
                401,
                "application/json",
                errorBody("unauthorized", "Missing or invalid agent token."),
            )
        }

        val path = request.path.substringBefore('?')
        when {
            request.method == "GET" && path == "/health" -> respondJson(
                client,
                200,
                buildJsonObject {
                    put("ok", true)
                    put("v", AgentProtocolVersion)
                    put("platform", session.platform.name)
                },
            )
            request.method == "GET" && path == "/capabilities" -> respondJson(client, 200, session.capabilities())
            request.method == "POST" && path == "/command" -> respondCommand(client, request.body)
            else -> respondText(
                client,
                404,
                "application/json",
                errorBody("not_found", "Use GET /health, GET /capabilities, or POST /command."),
            )
        }
    }

    private fun respondCommand(client: Socket, body: ByteArray) {
        val parsed = runCatching {
            agentServerJson.parseToJsonElement(String(body, StandardCharsets.UTF_8))
        }.getOrNull()
        val root = parsed as? JsonObject
        if (root == null) {
            return respondText(
                client,
                400,
                "application/json",
                errorBody("invalid_request", "The body must be a JSON object."),
            )
        }
        val ops = root["ops"]
        if (ops is JsonArray) {
            val requests = ops.mapNotNull { AgentRequest.fromJson(it) }
            val atomic = runCatching { root["atomic"]?.jsonPrimitive?.booleanOrNull }.getOrNull() ?: true
            val batch = runCatching {
                kotlinx.coroutines.runBlocking {
                    session.dispatchBatch(root.stringOrNull("id"), requests, atomic)
                }
            }.getOrElse { failure ->
                return respondText(
                    client,
                    400,
                    "application/json",
                    (failure as? AgentFailure)?.let { AgentError.from(it).toJson().toString() }
                        ?: errorBody("invalid_request", failure.message ?: "The batch could not run."),
                )
            }
            return respondJson(client, 200, batch)
        }
        val request = AgentRequest.fromJson(root)
        if (request == null) {
            return respondText(
                client,
                400,
                "application/json",
                errorBody("invalid_request", "A request needs an \"op\"."),
            )
        }
        respondJson(
            client,
            200,
            kotlinx.coroutines.runBlocking { session.dispatch(request) }.toJson(),
        )
    }

    private fun respondJson(client: Socket, status: Int, body: JsonObject) {
        respondText(client, status, "application/json", body.toString())
    }

    private fun respondText(client: Socket, status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(statusText(status)).append("\r\n")
            append("Content-Type: ").append(contentType).append("; charset=utf-8\r\n")
            append("Content-Length: ").append(bytes.size).append("\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        runCatching {
            val output = client.getOutputStream()
            output.write(header.toByteArray(StandardCharsets.US_ASCII))
            output.write(bytes)
            output.flush()
        }
    }

    private fun errorBody(code: String, message: String): String = buildJsonObject {
        put("v", AgentProtocolVersion)
        put("ok", false)
        put("error", buildJsonObject {
            put("code", code)
            put("message", message)
        })
    }.toString()

    private fun statusText(status: Int): String = when (status) {
        200 -> "OK"
        204 -> "No Content"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        else -> "Error"
    }
}

private val agentServerJson = Json { ignoreUnknownKeys = true }

private class AgentHttpRequest(
    val method: String,
    val path: String,
    val headers: Map<String, String>,
    val body: ByteArray,
)

private fun readRequest(input: InputStream): AgentHttpRequest? {
    val headerBytes = ByteArrayOutputStream()
    val window = IntArray(4)
    while (headerBytes.size() < MaxAgentHeaderBytes) {
        val next = input.read()
        if (next == -1) return null
        headerBytes.write(next)
        window[0] = window[1]
        window[1] = window[2]
        window[2] = window[3]
        window[3] = next
        if (window[0] == '\r'.code && window[1] == '\n'.code && window[2] == '\r'.code && window[3] == '\n'.code) {
            break
        }
    }
    val headerText = headerBytes.toString(StandardCharsets.UTF_8.name())
    val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
    val requestLine = lines.firstOrNull() ?: return null
    val parts = requestLine.split(' ')
    if (parts.size < 3) return null
    val headers = lines.drop(1).mapNotNull { line ->
        val index = line.indexOf(':')
        if (index <= 0) {
            null
        } else {
            line.substring(0, index).trim().lowercase() to line.substring(index + 1).trim()
        }
    }.toMap()
    val length = headers["content-length"]?.toIntOrNull() ?: 0
    if (length < 0 || length > MaxAgentRequestBytes) return null
    val body = ByteArray(length)
    var read = 0
    while (read < length) {
        val count = input.read(body, read, length - read)
        if (count <= 0) return null
        read += count
    }
    return AgentHttpRequest(
        method = parts[0].uppercase(),
        path = parts[1],
        headers = headers,
        body = body,
    )
}

private fun isLoopbackHost(hostHeader: String?): Boolean {
    if (hostHeader.isNullOrBlank()) return false
    val hostName = hostHeader.substringBefore(':').trim().lowercase()
    return hostName == "127.0.0.1" || hostName == "localhost" || hostName == "[::1]"
}

private fun isLoopbackOrigin(origin: String): Boolean {
    val normalized = origin.trim().lowercase()
    return normalized.startsWith("http://127.0.0.1") || normalized.startsWith("http://localhost")
}

/** Where an agent finds the running app: one file, owner-readable only. */
data class AgentEndpoint(
    val port: Int,
    val token: String,
    val pid: Long,
    val startedAt: Long,
) {

    fun toJson(): JsonObject = buildJsonObject {
        put("v", AgentProtocolVersion)
        put("port", port)
        put("token", token)
        put("pid", pid)
        put("startedAt", startedAt)
        put("url", "http://127.0.0.1:$port")
    }
}

object SharedJvmAgentDiscovery {

    fun newToken(): String = UUID.randomUUID().toString()

    fun write(file: File, endpoint: AgentEndpoint) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile ?: File("."), "${file.name}.tmp")
        temp.writeText(endpoint.toJson().toString())
        if (!temp.renameTo(file)) {
            file.writeText(endpoint.toJson().toString())
            temp.delete()
        }
        restrictToOwner(file)
    }

    fun read(file: File): AgentEndpoint? {
        if (!file.isFile) return null
        val raw = runCatching { file.readText() }.getOrNull() ?: return null
        val root = runCatching { agentServerJson.parseToJsonElement(raw).jsonObject }.getOrNull()
            ?: return null
        val port = runCatching { root["port"]?.jsonPrimitive?.content?.toIntOrNull() }.getOrNull()
            ?: return null
        val token = root.stringOrNull("token")?.takeIf { it.isNotBlank() } ?: return null
        val pid = runCatching { root["pid"]?.jsonPrimitive?.content?.toLongOrNull() }.getOrNull() ?: 0L
        val startedAt = runCatching { root["startedAt"]?.jsonPrimitive?.content?.toLongOrNull() }
            .getOrNull() ?: 0L
        return AgentEndpoint(port = port, token = token, pid = pid, startedAt = startedAt)
    }

    fun clear(file: File) {
        runCatching { file.delete() }
    }

    private fun restrictToOwner(file: File) {
        runCatching {
            java.nio.file.Files.setPosixFilePermissions(
                file.toPath(),
                java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"),
            )
        }
    }
}
