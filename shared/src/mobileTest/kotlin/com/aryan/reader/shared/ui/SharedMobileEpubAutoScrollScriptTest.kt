package com.aryan.reader.shared.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SharedMobileEpubAutoScrollScriptTest {
    @Test
    fun `direct command replaces auto scroll and the retrying locator restore`() {
        assertEquals(
            "command",
            sharedMobileEpubCompositeNavigationScript(
                directCommandScript = "command",
                autoScrollCommandScript = "auto",
                restoreScript = "restore",
            )
        )
        // Auto-scroll start/stop must travel with the restore, otherwise the stop written on
        // first composition would suppress reopening at the saved position.
        assertEquals(
            "auto\nrestore",
            sharedMobileEpubCompositeNavigationScript(
                directCommandScript = null,
                autoScrollCommandScript = "auto",
                restoreScript = "restore",
            )
        )
        assertEquals(
            "restore",
            sharedMobileEpubCompositeNavigationScript(null, null, "restore")
        )
        assertEquals("", sharedMobileEpubCompositeNavigationScript(null, null, null))
    }

    @Test
    fun `scroll to top stops the frame loop before jumping`() {
        val script = sharedMobileEpubScrollToTopScript()

        assertTrue(script.contains("cancelAnimationFrame"))
        assertTrue(script.contains("readerIosAutoScrollFrame = null"))
        assertTrue(script.contains("window.scrollTo(0, 0)"))
        assertTrue(script.contains("setTimeout"))
    }
}
