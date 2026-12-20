package com.aryan.reader.agent

import android.app.Application
import com.aryan.reader.shared.agent.AgentLog
import com.aryan.reader.shared.agent.AgentLogLevel
import timber.log.Timber

/**
 * The app's log, where an agent can reach it.
 *
 * Android does not let an ordinary app read logcat — `READ_LOGS` is a system permission — so
 * the app records what it writes instead. It already funnels through Timber, which means
 * planting one tree captures every existing call without touching the call sites, and the
 * uncaught-exception handler catches the crash that would otherwise vanish when the process
 * dies. That is the difference between "the tap did nothing" and "the tap threw".
 */
internal object AndroidAgentLogs {

    private var installed = false

    fun install(application: Application) {
        if (installed) return
        installed = true

        Timber.plant(object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                AgentLog.record(
                    level = levelOf(priority),
                    tag = tag ?: "app",
                    message = message,
                    error = t?.let { error -> "${error::class.java.simpleName}: ${error.message}\n${error.stackTraceToString()}" },
                )
            }
        })

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Recorded before the process dies, and written without allocating a formatter
            // that might itself fail while the heap is exhausted.
            runCatching {
                AgentLog.e(
                    tag = "crash",
                    message = "${thread.name} died: ${error::class.java.simpleName}: ${error.message}",
                    error = error.stackTraceToString(),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun levelOf(priority: Int): AgentLogLevel = when (priority) {
        android.util.Log.VERBOSE -> AgentLogLevel.VERBOSE
        android.util.Log.DEBUG -> AgentLogLevel.DEBUG
        android.util.Log.INFO -> AgentLogLevel.INFO
        android.util.Log.WARN -> AgentLogLevel.WARN
        else -> AgentLogLevel.ERROR
    }
}
