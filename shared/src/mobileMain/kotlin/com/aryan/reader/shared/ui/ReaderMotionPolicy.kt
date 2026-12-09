package com.aryan.reader.shared.ui

import androidx.compose.runtime.Composable
import com.aryan.reader.shared.LocalEInkDisplay
import com.aryan.reader.shared.ReaderMotionPolicy

/**
 * Reads the current platform accessibility/animation setting for the reader.
 *
 * An e-ink profile stops reader motion outright: the panel has no frame rate to animate
 * at, and a half-finished page turn is a ghost, not a transition.
 */
@Composable
fun rememberReaderMotionPolicy(): ReaderMotionPolicy {
    val policy = rememberPlatformReaderMotionPolicy()
    val eInk = LocalEInkDisplay.current.enabled
    return if (eInk) policy.copy(eInk = true) else policy
}

@Composable
internal expect fun rememberPlatformReaderMotionPolicy(): ReaderMotionPolicy
