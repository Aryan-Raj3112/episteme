package com.aryan.reader.data

import android.content.Context
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.slot
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.util.concurrent.TimeUnit

class RecentFilesRepositoryCoverPruneTest {

    private lateinit var repository: RecentFilesRepository
    private lateinit var recentFileDao: RecentFileDao
    private lateinit var coverDir: File

    @Before
    fun setUp() {
        val testRoot = File("build/test-tmp/RecentFilesRepositoryCoverPruneTest/${System.nanoTime()}")
        val filesDir = File(testRoot, "files").apply { mkdirs() }
        val cacheDir = File(testRoot, "cache").apply { mkdirs() }

        val context = mockk<Context>(relaxed = true)
        every { context.applicationContext } returns context
        every { context.filesDir } returns filesDir
        every { context.cacheDir } returns cacheDir

        recentFileDao = mockk()
        val shelfDao = mockk<ShelfDao>()
        val tagDao = mockk<TagDao>()
        val db = mockk<AppDatabase>()
        every { db.recentFileDao() } returns recentFileDao
        every { db.shelfDao() } returns shelfDao
        every { db.tagDao() } returns tagDao
        every { shelfDao.getAllActiveShelves() } returns flowOf(emptyList())
        every { shelfDao.getAllBookShelfCrossRefs() } returns flowOf(emptyList())
        every { tagDao.getAllTags() } returns flowOf(emptyList())
        every { tagDao.getAllBookTagCrossRefs() } returns flowOf(emptyList())

        mockkObject(AppDatabase.Companion)
        every { AppDatabase.getDatabase(any()) } returns db

        repository = RecentFilesRepository(context)
        coverDir = File(filesDir, COVER_CACHE_DIR).apply { mkdirs() }
    }

    @After
    fun tearDown() {
        unmockkObject(AppDatabase.Companion)
    }

    @Test
    fun `prune with no stale files never reads the database`() = runTest {
        coverDir.resolve("fresh.jpg").writeText("x")

        val pruned = repository.pruneCoverCache()

        assertEquals(0, pruned)
        coVerify(exactly = 0) { recentFileDao.getReferencedCoverPaths(any()) }
    }

    @Test
    fun `prune deletes unreferenced stale files and keeps referenced or fresh ones`() = runTest {
        val orphan = staleFile("orphan.jpg")
        val referenced = staleFile("referenced.jpg")
        val fresh = coverDir.resolve("fresh.jpg").apply { writeText("x") }

        val requested = slot<List<String>>()
        coEvery { recentFileDao.getReferencedCoverPaths(capture(requested)) } returns
            listOf(referenced.absolutePath)

        val pruned = repository.pruneCoverCache()

        assertEquals(1, pruned)
        assertFalse(orphan.exists())
        assertTrue(referenced.exists())
        assertTrue(fresh.exists())
        assertEquals(
            setOf(orphan.absolutePath, referenced.absolutePath),
            requested.captured.toSet(),
        )
    }

    @Test
    fun `prune asks the database only about files it is about to consider`() = runTest {
        val stale = staleFile("stale.jpg")
        coverDir.resolve("fresh.jpg").writeText("x")

        coEvery { recentFileDao.getReferencedCoverPaths(any()) } returns emptyList()

        assertEquals(1, repository.pruneCoverCache())
        assertFalse(stale.exists())
    }

    private fun staleFile(name: String): File {
        val file = coverDir.resolve(name).apply { writeText("x") }
        val twoHoursAgo = System.currentTimeMillis() - TimeUnit.HOURS.toMillis(2)
        check(file.setLastModified(twoHoursAgo)) { "could not age ${file.name}" }
        return file
    }
}