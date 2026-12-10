package com.aryan.reader

import android.content.ComponentCallbacks2
import android.graphics.Bitmap
import com.aryan.reader.data.RecentFileItem
import com.aryan.reader.pdf.PdfThumbnailCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The low-memory hook must release the process's reclaimable caches when Android reports pressure,
 * and must not pay a re-decode just because the UI was hidden (normal backgrounding).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = MyApplication::class)
class MyApplicationMemoryTrimTest {

    @Test
    fun `running critical releases decoded pdf thumbnails`() {
        val app = RuntimeEnvironment.getApplication() as MyApplication
        PdfThumbnailCache.put("page@critical", bitmap())

        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)

        assertNull(PdfThumbnailCache.get("page@critical"))
    }

    @Test
    fun `running critical releases pinned library projection rows`() {
        val app = RuntimeEnvironment.getApplication() as MyApplication
        val cache = AndroidLibraryProjectionAdapter.projectionBookItemCache
        cache.clear()
        cache.map(
            RecentFileItem(
                bookId = "book-1",
                uriString = null,
                type = FileType.EPUB,
                displayName = "Book.epub",
                timestamp = 0L
            )
        )
        assertEquals(1, cache.size)

        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL)

        assertEquals(0, cache.size)
    }

    @Test
    fun `onLowMemory releases decoded pdf thumbnails`() {
        val app = RuntimeEnvironment.getApplication() as MyApplication
        PdfThumbnailCache.put("page@low", bitmap())

        app.onLowMemory()

        assertNull(PdfThumbnailCache.get("page@low"))
    }

    @Test
    fun `hiding the ui keeps decoded pdf thumbnails`() {
        val app = RuntimeEnvironment.getApplication() as MyApplication
        PdfThumbnailCache.put("page@hidden", bitmap())

        app.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)

        assertNotNull(PdfThumbnailCache.get("page@hidden"))
    }

    private fun bitmap(): Bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
}