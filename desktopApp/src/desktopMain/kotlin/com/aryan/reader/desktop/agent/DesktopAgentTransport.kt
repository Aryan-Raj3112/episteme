package com.aryan.reader.desktop.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.agent.AgentEndpoint
import com.aryan.reader.shared.agent.AgentRequest
import com.aryan.reader.shared.agent.AgentSession
import com.aryan.reader.shared.agent.FileAgentBookResolver
import com.aryan.reader.shared.agent.SharedJvmAgentDiscovery
import com.aryan.reader.shared.agent.SharedJvmAgentLock
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject

internal sealed interface AgentTransportResult {
    data class Response(val body: JsonObject) : AgentTransportResult
    data class Unavailable(val message: String) : AgentTransportResult
}

/**
 * One transport path for every local client (CLI and MCP): talk to the running app when it
 * answers, otherwise take the library lock and write the file directly. The app holds that
 * lock for its whole lifetime, so an offline write can never race the app's next save.
 */
internal object DesktopAgentTransport {

    private val json = Json { ignoreUnknownKeys = true }

    fun discovery(): AgentEndpoint? =
        SharedJvmAgentDiscovery.read(DesktopAgentPaths.discoveryFile())

    fun post(endpoint: AgentEndpoint, body: JsonObject): JsonObject? = runCatching {
        val client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build()
        val call = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:${endpoint.port}/command"))
            .timeout(Duration.ofSeconds(20))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer ${endpoint.token}")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
            .build()
        val response = client.send(call, HttpResponse.BodyHandlers.ofString())
        runCatching { json.parseToJsonElement(response.body()).jsonObject }.getOrNull()
    }.getOrNull()

    fun dispatch(request: AgentRequest, offline: Boolean): AgentTransportResult {
        if (!offline) {
            val endpoint = discovery()
            if (endpoint != null) {
                post(endpoint, request.toJson())?.let { return AgentTransportResult.Response(it) }
            }
        }
        return withOfflineLock { session ->
            runBlocking { session.dispatch(request) }.toJson()
        }
    }

    /**
     * Whether the app is holding the library. With it running there are windows, so a reader
     * op can move what someone is looking at; without it the offline session has no surface.
     */
    fun isAppRunning(): Boolean {
        val lock = SharedJvmAgentLock(DesktopAgentPaths.lockFile())
        val free = lock.tryAcquire()
        lock.close()
        return !free
    }

    fun dispatchBatch(
        requests: List<AgentRequest>,
        atomic: Boolean,
        offline: Boolean,
    ): AgentTransportResult {
        val body = buildJsonObject {
            put("ops", JsonArray(requests.map { it.toJson() }))
            put("atomic", atomic)
        }
        if (!offline) {
            val endpoint = discovery()
            if (endpoint != null) {
                post(endpoint, body)?.let { return AgentTransportResult.Response(it) }
            }
        }
        return withOfflineLock { session ->
            runBlocking { session.dispatchBatch(null, requests, atomic) }
        }
    }

    private fun withOfflineLock(block: (AgentSession) -> JsonObject): AgentTransportResult {
        val lock = SharedJvmAgentLock(DesktopAgentPaths.lockFile())
        if (!lock.tryAcquire()) {
            return AgentTransportResult.Unavailable(
                "The app is running and holds the library, so this change would race its next " +
                    "save. Switch on agent access in the app (Settings -> Dev tools) or quit it, " +
                    "then run this again.",
            )
        }
        lock.use {
            val session = AgentSession(
                store = DesktopAgentStore(),
                platform = ReaderPlatform.DESKTOP,
                audit = DesktopAgentAuditLog(),
                mutationsEnabled = true,
                // With the app closed there are no windows: reads come from the book files,
                // and anything that would drive a surface reports that it needs the app.
                books = FileAgentBookResolver.forDesktop(),
            )
            return AgentTransportResult.Response(block(session))
        }
    }
}
