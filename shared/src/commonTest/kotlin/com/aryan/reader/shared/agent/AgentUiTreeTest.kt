package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.SharedLibrarySnapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Looking at a screen and pressing it.
 *
 * The matching rules are the contract an agent learns once and relies on everywhere: a word
 * names the control that says it, not the paragraph that mentions it, and an index picks
 * between identical rows. The compaction rule matters just as much — a Compose tree is mostly
 * anonymous boxes, and an agent that has to read them has learned nothing.
 */
class AgentUiTreeTest {

    private fun node(
        id: String,
        parentId: String? = null,
        role: String? = null,
        label: String? = null,
        text: String? = null,
        clickable: Boolean = false,
        scrollable: Boolean = false,
        editable: Boolean = false,
        checked: Boolean? = null,
    ) = AgentUiNode(
        id = id,
        parentId = parentId,
        role = role,
        label = label,
        text = text,
        clickable = clickable,
        scrollable = scrollable,
        editable = editable,
        checked = checked,
    )

    @Test
    fun `an exact label beats a paragraph that merely mentions it`() {
        val tree = AgentUiTree(
            listOf(
                node("p", role = "text", text = "Delete all downloads? This cannot be undone."),
                node("b", role = "button", label = "Delete", clickable = true),
            ),
        )

        val found = tree.find(AgentUiTarget(label = "Delete"))

        assertEquals(listOf("b"), found.map { it.id })
    }

    @Test
    fun `matching falls back to a substring when nothing says it exactly`() {
        val tree = AgentUiTree(
            listOf(
                node("b", role = "button", label = "Delete all downloads", clickable = true),
                node("c", role = "button", label = "Cancel", clickable = true),
            ),
        )

        assertEquals(listOf("b"), tree.find(AgentUiTarget(label = "delete")).map { it.id })
    }

    @Test
    fun `an index picks between rows that say the same thing`() {
        val tree = AgentUiTree(
            listOf(
                node("row1", role = "button", label = "Open", clickable = true),
                node("row2", role = "button", label = "Open", clickable = true),
            ),
        )

        assertEquals("row1", tree.locate(AgentUiTarget(label = "Open", index = 0))?.id)
        assertEquals("row2", tree.locate(AgentUiTarget(label = "Open", index = 1))?.id)
        assertEquals(null, tree.locate(AgentUiTarget(label = "Open", index = 2)))
    }

    @Test
    fun `a role narrows without needing words`() {
        val tree = AgentUiTree(
            listOf(
                node("s", role = "switch", checked = true),
                node("b", role = "button", label = "Done", clickable = true),
            ),
        )

        assertEquals(listOf("s"), tree.find(AgentUiTarget(role = "switch")).map { it.id })
    }

    @Test
    fun `compacting drops anonymous boxes and keeps the ancestors that place what is left`() {
        val tree = AgentUiTree(
            listOf(
                node("root"),
                node("column", parentId = "root"),
                node("box", parentId = "column"),
                node("label", parentId = "box", text = "Your books"),
                node("empty", parentId = "root"),
            ),
        )

        val compact = tree.compact()

        assertEquals(setOf("root", "column", "box", "label"), compact.nodes.map { it.id }.toSet())
    }

    @Test
    fun `a control with no words of its own survives compaction`() {
        val tree = AgentUiTree(
            listOf(
                node("root"),
                node("toggle", parentId = "root", role = "switch", checked = false),
            ),
        )

        assertEquals(listOf("root", "toggle"), tree.compact().nodes.map { it.id })
    }
}

/** The ops that press the tree, driven through a surface that records what it was handed. */
class AgentUiCommandsTest {

