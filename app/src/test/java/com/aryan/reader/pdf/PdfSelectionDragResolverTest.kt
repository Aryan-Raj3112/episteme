package com.aryan.reader.pdf

import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfSelectionDragResolverTest {

    private class FakePage : ReaderPage {
        var mappedRects = 0

        override suspend fun getPageWidthPoint(): Int = 100
        override suspend fun getPageHeightPoint(): Int = 200
        override suspend fun getPageRotation(): Int = 0
        override suspend fun renderPageBitmap(
            bitmap: android.graphics.Bitmap,
            startX: Int,
            startY: Int,
            drawSizeX: Int,
            drawSizeY: Int,
            renderAnnot: Boolean
        ) = Unit

        override suspend fun mapRectToDevice(
            startX: Int,
            startY: Int,
            sizeX: Int,
            sizeY: Int,
            rotate: Int,
            coords: RectF
        ): Rect {
            mappedRects++
            return Rect(
                (coords.left * 2f).toInt(),
                (coords.top * 2f).toInt(),
                (coords.right * 2f).toInt(),
                (coords.bottom * 2f).toInt()
            )
        }

        override suspend fun mapDeviceCoordsToPage(
            startX: Int,
            startY: Int,
            sizeX: Int,
            sizeY: Int,
            rotate: Int,
            deviceX: Int,
            deviceY: Int
        ): PointF = PointF(deviceX / 2f, deviceY / 2f)

        override suspend fun openTextPage(): ReaderTextPage = error("unused")
        override suspend fun getLinks(): List<ReaderLink> = emptyList()
        override fun getNativePointer(): Long = 0L
        override fun close() = Unit
    }

    private class FakeTextPage(
        private val hits: ArrayDeque<Int>,
        private val rects: List<RectF>
    ) : ReaderTextPage {
        val charIndexToleranceCalls = mutableListOf<Pair<Double, Double>>()

        override suspend fun textPageCountChars(): Int = 11
        override suspend fun textPageGetText(startIndex: Int, count: Int): String? = null
        override suspend fun textPageGetRectsForRanges(ranges: IntArray): List<ReaderTextRect> =
            rects.map { ReaderTextRect(it) }

        override suspend fun textPageGetCharIndexAtPos(
            x: Double,
            y: Double,
            xTolerance: Double,
            yTolerance: Double
        ): Int {
            charIndexToleranceCalls.add(xTolerance to yTolerance)
            return hits.removeFirstOrNull() ?: -1
        }

        override suspend fun textPageGetCharBox(index: Int): RectF = RectF(0f, 10f, 5f, 14f)
        override suspend fun textPageGetUnicode(index: Int): Int = 'a'.code
        override suspend fun loadWebLink(): ReaderWebLinks? = null
        override fun close() = Unit
    }

    @Test
    fun `drag sample extends the selection and maps rects once per returned rect`() = runTest {
        val page = FakePage()
        val textPage = FakeTextPage(
            hits = ArrayDeque(listOf(6)),
            rects = listOf(RectF(0f, 0f, 7f, 10f), RectF(3f, 3f, 3f, 3f))
        )

        val update = resolvePdfiumDragSelectionUpdate(
            page = page,
            textPage = textPage,
            touchInContent = Offset(14f, 10f),
            pageCharCount = 11,
            currentRange = 0 to 5,
            activeHandle = Handle.END,
            bitmapWidth = 200,
            bitmapHeight = 400,
            rotation = 0
        )

        requireNotNull(update)
        assertEquals(Handle.END, update.activeHandle)
        assertEquals(0 to 7, update.range)
        assertEquals(listOf(Rect(0, 0, 14, 20)), update.screenRects)
        assertEquals(2, page.mappedRects)
    }

    @Test
    fun `drag sample inside the same character returns null without remapping`() = runTest {
        val page = FakePage()
        val textPage = FakeTextPage(
            hits = ArrayDeque(listOf(6)),
            rects = listOf(RectF(0f, 0f, 7f, 10f))
        )

        val update = resolvePdfiumDragSelectionUpdate(
            page = page,
            textPage = textPage,
            touchInContent = Offset(14f, 10f),
            pageCharCount = 11,
            currentRange = 0 to 7,
            activeHandle = Handle.END,
            bitmapWidth = 200,
            bitmapHeight = 400,
            rotation = 0
        )

        assertNull(update)
        assertEquals(0, page.mappedRects)
    }

    @Test
    fun `drag sample crossing the start handle swaps handles like the selection engine`() = runTest {
        val page = FakePage()
        val textPage = FakeTextPage(
            hits = ArrayDeque(listOf(2)),
            rects = listOf(RectF(2f, 0f, 5f, 10f))
        )

        val update = resolvePdfiumDragSelectionUpdate(
            page = page,
            textPage = textPage,
            touchInContent = Offset(4f, 10f),
            pageCharCount = 11,
            currentRange = 4 to 9,
            activeHandle = Handle.END,
            bitmapWidth = 200,
            bitmapHeight = 400,
            rotation = 0
        )

        requireNotNull(update)
        assertEquals(Handle.START, update.activeHandle)
        assertEquals(2 to 5, update.range)
        assertEquals(listOf(Rect(4, 0, 10, 20)), update.screenRects)
    }

    @Test
    fun `drag sample uses the wide search fallback when direct hit misses`() = runTest {
        val page = FakePage()
        val textPage = FakeTextPage(
            hits = ArrayDeque(listOf(-1, 6)),
            rects = listOf(RectF(0f, 0f, 7f, 10f))
        )

        val update = resolvePdfiumDragSelectionUpdate(
            page = page,
            textPage = textPage,
            touchInContent = Offset(14f, 10f),
            pageCharCount = 11,
            currentRange = 0 to 5,
            activeHandle = Handle.END,
            bitmapWidth = 200,
            bitmapHeight = 400,
            rotation = 0
        )

        requireNotNull(update)
        assertEquals(0 to 7, update.range)
        assertEquals(2, textPage.charIndexToleranceCalls.size)
        assertEquals(100.0, textPage.charIndexToleranceCalls[1].first, 0.0001)
        assertEquals(15.0, textPage.charIndexToleranceCalls[1].second, 0.0001)
    }
}
