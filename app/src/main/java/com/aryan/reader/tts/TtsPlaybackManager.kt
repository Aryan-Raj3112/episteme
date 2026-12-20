/*
 * Episteme Reader - A native Android document reader.
 * Copyright (C) 2026 Episteme
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 *
 * mail: epistemereader@gmail.com
 */
package com.aryan.reader.tts

import com.aryan.reader.shared.readerTtsChunkLabel
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import timber.log.Timber
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.aryan.reader.MainActivity
import com.aryan.reader.MediaButtonRouting
import com.aryan.reader.R
import com.aryan.reader.logMediaTransport
import com.aryan.reader.mediaButtonKeyEventDetails
import com.aryan.reader.playerTransportSnapshot
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import androidx.core.net.toUri
import com.aryan.reader.paginatedreader.TimedWord
import com.aryan.reader.paginatedreader.TtsChunk
import com.aryan.reader.shared.LocalTtsInterruptionAction
import com.aryan.reader.shared.LocalTtsInterruptionEvent
import com.aryan.reader.shared.LocalTtsInterruptionState
import com.aryan.reader.shared.TTS_PLAYBACK_SOURCE_AUDIOBOOK
import com.aryan.reader.shared.parseSpendGuardSentinel
import com.aryan.reader.shared.reduce
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal fun stableSortedIntSnapshot(values: Collection<Int>): List<Int> {
    return try {
        values.toTypedArray().sorted()
    } catch (e: RuntimeException) {
        Timber.tag(TTS_CHUNK_NAV_DIAG_TAG).w(e, "Failed to snapshot TTS cache keys")
        emptyList()
    }
}

val START_TTS_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.START")
val STOP_TTS_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.STOP")
val CHANGE_SPEAKER_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.CHANGE_SPEAKER")
val FLUSH_PREFETCH_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.FLUSH_PREFETCH")
private val STATE_UPDATE_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.STATE_UPDATE")
val CHANGE_TTS_MODE_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.CHANGE_MODE")
val SLICE_CURRENT_AND_RELOAD_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.SLICE_AND_RELOAD")
val SET_PLAYBACK_PARAMS_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.SET_PLAYBACK_PARAMS")
val SKIP_TO_PREVIOUS_TTS_CHUNK_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.SKIP_TO_PREVIOUS_CHUNK")
val SKIP_TO_NEXT_TTS_CHUNK_COMMAND: SessionCommand
    get() = ttsSessionCommand("com.aryan.reader.tts.SKIP_TO_NEXT_CHUNK")
const val TTS_NOTIFICATION_DIAG_TAG = "TTS_NOTIFICATION_DIAG"
const val TTS_CHUNK_NAV_DIAG_TAG = "TTS_CHUNK_NAV_DIAG"

const val KEY_TEXT_CHUNKS = "KEY_TEXT_CHUNKS"
const val KEY_SPOKEN_TEXT_CHUNKS = "KEY_SPOKEN_TEXT_CHUNKS"
const val KEY_SOURCE_CFIS = "KEY_SOURCE_CFIS"
const val KEY_START_OFFSETS = "KEY_START_OFFSETS"
const val KEY_SPEAKER_ID = "KEY_SPEAKER_ID"
const val KEY_BOOK_TITLE = "KEY_BOOK_TITLE"
const val KEY_CHAPTER_TITLE = "KEY_CHAPTER_TITLE"
const val KEY_COVER_IMAGE_URI = "KEY_COVER_IMAGE_URI"
const val KEY_TTS_MODE = "KEY_TTS_MODE"
const val KEY_WORD_TIMESTAMPS = "KEY_WORD_TIMESTAMPS"
const val KEY_WORD_OFFSETS = "KEY_WORD_OFFSETS"
const val KEY_PLAYBACK_SOURCE = "KEY_PLAYBACK_SOURCE"
const val KEY_AUTH_TOKEN = "KEY_AUTH_TOKEN"
const val KEY_CHAPTER_INDEX = "KEY_CHAPTER_INDEX"
const val KEY_TOTAL_CHAPTERS = "KEY_TOTAL_CHAPTERS"
const val KEY_CONTINUE_SESSION = "KEY_CONTINUE_SESSION"
const val KEY_BOOK_ID = "KEY_BOOK_ID"
const val KEY_PAGE_INDEX = "KEY_PAGE_INDEX"
const val KEY_START_CHUNK_INDEX = "KEY_START_CHUNK_INDEX"

private const val PREFETCH_LOOKAHEAD = 5
private const val TTS_SESSION_ACTIVITY_REQUEST_CODE = 4207
private const val TTS_STREAM_WAV_HEADER_BYTES = 44L
private const val NO_DEFERRED_TRANSITION_PREFETCH_GENERATION = -1
private const val TTS_MISSING_CHUNK_RETRY_DELAY_MS = 1_000L

/**
 * How long a chunk start waits for audio focus to come back before giving up visibly.
 * Two 600 ms attempts cover the interruption callbacks a hand-off normally waits out.
 */
private const val LOCAL_TTS_FOCUS_RETRY_DELAY_MS = 600L
private const val LOCAL_TTS_FOCUS_RETRY_ATTEMPTS = 2
internal const val MAX_CHUNK_GENERATION_FAILURES = 2

private fun ttsSessionCommand(action: String): SessionCommand {
    return SessionCommand(action, Bundle.EMPTY)
}

internal fun resolveTtsChunkSkipTarget(
    currentChunkIndex: Int,
    totalChunks: Int,
    direction: Int
): Int? = com.aryan.reader.shared.resolveSharedTtsChunkSkipTarget(
    currentChunkIndex = currentChunkIndex,
    totalChunks = totalChunks,
    direction = direction,
)

internal fun resolveTtsStartChunkIndex(
    requestedChunkIndex: Int,
    totalChunks: Int
): Int = com.aryan.reader.shared.resolveSharedTtsStartChunkIndex(requestedChunkIndex, totalChunks)

internal fun resolveTtsTranscriptWindow(currentIndex: Int, chunkCount: Int): Pair<Int, IntRange> =
    com.aryan.reader.shared.resolveSharedTtsTranscriptWindow(currentIndex, chunkCount)

internal fun resolveReusableTtsPlaylistIndex(
    playlistIndex: Int?,
    direction: Int
): Int? = com.aryan.reader.shared.resolveSharedTtsReusablePlaylistIndex(
    playlistIndex = playlistIndex,
    direction = direction,
)

internal fun shouldAdvanceToTtsPlaylistChunk(
    currentChunkIndex: Int,
    playlistChunkIndex: Int?,
    skippedChunkIndices: Set<Int> = emptySet()
): Boolean {
    return playlistChunkIndex == resolveNextPlayableTtsChunkIndex(
        currentChunkIndex = currentChunkIndex,
        totalChunks = maxOf(playlistChunkIndex?.plus(1) ?: 0, currentChunkIndex + 2),
        skippedChunkIndices = skippedChunkIndices
    )
}

internal fun shouldStartTtsTransitionPrefetch(
    currentGeneration: Int,
    deferredGeneration: Int
): Boolean {
    return currentGeneration != deferredGeneration
}

internal fun shouldUseSeparateTtsMediaButtonPreferences(): Boolean {
    // Media3 1.8.0 can crash its legacy bridge when a separate one-button custom media layout is published.
    return false
}

internal fun shouldPublishTtsTransportButtonsInCustomLayout(): Boolean {
    // Keep the legacy bridge away from indexing custom transport actions against Media3 media button preferences.
    return false
}

internal fun buildTtsNotificationContextLabel(
    chapterTitle: String?,
    chapterIndex: Int?,
    totalChapters: Int?,
    bookProgressPercent: Int?,
    currentChunkIndex: Int,
    totalChunks: Int
): String {
    val chunkLabel = readerTtsChunkLabel(currentChunkIndex, totalChunks)
    return buildString {
        if (chapterIndex != null && totalChapters != null) {
            append("Chapter ${chapterIndex + 1} of $totalChapters")
            if (!chapterTitle.isNullOrBlank()) append(": $chapterTitle")
        } else if (!chapterTitle.isNullOrBlank()) {
            append(chapterTitle)
        }
        if (bookProgressPercent != null) {
            if (isNotEmpty()) append(" - ")
            append("$bookProgressPercent%")
        }
        if (chunkLabel != null) {
            if (isNotEmpty()) append(" - ")
            append(chunkLabel)
        }
    }.ifBlank { chapterTitle ?: chunkLabel ?: "TTS" }
}

internal fun shouldStopTtsPrefetchAfterMissingChunk(
    isLoaded: Boolean,
    playlistIndex: Int?
): Boolean {
    return !isLoaded && playlistIndex == null
}

internal fun shouldSkipExistingTtsPrefetchLoop(
    currentChunkIndex: Int,
    lastPrefetchIndex: Int,
    isLoopActive: Boolean,
    nextChunkLoaded: Boolean,
    nextChunkPrefetching: Boolean
): Boolean {
    return currentChunkIndex == lastPrefetchIndex &&
        isLoopActive &&
        (nextChunkLoaded || nextChunkPrefetching)
}

internal fun canExposeTtsChunkInPlaylist(
    targetChunkIndex: Int,
    playlistChunkIds: List<Int>
): Boolean = com.aryan.reader.shared.canExposeSharedTtsChunkInPlaylist(
    targetChunkIndex = targetChunkIndex,
    playlistChunkIds = playlistChunkIds,
)

internal fun resolveContiguousTtsPlaylistInsertPosition(
    targetChunkIndex: Int,
    playlistChunkIds: List<Int>
): Int? = com.aryan.reader.shared.resolveSharedTtsContiguousPlaylistInsertPosition(
    targetChunkIndex = targetChunkIndex,
    playlistChunkIds = playlistChunkIds,
)

internal fun shouldWaitForInFlightTtsSkip(
    direction: Int,
    isTargetPrefetching: Boolean,
    targetPlaylistIndex: Int?
): Boolean = com.aryan.reader.shared.shouldWaitForSharedInFlightTtsSkip(
    direction = direction,
    isTargetPrefetching = isTargetPrefetching,
    targetPlaylistIndex = targetPlaylistIndex,
)

@Suppress("UNUSED_PARAMETER")
internal fun resolveNextPlayableTtsChunkIndex(
    currentChunkIndex: Int,
    totalChunks: Int,
    skippedChunkIndices: Set<Int>
): Int? {
    if (totalChunks <= 0 || currentChunkIndex !in -1 until totalChunks) return null
    return (currentChunkIndex + 1).takeIf { it in 0 until totalChunks }
}

internal fun shouldGiveUpTtsChunkGeneration(
    failureCount: Int,
    maxFailures: Int = MAX_CHUNK_GENERATION_FAILURES
): Boolean = com.aryan.reader.shared.shouldGiveUpSharedTtsChunkGeneration(
    failureCount = failureCount,
    maxFailures = maxFailures,
)

/**
 * A natural completion is an event, not a repeatable flag.
 *
 * Both completion detectors (streamed-progress tracking and ExoPlayer STATE_ENDED) plus the
 * direct-local utterance listener can report the same chapter end, and a continuation start
 * carries [TtsState.completionCount] forward. Advancing only on a true `alreadyFinished` -> false
 * transition keeps the count one-per-chapter so a watcher never advances twice for one chapter.
 */
internal fun nextTtsCompletionCount(current: Long, alreadyFinished: Boolean): Long =
    if (alreadyFinished) current else current + 1

internal fun shouldRetryPrematureTtsStreamTransition(
    transitionReason: Int,
    previousUriScheme: String?,
    previousStreamFinished: Boolean
): Boolean {
    return transitionReason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
        previousUriScheme == "ttsstream" &&
        !previousStreamFinished
}

internal fun resolveTtsStreamPcmDurationMs(totalBytes: Long): Long? =
    com.aryan.reader.shared.resolveSharedTtsStreamPcmDurationMs(totalBytes)

internal fun estimateTtsNotificationDurationMs(
    text: String,
    currentPositionMs: Long = 0L
): Long? = com.aryan.reader.shared.estimateSharedTtsNotificationDurationMs(
    text = text,
    currentPositionMs = currentPositionMs,
)

internal fun resolveWavFileDurationMs(file: File): Long? {
    if (!file.exists() || file.length() <= TTS_STREAM_WAV_HEADER_BYTES) return null
    return try {
        val header = ByteArray(TTS_STREAM_WAV_HEADER_BYTES.toInt())
        val bytesRead = file.inputStream().use { it.read(header) }
        if (bytesRead < header.size) return null

        val riff = String(header, 0, 4, Charsets.US_ASCII)
        val wave = String(header, 8, 4, Charsets.US_ASCII)
        if (riff != "RIFF" || wave != "WAVE") return null

        val byteRate = java.nio.ByteBuffer.wrap(header, 28, 4)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .int
        if (byteRate <= 0) return null

        val headerDataSize = java.nio.ByteBuffer.wrap(header, 40, 4)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .int
            .toLong()
            .takeIf { it > 0L && it < file.length() }
        val audioBytes = headerDataSize ?: (file.length() - TTS_STREAM_WAV_HEADER_BYTES)
        ((audioBytes * 1_000L) / byteRate).coerceAtLeast(1L)
    } catch (e: Exception) {
        Timber.tag("TTS_CLOUD_DIAG").w(e, "Failed to read WAV duration for ${file.name}")
        null
    }
}

