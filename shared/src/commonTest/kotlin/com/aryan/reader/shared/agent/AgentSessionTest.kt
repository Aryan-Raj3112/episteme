package com.aryan.reader.shared.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.ShelfRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.assertTrue

private fun book(
    id: String,
    title: String = id,
    author: String = "Author",
    type: FileType = FileType.EPUB,
    progress: Float = 0f,
) = BookItem(
    id = id,
    path = "/tmp/$id.epub",
    type = type,
    displayName = title,
    timestamp = 1_000L,
    title = title,
    author = author,
    progressPercentage = progress,
)

private fun snapshot(vararg books: BookItem) = SharedLibrarySnapshot(books = books.toList())

private fun newSession(
    initial: SharedLibrarySnapshot,
    mutations: Boolean = true,
): Pair<AgentSession, InMemoryAgentSnapshotStore> {
    val store = InMemoryAgentSnapshotStore(initial)
    val session = AgentSession(
        store = store,
        platform = ReaderPlatform.DESKTOP,
        mutationsEnabled = mutations,
        nowMillis = { 5_000L },
    )
    return session to store
}

private suspend fun AgentSession.call(op: String, args: String = "{}"): AgentResponse =
    dispatch(
        AgentRequest(
            id = "t",
            op = op,
            args = AgentJson.parseToJsonElement(args) as JsonObject,
        ),
    )

class AgentCatalogTest {

    @Test
    fun `every op has a unique id, a domain, and a non-empty platform set`() {
        val ids = AgentCatalog.specs.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "duplicate op ids: ${ids.groupBy { it }.filter { it.value.size > 1 }.keys}")
        AgentCatalog.specs.forEach { spec ->
            assertTrue(spec.id.isNotBlank())
            assertTrue(spec.summary.isNotBlank(), "${spec.id} needs a summary")
            assertTrue(spec.domain.isNotBlank(), "${spec.id} needs a domain")
            assertTrue(spec.platforms.isNotEmpty(), "${spec.id} needs at least one platform")
        }
    }

    @Test
    fun `capabilities describe every op and every setting for the host platform`() {
        val capabilities = AgentCatalog.capabilitiesJson(ReaderPlatform.DESKTOP)
        val ops = capabilities["ops"] as kotlinx.serialization.json.JsonArray
        assertEquals(AgentCatalog.specs.size, ops.size)
        val settings = capabilities["settings"] as kotlinx.serialization.json.JsonArray
        assertEquals(AgentSettingsRegistry.fields.size, settings.size)
        assertTrue(settings.isNotEmpty())
        // An arg without its name tells an agent the kind but not what to call it.
        AgentCatalog.specs.first { it.id == "reader.goto" }.let { spec ->
            val declared = (spec.toJson()["args"] as kotlinx.serialization.json.JsonArray)
                .map { it.jsonObject["name"]!!.jsonPrimitive.content }
            assertEquals(spec.args.map { it.name }, declared)
        }
    }

    @Test
    fun `every setting id is unique and resolves`() {
        val ids = AgentSettingsRegistry.fields.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        ids.forEach { id -> assertNotNull(AgentSettingsRegistry.find(id), "$id does not resolve") }
    }

    @Test
    fun `every setting round-trips its own value and accepts its default`() {
        val empty = SharedLibrarySnapshot()
        AgentSettingsRegistry.fields.forEach { field ->
            val current = field.readValue(empty)
            val written = field.writeValue(empty, current)
            assertEquals(
                current.toString(),
                field.readValue(written).toString(),
                "${field.id} does not read back what it wrote",
            )
            val defaulted = field.writeValue(empty, field.defaultValue)
            assertEquals(
                field.defaultValue.toString(),
                field.readValue(defaulted).toString(),
                "${field.id} does not accept its own default",
            )
        }
    }

    @Test
    fun `a setting rejects a value outside its declared range`() {
        val field = AgentSettingsRegistry.require("reader.epub.fontSize")
        val failure = runCatching {
            field.writeValue(SharedLibrarySnapshot(), kotlinx.serialization.json.JsonPrimitive(999))
        }.exceptionOrNull()
        assertTrue(failure is AgentFailure)
        assertEquals(AgentErrorCode.InvalidArgument, (failure as AgentFailure).code)
    }

    @Test
    fun `epub and pdf defaults are separate values`() {
        val edited = AgentSettingsRegistry.set(
            SharedLibrarySnapshot(),
            "reader.epub.fontSize",
            kotlinx.serialization.json.JsonPrimitive(26),
        )
        assertEquals(26, edited.readerDefaultSettings.fontSize)
        assertEquals(18, edited.pdfReaderDefaultSettings.fontSize)
    }
}

