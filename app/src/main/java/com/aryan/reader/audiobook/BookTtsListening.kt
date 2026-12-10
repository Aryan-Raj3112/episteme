package com.aryan.reader.audiobook

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.aryan.reader.FileType
import com.aryan.reader.epub.EpubBook
import com.aryan.reader.epub.EpubParser
import com.aryan.reader.epub.Fb2Parser
import com.aryan.reader.epub.MobiParser
import com.aryan.reader.epub.OdtParser
import com.aryan.reader.epub.SingleFileImporter
import com.aryan.reader.loadTtsReplacementPreferences
import com.aryan.reader.epubreader.loadTtsPitch
import com.aryan.reader.epubreader.loadTtsSpeechRate
import com.aryan.reader.paginatedreader.LocatorConverter
import com.aryan.reader.paginatedreader.TtsChunk
import com.aryan.reader.paginatedreader.data.BookCacheDatabase
import com.aryan.reader.paginatedreader.semanticBlockModule
import com.aryan.reader.pdf.DocumentFactory
import com.aryan.reader.pdf.PdfiumCoreProvider
import com.aryan.reader.pdf.data.PdfTextDatabase
import com.aryan.reader.data.AppDatabase
import com.aryan.reader.data.RecentFileEntity
import com.aryan.reader.shared.SharedBookTtsListenState
import com.aryan.reader.shared.toSharedBookTtsListenState
import com.aryan.reader.shared.calculateSharedTtsAudiobookProgress
import com.aryan.reader.shared.SharedListenAudioSource
import com.aryan.reader.shared.SharedListenMediaOverlayInfo
import com.aryan.reader.shared.isOverlay
import com.aryan.reader.shared.resolveSharedListenAudioSource
import com.aryan.reader.shared.SharedListeningHandoff
import com.aryan.reader.shared.SharedListeningTarget
import com.aryan.reader.shared.sharedListeningHandoff
import com.aryan.reader.shared.SharedTtsListenStartPolicy
import com.aryan.reader.shared.SharedTtsListenStartPolicyWire
import com.aryan.reader.shared.resolveSharedTtsListenChapter
import com.aryan.reader.shared.resolveSharedTtsListenChunk
import com.aryan.reader.shared.reader.SharedMediaOverlayIndex
import com.aryan.reader.withTtsReplacements
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import org.jsoup.Jsoup
import timber.log.Timber
import com.aryan.reader.tts.TtsController
import com.aryan.reader.tts.TtsService
import com.aryan.reader.tts.ACTION_START_BOOK_TTS
import com.aryan.reader.tts.ACTION_BOOK_TTS_PREVIOUS_CHAPTER
import com.aryan.reader.tts.ACTION_BOOK_TTS_NEXT_CHAPTER
import com.aryan.reader.tts.ACTION_BOOK_TTS_SELECT_CHAPTER
import com.aryan.reader.tts.ACTION_BOOK_TTS_SLEEP_TIMER
import com.aryan.reader.tts.ACTION_BOOK_TTS_CANCEL_SLEEP_TIMER
import com.aryan.reader.tts.EXTRA_BOOK_TTS_AUTH_TOKEN
import com.aryan.reader.tts.EXTRA_BOOK_TTS_BOOK_ID
import com.aryan.reader.tts.EXTRA_BOOK_TTS_START_POLICY
import com.aryan.reader.tts.EXTRA_BOOK_TTS_CHAPTER_INDEX
import com.aryan.reader.tts.EXTRA_BOOK_TTS_SLEEP_MINUTES
import kotlin.time.Duration.Companion.milliseconds

