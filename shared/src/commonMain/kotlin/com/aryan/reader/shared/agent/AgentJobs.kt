package com.aryan.reader.shared.agent

import com.aryan.reader.shared.currentTimestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The long-running work an agent starts (an import, a download, a sync, reading aloud) and
 * watches. A job outlives the request that started it, so only a host with the app running
 * can start one; the offline library-file path reports `unsupported` and starts nothing.
 */
interface AgentJobExecutor {

    /**
     * Whether this host can start [kind] right now. Work is started and owned by the host,
     * through `jobs.start` or directly by the op that represents it; either way the job
     * ends up in the same listing.
     */
    fun canStart(kind: String): Boolean

    /** Starts [kind] with validated [args]; the returned job is already in the listing. */
    fun start(kind: String, args: JsonObject): AgentJob

    /** Asks a job to stop; stopping is cooperative, so it may briefly still read `running`. */
    fun cancel(jobId: String)

    /** Every known job, newest first. */
    fun jobs(): List<AgentJob>
}

/** One unit of work. The executor updates it as it runs; readers only sample it. */
class AgentJob(
    val id: String,
    val kind: String,
    /** Who started it: "agent", or the host that runs it. */
    val source: String,
    val label: String,
    val startedAtMillis: Long,
    val args: JsonObject = JsonObject(emptyMap()),
) {

    @Volatile
    private var state: String = AgentJobStatus.QUEUED.wireName

    @Volatile
    private var stage: String? = null

    @Volatile
    private var progressFraction: Float? = null

    @Volatile
    private var message: String? = null

    @Volatile
    private var result: JsonElement? = null

    @Volatile
    private var error: AgentJobError? = null

    @Volatile
    private var finishedAtMillis: Long? = null

    @Volatile
    private var cancellationRequestedAtMillis: Long? = null

    val status: String get() = state

    val isFinished: Boolean get() = state in AgentJobStatus.FinishedWireNames

    val cancellationRequestedAt: Long? get() = cancellationRequestedAtMillis

    fun running(stageLabel: String? = null, detail: String? = null) = apply(
        status = AgentJobStatus.RUNNING,
        stage = stageLabel,
        message = detail ?: message,
    )

    fun progress(stageLabel: String?, fraction: Float?, detail: String? = null) = apply(
        status = AgentJobStatus.RUNNING,
        stage = stageLabel,
        progressFraction = fraction?.coerceIn(0f, 1f),
        message = detail ?: message,
    )

    fun succeed(result: JsonElement? = null, detail: String? = null) = apply(
        status = AgentJobStatus.SUCCEEDED,
        progressFraction = 1f,
        message = detail,
        result = result,
    )

    fun fail(reason: String, code: String? = null, field: String? = null) = apply(
        status = AgentJobStatus.FAILED,
        error = AgentJobError(code = code, message = reason, field = field),
    )

    fun cancel(detail: String? = null) = apply(status = AgentJobStatus.CANCELLED, message = detail)

    /** Records the request; the worker stops cooperatively and settles the job itself. */
    fun requestCancellation(atMillis: Long) {
        if (isFinished || cancellationRequestedAtMillis != null) return
        cancellationRequestedAtMillis = atMillis
    }

    fun toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("kind", kind)
        put("source", source)
        put("label", label)
        put("status", state)
        stage?.let { put("stage", it) }
        progressFraction?.let { put("progress", it) }
        message?.let { put("message", it) }
        put("startedAt", startedAtMillis)
        finishedAtMillis?.let { put("finishedAt", it) }
        cancellationRequestedAtMillis?.let { put("cancelRequestedAt", it) }
        error?.let { put("error", it.toJson()) }
        result?.let { put("result", it) }
        if (args.isNotEmpty()) put("args", args)
    }

    private fun apply(
        status: AgentJobStatus,
        stage: String? = this.stage,
        progressFraction: Float? = this.progressFraction,
        message: String? = this.message,
        result: JsonElement? = this.result,
        error: AgentJobError? = this.error,
    ) {
        state = status.wireName
        this.stage = stage
        this.progressFraction = progressFraction
        this.message = message
        this.result = result
        this.error = error
        if (status.wireName in AgentJobStatus.FinishedWireNames && finishedAtMillis == null) {
            finishedAtMillis = currentTimestamp()
        }
    }
}

