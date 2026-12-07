package com.aryan.reader.shared.reader

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedBookLoadCacheCleanupTest {

    private fun file(name: String, age: Long, bytes: Long) =
        SharedBookLoadCacheFile(name = name, lastModifiedMillis = age, sizeBytes = bytes)

    @Test
    fun `cache under both budgets keeps every file`() {
        val files = listOf(file("a", 3, 10), file("b", 2, 10), file("c", 1, 10))
        assertEquals(emptySet<String>(), sharedBookLoadCacheFilesToDelete(files, maxEntries = 3, maxBytes = 30))
    }

    @Test
    fun `entry cap removes the oldest records`() {
        val files = listOf(file("new", 3, 10), file("middle", 2, 10), file("old", 1, 10))
        assertEquals(setOf("old"), sharedBookLoadCacheFilesToDelete(files, maxEntries = 2, maxBytes = 100))
    }

    @Test
    fun `byte cap removes oldest survivors until it fits`() {
        val files = listOf(file("new", 4, 40), file("middle", 3, 40), file("old", 2, 40), file("oldest", 1, 40))
        assertEquals(
            setOf("old", "oldest"),
            sharedBookLoadCacheFilesToDelete(files, maxEntries = 10, maxBytes = 80),
        )
    }

    @Test
    fun `entry and byte caps apply together`() {
        val files = listOf(file("a", 5, 60), file("b", 4, 60), file("c", 3, 60), file("d", 2, 60), file("e", 1, 60))
        assertEquals(
            setOf("c", "d", "e"),
            sharedBookLoadCacheFilesToDelete(files, maxEntries = 3, maxBytes = 120),
        )
    }

    @Test
    fun `single oversized record is evicted`() {
        assertEquals(
            setOf("huge"),
            sharedBookLoadCacheFilesToDelete(listOf(file("huge", 1, 500)), maxEntries = 10, maxBytes = 100),
        )
    }
}
