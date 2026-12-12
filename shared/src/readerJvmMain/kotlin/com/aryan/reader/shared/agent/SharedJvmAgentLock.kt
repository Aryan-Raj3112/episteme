package com.aryan.reader.shared.agent

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock

/**
 * One writer at a time. The running app holds this lock for its whole lifetime, so an
 * offline CLI cannot overwrite a snapshot the app would save next — and the CLI can still
 * work when the app is closed.
 */
class SharedJvmAgentLock(private val file: File) : AutoCloseable {

    private var channel: FileChannel? = null
    private var lock: FileLock? = null

    val isHeld: Boolean get() = lock?.isValid == true

    fun tryAcquire(): Boolean {
        if (isHeld) return true
        file.parentFile?.mkdirs()
        val opened = runCatching { RandomAccessFile(file, "rw").channel }.getOrNull() ?: return false
        val acquired = runCatching { opened.tryLock() }.getOrNull()
        if (acquired == null) {
            runCatching { opened.close() }
            return false
        }
        channel = opened
        lock = acquired
        return true
    }

    override fun close() {
        runCatching { lock?.release() }
        runCatching { channel?.close() }
        lock = null
        channel = null
    }
}
