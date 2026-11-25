package com.aryan.reader.mediaoverlay

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.aryan.reader.shared.reader.SharedMediaOverlayAudioRun
import com.aryan.reader.shared.reader.SharedMediaOverlayClip
import com.aryan.reader.shared.reader.SharedMediaOverlayPlaybackBase
import com.aryan.reader.shared.reader.SharedMediaOverlayPlaybackRequest
import com.aryan.reader.shared.reader.audioRuns
import com.aryan.reader.shared.reader.playbackIndexOfSourceClip
import com.aryan.reader.shared.reader.runIndexOf
import com.google.common.util.concurrent.ListenableFuture
import timber.log.Timber
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Android media overlay playback.
 *
 * **One `MediaItem` per run of narration, and the clock decides which sentence is lit.**
 *
 * The first version of this class made every SMIL `par` its own clipped `MediaItem`, so
 * `onMediaItemTransition` *was* the active-fragment signal and no arithmetic was needed. It is also
 * the reason Opus narration lost the first word of every sentence. A playlist transition resets the
 * audio renderer: `MediaCodecRenderer.onPositionReset` flushes the codec, and an Opus decoder discards
 * its seek pre-roll after a flush — `C2SoftOpusDec::onFlush` sets `mSamplesToDiscard = mSeekPreRoll`,
 * 3840 samples, 80 ms, deliberately decoded and thrown away so a seek can start cleanly. Doing that at
 * every sentence boundary is a deliberate 80 ms cut in front of every line. AAC (the reference epub,
 * the audiobooks) has no such rule, which is why the same feature seemed fine.
 *
 * So the unit of playback is the *run*: the stretch of one audio file the chapter narrates, however
 * many `par`s it spans ([SharedMediaOverlayAudioRun]). The playlist only breaks where the audio itself
 * breaks — a different file, or the end of the chapter — and inside a run there is no flush at all.
 * The highlight then comes from the player clock: absolute file time is `run.startMs + position`, and
 * the active clip is the last one whose `clipBegin` is at or before it. A tick can only lag the voice
 * by the poll interval, and it cannot drift, because every tick compares an absolute position against
 * absolute bounds instead of accumulating offsets.
 *
 * Skipping is still a seek, and a seek still flushes the decoder, so [NARRATION_SEEK_PRE_ROLL_MS]
 * starts a little *before* the requested clip. What the decoder discards is then audio the reader has
 * already heard rather than the first word of the line they asked for. The MP4 pre-skip bug that
 * loses up to 299 ms on a fresh codec configuration is repaired in [MediaOverlayRenderersFactory].
 *
 * A sibling of `AudiobookPlaybackService`, deliberately not a reuse of it. That service persists to
 * `audiobookDao`, keys on a book id and applies a 10-second rewind on resume — all correct for a
 * chapter-at-a-time audiobook and all wrong here, where the unit of playback is a sentence and the
 * position must be exact.
 */
