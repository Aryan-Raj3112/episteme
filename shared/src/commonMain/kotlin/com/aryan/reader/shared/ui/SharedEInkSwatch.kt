package com.aryan.reader.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.aryan.reader.shared.LocalEInkDisplay

/**
 * The round swatch that opens a colour picker.
 *
 * A rainbow sweep is a picture of colour: on a monochrome panel it dithers into noise and
 * tells the reader nothing about what they will get. The swatch becomes an outlined empty
 * circle there — the same affordance, drawn with the levels the panel actually has — and the
 * picker behind it still accepts any value.
 *
 * One helper rather than a copy per screen: the affordance is shared UI, so the rule for
 * drawing it has to be too.
 */
@Composable
fun readerColorWheelBackground(shape: Shape = CircleShape): Modifier =
    if (LocalEInkDisplay.current.monochromeContent) {
        Modifier
            .background(MaterialTheme.colorScheme.surfaceVariant, shape)
            .border(2.dp, MaterialTheme.colorScheme.outline, shape)
    } else {
        Modifier.background(
            Brush.sweepGradient(
                listOf(
                    Color.Red,
                    Color.Magenta,
                    Color.Blue,
                    Color.Cyan,
                    Color.Green,
                    Color.Yellow,
                    Color.Red,
                )
            ),
            shape
        )
    }
