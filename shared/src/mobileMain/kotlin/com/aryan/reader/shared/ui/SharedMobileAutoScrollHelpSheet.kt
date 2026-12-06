@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.aryan.reader.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Explains every control in [SharedMobileAutoScrollControls].
 *
 * The icons are the controls' real icons, so the sheet doubles as a legend instead of a
 * separate, quickly-stale description. EPUB-only rows are gated by [showAutoAdvance].
 */
@Composable
internal fun SharedMobileAutoScrollHelpSheet(
    labels: SharedMobileAutoScrollLabels,
    helpLabels: SharedMobileAutoScrollHelpLabels,
    showAutoAdvance: Boolean,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = helpLabels.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = labels.close,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = helpLabels.intro,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            SharedMobileAutoScrollHelpRow(
                icon = Icons.Default.ChevronRight,
                title = "${labels.expand} / ${labels.collapse}",
                description = helpLabels.expandCollapseDescription,
            )
            SharedMobileAutoScrollHelpRow(
                icon = Icons.Default.PlayArrow,
                title = "${labels.play} / ${labels.pause}",
                description = helpLabels.playPauseDescription,
            )
            SharedMobileAutoScrollHelpRow(
                icon = Icons.Default.ArrowDropDown,
                title = "${labels.globalSpeed} / ${labels.localSpeed}",
                description = helpLabels.speedScopeDescription,
            )
            SharedMobileAutoScrollHelpRow(
                icon = Icons.Default.Tune,
                title = "${labels.min} / ${labels.max}",
                description = helpLabels.minMaxDescription,
            )
            SharedMobileAutoScrollHelpRow(
                icon = Icons.Default.SwapHoriz,
                title = helpLabels.inputModeTitle,
                description = helpLabels.inputModeDescription,
            )
            SharedMobileAutoScrollHelpRow(
                icon = Icons.Default.Add,
                title = "${labels.slower} / ${labels.faster}",
                description = helpLabels.speedStepDescription,
            )
            SharedMobileAutoScrollHelpRow(
                icon = Icons.Default.ArrowUpward,
                title = labels.scrollToTop,
                description = helpLabels.scrollToTopDescription,
            )
            SharedMobileAutoScrollHelpRow(
                icon = SharedReaderIcons.MusicNote,
                title = helpLabels.musicianModeTitle,
                description = helpLabels.musicianDescription,
            )
            SharedMobileAutoScrollHelpRow(
                icon = Icons.Default.Close,
                title = labels.close,
                description = helpLabels.closeDescription,
            )
            if (showAutoAdvance) {
                SharedMobileAutoScrollHelpRow(
                    icon = Icons.Default.SkipNext,
                    title = labels.advanceChapters,
                    description = helpLabels.autoAdvanceDescription,
                )
            }
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(helpLabels.gotIt)
            }
        }
    }
}

@Composable
private fun SharedMobileAutoScrollHelpRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(10.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
