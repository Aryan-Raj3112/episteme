package com.aryan.reader.shared.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.currentTimestamp
import com.aryan.reader.shared.SharedLibrarySnapshot
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class AgentBackup(
    val id: String,
    val reason: String,
    val savedAtMillis: Long,
)

/**
 * The persistence boundary. A host owns the storage: desktop and iOS persist the shared
 * snapshot (a JSON file), and Android will do the same over its prefs and Room stores.
 * Saving must always be able to back up the previous state, so every agent change is
 * undoable.
 */
interface AgentSnapshotStore {

    suspend fun load(): SharedLibrarySnapshot

    /** Persists [snapshot]; implementations back up the previous state first. */
    suspend fun save(snapshot: SharedLibrarySnapshot, reason: String)

    /** Newest first. */
    suspend fun backups(limit: Int): List<AgentBackup>

    /** Restores a backup (the newest when [backupId] is null) without saving it. */
    suspend fun restoreBackup(backupId: String? = null): SharedLibrarySnapshot
}

/** In-memory store used by tests and by transports that only need a dry run. */
class InMemoryAgentSnapshotStore(
    initial: SharedLibrarySnapshot = SharedLibrarySnapshot(),
) : AgentSnapshotStore {

    private var snapshot: SharedLibrarySnapshot = initial
    private val storedBackups = mutableListOf<Pair<AgentBackup, SharedLibrarySnapshot>>()
    private var nextId = 0L

    val savedSnapshots: MutableList<SharedLibrarySnapshot> = mutableListOf()

    override suspend fun load(): SharedLibrarySnapshot = snapshot

    override suspend fun save(snapshot: SharedLibrarySnapshot, reason: String) {
        val previous = this.snapshot
        nextId += 1
        storedBackups.add(
            0,
            AgentBackup(id = "backup-$nextId", reason = reason, savedAtMillis = nextId) to previous,
        )
        this.snapshot = snapshot
        savedSnapshots += snapshot
    }

    override suspend fun backups(limit: Int): List<AgentBackup> =
        storedBackups.take(limit.coerceIn(1, 100)).map { it.first }

    override suspend fun restoreBackup(backupId: String?): SharedLibrarySnapshot {
        val entry = if (backupId == null) {
            storedBackups.firstOrNull()
        } else {
            storedBackups.firstOrNull { it.first.id == backupId }
        } ?: throw AgentFailure.notFound("backup", backupId ?: "newest")
        return entry.second
    }
}

data class AgentAuditEntry(
    val atMillis: Long,
    val op: String,
    val ok: Boolean,
    val changed: Boolean,
    val durationMillis: Long,
    val errorCode: String? = null,
)

/** Where a host records what agents did; a no-op by default. */
interface AgentAuditSink {
    fun record(entry: AgentAuditEntry)

    companion object {
        val None: AgentAuditSink = object : AgentAuditSink {
            override fun record(entry: AgentAuditEntry) = Unit
        }
    }
}

/**
 * The one place commands run: parse, validate, guard, execute, save once, audit. A batch
 * threads a single snapshot through every op, so a failing op leaves the library exactly
 * as it was.
 *
 * [reader] is the host's reading surface and [jobs] its long-running work. Both default to
 * "this host has none", which is the truth for the offline library-file path; the ops that
 * need them report `unsupported` there instead of pretending.
 */
