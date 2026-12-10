package com.aryan.reader.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.Foundation.NSUserDefaults

@Composable
actual fun rememberEInkDisplayController(): EInkDisplayController = remember {
    val defaults = NSUserDefaults.standardUserDefaults
    val initial = EInkDisplayProfile(
        enabled = defaults.boolForKey(EInkPrefEnabled),
        panel = EInkPanelType.fromId(defaults.stringForKey(EInkPrefPanel)),
        appearance = EInkAppearance.fromId(defaults.stringForKey(EInkPrefAppearance)),
        ghostRefreshIntervalPages = defaults.integerForKey(EInkPrefGhostRefreshPages).toInt(),
    )
    EInkDisplayController(initial) { profile ->
        defaults.setBool(profile.enabled, forKey = EInkPrefEnabled)
        defaults.setObject(profile.panel.id, forKey = EInkPrefPanel)
        defaults.setObject(profile.appearance.id, forKey = EInkPrefAppearance)
        defaults.setInteger(profile.ghostRefreshIntervalPages.toLong(), forKey = EInkPrefGhostRefreshPages)
    }
}
