package com.aryan.reader.shared.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/**
 * A [Popup] with a full-screen tap-swallowing backdrop behind it.
 *
 * A plain Compose [Popup] is a non-modal window: an outside tap is delivered both to the popup
 * (dismissing it through `dismissOnClickOutside`) and to whatever is behind it. On Android a
 * non-focusable popup window lets outside touches propagate to the host window; on iOS/skiko a
 * non-focusable `ComposeSceneLayer` lets the hit test fall through to the main scene. A selection
 * menu or formatting popup dismissing with such a popup therefore also toggled the reader chrome,
 * turned a page, followed a link or hit a control under the finger.
 *
 * Here the popup is split in two layers: a full-screen backdrop popup that consumes outside taps
 * and invokes [onDismissRequest], and the anchored content popup above it. The content popup keeps
 * its original position provider, so placement is unchanged, and keeps its non-focusable window
 * when needed so a text field behind it does not lose focus/IME. Taps on the content's own padding
 * are swallowed by the content layer (a tap on a button inside still reaches the button first).
 */
@Composable
fun SharedTapDismissPopup(
    onDismissRequest: () -> Unit,
    popupPositionProvider: PopupPositionProvider,
    focusable: Boolean = false,
    content: @Composable () -> Unit,
) {
    Popup(
        popupPositionProvider = SharedTapDismissZeroPositionProvider,
        onDismissRequest = null,
        properties = PopupProperties(
            focusable = false,
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            clippingEnabled = true,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .testTag(SharedTapDismissPopupBackdropTag)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest,
                ),
        )
    }
    Popup(
        popupPositionProvider = popupPositionProvider,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(
            focusable = focusable,
            dismissOnBackPress = true,
            dismissOnClickOutside = false,
            clippingEnabled = true,
        ),
    ) {
        Box(modifier = Modifier.sharedPopupContentTapGuard()) {
            content()
        }
    }
}

/** Test tag of the tap-swallowing backdrop [SharedTapDismissPopup] draws behind its content. */
const val SharedTapDismissPopupBackdropTag = "SharedTapDismissPopupBackdrop"

/**
 * Position provider matching Compose's `Popup(alignment, offset)` placement (the same math as its
 * `AlignmentOffsetPositionProvider`). Kept in shared code so Android and iOS place a
 * [SharedTapDismissPopup]'s content exactly where the plain popup used to be.
 */
fun sharedAlignmentPopupPositionProvider(
    alignment: Alignment,
    offset: IntOffset = IntOffset.Zero,
): PopupPositionProvider = object : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val anchorAlignmentPoint = alignment.align(IntSize.Zero, anchorBounds.size, layoutDirection)
        // Note the negative sign: the popup alignment point contributes negative offset.
        val popupAlignmentPoint = -alignment.align(IntSize.Zero, popupContentSize, layoutDirection)
        val resolvedUserOffset = IntOffset(
            offset.x * (if (layoutDirection == LayoutDirection.Ltr) 1 else -1),
            offset.y,
        )
        return anchorBounds.topLeft +
            anchorAlignmentPoint +
            popupAlignmentPoint +
            resolvedUserOffset
    }
}

/**
 * Consumes taps that land on a popup's own content/padding so they neither reach the backdrop
 * behind it (which would dismiss) nor anything underneath. Buttons and other clickables inside
 * still consume their own taps first.
 */
fun Modifier.sharedPopupContentTapGuard(): Modifier {
    return pointerInput(Unit) { detectTapGestures { } }
}

private val SharedTapDismissZeroPositionProvider = object : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset.Zero
}
