package com.aryan.reader.shared.agent

import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.reader.ReaderBookmark
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.reader.SharedEpubBook
import com.aryan.reader.shared.reader.SharedEpubChapter
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The reader surface as shared code sees it: a host with records, a book resolver, and a job
 * book. Each host (desktop now, mobile later) supplies those three; these tests pin the
 * contract they all have to meet, including what they say when they cannot.
 */
class AgentReaderSessionTest {

    private val book = SharedEpubBook(
        id = "content",
        fileName = "content.epub",
        title = "Content",
        chapters = listOf(
            SharedEpubChapter(id = "ch0", title = "One", plainText = "Alpha beta gamma.", baseHref = "ch0.xhtml"),
            SharedEpubChapter(id = "ch1", title = "Two", plainText = "Delta epsilon zeta.", baseHref = "ch1.xhtml"),
        ),
    )

    private fun bookItem(id: String = "book-1", type: FileType = FileType.EPUB) = BookItem(
        id = id,
        path = "/tmp/$id.${type.name.lowercase()}",
        type = type,
        displayName = "Content",
        timestamp = 1_000L,
        title = "Content",
    )

    private fun session(
        books: List<BookItem> = listOf(bookItem()),
        reader: AgentReaderHost = HeadlessAgentReaderHost,
        resolver: AgentBookResolver = AgentBookResolver { _, _ -> book },
        jobs: AgentJobExecutor? = null,
        platform: ReaderPlatform = ReaderPlatform.DESKTOP,
    ): AgentSession = AgentSession(
        store = InMemoryAgentSnapshotStore(SharedLibrarySnapshot(books = books)),
        platform = platform,
        reader = reader,
        books = resolver,
        jobs = jobs,
        nowMillis = { 5_000L },
    )

    private suspend fun AgentSession.call(op: String, args: String = "{}"): AgentResponse =
        dispatch(AgentRequest(id = "t", op = op, args = AgentJson.parseToJsonElement(args) as JsonObject))

    // ---- host availability -----------------------------------------------------------

    @Test
    fun `reader surface ops report the host has no surface instead of simulating one`() = runTest {
        val response = session().call("reader.open", """{"book": "book-1"}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.Unsupported, response.error?.code)
    }

    @Test
    fun `reader state still answers on a headless host, with nothing open`() = runTest {
        val response = session().call("reader.state")

        assertTrue(response.ok)
        assertEquals(0, response.result!!.jsonObject["count"]!!.jsonPrimitive.int)
    }

    // ---- reads -----------------------------------------------------------------------

    @Test
    fun `reader toc lists every chapter in order`() = runTest {
        val response = session().call("reader.toc", """{"book": "book-1"}""")

        assertTrue(response.ok, response.error?.message)
        val toc = response.result!!.jsonObject["toc"]!!.jsonArray
        assertEquals(2, toc.size)
        assertEquals("One", toc[0].jsonObject["title"]!!.jsonPrimitive.content)
        assertEquals(0, toc[0].jsonObject["chapterIndex"]!!.jsonPrimitive.int)
    }

    @Test
    fun `reader text reads the stored position when no target is named`() = runTest {
        val stored = bookItem().copy(lastPageIndex = 1)
        val response = session(books = listOf(stored)).call("reader.text", """{"book": "book-1"}""")

        assertTrue(response.ok, response.error?.message)
        val result = response.result!!.jsonObject
        assertTrue(result["text"]!!.jsonPrimitive.content.contains("Delta"), result.toString())
        assertEquals(false, result["explicit"]!!.jsonPrimitive.content.toBoolean())
    }

    @Test
    fun `reader text lands on the chapter a target names`() = runTest {
        val response = session().call("reader.text", """{"book": "book-1", "chapterIndex": 1}""")

        assertTrue(response.ok, response.error?.message)
        val result = response.result!!.jsonObject
        assertTrue(result["text"]!!.jsonPrimitive.content.contains("Delta"), "$result / pages=" + book.chapters.map { it.plainText })
    }

    @Test
    fun `reader progress answers where a target is without a surface`() = runTest {
        val stored = bookItem().copy(lastPageIndex = 0)
        val response = session(books = listOf(stored))
            .call("reader.progress", """{"book": "book-1", "chapterIndex": 1}""")

        assertTrue(response.ok, response.error?.message)
        val result = response.result!!.jsonObject
        assertEquals(true, result["explicit"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(1, result["chapterIndex"]!!.jsonPrimitive.int)
        assertTrue(result.containsKey("locator"), result.toString())
        // Reading must never move the stored position.
        assertEquals(0, stored.lastPageIndex)
    }

    @Test
    fun `reader text refuses a chapter the book does not have`() = runTest {
        val response = session().call("reader.text", """{"book": "book-1", "chapterIndex": 9}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.InvalidArgument, response.error?.code)
        assertEquals("chapterIndex", response.error?.field)
    }