    private class RecordingSurface(
        private val tree: AgentUiTree,
        private val tapped: Boolean = true,
    ) : AgentUiSurface {
        val taps = mutableListOf<String>()
        val typed = mutableListOf<Pair<String, String>>()
        var scrolls = 0

        override suspend fun capture(): AgentUiTree = tree

        override suspend fun tap(node: AgentUiNode): Boolean {
            taps += node.id
            return tapped
        }

        override suspend fun scroll(node: AgentUiNode, forward: Boolean): Boolean {
            scrolls += 1
            return true
        }

        override suspend fun setText(node: AgentUiNode, text: String): Boolean {
            typed += node.id to text
            return true
        }

        override suspend fun back(): Boolean = true

        override suspend fun screenshot(scale: Float): AgentUiScreenshot? =
            AgentUiScreenshot(base64 = "png", width = 1, height = 1, bytes = 3)
    }

    private fun session(surface: AgentUiSurface) = AgentSession(
        store = InMemoryAgentSnapshotStore(SharedLibrarySnapshot()),
        platform = ReaderPlatform.ANDROID,
        ui = surface,
    )

    private fun tree() = AgentUiTree(
        listOf(
            AgentUiNode(id = "root"),
            AgentUiNode(
                id = "toggle",
                parentId = "row",
                role = "switch",
                label = "Agent access",
                checked = false,
            ),
            AgentUiNode(id = "row", parentId = "root", clickable = true),
            AgentUiNode(id = "field", parentId = "root", role = "text field", label = "Search", editable = true),
        ),
    )

    @Test
    fun `tapping by label reaches the surface with the node it names`() = runTest {
        val surface = RecordingSurface(tree())

        val response = session(surface).dispatch(
            AgentRequest(op = "ui.tap", args = buildJsonObject {
                put("label", JsonPrimitive("Agent access"))
            }),
        )

        assertTrue(response.ok, response.error?.message)
        assertEquals(listOf("row"), surface.taps)
        assertTrue(response.result.toString().contains("has no click of its own"))
    }

    @Test
    fun `typing goes to the field, not to whatever matched first`() = runTest {
        val surface = RecordingSurface(tree())

        val response = session(surface).dispatch(
            AgentRequest(op = "ui.setText", args = buildJsonObject {
                put("label", JsonPrimitive("Search"))
                put("value", JsonPrimitive("dune"))
            }),
        )

        assertTrue(response.ok, response.error?.message)
        assertEquals(listOf("field" to "dune"), surface.typed)
    }

    @Test
    fun `a tap on something that is not there names what is there instead`() = runTest {
        val surface = RecordingSurface(tree())

        val response = session(surface).dispatch(
            AgentRequest(op = "ui.tap", args = buildJsonObject {
                put("label", JsonPrimitive("Share"))
            }),
        )

        assertFalse(response.ok)
        assertEquals("not_found", response.error?.code)
        assertTrue(response.error!!.message.contains("Agent access"), response.error!!.message)
        assertTrue(surface.taps.isEmpty(), "a miss must not tap whatever came first")
    }

    @Test
    fun `waiting for something absent gives up with the screen it saw`() = runTest {
        val surface = RecordingSurface(tree())

        val response = session(surface).dispatch(
            AgentRequest(op = "ui.wait", args = buildJsonObject {
                put("label", JsonPrimitive("Downloading"))
                put("for", JsonPrimitive("absent"))
                put("timeoutMs", JsonPrimitive(80))
                put("intervalMs", JsonPrimitive(16))
            }),
        )

        assertTrue(response.ok, response.error?.message)
    }
}

/** The in-memory log an agent tails when an op worked but the app disagreed. */
class AgentLogBufferTest {

    @Test
    fun `the buffer keeps the newest lines and forgets the oldest`() {
        val log = AgentLogBuffer(capacity = 3)
        repeat(5) { index -> log.record(AgentLogLevel.INFO, "reader", "line $index") }

        assertEquals(listOf("line 2", "line 3", "line 4"), log.tail().map { it.message })
    }

