package com.aryan.reader.shared

import com.aryan.reader.shared.reader.SharedMediaOverlayPlaybackState

/**
 * What the app is listening to right now, and what that means for reading.
 *
 * Reading a book is navigation, so it must not stop audio: a user who imports an audiobook and
 * its EPUB expects to follow along, and the reader re-owns whatever audio it finds playing. The
 * rule that keeps reading usable is the other half - one voice at a time - which is already the
 * app's single-active-listening-source policy. Put together:
 *
 *  - a live listen session survives entering, paging through and leaving a book;
 *  - reader read-aloud cannot start while a listen session is live, because two synthesized
 *    voices over the same text is not something a reader can follow.
 *
 * "Live" is this file's whole job, and it deliberately includes a *paused* session. A paused
 * audiobook is still open; resuming it must not land on top of read-aloud the reader started
 * while the player sat still. Only an explicit stop, a natural finish or a failure closes it.
 *
 * The state also carries what the reader needs to control the session without leaving the page,
 * so blocking read-aloud never strands the user with audio they cannot pause or stop.
 */

/** The listen surfaces that make the audio busy. Reader read-aloud is absent: it yields, it never blocks. */
enum class SharedListeningActivity {
    IMPORTED_AUDIOBOOK,
    LISTEN_TTS,
    LISTEN_NARRATION,
}

/** Transport actions the in-reader bar can offer, so a host never renders a dead control. */
enum class SharedNowListeningAction {
    TOGGLE_PLAYBACK,

    /** Chapter-level jump: the whole chapter either way. */
    SKIP_BACK,
    SKIP_FORWARD,

    /**
     * One spoken passage (TTS chunk) either way.
     *
     * A generated chapter can run for a long time, so a bar that only offers chapter jumps is
     * useless for the thing a reader actually reaches for mid-chapter: skip this passage and
     * carry on. The Listen sheet already exposes both grains; the in-reader bar is the same
     * session seen from the reader, so it offers both as well.
     */
    SKIP_CHUNK_BACK,
    SKIP_CHUNK_FORWARD,
    STOP,
}

/**
 * The listen session as the reader renders it.
 *
 * @property title the book being listened to; never blank.
 * @property subtitle the chapter being spoken, when the source reports one; the bar supplies a
 *   localized source label otherwise.
 */
data class SharedNowListeningBarState(
    val activity: SharedListeningActivity,
    val bookId: String?,
    val title: String,
    val subtitle: String?,
    val isPlaying: Boolean,
    val isLoading: Boolean,
    val progress: Float,
    val actions: Set<SharedNowListeningAction>,
)

/**
 * Whether the reader may start read-aloud.
 *
 * An enum rather than a boolean so call sites read as intent, and so a future third state (cloud
 * read-aloud unavailable, say) does not have to be re-derived by every host.
 */
enum class SharedReaderTtsAvailability {
    AVAILABLE,

    /** A listen session is live; starting read-aloud would mean two voices at once. */
    BLOCKED_BY_LISTEN,
}

/**
 * A host's Listen projection as the engine snapshot this file reads.
 *
 * Android's TTS engine publishes [SharedTtsPlaybackSnapshot] itself. iOS derives a
 * [SharedBookTtsListenState] from the same shared engine and keeps the book title on its
 * coordinator, so the two hosts meet here instead of each growing its own live-session rule.
 *
 * @param bookTitle the title the coordinator started the session with; the engine's own state
 *   carries no title.
 */
fun SharedBookTtsListenState.toSharedListenTtsSnapshot(
    bookTitle: String? = null,
): SharedTtsPlaybackSnapshot = SharedTtsPlaybackSnapshot(
    playbackSource = SHARED_TTS_PLAYBACK_SOURCE_AUDIOBOOK,
    bookId = bookId,
    bookTitle = bookTitle,
    isPlaying = isPlaying,
    isLoading = isLoading,
    chapterTitle = chapterTitle,
    chapterIndex = chapterIndex,
    totalChapters = chapterCount.takeIf { it > 0 },
    currentChunkIndex = chunkIndex,
    totalChunks = chunkCount,
    sessionFinished = sessionFinished,
    sessionEndedByStop = sessionEndedByStop,
    errorMessage = error,
)

/**
 * The live listen session, or null when there is nothing to listen to.
 *
 * Precedence mirrors the library mini player (narration, then Listen TTS, then the imported
 * audiobook). Arbitration makes the three mutually exclusive, so this only settles the frame in
 * which one is stopping and the next has already reported itself.
 *
 * @param listenTtsChapterTitle chapter the Listen session is speaking, when the host tracks it
 *   separately from the engine's reported chunk (iOS does; Android's engine reports it directly).
 * @param narrationChapterTitle the publisher narration's current chapter, when the host knows it.
 * @param narrationIsReaderOwned true for narration the reader started itself: its own chrome
 *   already controls that session, so it is not a listen session the reader should re-announce.
 */
