package com.aryan.reader

import com.aryan.reader.agent.AndroidAgentHost

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavHostController
import com.aryan.reader.data.CustomFontEntity
import com.aryan.reader.epubreader.FormatSettings as AndroidFormatSettings
import com.aryan.reader.epubreader.FontSelectionSheetContent
import com.aryan.reader.epubreader.ReaderFont as AndroidReaderFont
import com.aryan.reader.epubreader.ReaderTextAlign as AndroidReaderTextAlign
import com.aryan.reader.epubreader.loadBottomTools
import com.aryan.reader.epubreader.loadFormatSettings
import com.aryan.reader.epubreader.loadHiddenTools
import com.aryan.reader.epubreader.loadToolOrder
import com.aryan.reader.epubreader.loadPageInfoMode
import com.aryan.reader.epubreader.loadPageInfoPosition
import com.aryan.reader.epubreader.loadPullToTurn
import com.aryan.reader.epubreader.loadPullToTurnMultiplier
import com.aryan.reader.epubreader.loadSystemUiMode
import com.aryan.reader.epubreader.loadTapToNavigateSetting
import com.aryan.reader.epubreader.saveBottomTools
import com.aryan.reader.epubreader.saveHiddenTools
import com.aryan.reader.epubreader.savePageInfoMode
import com.aryan.reader.epubreader.savePageInfoPosition
import com.aryan.reader.epubreader.savePullToTurn
import com.aryan.reader.epubreader.saveToolOrder
import com.aryan.reader.epubreader.savePullToTurnMultiplier
import com.aryan.reader.epubreader.saveReaderSettings
import com.aryan.reader.epubreader.saveSystemUiMode
import com.aryan.reader.epubreader.saveTapToNavigateSetting
import com.aryan.reader.pdf.savePdfSystemUiMode
import com.aryan.reader.pdf.savePdfThemeId
import com.aryan.reader.pdf.savePdfVerticalPageGapVisible
import com.aryan.reader.pdf.savePdfPageNumberOverlayVisible
import com.aryan.reader.pdf.loadPdfSystemUiMode
import com.aryan.reader.pdf.loadPdfThemeId
import com.aryan.reader.pdf.loadPdfVerticalPageGapVisible
import com.aryan.reader.pdf.loadPdfPageNumberOverlayVisible
import com.aryan.reader.loadPdfReverseColorMode
import com.aryan.reader.savePdfReverseColorMode
import com.aryan.reader.shared.BuiltInPdfReaderThemes
import com.aryan.reader.shared.CloudFolderSyncSelection
import com.aryan.reader.shared.CustomFontItem
import com.aryan.reader.shared.ReaderTheme
import com.aryan.reader.shared.ReaderTool
import com.aryan.reader.shared.ReaderToolbarPreferences
import com.aryan.reader.shared.SharedSettingsAction
import com.aryan.reader.shared.MobileSettingsMutation
import com.aryan.reader.shared.MobileSettingsMutationState
import com.aryan.reader.shared.MobileStrictFileFilterEffect
import com.aryan.reader.shared.planMobileSettingsMutation
import com.aryan.reader.shared.SharedSettingsDestination
import com.aryan.reader.shared.parentDestination
import com.aryan.reader.shared.toReaderSettingsFontFamily
import com.aryan.reader.shared.toSharedReaderTextAlign
import com.aryan.reader.shared.reader.ReaderReadingMode
import com.aryan.reader.shared.reader.ReaderSettings
import com.aryan.reader.shared.reader.SharedReaderTextAlign
import com.aryan.reader.shared.reader.pullToTurnEnabled
import com.aryan.reader.shared.readerThemeById
import com.aryan.reader.shared.sharedSettingsHubModel
import com.aryan.reader.shared.toReaderSettings
import com.aryan.reader.shared.ui.DebugMarketingThemeState
import com.aryan.reader.shared.ui.SharedSettingsHub
import com.aryan.reader.shared.ui.rememberSharedSettingsItemValues
import com.aryan.reader.shared.ui.rememberStartupBehaviorValue
import com.aryan.reader.shared.ui.rememberReaderMotionPolicy
import com.aryan.reader.shared.ui.LocalSharedStringResolver
import com.aryan.reader.shared.ui.sharedFadeThrough
import com.aryan.reader.tts.isReaderTtsVoiceChangeLocked
import com.aryan.reader.tts.loadTtsMode
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

