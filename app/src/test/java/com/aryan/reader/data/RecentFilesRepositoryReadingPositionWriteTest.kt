package com.aryan.reader.data

import androidx.room.Room
import com.aryan.reader.FileType
import com.aryan.reader.paginatedreader.Locator
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Exercises the real Room database so the progress/legacy split is verified end to end: a page turn
 * must not touch the 33-column library row, and the close-time mirror must copy it exactly once.
 */
@RunWith(RobolectricTestRunner::class)
class RecentFilesRepositoryReadingPositionWriteTest {

    private lateinit var db: AppDatabase
    private lateinit var books: RecentFileDao
    private lateinit var progress: ReadingProgressDao
    private lateinit var repository: RecentFilesRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        books = db.recentFileDao()
        progress = db.readingProgressDao()
        repository = RecentFilesRepository(RuntimeEnvironment.getApplication(), db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `pdf position write still updates the library row`() = runTest {
        books.insertOrUpdateFile(book())

        assertTrue(repository.updatePdfReadingPosition("book-1", page = 7, progress = 12.5f))

        val saved = books.getFileByBookId("book-1")!!
        assertEquals(7, saved.lastPage)
        assertEquals(12.5f, saved.progressPercentage)
        assertNull(progress.getByBookId("book-1"))
    }

    @Test
    fun `reflow progress mirrors to the source pdf without replacing its page`() = runTest {
        books.insertOrUpdateFile(book().copy(lastPage = 7, progressPercentage = 12.5f, timestamp = 1_000L))

        assertTrue(repository.updatePdfReadingProgressFromReflow("book-1", progress = 64f))

        val saved = books.getFileByBookId("book-1")!!
        assertEquals(7, saved.lastPage)
        assertEquals(64f, saved.progressPercentage)
        assertEquals(1_000L, saved.timestamp)
        assertTrue(saved.readingPositionModifiedTimestamp > saved.timestamp)
        assertNull(progress.getByBookId("book-1"))
    }

    @Test
    fun `epub position write touches only the progress table`() = runTest {
        books.insertOrUpdateFile(book())
        val locator = Locator(chapterIndex = 4, blockIndex = 11, charOffset = 3)

        assertTrue(
            repository.updateEpubReadingPosition(
                bookId = "book-1",
                locator = locator,
                cfiForWebView = "/4/11:3",
                progress = 33f
            )
        )

        val written = progress.getByBookId("book-1")!!
        assertEquals("/4/11:3", written.lastPositionCfi)
        assertEquals(4, written.lastChapterIndex)
        assertEquals(11, written.locatorBlockIndex)
        assertEquals(3, written.locatorCharOffset)
        assertEquals(33f, written.progressPercentage)

        // The library row is the thing that invalidates every observer. It must stay untouched.
        val libraryRow = books.getFileByBookId("book-1")!!
        assertNull(libraryRow.lastPositionCfi)
        assertNull(libraryRow.lastChapterIndex)
        assertNull(libraryRow.progressPercentage)
        assertEquals(1_000L, libraryRow.timestamp)
        assertEquals(1_000L, libraryRow.lastModifiedTimestamp)
    }

    @Test
    fun `epub position write reports a missing book when the foreign key rejects it`() = runTest {
        assertFalse(
            repository.updateEpubReadingPosition(
                bookId = "missing-book",
                locator = Locator(chapterIndex = 1, blockIndex = 0, charOffset = 0),
                cfiForWebView = null,
                progress = 5f
            )
        )
        assertNull(progress.getByBookId("missing-book"))
    }

    @Test
    fun `mirroring progress copies the durable row into the legacy row`() = runTest {
        books.insertOrUpdateFile(book())
        progress.upsert(
            ReadingProgressEntity(
                bookId = "book-1",
                lastChapterIndex = 2,
                lastPositionCfi = "/2/1:0",
                progressPercentage = 10f,
                locatorBlockIndex = 1,
                locatorCharOffset = 0,
                readingPositionModifiedTimestamp = 9_000L,
            )
        )

        assertTrue(repository.mirrorReadingProgressToRecentFiles("book-1"))

        val mirrored = books.getFileByBookId("book-1")!!
        assertEquals("/2/1:0", mirrored.lastPositionCfi)
        assertEquals(2, mirrored.lastChapterIndex)
        assertEquals(1, mirrored.locatorBlockIndex)
        assertEquals(0, mirrored.locatorCharOffset)
        assertEquals(10f, mirrored.progressPercentage)
        assertEquals(9_000L, mirrored.readingPositionModifiedTimestamp)
        assertEquals(1_000L, mirrored.timestamp)
        assertEquals(1_000L, mirrored.lastModifiedTimestamp)
    }

    private fun book() = RecentFileEntity(
        bookId = "book-1",
        uriString = "content://books/one",
        type = FileType.EPUB,
        displayName = "One.epub",
        timestamp = 1_000L,
        coverImagePath = null,
        title = "One",
        author = "Author",
        lastChapterIndex = null,
        lastPage = null,
        lastPositionCfi = null,
        progressPercentage = null,
        isRecent = true,
        isAvailable = true,
        lastModifiedTimestamp = 1_000L,
        isDeleted = false,
        locatorBlockIndex = null,
        locatorCharOffset = null,
        bookmarks = null,
        sourceFolderUri = null,
        isReflowPreferred = false,
        customName = null,
        highlights = null,
        fileSize = 123L,
        seriesName = null,
        seriesIndex = null,
        description = null,
        folderTextMetadataParsed = false,
    )
}
