package com.aryan.reader.audiobook

import android.content.Context
import com.aryan.reader.shared.SharedListeningActivity
import com.aryan.reader.shared.SharedNowListeningBarState
import com.aryan.reader.shared.sharedNowListeningBarState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * The app's single answer to "is something being listened to right now, and how do I stop it?".
 *
 * Why one host instead of per-surface observation: the reader has to know about a listen session
 * that was started from the library (and keep it audible across navigation), the library has to
 * know about one the reader did not start either, and a Compose-remembered controller inside a
 * route cannot answer while that route is not composed. This host lives for the whole app, owns
 * the audiobook controller the mini player used to own, and folds the three listen surfaces into
 * the one shared projection ([sharedNowListeningBarState]) that both hosts and both platforms use.
 *
 * It never starts anything on its own: no playback begins because a book was opened, and reading
 * a route never calls a handoff. It only reports state and forwards transport to the surface that
 * currently owns the audio.
 */
class NowListeningHost(
    context: Context,
    authTokenProvider: suspend () -> String? = { null },
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * The imported-audiobook player, app-scoped for the same reason the mini player needs it:
     * a MediaController can be released without stopping the session, but a route-scoped one is
     * released on every navigation, and the reader route would then have nothing to talk to.
     */
    val audiobookController = AudiobookController(appContext)
    private val overlayHost = ListenOverlayHost.get(appContext)

    /**
     * The Listen TTS controller, shared with the sheet that starts these sessions.
     *
     * A second instance would talk to the same [com.aryan.reader.tts.TtsService] but would only
     * learn a session exists by connecting, and connecting to that service binds it and raises
     * its "preparing" notification at app start. One instance, connected by the sheet when a
     * session actually starts, keeps the reader's view of Listen free of side effects.
     */
    val listenTtsController = BookTtsAudiobookController(appContext, authTokenProvider = authTokenProvider)

    private val listenTts = listenTtsController.playbackState.map { it.toSharedTtsPlaybackSnapshot() }

    /** The live listen session, or null when the audio is free. */
    val state: StateFlow<SharedNowListeningBarState?> = combine(
        audiobookController.state,
        listenTts,
        overlayHost.playback,
        overlayHost.book,
        overlayHost.chapterIndex,
    ) { audiobook, tts, narration, narrationBook, narrationChapterIndex ->
        sharedNowListeningBarState(
            audiobook = audiobook,
            listenTts = tts,
            narration = narration,
            narrationBookId = narrationBook?.bookId,
            // Narration is never reader-owned here: the reader stops its own overlay rather than
            // leaving one running behind a closed screen.
            narrationChapterTitle = narrationBook?.chapters?.getOrNull(narrationChapterIndex)?.title,
        )
    }.stateIn(scope, SharingStarted.Eagerly, null)

    // The controller binds lazily: the first `connect(book)` (opening the player sheet) connects
    // it, and the library connects it too when imported audiobooks exist. Binding here would have
    // built the service, its ExoPlayer and its position-save loop at every cold start, including
    // for readers who own no audiobooks.

    fun togglePlayback() {
        when (state.value?.activity) {
            SharedListeningActivity.IMPORTED_AUDIOBOOK -> audiobookController.togglePlay()
            SharedListeningActivity.LISTEN_TTS -> listenTtsController.togglePlay()
            SharedListeningActivity.LISTEN_NARRATION -> overlayHost.toggle()
            null -> Unit
        }
    }

    fun skipBack() {
        if (state.value?.activity == SharedListeningActivity.LISTEN_TTS) listenTtsController.previousChapter()
    }

    fun skipForward() {
        if (state.value?.activity == SharedListeningActivity.LISTEN_TTS) listenTtsController.nextChapter()
    }

    /** One spoken passage either way; only the in-articulation sources have passages. */
    fun skipChunkBack() {
        if (state.value?.activity == SharedListeningActivity.LISTEN_TTS) listenTtsController.previousChunk()
    }

    fun skipChunkForward() {
        if (state.value?.activity == SharedListeningActivity.LISTEN_TTS) listenTtsController.nextChunk()
    }

    /**
     * Stops whichever surface owns the audio. This is the reader's escape hatch: a live session
     * blocks read-aloud, so closing it has to be reachable without leaving the book.
     */
    fun stop() {
        when (state.value?.activity) {
            SharedListeningActivity.IMPORTED_AUDIOBOOK -> audiobookController.stop()
            SharedListeningActivity.LISTEN_TTS -> listenTtsController.stop()
            SharedListeningActivity.LISTEN_NARRATION -> overlayHost.stop()
            null -> Unit
        }
    }

    fun release() {
        audiobookController.release()
        listenTtsController.release()
        scope.cancel()
    }
}
