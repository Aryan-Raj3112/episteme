package com.aryan.reader.mediaoverlay

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

/**
 * The player's audio renderer, with the Opus identification header repaired on its way to the codec.
 *
 * Exactly one renderer differs from [DefaultRenderersFactory], and only in what it does before the
 * codec is configured: see [OpusPreSkip] for the byte order that makes an MP4-narrated sentence lose
 * its first 299 ms. The hook is the format-change callback because that is where the codec-specific
 * data is read — after it, the decoder already believes the pre-skip it was told.
 *
 * Extension (software) decoders stay off: [DefaultRenderersFactory] would only add one when asked,
 * this app never asks, and a renderer list built here has to be the whole list.
 *
 * Delete this factory — and [OpusPreSkip] — once media3 is on a release that fixes
 * androidx/media#3431.
 */
@OptIn(UnstableApi::class)
class MediaOverlayRenderersFactory(context: Context) : DefaultRenderersFactory(context) {

    init {
        // The override below replaces the default audio renderer rather than wrapping it, so the one
        // mode it cannot honour is pinned off instead of being silently ignored.
        setExtensionRendererMode(EXTENSION_RENDERER_MODE_OFF)
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>
    ) {
        out.add(
            OpusPreSkipAudioRenderer(
                context = context,
                codecAdapterFactory = getCodecAdapterFactory(),
                mediaCodecSelector = mediaCodecSelector,
                enableDecoderFallback = enableDecoderFallback,
                eventHandler = eventHandler,
                eventListener = eventListener,
                audioSink = audioSink
            )
        )
    }
}

@OptIn(UnstableApi::class)
private class OpusPreSkipAudioRenderer(
    context: Context,
    codecAdapterFactory: MediaCodecAdapter.Factory,
    mediaCodecSelector: MediaCodecSelector,
    enableDecoderFallback: Boolean,
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink
) : MediaCodecAudioRenderer(
    context,
    codecAdapterFactory,
    mediaCodecSelector,
    enableDecoderFallback,
    eventHandler,
    eventListener,
    audioSink
) {

    /**
     * Rewrites the format before the base class records and configures it.
     *
     * [MediaCodecAudioRenderer] copies `formatHolder.format` into its own field first and
     * [androidx.media3.exoplayer.mediacodec.MediaCodecRenderer] builds the codec's format from that
     * same object, so replacing the holder is enough for the decoder to see the corrected header.
     */
    override fun onInputFormatChanged(formatHolder: FormatHolder): DecoderReuseEvaluation? {
        formatHolder.format = formatHolder.format?.let(OpusPreSkip::corrected)
        return super.onInputFormatChanged(formatHolder)
    }
}
