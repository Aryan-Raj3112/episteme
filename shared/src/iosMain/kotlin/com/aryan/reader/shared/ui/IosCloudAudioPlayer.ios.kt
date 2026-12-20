@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.aryan.reader.shared.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioFile
import platform.AVFAudio.AVAudioPlayerNode
import platform.AVFAudio.AVAudioPlayerNodeCompletionDataPlayedBack
import platform.AVFAudio.AVAudioUnitTimePitch
import platform.Foundation.NSURL
import kotlin.math.log2

/**
 * Cloud chunk playback with independent speed and pitch.
 *
 * `AVAudioPlayer` exposes a rate but no pitch at all, which is why the reader's
 * cloud overlay shipped without the speed/pitch sliders Android shows. The
 * cloud engine therefore plays through an `AVAudioEngine` graph
 * (`AVAudioPlayerNode` -> `AVAudioUnitTimePitch`): `.rate` changes speed while
 * preserving pitch, `.pitch` shifts pitch in cents, and both are live AudioUnit
 * parameters, so a slider move applies to the chunk that is speaking instead of
 * restarting it (Android's `PlaybackParameters` behaves the same way).
 *
 * The surface deliberately mirrors the `AVAudioPlayer` members the chunk loop
 * already relied on (`prepare`, `play`, `pause`, `stop`, `duration`,
 * `currentTime`, `isPlaying`, and a delegate-style completion/error callback) so
 * the loop, its end-of-audio monitor and its interruption handling keep their
 * existing shape. Positions are reported on the source (file) timeline, which
 * advances at `rate` times realtime, so `currentTime` and `duration` stay
 * directly comparable for the end check.
 */
internal class IosCloudAudioPlayer(
    private val scope: CoroutineScope,
    private val onFinished: (IosCloudAudioPlayer, Boolean) -> Unit,
    private val onDecodeError: (IosCloudAudioPlayer) -> Unit,
) {
    private val engine = AVAudioEngine()
    private val node = AVAudioPlayerNode()
    private val timePitch = AVAudioUnitTimePitch()
    private var audioFile: AVAudioFile? = null
    private var scheduled = false
    private var stopped = false

    var rate: Float = 1f
        set(value) {
            field = value.coerceIn(MIN_RATE, MAX_RATE)
            timePitch.rate = field
        }

    var pitch: Float = 1f
        set(value) {
            field = value.coerceIn(MIN_PITCH, MAX_PITCH)
            // AVAudioUnitTimePitch takes cents; the reader's model is a multiplier.
            timePitch.pitch = (1200f * log2(field)).coerceIn(MIN_PITCH_CENTS, MAX_PITCH_CENTS)
        }

    /** Length of the chunk on its own timeline, in seconds. */
    val duration: Double
        get() {
            val file = audioFile ?: return 0.0
            val sampleRate = file.processingFormat.sampleRate
            return if (sampleRate > 0.0) file.length.toDouble() / sampleRate else 0.0
        }

    /** How far into the chunk playback has reached, in seconds of source audio. */
    val currentTime: Double
        get() {
            val file = audioFile ?: return 0.0
            val renderTime = node.lastRenderTime ?: return 0.0
            val playerTime = node.playerTimeForNodeTime(renderTime) ?: return 0.0
            val sampleRate = file.processingFormat.sampleRate
            return if (sampleRate > 0.0) playerTime.sampleTime.toDouble() / sampleRate else 0.0
        }

    val isPlaying: Boolean get() = node.isPlaying()

    /**
     * Opens [url] and wires the graph. Returns false when the payload cannot be
     * decoded (AVFoundation rejects truncated or mislabeled audio), which the
     * engine reports through [onDecodeError] exactly like the old player's
     * `prepareToPlay` failure path.
     */
    fun prepare(url: NSURL): Boolean {
        val opened = AVAudioFile(forReading = url, error = null)
        if (opened.length <= 0L || opened.processingFormat.sampleRate <= 0.0) return false
        audioFile = opened
        engine.attachNode(node)
        engine.attachNode(timePitch)
        engine.connect(node, to = timePitch, format = opened.processingFormat)
        engine.connect(timePitch, to = engine.mainMixerNode, format = opened.processingFormat)
        timePitch.rate = rate
        timePitch.pitch = (1200f * log2(pitch)).coerceIn(MIN_PITCH_CENTS, MAX_PITCH_CENTS)
        return true
    }

    fun play(): Boolean {
        val file = audioFile ?: return false
        if (!scheduled) {
            scheduled = true
            node.scheduleFile(
                file,
                atTime = null,
                // PlayedBack, not DataConsumed: the node consumes ahead of the
                // render thread, and finishing on consumption cut the tail off.
                completionCallbackType = AVAudioPlayerNodeCompletionDataPlayedBack,
                completionHandler = { _ ->
                    // Consumed to the end. A stop() also drains the buffer, so the
                    // flag is what keeps a skip from reporting a natural finish.
                    if (!stopped) deliver { onFinished(this, true) }
                },
            )
        }
        engine.prepare()
        if (!engine.isRunning() && !engine.startAndReturnError(null)) return false
        node.play()
        return true
    }

    fun pause() {
        node.pause()
    }

    fun stop() {
        stopped = true
        node.stop()
        if (engine.isRunning()) engine.stop()
    }

    private fun deliver(block: () -> Unit) {
        scope.launch(Dispatchers.Main.immediate) { block() }
    }

    private companion object {
        const val MIN_RATE = 0.5f
        const val MAX_RATE = 3f
        const val MIN_PITCH = 0.5f
        const val MAX_PITCH = 2f
        const val MIN_PITCH_CENTS = -1200f
        const val MAX_PITCH_CENTS = 1200f
    }
}
