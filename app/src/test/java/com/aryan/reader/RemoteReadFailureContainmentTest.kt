package com.aryan.reader

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class RemoteReadFailureContainmentTest {

    /**
     * The shape of `MainViewModel.syncWithCloudLocked`: two parallel remote
     * reads with the error handling inside the `coroutineScope` body. A
     * rejected Firestore read used to cancel the scope and be rethrown at the
     * scope boundary, which is outside that handler - an uncaught
     * `FirebaseFirestoreException` (Crashlytics: PERMISSION_DENIED).
     */
    @Test
    fun rejectedRemoteReadReachesTheHandlerInsteadOfEscapingTheScope() = runBlocking {
        var handled: Throwable? = null
        try {
            coroutineScope {
                val books = async(Dispatchers.IO) {
                    captureRemoteFailure<List<String>> {
                        throw IllegalStateException("PERMISSION_DENIED")
                    }
                }
                val shelves = async(Dispatchers.IO) {
                    captureRemoteFailure { listOf("shelf") }
                }
                try {
                    books.await().getOrThrow()
                    shelves.await().getOrThrow()
                } catch (e: Exception) {
                    handled = e
                }
            }
        } catch (t: Throwable) {
            fail("remote failure escaped the sync scope: $t")
        }
        assertEquals("PERMISSION_DENIED", handled?.message)
    }

    @Test
    fun captureRemoteFailureKeepsTheOriginalFailure() = runBlocking {
        val failure = IllegalArgumentException("nope")
        val result = captureRemoteFailure<Int> { throw failure }
        assertTrue(result.isFailure)
        assertSame(failure, result.exceptionOrNull())
    }

    @Test
    fun captureRemoteFailureRethrowsCancellation() = runBlocking {
        val cancellation = CancellationException("cancelled")
        try {
            captureRemoteFailure<Int> { throw cancellation }
            fail("cancellation must not be captured")
        } catch (thrown: CancellationException) {
            assertSame(cancellation, thrown)
        }
    }
}