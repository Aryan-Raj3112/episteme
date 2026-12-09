package com.aryan.reader.shared.ios

import com.aryan.reader.shared.SharedAudiobookPlaybackRequest
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Kotlin facade over the native AVPlayer controller that lives in the iOS app
 * (AudiobookPlayerController.swift). AVFoundation is not exposed through this
 * toolchain's Kotlin/Native bindings, so all playback is driven through the
 * bridge handlers registered by the Swift host. The current playback snapshot
 * is exposed to Compose directly through [ReaderIosBridge.audiobookPlaybackSnapshot].
 */
class IosAudiobookPlayback(private val bridge: ReaderIosBridge) {
    fun connect(request: SharedAudiobookPlaybackRequest) {
        stop()
        bridge.markAudiobookConnected(request.bookId, request.title)
        // The Swift host owns AVPlayer and needs the whole ordered part list.
        // Pass a small JSON queue through the existing string bridge instead
        // of teaching Kotlin/Native's generated bridge about a second type.
        val partsJson = buildJsonArray {
            request.parts.forEach { part ->
                add(buildJsonObject {
                    put("path", part.filePath)
                    put("startMs", part.startOffsetMs)
                    put("durationMs", part.durationMs)
                })
            }
        }
        bridge.audiobookPlayHandler?.invoke(
            partsJson.toString(),
            request.positionMs.toDouble(),
            request.speed.toDouble(),
        )
    }

    fun togglePlayPause() {
        if (bridge.audiobookPlaybackSnapshot.isPlaying) {
            bridge.audiobookPauseHandler?.invoke()
        } else {
            bridge.audiobookSpeedAndResumeHandler?.invoke(
                bridge.audiobookPlaybackSnapshot.speed.takeIf { it > 0f } ?: 1f,
            )
        }
    }

    fun seekTo(positionMs: Long) {
        bridge.audiobookSeekHandler?.invoke(positionMs.coerceAtLeast(0L).toDouble())
    }

    fun setSpeed(speed: Float) {
        bridge.audiobookSpeedHandler?.invoke((speed.takeIf { it > 0f } ?: 1f).toDouble())
    }

    fun setSleepTimer(minutes: Int) {
        bridge.audiobookSleepTimerHandler?.invoke(minutes.coerceAtLeast(1))
    }

    fun cancelSleepTimer() {
        bridge.audiobookCancelSleepHandler?.invoke()
    }

    fun stop() {
        bridge.audiobookStopHandler?.invoke()
        // The native controller publishes its final AVPlayer position during
        // stop. Persist that snapshot before clearing the bridge session.
        bridge.persistCurrentAudiobookPosition()
        bridge.markAudiobookStopped()
    }

    fun extractAudiobookMetadata(
        filePath: String,
        fallbackTitle: String,
        onResult: (title: String, author: String?, album: String?, durationMs: Long) -> Unit,
    ) {
        bridge.audiobookMetadataHandler?.invoke(filePath, fallbackTitle, onResult)
    }
}
