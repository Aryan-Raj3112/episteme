package com.aryan.reader.desktop.agent

import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.agent.AgentAuditEntry
import com.aryan.reader.shared.agent.AgentAuditSink
import com.aryan.reader.shared.agent.AgentBookResolver
import com.aryan.reader.shared.agent.AgentJobExecutor
import com.aryan.reader.shared.agent.AgentReaderHost
import com.aryan.reader.shared.agent.HeadlessAgentReaderHost
import com.aryan.reader.shared.agent.AgentEndpoint
import com.aryan.reader.shared.agent.AgentSession
import com.aryan.reader.shared.agent.SharedJvmAgentDiscovery
import com.aryan.reader.shared.agent.SharedJvmAgentLock
import com.aryan.reader.shared.agent.SharedJvmAgentServer
import java.io.File
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** JSON lines, rotated once at a megabyte, so an agent's trail never grows without bound. */
internal class DesktopAgentAuditLog(
    private val file: File = DesktopAgentPaths.auditFile(),
) : AgentAuditSink {

    override fun record(entry: AgentAuditEntry) {
        runCatching {
            file.parentFile?.mkdirs()
            if (file.length() > MaxAuditBytes) {
                val rotated = File(file.parentFile, "${file.name}.1")
                rotated.delete()
                file.renameTo(rotated)
            }
            val line = buildJsonObject {
                put("at", entry.atMillis)
                put("op", entry.op)
                put("ok", entry.ok)
                put("changed", entry.changed)
                put("durationMs", entry.durationMillis)
                entry.errorCode?.let { put("error", it) }
            }.toString()
            file.appendText(line + "\n")
        }
    }

    private companion object {
        const val MaxAuditBytes = 1_000_000L
    }
}

/**
 * The desktop agent host: the one place the app and the loopback transport meet.
 *
 * The composition installs the live snapshot provider and the writer; the transport serves
 * requests only while the runtime is started. The app holds the library lock for its whole
 * lifetime, so an offline CLI can never race the app's own saves.
 */
internal object DesktopAgentRuntime {

    private val monitor = Any()

    @Volatile
    private var store: DesktopAgentStore? = null

    @Volatile
    private var session: AgentSession? = null

    @Volatile
    private var server: SharedJvmAgentServer? = null

    @Volatile
    private var installed: Boolean = false

    private var lock: SharedJvmAgentLock? = null

    @Volatile
    var lastError: String? = null
        private set

    val isInstalled: Boolean get() = installed

    val isRunning: Boolean get() = server?.isRunning == true

    val token: String? get() = readToken()

    fun install(
        snapshot: () -> SharedLibrarySnapshot,
        apply: (SharedLibrarySnapshot) -> Unit,
        appVersion: String?,
        reader: AgentReaderHost = HeadlessAgentReaderHost,
        books: AgentBookResolver = AgentBookResolver.Unavailable,
        jobs: AgentJobExecutor? = null,
    ) {
        synchronized(monitor) {
            // Compose state is owned by the AWT event thread: every live read and write
            // hops there, so an agent request can never mutate the composition off-thread.
            val nextStore = DesktopAgentStore(
                liveSnapshot = { onAwtThread(snapshot) },
                applyToApp = { next -> onAwtThread { apply(next) } },
            )
            store = nextStore
            session = AgentSession(
                store = nextStore,
                platform = ReaderPlatform.DESKTOP,
                appVersion = appVersion,
                audit = DesktopAgentAuditLog(),
                mutationsEnabled = true,
                reader = reader,
                books = books,
                jobs = jobs,
            )
            installed = true
            if (lock == null) {
                lock = SharedJvmAgentLock(DesktopAgentPaths.lockFile()).also { it.tryAcquire() }
            }
        }
    }

    fun uninstall() {
        stop()
        synchronized(monitor) {
            installed = false
            session = null
            store = null
        }
    }

    fun start(): Result<Int> {
        if (!DesktopAgentAccess.isAvailable()) {
            return Result.failure(
                IllegalStateException("Agent access is available in debug builds only."),
            )
        }
        synchronized(monitor) {
            server?.let { running ->
                if (running.isRunning) return Result.success(running.boundPort)
            }
            val activeSession = session
                ?: return Result.failure(IllegalStateException("The agent host is not installed."))
            val token = readOrCreateToken()
            return runCatching {
                val nextServer = SharedJvmAgentServer(
                    session = activeSession,
                    token = token,
                )
                val port = nextServer.start()
                server = nextServer
                SharedJvmAgentDiscovery.write(
                    file = DesktopAgentPaths.discoveryFile(),
                    endpoint = AgentEndpoint(
                        port = port,
                        token = token,
                        pid = ProcessHandle.current().pid(),
                        startedAt = System.currentTimeMillis(),
                    ),
                )
                lastError = null
                port
            }.onFailure { error ->
                lastError = error.message ?: error::class.simpleName
                server = null
            }
        }
    }

    fun stop() {
        synchronized(monitor) {
            runCatching { server?.stop() }
            server = null
            SharedJvmAgentDiscovery.clear(DesktopAgentPaths.discoveryFile())
        }
    }

    private fun <T> onAwtThread(block: () -> T): T {
        if (javax.swing.SwingUtilities.isEventDispatchThread()) return block()
        val future = java.util.concurrent.CompletableFuture<T>()
        javax.swing.SwingUtilities.invokeLater {
            runCatching { future.complete(block()) }
                .onFailure { error -> future.completeExceptionally(error) }
        }
        return future.get(15, java.util.concurrent.TimeUnit.SECONDS)
    }

    private fun tokenFile(): File = File(DesktopAgentPaths.dataRoot(), "agent-token")

    private fun readToken(): String? {
        val file = tokenFile()
        if (!file.isFile) return null
        return runCatching { file.readText().trim() }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun readOrCreateToken(): String {
        readToken()?.let { return it }
        val token = SharedJvmAgentDiscovery.newToken()
        runCatching {
            val file = tokenFile()
            file.parentFile?.mkdirs()
            file.writeText(token)
            runCatching {
                java.nio.file.Files.setPosixFilePermissions(
                    file.toPath(),
                    java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"),
                )
            }
        }
        return token
    }
}
