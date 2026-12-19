package com.aryan.reader

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.LibraryFilters
import com.aryan.reader.shared.ReadStatusFilter
import com.aryan.reader.shared.Tag
import com.aryan.reader.shared.ui.SharedMobileLibraryFilterContent
import com.aryan.reader.shared.ui.SharedMobileLibraryFilterDialog
import com.aryan.reader.shared.ui.SharedMobileLibraryFilterLabels
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedLibraryFilterDialogTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val filterLabels = SharedMobileLibraryFilterLabels(
        title = "Filter library",
        fileType = "File type",
        sourceFolder = "Source folder",
        inAppStorage = "In-app storage",
        readStatus = "Reading status",
        tags = "Tags",
        clearAll = "Clear all",
        apply = "Apply",
    )

    @Test
    fun selectionIsAppliedThroughAndroidCallback() {
        var applied: LibraryFilters? = null

        composeTestRule.setContent {
            MaterialTheme {
                SharedMobileLibraryFilterDialog(
                    filters = LibraryFilters(),
                    allTags = emptyList(),
                    syncedFolders = emptyList(),
                    readableFileTypes = setOf(FileType.PDF, FileType.EPUB),
                    fileTypeLabels = mapOf(FileType.PDF to "PDF", FileType.EPUB to "EPUB"),
                    readStatusLabels = ReadStatusFilter.entries.associateWith { it.name },
                    labels = filterLabels,
                    onApply = { applied = it },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithText("PDF").performClick()
        composeTestRule.onNodeWithText("Apply").performClick()

        composeTestRule.runOnIdle {
            assertThat(applied?.fileTypes).containsExactly(FileType.PDF)
        }
    }

    @Test
    fun tagSelectionIsAppliedThroughAndroidCallback() {
        var applied: LibraryFilters? = null
        val favorites = Tag(id = "default_favorites", name = "Favorites", color = null)

        composeTestRule.setContent {
            MaterialTheme {
                SharedMobileLibraryFilterDialog(
                    filters = LibraryFilters(),
                    allTags = listOf(favorites),
                    syncedFolders = emptyList(),
                    readableFileTypes = setOf(FileType.PDF),
                    fileTypeLabels = mapOf(FileType.PDF to "PDF"),
                    readStatusLabels = ReadStatusFilter.entries.associateWith { it.name },
                    labels = filterLabels,
                    onApply = { applied = it },
                    onDismiss = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Favorites").performClick()
        composeTestRule.onNodeWithText("Apply").performClick()

        composeTestRule.runOnIdle {
            assertThat(applied?.tagIds).containsExactly("default_favorites")
        }
    }

    @Test
    fun shortViewportScrollsSectionsAndKeepsEveryTagAndApplyReachable() {
        var applied: LibraryFilters? = null
        val tags = listOf(
            Tag(id = "default_favorites", name = "Favorites", color = null),
            Tag(id = "default_finished", name = "Finished", color = null),
            Tag(id = "default_reading", name = "Reading", color = null),
            Tag(id = "default_reference", name = "Reference", color = null),
            Tag(id = "default_to_read", name = "To Read", color = null),
        )

        composeTestRule.setContent {
            MaterialTheme {
                // Shorter than the whole form on a phone: the sections must scroll while the
                // actions stay pinned, so the last tag row and Apply are neither clipped nor
                // flattened.
                Box(Modifier.size(width = 360.dp, height = 420.dp)) {
                    SharedMobileLibraryFilterContent(
                        filters = LibraryFilters(),
                        allTags = tags,
                        syncedFolders = emptyList(),
                        readableFileTypes = FileType.entries.toSet(),
                        fileTypeLabels = FileType.entries.associateWith { it.name },
                        readStatusLabels = ReadStatusFilter.entries.associateWith { it.name },
                        labels = filterLabels,
                        onApply = { applied = it },
                        onDismiss = {},
                    )
                }
            }
        }

        composeTestRule.onNodeWithText("Apply").assertIsDisplayed()
        composeTestRule.onNodeWithText("Clear all").assertIsDisplayed()
        composeTestRule.onNodeWithText("To Read").performScrollTo().assertIsDisplayed().performClick()
        composeTestRule.onNodeWithText("Apply").performClick()

        composeTestRule.runOnIdle {
            assertThat(applied?.tagIds).containsExactly("default_to_read")
        }
    }

    @Test
    fun readStatusIsAnExclusiveSegmentedChoice() {
        var applied: LibraryFilters? = null

        composeTestRule.setContent {
            MaterialTheme {
                SharedMobileLibraryFilterDialog(
                    filters = LibraryFilters(),
                    allTags = emptyList(),
                    syncedFolders = emptyList(),
                    readableFileTypes = setOf(FileType.PDF),
                    fileTypeLabels = mapOf(FileType.PDF to "PDF"),
                    readStatusLabels = ReadStatusFilter.entries.associateWith { it.name },
                    labels = filterLabels,
                    onApply = { applied = it },
                    onDismiss = {},
                )
            }
        }

        // Picking a second status replaces the first: the group is single-select, which is what
        // segmented buttons express and what the previous chip row only implied.
        composeTestRule.onNodeWithText(ReadStatusFilter.COMPLETED.name).performClick()
        composeTestRule.onNodeWithText(ReadStatusFilter.UNREAD.name).performClick()
        composeTestRule.onNodeWithText("Apply").performClick()

        composeTestRule.runOnIdle {
            assertThat(applied?.readStatus).isEqualTo(ReadStatusFilter.UNREAD)
        }
    }
}
