package com.aryan.reader.desktop.agent

import com.aryan.reader.desktop.DesktopLibraryDatabase
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.agent.AgentFailure
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

class DesktopAgentStoreTest {

    private val directory: File = Files.createTempDirectory("episteme-agent-store").toFile()

    @AfterTest
    fun cleanUp() {
        directory.deleteRecursively()
    }

    private fun store(
        live: (() -> SharedLibrarySnapshot?)? = null,
        apply: ((SharedLibrarySnapshot) -> Unit)? = null,
        now: () -> Long = { 1_000L },
    ): DesktopAgentStore = DesktopAgentStore(
        database = DesktopLibraryDatabase(File(directory, "library.json")),
        liveSnapshot = live,
        applyToApp = apply,
        backupsDirectory = File(directory, "backups"),
        nowMillis = now,
    )

    private fun snapshot(title: String): SharedLibrarySnapshot = SharedLibrarySnapshot(
        books = listOf(
            BookItem(
                id = "book",
                path = "/tmp/book.epub",
                type = FileType.EPUB,
                displayName = title,
                timestamp = 1L,
                title = title,
            ),
        ),
    )

    @Test
    fun `saving writes the library and keeps the previous state as a backup`() = runBlocking {
        val store = store()
        store.save(snapshot("First"), "agent:test")
        store.save(snapshot("Second"), "agent:test")

        assertEquals(listOf("Second"), store.load().books.map { it.title })
        val backups = store.backups(10)
        assertEquals(2, backups.size)
        assertEquals("agent-test", backups.first().reason)
        val restored = store.restoreBackup(null)
        assertEquals(listOf("First"), restored.books.map { it.title })
    }

    @Test
    fun `restoring an unknown backup fails instead of resetting the library`() = runBlocking {
        val store = store()
        store.save(snapshot("Only"), "agent:test")
        val failure = runCatching { store.restoreBackup("missing") }.exceptionOrNull()
        assertTrue(failure is AgentFailure)
        assertEquals("not_found", (failure as AgentFailure).code)
    }

    @Test
    fun `a live host reads and writes through the app instead of the file`() = runBlocking {
        var liveState: SharedLibrarySnapshot? = snapshot("Live")
        var applied: SharedLibrarySnapshot? = null
        val store = store(
            live = { liveState },
            apply = { next -> applied = next; liveState = next },
        )

        assertEquals(listOf("Live"), store.load().books.map { it.title })
        store.save(snapshot("Changed"), "agent:test")
        assertEquals(listOf("Changed"), applied?.books?.map { it.title })
        // The file was never written, because the running app owns persistence.
        assertFalse(File(directory, "library.json").exists())
    }

    @Test
    fun `backups are pruned so the directory cannot grow without bound`() = runBlocking {
        val store = store()
        repeat(45) { index ->
            store.save(snapshot("Book $index"), "agent:test")
        }
        assertTrue(store.backups(100).size <= 40)
    }
}

class DesktopAgentCliArgsTest {

    private fun parse(args: String): Pair<String, JsonObject>? {
        val request = desktopAgentRequestForArgs(args.split(' ').toTypedArray()) ?: return null
        return request.op to request.args
    }

    @Test
    fun `settings set maps the value with its real type`() {
        val (op, args) = parse("settings set reader.epub.fontSize 22")!!
        assertEquals("settings.set", op)
        assertEquals("reader.epub.fontSize", args["id"].toString().trim('"'))
        assertEquals("22", args["value"].toString())
    }

    @Test
    fun `settings set accepts an enum name`() {
        val (op, args) = parse("settings set app.themeMode DARK")!!
        assertEquals("settings.set", op)
        assertEquals("\"DARK\"", args["value"].toString())
    }

