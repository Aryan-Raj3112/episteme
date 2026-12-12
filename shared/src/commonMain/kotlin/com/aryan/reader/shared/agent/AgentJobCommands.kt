package com.aryan.reader.shared.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Work that outlives the request: imports, downloads, folder and cloud sync, reading aloud.
 *
 * `jobs.start` only validates and hands the request to the host, which owns the running work;
 * the job id comes back at once and the work itself is watched with `jobs.status`. A dry run
 * reports what would happen and starts nothing.
 */
object AgentJobCommands {

    val specs: List<AgentCommandSpec> = listOf(
        AgentCommandSpec(
            id = "jobs.start",
            summary = "Start a job by kind and arguments; returns its id at once.",
            domain = "jobs",
            aspect = AgentOpAspect.WORK,
            mutating = false,
            available = { context -> context.requireJobs("jobs.start") },
            args = listOf(
                AgentArg(
                    name = "kind",
                    kind = AgentValueKind.STRING,
                    summary = "Job kind, from capabilities.",
                    required = true,
                ),
                AgentArg(
                    name = "args",
                    kind = AgentValueKind.JSON,
                    summary = "The job's arguments, as its kind declares.",
                ),
            ),
        ) { context, arguments ->
            val kind = arguments.requireString("kind").trim()
            val spec = AgentJobKinds.find(kind)
                ?: throw AgentFailure.notFound(
                    "job kind",
                    "$kind (known: ${AgentJobKinds.specs.joinToString(", ") { it.kind }})",
                )
            val jobArguments = arguments.objectOrNull("args") ?: JsonObject(emptyMap())
            AgentArguments(jobArguments, spec.args)
            val executor = context.requireJobs("jobs.start")
            if (!executor.canStart(spec.kind)) {
                throw AgentFailure.conflict(
                    "This host cannot start \"${spec.kind}\" right now (see capabilities).",
                    field = "kind",
                )
            }
            val job = executor.start(spec.kind, jobArguments)
            AgentOutcome(
                result = buildJsonObject {
                    put("started", !job.isFinished)
                    put("job", job.toJson())
                    put("kind", spec.toJson())
                },
            )
        },
        AgentCommandSpec(
            id = "jobs.status",
            summary = "One job: its state, stage, progress, and result.",
            domain = "jobs",
            aspect = AgentOpAspect.WORK,
            mutating = false,
            available = { context -> context.requireJobs("jobs.status") },
            args = listOf(AgentArg("jobId", AgentValueKind.STRING, "Job id.", required = true)),
        ) { context, arguments ->
            val jobId = arguments.requireString("jobId")
            val executor = context.requireJobs("jobs.status")
            val job = executor.jobs().firstOrNull { it.id == jobId }
                ?: throw AgentFailure.notFound("job", jobId)
            AgentOutcome(result = buildJsonObject { put("job", job.toJson()) })
        },
        AgentCommandSpec(
            id = "jobs.list",
            summary = "Recent jobs, newest first, optionally by state.",
            domain = "jobs",
            aspect = AgentOpAspect.WORK,
            mutating = false,
            available = { context -> context.requireJobs("jobs.list") },
            args = listOf(
                AgentArg("limit", AgentValueKind.INT, "How many jobs to return.", minimum = 1.0, maximum = 100.0),
                AgentArg(
                    name = "status",
                    kind = AgentValueKind.ENUM,
                    summary = "Only jobs in this state.",
                    values = AgentJobStatus.entries.map { it.wireName },
                ),
            ),
        ) { context, arguments ->
            val executor = context.requireJobs("jobs.list")
            val status = arguments.string("status")?.trim()?.lowercase()
            val jobs = executor.jobs().filter { status == null || it.status == status }
            AgentOutcome(
                result = buildJsonObject {
                    put("jobs", JsonArray(jobs.take(arguments.int("limit", 20)).map { it.toJson() }))
                    put("total", jobs.size)
                    put("active", jobs.count { !it.isFinished })
                },
            )
        },
        AgentCommandSpec(
            id = "jobs.cancel",
            summary = "Stop a job; work already done is left as the host cleans it up.",
            domain = "jobs",
            aspect = AgentOpAspect.WORK,
            mutating = false,
            available = { context -> context.requireJobs("jobs.cancel") },
            args = listOf(AgentArg("jobId", AgentValueKind.STRING, "Job id.", required = true)),
        ) { context, arguments ->
            val jobId = arguments.requireString("jobId")
            val executor = context.requireJobs("jobs.cancel")
            executor.cancel(jobId)
            AgentOutcome(
                result = buildJsonObject {
                    put("cancelled", true)
                    executor.jobs().firstOrNull { it.id == jobId }?.let { put("job", it.toJson()) }
                },
            )
        },
        AgentCommandSpec(
            id = "events.tail",
            summary = "What happened since a cursor: pages turned, books opened, jobs finished.",
            domain = "events",
            aspect = AgentOpAspect.EVENTS,
            mutating = false,
            args = listOf(
                AgentArg(
                    name = "cursor",
                    kind = AgentValueKind.INT,
                    summary = "Sequence to read after; omit to start from the beginning of the buffer.",
                    minimum = 0.0,
                ),
                AgentArg("limit", AgentValueKind.INT, "How many events to return.", minimum = 1.0, maximum = 200.0),
                AgentArg(
                    name = "types",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Only these event types.",
                ),
            ),
        ) { _, arguments ->
            val types = arguments.stringList("types").takeIf { it.isNotEmpty() }
                ?.let { AgentEventType.requireWireNames(it) }
            AgentOutcome(
                result = AgentEventBus.tail(
                    cursor = arguments.long("cursor", 0L),
                    limit = arguments.int("limit", 50),
                    types = types,
                ),
            )
        },
        AgentCommandSpec(
            id = "events.wait",
            summary = "Block until something happens (or the timeout passes), then return it.",
            domain = "events",
            aspect = AgentOpAspect.EVENTS,
            mutating = false,
            args = listOf(
                AgentArg(
                    name = "cursor",
                    kind = AgentValueKind.INT,
                    summary = "Sequence to wait after; the cursor returned by the last call.",
                    minimum = 0.0,
                ),
                AgentArg(
                    name = "timeoutMs",
                    kind = AgentValueKind.INT,
                    summary = "How long to wait, in milliseconds (default 10s).",
                    minimum = 0.0,
                    maximum = 30_000.0,
                ),
                AgentArg(
                    name = "types",
                    kind = AgentValueKind.STRING_LIST,
                    summary = "Only wait for these event types.",
                ),
            ),
        ) { _, arguments ->
            val types = arguments.stringList("types").takeIf { it.isNotEmpty() }
                ?.let { AgentEventType.requireWireNames(it) }
            AgentOutcome(
                result = AgentEventBus.wait(
                    cursor = arguments.long("cursor", 0L),
                    timeoutMillis = arguments.int("timeoutMs", 10_000).toLong(),
                    types = types,
                ),
            )
        },
    )
}

/** A host without job runners says so: a job outlives the request that started it. */
internal fun AgentContext.requireJobs(op: String): AgentJobExecutor = jobs
    ?: throw AgentFailure.headless("\"$op\" starts or watches work, and this host runs none.")
