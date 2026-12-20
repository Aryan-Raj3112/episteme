package com.aryan.reader.desktop.agent

import com.aryan.reader.desktop.DesktopLibraryDatabase
import com.aryan.reader.shared.SharedLibrarySnapshot
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The MCP bridge is the surface an MCP client uses, so its handshake, tool list, and tool
 * call are tested over the same stdio framing a client uses.
 */
class DesktopAgentMcpTest {

    private val directory: File = Files.createTempDirectory("episteme-agent-mcp").toFile()

    @AfterTest
    fun cleanUp() {
        System.clearProperty(DesktopAgentDataRootProperty)
        directory.deleteRecursively()
    }

    private fun run(input: String): List<kotlinx.serialization.json.JsonObject> {
        System.setProperty(DesktopAgentDataRootProperty, directory.absolutePath)
        DesktopLibraryDatabase(DesktopAgentPaths.libraryFile()).save(SharedLibrarySnapshot())
        val output = StringWriter()
        DesktopAgentMcp.run(input.reader().buffered(), PrintWriter(output, true))
        return output.toString()
            .lineSequence()
            .filter { it.isNotBlank() }
            .map { Json.parseToJsonElement(it).jsonObject }
            .toList()
    }

    @Test
    fun `initialize answers with the protocol version and tool capability`() {
        val responses = run("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}""")
        val result = responses.single()["result"]!!.jsonObject
        assertEquals("2024-11-05", result["protocolVersion"]!!.jsonPrimitive.content)
        assertTrue(result["capabilities"]!!.jsonObject.containsKey("tools"))
    }

    @Test
    fun `notifications are not answered`() {
        val responses = run(
            """
            {"jsonrpc":"2.0","method":"notifications/initialized"}
            """.trimIndent(),
        )
        assertTrue(responses.isEmpty())
    }

    @Test
    fun `tools list describes every op with a JSON schema`() {
        val responses = run("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")
        val tools = responses.single()["result"]!!.jsonObject["tools"] as JsonArray
        assertTrue(tools.size >= 20)
        val tool = tools.first().jsonObject
        assertEquals("object", tool["inputSchema"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertTrue(tool["name"]!!.jsonPrimitive.content.contains('_'))
    }

    @Test
    fun `a tool call runs the op and returns its result as text`() {
        val responses = run(
            """{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"settings_set","arguments":{"id":"reader.epub.fontSize","value":26}}}""",
        )
        val result = responses.single()["result"]!!.jsonObject
        val text = (result["content"] as JsonArray).single().jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(text.contains("26"), text)
        assertEquals(
            26,
            DesktopLibraryDatabase(DesktopAgentPaths.libraryFile()).load().readerDefaultSettings.fontSize,
        )
    }

    @Test
    fun `an unknown tool is a JSON-RPC error, not a crash`() {
        val responses = run(
            """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"nope"}}""",
        )
        assertTrue(responses.single()["error"] != null)
    }

    @Test
    fun `an unknown method is a JSON-RPC error`() {
        val responses = run("""{"jsonrpc":"2.0","id":5,"method":"resources/list"}""")
        assertEquals("-32601", responses.single()["error"]!!.jsonObject["code"]!!.jsonPrimitive.content)
    }
}
