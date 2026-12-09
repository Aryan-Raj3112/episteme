package com.aryan.reader.epubreader

import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aryan.reader.shared.SharedListeningActivity
import com.aryan.reader.shared.SharedNowListeningBarState
import com.aryan.reader.shared.SharedReaderTtsAvailability
import com.aryan.reader.shared.sharedReaderTtsAvailability

/**
 * The reader's listen transport, its read-aloud gate and the two UI flags that hang off both.
 *
 * One object rather than six values because the reader body is a single Compose lambda, and a
 * lambda carries its captures as method arguments. Dex caps one invocation at 255 argument words;
 * this screen is already deep into that budget, so a feature that added six captures pushed a
 * working screen over the cap (the failure is a `VerifyError` when the lambda class loads, not a
 * compile error). Adding the next listen value here keeps it one capture, not six.
 *
 * The transport values are [State]s, not plain fields, so the body reads the latest session and
 * callbacks without writing snapshot state during composition.
 */
@Stable
class EpubReaderListenUi(
    private val sessionState: State<SharedNowListeningBarState?>,
    private val togglePlaybackState: State<() -> Unit>,
    private val skipBackState: State<() -> Unit>,
    private val skipForwardState: State<() -> Unit>,
    private val skipChunkBackState: State<() -> Unit>,
    private val skipChunkForwardState: State<() -> Unit>,
    private val stopState: State<() -> Unit>,
) {
    /**
     * The live session this route re-owns.
     *
     * Publisher narration is left out on purpose: the reader is narration's own host, its chrome
     * already shows that transport, so a second bar would duplicate it and the conflict dialog
     * would only add a tap to a switch the user can already make. iOS excludes it at the host.
     */
    val session: SharedNowListeningBarState?
        get() = sessionState.value?.takeUnless {
            it.activity == SharedListeningActivity.LISTEN_NARRATION
        }

    /** Read-aloud availability, as the chrome renders it. */
    val availability: SharedReaderTtsAvailability
        get() = sharedReaderTtsAvailability(session)

    val readAloudBlocked: Boolean
        get() = availability == SharedReaderTtsAvailability.BLOCKED_BY_LISTEN

    /**
     * The exact read-aloud start the user asked for while listening, replayed after they confirm
     * stopping the audio. An action, not a flag: "read aloud from here" must stay a selection
     * start after the dialog.
     */
    var pendingReadAloudStart by mutableStateOf<(() -> Unit)?>(null)

    /** Entering the book must not look like the audio stopped; chrome starts hidden. */
    var revealBar by mutableStateOf(session != null)

    fun togglePlayback() = togglePlaybackState.value()

    fun skipBack() = skipBackState.value()

    fun skipForward() = skipForwardState.value()

    fun skipChunkBack() = skipChunkBackState.value()

    fun skipChunkForward() = skipChunkForwardState.value()

    fun stop() = stopState.value()
}