    @Test
    fun `a smart shelf maps its rules`() {
        val request = desktopAgentRequestForArgs(
            arrayOf(
                "shelves", "create", "Unread", "--smart",
                "--rule", "PROGRESS:EQUALS:0", "--any",
            ),
        )!!
        assertEquals("shelves.create", request.op)
        assertEquals("Unread", request.args["name"].toString().trim('"'))
        assertEquals("false", request.args["matchAll"].toString())
        val rules = request.args["rules"] as kotlinx.serialization.json.JsonArray
        assertEquals(1, rules.size)
        val rule = rules.single().jsonObject
        assertEquals("\"PROGRESS\"", rule["field"].toString())
        assertEquals("\"EQUALS\"", rule["operator"].toString())
        assertEquals("\"0\"", rule["value"].toString())
    }

    @Test
    fun `library filters map to the shared filter ids`() {
        val (op, args) = parse("library --status unread --type PDF,EPUB --limit 5")!!
        assertEquals("library.list", op)
        assertEquals("\"UNREAD\"", args["readStatus"].toString())
        assertEquals("[\"PDF\",\"EPUB\"]", args["fileTypes"].toString())
        assertEquals("5", args["limit"].toString())
    }

    @Test
    fun `state patch takes a JSON object`() {
        val request = desktopAgentRequestForArgs(
            arrayOf("state", "patch", "--json", """{"readerDefaultSettings":{}}"""),
        )!!
        assertEquals("state.patch", request.op)
        assertTrue(request.args["patch"] is JsonObject)
    }

    @Test
    fun `read with a target maps to a read when nothing can turn the page`() {
        val (op, args) = parse("read --offline --book book-1 --page 40")!!
        assertEquals("reader.progress", op)
        assertEquals("40", args["pageNumber"].toString())
        assertEquals(
            "reader.text",
            desktopAgentRequestForArgs(arrayOf("read", "--offline", "--text", "--book", "book-1", "--chapter", "2"))!!.op,
        )
    }

    @Test
    fun `read without a target asks for the position, and turning stays its own op`() {
        assertEquals("reader.state", desktopAgentRequestForArgs(arrayOf("read"))!!.op)
        assertEquals("reader.progress", desktopAgentRequestForArgs(arrayOf("read", "--book", "book-1"))!!.op)
        assertEquals("reader.text", desktopAgentRequestForArgs(arrayOf("read", "--text", "--book", "book-1"))!!.op)
        val turn = desktopAgentRequestForArgs(arrayOf("read", "--offline", "--pages", "-2", "--readerId", "r1"))!!
        assertEquals("reader.previous", turn.op)
        assertEquals("2", turn.args["pages"].toString())
    }

    @Test
    fun `job verbs send the catalogue's own argument names`() {
        val import = desktopAgentRequestForArgs(arrayOf("import", "/a.epub", "/b", "--copy"))!!
        assertEquals("jobs.start", import.op)
        val importArgs = import.args["args"]!!.jsonObject
        assertEquals("import", import.args["kind"].toString().trim('"'))
        assertEquals(2, (importArgs["paths"] as JsonArray).size)
        assertEquals("true", importArgs["copyIntoLibrary"].toString())

        val wait = desktopAgentRequestForArgs(arrayOf("events", "wait", "--timeout", "5"))!!
        assertEquals("events.wait", wait.op)
        assertEquals("5000", wait.args["timeoutMs"].toString())
    }

    @Test
    fun `an incomplete command maps to nothing`() {
        assertEquals(null, desktopAgentRequestForArgs(arrayOf("settings", "set", "reader.epub.fontSize")))
        assertEquals(null, desktopAgentRequestForArgs(arrayOf("unknown")))
    }

    @Test
    fun `json output and pretty output are valid json`() {
        val capabilities = com.aryan.reader.shared.agent.AgentCatalog.capabilitiesJson(
            com.aryan.reader.shared.ReaderPlatform.DESKTOP,
        )
        val parsed = Json.parseToJsonElement(capabilities.toString())
        assertTrue(parsed is JsonObject)
    }
}