class AgentStatePatchTest {

    @Test
    fun `patch changes nested settings and reports the leaf path`() {
        val result = AgentStatePatch.apply(
            SharedLibrarySnapshot(),
            AgentJson.parseToJsonElement("""{"readerDefaultSettings":{"fontSize":22}}""")
                .let { it as kotlinx.serialization.json.JsonObject },
        )
        assertTrue(result.changed)
        assertEquals(22, result.snapshot.readerDefaultSettings.fontSize)
        assertTrue(result.changedPaths.contains("readerDefaultSettings.fontSize"), result.changedPaths.toString())
    }

    @Test
    fun `patch rejects a key that is not patchable`() {
        val failure = runCatching {
            AgentStatePatch.apply(
                SharedLibrarySnapshot(),
                AgentJson.parseToJsonElement("""{"schemaVersion":9}""")
                    .let { it as kotlinx.serialization.json.JsonObject },
            )
        }.exceptionOrNull()
        assertTrue(failure is AgentFailure)
        assertEquals(AgentErrorCode.InvalidArgument, (failure as AgentFailure).code)
    }

    @Test
    fun `patch rejects books it cannot decode instead of dropping them`() {
        val current = snapshot(book("a"))
        val failure = runCatching {
            AgentStatePatch.apply(
                current,
                AgentJson.parseToJsonElement("""{"books":[{}]}""")
                    .let { it as kotlinx.serialization.json.JsonObject },
            )
        }.exceptionOrNull()
        assertTrue(failure is AgentFailure, "expected a failure, got ${failure?.message}")
    }

    @Test
    fun `patch with no difference reports no change`() {
        val current = snapshot(book("a"))
        val result = AgentStatePatch.apply(
            current,
            AgentJson.parseToJsonElement("""{"sortOrder":"${current.sortOrder.name}"}""")
                .let { it as kotlinx.serialization.json.JsonObject },
        )
        assertFalse(result.changed)
        assertTrue(result.changedPaths.isEmpty())
    }
}

class AgentSessionTest {

    @Test
    fun `unknown op fails with unknown_op`() = runTest {
        val (session, _) = newSession(snapshot())
        val response = session.dispatch(AgentRequest(id = "1", op = "does.not.exist"))
        assertFalse(response.ok)
        assertEquals(AgentErrorCode.UnknownOp, response.error?.code)
    }

    @Test
    fun `invalid args fail before anything is saved`() = runTest {
        val (session, store) = newSession(snapshot())
        val response = session.call("settings.set", """{"id":"reader.epub.fontSize","value":"big"}""")
        assertFalse(response.ok)
        assertEquals(AgentErrorCode.InvalidArgument, response.error?.code)
        assertTrue(store.savedSnapshots.isEmpty())
    }

    @Test
    fun `setting a value saves through the store and reads back`() = runTest {
        val (session, store) = newSession(snapshot())
        val response = session.call("settings.set", """{"id":"reader.epub.fontSize","value":21}""")
        assertTrue(response.ok, response.error?.message)
        assertTrue(response.changed)
        assertEquals(1, store.savedSnapshots.size)
        assertEquals(21, store.savedSnapshots.single().readerDefaultSettings.fontSize)
    }

