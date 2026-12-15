package com.aryan.reader.pdf

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfiumEngineProviderTest {

    @Test
    fun `withPdfium is reentrant for nested work on the same coroutine`() = runTest {
        val value = PdfiumEngineProvider.withPdfium {
            PdfiumEngineProvider.withPdfium { 7 }
        }

        assertEquals(7, value)
    }

    @Test
    fun `background work waits for an active foreground interaction`() = runTest {
        val order = mutableListOf<String>()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()

        val foreground = launch {
            PdfiumEngineProvider.withPdfiumForegroundInteraction {
                entered.complete(Unit)
                release.await()
                order += "foreground"
            }
        }
        entered.await()

        val background = launch {
            PdfiumEngineProvider.withPdfiumBackground {
                order += "background"
            }
        }
        runCurrent()
        assertEquals(emptyList<String>(), order)

        release.complete(Unit)
        foreground.join()
        background.join()
        assertEquals(listOf("foreground", "background"), order)
    }
}