    @Test
    fun `reader search finds a passage and names where it is`() = runTest {
        val response = session().call("reader.search", """{"book": "book-1", "query": "epsilon"}""")

        assertTrue(response.ok, response.error?.message)
        val result = response.result!!.jsonObject
        assertEquals(1, result["matchCount"]!!.jsonPrimitive.int)
        val match = result["matches"]!!.jsonArray.single().jsonObject
        assertEquals(1, match["chapterIndex"]!!.jsonPrimitive.int)
    }

    @Test
    fun `reader search needs a query`() = runTest {
        val response = session().call("reader.search", """{"book": "book-1", "query": "  "}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.InvalidArgument, response.error?.code)
    }

    @Test
    fun `a pdf book is not read by the text engine`() = runTest {
        val pdf = bookItem(type = FileType.PDF)
        val response = session(books = listOf(pdf)).call("reader.text", """{"book": "book-1"}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.Unsupported, response.error?.code)
    }

    // ---- annotations -----------------------------------------------------------------

    @Test
    fun `a highlight is written into the book entry with its note`() = runTest {
        val store = InMemoryAgentSnapshotStore(SharedLibrarySnapshot(books = listOf(bookItem())))
        val current = AgentSession(store = store, platform = ReaderPlatform.DESKTOP, books = AgentBookResolver { _, _ -> book })

        val response = current.call(
            "highlights.add",
            """{"book": "book-1", "text": "Delta", "note": "opening line"}""",
        )

        assertTrue(response.ok, response.error?.message)
        assertTrue(response.changed)
        val saved = store.savedSnapshots.single().books.single().readerHighlights.single()
        assertEquals("Delta", saved.text)
        assertEquals("opening line", saved.note)
        assertEquals(1, saved.chapterIndex)
    }

    @Test
    fun `a highlight stores the chapter-relative range so it survives a relayout`() = runTest {
        val store = InMemoryAgentSnapshotStore(SharedLibrarySnapshot(books = listOf(bookItem())))
        val current = AgentSession(
            store = store,
            platform = ReaderPlatform.DESKTOP,
            books = AgentBookResolver { _, _ -> book },
        )

        val response = current.call("highlights.add", """{"book": "book-1", "text": "epsilon"}""")

        assertTrue(response.ok, response.error?.message)
        val highlight = (store.savedSnapshots.last().books.single()).readerHighlights.single()
        assertEquals(1, highlight.chapterIndex)
        assertEquals("ch1.xhtml", highlight.locator.href)
        assertEquals("Delta epsilon zeta.".indexOf("epsilon"), highlight.locator.startOffset)
    }

    @Test
    fun `a quote that is not in the book is refused rather than stored`() = runTest {
        val response = session().call("highlights.add", """{"book": "book-1", "text": "not in this book"}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.NotFound, response.error?.code)
    }

    @Test
    fun `notes list returns the note with its passage`() = runTest {
        val store = InMemoryAgentSnapshotStore(SharedLibrarySnapshot(books = listOf(bookItem())))
        val current = AgentSession(store = store, platform = ReaderPlatform.DESKTOP, books = AgentBookResolver { _, _ -> book })
        current.call("highlights.add", """{"book": "book-1", "text": "Alpha", "note": "first word"}""")

        val notes = current.call("notes.list", """{"book": "book-1"}""")

        assertTrue(notes.ok, notes.error?.message)
        val note = notes.result!!.jsonObject["notes"]!!.jsonArray.single().jsonObject
        assertEquals("first word", note["note"]!!.jsonPrimitive.content)
        assertEquals("Alpha", note["quote"]!!.jsonPrimitive.content)
    }

    @Test
    fun `bookmarking the same page twice keeps one bookmark`() = runTest {
        val store = InMemoryAgentSnapshotStore(SharedLibrarySnapshot(books = listOf(bookItem())))
        val current = AgentSession(store = store, platform = ReaderPlatform.DESKTOP, books = AgentBookResolver { _, _ -> book })

        val first = current.call("bookmarks.add", """{"book": "book-1", "label": "here"}""")
        val second = current.call("bookmarks.add", """{"book": "book-1"}""")

        assertTrue(first.ok, first.error?.message)
        assertTrue(second.ok, second.error?.message)
        assertEquals(true, first.result!!.jsonObject["created"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(false, second.result!!.jsonObject["created"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(1, store.savedSnapshots.last().books.single().readerBookmarks.size)
    }

    @Test
    fun `removing a bookmark that does not exist is not found`() = runTest {
        val response = session().call("bookmarks.remove", """{"book": "book-1", "bookmarkId": "nope"}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.NotFound, response.error?.code)
    }

