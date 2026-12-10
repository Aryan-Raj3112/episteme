package com.aryan.reader.shared

import com.aryan.reader.shared.ui.mobileAccountSignInLabel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * iOS launch scope. Google sign-in and the destructive cloud clear stay
 * hidden; library and folder sync are visible on the pure-CloudKit backend
 * (Pro + iCloud only, no Google/Drive required). Android stays the benchmark
 * and is unaffected by these flags or the defaulted `requiresGoogle` gate.
 */
class IosFeatureGatingTest {

    @Test
    fun `ios shows cloudkit sync and hides google plus the destructive clear`() {
        assertFalse(IosFeatureGating.SHOW_GOOGLE_SIGN_IN)
        assertTrue(IosFeatureGating.SHOW_CLOUD_SYNC)
        // CloudKit authenticates with iCloud; Google/Drive must not gate sync.
        assertFalse(IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC)
        // Folder sync is CloudKit-backed too, so it must never reintroduce a
        // Google requirement.
        assertTrue(IosFeatureGating.SHOW_FOLDER_SYNC)
        assertFalse(IosFeatureGating.SHOW_CLOUD_DATA_CLEAR)
        assertTrue(IosFeatureGating.SHOW_WALLET_TOPUP)
        assertTrue(IosFeatureGating.SHOW_CLOUD_TTS)
    }


    @Test
    fun `folder setup needs pro but never google on ios`() {
        // An Apple-only Pro account reaches the folder screen without linking
        // anything: folder sync shares the CloudKit backend with library sync.
        assertEquals(
            CloudSyncSetupIntent.READY,
            resolveCloudSyncSetupIntent(
                isProUser = true,
                providers = setOf(AccountAuthProvider.APPLE),
                hasGoogleDrivePermission = false,
                requiresGoogle = false,
            ),
        )
        assertEquals(
            CloudSyncSetupIntent.NEEDS_PRO,
            resolveCloudSyncSetupIntent(
                isProUser = false,
                providers = setOf(AccountAuthProvider.APPLE),
                hasGoogleDrivePermission = false,
                requiresGoogle = false,
            ),
        )
    }
    @Test
    fun `cloudkit gate never requires google`() {
        // Pro, Apple-only, no Drive permission -> READY on CloudKit, blocked on Drive.
        assertTrue(
            canUseCloudSync(
                providers = setOf(AccountAuthProvider.APPLE),
                hasGoogleDrivePermission = false,
                isProUser = true,
                requiresGoogle = false,
            )
        )
        assertFalse(
            canUseCloudSync(
                providers = setOf(AccountAuthProvider.APPLE),
                hasGoogleDrivePermission = false,
                isProUser = true,
                requiresGoogle = true,
            )
        )
        // Non-Pro stays blocked regardless of backend.
        assertFalse(
            canUseCloudSync(
                providers = setOf(AccountAuthProvider.APPLE),
                hasGoogleDrivePermission = false,
                isProUser = false,
                requiresGoogle = false,
            )
        )
        // Android default (no explicit argument) must keep requiring Google.
        assertFalse(
            canUseCloudSync(
                providers = setOf(AccountAuthProvider.APPLE),
                hasGoogleDrivePermission = false,
                isProUser = true,
            )
        )
    }

    @Test
    fun `library and folder sync rows show while the destructive clear stays hidden`() {
        val model = sharedSettingsHubModel(
            SharedSettingsHubInput(
                platform = SharedSettingsPlatform.IOS,
                isDebugBuild = true,
                isSignedIn = true,
                isProUser = true,
                syncAvailable = IosFeatureGating.SHOW_CLOUD_SYNC,
                cloudSyncSetupIntent = resolveCloudSyncSetupIntent(
                    isProUser = true,
                    providers = setOf(AccountAuthProvider.APPLE),
                    hasGoogleDrivePermission = false,
                    requiresGoogle = IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC,
                ),
                folderSyncAvailable = IosFeatureGating.SHOW_FOLDER_SYNC,
                includeCloudLocalDataClear = IosFeatureGating.SHOW_CLOUD_DATA_CLEAR,
            )
        )
        val actions = model.rootCategories.flatMap { category ->
            model.page(category.destination).items.map { it.action }
        }

        assertTrue(SharedSettingsAction.CLOUD_SYNC in actions)
        assertTrue(SharedSettingsAction.FOLDER_SYNC in actions)
        assertFalse(SharedSettingsAction.CLEAR_CLOUD_LOCAL_DATA in actions)
        assertTrue(SharedSettingsAction.SIGN_OUT in actions)
    }

    @Test
    fun `apple-only provider set keeps an apple-only sign-in label`() {
        assertEquals(
            "Sign in with Apple",
            mobileAccountSignInLabel(setOf(AccountAuthProvider.APPLE)),
        )
    }
}