data class AgentJobError(
    val code: String?,
    val message: String,
    val field: String? = null,
) {

    fun toJson(): JsonObject = buildJsonObject {
        code?.let { put("code", it) }
        put("message", message)
        field?.let { put("field", it) }
    }
}

/** The job states an agent can see; the same words everywhere an agent reads them. */
enum class AgentJobStatus(val wireName: String) {
    QUEUED("queued"),
    RUNNING("running"),
    SUCCEEDED("succeeded"),
    FAILED("failed"),
    CANCELLED("cancelled");

    companion object {
        val FinishedWireNames: Set<String> = setOf(SUCCEEDED.wireName, FAILED.wireName, CANCELLED.wireName)
    }
}

/**
 * One kind of work a host can run: declared once with its arguments (so `jobs.start` can
 * validate them and `capabilities` can describe them), and given a runtime by the host.
 */
class AgentJobSpec(
    val kind: String,
    val summary: String,
    /** The ops that start it, e.g. `library.import`; used to name it in listings. */
    val startedBy: String,
    /** Where its arguments are documented; the same declarations `jobs.start` validates against. */
    val args: List<AgentArg> = emptyList(),
) {

    fun toJson(): JsonObject = buildJsonObject {
        put("kind", kind)
        put("summary", summary)
        put("startedBy", startedBy)
        if (args.isNotEmpty()) {
            put("args", JsonArray(args.map { it.toJson() }))
        }
    }
}

/**
 * The job book: starts work, hands out ids, lists, cancels, and forgets old jobs.
 *
 * A job is a coroutine the host launched through [runJob], so `jobs.cancel` always has
 * something to cancel: cancellation unwinds into the host's own cleanup, which is where a
 * half-finished import or download is removed.
 */