@OptIn(UnstableApi::class)
class AndroidSharedMediaOverlayPlayback(
    private val context: Context
) : SharedMediaOverlayPlaybackBase() {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingRequest: SharedMediaOverlayPlaybackRequest? = null
    /** The book currently attached to the service, so a reconnect does not re-attach. */
    private var attachedFile: File? = null
    private var positionPollJob: Job? = null
    /**
     * The runs of the loaded chapter, in player order: player index == index here.
     *
     * Empty until a load, which is also what makes the poll a no-op for a stopped player.
     */
    private var runs: List<SharedMediaOverlayAudioRun> = emptyList()
    /**
     * File time of the clip the reader asked for, while its seek pre-roll is still playing.
     *
     * A skip seeks 100 ms early, so for those 100 ms the clock is inside the *previous* line. Resolving
     * the highlight from it would flash the old sentence and move back — the one kind of drift this
     * design still allows, and it is worth more code than the pre-roll is worth audio. While this is
     * set, the requested clip stays lit; it is cleared the moment the clock reaches it.
     */
    private var pendingClipStartMs: Long? = null
    /** Uptime of the last position publish, so a 100 ms poll is not a 10 Hz UI update. */
    private var lastPositionPublishUptimeMs = 0L
    /**
     * Which load the playlist in the player belongs to.
     *
     * A `MediaController` mirrors the session's player, so between `setMediaItems` and the player
     * applying it, "current item" and "current position" still describe the **previous** chapter. Both
     * chapters usually start at run 0, so the index cannot tell them apart — and resolving the old
     * clock against the new chapter's runs would light the wrong paragraph for a frame, on every
     * chapter change. The item id carries the load, and that is what makes the clock trustworthy.
     */
    private var loadId = 0

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            publish { it.copy(isPlaying = isPlaying, isLoading = false) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_ENDED -> publishFinished()
                Player.STATE_READY -> publish { it.copy(isLoading = false) }
                else -> Unit
            }
        }

        /**
         * A seek, a skip or the end of a run moves the highlight between polls, and the poll is 100 ms
         * away; publishing here is what keeps a transcript tap feeling immediate.
         */
        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            publishFromClock()
        }

        override fun onPlayerError(error: PlaybackException) {
            // The state carries only the error's name for the bar; the stack is what says whether the
            // archive, a clip's bounds or the decode is at fault, and a report of "it stopped" cannot
            // distinguish them.
            Timber.tag(TAG).e(error, "Narration playback failed (${error.errorCodeName})")
            publish {
                it.copy(
                    isPlaying = false,
                    isLoading = false,
                    error = error.errorCodeName
                )
            }
        }
    }

    /**
     * The archive the service should stream from.
     *
     * A path rather than a reader: the service owns the `ZipFile` so it can close it, and sending a
     * handle across would leave two open for one file. Set before [play]; null means "the last book
     * this controller attached", which is what makes a reconnection mid-chapter keep working.
     */
    var bookFile: File? = null
        private set

    fun attachBook(file: File) {
        bookFile = file
    }

    final override fun play(request: SharedMediaOverlayPlaybackRequest) {
        pendingRequest = request
        val connected = controller
        if (connected != null) {
            attachBookThenLoad(connected, request)
            return
        }
        connect()
    }

    /**
     * Attaches the book, then loads. Ordering is the whole point: the player's data source factory
     * is rebuilt when the archive is attached, so loading first would build every run's `MediaItem`
     * against the previous book's archive.
     *
     * A failed attach reports the service's own message and stops there. Loading anyway would only
     * replace that with the player's generic source error a moment later, and it would leave the
     * archive in a half-known state — the attach is what makes the audio reachable at all.
     */
    private fun attachBookThenLoad(controller: MediaController, request: SharedMediaOverlayPlaybackRequest) {
        val file = bookFile
        if (file == null || attachedFile == file) {
            load(controller, request)
            return
        }
        val args = Bundle().apply {
            putString(MediaOverlayPlaybackService.KEY_ATTACH_BOOK_PATH, file.absolutePath)
        }
        val pending = controller.sendCustomCommand(MediaOverlayPlaybackService.ATTACH_BOOK_COMMAND, args)
        pending.addListener({
            val result = runCatching { pending.get() }.getOrNull()
            val failure = when {
                result == null -> "Narration could not be attached to the player"
                result.resultCode == SessionResult.RESULT_SUCCESS -> null
                else -> result.extras.getString(MediaOverlayPlaybackService.KEY_ATTACH_BOOK_ERROR)
                    ?: "Narration audio is unavailable"
            }
            // Not marked attached on failure, so the next play tries again instead of streaming
            // from a book the service never opened.
            attachedFile = if (failure == null) file else null
            if (failure != null) {
                publish { it.copy(isLoading = false, error = failure) }
                return@addListener
            }
            load(controller, request)
        }, ContextCompat.getMainExecutor(appContext))
    }

    private fun connect() {
        if (controller != null || future != null) return
        val token = SessionToken(appContext, ComponentName(appContext, MediaOverlayPlaybackService::class.java))
        val building = MediaController.Builder(appContext, token).buildAsync()
        future = building
        building.addListener({
            runCatching { building.get() }
                .onSuccess { connected ->
                    if (future !== building) {
                        connected.release()
                        return@onSuccess
                    }
                    future = null
                    controller = connected
                    connected.addListener(listener)
                    // Attach first, even on a first play. The player's data source factory reads the
                    // *current* archive when a load starts, so loading before the attach builds every
                    // run against the fallback sources — and for the `reader-epub-audio` scheme that
                    // fallback is `DefaultHttpDataSource`, whose failure is "unknown protocol". That
                    // is a narration that never makes a sound, which is exactly what happened when
                    // this path called `load` directly.
                    pendingRequest?.let { attachBookThenLoad(connected, it) }
                    startPositionPoll()
                }
                .onFailure {
                    future = null
                    publish { state -> state.copy(isLoading = false, error = it.message ?: "Playback unavailable") }
                }
        }, ContextCompat.getMainExecutor(appContext))
    }

    /**
     * Builds one `MediaItem` per run and hands the whole playlist to the player at the start index.
     *
     * [MediaItem.ClippingConfiguration] is now only used to cut the chapter out of the file: the start
     * of the first clip and the end of the last. Inside that span the player runs free, which is the
     * point. The end is the last clip's declared `clipEnd`; ExoPlayer clamps it against the real media
     * duration itself, and clamping it twice would only risk disagreeing with it.
     *
     * The start position is inside the clipped item, which is why it is `clipBegin - run.startMs` and
     * not the file time the plan reports.
     */
    private fun load(controller: MediaController, request: SharedMediaOverlayPlaybackRequest) {
        val resolvedStart = adopt(request) ?: return
        val runs = request.clips.audioRuns()
        this.runs = runs
        if (runs.isEmpty()) {
            // `setMediaItems` refuses an empty playlist, and there is nothing to say about a chapter
            // whose every clip is a TTS `par`: report it and leave the session stopped.
            publish { it.copy(isLoading = false, error = MEDIA_OVERLAY_NO_AUDIO_ERROR) }
            return
        }

        val startRunIndex = runs.runIndexOf(resolvedStart).coerceAtLeast(0)
        val startRun = runs[startRunIndex]
        val startClip = request.clips[resolvedStart]
        // A resume into the middle of a run pre-rolls exactly like a skip does: the seek that brings
        // the player there is a flush too, and without this the chapter's first line starts mid-word.
        val startPositionMs = startRun.seekPositionMs(startClip, NARRATION_SEEK_PRE_ROLL_MS)
        pendingClipStartMs = startClip.clipBeginMs
        loadId += 1
        val mediaItems = runs.map { it.toMediaItem(request, loadId) }
        // One line per load, next to the resume decision that produced it. The failures this feature has
        // are all disagreements between what was saved, what was requested and what the player was handed,
        // and every one of them is invisible in a screenshot and obvious here — a resume that starts at
        // clip 0 is otherwise indistinguishable from a resume that never happened.
        Timber.tag(TAG).d(
            "load spine=${request.spineItemIndex} requestedStart=${request.startPlaybackIndex} " +
                "clipStart=$resolvedStart run=$startRunIndex offset=$startPositionMs " +
                "runs=${runs.size} clips=${request.clips.size}"
        )
        publish { it.copy(isLoading = true) }
        runCatching {
            controller.setMediaItems(mediaItems, startRunIndex, startPositionMs)
            controller.prepare()
            if (request.playWhenReady) controller.play() else controller.pause()
        }.onFailure {
            publish { state -> state.copy(isLoading = false, error = it.message) }
        }
    }

    /**
     * One run as a clipped `MediaItem`.
     *
     * [SharedMediaOverlayAudioRun.audioPath] is never null here: a run only exists because a clip had
     * a path, and an item with no URI is not something media3 accepts, so making it unrepresentable
     * means the failure cannot come back.
     */
    private fun SharedMediaOverlayAudioRun.toMediaItem(
        request: SharedMediaOverlayPlaybackRequest,
        loadId: Int
    ): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId("$loadId:$firstPlaybackIndex-$lastPlaybackIndex")
            // A zip entry, not a file. The extraction cache is keyed to book loading and would have
            // to be invalidated by a parser bump every time this feature changed, and it would copy
            // most of a 124 MB book for a reader that may never press play.
            .setUri(MediaOverlayUri.uriFor(audioPath))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(request.bookTitle)
                    .setArtist(request.narrator)
                    .setTrackNumber(firstPlaybackIndex + 1)
                    .build()
            )
        val clipping = MediaItem.ClippingConfiguration.Builder()
            .setStartPositionMs(startMs)
            .apply { endMs?.let { setEndPositionMs(it) } }
            .build()
        return builder.setClippingConfiguration(clipping).build()
    }

    /**
     * Polls the player clock, which is now the only source of truth for the highlight.
     *
     * The *sequence* needs it — media item transitions no longer happen inside a chapter — but the
     * scrubber and the per-clip progress need it too, and a `MediaController` cannot push those. The
     * interval is short because it is also the highlight's accuracy; publishing is throttled separately
     * so a 10 Hz poll is not a 10 Hz recomposition. A missed tick costs a slightly stale readout, never a
     * wrong fragment.
     */
    private fun startPositionPoll() {
        if (positionPollJob != null) return
        positionPollJob = scope.launch {
            while (isActive) {
                delay(POSITION_POLL_INTERVAL_MS)
                publishFromClock()
            }
        }
    }

    /**
     * Resolves the active clip from the player clock, and publishes it if it moved.
     *
     * Called from the poll, after a discontinuity, and after a command that moved the player. All three
     * are the same question — "which line does this file position belong to" — so all three ask it here.
     */
    private fun publishFromClock() {
        val controller = controller ?: return
        // Until the player has applied this load's playlist, its clock still belongs to the chapter
        // before it. See [loadId].
        if (controller.currentMediaItem?.mediaId?.startsWith("$loadId:") != true) return
        val state = state.value
        val run = runs.getOrNull(controller.currentMediaItemIndex) ?: return
        val positionMs = run.filePositionMs(controller.currentPosition)
        // Still inside the pre-roll of a clip that was asked for: keep that clip lit, do not fall back
        // to the line the audio is finishing. Nothing to publish either — the state already points at
        // the requested clip, and it would otherwise be rewritten ten times a second with the same value.
        val pending = pendingClipStartMs
        if (pending != null) {
            if (positionMs < pending) return
            pendingClipStartMs = null
        }
        val playbackIndex = run.playbackIndexAt(positionMs, clips)
        val clip = clips.getOrNull(playbackIndex) ?: return
        val clipChanged = playbackIndex != state.clipIndex
        val now = SystemClock.uptimeMillis()
        if (!clipChanged && now - lastPositionPublishUptimeMs < POSITION_PUBLISH_INTERVAL_MS) return
        lastPositionPublishUptimeMs = now
        publish {
            it.copy(
                isPlaying = controller.isPlaying,
                isLoading = false,
                clipIndex = playbackIndex,
                positionMs = positionMs,
                clipStartMs = clip.clipBeginMs,
                clipEndMs = clip.clipEndMs
            )
        }
        notifyClipEntered(playbackIndex)
    }

    /**
     * Starts the next chapter on the next main-loop turn rather than inside the player's callback.
     *
     * `publishFinished` runs from `onPlaybackStateChanged(STATE_ENDED)`, so a synchronous continuation
     * would issue `setMediaItems` / `prepare` / `play` while the player is still dispatching to this
     * very listener — re-entrant commands from inside a callback media3 is running. The failure is not
     * an exception; it is subtler and worse: the next chapter loads, reports its first clip, and then
     * never plays a note, because the commands were dropped or arrived out of order. It reproduced
     * deterministically only after another session had just been released, which is what a test suite
     * does between cases and a reader does between books.
     */
    override fun notifyChapterFinished(spineItemIndex: Int) {
        mainHandler.post { onChapterFinished?.invoke(spineItemIndex) }
    }

    // --- engine hooks -------------------------------------------------------------------------

    /**
     * Moves the player to a clip the sequence selected.
     *
     * The clip is published first, so the highlight never waits for the player: the command may be
     * queued behind a prepare, and a skip that feels half a second late is a skip that feels broken.
     * The seek lands [NARRATION_SEEK_PRE_ROLL_MS] before the clip, and [pendingClipStartMs] keeps the
     * highlight on the requested clip while that pre-roll plays.
     */
    override fun onClipChanged(playbackIndex: Int) {
        val clip = clips.getOrNull(playbackIndex) ?: return
        val runIndex = runs.runIndexOf(playbackIndex)
        val controller = controller ?: run {
            publishClip(clip, playbackIndex, isPlaying = state.value.isPlaying)
            return
        }
        val wasPlaying = state.value.isPlaying
        pendingClipStartMs = clip.clipBeginMs
        publishClip(clip, playbackIndex, isPlaying = wasPlaying)
        // A clip with no run has no player item to seek to (it has no audio). The state already moved,
        // so the sequence resumes from whatever the player does next — the honest outcome for a request
        // that should have been filtered before it got here.
        if (runIndex < 0) return
        val run = runs[runIndex]
        runCatching {
            controller.seekTo(runIndex, run.seekPositionMs(clip, NARRATION_SEEK_PRE_ROLL_MS))
            if (wasPlaying) controller.play() else controller.pause()
        }
    }

    override fun onPlaybackFinished() = publishFinished()

    override fun onPauseRequested() {
        controller?.pause()
    }

    override fun onResumeRequested() {
        controller?.play()
    }

    override fun onRestartRequested() {
        val clip = currentClip ?: return
        onClipChanged(state.value.clipIndex)
        publish { it.copy(positionMs = clip.clipBeginMs) }
    }

    override fun onSpeedChanged(speed: Float) {
        controller?.setPlaybackSpeed(speed)
    }

    override fun seekToClip(clipIndex: Int) {
        val playbackIndex = playbackIndexOfSourceClip(clipIndex)
        if (playbackIndex >= 0) advance(playbackIndex)
    }

    /**
     * Source clip index -> position in the loaded clip list.
     *
     * Delegates to the shared rule rather than keeping a second copy: iOS answers the same question
     * from the same list, and the plan drops clips, so the two indexes are not interchangeable.
     */
    private fun playbackIndexOfSourceClip(clipIndex: Int): Int =
        clips.playbackIndexOfSourceClip(clipIndex)

    override fun onStopRequested() {
        runs = emptyList()
        pendingClipStartMs = null
        lastPositionPublishUptimeMs = 0L
        runCatching {
            controller?.stop()
            controller?.clearMediaItems()
        }
    }

    private companion object {
        /** Matches the reader's own narration tag, so one logcat filter shows the whole sequence. */
        const val TAG = "MediaOverlayDiag"

        /**
         * How long before a clip a seek starts, so the decoder's seek pre-roll lands on audio the
         * reader has already heard.
         *
         * Opus discards its 80 ms `seekPreRoll` after every flush (`C2SoftOpusDec::onFlush`); a seek
         * is a flush. 100 ms covers that 80 ms and one 20 ms frame of encoder delay, so what the
         * decoder throws away is audio from before the line rather than its first word, and the
         * reader hears about 20 ms of the previous line — a slight overlap instead of a clipped
         * syllable, which is the cheaper of the two mistakes. Formats that discard nothing (AAC)
         * simply replay those 100 ms.
         */
        private const val NARRATION_SEEK_PRE_ROLL_MS = 100L

        /** How often the player clock is read; also the highlight's worst-case lag. */
        private const val POSITION_POLL_INTERVAL_MS = 100L

        /** How often the position is republished while the clip has not changed. */
        private const val POSITION_PUBLISH_INTERVAL_MS = 250L

        /** Surfaced when a chapter's every clip is a TTS `par`, so nothing here can narrate it. */
        const val MEDIA_OVERLAY_NO_AUDIO_ERROR = "This chapter has no narration audio"
    }
}