private const val ANDROID_SETTINGS_GLOBAL_BOOK_ID = "__global_reader_defaults__"

@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    navController: NavHostController,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val stringResolver = com.aryan.reader.shared.ui.LocalSharedStringResolver.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val cloudFolderRootStats by viewModel.cloudFolderRootStats.collectAsStateWithLifecycle()
    val cloudFolderLocalInventories by viewModel.cloudFolderLocalInventories.collectAsStateWithLifecycle()
    val cloudFolderRoots by viewModel.cloudFolderRoots.collectAsStateWithLifecycle()
    val cloudFolderBindings by viewModel.cloudFolderBindings.collectAsStateWithLifecycle()
    val cloudFolderSyncProgress by viewModel.cloudFolderSyncProgress.collectAsStateWithLifecycle()
    val cloudFolderConflicts by viewModel.cloudFolderConflicts.collectAsStateWithLifecycle()
    val customFonts by viewModel.customFonts.collectAsStateWithLifecycle()
    val ttsState by viewModel.ttsController.ttsState.collectAsStateWithLifecycle()

    val reduceMotion = rememberReaderMotionPolicy().reduceMotion
    var query by remember { mutableStateOf("") }
    var settingsDestination by remember { mutableStateOf(SharedSettingsDestination.ROOT) }
    var showAppThemePanel by remember { mutableStateOf(false) }
    var showBehaviorDialog by remember { mutableStateOf(false) }
    var showStartupBehaviorDialog by remember { mutableStateOf(false) }
    var showStrictFilterDialog by remember { mutableStateOf(false) }
    var showClearBookCacheDialog by remember { mutableStateOf(false) }
    var showClearReflowCacheDialog by remember { mutableStateOf(false) }
    var showClearAllDataDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showSignOutConfirmDialog by remember { mutableStateOf(false) }
    var showUpgradeDialog by remember { mutableStateOf(false) }
    var showCloudFolderSyncDialog by remember { mutableStateOf(false) }
    var showTtsSettingsSheet by remember { mutableStateOf(false) }
    var hideReaderAi by remember { mutableStateOf(loadHideReaderAiFeatures(context)) }
    // Home > More owned the FPS toggle before that screen was retired; the store is
    // process-wide so Settings reads it to render the same switch state.
    val fpsOverlayEnabled = rememberDebugFpsEnabled()
    // The switch is read once per visit; toggling it updates this so the row redraws.
    var agentAccessEnabled by remember { mutableStateOf(AndroidAgentHost.isEnabled()) }
    val debugMarketingThemeEnabled by DebugMarketingThemeState.enabled.collectAsStateWithLifecycle()
    var epubReaderDefaults by remember(context, uiState.renderMode) {
        mutableStateOf(loadAndroidEpubReaderDefaultSettings(context, uiState.renderMode))
    }
    var pdfReaderDefaults by remember(context) {
        mutableStateOf(loadAndroidPdfReaderDefaultSettings(context))
    }
    var ttsReplacementPreferences by remember(context) {
        mutableStateOf(loadTtsReplacementPreferences(context))
    }
    var ttsMode by remember(context) { mutableStateOf(loadTtsMode(context)) }
    var cloudFolderSelection by remember(context, uiState.currentUser?.uid) {
        mutableStateOf(
            uiState.currentUser?.uid?.trim()
                ?.takeIf { it.isNotBlank() }
                ?.let { accountId -> CloudFolderSyncPrefs.load(context, accountId) }
                ?: CloudFolderSyncSelection.Default
        )
    }

    LaunchedEffect(uiState.currentUser?.uid, showCloudFolderSyncDialog) {
        if (showCloudFolderSyncDialog) {
            // Counts come from the repository manifest/scan, not only from
            // indexed library rows, so direct-cloud folders remain visible.
            viewModel.refreshCloudFolderSyncState()
        }
    }

    LaunchedEffect(uiState.renderMode) {
        epubReaderDefaults = loadAndroidEpubReaderDefaultSettings(context, uiState.renderMode)
    }

    val sharedFonts = remember(customFonts) {
        customFonts.toSharedCustomFontItems()
    }

    // D1: the shared Format page disables its "Choose" button unless a picker is supplied, and
    // expects it to synchronously return the chosen font path. Reuse the reader's own
    // font-selection sheet so Settings and the reader cannot drift apart; importing a new file
    // from inside it goes through the same MainViewModel path the reader uses.
    var showFontSelectionSheet by remember { mutableStateOf(false) }
    val fontSelectionSheetState = rememberModalBottomSheetState()

    // D4: the shared hub prints "managed from the reader on this platform" when this is null,
    // which made the row a dead end. The reader's own prefs already hold the three fields, so
    // this bridges the shared model to them instead of inventing a second store.
    var readerToolbarPreferences by remember(context) {
        mutableStateOf(loadReaderToolbarPreferences(context))
    }

    // D2: custom themes are stored per-platform; the shared Theme page needs them to show the
    // custom entries and to let them be created and edited.
    var customThemes by remember(context) { mutableStateOf(loadCustomThemes(context)) }

    // D3: imported texture ids back the custom-texture swatches in the shared Theme page.
    var importedTextureIds by remember(context) { mutableStateOf(getImportedTextures(context)) }
    val texturePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            importReaderTexture(context, uri)?.let { importedTextureIds = getImportedTextures(context) }
        }
    }

    // Current-value previews for the rows the host owns the data for. The shared model only knows a
    // row's identity, so the host is the one that can say "Literata · 100% · Justified" instead of
    // making the user open the page to read the value. Formatting is shared with iOS, which keeps the
    // previews identical when the persisted defaults are the same.
    val startupBehaviorValue = rememberStartupBehaviorValue(uiState.startupBehavior)
    val baseItemValues = rememberSharedSettingsItemValues(
        epubDefaults = epubReaderDefaults,
        pdfDefaults = pdfReaderDefaults,
        toolbarPreferences = readerToolbarPreferences,
        customFontCount = customFonts.count { !it.isDeleted },
        appVersion = BuildConfig.VERSION_NAME,
    )
    val settingsItemValues = remember(baseItemValues, startupBehaviorValue) {
        baseItemValues + (SharedSettingsAction.STARTUP_BEHAVIOR.name to startupBehaviorValue)
    }
    // Model build allocates section/item lists; remember on its real inputs
    // so unrelated uiState emissions (progress, sync ticks) skip it.
    val settingsModel = remember(
        uiState,
        hideReaderAi,
        fpsOverlayEnabled,
        debugMarketingThemeEnabled,
        settingsItemValues,
    ) {
        sharedSettingsHubModel(
            androidSettingsHubInput(
                uiState = uiState,
                hideReaderAi = hideReaderAi,
                fpsOverlayEnabled = fpsOverlayEnabled,
                debugMarketingThemeEnabled = debugMarketingThemeEnabled,
                agentAccessEnabled = agentAccessEnabled,
            ).copy(itemValues = settingsItemValues)
        )
    }
    val settingsPage = remember(settingsModel, settingsDestination) {
        settingsModel.page(settingsDestination)
    }

    val cloudFolderOptions = remember(
        uiState.syncedFolders,
        uiState.rawLibraryFiles,
        cloudFolderRootStats,
        cloudFolderLocalInventories,
        cloudFolderRoots,
        cloudFolderBindings,
        cloudFolderSyncProgress,
    ) {
        cloudFolderSyncFolderOptions(
            folders = uiState.syncedFolders,
            indexedFiles = uiState.rawLibraryFiles,
            repositoryStats = cloudFolderRootStats,
            localInventories = cloudFolderLocalInventories,
            repositoryRoots = cloudFolderRoots,
            deviceBindings = cloudFolderBindings,
            syncProgress = cloudFolderSyncProgress,
        )
    }

    fun navigateBackFromSettings() {
        if (query.isNotBlank()) {
            query = ""
            return
        }
        val parent = settingsDestination.parentDestination()
        if (parent != null) {
            settingsDestination = parent
        } else {
            onBackClick()
        }
    }

    BackHandler(enabled = query.isNotBlank() || settingsDestination != SharedSettingsDestination.ROOT) {
        navigateBackFromSettings()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            CustomTopAppBar(
                title = {
                    // The title follows the page, so it fades through with it. Cutting to a new
                    // title while the body slides made the bar look detached from the content.
                    AnimatedContent(
                        targetState = stringResolver.sharedText(settingsPage.title),
                        transitionSpec = { sharedFadeThrough() },
                        label = "settings-title"
                    ) { title ->
                        Text(title)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = ::navigateBackFromSettings) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        },
        contentWindowInsets = WindowInsets.navigationBars
    ) { padding ->
            SharedSettingsHub(
            model = settingsModel,
            query = query,
            onQueryChange = { query = it },
            readerDefaultSettings = epubReaderDefaults,
            onReaderDefaultSettingsChange = { settings ->
                epubReaderDefaults = settings
                saveAndroidEpubReaderDefaultSettings(context, settings)
                viewModel.setRenderMode(settings.toAndroidRenderMode())
            },
            pdfReaderDefaultSettings = pdfReaderDefaults,
            onPdfReaderDefaultSettingsChange = { settings ->
                pdfReaderDefaults = settings
                saveAndroidPdfReaderDefaultSettings(context, settings)
            },
            ttsReplacementPreferences = ttsReplacementPreferences,
            onTtsReplacementPreferencesChange = { preferences ->
                ttsReplacementPreferences = preferences
                saveTtsReplacementPreferences(context, preferences)
            },
            customFonts = sharedFonts,
            // The shared control applies a *synchronously returned* path, but a picker sheet is
            // asynchronous. So this only requests the sheet and returns blank to opt out of the
            // shared write-back; the chosen font is applied below from the sheet's own callback.
            onPickCustomFont = if (showFontSelectionSheet) null else {
                { showFontSelectionSheet = true; "" }
            },
            customReaderThemes = customThemes,
            onCustomReaderThemesChange = { themes ->
                customThemes = themes
                saveCustomThemes(context, themes)
            },
            readerCustomTextureIds = importedTextureIds,
            onImportReaderTexture = { current ->
                texturePickerLauncher.launch(arrayOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/bmp"))
                current
            },
            destination = settingsDestination,
            onDestinationChange = { settingsDestination = it },
            contentPadding = padding,
            modifier = Modifier.fillMaxSize(),
            reduceMotion = reduceMotion,
            onAction = { action ->
                // Folder sync is a secondary settings surface now.  Do not
                // toggle the legacy local-indexing switch merely by opening
                // the cloud-folder selection dialog.
                val portableMutation = if (action == SharedSettingsAction.FOLDER_SYNC) {
                    null
                } else {
                    planMobileSettingsMutation(
                        action = action,
                        state = MobileSettingsMutationState(
                            tabsEnabled = uiState.isTabsEnabled,
                            strictFileFilterEnabled = uiState.useStrictFileFilter,
                            pdfFileNameAsDisplayName = uiState.usePdfFileNameAsDisplayName,
                            folderSyncEnabled = uiState.isFolderSyncEnabled,
                            hideReaderAi = hideReaderAi,
                        ),
                    )
                }
                when (portableMutation) {
                    is MobileSettingsMutation.SetTabsEnabled ->
                        viewModel.setTabsEnabled(portableMutation.enabled)
                    is MobileSettingsMutation.ChangeStrictFileFilter -> when (portableMutation.effect) {
                        MobileStrictFileFilterEffect.DISABLE -> viewModel.setStrictFileFilter(false)
                        MobileStrictFileFilterEffect.CONFIRM_ENABLE -> showStrictFilterDialog = true
                    }
                    is MobileSettingsMutation.SetPdfFileNameAsDisplayName ->
                        viewModel.setUsePdfFileNameAsDisplayName(portableMutation.enabled)
                    is MobileSettingsMutation.SetFolderSyncEnabled ->
                        viewModel.setFolderSyncEnabled(portableMutation.enabled)
                    is MobileSettingsMutation.SetHideReaderAi -> {
                        saveHideReaderAiFeatures(context, portableMutation.hidden)
                        hideReaderAi = portableMutation.hidden
                    }
                    null -> Unit
                }
                when (action) {
                    SharedSettingsAction.APP_THEME -> showAppThemePanel = true
                    SharedSettingsAction.LANGUAGE -> showLanguageDialog = true
                    SharedSettingsAction.EXTERNAL_FILE_BEHAVIOR -> showBehaviorDialog = true
                    SharedSettingsAction.STARTUP_BEHAVIOR -> showStartupBehaviorDialog = true
                    SharedSettingsAction.SCREEN_CAPTURE_PROTECTION -> {
                        val next = !uiState.isScreenCaptureProtectionEnabled
                        viewModel.setScreenCaptureProtectionEnabled(next)
                        val messageRes = if (next) {
                            R.string.banner_screen_capture_protection_on
                        } else {
                            R.string.banner_screen_capture_protection_off
                        }
                        viewModel.showBanner(context.getString(messageRes))
                    }
                    SharedSettingsAction.CUSTOM_FONTS -> navController.navigateIfReady(com.aryan.reader.shared.ui.SharedMobileAppDestination.FONTS)
                    SharedSettingsAction.SIGN_IN -> {
                        scope.launch {
                            context.findActivity()?.let { activity -> viewModel.signIn(activity) }
                        }
                    }
                    SharedSettingsAction.SIGN_OUT -> showSignOutConfirmDialog = true
                    // iOS-only for now: the shared model never emits this on
                    // Android (includeAccountDeletion defaults to false).
                    SharedSettingsAction.DELETE_ACCOUNT -> Unit
                    SharedSettingsAction.CLOUD_SYNC -> {
                        if (uiState.isProUser) {
                            viewModel.setSyncEnabled(!uiState.isSyncEnabled)
                        } else {
                            showUpgradeDialog = true
                        }
                    }
                    SharedSettingsAction.FOLDER_SYNC -> {
                        cloudFolderSelection = viewModel.cloudFolderSyncSelection()
                        showCloudFolderSyncDialog = true
                    }
                    SharedSettingsAction.DEVICE_MANAGEMENT -> viewModel.showDeviceManagementForDebug()
                    SharedSettingsAction.AI_SETTINGS -> navController.navigateIfReady(com.aryan.reader.shared.ui.SharedMobileAppDestination.AI_SETTINGS)
                    SharedSettingsAction.HIDE_READER_AI -> Unit
                    SharedSettingsAction.TTS_SETTINGS -> showTtsSettingsSheet = true
                    SharedSettingsAction.CLEAR_BOOK_CACHE -> showClearBookCacheDialog = true
                    SharedSettingsAction.CLEAR_REFLOW_CACHE -> showClearReflowCacheDialog = true
                    SharedSettingsAction.CLEAR_CLOUD_LOCAL_DATA -> showClearAllDataDialog = true
                    SharedSettingsAction.TEST_PANEL_DETECTION -> viewModel.testPanelDetection(context)
                    SharedSettingsAction.TEST_SPEECH_BUBBLE_DETECTION -> viewModel.testSpeechBubbleDetection(context)
                    SharedSettingsAction.EXPORT_LOGS -> viewModel.exportLogsToFile(context)
                    SharedSettingsAction.FPS_OVERLAY ->
                        DebugFpsStore.setEnabled(context, !fpsOverlayEnabled)
                    SharedSettingsAction.AGENT_ACCESS -> {
                        AndroidAgentHost.setEnabled(!agentAccessEnabled)
                        agentAccessEnabled = AndroidAgentHost.isEnabled()
                    }
                    SharedSettingsAction.DEBUG_MARKETING_THEME ->
                        DebugMarketingThemeStore.setEnabled(context, !debugMarketingThemeEnabled)
                    SharedSettingsAction.HELP_FEEDBACK -> navController.navigateIfReady(com.aryan.reader.shared.ui.SharedMobileAppDestination.FEEDBACK)
                    SharedSettingsAction.SUPPORT -> navController.navigateIfReady(com.aryan.reader.shared.ui.SharedMobileAppDestination.SUPPORT_PROJECT)
                    SharedSettingsAction.ABOUT -> showAboutDialog = true
                    SharedSettingsAction.PDF_READER_DEFAULTS -> viewModel.showBanner(context.getString(R.string.pdf_specific_settings_existing_reader))
                    SharedSettingsAction.TEXT_READER_DEFAULTS,
                    SharedSettingsAction.READER_TOOLBAR,
                    SharedSettingsAction.TTS_REPLACEMENTS,
                    SharedSettingsAction.LOCAL_OVERRIDE_NOTE,
                    SharedSettingsAction.TABS_TOGGLE,
                    SharedSettingsAction.STRICT_FILE_FILTER,
                    SharedSettingsAction.PDF_FILENAME_DISPLAY_NAME -> Unit
                }
            }
        )
    }

    if (showCloudFolderSyncDialog) {
        CloudFolderSyncSettingsDialog(
            folders = cloudFolderOptions,
            selection = cloudFolderSelection,
            conflicts = cloudFolderConflicts,
            onSelectionChange = { selection ->
                val normalized = selection.normalized()
                cloudFolderSelection = normalized
                viewModel.setCloudFolderSyncSelection(normalized)
            },
            onConflictResolution = viewModel::resolveCloudFolderConflict,
            onDismiss = { showCloudFolderSyncDialog = false },
        )
    }

    if (showStartupBehaviorDialog) {
        StartupBehaviorDialog(
            currentBehavior = uiState.startupBehavior,
            onDismiss = { showStartupBehaviorDialog = false },
            onSelect = { viewModel.setStartupBehavior(it) },
        )
    }

    if (showBehaviorDialog) {
        ExternalFileBehaviorDialog(
            currentBehavior = uiState.externalFileBehavior,
            onDismiss = { showBehaviorDialog = false },
            onSelect = { viewModel.setExternalFileBehavior(it) }
        )
    }

    if (showStrictFilterDialog) {
        StrictFilterConfirmationDialog(
            onConfirm = {
                viewModel.setStrictFileFilter(true)
                showStrictFilterDialog = false
            },
            onDismiss = { showStrictFilterDialog = false }
        )
    }

    if (showClearBookCacheDialog) {
        DangerousFolderActionDialog(
            title = context.getString(R.string.dialog_clear_book_cache),
            message = context.getString(R.string.dialog_clear_book_cache_desc),
            onConfirm = {
                viewModel.clearBookCache()
                showClearBookCacheDialog = false
            },
            onDismiss = { showClearBookCacheDialog = false }
        )
    }

    if (showClearReflowCacheDialog) {
        DangerousFolderActionDialog(
            title = context.getString(R.string.dialog_clear_reflow_cache),
            message = context.getString(R.string.dialog_clear_reflow_cache_desc),
            onConfirm = {
                viewModel.clearReflowCache()
                showClearReflowCacheDialog = false
            },
            onDismiss = { showClearReflowCacheDialog = false }
        )
    }

    if (showClearAllDataDialog) {
        ClearAllDataConfirmationDialog(
            onConfirm = {
                viewModel.deleteAllCloudAndLocalData()
                showClearAllDataDialog = false
            },
            onDismiss = { showClearAllDataDialog = false }
        )
    }

    if (showLanguageDialog) {
        LanguageSelectionDialog(onDismiss = { showLanguageDialog = false })
    }

    if (showAppThemePanel) {
        AppThemeBottomSheet(
            uiState = uiState,
            onThemeModeChanged = viewModel::setAppThemeMode,
            onContrastOptionChanged = viewModel::setAppContrastOption,
            onTextDimFactorLightChanged = viewModel::setAppTextDimFactorLight,
            onTextDimFactorDarkChanged = viewModel::setAppTextDimFactorDark,
            onSeedColorChanged = viewModel::setAppSeedColor,
            onCustomThemeAdded = viewModel::addCustomAppTheme,
            onCustomThemeDeleted = viewModel::deleteCustomAppTheme,
            onDismiss = { showAppThemePanel = false }
        )
    }

    if (showAboutDialog) {
        AboutDialog(onDismiss = { showAboutDialog = false })
    }

    if (showSignOutConfirmDialog) {
        SignOutConfirmationDialog(
            onConfirm = {
                viewModel.signOut()
                showSignOutConfirmDialog = false
            },
            onDismiss = { showSignOutConfirmDialog = false }
        )
    }

    if (showUpgradeDialog) {
        UpgradeDialog(
            onConfirm = {
                showUpgradeDialog = false
                navController.navigateIfReady(com.aryan.reader.shared.ui.SharedMobileAppDestination.PRO)
            },
            onDismiss = { showUpgradeDialog = false }
        )
    }

    if (showTtsSettingsSheet) {
        TtsSettingsSheet(
            isVisible = true,
            onDismiss = { showTtsSettingsSheet = false },
            currentMode = ttsMode,
            onModeChange = { mode ->
                ttsMode = mode
                viewModel.ttsController.changeTtsMode(mode.name)
            },
            currentSpeakerId = ttsState.speakerId,
            onSpeakerChange = viewModel.ttsController::changeSpeaker,
            isTtsActive = isReaderTtsVoiceChangeLocked(ttsState.playbackSource, ttsState.sessionFinished),
            getAuthToken = { viewModel.getAuthToken() },
            bookTitle = context.getString(R.string.reader_defaults)
        )
    }

    if (uiState.deviceLimitState.isLimitReached) {
        DeviceManagementScreen(
            devices = uiState.deviceLimitState.registeredDevices,
            onRemoveDevice = { deviceId -> viewModel.replaceDevice(deviceId) },
            isReplacing = uiState.isReplacingDevice
        )
    }
}

private fun loadAndroidEpubReaderDefaultSettings(
    context: Context,
    renderMode: RenderMode
): ReaderSettings {
    val format = loadFormatSettings(context, ANDROID_SETTINGS_GLOBAL_BOOK_ID, isLocal = false)
    val horizontalMargin = (48f * format.horizontalMargin).roundToInt().coerceIn(0, 160)
    val verticalMargin = (48f * format.verticalMargin).roundToInt().coerceIn(0, 160)
    val base = ReaderSettings(
        fontSize = (18f * format.fontSize).roundToInt().coerceIn(12, 42),
        fontWeight = format.fontWeight,
        letterSpacing = format.letterSpacing,
        lineSpacing = (1.45f * format.lineHeight).coerceIn(1.0f, 2.8f),
        margin = max(horizontalMargin, verticalMargin),
        readingMode = renderMode.toSharedReaderReadingMode(),
        textAlign = format.textAlign.toSharedReaderTextAlign(),
        fontFamily = format.toSharedFontFamilyName(),
        paragraphSpacing = format.paragraphGap.coerceIn(0.5f, 2.5f),
        imageScale = format.imageSize.coerceIn(0.5f, 2.0f),
        horizontalMargin = horizontalMargin,
        verticalMargin = verticalMargin,
        themeId = loadReaderThemeId(context),
        textureAlpha = (1f - loadGlobalTextureTransparency(context)).coerceIn(0f, 1f),
        customFontPath = format.customPath?.takeIf { it.isNotBlank() },
        systemUiMode = loadSystemUiMode(context),
        pageInfoMode = loadPageInfoMode(context),
        pageInfoPosition = loadPageInfoPosition(context),
        seamlessChapterNavigation = loadPullToTurn(context),
        chapterTurnDragMultiplier = loadPullToTurnMultiplier(context)
    )
    return readerThemeById(base.themeId)?.toReaderSettings(base) ?: base
}

private fun loadAndroidPdfReaderDefaultSettings(
    context: Context
): ReaderSettings {
    val base = ReaderSettings(
        themeId = loadPdfThemeId(context),
        textureAlpha = (1f - loadGlobalTextureTransparency(context)).coerceIn(0f, 1f),
        systemUiMode = loadPdfSystemUiMode(context),
        pdfVerticalPageGapVisible = loadPdfVerticalPageGapVisible(context),
        pdfPageNumberOverlayVisible = loadPdfPageNumberOverlayVisible(context),
        pdfReverseColorMode = loadPdfReverseColorMode(context),
        pdfPreserveImageColors = loadExcludeImages(context),
        tapToNavigateEnabled = loadTapToNavigateSetting(context),
    )
    return BuiltInPdfReaderThemes.firstOrNull { it.id == base.themeId }?.toReaderSettings(base) ?: base
}

private fun saveAndroidEpubReaderDefaultSettings(
    context: Context,
    settings: ReaderSettings
) {
    saveReaderSettings(
        context = context,
        fontSize = (settings.fontSize / 18f).coerceIn(0.65f, 2.4f),
        lineHeight = (settings.lineSpacing / 1.45f).coerceIn(0.7f, 2.0f),
        paragraphGap = settings.paragraphSpacing.coerceIn(0.5f, 2.5f),
        imageSize = settings.imageScale.coerceIn(0.5f, 2.0f),
        horizontalMargin = (settings.resolvedHorizontalMargin / 48f).coerceIn(0f, 3.4f),
        verticalMargin = (settings.resolvedVerticalMargin / 48f).coerceIn(0f, 3.4f),
        fontFamily = settings.toAndroidReaderFont(),
        customFontPath = settings.customFontPath,
        textAlign = settings.textAlign.toAndroidTextAlign(),
        fontWeight = settings.fontWeight,
        letterSpacing = settings.letterSpacing
    )
    saveSystemUiMode(context, settings.systemUiMode)
    savePageInfoMode(context, settings.pageInfoMode)
    savePageInfoPosition(context, settings.pageInfoPosition)
    savePullToTurn(context, settings.pullToTurnEnabled)
    savePullToTurnMultiplier(context, settings.chapterTurnDragMultiplier)
    saveReaderThemeId(context, settings.themeId ?: "system")
    saveGlobalTextureTransparency(context, 1f - settings.textureAlpha.coerceIn(0f, 1f))
}

private fun saveAndroidPdfReaderDefaultSettings(
    context: Context,
    settings: ReaderSettings
) {
    savePdfSystemUiMode(context, settings.systemUiMode)
    savePdfThemeId(context, settings.themeId ?: "no_theme")
    savePdfVerticalPageGapVisible(context, settings.pdfVerticalPageGapVisible)
    savePdfPageNumberOverlayVisible(context, settings.pdfPageNumberOverlayVisible)
    savePdfReverseColorMode(context, settings.pdfReverseColorMode)
    saveExcludeImages(context, settings.pdfPreserveImageColors)
    saveTapToNavigateSetting(context, settings.tapToNavigateEnabled)
    saveGlobalTextureTransparency(context, 1f - settings.textureAlpha.coerceIn(0f, 1f))
}

private fun List<CustomFontEntity>.toSharedCustomFontItems(): List<CustomFontItem> {
    return filterNot { it.isDeleted }
        .sortedBy { it.displayName.lowercase() }
        .map { font ->
            CustomFontItem(
                id = font.id,
                displayName = font.displayName,
                fileName = font.fileName,
                fileExtension = font.fileExtension,
                path = font.path,
                timestamp = font.timestamp,
                isDeleted = font.isDeleted
            )
        }
}

private fun AndroidFormatSettings.toSharedFontFamilyName(): String {
    return customPath?.substringAfterLast('/')?.substringAfterLast('\\')?.takeIf { it.isNotBlank() }
        ?: font.toReaderSettingsFontFamily()
}

private fun ReaderSettings.toAndroidReaderFont(): AndroidReaderFont {
    return when (fontFamily) {
        "Serif" -> AndroidReaderFont.LORA
        "Sans" -> AndroidReaderFont.LATO
        "Mono" -> AndroidReaderFont.ROBOTO_MONO
        else -> AndroidReaderFont.ORIGINAL
    }
}

private fun SharedReaderTextAlign.toAndroidTextAlign(): AndroidReaderTextAlign {
    return when (this) {
        SharedReaderTextAlign.JUSTIFY -> AndroidReaderTextAlign.JUSTIFY
        SharedReaderTextAlign.RIGHT -> AndroidReaderTextAlign.RIGHT
        SharedReaderTextAlign.LEFT -> AndroidReaderTextAlign.LEFT
        SharedReaderTextAlign.START -> AndroidReaderTextAlign.DEFAULT
        SharedReaderTextAlign.CENTER -> AndroidReaderTextAlign.LEFT
    }
}

private fun RenderMode.toSharedReaderReadingMode(): ReaderReadingMode {
    return when (this) {
        RenderMode.PAGINATED -> ReaderReadingMode.PAGINATED
        RenderMode.VERTICAL_SCROLL -> ReaderReadingMode.VERTICAL
    }
}

private fun ReaderSettings.toAndroidRenderMode(): RenderMode {
    return when (readingMode) {
        ReaderReadingMode.PAGINATED -> RenderMode.PAGINATED
        ReaderReadingMode.VERTICAL -> RenderMode.VERTICAL_SCROLL
    }
}

// --- D4: bridge the shared toolbar model to the reader's existing prefs ---
//
// The reader persists hidden tools, tool order, and bottom tools as *enum names* under
// `reader_prefs`; the shared model speaks tool *ids*. `ReaderTool.fromId` resolves both spellings,
// so this is a rename at the boundary rather than a second store — the reader keeps reading the
// same prefs it always has, and nothing migrates.

private fun loadReaderToolbarPreferences(context: Context): ReaderToolbarPreferences {
    return ReaderToolbarPreferences(
        hiddenToolIds = loadHiddenTools(context).mapNotNullTo(mutableSetOf()) { ReaderTool.fromId(it)?.id },
        toolOrder = loadToolOrder(context),
        bottomToolIds = loadBottomTools(context).mapNotNullTo(mutableSetOf()) { ReaderTool.fromId(it)?.id },
    ).sanitized()
}

private fun saveReaderToolbarPreferences(context: Context, preferences: ReaderToolbarPreferences) {
    // Write the sanitized form back so a legacy bottom-bar set is upgraded the moment the user
    // touches this page, rather than waiting for the reader to migrate it.
    val sanitized = preferences.sanitized()
    saveHiddenTools(context, sanitized.hiddenToolIds.toSet())
    saveToolOrder(context, sanitized.toolOrder)
    saveBottomTools(context, sanitized.bottomToolIds.toSet())
}