class AgentJobBook(
    private val scope: CoroutineScope,
    /**
     * Whether [kind] can start now; hosts answer from their own state (signed in, networked, …).
     * Renamed away from `canStart`: a property of that name is shadowed by the override below
     * inside the class body, so calling it there would call itself until the stack ran out.
     */
    private val canStartNow: (String) -> Boolean,
    /** Hands a validated request to the host, which launches it and returns the job. */
    private val starter: (kind: String, args: JsonObject, book: AgentJobBook) -> AgentJob,
    private val nowMillis: () -> Long = { currentTimestamp() },
) : AgentJobExecutor {

    private val entries = LinkedHashMap<String, AgentJob>()
    private val coroutines = mutableMapOf<String, Job>()
    private var sequence = 0L

    override fun canStart(kind: String): Boolean = canStartNow(kind.trim())

    override fun start(kind: String, args: JsonObject): AgentJob = starter(kind.trim(), args, this)

    /** A job the host narrates itself (an import the person started, a reader opening). */
    fun create(kind: String, source: String, label: String, args: JsonObject = JsonObject(emptyMap())): AgentJob {
        val startedAt = nowMillis()
        val job: AgentJob
        synchronized(entries) {
            sequence += 1
            job = AgentJob(
                id = "$kind-$startedAt-$sequence",
                kind = kind,
                source = source,
                label = label,
                startedAtMillis = startedAt,
                args = args,
            )
            entries[job.id] = job
        }
        return job
    }

    /**
     * Runs [block] as a job. The block settles the job itself when it has a result worth
     * reporting; otherwise a clean return means success.
     */
    fun runJob(
        kind: String,
        source: String,
        label: String,
        args: JsonObject = JsonObject(emptyMap()),
        block: suspend (AgentJob) -> Unit,
    ): AgentJob {
        val job = create(kind = kind, source = source, label = label, args = args)
        job.running()
        val coroutine = scope.launch {
            try {
                block(job)
                if (!job.isFinished) job.succeed(detail = "Done.")
            } catch (error: CancellationException) {
                if (!job.isFinished) job.cancel("Stopped.")
                throw error
            } catch (failure: AgentFailure) {
                if (!job.isFinished) job.fail(failure.message ?: failure.code, code = failure.code, field = failure.field)
            } catch (error: Throwable) {
                if (!job.isFinished) job.fail(error.message ?: "The job failed.", code = AgentErrorCode.Internal)
            } finally {
                settle(job)
            }
        }
        synchronized(coroutines) { coroutines[job.id] = coroutine }
        coroutine.invokeOnCompletion {
            synchronized(coroutines) { if (coroutines[job.id] === coroutine) coroutines.remove(job.id) }
        }
        return job
    }

    /**
     * Records a job whose work runs somewhere this book does not own — the app's own scope, a
     * WorkManager queue — so a listing can still show it and `jobs.status` can report it.
     *
     * The caller must settle it ([AgentJob.succeed], [AgentJob.fail], [AgentJob.cancel]) and
     * call [reported] when it does, otherwise `jobs.wait` would never hear about it: that
     * publishes the finished event this book would have published had it run the block.
     */
    fun runInScope(
        kind: String,
        source: String,
        label: String,
        args: JsonObject = JsonObject(emptyMap()),
        /**
         * Whether [block] only starts the work. True for work the app runs on its own — a
         * scan, an import the screen picks up — and false when the work finished before
         * [block] returned, so a job that is done is not described as still going.
         */
        handedOff: Boolean = true,
        /** What the work produced, when it produced something an agent should see. */
        block: () -> JsonElement? = { null },
    ): AgentJob {
        val job = create(kind = kind, source = source, label = label, args = args)
        job.running()
        var produced: JsonElement? = null
        try {
            produced = block()
        } catch (failure: AgentFailure) {
            if (!job.isFinished) job.fail(failure.message ?: failure.code, code = failure.code, field = failure.field)
            settle(job)
            throw failure
        } catch (error: Throwable) {
            if (!job.isFinished) job.fail(error.message ?: "The job could not start.", code = AgentErrorCode.Internal)
            settle(job)
            throw error
        }
        // A job left `running` would never settle, so it settles here instead — and says
        // which of the two things happened: finished, or handed to the app to finish.
        if (!job.isFinished) {
            job.succeed(
                result = produced,
                detail = if (handedOff) {
                    "Started; the app finishes this on its own."
                } else {
                    "Done."
                },
            )
        }
        settle(job)
        return job
    }

    override fun cancel(jobId: String) {
        val job = synchronized(entries) { entries[jobId] } ?: throw AgentFailure.notFound("job", jobId)
        if (job.isFinished) {
            throw AgentFailure.conflict("\"$jobId\" already finished (${job.status}).", field = "jobId")
        }
        job.requestCancellation(nowMillis())
        synchronized(coroutines) { coroutines[job.id] }?.cancel()
    }

    override fun jobs(): List<AgentJob> = synchronized(entries) { entries.values.toList() }
        .sortedByDescending { it.startedAtMillis }

    fun find(jobId: String): AgentJob? = synchronized(entries) { entries[jobId] }

    /** Stops everything still running and forgets the listing; the host calls this as it goes away. */
    fun close() {
        val running = synchronized(coroutines) {
            coroutines.values.toList().also { coroutines.clear() }
        }
        running.forEach { it.cancel() }
        synchronized(entries) { entries.clear() }
    }

    private fun settle(job: AgentJob) {
        prune()
        if (!job.isFinished) return
        AgentEventBus.publish(
            type = AgentEventType.JobFinished,
            data = agentEventData(
                "jobId" to kotlinx.serialization.json.JsonPrimitive(job.id),
                "kind" to kotlinx.serialization.json.JsonPrimitive(job.kind),
                "status" to kotlinx.serialization.json.JsonPrimitive(job.status),
            ),
        )
    }

    /** An agent watches the recent past; the oldest finished jobs stop being listed. */
    private fun prune() {
        synchronized(entries) {
            val finished = entries.values.filter { it.isFinished }
            if (finished.size <= MaxFinishedJobs) return
            finished.sortedByDescending { it.startedAtMillis }
                .drop(MaxFinishedJobs)
                .forEach { entries.remove(it.id) }
        }
    }

    private companion object {
        const val MaxFinishedJobs = 100
    }
}

