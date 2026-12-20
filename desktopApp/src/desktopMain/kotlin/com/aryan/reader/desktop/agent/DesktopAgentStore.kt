package com.aryan.reader.desktop.agent

import com.aryan.reader.desktop.DesktopLibraryDatabase
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.SharedLibrarySnapshotJson
import com.aryan.reader.shared.agent.AgentBackup
import com.aryan.reader.shared.agent.AgentFailure
import com.aryan.reader.shared.agent.AgentSnapshotStore
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * The desktop persistence boundary. When the app is running, [liveSnapshot]/[applyToApp]
 * route every read and write through the app's own state, so agent changes appear in the
 * UI and are saved by the same debounced writer the UI uses. When the app is closed (the
 * CLI), the same class reads and writes the library file directly, under a lock held by the
 * app while it runs.
 */
internal class DesktopAgentStore(
    private val database: DesktopLibraryDatabase = DesktopLibraryDatabase(DesktopAgentPaths.libraryFile()),
    private val liveSnapshot: (() -> SharedLibrarySnapshot?)? = null,
    private val applyToApp: ((SharedLibrarySnapshot) -> Unit)? = null,
    private val backupsDirectory: File = DesktopAgentPaths.backupsDir(),
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : AgentSnapshotStore {

    private val backupCounter = AtomicLong()

    override suspend fun load(): SharedLibrarySnapshot =
        liveSnapshot?.invoke() ?: database.load()

    override suspend fun save(snapshot: SharedLibrarySnapshot, reason: String) {
        writeBackup(load(), reason)
        val apply = applyToApp
        if (apply != null) {
            apply(snapshot)
        } else {
            database.save(snapshot)
        }
    }

    override suspend fun backups(limit: Int): List<AgentBackup> = backupFiles()
        .take(limit.coerceIn(1, 100))
        .map { file ->
            AgentBackup(
                id = file.name,
                // The reason is sanitized into the file name (colons become dashes), so the
                // dash-separated middle is the closest a backup can carry.
                reason = file.name.removeSuffix(".json").split('-').drop(1).dropLast(1).joinToString("-"),
                savedAtMillis = file.name.substringBefore('-').toLongOrNull() ?: 0L,
            )
        }

    override suspend fun restoreBackup(backupId: String?): SharedLibrarySnapshot {
        val file = if (backupId == null) {
            backupFiles().firstOrNull()
        } else {
            backupFiles().firstOrNull { it.name == backupId }
                ?: backupFiles().firstOrNull { it.name.startsWith(backupId) }
        } ?: throw AgentFailure.notFound("backup", backupId ?: "newest")
        val raw = runCatching { file.readText() }.getOrNull()
            ?: throw AgentFailure.notFound("backup", file.name)
        return SharedLibrarySnapshotJson.decodeOrEmpty(raw)
    }

    private fun writeBackup(snapshot: SharedLibrarySnapshot, reason: String) {
        runCatching {
            backupsDirectory.mkdirs()
            val safeReason = reason
                .lowercase()
                .map { character -> if (character.isLetterOrDigit() || character == '.') character else '-' }
                .joinToString("")
                .trim('-')
                .take(40)
                .ifEmpty { "change" }
            val stamp = nowMillis()
            val sequence = backupCounter.incrementAndGet()
            val file = File(backupsDirectory, "$stamp-$safeReason-$sequence.json")
            val temporary = File(backupsDirectory, "${file.name}.tmp")
            temporary.writeText(SharedLibrarySnapshotJson.encode(snapshot))
            if (!temporary.renameTo(file)) {
                file.writeText(temporary.readText())
                temporary.delete()
            }
            pruneBackups()
        }
    }

    private fun backupFiles(): List<File> = runCatching {
        backupsDirectory.listFiles { file -> file.isFile && file.name.endsWith(".json") }
            ?.sortedWith(
                compareByDescending<File> { it.lastModified() }.thenByDescending { it.name },
            )
            .orEmpty()
    }.getOrDefault(emptyList())

    private fun pruneBackups() {
        val files = backupFiles()
        if (files.size <= MaxBackups) return
        files.drop(MaxBackups)
            .sortedBy { it.lastModified() }
            .forEach { file -> runCatching { file.delete() } }
    }

    private companion object {
        const val MaxBackups = 40
    }
}
