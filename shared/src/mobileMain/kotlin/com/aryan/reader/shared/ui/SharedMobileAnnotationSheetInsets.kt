package com.aryan.reader.shared.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.union
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity

/**
 * The window insets an annotation editor's `ModalBottomSheet` must expose to its own content.
 *
 * `ModalBottomSheet` does not render in the activity's window: Material3 hosts it in a dedicated
 * dialog window and calls `WindowCompat.setDecorFitsSystemWindows(window, false)` on it
 * (`ModalBottomSheet.android.kt`). That window therefore *never resizes for the keyboard* — the
 * activity's `android:windowSoftInputMode="adjustResize"` applies to the activity window only, and
 * the dialog's own soft-input mode comes from the theme, not from the manifest.
 *
 * The consequence is the reported bug: pass `WindowInsets.navigationBars` here and the editor's body
 * is measured at full resting height while the IME covers its lower half, so the note field sits
 * *behind* the keyboard. `imePadding()` on the body cannot rescue that on its own — it pads with
 * whatever IME inset the dialog's view tree was given, and this parameter is what decides that.
 *
 * The IME inset is therefore included explicitly. `navigationBars` stays in the union so the sheet
 * keeps its resting bottom gap when the keyboard is closed (and on gesture-navigation devices, where
 * the bottom inset is otherwise small).
 *
 * Which insets are consumed is [SharedMobileAnnotationSheetInset.all]; this is that contract mapped
 * onto Compose insets.
 */
@Composable
fun sharedMobileAnnotationSheetInsets(): WindowInsets {
    val consumed = SharedMobileAnnotationSheetInset.all
    val navigationBars =
        if (SharedMobileAnnotationSheetInset.NAVIGATION_BARS in consumed) WindowInsets.navigationBars
        else WindowInsets(0, 0, 0, 0)
    return if (SharedMobileAnnotationSheetInset.IME in consumed) navigationBars.union(WindowInsets.ime)
    else navigationBars
}

/**
 * Whether the keyboard is up, as seen by an annotation editor.
 *
 * Read from the same IME inset the sheet is given rather than from a separately tracked flag, so the
 * layout policy and the padding can never disagree about the keyboard's presence. `isImeVisible` is
 * Android-only in this Compose version, hence the non-zero height test.
 */
@Composable
fun sharedMobileAnnotationSheetImeVisible(): Boolean =
    WindowInsets.ime.getBottom(LocalDensity.current) > 0
