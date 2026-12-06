package com.aryan.reader.data

import androidx.room.Room
import com.aryan.reader.FileType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ReadingProgressDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var books: RecentFileDao
    private lateinit var progress: ReadingProgressDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            RuntimeEnvironment.getApplication(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
        books = db.recentFileDao()
        progress = db.readingProgressDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `upsert replaces only the progress row`() = runTest {
        books.insertOrUpdateFile(book())
        val first = progressEntity(chapter = 1, cfi = "/1/0:0", percent = 10f, timestamp = 1_000L)
        progress.upsert(first)

        progress.upsert(first.copy(lastChapterIndex = 2, lastPositionCfi = "/2/5:9", progressPercentage = 25f, readingPositionModifiedTimestamp = 2_000L))

        val saved = progress.getByBookId("book-1")!!
        assertEquals(2, saved.lastChapterIndex)
        assertEquals("/2/5:9", saved.lastPositionCfi)
        assertEquals(25f, saved.progressPercentage)
        assertEquals(2_000L, saved.readingPositionModifiedTimestamp)
        assertNull(books.getFileByBookId("book-1")!!.lastPositionCfi)
    }

    @Test
    fun `newer progress rows are mirrored once without touching clean rows`() = runTest {
        books.insertOrUpdateFile(book())
        progress.upsert(
            progressEntity(chapter = 4, cfi = "/4/2:7", percent = 55f, timestamp = 5_000L)
        )

        assertEquals(1, books.mirrorNewerReadingProgress())
        val mirrored = books.getFileByBookId("book-1")!!
        assertEquals(4, mirrored.lastChapterIndex)
        assertEquals("/4/2:7", mirrored.lastPositionCfi)
        assertEquals(5_000L, mirrored.readingPositionModifiedTimestamp)

        // Both rows now agree, so the next launch must not rewrite the library row.
        assertEquals(0, books.mirrorNewerReadingProgress())
    }

    @Test
    fun `deleting a book cascades to its progress row`() = runTest {
        books.insertOrUpdateFile(book())
        progress.upsert(progressEntity(chapter = 3, cfi = "/3/0:0", percent = 40f, timestamp = 3_000L))

        books.deleteFilePermanently(listOf("book-1"))

        assertNull(progress.getByBookId("book-1"))
    }

    private fun progressEntity(
        chapter: Int,
        cfi: String,
        percent: Float,
        timestamp: Long,
    ) = ReadingProgressEntity(
        bookId = "book-1",
        lastChapterIndex = chapter,
        lastPositionCfi = cfi,
        progressPercentage = percent,
        locatorBlockIndex = 0,
        locatorCharOffset = 0,
        readingPositionModifiedTimestamp = timestamp,
    )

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