@Entity(
    tableName = "book_tts_listening_progress",
    foreignKeys = [ForeignKey(
        entity = RecentFileEntity::class,
        parentColumns = ["bookId"],
        childColumns = ["bookId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class BookTtsListeningProgressEntity(
    @PrimaryKey val bookId: String,
    val chapterIndex: Int = 0,
    val chunkIndex: Int = 0,
    val sourceCfi: String? = null,
    val sourceOffset: Int = 0,
    val progressPercent: Float = 0f,
    val speechRate: Float = 1f,
    val pitch: Float = 1f,
    val voiceId: String? = null,
    val completed: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface BookTtsListeningProgressDao {
    @Query("SELECT * FROM book_tts_listening_progress ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<BookTtsListeningProgressEntity>>

    @Query("SELECT * FROM book_tts_listening_progress WHERE bookId = :bookId")
    suspend fun get(bookId: String): BookTtsListeningProgressEntity?

    @Upsert
    suspend fun upsert(progress: BookTtsListeningProgressEntity)

    @Query("DELETE FROM book_tts_listening_progress WHERE bookId = :bookId")
    suspend fun delete(bookId: String)

    @Query("DELETE FROM book_tts_listening_progress")
    suspend fun clearAll()
}

data class ListeningChapter(
    val index: Int,
    val id: String,
    val title: String,
    val estimatedCharacters: Int,
    /**
     * Raw chapter title used for the TTS cache + service session, matching the
     * Reader TTS strings exactly so identical chunks share cache files.
     * Display [title] may carry a friendly fallback instead.
     */
    val cacheTitle: String = title
)

data class ListeningBook(
    val bookId: String,
    val title: String,
    val author: String?,
    val coverPath: String?,
    val type: FileType,
    val chapters: List<ListeningChapter>,
    /**
     * Canonical book title for the TTS cache + service session, derived from
     * the same source as the Reader TTS book title (file metadata, not the
     * possibly user-renamed library title) so identical chunks share cache.
     */
    val cacheTitle: String = title,
    /**
     * Publisher narration available to Listen. [SharedListenMediaOverlayInfo.EMPTY]
     * for books without overlays; [overlayIndex] carries the package facts the
     * overlay session needs, [chapterContentPaths] the Listen-chapter order it
     * maps against.
     */
    val mediaOverlay: com.aryan.reader.shared.SharedListenMediaOverlayInfo =
        com.aryan.reader.shared.SharedListenMediaOverlayInfo(),
    val overlayIndex: com.aryan.reader.shared.reader.SharedMediaOverlayIndex =
        com.aryan.reader.shared.reader.SharedMediaOverlayIndex.EMPTY,
    val chapterContentPaths: List<String> = emptyList(),
)

data class ListeningChapterContent(
    val chapter: ListeningChapter,
    val chunks: List<TtsChunk>
)

class BookTtsContentRepository(context: Context) {
    private val appContext = context.applicationContext
    private val database = AppDatabase.getDatabase(appContext)
    private val parsedBooks = ConcurrentHashMap<String, ListeningBookSource>()

    private sealed interface ListeningBookSource {
        val metadata: ListeningBook
        data class Reflow(override val metadata: ListeningBook, val book: EpubBook) : ListeningBookSource
        data class Pdf(override val metadata: ListeningBook, val uri: Uri) : ListeningBookSource
    }

    suspend fun loadBook(bookId: String): ListeningBook = source(bookId).metadata

    suspend fun loadChapter(bookId: String, chapterIndex: Int): ListeningChapterContent = withContext(Dispatchers.IO) {
        when (val source = source(bookId)) {
            is ListeningBookSource.Reflow -> loadReflowChapter(bookId, source, chapterIndex)
            is ListeningBookSource.Pdf -> loadPdfPage(bookId, source, chapterIndex)
        }
    }

    suspend fun loadProgress(bookId: String): BookTtsListeningProgressEntity? =
        database.bookTtsListeningProgressDao().get(bookId)

    suspend fun saveProgress(progress: BookTtsListeningProgressEntity) =
        database.bookTtsListeningProgressDao().upsert(progress)

    /**
     * The seekable archive publisher narration streams from, or null.
     *
     * Same gate as the reader screen (`mediaOverlayArchiveFile`): only real
     * files qualify, so a `content://` book simply has no narration button
     * rather than a button that fails at first play.
     */
    suspend fun loadOverlayArchiveFile(bookId: String): File? = withContext(Dispatchers.IO) {
        val item = database.recentFileDao().getFileByBookId(bookId) ?: return@withContext null
        com.aryan.reader.epubreader.mediaOverlayArchiveFile(item.uriString)
    }

    private suspend fun source(bookId: String): ListeningBookSource {
        parsedBooks[bookId]?.let { return it }
        return withContext(Dispatchers.IO) {
            parsedBooks[bookId] ?: parseSource(bookId).also { parsedBooks[bookId] = it }
        }
    }

    private suspend fun parseSource(bookId: String): ListeningBookSource {
        val item = requireNotNull(database.recentFileDao().getFileByBookId(bookId)) { "Book is no longer in the library" }
        val uri = Uri.parse(item.uriString)
        if (item.type == FileType.PDF) {
            val document = DocumentFactory.loadDocument(appContext, uri, FileType.PDF, null, PdfiumCoreProvider.core)
            // Same book title derivation as the Reader PDF TTS path so cloud
            // cache files are shared for identical chunks. Read before close.
            val (count, pdfMetaTitle) = try {
                document.getPageCount() to
                    (document as? com.aryan.reader.pdf.PdfDocumentWrapper)
                        ?.pdfDocument?.getDocumentMeta()?.title?.takeIf { it.isNotBlank() }
            } finally {
                document.close()
            }
            val cacheTitle = pdfMetaTitle
                ?: uri.lastPathSegment
                ?: appContext.getString(com.aryan.reader.R.string.default_document_title)
            val chapters = (0 until count).map { page ->
                val pageTitle = appContext.getString(com.aryan.reader.R.string.pdf_page_short, page + 1)
                ListeningChapter(page, "page-$page", pageTitle, 0, cacheTitle = pageTitle)
            }
            return ListeningBookSource.Pdf(item.listeningMetadata(chapters, cacheTitle = cacheTitle), uri)
        }
        require(item.type in REFLOW_TYPES) { "${item.type.name} does not expose readable text for audiobook playback" }
        val book = openInput(uri).use { input -> parseReflow(item, input) }
        val chapters = book.chapters.mapIndexed { index, chapter ->
            ListeningChapter(
                index = index,
                id = chapter.chapterId.ifBlank { "chapter-$index" },
                title = chapter.title.ifBlank { "Chapter ${index + 1}" },
                estimatedCharacters = chapter.plainTextLength,
                // Raw parsed title, exactly what the Reader EPUB TTS path
                // passes, so identical chunks share cache files.
                cacheTitle = chapter.title
            )
        }
        require(chapters.isNotEmpty()) { "No readable chapters were found" }
        // Media overlays are an EPUB-only package fact, parsed cheaply from the
        // OPF by EpubParser. Other reflow types keep the empty index: no SMIL
        // means no narration button, exactly like a reader without support.
        val overlayIndex = if (item.type == FileType.EPUB) {
            book.mediaOverlays
        } else {
            com.aryan.reader.shared.reader.SharedMediaOverlayIndex.EMPTY
        }
        val chapterPaths = book.chapters.map { it.absPath }
        val overlayInfo = com.aryan.reader.shared.sharedListenMediaOverlayInfo(chapterPaths, overlayIndex)
        // Parsed file title, the same string the Reader EPUB TTS path uses.
        return ListeningBookSource.Reflow(
            item.listeningMetadata(
                chapters,
                cacheTitle = book.title,
                mediaOverlay = overlayInfo,
                overlayIndex = overlayIndex,
                chapterContentPaths = chapterPaths,
            ),
            book
        )
    }

    private suspend fun parseReflow(item: RecentFileEntity, input: InputStream): EpubBook = when (item.type) {
        FileType.EPUB -> EpubParser(appContext).createEpubBook(input, item.bookId, originalBookNameHint = item.displayName)
        FileType.MOBI -> requireNotNull(MobiParser(appContext).createMobiBook(input, item.bookId, originalBookNameHint = item.displayName)) {
            "This MOBI file could not be decoded"
        }
        FileType.FB2 -> Fb2Parser(appContext).createFb2Book(input, item.bookId, originalBookNameHint = item.displayName)
        FileType.ODT, FileType.FODT -> OdtParser(appContext).createOdtBook(
            input, item.bookId, originalBookNameHint = item.displayName, isFlat = item.type == FileType.FODT
        )
        FileType.MD, FileType.TXT, FileType.HTML, FileType.DOCX, FileType.DOC -> SingleFileImporter(appContext).importSingleFile(
            input, item.type, item.displayName, item.bookId
        )
        else -> error("Unsupported reflow type ${item.type}")
    }

    @OptIn(ExperimentalSerializationApi::class)
    private suspend fun loadReflowChapter(
        bookId: String,
        source: ListeningBookSource.Reflow,
        chapterIndex: Int
    ): ListeningChapterContent {
        val chapter = source.metadata.chapters.getOrNull(chapterIndex) ?: error("Chapter is unavailable")
        val converter = LocatorConverter(
            bookCacheDao = BookCacheDatabase.getDatabase(appContext).bookCacheDao(),
            proto = ProtoBuf { serializersModule = semanticBlockModule },
            context = appContext,
            stableBookId = bookId
        )
        var chunks = converter.getTtsChunksForChapter(source.book, chapterIndex, bookId).orEmpty()
        if (chunks.isEmpty()) {
            val raw = source.book.chapters.getOrNull(chapterIndex)?.let { epubChapter ->
                epubChapter.plainTextContent.takeIf(String::isNotBlank)
                    ?: Jsoup.parse(epubChapter.htmlContent).text()
            }.orEmpty()
            chunks = com.aryan.reader.tts.splitTextIntoChunks(raw).mapIndexed { index, text ->
                TtsChunk(text = text, sourceCfi = "headless/$chapterIndex/$index", startOffsetInSource = 0)
            }
        }
        chunks = chunks.withTtsReplacements(loadTtsReplacementPreferences(appContext), bookId)
        require(chunks.isNotEmpty()) { "This chapter contains no readable text" }
        return ListeningChapterContent(chapter, chunks)
    }

    private suspend fun loadPdfPage(
        bookId: String,
        source: ListeningBookSource.Pdf,
        pageIndex: Int
    ): ListeningChapterContent {
        val chapter = source.metadata.chapters.getOrNull(pageIndex) ?: error("Page is unavailable")
        val textDao = PdfTextDatabase.getDatabase(appContext).pdfTextDao()
        var text = textDao.getPageText(bookId, pageIndex)
        if (text.isNullOrBlank()) {
            val document = DocumentFactory.loadDocument(appContext, source.uri, FileType.PDF, null, PdfiumCoreProvider.core)
            text = try {
                document.openPage(pageIndex)?.use { page ->
                    page.openTextPage().use { textPage ->
                        val count = textPage.textPageCountChars()
                        if (count > 0) textPage.textPageGetText(0, count) else null
                    }
                }
            } finally {
                document.close()
            }
        }
        var searchFrom = 0
        val chunks = com.aryan.reader.tts.splitTextIntoChunks(text.orEmpty())
            .map { value ->
                val offset = text.orEmpty().indexOf(value, startIndex = searchFrom).takeIf { it >= 0 } ?: searchFrom
                searchFrom = offset + value.length
                TtsChunk(value, "pdf-page:$pageIndex", offset)
            }
            .withTtsReplacements(loadTtsReplacementPreferences(appContext), bookId)
        require(chunks.isNotEmpty()) { "Page ${pageIndex + 1} has no extractable text" }
        return ListeningChapterContent(chapter, chunks)
    }

    private fun openInput(uri: Uri): InputStream {
        return appContext.contentResolver.openInputStream(uri)
            ?: uri.path?.let(::File)?.takeIf(File::isFile)?.inputStream()
            ?: error("The book file is unavailable")
    }

    private fun RecentFileEntity.listeningMetadata(
        chapters: List<ListeningChapter>,
        cacheTitle: String,
        mediaOverlay: com.aryan.reader.shared.SharedListenMediaOverlayInfo =
            com.aryan.reader.shared.SharedListenMediaOverlayInfo(),
        overlayIndex: com.aryan.reader.shared.reader.SharedMediaOverlayIndex =
            com.aryan.reader.shared.reader.SharedMediaOverlayIndex.EMPTY,
        chapterContentPaths: List<String> = emptyList(),
    ) = ListeningBook(
        bookId = bookId,
        title = title?.takeIf(String::isNotBlank) ?: displayName.substringBeforeLast('.'),
        author = author,
        coverPath = coverImagePath,
        type = type,
        chapters = chapters,
        cacheTitle = cacheTitle,
        mediaOverlay = mediaOverlay,
        overlayIndex = overlayIndex,
        chapterContentPaths = chapterContentPaths,
    )

    companion object {
        val REFLOW_TYPES = setOf(
            FileType.EPUB, FileType.MOBI, FileType.FB2, FileType.ODT, FileType.FODT,
            FileType.MD, FileType.TXT, FileType.HTML, FileType.DOCX, FileType.DOC
        )

        fun supports(type: FileType): Boolean = type == FileType.PDF || type in REFLOW_TYPES
    }
}

internal fun defaultBookTtsProgress(context: Context, bookId: String) = BookTtsListeningProgressEntity(
    bookId = bookId,
    speechRate = loadTtsSpeechRate(context),
    pitch = loadTtsPitch(context)
)

/**
 * Whether a Listen voice/mode pick must restart the session to take effect.
 *
 * The service applies voice/mode only at session start (reader benchmark),
 * so a pick on a paused live session needs an explicit restart; a pick with
 * no live session applies at the next start by itself, and there is no TTS
 * engine to restart in narration mode or while speaking/loading (pickers
 * lock then).
 */
internal fun shouldRestartListenForVoiceChange(
    listenSource: SharedListenAudioSource,
    playbackSource: String?,
    activeBookId: String?,
    requestedBookId: String,
    sessionFinished: Boolean,
    isPlaying: Boolean,
    isLoading: Boolean,
): Boolean = !listenSource.isOverlay() &&
    playbackSource == "AUDIOBOOK_TTS" &&
    activeBookId == requestedBookId &&
    !sessionFinished &&
    !isPlaying &&
    !isLoading

class BookTtsSessionCoordinator(
    context: Context,
    private val scope: CoroutineScope,
    private val playbackManager: com.aryan.reader.tts.TtsPlaybackManager
) {
    private val appContext = context.applicationContext
    private val repository = BookTtsContentRepository(appContext)
    private var activeBook: ListeningBook? = null
    private var activeProgress: BookTtsListeningProgressEntity? = null
    private var transitionJob: Job? = null
    private var persistJob: Job? = null
    private var lastPersistedPosition: Pair<Int, Int>? = null
    // Fresh Firebase token per session start; reused for chapter hops inside
    // the same session so cloud synthesis keeps working throughout.
    private var cachedAuthToken: String? = null

    init {
        scope.launch {
            playbackManager.ttsState.collectLatest(::onPlaybackState)
        }
    }

    fun start(
        bookId: String,
        startPolicy: String = START_RESUME,
        selectedChapterIndex: Int? = null,
        authToken: String? = null
    ) {
        val policy = SharedTtsListenStartPolicyWire.decode(startPolicy)
        authToken?.takeIf { it.isNotBlank() }?.let { cachedAuthToken = it }
        val playback = playbackManager.ttsState.value
        if (
            policy == SharedTtsListenStartPolicy.RESUME &&
            activeBook?.bookId == bookId &&
            playback.playbackSource == "AUDIOBOOK_TTS" &&
            !playback.sessionFinished
        ) {
            Timber.tag(TAG).i("Ignoring duplicate coordinator start for active book=$bookId")
            return
        }
        transitionJob?.cancel()
        transitionJob = scope.launch {
            runCatching {
                val book = repository.loadBook(bookId)
                val saved = repository.loadProgress(bookId) ?: defaultBookTtsProgress(context = appContext, bookId = bookId)
                val reading = AppDatabase.getDatabase(appContext).recentFileDao().getFileByBookId(bookId)
                val chapter = resolveSharedTtsListenChapter(
                    policy = policy,
                    savedChapterIndex = saved.chapterIndex,
                    requestedChapterIndex = selectedChapterIndex,
                    readingChapterIndex = reading?.lastChapterIndex,
                    lastPageIndex = reading?.lastPage,
                    chapterCount = book.chapters.size
                )
                val chunk = resolveSharedTtsListenChunk(
                    policy = policy,
                    resolvedChapterIndex = chapter,
                    savedChapterIndex = saved.chapterIndex,
                    savedChunkIndex = saved.chunkIndex
                )
                activeBook = book
                activeProgress = saved.copy(chapterIndex = chapter, chunkIndex = chunk, completed = false)
                playChapter(chapter, chunk, continueSession = false)
            }.onFailure { error ->
                Timber.tag(TAG).e(error, "Unable to start headless book TTS for $bookId")
                playbackManager.stopBookListeningSession()
            }
        }
    }

    fun skipChapter(direction: Int) {
        val book = activeBook ?: return
        val current = activeProgress?.chapterIndex ?: return
        val target = (current + direction).takeIf { it in book.chapters.indices } ?: return
        transitionJob?.cancel()
        transitionJob = scope.launch { playChapter(target, 0, continueSession = true, searchDirection = direction) }
    }

    fun selectChapter(chapterIndex: Int) {
        val book = activeBook ?: return
        if (chapterIndex !in book.chapters.indices) return
        transitionJob?.cancel()
        transitionJob = scope.launch { playChapter(chapterIndex, 0, continueSession = true) }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    suspend fun stopForSleepTimer() {
        transitionJob?.cancel()
        persistJob?.cancel()

        val state = playbackManager.ttsState.value
        if (state.playbackSource != "AUDIOBOOK_TTS") return

        persistNow(
            completed = false,
            state = state
        )

        playbackManager.stopBookListeningSession()
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun playChapter(
        chapterIndex: Int,
        startChunkIndex: Int,
        continueSession: Boolean,
        searchDirection: Int = 1
    ) {
        val book = activeBook ?: return
        val direction = if (searchDirection < 0) -1 else 1
        var playableChapterIndex = chapterIndex
        var content: ListeningChapterContent? = null
        var lastEmptyError: Throwable? = null
        while (playableChapterIndex in book.chapters.indices && content == null) {
            val attempt = runCatching { repository.loadChapter(book.bookId, playableChapterIndex) }
            val error = attempt.exceptionOrNull()
            if (error == null) {
                content = attempt.getOrThrow()
            } else if (error.isEmptyListeningChapter()) {
                lastEmptyError = error
                Timber.tag(TAG).i(
                    "Skipping empty book=${book.bookId} chapter=$playableChapterIndex direction=$direction"
                )
                playableChapterIndex += direction
            } else {
                throw error
            }
        }
        val playableContent = content ?: throw IllegalArgumentException(
            "No readable text was found from chapter ${chapterIndex + 1}",
            lastEmptyError
        )
        val latestSaved = repository.loadProgress(book.bookId)
        val progress = (latestSaved ?: activeProgress ?: defaultBookTtsProgress(context = appContext, bookId = book.bookId)).copy(
            chapterIndex = playableChapterIndex,
            chunkIndex = if (playableChapterIndex == chapterIndex) startChunkIndex.coerceIn(playableContent.chunks.indices) else 0,
            completed = false,
            updatedAt = System.currentTimeMillis()
        )
        activeProgress = progress
        repository.saveProgress(progress)
        playbackManager.startBookListeningChapter(
            book = book,
            content = playableContent,
            startChunkIndex = progress.chunkIndex,
            continueSession = continueSession,
            speechRate = progress.speechRate,
            pitch = progress.pitch,
            // Listen voice is independent from the Reader voice: the service
            // must use the Listen prefs, never its Reader-synced state.
            ttsMode = com.aryan.reader.tts.loadListenTtsMode(appContext),
            speakerId = com.aryan.reader.tts.loadListenTtsSpeaker(appContext),
            authToken = cachedAuthToken
        )
        Timber.tag(TAG).i("Playing book=${book.bookId} chapter=$playableChapterIndex chunk=${progress.chunkIndex}")
    }

    @UnstableApi
    private fun onPlaybackState(state: com.aryan.reader.tts.TtsPlaybackManager.TtsState) {
        if (state.playbackSource != "AUDIOBOOK_TTS") return
        val book = activeBook ?: return
        val chapterIndex = state.chapterIndex ?: activeProgress?.chapterIndex ?: 0
        if (state.sessionFinished) {
            if (transitionJob?.isActive == true) return
            if (chapterIndex < book.chapters.lastIndex) {
                transitionJob = scope.launch {
                    runCatching { playChapter(chapterIndex + 1, 0, continueSession = true) }
                        .onFailure { error ->
                            Timber.tag(TAG).w(error, "No further readable audiobook chapter for book=${book.bookId}")
                            persist(completed = true, state = state)
                            playbackManager.stopBookListeningSession()
                        }
                }
            } else {
                persist(completed = true, state = state)
                Timber.tag(TAG).i("Book completed; releasing local TTS engine for book=${book.bookId}")
                playbackManager.stopBookListeningSession()
            }
            return
        }
        val position = chapterIndex to state.currentChunkIndex
        if (state.currentChunkIndex >= 0 && position != lastPersistedPosition) {
            lastPersistedPosition = position
            persistJob?.cancel()
            persistJob = scope.launch {
                delay(350)
                persist(completed = false, state = state)
            }
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun buildProgress(
        completed: Boolean,
        state: com.aryan.reader.tts.TtsPlaybackManager.TtsState
    ): BookTtsListeningProgressEntity? {
        val book = activeBook ?: return null
        val old = activeProgress ?: return null

        val chapter = (state.chapterIndex ?: old.chapterIndex)
            .coerceIn(book.chapters.indices)

        val chunkFraction = if (state.totalChunks > 0) {
            (state.currentChunkIndex.coerceAtLeast(0) + 1f) /
                    state.totalChunks
        } else {
            0f
        }

        val progress = if (completed) {
            100f
        } else {
            ((chapter + chunkFraction) / book.chapters.size * 100f)
                .coerceIn(0f, 99.9f)
        }

        return old.copy(
            chapterIndex = chapter,
            chunkIndex = state.currentChunkIndex.coerceAtLeast(0),
            sourceCfi = state.currentWordSourceCfi ?: state.sourceCfi,
            sourceOffset = state.currentWordStartOffset
                .takeIf { it >= 0 }
                ?: state.startOffsetInSource.coerceAtLeast(0),
            progressPercent = progress,
            completed = completed,
            updatedAt = System.currentTimeMillis()
        ).also {
            activeProgress = it
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun persist(
        completed: Boolean,
        state: com.aryan.reader.tts.TtsPlaybackManager.TtsState
    ) {
        val next = buildProgress(
            completed = completed,
            state = state
        ) ?: return

        scope.launch(Dispatchers.IO) {
            repository.saveProgress(next)
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun persistNow(
        completed: Boolean,
        state: com.aryan.reader.tts.TtsPlaybackManager.TtsState
    ) {
        val next = buildProgress(
            completed = completed,
            state = state
        ) ?: return

        withContext(Dispatchers.IO) {
            repository.saveProgress(next)
        }
    }

    fun release() {
        transitionJob?.cancel()
        persistJob?.cancel()
    }

    companion object {
        private const val TAG = "BOOK_TTS_AUDIOBOOK"
        const val START_RESUME = SharedTtsListenStartPolicyWire.RESUME
        const val START_BEGINNING = SharedTtsListenStartPolicyWire.BEGINNING
        const val START_READING_POSITION = SharedTtsListenStartPolicyWire.READING_POSITION
        const val START_CHAPTER = SharedTtsListenStartPolicyWire.CHAPTER
    }
}

private fun Throwable.isEmptyListeningChapter(): Boolean =
    this is IllegalArgumentException && (
        message?.contains("contains no readable text", ignoreCase = true) == true ||
            message?.contains("has no extractable text", ignoreCase = true) == true
        )

data class BookTtsAudiobookUiState(
    val loading: Boolean = false,
    val book: ListeningBook? = null,
    val savedProgress: BookTtsListeningProgressEntity? = null,
    val error: String? = null
)

class BookTtsAudiobookController(
    context: Context,
    private val authTokenProvider: (suspend () -> String?)? = null
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main)
    private val repository = BookTtsContentRepository(appContext)
    val ttsController = TtsController(appContext)
    val playbackState = ttsController.ttsState
    private val _uiState = MutableStateFlow(BookTtsAudiobookUiState())
    val uiState = _uiState.asStateFlow()
    private val _sleepTimerLabel = MutableStateFlow("Sleep")
    val sleepTimerLabel = _sleepTimerLabel.asStateFlow()
    private val _sleepTimerRemainingMs = MutableStateFlow(0L)
    val sharedPlaybackState = combine(
        playbackState,
        _uiState,
        _sleepTimerRemainingMs,
    ) { playback, prepared, sleepTimerRemainingMs ->
        playback.toSharedTtsPlaybackSnapshot().toSharedBookTtsListenState(
            progress = prepared.savedProgress?.let { entity ->
                com.aryan.reader.shared.SharedTtsListenSavedProgress(
                    chapterIndex = entity.chapterIndex,
                    speechRate = entity.speechRate,
                    pitch = entity.pitch,
                )
            },
            preparedChapterCount = prepared.book?.chapters?.size ?: 0,
            sleepTimerRemainingMs = sleepTimerRemainingMs,
        )
    }.stateIn(scope, SharingStarted.Eagerly, SharedBookTtsListenState())
    private var sleepTimerJob: Job? = null

    /**
     * Publisher narration for the prepared book, owned process-wide by
     * [ListenOverlayHost] so collapsing the sheet never stops playback.
     * This controller resolves the source, arbitrates the engines, and
     * projects holder state for the sheet — it never owns audio itself.
     */
    private val overlayHost = ListenOverlayHost.get(appContext)
    private val _overlayInfo = MutableStateFlow(SharedListenMediaOverlayInfo())
    val overlayInfo = _overlayInfo.asStateFlow()
    private val _listenSource = MutableStateFlow(SharedListenAudioSource.TTS)
    val listenSource = _listenSource.asStateFlow()
    val overlaySpeed: StateFlow<Float> = overlayHost.speed

    /**
     * The state the Listen sheet renders: the TTS projection, except in
     * narration mode, where the overlay host owns playback and the TTS
     * engine is stopped.
     */
    val listenPlaybackState = combine(
        sharedPlaybackState,
        _uiState,
        _sleepTimerRemainingMs,
        _listenSource,
        overlayHost.ui,
    ) { tts: SharedBookTtsListenState,
        prepared: BookTtsAudiobookUiState,
        sleepTimerRemainingMs: Long,
        source: SharedListenAudioSource,
        overlay: ListenOverlayHost.OverlayUi ->
        if (!source.isOverlay()) return@combine tts
        val book = prepared.book
        if (book == null || !book.mediaOverlay.hasNarration) return@combine tts
        val isLiveOwner = overlay.book?.bookId == book.bookId
        val transcriptForThisBook = overlay.transcriptBookId == book.bookId
        // The host prepares one book at a time; a transcript or live session
        // for another book must never leak into this sheet.
        if (!isLiveOwner && !transcriptForThisBook) return@combine tts
        val liveChapter = overlay.progress?.chapterIndex
            ?: overlay.chapterIndex.takeIf { it in book.chapters.indices }
        val chapter = if (isLiveOwner && liveChapter != null) {
            liveChapter
        } else {
            overlay.transcriptChapterIndex.takeIf { it in book.chapters.indices }
                ?: prepared.savedProgress?.chapterIndex ?: 0
        }
        val live = isLiveOwner && overlay.playback.hasBook
        tts.copy(
            connected = live,
            bookId = book.bookId,
            isPlaying = live && overlay.playback.isPlaying,
            isLoading = live && overlay.playback.isLoading,
            chapterIndex = chapter.coerceIn(book.chapters.indices),
            chapterCount = book.chapters.size,
            chapterTitle = book.chapters.getOrNull(chapter)?.title,
            progressPercent = ((overlay.progress?.takeIf { isLiveOwner }?.progressPercent
                ?: prepared.savedProgress?.progressPercent ?: 0f) / 100f).coerceIn(0f, 1f),
            speechRate = overlay.playback.speed,
            sleepTimerRemainingMs = sleepTimerRemainingMs,
            sessionFinished = false,
            sessionEndedByStop = false,
            error = overlay.playback.error,
            chunkIndex = overlay.transcriptChunkIndex.takeIf { transcriptForThisBook } ?: -1,
            chunkCount = overlay.transcriptChunkCount.takeIf { transcriptForThisBook } ?: 0,
            transcriptChunks = overlay.transcriptChunks.takeIf { transcriptForThisBook } ?: emptyList(),
            transcriptStartIndex = overlay.transcriptStartIndex.takeIf { transcriptForThisBook } ?: 0,
        )
    }.stateIn(scope, SharingStarted.Eagerly, SharedBookTtsListenState())

    fun connect(bookId: String, autoStart: Boolean = false) {
        ttsController.connect()
        _uiState.value = BookTtsAudiobookUiState(loading = true)
        _overlayInfo.value = SharedListenMediaOverlayInfo()
        _listenSource.value = SharedListenAudioSource.TTS
        scope.launch {
            runCatching {
                repository.loadBook(bookId) to repository.loadProgress(bookId)
            }.onSuccess { (book, progress) ->
                _uiState.value = BookTtsAudiobookUiState(book = book, savedProgress = progress)
                // The host reuses a live session for the same book, so
                // reopening mid-narration never interrupts playback.
                val overlay = withContext(Dispatchers.IO) { overlayHost.prepare(bookId) }
                _overlayInfo.value = overlay
                // Prefer narration when present; an explicit saved pick wins.
                _listenSource.value = resolveSharedListenAudioSource(
                    hasNarration = overlay.hasNarration,
                    savedPreference = loadListenAudioSource(appContext, bookId),
                )
                // Idle transcript so the sheet shows text before the first play
                // tap; starting playback later only moves the highlight.
                if (overlay.hasNarration) {
                    overlayHost.ensureTranscript(progress?.chapterIndex ?: 0)
                }
                if (autoStart) {
                    if (_listenSource.value.isOverlay() && overlay.hasNarration) {
                        startOverlaySession(progress?.chapterIndex ?: 0)
                    } else {
                        start(bookId, BookTtsSessionCoordinator.START_RESUME)
                    }
                }
            }.onFailure { error ->
                _uiState.value = BookTtsAudiobookUiState(error = error.message ?: "Unable to prepare this book")
            }
        }
    }

    fun start(bookId: String, policy: String, chapterIndex: Int? = null) {
        val active = playbackState.value
        if (
            policy == BookTtsSessionCoordinator.START_RESUME &&
            active.playbackSource == "AUDIOBOOK_TTS" &&
            active.bookId == bookId &&
            !active.sessionFinished
        ) {
            Timber.tag("BOOK_TTS_AUDIOBOOK").i("Ignoring duplicate resume request for active book=$bookId")
            return
        }
        launchStart(bookId, policy, chapterIndex)
    }

    private fun launchStart(bookId: String, policy: String, chapterIndex: Int? = null) {
        when (sharedListeningHandoff(SharedListeningTarget.GENERATED_BOOK_TTS)) {
            SharedListeningHandoff.STOP_AUDIOBOOK -> appContext.startService(
                Intent(appContext, AudiobookPlaybackService::class.java).setAction(ACTION_AUDIOBOOK_STOP),
            )
            SharedListeningHandoff.STOP_TTS -> Unit
        }
        // A TTS start always wins over narration: the engines exclude, and the
        // sheet only calls this in TTS mode, so stopping here cannot surprise.
        overlayHost.stop()
        scope.launch {
            // Fresh token per session so worker-credited cloud synthesis works
            // for Listen exactly like it does for the Reader path.
            val token = runCatching { authTokenProvider?.invoke() }.getOrNull()
            val intent = Intent(appContext, TtsService::class.java).apply {
                action = ACTION_START_BOOK_TTS
                putExtra(EXTRA_BOOK_TTS_BOOK_ID, bookId)
                putExtra(EXTRA_BOOK_TTS_START_POLICY, policy)
                chapterIndex?.let { putExtra(EXTRA_BOOK_TTS_CHAPTER_INDEX, it) }
                token?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_BOOK_TTS_AUTH_TOKEN, it) }
            }
            ContextCompat.startForegroundService(appContext, intent)
        }
    }

    /**
     * Restarts the live TTS session at its saved position so a voice/mode
     * pick takes effect. The service applies voice/mode only at session
     * start (same as the reader), and this sheet closes on stop — so without
     * an explicit restart a paused-session pick would never be heard.
     * Starts playing: hearing the new voice is the confirmation the pick
     * applied. No-op unless a paused TTS session for this book is live
     * (pickers lock while speaking/loading; narration has no TTS engine).
     */
    fun restartListenSessionForVoiceChange(bookId: String) {
        if (!shouldRestartListenForVoiceChange(
                listenSource = _listenSource.value,
                playbackSource = playbackState.value.playbackSource,
                activeBookId = playbackState.value.bookId,
                requestedBookId = bookId,
                sessionFinished = playbackState.value.sessionFinished,
                isPlaying = playbackState.value.isPlaying,
                isLoading = playbackState.value.isLoading,
            )
        ) return
        // Chained after the stop ack (which lands after the service tore the
        // session down), so the fresh start can never slip in front of it.
        ttsController.stop { launchStart(bookId, BookTtsSessionCoordinator.START_RESUME, null) }
    }

    fun togglePlay() {
        if (playbackState.value.isPlaying || playbackState.value.isLoading) ttsController.pause()
        else ttsController.resume()
    }

    fun stop() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerRemainingMs.value = 0L
        _sleepTimerLabel.value = "Sleep"
        overlayHost.stop()
        ttsController.stop()
    }

    /**
     * Explicit source choice. Never starts playback: switching stops the other
     * engine outright and records the pick, and the next play tap starts the
     * newly chosen source from where it left off.
     */
    fun selectListenSource(source: SharedListenAudioSource) {
        val book = _uiState.value.book ?: return
        // Guard before persisting: an unavailable source must never pin the
        // book to a choice that cannot play.
        if (source.isOverlay() && !book.mediaOverlay.hasNarration) return
        saveListenAudioSource(appContext, book.bookId, source)
        _listenSource.value = source
        if (source.isOverlay()) {
            ttsController.stop()
            stopImportedAudiobook()
        } else {
            overlayHost.stop()
        }
    }

    /** Source-aware play/pause for the Listen sheet. */
    fun toggleListenPlayback(bookId: String) {
        if (!_listenSource.value.isOverlay()) {
            val active = playbackState.value
            if (active.playbackSource == "AUDIOBOOK_TTS" && active.bookId == bookId && !active.sessionFinished) {
                togglePlay()
            } else {
                start(bookId, BookTtsSessionCoordinator.START_RESUME)
            }
            return
        }
        if (!_overlayInfo.value.hasNarration) return
        // Toggling pauses only the owning book; anything else is an explicit
        // switch, which starts this book's narration instead.
        if (overlayHost.book.value?.bookId == bookId && overlayHost.playback.value.hasBook) {
            overlayHost.toggle()
        } else {
            ttsController.stop()
            stopImportedAudiobook()
            startOverlaySession(_uiState.value.savedProgress?.chapterIndex ?: 0)
        }
    }

    /** Source-aware chapter seek for the Listen sheet. */
    fun seekListenChapter(bookId: String, chapterIndex: Int) {
        if (!_listenSource.value.isOverlay()) {
            val active = playbackState.value
            if (active.playbackSource == "AUDIOBOOK_TTS" && active.bookId == bookId && !active.sessionFinished) {
                selectChapter(chapterIndex)
            } else {
                start(bookId, BookTtsSessionCoordinator.START_CHAPTER, chapterIndex)
            }
            return
        }
        // No TTS fallback: a chapter without narration in narration mode is
        // unreachable by tapping (the sheet disables it), so reaching here
        // with one only resolves to the nearest narrated chapter.
        if (!_overlayInfo.value.hasNarration) return
        ttsController.stop()
        stopImportedAudiobook()
        startOverlaySession(chapterIndex)
    }

    /** Source-aware speed for the Listen sheet. */
    fun setListenSpeed(speed: Float) {
        if (_listenSource.value.isOverlay()) {
            overlayHost.setSpeed(speed)
            return
        }
        val pitch = _uiState.value.savedProgress?.pitch ?: loadTtsPitch(appContext)
        setParameters(rate = speed, pitch = pitch)
    }

    private fun startOverlaySession(chapterIndex: Int) {
        scope.launch {
            val started = withContext(Dispatchers.IO) { overlayHost.start(chapterIndex) }
            if (!started) {
                _uiState.value = _uiState.value.copy(error = "This chapter has no narration audio")
            }
        }
    }

    private fun stopImportedAudiobook() {
        when (sharedListeningHandoff(SharedListeningTarget.GENERATED_BOOK_TTS)) {
            SharedListeningHandoff.STOP_AUDIOBOOK -> appContext.startService(
                Intent(appContext, AudiobookPlaybackService::class.java).setAction(ACTION_AUDIOBOOK_STOP),
            )
            SharedListeningHandoff.STOP_TTS -> Unit
        }
    }
    fun previousChunk() = ttsController.skipToPreviousChunk()
    fun nextChunk() = ttsController.skipToNextChunk()

    @UnstableApi
    fun setParameters(rate: Float, pitch: Float) {
        com.aryan.reader.epubreader.saveTtsSpeechRate(appContext, rate)
        com.aryan.reader.epubreader.saveTtsPitch(appContext, pitch)
        ttsController.setPlaybackParameters(rate, pitch)
        val current = _uiState.value.savedProgress ?: return
        val next = current.copy(speechRate = rate, pitch = pitch, updatedAt = System.currentTimeMillis())
        _uiState.value = _uiState.value.copy(savedProgress = next)
        scope.launch(Dispatchers.IO) { repository.saveProgress(next) }
    }

    fun startSleepTimer(minutes: Int) {
        if (_sleepTimerLabel.value != "Sleep") {
            sleepTimerJob?.cancel()
            sleepTimerJob = null
            _sleepTimerRemainingMs.value = 0L
            _sleepTimerLabel.value = "Sleep"

            if (!_listenSource.value.isOverlay()) {
                appContext.startService(
                    Intent(appContext, TtsService::class.java)
                        .setAction(ACTION_BOOK_TTS_CANCEL_SLEEP_TIMER)
                )
            }
            return
        }

        sleepTimerJob?.cancel()

        val overlayMode = _listenSource.value.isOverlay()
        if (!overlayMode) {
            appContext.startService(
                Intent(appContext, TtsService::class.java).apply {
                    action = ACTION_BOOK_TTS_SLEEP_TIMER
                    putExtra(EXTRA_BOOK_TTS_SLEEP_MINUTES, minutes)
                }
            )
        }

        sleepTimerJob = scope.launch {
            var remaining = minutes * 60

            while (remaining > 0) {
                _sleepTimerRemainingMs.value = remaining * 1_000L
                _sleepTimerLabel.value =
                    "${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')}"

                delay(1_000.milliseconds)
                // The countdown follows real speech on either engine: pausing
                // narration pauses the timer, matching the TTS contract.
                val speaking = playbackState.value.isPlaying || overlayHost.playback.value.isPlaying
                remaining = com.aryan.reader.shared.advanceSharedSleepTimer(remaining, speaking)
            }

            _sleepTimerRemainingMs.value = 0L
            _sleepTimerLabel.value = "Sleep"
            sleepTimerJob = null
            if (overlayMode) overlayHost.stop()
        }
    }

    fun previousChapter() = sendChapterAction(ACTION_BOOK_TTS_PREVIOUS_CHAPTER)
    fun nextChapter() = sendChapterAction(ACTION_BOOK_TTS_NEXT_CHAPTER)
    fun selectChapter(index: Int) = sendChapterAction(ACTION_BOOK_TTS_SELECT_CHAPTER, index)

    private fun sendChapterAction(actionName: String, index: Int? = null) {
        appContext.startService(Intent(appContext, TtsService::class.java).apply {
            action = actionName
            index?.let { putExtra(EXTRA_BOOK_TTS_CHAPTER_INDEX, it) }
        })
    }

    fun release() {
        sleepTimerJob?.cancel()
        // The overlay host outlives the sheet by design: collapsing the player
        // must not stop narration, so release only drops the TTS binding.
        ttsController.release()
        scope.cancel()
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
internal fun com.aryan.reader.tts.TtsPlaybackManager.TtsState.toSharedTtsPlaybackSnapshot():
    com.aryan.reader.shared.SharedTtsPlaybackSnapshot =
    com.aryan.reader.shared.SharedTtsPlaybackSnapshot(
        playbackSource = playbackSource,
        bookId = bookId,
        bookTitle = bookTitle,
        isPlaying = isPlaying,
        isLoading = isLoading,
        chapterTitle = chapterTitle,
        chapterIndex = chapterIndex,
        totalChapters = totalChapters,
        currentChunkIndex = currentChunkIndex,
        totalChunks = totalChunks,
        bookProgressPercent = bookProgressPercent,
        sessionFinished = sessionFinished,
        sessionEndedByStop = sessionEndedByStop,
        errorMessage = errorMessage,
        transcriptStartIndex = transcriptStartIndex,
        transcriptChunks = transcriptChunks,
    )
