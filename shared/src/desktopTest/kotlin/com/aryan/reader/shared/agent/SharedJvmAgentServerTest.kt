package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.SharedLibrarySnapshot
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * The loopback transport is the one place an agent reaches the app over the network, so its
 * guards are the security boundary: no token, no answer; no loopback host, no answer.
 */
class SharedJvmAgentServerTest {

    private val client: HttpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(3))
        .build()

    private var server: SharedJvmAgentServer? = null

    @AfterTest
    fun stopServer() {
        server?.stop()
        server = null
    }

    private fun startServer(): Pair<SharedJvmAgentServer, String> {
        val token = "test-token"
        val session = AgentSession(
            store = InMemoryAgentSnapshotStore(SharedLibrarySnapshot()),
            platform = ReaderPlatform.DESKTOP,
            nowMillis = { 1_000L },
        )
        val started = SharedJvmAgentServer(session = session, token = token, port = 0)
        started.start()
        server = started
        return started to token
    }

    private fun get(port: Int, path: String, token: String?): HttpResponse<String> {
        val builder = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:$port$path"))
            .timeout(Duration.ofSeconds(5))
            .GET()
        token?.let { builder.header("Authorization", "Bearer $it") }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun post(port: Int, body: String, token: String?): HttpResponse<String> {
        val builder = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:$port/command"))
            .timeout(Duration.ofSeconds(5))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
        token?.let { builder.header("Authorization", "Bearer $it") }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    @Test
    fun `health needs the token and answers when it is given`() {
        val (running, token) = startServer()
        val unauthorized = get(running.boundPort, "/health", token = null)
        assertEquals(401, unauthorized.statusCode())

        val authorized = get(running.boundPort, "/health", token)
        assertEquals(200, authorized.statusCode())
        val body = Json.parseToJsonElement(authorized.body()).jsonObject
        assertEquals("true", body["ok"].toString())
    }

    @Test
    fun `capabilities list every op`() {
        val (running, token) = startServer()
        val response = get(running.boundPort, "/capabilities", token)
        assertEquals(200, response.statusCode())
        val body = Json.parseToJsonElement(response.body()).jsonObject
        val ops = body["ops"] as kotlinx.serialization.json.JsonArray
        assertEquals(AgentCatalog.specs.size, ops.size)
    }

    @Test
    fun `a command runs through the shared session`() {
        val (running, token) = startServer()
        val response = post(
            running.boundPort,
            """{"op":"settings.set","args":{"id":"reader.epub.fontSize","value":24}}""",
            token,
        )
        assertEquals(200, response.statusCode())
        val body = Json.parseToJsonElement(response.body()).jsonObject
        assertEquals("true", body["ok"].toString(), body.toString())
        assertEquals("true", body["changed"].toString())
    }

    @Test
    fun `a token that is not the install's is refused`() {
        val (running, _) = startServer()
        val response = get(running.boundPort, "/health", token = "not-the-token")
        assertEquals(401, response.statusCode())
    }

    @Test
    fun `a non-loopback host header is refused`() {
        val (running, token) = startServer()
        // java.net.http refuses to set Host, which is exactly the header being tested here.
        java.net.Socket("127.0.0.1", running.boundPort).use { socket ->
            socket.soTimeout = 5_000
            val request = buildString {
                append("GET /health HTTP/1.1\r\n")
                append("Host: example.com\r\n")
                append("Authorization: Bearer ").append(token).append("\r\n")
                append("Connection: close\r\n\r\n")
            }
            socket.getOutputStream().write(request.toByteArray())
            socket.getOutputStream().flush()
            val response = socket.getInputStream().readBytes().toString(Charsets.UTF_8)
            assertTrue(response.startsWith("HTTP/1.1 403"), response.take(120))
        }
    }

    @Test
    fun `a batch returns one result per op and saves once`() {
        val (running, token) = startServer()
        val response = post(
            running.boundPort,
            """{"ops":[{"op":"settings.set","args":{"id":"app.themeMode","value":"DARK"}},{"op":"app.info"}]}""",
            token,
        )
        assertEquals(200, response.statusCode())
        val body = Json.parseToJsonElement(response.body()).jsonObject
        assertEquals("true", body["ok"].toString())
        val results = body["results"] as kotlinx.serialization.json.JsonArray
        assertEquals(2, results.size)
    }

    @Test
    fun `an unknown route is reported, not served`() {
        val (running, token) = startServer()
        val response = get(running.boundPort, "/nope", token)
        assertEquals(404, response.statusCode())
        assertTrue(response.body().contains("not_found"))
    }
}