/** Who started a job, so a listing can say where the work came from. */
object AgentJobSources {
    const val Agent = "agent"
    const val Desktop = "desktop"
    const val Android = "android"
    const val Ios = "ios"
}

/** Jobs are host work; the shared catalogue describes them, each host supplies the runtime. */
object AgentJobKinds {

    private var registered: List<AgentJobSpec> = emptyList()

    /** Called once by the catalogue owner with every job, started by any op. */
    fun register(specs: List<AgentJobSpec>) {
        registered = specs
    }

    val specs: List<AgentJobSpec> get() = registered

    fun find(kind: String): AgentJobSpec? = registered.firstOrNull { it.kind == kind.trim() }

    fun labelOf(kind: String): String = find(kind)?.summary ?: kind

    fun capabilitiesJson(): JsonArray = JsonArray(registered.map { it.toJson() })
}

/**
 * The jobs this catalogue knows, one entry per long-running thing a host can do. The kinds are
 * declared here so `jobs.start` validates arguments and `capabilities` describes them before
 * any host is involved; the work itself belongs to the host.
 */
object AgentJobCatalog {

    const val Import = "import"
    const val OpdsDownload = "opds.download"
    const val FolderSync = "sync.folder"
    const val CloudSync = "sync.cloud"
    const val Tts = "tts.read"

    val specs: List<AgentJobSpec> = listOf(
        AgentJobSpec(
            kind = Import,
            summary = "Import book files into the library.",
            startedBy = "library.import",
            args = listOf(
                AgentArg(
                    name = "paths",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Files or folders to import.",
                    required = true,
                ),
                AgentArg(
                    name = "copyIntoLibrary",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Copy files next to the library instead of reading them where they are.",
                ),
            ),
        ),
        AgentJobSpec(
            kind = OpdsDownload,
            summary = "Download a book from an OPDS catalog.",
            startedBy = "opds.download",
            args = listOf(
                AgentArg("catalog", AgentValueKind.STRING, "Catalog id, from opds.catalogs.", required = true),
                AgentArg("url", AgentValueKind.STRING, "The acquisition link to download.", required = true),
                AgentArg("title", AgentValueKind.STRING, "The book's title, as the feed named it."),
            ),
        ),
        AgentJobSpec(
            kind = FolderSync,
            summary = "Scan folders into the library and pick up changes.",
            startedBy = "sync.folder",
            args = listOf(
                AgentArg("folders", AgentValueKind.STRING_LIST, "Folders to scan; omit for the configured ones."),
                AgentArg(
                    name = "metadataOnly",
                    kind = AgentValueKind.BOOLEAN,
                    summary = "Refresh metadata without re-reading file contents.",
                ),
            ),
        ),
        AgentJobSpec(
            kind = CloudSync,
            summary = "Sync the library with the signed-in cloud account.",
            startedBy = "sync.cloud",
        ),
        AgentJobSpec(
            kind = Tts,
            summary = "Read a book aloud from where the reader is.",
            startedBy = "reader.readAloud",
            args = listOf(
                AgentArg("readerId", AgentValueKind.STRING, "Reader to read from, from reader.state."),
                AgentArg(
                    name = "scope",
                    kind = AgentValueKind.ENUM,
                    summary = "How much to read.",
                    values = listOf("page", "chapter"),
                ),
            ),
        ),
    )
}
