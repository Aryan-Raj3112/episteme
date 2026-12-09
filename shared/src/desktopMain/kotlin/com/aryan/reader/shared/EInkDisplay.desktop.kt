package com.aryan.reader.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.prefs.Preferences

@Composable
actual fun rememberEInkDisplayController(): EInkDisplayController = remember {
    val prefs = runCatching {
        Preferences.userRoot().node("com/aryan/reader/eink")
    }.getOrNull()
    val initial = EInkDisplayProfile(
        enabled = prefs?.getBoolean(EInkPrefEnabled, false) ?: false,
        panel = EInkPanelType.fromId(prefs?.get(EInkPrefPanel, null)),
        appearance = EInkAppearance.fromId(prefs?.get(EInkPrefAppearance, null)),
        ghostRefreshIntervalPages = prefs?.getInt(EInkPrefGhostRefreshPages, 0) ?: 0,
    )
    EInkDisplayController(initial) { profile ->
        prefs?.let {
            it.putBoolean(EInkPrefEnabled, profile.enabled)
            it.put(EInkPrefPanel, profile.panel.id)
            it.put(EInkPrefAppearance, profile.appearance.id)
            it.putInt(EInkPrefGhostRefreshPages, profile.ghostRefreshIntervalPages)
        }
    }
}
