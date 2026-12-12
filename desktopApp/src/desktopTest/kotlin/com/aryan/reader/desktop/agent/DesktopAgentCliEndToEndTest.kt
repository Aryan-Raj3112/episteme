package com.aryan.reader.desktop.agent

import com.aryan.reader.desktop.DesktopLibraryDatabase
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.agent.SharedJvmAgentLock
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The whole local path, end to end: the CLI parses, the transport takes the lock, the
 * session runs the op, and the store writes the library file.
 */
class DesktopAgentCliEndToEndTest {

    private val directory: File = Files.createTempDirectory("episteme-agent-cli").toFile()

    @AfterTest
    fun cleanUp() {
        System.clearProperty(DesktopAgentDataRootProperty)
        directory.deleteRecursively()
    }

    private fun installDataRoot() {
        System.setProperty(DesktopAgentDataRootProperty, directory.absolutePath)
        DesktopLibraryDatabase(File(directory, "library.json")).save(SharedLibrarySnapshot())
    }

    private fun fontSizeInLibraryFile(): Int =
        DesktopLibraryDatabase(File(directory, "library.json")).load().readerDefaultSettings.fontSize

    @Test
    fun `the CLI writes the library file, and undo puts it back`() {
        installDataRoot()

        val set = DesktopAgentCli.run(arrayOf("settings", "set", "reader.epub.fontSize", "20"))
        assertEquals(0, set)
        assertEquals(20, fontSizeInLibraryFile())

        val undo = DesktopAgentCli.run(arrayOf("undo"))
        assertEquals(0, undo)
        assertEquals(18, fontSizeInLibraryFile())
    }

    @Test
    fun `a smart shelf created from the CLI reaches the library file`() {
        installDataRoot()
        val code = DesktopAgentCli.run(
            arrayOf(
                "shelves", "create", "Everything",
                "--smart", "--rule", "TITLE:CONTAINS:a",
            ),
        )
        assertEquals(0, code)
        val shelf = DesktopLibraryDatabase(File(directory, "library.json")).load().shelfRecords.single()
        assertEquals("Everything", shelf.name)
        assertTrue(shelf.isSmart)
    }

    @Test
    fun `the CLI refuses to write while the app holds the library`() {
        installDataRoot()
        val lock = SharedJvmAgentLock(DesktopAgentPaths.lockFile())
        assertTrue(lock.tryAcquire())
        lock.use {
            val code = DesktopAgentCli.run(arrayOf("settings", "set", "reader.epub.fontSize", "30"))
            assertEquals(3, code)
            assertEquals(18, fontSizeInLibraryFile())
        }
        // Once the lock is free again, the same command succeeds.
        assertEquals(0, DesktopAgentCli.run(arrayOf("settings", "set", "reader.epub.fontSize", "30")))
        assertEquals(30, fontSizeInLibraryFile())
    }

    @Test
    fun `an unknown op exits with a failure code and changes nothing`() {
        installDataRoot()
        val code = DesktopAgentCli.run(arrayOf("op", "does.not.exist"))
        assertEquals(1, code)
        assertEquals(18, fontSizeInLibraryFile())
    }

    @Test
    fun `doctor reports where the app keeps its files`() {
        installDataRoot()
        assertEquals(0, DesktopAgentCli.run(arrayOf("doctor")))
        assertTrue(DesktopAgentPaths.discoveryFile().parentFile == directory)
    }
}
