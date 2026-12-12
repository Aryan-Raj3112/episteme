package com.aryan.reader.agent

import kotlinx.serialization.json.JsonElement
import android.content.Context
import android.net.Uri
import android.content.SharedPreferences
import androidx.core.content.edit
import com.aryan.reader.AndroidAppGraph
import com.aryan.reader.ReaderScreenState
import com.aryan.reader.saveAndroidEpubReaderDefaultSettings
import com.aryan.reader.MainViewModel
import com.aryan.reader.MyApplication
import com.aryan.reader.paginatedreader.Locator
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.agent.AgentAuditSink
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.agent.AgentJobCatalog
import com.aryan.reader.shared.agent.AgentMobileLibraryStore
import com.aryan.reader.shared.agent.AgentSession
import com.aryan.reader.shared.agent.FileAgentBookResolver
import com.aryan.reader.shared.agent.SharedJvmAgentServer
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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

    /** The reader's own preferences, as [com.aryan.reader.epubreader.EpubReaderSettings] names them. */
    private const val EpubReaderPrefsName = "epub_reader_settings"

    private val saveLock = Mutex()

    @Volatile
    private var server: SharedJvmAgentServer? = null

    @Volatile
    private var store: AgentMobileLibraryStore? = null

    @Volatile
    private var books: FileAgentBookResolver? = null

    @Volatile
    private var jobs: AndroidAgentJobs? = null

    /** The scope the endpoint's own work runs in; it lives as long as the process. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
            reader = AndroidAgentReaderHost(
                screen = { viewModel },
                progressStore = { bookId, chapterIndex, cfi -> savePosition(bookId, chapterIndex, cfi) },
            ),
            books = bookResolver(),
            jobs = jobExecutor(),
            ui = AndroidAgentUi(screen = { (appContext as? MyApplication)?.screen() }),
            opds = AndroidAgentOpds(appContext),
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
        // Nothing the endpoint started should outlive it.
        val executor = synchronized(this) { jobs.also { jobs = null } }
        executor?.close()
    }

    /**
     * Called as the screen comes and goes; `null` leaves the endpoint running headless.
     *
     * Attaching also starts watching the reader's preferences: an agent's `settings.set`
     * writes the same keys the settings screen writes, and the open reader only notices them
     * through a change listener.
     */
    fun attach(model: MainViewModel?) {
        viewModel = model
        // A process that never installed the host (a unit test, an early exit) has no prefs
        // to watch, and nothing to tell.
        if (!::appContext.isInitialized) {
            return
        }
        if (model == null) stopWatchingSettings() else startWatchingSettings()
    }

    private var settingsWatcher: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private fun startWatchingSettings() {
        if (settingsWatcher != null) return
        val watcher = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            viewModel?.notifyAgentSettingsChanged()
        }
        appContext.getSharedPreferences(EpubReaderPrefsName, Context.MODE_PRIVATE)
            .registerOnSharedPreferenceChangeListener(watcher)
        settingsWatcher = watcher
    }

    private fun stopWatchingSettings() {
        val watcher = settingsWatcher ?: return
        appContext.getSharedPreferences(EpubReaderPrefsName, Context.MODE_PRIVATE)
            .unregisterOnSharedPreferenceChangeListener(watcher)
        settingsWatcher = null
    }

    /**
     * Remembers a position an agent asked for, in the same row a page turn writes, so the
     * reader opens where the agent pointed and the library shows it in progress.
     */
    private suspend fun savePosition(bookId: String, chapterIndex: Int, cfi: String?) {
        AndroidAppGraph(appContext).bookStore.updateEpubReadingPosition(
            bookId = bookId,
            locator = Locator(chapterIndex = chapterIndex, blockIndex = 0, charOffset = 0),
            cfiForWebView = cfi,
            // The fraction is the reader's own measure of where it sits; a chapter jump cannot
            // know it, so the reader fills it in on its next page turn.
            progress = 0f,
        )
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
            // The snapshot is a projection of the library, and the app changes the library on
            // its own — an import, a delete, a sync — so it is rebuilt rather than cached.
            initialSnapshot = { AndroidAgentLibrary.snapshot(appContext) },
            liveLibraries = true,
            applyReaderDefaults = { snapshot ->
                saveAndroidEpubReaderDefaultSettings(appContext, snapshot.readerDefaultSettings)
            },
        ).also { store = it }
    }

    /**
     * The work the phone can start, answered from the screen's live state.
     *
     * `jobs.start` asks before a job exists, so an agent hears "not now" from `jobs.start`
     * rather than watching a job that was never going to run.
     */
    private fun jobExecutor(): AndroidAgentJobs = jobs ?: synchronized(this) {
        jobs ?: AndroidAgentJobs(
            scope = scope,
            host = object : AndroidAgentJobHost {

                private val screen: MainViewModel? get() = viewModel

                private fun state(): ReaderScreenState? =
                    runCatching { screen?.uiState?.value }.getOrNull()

                override fun canStart(kind: String): Boolean = when (kind) {
                    // Importing is the screen's own work; without one there is nowhere to put it.
                    AgentJobCatalog.Import -> screen != null
                    AgentJobCatalog.OpdsDownload -> screen != null
                    // WorkManager can be unavailable on devices with a broken JobScheduler.
                    AgentJobCatalog.FolderSync -> state()?.syncedFolders?.any { it.localSyncEnabled } == true
                    AgentJobCatalog.CloudSync -> state()?.currentUser != null && state()?.isSyncEnabled == true
                    else -> false
                }

                override fun import(uris: List<Uri>) {
                    val model = screen ?: throw AgentFailure.conflict(
                        "Open the app; importing is the screen's own work.",
                        field = "paths",
                    )
                    if (uris.isEmpty()) throw AgentFailure.invalidArgument("paths", "one or more files")
                    model.onFilesSelected(uris)
                }

                override fun download(
                    url: String,
                    catalogId: String?,
                    title: String?,
                ): JsonElement? {
                    if (url.isBlank()) throw AgentFailure.invalidArgument("url", "an acquisition link")
                    val model = screen ?: throw AgentFailure.conflict(
                        "Open the app; a download has to be added to the library by the screen.",
                    )
                    return AndroidAgentOpds(appContext).download(
                        screen = model,
                        url = url,
                        catalogId = catalogId,
                        title = title,
                    )
                }

                override fun syncFolders(folders: List<Uri>?, metadataOnly: Boolean) {
                    if (folders != null) {
                        throw AgentFailure.unsupported(
                            "Scanning particular folders is not wired on the phone yet; omit " +
                                "\"folders\" to scan the enabled ones.",
                            field = "folders",
                        )
                    }
                    val model = screen ?: throw AgentFailure.conflict(
                        "Open the app; the folder scan is the screen's own work.",
                        field = "folders",
                    )
                    if (metadataOnly) model.syncFolderMetadata() else model.scanSyncedFolder()
                }

                override fun syncCloud() {
                    val model = screen ?: throw AgentFailure.conflict(
                        "Open the app; cloud sync is the screen's own work.",
                    )
                    model.syncLibraryWithCloud()
                }
            },
        ).also { jobs = it }
    }

    private fun bookResolver(): FileAgentBookResolver = books ?: synchronized(this) {
        books ?: AndroidAgentBookResolver.create().also { books = it }
    }

    private fun appVersion(): String? = runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0).versionName
    }.getOrNull()
}
