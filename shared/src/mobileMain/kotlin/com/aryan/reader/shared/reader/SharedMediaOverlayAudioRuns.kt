package com.aryan.reader.shared.reader

/**
 * The stretches of a chapter that can play as one uninterrupted stream.
 *
 * A chapter is a list of clips, and a clip is a *boundary*, not a unit of playback. On Android a
 * boundary is expensive: a new `MediaItem` resets the audio renderer, which flushes the decoder, and
 * every Opus decoder discards its seek pre-roll after a flush (80 ms of the audio it is about to
 * play). Splitting a narration into one item per sentence therefore silenced the first word of every
 * sentence. So the engine is given the largest stretch the player can run without resetting — a
 * *run* — and resolves which clip is audible from the clock instead.
 *
 * A run is one audio file from its first clip's `clipBegin` to its last clip's `clipEnd`. Consecutive
 * clips over the same file share a run even when their bounds do not touch: the audio between them is
 * part of the recording, and playing it is what a reader expects (and what Calibre does). Only a
 * change of file, or a clip with no audio at all, ends a run.
 *
 * The distinction the type exists for: [startMs] and [endMs] are **file** times, while a player
 * position inside a clipped item is **relative to the clip** — `run.startMs + position` is the file
 * time, and [seekPositionMs] is the inverse. Getting that conversion wrong is a highlight that is
 * either out by the start of the file or out by the start of the run.
 */
data class SharedMediaOverlayAudioRun(
    /** Archive path of the audio file this run streams from. */
    val audioPath: String,
    /** First clip of the run, as an index into the loaded clip list. */
    val firstPlaybackIndex: Int,
    /** Last clip of the run, as an index into the loaded clip list. */
    val lastPlaybackIndex: Int,
    /** File time the run starts at: the first clip's `clipBegin`. */
    val startMs: Long,
    /** File time the run stops at, or null when the last clip runs to the end of the media. */
    val endMs: Long?,
) {
    /**
     * The clip the run is inside at [positionMs], a **file** time.
     *
     * The last clip that has begun, not the one whose bounds contain the position: narration is
     * continuous, so a position in a gap between two clips is still the previous line being held —
     * there is no "nothing is highlighted" state to paint. Scanning instead of assuming sorted
     * `clipBegin`s costs nothing for a few hundred clips and survives a SMIL whose `par`s are out of
     * order.
     */
    fun playbackIndexAt(positionMs: Long, clips: List<SharedMediaOverlayClip>): Int {
        var resolved = firstPlaybackIndex
        var resolvedBegin = Long.MIN_VALUE
        for (index in firstPlaybackIndex..lastPlaybackIndex) {
            val clip = clips.getOrNull(index) ?: continue
            val beginMs = clip.clipBeginMs
            if (beginMs <= positionMs && beginMs >= resolvedBegin) {
                resolved = index
                resolvedBegin = beginMs
            }
        }
        return resolved
    }

    /**
     * File time for a player position inside this run. Negative positions clamp at the start: a
     * clipped item can report a position a few milliseconds before its own start while it settles.
     */
    fun filePositionMs(positionMs: Long): Long = startMs + positionMs.coerceAtLeast(0L)

    /**
     * The position inside this run to seek to in order to play [clip].
     *
     * [preRollMs] starts the player *before* the clip, which is the only way to keep a decoder from
     * eating the clip's first frames after the seek that a skip or a restart performs. The pre-roll
     * is clamped at the start of the run: there is nothing earlier in this item to spend it on, and a
     * negative seek is not a seek.
     */
    fun seekPositionMs(clip: SharedMediaOverlayClip, preRollMs: Long = 0L): Long =
        (clip.clipBeginMs - preRollMs - startMs).coerceAtLeast(0L)
}

/**
 * Groups the loaded clip list into runs, in playback order.
 *
 * Takes the plan's entries ([SharedMediaOverlayPlaybackPlan.entries]), which are already filtered —
 * an engine that grouped the raw document would carry clips it must not play.
 */
fun List<SharedMediaOverlayClip>.audioRuns(): List<SharedMediaOverlayAudioRun> {
    val runs = mutableListOf<SharedMediaOverlayAudioRun>()
    var first = -1
    var last = -1
    var path: String? = null

    fun close() {
        val audioPath = path ?: return
        runs += SharedMediaOverlayAudioRun(
            audioPath = audioPath,
            firstPlaybackIndex = first,
            lastPlaybackIndex = last,
            startMs = this[first].clipBeginMs,
            endMs = this[last].clipEndMs
        )
        first = -1
        last = -1
        path = null
    }

    forEachIndexed { index, clip ->
        val clipPath = clip.audioPath?.takeIf { it.isNotBlank() }
        if (clipPath == null) {
            // A clip with no audio cannot be bridged: there is no way to know what the file holds
            // for it, so the next playable clip starts a new stream.
            close()
            return@forEachIndexed
        }
        if (path != null && path != clipPath) close()
        if (first < 0) {
            first = index
            path = clipPath
        }
        last = index
    }
    close()
    return runs
}

/** The run a playback index belongs to, or -1 when that clip is not in any run. */
fun List<SharedMediaOverlayAudioRun>.runIndexOf(playbackIndex: Int): Int =
    indexOfFirst { playbackIndex in it.firstPlaybackIndex..it.lastPlaybackIndex }
