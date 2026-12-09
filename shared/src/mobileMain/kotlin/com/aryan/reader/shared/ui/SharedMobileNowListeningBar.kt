package com.aryan.reader.shared.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aryan.reader.shared.SharedListeningActivity
import com.aryan.reader.shared.SharedNowListeningAction
import com.aryan.reader.shared.SharedNowListeningBarState

/**
 * The in-reader "Now listening" bar.
 *
 * Why the reader needs it at all: the reader is where the user is when they notice the audio is
 * still going, and it is also where read-aloud has just been made unavailable. Without a transport
 * here, the only way to stop the audiobook would be to leave the book - which is the trap this
 * feature exists to remove.
 *
 * Deliberately the same shape as [SharedReaderTtsMiniBar] (rounded surface, title block, 40/44dp
 * transport), so a reader does not have to learn a second mini player. The stop button is always
 * present, because "unavailable until the session is closed" is only fair if closing it is one tap
 * away.
 */
@Composable
fun SharedMobileNowListeningBar(
    state: SharedNowListeningBarState,
    onTogglePlayback: () -> Unit,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canSkipBack = SharedNowListeningAction.SKIP_BACK in state.actions
    val canSkipForward = SharedNowListeningAction.SKIP_FORWARD in state.actions
    val title = state.title
    val subtitle = state.subtitle?.takeIf { it.isNotBlank() } ?: when (state.activity) {
        SharedListeningActivity.IMPORTED_AUDIOBOOK -> readerString("now_listening_audiobook", "Audiobook")
        SharedListeningActivity.LISTEN_TTS -> readerString("now_listening_generated_narration", "Generated narration")
        SharedListeningActivity.LISTEN_NARRATION -> readerString("now_listening_publisher_narration", "Publisher narration")
    }
    // Resolved outside the semantics blocks, which are not composable scopes.
    val toggleDescription = if (state.isPlaying) {
        readerString("content_desc_pause_listening", "Pause listening")
    } else {
        readerString("content_desc_resume_listening", "Resume listening")
    }
    val skipBackDescription = readerString("content_desc_listen_skip_back", "Previous chapter")
    val skipForwardDescription = readerString("content_desc_listen_skip_forward", "Next chapter")
    val stopDescription = readerString("content_desc_stop_listening", "Stop listening")
    Surface(
        modifier = modifier.testTag("NowListeningBar"),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column {
            if (state.progress > 0f) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .testTag("NowListeningProgress"),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) { contentDescription = "$title $subtitle" }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    // Localisation: `subtitle` and the content descriptions above come from
                    // readerString, but a book title is data, so it is passed as raw text.
                    Text(
                        title,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (canSkipBack) {
                    Spacer(Modifier.width(4.dp))
                    IconButton(onClick = onSkipBack, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Default.SkipPrevious,
                            contentDescription = skipBackDescription,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(48.dp)) {
                    FilledIconButton(
                        onClick = onTogglePlayback,
                        modifier = Modifier
                            .size(44.dp)
                            .semantics { contentDescription = toggleDescription },
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    ) {
                        Icon(
                            if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(48.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                        )
                    }
                }
                if (canSkipForward) {
                    IconButton(onClick = onSkipForward, modifier = Modifier.size(40.dp)) {
                        Icon(
                            Icons.Default.SkipNext,
                            contentDescription = skipForwardDescription,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                IconButton(onClick = onStop, modifier = Modifier.size(40.dp)) {
                    Icon(
                        SharedReaderIcons.Close,
                        contentDescription = stopDescription,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

/** Animated host wrapper, matching the global read-aloud bar's motion. */
@Composable
fun SharedMobileNowListeningBarHost(
    visible: Boolean,
    state: SharedNowListeningBarState?,
    onTogglePlayback: () -> Unit,
    onSkipBack: () -> Unit,
    onSkipForward: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible && state != null,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
        modifier = modifier,
    ) {
        if (state != null) {
            SharedMobileNowListeningBar(
                state = state,
                onTogglePlayback = onTogglePlayback,
                onSkipBack = onSkipBack,
                onSkipForward = onSkipForward,
                onStop = onStop,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Explains why read-aloud is unavailable and offers the one-tap way out.
 *
 * The alternative - greying the button and doing nothing - leaves the user guessing whether the
 * app is broken. Stopping the listen session is destructive, so it is the *primary* action only
 * because the user just asked to start speaking; "Keep listening" is offered right beside it.
 */
@Composable
fun SharedMobileReadAloudListenDialog(
    listening: SharedNowListeningBarState,
    onDismiss: () -> Unit,
    onStopListeningAndReadAloud: () -> Unit,
) {
    val title = listening.title
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(readerString("listen_conflict_title", "Listening is active")) },
        text = {
            Text(
                readerString("listen_conflict_body", "Read aloud can't start while ") +
                    "\u201C$title\u201D " +
                    readerString("listen_conflict_body_suffix", "is playing.")
            )
        },
        confirmButton = {
            TextButton(onClick = onStopListeningAndReadAloud) {
                Text(readerString("listen_conflict_stop_and_read", "Stop listening and read aloud"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(readerString("listen_conflict_keep_listening", "Keep listening"))
            }
        },
    )
}