    @Test
    fun `a cursor, a level, and a tag all narrow what comes back`() {
        val log = AgentLogBuffer(capacity = 10)
        log.record(AgentLogLevel.DEBUG, "reader", "opening")
        log.record(AgentLogLevel.WARN, "reader", "slow page")
        log.record(AgentLogLevel.ERROR, "sync", "upload failed")

        assertEquals(listOf("slow page", "upload failed"), log.tail().drop(1).map { it.message })
        assertEquals(listOf("upload failed"), log.tail(minimum = AgentLogLevel.ERROR).map { it.message })
        assertEquals(listOf("opening", "slow page"), log.tail(tag = "read").map { it.message })
        assertEquals(listOf("upload failed"), log.tail(sinceSequence = 2).map { it.message })
    }
}

/**
 * The phone's job executor delegates to a job book whose starter is built by a companion
 * factory. A factory that closes over the object being constructed would recurse forever the
 * first time anything starts — this pins the constructor's shape.
 */
class AgentJobBookStartTest {

    @Test
    fun `starting a job through a factory-built book returns a job, not a stack overflow`() {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default)
        fun starterFor(book: AgentJobBook): (String, kotlinx.serialization.json.JsonObject, AgentJobBook) -> AgentJob =
            { kind, args, owner -> owner.create(kind = kind, source = "agent", label = kind, args = args) }
        // The override used to call itself instead of this lambda and overflowed the stack.
        val asked = mutableListOf<String>()
        val book = AgentJobBook(
            scope = scope,
            canStartNow = { kind ->
                asked += kind
                true
            },
            starter = { k, a, b -> starterFor(b)(k, a, b) },
        )

        assertEquals(true, book.canStart(" sync.cloud "))
        val job = book.start("sync.cloud", kotlinx.serialization.json.JsonObject(emptyMap()))

        assertEquals("sync.cloud", job.kind)
        assertEquals(listOf("sync.cloud"), asked)
        book.close()
    }
}

/**
 * A job the app runs in its own coroutine cannot be awaited here, but it must not stay
 * `running` forever either: an agent polling `jobs.status` would never learn anything.
 */
class AgentJobRunsInScopeTest {

    @Test
    fun `a job handed off to the app settles instead of running forever`() {
        val book = AgentJobBook(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default),
            canStartNow = { true },
            starter = { kind, args, owner -> owner.create(kind = kind, source = "agent", label = kind, args = args) },
        )

        val job = book.runInScope(kind = "import", source = "agent", label = "Import") { null }

        assertTrue(job.isFinished, "the job must not stay running after it was handed off")
        assertTrue(job.toJson().toString().contains("Started"), job.toJson().toString())
        book.close()
    }

    @Test
    fun `a job that finished before it returned says so instead of claiming to still run`() {
        val book = AgentJobBook(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default),
            canStartNow = { true },
            starter = { kind, args, owner -> owner.create(kind = kind, source = "agent", label = kind, args = args) },
        )

        val job = book.runInScope(
            kind = "opds.download",
            source = "agent",
            label = "Download",
            handedOff = false,
        ) {
            kotlinx.serialization.json.buildJsonObject { put("bookId", "abc") }
        }

        assertEquals("Done.", job.toJson()["message"].toString().trim('"'))
        assertTrue(job.toJson().toString().contains("\"bookId\":\"abc\""), job.toJson().toString())
        book.close()
    }

    @Test
    fun `a job that throws fails with the app's reason and still settles`() {
        val book = AgentJobBook(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default),
            canStartNow = { true },
            starter = { kind, args, owner -> owner.create(kind = kind, source = "agent", label = kind, args = args) },
        )

        val thrown = runCatching {
            book.runInScope(kind = "import", source = "agent", label = "Import") {
                throw AgentFailure.conflict("nothing to import", field = "paths")
            }
        }

        assertTrue(thrown.isFailure)
        val job = book.jobs().single()
        assertTrue(job.isFinished)
        assertTrue(job.toJson().toString().contains("nothing to import"), job.toJson().toString())
        book.close()
    }
}
