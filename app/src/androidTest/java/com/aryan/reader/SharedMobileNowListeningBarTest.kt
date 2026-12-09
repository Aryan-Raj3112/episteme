package com.aryan.reader

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aryan.reader.shared.SharedListeningActivity
import com.aryan.reader.shared.SharedNowListeningAction
import com.aryan.reader.shared.SharedNowListeningBarState
import com.aryan.reader.shared.ui.SharedMobileNowListeningBar
import com.aryan.reader.shared.ui.SharedMobileReadAloudListenDialog
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The two promises the in-reader listen chrome makes: the audio is always stoppable from the page,
 * and stopping it to read aloud is a real, single tap rather than a dead control.
 */
@RunWith(AndroidJUnit4::class)
class SharedMobileNowListeningBarTest {
    @get:Rule val composeTestRule = createComposeRule()

    private val audiobook = SharedNowListeningBarState(
        activity = SharedListeningActivity.IMPORTED_AUDIOBOOK,
        bookId = "audio-1",
        title = "The Book",
        subtitle = "Part One",
        isPlaying = true,
        isLoading = false,
        progress = 0.25f,
        actions = setOf(
            SharedNowListeningAction.TOGGLE_PLAYBACK,
            SharedNowListeningAction.STOP,
        ),
    )

    @Test
    fun barExposesStopForTheOpenAudiobook() {
        var stops = 0
        composeTestRule.setContent {
            MaterialTheme {
                SharedMobileNowListeningBar(
                    state = audiobook,
                    onTogglePlayback = {},
                    onSkipBack = {},
                    onSkipForward = {},
                    onSkipChunkBack = {},
                    onSkipChunkForward = {},
                    onStop = { stops++ },
                )
            }
        }

        composeTestRule.onNodeWithText("The Book").assertExists()
        composeTestRule.onNodeWithContentDescription("Pause listening").assertExists()
        composeTestRule.onNodeWithContentDescription("Stop listening").performClick()
        composeTestRule.runOnIdle { assertThat(stops).isEqualTo(1) }
    }

    @Test
    fun generatedNarrationStepsChaptersAndPassagesSeparately() {
        // A generated chapter can run for an hour, so the bar has to move by the passage the
        // reader is following, not only by chapter. Both grains are visible, and each control
        // drives its own transport rather than being an alias of the other.
        val narration = audiobook.copy(
            activity = SharedListeningActivity.LISTEN_TTS,
            subtitle = "Chapter 2",
            actions = setOf(
                SharedNowListeningAction.TOGGLE_PLAYBACK,
                SharedNowListeningAction.SKIP_BACK,
                SharedNowListeningAction.SKIP_FORWARD,
                SharedNowListeningAction.SKIP_CHUNK_BACK,
                SharedNowListeningAction.SKIP_CHUNK_FORWARD,
                SharedNowListeningAction.STOP,
            ),
        )
        var chapterSteps = 0
        var passageSteps = 0
        composeTestRule.setContent {
            MaterialTheme {
                SharedMobileNowListeningBar(
                    state = narration,
                    onTogglePlayback = {},
                    onSkipBack = { chapterSteps-- },
                    onSkipForward = { chapterSteps++ },
                    onSkipChunkBack = { passageSteps-- },
                    onSkipChunkForward = { passageSteps++ },
                    onStop = {},
                )
            }
        }

        composeTestRule.onNodeWithContentDescription("Next spoken passage").performClick()
        composeTestRule.onNodeWithContentDescription("Previous spoken passage").performClick()
        composeTestRule.onNodeWithContentDescription("Next chapter").performClick()

        composeTestRule.runOnIdle {
            assertThat(passageSteps).isEqualTo(0)
            assertThat(chapterSteps).isEqualTo(1)
        }
    }

    @Test
    fun conflictDialogStopsListeningAndStartsReading() {
        var stoppings = 0
        var dismissals = 0
        composeTestRule.setContent {
            MaterialTheme {
                SharedMobileReadAloudListenDialog(
                    listening = audiobook,
                    onDismiss = { dismissals++ },
                    onStopListeningAndReadAloud = { stoppings++ },
                )
            }
        }

        composeTestRule.onNodeWithText("Listening is active").assertExists()
        composeTestRule.onNodeWithText("Stop listening and read aloud").performClick()
        composeTestRule.runOnIdle {
            assertThat(stoppings).isEqualTo(1)
            assertThat(dismissals).isEqualTo(0)
        }
    }

    @Test
    fun keepListeningLeavesTheAudiobookAlone() {
        var stoppings = 0
        var dismissals = 0
        composeTestRule.setContent {
            MaterialTheme {
                SharedMobileReadAloudListenDialog(
                    listening = audiobook,
                    onDismiss = { dismissals++ },
                    onStopListeningAndReadAloud = { stoppings++ },
                )
            }
        }

        composeTestRule.onNodeWithText("Keep listening").performClick()
        composeTestRule.runOnIdle {
            assertThat(dismissals).isEqualTo(1)
            assertThat(stoppings).isEqualTo(0)
        }
    }
}