package com.aryan.reader.mediaoverlay

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Repairs the MP4 Opus identification header that media3 hands the decoder.
 *
 * An Opus stream states how many decoded samples to throw away at the start ("pre-skip") so the
 * encoder delay never reaches the speaker. ISOBMFF stores that value in the `dOps` box, **big-endian**
 * (`ISO/IEC 14496-12` plus the Opus-in-ISOBMFF draft); the `OpusHead` of RFC 7845 stores it
 * **little-endian**. `Mp4Extractor` builds the latter by prepending the `OpusHead` magic to the body
 * of the former and then reads every field little-endian, so the value is byte-swapped:
 *
 * - Storyteller's `Moby-Dick.epub` declares `01 38` (312 samples, 6.5 ms) and media3 reads `38 01`
 *   (14 337 samples, **298.7 ms**).
 * - `MediaCodecRenderer` passes that as codec-specific data, `C2SoftOpusDec` sets
 *   `mSamplesToDiscard = mCodecDelay`, and the first 299 ms of every decode session is decoded and
 *   dropped. Reported upstream as androidx/media#3431.
 *
 * The same applies to `InputSampleRate` and `OutputGain`; neither is used by the platform decoder,
 * but they are wrong for the same reason and cost nothing to fix together.
 *
 * Only MP4-derived headers are touched. Both containers arrive as `audio/opus` with an `OpusHead`
 * magic — the difference is the version byte: RFC 7845 requires `1`, while the `dOps` `Version` field
 * is `0`, and `Mp4Extractor` copies it through.
 *
 * Delete this once media3 is on a release that fixes androidx/media#3431.
 */
internal object OpusPreSkip {

    /** Opus always decodes at 48 kHz (`OpusUtil.SAMPLE_RATE`). */
    private const val SAMPLE_RATE = 48_000L

    /** The seek pre-roll media3 advertises for Opus (`OpusUtil.DEFAULT_SEEK_PRE_ROLL_SAMPLES`). */
    private const val SEEK_PRE_ROLL_SAMPLES = 3_840L

    private val OPUS_HEAD_MAGIC = "OpusHead".encodeToByteArray()

    private const val VERSION_OFFSET = 8
    private const val PRE_SKIP_OFFSET = 10
    private const val INPUT_SAMPLE_RATE_OFFSET = 12
    private const val OUTPUT_GAIN_OFFSET = 16
    private const val HEADER_MIN_SIZE = 19

    /**
     * [format] with its Opus header corrected, or [format] itself when there is nothing to correct.
     *
     * Returns the same instance for every other MIME type and for a header that is already RFC 7845,
     * so this is safe to call on every format change.
     */
    fun corrected(format: Format): Format {
        if (format.sampleMimeType != MimeTypes.AUDIO_OPUS) return format
        val header = format.initializationData.firstOrNull() ?: return format
        if (!header.isIsoBmffOpusHeader()) return format

        val fixed = header.copyOf()
        fixed.reverseField(PRE_SKIP_OFFSET, 2)
        fixed.reverseField(INPUT_SAMPLE_RATE_OFFSET, 4)
        fixed.reverseField(OUTPUT_GAIN_OFFSET, 2)
        val preSkipSamples = ((fixed[PRE_SKIP_OFFSET + 1].toInt() and 0xFF) shl 8) or
            (fixed[PRE_SKIP_OFFSET].toInt() and 0xFF)
        val misreadSamples = ((header[PRE_SKIP_OFFSET + 1].toInt() and 0xFF) shl 8) or
            (header[PRE_SKIP_OFFSET].toInt() and 0xFF)
        Timber.tag(TAG).d(
            "opus pre-skip corrected: ${misreadSamples} samples " +
                "(${misreadSamples * 1_000L / SAMPLE_RATE} ms) -> ${preSkipSamples} samples " +
                "(${preSkipSamples * 1_000L / SAMPLE_RATE} ms)"
        )

        // Mirrors OpusUtil.buildInitializationData: the header, then the pre-skip and seek pre-roll
        // as native-order longs, which is the shape MediaCodec expects for Opus CSD.
        return format.buildUpon()
            .setInitializationData(
                listOf(
                    fixed,
                    nativeLong(preSkipSamples * NANOS_PER_SECOND / SAMPLE_RATE),
                    nativeLong(SEEK_PRE_ROLL_SAMPLES * NANOS_PER_SECOND / SAMPLE_RATE)
                )
            )
            .build()
    }

    /**
     * True for the header `Mp4Extractor` assembles from `dOps`.
     *
     * The magic alone cannot say — both containers carry it — but the version byte can: RFC 7845
     * mandates 1, and the `dOps` `Version` field is 0.
     */
    private fun ByteArray.isIsoBmffOpusHeader(): Boolean {
        if (size < HEADER_MIN_SIZE) return false
        for (index in OPUS_HEAD_MAGIC.indices) {
            if (this[index] != OPUS_HEAD_MAGIC[index]) return false
        }
        return this[VERSION_OFFSET] == 0.toByte()
    }

    /** Reverses [length] bytes at [offset], which turns a big-endian field into a little-endian one. */
    private fun ByteArray.reverseField(offset: Int, length: Int) {
        for (index in 0 until length / 2) {
            val left = offset + index
            val right = offset + length - 1 - index
            val swap = this[left]
            this[left] = this[right]
            this[right] = swap
        }
    }

    private fun nativeLong(value: Long): ByteArray =
        ByteBuffer.allocate(Long.SIZE_BYTES).order(ByteOrder.nativeOrder()).putLong(value).array()

    private const val NANOS_PER_SECOND = 1_000_000_000L

    private const val TAG = "MediaOverlayDiag"
}
