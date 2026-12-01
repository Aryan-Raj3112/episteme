package com.aryan.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.aryan.reader.shared.ui.animatedPadding
import com.aryan.reader.shared.ui.rememberAnimatedDpState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SharedAnimatedInsetsTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun animatedPaddingUpdatesLayoutWithoutRecomposingItsCaller() {
        val target = mutableStateOf(0.dp)
        var compositions = 0
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            compositions++
            val animatedPadding = rememberAnimatedDpState(
                targetValue = target.value,
                durationMillis = 100,
            )
            Box(
                modifier = Modifier
                    .testTag("padded")
                    .animatedPadding(bottom = animatedPadding)
            ) {
                Box(Modifier.size(10.dp))
            }
        }
        composeTestRule.mainClock.advanceTimeBy(32)

        composeTestRule.runOnIdle { target.value = 100.dp }
        composeTestRule.mainClock.advanceTimeBy(32)
        val compositionsAfterTargetChange = compositions
        composeTestRule.mainClock.advanceTimeBy(300)
        composeTestRule.mainClock.advanceTimeBy(16)

        assertEquals(compositionsAfterTargetChange, compositions)
        composeTestRule.onNodeWithTag("padded").assertHeightIsEqualTo(110.dp)
        composeTestRule.mainClock.autoAdvance = true
    }
}
