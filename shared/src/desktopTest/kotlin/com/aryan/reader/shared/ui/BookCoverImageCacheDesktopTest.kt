package com.aryan.reader.shared.ui

import kotlinx.coroutines.test.runTest
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BookCoverImageCacheDesktopTest {

    @AfterTest
    fun tearDown() {
        BookCoverImageCache.clearForTests()
    }

    @Test
    fun decodesOnlyAsMuchAsTheViewNeeds() {
        withCoverFile { path ->
            val bitmap = decodeBookCoverBitmap(path, 512, 512)

            assertNotNull(bitmap)
            assertEquals(768, bitmap.width)
            assertEquals(512, bitmap.height)
        }
    }

    @Test
    fun cacheKeepsSeparateEntriesForDifferentViewSizes() = runTest {
        withCoverFile { path ->
            val large = BookCoverImageCache.load(path, 800, 800)
            val small = BookCoverImageCache.load(path, 256, 256)

            assertNotNull(large)
            assertNotNull(small)
            assertEquals(1200, large.width)
            assertEquals(256, small.height)
            assertTrue(large !== small)
            assertEquals(large, BookCoverImageCache.peek(path, 800, 800))
            assertEquals(small, BookCoverImageCache.peek(path, 256, 256))
            assertEquals(2, BookCoverImageCache.cacheEntryCountForTests())
            assertTrue(BookCoverImageCache.cacheByteCountForTests() > 0)
        }
    }

    @Test
    fun keepsAReasonableOriginalCoverByteForByte() {
        withCoverFile(width = 1200, height = 800) { path ->
            val original = File(path).readBytes()

            val normalized = normalizeBookCoverBytesWithSkia(original)

            assertNotNull(normalized)
            assertContentEquals(original, normalized)
        }
    }

    @Test
    fun reencodesAnOversizedOriginalToTheHighQualityTarget() {
        withCoverFile(width = 3200, height = 2000) { path ->
            val normalized = normalizeBookCoverBytesWithSkia(File(path).readBytes())

            assertNotNull(normalized)
            assertEquals(0xFF.toByte(), normalized[0])
            assertEquals(0xD8.toByte(), normalized[1])
            val decoded = ImageIO.read(ByteArrayInputStream(normalized))
            assertNotNull(decoded)
            assertEquals(1600, decoded.width)
            assertEquals(1000, decoded.height)
        }
    }

    private inline fun withCoverFile(
        width: Int = 1200,
        height: Int = 800,
        block: (String) -> Unit,
    ) {
        val file = Files.createTempFile("reader-cover-", ".png").toFile()
        try {
            val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
            val graphics = image.createGraphics()
            try {
                graphics.color = java.awt.Color(42, 92, 136)
                graphics.fillRect(0, 0, image.width, image.height)
            } finally {
                graphics.dispose()
            }
            ImageIO.write(image, "png", file)
            block(file.absolutePath)
        } finally {
            file.delete()
        }
    }
}