    @Test
    fun `exporting a book with no highlights explains what is missing`() = runTest {
        val response = session().call("annotations.export", """{"book": "book-1"}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.Conflict, response.error?.code)
    }

    // ---- selection of the book -------------------------------------------------------

    @Test
    fun `a book can be named by its title`() = runTest {
        val response = session().call("reader.toc", """{"book": "content"}""")

        assertTrue(response.ok, response.error?.message)
    }

    @Test
    fun `an unknown book is not found`() = runTest {
        val response = session().call("reader.toc", """{"book": "nothing"}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.NotFound, response.error?.code)
    }

    // ---- jobs and events -------------------------------------------------------------

    @Test
    fun `jobs are reported missing on a host that runs none`() = runTest {
        val response = session().call("jobs.list")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.Unsupported, response.error?.code)
    }

    @Test
    fun `jobs on a host without an app are unavailable before their arguments are read`() = runTest {
        val response = session().call("jobs.start", """{"kind": "opds.download", "args": {}}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.Unsupported, response.error?.code)
    }

    @Test
    fun `jobs start validates the kind's own arguments before starting anything`() = runTest {
        val jobs = FakeJobExecutor()
        val response = session(jobs = jobs).call("jobs.start", """{"kind": "opds.download", "args": {}}""")

        assertFalse(response.ok)
        assertEquals(AgentErrorCode.InvalidArgument, response.error?.code)
        assertEquals("catalog", response.error?.field)
        assertTrue(jobs.startedKinds.isEmpty())
    }

    @Test
    fun `jobs list and status read the host's job book`() = runTest {
        val jobs = FakeJobExecutor()
        val started = session(jobs = jobs).call(
            "jobs.start",
            """{"kind": "sync.cloud", "args": {}}""",
        )

        assertTrue(started.ok, started.error?.message)
        val jobId = started.result!!.jsonObject["job"]!!.jsonObject["id"]!!.jsonPrimitive.content
        val status = session(jobs = jobs).call("jobs.status", """{"jobId": "$jobId"}""")

        assertTrue(status.ok, status.error?.message)
        assertEquals(jobId, status.result!!.jsonObject["job"]!!.jsonObject["id"]!!.jsonPrimitive.content)
    }

    @Test
    fun `events tail returns what a host published, after the cursor`() = runTest {
        AgentEventBus.reset()
        AgentEventBus.publish(AgentEventType.ReaderOpened, agentEventData("bookId" to kotlinx.serialization.json.JsonPrimitive("book-1")))
        AgentEventBus.publish(AgentEventType.JobFinished, agentEventData("jobId" to kotlinx.serialization.json.JsonPrimitive("job-1")))

        val response = session().call("events.tail")

        assertTrue(response.ok, response.error?.message)
        val events = response.result!!.jsonObject["events"]!!.jsonArray
        assertEquals(2, events.size)
        assertEquals(AgentEventType.ReaderOpened.wireName, events[0].jsonObject["type"]!!.jsonPrimitive.content)
        AgentEventBus.reset()
    }

    @Test
    fun `events tail can filter by type and refuses a type that does not exist`() = runTest {
        AgentEventBus.reset()
        AgentEventBus.publish(AgentEventType.JobFinished)

        val filtered = session().call("events.tail", """{"types": ["job.finished"]}""")
        assertTrue(filtered.ok, filtered.error?.message)
        assertEquals(1, filtered.result!!.jsonObject["events"]!!.jsonArray.size)

        val unknown = session().call("events.tail", """{"types": ["not.an.event"]}""")
        assertFalse(unknown.ok)
        assertEquals(AgentErrorCode.InvalidArgument, unknown.error?.code)
        AgentEventBus.reset()
    }

    @Test
    fun `events wait reports a timeout rather than hanging when nothing happens`() = runTest {
        AgentEventBus.reset()
        val response = session().call("events.wait", """{"timeoutMs": 0}""")

        assertTrue(response.ok, response.error?.message)
        assertEquals(true, response.result!!.jsonObject["timedOut"]!!.jsonPrimitive.content.toBoolean())
    }
}

/** A host that runs jobs, for the ops that only need one to exist. */
private class FakeJobExecutor : AgentJobExecutor {

    val startedKinds = mutableListOf<String>()
    private val jobs = mutableListOf<AgentJob>()
    private var sequence = 0L

    override fun canStart(kind: String): Boolean = true

    override fun start(kind: String, args: JsonObject): AgentJob {
        sequence += 1
        startedKinds += kind
        val job = AgentJob(
            id = "$kind-$sequence",
            kind = kind,
            source = AgentJobSources.Agent,
            label = kind,
            startedAtMillis = sequence,
            args = args,
        )
        job.running()
        jobs += job
        return job
    }

    override fun cancel(jobId: String) {
        jobs.firstOrNull { it.id == jobId }?.cancel("stopped") ?: throw AgentFailure.notFound("job", jobId)
    }

    override fun jobs(): List<AgentJob> = jobs.toList()
}
