package com.aryan.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aryan.reader.shared.ui.SharedTapDismissPopup
import com.aryan.reader.shared.ui.SharedTapDismissPopupBackdropTag
import com.aryan.reader.shared.ui.sharedAlignmentPopupPositionProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The shared popup wrapper owns a full-screen backdrop: an outside tap must only dismiss the
 * popup, never reach the reader/toolbar control behind it (issue #653).
 */
@RunWith(AndroidJUnit4::class)
class SharedTapDismissPopupTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun tappingTheBackdropDismissesWithoutReachingTheContentBehindIt() {
        var backgroundClicks = 0
        var dismissRequests = 0
        var popupVisible by mutableStateOf(true)

        composeTestRule.setContent {
            MaterialTheme {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .testTag("background")
                            .clickable { backgroundClicks++ }
                    )
                    if (popupVisible) {
                        SharedTapDismissPopup(
                            onDismissRequest = {
                                dismissRequests++
                                popupVisible = false
                            },
                            popupPositionProvider = sharedAlignmentPopupPositionProvider(Alignment.Center),
                        ) {
                            Box(
                                Modifier
                                    .size(96.dp)
                                    .testTag("popupContent")
                            ) {
                                Text("menu")
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("popupContent").assertIsDisplayed()
        composeTestRule.onNodeWithTag(SharedTapDismissPopupBackdropTag).performClick()
        composeTestRule.waitForIdle()

        assertThat(dismissRequests).isEqualTo(1)
        assertThat(backgroundClicks).isEqualTo(0)
    }

    @Test
    fun tappingInsideThePopupContentDoesNotDismissAndKeepsButtonsWorking() {
        var dismissRequests = 0
        var actionClicks = 0

        composeTestRule.setContent {
            MaterialTheme {
                SharedTapDismissPopup(
                    onDismissRequest = { dismissRequests++ },
                    popupPositionProvider = sharedAlignmentPopupPositionProvider(Alignment.Center),
                ) {
                    Box(
                        Modifier
                            .size(120.dp)
                            .testTag("popupContent")
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .testTag("popupAction")
                                .clickable { actionClicks++ }
                        )
                    }
                }
            }
        }

        composeTestRule.onNodeWithTag("popupAction").performClick()
        composeTestRule.waitForIdle()

        assertThat(actionClicks).isEqualTo(1)
        assertThat(dismissRequests).isEqualTo(0)
    }
}