    @Test
    fun `a dry run reports the change without saving it`() = runTest {
        val (session, store) = newSession(snapshot())
        val response = session.dispatch(
            AgentRequest(
                id = "1",
                op = "settings.set",
                args = AgentJson.parseToJsonElement("""{"id":"app.themeMode","value":"DARK"}""")
                    .let { it as kotlinx.serialization.json.JsonObject },
                dryRun = true,
            ),
        )
        assertTrue(response.ok, response.error?.message)
        assertTrue(response.changed)
        assertTrue(response.dryRun)
        assertTrue(store.savedSnapshots.isEmpty())
    }

    @Test
    fun `mutations can be disabled for read-only transports`() = runTest {
        val (session, _) = newSession(snapshot(), mutations = false)
        val response = session.call("settings.set", """{"id":"app.themeMode","value":"DARK"}""")
        assertFalse(response.ok)
        assertEquals(AgentErrorCode.Disabled, response.error?.code)
        val read = session.call("app.info")
        assertTrue(read.ok, read.error?.message)
    }

    @Test
    fun `an atomic batch saves once and threads each op's result`() = runTest {
        val (session, store) = newSession(snapshot(book("a"), book("b")))
        val batch = session.dispatchBatch(
            id = "b",
            ops = listOf(
                AgentRequest(
                    op = "tags.create",
                    args = AgentJson.parseToJsonElement("""{"name":"sci-fi"}""")
                        .let { it as kotlinx.serialization.json.JsonObject },
                ),
                AgentRequest(
                    op = "tags.assign",
                    args = AgentJson.parseToJsonElement("""{"tag":"sci-fi","bookIds":["a","b"]}""")
                        .let { it as kotlinx.serialization.json.JsonObject },
                ),
            ),
        )
        assertEquals("true", batch["ok"].toString())
        assertEquals(1, store.savedSnapshots.size)
        val saved = store.savedSnapshots.single()
        assertEquals(1, saved.tags.size)
        assertTrue(saved.books.all { it.tags.size == 1 })
    }

    @Test
    fun `a failing atomic batch writes nothing`() = runTest {
        val (session, store) = newSession(snapshot(book("a")))
        val batch = session.dispatchBatch(
            id = "b",
            ops = listOf(
                AgentRequest(
                    op = "settings.set",
                    args = AgentJson.parseToJsonElement("""{"id":"app.themeMode","value":"DARK"}""")
                        .let { it as kotlinx.serialization.json.JsonObject },
                ),
                AgentRequest(
                    op = "shelves.delete",
                    args = AgentJson.parseToJsonElement("""{"shelf":"missing"}""")
                        .let { it as kotlinx.serialization.json.JsonObject },
                ),
            ),
        )
        assertEquals("false", batch["ok"].toString())
        assertTrue(store.savedSnapshots.isEmpty())
    }

    @Test
    fun `shelves create and add keep their refs`() = runTest {
        val (session, store) = newSession(snapshot(book("a"), book("b")))
        val created = session.call("shelves.create", """{"name":"Reading list","bookIds":["a"]}""")
        assertTrue(created.ok, created.error?.message)
        val shelfId = (store.savedSnapshots.single().shelfRecords.single()).id
        val added = session.call("shelves.add", """{"shelf":"Reading list","bookIds":["b"]}""")
        assertTrue(added.ok, added.error?.message)
        val saved = store.savedSnapshots.last()
        assertEquals(2, saved.shelfRefs.count { it.shelfId == shelfId })
        assertEquals("Reading list", saved.shelfRecords.single().name)
    }

    @Test
    fun `duplicate shelf names are refused instead of multiplied`() = runTest {
        val base = SharedLibrarySnapshot(shelfRecords = listOf(ShelfRecord(id = "s1", name = "Favourites")))
        val (session, store) = newSession(base)
        val response = session.call("shelves.create", """{"name":"favourites"}""")
        assertFalse(response.ok)
        assertEquals(AgentErrorCode.Conflict, response.error?.code)
        assertTrue(store.savedSnapshots.isEmpty())
    }

