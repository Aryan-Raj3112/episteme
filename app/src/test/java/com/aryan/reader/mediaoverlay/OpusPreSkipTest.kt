package com.aryan.reader.mediaoverlay

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The byte order an MP4 Opus track is read in, on the exact header Storyteller wrote.
 *
 * The bytes below are the `dOps` body of `OPS/Audio/00001-00001.mp4` from the Moby Dick epub in
 * androidx/media#3431: channels 1, pre-skip `0x0138` (312 samples), input rate 24000, gain 0,
 * mapping family 0. Read little-endian — which is what `Mp4Extractor` does — that pre-skip is 14337
 * samples, 299 ms of narration decoded and thrown away at the start of every stream.
 */
class OpusPreSkipTest {

    /** `OpusHead` + the `dOps` body, exactly as `BoxParser` assembles it. */
    private val mp4Header = byteArrayOf(
        0x4F, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64, // "OpusHead"
        0x00, // dOps Version, which RFC 7845 would have as 1
        0x01, // OutputChannelCount
        0x01, 0x38, // PreSkip, big-endian: 312 samples = 6.5 ms
        0x00, 0x00, 0x5D, 0xC0.toByte(), // InputSampleRate, big-endian: 24000 Hz
        0x00, 0x00, // OutputGain
        0x00 // ChannelMappingFamily
    )

    @Test
    fun `the mp4 pre-skip is read big-endian and lands back on 312 samples`() {
        val corrected = OpusPreSkip.corrected(format(mp4Header))
        val header = corrected.initializationData[0]
        assertEquals(312, littleEndianShort(header, 10))
        assertEquals(24_000, littleEndianInt(header, 12))
        assertEquals(0, littleEndianShort(header, 16))
        // Nothing else about the header may move: the codec reads the channel count and the mapping.
        assertEquals("OpusHead", header.copyOfRange(0, 8).decodeToString())
        assertEquals(1, header[9].toInt())
        assertEquals(0, header[18].toInt())
    }

    /**
     * The codec-specific data carries the pre-skip as a nanosecond count, so correcting only the
     * header would leave `C2SoftOpusDec` still discarding 299 ms.
     */
    @Test
    fun `the codec specific data carries the corrected pre-skip in nanoseconds`() {
        val data = OpusPreSkip.corrected(format(mp4Header)).initializationData
        assertEquals(3, data.size)
        assertEquals(6_500_000L, nativeLong(data[1]))
        // The seek pre-roll stays media3's, and is not a property of this file.
        assertEquals(80_000_000L, nativeLong(data[2]))
    }

    /** An Ogg Opus stream is already RFC 7845: version 1, little-endian, nothing to repair. */
    @Test
    fun `an ogg header is left exactly as it is`() {
        val ogg = mp4Header.copyOf()
        ogg[8] = 0x01
        val format = format(ogg)
        assertSame(format, OpusPreSkip.corrected(format))
    }

    @Test
    fun `a format that is not opus is left exactly as it is`() {
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_AAC)
            .setInitializationData(listOf(mp4Header))
            .build()
        assertSame(format, OpusPreSkip.corrected(format))
    }

    /**
     * A truncated or unrecognised header is a decode problem for the codec to report, not something
     * to index past the end of a byte array for.
     */
    @Test
    fun `an unrecognised or truncated header is left alone`() {
        val truncated = format(mp4Header.copyOf(12))
        assertSame(truncated, OpusPreSkip.corrected(truncated))
        val garbage = mp4Header.copyOf()
        garbage[0] = 0x00
        val notOpus = format(garbage)
        assertSame(notOpus, OpusPreSkip.corrected(notOpus))
        val noData = Format.Builder().setSampleMimeType(MimeTypes.AUDIO_OPUS).build()
        assertSame(noData, OpusPreSkip.corrected(noData))
    }

    private fun format(header: ByteArray) = Format.Builder()
        .setSampleMimeType(MimeTypes.AUDIO_OPUS)
        .setInitializationData(
            listOf(
                header,
                nativeBytes(littleEndianShort(header, 10) * 1_000_000_000L / 48_000L),
                nativeBytes(3_840L * 1_000_000_000L / 48_000L)
            )
        )
        .build()

    private fun littleEndianShort(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun littleEndianInt(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun nativeBytes(value: Long): ByteArray =
        ByteBuffer.allocate(8).order(ByteOrder.nativeOrder()).putLong(value).array()

    private fun nativeLong(bytes: ByteArray): Long =
        ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder()).long
}
