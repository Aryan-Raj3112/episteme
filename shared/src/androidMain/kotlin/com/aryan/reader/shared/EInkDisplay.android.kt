package com.aryan.reader.shared

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * The stored profile, readable before Compose exists.
 *
 * An Activity has to pick its window theme before it composes anything, and the e-ink
 * profile decides that theme: without this the first window is the platform's day/night
 * background and an e-ink reader flashes the wrong polarity on every launch.
 */
fun readAndroidEInkDisplayProfile(context: Context): EInkDisplayProfile {
    val prefs = context.getSharedPreferences("eink_display", Context.MODE_PRIVATE)
    return EInkDisplayProfile(
        enabled = prefs.getBoolean(EInkPrefEnabled, false),
        panel = EInkPanelType.fromId(prefs.getString(EInkPrefPanel, null)),
        appearance = EInkAppearance.fromId(prefs.getString(EInkPrefAppearance, null)),
        ghostRefreshIntervalPages = prefs.getInt(EInkPrefGhostRefreshPages, 0),
    )
}

@Composable
actual fun rememberEInkDisplayController(): EInkDisplayController {
    val context = LocalContext.current.applicationContext
    return remember(context) {
        val prefs = context.getSharedPreferences("eink_display", Context.MODE_PRIVATE)
        val initial = readAndroidEInkDisplayProfile(context)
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