class AgentSession(
    private val store: AgentSnapshotStore,
    val platform: ReaderPlatform,
    private val appVersion: String? = null,
    private val audit: AgentAuditSink = AgentAuditSink.None,
    private val mutationsEnabled: Boolean = true,
    private val nowMillis: () -> Long = { currentTimestamp() },
    private val reader: AgentReaderHost = HeadlessAgentReaderHost,
    private val books: AgentBookResolver = AgentBookResolver.Unavailable,
    private val jobs: AgentJobExecutor? = null,
    private val ui: AgentUiSurface? = null,
    private val opds: AgentOpdsHost? = null,
) {

    suspend fun dispatch(request: AgentRequest): AgentResponse {
        val startedAt = nowMillis()
        var spec: AgentCommandSpec? = null
        return try {
            spec = AgentCatalog.require(request.op)
            requirePlatform(spec)
            requireMutationAllowed(spec)
            val snapshot = store.load()
            spec.requireAvailable(context(snapshot))
            val outcome = spec.execute(context(snapshot), AgentArguments(request.args, spec.args))
            val next = outcome.snapshot
            val changed = next != null && next != snapshot
            if (changed && !request.dryRun) {
                store.save(next, "agent:${request.op}")
            }
            val response = AgentResponse.success(
                id = request.id,
                result = outcome.result,
                changed = changed,
                dryRun = request.dryRun && changed,
                extra = outcome.extra,
            )
            recordAudit(request.op, response = response, startedAt = startedAt)
            response
        } catch (failure: AgentFailure) {
            val response = AgentResponse.failure(request.id, failure)
            recordAudit(request.op, response = response, startedAt = startedAt)
            response
        } catch (error: Throwable) {
            // An unexpected throw is a bug in this app, and "stack size 4108KB" tells nobody
            // where it happened. The log keeps the first frames, which is where the loop is.
            AgentLog.e(
                tag = "agent",
                message = "\"${request.op}\" failed while running: ${error::class.java.simpleName}",
                error = error.stackTraceToString(),
            )
            val failure = AgentFailure(
                code = AgentErrorCode.Internal,
                message = "The op failed: ${error.message ?: "unknown error"}",
            )
            val response = AgentResponse.failure(request.id, failure)
            recordAudit(spec?.id ?: request.op, response = response, startedAt = startedAt)
            response
        }
    }

    /**
     * Runs [ops] in order. Atomic (the default) applies them to one snapshot and saves
     * once: any failure leaves storage untouched and the remaining ops unrun.
     */
    suspend fun dispatchBatch(
        id: String?,
        ops: List<AgentRequest>,
        atomic: Boolean = true,
    ): JsonObject {
        if (ops.isEmpty()) {
            throw AgentFailure.invalidArgument("ops", "at least one op")
        }
        if (!atomic) {
            val results = ops.map { dispatch(it).toJson() }
            return buildJsonObject {
                put("v", AgentProtocolVersion)
                id?.let { put("id", it) }
                put("atomic", false)
                put("results", JsonArray(results))
            }
        }

        val startedAt = nowMillis()
        val snapshot = store.load()
        var current = snapshot
        var failure: AgentFailure? = null
        val results = mutableListOf<JsonElement>()
        for (op in ops) {
            if (failure != null) {
                results += buildJsonObject {
                    op.id?.let { put("id", it) }
                    put("ok", false)
                    put("skipped", true)
                }
                continue
            }
            try {
                val spec = AgentCatalog.require(op.op)
                requirePlatform(spec)
                requireMutationAllowed(spec)
                val batchContext = context(current)
                spec.requireAvailable(batchContext)
                val outcome = spec.execute(batchContext, AgentArguments(op.args, spec.args))
                outcome.snapshot?.let { current = it }
                results += AgentResponse.success(op.id, outcome.result, extra = outcome.extra).toJson()
            } catch (opFailure: AgentFailure) {
                failure = opFailure
                results += AgentResponse.failure(op.id, opFailure).toJson()
            } catch (error: Throwable) {
                val wrapped = AgentFailure(
                    code = AgentErrorCode.Internal,
                    message = "The op failed: ${error.message ?: "unknown error"}",
                )
                failure = wrapped
                results += AgentResponse.failure(op.id, wrapped).toJson()
            }
        }
        val changed = current != snapshot
        if (changed && failure == null) {
            store.save(current, "agent:batch")
        }
        recordAudit(
            op = "batch",
            response = AgentResponse(
                ok = failure == null,
                error = failure?.let { AgentError.from(it) },
                changed = changed && failure == null,
            ),
            startedAt = startedAt,
        )
        return buildJsonObject {
            put("v", AgentProtocolVersion)
            id?.let { put("id", it) }
            put("atomic", true)
            put("ok", failure == null)
            put("saved", changed && failure == null)
            put("results", JsonArray(results))
            failure?.let { put("error", AgentError.from(it).toJson()) }
        }
    }

    fun capabilities(): JsonObject = AgentCatalog.capabilitiesJson(platform = platform)

    private fun context(snapshot: SharedLibrarySnapshot): AgentContext = AgentContext(
        snapshot = snapshot,
        platform = platform,
        store = store,
        nowMillis = nowMillis,
        appVersion = appVersion,
        reader = reader,
        books = books,
        jobs = jobs,
        ui = ui,
        opds = opds,
    )

    private fun requirePlatform(spec: AgentCommandSpec) {
        if (platform !in spec.platforms) {
            throw AgentFailure(
                code = AgentErrorCode.UnsupportedOnPlatform,
                message = "\"${spec.id}\" is not available on $platform.",
            )
        }
    }

    private fun requireMutationAllowed(spec: AgentCommandSpec) {
        if (spec.mutating && !mutationsEnabled) {
            throw AgentFailure.disabled(
                "This build only allows read-only agent ops; \"${spec.id}\" changes state.",
            )
        }
    }

    /**
     * A change the agent made itself, so anything following `events` sees it next to the
     * person's own edits. Only annotations need this: they live in the book, not in
     * `state.patch`, so no other event reports them.
     */
    private fun publishAnnotationChange(op: String) {
        val type = when (op.substringBefore('.')) {
            "bookmarks" -> AgentEventType.BookmarkChanged
            "highlights" -> AgentEventType.HighlightChanged
            else -> return
        }
        AgentEventBus.publish(type, buildJsonObject { put("op", op); put("source", "agent") })
    }

    private fun recordAudit(op: String, response: AgentResponse, startedAt: Long) {
        val finishedAt = nowMillis()
        if (response.ok && response.changed) publishAnnotationChange(op)
        audit.record(
            AgentAuditEntry(
                atMillis = finishedAt,
                op = op,
                ok = response.ok,
                changed = response.changed,
                durationMillis = (finishedAt - startedAt).coerceAtLeast(0L),
                errorCode = response.error?.code,
            ),
        )
    }
}
