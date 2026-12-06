package com.aryan.reader.shared.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame

class SharedReaderImageBitmapCacheTest {

    @Test
    fun cacheEvictsLeastRecentlyUsedWhenByteBudgetIsExceeded() = runTest {
        // Each 10x10 bitmap is 400 bytes; a 1000-byte budget holds two.
        val cache = SharedReaderImageBitmapCache(maxBytes = 1000L, maxEntries = 10)
        val first = FakeImageBitmap(10, 10)
        val second = FakeImageBitmap(10, 10)
        val third = FakeImageBitmap(10, 10)

        cache.put("first", first)
        cache.put("second", second)
        assertSame(first, cache.peek("first"))
        cache.put("third", third)

        assertNull(cache.peek("second"))
        assertSame(first, cache.peek("first"))
        assertSame(third, cache.peek("third"))
        assertEquals(2, cache.cachedEntryCount())
        assertEquals(800L, cache.cachedBytes())
    }

    @Test
    fun replacingAnEntryUpdatesTheByteAccounting() = runTest {
        val cache = SharedReaderImageBitmapCache(maxBytes = 10_000L, maxEntries = 10)
        val small = FakeImageBitmap(10, 10)
        val large = FakeImageBitmap(20, 20)

        cache.put("image", small)
        cache.put("image", large)

        assertEquals(1, cache.cachedEntryCount())
        assertEquals(1600L, cache.cachedBytes())
        assertSame(large, cache.peek("image"))
    }

    @Test
    fun cacheDoesNotReuseABitmapDecodedForASmallerTarget() = runTest {
        val cache = SharedReaderImageBitmapCache(maxBytes = 10_000L, maxEntries = 10)
        val small = FakeImageBitmap(10, 10)

        cache.put("image", small, targetDimensionPx = 256)

        assertSame(small, cache.peek("image", targetDimensionPx = 256))
        assertNull(cache.peek("image", targetDimensionPx = 512))
        assertEquals(0L, cache.cachedBytes())
    }

    @Test
    fun decodeDimensionIsBucketedAndCapped() {
        assertEquals(256, sharedReaderImageDecodeDimension(0, 0))
        assertEquals(256, sharedReaderImageDecodeDimension(200, 240))
        assertEquals(512, sharedReaderImageDecodeDimension(430, 300))
        assertEquals(2048, sharedReaderImageDecodeDimension(4000, 3000))
    }
}

private class FakeImageBitmap(
    override val width: Int,
    override val height: Int,
) : ImageBitmap {
    override val colorSpace: ColorSpace = ColorSpaces.Srgb
    override val hasAlpha: Boolean = true
    override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888

    override fun readPixels(
        buffer: IntArray,
        startX: Int,
        startY: Int,
        width: Int,
        height: Int,
        bufferOffset: Int,
        stride: Int,
    ) = Unit

    override fun prepareToDraw() = Unit
}
