package com.aryan.reader.tts

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TtsSessionWakeLockTest {

    private class FakeWakeLock : TtsWakeLockHandle {
        var acquireCount = 0
        var releaseCount = 0
        override var isHeld: Boolean = false
        override fun acquire() {
            acquireCount += 1
            isHeld = true
        }
        override fun release() {
            releaseCount += 1
            isHeld = false
        }
    }

    @Test
    fun `lock stays held through the idle grace and releases after it`() = runTest {
        val lock = FakeWakeLock()
        var idleCallbacks = 0
        val wakeLock = TtsSessionWakeLock(
            scope = backgroundScope,
            idleTimeoutMs = 1_000L,
            onIdleRelease = { idleCallbacks += 1 },
            createHandle = { lock },
        )

        wakeLock.acquire("session")
        assertTrue(wakeLock.isHeld)
        wakeLock.scheduleIdleRelease()

        advanceTimeBy(999L)
        runCurrent()
        assertTrue("must stay held during the hand-off grace", wakeLock.isHeld)
        assertTrue(idleCallbacks == 0)

        advanceTimeBy(2L)
        runCurrent()
        assertFalse("must release after the hand-off grace", wakeLock.isHeld)
        assertTrue(idleCallbacks == 1)
        assertTrue(lock.releaseCount == 1)
    }

    @Test
    fun `acquiring again cancels the pending idle release`() = runTest {
        val lock = FakeWakeLock()
        val wakeLock = TtsSessionWakeLock(
            scope = backgroundScope,
            idleTimeoutMs = 1_000L,
            createHandle = { lock },
        )

        wakeLock.acquire("session")
        wakeLock.scheduleIdleRelease()
        advanceTimeBy(500L)
        wakeLock.acquire("continuation")
        advanceTimeBy(2_000L)
        runCurrent()

        assertTrue(wakeLock.isHeld)
        assertTrue(lock.releaseCount == 0)
    }

    @Test
    fun `releaseNow drops the lock immediately and only once`() = runTest {
        val lock = FakeWakeLock()
        val wakeLock = TtsSessionWakeLock(
            scope = backgroundScope,
            createHandle = { lock },
        )

        wakeLock.acquire("session")
        wakeLock.releaseNow()
        wakeLock.releaseNow()

        assertFalse(wakeLock.isHeld)
        assertTrue(lock.releaseCount == 1)
    }
}