    @Test
    fun `a smart shelf fills itself from its rules`() = runTest {
        val base = snapshot(
            book("a", progress = 0f),
            book("b", progress = 40f),
        )
        val (session, store) = newSession(base)
        val response = session.call(
            "shelves.create",
            """{"name":"Unread","smart":true,"rules":[{"field":"PROGRESS","operator":"EQUALS","value":"0"}]}""",
        )
        assertTrue(response.ok, response.error?.message)
        val saved = store.savedSnapshots.single()
        val record = saved.shelfRecords.single()
        assertTrue(record.isSmart)
        val books = AgentShelfCommands.shelfBooks(saved, record)
        assertEquals(listOf("a"), books.map { it.id })
    }

    @Test
    fun `tags assign, list, and delete touch every book`() = runTest {
        val (session, store) = newSession(snapshot(book("a"), book("b")))
        session.call("tags.create", """{"name":"read"}""")
        val assigned = session.call("tags.assign", """{"tag":"read","bookIds":["a","b"]}""")
        assertTrue(assigned.ok, assigned.error?.message)
        assertEquals(2, store.savedSnapshots.last().books.count { it.tags.any { tag -> tag.name == "read" } })
        val deleted = session.call("tags.delete", """{"tag":"read"}""")
        assertTrue(deleted.ok, deleted.error?.message)
        val saved = store.savedSnapshots.last()
        assertTrue(saved.tags.isEmpty())
        assertTrue(saved.books.all { it.tags.isEmpty() })
    }

    @Test
    fun `undo restores the state a command replaced`() = runTest {
        val (session, store) = newSession(snapshot())
        session.call("settings.set", """{"id":"reader.epub.fontSize","value":30}""")
        assertEquals(30, store.load().readerDefaultSettings.fontSize)
        val undo = session.call("state.undo")
        assertTrue(undo.ok, undo.error?.message)
        assertEquals(18, store.load().readerDefaultSettings.fontSize)
    }

    @Test
    fun `library list filters and sorts through the shared projector`() = runTest {
        val base = snapshot(
            book("a", title = "Alpha", progress = 100f),
            book("b", title = "Beta", progress = 0f),
        )
        val (session, _) = newSession(base)
        val response = session.call(
            "library.list",
            """{"readStatus":"UNREAD","sortOrder":"TITLE_ASC"}""",
        )
        assertTrue(response.ok, response.error?.message)
        val result = response.result as kotlinx.serialization.json.JsonObject
        assertEquals("1", result["total"].toString())
        val books = result["books"] as kotlinx.serialization.json.JsonArray
        assertTrue(books.single().toString().contains("Beta"))
    }

    @Test
    fun `removing books keeps their shelf refs out of the library`() = runTest {
        val base = snapshot(book("a"), book("b"))
        val (session, store) = newSession(base)
        session.call("shelves.create", """{"name":"S","bookIds":["a","b"]}""")
        val removed = session.call("library.remove", """{"bookIds":["a"]}""")
        assertTrue(removed.ok, removed.error?.message)
        val saved = store.savedSnapshots.last()
        assertEquals(listOf("b"), saved.books.map { it.id })
        assertTrue(saved.shelfRefs.none { it.bookId == "a" })
    }

    @Test
    fun `patch and settings agree on the same stored value`() = runTest {
        val (session, store) = newSession(snapshot())
        val patched = session.call("state.patch", """{"patch":{"readerDefaultSettings":{"fontSize":24}}}""")
        assertTrue(patched.ok, patched.error?.message)
        assertEquals(24, store.load().readerDefaultSettings.fontSize)
        val read = session.call("settings.get", """{"id":"reader.epub.fontSize"}""")
        val result = read.result as kotlinx.serialization.json.JsonObject
        assertEquals("24", result["value"].toString())
    }
}
