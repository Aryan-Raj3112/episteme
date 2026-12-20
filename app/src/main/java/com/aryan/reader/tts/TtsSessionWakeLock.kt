package com.aryan.reader.tts

import android.annotation.SuppressLint
import android.content.Context
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

internal interface TtsWakeLockHandle {
    val isHeld: Boolean
    fun acquire()
    fun release()
}

/**
 * Keeps the CPU awake for the lifetime of a TTS session, including the gap between the end of
 * one page/chapter and the start of the next.
 *
 * Direct-local speech is rendered by the TTS engine's own process, so the app has no active
 * AudioTrack of its own once an utterance ends; without a partial wake lock the device can
 * suspend mid hand-off and the next page only starts when the user wakes the screen. The lock is
 * released as soon as the session is explicitly stopped, and after a short idle grace once
 * playback finishes without a continuation.
 */
internal class TtsSessionWakeLock(
    private val scope: CoroutineScope,
    private val idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
    private val onIdleRelease: () -> Unit = {},
    private val createHandle: () -> TtsWakeLockHandle?,
) {
    constructor(
        context: Context,
        scope: CoroutineScope,
        idleTimeoutMs: Long = DEFAULT_IDLE_TIMEOUT_MS,
        onIdleRelease: () -> Unit = {},
    ) : this(
        scope = scope,
        idleTimeoutMs = idleTimeoutMs,
        onIdleRelease = onIdleRelease,
        createHandle = { createAndroidWakeLock(context) },
    )

    private var handle: TtsWakeLockHandle? = null
    private var idleJob: Job? = null

    val isHeld: Boolean
        get() = handle?.isHeld == true

    @SuppressLint("WakelockTimeout")
    fun acquire(reason: String) {
        idleJob?.cancel()
        idleJob = null
        val lock = handle ?: createHandle()?.also { handle = it } ?: return
        if (lock.isHeld) return
        try {
            lock.acquire()
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i("wake-lock-acquired reason=$reason")
        } catch (e: RuntimeException) {
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).w(e, "wake-lock-acquire-failed reason=$reason")
        }
    }

    /** Starts the bounded idle release; a later [acquire] cancels it. */
    fun scheduleIdleRelease() {
        if (!isHeld || idleJob?.isActive == true) return
        idleJob = scope.launch {
            delay(idleTimeoutMs)
            idleJob = null
            releaseNow()
            onIdleRelease()
        }
    }

    fun releaseNow() {
        idleJob?.cancel()
        idleJob = null
        val lock = handle ?: return
        if (!lock.isHeld) return
        try {
            lock.release()
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).i("wake-lock-released")
        } catch (e: RuntimeException) {
            Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).w(e, "wake-lock-release-failed")
        }
    }

    companion object {
        const val WAKE_LOCK_TAG = "reader:tts-session"
        const val DEFAULT_IDLE_TIMEOUT_MS = 60_000L
    }
}

private fun createAndroidWakeLock(context: Context): TtsWakeLockHandle? {
    val powerManager = context.applicationContext
        .getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return null
    val wakeLock = try {
        powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, TtsSessionWakeLock.WAKE_LOCK_TAG)
    } catch (e: RuntimeException) {
        Timber.tag(TTS_LOCAL_SPEAK_DIAG_TAG).w(e, "wake-lock-create-failed")
        return null
    }
    wakeLock.setReferenceCounted(false)
    return object : TtsWakeLockHandle {
        override val isHeld: Boolean get() = wakeLock.isHeld
        override fun acquire() = wakeLock.acquire()
        override fun release() = wakeLock.release()
    }
}
