package com.aryan.reader.agent

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.aryan.reader.AndroidAppGraph
import com.aryan.reader.MainViewModel
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.agent.AgentAuditSink
import com.aryan.reader.shared.agent.AgentMobileLibraryStore
import com.aryan.reader.shared.agent.AgentSession
import com.aryan.reader.shared.agent.FileAgentBookResolver
import com.aryan.reader.shared.agent.SharedJvmAgentServer
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * The agent endpoint on a phone.
 *
 * Desktop owns its library file, so its session reads and writes that file. Android's library
 * is Room plus prefs, so this host builds the same `SharedLibrarySnapshot` from those stores,
 * keeps the snapshot JSON in prefs, and mirrors shelf and tag changes through the tables the
 * shelf screen already reads.
 *
 * The server binds to loopback only; reaching it is the developer's `adb forward`. A debug
 * build offers the switch at Settings → About → Developer and it stays off until someone turns
 * it on, because this endpoint can change the library.
 */
internal object AndroidAgentHost {

    private const val PrefsName = "reader_agent_prefs"
    private const val SnapshotKey = "agent_snapshot_json"
    private const val EnabledKey = "agent_access_enabled"
    private const val TokenKey = "agent_token"
    private const val Port = 47615

    private val saveLock = Mutex()

    @Volatile
    private var server: SharedJvmAgentServer? = null

    @Volatile
    private var store: AgentMobileLibraryStore? = null

    @Volatile
    private var books: FileAgentBookResolver? = null

    /** The screen that is alive, if any; the reader surface lives in it. */
    @Volatile
    private var viewModel: MainViewModel? = null

    private lateinit var appContext: Context

    val isRunning: Boolean get() = server?.isRunning == true

    fun install(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        if (isEnabled()) start()
    }

    fun applicationContext(): Context = appContext

    fun preferences(): SharedPreferences = appContext.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)

    fun isEnabled(): Boolean = preferences().getBoolean(EnabledKey, false)

    fun setEnabled(enabled: Boolean) {
        preferences().edit { putBoolean(EnabledKey, enabled) }
        if (enabled) start() else stop()
    }

    fun start() {
        if (server?.isRunning == true) return
        val token = preferences().getString(TokenKey, null)?.takeIf { it.isNotBlank() }
            ?: UUID.randomUUID().toString().also { generated ->
                preferences().edit { putString(TokenKey, generated) }
            }
        val session = AgentSession(
            store = libraryStore(),
            platform = ReaderPlatform.ANDROID,
            appVersion = appVersion(),
            audit = AgentAuditSink.None,
            mutationsEnabled = true,
            reader = AndroidAgentReaderHost(screen = { viewModel }),
            books = bookResolver(),
            jobs = null,
        )
        val next = SharedJvmAgentServer(session = session, token = token, port = Port)
        val bound = runCatching { next.start() }
            .onFailure { Timber.w(it, "Agent server could not start") }
            .getOrNull()
            ?: return
        server = next
        Timber.i("Agent server listening on 127.0.0.1:$bound")
    }

    fun stop() {
        server?.stop()
        server = null
    }

    /** Called as the screen comes and goes; `null` leaves the endpoint running headless. */
    fun attach(model: MainViewModel?) {
        viewModel = model
    }

    /** The app changed the library itself, so the cached snapshot is stale. */
    fun invalidate() {
        store?.invalidate()
    }

    /** One store for the process: it caches the snapshot and keeps the last backups. */
    private fun libraryStore(): AgentMobileLibraryStore = store ?: synchronized(this) {
        store ?: AgentMobileLibraryStore(
            read = { preferences().getString(SnapshotKey, null) },
            write = { raw -> saveLock.withLock { preferences().edit { putString(SnapshotKey, raw) } } },
            libraryMutations = AndroidAppGraph(appContext).libraryStore,
            initialSnapshot = { AndroidAgentLibrary.snapshot(appContext) },
        ).also { store = it }
    }

    private fun bookResolver(): FileAgentBookResolver = books ?: synchronized(this) {
        books ?: AndroidAgentBookResolver.create().also { books = it }
    }

    private fun appVersion(): String? = runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
    }.getOrNull()
}
