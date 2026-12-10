package com.aryan.reader.shared.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Animates a [Dp] value without exposing it to composition.
 *
 * The returned [State] must only be read from a layout/draw lambda (for example
 * [animatedPadding]). Reading it directly in composition would invalidate the caller on every
 * animation frame, which is exactly the cost this helper exists to avoid in the readers' large
 * chrome scopes.
 */
@Composable
fun rememberAnimatedDpState(
    targetValue: Dp,
    durationMillis: Int,
): State<Dp> {
    val animatable = remember { Animatable(targetValue, Dp.VectorConverter) }
    LaunchedEffect(targetValue, durationMillis) {
        if (durationMillis <= 0) {
            animatable.snapTo(targetValue)
        } else if (animatable.value != targetValue) {
            animatable.animateTo(
                targetValue = targetValue,
                animationSpec = tween(durationMillis = durationMillis),
            )
        }
    }
    return animatable.asState()
}

/**
 * [androidx.compose.foundation.layout.padding] for animated insets, read in the layout phase.
 *
 * The state is intentionally read inside [layout], so an animation only re-measures the padded
 * element instead of recomposing the reader chrome that owns the animation.
 */
fun Modifier.animatedPadding(
    top: State<Dp>? = null,
    bottom: State<Dp>? = null,
): Modifier = layout { measurable, constraints ->
    val topPx = top?.value?.roundToPx() ?: 0
    val bottomPx = bottom?.value?.roundToPx() ?: 0
    val vertical = topPx + bottomPx
    val childConstraints = constraints.copy(
        minHeight = (constraints.minHeight - vertical).coerceAtLeast(0),
        maxHeight = (constraints.maxHeight - vertical).coerceAtLeast(0),
    )
    val placeable = measurable.measure(childConstraints)
    layout(placeable.width, placeable.height + vertical) {
        placeable.place(0, topPx)
    }
}
