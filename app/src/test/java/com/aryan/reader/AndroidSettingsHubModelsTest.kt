package com.aryan.reader

import com.aryan.reader.shared.SharedSettingsAction
import com.aryan.reader.shared.SharedSettingsDestination
import com.aryan.reader.shared.SharedFeaturePolicy
import com.aryan.reader.shared.SharedSettingsHubModel
import com.aryan.reader.shared.SharedSettingsItemModel
import com.aryan.reader.shared.sharedSettingsHubModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidSettingsHubModelsTest {

    @Test
    fun `offline android settings hide network backed sections`() {
        val model = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(),
                isOssBuild = true,
                isOfflineBuild = true,
                isDebugBuild = false
            )
        )
        val actions = model.visibleNestedActions()

        assertFalse(SharedSettingsAction.AI_SETTINGS in actions)
        assertFalse(SharedSettingsAction.HIDE_READER_AI in actions)
        assertFalse(SharedSettingsAction.SIGN_IN in actions)
        assertFalse(SharedSettingsAction.CLOUD_SYNC in actions)
        assertFalse(SharedSettingsAction.FOLDER_SYNC in actions)
        assertFalse(SharedSettingsAction.HELP_FEEDBACK in actions)
        assertFalse(SharedSettingsAction.SUPPORT in actions)
        assertTrue(SharedSettingsAction.TTS_SETTINGS in actions)
        assertTrue(SharedSettingsAction.CUSTOM_FONTS in actions)
    }

    @Test
    fun `oss online settings hide sync rows but keep oss ai key settings`() {
        val input = androidSettingsHubInput(
            uiState = ReaderScreenState(
                currentUser = UserData(
                    uid = "user-id",
                    displayName = "Reader",
                    photoUrl = null,
                    email = "reader@example.com"
                ),
                isProUser = true,
                isSyncEnabled = true,
                isFolderSyncEnabled = true
            ),
            isOssBuild = true,
            isOfflineBuild = false,
            isDebugBuild = true
        )
        val model = sharedSettingsHubModel(input)
        val actions = model.visibleNestedActions()

        assertTrue(SharedSettingsAction.AI_SETTINGS in actions)
        assertTrue(SharedSettingsAction.HIDE_READER_AI in actions)
        assertFalse(SharedSettingsAction.SIGN_OUT in actions)
        assertFalse(SharedSettingsAction.CLOUD_SYNC in actions)
        assertFalse(SharedSettingsAction.FOLDER_SYNC in actions)
        assertFalse(SharedSettingsAction.DEVICE_MANAGEMENT in actions)
        assertFalse(SharedSettingsAction.CLEAR_CLOUD_LOCAL_DATA in actions)
        assertTrue(SharedSettingsAction.SUPPORT in actions)
        assertEquals(SharedFeaturePolicy.OssOnline, input.featurePolicy)
        assertEquals(
            "Speech & AI",
            model.rootCategories.single { it.destination == SharedSettingsDestination.TTS_AI }.title.fallback
        )
    }

    @Test
    fun `non oss settings expose ai keys and models like ios`() {
        val model = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(isProUser = true),
                isOssBuild = false,
                isOfflineBuild = false,
                isDebugBuild = false
            )
        )
        val actions = model.visibleNestedActions()

        assertTrue(SharedSettingsAction.AI_SETTINGS in actions)
        assertTrue(SharedSettingsAction.HIDE_READER_AI in actions)
        assertTrue(SharedSettingsAction.CLOUD_SYNC in actions)
        assertFalse(SharedSettingsAction.SUPPORT in actions)
        assertEquals(
            "Speech & AI",
            model.rootCategories.single { it.destination == SharedSettingsDestination.TTS_AI }.title.fallback
        )
    }

    @Test
    fun `android settings expose debug-only storage actions only in debug`() {
        val releaseActions = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(),
                isOssBuild = false,
                isOfflineBuild = false,
                isDebugBuild = false
            )
        ).visibleNestedActions()
        val debugActions = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(),
                isOssBuild = false,
                isOfflineBuild = false,
                isDebugBuild = true
            )
        ).visibleNestedActions()

        assertFalse(SharedSettingsAction.EXPORT_LOGS in releaseActions)
        assertTrue(SharedSettingsAction.EXPORT_LOGS in debugActions)
    }

    @Test
    fun `marketing theme toggle is debug only and reports its state`() {
        val releaseActions = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(),
                isDebugBuild = false,
                debugMarketingThemeEnabled = true,
            )
        ).visibleNestedActions()
        assertFalse(SharedSettingsAction.DEBUG_MARKETING_THEME in releaseActions)

        val debugModel = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(),
                isDebugBuild = true,
                debugMarketingThemeEnabled = true,
            )
        )
        val row = debugModel.page(SharedSettingsDestination.HELP_ABOUT)
            .items
            .single { it.action == SharedSettingsAction.DEBUG_MARKETING_THEME }
        assertEquals(true, row.checked)
    }

    @Test
    fun `android settings reflect global toggles from reader state`() {
        val model = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(
                    tabState = AppTabState(isEnabled = true),
                    useStrictFileFilter = true,
                    usePdfFileNameAsDisplayName = true,
                    isScreenCaptureProtectionEnabled = true
                ),
                isOssBuild = false,
                isOfflineBuild = false,
                isDebugBuild = false
            )
        )
        val toggles = model.visibleNestedItems().associateBy { it.action }

        assertTrue(toggles.getValue(SharedSettingsAction.TABS_TOGGLE).checked == true)
        assertTrue(toggles.getValue(SharedSettingsAction.STRICT_FILE_FILTER).checked == true)
        assertTrue(toggles.getValue(SharedSettingsAction.PDF_FILENAME_DISPLAY_NAME).checked == true)
        assertTrue(toggles.getValue(SharedSettingsAction.SCREEN_CAPTURE_PROTECTION).checked == true)
    }

    @Test
    fun `android home overflow actions keep their rearranged homes`() {
        val model = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(),
                isOssBuild = false,
                isOfflineBuild = false,
                isDebugBuild = true
            )
        )
        val libraryActions = model.page(SharedSettingsDestination.APP_LIBRARY).items.map { it.action }
        val storageActions = model.page(SharedSettingsDestination.STORAGE_PRIVACY).items.map { it.action }
        val helpActions = model.page(SharedSettingsDestination.HELP_ABOUT).items.map { it.action }

        // App behaviour and file handling live with the library.
        assertTrue(SharedSettingsAction.TABS_TOGGLE in libraryActions)
        assertTrue(SharedSettingsAction.LANGUAGE in libraryActions)
        assertTrue(SharedSettingsAction.EXTERNAL_FILE_BEHAVIOR in libraryActions)
        assertTrue(SharedSettingsAction.STRICT_FILE_FILTER in libraryActions)
        assertTrue(SharedSettingsAction.PDF_FILENAME_DISPLAY_NAME in libraryActions)
        // Cache maintenance belongs to storage, not to a generic overflow page.
        assertTrue(SharedSettingsAction.CLEAR_BOOK_CACHE in storageActions)
        assertTrue(SharedSettingsAction.CLEAR_REFLOW_CACHE in storageActions)
        assertTrue(SharedSettingsAction.CLEAR_CLOUD_LOCAL_DATA in storageActions)
        // Debug diagnostics are grouped under Developer in Help & About.
        assertTrue(SharedSettingsAction.TEST_PANEL_DETECTION in helpActions)
        assertTrue(SharedSettingsAction.TEST_SPEECH_BUBBLE_DETECTION in helpActions)
    }

    @Test
    fun `android never exposes account deletion while account and sync share one page`() {
        val model = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(
                    currentUser = UserData(
                        uid = "user-id",
                        displayName = "Reader",
                        photoUrl = null,
                        email = "reader@example.com"
                    ),
                    isProUser = true
                ),
                isOssBuild = false,
                isOfflineBuild = false,
                isDebugBuild = false
            )
        )

        assertFalse(SharedSettingsAction.DELETE_ACCOUNT in model.visibleNestedActions())
        val syncAccountActions = model.page(SharedSettingsDestination.SYNC_ACCOUNT).items.map { it.action }
        assertTrue(SharedSettingsAction.SIGN_OUT in syncAccountActions)
        assertTrue(SharedSettingsAction.CLOUD_SYNC in syncAccountActions)
    }

    @Test
    fun `cloud sync row remains actionable for free users so settings can open upgrade`() {
        val freeSync = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(isProUser = false),
                isOssBuild = false,
                isOfflineBuild = false,
                isDebugBuild = false
            )
        ).visibleNestedItems().single { it.action == SharedSettingsAction.CLOUD_SYNC }
        val proSync = sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = ReaderScreenState(isProUser = true),
                isOssBuild = false,
                isOfflineBuild = false,
                isDebugBuild = false
            )
        ).visibleNestedItems().single { it.action == SharedSettingsAction.CLOUD_SYNC }

        assertTrue(freeSync.enabled)
        assertTrue(freeSync.summary.fallback.contains("Pro"))
        assertTrue(proSync.enabled)
    }
}

private fun SharedSettingsHubModel.visibleNestedItems(): List<SharedSettingsItemModel> {
    return rootCategories.flatMap { category ->
        page(category.destination).items
    }
}

private fun SharedSettingsHubModel.visibleNestedActions(): List<SharedSettingsAction> {
    return visibleNestedItems().map { it.action }
}
