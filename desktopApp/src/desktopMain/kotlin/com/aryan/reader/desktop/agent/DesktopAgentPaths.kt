package com.aryan.reader.desktop.agent

import com.aryan.reader.desktop.desktopUserDataRoot
import java.io.File

internal const val DesktopDebugBuildProperty = "episteme.desktop.debug"

internal const val DesktopComposeResourcesDirProperty = "compose.application.resources.dir"

/** Diagnostic override, used by tests to keep the real library untouched. */
internal const val DesktopAgentDataRootProperty = "episteme.agent.dataRoot"

/** Where the agent surface keeps its discovery file, backups, lock, and audit log. */
internal object DesktopAgentPaths {

    fun dataRoot(): File =
        System.getProperty(DesktopAgentDataRootProperty)?.takeIf { it.isNotBlank() }?.let(::File)
            ?: desktopUserDataRoot()

    fun libraryFile(): File = File(dataRoot(), "library.json")

    fun discoveryFile(): File = File(dataRoot(), "agent.json")

    fun backupsDir(): File = File(dataRoot(), "library.backups")

    fun lockFile(): File = File(dataRoot(), "library.lock")

    fun auditFile(): File = File(dataRoot(), "agent.log")

    fun accessFile(): File = File(dataRoot(), "agent-access.txt")
}

/**
 * Whether this build offers agent access at all, and whether it is switched on.
 *
 * The switch exists only in debug builds (a packaged build can never enable the endpoint),
 * and it is off until it is turned on once from the dev tools dialog.
 */
internal object DesktopAgentAccess {

    val isDebugBuild: Boolean
        get() = System.getProperty(DesktopDebugBuildProperty, "false").toBoolean() ||
            // Compose sets this when the app runs from Gradle; a packaged app never has it.
            System.getProperty(DesktopComposeResourcesDirProperty) != null

    fun isAvailable(): Boolean = isDebugBuild

    fun isEnabled(): Boolean {
        if (!isDebugBuild) return false
        val file = DesktopAgentPaths.accessFile()
        if (!file.isFile) return false
        return runCatching { file.readText().trim() }.getOrNull() == "enabled"
    }

    fun setEnabled(enabled: Boolean) {
        val file = DesktopAgentPaths.accessFile()
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(if (enabled) "enabled" else "disabled")
        }
    }
}
