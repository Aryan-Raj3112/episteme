package com.aryan.reader.shared

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberEInkDisplayController(): EInkDisplayController {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        val prefs = context.getSharedPreferences("eink_display", Context.MODE_PRIVATE)
        val initial = EInkDisplayProfile(
            enabled = prefs.getBoolean(EInkPrefEnabled, false),
            panel = EInkPanelType.fromId(prefs.getString(EInkPrefPanel, null)),
            appearance = EInkAppearance.fromId(prefs.getString(EInkPrefAppearance, null)),
            ghostRefreshIntervalPages = prefs.getInt(EInkPrefGhostRefreshPages, 0),
        )
        EInkDisplayController(initial) { profile ->
            prefs.edit()
                .putBoolean(EInkPrefEnabled, profile.enabled)
                .putString(EInkPrefPanel, profile.panel.id)
                .putString(EInkPrefAppearance, profile.appearance.id)
                .putInt(EInkPrefGhostRefreshPages, profile.ghostRefreshIntervalPages)
                .apply()
        }
    }
}