fun sharedNowListeningBarState(
    audiobook: SharedAudiobookPlaybackState?,
    listenTts: SharedTtsPlaybackSnapshot?,
    listenTtsChapterTitle: String? = null,
    narration: SharedMediaOverlayPlaybackState?,
    narrationBookId: String? = null,
    narrationChapterTitle: String? = null,
    narrationIsReaderOwned: Boolean = false,
): SharedNowListeningBarState? {
    if (!narrationIsReaderOwned && narration != null && narration.hasBook) {
        return SharedNowListeningBarState(
            activity = SharedListeningActivity.LISTEN_NARRATION,
            bookId = narrationBookId,
            title = narration.bookTitle.orDefaultNowListeningTitle(),
            subtitle = narrationChapterTitle,
            isPlaying = narration.isPlaying,
            isLoading = narration.isLoading,
            progress = narration.clipProgress,
            actions = sharedListenNarrationActions,
        )
    }

    val tts = listenTts?.takeIf(SharedTtsPlaybackSnapshot::isLiveListenSource)
    if (tts != null) {
        return SharedNowListeningBarState(
            activity = SharedListeningActivity.LISTEN_TTS,
            bookId = tts.bookId,
            title = tts.bookTitle.orDefaultNowListeningTitle(),
            subtitle = listenTtsChapterTitle ?: tts.chapterTitle,
            isPlaying = tts.isPlaying,
            isLoading = tts.isLoading,
            progress = tts.listenChunkProgressFraction,
            actions = sharedListenTtsActions(tts),
        )
    }

    if (audiobook != null && audiobook.isLiveListenSession) {
        return SharedNowListeningBarState(
            activity = SharedListeningActivity.IMPORTED_AUDIOBOOK,
            bookId = audiobook.bookId,
            title = audiobook.title.orDefaultNowListeningTitle(),
            // The transport reports a book, not a chapter; the bar labels the source instead.
            subtitle = null,
            isPlaying = audiobook.isPlaying,
            isLoading = audiobook.isLoading,
            progress = audiobook.listenProgressFraction,
            actions = sharedImportedAudiobookActions,
        )
    }

    return null
}

/**
 * The one rule the reader's read-aloud control obeys.
 *
 * A paused listen session blocks exactly like a playing one, and for a reason a user can feel:
 * the audiobook was paused, not closed, and resuming it later must not collide with speech.
 */
fun sharedReaderTtsAvailability(listening: SharedNowListeningBarState?): SharedReaderTtsAvailability =
    if (listening == null) {
        SharedReaderTtsAvailability.AVAILABLE
    } else {
        SharedReaderTtsAvailability.BLOCKED_BY_LISTEN
    }

/**
 * An imported audiobook is open until its session ends: no book, an error, or the end of the track
 * with nothing queued behind it. A paused player is still open.
 */
internal val SharedAudiobookPlaybackState.isLiveListenSession: Boolean
    get() = connected && bookId != null && error.isNullOrBlank() && !reachedEnd

/**
 * End-of-track detection.
 *
 * The transport reports the last position with `isPlaying == false`; treating that as live would
 * keep read-aloud locked forever after an audiobook finishes. A tolerance keeps the final second
 * of a track from closing the session while it is still audible.
 */
private val SharedAudiobookPlaybackState.reachedEnd: Boolean
    get() {
        val total = durationMs
        return total > 0L && positionMs >= total - SHARED_LISTEN_END_TOLERANCE_MS
    }

private const val SHARED_LISTEN_END_TOLERANCE_MS = 1_500L

private val SharedAudiobookPlaybackState.listenProgressFraction: Float
    get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

/**
 * A Listen TTS session counts as listening until it is explicitly stopped or reaches its end.
 *
 * The source tag is a guard, not a filter: read-aloud must never make itself look like listening.
 */
internal fun SharedTtsPlaybackSnapshot.isLiveListenSource(): Boolean =
    isListeningSession && !sessionEndedByStop && !sessionFinished

private val SharedTtsPlaybackSnapshot.isListeningSession: Boolean
    get() = playbackSource == SHARED_TTS_PLAYBACK_SOURCE_AUDIOBOOK && bookId != null

private val SharedTtsPlaybackSnapshot.listenChunkProgressFraction: Float
    get() = if (totalChunks > 0) {
        ((currentChunkIndex + 1).toFloat() / totalChunks).coerceIn(0f, 1f)
    } else {
        0f
    }

private const val DEFAULT_NOW_LISTENING_TITLE = "Audiobook"

private fun String?.orDefaultNowListeningTitle(): String =
    this?.takeIf(String::isNotBlank) ?: DEFAULT_NOW_LISTENING_TITLE

// No skip: neither the Audiobooks sheet nor the media session exposes part/chapter navigation,
// and a bar that offers a button the app cannot honour is worse than a bar without it.
private val sharedImportedAudiobookActions: Set<SharedNowListeningAction> = setOf(
    SharedNowListeningAction.TOGGLE_PLAYBACK,
    SharedNowListeningAction.STOP,
)

/**
 * Transport a live Listen TTS session can honour right now.
 *
 * Bounds, not just capabilities: the bar renders a fixed set of slots for the session so nothing
 * jumps around mid-playback, and each slot is enabled only where the engine can actually go. A
 * null chapter/chunk position means "the engine has not reported one yet", which is treated as
 * available rather than guessed at.
 */
private fun sharedListenTtsActions(
    tts: SharedTtsPlaybackSnapshot,
): Set<SharedNowListeningAction> = buildSet {
    add(SharedNowListeningAction.TOGGLE_PLAYBACK)
    add(SharedNowListeningAction.STOP)
    val chapter = tts.chapterIndex
    if (chapter == null || chapter > 0) add(SharedNowListeningAction.SKIP_BACK)
    val chapterCount = tts.totalChapters
    if (chapter == null || chapterCount == null || chapter < chapterCount - 1) {
        add(SharedNowListeningAction.SKIP_FORWARD)
    }
    if (tts.currentChunkIndex > 0) add(SharedNowListeningAction.SKIP_CHUNK_BACK)
    if (tts.totalChunks > 0 && tts.currentChunkIndex in 0 until tts.totalChunks - 1) {
        add(SharedNowListeningAction.SKIP_CHUNK_FORWARD)
    }
}

private val sharedListenNarrationActions: Set<SharedNowListeningAction> = setOf(
    SharedNowListeningAction.TOGGLE_PLAYBACK,
    SharedNowListeningAction.STOP,
)
