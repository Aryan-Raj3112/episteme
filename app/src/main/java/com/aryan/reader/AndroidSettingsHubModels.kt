package com.aryan.reader

import com.aryan.reader.shared.CloudSyncSetupIntent
import com.aryan.reader.shared.SharedFeaturePolicy
import com.aryan.reader.shared.SharedSettingsHubInput
import com.aryan.reader.shared.SharedSettingsPlatform

fun androidSettingsHubInput(
    uiState: ReaderScreenState,
    isOssBuild: Boolean = BuildConfig.FLAVOR == "oss",
    isOfflineBuild: Boolean = BuildConfig.IS_OFFLINE,
    isDebugBuild: Boolean = BuildConfig.DEBUG,
    hideReaderAi: Boolean = false,
    fpsOverlayEnabled: Boolean = false,
    debugMarketingThemeEnabled: Boolean = false,
    agentAccessEnabled: Boolean = false,
): SharedSettingsHubInput {
    val supportsSync = !isOssBuild && !isOfflineBuild
    // AI keys and models ship on every online build (iOS parity): OSS
    // keeps its BYOK-only path while Pro routes through the credited
    // worker unless a BYOK model+key overrides the feature.
    val supportsAiKeys = !isOfflineBuild
    val featurePolicy = if (isOfflineBuild) {
        SharedFeaturePolicy.OssOffline
    } else if (isOssBuild) {
        SharedFeaturePolicy.OssOnline
    } else {
        SharedFeaturePolicy.Standard
    }
    return SharedSettingsHubInput(
        platform = SharedSettingsPlatform.ANDROID,
        featurePolicy = featurePolicy,
        isDebugBuild = isDebugBuild,
        includeAgentAccessToggle = isDebugBuild,
        agentAccessEnabled = agentAccessEnabled,
        isSignedIn = uiState.currentUser != null,
        isProUser = uiState.isProUser,
        accountAvailable = supportsSync,
        syncAvailable = supportsSync,
        cloudSyncSetupIntent = if (uiState.isProUser) {
            CloudSyncSetupIntent.READY
        } else {
            CloudSyncSetupIntent.NEEDS_PRO
        },
        folderSyncAvailable = supportsSync,
        aiSettingsAvailable = supportsAiKeys,
        ttsSettingsAvailable = true,
        includePdfReaderDefaults = true,
        includeReaderToolbar = true,
        includeLanguage = true,
        includeScreenCaptureProtection = true,
        includeExternalFileBehavior = true,
        includeCustomFonts = true,
        includeStrictFileFilter = true,
        includePdfFileNameDisplayName = true,
        includeHideReaderAi = !isOfflineBuild,
        includeCloudLocalDataClear = supportsSync,
        supportProjectAvailable = isOssBuild,
        isTabsEnabled = uiState.isTabsEnabled,
        isSyncEnabled = uiState.isSyncEnabled,
        isFolderSyncEnabled = uiState.isFolderSyncEnabled,
        useStrictFileFilter = uiState.useStrictFileFilter,
        usePdfFileNameAsDisplayName = uiState.usePdfFileNameAsDisplayName,
        isScreenCaptureProtectionEnabled = uiState.isScreenCaptureProtectionEnabled,
        hideReaderAi = hideReaderAi,
        includeFpsOverlayToggle = isDebugBuild,
        fpsOverlayEnabled = fpsOverlayEnabled,
        includeDebugMarketingThemeToggle = isDebugBuild,
        debugMarketingThemeEnabled = debugMarketingThemeEnabled,
    )
}