@UnstableApi
class TtsPlaybackManager(
    context: Context,
    private val player: Player,
    private val generateAudioChunk: suspend (bookTitle: String, chapterTitle: String?, chunkIndex: Int, totalChunks: Int, textChunk: String, speakerId: String, mode: TtsMode, authToken: String?) -> TtsAudioData,
    private val onResetContext: () -> Unit,
    // The continuation flag lets the service skip the "preparing" notification swap on a chapter
    // hand-off: the media notification is already up, and replacing it there is what makes OEM
    // media cards drop and rebuild the card at every chapter change.
    private val onPlaybackSessionPreparing: (bookTitle: String?, chapterTitle: String?, continuation: Boolean) -> Unit = { _, _, _ -> },
    private val onPlaybackSessionStopped: () -> Unit = {},
    private val onExplicitStopRequested: () -> Unit = {}
) : MediaSession.Callback, Player.Listener, DirectLocalTtsListener, DirectLocalTtsAudioFocusListener {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var mediaSession: MediaSession? = null
    private val prefetchingJobs = java.util.concurrent.ConcurrentHashMap<Int, Job>()
    private var wordTrackingJob: Job? = null
    private var preparationJob: Job? = null
    private var prefetchLoopJob: Job? = null
    private val playbackGeneration = AtomicInteger(0)
    private val chunkNavLogSequence = AtomicInteger(0)
    private val deferredTransitionPrefetchGeneration = AtomicInteger(
        NO_DEFERRED_TRANSITION_PREFETCH_GENERATION
    )
    private var lastPrefetchIndex = -1
    private var currentAuthToken: String? = null
    private val loadedChunks: MutableSet<Int> = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())
    private val chunkStreamIds = java.util.concurrent.ConcurrentHashMap<Int, String>()
    private val skippedChunks: MutableSet<Int> = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap())
    private val chunkGenerationFailures = java.util.concurrent.ConcurrentHashMap<Int, AtomicInteger>()

    enum class TtsMode {
        CLOUD, BASE
    }

    data class TtsState(
        val isPlaying: Boolean = false,
        val isLoading: Boolean = false,
        val currentText: String? = null,
        val errorMessage: String? = null,
        val bookId: String? = null,
        val bookTitle: String? = null,
        val chapterTitle: String? = null,
        val chapterIndex: Int? = null,
        val totalChapters: Int? = null,
        val pageIndex: Int? = null,
        val currentChunkIndex: Int = -1,
        val totalChunks: Int = 0,
        val bookProgressPercent: Int? = null,
        val speakerId: String = DEFAULT_SPEAKER_ID,
        val sourceCfi: String? = null,
        val startOffsetInSource: Int = -1,
        val playbackState: Int = Player.STATE_IDLE,
        val sessionEndedByStop: Boolean = false,
        val currentWordSourceCfi: String? = null,
        val currentWordStartOffset: Int = -1,
        val sessionFinished: Boolean = false,
        /**
         * Monotonic event counter: advances once per chapter that finished naturally.
         *
         * [sessionFinished] is a level, so anything watching it for a chapter hand-off has to
         * catch a one-frame edge; a coalesced or clobbered edge silently ended the session
         * ("read-aloud stops when it changes chapter"). This counter survives continuation
         * starts, so a watcher can compare against the last value it handled and can never
         * miss the event. Reset only when a brand-new (non-continued) session starts, so a
         * finished session from another book cannot advance this one.
         */
        val completionCount: Long = 0L,
        val playbackSource: String? = null,
        val ttsMode: String = TtsMode.CLOUD.name,
        val transcriptStartIndex: Int = 0,
        val transcriptChunks: List<String> = emptyList(),
        // USD session spend (credited Cloud TTS only; BYOK/native stay 0).
        // Accumulated from the worker's X-Tts-Cost-Micros header per chunk.
        val cloudSessionSpendMicros: Long = 0L
    )

    private val initialSpeakerId = loadTtsSpeaker(appContext)
    private val initialTtsMode = loadTtsMode(appContext)
    private val _ttsState = MutableStateFlow(
        TtsState(
            speakerId = initialSpeakerId,
            ttsMode = initialTtsMode.name
        )
    )
    val ttsState = _ttsState.asStateFlow()

    private var textChunks: List<TtsChunk> = emptyList()
    private val audioFiles = java.util.concurrent.ConcurrentHashMap<Int, File>()
    private var currentSpeakerId = initialSpeakerId
    private var bookId: String? = null
    private var bookTitle: String? = null
    private var chapterTitle: String? = null
    private var coverImageUri: String? = null
    private var currentTtsMode = initialTtsMode
    private var chapterIndex: Int? = null
    private var totalChapters: Int? = null
    private var pageIndex: Int? = null
    private val directLocalTtsPlayer = DirectLocalTtsPlayer(appContext, this)
    private val directLocalAudioFocusManager = DirectLocalTtsAudioFocusManager(appContext, this)
    private val directLocalPlaybackAnchor = DirectLocalTtsPlaybackAnchor(appContext)
    private var localTtsInterruptionState = LocalTtsInterruptionState()
    private var localSpeechRate = 1f
    private var localSpeechPitch = 1f
    private var localResumeOffset = 0
    private var localLatestRangeOffset = 0
    private var localQueuedThrough = -1
    // A chunk that could not start because audio focus was refused (a transient interruption
    // landing on a chapter hand-off). Held so it can be spoken once focus returns instead of
    // leaving the session silently idle; see startLocalChunk.
    private var pendingLocalSpeak: PendingLocalSpeak? = null
    private var pendingLocalSpeakJob: Job? = null
    private var directLocalPlayerStateInvalidator: (() -> Unit)? = null

    init {
        player.addListener(this)
        _ttsState.onEach { newState ->
            updateSessionControls(newState)
        }.launchIn(scope)
    }

    fun setMediaSession(session: MediaSession) {
        this.mediaSession = session
        updateSessionControls(_ttsState.value)
    }

    fun setDirectLocalPlayerStateInvalidator(invalidator: () -> Unit) {
        directLocalPlayerStateInvalidator = invalidator
        invalidator()
    }

    fun startBookListeningChapter(
        book: com.aryan.reader.audiobook.ListeningBook,
        content: com.aryan.reader.audiobook.ListeningChapterContent,
        startChunkIndex: Int,
        continueSession: Boolean,
        speechRate: Float,
        pitch: Float,
        ttsMode: TtsMode,
        speakerId: String,
        authToken: String?
    ) {
        val args = Bundle().apply {
            putBoolean(KEY_CONTINUE_SESSION, continueSession)
            putFloat("playback_speed", speechRate)
            putFloat("playback_pitch", pitch)
            authToken?.takeIf { it.isNotBlank() }?.let { putString(KEY_AUTH_TOKEN, it) }
        }
        handleStartTts(
            chunks = content.chunks,
            speakerId = speakerId,
            bookId = book.bookId,
            // Canonical cache titles (same strings the Reader TTS path uses)
            // so identical chunks share cloud cache files across surfaces.
            bookTitle = book.cacheTitle,
            chapterTitle = content.chapter.cacheTitle,
            coverImageUri = book.coverPath?.let { File(it).toURI().toString() },
            chapterIndex = content.chapter.index,
            totalChapters = book.chapters.size,
            pageIndex = if (book.type == com.aryan.reader.FileType.PDF) content.chapter.index else null,
            startChunkIndex = startChunkIndex,
            ttsMode = ttsMode,
            playbackSource = TTS_PLAYBACK_SOURCE_AUDIOBOOK,
            args = args
        )
    }

    private fun advancePlaybackGeneration(): Int {
        return playbackGeneration.incrementAndGet()
    }

    private fun currentPlaybackGeneration(): Int {
        return playbackGeneration.get()
    }

    private fun isPlaybackGenerationActive(generation: Int): Boolean {
        return playbackGeneration.get() == generation
    }

    private fun deferTransitionPrefetchForGeneration(generation: Int) {
        deferredTransitionPrefetchGeneration.set(generation)
        logChunkNav(
            "transition-prefetch-defer-set",
            "generation=$generation"
        )
    }

    private fun releaseTransitionPrefetchForGeneration(generation: Int) {
        if (deferredTransitionPrefetchGeneration.compareAndSet(
                generation,
                NO_DEFERRED_TRANSITION_PREFETCH_GENERATION
            )
        ) {
            logChunkNav(
                "transition-prefetch-defer-clear",
                "generation=$generation"
            )
        }
    }

    private fun canStartTransitionPrefetch(): Boolean {
        return shouldStartTtsTransitionPrefetch(
            currentGeneration = currentPlaybackGeneration(),
            deferredGeneration = deferredTransitionPrefetchGeneration.get()
        )
    }

    private fun cancelPrefetchWork() {
        logChunkNav("prefetch-cancel", "activePrefetching=${stableSortedIntSnapshot(prefetchingJobs.keys)} lastPrefetch=$lastPrefetchIndex")
        prefetchLoopJob?.cancel()
        prefetchingJobs.values.forEach { it.cancel() }
        prefetchingJobs.clear()
        lastPrefetchIndex = -1
    }

    private fun logChunkNav(stage: String, details: String) {
        Timber.tag(TTS_CHUNK_NAV_DIAG_TAG).i(
            "navEvent=${chunkNavLogSequence.incrementAndGet()} stage=$stage $details ${cacheSnapshot()}"
        )
    }

    private fun logChunkNavMain(stage: String, details: String) {
        Timber.tag(TTS_CHUNK_NAV_DIAG_TAG).i(
            "navEvent=${chunkNavLogSequence.incrementAndGet()} stage=$stage $details ${playerSnapshot()} ${stateSnapshot()} ${cacheSnapshot()}"
        )
    }

    private fun logChunkNavWarnMain(stage: String, details: String) {
        Timber.tag(TTS_CHUNK_NAV_DIAG_TAG).w(
            "navEvent=${chunkNavLogSequence.incrementAndGet()} stage=$stage $details ${playerSnapshot()} ${stateSnapshot()} ${cacheSnapshot()}"
        )
    }

    private fun playerSnapshot(): String {
        val itemIds = buildList {
            for (index in 0 until player.mediaItemCount) {
                add("$index:${player.getMediaItemAt(index).mediaId}")
            }
        }.joinToString(prefix = "[", postfix = "]")
        return "playerIndex=${player.currentMediaItemIndex} currentMediaId=${player.currentMediaItem?.mediaId} mediaItems=${player.mediaItemCount} playbackState=${player.playbackState} playWhenReady=${player.playWhenReady} isPlaying=${player.isPlaying} items=$itemIds"
    }

    private fun stateSnapshot(): String {
        val state = _ttsState.value
        return "stateChunk=${state.currentChunkIndex}/${state.totalChunks} stateLoading=${state.isLoading} statePlaying=${state.isPlaying} stateFinished=${state.sessionFinished}"
    }

    private fun cacheSnapshot(): String {
        return "generation=${currentPlaybackGeneration()} deferredTransitionPrefetch=${deferredTransitionPrefetchGeneration.get()} lastPrefetch=$lastPrefetchIndex loaded=${stableSortedIntSnapshot(loadedChunks)} skipped=${stableSortedIntSnapshot(skippedChunks)} audio=${stableSortedIntSnapshot(audioFiles.keys)} streams=${stableSortedIntSnapshot(chunkStreamIds.keys)} prefetching=${stableSortedIntSnapshot(prefetchingJobs.keys)}"
    }

    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo
    ): MediaSession.ConnectionResult {
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "MediaSession onConnect. package=${controller.packageName}, uid=${controller.uid}"
        )
        logMediaTransport(
            "tts-on-connect",
            "package=${controller.packageName} uid=${controller.uid} ${mediaTransportSnapshot()}"
        )
        val availableSessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
            .add(START_TTS_COMMAND)
            .add(STOP_TTS_COMMAND)
            .add(CHANGE_SPEAKER_COMMAND)
            .add(CHANGE_TTS_MODE_COMMAND)
            .add(FLUSH_PREFETCH_COMMAND)
            .add(SLICE_CURRENT_AND_RELOAD_COMMAND)
            .add(SET_PLAYBACK_PARAMS_COMMAND)
            .add(SKIP_TO_PREVIOUS_TTS_CHUNK_COMMAND)
            .add(SKIP_TO_NEXT_TTS_CHUNK_COMMAND)
            .build()
        return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
            .setAvailableSessionCommands(availableSessionCommands)
            .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
            .setMediaButtonPreferences(createMediaButtonPreferences())
            .setCustomLayout(createCustomLayout(_ttsState.value))
            .setSessionActivity(createSessionActivity(_ttsState.value))
            .build()
    }

    override fun onMediaButtonEvent(
        mediaSession: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        intent: Intent
    ): Boolean {
        logMediaTransport(
            "tts-on-media-button",
            "package=${controllerInfo.packageName} ${mediaButtonKeyEventDetails(intent)} ${mediaTransportSnapshot()}"
        )
        return super.onMediaButtonEvent(mediaSession, controllerInfo, intent)
    }

    private fun mediaTransportSnapshot(): String {
        return "mode=${currentTtsMode.name} directLocal=${isDirectLocalPlayback()} " +
            "localPlaying=${localIsPlaying()} localLoading=${_ttsState.value.isLoading} " +
            "localState=${localPlaybackState()} chunk=${_ttsState.value.currentChunkIndex}/${textChunks.size} " +
            "focusHeld=${directLocalAudioFocusManager.isFocusHeld()} focusInterruption=${directLocalAudioFocusManager.isInterruptionActive()} " +
            playerTransportSnapshot(player)
    }

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>
    ): ListenableFuture<List<MediaItem>> {
        return Futures.immediateFuture(mediaItems)
    }

    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle
    ): ListenableFuture<SessionResult> {
        when (customCommand) {
            START_TTS_COMMAND -> {
                val chunks = args.getStringArrayList(KEY_TEXT_CHUNKS) ?: emptyList()
                Timber.d("TtsService: START command received. Size: ${chunks.size}")
                Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
                    "START command received. chunks=${chunks.size}, continueSession=${args.getBoolean(KEY_CONTINUE_SESSION, false)}, source=${args.getString(KEY_PLAYBACK_SOURCE)}, mode=${args.getString(KEY_TTS_MODE)}, chapterIndex=${args.getInt(KEY_CHAPTER_INDEX, -1)}, totalChapters=${args.getInt(KEY_TOTAL_CHAPTERS, -1)}"
                )
                val cfis = args.getStringArrayList(KEY_SOURCE_CFIS)
                val offsets = args.getIntegerArrayList(KEY_START_OFFSETS)
                val spokenTexts = args.getStringArrayList(KEY_SPOKEN_TEXT_CHUNKS)
                val speakerId = args.getString(KEY_SPEAKER_ID, DEFAULT_SPEAKER_ID)
                val bookTitle = args.getString(KEY_BOOK_TITLE)
                val chapterTitle = args.getString(KEY_CHAPTER_TITLE)
                val coverImageUri = args.getString(KEY_COVER_IMAGE_URI)
                val chapterIndex = args.getInt(KEY_CHAPTER_INDEX, -1).takeIf { it >= 0 }
                val totalChapters = args.getInt(KEY_TOTAL_CHAPTERS, -1).takeIf { it > 0 }
                val bookId = args.getString(KEY_BOOK_ID)
                val pageIndex = args.getInt(KEY_PAGE_INDEX, -1).takeIf { it >= 0 }
                val startChunkIndex = args.getInt(KEY_START_CHUNK_INDEX, 0)
                val ttsModeName = args.getString(KEY_TTS_MODE, TtsMode.CLOUD.name)
                val playbackSource = args.getString(KEY_PLAYBACK_SOURCE)
                val ttsMode = resolveTtsModeForCurrentBuild(appContext, ttsModeName)

                val richChunks = if (cfis != null && offsets != null && chunks.size == cfis.size && chunks.size == offsets.size) {
                    chunks.mapIndexed { index, text ->
                        val safeOffset = offsets.getOrNull(index) ?: -1
                        val spokenText = spokenTexts?.getOrNull(index)?.ifBlank { text } ?: text
                        TtsChunk(
                            text = text,
                            sourceCfi = cfis[index],
                            startOffsetInSource = safeOffset,
                            spokenText = spokenText,
                        )
                    }
                } else {
                    chunks.mapIndexed { index, text ->
                        TtsChunk(
                            text = text,
                            sourceCfi = "",
                            startOffsetInSource = -1,
                            spokenText = spokenTexts?.getOrNull(index)?.ifBlank { text } ?: text,
                        )
                    }
                }

                val authToken = args.getString(KEY_AUTH_TOKEN)
                Timber.tag("TTS_CLOUD_DIAG").d("TtsPlaybackManager received START. Token present: ${!authToken.isNullOrBlank()}")
                handleStartTts(richChunks, speakerId, bookId, bookTitle, chapterTitle, coverImageUri, chapterIndex, totalChapters, pageIndex, startChunkIndex, ttsMode, playbackSource, args)
            }
            STOP_TTS_COMMAND -> {
                Timber.d("Received STOP command.")
                Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i("STOP command received.")
                handleStopTts(userInitiated = true)
                onExplicitStopRequested()
            }
            CHANGE_SPEAKER_COMMAND -> {
                val newSpeakerId = args.getString(KEY_SPEAKER_ID, DEFAULT_SPEAKER_ID)
                handleChangeSpeaker(newSpeakerId)
            }
            CHANGE_TTS_MODE_COMMAND -> {
                val newModeName = args.getString(KEY_TTS_MODE, TtsMode.CLOUD.name)
                val newMode = resolveTtsModeForCurrentBuild(appContext, newModeName)
                handleChangeTtsMode(newMode)
            }
            FLUSH_PREFETCH_COMMAND -> {
                if (currentTtsMode == TtsMode.BASE) {
                    restartLocalSpeechFromCurrentPosition()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                Timber.d("Flushing prefetched TTS chunks for new parameters.")
                advancePlaybackGeneration()
                onResetContext()
                cancelPrefetchWork()

                scope.launch(Dispatchers.Main) {
                    val currentIdx = currentChunkIndexFromPlayer()
                    if (currentIdx == C.INDEX_UNSET) return@launch

                    val keysToRemove = loadedChunks.filter { it > currentIdx }
                    withContext(Dispatchers.IO) {
                        keysToRemove.forEach { key ->
                            loadedChunks.remove(key)
                            val file = audioFiles.remove(key)
                            deleteTempFile(file)
                            val streamId = chunkStreamIds.remove(key)
                            if (streamId != null) {
                                StreamRegistry.remove(streamId)
                            }
                        }
                    }

                    val itemsToRemove = mutableListOf<Int>()
                    for (k in 0 until player.mediaItemCount) {
                        val id = player.getMediaItemAt(k).mediaId.toIntOrNull() ?: -1
                        if (id > currentIdx) {
                            itemsToRemove.add(k)
                        }
                    }
                    itemsToRemove.reversed().forEach {
                        player.removeMediaItem(it)
                    }

                    prefetchNextChunkAudio(currentIdx)
                }
            }
            SLICE_CURRENT_AND_RELOAD_COMMAND -> {
                if (currentTtsMode == TtsMode.BASE) restartLocalSpeechFromCurrentPosition()
                else handleSliceAndReload()
            }
            SET_PLAYBACK_PARAMS_COMMAND -> {
                val speed = args.getFloat("speed", 1f)
                val pitch = args.getFloat("pitch", 1f)
                if (currentTtsMode == TtsMode.CLOUD) {
                    scope.launch(Dispatchers.Main) {
                        player.playbackParameters = androidx.media3.common.PlaybackParameters(speed, pitch)
                    }
                } else {
                    localSpeechRate = speed
                    localSpeechPitch = pitch
                    Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i(
                        "parameters-updated rate=$localSpeechRate pitch=$localSpeechPitch playing=${_ttsState.value.isPlaying}"
                    )
                    restartLocalSpeechFromCurrentPosition()
                }
            }
            SKIP_TO_PREVIOUS_TTS_CHUNK_COMMAND -> {
                handleSkipTtsChunk(direction = -1)
            }
            SKIP_TO_NEXT_TTS_CHUNK_COMMAND -> {
                handleSkipTtsChunk(direction = 1)
            }
        }
        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
    }

    fun canSkipToPreviousChunk(): Boolean {
        return canSkipTtsChunk(direction = -1)
    }

    fun canSkipToNextChunk(): Boolean {
        return canSkipTtsChunk(direction = 1)
    }

    fun skipToPreviousChunkFromTransport() {
        handleSkipTtsChunk(direction = -1)
    }

    fun skipToNextChunkFromTransport() {
        handleSkipTtsChunk(direction = 1)
    }

    fun isDirectLocalPlayback(): Boolean = currentTtsMode == TtsMode.BASE && textChunks.isNotEmpty()

    fun playFromTransport() {
        logMediaTransport(
            "tts-transport-play",
            "localPlaying=${_ttsState.value.isPlaying} chunk=${_ttsState.value.currentChunkIndex} ${mediaTransportSnapshot()}"
        )
        if (!isDirectLocalPlayback()) {
            player.play()
            return
        }
        if (_ttsState.value.isPlaying) return
        val chunkIndex = _ttsState.value.currentChunkIndex.takeIf { it in textChunks.indices } ?: return
        if (!directLocalAudioFocusManager.requestFocus()) {
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i("play-from-transport blocked: audio focus not granted")
            logMediaTransport("tts-transport-play-blocked", "reason=focus-not-granted ${mediaTransportSnapshot()}")
            return
        }
        val generation = advancePlaybackGeneration()
        startLocalChunk(chunkIndex, localResumeOffset, generation)
    }

    fun pauseFromTransport() {
        logMediaTransport("tts-transport-pause", mediaTransportSnapshot())
        if (!isDirectLocalPlayback()) {
            player.pause()
            return
        }
        pauseLocalSpeech()
    }

    private fun pauseLocalSpeech() {
        advancePlaybackGeneration()
        directLocalTtsPlayer.stop()
        directLocalPlaybackAnchor.pause()
        localQueuedThrough = -1
        localResumeOffset = localLatestRangeOffset
        clearPendingLocalSpeak()
        _ttsState.update { it.copy(isPlaying = false, isLoading = false) }
        Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i(
            "pause chunk=${_ttsState.value.currentChunkIndex} resumeOffset=$localResumeOffset"
        )
    }

    fun stopFromTransport() {
        logMediaTransport("tts-transport-stop", mediaTransportSnapshot())
        // Transport stop (notification dismissal, headset stop) terminates the complete session
        // for every playback mode so audio can never outlive its session or notification.
        handleStopTts(userInitiated = true)
        onExplicitStopRequested()
    }

    fun stopBookListeningSession() {
        handleStopTts(userInitiated = true)
        onExplicitStopRequested()
    }

    fun localPlaybackState(): Int = when {
        !isDirectLocalPlayback() -> player.playbackState
        _ttsState.value.isLoading -> Player.STATE_BUFFERING
        _ttsState.value.sessionFinished -> Player.STATE_ENDED
        else -> Player.STATE_READY
    }

    fun localIsPlaying(): Boolean = isDirectLocalPlayback() && _ttsState.value.isPlaying

    /**
     * True while the session is producing (or preparing) audio, including the gap between two
     * chapters. System media UIs must never be able to end such a session by clearing its
     * notification, and its notification must stay pinned so they cannot try.
     */
    fun isActivelySpeaking(): Boolean {
        val state = _ttsState.value
        return state.isPlaying || state.isLoading || localIsPlaying()
    }

    /**
     * Stops the silent keep-awake stream after a session finished and no continuation arrived
     * within the service's idle grace. Any later start() restarts it.
     */
    fun pauseLocalPlaybackAnchorForIdle() {
        directLocalPlaybackAnchor.pause()
    }

    private fun canSkipTtsChunk(direction: Int): Boolean {
        val currentIndex = if (currentTtsMode == TtsMode.BASE) {
            _ttsState.value.currentChunkIndex
        } else currentChunkIndexFromPlayer()
            .takeIf { it != C.INDEX_UNSET }
            ?: _ttsState.value.currentChunkIndex
        return resolveTtsChunkSkipTarget(currentIndex, textChunks.size, direction) != null
    }

    private fun handleSkipTtsChunk(direction: Int) {
        if (currentTtsMode == TtsMode.BASE) {
            handleLocalSkip(direction)
            return
        }
        val currentIndex = currentChunkIndexFromPlayer()
            .takeIf { it != C.INDEX_UNSET }
            ?: _ttsState.value.currentChunkIndex
        val targetIndex = resolveTtsChunkSkipTarget(currentIndex, textChunks.size, direction)

        if (targetIndex == null) {
            Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
                "Ignoring chunk skip. direction=$direction, current=$currentIndex, total=${textChunks.size}"
            )
            logChunkNavMain(
                "skip-ignored-boundary",
                "direction=$direction currentChunk=$currentIndex totalChunks=${textChunks.size}"
            )
            return
        }

        val shouldResumePlayback = player.playWhenReady || _ttsState.value.isPlaying
        val targetChunk = textChunks[targetIndex]
        val targetPlaylistIndex = findReusablePlaylistIndexForChunk(targetIndex, direction)
        val targetPrefetchJob = prefetchingJobs[targetIndex]

        if (shouldWaitForInFlightTtsSkip(direction, targetPrefetchJob != null, targetPlaylistIndex)) {
            Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
                "Waiting for in-flight TTS chunk skip. direction=$direction, from=$currentIndex, to=$targetIndex, playWhenReady=$shouldResumePlayback"
            )
            logChunkNavMain(
                "skip-wait-inflight-target",
                "direction=$direction fromChunk=$currentIndex targetChunk=$targetIndex resume=$shouldResumePlayback"
            )
            player.pause()
            wordTrackingJob?.cancel()
            _ttsState.update { it.copy(
                isLoading = true,
                isPlaying = false,
                currentText = targetChunk.text,
                errorMessage = null,
                currentChunkIndex = targetIndex,
                totalChunks = textChunks.size,
                bookProgressPercent = calculateBookProgressPercent(targetIndex),
                sourceCfi = targetChunk.sourceCfi,
                startOffsetInSource = targetChunk.startOffsetInSource,
                currentWordSourceCfi = null,
                currentWordStartOffset = -1,
                sessionFinished = false
            ) }
            val waitGeneration = currentPlaybackGeneration()
            targetPrefetchJob?.invokeOnCompletion { cause ->
                scope.launch(Dispatchers.Main) {
                    if (!isPlaybackGenerationActive(waitGeneration)) return@launch
                    if (cause != null || !loadedChunks.contains(targetIndex)) {
                        logChunkNavMain(
                            "skip-wait-inflight-retry",
                            "targetChunk=$targetIndex cause=${cause?.javaClass?.simpleName}"
                        )
                        val retryGeneration = advancePlaybackGeneration()
                        cancelPrefetchWork()
                        preparationJob?.cancel()
                        player.pause()
                        onResetContext()
                        deferTransitionPrefetchForGeneration(retryGeneration)
                        preparationJob = scope.launch retryPrepare@{
                            try {
                                prepareAndPlayFirstChunk(
                                    startAtIndex = targetIndex,
                                    playWhenReady = shouldResumePlayback,
                                    prefetchAfterPrepare = false
                                )
                                if (!isPlaybackGenerationActive(retryGeneration)) return@retryPrepare
                                clearAudioFilesExcept(retainedChunkIndices = setOf(targetIndex))
                                if (!isPlaybackGenerationActive(retryGeneration)) return@retryPrepare
                                releaseTransitionPrefetchForGeneration(retryGeneration)
                                prefetchNextChunkAudio(targetIndex)
                            } finally {
                                releaseTransitionPrefetchForGeneration(retryGeneration)
                            }
                        }
                        return@launch
                    }
                    val completedPlaylistIndex = findPlaylistIndexForChunk(targetIndex)
                    if (completedPlaylistIndex == null) {
                        logChunkNavMain(
                            "skip-wait-inflight-missing-playlist",
                            "targetChunk=$targetIndex"
                        )
                        insertPreparedContiguousChunksFrom(targetIndex, waitGeneration)
                    }
                    val playlistIndex = findPlaylistIndexForChunk(targetIndex)
                    if (playlistIndex != null) {
                        logChunkNavMain(
                            "skip-wait-inflight-seek",
                            "targetChunk=$targetIndex playlistIndex=$playlistIndex resume=$shouldResumePlayback"
                        )
                        player.seekTo(playlistIndex, 0L)
                        player.playWhenReady = shouldResumePlayback
                        if (shouldResumePlayback) player.play()
                        _ttsState.update { it.copy(isLoading = false, isPlaying = shouldResumePlayback) }
                        prefetchNextChunkAudio(targetIndex)
                    } else {
                        logChunkNavWarnMain(
                            "skip-wait-inflight-no-playlist-target",
                            "targetChunk=$targetIndex"
                        )
                    }
                }
            }
            return
        }

        val newGeneration = advancePlaybackGeneration()
        cancelPrefetchWork()
        preparationJob?.cancel()
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "Skipping TTS chunk. direction=$direction, from=$currentIndex, to=$targetIndex, playWhenReady=$shouldResumePlayback"
        )
        logChunkNavMain(
            "skip-request",
            "direction=$direction fromChunk=$currentIndex targetChunk=$targetIndex resume=$shouldResumePlayback newGeneration=$newGeneration"
        )

        if (targetPlaylistIndex != null) {
            player.pause()
            logChunkNavMain(
                "skip-reuse-before-seek",
                "direction=$direction targetChunk=$targetIndex targetPlaylistIndex=$targetPlaylistIndex"
            )
            _ttsState.update { it.copy(
                isLoading = false,
                isPlaying = false,
                currentText = targetChunk.text,
                errorMessage = null,
                currentChunkIndex = targetIndex,
                totalChunks = textChunks.size,
                bookProgressPercent = calculateBookProgressPercent(targetIndex),
                sourceCfi = targetChunk.sourceCfi,
                startOffsetInSource = targetChunk.startOffsetInSource,
                currentWordSourceCfi = null,
                currentWordStartOffset = -1,
                sessionFinished = false
            ) }
            wordTrackingJob?.cancel()
            player.seekTo(targetPlaylistIndex, 0L)
            prefetchNextChunkAudio(targetIndex)
            player.playWhenReady = shouldResumePlayback
            logChunkNavMain(
                "skip-reuse-after-seek",
                "direction=$direction targetChunk=$targetIndex targetPlaylistIndex=$targetPlaylistIndex resume=$shouldResumePlayback"
            )
            return
        }

        player.pause()
        onResetContext()
        wordTrackingJob?.cancel()
        logChunkNavMain(
            "skip-rebuild-start",
            "direction=$direction targetChunk=$targetIndex resume=$shouldResumePlayback"
        )

        _ttsState.update { it.copy(
            isLoading = true,
            isPlaying = false,
            currentText = targetChunk.text,
            errorMessage = null,
            currentChunkIndex = targetIndex,
            totalChunks = textChunks.size,
            bookProgressPercent = calculateBookProgressPercent(targetIndex),
            sourceCfi = targetChunk.sourceCfi,
            startOffsetInSource = targetChunk.startOffsetInSource,
            currentWordSourceCfi = null,
            currentWordStartOffset = -1,
            sessionFinished = false
        ) }

        deferTransitionPrefetchForGeneration(newGeneration)
        preparationJob = scope.launch {
            try {
                logChunkNav(
                    "skip-rebuild-prepare-job-start",
                    "targetChunk=$targetIndex resume=$shouldResumePlayback"
                )
                prepareAndPlayFirstChunk(
                    startAtIndex = targetIndex,
                    playWhenReady = shouldResumePlayback,
                    prefetchAfterPrepare = false
                )
                if (!isPlaybackGenerationActive(newGeneration)) {
                    logChunkNav(
                        "skip-rebuild-stale-after-prepare",
                        "targetChunk=$targetIndex generation=$newGeneration currentGeneration=${currentPlaybackGeneration()}"
                    )
                    return@launch
                }

                clearAudioFilesExcept(retainedChunkIndices = setOf(targetIndex))
                if (!isPlaybackGenerationActive(newGeneration)) {
                    logChunkNav(
                        "skip-rebuild-stale-after-cleanup",
                        "targetChunk=$targetIndex generation=$newGeneration currentGeneration=${currentPlaybackGeneration()}"
                    )
                    return@launch
                }

                logChunkNav(
                    "skip-rebuild-cleanup-complete",
                    "targetChunk=$targetIndex retained=[$targetIndex]"
                )
                releaseTransitionPrefetchForGeneration(newGeneration)
                prefetchNextChunkAudio(targetIndex)
            } finally {
                releaseTransitionPrefetchForGeneration(newGeneration)
            }
        }
    }

    private fun handleLocalSkip(direction: Int) {
        val currentIndex = _ttsState.value.currentChunkIndex
        val targetIndex = resolveTtsChunkSkipTarget(currentIndex, textChunks.size, direction) ?: return
        val shouldPlay = _ttsState.value.isPlaying || _ttsState.value.isLoading
        val generation = advancePlaybackGeneration()
        directLocalTtsPlayer.stop()
        localResumeOffset = 0
        localLatestRangeOffset = 0
        localQueuedThrough = -1
        if (shouldPlay) {
            startLocalChunk(targetIndex, 0, generation)
        } else {
            publishLocalChunkState(targetIndex, isLoading = false, isPlaying = false)
        }
        Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i(
            "skip direction=$direction from=$currentIndex to=$targetIndex play=$shouldPlay generation=$generation"
        )
    }

    private fun restartLocalSpeechFromCurrentPosition() {
        if (!isDirectLocalPlayback() || !_ttsState.value.isPlaying) return
        val chunkIndex = _ttsState.value.currentChunkIndex.takeIf { it in textChunks.indices } ?: return
        val generation = advancePlaybackGeneration()
        directLocalTtsPlayer.stop()
        localQueuedThrough = -1
        startLocalChunk(chunkIndex, localLatestRangeOffset, generation)
    }

    private fun startLocalChunk(chunkIndex: Int, spokenStartOffset: Int, generation: Int) {
        val chunk = textChunks.getOrNull(chunkIndex) ?: return
        val spokenText = chunk.spokenText.ifBlank { chunk.text }
        val safeOffset = spokenStartOffset.coerceIn(0, spokenText.length)
        if (safeOffset >= spokenText.length) {
            // The resume offset is past this chunk (normal when a pause lands on a chunk boundary
            // and the previous chunk's last word offset is larger than the next chunk). Advance to
            // the next chunk rather than letting handleLocalChunkDone enqueue from the stale
            // localQueuedThrough == -1 and restart the whole page.
            val nextIndex = chunkIndex + 1
            localResumeOffset = 0
            localLatestRangeOffset = 0
            localQueuedThrough = nextIndex - 1
            if (nextIndex in textChunks.indices) {
                startLocalChunk(nextIndex, 0, generation)
            } else {
                handleLocalChunkDone(LocalTtsUtterance(generation, chunkIndex, safeOffset))
            }
            return
        }
        localResumeOffset = safeOffset
        localLatestRangeOffset = safeOffset
        localQueuedThrough = chunkIndex
        if (!directLocalAudioFocusManager.requestFocus()) {
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i(
                "speak-blocked-no-focus chunk=$chunkIndex generation=$generation"
            )
            logMediaTransport("tts-speak-blocked-no-focus", "chunk=$chunkIndex generation=$generation")
            // Do not idle silently here: this path is reachable exactly at a chapter hand-off
            // (focus taken between two chapters), and an idle session with no error and no
            // pending work is indistinguishable from "read-aloud stopped on its own".
            holdLocalSpeakForFocus(chunkIndex, safeOffset, generation)
            return
        }
        pendingLocalSpeak = null
        pendingLocalSpeakJob?.cancel()
        pendingLocalSpeakJob = null
        directLocalPlaybackAnchor.start()
        publishLocalChunkState(chunkIndex, isLoading = true, isPlaying = false)
        updateLocalMediaItem(chunkIndex)
        val id = localTtsUtteranceId(generation, chunkIndex, safeOffset)
        Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i(
            "speak-request id=$id chars=${spokenText.length - safeOffset}"
        )
        directLocalTtsPlayer.speak(
            text = spokenText.substring(safeOffset),
            utteranceId = id,
            rate = localSpeechRate,
            pitch = localSpeechPitch,
            queueMode = android.speech.tts.TextToSpeech.QUEUE_FLUSH
        )
        enqueueLocalLookahead(generation)
    }

    private fun enqueueLocalLookahead(generation: Int) {
        val target = localQueuedThrough + 1
        val chunk = textChunks.getOrNull(target) ?: return
        val spokenText = chunk.spokenText.ifBlank { chunk.text }
        localQueuedThrough = target
        directLocalPlaybackAnchor.start()
        directLocalTtsPlayer.speak(
            text = spokenText,
            utteranceId = localTtsUtteranceId(generation, target, 0),
            rate = localSpeechRate,
            pitch = localSpeechPitch,
            queueMode = android.speech.tts.TextToSpeech.QUEUE_ADD
        )
    }

    private fun publishLocalChunkState(chunkIndex: Int, isLoading: Boolean, isPlaying: Boolean) {
        val chunk = textChunks.getOrNull(chunkIndex) ?: return
        _ttsState.update { it.copy(
            isLoading = isLoading,
            isPlaying = isPlaying,
            currentText = chunk.text,
            errorMessage = null,
            currentChunkIndex = chunkIndex,
            totalChunks = textChunks.size,
            bookProgressPercent = calculateBookProgressPercent(chunkIndex),
            sourceCfi = chunk.sourceCfi,
            startOffsetInSource = chunk.startOffsetInSource,
            currentWordSourceCfi = chunk.sourceCfi,
            currentWordStartOffset = chunk.startOffsetInSource,
            sessionFinished = false
        ) }
    }

    /** A chunk whose start audio focus refused, kept until focus returns. */
    private data class PendingLocalSpeak(
        val chunkIndex: Int,
        val spokenStartOffset: Int,
        val generation: Int,
    )

    /**
     * Audio focus refused a chunk start. Keep the session alive and retry, rather than the old
     * behaviour of publishing an idle state and returning: at a chapter boundary that left the
     * user with no audio, no error and nothing to resume, which read as "TTS stopped by itself".
     *
     * Focus usually returns through [onLocalTtsInterruptionEnded]; the bounded retry below covers
     * a device that never sends that callback, and gives up with a visible error.
     */
    private fun holdLocalSpeakForFocus(chunkIndex: Int, spokenStartOffset: Int, generation: Int) {
        pendingLocalSpeak = PendingLocalSpeak(chunkIndex, spokenStartOffset, generation)
        publishLocalChunkState(chunkIndex, isLoading = true, isPlaying = false)
        pendingLocalSpeakJob?.cancel()
        pendingLocalSpeakJob = scope.launch(Dispatchers.Main) {
            repeat(LOCAL_TTS_FOCUS_RETRY_ATTEMPTS) {
                delay(LOCAL_TTS_FOCUS_RETRY_DELAY_MS)
                val held = pendingLocalSpeak ?: return@launch
                if (!isPlaybackGenerationActive(held.generation)) {
                    pendingLocalSpeak = null
                    return@launch
                }
                if (!directLocalAudioFocusManager.requestFocus()) return@repeat
                pendingLocalSpeak = null
                pendingLocalSpeakJob = null
                startLocalChunk(held.chunkIndex, held.spokenStartOffset, advancePlaybackGeneration())
                return@launch
            }
            val held = pendingLocalSpeak ?: return@launch
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).w("focus-retry-exhausted chunk=${held.chunkIndex}")
            logChunkNavWarnMain("speak-focus-retry-exhausted", "chunk=${held.chunkIndex}")
            pendingLocalSpeak = null
            _ttsState.update { it.copy(
                isLoading = false,
                isPlaying = false,
                errorMessage = appContext.getString(R.string.tts_error_playback, "audio focus")
            ) }
        }
    }

    /** Speaks the held chunk if focus is available now. Returns true when it restarted speech. */
    private fun speakPendingLocalChunk(): Boolean {
        val pending = pendingLocalSpeak ?: return false
        if (!isPlaybackGenerationActive(pending.generation)) {
            pendingLocalSpeak = null
            return false
        }
        if (!directLocalAudioFocusManager.requestFocus()) return false
        pendingLocalSpeak = null
        val retryJob = pendingLocalSpeakJob
        pendingLocalSpeakJob = null
        retryJob?.cancel()
        startLocalChunk(pending.chunkIndex, pending.spokenStartOffset, advancePlaybackGeneration())
        return true
    }

    private fun clearPendingLocalSpeak() {
        pendingLocalSpeak = null
        pendingLocalSpeakJob?.cancel()
        pendingLocalSpeakJob = null
    }

    private fun updateLocalMediaItem(chunkIndex: Int) {
        val chunk = textChunks.getOrNull(chunkIndex) ?: return
        val contextLabel = buildTtsNotificationContextLabel(
            chapterTitle = chapterTitle,
            chapterIndex = chapterIndex,
            totalChapters = totalChapters,
            bookProgressPercent = calculateBookProgressPercent(chunkIndex),
            currentChunkIndex = chunkIndex,
            totalChunks = textChunks.size
        )
        // Prewarm the notification artwork on IO: the loader serves
        // synchronously on Main, and chapter turns otherwise pay a
        // content-resolver read + double decode per chunk.
        com.aryan.reader.MediaNotificationBitmapLoader.prewarm(appContext, coverImageUri?.toUri())
        val metadata = MediaMetadata.Builder()
            .setTitle(bookTitle)
            .setDisplayTitle(bookTitle)
            .setArtist(contextLabel)
            .setSubtitle(chunk.text.replace(Regex("\\s+"), " ").trim().take(180))
            .setArtworkUri(coverImageUri?.toUri())
            .setExtras(Bundle().apply {
                putString("ttsText", chunk.text)
                putString("sourceCfi", chunk.sourceCfi)
                putInt("startOffset", chunk.startOffsetInSource)
            })
            .build()
        // Media3 requires every item placed on ExoPlayer to have a local configuration,
        // even though direct local TTS never asks ExoPlayer to prepare or render it. Keep
        // this synthetic URI solely as the MediaSession/notification metadata carrier.
        player.setMediaItem(
            MediaItem.Builder()
                .setMediaId(chunkIndex.toString())
                .setUri("tts-local://chunk/$chunkIndex")
                .setMediaMetadata(metadata)
                .build()
        )
    }

    override fun onReady(generation: Int, chunkIndex: Int) {
        scope.launch(Dispatchers.Main) {
            if (!isPlaybackGenerationActive(generation) || currentTtsMode != TtsMode.BASE) return@launch
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i("ready generation=$generation chunk=$chunkIndex")
        }
    }

    override fun onStart(utterance: LocalTtsUtterance) {
        scope.launch(Dispatchers.Main) {
            if (!isPlaybackGenerationActive(utterance.generation) || currentTtsMode != TtsMode.BASE) return@launch
            // The look-ahead chunk starts without going through startLocalChunk; without this
            // reset a pause before its first range callback resumed from the previous chunk's
            // last-word offset.
            textChunks.getOrNull(utterance.chunkIndex)?.let { chunk ->
                localLatestRangeOffset = utterance.spokenStartOffset
                    .coerceIn(0, chunk.spokenText.ifBlank { chunk.text }.length)
            }
            publishLocalChunkState(utterance.chunkIndex, isLoading = false, isPlaying = true)
            updateLocalMediaItem(utterance.chunkIndex)
        }
    }

    override fun onRangeStart(utterance: LocalTtsUtterance, start: Int, end: Int) {
        scope.launch(Dispatchers.Main) {
            if (!isPlaybackGenerationActive(utterance.generation) || currentTtsMode != TtsMode.BASE) return@launch
            val chunk = textChunks.getOrNull(utterance.chunkIndex) ?: return@launch
            localLatestRangeOffset = (utterance.spokenStartOffset + start)
                .coerceIn(0, chunk.spokenText.ifBlank { chunk.text }.length)
            val sourceOffset = resolveLocalTtsSourceOffset(
                sourceStartOffset = chunk.startOffsetInSource,
                spokenStartOffset = utterance.spokenStartOffset,
                rangeStart = start,
                visibleTextMatchesSpokenText = chunk.spokenText.ifBlank { chunk.text } == chunk.text
            )
            _ttsState.update { it.copy(
                currentWordSourceCfi = chunk.sourceCfi,
                currentWordStartOffset = sourceOffset
            ) }
        }
    }

    override fun onDone(utterance: LocalTtsUtterance) {
        scope.launch(Dispatchers.Main) {
            if (!isPlaybackGenerationActive(utterance.generation) || currentTtsMode != TtsMode.BASE) return@launch
            handleLocalChunkDone(utterance)
        }
    }

    private fun handleLocalChunkDone(utterance: LocalTtsUtterance) {
        val next = utterance.chunkIndex + 1
        if (next in textChunks.indices) {
            enqueueLocalLookahead(utterance.generation)
        } else {
            localResumeOffset = 0
            localLatestRangeOffset = 0
            localQueuedThrough = -1
            // Audio focus and the silent playback anchor are deliberately kept here. A chapter or
            // page finishing is a hand-off, not the end of listening: the next session's start is
            // asynchronous, and releasing either left the gap without focus/active audio, so a
            // locked device could suspend before the next page/chapter began. Both are released
            // on stop/pause/release or by the service's idle timeout when no continuation comes.
            _ttsState.update { it.copy(
                isLoading = false,
                isPlaying = false,
                currentWordSourceCfi = null,
                currentWordStartOffset = -1,
                sessionFinished = true,
                completionCount = nextTtsCompletionCount(it.completionCount, it.sessionFinished)
            ) }
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i("session-finished chunk=${utterance.chunkIndex}")
        }
    }

    override fun onError(utterance: LocalTtsUtterance?, errorCode: Int) {
        scope.launch(Dispatchers.Main) {
            if (utterance != null && !isPlaybackGenerationActive(utterance.generation)) return@launch
            _ttsState.update { it.copy(
                isLoading = false,
                isPlaying = false,
                errorMessage = appContext.getString(R.string.tts_error_playback, errorCode.toString())
            ) }
        }
    }

    override fun onLocalTtsInterruptionBegan() {
        scope.launch(Dispatchers.Main) {
            if (!isDirectLocalPlayback()) return@launch
            val transition = localTtsInterruptionState.reduce(
                LocalTtsInterruptionEvent.Began(playbackWasActive = localIsPlaying() || _ttsState.value.isLoading)
            )
            localTtsInterruptionState = transition.state
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i("interruption-began action=${transition.action}")
            logMediaTransport(
                "tts-interruption-began",
                "action=${transition.action} wasActive=${transition.state.resumeWhenInterruptionEnds} ${mediaTransportSnapshot()}"
            )
            if (transition.action == LocalTtsInterruptionAction.PAUSE) {
                pauseLocalSpeech()
            }
        }
    }

    override fun onLocalTtsInterruptionEnded(canResume: Boolean) {
        scope.launch(Dispatchers.Main) {
            val transition = localTtsInterruptionState.reduce(
                LocalTtsInterruptionEvent.Ended(systemAllowsResume = canResume)
            )
            localTtsInterruptionState = transition.state
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i("interruption-ended canResume=$canResume action=${transition.action}")
            logMediaTransport(
                "tts-interruption-ended",
                "canResume=$canResume action=${transition.action} ${mediaTransportSnapshot()}"
            )
            if (transition.action == LocalTtsInterruptionAction.RESUME) {
                playFromTransport()
            } else if (canResume && pendingLocalSpeak != null) {
                // The interruption began while nothing was playing (a chapter had just ended),
                // so the policy has nothing to resume; the held chunk still has to be spoken.
                speakPendingLocalChunk()
            }
        }
    }

    override fun onLocalTtsOutputBecameNoisy() {
        scope.launch(Dispatchers.Main) {
            if (!isDirectLocalPlayback()) return@launch
            val transition = localTtsInterruptionState.reduce(
                LocalTtsInterruptionEvent.OutputBecameNoisy(playbackWasActive = localIsPlaying() || _ttsState.value.isLoading)
            )
            localTtsInterruptionState = transition.state
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i("interruption-noisy action=${transition.action}")
            logMediaTransport("tts-interruption-noisy", "action=${transition.action} ${mediaTransportSnapshot()}")
            if (transition.action == LocalTtsInterruptionAction.PAUSE) {
                pauseLocalSpeech()
            }
        }
    }

    private fun handleSliceAndReload() {
        val currentIdx = currentChunkIndexFromPlayer()
        if (currentIdx == C.INDEX_UNSET) return

        player.pause()
        _ttsState.update { it.copy(isLoading = true) }

        advancePlaybackGeneration()
        onResetContext()

        val offset = _ttsState.value.currentWordStartOffset
        val currentChunk = textChunks.getOrNull(currentIdx) ?: return

        preparationJob?.cancel()
        wordTrackingJob?.cancel()
        player.stop()
        player.clearMediaItems()
        cancelPrefetchWork()

        preparationJob = scope.launch {
            clearAudioFiles()
            loadedChunks.clear()

            if (offset == -1) {
                prepareAndPlayFirstChunk(startAtIndex = currentIdx, playWhenReady = false)
                return@launch
            }

            val relativeOffset = (offset - currentChunk.startOffsetInSource).coerceIn(0, currentChunk.text.length)

            if (relativeOffset >= currentChunk.text.length) {
                if (currentIdx + 1 < textChunks.size) {
                    prepareAndPlayFirstChunk(startAtIndex = currentIdx + 1, playWhenReady = false)
                }
                return@launch
            }

            val slicedText = currentChunk.text.substring(relativeOffset)
            val newChunk = currentChunk.copy(
                text = slicedText,
                startOffsetInSource = offset,
                spokenText = slicedText,
            )

            val mutableChunks = textChunks.toMutableList()
            mutableChunks[currentIdx] = newChunk
            textChunks = mutableChunks.toList()

            prepareAndPlayFirstChunk(startAtIndex = currentIdx, playWhenReady = false)
        }
    }

    private fun handleChangeTtsMode(newMode: TtsMode) {
        if (currentTtsMode == newMode) return
        currentTtsMode = newMode
        _ttsState.update { it.copy(ttsMode = newMode.name) }
        Timber.d("TTS Mode changed to $newMode (pending next start)")
    }

    private fun handleStartTts(
        chunks: List<TtsChunk>,
        speakerId: String,
        bookId: String?,
        bookTitle: String?,
        chapterTitle: String?,
        coverImageUri: String?,
        chapterIndex: Int?,
        totalChapters: Int?,
        pageIndex: Int?,
        startChunkIndex: Int,
        ttsMode: TtsMode,
        playbackSource: String?,
        args: Bundle // Added this parameter
    ) {
        if (chunks.isEmpty()) {
            _ttsState.update { it.copy(errorMessage = appContext.getString(R.string.tts_error_no_text)) }
            Timber.tag(TTS_NOTIFICATION_DIAG_TAG).w("handleStartTts aborted because chunks is empty.")
            return
        }
        MediaButtonRouting.recordPlaybackService(appContext, TtsService::class.java.name)

        // --- YOUR SNIPPET START ---
        val authToken = args.getString(KEY_AUTH_TOKEN)
        val continueSession = args.getBoolean(KEY_CONTINUE_SESSION, false)
        val speed = args.getFloat("playback_speed", 1f)
        val pitch = args.getFloat("playback_pitch", 1f)
        localSpeechRate = speed
        localSpeechPitch = pitch

        scope.launch(Dispatchers.Main) {
            if (ttsMode == TtsMode.CLOUD) {
                player.playbackParameters = androidx.media3.common.PlaybackParameters(speed, pitch)
            } else {
                player.playbackParameters = androidx.media3.common.PlaybackParameters(1f, 1f)
            }
        }

        Timber.tag("TTS_CLOUD_DIAG").d("TtsPlaybackManager received START. Token present: ${!authToken.isNullOrBlank()}")
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "handleStartTts. continueSession=$continueSession, chunks=${chunks.size}, startChunkIndex=$startChunkIndex, book='${bookTitle.orEmpty().take(60)}', chapter='${chapterTitle.orEmpty().take(60)}', chapterIndex=$chapterIndex, totalChapters=$totalChapters, mode=$ttsMode, playbackSource=$playbackSource"
        )

        if (!continueSession) {
            Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i("New TTS session. Calling handleStopTts(clearState=false) before start.")
            handleStopTts(clearState = false)
        }

        val startGeneration = advancePlaybackGeneration()
        logChunkNav(
            "start-session",
            "chunks=${chunks.size} startChunk=$startChunkIndex resolvedStart=${resolveTtsStartChunkIndex(startChunkIndex, chunks.size)} continueSession=$continueSession generation=$startGeneration"
        )
        onPlaybackSessionPreparing(bookTitle, chapterTitle, continueSession)

        val effectiveSpeakerId = normalizeTtsSpeakerId(speakerId)

        textChunks = chunks
        currentSpeakerId = effectiveSpeakerId
        currentTtsMode = ttsMode
        this.bookId = bookId
        this.bookTitle = bookTitle
        this.chapterTitle = chapterTitle
        this.coverImageUri = coverImageUri
        this.chapterIndex = chapterIndex
        this.totalChapters = totalChapters
        this.pageIndex = pageIndex

        loadedChunks.clear()
        skippedChunks.clear()
        chunkGenerationFailures.clear()
        lastPrefetchIndex = -1

        val previousState = _ttsState.value
        _ttsState.value = TtsState(
            isLoading = true,
            bookId = bookId,
            bookTitle = bookTitle,
            chapterTitle = chapterTitle,
            chapterIndex = chapterIndex,
            totalChapters = totalChapters,
            pageIndex = pageIndex,
            currentChunkIndex = -1,
            totalChunks = chunks.size,
            bookProgressPercent = calculateBookProgressPercent(-1),
            speakerId = effectiveSpeakerId,
            playbackSource = playbackSource,
            ttsMode = ttsMode.name,
            currentText = if (continueSession) previousState.currentText else null,
            // A chapter continuation keeps the event count alive so the hand-off that started
            // this session is not replayed; a fresh session starts a new count so a finished
            // session from another book can never advance this one.
            completionCount = if (continueSession) previousState.completionCount else 0L,
            // New listen keeps its own spend line; chapter continuations accrue.
            cloudSessionSpendMicros = if (continueSession) previousState.cloudSessionSpendMicros else 0L
        )
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "TTS state set to loading. bookProgress=${_ttsState.value.bookProgressPercent}, currentTextRetained=${_ttsState.value.currentText != null}"
        )

        if (continueSession) {
            Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i("Continuation start. Cancelling prefetch/tracking but keeping player session alive until replacement media is ready.")
            preparationJob?.cancel()
            wordTrackingJob?.cancel()
            prefetchLoopJob?.cancel()
            prefetchingJobs.values.forEach { it.cancel() }
            prefetchingJobs.clear()
            clearPlaylistForContinuation()
        }

        currentAuthToken = authToken
        val resolvedStartChunkIndex = resolveTtsStartChunkIndex(startChunkIndex, chunks.size)
        if (ttsMode == TtsMode.BASE) {
            startLocalChunk(resolvedStartChunkIndex, 0, startGeneration)
            return
        }
        preparationJob = scope.launch {
            prepareAndPlayFirstChunk(startAtIndex = resolvedStartChunkIndex)
        }
    }

    fun forceStopWithError(errorMessage: String) {
        scope.launch(Dispatchers.Main) {
            _ttsState.update { it.copy(
                isLoading = false,
                isPlaying = false,
                errorMessage = errorMessage
            ) }
            handleStopTts(clearState = false)
        }
    }

    private fun handleChangeSpeaker(newSpeakerId: String) {
        val safeSpeakerId = normalizeTtsSpeakerId(newSpeakerId)
        if (currentSpeakerId == safeSpeakerId) return
        currentSpeakerId = safeSpeakerId
        saveTtsSpeaker(appContext, safeSpeakerId)
        _ttsState.update { it.copy(speakerId = safeSpeakerId) }
        Timber.d("Speaker changed to $safeSpeakerId (pending next start)")
    }

    private fun currentChunkIndexFromPlayer(): Int {
        return player.currentMediaItem?.mediaId?.toIntOrNull()
            ?: player.currentMediaItemIndex
    }

    private fun findPlaylistIndexForChunk(chunkIndex: Int): Int? {
        for (index in 0 until player.mediaItemCount) {
            if (player.getMediaItemAt(index).mediaId.toIntOrNull() == chunkIndex) {
                return index
            }
        }
        return null
    }

    private fun playlistChunkIds(): List<Int> {
        return buildList {
            for (index in 0 until player.mediaItemCount) {
                player.getMediaItemAt(index).mediaId.toIntOrNull()?.let(::add)
            }
        }
    }

    private fun preparedChunkPath(chunkIndex: Int): String? {
        val streamId = chunkStreamIds[chunkIndex]
        if (streamId != null) return "ttsstream://$streamId"
        return audioFiles[chunkIndex]?.absolutePath
    }

    private fun insertPreparedContiguousChunksFrom(targetIndex: Int, generation: Int) {
        var nextIndex = targetIndex
        while (nextIndex < textChunks.size && loadedChunks.contains(nextIndex)) {
            val insertPosition = resolveContiguousTtsPlaylistInsertPosition(
                targetChunkIndex = nextIndex,
                playlistChunkIds = playlistChunkIds()
            ) ?: run {
                if (findPlaylistIndexForChunk(nextIndex) == null) {
                    logChunkNavMain(
                        "prefetch-add-defer-non-contiguous",
                        "targetChunk=$nextIndex generation=$generation"
                    )
                }
                return
            }
            val chunk = textChunks.getOrNull(nextIndex) ?: return
            val pathToUse = preparedChunkPath(nextIndex) ?: return
            val mediaItem = createMediaItem(chunk.text, pathToUse, nextIndex, chunk)
            logChunkNavMain(
                "prefetch-add-before",
                "targetChunk=$nextIndex insertPosition=$insertPosition exists=false generation=$generation"
            )
            player.addMediaItem(insertPosition, mediaItem)
            if (currentTtsMode == TtsMode.BASE) {
                val audioFile = audioFiles[nextIndex]
                Timber.tag(TTS_LOCAL_DIAG_TAG).i(
                    "manager-prefetch-playlist-add targetChunk=$nextIndex insertPosition=$insertPosition " +
                        "generation=$generation mediaItems=${player.mediaItemCount} file=${audioFile?.name} fileBytes=${audioFile?.length() ?: -1}"
                )
            }
            logChunkNavMain(
                "prefetch-add-after",
                "targetChunk=$nextIndex insertPosition=$insertPosition generation=$generation"
            )
            nextIndex += 1
        }
    }

    private fun findReusablePlaylistIndexForChunk(chunkIndex: Int, direction: Int): Int? {
        return resolveReusableTtsPlaylistIndex(findPlaylistIndexForChunk(chunkIndex), direction)
    }

    private fun seekToChunkMediaItem(chunkIndex: Int): Boolean {
        val playlistIndex = findPlaylistIndexForChunk(chunkIndex) ?: return false
        logChunkNavMain(
            "seek-to-chunk",
            "chunk=$chunkIndex playlistIndex=$playlistIndex"
        )
        player.seekTo(playlistIndex, 0L)
        return true
    }

    private fun advanceToNextChunkMediaItem(currentChunkIndex: Int): Boolean {
        val nextPlayableChunkIndex = resolveNextPlayableTtsChunkIndex(
            currentChunkIndex = currentChunkIndex,
            totalChunks = textChunks.size,
            skippedChunkIndices = skippedChunks
        )
            ?: run {
                logChunkNavMain(
                    "advance-next-no-target",
                    "currentChunk=$currentChunkIndex totalChunks=${textChunks.size}"
                )
                return false
            }
        val nextPlaylistIndex = findPlaylistIndexForChunk(nextPlayableChunkIndex)
            ?: run {
                logChunkNavMain(
                    "advance-next-missing-playlist-item",
                    "currentChunk=$currentChunkIndex expectedNextChunk=$nextPlayableChunkIndex skipped=${stableSortedIntSnapshot(skippedChunks)}"
                )
                return false
            }
        val nextPlaylistChunkIndex = player.getMediaItemAt(nextPlaylistIndex).mediaId.toIntOrNull()
        if (!shouldAdvanceToTtsPlaylistChunk(currentChunkIndex, nextPlaylistChunkIndex, skippedChunks)) {
            logChunkNavWarnMain(
                "advance-next-refused-non-contiguous",
                "Refusing non-contiguous TTS advance. current=$currentChunkIndex, nextPlaylistChunk=$nextPlaylistChunkIndex"
            )
            return false
        }
        logChunkNavMain(
            "advance-next-seek",
            "currentChunk=$currentChunkIndex nextChunk=$nextPlayableChunkIndex nextPlaylistIndex=$nextPlaylistIndex"
        )
        player.seekTo(nextPlaylistIndex, 0L)
        return true
    }

    fun isCurrentChunkStreaming(): Boolean {
        return player.currentMediaItem?.localConfiguration?.uri?.scheme == "ttsstream"
    }

    fun currentChunkDurationForNotification(currentPositionMs: Long): Long {
        val mediaItem = player.currentMediaItem ?: return C.TIME_UNSET
        if (mediaItem.localConfiguration?.uri?.scheme != "ttsstream") {
            return C.TIME_UNSET
        }

        val streamId = mediaItem.localConfiguration?.uri?.host
            ?: mediaItem.localConfiguration?.uri?.lastPathSegment
        if (streamId != null) {
            val (isFinished, totalBytes) = StreamRegistry.getStreamMetadata(streamId)
            if (isFinished) {
                val durationMs = resolveTtsStreamPcmDurationMs(totalBytes)
                if (durationMs != null) {
                    return durationMs.coerceAtLeast(currentPositionMs.coerceAtLeast(0L))
                }
            }
        }

        val chunkIndex = mediaItem.mediaId.toIntOrNull() ?: currentChunkIndexFromPlayer()
        val chunk = textChunks.getOrNull(chunkIndex)
        val text = chunk?.spokenText?.ifBlank { chunk.text }
            ?: mediaItem.mediaMetadata.extras?.getString("ttsText")
            ?: mediaItem.mediaMetadata.subtitle?.toString()
            ?: return C.TIME_UNSET

        return estimateTtsNotificationDurationMs(text, currentPositionMs) ?: C.TIME_UNSET
    }

    private fun calculateBookProgressPercent(chunkIndex: Int): Int? {
        val chapter = chapterIndex ?: return null
        val chapterCount = totalChapters?.takeIf { it > 0 } ?: return null
        val safeChunkProgress = if (textChunks.isNotEmpty() && chunkIndex >= 0) {
            ((chunkIndex + 1).toDouble() / textChunks.size.toDouble()).coerceIn(0.0, 1.0)
        } else {
            0.0
        }
        return (((chapter.toDouble() + safeChunkProgress) / chapterCount.toDouble()) * 100.0)
            .roundToInt()
            .coerceIn(0, 100)
    }

    private fun markSessionFinishedNaturally(chunkIndex: Int) {
        val currentState = _ttsState.value
        if (currentState.isLoading && currentState.currentChunkIndex == -1) {
            Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d(
                "Ignoring stale streamed completion while a continuation session is loading."
            )
            return
        }

        val safeChunkIndex = if (textChunks.isNotEmpty()) {
            chunkIndex.coerceIn(0, textChunks.lastIndex)
        } else {
            -1
        }

        Timber.tag("TTS_CHAPTER_CHANGE_DIAG").i(
            "Setting sessionFinished = true for naturally completed streamed TTS. chunk=$safeChunkIndex, totalChunks=${textChunks.size}"
        )

        _ttsState.update { it.copy(
            isPlaying = false,
            isLoading = false,
            currentChunkIndex = safeChunkIndex,
            totalChunks = textChunks.size,
            bookProgressPercent = calculateBookProgressPercent(safeChunkIndex),
            currentWordSourceCfi = null,
            currentWordStartOffset = -1,
            sessionFinished = true,
            completionCount = nextTtsCompletionCount(it.completionCount, it.sessionFinished)
        ) }
    }

    private fun clearPlaylistForContinuation() {
        val filesToDelete = audioFiles.values.toList()
        val streamsToRemove = chunkStreamIds.values.toList()
        audioFiles.clear()
        chunkStreamIds.clear()
        loadedChunks.clear()
        skippedChunks.clear()
        chunkGenerationFailures.clear()

        lastPrefetchIndex = -1
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "Cleared continuation temp resources. oldFiles=${filesToDelete.size}, oldStreams=${streamsToRemove.size}"
        )

        scope.launch(Dispatchers.IO) {
            filesToDelete.forEach { deleteTempFile(it) }
            streamsToRemove.forEach { StreamRegistry.remove(it) }
        }
    }

    private suspend fun prepareAndPlayFirstChunk(
        startAtIndex: Int = 0,
        playWhenReady: Boolean = true,
        startAtPosition: Long = 0L,
        prefetchAfterPrepare: Boolean = true,
        retriedAfterRateLimit: Boolean = false
    ) {
        val generation = currentPlaybackGeneration()
        val firstChunk = textChunks.getOrNull(startAtIndex)
        if (firstChunk == null) {
            _ttsState.update { it.copy(isLoading = false, errorMessage = appContext.getString(R.string.tts_error_starting_playback)) }
            onPlaybackSessionStopped()
            return
        }

        val chunkStartTime = System.currentTimeMillis()
        Timber.tag("TTS_CLOUD_DIAG").i("Starting audio generation for first chunk (index=$startAtIndex).")
        if (currentTtsMode == TtsMode.BASE) {
            Timber.tag(TTS_LOCAL_DIAG_TAG).i(
                "manager-first-generate-start chunk=$startAtIndex totalChunks=${textChunks.size} generation=$generation " +
                    "textChars=${firstChunk.text.length} spokenChars=${firstChunk.spokenText.ifBlank { firstChunk.text }.length} " +
                    "speaker=$currentSpeakerId playWhenReady=$playWhenReady startPosition=$startAtPosition"
            )
        }
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "Preparing first chunk. startAtIndex=$startAtIndex, playWhenReady=$playWhenReady"
        )
        logChunkNav(
            "prepare-first-start",
            "chunk=$startAtIndex resume=$playWhenReady startPosition=$startAtPosition prefetchAfterPrepare=$prefetchAfterPrepare generation=$generation"
        )

        val spokenText = firstChunk.spokenText.ifBlank { firstChunk.text }
        val ttsAudioData = generateAudioChunk(bookTitle ?: appContext.getString(R.string.tts_unknown_book), chapterTitle, startAtIndex, textChunks.size, spokenText, currentSpeakerId, currentTtsMode, currentAuthToken)
        val generateElapsedMs = System.currentTimeMillis() - chunkStartTime
        Timber.tag("TTS_CLOUD_DIAG").i("generateAudioChunk returned in ${generateElapsedMs}ms")
        if (currentTtsMode == TtsMode.BASE) {
            Timber.tag(TTS_LOCAL_DIAG_TAG).i(
                "manager-first-generate-complete chunk=$startAtIndex generation=$generation elapsedMs=$generateElapsedMs " +
                    "audioFile=${ttsAudioData.audioFile?.name} fileBytes=${ttsAudioData.audioFile?.length() ?: -1} " +
                    "serverText=${ttsAudioData.serverText != null} error=${ttsAudioData.error}"
            )
        }
        logChunkNav(
            "prepare-first-generated",
            "chunk=$startAtIndex elapsedMs=$generateElapsedMs audioFile=${ttsAudioData.audioFile?.name} streamUri=${ttsAudioData.streamUri} error=${ttsAudioData.error}"
        )
        if (ttsAudioData.costMicros > 0) {
            val currentError = _ttsState.value.errorMessage
            _ttsState.update { it.copy(
                cloudSessionSpendMicros = it.cloudSessionSpendMicros + ttsAudioData.costMicros,
                // A successful chunk clears a stale rate/spend notice (e.g. after auto-retry).
                errorMessage = if (parseSpendGuardSentinel(currentError) != null) null else currentError
            ) }
        }
        if (!isPlaybackGenerationActive(generation)) {
            Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
                "Ignoring stale prepared TTS chunk. chunk=$startAtIndex, generation=$generation, currentGeneration=${currentPlaybackGeneration()}"
            )
            logChunkNav(
                "prepare-first-stale",
                "chunk=$startAtIndex generation=$generation currentGeneration=${currentPlaybackGeneration()}"
            )
            cleanupGeneratedAudioData(ttsAudioData)
            return
        }

        val spendGuard = parseSpendGuardSentinel(ttsAudioData.error)
        if (ttsAudioData.error == "INSUFFICIENT_CREDITS" || spendGuard != null) {
            // RATE_LIMITED retries once automatically after the worker's window;
            // the overlay notice (ttsState.errorMessage) shows the countdown.
            if (spendGuard?.first == "RATE_LIMITED" && !retriedAfterRateLimit) {
                _ttsState.update { it.copy(isLoading = true, errorMessage = ttsAudioData.error) }
                delay(spendGuard.second.coerceIn(1, 120) * 1000L)
                if (isPlaybackGenerationActive(generation)) {
                    prepareAndPlayFirstChunk(startAtIndex, playWhenReady, startAtPosition, prefetchAfterPrepare, retriedAfterRateLimit = true)
                }
                return
            }
            withContext(Dispatchers.Main) {
                if (!isPlaybackGenerationActive(generation)) return@withContext
                _ttsState.update { it.copy(isLoading = false, isPlaying = false, errorMessage = ttsAudioData.error) }
                handleStopTts(clearState = false)
            }
            return
        }

        val audioFile = ttsAudioData.audioFile
        val streamUri = ttsAudioData.streamUri
        val serverText = ttsAudioData.serverText

        if ((audioFile != null || streamUri != null) && serverText != null) {
            chunkGenerationFailures.remove(startAtIndex)
            skippedChunks.remove(startAtIndex)
            if (audioFile != null) {
                audioFiles[startAtIndex] = audioFile
            }
            loadedChunks.add(startAtIndex)

            val updatedChunk = processWordTimings(firstChunk, serverText, ttsAudioData.wordTimings)
            val mutableChunks = textChunks.toMutableList()
            mutableChunks[startAtIndex] = updatedChunk
            textChunks = mutableChunks.toList()

            if (streamUri != null) {
                val uriStr = streamUri.toUri()
                val id = uriStr.host ?: uriStr.lastPathSegment
                if (id != null) chunkStreamIds[startAtIndex] = id
            }
            val pathToUse = streamUri ?: audioFile!!.absolutePath
            val mediaItem = createMediaItem(updatedChunk.text, pathToUse, startAtIndex, updatedChunk)

            withContext(Dispatchers.Main) {
                if (!isPlaybackGenerationActive(generation)) {
                    logChunkNavMain(
                        "prepare-first-stale-main",
                        "chunk=$startAtIndex generation=$generation currentGeneration=${currentPlaybackGeneration()}"
                    )
                    cleanupGeneratedAudioData(ttsAudioData)
                    return@withContext
                }
                val prepStartTime = System.currentTimeMillis()
                logChunkNavMain(
                    "prepare-first-set-media-before",
                    "chunk=$startAtIndex mediaId=${mediaItem.mediaId} resume=$playWhenReady"
                )
                player.setMediaItem(mediaItem)
                player.prepare()
                if (startAtPosition > 0) {
                    player.seekTo(startAtPosition)
                }
                player.playWhenReady = playWhenReady
                val prepareElapsedMs = System.currentTimeMillis() - prepStartTime
                Timber.tag("TTS_CLOUD_DIAG").i("ExoPlayer setMediaItem & prepare called in ${prepareElapsedMs}ms")
                if (currentTtsMode == TtsMode.BASE) {
                    Timber.tag(TTS_LOCAL_DIAG_TAG).i(
                        "manager-first-player-prepared chunk=$startAtIndex generation=$generation prepareElapsedMs=$prepareElapsedMs " +
                            "mediaId=${mediaItem.mediaId} file=${audioFile?.name} fileBytes=${audioFile?.length() ?: -1} " +
                            "playWhenReady=${player.playWhenReady} playbackState=${player.playbackState}"
                    )
                }
                Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
                    "Player prepared for TTS. mediaId=${mediaItem.mediaId}, title='${mediaItem.mediaMetadata.title}', playWhenReady=${player.playWhenReady}, playbackState=${player.playbackState}, mediaItems=${player.mediaItemCount}"
                )
                logChunkNavMain(
                    "prepare-first-set-media-after",
                    "chunk=$startAtIndex mediaId=${mediaItem.mediaId} resume=$playWhenReady prepMs=${System.currentTimeMillis() - prepStartTime}"
                )
                _ttsState.update { it.copy(
                    isLoading = false,
                    isPlaying = playWhenReady,
                    currentText = updatedChunk.text,
                    chapterTitle = chapterTitle,
                    chapterIndex = chapterIndex,
                    totalChapters = totalChapters,
                    currentChunkIndex = startAtIndex,
                    totalChunks = textChunks.size,
                    bookProgressPercent = calculateBookProgressPercent(startAtIndex),
                    sessionFinished = false,
                    sourceCfi = updatedChunk.sourceCfi,
                    startOffsetInSource = updatedChunk.startOffsetInSource
                ) }
            }
            if (!isPlaybackGenerationActive(generation)) return
            if (prefetchAfterPrepare) {
                logChunkNav(
                    "prepare-first-prefetch-request",
                    "chunk=$startAtIndex"
                )
                prefetchNextChunkAudio(startAtIndex)
            }
        } else {
            val failureCount = recordChunkGenerationFailure(startAtIndex)
            logChunkNav(
                "prepare-first-failed",
                "chunk=$startAtIndex failureCount=$failureCount error=${ttsAudioData.error} audioFile=${audioFile?.name} streamUri=$streamUri serverText=${serverText != null}"
            )
            if (shouldGiveUpTtsChunkGeneration(failureCount)) {
                logChunkNav(
                    "prepare-first-required-chunk-failed",
                    "chunk=$startAtIndex failureCount=$failureCount"
                )
            }
            _ttsState.update { it.copy(
                isLoading = false,
                errorMessage = ttsAudioData.error ?: appContext.getString(R.string.tts_error_load_audio)
            ) }
            onPlaybackSessionStopped()
        }
    }

    private fun processWordTimings(
        originalChunk: TtsChunk,
        @Suppress("unused") serverText: String,
        wordTimings: List<WordTimingInfo>?
    ): TtsChunk {
        if (wordTimings.isNullOrEmpty()) {
            return originalChunk
        }
        if (originalChunk.spokenText != originalChunk.text) {
            return originalChunk.copy(timedWords = emptyList())
        }

        val timedWords = mutableListOf<TimedWord>()
        var currentSearchIndex = 0
        wordTimings.forEach { timingInfo ->
            val wordIndex = originalChunk.text.indexOf(timingInfo.word, startIndex = currentSearchIndex, ignoreCase = false)
            if (wordIndex != -1) {
                timedWords.add(
                    TimedWord(
                        word = timingInfo.word,
                        startTime = timingInfo.startTime,
                        startOffset = originalChunk.startOffsetInSource + wordIndex
                    )
                )
                currentSearchIndex = wordIndex + timingInfo.word.length
            } else {
                Timber.w("Could not find server word '${timingInfo.word}' in original chunk text")
            }
        }
        return originalChunk.copy(timedWords = timedWords)
    }

    private fun handleStopTts(clearState: Boolean = true, userInitiated: Boolean = false) {
        Timber.tag("TTS_CLOUD_DIAG").d("handleStopTts called. clearState=$clearState, userInitiated=$userInitiated")
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "handleStopTts. clearState=$clearState, userInitiated=$userInitiated"
        )
        advancePlaybackGeneration()
        onPlaybackSessionStopped()
        onResetContext()
        preparationJob?.cancel()
        wordTrackingJob?.cancel()
        if (userInitiated) directLocalTtsPlayer.shutdown() else directLocalTtsPlayer.stop()
        directLocalAudioFocusManager.abandonFocus()
        directLocalPlaybackAnchor.pause()
        localTtsInterruptionState = LocalTtsInterruptionState()
        localResumeOffset = 0
        localLatestRangeOffset = 0
        localQueuedThrough = -1
        clearPendingLocalSpeak()
        if (clearState) {
            val finalState = TtsState(
                sessionEndedByStop = userInitiated,
                speakerId = currentSpeakerId,
                ttsMode = currentTtsMode.name,
                // Never reset: a watcher compares against the last count it handled, and a
                // counter that fell back to 0 would stop matching on the next session.
                completionCount = _ttsState.value.completionCount
            )
            _ttsState.value = finalState
            updateSessionControls(finalState)
        }

        player.stop()
        player.clearMediaItems()
        textChunks = emptyList()
        bookId = null
        bookTitle = null
        chapterTitle = null
        coverImageUri = null
        chapterIndex = null
        totalChapters = null
        pageIndex = null
        cancelPrefetchWork()
        loadedChunks.clear()
        skippedChunks.clear()
        chunkGenerationFailures.clear()

        scope.launch {
            clearAudioFiles()
        }
    }

    fun stopForAppTaskRemoval() {
        handleStopTts(userInitiated = true)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (currentTtsMode == TtsMode.BASE) return
        val newPlaylistIndex = player.currentMediaItemIndex
        Timber.tag("TTS_CLOUD_DIAG").d("onMediaItemTransition to playlistIndex: $newPlaylistIndex, mediaId: ${mediaItem?.mediaId}, reason: $reason")
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "onMediaItemTransition. playlistIndex=$newPlaylistIndex, mediaId=${mediaItem?.mediaId}, reason=$reason, title='${mediaItem?.mediaMetadata?.title}', playbackState=${player.playbackState}, isPlaying=${player.isPlaying}"
        )
        logChunkNavMain(
            "media-transition",
            "reason=$reason playlistIndex=$newPlaylistIndex mediaId=${mediaItem?.mediaId}"
        )
        if (newPlaylistIndex == C.INDEX_UNSET) return
        if (newPlaylistIndex !in 0 until player.mediaItemCount) {
            logChunkNavWarnMain(
                "media-transition-invalid-playlist-index",
                "playlistIndex=$newPlaylistIndex mediaItems=${player.mediaItemCount} mediaId=${mediaItem?.mediaId}"
            )
            return
        }

        val currentChunkIndex = mediaItem?.mediaId?.toIntOrNull() ?: return

        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && newPlaylistIndex > 0) {
            val previousMediaItem = player.getMediaItemAt(newPlaylistIndex - 1)
            val previousChunkIndex = previousMediaItem.mediaId.toIntOrNull()
            val previousUri = previousMediaItem.localConfiguration?.uri
            val previousStreamId = previousUri?.host ?: previousUri?.lastPathSegment
            val previousStreamFinished = previousStreamId
                ?.let { StreamRegistry.getStreamMetadata(it).first }
                ?: false

            if (previousChunkIndex != null && shouldRetryPrematureTtsStreamTransition(reason, previousUri?.scheme, previousStreamFinished)) {
                logChunkNavWarnMain(
                    "media-transition-retry-premature-stream",
                    "previousChunk=$previousChunkIndex attemptedChunk=$currentChunkIndex previousStreamId=$previousStreamId"
                )
                retryTtsChunkAfterPrematureStreamEnd(previousChunkIndex)
                return
            }
            if (previousChunkIndex != null && !shouldAdvanceToTtsPlaylistChunk(previousChunkIndex, currentChunkIndex, skippedChunks)) {
                val expectedChunkIndex = resolveNextPlayableTtsChunkIndex(
                    currentChunkIndex = previousChunkIndex,
                    totalChunks = textChunks.size,
                    skippedChunkIndices = skippedChunks
                )
                logChunkNavWarnMain(
                    "media-transition-recover-non-contiguous",
                    "previousChunk=$previousChunkIndex attemptedChunk=$currentChunkIndex expectedChunk=$expectedChunkIndex"
                )
                if (expectedChunkIndex != null) {
                    recoverFromNonContiguousAutoTransition(expectedChunkIndex)
                }
                return
            }
        }

        val extras = mediaItem.mediaMetadata.extras
        val newText = extras?.getString("ttsText") ?: mediaItem.mediaMetadata.subtitle?.toString()
        val sourceCfi = extras?.getString("sourceCfi")
        val startOffset = extras?.getInt("startOffset", -1) ?: -1

        _ttsState.update { it.copy(
            currentText = newText,
            chapterTitle = chapterTitle,
            chapterIndex = chapterIndex,
            totalChapters = totalChapters,
            currentChunkIndex = currentChunkIndex,
            totalChunks = textChunks.size,
            bookProgressPercent = calculateBookProgressPercent(currentChunkIndex),
            sessionFinished = false,
            sourceCfi = sourceCfi,
            startOffsetInSource = startOffset
        ) }

        wordTrackingJob?.cancel()
        if (player.isPlaying) {
            wordTrackingJob = scope.launch {
                trackWordByWord()
            }
        }
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && newPlaylistIndex > 0) {
            val previousMediaItem = player.getMediaItemAt(newPlaylistIndex - 1)
            val previousChunkIndex = previousMediaItem.mediaId.toIntOrNull()

            if (previousChunkIndex != null) {
                logChunkNavMain(
                    "media-transition-clean-previous",
                    "currentChunk=$currentChunkIndex previousChunk=$previousChunkIndex previousPlaylistIndex=${newPlaylistIndex - 1}"
                )
                scope.launch(Dispatchers.IO) {
                    val file = audioFiles.remove(previousChunkIndex)
                    deleteTempFile(file)
                    loadedChunks.remove(previousChunkIndex)
                    val streamId = chunkStreamIds.remove(previousChunkIndex)
                    if (streamId != null) {
                        StreamRegistry.remove(streamId)
                    }
                }
            }
        }
        if (!canStartTransitionPrefetch()) {
            logChunkNavMain(
                "media-transition-prefetch-deferred",
                "currentChunk=$currentChunkIndex generation=${currentPlaybackGeneration()} deferredGeneration=${deferredTransitionPrefetchGeneration.get()}"
            )
            return
        }
        prefetchNextChunkAudio(currentChunkIndex)
    }

    private fun scheduleMissingChunkRetry(currentIndex: Int, targetIndex: Int, generation: Int) {
        scope.launch {
            delay(TTS_MISSING_CHUNK_RETRY_DELAY_MS)
            if (!isPlaybackGenerationActive(generation)) return@launch
            if (loadedChunks.contains(targetIndex) || prefetchingJobs.containsKey(targetIndex)) return@launch

            val shouldRetry = withContext(Dispatchers.Main) {
                val activeChunkIndex = currentChunkIndexFromPlayer()
                activeChunkIndex == currentIndex && _ttsState.value.isLoading
            }
            if (!shouldRetry) return@launch

            lastPrefetchIndex = -1
            logChunkNav(
                "prefetch-retry-missing-required-chunk",
                "currentChunk=$currentIndex targetChunk=$targetIndex generation=$generation"
            )
            prefetchNextChunkAudio(currentIndex)
        }
    }

    private fun recoverFromNonContiguousAutoTransition(chunkIndex: Int) {
        val chunk = textChunks.getOrNull(chunkIndex) ?: return
        val shouldResumePlayback = player.playWhenReady || _ttsState.value.isPlaying
        val generation = advancePlaybackGeneration()
        preparationJob?.cancel()
        wordTrackingJob?.cancel()
        cancelPrefetchWork()
        onResetContext()

        _ttsState.update { it.copy(
            isLoading = true,
            isPlaying = false,
            currentText = chunk.text,
            errorMessage = null,
            currentChunkIndex = chunkIndex,
            totalChunks = textChunks.size,
            bookProgressPercent = calculateBookProgressPercent(chunkIndex),
            sourceCfi = chunk.sourceCfi,
            startOffsetInSource = chunk.startOffsetInSource,
            currentWordSourceCfi = null,
            currentWordStartOffset = -1,
            sessionFinished = false
        ) }

        player.pause()
        player.stop()
        player.clearMediaItems()

        preparationJob = scope.launch {
            clearAudioFiles()
            if (!isPlaybackGenerationActive(generation)) return@launch
            prepareAndPlayFirstChunk(
                startAtIndex = chunkIndex,
                playWhenReady = shouldResumePlayback,
                startAtPosition = 0L,
                prefetchAfterPrepare = true
            )
        }
    }

    private fun retryTtsChunkAfterPrematureStreamEnd(chunkIndex: Int) {
        val chunk = textChunks.getOrNull(chunkIndex) ?: return
        val shouldResumePlayback = player.playWhenReady || _ttsState.value.isPlaying
        val generation = advancePlaybackGeneration()
        preparationJob?.cancel()
        wordTrackingJob?.cancel()
        cancelPrefetchWork()
        onResetContext()

        _ttsState.update { it.copy(
            isLoading = true,
            isPlaying = false,
            currentText = chunk.text,
            errorMessage = null,
            currentChunkIndex = chunkIndex,
            totalChunks = textChunks.size,
            bookProgressPercent = calculateBookProgressPercent(chunkIndex),
            sourceCfi = chunk.sourceCfi,
            startOffsetInSource = chunk.startOffsetInSource,
            currentWordSourceCfi = null,
            currentWordStartOffset = -1,
            sessionFinished = false
        ) }

        player.pause()
        player.stop()
        player.clearMediaItems()

        preparationJob = scope.launch {
            clearAudioFiles()
            if (!isPlaybackGenerationActive(generation)) return@launch
            prepareAndPlayFirstChunk(
                startAtIndex = chunkIndex,
                playWhenReady = shouldResumePlayback,
                startAtPosition = 0L,
                prefetchAfterPrepare = true
            )
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (currentTtsMode == TtsMode.BASE) return
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "onIsPlayingChanged. isPlaying=$isPlaying, playbackState=${player.playbackState}, playWhenReady=${player.playWhenReady}, mediaItems=${player.mediaItemCount}, currentIndex=${player.currentMediaItemIndex}"
        )
        logChunkNavMain(
            "is-playing-changed",
            "isPlaying=$isPlaying"
        )
        var nextState = _ttsState.value.copy(isPlaying = isPlaying)

        if (isPlaying) {
            if (nextState.isLoading) {
                nextState = nextState.copy(isLoading = false)
            }
            wordTrackingJob?.cancel()
            wordTrackingJob = scope.launch {
                trackWordByWord()
            }
        } else {
            wordTrackingJob?.cancel()
            nextState = nextState.copy(
                currentWordSourceCfi = null,
                currentWordStartOffset = -1
            )

            val currentChunkIndex = currentChunkIndexFromPlayer()
            val isLastChunkInSession = textChunks.isNotEmpty() && currentChunkIndex == textChunks.size - 1

            if (player.playbackState == Player.STATE_ENDED) {
                Timber.tag("TTS_CHAPTER_CHANGE_DIAG").d("ExoPlayer STATE_ENDED. currentChunkIndex: $currentChunkIndex, isLastChunk: $isLastChunkInSession, totalChunks: ${textChunks.size}")
                Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
                    "Player reached ENDED. currentChunkIndex=$currentChunkIndex, isLastChunk=$isLastChunkInSession, totalChunks=${textChunks.size}, sessionFinishedWillBeSet=${isLastChunkInSession || textChunks.isEmpty()}"
                )
                logChunkNavMain(
                    "player-state-ended",
                    "currentChunk=$currentChunkIndex isLast=$isLastChunkInSession totalChunks=${textChunks.size}"
                )
                val currentMediaItem = player.currentMediaItem
                val currentUri = currentMediaItem?.localConfiguration?.uri
                val currentStreamId = currentUri?.host ?: currentUri?.lastPathSegment
                val currentStreamFinished = currentStreamId
                    ?.let { StreamRegistry.getStreamMetadata(it).first }
                    ?: false
                if (currentUri?.scheme == "ttsstream" && !currentStreamFinished) {
                    logChunkNavWarnMain(
                        "player-ended-retry-premature-stream",
                        "currentChunk=$currentChunkIndex streamId=$currentStreamId"
                    )
                    _ttsState.update { it.copy(isLoading = true, isPlaying = false) }
                    retryTtsChunkAfterPrematureStreamEnd(currentChunkIndex)
                    return
                }
                if (isLastChunkInSession || textChunks.isEmpty()) {
                    Timber.tag("TTS_CHAPTER_CHANGE_DIAG").i("Setting sessionFinished = true")
                    logChunkNavMain(
                        "player-ended-session-finished",
                        "currentChunk=$currentChunkIndex totalChunks=${textChunks.size}"
                    )
                    nextState = nextState.copy(
                        currentChunkIndex = currentChunkIndex,
                        totalChunks = textChunks.size,
                        bookProgressPercent = calculateBookProgressPercent(currentChunkIndex),
                        sessionFinished = true
                    )
                } else {
                    val nextIdx = currentChunkIndex + 1
                    val isPrefetching = prefetchingJobs.containsKey(nextIdx)

                    if (!isPrefetching) {
                        Timber.w("BUFFERING: Stalled at chunk $currentChunkIndex. Restarting prefetch for $nextIdx.")
                        logChunkNavMain(
                            "player-ended-prefetch-restart",
                            "currentChunk=$currentChunkIndex expectedNext=$nextIdx isPrefetching=$isPrefetching"
                        )
                        prefetchNextChunkAudio(currentChunkIndex)
                    }
                    logChunkNavMain(
                        "player-ended-waiting-next",
                        "currentChunk=$currentChunkIndex expectedNext=$nextIdx isPrefetching=$isPrefetching"
                    )
                    nextState = nextState.copy(isLoading = true)
                }
            }
        }

        // Only the fields this callback owns are written, from a fresh read: a completion that
        // landed meanwhile (streamed-progress tracking runs on Main too, but prefetch accounting
        // runs on IO) must not be reverted by a snapshot taken before it.
        _ttsState.update { latest ->
            latest.copy(
                isPlaying = nextState.isPlaying,
                isLoading = nextState.isLoading,
                currentWordSourceCfi = nextState.currentWordSourceCfi,
                currentWordStartOffset = nextState.currentWordStartOffset,
                currentChunkIndex = nextState.currentChunkIndex,
                totalChunks = nextState.totalChunks,
                bookProgressPercent = nextState.bookProgressPercent,
                sessionFinished = latest.sessionFinished || nextState.sessionFinished,
                completionCount = if (nextState.sessionFinished) {
                    nextTtsCompletionCount(latest.completionCount, latest.sessionFinished)
                } else {
                    latest.completionCount
                },
            )
        }

        if (!isPlaying && player.playbackState == Player.STATE_IDLE) {
            if (!nextState.sessionEndedByStop && !nextState.isLoading && preparationJob?.isActive != true) {
                Timber.tag("TTS_CLOUD_DIAG").d("Auto-stopping TTS from onIsPlayingChanged (IDLE and not loading)")
                Timber.tag(TTS_NOTIFICATION_DIAG_TAG).w("Auto-stopping from IDLE/not-loading path.")
                handleStopTts(userInitiated = true)
            } else {
                Timber.tag("TTS_CLOUD_DIAG").d("Ignoring STATE_IDLE in onIsPlayingChanged because isLoading=${nextState.isLoading}, preparationJob.isActive=${preparationJob?.isActive}")
            }
        }
    }

    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
        Timber.tag("TTS_CLOUD_DIAG").e(error, "Player error: [${error.errorCodeName}] ${error.message}")
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).e(error, "Player error. code=${error.errorCodeName}, message=${error.message}")
        _ttsState.update { it.copy(errorMessage = appContext.getString(R.string.tts_error_playback, error.message.orEmpty())) }
        handleStopTts(userInitiated = true)
    }

    private fun prefetchNextChunkAudio(currentIndex: Int) {
        val nextChunkIndex = resolveNextPlayableTtsChunkIndex(
            currentChunkIndex = currentIndex,
            totalChunks = textChunks.size,
            skippedChunkIndices = skippedChunks
        )
        if (shouldSkipExistingTtsPrefetchLoop(
                currentChunkIndex = currentIndex,
                lastPrefetchIndex = lastPrefetchIndex,
                isLoopActive = prefetchLoopJob?.isActive == true,
                nextChunkLoaded = nextChunkIndex?.let { loadedChunks.contains(it) } == true,
                nextChunkPrefetching = nextChunkIndex?.let { prefetchingJobs.containsKey(it) } == true
            )
        ) {
            logChunkNav(
                "prefetch-skip-existing-loop",
                "currentChunk=$currentIndex expectedNext=$nextChunkIndex generation=${currentPlaybackGeneration()}"
            )
            return
        }
        lastPrefetchIndex = currentIndex
        val generation = currentPlaybackGeneration()
        logChunkNav(
            "prefetch-loop-start",
            "currentChunk=$currentIndex generation=$generation"
        )
        if (currentTtsMode == TtsMode.BASE) {
            Timber.tag(TTS_LOCAL_DIAG_TAG).i(
                "manager-prefetch-loop-start currentChunk=$currentIndex generation=$generation lookahead=$PREFETCH_LOOKAHEAD"
            )
        }

        prefetchLoopJob = scope.launch {
            for (i in 1..PREFETCH_LOOKAHEAD) {
                if (!isPlaybackGenerationActive(generation)) {
                    logChunkNav(
                        "prefetch-loop-stale",
                        "currentChunk=$currentIndex generation=$generation currentGeneration=${currentPlaybackGeneration()}"
                    )
                    return@launch
                }
                val targetIndex = currentIndex + i
                if (targetIndex < textChunks.size) {
                    if (skippedChunks.contains(targetIndex)) {
                        logChunkNav("prefetch-target-skip-marked", "currentChunk=$currentIndex targetChunk=$targetIndex generation=$generation")
                        continue
                    }
                    if (prefetchingJobs.containsKey(targetIndex)) {
                        logChunkNav("prefetch-target-skip-inflight", "currentChunk=$currentIndex targetChunk=$targetIndex generation=$generation")
                        continue
                    }
                    if (audioFiles.containsKey(targetIndex)) {
                        logChunkNav("prefetch-target-skip-audio-cache", "currentChunk=$currentIndex targetChunk=$targetIndex generation=$generation")
                        continue
                    }
                    if (loadedChunks.contains(targetIndex)) {
                        logChunkNav("prefetch-target-skip-loaded", "currentChunk=$currentIndex targetChunk=$targetIndex generation=$generation")
                        continue
                    }

                    Timber.d("PlaybackManager: Scheduling prefetch for chunk $targetIndex")
                    logChunkNav(
                        "prefetch-target-schedule",
                        "currentChunk=$currentIndex targetChunk=$targetIndex lookahead=$i generation=$generation"
                    )

                    val job = launch {
                        val nextChunk = textChunks[targetIndex]
                        val prefetchStartTime = System.currentTimeMillis()
                        Timber.tag("TTS_CLOUD_DIAG").i("Starting prefetch generation for chunk $targetIndex")
                        if (currentTtsMode == TtsMode.BASE) {
                            Timber.tag(TTS_LOCAL_DIAG_TAG).i(
                                "manager-prefetch-generate-start targetChunk=$targetIndex currentChunk=$currentIndex " +
                                    "generation=$generation textChars=${nextChunk.text.length} spokenChars=${nextChunk.spokenText.ifBlank { nextChunk.text }.length}"
                            )
                        }
                        logChunkNav(
                            "prefetch-generate-start",
                            "targetChunk=$targetIndex generation=$generation"
                        )

                        val spokenText = nextChunk.spokenText.ifBlank { nextChunk.text }
                        val ttsAudioData = generateAudioChunk(bookTitle ?: appContext.getString(R.string.tts_unknown_book), chapterTitle, targetIndex, textChunks.size, spokenText, currentSpeakerId, currentTtsMode, currentAuthToken)

                        val prefetchElapsedMs = System.currentTimeMillis() - prefetchStartTime
                        Timber.tag("TTS_CLOUD_DIAG").i("Prefetch audio setup for chunk $targetIndex took ${prefetchElapsedMs}ms")
                        if (currentTtsMode == TtsMode.BASE) {
                            Timber.tag(TTS_LOCAL_DIAG_TAG).i(
                                "manager-prefetch-generate-complete targetChunk=$targetIndex generation=$generation elapsedMs=$prefetchElapsedMs " +
                                    "audioFile=${ttsAudioData.audioFile?.name} fileBytes=${ttsAudioData.audioFile?.length() ?: -1} " +
                                    "serverText=${ttsAudioData.serverText != null} error=${ttsAudioData.error}"
                            )
                        }
                        logChunkNav(
                            "prefetch-generate-complete",
                            "targetChunk=$targetIndex generation=$generation elapsedMs=$prefetchElapsedMs audioFile=${ttsAudioData.audioFile?.name} streamUri=${ttsAudioData.streamUri} error=${ttsAudioData.error}"
                        )
                        if (!isPlaybackGenerationActive(generation)) {
                            Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
                                "Ignoring stale prefetched TTS chunk. chunk=$targetIndex, generation=$generation, currentGeneration=${currentPlaybackGeneration()}"
                            )
                            logChunkNav(
                                "prefetch-generate-stale",
                                "targetChunk=$targetIndex generation=$generation currentGeneration=${currentPlaybackGeneration()}"
                            )
                            cleanupGeneratedAudioData(ttsAudioData)
                            return@launch
                        }

                        if (ttsAudioData.costMicros > 0) {
                            _ttsState.update { current ->
                                val currentError = current.errorMessage
                                current.copy(
                                    cloudSessionSpendMicros = current.cloudSessionSpendMicros + ttsAudioData.costMicros,
                                    errorMessage = if (parseSpendGuardSentinel(currentError) != null) null else currentError
                                )
                            }
                        }
                        if (ttsAudioData.error == "INSUFFICIENT_CREDITS" || parseSpendGuardSentinel(ttsAudioData.error) != null) {
                            withContext(Dispatchers.Main) {
                                if (!isPlaybackGenerationActive(generation)) return@withContext
                                _ttsState.update { it.copy(isLoading = false, isPlaying = false, errorMessage = ttsAudioData.error) }
                                handleStopTts(clearState = false)
                            }
                            return@launch
                        }

                        val audioFile = ttsAudioData.audioFile
                        val streamUri = ttsAudioData.streamUri
                        val serverText = ttsAudioData.serverText

                        if ((audioFile != null || streamUri != null) && serverText != null) {
                            chunkGenerationFailures.remove(targetIndex)
                            skippedChunks.remove(targetIndex)
                            val updatedChunk = processWordTimings(nextChunk, serverText, ttsAudioData.wordTimings)
                            withContext(Dispatchers.Main) {
                                if (!isPlaybackGenerationActive(generation)) {
                                    logChunkNavMain(
                                        "prefetch-add-stale-main",
                                        "targetChunk=$targetIndex generation=$generation currentGeneration=${currentPlaybackGeneration()}"
                                    )
                                    cleanupGeneratedAudioData(ttsAudioData)
                                    return@withContext
                                }
                                if (audioFile != null) {
                                    audioFiles[targetIndex] = audioFile
                                }
                                loadedChunks.add(targetIndex)

                                val mutableChunks = textChunks.toMutableList()
                                mutableChunks[targetIndex] = updatedChunk
                                textChunks = mutableChunks.toList()

                                if (streamUri != null) {
                                    val uriStr = streamUri.toUri()
                                    val id = uriStr.host ?: uriStr.lastPathSegment
                                    if (id != null) chunkStreamIds[targetIndex] = id
                                }

                                val wasLoading = _ttsState.value.isLoading

                                if (findPlaylistIndexForChunk(targetIndex) != null) {
                                    logChunkNavMain(
                                        "prefetch-add-skip-existing-playlist",
                                        "targetChunk=$targetIndex generation=$generation"
                                    )
                                } else {
                                    insertPreparedContiguousChunksFrom(targetIndex, generation)
                                }

                                val currentChunkIndex = currentChunkIndexFromPlayer()
                                val isImmediateNextChunk = targetIndex == resolveNextPlayableTtsChunkIndex(
                                    currentChunkIndex = currentChunkIndex,
                                    totalChunks = textChunks.size,
                                    skippedChunkIndices = skippedChunks
                                )

                                if (player.playbackState == Player.STATE_ENDED && player.playWhenReady && isImmediateNextChunk) {
                                    logChunkNavMain(
                                        "prefetch-ended-immediate-next",
                                        "currentChunk=$currentChunkIndex targetChunk=$targetIndex generation=$generation"
                                    )
                                    if (seekToChunkMediaItem(targetIndex)) {
                                        player.play()
                                    }
                                } else if (wasLoading && isImmediateNextChunk) {
                                    logChunkNavMain(
                                        "prefetch-loading-resolved",
                                        "currentChunk=$currentChunkIndex targetChunk=$targetIndex generation=$generation"
                                    )
                                    _ttsState.update { it.copy(isLoading = false) }
                                }
                            }
                        } else {
                            val failureCount = recordChunkGenerationFailure(targetIndex)
                            Timber.e("Prefetch: Failed to download chunk $targetIndex")
                            logChunkNav(
                                "prefetch-generate-failed",
                                "targetChunk=$targetIndex generation=$generation failureCount=$failureCount error=${ttsAudioData.error} audioFile=${audioFile?.name} streamUri=$streamUri serverText=${serverText != null}"
                            )
                            if (shouldGiveUpTtsChunkGeneration(failureCount)) {
                                logChunkNav(
                                    "prefetch-required-chunk-still-missing",
                                    "targetChunk=$targetIndex generation=$generation failureCount=$failureCount"
                                )
                            }
                        }
                    }
                    prefetchingJobs[targetIndex] = job
                    job.invokeOnCompletion {
                        prefetchingJobs.remove(targetIndex, job)
                    }

                    if (i == 1) {
                        job.join()
                        if (!isPlaybackGenerationActive(generation)) {
                            logChunkNav(
                                "prefetch-after-join-stale",
                                "targetChunk=$targetIndex generation=$generation currentGeneration=${currentPlaybackGeneration()}"
                            )
                            return@launch
                        }
                        if (skippedChunks.contains(targetIndex)) {
                            logChunkNav(
                                "prefetch-after-join-skipped",
                                "targetChunk=$targetIndex generation=$generation"
                            )
                            continue
                        }
                        val shouldStopAfterMissingChunk = withContext(Dispatchers.Main) {
                            val playlistIndex = findPlaylistIndexForChunk(targetIndex)
                            shouldStopTtsPrefetchAfterMissingChunk(
                                isLoaded = loadedChunks.contains(targetIndex),
                                playlistIndex = playlistIndex
                            ).also { shouldStop ->
                                if (shouldStop) {
                                    logChunkNavWarnMain(
                                        "prefetch-stop-after-missing-chunk",
                                        "Stopping TTS prefetch after missing immediate next chunk $targetIndex."
                                    )
                                }
                            }
                        }
                        if (shouldStopAfterMissingChunk) {
                            scheduleMissingChunkRetry(
                                currentIndex = currentIndex,
                                targetIndex = targetIndex,
                                generation = generation
                            )
                            return@launch
                        }
                    } else {
                        logChunkNav(
                            "prefetch-target-background",
                            "currentChunk=$currentIndex targetChunk=$targetIndex lookahead=$i generation=$generation"
                        )
                    }
                }
            }
            logChunkNav(
                "prefetch-loop-complete",
                "currentChunk=$currentIndex generation=$generation"
            )
        }
    }

    private fun recordChunkGenerationFailure(chunkIndex: Int): Int {
        return chunkGenerationFailures
            .getOrPut(chunkIndex) { AtomicInteger(0) }
            .incrementAndGet()
    }

    private suspend fun trackWordByWord() {
        var loopCount = 0
        while (true) {
            val currentIdx = withContext(Dispatchers.Main) { player.currentMediaItemIndex }
            val currentMediaItem = withContext(Dispatchers.Main) { player.currentMediaItem } ?: break
            val playbackPosition = withContext(Dispatchers.Main) { player.currentPosition }

            if (loopCount % 20 == 0) {
                withContext(Dispatchers.Main) { player.playbackState }
                withContext(Dispatchers.Main) { player.isPlaying }
            }

            val uri = currentMediaItem.localConfiguration?.uri
            if (uri?.scheme == "ttsstream") {
                val streamId = uri.host ?: uri.lastPathSegment
                if (streamId != null) {
                    val (isFinished, totalBytes) = StreamRegistry.getStreamMetadata(streamId)
                    if (isFinished && totalBytes > 44) {
                        val expectedDurationMs = (totalBytes - 44) / 48

                        if (playbackPosition >= expectedDurationMs) {
                            Timber.tag("TTS_CLOUD_DIAG").i("Stream finished naturally: pos=$playbackPosition, expected=$expectedDurationMs. Transitioning.")
                            withContext(Dispatchers.Main) {
                                if (player.currentMediaItemIndex == currentIdx) {
                                    val finishedChunkIndex = currentMediaItem.mediaId.toIntOrNull()
                                        ?: currentChunkIndexFromPlayer()
                                    logChunkNavMain(
                                        "stream-finished",
                                        "finishedChunk=$finishedChunkIndex playlistIndex=$currentIdx playbackPosition=$playbackPosition expectedDuration=$expectedDurationMs streamId=$streamId"
                                    )
                                    if (advanceToNextChunkMediaItem(finishedChunkIndex)) {
                                        logChunkNavMain(
                                            "stream-finished-advanced",
                                            "finishedChunk=$finishedChunkIndex"
                                        )
                                        player.play()
                                    } else if (resolveTtsChunkSkipTarget(finishedChunkIndex, textChunks.size, direction = 1) != null) {
                                        logChunkNavMain(
                                            "stream-finished-next-missing-prefetch",
                                            "finishedChunk=$finishedChunkIndex expectedNext=${finishedChunkIndex + 1}"
                                        )
                                        _ttsState.update { it.copy(isLoading = true) }
                                        prefetchNextChunkAudio(finishedChunkIndex)
                                    } else {
                                        logChunkNavMain(
                                            "stream-finished-session-finished",
                                            "finishedChunk=$finishedChunkIndex totalChunks=${textChunks.size}"
                                        )
                                        markSessionFinishedNaturally(finishedChunkIndex)
                                        player.pause()
                                    }
                                } else {
                                    logChunkNavMain(
                                        "stream-finished-stale-playlist-index",
                                        "observedPlaylistIndex=$currentIdx currentPlaylistIndex=${player.currentMediaItemIndex} playbackPosition=$playbackPosition expectedDuration=$expectedDurationMs streamId=$streamId"
                                    )
                                }
                            }
                            break
                        }
                    }
                }
            }

            val extras = currentMediaItem.mediaMetadata.extras ?: break
            val sourceCfi = extras.getString("sourceCfi") ?: break

            val timestamps = extras.getDoubleArray(KEY_WORD_TIMESTAMPS)
            val offsets = extras.getIntArray(KEY_WORD_OFFSETS)

            if (timestamps != null && offsets != null) {
                val currentWordIndex = timestamps.indexOfLast { (it * 1000).toLong() <= playbackPosition }
                if (currentWordIndex != -1) {
                    val currentWordOffset = offsets[currentWordIndex]
                    if (_ttsState.value.currentWordStartOffset != currentWordOffset || _ttsState.value.currentWordSourceCfi != sourceCfi) {
                        _ttsState.update { it.copy(
                            currentWordSourceCfi = sourceCfi,
                            currentWordStartOffset = currentWordOffset
                        ) }
                    }
                }
            }

            delay(50)
            loopCount++
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        Timber.tag("TTS_CLOUD_DIAG").d("onPlayWhenReadyChanged: playWhenReady=$playWhenReady, reason=$reason")
        logMediaTransport(
            "tts-play-when-ready-changed",
            "playWhenReady=$playWhenReady reason=$reason ${mediaTransportSnapshot()}"
        )
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        Timber.tag("TTS_CLOUD_DIAG").d("onPositionDiscontinuity: reason=$reason")
    }

    private fun createMediaItem(text: String, path: String, index: Int, chunk: TtsChunk): MediaItem {
        val isStreaming = path.startsWith("ttsstream://")
        val localAudioFile = if (isStreaming) null else File(path)
        // Same prewarm as updateLocalMediaItem: playlist items are built
        // ahead of playback, so the cover is usually cached before Media3
        // asks for it on Main.
        com.aryan.reader.MediaNotificationBitmapLoader.prewarm(appContext, coverImageUri?.toUri())
        val chapterLabel = buildTtsNotificationContextLabel(
            chapterTitle = chapterTitle,
            chapterIndex = chapterIndex,
            totalChapters = totalChapters,
            bookProgressPercent = calculateBookProgressPercent(index),
            currentChunkIndex = index,
            totalChunks = textChunks.size
        )
        val chunkPreview = text
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(180)

        val extras = Bundle().apply {
            putString("ttsText", text)
            putString("sourceCfi", chunk.sourceCfi)
            putInt("startOffset", chunk.startOffsetInSource)
            putString("bookId", bookId)
            putInt("pageIndex", pageIndex ?: -1)
            if (chunk.timedWords.isNotEmpty()) {
                val timestamps = chunk.timedWords.map { it.startTime }.toDoubleArray()
                val offsets = chunk.timedWords.map { it.startOffset }.toIntArray()
                putDoubleArray(KEY_WORD_TIMESTAMPS, timestamps)
                putIntArray(KEY_WORD_OFFSETS, offsets)
            }
        }

        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(bookTitle ?: chapterLabel)
            .setDisplayTitle(bookTitle ?: chapterLabel)
            .setArtist(chapterLabel)
            .setSubtitle(chunkPreview)
            .setDescription(chunkPreview)
            .setArtworkUri(coverImageUri?.toUri())
            .setTrackNumber(index + 1)
            .setTotalTrackCount(textChunks.size)
            .setExtras(extras)

        val durationMs = if (isStreaming) {
            estimateTtsNotificationDurationMs(text)
        } else {
            localAudioFile?.let(::resolveWavFileDurationMs)
        }
        durationMs?.let { metadataBuilder.setDurationMs(it) }

        val metadata = metadataBuilder.build()

        val uri = if (isStreaming) path.toUri() else Uri.fromFile(localAudioFile!!)

        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(index.toString())
            .setMediaMetadata(metadata)
            .build()
    }

    private fun deleteTempFile(file: File?) {
        file?.let {
            if (it.name.startsWith("tts_audio_chunk_") || it.name.startsWith("base_tts_") || it.name.startsWith("tts_live_")) {
                it.delete()
            }
        }
    }

    private fun cleanupGeneratedAudioData(ttsAudioData: TtsAudioData) {
        deleteTempFile(ttsAudioData.audioFile)
        val streamId = ttsAudioData.streamUri
            ?.toUri()
            ?.let { it.host ?: it.lastPathSegment }
        if (streamId != null) {
            StreamRegistry.remove(streamId)
        }
    }

    private suspend fun clearAudioFiles() {
        withContext(Dispatchers.IO) {
            audioFiles.values.forEach { deleteTempFile(it) }
            audioFiles.clear()
            chunkStreamIds.values.forEach { StreamRegistry.remove(it) } // ADDED
            chunkStreamIds.clear() // ADDED
            loadedChunks.clear()
            skippedChunks.clear()
            chunkGenerationFailures.clear()
        }
    }

    private suspend fun clearAudioFilesExcept(retainedChunkIndices: Set<Int>) {
        withContext(Dispatchers.IO) {
            val audioKeysToRemove = audioFiles.keys
                .filter { it !in retainedChunkIndices }
                .toList()
            logChunkNav(
                "clear-audio-except",
                "retained=${retainedChunkIndices.sorted()} removeAudio=$audioKeysToRemove"
            )
            audioKeysToRemove.forEach { chunkIndex ->
                val file = audioFiles.remove(chunkIndex)
                deleteTempFile(file)
                loadedChunks.remove(chunkIndex)
            }

            val streamKeysToRemove = chunkStreamIds.keys
                .filter { it !in retainedChunkIndices }
                .toList()
            streamKeysToRemove.forEach { chunkIndex ->
                val streamId = chunkStreamIds.remove(chunkIndex)
                if (streamId != null) {
                    StreamRegistry.remove(streamId)
                }
            }
        }
    }

    private fun updateSessionControls(state: TtsState) {
        // Media3's legacy MediaSessionCompat updater runs on the main looper and reads the
        // custom layout/media button preferences fields while MediaSession.setCustomLayout and
        // setMediaButtonPreferences mutate them on the caller thread. Hop to the main looper so
        // the swap cannot interleave with createPlaybackStateCompat, which would otherwise crash
        // with IndexOutOfBoundsException when the list shrinks between the size and get reads.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            scope.launch(Dispatchers.Main) { updateSessionControls(state) }
            return
        }
        mediaSession?.let { session ->
            session.setMediaButtonPreferences(createMediaButtonPreferences())
            session.setCustomLayout(createCustomLayout(state))
            session.setSessionActivity(createSessionActivity(state))
        }
        directLocalPlayerStateInvalidator?.invoke()
    }

    private fun createCustomLayout(state: TtsState): List<CommandButton> {
        val stateButton = createStateButton(state)
        if (!shouldPublishTtsTransportButtonsInCustomLayout()) {
            return listOf(stateButton)
        }
        return listOf(
            stateButton,
            createPreviousChunkCommandButton(state),
            createNextChunkCommandButton(state),
            createStopCommandButton()
        )
    }

    private fun createMediaButtonPreferences(): List<CommandButton> {
        return if (shouldUseSeparateTtsMediaButtonPreferences()) {
            createNotificationButtons()
        } else {
            emptyList()
        }
    }

    private fun createNotificationButtons(): List<CommandButton> {
        return listOf(
            createStopCommandButton()
        )
    }

    @Suppress("Deprecation")
    private fun createPreviousChunkCommandButton(state: TtsState): CommandButton {
        val canSkip = resolveTtsChunkSkipTarget(
            currentChunkIndex = state.currentChunkIndex,
            totalChunks = state.totalChunks,
            direction = -1
        ) != null
        return CommandButton.Builder(CommandButton.ICON_PREVIOUS)
            .setDisplayName(appContext.getString(R.string.content_desc_tts_previous_chunk))
            .setSessionCommand(SKIP_TO_PREVIOUS_TTS_CHUNK_COMMAND)
            .setIconResId(R.drawable.skip_previous)
            .setEnabled(canSkip)
            .build()
    }

    @Suppress("Deprecation")
    private fun createNextChunkCommandButton(state: TtsState): CommandButton {
        val canSkip = resolveTtsChunkSkipTarget(
            currentChunkIndex = state.currentChunkIndex,
            totalChunks = state.totalChunks,
            direction = 1
        ) != null
        return CommandButton.Builder(CommandButton.ICON_NEXT)
            .setDisplayName(appContext.getString(R.string.content_desc_tts_next_chunk))
            .setSessionCommand(SKIP_TO_NEXT_TTS_CHUNK_COMMAND)
            .setIconResId(R.drawable.skip_next)
            .setEnabled(canSkip)
            .build()
    }

    private fun createSessionActivity(state: TtsState): PendingIntent {
        val targetCfi = state.currentWordSourceCfi?.takeIf { it.isNotBlank() }
            ?: state.sourceCfi?.takeIf { it.isNotBlank() }
        val targetOffset = state.currentWordStartOffset.takeIf { it >= 0 }
            ?: state.startOffsetInSource.takeIf { it >= 0 }

        val intent = Intent(appContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!state.bookId.isNullOrBlank()) {
                action = ACTION_OPEN_TTS_SESSION
                putExtra(EXTRA_TTS_BOOK_ID, state.bookId)
                state.chapterIndex?.let { putExtra(EXTRA_TTS_CHAPTER_INDEX, it) }
                state.pageIndex?.let { putExtra(EXTRA_TTS_PAGE_INDEX, it) }
                targetCfi?.let { putExtra(EXTRA_TTS_SOURCE_CFI, it) }
                targetOffset?.let { putExtra(EXTRA_TTS_START_OFFSET, it) }
                state.playbackSource?.let { putExtra(EXTRA_TTS_PLAYBACK_SOURCE, it) }
                putExtra(
                    EXTRA_TTS_REQUEST_ID,
                    "tts:${state.bookId}:${targetCfi.orEmpty()}:${targetOffset ?: -1}:" +
                        "${state.chapterIndex ?: -1}:${state.pageIndex ?: -1}",
                )
            } else {
                action = Intent.ACTION_MAIN
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
        }

        return PendingIntent.getActivity(
            appContext,
            TTS_SESSION_ACTIVITY_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    @Suppress("Deprecation")
    private fun createStateButton(state: TtsState): CommandButton {
        val transcriptRange = if (
            state.playbackSource == "AUDIOBOOK_TTS" && state.ttsMode == TtsMode.BASE.name
        ) resolveTtsTranscriptWindow(
            currentIndex = state.currentChunkIndex,
            chunkCount = textChunks.size
        ) else 0 to IntRange.EMPTY
        val bundle = Bundle().apply {
            putBoolean("isPlaying", state.isPlaying)
            putBoolean("isLoading", state.isLoading)
            putInt(
                "playbackState",
                if (isDirectLocalPlayback()) localPlaybackState() else state.playbackState
            )
            putString("errorMessage", state.errorMessage)
            putString("bookId", state.bookId)
            putString("bookTitle", state.bookTitle)
            putString("chapterTitle", state.chapterTitle)
            putInt("chapterIndex", state.chapterIndex ?: -1)
            putInt("totalChapters", state.totalChapters ?: -1)
            putInt("pageIndex", state.pageIndex ?: -1)
            putInt("currentChunkIndex", state.currentChunkIndex)
            putInt("totalChunks", state.totalChunks)
            putInt("bookProgressPercent", state.bookProgressPercent ?: -1)
            putString("speakerId", state.speakerId)
            putString("sourceCfi", state.sourceCfi)
            putInt("startOffset", state.startOffsetInSource)
            putBoolean("sessionEndedByStop", state.sessionEndedByStop)
            putString("currentWordSourceCfi", state.currentWordSourceCfi)
            putInt("currentWordStartOffset", state.currentWordStartOffset)
            putBoolean("sessionFinished", state.sessionFinished)
            putLong("completionCount", state.completionCount)
            putString("playbackSource", state.playbackSource)
            putString("ttsMode", state.ttsMode)
            putInt("transcriptStartIndex", transcriptRange.first)
            putStringArrayList(
                "transcriptChunks",
                ArrayList(transcriptRange.second.map { textChunks[it].text })
            )
        }
        return CommandButton.Builder()
            .setSessionCommand(STATE_UPDATE_COMMAND)
            .setDisplayName("TtsState")
            .setExtras(bundle)
            .build()
    }


    @Suppress("Deprecation")
    private fun createStopCommandButton(): CommandButton {
        return CommandButton.Builder(CommandButton.ICON_STOP)
            .setDisplayName("Stop TTS")
            .setSessionCommand(STOP_TTS_COMMAND)
            .setIconResId(R.drawable.close)
            .build()
    }

    fun release() {
        directLocalPlayerStateInvalidator = null
        player.removeListener(this)
        handleStopTts(userInitiated = true)
        directLocalAudioFocusManager.abandonFocus()
        directLocalPlaybackAnchor.release()
        directLocalTtsPlayer.release()
        Timber.d("TtsPlaybackManager released.")
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        if (currentTtsMode == TtsMode.BASE) return
        val stateName = when (playbackState) {
            Player.STATE_IDLE -> "STATE_IDLE"
            Player.STATE_BUFFERING -> "STATE_BUFFERING"
            Player.STATE_READY -> "STATE_READY"
            Player.STATE_ENDED -> "STATE_ENDED"
            else -> "UNKNOWN"
        }
        Timber.tag("TTS_CLOUD_DIAG").d("ExoPlayer playback state changed: $stateName")
        Timber.tag(TTS_NOTIFICATION_DIAG_TAG).i(
            "onPlaybackStateChanged. state=$stateName, isPlaying=${player.isPlaying}, playWhenReady=${player.playWhenReady}, mediaItems=${player.mediaItemCount}, currentIndex=${player.currentMediaItemIndex}"
        )
    }
}
