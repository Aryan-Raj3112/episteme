@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.aryan.reader.shared.ios

import kotlin.time.Clock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Ai
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.ComposeUIViewController
import com.aryan.reader.shared.MobileStartupBehavior
import com.aryan.reader.shared.mobileStartupBehaviorAllowsReaderRestore
import com.aryan.reader.shared.AppAction
import com.aryan.reader.shared.parentDestination
import com.aryan.reader.shared.AddBooksSource
import com.aryan.reader.shared.AnnotationExportFormat
import com.aryan.reader.shared.AnnotationExportFormatter
import com.aryan.reader.shared.sanitizeCustomSleepTimerMinutes
import com.aryan.reader.shared.AccountAuthProvider
import com.aryan.reader.shared.BannerMessage
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.CloudBookTombstone
import com.aryan.reader.shared.mergeCloudBookTombstones
import com.aryan.reader.shared.CloudSyncSetupIntent
import com.aryan.reader.shared.CloudSyncSetupRoute
import com.aryan.reader.shared.CustomFontItem
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.IosFeatureGating
import com.aryan.reader.shared.pdf.IosPdfiumRuntime
import com.aryan.reader.shared.ImportedBookFile
import com.aryan.reader.shared.LibraryAction
import com.aryan.reader.shared.LibraryFilters
import com.aryan.reader.shared.LocalFolderSyncEngine
import com.aryan.reader.shared.MAX_OPEN_TABS_PER_KIND
import com.aryan.reader.shared.MobileExternalFileCloseAction
import com.aryan.reader.shared.MobileHandoffCleanupPolicy
import com.aryan.reader.shared.MobileHandoffEnvelope
import com.aryan.reader.shared.MobileHandoffFileIdentity
import com.aryan.reader.shared.MobileHandoffMapper
import com.aryan.reader.shared.MobileHandoffOpenMode
import com.aryan.reader.shared.MobileHandoffReducer
import com.aryan.reader.shared.MobileHandoffRequest
import com.aryan.reader.shared.MobileHandoffRequestKind
import com.aryan.reader.shared.MobileHandoffRequestState
import com.aryan.reader.shared.MobileHandoffTtsTarget
import com.aryan.reader.shared.MobilePdfLifecycleAction
import com.aryan.reader.shared.mobilePdfLifecycleAction
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.SharedListeningActivity
import com.aryan.reader.shared.SharedLibrarySnapshotJson
import com.aryan.reader.shared.SharedSummaryCache
import com.aryan.reader.shared.withoutTags
import com.aryan.reader.shared.SharedLegalProfile
import com.aryan.reader.shared.SharedLibraryEditor
import com.aryan.reader.shared.SharedImportPlanner
import com.aryan.reader.shared.SharedFileCapabilities
import com.aryan.reader.shared.SharedFolderScannedFile
import com.aryan.reader.shared.SharedMobileFolderScanResult
import com.aryan.reader.shared.availableMobileFolderName
import com.aryan.reader.shared.SharedReaderScreenState
import com.aryan.reader.shared.sharedNowListeningBarState
import com.aryan.reader.shared.SharedSettingsAction
import com.aryan.reader.shared.SharedSettingsDestination
import com.aryan.reader.shared.SharedSettingsHubInput
import com.aryan.reader.shared.SharedSettingsPlatform
import com.aryan.reader.shared.Shelf
import com.aryan.reader.shared.ShelfType
import com.aryan.reader.shared.SharedAudiobook
import com.aryan.reader.shared.SharedAudiobookGroupingMode
import com.aryan.reader.shared.SharedAudiobookImportMetadata
import com.aryan.reader.shared.SharedAudiobookProbe
import com.aryan.reader.shared.SharedAudiobookTagRoleConvention
import com.aryan.reader.shared.planSharedAudiobookImport
import com.aryan.reader.shared.toSharedAudiobook
import com.aryan.reader.shared.SharedAudiobookImportRequest
import com.aryan.reader.shared.SharedAudiobookImportStatus
import com.aryan.reader.shared.SharedAudiobookFormats
import com.aryan.reader.shared.effectiveParts
import com.aryan.reader.shared.sortBooks
import com.aryan.reader.shared.splitFilesByAudiobookDecodability
import com.aryan.reader.shared.SharedAudiobookPlaybackRequest
import com.aryan.reader.shared.toPlaybackRequest
import com.aryan.reader.shared.SharedAudiobookPlaybackState
import com.aryan.reader.shared.SharedTtsListenStartPolicy
import com.aryan.reader.shared.isOverlay
import com.aryan.reader.shared.sharedAudiobookResumePosition
import com.aryan.reader.shared.SyncedFolder
import com.aryan.reader.shared.UserData
import com.aryan.reader.shared.shouldShowDeviceLimitOverlay
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.ReaderLocator
import com.aryan.reader.shared.ReaderAutoScrollProfile
import com.aryan.reader.shared.ReaderTtsOverlaySize
import com.aryan.reader.shared.resolveReaderTtsOverlaySize
import com.aryan.reader.shared.ReaderAiByokSettings
import com.aryan.reader.shared.ReaderAiFeature
import com.aryan.reader.shared.ReaderTtsEngineOverride
import com.aryan.reader.shared.SharedListeningArbiter
import com.aryan.reader.shared.reader.IosMediaOverlayNarrationProgressStore
import com.aryan.reader.shared.reader.IosSharedMediaOverlayPlayback
import com.aryan.reader.shared.reader.SharedMediaOverlayClip
import com.aryan.reader.shared.SharedListeningSurface
import com.aryan.reader.shared.SharedTtsEngine
import com.aryan.reader.shared.sharedListeningSurfaceForTag
import com.aryan.reader.shared.SHARED_TTS_PLAYBACK_SOURCE_AUDIOBOOK
import com.aryan.reader.shared.isCloudTtsModelEnabled
import com.aryan.reader.shared.readerAiModelById
import com.aryan.reader.shared.readerAiFeatureRequiresCreditBalance
import com.aryan.reader.shared.readerAiFeatureRequiresPro
import com.aryan.reader.shared.parseSpendGuardSentinel
import com.aryan.reader.shared.formatSpendGuardCountdown
import com.aryan.reader.shared.formatMicrosUsd
import com.aryan.reader.shared.SummarizationResult
import com.aryan.reader.shared.AiDefinitionResult
import com.aryan.reader.shared.RecapResult
import com.aryan.reader.shared.ReaderExternalLookupService
import com.aryan.reader.shared.ReaderDefaultDictionaryLookupService
import com.aryan.reader.shared.ui.IosReaderLookupServices
import com.aryan.reader.shared.ui.iosInstalledLookupAppSchemes
import com.aryan.reader.shared.migrateLegacyIosReaderAutoScrollSpeed
import com.aryan.reader.shared.migrateAndroidEpubFormatSettings
import com.aryan.reader.shared.currentTimestamp
import com.aryan.reader.shared.SharedFontFiles
import com.aryan.reader.shared.SharedGoogleFontsDownloadOutcome
import com.aryan.reader.shared.googleFontCatalogEntry
import com.aryan.reader.shared.canOpenMobileTab
import com.aryan.reader.shared.canUseCloudSync
import com.aryan.reader.shared.cloudSyncSetupRoute
import com.aryan.reader.shared.cloudSnapshotHasLocalUpdates
import com.aryan.reader.shared.booksRemovedByCloudTombstones
import com.aryan.reader.shared.mergeCloudLibrarySnapshotWithDownloadedBooks
import com.aryan.reader.shared.enqueueMobileFolderScan
import com.aryan.reader.shared.mobileFolderNeedsRelink
import com.aryan.reader.shared.mobileFolderScanFailureMessage
import com.aryan.reader.shared.LOCAL_FOLDER_SCAN_LOG_TAG
import com.aryan.reader.shared.LIBRARY_COVER_LOG_TAG
import com.aryan.reader.shared.LocalFolderRescanPolicy
import com.aryan.reader.shared.toSharedFolderBookMetadata
import com.aryan.reader.shared.effectiveScanStatus
import com.aryan.reader.shared.parseLocalFolderScanStatus
import com.aryan.reader.shared.mobileExternalFileCloseAction
import com.aryan.reader.shared.MobileExternalOpenAction
import com.aryan.reader.shared.mobileExternalOpenAction
import com.aryan.reader.shared.MobileSettingsMutation
import com.aryan.reader.shared.MobileSettingsMutationState
import com.aryan.reader.shared.MobileStrictFileFilterEffect
import com.aryan.reader.shared.resolveCloudSyncSetupIntent
import com.aryan.reader.shared.planMobileSettingsMutation
import com.aryan.reader.shared.normalizedExternalFileBehavior
import com.aryan.reader.shared.planMobileImportBatch
import com.aryan.reader.shared.singleSelectionOpenBook
import com.aryan.reader.shared.mobileBookOpenPreflightAction
import com.aryan.reader.shared.MobileBookOpenPreflightAction
import com.aryan.reader.shared.reduce
import com.aryan.reader.shared.withMobileBookOpened
import com.aryan.reader.shared.withMobileBookClosed
import com.aryan.reader.shared.withMobileTabsReordered
import com.aryan.reader.shared.withMobileTabsEnabled
import com.aryan.reader.shared.withReconciledMobileTabs
import com.aryan.reader.shared.withMobileLibrarySearchActive
import com.aryan.reader.shared.withMobileLibrarySearchInsideFiles
import com.aryan.reader.shared.withMobileLibrarySearchQuery
import com.aryan.reader.shared.withMobileFolderFileTypes
import com.aryan.reader.shared.withMobileTemporaryBookClosed
import com.aryan.reader.shared.withMobileTemporaryBookOpened
import com.aryan.reader.shared.withRestoredMobileReaderSession
import com.aryan.reader.shared.withRestoredMobileLibraryNavigation
import com.aryan.reader.shared.withoutMobileReaderSession
import com.aryan.reader.shared.withMobileImportedBooks
import com.aryan.reader.shared.withMigratedMobileBookIdentity
import com.aryan.reader.shared.withAudiobookImported
import com.aryan.reader.shared.withAudiobookImportedToLibrary
import com.aryan.reader.shared.withAudiobookPosition
import com.aryan.reader.shared.withLoadedMetadata
import com.aryan.reader.shared.cardTitle
import com.aryan.reader.shared.withUserEditedMetadata
import com.aryan.reader.shared.DefaultReaderCustomBrightness
import com.aryan.reader.shared.normalizeReaderBrightness
import com.aryan.reader.shared.PdfReaderTool
import com.aryan.reader.shared.PdfToolbarPreferences
import com.aryan.reader.shared.withNewerReaderSession
import com.aryan.reader.shared.withPdfReadingProgress
import com.aryan.reader.shared.withReaderSessionState
import com.aryan.reader.shared.toSharedMobileLibrarySnapshot
import com.aryan.reader.shared.preservingSessionFrom
import com.aryan.reader.shared.toSharedMobileReaderState
import com.aryan.reader.shared.sharedSettingsHubModel
import com.aryan.reader.shared.sharedLegalLinksForProfile
import com.aryan.reader.shared.sharedAppLanguageLabel
import com.aryan.reader.shared.sharedAppLanguageOption
import com.aryan.reader.shared.shouldApplyMobileFolderScan
import com.aryan.reader.shared.shouldRequestCloudSyncAfterFolderSyncChange
import com.aryan.reader.shared.opds.OpdsEntry
import com.aryan.reader.shared.opds.OpdsStreamReference
import com.aryan.reader.shared.opds.SharedOpdsController
import com.aryan.reader.shared.opds.SharedOpdsDownloadLocation
import com.aryan.reader.shared.opds.SharedOpdsDownloadState
import com.aryan.reader.shared.opds.SharedOpdsTransferProgress
import com.aryan.reader.shared.opds.SharedOpdsStreamUri
import com.aryan.reader.shared.opds.opdsStreamBooksForCatalog
import com.aryan.reader.shared.pdf.SharedPdfReaderState
import com.aryan.reader.shared.pdf.SharedPdfExportSnapshot
import com.aryan.reader.shared.search.SharedGlobalSearchBookResult
import com.aryan.reader.shared.search.SharedGlobalSearchHit
import com.aryan.reader.shared.search.SharedGlobalSearchPolicy
import com.aryan.reader.shared.search.SharedLibrarySearchDeepLink
import com.aryan.reader.shared.pdf.SharedPdfReaderStateSerializer
import com.aryan.reader.shared.pdf.SharedPdfCloudSidecarCodec
import com.aryan.reader.shared.pdf.SharedPdfCloudSidecarSnapshot
import com.aryan.reader.shared.pdf.LegacyPdfPageBookmarkCodec
import com.aryan.reader.shared.pdf.SharedPdfBookmark
import com.aryan.reader.shared.pdf.IosPdfCloudSidecarStore
import com.aryan.reader.shared.pdf.SharedPdfOcrGate
import com.aryan.reader.shared.pdf.loadIosPdfOcrLanguage
import com.aryan.reader.shared.pdf.persistIosPdfOcrLanguage
import com.aryan.reader.shared.pdf.SharedPdfReaderHostConfig
import com.aryan.reader.shared.pdf.SharedPdfReaderGlobalResource
import com.aryan.reader.shared.pdf.SharedPdfReaderSessionKey
import com.aryan.reader.shared.pdf.PdfAutoScrollProfile
import com.aryan.reader.shared.pdf.generateIosPdfReflowHtml
import com.aryan.reader.shared.ui.SharedAppTheme
import com.aryan.reader.shared.ui.rememberReaderMotionPolicy
import com.aryan.reader.shared.ui.SharedAppThemeBottomSheet
import com.aryan.reader.shared.ui.SharedGoogleFontsBottomSheet
import com.aryan.reader.shared.ui.SharedGoogleFontsLabels
import com.aryan.reader.shared.ui.SharedMobileFontsScreen
import com.aryan.reader.shared.ui.normalizeBookCoverBytesWithSkia
import com.aryan.reader.shared.ui.SharedMobileFontsStrings
import com.aryan.reader.shared.ui.SharedMobileLanguageSelectionList
import com.aryan.reader.shared.ui.SharedMobileTopAppBar
import com.aryan.reader.shared.ui.resolveSharedAppDarkTheme
import com.aryan.reader.shared.ui.SharedAboutScreen
import com.aryan.reader.shared.ui.SharedAnnotationExportFormatDialog
import com.aryan.reader.shared.ui.SharedCustomFontsScreen
import com.aryan.reader.shared.ui.SharedHelpFeedbackScreen
import com.aryan.reader.shared.ui.SharedMobileAppDrawerContent
import com.aryan.reader.shared.ui.MobileAccountLegalDisclosure
import com.aryan.reader.shared.ui.MobileAccountPresentation
import com.aryan.reader.shared.ui.SharedMobileEpubReaderScreen
import com.aryan.reader.shared.ui.SharedMobileReaderTtsSettingsSheet
import com.aryan.reader.shared.ui.toggleSharedMobileTtsVoiceFavorite
import com.aryan.reader.shared.ui.SharedMobilePdfReaderHost
import com.aryan.reader.shared.ui.SharedMobilePdfReflowUiState
import com.aryan.reader.shared.ui.SharedPdfTtsOverlaySize
import com.aryan.reader.shared.ui.SharedReaderTtsMiniBar
import com.aryan.reader.shared.SharedReaderTtsMiniBarState
import com.aryan.reader.shared.shouldShowSharedReaderTtsMiniBar
import com.aryan.reader.shared.sharedReaderTtsMiniBarBottomPaddingDp
import com.aryan.reader.shared.ui.SharedMobileDictionarySettingsSheet
import com.aryan.reader.shared.ui.SharedMobileInfoConfirmationDialog
import com.aryan.reader.shared.ui.SharedAiSettingsScreen
import com.aryan.reader.shared.ui.SharedAiSettingsStrings
import com.aryan.reader.shared.ui.IosSharedMobileCloudTts
import com.aryan.reader.shared.ui.sharedAnnotationExportFormatOptions
import com.aryan.reader.shared.ui.SharedMobileHomeScreen
import com.aryan.reader.shared.ui.SharedMobileHomeActions
import com.aryan.reader.shared.ui.SharedMobileHomeOverflowCapabilities
import com.aryan.reader.shared.ui.SharedMobileLibraryScreen
import com.aryan.reader.shared.ui.SharedMobileTagSheet
import com.aryan.reader.shared.ui.SharedMobileUnifiedLibraryScreen
import com.aryan.reader.shared.ui.SharedMobileUnifiedLibraryActions
import com.aryan.reader.shared.ui.SharedMobileBookCover
import com.aryan.reader.shared.ui.BookCoverImageCache
import com.aryan.reader.shared.ui.MobileAppDrawerCapabilities
import com.aryan.reader.shared.ui.MobileUnifiedLibraryDrawerCapabilities
import com.aryan.reader.shared.ui.SharedOpdsScreen
import com.aryan.reader.shared.ui.LocalUsePdfFileNameAsDisplayName
import com.aryan.reader.shared.ui.SharedMobileLibraryTab
import com.aryan.reader.shared.ui.SharedMobileMainDestination
import com.aryan.reader.shared.ui.SharedMobileMainScaffold
import com.aryan.reader.shared.ui.SharedSettingsHub
import com.aryan.reader.shared.ui.rememberSharedSettingsItemValues
import com.aryan.reader.shared.ui.rememberStartupBehaviorValue
import com.aryan.reader.shared.ui.sharedFadeThrough
import com.aryan.reader.shared.ui.sharedReducedMotionSwap
import com.aryan.reader.shared.ui.sharedScreenEnter
import com.aryan.reader.shared.ui.sharedScreenExit
import com.aryan.reader.shared.ui.DuoLayoutPolicy
import com.aryan.reader.shared.ui.LocalSharedDeviceLayout
import com.aryan.reader.shared.ui.LocalSharedStringResolver
import com.aryan.reader.shared.ui.SharedStringResolver
import com.aryan.reader.shared.ui.formatSharedMobileDateTime

import com.aryan.reader.shared.ui.mobileRecentBooks
import com.aryan.reader.shared.ui.readerBannerMessage
import com.aryan.reader.shared.ui.readerLiteral
import com.aryan.reader.shared.ui.readerSharedText
import com.aryan.reader.shared.ui.readerString
import com.aryan.reader.shared.ui.openSharedMobileExternalUrl
import com.aryan.reader.shared.ui.rememberSharedMobileEpubLocalTts
import com.aryan.reader.shared.ui.SharedMobileEpubLocalTtsState
import com.aryan.reader.shared.ui.withoutFolderFilter
import com.aryan.reader.shared.reader.ReaderScreenOrientationMode
import com.aryan.reader.shared.reader.ReaderPerceptionLinesSettings
import com.aryan.reader.shared.reader.DefaultPerceptionLinesColorArgb
import com.aryan.reader.shared.reader.DefaultPerceptionLinesInsetFraction
import com.aryan.reader.shared.reader.DefaultPerceptionLinesOpacity
import com.aryan.reader.shared.reader.DefaultPerceptionLinesWidthDp
import com.aryan.reader.shared.reader.epubPositionSummary
import com.aryan.reader.shared.reader.logEpubPositionSave
import com.aryan.reader.shared.reader.sharedEpubOpenTrace
import com.aryan.reader.shared.reader.sharedEpubOpenTraceElapsedMs
import com.aryan.reader.shared.reader.sharedEpubOpenTraceMark
import com.aryan.reader.shared.reader.sharedEpubOpenTraceMs
import com.aryan.reader.shared.ui.SharedMobilePdfNativeAction
import com.aryan.reader.shared.CloudFolderConflictResolution
import com.aryan.reader.shared.compareByNatural
import com.aryan.reader.shared.compareNatural
import com.aryan.reader.shared.CloudFolderConflictUiItem
import com.aryan.reader.shared.CloudFolderDeviceBinding
import com.aryan.reader.shared.CloudFolderIncomingChoice
import com.aryan.reader.shared.CloudFolderIncomingFolderPrompt
import com.aryan.reader.shared.CloudFolderMaterializationMode
import com.aryan.reader.shared.CloudFolderRoot
import com.aryan.reader.shared.CloudFolderSyncFolderOption
import com.aryan.reader.shared.CloudFolderSyncProgress
import com.aryan.reader.shared.CloudFolderSyncSelection
import com.aryan.reader.shared.CloudFolderSyncSettingsUiState
import com.aryan.reader.shared.cloudFolderRootId
import com.aryan.reader.shared.cloudFolderConflictUiItem
import com.aryan.reader.shared.decodeCloudFolderBindingsOrNull
import com.aryan.reader.shared.decodeCloudFolderConflictRecordOrNull
import com.aryan.reader.shared.decodeCloudFolderProgressMapOrNull
import com.aryan.reader.shared.decodeCloudFolderRootsOrNull
import com.aryan.reader.shared.initialAcknowledgedRevisionAfterIncomingChoice
import com.aryan.reader.shared.nextSelectionAfterIncomingChoice
import com.aryan.reader.shared.projectCloudFolderSyncOptions
import com.aryan.reader.shared.selectCloudFolderIncomingPrompt
import com.aryan.reader.shared.shouldPullAfterIncomingChoice
import com.aryan.reader.shared.toLocalBindingView
import com.aryan.reader.shared.PdfSplitPane
import com.aryan.reader.shared.PdfSplitWorkspaceAction
import com.aryan.reader.shared.PdfSplitWorkspaceState
import com.aryan.reader.shared.ReaderTabKind
import com.aryan.reader.shared.activeTabFor
import com.aryan.reader.shared.openTabIdsFor
import com.aryan.reader.shared.isDerivedReflowBookId
import com.aryan.reader.shared.readerTabKind
import com.aryan.reader.shared.samePdfDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.posix.memcpy
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSUserDefaults
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSFileSize
import platform.Foundation.NSNumber
import platform.UIKit.UIViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIDevice
import platform.UIKit.UIModalPresentationFullScreen
import platform.UIKit.UIPrintInteractionController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowLevelNormal
import platform.UIKit.UIWindowScene
import platform.darwin.DISPATCH_TIME_NOW
import platform.darwin.dispatch_after
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_time
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.rename

private val IOS_NATIVE_READER_FILE_TYPES = setOf(
    FileType.PDF,
    FileType.EPUB,
    FileType.MOBI,
    FileType.TXT,
    FileType.MD,
    FileType.HTML,
    FileType.FB2,
    FileType.FODT,
    FileType.CBZ,
    FileType.CBR,
    FileType.CB7,
    FileType.CBT,
    FileType.DOCX,
    FileType.ODT,
    FileType.PPTX,
)

private val IosLegalLinks = sharedLegalLinksForProfile(SharedLegalProfile.STANDARD)

/** Mirrors Android's banner_device_removed string. */
private const val IosDeviceRemovedMessage = "This device was removed from your account."

/**
 * One-time startup application of the iCloud backup exclusion policy. Cheap on
 * the happy path (already-marked files return false from setResourceValue), and
 * re-running after imports is safe.
 */
private fun applyIosBackupExclusions() {
    runCatching { IosBackupExclusionPolicy.apply() }
}

class ReaderIosBridge internal constructor(
    private val readerSystemEffects: IosReaderSystemEffects,
    private val pdfNativeActionPresenter: IosPdfNativeActionPresenter,
) {
    constructor() : this(
        readerSystemEffects = UIKitReaderSystemEffects,
        pdfNativeActionPresenter = IosPdfNativeActionPresenter(::performIosPdfNativeAction),
    )

    init {
        applyIosBackupExclusions()
    }

    private var systemUiHandler: ((statusHidden: Boolean, navigationHidden: Boolean, lightContent: Boolean, backgroundArgb: Long) -> Unit)? = null
    private var latestSystemUiState: IosSystemUiState? = null
    private var latestAppSystemUiState: IosAppSystemUiState? = null
    private var originalReaderBrightness: Double? = null
    private var orientationHandler: ((mode: Int) -> Unit)? = null
    private var handoffEnvelope: MobileHandoffEnvelope = IosMobileHandoffStore.load()
    internal var importedFiles by mutableStateOf<List<IosImportedFile>>(loadPersistedImportedFiles())
        private set
    internal var pendingImportBatches by mutableStateOf(loadIosPendingImportBatches(handoffEnvelope))
        private set
    internal var importedFonts by mutableStateOf<List<CustomFontItem>>(loadIosLibrarySnapshot().customFonts)
        private set
    internal var pendingExternalOpen by mutableStateOf(loadIosPendingExternalOpen(handoffEnvelope))
        private set
    internal var pendingFolderScans by mutableStateOf<List<SharedMobileFolderScanResult>>(emptyList())
        private set
    internal var importedCoverPath by mutableStateOf<String?>(null)
        private set

    /** Android-parity unified library grid/list toggle, persisted per device. */
    internal var iosUnifiedLibraryListView by mutableStateOf(loadIosUnifiedLibraryListView())

    /**
     * Shelf surfaces default to the row layout (Android parity) instead of the
     * grid Beta shipped with, while keeping the grid one tap away.
     */
    internal var iosUnifiedShelfListView by mutableStateOf(loadIosUnifiedShelfListView())

    /**
     * Fold geometry reported by the iOS host (`ReaderStatusBarHostController`), driving
     * the Duo-only layout branches. Stays [IosDeviceLayoutSnapshot]'s default on every
     * other device, which maps to [com.aryan.reader.shared.ui.SharedDeviceLayout.None].
     */
    internal var iosDeviceLayout by mutableStateOf(IosDeviceLayoutSnapshot())
        private set

    fun updateIosDeviceLayout(
        foldPresent: Boolean,
        foldActive: Boolean,
        foldLeftFraction: Double,
        foldTopFraction: Double,
        foldWidthFraction: Double,
        foldHeightFraction: Double,
        controlColumnWidthFraction: Float,
        controlColumnTopFraction: Float,
        controlColumnOnTrailing: Boolean,
        isDuoDevice: Boolean,
    ) {
        iosDeviceLayout = IosDeviceLayoutSnapshot(
            foldPresent = foldPresent,
            foldActive = foldActive,
            foldLeftFraction = foldLeftFraction,
            foldTopFraction = foldTopFraction,
            foldWidthFraction = foldWidthFraction,
            foldHeightFraction = foldHeightFraction,
            controlColumnWidthFraction = controlColumnWidthFraction,
            controlColumnTopFraction = controlColumnTopFraction,
            controlColumnOnTrailing = controlColumnOnTrailing,
            isDuoDevice = isDuoDevice,
        )
    }

    internal var localStoreKitState by mutableStateOf(IosLocalStoreKitState())
        private set
    internal var accountState by mutableStateOf(IosAccountState())
        private set
    internal var registeredDevices by mutableStateOf<List<com.aryan.reader.shared.DeviceItem>>(emptyList())
        private set
    internal var isDeviceManagementLoading by mutableStateOf(false)
        private set
    internal var deviceManagementStatus by mutableStateOf<String?>(null)
        private set
    internal var isCloudLocalDataClearLoading by mutableStateOf(false)
        private set
    internal var cloudLocalDataClearStatus by mutableStateOf<String?>(null)
        private set
    internal var isAccountDeletionLoading by mutableStateOf(false)
        private set
    internal var accountDeletionStatus by mutableStateOf<String?>(null)
        private set
    internal var localCloudDataClearEvent by mutableStateOf(0)
        private set
    internal var isDebugBuild by mutableStateOf(false)
        private set
    internal var appLifecycleState by mutableStateOf(IosAppLifecycleState())
        private set
    private var purchaseHandler: ((String) -> Unit)? = null
    private var restorePurchasesHandler: (() -> Unit)? = null
    private var authHandler: ((String) -> Unit)? = null
    private var signOutHandler: (() -> Unit)? = null
    private var liveEntitlementsHandler: ((Boolean, Int, Long, Boolean) -> Unit)? = null
    private var currentDeviceRevokedHandler: (() -> Unit)? = null
    private var cloudSyncHandler: ((String) -> Unit)? = null
    private var cloudUploadHandler: ((String) -> Unit)? = null
    private var deviceManagementRefreshHandler: (() -> Unit)? = null
    private var deviceRevokeHandler: ((String) -> Unit)? = null
    private var deviceReplaceHandler: ((String) -> Unit)? = null
    private var cloudLocalDataClearHandler: (() -> Unit)? = null
    private var accountDeletionHandler: (() -> Unit)? = null
    private var folderFileDeletionHandler: ((String, List<String>) -> Unit)? = null
    private var folderFileReplacementHandler: ((String, String) -> String?)? = null
    private var folderFileAdditionHandler: ((String, String, String) -> String?)? = null
    internal var audiobookPlayHandler: ((String, Double, Double) -> Unit)? = null
    internal var audiobookPauseHandler: (() -> Unit)? = null
    internal var audiobookSpeedAndResumeHandler: ((Float) -> Unit)? = null
    internal var audiobookSeekHandler: ((Double) -> Unit)? = null
    internal var audiobookSpeedHandler: ((Double) -> Unit)? = null
    internal var audiobookSleepTimerHandler: ((Int) -> Unit)? = null
    internal var audiobookCancelSleepHandler: (() -> Unit)? = null
    internal var audiobookStopHandler: (() -> Unit)? = null
    internal var audiobookMetadataHandler: ((String, String, (String, String?, String?, Long) -> Unit) -> Unit)? = null
    private var audiobookPositionPersistenceHandler: ((SharedAudiobookPlaybackState) -> Unit)? = null

    // --- EPUB media overlay (publisher narration) -----------------------------------------------
    //
    // Kotlin owns the sequencing and Swift owns the AVPlayer, mirroring the audiobook split. The
    // audio itself never crosses this boundary as bytes: the resource loader asks Kotlin for a byte
    // range of a zip entry (`mediaOverlayReadEntryRangeHandler`), because the archive is Kotlin's
    // and a whole recording crossing the bridge per request would be absurd.

    internal var mediaOverlayPlayHandler: ((SharedIosMediaOverlayPlaybackSetup) -> Unit)? = null
    internal var mediaOverlayPauseHandler: (() -> Unit)? = null
    internal var mediaOverlayResumeHandler: (() -> Unit)? = null
    internal var mediaOverlayStopHandler: (() -> Unit)? = null
    internal var mediaOverlaySpeedHandler: ((Float) -> Unit)? = null
    internal var mediaOverlayRestartClipHandler: (() -> Unit)? = null
    internal var mediaOverlaySeekToClipHandler: ((Int, Int) -> Unit)? = null
    internal var mediaOverlayReadEntryRangeHandler: ((String, Long, Long) -> NSData?)? = null
    internal var mediaOverlayEntryLengthHandler: ((String) -> Long)? = null

    /**
     * A native playback transition, as Swift reports it.
     *
     * Deliberately *not* a `SharedMediaOverlayPlaybackState`: the clip bounds are not sent, because
     * the engine that owns the plan is the only thing that can answer them, and a bounds value
     * crossing the bridge would be a second copy of the plan that could disagree with it. The engine
     * fills them in from the clips it was handed.
     */
    data class SharedIosMediaOverlayUpdate(
        val spineItemIndex: Int,
        val clipIndex: Int,
        val positionMs: Long,
        val isPlaying: Boolean,
        val isLoading: Boolean,
        val error: String?,
    )

    /**
     * One chapter's narration, as Swift receives it.
     *
     * The clip list arrives whole because `AVPlayer` is told to seek per clip rather than to play a
     * playlist: `AVPlayerItem` has no clipping configuration, so the bound is enforced from Swift's
     * periodic observer and the sequence is Kotlin's. Android gets the same list as one `MediaItem`
     * per clip and lets ExoPlayer do the same job natively.
     */
    class SharedIosMediaOverlayPlaybackSetup(
        val spineItemIndex: Int,
        val bookTitle: String,
        val narrator: String?,
        val startClipIndex: Int,
        val playWhenReady: Boolean,
        val clips: List<SharedMediaOverlayClip>,
    )

    /**
     * The app-level narration engine, so native reports have somewhere to go.
     *
     * Set by the app composable rather than looked up, because there is exactly one engine and it
     * has to be the same instance the arbiter stops — a second lookup would be a second engine, and
     * the one being stopped would not be the one making noise.
     */
    internal var mediaOverlayEngine: IosSharedMediaOverlayPlayback? = null

    /**
     * Publishes a native playback transition into shared state.
     *
     * Ignored when no engine is installed rather than throwing: Swift's callbacks outlive any single
     * composition, so a transition can arrive after the reader that owned the engine has gone.
     */
    fun updateMediaOverlayPlayback(
        spineItemIndex: Int,
        clipIndex: Int,
        positionMs: Double,
        isPlaying: Boolean,
        isLoading: Boolean,
        error: String?,
    ) {
        mediaOverlayEngine?.onNativeUpdate(
            SharedIosMediaOverlayUpdate(
                spineItemIndex = spineItemIndex,
                clipIndex = clipIndex,
                positionMs = positionMs.toLong().coerceAtLeast(0L),
                isPlaying = isPlaying,
                isLoading = isLoading,
                error = error,
            )
        )
    }

    /**
     * The loaded chapter's clips played out.
     *
     * Reported rather than acted on: whether that means "the next narrated chapter" or "the book is
     * done" is `SharedMediaOverlaySession`'s decision, and it is the same one Android makes.
     */
    fun notifyMediaOverlayChapterFinished(spineItemIndex: Int) {
        mediaOverlayEngine?.onNativeChapterFinished(spineItemIndex)
    }

    /** The native player tore itself down; the state must not keep claiming a book is loaded. */
    fun notifyMediaOverlaySessionEnded() {
        mediaOverlayEngine?.onNativeSessionEnded()
    }

    /**
     * Native capture of the process unified log for diagnostics export. Swift owns
     * OSLogStore (not exposed to Kotlin/Native platform libraries); Android parity
     * target is `logcat -d -t 5000`.
     */
    internal var unifiedDiagnosticsProvider: (() -> String?)? = null

    /**
     * Swift-owned "Linked folders" section for the diagnostics export: every
     * stored bookmark re-verified (resolve, scope, root) at export time. The
     * bookmarks live in Swift, so the verdict has to come from there.
     */
    internal var folderDiagnosticsProvider: (() -> String?)? = null
    internal var audiobookPlaybackSnapshot by mutableStateOf(SharedAudiobookPlaybackState())
        private set
    internal var pendingCloudSync by mutableStateOf<IosPendingCloudSync?>(null)
        private set
    internal var cloudSyncStatus by mutableStateOf<String?>(null)
        private set
    /**
     * True while a pull/push pass is in flight, for the drawer's Sync
     * indicator. Driven entirely from the request/complete bridge boundary
     * (both Drive and CloudKit paths funnel through it), so no native change
     * is required. Coalesced/generation-mismatched passes deliberately leave
     * it true: the still-running pass clears it via `completeCloudSync`.
     */
    internal var isCloudSyncing by mutableStateOf(false)
        private set

    internal var latestNativeEvent by mutableStateOf<String?>(null)
        private set

    /**
     * Name of an externally opened file the native side could not copy into the
     * app, or null. Compose turns it into the same banner Android shows from
     * ExternalFileOpenRouter instead of failing silently.
     */
    internal var externalOpenFailureFileName by mutableStateOf<String?>(null)
        private set

    fun reportExternalOpenFailure(fileName: String) {
        externalOpenFailureFileName = fileName.ifBlank { "file" }
        latestNativeEvent = "Could not open the external file: $fileName"
    }

    internal fun consumeExternalOpenFailure() {
        externalOpenFailureFileName = null
    }

    private fun persistHandoff(request: MobileHandoffRequest) {
        handoffEnvelope = MobileHandoffReducer.enqueue(handoffEnvelope, request)
        IosMobileHandoffStore.save(handoffEnvelope)
        refreshPendingHandoffState()
    }

    private fun refreshPendingHandoffState() {
        val next = MobileHandoffReducer.replay(handoffEnvelope)
        pendingExternalOpen = next
            ?.takeIf { it.kind == MobileHandoffRequestKind.EXTERNAL_FILE || it.kind == MobileHandoffRequestKind.TTS_TARGET }
            ?.toIosExternalOpen()
        pendingImportBatches = if (next?.kind == MobileHandoffRequestKind.IMPORT_BATCH) {
            handoffEnvelope.requests
                .asSequence()
                .filter { it.state == MobileHandoffRequestState.PENDING && it.kind == MobileHandoffRequestKind.IMPORT_BATCH }
                .sortedBy { it.createdAtMs }
                .mapNotNull(MobileHandoffRequest::toIosPendingImportBatch)
                .toList()
        } else {
            emptyList()
        }
    }

    private fun consumeHandoff(requestId: String?) {
        val id = requestId?.takeIf { it.isNotBlank() } ?: return
        handoffEnvelope = MobileHandoffReducer.consume(
            envelope = handoffEnvelope,
            requestId = id,
        )
        IosMobileHandoffStore.save(handoffEnvelope)
        refreshPendingHandoffState()
    }

    private fun failHandoff(requestId: String?, message: String) {
        val id = requestId?.takeIf { it.isNotBlank() } ?: return
        handoffEnvelope = MobileHandoffReducer.fail(
            envelope = handoffEnvelope,
            requestId = id,
            message = message,
            nowMs = currentTimestamp(),
        )
        IosMobileHandoffStore.save(handoffEnvelope)
        refreshPendingHandoffState()
    }

    fun updateAudiobookPlaybackState(
        isPlaying: Boolean,
        isLoading: Boolean,
        positionMs: Long,
        durationMs: Long,
        speed: Float,
        sleepTimerRemainingMs: Long,
        error: String?,
    ) {
        audiobookPlaybackSnapshot = audiobookPlaybackSnapshot.copy(
            connected = true,
            isPlaying = isPlaying,
            isLoading = isLoading,
            positionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L),
            speed = speed.takeIf { it > 0f } ?: 1f,
            sleepTimerRemainingMs = sleepTimerRemainingMs.coerceAtLeast(0L),
            error = error,
        )
    }

    internal fun markAudiobookConnected(bookId: String, title: String? = null) {
        audiobookPlaybackSnapshot = audiobookPlaybackSnapshot.copy(
            connected = true,
            bookId = bookId,
            title = title?.takeIf(String::isNotBlank),
            error = null,
        )
    }

    internal fun markAudiobookStopped() {
        audiobookPlaybackSnapshot = audiobookPlaybackSnapshot.copy(
            connected = false,
            bookId = null,
            isPlaying = false,
            isLoading = false,
            sleepTimerRemainingMs = 0L,
            error = null,
        )
    }

    /** Installs the app-state writer used for synchronous stop/expiry flushes. */
    fun setAudiobookPositionPersistenceHandler(
        handler: ((SharedAudiobookPlaybackState) -> Unit)?,
    ) {
        audiobookPositionPersistenceHandler = handler
    }

    /** Flushes the latest native snapshot, then clears the active session. */
    fun notifyAudiobookSessionEnded() {
        audiobookPositionPersistenceHandler?.invoke(audiobookPlaybackSnapshot)
        markAudiobookStopped()
    }

    internal fun persistCurrentAudiobookPosition() {
        audiobookPositionPersistenceHandler?.invoke(audiobookPlaybackSnapshot)
    }

    fun recordImportedFiles(
        fileNames: List<String>,
        filePaths: List<String> = fileNames,
        contentIds: List<String> = emptyList(),
        failedCount: Int = 0,
        wasCancelled: Boolean = false,
        autoOpen: Boolean = true,
        enqueueHandoff: Boolean = true,
    ) {
        if (wasCancelled) {
            if (enqueueHandoff) {
                persistHandoff(
                    MobileHandoffMapper.importBatch(
                        requestId = iosImportBatchRequestId(emptyList(), filePaths, failedCount, autoOpen),
                        files = emptyList(),
                        failedCount = failedCount,
                        wasCancelled = true,
                        autoOpen = autoOpen,
                        message = "Import cancelled",
                    )
                )
            }
            latestNativeEvent = "Import cancelled"
            return
        }

        val imported = fileNames.mapIndexed { index, fileName ->
            IosImportedFile(
                name = fileName,
                path = filePaths.getOrNull(index) ?: fileName,
                contentId = contentIds.getOrNull(index).orEmpty(),
            )
        }
        importedFiles = (imported + importedFiles).distinctBy { it.path }
        persistImportedFiles(importedFiles)
        if (imported.isNotEmpty() || failedCount > 0) {
            if (enqueueHandoff) {
                val message = when {
                    imported.isEmpty() && failedCount > 0 -> "Could not import the selected file(s)"
                    failedCount > 0 -> "Copied ${imported.size} file(s); $failedCount failed"
                    else -> "Selected ${fileNames.size} file(s) from iOS"
                }
                persistHandoff(
                    MobileHandoffMapper.importBatch(
                        requestId = iosImportBatchRequestId(imported, filePaths, failedCount, autoOpen),
                        files = imported.map(IosImportedFile::toMobileHandoffFileIdentity),
                        failedCount = failedCount,
                        autoOpen = autoOpen,
                        message = message,
                        messageIsError = failedCount > 0 && imported.isEmpty(),
                        createdAtMs = currentTimestamp(),
                    )
                )
            }
        }
        latestNativeEvent = when {
            imported.isEmpty() && failedCount > 0 -> "Could not import the selected file(s)"
            failedCount > 0 -> "Copied ${imported.size} file(s); $failedCount failed"
            imported.isEmpty() -> "No files selected"
            else -> "Selected ${fileNames.size} file(s) from iOS"
        }
    }

    internal fun consumeImportBatch() {
        consumeHandoff(pendingImportBatches.firstOrNull()?.requestId)
    }

    fun recordImportedFolder(
        folderName: String,
        fileNames: List<String>,
        filePaths: List<String>,
        contentIds: List<String> = emptyList(),
        relativePaths: List<String> = emptyList(),
        fileSizes: List<String> = emptyList(),
        lastModifiedTimestamps: List<String> = emptyList(),
        scanSucceeded: Boolean = true,
        scanStatusRaw: String = "COMPLETE",
        scanDetail: String = "",
    ) {
        val imported = fileNames.mapIndexed { index, fileName ->
            IosImportedFile(
                name = fileName,
                path = filePaths.getOrNull(index) ?: fileName,
                sourceFolder = folderName,
                contentId = contentIds.getOrNull(index).orEmpty(),
                relativePath = relativePaths.getOrNull(index).orEmpty().ifBlank { fileName },
                fileSize = fileSizes.getOrNull(index)?.toLongOrNull() ?: 0L,
                lastModifiedTimestamp = lastModifiedTimestamps.getOrNull(index)?.toLongOrNull() ?: 0L,
            )
        }
        if (scanSucceeded) {
            importedFiles = (imported + importedFiles.filterNot { it.sourceFolder == folderName }).distinctBy { it.path }
            persistImportedFiles(importedFiles)
        }
        val scannedFiles = imported.map { file ->
            SharedFolderScannedFile(
                name = file.name,
                path = file.path,
                sourceFolder = folderName,
                relativePath = file.relativePath.ifBlank { file.name },
                // Android resolves types through the shared capabilities table (MOBI aliases,
                // xhtml, fb2.zip, ...). iOS must not keep a diverging extension map.
                type = SharedFileCapabilities.fileTypeForName(file.name),
                size = file.fileSize,
                lastModified = file.lastModifiedTimestamp,
            )
        }
        val reportedStatus = parseLocalFolderScanStatus(scanStatusRaw)
        pendingFolderScans = enqueueMobileFolderScan(
            pendingFolderScans,
            SharedMobileFolderScanResult(
                folderName = folderName,
                files = scannedFiles,
                succeeded = scanSucceeded,
                scanStatus = reportedStatus,
                scanDetail = scanDetail,
            ),
        )
        IosDiagnosticLogStore.record(
            LOCAL_FOLDER_SCAN_LOG_TAG,
            "record folder=$folderName succeeded=$scanSucceeded " +
                "status=$reportedStatus files=${imported.size} " +
                "detail=${scanDetail.take(300).replace('\n', ' ')}",
        )
        latestNativeEvent = if (!scanSucceeded) {
            mobileFolderScanFailureMessage(folderName, scanDetail)
        } else if (imported.isEmpty()) {
            "No supported files found in $folderName"
        } else {
            "Imported ${imported.size} file(s) from $folderName"
        }
    }

    fun availableImportedFolderName(
        preferredName: String,
        existingNames: List<String>,
    ): String = availableMobileFolderName(preferredName, existingNames)

    /**
     * Folders the library should ask the user to re-link, given the folder
     * names Swift still has a usable bookmark for.
     *
     * iOS keeps the access grant in Swift (a security-scoped bookmark), so a
     * folder that has none can never be scanned or read in place. Counting the
     * links here keeps the decision next to the book state that actually
     * depends on it: a folder whose books are still served by an app-managed
     * copy is not "broken" and must not be reported as such.
     */
    fun foldersNeedingRelink(linkedFolderNames: List<String>): List<String> {
        val linked = linkedFolderNames.toSet()
        val snapshot = loadIosLibrarySnapshot()
        return snapshot.syncedFolders
            .map { folder -> folder.name }
            .distinct()
            .filter { folderName ->
                mobileFolderNeedsRelink(
                    isLinked = folderName in linked,
                    bookPaths = snapshot.books
                        .filter { book -> book.sourceFolder == folderName }
                        .map { book -> book.path },
                    isReadable = { path -> path.isIosReadableBookPath() },
                )
            }
    }

    fun recordImportedFonts(
        fileNames: List<String>,
        filePaths: List<String> = fileNames,
        wasCancelled: Boolean = false,
    ) {
        if (wasCancelled) {
            latestNativeEvent = "Font import cancelled"
            return
        }
        val imported = fileNames.mapIndexedNotNull { index, fileName ->
            val path = filePaths.getOrNull(index) ?: return@mapIndexedNotNull null
            if (!SharedFontFiles.isSupportedFileName(fileName)) return@mapIndexedNotNull null
            CustomFontItem(
                id = "ios-font-${path.hashCode()}",
                displayName = fileName.substringBeforeLast('.').ifBlank { fileName },
                fileName = fileName,
                fileExtension = SharedFontFiles.extensionOf(fileName),
                path = path,
                timestamp = currentTimestamp()
            )
        }
        if (imported.isEmpty()) {
            latestNativeEvent = "No supported font files selected"
            return
        }
        importedFonts = (imported + importedFonts).distinctBy { it.path }
        latestNativeEvent = "Imported ${imported.size} font(s)"
    }

    fun deleteImportedFont(path: String) {
        runCatching { NSFileManager.defaultManager.removeItemAtPath(path, error = null) }
        importedFonts = importedFonts.filterNot { it.path == path }
        latestNativeEvent = "Removed imported font"
    }

    fun recordNativeEvent(message: String) {
        latestNativeEvent = message
        IosDiagnosticLogStore.record("ReaderIosNative", message)
    }

    /**
     * Swift-side folder-scan pipeline logs with the shared [LOCAL_FOLDER_SCAN_LOG_TAG]
     * so the native copy/swap stages appear in the exported diagnostics next to
     * the Kotlin record/consume lines. Single-line messages only; the caller
     * keeps dynamic values compact.
     */
    fun logFolderScanDiagnostic(message: String) {
        IosDiagnosticLogStore.record(LOCAL_FOLDER_SCAN_LOG_TAG, message.replace('\n', ' '))
    }

    fun externalFileBehavior(): String = loadIosLibrarySnapshot().externalFileBehavior

    fun shouldAddExternalFileToLibrary(): Boolean = mobileExternalOpenAction(externalFileBehavior()) == MobileExternalOpenAction.OPEN_LIBRARY_COPY

    fun usesStrictFileFilter(): Boolean = loadIosLibrarySnapshot().useStrictFileFilter

    fun readableFileExtensions(): List<String> {
        return SharedFileCapabilities.all
            .filter { it.surfaceFor(ReaderPlatform.IOS) != null }
            .flatMap { it.extensions }
            .distinct()
            .sorted()
    }

    /** Font extensions the picker may offer; mirrors Android's MIME filter. */
    fun supportedFontExtensions(): List<String> = SharedFontFiles.supportedExtensions.sorted()

    fun importedFilePathsMissingContentId(): List<String> {
        return importedFiles.filter { it.contentId.isBlank() }.map { it.path }
    }

    fun backfillImportedContentIds(filePaths: List<String>, contentIds: List<String>) {
        val identities = filePaths.mapIndexedNotNull { index, path ->
            contentIds.getOrNull(index)?.takeIf { it.isNotBlank() }?.let { path to it }
        }.toMap()
        if (identities.isEmpty()) return
        importedFiles = importedFiles.map { file ->
            identities[file.path]?.let { file.copy(contentId = it) } ?: file
        }
        persistImportedFiles(importedFiles)
    }

    fun openExternalFile(
        fileName: String,
        filePath: String,
        contentId: String,
        addToLibrary: Boolean,
        requestId: String? = null,
    ) {
        if (fileName.isBlank() || filePath.isBlank()) return
        val behavior = normalizedExternalFileBehavior(externalFileBehavior())
        if (addToLibrary) {
            recordImportedFiles(
                listOf(fileName),
                listOf(filePath),
                listOf(contentId),
                enqueueHandoff = false,
            )
        }
        val file = MobileHandoffFileIdentity(
            name = fileName,
            path = filePath,
            contentId = contentId,
        )
        persistHandoff(
            MobileHandoffMapper.externalFile(
                requestId = requestId?.takeIf { it.isNotBlank() }
                    ?: iosExternalRequestId(file, addToLibrary),
                file = file,
                openMode = if (addToLibrary) MobileHandoffOpenMode.LIBRARY_COPY else MobileHandoffOpenMode.TEMPORARY,
                cleanupPolicy = if (addToLibrary) {
                    MobileHandoffCleanupPolicy.KEEP
                } else {
                    MobileHandoffCleanupPolicy.DELETE_ON_FAILURE
                },
                autoOpen = true,
                createdAtMs = currentTimestamp(),
            ).copy(metadata = mapOf("behavior" to behavior))
        )
    }

    fun recordImportedCover(filePath: String?) {
        importedCoverPath = filePath?.takeIf { it.isNotBlank() }
        latestNativeEvent = if (importedCoverPath == null) "Cover selection cancelled" else "Selected cover image"
    }

    internal fun consumeImportedCover() {
        importedCoverPath = null
    }

    internal fun consumeExternalOpen(requestId: String? = null) {
        consumeHandoff(requestId ?: pendingExternalOpen?.requestId)
    }

    internal fun failExternalOpen(message: String) {
        val requestId = pendingExternalOpen?.requestId
        val request = requestId?.let { id ->
            handoffEnvelope.requests.firstOrNull { it.requestId == id }
        }
        if (request?.openMode == MobileHandoffOpenMode.TEMPORARY) {
            deleteIosExternalRequestDirectory(
                requestId = request.requestId,
                filePath = request.files.firstOrNull()?.path,
            )
        }
        failHandoff(requestId, message)
    }

    /** Native notification/Now Playing adapters can enqueue this before Compose starts. */
    fun openTtsTarget(
        bookId: String,
        sourceCfi: String? = null,
        startOffset: Int? = null,
        chapterIndex: Int? = null,
        pageIndex: Int? = null,
        requestId: String? = null,
    ) {
        val target = MobileHandoffTtsTarget(
            bookId = bookId,
            sourceCfi = sourceCfi,
            startOffset = startOffset,
            chapterIndex = chapterIndex,
            pageIndex = pageIndex,
        )
        persistHandoff(
            MobileHandoffMapper.ttsTarget(
                requestId = requestId?.takeIf { it.isNotBlank() }
                    ?: MobileHandoffMapper.stableTtsRequestId(target),
                target = target,
                createdAtMs = currentTimestamp(),
            )
        )
    }

    internal fun consumeFolderScan() {
        pendingFolderScans = pendingFolderScans.drop(1)
    }

    fun removeImportedFiles(filePaths: List<String>) {
        if (filePaths.isEmpty()) return
        val importsRoot = iosImportsDirectoryPath()?.canonicalIosFilePath()
        filePaths.forEach { path ->
            val canonicalPath = path.canonicalIosFilePath()
            if (importsRoot != null && canonicalPath.startsWith("$importsRoot/")) {
                runCatching {
                    NSFileManager.defaultManager.removeItemAtPath(canonicalPath, error = null)
                }
            }
        }
        importedFiles = importedFiles.filterNot { it.path in filePaths }
        persistImportedFiles(importedFiles)
        latestNativeEvent = "Removed ${filePaths.size} file(s) from iOS library"
    }

    /**
     * Deletes every local artifact that belongs to a book that is going away.
     *
     * Android parity: `RecentFilesRepository.deleteFilePermanently` runs
     * `bookImporter.deleteBookByUriString` and then
     * `cleanupLocalBookArtifacts`, which drops the cached cover, all six PDF
     * sidecar files, the PDF text cache and the pagination cache. iOS only
     * dropped the library row, so the bytes under `Imports/`, the cover under
     * `Covers/` and the `PdfSidecars/` file all survived a delete. That is not
     * cosmetic: a later re-import of the same file resolves to the same
     * content-hash id and silently re-adopts the orphan, so the book the user
     * deleted on device A quietly comes back on device B.
     *
     * Only paths inside `Imports/` are removed. Books can still reference a file
     * under `Documents/` (older installs, external files the user owns), and
     * deleting those would destroy a file the app does not own. Skipped paths
     * are reported in the log rather than silently orphaned.
     */
    fun purgeDeletedBookArtifacts(
        bookIds: List<String>,
        bookPaths: List<String>,
        coverPaths: List<String>,
        notifyNativeEvent: Boolean = false,
    ): Int {
        if (bookIds.isEmpty() && bookPaths.isEmpty() && coverPaths.isEmpty()) return 0
        val importsRoot = iosImportsDirectoryPath()?.canonicalIosFilePath()
        val coversRoot = iosCoversDirectoryPath()?.canonicalIosFilePath()
        var removedFiles = 0
        val skipped = mutableListOf<String>()

        bookPaths.forEach { path ->
            val canonicalPath = path.canonicalIosFilePath()
            if (importsRoot != null && canonicalPath.startsWith("$importsRoot/")) {
                if (NSFileManager.defaultManager.fileExistsAtPath(canonicalPath)) {
                    val ok = runCatching {
                        NSFileManager.defaultManager.removeItemAtPath(canonicalPath, error = null)
                    }.isSuccess
                    if (ok) removedFiles++
                }
            } else {
                skipped += canonicalPath
            }
        }

        coverPaths.forEach { path ->
            val canonicalPath = path.canonicalIosFilePath()
            if (coversRoot != null && canonicalPath.startsWith("$coversRoot/")) {
                runCatching {
                    NSFileManager.defaultManager.removeItemAtPath(canonicalPath, error = null)
                }
            }
        }

        bookIds.forEach { bookId ->
            IosPdfCloudSidecarStore.delete(bookId)
            NSUserDefaults.standardUserDefaults.removeObjectForKey(
                IosPdfReaderSidecarTimestampDefaultsPrefix + bookId.normalizedId(),
            )
        }

        if (bookPaths.isNotEmpty()) {
            importedFiles = importedFiles.filterNot { it.path in bookPaths }
            persistImportedFiles(importedFiles)
        }

        IosDiagnosticLogStore.record(
            "CloudKitSync",
            "delete_purge ids=${bookIds.joinToString(",")} files=$removedFiles " +
                "covers=${coverPaths.size} sidecars=${bookIds.size}" +
                if (skipped.isEmpty()) "" else " skippedOutsideImports=${skipped.size}",
        )
        if (notifyNativeEvent) {
            latestNativeEvent = "Removed ${bookIds.size} book(s) from iOS library"
        }
        return removedFiles
    }

    fun setFolderFileDeletionHandler(handler: (String, List<String>) -> Unit) {
        folderFileDeletionHandler = handler
    }

    /**
     * Per-folder `lastScanTime` snapshot published by the screen so the bridge
     * can answer the foreground-rescan question without owning `state`.
     */
    internal var folderScanWatermarks: Map<String, Long> = emptyMap()

    /**
     * Whether a lifecycle-triggered refresh is worth running right now.
     *
     * `scenePhase == .active` fires on every app switch and notification
     * dismissal, not just on a cold start, so scanning unconditionally made a
     * directory walk the app's dominant foreground cost. The watermark is per
     * folder so one recently-scanned folder does not hold up the rest.
     *
     * The bridge does not own `state`, so the caller publishes the watermarks
     * via [publishFolderScanWatermarks] whenever the screen state changes.
     */
    fun shouldRescanFoldersOnForeground(): Boolean =
        shouldRescanFoldersOnForeground(currentTimestamp())

    fun shouldRescanFoldersOnForeground(nowMillis: Long): Boolean {
        val watermarks = folderScanWatermarks
        if (watermarks.isEmpty()) return false
        val due = watermarks.filter { (_, lastScanTime) ->
            LocalFolderRescanPolicy.shouldScanOnForeground(
                lastScanTimeMillis = lastScanTime,
                nowMillis = nowMillis,
            )
        }
        if (due.isEmpty()) {
            val soonest = watermarks.values.minOf { lastScanTime ->
                LocalFolderRescanPolicy.remainingCooldownMillis(lastScanTime, nowMillis)
            }
            IosDiagnosticLogStore.record(
                LOCAL_FOLDER_SCAN_LOG_TAG,
                "foreground.skipped folders=${watermarks.size} cooldownRemainingMs=$soonest",
            )
            return false
        }
        IosDiagnosticLogStore.record(
            LOCAL_FOLDER_SCAN_LOG_TAG,
            "foreground.scan folders=${due.size} of ${watermarks.size}",
        )
        return true
    }

    fun publishFolderScanWatermarks(folders: Map<String, Long>) {
        folderScanWatermarks = folders
    }

    fun setFolderFileReplacementHandler(handler: (String, String) -> String?) {
        folderFileReplacementHandler = handler
    }

    fun setFolderFileAdditionHandler(handler: (folderName: String, sourcePath: String, fileName: String) -> String?) {
        folderFileAdditionHandler = handler
    }

    /**
     * Installs the native bookmark lookup that turns a `ios-folder-book://`
     * ref into a real path. Swift owns the bookmarks, so it has to supply this;
     * without it a linked-folder ref can never be resolved and every such book
     * reads as unavailable.
     */
    fun setFolderBookmarkResolver(handler: ((String) -> String?)?) {
        IosFolderBookScope.install(
            handler?.let { resolve -> IosFolderBookmarkResolver { folderName -> resolve(folderName) } }
                ?: IosFolderBookmarkResolver { null }
        )
    }

    /**
     * Installs the Swift-owned scope driver that holds the bookmark-resolved
     * `NSURL` across an acquire/release pair. Android needs nothing here (its
     * SAF grant is process-wide); iOS needs it for every byte read through a
     * File Provider or sandboxed location. Without it, a path resolved by
     * [setFolderBookmarkResolver] is dead by the time the caller reads.
     *
     * Split into two setters (rather than one two-closure method) to match
     * the existing single-closure handler pattern Swift already uses.
     */
    fun setFolderScopeAcquireHandler(handler: ((String) -> String?)?) {
        val release = currentScopeReleaseHandler
        installScopeDriver(acquire = handler, release = release)
    }

    fun setFolderScopeReleaseHandler(handler: ((String) -> Unit)?) {
        val acquire = currentScopeAcquireHandler
        installScopeDriver(acquire = acquire, release = handler)
    }

    private var currentScopeAcquireHandler: ((String) -> String?)? = null
    private var currentScopeReleaseHandler: ((String) -> Unit)? = null

    private fun installScopeDriver(
        acquire: ((String) -> String?)?,
        release: ((String) -> Unit)?,
    ) {
        currentScopeAcquireHandler = acquire
        currentScopeReleaseHandler = release
        if (acquire == null || release == null) {
            IosFolderBookScope.installDriver(null)
            return
        }
        IosFolderBookScope.installDriver(
            object : IosFolderScopeDriver {
                override fun acquire(folderName: String): String? = acquire(folderName)
                override fun release(folderName: String) = release(folderName)
            }
        )
    }

    internal fun addFolderManagedFile(folderName: String, sourcePath: String, fileName: String): String? {
        return folderFileAdditionHandler?.invoke(folderName, sourcePath, fileName)
    }

    fun setUnifiedDiagnosticsProvider(handler: (() -> String?)?) {
        unifiedDiagnosticsProvider = handler
    }

    fun setFolderDiagnosticsProvider(handler: (() -> String?)?) {
        folderDiagnosticsProvider = handler
    }

    fun setAudiobookPlayHandler(handler: (filePath: String, positionMs: Double, speed: Double) -> Unit) {
        audiobookPlayHandler = handler
    }

    fun setAudiobookPauseHandler(handler: () -> Unit) {
        audiobookPauseHandler = handler
    }

    fun setAudiobookSpeedAndResumeHandler(handler: (speed: Float) -> Unit) {
        audiobookSpeedAndResumeHandler = handler
    }

    fun setAudiobookSeekHandler(handler: (positionMs: Double) -> Unit) {
        audiobookSeekHandler = handler
    }

    fun setAudiobookSpeedHandler(handler: (speed: Double) -> Unit) {
        audiobookSpeedHandler = handler
    }

    fun setAudiobookSleepTimerHandler(handler: (minutes: Int) -> Unit) {
        audiobookSleepTimerHandler = handler
    }

    fun setAudiobookCancelSleepHandler(handler: () -> Unit) {
        audiobookCancelSleepHandler = handler
    }

    fun setAudiobookStopHandler(handler: () -> Unit) {
        audiobookStopHandler = handler
    }

    fun setAudiobookMetadataHandler(
        handler: (filePath: String, fallbackTitle: String, completion: (title: String, author: String?, album: String?, durationMs: Long) -> Unit) -> Unit,
    ) {
        audiobookMetadataHandler = handler
    }

    // --- EPUB media overlay bridge ---------------------------------------------------------------

    fun setMediaOverlayPlayHandler(handler: (SharedIosMediaOverlayPlaybackSetup) -> Unit) {
        mediaOverlayPlayHandler = handler
    }

    fun setMediaOverlayPauseHandler(handler: () -> Unit) {
        mediaOverlayPauseHandler = handler
    }

    fun setMediaOverlayResumeHandler(handler: () -> Unit) {
        mediaOverlayResumeHandler = handler
    }

    fun setMediaOverlayStopHandler(handler: () -> Unit) {
        mediaOverlayStopHandler = handler
    }

    fun setMediaOverlaySpeedHandler(handler: (speed: Float) -> Unit) {
        mediaOverlaySpeedHandler = handler
    }

    fun setMediaOverlayRestartClipHandler(handler: () -> Unit) {
        mediaOverlayRestartClipHandler = handler
    }

    fun setMediaOverlaySeekToClipHandler(handler: (spineItemIndex: Int, clipIndex: Int) -> Unit) {
        mediaOverlaySeekToClipHandler = handler
    }

    /**
     * Installs the archive byte-range service the native resource loader asks for.
     *
     * Called by the narration engine when a reader attaches its archive, and deliberately *not* by
     * Swift: the reader screen owns which book is open, so the source follows the book rather than
     * the host process. Swift reaches it back through [mediaOverlayReadEntry] and
     * [mediaOverlayEntryLength].
     *
     * Reinstalled on every attach rather than registered once, because the callbacks close over the
     * engine's current archive — there is then no handler to unregister and nothing to leak, and a
     * detached engine answers with a null range rather than with stale bytes.
     *
     * Callbacks rather than a handed-over archive because the bytes are Kotlin's: an
     * `IosZipEpubArchive` holds the zip in memory, and giving Swift the whole of it would defeat the
     * reason the recording is never extracted to disk. One range at a time is what AVFoundation
     * asks for, in uncompressed coordinates because a clip's `clipBegin` is an offset into decoded
     * audio.
     */
    internal fun setMediaOverlayAudioSource(
        readEntryRange: (entryPath: String, offset: Long, length: Long) -> NSData?,
        entryLength: (entryPath: String) -> Long,
    ) {
        mediaOverlayReadEntryRangeHandler = readEntryRange
        mediaOverlayEntryLengthHandler = entryLength
    }

    /**
     * Reads a byte range of one archive entry for the native resource loader.
     *
     * Null when no archive is attached, which the loader reports as a missing file — the honest
     * answer for a reader screen that has gone away mid-playback. This is also what detaching is:
     * the engine keeps its callbacks installed and simply has nothing behind them, so there is no
     * window in which a loader could still be answered for a book the reader no longer shows.
     */
    fun mediaOverlayReadEntry(entryPath: String, offset: Double, length: Long): NSData? =
        mediaOverlayReadEntryRangeHandler?.invoke(entryPath, offset.toLong(), length)

    /** An entry's uncompressed length, which AVFoundation requires before it can seek. */
    fun mediaOverlayEntryLength(entryPath: String): Double =
        (mediaOverlayEntryLengthHandler?.invoke(entryPath) ?: 0L).toDouble()

    internal fun replaceFolderManagedFile(folderName: String, managedPath: String): IosFolderReplacement? {
        val fields = folderFileReplacementHandler?.invoke(folderName, managedPath)
            ?.split('\t') ?: return null
        val fileSize = fields.getOrNull(0)?.toLongOrNull() ?: return null
        val modifiedAt = fields.getOrNull(1)?.toLongOrNull() ?: return null
        importedFiles = importedFiles.map { file ->
            if (file.path == managedPath) {
                file.copy(fileSize = fileSize, lastModifiedTimestamp = modifiedAt)
            } else {
                file
            }
        }
        persistImportedFiles(importedFiles)
        return IosFolderReplacement(fileSize = fileSize, lastModifiedTimestamp = modifiedAt)
    }

    fun removeFolderManagedFiles(folderName: String, filePaths: List<String>) {
        if (folderName.isBlank() || filePaths.isEmpty()) return
        folderFileDeletionHandler?.invoke(folderName, filePaths)
        importedFiles = importedFiles.filterNot { it.path in filePaths }
        persistImportedFiles(importedFiles)
        latestNativeEvent = "Deleted ${filePaths.size} file(s) from $folderName"
    }

    fun shareFile(path: String): Boolean {
        if (path.isBlank() || !NSFileManager.defaultManager.fileExistsAtPath(path)) return false
        println("[$PDF_SHARE_SAVE_TRACE_TAG] library shareFile fileSize=${iosTransferFileSizeBytes(path)} path=$path")
        return presentIosFileTransfer(
            NSURL.fileURLWithPath(path),
            iosFileTransferPresentation(IosFileTransferIntent.USER_SHARE),
        )
    }

    /**
     * Exports an app-owned file through Files, matching Android's
     * CreateDocument flow. This is intentionally separate from shareFile:
     * the document picker owns the destination selection while the share
     * sheet offers another app a transient copy.
     */
    fun exportFile(path: String): Boolean {
        if (path.isBlank() || !NSFileManager.defaultManager.fileExistsAtPath(path)) return false
        return presentIosFileTransfer(
            NSURL.fileURLWithPath(path),
            iosFileTransferPresentation(IosFileTransferIntent.LIBRARY_EXPORT),
        )
    }

    fun exportAnnotations(book: BookItem, format: AnnotationExportFormat): Boolean {
        val document = when (book.type) {
            FileType.PDF -> AnnotationExportFormatter.fromPdfAnnotations(
                // Shared benchmark (SharedFormatters.cardTitle): honor the PDF
                // filename toggle and blank-title fallback like Android.
                bookTitle = book.cardTitle(
                    usePdfFileNameAsDisplayName = loadIosLibrarySnapshot().usePdfFileNameAsDisplayName
                ),
                annotations = loadPersistedIosPdfReaderState(book)?.annotations.orEmpty(),
            )
            else -> AnnotationExportFormatter.fromEpubBook(book)
        }
        if (!document.hasAnnotations) return false
        val fileName = AnnotationExportFormatter.suggestedFileName(document.bookTitle, format)
        val path = NSTemporaryDirectory() + fileName
        if (!writeIosUtf8File(path, AnnotationExportFormatter.render(document, format))) return false
        return presentIosFileTransfer(
            NSURL.fileURLWithPath(path),
            iosFileTransferPresentation(IosFileTransferIntent.ANNOTATION_EXPORT),
        )
    }

    /**
     * Shares the bounded, app-owned iOS diagnostic stream. Android can dump
     * logcat; iOS cannot safely read the system log, so this export contains
     * recent reader/native events collected in-process.
     *
     * Two sections exist specifically for linked-folder regressions: the app
     * build/OS line ties the file to one TestFlight build, and "Linked
     * folders" re-verifies every bookmark (resolve, scope, root) at export
     * time so one user-triggered share separates a broken link from a broken
     * read.
     */
    fun exportDiagnosticLogs(): Boolean {
        val entries = IosDiagnosticLogStore.snapshot()
        val unifiedEntries = IosDiagnosticLogStore.unifiedLogSnapshot(unifiedDiagnosticsProvider)
        val folderEntries = folderDiagnosticsProvider?.invoke()?.trim().orEmpty()
        val content = buildString {
            appendLine("Episteme iOS diagnostics")
            appendLine("Generated at: ${currentTimestamp()}")
            appendLine("Build: ${iosDiagnosticsBuildDescription()}")
            appendLine("Entries: ${entries.size}")
            appendLine()
            if (entries.isEmpty()) {
                appendLine("No in-process diagnostic events have been collected yet.")
            } else {
                entries.forEach(::appendLine)
            }
            appendLine()
            appendLine("=== Linked folders ===")
            if (folderEntries.isEmpty()) {
                appendLine("No linked-folder diagnostics available.")
            } else {
                folderEntries.lineSequence().forEach(::appendLine)
            }
            appendLine()
            appendLine("=== Unified log (last 24h, process scope) ===")
            if (unifiedEntries.isEmpty()) {
                appendLine("Unified log capture unavailable or empty.")
            } else {
                unifiedEntries.forEach(::appendLine)
            }
        }
        val path = NSTemporaryDirectory() + "episteme-diagnostics-${currentTimestamp()}.txt"
        if (!writeIosUtf8File(path, content)) {
            recordNativeEvent("Diagnostic log export failed: could not write temporary file")
            return false
        }
        recordNativeEvent(
            "Diagnostic log export prepared entries=${entries.size} unifiedEntries=${unifiedEntries.size}",
        )
        return presentIosFileTransfer(
            NSURL.fileURLWithPath(path),
            iosFileTransferPresentation(IosFileTransferIntent.DIAGNOSTIC_EXPORT),
        )
    }

    private fun iosDiagnosticsBuildDescription(): String {
        val version = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String)
            ?.takeIf(String::isNotBlank)
            ?: "unknown"
        val build = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion") as? String)
            ?.takeIf(String::isNotBlank)
            ?: "unknown"
        val device = UIDevice.currentDevice
        return "app=$version($build) system=${device.systemName} ${device.systemVersion} model=${device.model}"
    }

    fun setKeepScreenOn(enabled: Boolean) {
        readerSystemEffects.setKeepScreenOn(enabled)
    }

    fun updateAppActive(active: Boolean) {
        appLifecycleState = IosAppLifecycleState(
            isActive = active,
            eventId = appLifecycleState.eventId + 1,
        )
    }

    fun setReaderBrightness(brightness: Float?) {
        if (originalReaderBrightness == null) {
            originalReaderBrightness = readerSystemEffects.brightness
        }
        readerSystemEffects.setBrightness(
            brightness?.toDouble() ?: originalReaderBrightness ?: readerSystemEffects.brightness
        )
    }

    fun restoreReaderBrightness() {
        originalReaderBrightness?.let(readerSystemEffects::setBrightness)
        originalReaderBrightness = null
    }

    internal fun performPdfNativeAction(
        book: BookItem,
        action: SharedMobilePdfNativeAction,
    ): Boolean = pdfNativeActionPresenter.perform(book, action)

    fun setOrientationHandler(handler: (mode: Int) -> Unit) {
        orientationHandler = handler
    }

    fun applyReaderOrientation(mode: ReaderScreenOrientationMode) {
        orientationHandler?.invoke(mode.ordinal)
    }

    fun setSystemUiHandler(handler: (statusHidden: Boolean, navigationHidden: Boolean, lightContent: Boolean, backgroundArgb: Long) -> Unit) {
        systemUiHandler = handler
        val readerState = latestSystemUiState
        if (readerState != null) {
            handler(readerState.statusHidden, readerState.navigationHidden, readerState.lightContent, readerState.backgroundArgb)
        } else if (latestAppSystemUiState != null) {
            emitAppSystemUi()
        }
    }

    /**
     * Reader screens drive the system bars while they own them, matching
     * Android's reader behavior of syncing bar visibility and icon appearance
     * to the reading theme.
     */
    fun updateReaderSystemUi(
        statusHidden: Boolean,
        navigationHidden: Boolean,
        lightContent: Boolean,
        backgroundArgb: Long
    ) {
        latestSystemUiState = IosSystemUiState(statusHidden, navigationHidden, lightContent, backgroundArgb)
        systemUiHandler?.invoke(statusHidden, navigationHidden, lightContent, backgroundArgb)
    }

    /**
     * Publishes the app-level default system bar appearance derived from the
     * app theme, mirroring Android where AppTheme paints the window background
     * beneath edge-to-edge bars and the bar icons contrast with it.
     */
    fun setAppSystemUi(darkTheme: Boolean, backgroundArgb: Long) {
        latestAppSystemUiState = IosAppSystemUiState(darkTheme, backgroundArgb)
        if (latestSystemUiState == null) {
            emitAppSystemUi()
        }
    }

    /**
     * Restores the published app default after a reader stops owning the
     * system bars, so home and library always return to the app theme's
     * appearance instead of a stale reader state.
     */
    fun releaseReaderSystemUi() {
        latestSystemUiState = null
        if (latestAppSystemUiState != null) {
            emitAppSystemUi()
        } else {
            systemUiHandler?.invoke(false, false, false, 0L)
        }
    }

    private fun emitAppSystemUi() {
        val appState = latestAppSystemUiState ?: return
        systemUiHandler?.invoke(false, false, appState.darkTheme, appState.backgroundArgb)
    }

    fun setLocalStoreKitHandlers(
        purchase: (String) -> Unit,
        restore: () -> Unit,
    ) {
        purchaseHandler = purchase
        restorePurchasesHandler = restore
    }

    fun requestLocalStoreKitPurchase(productId: String) {
        purchaseHandler?.invoke(productId)
    }

    fun requestLocalStoreKitRestore() {
        restorePurchasesHandler?.invoke()
    }

    fun updateLocalStoreKitState(
        available: Boolean,
        entitlementsLoaded: Boolean,
        proUnlocked: Boolean,
        credits: Int,
        proPrice: String?,
        proOriginalPrice: String? = null,
        credits100Price: String?,
        credits300Price: String?,
        credits750Price: String?,
        credits100Name: String? = null,
        credits300Name: String? = null,
        credits750Name: String? = null,
        credits100Description: String? = null,
        credits300Description: String? = null,
        credits750Description: String? = null,
        topupPrices: Map<String, String> = emptyMap(),
        topupNames: Map<String, String> = emptyMap(),
        topupDescriptions: Map<String, String> = emptyMap(),
        walletMicros: Long = 0L,
        walletMigrated: Boolean = false,
        isVerifying: Boolean = false,
        hasAccountConflict: Boolean = false,
        status: String?,
    ) {
        localStoreKitState = IosLocalStoreKitState(
            available = available,
            entitlementsLoaded = entitlementsLoaded,
            proUnlocked = proUnlocked,
            credits = credits.coerceAtLeast(0),
            proPrice = proPrice,
            proOriginalPrice = proOriginalPrice,
            creditPrices = mapOf(
                IosStoreKitProductIds.CREDITS_100 to credits100Price,
                IosStoreKitProductIds.CREDITS_300 to credits300Price,
                IosStoreKitProductIds.CREDITS_750 to credits750Price,
            ).filterValues { it != null }.mapValues { it.value!! },
            creditNames = mapOf(
                IosStoreKitProductIds.CREDITS_100 to credits100Name,
                IosStoreKitProductIds.CREDITS_300 to credits300Name,
                IosStoreKitProductIds.CREDITS_750 to credits750Name,
            ).filterValues { it != null }.mapValues { it.value!! },
            creditDescriptions = mapOf(
                IosStoreKitProductIds.CREDITS_100 to credits100Description,
                IosStoreKitProductIds.CREDITS_300 to credits300Description,
                IosStoreKitProductIds.CREDITS_750 to credits750Description,
            ).filterValues { it != null }.mapValues { it.value!! },
            topupPrices = topupPrices,
            topupNames = topupNames,
            topupDescriptions = topupDescriptions,
            walletMicros = walletMicros,
            walletMigrated = walletMigrated,
            isVerifying = isVerifying,
            hasAccountConflict = hasAccountConflict,
            status = status,
        )
        status?.let { IosDiagnosticLogStore.record("StoreKit", it) }
    }

    fun setAuthHandlers(
        authenticate: (String) -> Unit,
        signOut: () -> Unit,
    ) {
        authHandler = authenticate
        signOutHandler = signOut
    }

    /**
     * Android parity (`MainViewModel.listenToUserProfile`): the native account
     * controller installs a live Firestore profile listener and pushes every
     * snapshot through this handler so a Pro downgrade or credit change is
     * reflected while the app is open — not only at sign-in/purchase.
     */
    fun setLiveEntitlementsHandler(handler: ((isPro: Boolean, credits: Int, walletMicros: Long, walletMigrated: Boolean) -> Unit)?) {
        liveEntitlementsHandler = handler
    }

    /**
     * Android parity (`FirestoreRepository.verifyDeviceForProUser` → Revoked):
     * called when the live device-status listener notices this installation
     * was revoked remotely. The shared side disables sync durably (the flag is
     * also persisted via the isSyncEnabled effect) and surfaces the same
     * "device removed" banner Android shows.
     */
    fun setCurrentDeviceRevokedHandler(handler: (() -> Unit)?) {
        currentDeviceRevokedHandler = handler
    }

    /** Pushes a live entitlement snapshot from the Firestore profile listener. */
    fun updateLiveAccountEntitlements(isPro: Boolean, credits: Int, walletMicros: Long = 0L, walletMigrated: Boolean = false) {
        liveEntitlementsHandler?.invoke(isPro, credits, walletMicros, walletMigrated)
    }

    /** Notifies the shared app that this installation was revoked remotely. */
    fun notifyCurrentDeviceRevoked() {
        currentDeviceRevokedHandler?.invoke()
    }

    fun requestAuthentication(provider: String) {
        authHandler?.invoke(provider)
    }

    fun requestSignOut() {
        signOutHandler?.invoke()
    }

    /**
     * Native account-owned device management keeps Firebase out of the shared
     * settings UI. The handler refreshes the active device list, while this
     * bridge owns observable loading/status state for Compose.
     */
    fun setDeviceManagementHandlers(
        refresh: () -> Unit,
        revoke: (String) -> Unit,
    ) {
        deviceManagementRefreshHandler = refresh
        deviceRevokeHandler = revoke
    }

    /**
     * Android parity: [MainViewModel.replaceDevice] removes the selected old
     * device and registers this device in its place, showing a replacing
     * spinner and clearing the limit on success. iOS revoke previously refused
     * the active device and never cleared a limit; the replace handler routes
     * the blocking overlay's Remove through revoke-old + keep-current, which
     * frees the slot the same way because this device is already registered.
     */
    fun setDeviceReplaceHandler(handler: (String) -> Unit) {
        deviceReplaceHandler = handler
    }

    fun requestDeviceReplace(deviceId: String) {
        if (deviceId.isBlank()) return
        isDeviceManagementLoading = true
        deviceManagementStatus = null
        (deviceReplaceHandler ?: deviceRevokeHandler)?.invoke(deviceId)
            ?: run {
                isDeviceManagementLoading = false
                deviceManagementStatus = "device_unavailable"
            }
    }

    fun requestDeviceManagement() {
        isDeviceManagementLoading = true
        deviceManagementStatus = null
        deviceManagementRefreshHandler?.invoke()
            ?: run {
                isDeviceManagementLoading = false
                deviceManagementStatus = "device_unavailable"
            }
    }

    fun requestDeviceRevoke(deviceId: String) {
        if (deviceId.isBlank()) return
        isDeviceManagementLoading = true
        deviceManagementStatus = null
        deviceRevokeHandler?.invoke(deviceId)
            ?: run {
                isDeviceManagementLoading = false
                deviceManagementStatus = "device_unavailable"
            }
    }

    fun updateRegisteredDevices(
        deviceIds: List<String>,
        deviceNames: List<String>,
        lastSeenEpochMillis: List<String>,
        status: String?,
    ) {
        registeredDevices = deviceIds.mapIndexed { index, deviceId ->
            com.aryan.reader.shared.DeviceItem(
                deviceId = deviceId,
                deviceName = deviceNames.getOrNull(index)?.ifBlank { deviceId } ?: deviceId,
                lastSeenEpochMillis = lastSeenEpochMillis.getOrNull(index)?.toLongOrNull()?.takeIf { it > 0L },
            )
        }.sortedByDescending { it.lastSeenEpochMillis ?: 0L }
        isDeviceManagementLoading = false
        deviceManagementStatus = status
    }

    fun setCloudLocalDataClearHandler(handler: () -> Unit) {
        cloudLocalDataClearHandler = handler
    }

    fun requestCloudLocalDataClear() {
        isCloudLocalDataClearLoading = true
        cloudLocalDataClearStatus = null
        cloudLocalDataClearHandler?.invoke()
            ?: completeCloudLocalDataClear(
                success = false,
                message = "clear_unavailable",
            )
    }

    fun completeCloudLocalDataClear(success: Boolean, message: String) {
        isCloudLocalDataClearLoading = false
        cloudLocalDataClearStatus = message
    }

    fun setAccountDeletionHandler(handler: () -> Unit) {
        accountDeletionHandler = handler
    }

    fun requestAccountDeletion() {
        isAccountDeletionLoading = true
        accountDeletionStatus = null
        accountDeletionHandler?.invoke()
            ?: completeAccountDeletion(
                success = false,
                message = "Account deletion is unavailable.",
            )
    }

    fun completeAccountDeletion(success: Boolean, message: String) {
        isAccountDeletionLoading = false
        accountDeletionStatus = message
    }

    fun setDebugBuild(enabled: Boolean) {
        isDebugBuild = enabled
    }

    /** Invoked by the native clear-data completion hook after cloud deletion. */
    fun clearLocalCloudData() {
        val fileManager = NSFileManager.defaultManager
        importedFiles.map { it.path.resolvedIosImportedFilePath() }
            .filter(String::isNotBlank)
            .forEach { path -> fileManager.removeItemAtPath(path, error = null) }
        val appSupportPath = (
            fileManager.URLsForDirectory(
                directory = NSApplicationSupportDirectory,
                inDomains = NSUserDomainMask,
            ).firstOrNull() as? NSURL
            )?.path
        // `LocalFolders` only ever held the managed copy of a linked folder.
        // Once books are read in place nothing is written there, so removing it
        // is a no-op — but it is listed defensively rather than left to a
        // future edit that could turn it into a recursive delete of a path the
        // user owns.
        listOf("Imports", "Documents", "Covers", "Fonts", "LocalFolders", "PdfSidecars", "MetadataBackups")
            .mapNotNull { directoryName -> appSupportPath?.let { "$it/$directoryName" } }
            .forEach { path -> fileManager.removeItemAtPath(path, error = null) }

        importedFiles = emptyList()
        importedFonts = emptyList()
        pendingImportBatches = emptyList()
        pendingFolderScans = emptyList()
        pendingExternalOpen = null
        handoffEnvelope = MobileHandoffEnvelope()
        IosMobileHandoffStore.clear()
        pendingCloudSync = null
        persistImportedFiles(emptyList())
        clearPendingIosExternalFileRemoval()
        val defaults = NSUserDefaults.standardUserDefaults
        listOf(
            "reader_ios_library_snapshot_v1",
            "reader_ios_reader_preferences_v1",
            // Reset the one-time default-tag seed with the library, matching the
            // fresh-install state Android's `KEY_DEFAULT_TAGS_SEEDED` ends in when
            // its data is cleared.
            "reader_ios_default_tags_seeded_v1",
            IosSyncEnabledDefaultsKey,
        ).forEach(defaults::removeObjectForKey)
        val perBookPrefixes = listOf(
            IosPdfReaderStateDefaultsPrefix,
            IosPdfReaderSidecarTimestampDefaultsPrefix,
            IosPdfPageSliderVisibleDefaultsPrefix,
            IosEpubPageSliderVisibleDefaultsPrefix,
            IosEpubReaderStateDefaultsPrefix,
        )
        defaults.dictionaryRepresentation().keys
            .mapNotNull { it as? String }
            .filter { key -> perBookPrefixes.any(key::startsWith) }
            .forEach(defaults::removeObjectForKey)
        localCloudDataClearEvent += 1
        latestNativeEvent = "Cloud and local library data cleared"
    }

    fun setCloudSyncHandlers(
        sync: (String) -> Unit,
        upload: (String) -> Unit,
    ) {
        cloudSyncHandler = sync
        cloudUploadHandler = upload
    }

    fun requestCloudSync(snapshotJson: String) {
        isCloudSyncing = true
        cloudSyncStatus = "Checking cloud..."
        cloudSyncHandler?.invoke(snapshotJson)
    }

    fun uploadCloudSnapshot(snapshotJson: String) {
        isCloudSyncing = true
        cloudUploadHandler?.invoke(snapshotJson)
    }

    fun completeCloudSync(
        remoteSnapshotJson: String?,
        downloadedBookIds: List<String>,
        downloadedBookPaths: List<String>,
        status: String,
    ) {
        isCloudSyncing = false
        pendingCloudSync = remoteSnapshotJson
            ?.takeIf(String::isNotBlank)
            ?.let { json ->
                IosPendingCloudSync(
                    remoteSnapshotJson = json,
                    downloadedBookPaths = downloadedBookIds.mapIndexedNotNull { index, id ->
                        downloadedBookPaths.getOrNull(index)?.let { id to it }
                    }.toMap(),
                )
            }
        cloudSyncStatus = status
        latestNativeEvent = status
        IosDiagnosticLogStore.record("CloudSync", status)
    }

    internal fun consumeCloudSnapshot() {
        pendingCloudSync = null
    }

    /** Clears the drawer indicator when the session ends mid-pass. */
    internal fun resetCloudSyncProgress() {
        isCloudSyncing = false
        cloudSyncStatus = null
    }

    // ---- Cloud-folder transfer executor (P0 #4) ----
    // Android runs this in `CloudFolderSyncWorker` + Room; iOS runs it in the
    // Swift `LocalCloudFolderSyncController` with a file-backed store. The
    // shared models are identical, so this bridge only carries JSON snapshots
    // of executor state into Compose and fire-and-forget requests back out.
    // Selection + incoming-prompt durability stays in `IosCloudFolderSyncPrefs`.
    internal var cloudFolderRootsState by mutableStateOf<List<CloudFolderRoot>>(emptyList())
        private set
    internal var cloudFolderBindingsState by mutableStateOf<Map<String, CloudFolderDeviceBinding>>(emptyMap())
        private set
    internal var cloudFolderProgressState by mutableStateOf<Map<String, CloudFolderSyncProgress>>(emptyMap())
        private set
    internal var cloudFolderConflictsState by mutableStateOf<List<CloudFolderConflictUiItem>>(emptyList())
        private set
    internal var folderSyncExecutionArmed: Boolean = false
        private set
    private var cloudFolderSyncRequestHandler: ((String, String?, Boolean) -> Unit)? = null
    private var cloudFolderBindHandler: ((String, String) -> Unit)? = null
    private var cloudFolderMaterializationHandler: ((String, String, Long) -> Unit)? = null
    private var cloudFolderConflictResolveHandler: ((String, String, String) -> Unit)? = null
    private var cloudFolderDeleteHandler: ((String, Boolean) -> Unit)? = null

    /**
     * Arms [cloudFolderSyncEligible] with Android's account + Pro + sync
     * gates. The app composes every part when it calls this, so Swift only
     * ever reads one plain boolean and never touches Compose state from the
     * executor queue.
     */
    fun armFolderSyncExecution(eligible: Boolean) {
        folderSyncExecutionArmed = eligible
    }

    /** Second line of defence read by the Swift executor before every run. */
    fun cloudFolderSyncEligible(): Boolean = folderSyncExecutionArmed

    fun setCloudFolderSyncRequestHandler(handler: (String, String?, Boolean) -> Unit) {
        cloudFolderSyncRequestHandler = handler
    }

    /** direction in {sync,pull,push}; rootId null = account-wide. */
    fun requestCloudFolderSync(direction: String, rootId: String?, replace: Boolean) {
        cloudFolderSyncRequestHandler?.invoke(direction, rootId, replace)
    }

    fun setCloudFolderBindHandler(handler: (String, String) -> Unit) {
        cloudFolderBindHandler = handler
    }

    /** Ensure a LOCAL_MIRROR binding for a local folder (registration, not selection). */
    fun requestCloudFolderBind(rootId: String, folderName: String) {
        cloudFolderBindHandler?.invoke(rootId, folderName)
    }

    fun setCloudFolderMaterializationHandler(handler: (String, String, Long) -> Unit) {
        cloudFolderMaterializationHandler = handler
    }

    /**
     * Publish this device's materialized folders as `{folderName: rootPath}`.
     *
     * Android keeps a mirrored folder in app storage readable with no grant;
     * iOS must do the same, but folder-book sidecars resolve their root through
     * the scope registry, which only knows picker bookmarks. Registering these
     * paths keeps cloud-folder books on the same sidecar path Android uses.
     */
    fun publishCloudFolderLocalRoots(json: String) {
        val paths = parseCloudFolderLocalRoots(json)
        IosFolderScopeRegistry.replacePlainPaths(paths)
        paths.values.forEach(IosBackupExclusionPolicy::exclude)
    }

    private fun parseCloudFolderLocalRoots(json: String): Map<String, String> = runCatching {
        Json.parseToJsonElement(json).jsonObject.mapNotNull { (name, value) ->
            val path = value.jsonPrimitive.contentOrNull?.trim().orEmpty()
            name.trim().takeIf { it.isNotEmpty() && path.isNotEmpty() }?.let { it to path }
        }.toMap()
    }.getOrDefault(emptyMap())

    /**
     * Persist this device's materialization mode for a discovered root.
     * Android's `recordIncomingCloudFolderChoice` writes the binding *before*
     * it pulls; without it DOWNLOAD_ALL has no local target and CLOUD_ONLY
     * keeps re-prompting on every discovery pass. [revision] is the revision
     * the choice was made against: CLOUD_ONLY acknowledges it immediately
     * because that mode transfers nothing (Android does the same).
     */
    fun requestCloudFolderMaterialization(rootId: String, modeRaw: String, revision: Long) {
        cloudFolderMaterializationHandler?.invoke(rootId, modeRaw, revision)
    }

    fun setCloudFolderConflictResolveHandler(handler: (String, String, String) -> Unit) {
        cloudFolderConflictResolveHandler = handler
    }

    fun requestCloudFolderConflictResolve(rootId: String, conflictId: String, resolutionRaw: String) {
        cloudFolderConflictResolveHandler?.invoke(rootId, conflictId, resolutionRaw)
    }

    fun setCloudFolderDeleteHandler(handler: (String, Boolean) -> Unit) {
        cloudFolderDeleteHandler = handler
    }

    /** deleteEverywhere=true removes the cloud copy account-wide; false detaches this device only. */
    fun requestCloudFolderDelete(rootId: String, deleteEverywhere: Boolean) {
        cloudFolderDeleteHandler?.invoke(rootId, deleteEverywhere)
    }

    /**
     * Executor state published by Swift after every pass. Roots/bindings/
     * progress arrive as shared-model JSON; conflict records are re-encoded
     * shared JSON strings mapped to UI items with live folder names.
     */
    fun publishCloudFolderSyncState(
        rootsJson: String,
        bindingsJson: String,
        progressJson: String,
        conflictRecordJsons: List<String>,
    ) {
        decodeCloudFolderRootsOrNull(rootsJson)?.let { roots ->
            cloudFolderRootsState = roots.filterNot { it.isDeleted }
        }
        decodeCloudFolderBindingsOrNull(bindingsJson)?.let { bindings ->
            cloudFolderBindingsState = bindings
        }
        decodeCloudFolderProgressMapOrNull(progressJson)?.let { progress ->
            cloudFolderProgressState = progress
        }
        val folderNames = cloudFolderRootsState.associate { it.rootId to it.name }
        cloudFolderConflictsState = conflictRecordJsons.mapNotNull {
            decodeCloudFolderConflictRecordOrNull(it)
        }.map { record ->
            cloudFolderConflictUiItem(record, folderNames[record.rootId] ?: record.rootId)
        }.sortedWith(
            Comparator { a, b ->
                val nameCmp = compareNatural(a.normalizedFolderName, b.normalizedFolderName)
                if (nameCmp != 0) return@Comparator nameCmp
                val pathCmp = compareNatural(a.normalizedPath, b.normalizedPath)
                if (pathCmp != 0) pathCmp else a.conflictId.compareTo(b.conflictId)
            },
        )
    }

    /** Discovery hit from Swift: durable pending prompt, like Android's markIncomingPromptPending. */
    fun noteDiscoveredCloudFolderRoot(rootId: String, revision: Long) {
        val accountId = accountState.uid?.trim()?.takeIf { it.isNotBlank() } ?: return
        IosCloudFolderSyncPrefs.markIncomingPromptPending(accountId, rootId, revision)
    }

    fun updateAccountState(
        uid: String?,
        displayName: String?,
        email: String?,
        photoUrl: String? = null,
        appleLinked: Boolean,
        googleLinked: Boolean,
        googleDriveAuthorized: Boolean,
        status: String?,
        authToken: String? = null,
    ) {
        accountState = IosAccountState(
            uid = uid,
            displayName = displayName,
            email = email,
            photoUrl = photoUrl,
            providers = buildSet {
                if (appleLinked) add(AccountAuthProvider.APPLE)
                if (googleLinked) add(AccountAuthProvider.GOOGLE)
            },
            googleDriveAuthorized = googleDriveAuthorized,
            status = status,
            authToken = authToken,
            hasLoaded = true,
        )
        status?.let { IosDiagnosticLogStore.record("Account", it) }
    }

    /** Refreshable Firebase ID tokens stay on the native auth boundary. */
    fun updateAccountAuthToken(authToken: String?, expectedUid: String? = null) {
        // Firebase can finish a token request after a sign-out or account switch.
        // Keep that stale callback from re-enabling server-backed features for the
        // account that is no longer active.
        if (expectedUid != null && accountState.uid != expectedUid) return
        accountState = accountState.copy(authToken = authToken)
    }

    /**
     * Latest App Check token pushed from Swift. Attestation is app-scoped
     * (not account-scoped), so it lives outside IosAccountState.
     */
    internal var appCheckToken: String? = null
        private set
    internal var appCheckTokenFetchedAtMs: Long = 0
        private set

    fun updateAppCheckToken(token: String?) {
        appCheckToken = token?.takeIf { it.isNotBlank() }
        appCheckTokenFetchedAtMs = Clock.System.now().toEpochMilliseconds()
    }

    /**
     * Live network reachability pushed from Swift (NWPathMonitor). Android
     * parity (`areReaderAiFeaturesEnabled` offline leg): the AI adapter
     * hides entries while offline. Defaults true until Swift starts the
     * monitor.
     */
    internal var readerAiNetworkAvailable by mutableStateOf(true)
        private set

    fun updateReaderAiNetworkAvailable(available: Boolean) {
        readerAiNetworkAvailable = available
    }

    /**
     * Cached token for worker calls. Stale tokens (App Check default TTL is
     * 1h) are omitted, never sent — the server logs the miss in log mode.
     */
    fun freshAppCheckToken(): String? {
        val ageMs = Clock.System.now().toEpochMilliseconds() - appCheckTokenFetchedAtMs
        return appCheckToken?.takeIf { ageMs in 0..50 * 60 * 1000 }
    }
}

internal object IosStoreKitProductIds {
    const val PRO_LIFETIME = "episteme_pro_lifetime"
    const val CREDITS_100 = "credits_100"
    const val CREDITS_300 = "credits_300"
    const val CREDITS_750 = "credits_750"
    // USD wallet top-ups (micro-dollars), Android benchmark parity. Legacy
    // credits_* stay valid server-side for old versions; the app offers
    // top-ups only.
    const val TOPUP_1 = "topup_1"
    const val TOPUP_5 = "topup_5"
    const val TOPUP_10 = "topup_10"
    const val TOPUP_20 = "topup_20"
}

internal data class IosLocalStoreKitState(
    val available: Boolean = false,
    val entitlementsLoaded: Boolean = false,
    val proUnlocked: Boolean = false,
    val credits: Int = 0,
    val proPrice: String? = null,
    val proOriginalPrice: String? = null,
    val creditPrices: Map<String, String> = emptyMap(),
    val creditNames: Map<String, String> = emptyMap(),
    val creditDescriptions: Map<String, String> = emptyMap(),
    // USD wallet (Android benchmark parity): App Store top-up catalog by
    // product id + ledger from users/{uid} (balance_micros/credits_migrated).
    val topupPrices: Map<String, String> = emptyMap(),
    val topupNames: Map<String, String> = emptyMap(),
    val topupDescriptions: Map<String, String> = emptyMap(),
    val walletMicros: Long = 0L,
    val walletMigrated: Boolean = false,
    val isVerifying: Boolean = false,
    val hasAccountConflict: Boolean = false,
    val status: String? = null,
)

internal data class IosAccountState(
    val uid: String? = null,
    val displayName: String? = null,
    val email: String? = null,
    val photoUrl: String? = null,
    val providers: Set<AccountAuthProvider> = emptySet(),
    val googleDriveAuthorized: Boolean = false,
    val status: String? = null,
    val authToken: String? = null,
    val hasLoaded: Boolean = false,
) {
    val canSync: Boolean
        get() = canUseCloudSync(
            providers = providers,
            hasGoogleDrivePermission = googleDriveAuthorized,
            isProUser = true,
            requiresGoogle = IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC,
        )
}

private data class IosSystemUiState(
    val statusHidden: Boolean,
    val navigationHidden: Boolean,
    val lightContent: Boolean,
    val backgroundArgb: Long
)

private data class IosAppSystemUiState(
    val darkTheme: Boolean,
    val backgroundArgb: Long
)

internal enum class IosUtilityScreen {
    ACCOUNT,
    PRO,
    SETTINGS,
    DEVICES,
    AI_SETTINGS,
    LANGUAGE,
    FONTS,
    FEEDBACK,
    ABOUT,
    FOLDER_SYNC,
}

/**
 * Direction of the route swap, mirroring `SharedSettingsDestination.navigationDepth()`: home is the
 * shallowest route, Language is opened from Settings or home, and every other utility screen is a
 * sibling. A deeper target slides forward; returning to a shallower one slides back.
 */
internal fun IosUtilityScreen?.iosUtilityNavigationDepth(): Int = when (this) {
    null -> 0
    IosUtilityScreen.LANGUAGE -> 2
    else -> 1
}

/**
 * Whether a route change is a push. Opening from home is always forward, closing to home is always
 * back, and a sibling utility screen counts as forward so two peer pages never animate backwards.
 * Kept separate from the transition so the direction can be unit tested without a composition.
 */
internal fun iosUtilitySwapForwards(
    initial: IosUtilityScreen?,
    target: IosUtilityScreen?,
): Boolean = when {
    initial == null -> true
    target == null -> false
    else -> target.iosUtilityNavigationDepth() >= initial.iosUtilityNavigationDepth()
}

data class IosImportedFile(
    val name: String,
    val path: String,
    val sourceFolder: String = "",
    val contentId: String = "",
    val relativePath: String = "",
    val fileSize: Long = 0L,
    val lastModifiedTimestamp: Long = 0L,
)

data class IosPendingImportBatch(
    val requestId: String,
    val files: List<IosImportedFile>,
    val failedCount: Int,
    val autoOpen: Boolean = true,
    val wasCancelled: Boolean = false,
    val message: String? = null,
)

internal data class IosExternalOpen(
    val requestId: String,
    val file: IosImportedFile,
    val addToLibrary: Boolean,
    val behavior: String,
    val ttsTarget: MobileHandoffTtsTarget? = null,
)

private fun IosImportedFile.toMobileHandoffFileIdentity(): MobileHandoffFileIdentity =
    MobileHandoffFileIdentity(
        name = name,
        path = path,
        contentId = contentId,
        size = fileSize,
        lastModifiedTimestamp = lastModifiedTimestamp,
        relativePath = relativePath,
    )

private fun MobileHandoffFileIdentity.toIosImportedFile(): IosImportedFile = IosImportedFile(
    name = name,
    path = path,
    contentId = contentId,
    relativePath = relativePath,
    fileSize = size,
    lastModifiedTimestamp = lastModifiedTimestamp,
)

private fun MobileHandoffRequest.toIosExternalOpen(): IosExternalOpen? {
    val tts = ttsTarget
    if (kind == MobileHandoffRequestKind.TTS_TARGET && tts != null) {
        return IosExternalOpen(
            requestId = requestId,
            file = IosImportedFile(name = "", path = "", contentId = tts.bookId),
            addToLibrary = true,
            behavior = "KEEP",
            ttsTarget = tts,
        )
    }
    val identity = files.firstOrNull() ?: return null
    return IosExternalOpen(
        requestId = requestId,
        file = identity.toIosImportedFile(),
        addToLibrary = openMode == MobileHandoffOpenMode.LIBRARY_COPY,
        behavior = metadata["behavior"] ?: "KEEP",
    )
}

private fun MobileHandoffRequest.toIosPendingImportBatch(): IosPendingImportBatch? {
    if (kind != MobileHandoffRequestKind.IMPORT_BATCH) return null
    return IosPendingImportBatch(
        requestId = requestId,
        files = files.map(MobileHandoffFileIdentity::toIosImportedFile),
        failedCount = failedCount,
        autoOpen = autoOpen,
        wasCancelled = wasCancelled,
        message = message,
    )
}

private fun loadIosPendingImportBatches(envelope: MobileHandoffEnvelope): List<IosPendingImportBatch> {
    val next = MobileHandoffReducer.replay(envelope)
    if (next?.kind != MobileHandoffRequestKind.IMPORT_BATCH) return emptyList()
    return envelope.requests
        .asSequence()
        .filter { it.state == MobileHandoffRequestState.PENDING && it.kind == MobileHandoffRequestKind.IMPORT_BATCH }
        .sortedBy { it.createdAtMs }
        .mapNotNull(MobileHandoffRequest::toIosPendingImportBatch)
        .toList()
}

private fun loadIosPendingExternalOpen(envelope: MobileHandoffEnvelope): IosExternalOpen? =
    MobileHandoffReducer.replay(envelope)
        ?.takeIf { it.kind == MobileHandoffRequestKind.EXTERNAL_FILE || it.kind == MobileHandoffRequestKind.TTS_TARGET }
        ?.toIosExternalOpen()

private fun iosImportBatchRequestId(
    imported: List<IosImportedFile>,
    paths: List<String>,
    failedCount: Int,
    autoOpen: Boolean,
): String {
    val identity = imported.joinToString("|") { it.contentId.ifBlank { it.path } } +
        "|" + paths.joinToString("|") + "|$failedCount|$autoOpen"
    return "import:${identity.hashCode()}"
}

private fun iosExternalRequestId(file: MobileHandoffFileIdentity, addToLibrary: Boolean): String =
    "external:${file.contentId.ifBlank { file.path }}:$addToLibrary"

private data class IosPendingExternalFileRemoval(
    val bookId: String,
    val path: String?,
)

private data class IosMobileLibraryNavigation(
    val shelfId: String?,
    val isAddingBooks: Boolean,
    val addBooksSource: AddBooksSource,
)

internal data class IosPendingCloudSync(
    val remoteSnapshotJson: String,
    val downloadedBookPaths: Map<String, String>,
)

internal data class IosFolderReplacement(
    val fileSize: Long,
    val lastModifiedTimestamp: Long,
)

private const val IosImportedFilesDefaultsKey = "reader_ios_imported_files_v1"
private const val IosImportsRelativePrefix = "Imports/"
private const val IosDocumentsRelativePrefix = "Documents/"
private const val IosCoversRelativePrefix = "Covers/"

/** Bounds the per-snapshot `queue.snapshot` line so a large library cannot flood the buffer. */
private const val MaxCoverQueueLogEntries = 20
private const val IosPdfReaderStateDefaultsPrefix = "reader_ios_pdf_state_v2_"
private const val IosPdfLegacyReaderStateDefaultsPrefix = "reader_ios_pdf_state_v1_"
private const val IosPdfReaderSidecarTimestampDefaultsPrefix = "reader_ios_pdf_sidecar_timestamp_v1_"
private val IosReaderJson = Json { ignoreUnknownKeys = true }
private const val IosPdfPageSliderVisibleDefaultsPrefix = "reader_ios_pdf_slider_visible_v1_"
private const val IosEpubPageSliderVisibleDefaultsPrefix = "reader_ios_epub_slider_visible_v1_"
private const val IosEpubReaderStateDefaultsPrefix = "reader_ios_epub_state_v1_"
private const val IosReaderBrightnessDefaultsKey = "reader_ios_reader_brightness_v1"
private const val IosReaderCustomBrightnessDefaultsKey = "reader_ios_reader_custom_brightness_v1"
private const val IosPdfToolbarHiddenDefaultsKey = "reader_ios_pdf_toolbar_hidden_v1"
private const val IosPdfToolbarOrderDefaultsKey = "reader_ios_pdf_toolbar_order_v1"
private const val IosPdfToolbarBottomDefaultsKey = "reader_ios_pdf_toolbar_bottom_v1"
private const val IosPdfTopTabStripVisibleDefaultsKey = "reader_ios_pdf_top_tab_strip_visible_v1"
private const val IosPdfTopToolbarVisibleDefaultsKey = "reader_ios_pdf_top_toolbar_visible_v1"
private const val IosPdfBottomToolbarVisibleDefaultsKey = "reader_ios_pdf_bottom_toolbar_visible_v1"
private const val IosReaderAutoScrollSpeedDefaultsKey = "reader_ios_auto_scroll_speed_v1"
private const val IosReaderAutoScrollMinDefaultsKey = "reader_ios_auto_scroll_min_v1"
private const val IosReaderAutoScrollMaxDefaultsKey = "reader_ios_auto_scroll_max_v1"
private const val IosReaderAutoScrollSliderDefaultsKey = "reader_ios_auto_scroll_slider_v1"
private const val IosReaderAutoScrollMusicianDefaultsKey = "reader_ios_auto_scroll_musician_v1"
private const val IosReaderAutoScrollAdvanceChaptersDefaultsKey = "reader_ios_auto_scroll_advance_chapters_v1"
private const val IosReaderTtsOverlaySizeDefaultsKey = "reader_ios_tts_overlay_size_v1"
private const val IosPdfAutoScrollSpeedDefaultsKey = "reader_ios_pdf_auto_scroll_speed_v1"
private const val IosPdfAutoScrollMinDefaultsKey = "reader_ios_pdf_auto_scroll_min_v1"
private const val IosPdfAutoScrollMaxDefaultsKey = "reader_ios_pdf_auto_scroll_max_v1"
private const val IosPdfAutoScrollMusicianDefaultsKey = "reader_ios_pdf_auto_scroll_musician_v1"
private const val IosPdfAutoScrollSliderDefaultsKey = "reader_ios_pdf_auto_scroll_slider_v1"
private const val IosReaderOrientationDefaultsKey = "reader_ios_reader_orientation_v1"
private const val IosKeepScreenOnDefaultsKey = "reader_ios_keep_screen_on_v1"
private const val IosPerceptionLinesEnabledDefaultsKey = "reader_ios_perception_lines_enabled_v1"
private const val IosPerceptionLinesColorDefaultsKey = "reader_ios_perception_lines_color_v1"
private const val IosPerceptionLinesOpacityDefaultsKey = "reader_ios_perception_lines_opacity_v1"
private const val IosPerceptionLinesWidthDefaultsKey = "reader_ios_perception_lines_width_v1"
private const val IosPerceptionLinesInsetDefaultsKey = "reader_ios_perception_lines_inset_v1"
private const val IosNativeVerticalRendererDefaultsKey = "reader_native_vertical_renderer"
private const val IosStylusOnlyModeDefaultsKey = "reader_ios_stylus_only_mode_v1"
private const val IosPendingExternalBookIdDefaultsKey = "reader_ios_pending_external_book_id_v1"
private const val IosPendingExternalPathDefaultsKey = "reader_ios_pending_external_path_v1"
private const val IosViewingShelfIdDefaultsKey = "reader_ios_viewing_shelf_id_v1"
private const val IosAddingBooksToShelfDefaultsKey = "reader_ios_adding_books_to_shelf_v1"
private const val IosAddBooksSourceDefaultsKey = "reader_ios_add_books_source_v1"
private const val IosUnifiedLibrarySectionDefaultsKey = "reader_ios_unified_library_section_v1"
private const val IosSyncEnabledDefaultsKey = "reader_ios_sync_enabled_v1"
/** Library "search inside files" toggle. False preserves metadata-only search (Android parity). */
private const val IosSearchInsideFilesDefaultsKey = "reader_ios_search_inside_files_v1"

private fun loadPendingIosExternalFileRemoval(): IosPendingExternalFileRemoval? {
    val defaults = NSUserDefaults.standardUserDefaults
    val bookId = defaults.stringForKey(IosPendingExternalBookIdDefaultsKey)
        ?.takeIf(String::isNotBlank)
        ?: return null
    val path = defaults.stringForKey(IosPendingExternalPathDefaultsKey)
        ?.resolvedIosImportedFilePath()
        ?.takeIf(String::isNotBlank)
    return IosPendingExternalFileRemoval(bookId, path)
}

/** Migration reader for the pre-envelope one-shot external cleanup marker. */
private fun clearPendingIosExternalFileRemoval() {
    val defaults = NSUserDefaults.standardUserDefaults
    defaults.removeObjectForKey(IosPendingExternalBookIdDefaultsKey)
    defaults.removeObjectForKey(IosPendingExternalPathDefaultsKey)
}

/**
 * Removes only a request-owned temporary directory. The request id and file
 * path must both resolve below tmp/ExternalOpen/<request-id>; this prevents a
 * malformed or stale handoff from deleting another request's data.
 */
private fun deleteIosExternalRequestDirectory(requestId: String?, filePath: String?): Boolean {
    val safeRequestId = requestId
        ?.trim()
        ?.takeIf(String::isNotBlank)
        ?.replace("/", "_")
        ?.replace("\\", "_")
        ?.takeIf { it != "." && it != ".." }
        ?: return false
    val temporaryRoot = NSTemporaryDirectory().trimEnd('/').canonicalIosFilePath()
    if (temporaryRoot.isBlank()) return false
    val externalRoot = "$temporaryRoot/ExternalOpen"
    val requestDirectory = "$externalRoot/$safeRequestId"
    val canonicalFilePath = filePath
        ?.trim()
        ?.takeIf(String::isNotBlank)
        ?.canonicalIosFilePath()
        ?: return false
    if (!canonicalFilePath.startsWith("$requestDirectory/")) return false
    return NSFileManager.defaultManager.removeItemAtPath(requestDirectory, error = null)
}

private fun loadIosMobileLibraryNavigation(): IosMobileLibraryNavigation {
    val defaults = NSUserDefaults.standardUserDefaults
    val source = defaults.stringForKey(IosAddBooksSourceDefaultsKey)
        ?.let { runCatching { AddBooksSource.valueOf(it) }.getOrNull() }
        ?: AddBooksSource.UNSHELVED
    return IosMobileLibraryNavigation(
        shelfId = defaults.stringForKey(IosViewingShelfIdDefaultsKey),
        isAddingBooks = defaults.boolForKey(IosAddingBooksToShelfDefaultsKey),
        addBooksSource = source,
    )
}

private fun persistIosMobileLibraryNavigation(state: SharedReaderScreenState) {
    val defaults = NSUserDefaults.standardUserDefaults
    state.viewingShelfId?.let {
        defaults.setObject(it, forKey = IosViewingShelfIdDefaultsKey)
    } ?: defaults.removeObjectForKey(IosViewingShelfIdDefaultsKey)
    defaults.setBool(state.isAddingBooksToShelf, forKey = IosAddingBooksToShelfDefaultsKey)
    defaults.setObject(state.addBooksSource.name, forKey = IosAddBooksSourceDefaultsKey)
}

private fun loadIosUnifiedLibrarySection(): Int =
    NSUserDefaults.standardUserDefaults.integerForKey(IosUnifiedLibrarySectionDefaultsKey).toInt()

private fun persistIosUnifiedLibrarySection(section: Int) {
    NSUserDefaults.standardUserDefaults.setInteger(section.toLong(), forKey = IosUnifiedLibrarySectionDefaultsKey)
}

private const val IosUnifiedLibraryListViewDefaultsKey = "reader_ios_unified_library_list_view_v1"

private fun loadIosUnifiedLibraryListView(): Boolean =
    NSUserDefaults.standardUserDefaults.boolForKey(IosUnifiedLibraryListViewDefaultsKey)

private fun persistIosUnifiedLibraryListView(useListView: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(useListView, forKey = IosUnifiedLibraryListViewDefaultsKey)
}

private const val IosUnifiedShelfListViewDefaultsKey = "reader_ios_unified_shelf_list_view_v1"

/**
 * Shelves default to rows, so an absent preference must read as `true`:
 * `boolForKey` alone would report `false` for a key that was never written.
 */
private fun loadIosUnifiedShelfListView(): Boolean {
    val defaults = NSUserDefaults.standardUserDefaults
    return defaults.objectForKey(IosUnifiedShelfListViewDefaultsKey) == null ||
        defaults.boolForKey(IosUnifiedShelfListViewDefaultsKey)
}

private fun persistIosUnifiedShelfListView(useListView: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(useListView, forKey = IosUnifiedShelfListViewDefaultsKey)
}

private fun loadIosSyncEnabled(): Boolean {
    return NSUserDefaults.standardUserDefaults.boolForKey(IosSyncEnabledDefaultsKey)
}

private fun persistIosSyncEnabled(enabled: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = IosSyncEnabledDefaultsKey)
}

/**
 * One-time migration off the managed copy.
 *
 * Books added before in-place reads carry an absolute path under
 * `Application Support/LocalFolders/<folder>/`, so the same book has two
 * possible identities: the old row keyed by that path, and the new row keyed by
 * a provider ref. The engine matches on `sourceFolder` and stable id, so the
 * old rows must be re-pointed rather than left to be re-added.
 *
 * The relative path is recovered from the managed path by locating the
 * `LocalFolders` component and taking everything after the folder segment, which
 * keeps this correct when the app container moves.
 */
internal fun SharedReaderScreenState.migratedIosFolderBooks(
    folderName: String
): SharedReaderScreenState {
    val managedRootFragment = "/LocalFolders/${safeIosManagedFolderName(folderName)}/"
    var migratedCount = 0
    val migratedBooks = rawLibraryBooks.map { book ->
        val path = book.path
        if (book.sourceFolder != folderName || path == null || !SharedIosBookSourceRef.isManagedCopyPath(path)) {
            return@map book
        }
        val relativePath = path.substringAfter(managedRootFragment, "")
        if (relativePath.isBlank()) {
            return@map book
        }
        migratedCount++
        book.copy(
            path = SharedIosBookSourceRef.encode(folderName, relativePath),
            coverImagePath = book.coverImagePath,
        )
    }
    if (migratedCount == 0) return this
    IosDiagnosticLogStore.record(
        LOCAL_FOLDER_SCAN_LOG_TAG,
        "migrate folder=$folderName books=$migratedCount",
    )
    purgeIosManagedFolderCopy(folderName)
    return copy(rawLibraryBooks = migratedBooks)
}

/**
 * Deletes the managed copy of a linked folder once every book in it has been
 * re-pointed at the provider.
 *
 * This is the point where the duplicate finally goes away, and the reason the
 * whole migration exists: until now the user's books existed twice on the
 * device. Only the folder named here is removed, and only after the rewrite
 * above succeeded, so a failed migration never destroys the copy that is still
 * being read from.
 */
private fun purgeIosManagedFolderCopy(folderName: String) {
    val appSupport = (NSFileManager.defaultManager.URLsForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomains = NSUserDomainMask,
    ).firstOrNull() as? NSURL)?.path ?: return
    val managedRoot = "$appSupport/LocalFolders/${safeIosManagedFolderName(folderName)}"
    if (!NSFileManager.defaultManager.fileExistsAtPath(managedRoot)) return
    val removed = NSFileManager.defaultManager.removeItemAtPath(managedRoot, error = null)
    IosDiagnosticLogStore.record(
        LOCAL_FOLDER_SCAN_LOG_TAG,
        "migrate.purge folder=$folderName root=$managedRoot removed=$removed",
    )
}

/** Mirrors Swift's `safeLocalFolderName`; keep the two in step. */
internal fun safeIosManagedFolderName(name: String): String {
    val cleaned = name.replace("/", "_").trim()
    return cleaned.ifEmpty { "Imported Folder" }
}

internal fun SharedLibrarySnapshot.withResolvedIosBookPaths(): SharedLibrarySnapshot {
    val resolvedBooks = books
        .map { book ->
            // A linked-folder ref resolves through its bookmark, so
            // availability has to be decided by the ref-aware check rather
            // than a bare `fileExistsAtPath` on the ref string (which is never
            // a path and would report every linked-folder book as missing).
            val resolvedPath = book.path?.resolvedIosImportedFilePath()
            book.copy(
                path = resolvedPath,
                coverImagePath = book.coverImagePath?.resolvedIosCoverPathOrNull(),
                isAvailable = resolvedPath?.startsWith("opds-pse://") == true ||
                    resolvedPath.isIosReadableBookPath(),
            )
        }
        .distinctBy { book -> book.path?.takeIf(String::isNotBlank)?.let { "path:$it" } ?: "id:${book.id}" }
    return copy(books = resolvedBooks)
}

internal fun SharedLibrarySnapshot.withStableIosBookPaths(): SharedLibrarySnapshot {
    val stableBooks = books
        .map { book ->
            book.copy(
                path = book.path?.stableIosImportedFilePath(),
                coverImagePath = book.coverImagePath?.stableIosCoverPath(),
            )
        }
        .distinctBy { book -> book.path?.takeIf(String::isNotBlank)?.let { "path:$it" } ?: "id:${book.id}" }
    return copy(books = stableBooks)
}

internal fun SharedLibrarySnapshot.withResolvedIosAudiobookPaths(): SharedLibrarySnapshot {
    val resolvedAudiobooks = audiobooks
        .map { audiobook -> audiobook.copy(filePath = audiobook.filePath.resolvedIosImportedFilePath()) }
        .distinctBy { it.bookId }
    return copy(audiobooks = resolvedAudiobooks)
}

internal fun SharedLibrarySnapshot.withStableIosAudiobookPaths(): SharedLibrarySnapshot {
    val stableAudiobooks = audiobooks
        .map { audiobook -> audiobook.copy(filePath = audiobook.filePath.stableIosImportedFilePath()) }
        .distinctBy { it.bookId }
    return copy(audiobooks = stableAudiobooks)
}

private fun loadIosReaderOrientation(): ReaderScreenOrientationMode {
    val name = NSUserDefaults.standardUserDefaults.stringForKey(IosReaderOrientationDefaultsKey)
    return ReaderScreenOrientationMode.entries.firstOrNull { it.name == name }
        ?: ReaderScreenOrientationMode.FOLLOW_SYSTEM
}

private fun persistIosReaderOrientation(mode: ReaderScreenOrientationMode) {
    NSUserDefaults.standardUserDefaults.setObject(mode.name, forKey = IosReaderOrientationDefaultsKey)
}

private const val IosCustomSleepTimerMinutesDefaultsKey = "custom_sleep_timers"

private fun loadIosCustomSleepTimerMinutes(): List<Int> {
    val stored = NSUserDefaults.standardUserDefaults.stringForKey(IosCustomSleepTimerMinutesDefaultsKey)
        .orEmpty()
        .split(',')
        .mapNotNull(String::toIntOrNull)
    return sanitizeCustomSleepTimerMinutes(stored)
}

private fun persistIosCustomSleepTimerMinutes(values: List<Int>) {
    NSUserDefaults.standardUserDefaults.setObject(
        sanitizeCustomSleepTimerMinutes(values).joinToString(","),
        forKey = IosCustomSleepTimerMinutesDefaultsKey,
    )
}

private fun loadIosReaderBrightness(): Float? {
    val stored = NSUserDefaults.standardUserDefaults.stringForKey(IosReaderBrightnessDefaultsKey) ?: return null
    return stored.toFloatOrNull()?.coerceIn(0.01f, 1f)
}

private fun loadIosReaderCustomBrightness(): Float {
    val defaults = NSUserDefaults.standardUserDefaults
    return defaults.stringForKey(IosReaderCustomBrightnessDefaultsKey)
        ?.toFloatOrNull()
        ?.let(::normalizeReaderBrightness)
        ?: defaults.stringForKey(IosReaderBrightnessDefaultsKey)
            ?.toFloatOrNull()
            ?.let(::normalizeReaderBrightness)
        ?: DefaultReaderCustomBrightness
}

private fun persistIosReaderBrightness(brightness: Float?, customBrightness: Float) {
    val defaults = NSUserDefaults.standardUserDefaults
    defaults.setObject(brightness?.let(::normalizeReaderBrightness)?.toString() ?: "system", forKey = IosReaderBrightnessDefaultsKey)
    defaults.setObject(normalizeReaderBrightness(customBrightness).toString(), forKey = IosReaderCustomBrightnessDefaultsKey)
}

private const val IosLookupDictionaryServiceKey = "ios_reader_lookup_dictionary_service"
private const val IosLookupTranslateServiceKey = "ios_reader_lookup_translate_service"
private const val IosLookupSearchServiceKey = "ios_reader_lookup_search_service"

private fun loadIosReaderLookupServices():
    Triple<ReaderExternalLookupService, ReaderExternalLookupService, ReaderExternalLookupService> {
    // Android benchmark (use_online_dictionary defaults to true): with nothing
    // persisted the Dict action opens the in-app AI definition, so the router
    // (readerLookupUsesAiDictionary) is true until another engine is explicitly
    // stored. Translate/search fall back to in-app Safari when nothing is
    // persisted. Explicit user picks are never migrated.
    return Triple(
        loadIosLookupService(IosLookupDictionaryServiceKey, ReaderDefaultDictionaryLookupService),
        loadIosLookupService(IosLookupTranslateServiceKey, ReaderExternalLookupService.SAFARI),
        loadIosLookupService(IosLookupSearchServiceKey, ReaderExternalLookupService.SAFARI),
    )
}

private fun loadIosLookupService(key: String, default: ReaderExternalLookupService): ReaderExternalLookupService {
    val stored = NSUserDefaults.standardUserDefaults.stringForKey(key) ?: return default
    return ReaderExternalLookupService.fromId(stored)
}

private fun persistIosLookupService(key: String, service: ReaderExternalLookupService) {
    NSUserDefaults.standardUserDefaults.setObject(service.id, forKey = key)
}

private fun loadIosPdfToolbarPreferences(): PdfToolbarPreferences {
    val defaults = NSUserDefaults.standardUserDefaults
    val baseline = PdfToolbarPreferences()
    fun ids(key: String): List<String>? = defaults.stringForKey(key)?.split(',')?.filter(String::isNotBlank)
    return PdfToolbarPreferences(
        hiddenToolIds = ids(IosPdfToolbarHiddenDefaultsKey)?.toSet() ?: baseline.hiddenToolIds,
        toolOrder = ids(IosPdfToolbarOrderDefaultsKey)?.mapNotNull(PdfReaderTool::fromId)
            ?.takeIf { it.isNotEmpty() }
            ?: baseline.toolOrder,
        bottomToolIds = ids(IosPdfToolbarBottomDefaultsKey)?.toSet() ?: baseline.bottomToolIds,
    ).sanitized()
}

private fun persistIosPdfToolbarPreferences(preferences: PdfToolbarPreferences) {
    val sanitized = preferences.sanitized()
    val defaults = NSUserDefaults.standardUserDefaults
    defaults.setObject(sanitized.hiddenToolIds.sorted().joinToString(","), forKey = IosPdfToolbarHiddenDefaultsKey)
    defaults.setObject(sanitized.toolOrder.joinToString(",") { it.id }, forKey = IosPdfToolbarOrderDefaultsKey)
    defaults.setObject(sanitized.bottomToolIds.sorted().joinToString(","), forKey = IosPdfToolbarBottomDefaultsKey)
}

private fun loadIosReaderAutoScrollProfile(): ReaderAutoScrollProfile {
    val defaults = NSUserDefaults.standardUserDefaults
    return ReaderAutoScrollProfile(
        speed = defaults.stringForKey(IosReaderAutoScrollSpeedDefaultsKey)
            ?.toFloatOrNull()
            ?.let(::migrateLegacyIosReaderAutoScrollSpeed)
            ?: 0.8f,
        minSpeed = defaults.stringForKey(IosReaderAutoScrollMinDefaultsKey)?.toFloatOrNull() ?: 0.1f,
        maxSpeed = defaults.stringForKey(IosReaderAutoScrollMaxDefaultsKey)?.toFloatOrNull() ?: 10f,
    ).sanitized()
}

private fun persistIosReaderAutoScrollProfile(profile: ReaderAutoScrollProfile) {
    val sanitized = profile.sanitized()
    val defaults = NSUserDefaults.standardUserDefaults
    defaults.setObject(sanitized.speed.toString(), forKey = IosReaderAutoScrollSpeedDefaultsKey)
    defaults.setObject(sanitized.minSpeed.toString(), forKey = IosReaderAutoScrollMinDefaultsKey)
    defaults.setObject(sanitized.maxSpeed.toString(), forKey = IosReaderAutoScrollMaxDefaultsKey)
}

private fun loadIosReaderAutoScrollUseSlider(): Boolean =
    NSUserDefaults.standardUserDefaults.boolForKey(IosReaderAutoScrollSliderDefaultsKey)

private fun persistIosReaderAutoScrollUseSlider(useSlider: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(useSlider, forKey = IosReaderAutoScrollSliderDefaultsKey)
}

private fun loadIosReaderAutoScrollMusicianMode(): Boolean =
    NSUserDefaults.standardUserDefaults.boolForKey(IosReaderAutoScrollMusicianDefaultsKey)

private fun persistIosReaderAutoScrollMusicianMode(enabled: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = IosReaderAutoScrollMusicianDefaultsKey)
}

private fun loadIosReaderAutoScrollAdvanceChapters(): Boolean {
    val defaults = NSUserDefaults.standardUserDefaults
    // boolForKey returns false for a missing key, so an explicit nil check is required to keep
    // the Android default (advance chapters) for existing installs.
    if (defaults.objectForKey(IosReaderAutoScrollAdvanceChaptersDefaultsKey) == null) return true
    return defaults.boolForKey(IosReaderAutoScrollAdvanceChaptersDefaultsKey)
}

private fun persistIosReaderAutoScrollAdvanceChapters(enabled: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(
        enabled,
        forKey = IosReaderAutoScrollAdvanceChaptersDefaultsKey,
    )
}

private fun loadIosReaderTtsOverlaySize(): ReaderTtsOverlaySize =
    resolveReaderTtsOverlaySize(
        NSUserDefaults.standardUserDefaults.stringForKey(IosReaderTtsOverlaySizeDefaultsKey),
    )

private fun persistIosReaderTtsOverlaySize(size: ReaderTtsOverlaySize) {
    NSUserDefaults.standardUserDefaults.setObject(size.name, forKey = IosReaderTtsOverlaySizeDefaultsKey)
}

// Android parity (saveReaderTtsOverlaySize): the PDF player size persists
// across sessions under its own key (EPUB uses the shared-reader key above;
// the two players size independently on both platforms).
private const val IosPdfTtsOverlaySizeDefaultsKey = "reader_ios_pdf_tts_overlay_size_v1"

private fun loadIosPdfTtsOverlaySize(): SharedPdfTtsOverlaySize =
    runCatching {
        SharedPdfTtsOverlaySize.valueOf(
            NSUserDefaults.standardUserDefaults.stringForKey(IosPdfTtsOverlaySizeDefaultsKey)
                ?: return SharedPdfTtsOverlaySize.LARGE
        )
    }.getOrDefault(SharedPdfTtsOverlaySize.LARGE)

private fun persistIosPdfTtsOverlaySize(size: SharedPdfTtsOverlaySize) {
    NSUserDefaults.standardUserDefaults.setObject(size.name, forKey = IosPdfTtsOverlaySizeDefaultsKey)
}

private fun loadIosPdfPageSliderVisible(bookId: String): Boolean {
    return NSUserDefaults.standardUserDefaults.boolForKey(IosPdfPageSliderVisibleDefaultsPrefix + bookId)
}

private fun persistIosPdfPageSliderVisible(bookId: String, visible: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(visible, forKey = IosPdfPageSliderVisibleDefaultsPrefix + bookId)
}

private fun loadIosEpubPageSliderVisible(bookId: String): Boolean {
    return NSUserDefaults.standardUserDefaults.boolForKey(IosEpubPageSliderVisibleDefaultsPrefix + bookId)
}

private fun persistIosEpubPageSliderVisible(bookId: String, visible: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(visible, forKey = IosEpubPageSliderVisibleDefaultsPrefix + bookId)
}

private fun loadIosPdfAutoScrollProfile(): PdfAutoScrollProfile {
    val defaults = NSUserDefaults.standardUserDefaults
    return PdfAutoScrollProfile(
        speed = defaults.stringForKey(IosPdfAutoScrollSpeedDefaultsKey)?.toFloatOrNull() ?: 3f,
        minSpeed = defaults.stringForKey(IosPdfAutoScrollMinDefaultsKey)?.toFloatOrNull() ?: 0.1f,
        maxSpeed = defaults.stringForKey(IosPdfAutoScrollMaxDefaultsKey)?.toFloatOrNull() ?: 10f,
    ).sanitized()
}

private fun persistIosPdfAutoScrollProfile(profile: PdfAutoScrollProfile) {
    val sanitized = profile.sanitized()
    val defaults = NSUserDefaults.standardUserDefaults
    defaults.setObject(sanitized.speed.toString(), forKey = IosPdfAutoScrollSpeedDefaultsKey)
    defaults.setObject(sanitized.minSpeed.toString(), forKey = IosPdfAutoScrollMinDefaultsKey)
    defaults.setObject(sanitized.maxSpeed.toString(), forKey = IosPdfAutoScrollMaxDefaultsKey)
}

private fun loadIosKeepScreenOn(): Boolean {
    return NSUserDefaults.standardUserDefaults.boolForKey(IosKeepScreenOnDefaultsKey)
}

private fun persistIosKeepScreenOn(enabled: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = IosKeepScreenOnDefaultsKey)
}

/**
 * Android parity (`loadPerceptionLinesSettings`): the rails are a global overlay preference, stored
 * next to the other reader toggles rather than in the saved [ReaderSettings], so toggling them can
 * never change a persisted format or force a re-paginate.
 */
private fun loadIosPerceptionLines(): ReaderPerceptionLinesSettings {
    val defaults = NSUserDefaults.standardUserDefaults
    val color = if (defaults.objectForKey(IosPerceptionLinesColorDefaultsKey) == null) {
        DefaultPerceptionLinesColorArgb
    } else {
        defaults.stringForKey(IosPerceptionLinesColorDefaultsKey)?.toLongOrNull()
            ?: DefaultPerceptionLinesColorArgb
    }
    val opacity = defaults.stringForKey(IosPerceptionLinesOpacityDefaultsKey)?.toFloatOrNull()
        ?: DefaultPerceptionLinesOpacity
    val width = defaults.stringForKey(IosPerceptionLinesWidthDefaultsKey)?.toFloatOrNull()
        ?: DefaultPerceptionLinesWidthDp
    val inset = defaults.stringForKey(IosPerceptionLinesInsetDefaultsKey)?.toFloatOrNull()
        ?: DefaultPerceptionLinesInsetFraction
    return ReaderPerceptionLinesSettings(
        enabled = defaults.boolForKey(IosPerceptionLinesEnabledDefaultsKey),
        colorArgb = color,
        opacity = opacity,
        lineWidthDp = width,
        insetFraction = inset,
    ).sanitized()
}

private fun persistIosPerceptionLines(settings: ReaderPerceptionLinesSettings) {
    val sanitized = settings.sanitized()
    val defaults = NSUserDefaults.standardUserDefaults
    defaults.setBool(sanitized.enabled, forKey = IosPerceptionLinesEnabledDefaultsKey)
    defaults.setObject(sanitized.colorArgb.toString(), forKey = IosPerceptionLinesColorDefaultsKey)
    defaults.setObject(sanitized.opacity.toString(), forKey = IosPerceptionLinesOpacityDefaultsKey)
    defaults.setObject(sanitized.lineWidthDp.toString(), forKey = IosPerceptionLinesWidthDefaultsKey)
    defaults.setObject(sanitized.insetFraction.toString(), forKey = IosPerceptionLinesInsetDefaultsKey)
}

private fun loadIosNativeVerticalRenderer(): Boolean {
    return NSUserDefaults.standardUserDefaults.boolForKey(IosNativeVerticalRendererDefaultsKey)
}

private fun persistIosNativeVerticalRenderer(enabled: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = IosNativeVerticalRendererDefaultsKey)
}

private fun loadIosStylusOnlyMode(): Boolean {
    return NSUserDefaults.standardUserDefaults.boolForKey(IosStylusOnlyModeDefaultsKey)
}

private fun persistIosStylusOnlyMode(enabled: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = IosStylusOnlyModeDefaultsKey)
}

private fun loadIosPdfTopTabStripVisible(): Boolean {
    val defaults = NSUserDefaults.standardUserDefaults
    return if (defaults.objectForKey(IosPdfTopTabStripVisibleDefaultsKey) == null) {
        true
    } else {
        defaults.boolForKey(IosPdfTopTabStripVisibleDefaultsKey)
    }
}

private fun persistIosPdfTopTabStripVisible(visible: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(visible, forKey = IosPdfTopTabStripVisibleDefaultsKey)
}

// Android benchmark (PdfViewerScreen.kt:439-440, PdfPreferences
// PDF_TOP/BOTTOM_TOOLBAR_VISIBLE_KEY, default true).
private fun loadIosPdfToolbarVisible(key: String): Boolean {
    val defaults = NSUserDefaults.standardUserDefaults
    return if (defaults.objectForKey(key) == null) {
        true
    } else {
        defaults.boolForKey(key)
    }
}

private fun persistIosPdfToolbarVisible(key: String, visible: Boolean) {
    NSUserDefaults.standardUserDefaults.setBool(visible, forKey = key)
}

private fun loadPersistedImportedFiles(): List<IosImportedFile> {
    val encoded = NSUserDefaults.standardUserDefaults.stringForKey(IosImportedFilesDefaultsKey) ?: return emptyList()
    return encoded
        .lineSequence()
        .mapNotNull { line ->
            val parts = line.splitEscapedTab()
            if (parts.size !in 2..7) return@mapNotNull null
            val name = parts[0].unescapePersistedValue()
            val resolvedPath = parts[1].unescapePersistedValue().resolvedIosImportedFilePath()
            val sourceFolder = parts.getOrNull(2)
                ?.unescapePersistedValue()
                ?.takeUnless { it == "iOS import" }
                .orEmpty()
            val contentId = parts.getOrNull(3)?.unescapePersistedValue().orEmpty()
            val relativePath = parts.getOrNull(4)?.unescapePersistedValue().orEmpty()
            val fileSize = parts.getOrNull(5)?.unescapePersistedValue()?.toLongOrNull() ?: 0L
            val lastModifiedTimestamp = parts.getOrNull(6)?.unescapePersistedValue()?.toLongOrNull() ?: 0L
            IosImportedFile(
                name = name,
                path = resolvedPath,
                sourceFolder = sourceFolder,
                contentId = contentId,
                relativePath = relativePath,
                fileSize = fileSize,
                lastModifiedTimestamp = lastModifiedTimestamp,
            )
        }
        .distinctBy { it.path }
        .toList()
}

private fun persistImportedFiles(files: List<IosImportedFile>) {
    val encoded = files.joinToString("\n") { file ->
        listOf(
            file.name,
            file.path.stableIosImportedFilePath(),
            file.sourceFolder,
            file.contentId,
            file.relativePath,
            file.fileSize.toString(),
            file.lastModifiedTimestamp.toString(),
        ).joinToString("\t") { it.escapePersistedValue() }
    }
    NSUserDefaults.standardUserDefaults.setObject(encoded, forKey = IosImportedFilesDefaultsKey)
}

private fun String.resolvedIosImportedFilePath(): String {
    if (startsWith(IosImportsRelativePrefix)) {
        return iosImportsDirectoryPath()?.let { importsPath ->
            "$importsPath/${substringAfter(IosImportsRelativePrefix)}"
        } ?: this
    }
    if (startsWith(IosDocumentsRelativePrefix)) {
        return iosDocumentsDirectoryPath()?.let { documentsPath ->
            "$documentsPath/${substringAfter(IosDocumentsRelativePrefix)}"
        } ?: this
    }
    val canonicalPath = canonicalIosFilePath()
    if (NSFileManager.defaultManager.fileExistsAtPath(canonicalPath)) return canonicalPath
    val importedFileName = substringAfterLast('/').takeIf { it.isNotBlank() } ?: return this
    return listOfNotNull(
        iosImportsDirectoryPath()?.let { "$it/$importedFileName" },
        iosDocumentsDirectoryPath()?.let { "$it/$importedFileName" }
    ).firstOrNull(NSFileManager.defaultManager::fileExistsAtPath) ?: this
}

private fun String.stableIosImportedFilePath(): String {
    if (substringAfterLast('/').isBlank()) return this
    val canonicalPath = canonicalIosFilePath()
    val importsPath = iosImportsDirectoryPath()?.canonicalIosFilePath() ?: return canonicalPath
    return if (canonicalPath.startsWith("$importsPath/")) {
        IosImportsRelativePrefix + canonicalPath.removePrefix("$importsPath/")
    } else {
        val documentsPath = iosDocumentsDirectoryPath()?.canonicalIosFilePath()
        if (documentsPath != null && canonicalPath.startsWith("$documentsPath/")) {
            IosDocumentsRelativePrefix + canonicalPath.removePrefix("$documentsPath/")
        } else {
            canonicalPath
        }
    }
}

/**
 * Copies audio found by a linked-folder scan into app-owned storage.
 *
 * Linked folders are book roots: their audio must never become generic
 * library rows. Staging the bytes under Imports keeps playback working when
 * the provider scope is not held, and gives repeated scans a stable path to
 * de-duplicate against.
 */
private fun stageIosFolderAudiobooks(
    folderName: String,
    files: List<SharedFolderScannedFile>,
    folderRoot: String,
    knownSources: Set<String>,
): List<IosImportedFile> {
    val importsRoot = iosImportsDirectoryPath() ?: return emptyList()
    val fileManager = NSFileManager.defaultManager
    val safeFolder = folderName
        .replace(Regex("""[^A-Za-z0-9._ -]"""), "_")
        .trim()
        .take(80)
        .ifBlank { "Folder" }
    return files.mapNotNull { file ->
        if (!SharedAudiobookFormats.supportsFileName(file.name)) return@mapNotNull null
        val relative = file.relativePath
            .split('/')
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/")
        if (relative.isBlank()) return@mapNotNull null
        val destination = "$importsRoot/FolderAudio/$safeFolder/$relative"
        if (destination.stableIosImportedFilePath() in knownSources) return@mapNotNull null
        val source = "$folderRoot/$relative"
        if (!fileManager.fileExistsAtPath(source)) return@mapNotNull null
        val parent = destination.substringBeforeLast('/', missingDelimiterValue = "")
        if (parent.isNotBlank()) {
            fileManager.createDirectoryAtPath(
                path = parent,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
        }
        if (fileManager.fileExistsAtPath(destination)) {
            val currentSize = (fileManager.attributesOfItemAtPath(destination, error = null)
                ?.get(NSFileSize) as? NSNumber)?.longLongValue
            if (file.size <= 0L || currentSize == file.size) {
                return@mapNotNull IosImportedFile(
                    name = file.name,
                    path = destination,
                    sourceFolder = folderName,
                    contentId = "folder-audio:${folderName.normalizedId()}:$relative",
                    relativePath = relative,
                    fileSize = file.size,
                    lastModifiedTimestamp = file.lastModified,
                )
            }
            fileManager.removeItemAtPath(destination, error = null)
        }
        if (!fileManager.copyItemAtPath(source, toPath = destination, error = null)) {
            return@mapNotNull null
        }
        IosImportedFile(
            name = file.name,
            path = destination,
            sourceFolder = folderName,
            contentId = "folder-audio:${folderName.normalizedId()}:$relative",
            relativePath = relative,
            fileSize = file.size,
            lastModifiedTimestamp = file.lastModified,
        )
    }
}

private fun String.canonicalIosFilePath(): String =
    when {
        startsWith("/private/var/") -> removePrefix("/private")
        startsWith("/private/tmp/") -> removePrefix("/private")
        else -> this
    }

private fun String.resolvedIosCoverPath(): String {
    if (startsWith(IosCoversRelativePrefix)) {
        return iosCoversDirectoryPath()?.let { coversPath ->
            "$coversPath/${substringAfter(IosCoversRelativePrefix)}"
        } ?: this
    }
    val canonicalPath = canonicalIosFilePath()
    if (NSFileManager.defaultManager.fileExistsAtPath(canonicalPath)) return canonicalPath
    val fileName = substringAfterLast('/').takeIf { it.isNotBlank() } ?: return this
    return iosCoversDirectoryPath()
        ?.let { "$it/$fileName" }
        ?.takeIf(NSFileManager.defaultManager::fileExistsAtPath)
        ?: this
}

/**
 * The cover path only if it actually points at a file on this device.
 *
 * Covers sync as a portable path *reference*, not as bytes, so a device that
 * receives a book has a cover path naming a file it does not have. Returning
 * that unusable reference made the cover look present: the extraction queue
 * gates on `coverImagePath.isNullOrBlank()`, so a non-blank-but-dead path
 * permanently skipped cover generation and the grid stayed empty until the book
 * was re-imported. Reporting "no cover" instead lets extraction run and
 * generate a local one.
 */
private fun String.resolvedIosCoverPathOrNull(): String? {
    val resolved = resolvedIosCoverPath()
    val exists = NSFileManager.defaultManager.fileExistsAtPath(resolved)
    // A cover dropped here is invisible downstream: the book simply renders with
    // no image and no error. Log the raw reference too, because a synced relative
    // "Covers/x.png" that resolves to the wrong container is the likely culprit.
    if (!exists) {
        IosDiagnosticLogStore.record(
            LIBRARY_COVER_LOG_TAG,
                "resolve.drop raw=$this resolved=$resolved exists=false",
        )
    }
    return resolved.takeIf { exists }
}

private fun String.stableIosCoverPath(): String {    val canonicalPath = canonicalIosFilePath()
    val coversPath = iosCoversDirectoryPath()?.canonicalIosFilePath() ?: return canonicalPath
    return if (canonicalPath.startsWith("$coversPath/")) {
        IosCoversRelativePrefix + canonicalPath.removePrefix("$coversPath/")
    } else {
        canonicalPath
    }
}

private fun iosDocumentsDirectoryPath(): String? {
    return (NSFileManager.defaultManager.URLsForDirectory(
        directory = NSDocumentDirectory,
        inDomains = NSUserDomainMask
    ).firstOrNull() as? NSURL)?.path
}

private fun iosCoversDirectoryPath(): String? {
    val appSupport = (NSFileManager.defaultManager.URLsForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomains = NSUserDomainMask,
    ).firstOrNull() as? NSURL) ?: return null
    return appSupport.URLByAppendingPathComponent("Covers", isDirectory = true)?.path?.canonicalIosFilePath()
}

private fun iosImportsDirectoryPath(): String? {
    val appSupport = NSFileManager.defaultManager.URLsForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomains = NSUserDomainMask
    ).firstOrNull() as? NSURL
    val importsDirectory = appSupport?.URLByAppendingPathComponent("Imports", isDirectory = true)
    importsDirectory?.path?.let { path ->
        NSFileManager.defaultManager.createDirectoryAtPath(
            path = path,
            withIntermediateDirectories = true,
            attributes = null,
            error = null
        )
    }
    return importsDirectory?.path
}

private fun loadPersistedIosPdfReaderState(book: BookItem): SharedPdfReaderState? {
    loadPersistedIosPdfReaderStateFromDefaults(book)?.let { return it }
    val sidecarData = IosPdfCloudSidecarStore.read(book.id)
    val sidecar = SharedPdfCloudSidecarCodec.decode(
        rawDataJson = sidecarData,
        fallbackPageCount = 1,
        fallbackPageIndex = book.lastPageIndex ?: 0,
    ) ?: return null
    val legacyBookmarks = decodeLegacyIosPdfBookmarks(sidecarData)
    val restored = sidecar.readerState ?: SharedPdfReaderState.initial(
        pageCount = 1,
        initialPageIndex = book.lastPageIndex ?: 0,
    ).copy(
        bookmarks = legacyBookmarks,
        annotations = sidecar.annotations,
        richTextDocumentJson = sidecar.richTextDocumentJson.orEmpty(),
    )
    persistIosPdfReaderState(book, restored)
    sidecar.modifiedTimestamp.takeIf { it > 0L }?.let { timestamp ->
        NSUserDefaults.standardUserDefaults.setInteger(
            value = timestamp,
            forKey = book.iosPdfSidecarTimestampKey(),
        )
    }
    return restored
}

private fun loadPersistedIosPdfReaderStateFromDefaults(book: BookItem): SharedPdfReaderState? {
    val defaults = NSUserDefaults.standardUserDefaults
    val stableKey = book.iosPdfReaderStateKey()
    book.iosPdfReaderStateDefaultsKeys().forEach { key ->
        val encoded = defaults.stringForKey(key) ?: return@forEach
        val decoded = SharedPdfReaderStateSerializer.decode(
            raw = encoded,
            fallbackPageCount = 1,
            fallbackPageIndex = book.lastPageIndex ?: 0,
        ) ?: return@forEach
        if (key != stableKey) {
            // v1 used the path as the key when available.  Paths can change
            // after an import/move, so copy the first valid legacy value to
            // the id-based key before removing the old alias.
            defaults.setObject(encoded, forKey = stableKey)
            defaults.removeObjectForKey(key)
        }
        return decoded
    }
    return null
}

private fun persistIosPdfReaderState(book: BookItem, state: SharedPdfReaderState) {
    val encoded = SharedPdfReaderStateSerializer.encode(state)
    NSUserDefaults.standardUserDefaults.setObject(encoded, forKey = book.iosPdfReaderStateKey())
}

/** Writes the portable PDF sidecar synchronously at a lifecycle boundary. */
private fun persistIosPdfSidecarNow(book: BookItem, state: SharedPdfReaderState) {
    persistIosPdfReaderState(book, state)
    val existingData = IosPdfCloudSidecarStore.read(book.id)
    val existingTimestamp = SharedPdfCloudSidecarCodec.decode(
        rawDataJson = existingData,
        fallbackPageCount = 1,
        fallbackPageIndex = book.lastPageIndex ?: 0,
    )?.modifiedTimestamp ?: 0L
    val previousTimestamp = NSUserDefaults.standardUserDefaults.integerForKey(
        book.iosPdfSidecarTimestampKey()
    )
    val modifiedTimestamp = maxOf(
        currentTimestamp(),
        existingTimestamp + 1L,
        previousTimestamp + 1L,
    )
    val localData = SharedPdfCloudSidecarCodec.encode(
        bookId = book.id,
        state = state,
        sourceFingerprint = book.iosPdfSourceFingerprint(),
        modifiedTimestamp = modifiedTimestamp,
        existingDataJson = existingData,
    )
    val mergedData = existingData?.let { existing ->
        SharedPdfCloudSidecarCodec.merge(
            localDataJson = localData,
            remoteDataJson = existing,
            preferRemoteOnConflict = false,
            fallbackPageCount = 1,
            fallbackPageIndex = book.lastPageIndex ?: 0,
        )
    } ?: localData
    IosPdfCloudSidecarStore.write(book.id, mergedData)
    NSUserDefaults.standardUserDefaults.setInteger(
        value = modifiedTimestamp,
        forKey = book.iosPdfSidecarTimestampKey(),
    )
}

private fun BookItem.iosPdfReaderStateKey(): String =
    IosPdfReaderStateDefaultsPrefix + id.normalizedId()

/** Stable id key first, followed by every v1 key that could contain this book. */
internal fun BookItem.iosPdfReaderStateDefaultsKeys(): List<String> {
    return buildList {
        add(IosPdfReaderStateDefaultsPrefix + id.normalizedId())
        add(IosPdfLegacyReaderStateDefaultsPrefix + id.normalizedId())
        path?.let { add(IosPdfLegacyReaderStateDefaultsPrefix + it.normalizedId()) }
    }.distinct()
}

private fun BookItem.iosPdfSidecarTimestampKey(): String {
    return IosPdfReaderSidecarTimestampDefaultsPrefix + id.normalizedId()
}

private fun BookItem.iosPdfSourceFingerprint(): String {
    return "${fileSize.coerceAtLeast(0L)}:${fileContentModifiedTimestamp.coerceAtLeast(0L)}"
}

/**
 * Converts the Android PDF bookmark field when an old sidecar or library
 * snapshot is opened on iOS.  PDF bookmarks historically lived outside the
 * shared BookItem model, so unknown fields must be read before the snapshot
 * decoder discards them.
 */
internal fun decodeLegacyIosPdfBookmarks(rawDataJson: String?): List<SharedPdfBookmark> {
    val root = runCatching {
        IosReaderJson.parseToJsonElement(rawDataJson.orEmpty()).jsonObject
    }.getOrNull() ?: return emptyList()
    val data = root["data"]
        ?.takeUnless { it is JsonNull }
        ?.let { runCatching { it.jsonObject }.getOrNull() }
        ?: root
    val bookmarkElement = data["bookmarksJson"] ?: data["bookmarks"] ?: return emptyList()
    val rawBookmarks = runCatching { bookmarkElement.jsonPrimitive.contentOrNull }.getOrNull()
        ?: bookmarkElement.toString()
    return LegacyPdfPageBookmarkCodec.decode(rawBookmarks)
        .asSequence()
        .filter { it.pageIndex >= 0 }
        .map { bookmark ->
            SharedPdfBookmark(
                pageIndex = bookmark.pageIndex,
                label = bookmark.title.trim().ifBlank { "Page ${bookmark.pageIndex + 1}" },
                createdAt = 0L,
            )
        }
        .distinctBy { it.pageIndex }
        .sortedBy { it.pageIndex }
        .toList()
}

internal fun decodeLegacyIosPdfBookmarksByBookId(rawSnapshotJson: String?): Map<String, List<SharedPdfBookmark>> {
    val root = runCatching {
        IosReaderJson.parseToJsonElement(rawSnapshotJson.orEmpty()).jsonObject
    }.getOrNull() ?: return emptyMap()
    return root["books"]
        ?.let { runCatching { it.jsonArray }.getOrNull() }
        .orEmpty()
        .mapNotNull { bookElement ->
            val book = runCatching { bookElement.jsonObject }.getOrNull() ?: return@mapNotNull null
            val bookId = book["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val bookmarks = decodeLegacyIosPdfBookmarks(bookElement.toString())
            bookmarks.takeIf { it.isNotEmpty() }?.let { bookId to it }
        }
        .toMap()
}

/**
 * Adds portable PDF sidecars to the ordinary library snapshot.  The library
 * record remains the source of truth for book metadata; the sidecar carries
 * the PDF document state that is too rich for that record (annotations,
 * inserted pages, and rich text).
 */
private fun SharedReaderScreenState.toIosCloudSnapshot(): SharedLibrarySnapshot {
    val snapshot = toSharedMobileLibrarySnapshot()
    val sidecars = rawLibraryBooks.asSequence()
        .filter { it.type == FileType.PDF }
        .mapNotNull { book ->
            val existingData = IosPdfCloudSidecarStore.read(book.id)
            val existingPayload = SharedPdfCloudSidecarCodec.decode(
                rawDataJson = existingData,
                fallbackPageCount = 1,
                fallbackPageIndex = book.lastPageIndex ?: 0,
            )
            val persistedState = loadPersistedIosPdfReaderStateFromDefaults(book)
                ?: existingPayload?.readerState
            if (persistedState == null && existingData.isNullOrBlank()) return@mapNotNull null
            val timestamp = maxOf(
                NSUserDefaults.standardUserDefaults.integerForKey(book.iosPdfSidecarTimestampKey()),
                existingPayload?.modifiedTimestamp ?: 0L,
                book.readingPositionModifiedTimestamp,
                book.timestamp,
                1L,
            )
            val data = persistedState?.let { state ->
                SharedPdfCloudSidecarCodec.encode(
                    bookId = book.id,
                    state = state,
                    sourceFingerprint = book.iosPdfSourceFingerprint(),
                    modifiedTimestamp = timestamp,
                    existingDataJson = existingData,
                )
            } ?: existingData ?: return@mapNotNull null
            SharedPdfCloudSidecarSnapshot(
                bookId = book.id,
                timestamp = timestamp,
                data = data,
            )
        }
        .toList()
    return snapshot.copy(pdfSidecars = sidecars)
}

private fun loadPersistedIosEpubBookState(book: BookItem): BookItem {
    val restoreMark = sharedEpubOpenTraceMark()
    var encodedChars = 0
    try {
        val encoded = NSUserDefaults.standardUserDefaults.stringForKey(book.iosEpubReaderStateKey())
        encodedChars = encoded?.length ?: 0
        if (encoded == null) {
            logEpubPositionSave("event=restore_empty bookId=${book.id}")
            return book
        }
        val decoded = SharedLibrarySnapshotJson.decodeOrEmpty(encoded).books.firstOrNull()
        if (decoded == null) {
            logEpubPositionSave("event=restore_decode_empty bookId=${book.id} encodedChars=$encodedChars")
            return book
        }
        val normalized = decoded.migrateAndroidEpubFormatSettings()
        val restored = book.withNewerReaderSession(normalized)
        if (normalized != decoded) {
            persistIosEpubBookState(normalized)
        }
        logEpubPositionSave(
            "event=restore bookId=${book.id} keptCurrent=${restored === book} " +
                "hasPosition=${restored.readerPosition != null} " +
                "restored=${restored.readerPosition.epubPositionSummary()} lastPage=${restored.lastPageIndex}"
        )
        return restored
    } finally {
        sharedEpubOpenTrace { "library persistedStateRestore bookId=${book.id} encodedChars=$encodedChars ms=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(restoreMark))}" }
    }
}

private fun persistIosEpubBookState(book: BookItem) {
    val encoded = SharedLibrarySnapshotJson.encode(SharedLibrarySnapshot(books = listOf(book)))
    NSUserDefaults.standardUserDefaults.setObject(encoded, forKey = book.iosEpubReaderStateKey())
    persistIosFolderSidecar(book)
}

/**
 * Writes a folder book's sidecar so its reading state travels with the file.
 *
 * Android parity: `RecentFilesRepository.syncLocalMetadataToFolder` on reader
 * close, and on a custom rename. The same "not dirty means no sidecar" gate
 * applies, so a book that was merely opened and closed leaves no litter.
 *
 * Failures are logged and swallowed. The in-memory and snapshot state is
 * already correct, and a sidecar that cannot be written must not interrupt
 * reading — the next close will retry.
 */
private fun persistIosFolderSidecar(book: BookItem) {
    val folderName = book.sourceFolder?.takeIf { it.isNotBlank() } ?: return
    if (!SharedIosBookSourceRef.isProviderRef(book.path)) return
    val metadata = book.toSharedFolderBookMetadata() ?: return
    // Hold scope across the write; resolving first then writing after stop is
    // the device-only failure. Android writes through its held SAF grant.
    val written = withIosFolderScope(folderName) { folderRoot ->
        IosFolderSidecarStore.writeMetadata(folderRoot, metadata)
    }
    if (written == null) {
        IosDiagnosticLogStore.record(
            LOCAL_FOLDER_SCAN_LOG_TAG,
            "sidecar.skip folder=$folderName id=${book.id} reason=unresolved",
        )
        return
    }
    if (written) {
        IosDiagnosticLogStore.record(
            LOCAL_FOLDER_SCAN_LOG_TAG,
            "sidecar.written folder=$folderName id=${book.id}",
        )
    } else {
        IosDiagnosticLogStore.record(
            LOCAL_FOLDER_SCAN_LOG_TAG,
            "sidecar.write_failed folder=$folderName id=${book.id}",
        )
    }
}

private fun BookItem.iosEpubReaderStateKey(): String {
    return IosEpubReaderStateDefaultsPrefix + id.normalizedId()
}

private fun String.escapePersistedValue(): String {
    return buildString {
        this@escapePersistedValue.forEach { char ->
            when (char) {
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                else -> append(char)
            }
        }
    }
}

private fun String.unescapePersistedValue(): String {
    return buildString {
        var index = 0
        while (index < this@unescapePersistedValue.length) {
            val char = this@unescapePersistedValue[index]
            if (char == '\\' && index + 1 < this@unescapePersistedValue.length) {
                when (val next = this@unescapePersistedValue[index + 1]) {
                    '\\' -> append('\\')
                    't' -> append('\t')
                    'n' -> append('\n')
                    else -> append(next)
                }
                index += 2
            } else {
                append(char)
                index += 1
            }
        }
    }
}

private fun String.splitEscapedTab(): List<String> {
    val parts = mutableListOf<String>()
    val current = StringBuilder()
    var index = 0
    while (index < length) {
        val char = this[index]
        if (char == '\\' && index + 1 < length) {
            current.append(char)
            current.append(this[index + 1])
            index += 2
        } else if (char == '\t') {
            parts += current.toString()
            current.clear()
            index += 1
        } else {
            current.append(char)
            index += 1
        }
    }
    parts += current.toString()
    return parts
}

fun readerComposeViewController(
    bridge: ReaderIosBridge,
    onImportBooks: () -> Unit,
    onImportAudiobookFile: () -> Unit,
    onImportAudiobookMultiple: () -> Unit,
    onImportAudiobookFolder: () -> Unit,
    onImportFolder: () -> Unit,
    onRefreshFolders: () -> Unit,
    onImportFonts: () -> Unit,
    onImportCover: () -> Unit,
    onRemoveFolder: (String) -> Unit,
): UIViewController = ComposeUIViewController {
    ReaderIosApp(
        bridge = bridge,
        onImportBooks = onImportBooks,
        onImportAudiobookFile = onImportAudiobookFile,
        onImportAudiobookMultiple = onImportAudiobookMultiple,
        onImportAudiobookFolder = onImportAudiobookFolder,
        onImportFolder = onImportFolder,
        onRefreshFolders = onRefreshFolders,
        onImportFonts = onImportFonts,
        onImportCover = onImportCover,
        onRemoveFolder = onRemoveFolder,
    )
}

@Composable
private fun ReaderIosApp(
    bridge: ReaderIosBridge,
    onImportBooks: () -> Unit,
    onImportAudiobookFile: () -> Unit,
    onImportAudiobookMultiple: () -> Unit,
    onImportAudiobookFolder: () -> Unit,
    onImportFolder: () -> Unit,
    onRefreshFolders: () -> Unit,
    onImportFonts: () -> Unit,
    onImportCover: () -> Unit,
    onRemoveFolder: (String) -> Unit,
) {
    val persistedLibrary = remember { loadIosLibrarySnapshotWithDefaultTags() }
    val loadedState = remember {
        persistedLibrary.toSharedMobileReaderState()
            .withoutLegacyIosImportsFolder()
            .copy(isSyncEnabled = loadIosSyncEnabled())
    }
    val pendingExternalCleanup = remember { loadPendingIosExternalFileRemoval() }
    val persistedState = remember {
        pendingExternalCleanup?.let { pending ->
            pending.path?.let { bridge.removeImportedFiles(listOf(it)) }
            clearPendingIosExternalFileRemoval()
            clearIosReaderSession()
            loadedState.removeIosBooks(setOf(pending.bookId))
        } ?: loadedState
    }
    val restoredLibraryNavigation = remember { loadIosMobileLibraryNavigation() }
    val navigatedState = remember {
        persistedState.withRestoredMobileLibraryNavigation(
            restoredShelfId = restoredLibraryNavigation.shelfId,
            restoredIsAddingBooks = restoredLibraryNavigation.isAddingBooks,
            restoredAddBooksSource = restoredLibraryNavigation.addBooksSource,
        )
    }
    val persistedPdfSplitWorkspace = remember { loadIosPdfSplitWorkspace() }
    val restoredPdfSplitRecovery = remember {
        if (persistedPdfSplitWorkspace.isOpen && navigatedState.rawLibraryBooks.isEmpty()) {
            // The library snapshot can be hydrated after the workspace
            // preference during a cold start. Keep the durable split request
            // pending until we have a real inventory to classify as missing.
            IosPdfSplitWorkspaceRecovery(
                workspace = PdfSplitWorkspaceState(),
                missingPanes = emptySet(),
            )
        } else {
            restoreIosPdfSplitWorkspaceWithRecovery(
                persisted = persistedPdfSplitWorkspace,
                books = navigatedState.rawLibraryBooks,
            )
        }
    }
    val restoredPdfSplitWorkspace = restoredPdfSplitRecovery.workspace
    val restoredReaderBook = remember {
        // The persisted session survives this check, so re-selecting "reopen the last book" later
        // still resumes what was being read.
        if (mobileStartupBehaviorAllowsReaderRestore(loadIosStartupBehavior())) {
            loadIosReaderSessionBook(navigatedState.rawLibraryBooks)
        } else {
            null
        }
    }
    val initialReaderBook = remember(restoredPdfSplitWorkspace, restoredReaderBook) {
        restoredPdfSplitWorkspace.exitTargetDocument
            ?.let { resolveIosPdfSplitBook(it, navigatedState.rawLibraryBooks) }
            ?: restoredReaderBook
    }
    var state by remember {
        mutableStateOf(initialReaderBook?.let(navigatedState::withRestoredMobileReaderSession) ?: navigatedState)
    }
    val readerAiSettingsStore = remember { IosReaderAiSettingsStore() }
    var readerAiSettings by remember { mutableStateOf(readerAiSettingsStore.load()) }
    val effectiveReaderAiSettings = readerAiSettings.copy(
        hideReaderAiFeatures = readerAiSettings.hideReaderAiFeatures || state.hideReaderAi,
        serverBackedReaderAiFeatures = bridge.accountState.uid != null,
        serverBackedCloudTts = bridge.accountState.uid != null,
    ).sanitized()
    // Android parity (AiVoicesTab catalog): the reader TTS sheet lists the
    // same Fish catalog as AI settings, so the fetch lives at top scope and
    // both surfaces share one cached list, favorites, and language filter.
    var iosReaderFishVoices by remember { mutableStateOf(emptyList<com.aryan.reader.shared.ReaderFishVoice>()) }
    var iosReaderFishVoicesLoading by remember { mutableStateOf(false) }
    var iosFavoriteCloudVoices by remember { mutableStateOf(iosLoadTtsFavoriteVoices()) }
    var iosCloudVoiceLanguage by remember { mutableStateOf(iosLoadFishLanguageFilter()) }
    LaunchedEffect(
        effectiveReaderAiSettings.fishKey,
        bridge.accountState.uid,
        bridge.accountState.authToken,
    ) {
        iosReaderFishVoicesLoading = true
        iosReaderFishVoices = iosFetchFishVoices(
            fishKey = effectiveReaderAiSettings.fishKey,
            workerBaseUrl = IOS_TTS_WORKER_URL,
            authToken = bridge.accountState.authToken,
        )
        iosReaderFishVoicesLoading = false
    }
    // Android parity (AiVoicesTab source rule): Gemini BYOK backends keep the
    // static prebuilt list; every other backend shows the Fish catalog.
    val iosExpectFishVoices: Boolean = with(effectiveReaderAiSettings) {
        isFishByokTtsAvailable || (!isGeminiRestByokTtsAvailable && !isByokCloudTtsAvailable)
    }
    val readerAiAdapter = remember(
        bridge,
        effectiveReaderAiSettings,
        bridge.accountState.uid,
        bridge.accountState.authToken,
        state.isProUser,
        state.credits,
        bridge.readerAiNetworkAvailable,
    ) {
        // Attestation rides the bridge-cached token Swift pushes on each
        // auth (re)publish (top-level provider in IosReaderAiAdapters.kt).
        iosAppCheckTokenProvider = { bridge.freshAppCheckToken() }
        IosReaderAiAdapter(
            settingsProvider = { effectiveReaderAiSettings },
            accountStateProvider = {
                IosReaderAiAccountState(
                    isSignedIn = bridge.accountState.uid != null,
                    isProUser = state.isProUser,
                    credits = state.credits,
                    walletMicros = state.walletMicros,
                    walletMigrated = state.walletMigrated,
                )
            },
            authTokenProvider = { bridge.accountState.authToken },
            networkAccess = { bridge.readerAiNetworkAvailable },
            // Android parity (EpubReaderAi usage): per-result cost /
            // free-remaining feeds the result badge only. The global balance
            // is owned by entitlements (StoreKit push + foreground refresh),
            // never overwritten by a single result's free-remaining count.
            onUsageReported = { },
        )
    }
    // Android parity: the TTS model picker is the Gemini ListModels response,
    // not a hardcoded list. Fish base models are not exposed by its API, so
    // those come from "Add TTS model" (id + name).
    var iosGeminiTtsOptions by remember { mutableStateOf(emptyList<com.aryan.reader.shared.ReaderAiModelOption>()) }
    LaunchedEffect(effectiveReaderAiSettings.geminiKey) {
        iosGeminiTtsOptions = readerAiAdapter.fetchGeminiTtsModels(effectiveReaderAiSettings.geminiKey)
    }
    val readerCloudTts = remember { IosSharedMobileCloudTts() }
    DisposableEffect(readerCloudTts) {
        onDispose { readerCloudTts.release() }
    }
    fun updateCloudTtsMode(enabled: Boolean) {
        // Toggling cloud on must not clobber the backend choice: keep the
        // current model when it already names a cloud backend (e.g. Fish),
        // otherwise use the first model Gemini's ListModels exposed. The model
        // list is never hardcoded; when the API has not answered yet the mode
        // stays off until the user picks one.
        val currentModel = effectiveReaderAiSettings.ttsModel
        val updated = readerAiSettings.copy(
            ttsModel = if (enabled) {
                if (effectiveReaderAiSettings.isCloudTtsModelEnabled(currentModel)) currentModel
                else iosGeminiTtsOptions.firstOrNull()?.id.orEmpty()
            } else "",
        ).sanitized()
        readerAiSettings = updated
        readerAiSettingsStore.save(updated)
    }
    fun updateCloudTtsVoice(identifier: String) {
        val updated = readerAiSettings.copy(ttsSpeakerId = identifier).sanitized()
        readerAiSettings = updated
        readerAiSettingsStore.save(updated)
    }
    LaunchedEffect(
        effectiveReaderAiSettings,
        bridge.accountState.uid,
        bridge.accountState.authToken,
        state.isProUser,
        state.credits,
        state.walletMicros,
        state.walletMigrated,
    ) {
        readerCloudTts.configure(
            settings = effectiveReaderAiSettings,
            isSignedIn = bridge.accountState.uid != null,
            isProUser = state.isProUser,
            credits = state.credits,
            authToken = bridge.accountState.authToken,
            // TTS proxy, not the AI worker: the AI host serves /define,
            // /summarize and /recap and 404s /v2/tts*, which is exactly the
            // failure this line used to produce (2026-10-11 device pass).
            workerUrl = IOS_TTS_WORKER_URL,
            walletMicros = state.walletMicros,
            walletMigrated = state.walletMigrated,
        )
    }
    var readerExtrasState by remember { mutableStateOf(com.aryan.reader.shared.ReaderExtrasState()) }
    var readerAiJob by remember { mutableStateOf<Job?>(null) }
    val readerAiAvailable = readerAiAdapter.isAvailable
    LaunchedEffect(state) {
        // Debounced: rapid state churn coalesces into one durable write per window.
        IosLibrarySnapshotPersister.schedule(this, state)
    }
    var pdfSplitWorkspace by remember { mutableStateOf(restoredPdfSplitWorkspace) }
    var pendingPdfSplitWorkspaceRestore by remember {
        mutableStateOf(persistedPdfSplitWorkspace.takeIf {
            it.isOpen && !restoredPdfSplitWorkspace.isOpen && !restoredPdfSplitRecovery.hasMissingPanes
        })
    }
    LaunchedEffect(bridge.localCloudDataClearEvent) {
        if (bridge.localCloudDataClearEvent <= 0) return@LaunchedEffect
        clearIosReaderSession()
        pdfSplitWorkspace = PdfSplitWorkspaceState()
        pendingPdfSplitWorkspaceRestore = null
        state = state.copy(
            selectedBookId = null,
            selectedUriString = null,
            selectedFileType = null,
            audiobooks = emptyList(),
            shelves = emptyList(),
            syncedFolders = emptyList(),
            isSyncEnabled = false,
            isFolderSyncEnabled = false,
            selectedBookIds = emptySet(),
            selectedShelfIds = emptySet(),
            booksAvailableForAdding = emptyList(),
            downloadingBookIds = emptySet(),
            uploadingBookIds = emptySet(),
            recentBooks = emptyList(),
            libraryBooks = emptyList(),
            rawLibraryBooks = emptyList(),
            cloudBookTombstones = emptyList(),
            pinnedHomeBookIds = emptySet(),
            pinnedLibraryBookIds = emptySet(),
            openTabIds = emptyList(),
            openTabs = emptyList(),
            activeTabBookId = null,
            customFonts = emptyList(),
            allTags = emptyList(),
        )
    }
    var splitRecoveryMessagePending by remember {
        mutableStateOf(restoredPdfSplitRecovery.hasMissingPanes)
    }
    var splitRecoveryHadSurvivor by remember {
        mutableStateOf(restoredPdfSplitRecovery.survivingDocument != null)
    }
    LaunchedEffect(pdfSplitWorkspace, pendingPdfSplitWorkspaceRestore) {
        // Do not erase a split preference while waiting for the first library
        // snapshot. Once a user action or a completed restore clears the
        // pending value, closed workspaces are removed normally.
        if (pdfSplitWorkspace.isOpen || pendingPdfSplitWorkspaceRestore == null) {
            persistIosPdfSplitWorkspace(pdfSplitWorkspace)
        }
    }
    LaunchedEffect(state.viewingShelfId, state.isAddingBooksToShelf, state.addBooksSource) {
        persistIosMobileLibraryNavigation(state)
    }
    val audiobookPlayer = remember { IosAudiobookPlayback(bridge) }
    DisposableEffect(audiobookPlayer) {
        bridge.setAudiobookPositionPersistenceHandler { snapshot ->
            val bookId = snapshot.bookId ?: return@setAudiobookPositionPersistenceHandler
            state = state.withAudiobookPosition(
                bookId = bookId,
                positionMs = snapshot.positionMs,
                durationMs = snapshot.durationMs,
                speed = snapshot.speed,
                lastListenedAt = currentTimestamp(),
            )
        }
        onDispose {
            bridge.setAudiobookPositionPersistenceHandler(null)
        }
    }
    // One shared engine for both the in-book reader and audiobook Listen, exactly as
    // Android's BookTtsSessionCoordinator shares the reader's TtsPlaybackManager.
    val readerTtsEngine = rememberSharedMobileEpubLocalTts()
    // EPUB media overlay narration. App-level, not reader-level, for the same reason the audiobook
    // player is: the arbiter below has to be able to stop narration from a surface that is not the
    // reader, and an engine the reader owned could not be stopped from elsewhere. Listen narration
    // drives this same engine through its own session; last starter owns continuation.
    val mediaOverlayEngine = remember { IosSharedMediaOverlayPlayback(bridge) }
    DisposableEffect(mediaOverlayEngine) {
        // Native reports are delivered through the bridge, and the bridge has to reach *this* engine
        // — the one the arbiter stops. A lookup instead of a registration would be a second engine.
        bridge.mediaOverlayEngine = mediaOverlayEngine
        onDispose {
            bridge.mediaOverlayEngine = null
            mediaOverlayEngine.release()
        }
    }
    val ttsListenController = remember {
        IosBookTtsListeningController(
            localEngine = readerTtsEngine,
            cloudTts = if (IosFeatureGating.SHOW_CLOUD_TTS) readerCloudTts else null,
            initialCloudVoiceIdentifier = effectiveReaderAiSettings.ttsSpeakerId,
            // Tri-state: absent key follows the reader, any stored pick is pinned.
            // Android benchmark: `loadListenTtsMode`.
            initialCloudModeEnabled = ReaderTtsEngineOverride.resolveEngineMode(
                isOverrideStored = NSUserDefaults.standardUserDefaults
                    .objectForKey(IOS_LISTEN_TTS_ENGINE_MODE_KEY) != null,
                storedOverride = NSUserDefaults.standardUserDefaults
                    .stringForKey(IOS_LISTEN_TTS_ENGINE_MODE_KEY),
                readerCloudModeEnabled = effectiveReaderAiSettings.isCloudTtsModelEnabled(),
                cloudAvailable = IosFeatureGating.SHOW_CLOUD_TTS,
            ) == ReaderTtsEngineOverride.CLOUD,
            onCloudModeChanged = { cloudEnabled ->
                NSUserDefaults.standardUserDefaults.setObject(
                    ReaderTtsEngineOverride.encodeEngineMode(cloudEnabled),
                    forKey = IOS_LISTEN_TTS_ENGINE_MODE_KEY,
                )
            },
            overlayEngine = mediaOverlayEngine,
        )
    }
    // The shared cloud sheet owns the cloud voice; the controller applies it to each new session
    // rather than overriding it, matching Android's split between a native Listen voice and the
    // shared cloud speaker. Syncs the reader's speaker only while Listen follows it — once Listen
    // picks its own cloud voice the override wins and reader edits stop reaching it.
    LaunchedEffect(effectiveReaderAiSettings.ttsSpeakerId) {
        ttsListenController.inheritCloudVoiceIdentifier(effectiveReaderAiSettings.ttsSpeakerId)
    }

    // Listen's first session for a book starts at the reader's stored rate/pitch (Android seeds
    // its per-book row from `loadTtsSpeechRate`/`loadTtsPitch`); Listen's own slider changes then
    // only touch that session's saved progress.
    LaunchedEffect(ttsListenController, readerTtsEngine.speechRate, readerTtsEngine.speechPitch) {
        ttsListenController.setReaderSpeedPitch(readerTtsEngine.speechRate, readerTtsEngine.speechPitch)
    }

    DisposableEffect(ttsListenController) { onDispose(ttsListenController::release) }

    // Single arbiter for every "one surface claimed the audio output" decision. Callers below
    // state intent and never name an engine to stop; the decision itself is
    // `sharedListeningYield`, which cannot express stopping a surface's own new session.
    val listeningArbiter = remember(
        ttsListenController,
        audiobookPlayer,
        readerTtsEngine,
        readerCloudTts,
        mediaOverlayEngine
    ) {
        SharedListeningArbiter(
            listenEngine = { ttsListenController.sessionEngine },
            stopAudiobook = { audiobookPlayer.stop() },
            stopListen = { ttsListenController.stop() },
            releaseListen = { ttsListenController.releaseForHandoff() },
            stopReaderLocal = { readerTtsEngine.stop() },
            stopReaderCloud = { readerCloudTts.stop() },
            stopMediaOverlay = { mediaOverlayEngine.stop() },
            stopListenOverlay = { ttsListenController.stopOverlayForHandoff() },
        )
    }
    // Android parity (sharedListeningHandoff): cloud read-aloud wins the audio output — stop
    // competing playback when it starts producing audio. The arbiter skips Listen when Listen's
    // own cloud session is what started playing, which is the case that used to cancel itself.
    LaunchedEffect(readerCloudTts.state.isPlaying, readerCloudTts.playbackSource) {
        if (readerCloudTts.state.isPlaying) {
            // The owner comes from the engine's surface tag, not from "the cloud engine is
            // playing": Listen drives this same engine, so a Listen cloud session would otherwise
            // look like a handoff and release itself.
            listeningArbiter.onTtsSessionActivated(
                owner = sharedListeningSurfaceForTag(readerCloudTts.playbackSource),
                engine = SharedTtsEngine.CLOUD,
            )
        }
    }
    // Same rule for the device voice. Only the cloud engine was wired here, so starting local
    // read-aloud while an audiobook (or Listen) was playing left both streams talking at once.
    // The owner still comes from the surface tag: Listen's local session runs on this same engine
    // object, and without the tag it would release itself the moment it started speaking.
    LaunchedEffect(readerTtsEngine.state, readerTtsEngine.playbackSource) {
        if (readerTtsEngine.state != SharedMobileEpubLocalTtsState.SPEAKING) return@LaunchedEffect
        listeningArbiter.onTtsSessionActivated(
            owner = sharedListeningSurfaceForTag(readerTtsEngine.playbackSource),
            engine = SharedTtsEngine.LOCAL,
        )
    }
    val audiobookPlaybackSnapshot = bridge.audiobookPlaybackSnapshot
    // What the reader must keep audible and must not talk over. Publisher narration is left out
    // on purpose: in this route the reader is the narration's own host, and its chrome already
    // shows that session, so counting it here would put two bars on the same screen.
    val nowListening = sharedNowListeningBarState(
        audiobook = audiobookPlaybackSnapshot,
        listenTts = ttsListenController.nowListeningSnapshot(),
        narration = null,
    )
    var lastAudiobookPersistAt by remember { mutableStateOf(0L) }
    LaunchedEffect(audiobookPlaybackSnapshot) {
        val snapshot = audiobookPlaybackSnapshot
        val bookId = snapshot.bookId ?: return@LaunchedEffect
        val now = currentTimestamp()
        val shouldPersist = !snapshot.isPlaying || (now - lastAudiobookPersistAt) >= 5_000L
        if (snapshot.connected && shouldPersist) {
            lastAudiobookPersistAt = now
            state = state.withAudiobookPosition(
                bookId = bookId,
                positionMs = snapshot.positionMs,
                durationMs = snapshot.durationMs,
                speed = snapshot.speed,
                lastListenedAt = now,
            )
        }
    }
    LaunchedEffect(state.isSyncEnabled) {
        persistIosSyncEnabled(state.isSyncEnabled)
    }
    // Android parity: live entitlement updates from the Firestore profile
    // listener. A Pro downgrade disables cloud sync eligibility immediately
    // (cloudSyncEligible() reads state.isProUser) instead of surviving until
    // the next sign-in, and credits stay current while the app is open.
    DisposableEffect(Unit) {
        bridge.setLiveEntitlementsHandler { isPro, credits, walletMicros, walletMigrated ->
            state = state.copy(
                isProUser = isPro,
                credits = credits.coerceAtLeast(0),
                walletMicros = walletMicros.coerceAtLeast(0L),
                walletMigrated = walletMigrated,
            )
        }
        onDispose { bridge.setLiveEntitlementsHandler(null) }
    }
    // Android parity: a remote revocation of THIS device signs the user out
    // (the native controller performs the sign-out) and shows the same
    // "device removed" banner the Android app shows.
    DisposableEffect(Unit) {
        bridge.setCurrentDeviceRevokedHandler {
            state = state
                .copy(isProUser = false, credits = 0, walletMicros = 0L, walletMigrated = false, isSyncEnabled = false)
                .withMessage(IosDeviceRemovedMessage)
            bridge.recordNativeEvent(IosDeviceRemovedMessage)
        }
        onDispose { bridge.setCurrentDeviceRevokedHandler(null) }
    }
    // Android parity (SettingsScreen.kt:614-620, HomeScreen.kt:681-687): when
    // the account hits the device limit, Android blocks on a full-screen
    // DeviceManagementScreen (Remove = replace with this device, with a
    // replacing spinner). Mirror the trigger into shared state so the same
    // blocking overlay below can fire; the native controller reports
    // "device_limit_reached" when registration is refused for limit reasons.
    // A successful replace clears the limit like MainViewModel.replaceDevice.
    LaunchedEffect(bridge.deviceManagementStatus, bridge.registeredDevices) {
        val status = bridge.deviceManagementStatus
        if (status == "device_limit_reached" && !state.deviceLimitState.isLimitReached) {
            state = state.copy(
                deviceLimitState = com.aryan.reader.shared.DeviceLimitReachedState(
                    isLimitReached = true,
                    registeredDevices = bridge.registeredDevices,
                ),
            )
        } else if (status == "device_revoked" && state.isReplacingDevice) {
            state = state.copy(
                deviceLimitState = com.aryan.reader.shared.DeviceLimitReachedState(isLimitReached = false),
                isReplacingDevice = false,
            )
        } else if (status != null && status != "device_limit_reached" && state.deviceLimitState.isLimitReached &&
            bridge.registeredDevices.isNotEmpty() &&
            state.deviceLimitState.registeredDevices != bridge.registeredDevices
        ) {
            state = state.copy(
                deviceLimitState = state.deviceLimitState.copy(registeredDevices = bridge.registeredDevices),
            )
        }
    }
    LaunchedEffect(bridge.importedFonts) {
        if (bridge.importedFonts != state.customFonts) {
            state = state.reduce(AppAction.CustomFontsChanged(bridge.importedFonts))
        }
    }
    LaunchedEffect(bridge.localStoreKitState) {
        val store = bridge.localStoreKitState
        // Product catalog loading is independent from durable account grants.
        // Keep server-projected Pro/credits/wallet visible even when StoreKit
        // prices are unavailable or still loading.
        if (store.entitlementsLoaded && (state.isProUser != store.proUnlocked || state.credits != store.credits || state.walletMicros != store.walletMicros || state.walletMigrated != store.walletMigrated)) {
            state = state.copy(
                isProUser = store.proUnlocked,
                credits = store.credits,
                walletMicros = store.walletMicros,
                walletMigrated = store.walletMigrated,
            )
        }
    }
    LaunchedEffect(bridge.accountState) {
        val account = bridge.accountState
        val previousUid = state.currentUser?.uid
        state = if (account.uid == null) {
            // A pass killed by sign-out never reaches `completeCloudSync`;
            // clear the drawer indicator here so it cannot stick.
            bridge.resetCloudSyncProgress()
            state.copy(
                currentUser = null,
                isProUser = false,
                credits = 0,
                walletMicros = 0L,
                walletMigrated = false,
                isSyncEnabled = if (account.hasLoaded) false else state.isSyncEnabled,
            )
        } else {
            state.copy(
                currentUser = UserData(
                    uid = account.uid,
                    displayName = account.displayName,
                    photoUrl = account.photoUrl,
                    email = account.email,
                ),
                isProUser = if (previousUid != account.uid) false else state.isProUser,
                credits = if (previousUid != account.uid) 0 else state.credits,
                walletMicros = if (previousUid != account.uid) 0L else state.walletMicros,
                walletMigrated = if (previousUid != account.uid) false else state.walletMigrated,
                isSyncEnabled = if (account.hasLoaded) {
                    state.isSyncEnabled && account.canSync
                } else {
                    state.isSyncEnabled
                },
            )
        }
    }
    // Library Beta is the only main destination; the bottom navigation bar was removed.
    var selectedPage by remember { mutableStateOf(SharedMobileMainDestination.current) }
    var selectedLibraryTab by remember {
        mutableStateOf(
            SharedMobileLibraryTab.entries.getOrElse(state.libraryScreenStartPage) {
                SharedMobileLibraryTab.BOOKS
            }
        )
    }
    var utilityScreen by remember { mutableStateOf<IosUtilityScreen?>(null) }
    // Read once for every route swap and for the settings hub, so the same policy drives both the
    // screen transition and the in-hub page animation.
    val appReduceMotion = rememberReaderMotionPolicy().reduceMotion
    var settingsDestination by remember { mutableStateOf(SharedSettingsDestination.ROOT) }
    var pendingCloudSyncSetup by remember { mutableStateOf(false) }
    // Folder sync keeps its own surface even though it shares the CloudKit
    // backend: the library-sync setup effect must not open a folder screen
    // that cannot transfer yet, and folder setup must not toggle library sync.
    var pendingFolderSyncSetup by remember { mutableStateOf(false) }
    var languageReturnScreen by remember { mutableStateOf<IosUtilityScreen?>(null) }
    var settingsQuery by remember { mutableStateOf("") }
    // Cloud-folder sync (P0 #4). Executor state (roots/bindings/progress/
    // conflicts) is owned by the Swift `LocalCloudFolderSyncController` and
    // published through the bridge; selection + incoming-prompt durability
    // stays in `IosCloudFolderSyncPrefs` (Android `CloudFolderSyncPrefs`
    // parity). The incoming prompt is UI-ephemeral, recomputed from bridge
    // roots + durable pending revisions.
    val iosAccountId = bridge.accountState.uid?.trim()?.takeIf { it.isNotBlank() }
    var cloudFolderSelection by remember(iosAccountId) {
        mutableStateOf(IosCloudFolderSyncPrefs.loadSelection(iosAccountId))
    }
    var cloudFolderIncomingPrompt by remember { mutableStateOf<CloudFolderIncomingFolderPrompt?>(null) }
    var pendingFolderBindPrompt by remember { mutableStateOf<CloudFolderIncomingFolderPrompt?>(null) }
    // Folder sync rides the same CloudKit backend as library sync, so its
    // only setup gate is the Pro entitlement: there is no second identity to
    // link and no Drive grant to collect.
    fun folderSyncSetupIntent(): CloudSyncSetupIntent = resolveCloudSyncSetupIntent(
        isProUser = state.isProUser,
        providers = bridge.accountState.providers,
        hasGoogleDrivePermission = false,
        requiresGoogle = false,
    )

    fun navigateIosSettingsUp() {
        if (settingsQuery.isNotBlank()) {
            settingsQuery = ""
            return
        }
        val parent = settingsDestination.parentDestination()
        if (parent != null) {
            settingsDestination = parent
        } else {
            utilityScreen = null
        }
    }
    var showAppThemePanel by remember { mutableStateOf(false) }
    // Debug-only FPS meter (Android DebugFpsOverlay parity): persisted toggle,
    // shown on every route beneath the status bar when this is a debug build.
    var fpsOverlayEnabled by remember { mutableStateOf(IosDebugFpsStore.isEnabled()) }
    var annotationExportBook by remember { mutableStateOf<BookItem?>(null) }
    /** Books the shared tag sheet currently edits; empty hides it. */
    var tagEditorBookIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var customSleepTimerMinutes by remember { mutableStateOf(loadIosCustomSleepTimerMinutes()) }
    var showExternalFileBehaviorDialog by remember { mutableStateOf(false) }
    var startupBehavior by remember { mutableStateOf(loadIosStartupBehavior()) }
    var showStartupBehaviorDialog by remember { mutableStateOf(false) }
    var showStrictFilterConfirmation by remember { mutableStateOf(false) }
    var showClearReflowCacheConfirmation by remember { mutableStateOf(false) }
    var showClearBookCacheConfirmation by remember { mutableStateOf(false) }
    var showClearCloudLocalDataConfirmation by remember { mutableStateOf(false) }
    var showSignOutConfirmation by remember { mutableStateOf(false) }
    var showDeleteAccountConfirmation by remember { mutableStateOf(false) }
    var showDeleteAccountFinalConfirmation by remember { mutableStateOf(false) }
    var showTtsSettings by remember { mutableStateOf(false) }
    // Android benchmark (AudiobooksUi): the audiobook player sheet exposes "TTS Voice Settings",
    // which opens the same voice settings as the reader but with Listen's own voice choice.
    var showListenTtsVoiceSettings by remember { mutableStateOf(false) }
    val settingsTts = rememberSharedMobileEpubLocalTts()
    val listenTtsAdapter = remember(ttsListenController) { IosListenLocalTtsAdapter(ttsListenController) }
    var showDictionarySettingsSheet by remember { mutableStateOf(false) }
    // Android parity (PdfViewerScreen.showDictionaryUpsellDialog /
    // EpubReaderScreen.showDictionaryUpsellDialog): multi-word smart
    // dictionary is Pro-only, so the upsell popup appears instead of the
    // AI result sheet when a phrase is defined without Pro.
    var showDictionaryUpsellDialog by remember { mutableStateOf(false) }
    // Android parity (showInsufficientCreditsDialog + aiSpendNotice): spend
    // routing for AI errors — empty wallet opens the out-of-balance dialog,
    // the daily fraud cap opens the cap dialog with balance + countdown.
    var showOutOfBalanceDialog by remember { mutableStateOf(false) }
    var showSpendCapDialog by remember { mutableStateOf(false) }
    var spendCapRetrySeconds by remember { mutableStateOf(0) }
    val initialLookupServices = remember {
        loadIosReaderLookupServices().also { (dictionary, translate, search) ->
            IosReaderLookupServices.dictionary = dictionary
            IosReaderLookupServices.translate = translate
            IosReaderLookupServices.search = search
        }
    }
    var lookupDictionaryService by remember { mutableStateOf(initialLookupServices.first) }
    var lookupTranslateService by remember { mutableStateOf(initialLookupServices.second) }
    var lookupSearchService by remember { mutableStateOf(initialLookupServices.third) }
    // Probe once per launch: scheme-gated apps (Google Translate, iTranslate)
    // appear in Dictionary Settings only when actually installed.
    val installedLookupAppSchemes = remember { iosInstalledLookupAppSchemes() }
    var pdfReflowProgress by remember { mutableStateOf<Float?>(null) }
    var activeReaderBook by remember { mutableStateOf(initialReaderBook) }
    // App-level read-aloud engine + mini-bar state (Android `MainViewModel.ttsController`
    // + `ReaderTtsMiniBar` parity). Hoisted above the reader branch so speech
    // continues when the user leaves the reader; the global bar reopens the book.
    var readerTtsMiniBarState by remember { mutableStateOf<SharedReaderTtsMiniBarState?>(null) }
    var pdfSplitPickerTarget by remember { mutableStateOf<IosPdfSplitPickerTarget?>(null) }
    LaunchedEffect(state.rawLibraryBooks, pendingPdfSplitWorkspaceRestore) {
        val pending = pendingPdfSplitWorkspaceRestore ?: return@LaunchedEffect
        if (pdfSplitWorkspace.isOpen) return@LaunchedEffect
        if (state.rawLibraryBooks.isEmpty()) return@LaunchedEffect
        val restored = restoreIosPdfSplitWorkspaceWithRecovery(pending, state.rawLibraryBooks)
        if (restored.workspace.isOpen || restored.hasMissingPanes) {
            pdfSplitWorkspace = restored.workspace
            pendingPdfSplitWorkspaceRestore = null
            splitRecoveryMessagePending = splitRecoveryMessagePending || restored.hasMissingPanes
            splitRecoveryHadSurvivor = restored.survivingDocument != null
            restored.survivingDocument?.let { exitTarget ->
                resolveIosPdfSplitBook(exitTarget, state.rawLibraryBooks)?.let { focusedBook ->
                    activeReaderBook = focusedBook
                    persistIosReaderSession(focusedBook)
                }
            }
        }
    }
    var activeTemporaryBookId by remember { mutableStateOf<String?>(null) }
    var activeTemporaryBookPath by remember { mutableStateOf<String?>(null) }
    var activeExternalBookId by remember { mutableStateOf<String?>(null) }
    var activeExternalRequestId by remember { mutableStateOf<String?>(null) }
    var activeExternalBehavior by remember { mutableStateOf<String?>(null) }
    var pendingExternalClosePrompt by remember { mutableStateOf<BookItem?>(null) }
    var pendingUnavailableBookId by remember { mutableStateOf<String?>(null) }
    var readerBrightness by remember { mutableStateOf(loadIosReaderBrightness()) }
    var readerCustomBrightness by remember { mutableStateOf(loadIosReaderCustomBrightness()) }
    var pdfToolbarPreferences by remember { mutableStateOf(loadIosPdfToolbarPreferences()) }
    var pdfOcrLanguage by remember { mutableStateOf(loadIosPdfOcrLanguage()) }
    var pdfTopTabStripVisible by remember { mutableStateOf(loadIosPdfTopTabStripVisible()) }
    var pdfTopToolbarVisible by remember {
        mutableStateOf(loadIosPdfToolbarVisible(IosPdfTopToolbarVisibleDefaultsKey))
    }
    var pdfBottomToolbarVisible by remember {
        mutableStateOf(loadIosPdfToolbarVisible(IosPdfBottomToolbarVisibleDefaultsKey))
    }
    var pdfExportBusy by remember { mutableStateOf(false) }
    var readerAutoScrollProfile by remember { mutableStateOf(loadIosReaderAutoScrollProfile()) }
    var readerAutoScrollUseSlider by remember { mutableStateOf(loadIosReaderAutoScrollUseSlider()) }
    var readerAutoScrollMusicianMode by remember { mutableStateOf(loadIosReaderAutoScrollMusicianMode()) }
    var readerAutoScrollAdvanceChapters by remember { mutableStateOf(loadIosReaderAutoScrollAdvanceChapters()) }
    var pdfAutoScrollProfile by remember { mutableStateOf(loadIosPdfAutoScrollProfile()) }
    var pdfAutoScrollMusicianMode by remember {
        mutableStateOf(NSUserDefaults.standardUserDefaults.boolForKey(IosPdfAutoScrollMusicianDefaultsKey))
    }
    var pdfAutoScrollUseSlider by remember {
        mutableStateOf(NSUserDefaults.standardUserDefaults.boolForKey(IosPdfAutoScrollSliderDefaultsKey))
    }
    var readerOrientation by remember { mutableStateOf(loadIosReaderOrientation()) }
    var stringResolver by remember { mutableStateOf(SharedStringResolver()) }
    LaunchedEffect(state.appLanguageTag) {
        stringResolver = loadIosStringResolver(state.appLanguageTag)
    }
    val opdsRepository = remember { IosOpdsRepository(folderFileAdditionHandler = bridge::addFolderManagedFile) }
    val opdsStreamPageLoader = remember(opdsRepository) { IosOpdsStreamPageLoader(opdsRepository) }
    val opdsController = remember {
        SharedOpdsController(
            repository = opdsRepository,
            idFactory = { IosOpdsCatalogIds.next() }
        )
    }
    var opdsState by remember { mutableStateOf(opdsController.state) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // Library inside-files search (Android `GlobalSearchSession` parity).
    // The toggle lives in shared state; content results stay host-local and
    // ride the screen params (shared state has no results slot). Indexing is
    // in-process on Default (no WorkManager on iOS): bulk reconcile on
    // enable, single books on import, GC of departed ids below.
    val iosGlobalSearchSession = remember { IosGlobalSearchSession() }
    var iosContentSearchResults by remember { mutableStateOf<List<SharedGlobalSearchBookResult>>(emptyList()) }
    var iosLibrarySearchQuery by remember { mutableStateOf("") }
    var iosPendingLibrarySearchDeepLink by remember { mutableStateOf<SharedLibrarySearchDeepLink?>(null) }
    // Guards the debounced query effect: a slow index scan must not publish
    // over a newer keystroke's results (Android generation guard parity).
    // Plain array cell, not state: bumping it must not recompose.
    val iosGlobalSearchGeneration = remember { intArrayOf(0) }
    fun iosGlobalSearchEntries(): List<IosGlobalSearchSession.Entry> =
        state.rawLibraryBooks
            .filter { SharedGlobalSearchPolicy.isContentSearchable(it.type) }
            .map { IosGlobalSearchSession.Entry(it.id, IosGlobalSearchSession.contentHashFor(it)) }
    fun iosReconcileGlobalSearchIndex() {
        scope.launch(Dispatchers.Default) {
            val booksById = state.rawLibraryBooks.associateBy { it.id }
            // Sequential, one book at a time: bounds memory/CPU on large
            // libraries (Android throttles via worker parallelism instead).
            iosGlobalSearchSession.syncLibrary(iosGlobalSearchEntries()).forEach { entry ->
                val book = booksById[entry.bookId] ?: return@forEach
                iosGlobalSearchSession.indexBook(book, entry.contentHash)
            }
        }
    }
    fun setIosSearchInsideFiles(enabled: Boolean) {
        if (state.searchInsideFiles == enabled) return
        NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = IosSearchInsideFilesDefaultsKey)
        state = state.withMobileLibrarySearchInsideFiles(enabled)
        iosGlobalSearchGeneration[0]++
        iosContentSearchResults = emptyList()
        if (enabled) iosReconcileGlobalSearchIndex()
    }
    // Toggle survives restart via its own pref (the library snapshot does
    // not persist transient search UI state).
    LaunchedEffect(Unit) {
        if (NSUserDefaults.standardUserDefaults.boolForKey(IosSearchInsideFilesDefaultsKey) &&
            !state.searchInsideFiles
        ) {
            state = state.withMobileLibrarySearchInsideFiles(true)
        }
    }
    // Bulk-index on enable (and on the restore above); imports hook in
    // addBooksToLibrary with single-book indexing.
    LaunchedEffect(state.searchInsideFiles) {
        if (state.searchInsideFiles) iosReconcileGlobalSearchIndex()
    }
    // Debounced content query, mirroring Android's 300ms debouncedQuery.
    LaunchedEffect(iosLibrarySearchQuery, state.searchInsideFiles) {
        val query = iosLibrarySearchQuery.trim()
        if (!state.searchInsideFiles || query.isBlank()) {
            iosContentSearchResults = emptyList()
            return@LaunchedEffect
        }
        delay(300)
        val generation = ++iosGlobalSearchGeneration[0]
        val results = iosGlobalSearchSession.query(iosGlobalSearchEntries(), query)
        if (generation == iosGlobalSearchGeneration[0]) {
            iosContentSearchResults = results
        }
    }
    // GC: drop persisted payloads for books that left the library (Android
    // GlobalSearchIndexer.cancel parity; the delete sheet has many call
    // sites, so membership diffing covers them all).
    val iosLibraryBookIds = remember(state.rawLibraryBooks) {
        state.rawLibraryBooks.mapTo(HashSet()) { it.id }
    }
    LaunchedEffect(iosLibraryBookIds) {
        val stored = withContext(Dispatchers.Default) {
            iosGlobalSearchSession.storedBookIds()
        }
        (stored - iosLibraryBookIds).forEach { departedId ->
            iosGlobalSearchSession.remove(departedId)
        }
    }
    val pdfSidecarWriteJobs = remember { mutableMapOf<String, Job>() }
    val latestPdfStates = remember { mutableStateMapOf<String, SharedPdfReaderState>() }
    val latestPdfBooks = remember { mutableStateMapOf<String, BookItem>() }

    LaunchedEffect(bridge.appLifecycleState.eventId) {
        if (mobilePdfLifecycleAction(bridge.appLifecycleState.isActive) != MobilePdfLifecycleAction.FINAL_FLUSH) {
            return@LaunchedEffect
        }
        latestPdfStates.toMap().forEach { (bookId, pdfState) ->
            val book = latestPdfBooks[bookId] ?: return@forEach
            pdfSidecarWriteJobs[bookId]?.cancel()
            withContext(Dispatchers.Default) {
                persistIosPdfSidecarNow(book, pdfState)
            }
        }
    }

    /**
     * Retained so the retired Home and Library screens keep compiling. Library Beta is the
     * only destination, so switching pages is a no-op.
     */
    fun selectMainPage(page: SharedMobileMainDestination) {
        selectedPage = SharedMobileMainDestination.current
        state = state.copy(mainScreenStartPage = SharedMobileMainDestination.current.ordinal)
    }

    fun selectLibraryTab(tab: SharedMobileLibraryTab) {
        selectedLibraryTab = tab
        state = state.copy(libraryScreenStartPage = tab.ordinal)
    }

    fun showMessage(message: String) {
        state = state.withMessage(message)
        bridge.recordNativeEvent(message)
    }

    /**
     * One host-level tag editor, matching Android's `showTagSelectionDialogFor`.
     * Library info, the selection bar and both readers all open this instance, so
     * create/toggle/delete behave identically wherever tagging starts.
     */
    fun openTagEditorForBooks(bookIds: Set<String>) {
        val available = state.rawLibraryBooks.mapTo(mutableSetOf()) { it.id }
        val clean = bookIds.filterTo(linkedSetOf()) { it in available }
        if (clean.isNotEmpty()) tagEditorBookIds = clean
    }

    /**
     * The reader is rendered from [activeReaderBook], not from `state`, so tag changes
     * must also refresh that copy or reopening the reader's info dialog would show the
     * tags it had before the sheet opened.
     */
    fun applyTagEditorState(next: SharedReaderScreenState) {
        state = next
        val activeId = activeReaderBook?.id ?: return
        if (activeId !in tagEditorBookIds) return
        next.rawLibraryBooks.firstOrNull { it.id == activeId }?.let { updated ->
            if (updated != activeReaderBook) activeReaderBook = updated
        }
    }

    fun createTagForEditor(name: String) {
        if (tagEditorBookIds.isEmpty()) return
        SharedLibraryEditor.createAndAssignTagInState(
            state = state,
            name = name,
            bookIds = tagEditorBookIds,
        )?.let(::applyTagEditorState)
    }

    fun toggleTagForEditor(tagId: String, assign: Boolean) {
        if (tagEditorBookIds.isEmpty()) return
        SharedLibraryEditor.toggleTagForBooksInState(
            state = state,
            tagId = tagId,
            bookIds = tagEditorBookIds,
            assign = assign,
        )?.let(::applyTagEditorState)
    }

    fun deleteTagForEditor(tagId: String) {
        SharedLibraryEditor.deleteTagInState(state, tagId)?.let(::applyTagEditorState)
    }

    val cloudLocalDataClearStatus = bridge.cloudLocalDataClearStatus
    val localizedCloudLocalDataClearStatus = if (cloudLocalDataClearStatus == null) {
        null
    } else {
        iosOperationStatusText(cloudLocalDataClearStatus)
    }
    LaunchedEffect(bridge.cloudLocalDataClearStatus) {
        localizedCloudLocalDataClearStatus?.let(::showMessage)
    }
    // Deletion statuses are already user-facing sentences from the native
    // boundary, so they bypass the operation-code localization above.
    val accountDeletionStatus = bridge.accountDeletionStatus
    LaunchedEffect(bridge.accountDeletionStatus) {
        accountDeletionStatus?.let(::showMessage)
    }

    fun dismissReaderAiResult() {
        readerAiJob?.cancel()
        readerAiJob = null
        readerExtrasState = readerExtrasState.copy(
            aiResult = com.aryan.reader.shared.ReaderAiResultState()
        )
    }

    // Android parity (PdfViewerScreen.onDictionaryLookup /
    // EpubReaderScreen.onDictionaryLookup): BYOK bypasses the worker gate
    // exactly like Android. Shared by runReaderAiAction + runReaderRecap.
    fun hasReaderAiByokFor(feature: ReaderAiFeature): Boolean {
        val sanitizedSettings = effectiveReaderAiSettings.sanitized()
        val byokModelId = sanitizedSettings.modelIdFor(feature)
        return readerAiModelById(byokModelId)?.let {
            sanitizedSettings.apiKeyFor(it.provider).isNotBlank()
        } == true
    }

    // Android parity (handleAiRequestError): route spend tokens to
    // notices/dialogs instead of inline prose. INSUFFICIENT_CREDITS opens
    // the out-of-balance dialog, RATE_LIMITED posts a retry banner,
    // DAILY_SPEND_LIMIT opens the cap dialog with balance + countdown.
    // Anything else stays inline in the result sheet.
    fun applyReaderAiResult(
        textResult: String,
        error: String?,
        cost: Double?,
        freeRemaining: Int?,
    ) {
        val guard = parseSpendGuardSentinel(error)
        when {
            error == "INSUFFICIENT_CREDITS" -> showOutOfBalanceDialog = true
            guard != null && guard.first == "RATE_LIMITED" -> showMessage(
                stringResolver.string(
                    "snackbar_rate_limited_retry",
                    "Slowing down to protect the service — retrying in %1\$s…",
                    formatSpendGuardCountdown(guard.second),
                )
            )
            guard != null -> {
                spendCapRetrySeconds = guard.second
                showSpendCapDialog = true
            }
        }
        readerExtrasState = readerExtrasState.copy(
            aiResult = readerExtrasState.aiResult.copy(
                text = if (readerExtrasState.aiResult.text.isNotBlank()) readerExtrasState.aiResult.text else textResult,
                isLoading = false,
                errorMessage = if (error == "INSUFFICIENT_CREDITS" || guard != null) null else error,
                cost = cost,
                freeRemaining = freeRemaining,
                progressMessage = null,
            )
        )
    }

    fun runReaderAiAction(feature: ReaderAiFeature, text: String) {
        readerAiJob?.cancel()
        readerAiJob = null
        val input = text.trim()
        if (input.isBlank()) {
            readerExtrasState = readerExtrasState.copy(
                aiResult = com.aryan.reader.shared.ReaderAiResultState(
                    title = feature.displayName,
                    errorMessage = "There is no reading context for this action.",
                )
            )
            return
        }
        // Android parity (areReaderAiFeaturesEnabled + hidden entry): a
        // hidden or offline AI surface never fetches — the toolbar entry is
        // already filtered out, so reaching here means a stale caller.
        if (!readerAiAvailable) return
        // Android parity (PdfViewerScreen.onDictionaryLookup /
        // EpubReaderScreen.onDictionaryLookup): smart dictionary without Pro
        // shows the upsell popup instead of fetching. BYOK bypasses the
        // worker gate exactly like Android.
        if (readerAiFeatureRequiresPro(feature) && !state.isProUser) {
            if (!hasReaderAiByokFor(feature)) {
                showDictionaryUpsellDialog = true
                return
            }
        }
        // Android parity (EpubReaderScreen handleGenerateSummary): Pro gets
        // free summaries (10/day enforced by the worker) even with an empty
        // wallet; recaps and non-Pro summaries need spendable balance. BYOK
        // bypasses the worker gate.
        if (readerAiFeatureRequiresCreditBalance(feature, state.isProUser, state.credits, state.walletMicros) &&
            !hasReaderAiByokFor(feature)
        ) {
            showOutOfBalanceDialog = true
            return
        }
        readerExtrasState = readerExtrasState.copy(
            aiResult = com.aryan.reader.shared.ReaderAiResultState(
                title = feature.displayName,
                isLoading = true,
                // Android parity (AiDefinitionPopup word headline): the
                // selected text shows immediately, even while loading.
                queryText = if (feature == ReaderAiFeature.DEFINE) input else null,
            )
        )
        readerAiJob = scope.launch {
            val result = when (feature) {
                ReaderAiFeature.DEFINE -> readerAiAdapter.defineStreaming(input, onUpdate = { chunk ->
                            readerExtrasState = readerExtrasState.copy(
                        aiResult = readerExtrasState.aiResult.copy(text = readerExtrasState.aiResult.text + chunk)
                    )
                }).let { result ->
                    AiDefinitionResult(definition = result.definition, error = result.error)
                }
                ReaderAiFeature.SUMMARIZE -> readerAiAdapter.summarizeStreaming(
                    input,
                    // Badge data lands on aiResult below; the global balance
                    // stays entitlement-owned (see onUsageReported above).
                    onUsageReceived = { _, _ -> },
                    onUpdate = { chunk ->
                        readerExtrasState = readerExtrasState.copy(
                            aiResult = readerExtrasState.aiResult.copy(text = readerExtrasState.aiResult.text + chunk)
                        )
                    },
                )
                ReaderAiFeature.RECAP -> readerAiAdapter.recap(input)
            }
            val textResult = when (result) {
                is AiDefinitionResult -> result.definition.orEmpty()
                is SummarizationResult -> result.summary.orEmpty()
                is RecapResult -> result.recap.orEmpty()
                else -> ""
            }
            val error = when (result) {
                is AiDefinitionResult -> result.error
                is SummarizationResult -> result.error
                is RecapResult -> result.error
                else -> "AI request failed."
            }
            // Android parity (AiResultContentView usage badge): surface the
            // worker-reported cost balance on summary/recap results.
            val cost = when (result) {
                is SummarizationResult -> result.cost
                is RecapResult -> result.cost
                else -> null
            }
            val freeRemaining = when (result) {
                is SummarizationResult -> result.freeRemaining
                is RecapResult -> result.freeRemaining
                else -> null
            }
            applyReaderAiResult(textResult, error, cost, freeRemaining)
        }
    }

    // Android parity (executeRecapLogic progress): the adapter emits
    // stable tokens; the host resolves them so recap progress localizes
    // like every other reader string.
    fun localizeRecapProgress(token: String): String {
        val copy = recapProgressCopy(token)
        return if (copy.chapterNumber != null) {
            stringResolver.string(copy.key, copy.fallback, copy.chapterNumber)
        } else {
            stringResolver.string(copy.key, copy.fallback)
        }
    }

    // Android parity (executeRecapLogic): chained story recap — past sections
    // resolve through the summary cache (misses summarize on the fly and
    // backfill it), the final recap streams, and staged progress shows while
    // loading. Gates mirror runReaderAiAction (hidden/offline entry,
    // out-of-balance pre-gate, spend-token routing).
    fun runReaderRecap(request: com.aryan.reader.shared.ReaderRecapRequest) {
        readerAiJob?.cancel()
        readerAiJob = null
        if (!readerAiAvailable) return
        if (request.currentText.trim().isBlank() && request.pastSections.all { it.text.isBlank() }) {
            readerExtrasState = readerExtrasState.copy(
                aiResult = com.aryan.reader.shared.ReaderAiResultState(
                    title = ReaderAiFeature.RECAP.displayName,
                    errorMessage = "There is no reading context for this action.",
                )
            )
            return
        }
        if (readerAiFeatureRequiresCreditBalance(ReaderAiFeature.RECAP, state.isProUser, state.credits, state.walletMicros) &&
            !hasReaderAiByokFor(ReaderAiFeature.RECAP)
        ) {
            showOutOfBalanceDialog = true
            return
        }
        readerExtrasState = readerExtrasState.copy(
            aiResult = com.aryan.reader.shared.ReaderAiResultState(
                title = ReaderAiFeature.RECAP.displayName,
                isLoading = true,
                progressMessage = localizeRecapProgress("CHECKING_PAST"),
            )
        )
        readerAiJob = scope.launch {
            val result = readerAiAdapter.recapChained(
                request,
                onProgress = { token ->
                    readerExtrasState = readerExtrasState.copy(
                        aiResult = readerExtrasState.aiResult.copy(progressMessage = localizeRecapProgress(token))
                    )
                },
                onUpdate = { chunk ->
                    // Android parity (first chunk clears loading): streamed
                    // text replaces the progress state mid-flight.
                    val current = readerExtrasState.aiResult
                    readerExtrasState = readerExtrasState.copy(
                        aiResult = current.copy(
                            text = current.text + chunk,
                            isLoading = false,
                            progressMessage = null,
                        )
                    )
                },
            )
            applyReaderAiResult(result.recap.orEmpty(), result.error, result.cost, result.freeRemaining)
        }
    }

    LaunchedEffect(splitRecoveryMessagePending) {
        if (!splitRecoveryMessagePending) return@LaunchedEffect
        splitRecoveryMessagePending = false
        showMessage(
            stringResolver.string(
                if (splitRecoveryHadSurvivor) {
                    "pdf_split_reader_missing_document"
                } else {
                    "pdf_split_reader_all_documents_missing"
                },
                if (splitRecoveryHadSurvivor) {
                    "A split PDF was unavailable, so the available document was kept open."
                } else {
                    "The split PDFs are no longer available, so split mode was closed."
                },
            ),
        )
    }

    var googleFontNames by remember { mutableStateOf<List<String>>(emptyList()) }
    LaunchedEffect(Unit) {
        googleFontNames = loadIosGoogleFontNames()
    }

    fun downloadGoogleFont(
        fontName: String,
        onComplete: (SharedGoogleFontsDownloadOutcome) -> Unit,
    ) {
        scope.launch {
            // Catalog entries may carry a `:face` suffix for families without a
            // Regular 400 face (e.g. "Buda:300").
            val catalog = googleFontNames.ifEmpty { loadIosGoogleFontNames() }
            val cssFamily = googleFontCatalogEntry(fontName, catalog)
            val result = withContext(Dispatchers.Default) {
                downloadIosGoogleFont(cssFamily, fontName)
            }
            result.onSuccess { font ->
                bridge.recordImportedFonts(listOf(font.fileName), listOf(font.path))
                showMessage("$fontName downloaded successfully!")
            }
            val errorMessage = result.exceptionOrNull()?.let { error ->
                error.message?.takeIf { it.isNotBlank() } ?: "Failed to download '$fontName'."
            }
            onComplete(SharedGoogleFontsDownloadOutcome(errorMessage = errorMessage))
        }
    }

    fun runDrawerAction(action: () -> Unit) {
        action()
        scope.launch { drawerState.close() }
    }

    fun cloudSyncEligible(): Boolean = state.isSyncEnabled && canUseCloudSync(
        providers = bridge.accountState.providers,
        hasGoogleDrivePermission = bridge.accountState.googleDriveAuthorized,
        isProUser = state.isProUser,
        requiresGoogle = IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC,
    )

    /**
     * Eligibility before the master toggle is considered, so the drawer row
     * can decide whether turning sync on is allowed at all.
     */
    fun cloudSyncEligibleIgnoringMasterToggle(): Boolean = canUseCloudSync(
        providers = bridge.accountState.providers,
        hasGoogleDrivePermission = bridge.accountState.googleDriveAuthorized,
        isProUser = state.isProUser,
        requiresGoogle = IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC,
    )

    fun openLibraryBook(book: BookItem, temporary: Boolean = false) {
        val openMark = sharedEpubOpenTraceMark()
        sharedEpubOpenTrace { "library openBook start bookId=${book.id} type=${book.type} temporary=$temporary" }
        // A linked-folder ref is reported "present" by the preflight below even
        // when it cannot resolve, so the failure that used to surface only as a
        // reader error now leaves a folder-tagged trace at the open moment.
        logIosFolderBookOpenProbe(bookId = book.id, displayName = book.displayName, pathOrRef = book.path)
        val canDownload = cloudSyncEligible()
        // A linked-folder ref only resolves while its scope is held, and this
        // runs outside any held scope. Treat "cannot prove it is gone" as
        // present, because the preflight removes a folder book from the library
        // when this is false.
        val localFileExists = book.path?.let { path ->
            path.startsWith("opds-pse://") ||
                SharedIosBookSourceRef.isProviderRef(path) ||
                path.isIosReadableBookPath()
        } == true
        when (
            mobileBookOpenPreflightAction(
                book = book,
                localFileExists = localFileExists,
                canDownload = canDownload,
            )
        ) {
            MobileBookOpenPreflightAction.REMOVE_MISSING_FOLDER_BOOK -> {
                state = state.removeIosBooks(setOf(book.id)).copy(
                    bannerMessage = null,
                )
                showMessage(
                    stringResolver.string(
                        "banner_file_deleted_from_folder",
                        "File deleted from folder. Removed from library.",
                    )
                )
                return
            }
            MobileBookOpenPreflightAction.SHOW_MISSING_LOCATION -> {
                showMessage(
                    stringResolver.string(
                        "error_file_location_not_found",
                        "Could not find file location.",
                    )
                )
                return
            }
            MobileBookOpenPreflightAction.DOWNLOAD -> {
                pendingUnavailableBookId = book.id
                bridge.requestCloudSync(
                    SharedLibrarySnapshotJson.encode(
                        state.toIosCloudSnapshot()
                            .withStableIosBookPaths()
                            // Android never uploads tags; keep them device-local.
                            .withoutTags()
                    )
                )
                showMessage("Downloading ${book.displayName}")
                return
            }
            MobileBookOpenPreflightAction.SHOW_UNAVAILABLE -> {
                showMessage("This book is not available on this device")
                return
            }
            MobileBookOpenPreflightAction.OPEN -> Unit
        }
        if (book.type !in IOS_NATIVE_READER_FILE_TYPES) {
            if (temporary) {
                // Only ever a staging file the app owns. A linked-folder ref is
                // not a path and must never be handed to a filesystem delete,
                // or this would remove the user's own file.
                book.path
                    ?.takeUnless { SharedIosBookSourceRef.isProviderRef(it) }
                    ?.let { NSFileManager.defaultManager.removeItemAtPath(it, error = null) }
            }
            state = state.copy(
                bannerMessage = BannerMessage("${book.type.name} is not supported by the iOS reader yet")
            )
            return
        }
        // Android parity (`MainViewModel` open/switch): prune deleted ids
        // before the cap check so a stale tab can never falsely block a new one.
        val tabKind = book.readerTabKind()
        if (!temporary && tabKind != null && state.isTabsEnabled) {
            state = state.withReconciledMobileTabs()
        }
        if (
            !temporary &&
            tabKind != null &&
            state.isTabsEnabled &&
            !canOpenMobileTab(state.openTabIdsFor(tabKind), book.id)
        ) {
            showMessage("Maximum of $MAX_OPEN_TABS_PER_KIND tabs allowed. Please close a tab first.")
            return
        }
        state = if (temporary) {
            state.withMobileTemporaryBookOpened(book)
        } else {
            state.withMobileBookOpened(book)
        }
        val openedBook = if (temporary) {
            book
        } else {
            state.rawLibraryBooks.firstOrNull { it.id == book.id } ?: book
        }
        activeTemporaryBookId = book.id.takeIf { temporary }
        activeTemporaryBookPath = book.path.takeIf { temporary }
        if (!temporary) {
            persistIosReaderSession(openedBook)
        }
        if (book.type == FileType.MOBI) {
            iosMobiLog {
                "Opening reader screen id=${book.id} file=${book.displayName} pathPresent=${!book.path.isNullOrBlank()}"
            }
        }
        sharedEpubOpenTrace { "library openBook done bookId=${book.id} ms=${sharedEpubOpenTraceMs(sharedEpubOpenTraceElapsedMs(openMark))}" }
        activeReaderBook = openedBook
    }

    /**
     * Library inside-files hit tap (Android `MainViewModel.openLibrarySearchHit`
     * parity). Row header/cover taps keep resuming via [openLibraryBook]; only
     * snippet taps land here. Selection mode takes precedence and toggles.
     *
     * The reader opens at the hit (chapter copy for EPUB-likes, page copy for
     * PDF — the hosts position from those), pre-loads [query] in its own
     * search UI, and seeds jump history with the saved position so Back
     * returns to it. Consumed once by the reader.
     */
    fun openIosLibrarySearchHit(book: BookItem, hit: SharedGlobalSearchHit, query: String) {
        if (state.selectedBookIds.isNotEmpty()) {
            state = state.toggleBookSelection(book.id)
            return
        }
        iosPendingLibrarySearchDeepLink = SharedLibrarySearchDeepLink(
            bookId = book.id,
            query = query,
            hit = hit,
            epubOrigin = book.readerPosition,
            pdfOriginPage = book.lastPageIndex,
        )
        openLibraryBook(book)
    }

    fun focusIosPdfSplitPane(pane: PdfSplitPane, sessionId: Long) {
        val current = pdfSplitWorkspace.pane(pane) ?: return
        if (current.sessionId != sessionId) return
        val next = pdfSplitWorkspace.reduce(
            PdfSplitWorkspaceAction.FocusChanged(
                pane = pane,
                expectedRevision = pdfSplitWorkspace.revision,
                expectedSessionId = sessionId,
            )
        )
        if (next == pdfSplitWorkspace) return
        pdfSplitWorkspace = next
        resolveIosPdfSplitBook(current, state.rawLibraryBooks)?.let { focusedBook ->
            activeReaderBook = focusedBook
            persistIosReaderSession(focusedBook)
        }
    }

    fun closeIosPdfSplitPane(pane: PdfSplitPane, sessionId: Long) {
        val current = pdfSplitWorkspace.pane(pane) ?: return
        if (current.sessionId != sessionId) return
        val next = pdfSplitWorkspace.reduce(
            PdfSplitWorkspaceAction.PaneClosed(
                pane = pane,
                expectedRevision = pdfSplitWorkspace.revision,
                expectedSessionId = sessionId,
            )
        )
        if (next == pdfSplitWorkspace) return
        pdfSplitWorkspace = next
        resolveIosPdfSplitBook(next.exitTargetDocument ?: current, state.rawLibraryBooks)?.let { book ->
            activeReaderBook = book
            persistIosReaderSession(book)
        }
    }

    fun closeIosPdfSplitWorkspace() {
        pendingPdfSplitWorkspaceRestore = null
        val exitTarget = pdfSplitWorkspace.exitTargetDocument
        pdfSplitWorkspace = pdfSplitWorkspace.reduce(PdfSplitWorkspaceAction.Closed)
        resolveIosPdfSplitBook(exitTarget ?: return, state.rawLibraryBooks)?.let { book ->
            activeReaderBook = book
            persistIosReaderSession(book)
        }
    }

    fun showIosPdfSplitPicker(targetPane: PdfSplitPane) {
        pdfSplitPickerTarget = IosPdfSplitPickerTarget(
            pane = targetPane,
            expectedRevision = pdfSplitWorkspace.revision,
            expectedSessionId = pdfSplitWorkspace.pane(targetPane)?.sessionId,
        )
    }

    fun selectIosPdfSplitBook(book: BookItem) {
        val target = pdfSplitPickerTarget ?: return
        val selected = iosPdfSplitPaneState(book) ?: return
        val current = activeReaderBook ?: return
        val next = if (!pdfSplitWorkspace.isOpen) {
            val primary = iosPdfSplitPaneState(current) ?: return
            PdfSplitWorkspaceState().reduce(
                PdfSplitWorkspaceAction.Open(
                    primary = primary,
                    secondary = selected,
                )
            )
        } else {
            pdfSplitWorkspace.reduce(
                PdfSplitWorkspaceAction.PaneOpened(
                    pane = target.pane,
                    document = selected,
                    expectedRevision = target.expectedRevision,
                    expectedSessionId = target.expectedSessionId,
                )
            )
        }
        if (next == pdfSplitWorkspace && pdfSplitWorkspace.isOpen) {
            pdfSplitPickerTarget = null
            return
        }
        pendingPdfSplitWorkspaceRestore = null
        pdfSplitWorkspace = next
        pdfSplitPickerTarget = null
        resolveIosPdfSplitBook(next.exitTargetDocument ?: selected, state.rawLibraryBooks)?.let { focusedBook ->
            activeReaderBook = focusedBook
            persistIosReaderSession(focusedBook)
        }
    }

    fun iosPdfSplitPickerBooks(target: IosPdfSplitPickerTarget): List<BookItem> {
        val otherPane = pdfSplitWorkspace.pane(
            when (target.pane) {
                PdfSplitPane.PRIMARY -> PdfSplitPane.SECONDARY
                PdfSplitPane.SECONDARY -> PdfSplitPane.PRIMARY
            }
        )
        val currentBook = activeReaderBook
        return state.rawLibraryBooks
            .asSequence()
            .filter { it.type == FileType.PDF && iosPdfSplitBookIsAvailable(it) }
            .filter { candidate ->
                val candidateState = iosPdfSplitPaneState(candidate) ?: return@filter false
                val isOtherPane = candidateState.samePdfDocument(otherPane)
                val isCurrentFullScreenBook = !pdfSplitWorkspace.isOpen &&
                    candidateState.samePdfDocument(currentBook?.let(::iosPdfSplitPaneState))
                !isOtherPane && !isCurrentFullScreenBook
            }
            .sortedWith(compareByNatural { it.displayName })
            .toList()
    }

    fun addBooksToLibrary(books: List<BookItem>, message: String? = null) {
        val result = state.withMobileImportedBooks(books, message)
        if (result.addedBooks.isEmpty()) return
        val newLocalFolders = result.addedBooks
            .mapNotNull { it.sourceFolder }
            .filterNot { it == "iOS import" }
            .distinct()
            .filterNot { name -> result.state.syncedFolders.any { it.name == name } }
            .map { name ->
                SyncedFolder(
                    uriString = "ios-local-folder://${name.normalizedId()}",
                    name = name,
                    lastScanTime = currentTimestamp(),
                    // Stable logical identity for cloud-folder registration,
                    // mirroring Android's `cloudFolderRootId("android-root:UUID")`
                    // at folder creation. Retained across renames by the
                    // registration effect; never derived from a local path.
                    cloudRootId = newIosCloudRootId(),
                )
            }
        state = result.state
            .copy(syncedFolders = result.state.syncedFolders + newLocalFolders)
            .withIosImportsFolder(result.addedBooks)
        // New books join the inside-files index without a full rescan
        // (Android addFileToRecent parity); freshness is hash-checked.
        if (state.searchInsideFiles) {
            val added = result.addedBooks.filter { SharedGlobalSearchPolicy.isContentSearchable(it.type) }
            if (added.isNotEmpty()) {
                scope.launch(Dispatchers.Default) {
                    added.forEach { book ->
                        val hash = IosGlobalSearchSession.contentHashFor(book)
                        val entry = IosGlobalSearchSession.Entry(book.id, hash)
                        if (!iosGlobalSearchSession.isFresh(entry)) {
                            iosGlobalSearchSession.indexBook(book, hash)
                        }
                    }
                }
            }
        }
        selectMainPage(SharedMobileMainDestination.LIBRARY)
        selectLibraryTab(SharedMobileLibraryTab.BOOKS)
    }

    fun startIosPdfReflow(pdfBook: BookItem, password: String?) {
        val reflowBookId = "${pdfBook.id}_reflow"
        val existing = state.rawLibraryBooks.firstOrNull { it.id == reflowBookId }
        if (existing != null) {
            openLibraryBook(existing)
            return
        }
        if (pdfReflowProgress != null) return
        // Ref-aware and scope-held: a linked-folder PDF stores an
        // `ios-folder-book://` ref, which is never a filesystem path.
        if (!pdfBook.path.isIosReadableBookPath()) {
            showMessage("Could not find ${pdfBook.displayName}.")
            return
        }
        val importsPath = iosImportsDirectoryPath()?.canonicalIosFilePath()
        if (importsPath == null) {
            showMessage("Unable to generate Text View.")
            return
        }
        val baseTitle = pdfBook.title?.takeIf { it.isNotBlank() }
            ?: pdfBook.displayName.substringBeforeLast('.', pdfBook.displayName)
        val destPath = "$importsPath/$reflowBookId.html"
        pdfReflowProgress = 0f
        scope.launch {
            // Scope must stay held for the whole generation: the PDFium
            // document stays open across pages, so a resolve-then-read split
            // dies on device once the folder scope is released.
            val success = withResolvedIosBookPathSuspend(pdfBook.path) { pdfPath ->
                generateIosPdfReflowHtml(
                    pdfPath = pdfPath,
                    destPath = destPath,
                    password = password,
                    onProgress = { progress -> pdfReflowProgress = progress },
                )
            } ?: false
            if (!success) {
                pdfReflowProgress = null
                showMessage("Text View generation failed.")
                return@launch
            }
            pdfReflowProgress = null
            val books = listOf(
                IosImportedFile(
                    name = "$baseTitle (Text View).html",
                    path = destPath,
                    contentId = reflowBookId,
                )
            ).toImportedBooks(existingBooks = state.rawLibraryBooks)
            val created = books.firstOrNull()
            if (created == null) {
                showMessage("Unable to add the generated Text View.")
                return@launch
            }
            val reflowBook = created.copy(
                displayName = "$baseTitle (Text View)",
                title = "$baseTitle (Reflow)",
                author = "Generated",
            )
            addBooksToLibrary(listOf(reflowBook), "Generated Text View for ${pdfBook.displayName}")
            openLibraryBook(reflowBook)
        }
    }

    fun importIosAudiobooks(files: List<IosImportedFile>, announce: Boolean = true) {
        val split = splitFilesByAudiobookDecodability(
            files.filter { SharedAudiobookFormats.supportsFileName(it.name) },
            IosImportedFile::name,
        )
        if (split.unsupported.isNotEmpty()) {
            showMessage(
                "Skipped ${split.unsupported.joinToString { it.name }}: " +
                    "this device cannot decode these audiobook formats"
            )
        }
        // Keep duplicates in the candidate list so the shared projection can
        // return Android-equivalent duplicate feedback instead of silently
        // dropping a second selection before it reaches state.
        val candidates = split.decodable.distinctBy { it.path }
        if (candidates.isEmpty()) return
        val pending = candidates.toMutableList()
        val probes = mutableListOf<SharedAudiobookProbe>()
        val total = candidates.size
        var finished = false
        fun finishImport() {
            if (finished) return
            finished = true
            val plan = planSharedAudiobookImport(
                probes = probes.toList(),
                mode = SharedAudiobookGroupingMode.AUTO,
                roleConvention = SharedAudiobookTagRoleConvention.STANDARD,
            )
            var addedCount = 0
            var duplicateCount = 0
            plan.books.forEach { planned ->
                val audiobook = planned.toSharedAudiobook(addedAt = currentTimestamp())
                val result = state.withAudiobookImportedToLibrary(audiobook)
                state = result.state
                when (result.status) {
                    SharedAudiobookImportStatus.ADDED -> addedCount += 1
                    SharedAudiobookImportStatus.DUPLICATE -> duplicateCount += 1
                    SharedAudiobookImportStatus.INVALID,
                    SharedAudiobookImportStatus.FAILED -> Unit
                }
            }
            if (announce) {
                selectMainPage(SharedMobileMainDestination.LIBRARY)
                showMessage(
                    when {
                        addedCount > 0 -> if (addedCount == 1) {
                            "Added 1 audiobook to Listen"
                        } else {
                            "Added $addedCount audiobooks to Listen"
                        }
                        duplicateCount > 0 -> if (duplicateCount == 1) {
                            "This audiobook is already in Listen"
                        } else {
                            "$duplicateCount audiobooks are already in Listen"
                        }
                        total == 1 -> "Could not import the selected audiobook"
                        else -> "Could not import the selected audiobooks"
                    }
                )
            }
        }
        candidates.forEach { file ->
            val stablePath = file.path.stableIosImportedFilePath()
            audiobookPlayer.extractAudiobookMetadata(
                filePath = file.path,
                fallbackTitle = file.name.substringBeforeLast('.').ifBlank { file.name },
            ) { title, author, album, durationMs ->
                probes += SharedAudiobookProbe(
                    sourceUri = stablePath,
                    displayName = file.name,
                    folderPath = stablePath.substringBeforeLast('/', ""),
                    relativePath = file.name,
                    sizeBytes = file.fileSize,
                    title = title,
                    album = album,
                    artist = author,
                    albumArtist = author,
                    composer = null,
                    trackNumber = Regex("""(?i)(?:part|teil|chapter|kapitel|track)\s*0*(\d{1,4})""")
                        .find(file.name.substringBeforeLast('.'))
                        ?.groupValues
                        ?.getOrNull(1)
                        ?.toIntOrNull(),
                    durationMs = durationMs,
                )
                pending.removeAll { it.path == file.path }
                if (pending.isEmpty()) finishImport()
            }
        }
    }

    fun requestCloudSyncIfEligible() {
        if (!cloudSyncEligible()) return
        bridge.requestCloudSync(
            SharedLibrarySnapshotJson.encode(
                state.toIosCloudSnapshot()
                    .withStableIosBookPaths()
                    .withStableIosAudiobookPaths()
                    .withoutTags()
            )
        )
    }

    /**
     * Android parity (`MainViewModel.uploadSingleBookMetadata` on reader
     * close): the metadata/position a book accumulates during reading is
     * pushed the moment the reader closes, so the other device sees the new
     * position within seconds instead of waiting for the next foreground
     * pull. Push-only (no downloads) keeps it cheap: the CloudKit push pass
     * fetches remote state, classifies dirty, and saves only winners.
     */
    fun uploadCloudSnapshotOnClose() {
        if (!state.isSyncEnabled || !cloudSyncEligibleIgnoringMasterToggle()) return
        bridge.uploadCloudSnapshot(
            SharedLibrarySnapshotJson.encode(
                state.toIosCloudSnapshot()
                    .withStableIosBookPaths()
                    .withStableIosAudiobookPaths()
                    .withoutTags()
            )
        )
    }

    LaunchedEffect(
        pendingCloudSyncSetup,
        state.isProUser,
        bridge.accountState.providers,
        bridge.accountState.googleDriveAuthorized,
    ) {
        if (!pendingCloudSyncSetup) return@LaunchedEffect
        val setupIntent = resolveCloudSyncSetupIntent(
            isProUser = state.isProUser,
            providers = bridge.accountState.providers,
            hasGoogleDrivePermission = bridge.accountState.googleDriveAuthorized,
            requiresGoogle = IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC,
        )
        if (setupIntent == CloudSyncSetupIntent.READY) {
            pendingCloudSyncSetup = false
            state = state.reduce(AppAction.SyncEnabledChanged(true))
            utilityScreen = IosUtilityScreen.SETTINGS
            showMessage(
                stringResolver.string(
                    if (IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC) {
                        "account_google_drive_sync_available"
                    } else {
                        "account_icloud_sync_available"
                    },
                    if (IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC) {
                        "Google Drive sync is available."
                    } else {
                        "iCloud sync is available."
                    },
                )
            )
            requestCloudSyncIfEligible()
        }
    }

    fun setFolderSyncEnabled(enabled: Boolean) {
        state = state.reduce(AppAction.FolderSyncEnabledChanged(enabled))
        if (shouldRequestCloudSyncAfterFolderSyncChange(enabled, state.isSyncEnabled)) {
            requestCloudSyncIfEligible()
        }
    }

    /**
     * Android parity (MainViewModel.refreshCloudFolderSyncState): rebuild the
     * settings projection from local bindings + repository state. iOS has no
     * Drive manifest repository yet, so roots/bindings stay empty until the
     * cloud executor lands; the projection still exercises the same shared
     * sorting/selection/conflict math so the surface cannot drift.
     */
    fun refreshIosCloudFolderSyncState() {
        val accountId = bridge.accountState.uid?.trim()?.takeIf { it.isNotBlank() }
        cloudFolderSelection = IosCloudFolderSyncPrefs.loadSelection(accountId)
        if (accountId == null) {
            cloudFolderIncomingPrompt = null
            return
        }
        val pendingIds = IosCloudFolderSyncPrefs.pendingIncomingRootIds(accountId)
        cloudFolderIncomingPrompt = selectCloudFolderIncomingPrompt(bridge.cloudFolderRootsState, pendingIds)
    }

    /**
     * Resume a folder-sync open that was interrupted by the Pro paywall.
     * Android's folder settings are usable as soon as the account and Pro
     * entitlement exist; folder transfers still need library sync turned on,
     * which the folder screen states plainly, so this must not flip the
     * library toggle the way [pendingCloudSyncSetup] does.
     */
    LaunchedEffect(pendingFolderSyncSetup, state.isProUser) {
        if (!pendingFolderSyncSetup) return@LaunchedEffect
        if (folderSyncSetupIntent() != CloudSyncSetupIntent.READY) return@LaunchedEffect
        pendingFolderSyncSetup = false
        refreshIosCloudFolderSyncState()
        utilityScreen = IosUtilityScreen.FOLDER_SYNC
        showMessage(
            stringResolver.string(
                "account_icloud_folder_ready",
                "Folder sync is available.",
            )
        )
    }

    /**
     * Android parity (MainViewModel.setCloudFolderSyncSelection): persist the
     * normalized selection, then queue a durable folder pass when sync is
     * enabled so the persisted policy is observed even if the process dies
     * after the dialog closes.
     */
    fun setIosCloudFolderSelection(selection: CloudFolderSyncSelection) {
        val accountId = bridge.accountState.uid?.trim()?.takeIf { it.isNotBlank() } ?: return
        if (!state.isProUser) return
        val normalized = selection.normalized()
        IosCloudFolderSyncPrefs.saveSelection(accountId, normalized)
        cloudFolderSelection = normalized
        // A selection must never be a no-op: re-register each local folder's
        // logical root before scheduling (Android registerLocalCloudFolders
        // inside setCloudFolderSyncSelection), so a root row lost to an
        // earlier "Delete from iCloud" is restored from the persisted folder.
        state.syncedFolders
            .filterNot { it.isCloudPlaceholder }
            .mapNotNull { folder ->
                folder.cloudRootId?.trim()?.takeIf { it.isNotBlank() }?.let { it to folder.name }
            }
            .forEach { (rootId, name) -> bridge.requestCloudFolderBind(rootId, name) }
        if (state.isSyncEnabled) {
            bridge.requestCloudFolderSync("sync", null, true)
        }
    }

    /**
     * Android parity (MainViewModel.recordIncomingCloudFolderChoice): persist
     * the materialization decision without ever uploading a local URI, opt
     * into sync selection for materializing choices, dismiss the prompt, and
     * pull when eligible. BIND_LOCAL_FOLDER completes after the folder picker
     * returns; call [completeIosFolderBindChoice] then.
     */
    fun recordIosIncomingCloudFolderChoice(
        prompt: CloudFolderIncomingFolderPrompt,
        choice: CloudFolderIncomingChoice,
    ) {
        val accountId = bridge.accountState.uid?.trim()?.takeIf { it.isNotBlank() } ?: return
        if (!state.isProUser) return
        if (choice == CloudFolderIncomingChoice.BIND_LOCAL_FOLDER) {
            pendingFolderBindPrompt = prompt
            onImportFolder()
            return
        }
        cloudFolderSelection = nextSelectionAfterIncomingChoice(
            current = cloudFolderSelection,
            promptRootId = prompt.rootId,
            choice = choice,
        ).also { IosCloudFolderSyncPrefs.saveSelection(accountId, it) }
        IosCloudFolderSyncPrefs.dismissIncomingPrompt(accountId, prompt.rootId, prompt.root.manifestRevision)
        cloudFolderIncomingPrompt = null
        // The decision is a binding, not just a preference (Android saves the
        // binding before pulling): CLOUD_ONLY never materializes and
        // DOWNLOAD_ALL downloads into this account's app storage.
        bridge.requestCloudFolderMaterialization(
            prompt.rootId,
            choice.materializationMode.name,
            prompt.root.manifestRevision,
        )
        if (shouldPullAfterIncomingChoice(choice, state.isSyncEnabled)) {
            bridge.requestCloudFolderSync("pull", prompt.rootId, true)
        }
        refreshIosCloudFolderSyncState()
    }

    /** Completes a deferred BIND_LOCAL_FOLDER choice after the picker returns. */
    fun completeIosFolderBindChoice(folderName: String) {
        val prompt = pendingFolderBindPrompt ?: return
        pendingFolderBindPrompt = null
        val accountId = bridge.accountState.uid?.trim()?.takeIf { it.isNotBlank() } ?: return
        cloudFolderSelection = nextSelectionAfterIncomingChoice(
            current = cloudFolderSelection,
            promptRootId = prompt.rootId,
            choice = CloudFolderIncomingChoice.BIND_LOCAL_FOLDER,
        ).also { IosCloudFolderSyncPrefs.saveSelection(accountId, it) }
        IosCloudFolderSyncPrefs.dismissIncomingPrompt(accountId, prompt.rootId, prompt.root.manifestRevision)
        cloudFolderIncomingPrompt = null
        bridge.requestCloudFolderBind(prompt.rootId, folderName)
        if (state.isSyncEnabled) {
            bridge.requestCloudFolderSync("pull", prompt.rootId, true)
        }
        refreshIosCloudFolderSyncState()
    }

    fun dismissIosIncomingCloudFolderPrompt() {
        val prompt = cloudFolderIncomingPrompt ?: return
        val accountId = bridge.accountState.uid?.trim()?.takeIf { it.isNotBlank() } ?: run {
            cloudFolderIncomingPrompt = null
            return
        }
        // "Not now" keeps a Folders placeholder: mirror Android's snooze,
        // which survives the next discovery pass instead of re-offering.
        IosCloudFolderSyncPrefs.snoozeIncomingPrompt(accountId, prompt.rootId, prompt.root.manifestRevision)
        cloudFolderIncomingPrompt = null
    }

    fun resolveIosCloudFolderConflict(
        conflict: CloudFolderConflictUiItem,
        resolution: CloudFolderConflictResolution,
    ) {
        // The executor revalidates the snapshot before applying, so a newer
        // revision surfaces a fresh conflict instead of applying a stale
        // choice (Android resolveCloudFolderConflict parity).
        bridge.requestCloudFolderConflictResolve(conflict.rootId, conflict.conflictId, resolution.name)
    }

    /**
     * Detach a synced folder from this device only, mirroring Android's
     * `removeCloudFolderFromDevice`: the cloud copy is untouched, so the
     * folder can be re-discovered through the incoming prompt later.
     */
    fun removeIosCloudFolderFromDevice(rootId: String) {
        val accountId = bridge.accountState.uid?.trim()?.takeIf { it.isNotBlank() } ?: return
        val normalized = rootId.trim().takeIf { it.isNotBlank() } ?: return
        bridge.requestCloudFolderDelete(normalized, false)
        IosCloudFolderSyncPrefs.forgetIncomingPrompt(accountId, normalized)
        val knownIds = bridge.cloudFolderRootsState.map { it.rootId }
        cloudFolderSelection = cloudFolderSelection.withoutRoot(normalized, knownIds)
            .also { IosCloudFolderSyncPrefs.saveSelection(accountId, it) }
        refreshIosCloudFolderSyncState()
    }

    /**
     * Delete a synced folder account-wide, mirroring Android's
     * `deleteCloudFolderFromDrive`: the executor publishes a tombstone so
     * other devices observe the deletion. Storage is the CloudKit folder
     * zone here, not Drive.
     */
    fun deleteIosCloudFolderEverywhere(rootId: String) {
        val normalized = rootId.trim().takeIf { it.isNotBlank() } ?: return
        bridge.requestCloudFolderDelete(normalized, true)
        refreshIosCloudFolderSyncState()
    }

    /**
     * Open the folder surface. The Pro entitlement is the only setup gate
     * (Android's is identical for folders), so a non-Pro account goes to the
     * account screen first instead of opening a screen that cannot transfer.
     */
    fun openIosFolderSync() {
        if (folderSyncSetupIntent() != CloudSyncSetupIntent.READY) {
            pendingFolderSyncSetup = true
            pendingCloudSyncSetup = false
            utilityScreen = IosUtilityScreen.ACCOUNT
            return
        }
        pendingFolderSyncSetup = false
        refreshIosCloudFolderSyncState()
        utilityScreen = IosUtilityScreen.FOLDER_SYNC
    }

    // P0 #1 foreground resume (Android WorkManager parity): Android re-gates
    // workers on foreground via the head listener + auth collectors; the iOS
    // executor re-runs discovery + pull on every foreground transition
    // instead of dying with the backgrounded process. Purchase reconciliation
    // stays foreground-only on both platforms (StoreKit/Billing re-query on
    // foreground + auth change).
    LaunchedEffect(bridge.appLifecycleState.eventId) {
        if (!bridge.appLifecycleState.isActive) return@LaunchedEffect
        refreshIosCloudFolderSyncState()
        requestCloudSyncIfEligible()
        // Folder sync has its own surface and gate, so it runs only when that
        // gate is armed (account + Pro + sync on, composed in the arm effect
        // above). The executor re-checks the same gate before every pass.
        if (bridge.cloudFolderSyncEligible()) {
            bridge.requestCloudFolderSync("pull", null, false)
        }
    }

    // Startup / entitlement re-arm. The first foreground event can fire
    // before StoreKit's entitlement check returns, so a signed-in Pro user
    // would otherwise wait for the *next* foreground transition (or a manual
    // tap) for their initial pull. Android's auth emission drives
    // verifyDeviceForProUser + SyncWorker enqueue; iOS mirrors that by
    // re-arming pull on `isProUser`/`isSyncEnabled` flipping true.
    var cloudStartupPullArmed by remember { mutableStateOf(false) }
    LaunchedEffect(state.isProUser, state.isSyncEnabled) {
        if (cloudStartupPullArmed) return@LaunchedEffect
        if (!state.isProUser || !state.isSyncEnabled) return@LaunchedEffect
        cloudStartupPullArmed = true
        requestCloudSyncIfEligible()
    }

    // Account switches reload the per-account folder selection, mirroring
    // Android's CloudFolderSyncPrefs.load(accountId) per auth emission.
    LaunchedEffect(iosAccountId) {
        cloudFolderSelection = IosCloudFolderSyncPrefs.loadSelection(iosAccountId)
        refreshIosCloudFolderSyncState()
    }

    // Arm the executor's second-line eligibility gate (account + Pro + sync),
    // mirroring Android's in-worker re-gate before every run. Everything is
    // composed here, on the main thread, so the executor only ever reads one
    // plain boolean; the iCloud account itself is checked by Swift before the
    // first CloudKit call.
    LaunchedEffect(
        iosAccountId,
        state.isProUser,
        state.isSyncEnabled,
    ) {
        val armed = IosFeatureGating.SHOW_FOLDER_SYNC &&
            iosAccountId != null && state.isProUser && state.isSyncEnabled
        bridge.armFolderSyncExecution(armed)
        // Arming is itself a reason to sync (Android enqueues a pull when the
        // toggle flips or the account re-enters scope).
        // The foreground effect covers later resumes; this covers the moment
        // the gates first open, including a cold start that begins armed.
        if (armed) bridge.requestCloudFolderSync("pull", null, false)
    }

    // Publish the per-folder scan watermarks so `bridge` can decide whether a
    // foreground transition is worth a directory walk. Kept next to the other
    // syncedFolders-driven effects so the two cannot drift apart.
    LaunchedEffect(state.syncedFolders) {
        bridge.publishFolderScanWatermarks(
            state.syncedFolders
                .filter { it.localSyncEnabled }
                .associate { it.name to it.lastScanTime }
        )
    }
    // Register every local folder as a logical root + LOCAL_MIRROR binding
    // (Android `registerLocalCloudFolders` parity). Registration is not
    // selection: unselected roots stay inert until the user opts in, so like
    // Android it only needs a signed-in account - the Pro and sync gates
    // guard every transfer, not the local bookkeeping.
    LaunchedEffect(
        state.syncedFolders,
        iosAccountId,
    ) {
        if (!IosFeatureGating.SHOW_FOLDER_SYNC) return@LaunchedEffect
        if (iosAccountId == null) return@LaunchedEffect
        state.syncedFolders
            .filterNot { it.isAppManaged || it.isCloudPlaceholder }
            .mapNotNull { folder ->
                folder.cloudRootId?.trim()?.takeIf { it.isNotBlank() }?.let { it to folder.name }
            }
            .forEach { (rootId, name) -> bridge.requestCloudFolderBind(rootId, name) }
    }

    @Composable
    fun IosAppDrawerContent(
        capabilities: MobileAppDrawerCapabilities,
        closeDrawer: () -> Unit,
        topInset: Dp = 0.dp,
        modifier: Modifier = Modifier,
    ) {
        fun runAction(action: () -> Unit) {
            action()
            closeDrawer()
        }
        // Intentional temporary iOS scope (IosFeatureGating): Google sign-in
        // is hidden while its logic stays intact for later. CloudKit library
        // and folder sync, credits purchase, and cloud TTS stay visible. Flip
        // the gating flags back to restore the hidden options.
        SharedMobileAppDrawerContent(
            account = MobileAccountPresentation(
                currentUser = state.currentUser,
                providers = bridge.accountState.providers,
                // Intentional temporary iOS scope: Apple-only sign-in.
                // Google logic is kept; re-add AccountAuthProvider.GOOGLE later.
                supportedSignInProviders = setOf(
                    AccountAuthProvider.APPLE,
                ),
                isProUser = state.isProUser,
                credits = state.credits,
                walletMicros = state.walletMicros,
                walletMigrated = state.walletMigrated,
                // StoreKit catalog availability is transient service state,
                // not an edition signal. Keep edition unknown until the
                // host exposes a real build-time capability.
                edition = null,
                signInLabel = readerString(
                    "account_sign_in",
                    // Intentional temporary iOS scope: Apple-only copy.
                    "Sign in with Apple",
                ),
                // Android parity: no signed-out description line. Android's
                // drawer shows only the sign-in action plus legal text.
                legalDisclosure = if (state.currentUser == null) {
                    MobileAccountLegalDisclosure(
                        text = readerString(
                            "legal_agreement_full",
                            "%1\$s you agree to our %2\$s and acknowledge you have read our %3\$s.",
                            readerString(
                                "account_drawer_by_signing_in",
                                // Intentional temporary iOS scope: Apple-only copy.
                                "By signing in with Apple,",
                            ),
                            readerString("legal_terms_of_service", "Terms of Service"),
                            readerString("legal_privacy_policy", "Privacy Policy"),
                        ),
                        termsLabel = readerString("legal_terms_of_service", "Terms of Service"),
                        privacyLabel = readerString("legal_privacy_policy", "Privacy Policy"),
                    )
                } else {
                    null
                },
            ),
            accountAvatar = { user, modifier -> IosAccountAvatar(user, modifier) },
            drawerCapabilities = capabilities,
            topInset = topInset,
            modifier = modifier,
            // Library and folder sync both run on CloudKit and are visible
            // (IosFeatureGating).
            showSyncControls = IosFeatureGating.SHOW_CLOUD_SYNC,
            showFolderSyncControls = IosFeatureGating.SHOW_FOLDER_SYNC,
            // Wallet balance badge next to Pro status.
            showCreditsBalance = IosFeatureGating.SHOW_WALLET_TOPUP,
            isSyncEnabled = state.isSyncEnabled,
            isFolderSyncEnabled = state.isFolderSyncEnabled,
            isCloudSyncing = bridge.isCloudSyncing,
            // Android parity (`HomeScreen.AppDrawerContent.onSignInClick` ->
            // `viewModel.signIn`): trigger Apple sign-in directly instead of
            // opening the account screen.
            onSignInClick = { runAction { bridge.requestAuthentication("APPLE") } },
            onSignOutClick = { runAction { showSignOutConfirmation = true } },
            onSyncToggle = { enabled ->
                val eligible = !enabled || cloudSyncEligibleIgnoringMasterToggle()
                if (eligible) {
                    state = state.reduce(AppAction.SyncEnabledChanged(enabled))
                    if (enabled) requestCloudSyncIfEligible()
                } else if (!state.isProUser) {
                    showMessage("Cloud sync requires Pro")
                }
            },
            onFolderSyncToggle = { enabled ->
                setFolderSyncEnabled(enabled)
            },
            onProClick = { runAction { utilityScreen = IosUtilityScreen.PRO } },
            onFontsClick = { runAction { utilityScreen = IosUtilityScreen.FONTS } },
            onAiSettingsClick = { runAction { utilityScreen = IosUtilityScreen.AI_SETTINGS } },
            onSettingsClick = { runAction { utilityScreen = IosUtilityScreen.SETTINGS } },
            onAppThemeClick = { runAction { showAppThemePanel = true } },
            onAboutClick = { runAction { utilityScreen = IosUtilityScreen.ABOUT } },
            onFeedbackClick = { runAction { utilityScreen = IosUtilityScreen.FEEDBACK } },
            onPrivacyPolicyClick = {
                runAction { openSharedMobileExternalUrl(IosLegalLinks.privacyPolicyUrl) }
            },
            onTermsClick = {
                runAction { openSharedMobileExternalUrl(IosLegalLinks.termsUrl) }
            },
            onLicensesClick = {
                runAction { openSharedMobileExternalUrl(IosLegalLinks.licensesUrl) }
            },
        )
    }



    fun refreshFolders() {
        state = state.copy(isRefreshing = true)
        onRefreshFolders()
        if (bridge.pendingFolderScans.isEmpty()) {
            state = state.copy(isRefreshing = false)
        }
    }


    fun removeManagedExternalBook(book: BookItem) {
        book.path?.let { bridge.removeImportedFiles(listOf(it)) }
        state = state.removeIosBooks(setOf(book.id))
        clearPendingIosExternalFileRemoval()
    }

    fun finishManagedExternalOpen(book: BookItem): Boolean {
        if (activeExternalBookId != book.id) return false
        val requestId = activeExternalRequestId
        when (mobileExternalFileCloseAction(activeExternalBehavior)) {
            MobileExternalFileCloseAction.KEEP -> {
                bridge.consumeExternalOpen(requestId)
                clearPendingIosExternalFileRemoval()
                requestCloudSyncIfEligible()
            }
            MobileExternalFileCloseAction.PROMPT -> {
                pendingExternalClosePrompt = book
                return true
            }
            MobileExternalFileCloseAction.DELETE -> {
                removeManagedExternalBook(book)
                bridge.consumeExternalOpen(requestId)
            }
        }
        activeExternalBookId = null
        activeExternalRequestId = null
        activeExternalBehavior = null
        return true
    }

    fun closeActiveReader(book: BookItem) {
        bridge.restoreReaderBrightness()
        bridge.setKeepScreenOn(false)
        activeReaderBook = null
        // A deep-link that never consumed (book failed to load, effect
        // bailed) must not fire on a later normal open of the same book:
        // readers latch the link per session, so dropping the pending copy
        // here is safe for live sessions.
        if (iosPendingLibrarySearchDeepLink?.bookId == book.id) {
            iosPendingLibrarySearchDeepLink = null
        }
        if (activeTemporaryBookId == book.id) {
            val requestId = activeExternalRequestId
            val temporaryPath = activeTemporaryBookPath
            if (!deleteIosExternalRequestDirectory(requestId, temporaryPath)) {
                // Legacy sessions did not persist a request id. Keep the
                // fallback narrowly scoped to the exact active file.
                temporaryPath?.let {
                    NSFileManager.defaultManager.removeItemAtPath(it, error = null)
                }
            }
            state = state.withMobileTemporaryBookClosed(book.id)
            bridge.consumeExternalOpen(requestId)
            activeTemporaryBookId = null
            activeTemporaryBookPath = null
            activeExternalRequestId = null
        } else {
            clearIosReaderSession()
            state = state.withoutMobileReaderSession()
            if (!finishManagedExternalOpen(book)) {
                // Android parity (`MainViewModel` reader-close): the reading
                // state accumulated during the session is pushed the moment
                // the reader closes. The old iOS path only pulled, so the
                // other device waited until the next foreground transition.
                uploadCloudSnapshotOnClose()
                requestCloudSyncIfEligible()
            }
        }
    }

    fun setMobileTabsEnabled(enabled: Boolean) {
        // Android benchmark (`AppUiModels.setTabsEnabled`): disabling keeps
        // the active tab in memory so re-enabling restores it. The reader
        // stays open on the active book; only the strip hides.
        state = state.withMobileTabsEnabled(enabled)
    }

    /**
     * Whether this host still owns the screen. The reflow reader has one session at a time, so the
     * active book is the whole check; a callback arriving for a replaced host would otherwise
     * close or open a tab on the wrong reader.
     */
    fun iosIsHostingReader(book: BookItem): Boolean = activeReaderBook?.id == book.id

    /**
     * Closes a reflow tab. Mirrors the PDF strip's close: the reader follows the set's next active
     * tab only when the closed tab was the one on screen, and closing another reader's tab never
     * touches this reader.
     */
    fun closeIosTextTab(tab: BookItem, readerBookInHost: BookItem) {
        val closingActiveTab = tab.id == state.activeTextTabBookId
        state = state.withMobileBookClosed(ReaderTabKind.TEXT, tab.id)
        finishManagedExternalOpen(tab)
        if (!closingActiveTab || readerBookInHost.id != tab.id) return
        val nextBook = state.activeTabFor(ReaderTabKind.TEXT)?.let { nextId ->
            state.rawLibraryBooks.firstOrNull { it.id == nextId }
        }
        if (nextBook == null) {
            closeActiveReader(readerBookInHost)
        } else {
            activeReaderBook = nextBook
            persistIosReaderSession(nextBook)
        }
    }

    fun closeHomeTab(book: BookItem) {
        state = state.closeTab(book.id)
        // Android parity (`MainViewModel.closeTab` -> `switchTab(next)`):
        // closing the currently open book from Home must move the reader to
        // the next active tab instead of leaving it on a closed book.
        if (activeReaderBook?.id != book.id) return
        val nextBook = book.readerTabKind()
            ?.let { kind -> state.activeTabFor(kind) }
            ?.let { nextId -> state.rawLibraryBooks.firstOrNull { it.id == nextId } }
        if (nextBook == null) {
            clearIosReaderSession()
            state = state.withoutMobileReaderSession()
            activeReaderBook = null
        } else {
            activeReaderBook = nextBook
            persistIosReaderSession(nextBook)
        }
    }

    /**
     * Applies the tab order a Home drag produced. Home lists both readers in one switcher, so the
     * order arrives with the set it happened in; nothing else about the session changes.
     */
    fun reorderHomeTabs(kind: ReaderTabKind, orderedBookIds: List<String>) {
        state = state.withMobileTabsReordered(kind, orderedBookIds)
    }

    fun closeAllHomeTabs() {
        // Android parity (`MainViewModel.closeAllTabs(kind = null)`): the library's close-all
        // spans both readers, so closing every tab also exits the reader instead of leaving a
        // selection behind. Home lists EPUB and PDF tabs in one menu, so both sets close.
        state = ReaderTabKind.entries
            .fold(state) { acc, kind -> acc.reduce(AppAction.BookTabsClosed(kind)) }
            .withoutMobileReaderSession()
        clearIosReaderSession()
        activeReaderBook = null
    }

    LaunchedEffect(state.rawLibraryBooks, pdfSplitWorkspace) {
        if (!pdfSplitWorkspace.isOpen) return@LaunchedEffect
        val recovery = recoverIosPdfSplitWorkspace(pdfSplitWorkspace, state.rawLibraryBooks)
        if (!recovery.hasMissingPanes || recovery.workspace == pdfSplitWorkspace) return@LaunchedEffect

        val missingIds = recovery.missingPanes.mapNotNull { pane ->
            pdfSplitWorkspace.pane(pane)?.bookId
        }.toSet()
        pdfSplitWorkspace = recovery.workspace
        splitRecoveryMessagePending = true
        splitRecoveryHadSurvivor = recovery.survivingDocument != null
        recovery.survivingDocument?.let { survivor ->
            resolveIosPdfSplitBook(survivor, state.rawLibraryBooks)?.let { book ->
                activeReaderBook = book
                persistIosReaderSession(book)
            }
        } ?: run {
            if (activeReaderBook?.id in missingIds) {
                clearIosReaderSession()
                state = state.withoutMobileReaderSession()
                activeReaderBook = null
            }
        }
    }

    LaunchedEffect(state.rawLibraryBooks, state.activeTabBookId, state.activeTextTabBookId) {
        // Any library deletion path prunes tabs via `removeIosBooks`; when
        // the pruned book is the open reader, follow Android's close/switch
        // behavior instead of staying on a deleted file. The next tab comes
        // from the reader's own kind, so a deleted PDF never lands the user in
        // a text book (and vice versa).
        val current = activeReaderBook ?: return@LaunchedEffect
        if (state.rawLibraryBooks.any { it.id == current.id }) return@LaunchedEffect
        val nextBook = current.readerTabKind()
            ?.let { kind -> state.activeTabFor(kind) }
            ?.let { nextId -> state.rawLibraryBooks.firstOrNull { it.id == nextId } }
        if (nextBook == null) {
            clearIosReaderSession()
            state = state.withoutMobileReaderSession()
            activeReaderBook = null
        } else {
            activeReaderBook = nextBook
            persistIosReaderSession(nextBook)
        }
    }

    fun updateIosBookMetadata(book: BookItem) {
        val current = state.rawLibraryBooks.firstOrNull { it.id == book.id } ?: return
        scope.launch {
            withContext(Dispatchers.Default) {
                persistIosEpubMetadataEdit(current, book)
            }.onSuccess { persisted ->
                val folderName = current.sourceFolder
                if (!folderName.isNullOrBlank() && !persisted.path.isNullOrBlank()) {
                    val replacement = bridge.replaceFolderManagedFile(folderName, persisted.path)
                    if (replacement == null) {
                        showMessage("Could not write the edited EPUB back to $folderName")
                        refreshFolders()
                    } else {
                        val synced = persisted.copy(
                            fileSize = replacement.fileSize,
                            fileContentModifiedTimestamp = replacement.lastModifiedTimestamp,
                        )
                        state = state.withUpdatedIosBook(synced)
                        if (activeReaderBook?.id == synced.id) activeReaderBook = synced
                        showMessage("EPUB metadata updated")
                    }
                } else {
                    state = state.withUpdatedIosBook(persisted)
                    if (activeReaderBook?.id == persisted.id) activeReaderBook = persisted
                    showMessage("EPUB metadata updated")
                }
            }.onFailure {
                showMessage(it.message ?: "Could not update EPUB metadata")
            }
        }
    }

    LaunchedEffect(bridge.pendingCloudSync) {
        val pending = bridge.pendingCloudSync ?: return@LaunchedEffect
        val localSnapshot = state.toIosCloudSnapshot()
        val remoteSnapshot = SharedLibrarySnapshotJson.decodeOrEmpty(pending.remoteSnapshotJson)
        val legacyPdfBookmarksByBookId = decodeLegacyIosPdfBookmarksByBookId(pending.remoteSnapshotJson)
        val mergedSnapshot = mergeCloudLibrarySnapshotWithDownloadedBooks(
            local = localSnapshot,
            remote = remoteSnapshot,
            downloadedBookPaths = pending.downloadedBookPaths,
        )
        val migratedLegacyPdfBookmarkBookIds = mutableSetOf<String>()
        mergedSnapshot.pdfSidecars.forEach { sidecar ->
            val book = mergedSnapshot.books.firstOrNull { it.id == sidecar.bookId } ?: return@forEach
            val payload = SharedPdfCloudSidecarCodec.decode(
                rawDataJson = sidecar.data,
                fallbackPageCount = 1,
                fallbackPageIndex = book.lastPageIndex ?: 0,
            )
            val legacySidecarBookmarks = decodeLegacyIosPdfBookmarks(sidecar.data)
            val legacyBookmarks = legacySidecarBookmarks.ifEmpty {
                legacyPdfBookmarksByBookId[book.id].orEmpty()
            }
            val restored = payload?.readerState ?: payload?.let {
                SharedPdfReaderState.initial(
                    pageCount = 1,
                    initialPageIndex = book.lastPageIndex ?: 0,
                ).copy(
                    bookmarks = legacyBookmarks,
                    annotations = it.annotations,
                    richTextDocumentJson = it.richTextDocumentJson.orEmpty(),
                )
            } ?: legacyPdfBookmarksByBookId[book.id]
                ?.takeIf { it.isNotEmpty() }
                ?.let { bookmarks ->
                    SharedPdfReaderState.initial(
                        pageCount = 1,
                        initialPageIndex = book.lastPageIndex ?: 0,
                    ).copy(bookmarks = bookmarks)
                }
            if (restored != null) {
                if (legacyBookmarks.isNotEmpty() && payload?.readerState == null) {
                    migratedLegacyPdfBookmarkBookIds += book.id
                }
                persistIosPdfReaderState(book, restored)
                NSUserDefaults.standardUserDefaults.setInteger(
                    value = maxOf(sidecar.timestamp, payload?.modifiedTimestamp ?: 0L),
                    forKey = book.iosPdfSidecarTimestampKey(),
                )
            }
        }
        // Older Android library snapshots kept PDF bookmarks in the book
        // record rather than the portable sidecar.  Preserve those records
        // even when the remote snapshot has no sidecar entry yet.
        legacyPdfBookmarksByBookId.forEach { (bookId, bookmarks) ->
            if (bookId in migratedLegacyPdfBookmarkBookIds || bookmarks.isEmpty()) return@forEach
            val book = mergedSnapshot.books.firstOrNull { it.id == bookId && it.type == FileType.PDF }
                ?: return@forEach
            if (loadPersistedIosPdfReaderStateFromDefaults(book) != null) return@forEach
            persistIosPdfReaderState(
                book,
                SharedPdfReaderState.initial(
                    pageCount = 1,
                    initialPageIndex = book.lastPageIndex ?: 0,
                ).copy(bookmarks = bookmarks),
            )
        }
        // A remote tombstone that wins the LWW race must take the local bytes
        // with it. Android does that: a remote `isDeleted` doc newer than local
        // runs `bookStore.deleteFilePermanently(bookId)`, which deletes the file
        // and every local artifact (cover, PDF sidecars, caches). iOS used to
        // rebuild the snapshot only, so the row disappeared while the file,
        // cover and sidecar stayed on disk. Because import identity is the file
        // content hash, re-importing the same book then matched the orphaned
        // file and the "deleted" book silently came back.
        val booksRemovedByTombstone = booksRemovedByCloudTombstones(
            local = localSnapshot,
            merged = mergedSnapshot,
        )
        if (booksRemovedByTombstone.isNotEmpty()) {
            bridge.purgeDeletedBookArtifacts(
                bookIds = booksRemovedByTombstone.map { it.id },
                bookPaths = booksRemovedByTombstone.mapNotNull { it.path },
                coverPaths = booksRemovedByTombstone.mapNotNull { it.coverImagePath },
            )
        }
        val mergedPdfSidecars = mergedSnapshot.pdfSidecars
        if (mergedPdfSidecars.isNotEmpty()) {
            scope.launch(Dispatchers.Default) {
                mergedPdfSidecars.forEach { sidecar ->
                    IosPdfCloudSidecarStore.write(sidecar.bookId, sidecar.data)
                }
            }
        }
        // The snapshot owns the library and preferences, not the account
        // session. Rebuilding state from it used to reset currentUser to null
        // and Pro/wallet/sync-toggle to their defaults, so every completed sync
        // looked like a sign-out even though Firebase was still authenticated.
        val previousState = state
        state = mergedSnapshot
            .withResolvedIosBookPaths()
            .withResolvedIosAudiobookPaths()
            .toSharedMobileReaderState()
            .preservingSessionFrom(previousState)
        pendingUnavailableBookId?.let { bookId ->
            val downloaded = state.rawLibraryBooks.firstOrNull { it.id == bookId && it.isAvailable }
            pendingUnavailableBookId = null
            if (downloaded != null) {
                openLibraryBook(downloaded)
            } else {
                showMessage("The book could not be downloaded")
            }
        }
        // Push only what the merge actually left local. After a pull the old
        // code pushed unconditionally, doubling every sync even when the
        // remote was already authoritative. Compare pre-merge local vs the
        // just-fetched remote with the shared LWW clocks (Android applies
        // updates without echoing a full snapshot back).
        if (cloudSnapshotHasLocalUpdates(local = localSnapshot, remote = remoteSnapshot)) {
            bridge.uploadCloudSnapshot(
                SharedLibrarySnapshotJson.encode(
                    mergedSnapshot
                        .withStableIosBookPaths()
                        .withStableIosAudiobookPaths()
                        .withoutTags()
                )
            )
        }
        bridge.consumeCloudSnapshot()
    }

    val externalOpenFailureMessage = readerString("error_external_open_failed", "Unable to open this file.")
    LaunchedEffect(bridge.externalOpenFailureFileName, externalOpenFailureMessage) {
        if (bridge.externalOpenFailureFileName == null) return@LaunchedEffect
        showMessage(externalOpenFailureMessage)
        bridge.consumeExternalOpenFailure()
    }

    LaunchedEffect(bridge.pendingExternalOpen) {
        val request = bridge.pendingExternalOpen ?: return@LaunchedEffect
        request.ttsTarget?.let { target ->
            val book = state.rawLibraryBooks.firstOrNull { it.id == target.bookId }
            if (book == null) {
                showMessage("Could not find the book for this TTS session")
            } else {
                val locator = ReaderLocator(
                    chapterIndex = target.chapterIndex,
                    pageIndex = target.pageIndex,
                    startOffset = target.startOffset,
                    blockIndex = target.blockIndex,
                    charOffset = target.charOffset,
                    cfi = target.sourceCfi,
                )
                openLibraryBook(book.copy(readerPosition = locator))
            }
            bridge.consumeExternalOpen()
            return@LaunchedEffect
        }
        val existing = state.rawLibraryBooks.firstOrNull {
            request.addToLibrary && (
                it.path == request.file.path ||
                    (request.file.contentId.isNotBlank() && it.id == request.file.contentId)
                )
        }
        val externalBook = existing
            ?: listOf(request.file).toImportedBooks(existingBooks = state.rawLibraryBooks).firstOrNull()
                ?.let { imported ->
                    if (request.addToLibrary) imported else imported.copy(
                        id = "ios_temporary_${currentTimestamp()}_${request.file.path.hashCode()}"
                    )
                }
        if (externalBook != null && externalBook.type !in IOS_NATIVE_READER_FILE_TYPES) {
            showMessage("This file type is not supported")
            bridge.failExternalOpen("This file type is not supported")
        } else if (externalBook != null) {
            if (request.addToLibrary && existing == null) {
                addBooksToLibrary(listOf(externalBook), "Added ${externalBook.displayName}")
            }
            if (request.addToLibrary) {
                activeExternalBookId = externalBook.id
                activeExternalRequestId = request.requestId
                activeExternalBehavior = request.behavior
            } else {
                activeExternalRequestId = request.requestId
            }
            openLibraryBook(externalBook, temporary = !request.addToLibrary)
        } else {
            showMessage("This file type is not supported")
            bridge.failExternalOpen("This file type is not supported")
        }
    }

    LaunchedEffect(bridge.importedFiles, bridge.pendingImportBatches, bridge.pendingFolderScans) {
        bridge.pendingImportBatches.firstOrNull()?.let { batch ->
            if (batch.wasCancelled) {
                batch.message?.let(::showMessage)
                bridge.consumeImportBatch()
                return@let
            }
            val audioSplit = splitFilesByAudiobookDecodability(
                batch.files.filter { SharedAudiobookFormats.supportsFileName(it.name) },
                IosImportedFile::name,
            )
            val audioFiles = audioSplit.decodable
            if (audioSplit.unsupported.isNotEmpty()) {
                showMessage(
                    "Skipped ${audioSplit.unsupported.joinToString { it.name }}: " +
                        "this device cannot decode these audiobook formats"
                )
            }
            val bookFiles = batch.files.filterNot { SharedAudiobookFormats.supportsFileName(it.name) }
            val existingBooks = state.rawLibraryBooks
            val outcome = planMobileImportBatch(
                files = bookFiles.map { file ->
                    ImportedBookFile(
                        name = file.name,
                        uriString = null,
                        localPath = file.path,
                        size = file.fileSize,
                        // Identity order mirrors Android (`addFileToRecent` uses the
                        // SHA-256 content hash, which is also the CloudKit record
                        // name): a catalog-supplied content id, then the file's own
                        // content hash, and only then a path-derived fallback.
                        //
                        // Never leave this null. SharedImportPlanner.stableImportId
                        // falls back to localPath, and a device-local absolute path
                        // becomes the CloudKit record name: it contains '/', it embeds
                        // this device's UDID and app-container GUID, and it differs
                        // between a device that imported the book and one that
                        // downloaded it. That is what made one book sync as two
                        // records and materialize as two files.
                        id = file.contentId.takeIf { it.isNotBlank() }
                            ?: iosFileContentSha256Hex(file.path)
                            ?: "ios_import_${file.path.stableIosImportedFilePath().normalizedId()}",
                    )
                },
                existingBookIds = state.rawLibraryBooks.mapTo(mutableSetOf()) { it.id },
                failedCount = batch.failedCount,
            )
            val bookToOpen = outcome.singleSelectionOpenBook(existingBooks).takeIf { batch.autoOpen }
            val rejectedPaths = outcome.plan.decisions
                .filterNot { it.status == com.aryan.reader.shared.SharedImportDecisionStatus.IMPORTABLE }
                .mapNotNull { it.file.localPath }
            if (rejectedPaths.isNotEmpty()) {
                bridge.removeImportedFiles(rejectedPaths)
            }
            if (outcome.plan.importedBooks.isNotEmpty()) {
                addBooksToLibrary(
                    outcome.plan.importedBooks,
                    "Added ${outcome.counts.addedCount} book(s)",
                )
            } else if (bookFiles.isNotEmpty() || audioFiles.isEmpty()) {
                val feedback = SharedImportPlanner.feedbackForCounts(
                    counts = outcome.counts,
                    importedMessage = "Added ${outcome.counts.addedCount} book(s)",
                    duplicateMessage = if (outcome.counts.duplicateCount == 1) {
                        "This book is already in the library"
                    } else {
                        "${outcome.counts.duplicateCount} books are already in the library"
                    },
                    unsupportedMessage = "This file type is not supported",
                    failedMessage = "Could not import the selected file(s)",
                )
                showMessage(feedback.message)
            }
            if (audioFiles.isNotEmpty()) {
                importIosAudiobooks(audioFiles)
            }
            bookToOpen?.let(::openLibraryBook)
            bridge.consumeImportBatch()
        }

        bridge.pendingFolderScans.firstOrNull()?.let { scan ->
            val effectiveStatus = scan.effectiveScanStatus
            IosDiagnosticLogStore.record(
                LOCAL_FOLDER_SCAN_LOG_TAG,
                "consume folder=${scan.folderName} succeeded=${scan.succeeded} " +
                    "status=$effectiveStatus files=${scan.files.size}",
            )
            if (!scan.succeeded) {
                showMessage(mobileFolderScanFailureMessage(scan.folderName, scan.scanDetail))
                bridge.consumeFolderScan()
                state = state.copy(isRefreshing = bridge.pendingFolderScans.isNotEmpty())
                return@LaunchedEffect
            }
            val now = currentTimestamp()
            val configuredFolder = state.syncedFolders.firstOrNull { it.name == scan.folderName }
            if (!shouldApplyMobileFolderScan(configuredFolder)) {
                bridge.consumeFolderScan()
                state = state.copy(isRefreshing = bridge.pendingFolderScans.isNotEmpty())
                return@LaunchedEffect
            }
            // A linked folder may be a book root that also contains audio.
            // Stage those bytes in app-owned storage and add them to Listen,
            // never to rawLibraryBooks. Android's FolderSyncWorker takes the
            // same branch before its generic book sync.
            val knownAudiobookSources = state.audiobooks
                .asSequence()
                .flatMap { it.effectiveParts.asSequence() }
                .mapNotNull { it.sourceUri }
                .toSet()
            val folderAudiobooks = withContext(Dispatchers.Default) {
                withIosFolderScope(scan.folderName) { root ->
                    stageIosFolderAudiobooks(
                        folderName = scan.folderName,
                        files = scan.files,
                        folderRoot = root,
                        knownSources = knownAudiobookSources,
                    )
                }.orEmpty()
            }
            if (folderAudiobooks.isNotEmpty()) {
                importIosAudiobooks(folderAudiobooks, announce = false)
            }
            // Books indexed before in-place reads still point at the managed
            // copy. Re-point them at a provider ref so the next reconciliation
            // does not see every book as a new file and re-add it. Without
            // this, the old rows would linger alongside the ref-backed ones.
            val migratedState = state.migratedIosFolderBooks(scan.folderName)
            if (migratedState !== state) {
                state = migratedState
                persistIosLibrarySnapshot(state)
            }
            val folderForScan = configuredFolder
                ?: SyncedFolder(
                    uriString = "ios-local-folder://${scan.folderName.normalizedId()}",
                    name = scan.folderName,
                    lastScanTime = 0L,
                    // A folder that already belongs to a cloud root must adopt
                    // that root id instead of minting one, or the same content
                    // would publish twice under two roots (Android binds the
                    // prompt's rootId to the SAF tree and mints nothing):
                    // - a folder picked to satisfy a BIND_LOCAL_FOLDER prompt;
                    // - a folder the cloud executor just materialized
                    //   (`cloud_mirror` scan detail feeds these rows).
                    cloudRootId = pendingFolderBindPrompt?.rootId
                        ?: bridge.cloudFolderRootsState
                            .firstOrNull { it.name == scan.folderName }
                            ?.rootId
                        ?: newIosCloudRootId(),
                )
            // Sidecars carry reading position, highlights and edited metadata
            // for folder books, so they survive a rescan, a device change and a
            // reinstall. Android reads them here too; iOS previously hardcoded
            // an empty map, which is why a folder book's state was lost.
            // Scope spans the whole batch read; short-resolve then read dies on
            // device after stop.
            val remoteMetadata = withIosFolderScope(scan.folderName) { root ->
                IosFolderSidecarStore.readAllMetadata(root)
            }.orEmpty()
            if (remoteMetadata.isNotEmpty()) {
                IosDiagnosticLogStore.record(
                    LOCAL_FOLDER_SCAN_LOG_TAG,
                    "sidecars.read folder=${scan.folderName} count=${remoteMetadata.size}",
                )
            }
            val syncResult = LocalFolderSyncEngine.syncFolder(
                state = state,
                folder = folderForScan.copy(uriString = scan.folderName),
                files = scan.files,
                remoteMetadata = remoteMetadata,
                nowMillis = now,
                scanStatus = effectiveStatus,
            )
            IosDiagnosticLogStore.record(
                LOCAL_FOLDER_SCAN_LOG_TAG,
                "applied folder=${scan.folderName} status=$effectiveStatus " +
                    "new=${syncResult.stats.newBooks} updated=${syncResult.stats.updatedBooks} " +
                    "removed=${syncResult.stats.removedBooks} migrated=${syncResult.stats.migratedBooks}",
            )
            // A no-change foreground must report updated=0. When it does not, the
            // scanned size/mtime for the drifted book is logged so the offending
            // field can be identified without a device repro.
            if (syncResult.stats.updatedBooks > 0 && syncResult.stats.newBooks == 0) {
                syncResult.state.rawLibraryBooks
                    .filter { it.sourceFolder == scan.folderName }
                    .forEach { book ->
                        val scanned = scan.files.firstOrNull { it.stableBookId == book.id }
                        IosDiagnosticLogStore.record(
                            LOCAL_FOLDER_SCAN_LOG_TAG,
                            "applied.drift folder=${scan.folderName} id=${book.id} " +
                                "scannedSize=${scanned?.size} scannedMtime=${scanned?.lastModified} " +
                                "bookSize=${book.fileSize} bookMtime=${book.fileContentModifiedTimestamp} " +
                                "scannedPath=${scanned?.path} bookPath=${book.path}",
                        )
                    }
            }
            val syncedFolder = folderForScan.copy(lastScanTime = now)
            state = syncResult.state.copy(
                syncedFolders = (
                    state.syncedFolders.filterNot { it.name == scan.folderName } + syncedFolder
                ).sortedWith(compareByNatural { it.name }),
            )
            // Completes a deferred BIND_LOCAL_FOLDER incoming choice once the
            // picker folder has been indexed locally. Mirrors Android, where
            // the SAF grant returns to AppNavigation and then persists the
            // LOCAL_MIRROR binding + selection + pull.
            if (pendingFolderBindPrompt != null) {
                completeIosFolderBindChoice(scan.folderName)
            }
            if (syncResult.stats.newBooks > 0) {
                selectMainPage(SharedMobileMainDestination.LIBRARY)
                selectLibraryTab(SharedMobileLibraryTab.BOOKS)
                showMessage("Added ${syncResult.stats.newBooks} book(s) from ${scan.folderName}")
            } else if (
                syncResult.stats.updatedBooks > 0 ||
                syncResult.stats.removedBooks > 0 ||
                syncResult.stats.migratedBooks > 0
            ) {
                showMessage("Refreshed ${scan.folderName}")
            }
            bridge.consumeFolderScan()
            state = state.copy(isRefreshing = bridge.pendingFolderScans.isNotEmpty())
        }

        bridge.importedFiles
            .filter { it.sourceFolder.isBlank() && it.contentId.isNotBlank() }
            .forEach { imported ->
                val legacyBook = state.rawLibraryBooks.firstOrNull {
                    it.path == imported.path && it.id != imported.contentId
                } ?: return@forEach
                state = if (state.rawLibraryBooks.none { it.id == imported.contentId }) {
                    state.withMigratedMobileBookIdentity(legacyBook.id, imported.contentId)
                } else {
                    state.removeIosBooks(setOf(legacyBook.id))
                }
            }
        val duplicateManagedPaths = bridge.importedFiles
            .filter { it.sourceFolder.isBlank() && it.contentId.isNotBlank() }
            .filter { imported ->
                state.rawLibraryBooks.any { book ->
                    book.id == imported.contentId && book.path != imported.path
                }
            }
            .map { it.path }
        if (duplicateManagedPaths.isNotEmpty()) {
            bridge.removeImportedFiles(duplicateManagedPaths)
            showMessage("This book is already in the library")
        }
        val importedBooks = bridge.importedFiles
            .filter { it.sourceFolder.isBlank() }
            .toImportedBooks(existingBooks = state.rawLibraryBooks)
        if (importedBooks.isNotEmpty()) {
            val importedCount = importedBooks
                .distinctBy { it.id }
                .count { book -> state.rawLibraryBooks.none { it.id == book.id } }
            if (importedCount > 0) {
                addBooksToLibrary(importedBooks, "Added $importedCount import(s)")
            }
        }
        // Presentation extraction (covers/metadata) moved to the dedicated
        // `pendingPresentationIds` effect below, so books that arrive via a
        // CloudKit download also get a cover without being opened.
    }

    // Cover/metadata extraction for every book that still lacks it. Keyed on
    // the *pending set*, not the whole library, so routine state churn
    // (page turns) cannot cancel an in-flight extraction; each persisted
    // result shrinks the set and re-triggers the effect for the remainder.
    // Runs after imports AND after a CloudKit pull materializes downloaded
    // books, so grids populate without opening a book (Android parity:
    // `BookImporter` extracts on import/download).
    val pendingPresentationIds = state.rawLibraryBooks
        .filter(::needsIosPresentationExtraction)
        .map { it.id }
    // A book filtered out above never reaches extraction, so it silently never
    // gets a cover. Log which books the gate excluded, not just the ones that got
    // in: "no extract.start line for this book" is otherwise uninterpretable.
    LaunchedEffect(pendingPresentationIds, state.rawLibraryBooks.size) {
        val skipped = state.rawLibraryBooks.filter { book ->
            book.id !in pendingPresentationIds &&
                book.coverImagePath.isNullOrBlank() &&
                book.type in IosPresentationMetadataTypes
        }
        IosDiagnosticLogStore.record(
            LIBRARY_COVER_LOG_TAG,
            "queue.snapshot library=${state.rawLibraryBooks.size} " +
                "pending=${pendingPresentationIds.size} skipped=${skipped.size}" +
                if (skipped.isEmpty()) {
                    ""
                } else {
                    " skippedIds=" +
                        skipped.take(MaxCoverQueueLogEntries).joinToString { it.id }
                },
        )
    }
    // Key on the pending id set, not on its emptiness. Keying on a boolean meant
    // the effect only ran on the empty -> non-empty edge, so a book that arrived
    // from a CloudKit pull while other books were still pending never started
    // extraction: covers showed up only after opening the book. The `attempted`
    // set is hoisted so a relaunch resumes with the work already done instead of
    // re-extracting it, which is what previously made a mid-loop state update
    // (which shrinks the list) cancel the coroutine.
    // Plain remembered set, not snapshot state: it is only read and written
    // inside the effect, and mutating a `mutableStateOf` collection in place
    // is not safe to read from a coroutine.
    val presentationAttempted = remember { mutableSetOf<PresentationAttemptKey>() }
    LaunchedEffect(pendingPresentationIds) {
        val attempted = presentationAttempted
        // Book ids are content hashes, so a book that is deleted and re-imported —
        // or restored from a snapshot — comes back under the *same* id with no
        // cover, because covers sync as a path reference rather than as bytes.
        // Keying "already done" on the bare id therefore suppressed extraction for
        // the rest of the session, and the cover only appeared after a relaunch
        // reset this set. Key on id *and* path, and drop entries whose book has
        // left the library, so a returning book is picked up again.
        attempted.retainAll(state.rawLibraryBooks.mapTo(mutableSetOf(), PresentationAttemptKey::of))
        while (true) {
            val book = state.rawLibraryBooks.firstOrNull { candidate ->
                PresentationAttemptKey.of(candidate) !in attempted &&
                    needsIosPresentationExtraction(candidate)
            } ?: break
            attempted += PresentationAttemptKey.of(book)
            // A folder book and an imported book reach this loop by different
            // routes (folder scan vs. picker import), and a cover that silently
            // fails to appear is indistinguishable from one that was never
            // attempted. Log the resolved path so a failure is attributable.
            IosDiagnosticLogStore.record(
                LIBRARY_COVER_LOG_TAG,
                "extract.start id=${book.id} type=${book.type} " +
                    "existingCover=${book.coverImagePath} " +
                    "sourceFolder=${book.sourceFolder} path=${book.path} " +
                    "resolved=${book.path.resolveIosEpubSourcePath()}",
            )
            // PDF cover/metadata extraction rasterizes a page through PDFium; keep it off the
            // UI thread and serialized with the shared reader pipeline (Android parity).
            val (presentation, coverPath) = withContext(Dispatchers.Default) {
                val extracted = if (book.type == FileType.PDF) {
                    IosPdfiumRuntime.mutex.withLock { extractIosBookPresentation(book) }
                } else {
                    extractIosBookPresentation(book)
                }
                // A comic's first page can be a multi-megabyte scan. Normalizing and
                // writing it belongs here with extraction, not on the main thread.
                val path = extracted.coverBytes
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { bytes -> persistIosGeneratedCover(book, bytes) }
                extracted to path
            }
            IosDiagnosticLogStore.record(
                LIBRARY_COVER_LOG_TAG,
                "extract.done id=${book.id} coverBytes=${presentation.coverBytes?.size} " +
                    "coverPath=$coverPath title=${presentation.title} series=${presentation.seriesName}",
            )
            if (
                presentation.title != null ||
                presentation.author != null ||
                presentation.seriesName != null ||
                presentation.description != null ||
                coverPath != null
            ) {
                state = state.withUpdatedIosBook(
                    book.copy(
                        title = presentation.title ?: book.title,
                        author = presentation.author ?: book.author,
                        coverImagePath = coverPath ?: book.coverImagePath,
                        seriesName = presentation.seriesName?.takeIf { book.seriesName.isNullOrBlank() }
                            ?: book.seriesName,
                        seriesIndex = presentation.seriesIndex?.takeIf { book.seriesIndex == null }
                            ?: book.seriesIndex,
                        // Never clobber a description the user edited: only fill
                        // a blank one, or one that still equals the extracted
                        // original.
                        description = presentation.description?.takeIf {
                            book.description.isNullOrBlank() || book.description == book.originalDescription
                        } ?: book.description,
                    ),
                )
            }
            // Written back into `state.rawLibraryBooks`, which is what the library
            // grid reads. If this lands and the grid still shows no cover, the break
            // is downstream of extraction and the render.result lines will say so.
            val stored = state.rawLibraryBooks.firstOrNull { it.id == book.id }?.coverImagePath
            IosDiagnosticLogStore.record(
                LIBRARY_COVER_LOG_TAG,
                "extract.state id=${book.id} coverImagePath=$stored",
            )
        }
        IosDiagnosticLogStore.record(
            LIBRARY_COVER_LOG_TAG,
            "extract.queue-drained attempted=${attempted.size} " +
                // Books still pending but already attempted this session are the
                // signature of the stale-key bug, so name them rather than only
                // counting them.
                "remainingPending=${pendingPresentationIds.size} " +
                "blockedIds=" + state.rawLibraryBooks
                    .filter { it.id in pendingPresentationIds }
                    .filter { PresentationAttemptKey.of(it) in attempted }
                    .take(MaxCoverQueueLogEntries)
                    .joinToString { it.id }
                    .ifBlank { "none" },
        )
    }

    @Composable
    fun renderIosPdfHost(
        paneBook: BookItem,
        onBack: () -> Unit,
        onOpenSplit: (() -> Unit)? = null,
        hostConfig: SharedPdfReaderHostConfig,
        pdfTabsEnabled: Boolean,
        isSplitPane: Boolean = false,
    ) {
        val effectiveHostConfig = hostConfig.copy(isAppActive = bridge.appLifecycleState.isActive)
        val initialPdfReaderState = remember(effectiveHostConfig.sessionKey) {
            loadPersistedIosPdfReaderState(paneBook)
        }
        // Inside-files deep-link (fullscreen opens only; split panes never
        // carry one). The host positions from the book copy + persisted-state
        // override below, pre-loads the query, and seeds jump history.
        // Latched per session: the host clears its pending copy on consume,
        // which must not reset the live reader (its remember keys on the
        // initial state value).
        val librarySearchLink = remember(effectiveHostConfig.sessionKey) {
            iosPendingLibrarySearchDeepLink?.takeIf { it.bookId == paneBook.id && !isSplitPane }
        }
        val positionedPaneBook = remember(paneBook, librarySearchLink) {
            val target = librarySearchLink?.let { link ->
                link.hit.pageIndex ?: link.hit.chapterIndex
            }
            if (target != null && target >= 0) paneBook.copy(lastPageIndex = target) else paneBook
        }
        val initialPdfReaderStateForLink = remember(initialPdfReaderState, librarySearchLink) {
            val target = librarySearchLink?.let { link ->
                link.hit.pageIndex ?: link.hit.chapterIndex
            }
            if (initialPdfReaderState != null && target != null && target >= 0) {
                initialPdfReaderState.copy(pageIndex = target)
            } else {
                initialPdfReaderState
            }
        }
        fun acceptsCurrentHostCallback(): Boolean {
            val key = effectiveHostConfig.sessionKey
            if (!key.isValid) return false
            return if (!pdfSplitWorkspace.isOpen) {
                activeReaderBook?.id == paneBook.id &&
                    key.canonicalBookId == paneBook.id
            } else {
                listOfNotNull(pdfSplitWorkspace.primary, pdfSplitWorkspace.secondary).any { document ->
                    document.canonicalBookId == key.canonicalBookId &&
                        document.sessionId == key.sessionId
                }
            }
        }
        LaunchedEffect(
            effectiveHostConfig.sessionKey,
            effectiveHostConfig.isFocused,
            bridge.appLifecycleState.eventId,
            readerBrightness,
        ) {
            if (effectiveHostConfig.isFocused && effectiveHostConfig.isAppActive) {
                bridge.setReaderBrightness(readerBrightness)
            }
        }
        SharedMobilePdfReaderHost(
            book = positionedPaneBook,
            onBack = onBack,
            onOpenSplit = onOpenSplit,
            // Android parity (PdfViewerScreen.showBanner): page-edit confirmations and reader
            // errors surface in the app banner instead of being silent.
            onBannerMessage = { message, isError ->
                state = state.reduce(AppAction.BannerShown(BannerMessage(message, isError = isError)))
            },
            readerAiAvailable = readerAiAvailable,
            readerExtrasState = readerExtrasState.copy(cloudTts = readerCloudTts.state),
            cloudTts = if (IosFeatureGating.SHOW_CLOUD_TTS) readerCloudTts else null,
            cloudTtsModeEnabled = effectiveReaderAiSettings.isCloudTtsModelEnabled(),
            onCloudTtsModeChange = ::updateCloudTtsMode,
            cloudTtsVoiceId = effectiveReaderAiSettings.ttsSpeakerId,
            onCloudTtsVoiceChange = ::updateCloudTtsVoice,
            onClearCloudTtsCache = readerCloudTts::clearCache,
            cloudFishVoices = iosReaderFishVoices,
            expectCloudFishVoices = iosExpectFishVoices,
            cloudFishVoicesLoading = iosReaderFishVoicesLoading,
            favoriteCloudVoiceIds = iosFavoriteCloudVoices,
            onToggleFavoriteCloudVoice = { referenceId ->
                iosFavoriteCloudVoices =
                    toggleSharedMobileTtsVoiceFavorite(iosFavoriteCloudVoices, referenceId).also {
                        iosSaveTtsFavoriteVoices(it)
                    }
            },
            cloudVoiceLanguage = iosCloudVoiceLanguage,
            onCloudVoiceLanguageChange = { language ->
                iosCloudVoiceLanguage = language
                iosSaveFishLanguageFilter(language)
            },
            onClearCloudVoiceSamples = readerCloudTts::clearVoiceSamples,
            onAiAction = ::runReaderAiAction,
            onAiRecapAction = ::runReaderRecap,
            onAiResultDismiss = {
                dismissReaderAiResult()
            },
            onOpenAiHub = { utilityScreen = IosUtilityScreen.AI_SETTINGS },
            summaryCache = remember { SharedSummaryCache() },
            aiCredits = if (IosFeatureGating.SHOW_WALLET_TOPUP) state.credits else null,
            walletMicros = state.walletMicros,
            walletMigrated = state.walletMigrated,
            pdfReflowUiState = SharedMobilePdfReflowUiState(
                isGenerating = pdfReflowProgress != null,
                progress = pdfReflowProgress ?: 0f,
                hasReflowBook = state.rawLibraryBooks.any { it.id == "${paneBook.id}_reflow" },
            ),
            pdfTabsEnabled = pdfTabsEnabled,
            openPdfTabs = if (pdfTabsEnabled) state.openTabs else emptyList(),
            activePdfTabBookId = if (pdfTabsEnabled) state.activeTabBookId else null,
            availablePdfTabBooks = if (pdfTabsEnabled) state.rawLibraryBooks else emptyList(),
            pdfTopTabStripVisible = pdfTopTabStripVisible,
            onPdfTopTabStripVisibilityChange = { visible ->
                if (pdfTabsEnabled && acceptsCurrentHostCallback()) {
                    pdfTopTabStripVisible = visible
                    persistIosPdfTopTabStripVisible(visible)
                }
            },
            initialShowTopToolbar = pdfTopToolbarVisible,
            onShowTopToolbarChange = { visible ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                pdfTopToolbarVisible = visible
                persistIosPdfToolbarVisible(IosPdfTopToolbarVisibleDefaultsKey, visible)
            },
            initialShowBottomToolbar = pdfBottomToolbarVisible,
            onShowBottomToolbarChange = { visible ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                pdfBottomToolbarVisible = visible
                persistIosPdfToolbarVisible(IosPdfBottomToolbarVisibleDefaultsKey, visible)
            },
            isPdfExportBusy = pdfExportBusy,
            onOpenPdfTab = { tab ->
                if (pdfTabsEnabled && acceptsCurrentHostCallback() && tab.id != paneBook.id) {
                    openLibraryBook(tab)
                }
            },
            onClosePdfTab = { tab ->
                if (!pdfTabsEnabled || !acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                val closingActiveTab = tab.id == state.activeTabBookId
                state = state.withMobileBookClosed(ReaderTabKind.FIXED_LAYOUT, tab.id)
                finishManagedExternalOpen(tab)
                if (closingActiveTab) {
                    val nextBook = state.activeTabFor(ReaderTabKind.FIXED_LAYOUT)?.let { nextId ->
                        state.rawLibraryBooks.firstOrNull { it.id == nextId }
                    }
                    if (nextBook == null) {
                        closeActiveReader(paneBook)
                    } else {
                        activeReaderBook = nextBook
                        persistIosReaderSession(nextBook)
                    }
                }
            },
            onNativePdfAction = { pdfBook, action, password, pdfExport ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                when (action) {
                    SharedMobilePdfNativeAction.DICTIONARY_SETTINGS -> {
                        showDictionarySettingsSheet = true
                    }
                    SharedMobilePdfNativeAction.TEXT_VIEW -> {
                        startIosPdfReflow(pdfBook, password)
                    }
                    SharedMobilePdfNativeAction.SAVE_COPY -> scope.launch {
                        pdfExportBusy = true
                        try {
                            println("[$PDF_SHARE_SAVE_TRACE_TAG] SAVE_COPY entry displayName=${pdfBook.displayName}")
                            when (val export = prepareIosPdfSaveCopy(pdfBook, password, pdfExport)) {
                                is IosPdfSaveCopyPreparation.Ready -> {
                                    val size = iosTransferFileSizeBytes(export.book.path)
                                    println("[$PDF_SHARE_SAVE_TRACE_TAG] SAVE_COPY ready path=${export.book.path} fileSize=$size")
                                    if (!bridge.performPdfNativeAction(export.book, action)) {
                                        showMessage("Unable to export ${pdfBook.displayName}.")
                                    }
                                }
                                is IosPdfSaveCopyPreparation.Unavailable -> showMessage(export.message)
                            }
                        } catch (e: Throwable) {
                            println("[$PDF_SHARE_SAVE_TRACE_TAG] SAVE_COPY failed message=${e.message}")
                            showMessage("Unable to export ${pdfBook.displayName}.")
                        } finally {
                            pdfExportBusy = false
                        }
                    }
                    SharedMobilePdfNativeAction.SHARE_ANNOTATED -> scope.launch {
                        pdfExportBusy = true
                        try {
                            println("[$PDF_SHARE_SAVE_TRACE_TAG] SHARE_ANNOTATED entry displayName=${pdfBook.displayName}")
                            when (val export = prepareIosPdfSaveCopy(pdfBook, password, pdfExport)) {
                                is IosPdfSaveCopyPreparation.Ready -> {
                                    val size = iosTransferFileSizeBytes(export.book.path)
                                    println("[$PDF_SHARE_SAVE_TRACE_TAG] SHARE_ANNOTATED ready path=${export.book.path} fileSize=$size")
                                    if (!bridge.performPdfNativeAction(export.book, SharedMobilePdfNativeAction.SHARE)) {
                                        showMessage("Unable to share ${pdfBook.displayName}.")
                                    }
                                }
                                is IosPdfSaveCopyPreparation.Unavailable -> showMessage(export.message)
                            }
                        } catch (e: Throwable) {
                            println("[$PDF_SHARE_SAVE_TRACE_TAG] SHARE_ANNOTATED failed message=${e.message}")
                            showMessage("Unable to share ${pdfBook.displayName}.")
                        } finally {
                            pdfExportBusy = false
                        }
                    }
                    // Android benchmark (MainViewModel.sharePdf includeAnnotations=false): even an
                    // original share is staged under a suggested filename so the share sheet never
                    // exposes internal library paths (and item loading stays reliable).
                    SharedMobilePdfNativeAction.SHARE,
                    SharedMobilePdfNativeAction.SHARE_ORIGINAL,
                    -> scope.launch {
                        pdfExportBusy = true
                        try {
                            println("[$PDF_SHARE_SAVE_TRACE_TAG] SHARE entry action=$action displayName=${pdfBook.displayName}")
                            when (
                                val export = prepareIosPdfSaveCopy(
                                    book = pdfBook,
                                    password = password,
                                    snapshot = pdfExport,
                                    forceOriginal = true,
                                )
                            ) {
                                is IosPdfSaveCopyPreparation.Ready -> {
                                    val size = iosTransferFileSizeBytes(export.book.path)
                                    println("[$PDF_SHARE_SAVE_TRACE_TAG] SHARE ready path=${export.book.path} fileSize=$size")
                                    if (!bridge.performPdfNativeAction(export.book, SharedMobilePdfNativeAction.SHARE)) {
                                        showMessage("Unable to share ${pdfBook.displayName}.")
                                    }
                                }
                                is IosPdfSaveCopyPreparation.Unavailable -> showMessage(export.message)
                            }
                        } catch (e: Throwable) {
                            println("[$PDF_SHARE_SAVE_TRACE_TAG] SHARE failed message=${e.message}")
                            showMessage("Unable to share ${pdfBook.displayName}.")
                        } finally {
                            pdfExportBusy = false
                        }
                    }
                    else -> {
                        if (!bridge.performPdfNativeAction(pdfBook, action)) {
                            showMessage(
                                when (action) {
                                    SharedMobilePdfNativeAction.SHARE -> "Unable to share ${pdfBook.displayName}."
                                    SharedMobilePdfNativeAction.SAVE_COPY -> "Unable to export ${pdfBook.displayName}."
                                    SharedMobilePdfNativeAction.PRINT -> "Printing is unavailable."
                                    else -> "Unable to perform PDF action."
                                },
                            )
                        }
                    }
                }
            },
            onBookInfoChange = { updated ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                val currentBook = state.rawLibraryBooks.firstOrNull { it.id == paneBook.id } ?: paneBook
                val persisted = currentBook.withUserEditedMetadata(updated)
                state = state.withUpdatedIosBook(persisted)
                if (activeReaderBook?.id == paneBook.id) activeReaderBook = persisted
            },
            knownTags = state.allTags,
            onOpenTags = { book -> openTagEditorForBooks(setOf(book.id)) },
            pdfToolbarPreferences = pdfToolbarPreferences,
            onPdfToolbarPreferencesChange = { preferences ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                pdfToolbarPreferences = preferences
                persistIosPdfToolbarPreferences(preferences)
            },
            ocrLanguage = pdfOcrLanguage,
            onOcrLanguageChange = { language ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                pdfOcrLanguage = language
                persistIosPdfOcrLanguage(language)
            },
            initialHasUserSelectedOcrLanguage = SharedPdfOcrGate.hasUserSelectedLanguage(),
            onOcrLanguageSelected = { language ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                SharedPdfOcrGate.persistLanguage(language)
            },
            readerBrightness = readerBrightness,
            readerCustomBrightness = readerCustomBrightness,
            onReaderBrightnessChange = { brightness ->
                if (!acceptsCurrentHostCallback() || !effectiveHostConfig.owns(SharedPdfReaderGlobalResource.SYSTEM_UI)) {
                    return@SharedMobilePdfReaderHost
                }
                brightness?.let { readerCustomBrightness = normalizeReaderBrightness(it) }
                readerBrightness = brightness
                persistIosReaderBrightness(brightness, readerCustomBrightness)
                bridge.setReaderBrightness(brightness)
            },
            readerScreenOrientationMode = readerOrientation,
            onReaderScreenOrientationModeChange = { mode ->
                if (!acceptsCurrentHostCallback() || !effectiveHostConfig.owns(SharedPdfReaderGlobalResource.SYSTEM_UI)) {
                    return@SharedMobilePdfReaderHost
                }
                readerOrientation = mode
                persistIosReaderOrientation(mode)
            },
            onApplyReaderScreenOrientation = bridge::applyReaderOrientation,
            readerTtsReplacementPreferences = state.readerTtsReplacementPreferences,
            onReaderTtsReplacementPreferencesChange = {
                if (!acceptsCurrentHostCallback() || !effectiveHostConfig.owns(SharedPdfReaderGlobalResource.TTS)) {
                    return@SharedMobilePdfReaderHost
                }
                state = state.reduce(AppAction.ReaderTtsReplacementPreferencesChanged(it))
            },
            onTtsError = { message ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                state = state.reduce(AppAction.BannerShown(BannerMessage(message, isError = true)))
            },
            onClipboardError = { message ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                state = state.reduce(AppAction.BannerShown(BannerMessage(message, isError = true)))
            },
            onPasswordProtectedPrint = { message ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                state = state.reduce(AppAction.BannerShown(BannerMessage(message, isError = true)))
            },
            initialReaderState = initialPdfReaderStateForLink,
            librarySearchDeepLink = librarySearchLink,
            onLibrarySearchDeepLinkConsumed = {
                if (iosPendingLibrarySearchDeepLink?.bookId == paneBook.id) {
                    iosPendingLibrarySearchDeepLink = null
                }
            },
            readerDefaultSettings = state.pdfReaderDefaultSettings,
            onReaderDefaultSettingsChange = { defaults ->
                state = state.reduce(AppAction.PdfReaderDefaultSettingsChanged(defaults))
            },
            pdfHighlighterPalette = state.pdfHighlighterPalette,
            onPdfHighlighterPaletteChange = { palette ->
                if (acceptsCurrentHostCallback()) {
                    state = state.reduce(AppAction.PdfHighlighterPaletteChanged(palette))
                }
            },
            pdfHighlighterSnapEnabled = state.pdfHighlighterSnapEnabled,
            onPdfHighlighterSnapChange = { enabled ->
                if (acceptsCurrentHostCallback()) {
                    state = state.reduce(AppAction.PdfHighlighterSnapChanged(enabled))
                }
            },
            customReaderThemes = state.customReaderThemes,
            onCustomReaderThemesChange = { themes ->
                state = state.reduce(AppAction.CustomReaderThemesChanged(themes))
            },
            customFonts = state.customFonts,
            onImportFont = onImportFonts,
            initialKeepScreenOn = loadIosKeepScreenOn(),
            onKeepScreenOnPreferenceChange = { enabled ->
                if (acceptsCurrentHostCallback()) persistIosKeepScreenOn(enabled)
            },
            initialStylusOnlyMode = loadIosStylusOnlyMode(),
            onStylusOnlyModePreferenceChange = ::persistIosStylusOnlyMode,
            initialPageSliderVisible = loadIosPdfPageSliderVisible(paneBook.id),
            onPageSliderVisibilityPreferenceChange = { visible ->
                persistIosPdfPageSliderVisible(paneBook.id, visible)
            },
            initialTtsOverlaySize = loadIosPdfTtsOverlaySize(),
            onTtsOverlaySizePreferenceChange = ::persistIosPdfTtsOverlaySize,
            onReaderStateChange = {},
            onReaderSessionStateChange = { sessionKey, pdfState ->
                if (!effectiveHostConfig.acceptsCallback(sessionKey)) {
                    return@SharedMobilePdfReaderHost
                }
                val currentBook = state.rawLibraryBooks.firstOrNull { it.id == paneBook.id } ?: paneBook
                latestPdfStates[currentBook.id] = pdfState
                latestPdfBooks[currentBook.id] = currentBook
                // Keep the id-keyed local copy even while focus/active-reader
                // ownership is changing.  The sidecar write below remains
                // guarded, but a close/background transition must not erase a
                // bookmark before the next session can flush it.
                persistIosPdfReaderState(currentBook, pdfState)
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                pdfSidecarWriteJobs[currentBook.id]?.cancel()
                pdfSidecarWriteJobs[currentBook.id] = scope.launch {
                    delay(300L)
                    withContext(Dispatchers.Default) {
                        persistIosPdfSidecarNow(currentBook, pdfState)
                    }
                }
                val updatedBook = currentBook.withIosPdfReaderProgress(
                    state = pdfState,
                    spreadSettings = state.pdfReaderDefaultSettings,
                )
                if (updatedBook != currentBook) {
                    state = state.withUpdatedIosBook(updatedBook)
                    if (activeReaderBook?.id == paneBook.id) activeReaderBook = updatedBook
                }
            },
            pdfAutoScrollGlobalProfile = pdfAutoScrollProfile,
            onPdfAutoScrollGlobalProfileChange = { profile ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                pdfAutoScrollProfile = profile.sanitized()
                persistIosPdfAutoScrollProfile(pdfAutoScrollProfile)
            },
            initialPdfAutoScrollMusicianMode = pdfAutoScrollMusicianMode,
            onPdfAutoScrollMusicianModeChange = { enabled ->
                pdfAutoScrollMusicianMode = enabled
                NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = IosPdfAutoScrollMusicianDefaultsKey)
            },
            initialPdfAutoScrollUseSlider = pdfAutoScrollUseSlider,
            onPdfAutoScrollUseSliderChange = { enabled ->
                pdfAutoScrollUseSlider = enabled
                NSUserDefaults.standardUserDefaults.setBool(enabled, forKey = IosPdfAutoScrollSliderDefaultsKey)
            },
            onPdfAutoScrollBookChange = { updated ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                state = state.withUpdatedIosBook(updated)
                if (activeReaderBook?.id == paneBook.id) activeReaderBook = updated
            },
            onPdfThemeBookChange = { updated ->
                if (!acceptsCurrentHostCallback()) return@SharedMobilePdfReaderHost
                state = state.withUpdatedIosBook(updated)
                if (activeReaderBook?.id == paneBook.id) activeReaderBook = updated
            },
            onKeepScreenOnChange = bridge::setKeepScreenOn,
            onSystemUiAppearanceChange = { hidden, lightContent, backgroundArgb, _ ->
                bridge.updateReaderSystemUi(hidden, hidden, lightContent, backgroundArgb)
            },
            onSystemUiRelease = bridge::releaseReaderSystemUi,
            modifier = Modifier.fillMaxSize(),
            hostConfig = effectiveHostConfig,
            isSplitPane = isSplitPane,
            isDebugBuild = bridge.isDebugBuild,
        )
    }

    // Android parity (MainActivity appFontFamily): the custom-fonts screen
    // writes state.appFontPreference, but iOS never applied it to the theme,
    // so changing the app font appeared to do nothing. Resolve it here with
    // the same baseline + custom-file fallback as Android.
    val iosAppFontFamily = remember(state.appFontPreference, state.customFonts) {
        state.appFontPreference.toIosAppFontFamily(state.customFonts)
    }

    SharedAppTheme(
        appThemeMode = state.appThemeMode,
        appContrastOption = state.appContrastOption,
        appTextDimFactorLight = state.appTextDimFactorLight,
        appTextDimFactorDark = state.appTextDimFactorDark,
        appSeedColor = state.appSeedColor,
        appFontFamily = iosAppFontFamily
    ) {
        val appDarkTheme = resolveSharedAppDarkTheme(state.appThemeMode, isSystemInDarkTheme())
        val appBackgroundArgb = MaterialTheme.colorScheme.background.toArgb().toLong()
        LaunchedEffect(appDarkTheme, appBackgroundArgb) {
            bridge.setAppSystemUi(appDarkTheme, appBackgroundArgb)
        }
        CompositionLocalProvider(
            LocalSharedStringResolver provides stringResolver,
            LocalUsePdfFileNameAsDisplayName provides state.usePdfFileNameAsDisplayName,
            LocalSharedDeviceLayout provides bridge.iosDeviceLayout.toSharedDeviceLayout(),
        ) {
        Box(Modifier.fillMaxSize()) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (showAppThemePanel) {
                SharedAppThemeBottomSheet(
                    appThemeMode = state.appThemeMode,
                    appContrastOption = state.appContrastOption,
                    appTextDimFactorLight = state.appTextDimFactorLight,
                    appTextDimFactorDark = state.appTextDimFactorDark,
                    appSeedColor = state.appSeedColor,
                    customAppThemes = state.customAppThemes,
                    onThemeModeChanged = { state = state.reduce(AppAction.AppThemeChanged(it)) },
                    onContrastOptionChanged = { state = state.reduce(AppAction.AppContrastChanged(it)) },
                    onTextDimFactorLightChanged = {
                        state = state.reduce(AppAction.AppTextDimFactorLightChanged(it))
                    },
                    onTextDimFactorDarkChanged = {
                        state = state.reduce(AppAction.AppTextDimFactorDarkChanged(it))
                    },
                    onSeedColorChanged = { state = state.reduce(AppAction.AppSeedColorChanged(it)) },
                    onCustomThemeAdded = { state = state.reduce(AppAction.CustomAppThemeAdded(it)) },
                    onCustomThemeDeleted = { state = state.reduce(AppAction.CustomAppThemeDeleted(it)) },
                    winterThemeEnabled = state.appWinterThemeEnabled,
                    onWinterThemeChanged = { state = state.reduce(AppAction.AppWinterThemeChanged(it)) },
                    onDismiss = { showAppThemePanel = false },
                )
            }
            if (showTtsSettings) {
                SharedMobileReaderTtsSettingsSheet(
                    tts = settingsTts,
                    onDismiss = { showTtsSettings = false },
                )
            }
            if (showListenTtsVoiceSettings) {
                SharedMobileReaderTtsSettingsSheet(
                    tts = listenTtsAdapter,
                    onDismiss = { showListenTtsVoiceSettings = false },
                    // Android benchmark (`AudiobooksUi`): the audiobook player sheet's TTS voice
                    // settings opens the same voice settings as the reader, so Listen gets the
                    // engine switcher and the Cloud tabs it never had. Null still yields the
                    // device-only branch, matching Android when the build serves no cloud TTS.
                    cloudTts = if (IosFeatureGating.SHOW_CLOUD_TTS) readerCloudTts else null,
                    // Listen's pinned mode, not the reader's: they can differ.
                    cloudTtsModeEnabled = ttsListenController.cloudModeEnabled,
                    onCloudTtsModeChange = ttsListenController::setCloudModeEnabled,
                    // Listen's own cloud voice (own pick, else the reader's live speaker) —
                    // reader and Listen stay separate surfaces, Android parity.
                    cloudTtsVoiceId = ttsListenController.resolveListenCloudVoiceIdentifier(
                        effectiveReaderAiSettings.ttsSpeakerId
                    ) ?: effectiveReaderAiSettings.ttsSpeakerId,
                    onCloudTtsVoiceChange = ttsListenController::setCloudVoiceIdentifier,
                    onClearCloudTtsCache = readerCloudTts::clearCache,
                    fishVoices = iosReaderFishVoices,
                    expectFishVoices = iosExpectFishVoices,
                    fishVoicesLoading = iosReaderFishVoicesLoading,
                    favoriteCloudVoiceIds = iosFavoriteCloudVoices,
                    onToggleFavoriteCloudVoice = { referenceId ->
                        iosFavoriteCloudVoices =
                            toggleSharedMobileTtsVoiceFavorite(iosFavoriteCloudVoices, referenceId).also {
                                iosSaveTtsFavoriteVoices(it)
                            }
                    },
                    cloudVoiceLanguage = iosCloudVoiceLanguage,
                    onCloudVoiceLanguageChange = { language ->
                        iosCloudVoiceLanguage = language
                        iosSaveFishLanguageFilter(language)
                    },
                    onClearCloudVoiceSamples = readerCloudTts::clearVoiceSamples,
                    // Streams into the same device log as the Listen controller so the TTS
                    // settings can be diagnosed with a single tag. `ttsSettings.` prefixed
                    // lines come from the shared panels.
                    trace = { iosTtsListenLog("ttsSettings. $it") },
                )
            }
            activeReaderBook?.let { book ->
                // Touch-deadness correlation (auto-open after app restart vs
                // manual open): launchedWith is the book the app restored at
                // launch (null = no restore). Filter device logs for
                // ReaderIosSession alongside ReaderTtsStart.
                LaunchedEffect(book.id) {
                    val message = "epub opened id=${book.id} launchedWith=${initialReaderBook?.id}"
                    IosDiagnosticLogStore.record("ReaderIosSession", message)
                    println("[ReaderIosSession] $message")
                }
                when (book.type) {
                    FileType.PDF -> {
                        if (pdfSplitWorkspace.isOpen) {
                            IosPdfSplitWorkspaceScreen(
                                workspace = pdfSplitWorkspace,
                                titleForDocument = { document ->
                                    resolveIosPdfSplitBook(document, state.rawLibraryBooks)?.displayName
                                        ?: document.uriString.substringAfterLast('/').ifBlank { "PDF" }
                                },
                                onFocusPane = { pane, sessionId ->
                                    focusIosPdfSplitPane(pane, sessionId)
                                },
                                onClosePane = { pane, sessionId ->
                                    closeIosPdfSplitPane(pane, sessionId)
                                },
                                onCloseWorkspace = ::closeIosPdfSplitWorkspace,
                                onSwapPanes = {
                                    val swapped = pdfSplitWorkspace.reduce(PdfSplitWorkspaceAction.PanesSwapped)
                                    pdfSplitWorkspace = swapped
                                    swapped.exitTargetDocument?.let { exitTarget ->
                                        resolveIosPdfSplitBook(exitTarget, state.rawLibraryBooks)
                                    }?.let { focusedBook ->
                                        activeReaderBook = focusedBook
                                        persistIosReaderSession(focusedBook)
                                    }
                                },
                                onDividerChange = { fraction, orientation, revision ->
                                    pdfSplitWorkspace = pdfSplitWorkspace.reduce(
                                        PdfSplitWorkspaceAction.DividerChanged(
                                            fraction = fraction,
                                            orientation = orientation,
                                            expectedRevision = revision,
                                        )
                                    )
                                },
                                onAddDocument = ::showIosPdfSplitPicker,
                                renderPane = { document, isFocused ->
                                    val paneBook = resolveIosPdfSplitBook(document, state.rawLibraryBooks)
                                    if (paneBook != null) {
                                        renderIosPdfHost(
                                            paneBook = paneBook,
                                            onBack = {
                                                val pane = when {
                                                    pdfSplitWorkspace.primary?.sessionId == document.sessionId -> {
                                                        PdfSplitPane.PRIMARY
                                                    }
                                                    pdfSplitWorkspace.secondary?.sessionId == document.sessionId -> {
                                                        PdfSplitPane.SECONDARY
                                                    }
                                                    else -> null
                                                }
                                                pane?.let { currentPane ->
                                                    closeIosPdfSplitPane(
                                                        pane = currentPane,
                                                        sessionId = document.sessionId,
                                                    )
                                                }
                                            },
                                            hostConfig = SharedPdfReaderHostConfig(
                                                sessionKey = SharedPdfReaderSessionKey(
                                                    bookId = document.canonicalBookId,
                                                    sessionId = document.sessionId,
                                                ),
                                                isFocused = isFocused,
                                                isAppActive = bridge.appLifecycleState.isActive,
                                            ),
                                            pdfTabsEnabled = false,
                                            isSplitPane = true,
                                        )
                                    }
                                },
                            )
                        } else {
                            renderIosPdfHost(
                                paneBook = book,
                                onBack = { closeActiveReader(book) },
                                onOpenSplit = { showIosPdfSplitPicker(PdfSplitPane.SECONDARY) },
                                hostConfig = SharedPdfReaderHostConfig.fullScreen(book.id),
                                pdfTabsEnabled = state.isTabsEnabled,
                            )
                        }
                    }
                    FileType.EPUB,
                    FileType.TXT,
                    FileType.MD,
                    FileType.HTML,
                    FileType.FB2,
                    FileType.FODT,
                    FileType.MOBI,
                    FileType.CBZ,
                    FileType.CBR,
                    FileType.CB7,
                    FileType.CBT,
                    FileType.DOCX,
                    FileType.ODT,
                    FileType.PPTX -> {
                        val readerBook = remember(book.id) { loadPersistedIosEpubBookState(book) }
                        // Inside-files deep-link positions the reader at the
                        // hit's chapter. Transient copy only: the reader's own
                        // state reports persist the landing like a normal open,
                        // while jump history keeps the true origin for Back.
                        // Latched per book open: the host clears its pending
                        // copy on consume, which must not move the live reader.
                        val librarySearchLink = remember(book.id) {
                            iosPendingLibrarySearchDeepLink?.takeIf { it.bookId == book.id }
                        }
                        val positionedReaderBook = remember(readerBook, librarySearchLink) {
                            val targetChapter = librarySearchLink?.hit?.chapterIndex
                            if (targetChapter != null && targetChapter >= 0) {
                                readerBook.copy(readerPosition = ReaderLocator(chapterIndex = targetChapter))
                            } else {
                                readerBook
                            }
                        }
                        LaunchedEffect(readerBook.id, readerBrightness) {
                            if (book.type == FileType.MOBI) {
                                iosMobiLog {
                                    "Shared EPUB reader active id=${readerBook.id} persistedPosition=${readerBook.readerPosition != null}"
                                }
                            }
                            bridge.setReaderBrightness(readerBrightness)
                        }
                        SharedMobileEpubReaderScreen(
                            book = positionedReaderBook,
                            streamPageLoader = opdsStreamPageLoader,
                            onBack = {
                                closeActiveReader(book)
                            },
                            librarySearchDeepLink = librarySearchLink,
                            onLibrarySearchDeepLinkConsumed = {
                                if (iosPendingLibrarySearchDeepLink?.bookId == book.id) {
                                    iosPendingLibrarySearchDeepLink = null
                                }
                            },
                            // Reflow tabs, separate from the PDF set so a tap always stays inside this
                            // engine. A derived "Text view" session owns no tab, hence no strip.
                            textTabs = if (state.isTabsEnabled) state.textOpenTabs else emptyList(),
                            activeTextTabBookId = state.activeTextTabBookId,
                            textTabsEnabled = state.isTabsEnabled,
                            tabStripHidden = book.id.isDerivedReflowBookId() ||
                                book.readerTabKind() != ReaderTabKind.TEXT,
                            onOpenTextTab = { tab ->
                                if (iosIsHostingReader(book) && tab.id != book.id) {
                                    openLibraryBook(tab)
                                }
                            },
                            onCloseTextTab = { tab ->
                                if (iosIsHostingReader(book)) {
                                    closeIosTextTab(tab, readerBookInHost = book)
                                }
                            },
                            newTextTabCandidates = state.rawLibraryBooks.filter {
                                it.readerTabKind() == ReaderTabKind.TEXT
                            },
                            onNewTextTabPicked = { tab ->
                                if (iosIsHostingReader(book) && tab.id != book.id) {
                                    openLibraryBook(tab)
                                }
                            },
                            usePdfFileNameAsDisplayName = state.usePdfFileNameAsDisplayName,
                            onReaderStateChange = { snapshot ->
                                val currentBook = activeReaderBook?.takeIf { it.id == book.id } ?: readerBook
                                val sessionBook = currentBook.copy(
                                    progressPercentage = snapshot.progressPercent,
                                    lastPageIndex = snapshot.pageIndex,
                                    readerPosition = snapshot.locator,
                                    readerSettings = snapshot.settings,
                                    readerFormatIsLocal = snapshot.formatIsLocal,
                                    readerLocalFormatSettings = snapshot.localFormatSettings,
                                    readerThemeIsLocal = snapshot.themeIsLocal,
                                    readerLocalThemeSettings = snapshot.localThemeSettings,
                                    readerAutoScrollIsLocal = snapshot.autoScrollIsLocal,
                                    readerAutoScrollLocalSpeed = snapshot.autoScrollLocalSpeed,
                                    readerAutoScrollLocalMinSpeed = snapshot.autoScrollLocalMinSpeed,
                                    readerAutoScrollLocalMaxSpeed = snapshot.autoScrollLocalMaxSpeed,
                                    readerBookmarks = snapshot.bookmarks,
                                    readerHighlights = snapshot.highlights,
                                )
                                val updatedBook = currentBook.withReaderSessionState(sessionBook)
                                if (updatedBook !== currentBook) {
                                    logEpubPositionSave(
                                        "event=persist bookId=${book.id} page=${snapshot.pageIndex}/${snapshot.pageCount} " +
                                            "progress=${snapshot.progressPercent} locator=${snapshot.locator.epubPositionSummary()}"
                                    )
                                    persistIosEpubBookState(updatedBook)
                                    activeReaderBook = updatedBook
                                    state = state.withUpdatedIosBook(updatedBook)
                                    if (book.id.isDerivedReflowBookId()) {
                                        val sourcePdfId = book.id.removeSuffix("_reflow")
                                        val sourceBook = state.rawLibraryBooks
                                            .firstOrNull { it.id == sourcePdfId }
                                        if (sourceBook != null) {
                                            val mirrored = sourceBook.withPdfReadingProgress(
                                                pageIndex = sourceBook.lastPageIndex ?: 0,
                                                progressPercentage = snapshot.progressPercent,
                                            )
                                            if (mirrored != sourceBook) {
                                                state = state.withUpdatedIosBook(mirrored)
                                                if (activeReaderBook?.id == sourcePdfId) {
                                                    activeReaderBook = mirrored
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    logEpubPositionSave(
                                        "event=persist_skip reason=unchanged bookId=${book.id} " +
                                            "page=${snapshot.pageIndex} locator=${snapshot.locator.epubPositionSummary()}"
                                    )
                                }
                            },
                            onMetadataLoaded = { title, author ->
                                val currentBook = activeReaderBook?.takeIf { it.id == book.id } ?: readerBook
                                val updatedBook = currentBook.withLoadedMetadata(title, author)
                                if (updatedBook !== currentBook) {
                                    persistIosEpubBookState(updatedBook)
                                    activeReaderBook = updatedBook
                                    state = state.withUpdatedIosBook(updatedBook)
                                }
                            },
                            onBookInfoChange = { updated ->
                                updateIosBookMetadata(updated)
                            },
                            knownTags = state.allTags,
                            onOpenTags = { book -> openTagEditorForBooks(setOf(book.id)) },
                            onKeepScreenOnChange = bridge::setKeepScreenOn,
                            appIsActive = bridge.appLifecycleState.isActive,
                            appLifecycleEventId = bridge.appLifecycleState.eventId,
                            initialKeepScreenOn = loadIosKeepScreenOn(),
                            onKeepScreenOnPreferenceChange = ::persistIosKeepScreenOn,
                            onSystemUiAppearanceChange = { statusHidden, navigationHidden, lightContent, backgroundArgb ->
                                // Android keeps the reader edge-to-edge at all times with
                                // transparent system bars, letting the page theme paint below.
                                bridge.updateReaderSystemUi(
                                    statusHidden,
                                    navigationHidden,
                                    lightContent,
                                    backgroundArgb
                                )
                            },
                            onSystemUiRelease = bridge::releaseReaderSystemUi,
                            customReaderThemes = state.customReaderThemes,
                            onCustomReaderThemesChange = { themes ->
                                state = state.reduce(AppAction.CustomReaderThemesChanged(themes))
                            },
                            customFonts = state.customFonts,
                            onImportFont = onImportFonts,
                            readerDefaultSettings = state.readerDefaultSettings,
                            onReaderDefaultSettingsChange = { defaults ->
                                state = state.reduce(AppAction.ReaderDefaultSettingsChanged(defaults))
                            },
                            readerHighlightPalette = state.readerHighlightPalette,
                            onReaderHighlightPaletteChange = { palette ->
                                state = state.reduce(AppAction.ReaderHighlightPaletteChanged(palette))
                            },
                            readerToolbarPreferences = state.readerToolbarPreferences,
                            onReaderToolbarPreferencesChange = { preferences ->
                                state = state.reduce(AppAction.ReaderToolbarPreferencesChanged(preferences))
                            },
                            readerTtsReplacementPreferences = state.readerTtsReplacementPreferences,
                            onReaderTtsReplacementPreferencesChange = { preferences ->
                                state = state.reduce(AppAction.ReaderTtsReplacementPreferencesChanged(preferences))
                            },
                            readerBookReplacementPreferences = state.readerBookReplacementPreferences,
                            onReaderBookReplacementPreferencesChange = { preferences ->
                                state = state.reduce(AppAction.ReaderBookReplacementPreferencesChanged(preferences))
                            },
                            onOpenDictionarySettings = { showDictionarySettingsSheet = true },
                            readerAiAvailable = readerAiAvailable,
                            readerExtrasState = readerExtrasState.copy(cloudTts = readerCloudTts.state),
            cloudTts = if (IosFeatureGating.SHOW_CLOUD_TTS) readerCloudTts else null,
            cloudTtsModeEnabled = effectiveReaderAiSettings.isCloudTtsModelEnabled(),
            onCloudTtsModeChange = ::updateCloudTtsMode,
            cloudTtsVoiceId = effectiveReaderAiSettings.ttsSpeakerId,
            onCloudTtsVoiceChange = ::updateCloudTtsVoice,
            onClearCloudTtsCache = readerCloudTts::clearCache,
            cloudFishVoices = iosReaderFishVoices,
            expectCloudFishVoices = iosExpectFishVoices,
            cloudFishVoicesLoading = iosReaderFishVoicesLoading,
            favoriteCloudVoiceIds = iosFavoriteCloudVoices,
            onToggleFavoriteCloudVoice = { referenceId ->
                iosFavoriteCloudVoices =
                    toggleSharedMobileTtsVoiceFavorite(iosFavoriteCloudVoices, referenceId).also {
                        iosSaveTtsFavoriteVoices(it)
                    }
            },
            cloudVoiceLanguage = iosCloudVoiceLanguage,
            onCloudVoiceLanguageChange = { language ->
                iosCloudVoiceLanguage = language
                iosSaveFishLanguageFilter(language)
            },
            onClearCloudVoiceSamples = readerCloudTts::clearVoiceSamples,
            initialTtsOverlaySize = loadIosReaderTtsOverlaySize(),
            onTtsOverlaySizePreferenceChange = ::persistIosReaderTtsOverlaySize,
            onAiAction = ::runReaderAiAction,
            onAiRecapAction = ::runReaderRecap,
            onAiResultDismiss = {
                dismissReaderAiResult()
            },
            onOpenAiHub = {},
                            summaryCache = remember { SharedSummaryCache() },
                            aiCredits = if (IosFeatureGating.SHOW_WALLET_TOPUP) state.credits else null,
                            walletMicros = state.walletMicros,
                            walletMigrated = state.walletMigrated,
                            externalLocalTts = readerTtsEngine,
                            mediaOverlayEngine = mediaOverlayEngine,
                            // Same store Listen narration records into, so the two surfaces resume at
                            // the same sentence.
                            mediaOverlayNarrationProgressStore =
                                IosMediaOverlayNarrationProgressStore.shared,
            // Arbitration is the host's decision: it owns the audiobook and both TTS engines, and the
            // reader screen only states the intent that narration is about to claim the output.
            onMediaOverlayStarting = { listeningArbiter.onMediaOverlayStarting() },
            onMediaOverlayStopped = { mediaOverlayEngine.stop() },
            nowListening = nowListening,
            onNowListeningTogglePlayback = {
                when (nowListening?.activity) {
                    SharedListeningActivity.IMPORTED_AUDIOBOOK -> audiobookPlayer.togglePlayPause()
                    SharedListeningActivity.LISTEN_TTS -> ttsListenController.togglePlay()
                    // Reader-owned narration never reaches here; the reader chrome owns it.
                    SharedListeningActivity.LISTEN_NARRATION, null -> Unit
                }
            },
            onNowListeningSkipBack = {
                if (nowListening?.activity == SharedListeningActivity.LISTEN_TTS) {
                    ttsListenController.previousChapter()
                }
            },
            onNowListeningSkipForward = {
                if (nowListening?.activity == SharedListeningActivity.LISTEN_TTS) {
                    ttsListenController.nextChapter()
                }
            },
            onNowListeningSkipChunkBack = {
                if (nowListening?.activity == SharedListeningActivity.LISTEN_TTS) {
                    ttsListenController.previousChunk()
                }
            },
            onNowListeningSkipChunkForward = {
                if (nowListening?.activity == SharedListeningActivity.LISTEN_TTS) {
                    ttsListenController.nextChunk()
                }
            },
            onNowListeningStop = {
                when (nowListening?.activity) {
                    SharedListeningActivity.IMPORTED_AUDIOBOOK -> audiobookPlayer.stop()
                    SharedListeningActivity.LISTEN_TTS -> ttsListenController.stop()
                    SharedListeningActivity.LISTEN_NARRATION -> mediaOverlayEngine.stop()
                    null -> Unit
                }
            },
            onReaderTtsSessionChange = {
                                readerTtsMiniBarState = it
                                // Android parity (sharedListeningHandoff): reader read-aloud
                                // wins the audio output. Releasing Listen rather than stopping
                                // it matters: they share the local engine, so stopping would
                                // silence the session that just started.
                                if (it != null) {
                                    listeningArbiter.onTtsSessionActivated(
                                        owner = SharedListeningSurface.READER_TTS,
                                        engine = SharedTtsEngine.LOCAL,
                                    )
                                }
                            },
                            readerBrightness = readerBrightness,
                            readerCustomBrightness = readerCustomBrightness,
                            readerBrightnessSupported = true,
                            onReaderBrightnessChange = { brightness ->
                                brightness?.let { readerCustomBrightness = normalizeReaderBrightness(it) }
                                readerBrightness = brightness
                                persistIosReaderBrightness(brightness, readerCustomBrightness)
                                bridge.setReaderBrightness(brightness)
                            },
                            readerAutoScrollProfile = readerAutoScrollProfile,
                            onReaderAutoScrollProfileChange = { profile ->
                                readerAutoScrollProfile = profile.sanitized()
                                persistIosReaderAutoScrollProfile(readerAutoScrollProfile)
                            },
                            initialAutoScrollUseSlider = readerAutoScrollUseSlider,
                            onAutoScrollUseSliderPreferenceChange = { useSlider ->
                                readerAutoScrollUseSlider = useSlider
                                persistIosReaderAutoScrollUseSlider(useSlider)
                            },
                            initialAutoScrollMusicianMode = readerAutoScrollMusicianMode,
                            onAutoScrollMusicianModePreferenceChange = { enabled ->
                                readerAutoScrollMusicianMode = enabled
                                persistIosReaderAutoScrollMusicianMode(enabled)
                            },
                            initialAutoScrollAdvanceChapters = readerAutoScrollAdvanceChapters,
                            onAutoScrollAdvanceChaptersPreferenceChange = { enabled ->
                                readerAutoScrollAdvanceChapters = enabled
                                persistIosReaderAutoScrollAdvanceChapters(enabled)
                            },
                            initialPageSliderVisible = loadIosEpubPageSliderVisible(book.id),
                            onPageSliderVisibilityPreferenceChange = { visible ->
                                persistIosEpubPageSliderVisible(book.id, visible)
                            },
                            initialPerceptionLines = loadIosPerceptionLines(),
                            onPerceptionLinesChange = ::persistIosPerceptionLines,
                            initialUseNativeVerticalRenderer = loadIosNativeVerticalRenderer(),
                            onUseNativeVerticalRendererPreferenceChange = ::persistIosNativeVerticalRenderer,
                            onTtsError = { message ->
                                state = state.reduce(AppAction.BannerShown(BannerMessage(message, isError = true)))
                            },
                            onClipboardError = { message ->
                                state = state.reduce(AppAction.BannerShown(BannerMessage(message, isError = true)))
                            },
                            onShowBanner = ::showMessage,
                            readerScreenOrientationMode = readerOrientation,
                            onReaderScreenOrientationModeChange = { mode ->
                                readerOrientation = mode
                                persistIosReaderOrientation(mode)
                            },
                            onApplyReaderScreenOrientation = bridge::applyReaderOrientation,
                            onExportAnnotations = { exportBook ->
                                annotationExportBook = exportBook
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    else -> Unit
                }
                if (showDictionarySettingsSheet) {
                    SharedMobileDictionarySettingsSheet(
                        dictionaryService = lookupDictionaryService,
                        translateService = lookupTranslateService,
                        searchService = lookupSearchService,
                        onDictionaryServiceChange = { service ->
                            lookupDictionaryService = service
                            IosReaderLookupServices.dictionary = service
                            persistIosLookupService(IosLookupDictionaryServiceKey, service)
                        },
                        onTranslateServiceChange = { service ->
                            lookupTranslateService = service
                            IosReaderLookupServices.translate = service
                            persistIosLookupService(IosLookupTranslateServiceKey, service)
                        },
                        onSearchServiceChange = { service ->
                            lookupSearchService = service
                            IosReaderLookupServices.search = service
                            persistIosLookupService(IosLookupSearchServiceKey, service)
                        },
                        onDismiss = { showDictionarySettingsSheet = false },
                        installedAppSchemes = installedLookupAppSchemes,
                    )
                }
                // Android parity (PdfViewerScreen/EpubReaderScreen dictionary
                // upsell): phrases and paragraphs need Pro; Learn More opens
                // the Pro screen, Not Now just dismisses.
                if (showDictionaryUpsellDialog) {
                    SharedMobileInfoConfirmationDialog(
                        title = readerString(
                            "ai_unlock_smart_dict",
                            "Unlock Smart Dictionary",
                        ),
                        body = readerString(
                            "ai_unlock_smart_dict_desc",
                            "Defining entire phrases and paragraphs up to 2000 characters is a Pro feature. Upgrade to get instant definitions for any selected text.",
                        ),
                        confirmLabel = readerString("action_learn_more", "Learn more"),
                        dismissLabel = readerString("action_not_now", "Not now"),
                        icon = { Icon(Icons.Default.Ai, contentDescription = null) },
                        onConfirm = {
                            showDictionaryUpsellDialog = false
                            utilityScreen = IosUtilityScreen.PRO
                        },
                        onDismiss = { showDictionaryUpsellDialog = false },
                    )
                }
                // Android parity (dialog_out_of_credits): empty wallet for a
                // paid AI action. Get Pro / Top Up opens the Pro screen.
                if (showOutOfBalanceDialog) {
                    SharedMobileInfoConfirmationDialog(
                        title = readerString(
                            "dialog_out_of_credits_title",
                            "Out of Balance",
                        ),
                        body = readerString(
                            "dialog_out_of_credits_desc",
                            "You don't have enough balance. Get Episteme Pro for 10 free Summaries per day, or top up your wallet to use Summaries, Cloud TTS and Story Recap.",
                        ),
                        confirmLabel = readerString("action_get_pro_or_add_credits", "Get Pro / Top Up"),
                        dismissLabel = readerString("action_not_now", "Not now"),
                        icon = { Icon(Icons.Default.Ai, contentDescription = null) },
                        onConfirm = {
                            showOutOfBalanceDialog = false
                            utilityScreen = IosUtilityScreen.PRO
                        },
                        onDismiss = { showOutOfBalanceDialog = false },
                    )
                }
                // Android parity (dialog_daily_spend_limit): fraud cap hit.
                if (showSpendCapDialog) {
                    SharedMobileInfoConfirmationDialog(
                        title = readerString(
                            "dialog_daily_spend_limit_title",
                            "Daily spending cap reached",
                        ),
                        body = readerString(
                            "dialog_daily_spend_limit_desc",
                            "This safety cap protects your wallet from runaway or fraudulent spend. Balance: %1\$s. Resets in %2\$s.",
                            formatMicrosUsd(state.walletMicros),
                            formatSpendGuardCountdown(spendCapRetrySeconds),
                        ),
                        confirmLabel = readerString("action_get_pro_or_add_credits", "Get Pro / Top Up"),
                        dismissLabel = readerString("action_not_now", "Not now"),
                        icon = { Icon(Icons.Default.Ai, contentDescription = null) },
                        onConfirm = {
                            showSpendCapDialog = false
                            utilityScreen = IosUtilityScreen.PRO
                        },
                        onDismiss = { showSpendCapDialog = false },
                    )
                }
                pdfSplitPickerTarget?.let { target ->
                    IosPdfSplitPickerDialog(
                        books = iosPdfSplitPickerBooks(target),
                        title = if (pdfSplitWorkspace.isSplit) {
                            readerString("pdf_split_reader_replace_document", "Replace the selected split pane")
                        } else {
                            readerString("pdf_split_reader_choose_document", "Choose a PDF to open beside this document")
                        },
                        onDismiss = { pdfSplitPickerTarget = null },
                        onBookSelected = ::selectIosPdfSplitBook,
                    )
                }
                return@Surface
            }

            @Composable
            fun IosHomeRouteContent() {
                // Android benchmark parity: Home drawer exposes AI keys and models.
                val appDrawerCapabilities = iosGlobalDrawerCapabilities

                @Composable
                fun MainScaffoldContent() {
                    SharedMobileMainScaffold { innerPadding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        ) {
                            when (selectedPage) {
                                SharedMobileMainDestination.HOME -> SharedMobileHomeScreen(
                                    state = state,
                                    actions = object : SharedMobileHomeActions {
                                        override fun importBooks() = onImportBooks()
                                        override fun openBook(book: BookItem) = openLibraryBook(book)
                                        override fun longPressBook(book: BookItem) {
                                            state = state.toggleBookSelection(book.id)
                                        }
                                        override fun openDrawer() {
                                            scope.launch { drawerState.open() }
                                        }
                                        override fun openSearch() {
                                            selectMainPage(SharedMobileMainDestination.LIBRARY)
                                            state = state.withMobileLibrarySearchActive(true)
                                        }
                                        override fun navigateToFolderSync() {
                                            openIosFolderSync()
                                        }
                                        override fun refresh() {
                                            refreshFolders()
                                            if (state.isSyncEnabled) {
                                                requestCloudSyncIfEligible()
                                            } else {
                                                showMessage("Refreshing local folders")
                                            }
                                        }
                                        override fun clearSelection() {
                                            state = state.copy(selectedBookIds = emptySet())
                                        }
                                        override fun selectAll() {
                                            state = SharedLibraryEditor.toggleVisibleBookSelectionInState(
                                                state = state,
                                                visibleBookIds = state.mobileRecentBooks().map { it.id },
                                            )
                                        }
                                        override fun closeTab(book: BookItem) {
                                            closeHomeTab(book)
                                        }
                                        override fun closeAllTabs() {
                                            closeAllHomeTabs()
                                        }
                                        override fun reorderTabs(
                                            kind: ReaderTabKind,
                                            orderedBookIds: List<String>,
                                        ) {
                                            reorderHomeTabs(kind, orderedBookIds)
                                        }
                                        override fun togglePinned(book: BookItem) {
                                            state = state.toggleHomePinned(book.id)
                                        }
                                        override fun toggleSelectedPins() {
                                            SharedLibraryEditor.toggleSelectedPinsInState(
                                                state = state,
                                                bookIds = state.selectedBookIds,
                                                isHome = true,
                                            )?.let { state = it }
                                        }
                                        override fun removeSelectedBooksFromRecents() {
                                            SharedLibraryEditor.removeBooksFromRecentsInState(
                                                state = state,
                                                bookIds = state.selectedBookIds,
                                            )?.let { state = it }
                                        }
                                        override fun addSelectedBooksToShelves(shelfIds: Set<String>) {
                                            SharedLibraryEditor.addBooksToShelvesInState(
                                                state = state,
                                                bookIds = state.selectedBookIds,
                                                shelfIds = shelfIds
                                            )?.let { state = it }
                                        }
                                        override fun createShelfFromSelectedBooks(name: String) {
                                            state = state.createIosShelf(name, state.selectedBookIds)
                                            selectMainPage(SharedMobileMainDestination.LIBRARY)
                                            selectLibraryTab(SharedMobileLibraryTab.SHELVES)
                                        }
                                        override fun updateBook(book: BookItem) {
                                            updateIosBookMetadata(book)
                                            bridge.consumeImportedCover()
                                        }
                                        override fun saveBook(book: BookItem) {
                                            if (!bridge.exportFile(book.path.orEmpty())) {
                                                showMessage("The original file is not available to save")
                                            }
                                        }
                                        override fun shareBook(book: BookItem) {
                                            if (!bridge.shareFile(book.path.orEmpty())) {
                                                showMessage("The original file is not available to share")
                                            }
                                        }
                                        override fun exportAnnotations(book: BookItem) {
                                            annotationExportBook = book
                                        }
                                        override fun importCover() = onImportCover()
                                        override fun createAndAssignTag(name: String) {
                                            SharedLibraryEditor.createAndAssignTagInState(
                                                state = state,
                                                name = name,
                                                bookIds = state.selectedBookIds,
                                            )?.let { state = it }
                                        }
                                        override fun toggleTagForSelectedBooks(tagId: String, assign: Boolean) {
                                            SharedLibraryEditor.toggleTagForBooksInState(
                                                state = state,
                                                tagId = tagId,
                                                bookIds = state.selectedBookIds,
                                                assign = assign,
                                            )?.let { state = it }
                                        }
                                        override fun deleteTag(tagId: String) {
                                            SharedLibraryEditor.deleteTagInState(state, tagId)?.let { state = it }
                                        }
                                        override fun openSettings() {
                                            utilityScreen = IosUtilityScreen.SETTINGS
                                        }
                                        override fun openAppTheme() {
                                            showAppThemePanel = true
                                        }
                                        override fun openAbout() {
                                            utilityScreen = IosUtilityScreen.ABOUT
                                        }
                                        override fun openLanguage() {
                                            languageReturnScreen = null
                                            utilityScreen = IosUtilityScreen.LANGUAGE
                                        }
                                        override fun toggleTabs() {
                                            setMobileTabsEnabled(!state.isTabsEnabled)
                                        }
                                        override fun openExternalFileBehavior() {
                                            showExternalFileBehaviorDialog = true
                                        }
                                        override fun toggleStrictFileFilter() {
                                            if (state.useStrictFileFilter) {
                                                state = state.copy(useStrictFileFilter = false)
                                            } else {
                                                showStrictFilterConfirmation = true
                                            }
                                        }
                                        override fun togglePdfFileNameDisplay() {
                                            state = state.copy(
                                                usePdfFileNameAsDisplayName = !state.usePdfFileNameAsDisplayName
                                            )
                                        }
                                        override fun toggleReaderAi() {
                                            state = state.copy(hideReaderAi = !state.hideReaderAi)
                                        }
                                        override fun clearReflowCache() {
                                            showClearReflowCacheConfirmation = true
                                        }
                                        override fun exportLogs() {
                                            if (!bridge.exportDiagnosticLogs()) {
                                                showMessage("Unable to export diagnostic logs")
                                            }
                                        }
                                    },
                                    importedCoverPath = bridge.importedCoverPath,
                                    homeOverflowCapabilities = SharedMobileHomeOverflowCapabilities(
                                        readerAi = true,
                                        clearReflowCache = true,
                                        exportLogs = true,
                                        fpsOverlay = bridge.isDebugBuild,
                                    ),
                                    fpsOverlayEnabled = fpsOverlayEnabled,
                                    onFpsOverlayToggle = {
                                        val next = !fpsOverlayEnabled
                                        fpsOverlayEnabled = next
                                        IosDebugFpsStore.setEnabled(next)
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )

                                SharedMobileMainDestination.LIBRARY -> SharedMobileLibraryScreen(
                                    state = state,
                                    selectedTab = selectedLibraryTab,
                                    onTabChange = ::selectLibraryTab,
                                    opdsState = opdsState,
                                    onImportBooks = onImportBooks,
                                    onOpenBook = ::openLibraryBook,
                                    onLongPressBook = { book -> state = state.toggleBookSelection(book.id) },
                                    onSearchQueryChange = { query ->
                                        state = state.withMobileLibrarySearchQuery(query)
                                    },
                                    onSearchActiveChange = { active ->
                                        state = state.withMobileLibrarySearchActive(active)
                                    },
                                    onSortOrderChange = { sortOrder -> state = state.reduce(LibraryAction.SortChanged(sortOrder)) },
                                    onClearSelection = {
                                        state = state.copy(selectedBookIds = emptySet(), selectedShelfIds = emptySet())
                                    },
                                    onSelectAll = { visibleBookIds ->
                                        state = SharedLibraryEditor.toggleVisibleBookSelectionInState(
                                            state = state,
                                            visibleBookIds = visibleBookIds,
                                        )
                                    },
                                    onFilterClick = {
                                        // Parity note: the filter sheet opens via the shared
                                        // screen's internal showFilters state
                                        // (SharedMobileLibraryScreens.kt:1426, dialog at
                                        // :1599-1604), matching Android's
                                        // LibraryScreen.kt:400 onFilterClick opening
                                        // LibraryFilterSheet. No external action needed.
                                    },
                                    onClearFilters = { state = state.reduce(LibraryAction.FiltersChanged(LibraryFilters())) },
                                    onRemoveFilters = { filters -> state = state.reduce(LibraryAction.FiltersChanged(filters)) },
                                    onSettingsClick = { utilityScreen = IosUtilityScreen.SETTINGS },
                                    onNewShelfClick = {},
                                    onOpenShelf = { shelf ->
                                        state = state.copy(
                                            viewingShelfId = shelf.id,
                                            isAddingBooksToShelf = false,
                                            addBooksSource = AddBooksSource.UNSHELVED,
                                            booksSelectedForAdding = emptySet(),
                                        )
                                    },
                                    onLongPressShelf = { shelf -> state = state.reduce(LibraryAction.ShelfSelectionToggled(shelf.id)) },
                                    onTogglePinned = { book -> state = state.toggleLibraryPinned(book.id) },
                                    onToggleSelectedPins = { bookIds ->
                                        SharedLibraryEditor.toggleSelectedPinsInState(
                                            state = state,
                                            bookIds = bookIds,
                                            isHome = false,
                                        )?.let { state = it }
                                    },
                                    onUpdateBook = { book ->
                                        updateIosBookMetadata(book)
                                        bridge.consumeImportedCover()
                                    },
                                    onSaveBook = { book ->
                                        if (!bridge.exportFile(book.path.orEmpty())) {
                                            showMessage("The original file is not available to save")
                                        }
                                    },
                                    onShareBook = { book ->
                                        if (!bridge.shareFile(book.path.orEmpty())) {
                                            showMessage("The original file is not available to share")
                                        }
                                    },
                                    onExportAnnotations = { book ->
                                        annotationExportBook = book
                                    },
                                    onImportCover = onImportCover,
                                    importedCoverPath = bridge.importedCoverPath,
                                    onCreateAndAssignTag = { bookIds, name ->
                                        SharedLibraryEditor.createAndAssignTagInState(
                                            state = state,
                                            name = name,
                                            bookIds = bookIds,
                                        )?.let { state = it }
                                    },
                                    onToggleTagForBooks = { bookIds, tagId, assign ->
                                        SharedLibraryEditor.toggleTagForBooksInState(
                                            state = state,
                                            tagId = tagId,
                                            bookIds = bookIds,
                                            assign = assign,
                                        )?.let { state = it }
                                    },
                                    onDeleteTag = { tagId ->
                                        SharedLibraryEditor.deleteTagInState(state, tagId)?.let { state = it }
                                    },
                                    onCreateShelf = { name, bookIds ->
                                        state = state.createIosShelf(name, bookIds)
                                    },
                                    onAddBooksToShelves = { bookIds, shelfIds ->
                                        SharedLibraryEditor.addBooksToShelvesInState(
                                            state = state,
                                            bookIds = bookIds,
                                            shelfIds = shelfIds,
                                        )?.let { state = it }
                                    },
                                    onRemoveBooksFromShelf = { shelf, bookIds ->
                                        SharedLibraryEditor.removeBooksFromShelf(state, shelf.id, bookIds)?.let {
                                            state = it
                                        }
                                    },
                                    onAddFolder = onImportFolder,
                                    onScanFolders = ::refreshFolders,
                                    onSyncFolderMetadata = ::refreshFolders,
                                    onFolderLocalSyncChange = { folder, enabled ->
                                        state = state.copy(
                                            syncedFolders = state.syncedFolders.map {
                                                if (it.uriString == folder.uriString) it.copy(localSyncEnabled = enabled) else it
                                            },
                                        )
                                        if (enabled) refreshFolders()
                                    },
                                    onFolderFileTypesChange = { folder, types ->
                                        state = state
                                            .withMobileFolderFileTypes(folder, types)
                                            .state
                                        refreshFolders()
                                    },
                                    onRemoveFolder = { folder ->
                                        onRemoveFolder(folder.name)
                                        val folderBookIds = state.rawLibraryBooks
                                            .filter { it.sourceFolder == folder.name || it.sourceFolder == folder.uriString }
                                            .mapTo(mutableSetOf()) { it.id }
                                        state = state.copy(
                                            syncedFolders = state.syncedFolders.filterNot { it.uriString == folder.uriString },
                                            libraryFilters = state.libraryFilters.withoutFolderFilter(folder),
                                        ).removeIosBooks(folderBookIds)
                                    },
                                    onDeleteBooks = { bookIds ->
                                        val removedBooks = state.rawLibraryBooks.filter { it.id in bookIds }
                                        val cloudRemoved = removedBooks.filter { it.sourceFolder == null }
                                        // Purges the file, the cached cover and the PDF
                                        // sidecar together, matching Android's
                                        // cleanupLocalBookArtifacts instead of leaving
                                        // the cover and sidecar behind.
                                        bridge.purgeDeletedBookArtifacts(
                                            bookIds = cloudRemoved.map { it.id },
                                            bookPaths = cloudRemoved.mapNotNull { it.path },
                                            coverPaths = cloudRemoved.mapNotNull { it.coverImagePath },
                                            notifyNativeEvent = true,
                                        )
                                        removedBooks.filter { it.sourceFolder != null }
                                            .groupBy { it.sourceFolder.orEmpty() }
                                            .forEach { (folder, books) ->
                                                bridge.removeFolderManagedFiles(folder, books.mapNotNull { it.path })
                                            }
                                        val next = state.removeIosBooks(bookIds, recordCloudDeletion = true)
                                        state = next
                                        // Android writes the delete intent durably
                                        // *before* the local delete
                                        // (MainViewModel:8909) and lets
                                        // CloudBookDeleteWorker publish the tombstone.
                                        // Persisting here closes the 500 ms debounce
                                        // window where a kill would lose the
                                        // tombstone, and requesting a sync means the
                                        // delete reaches the other device now instead
                                        // of waiting for an unrelated trigger.
                                        persistIosLibrarySnapshot(next)
                                        requestCloudSyncIfEligible()
                                    },
                                    onDeleteShelves = { shelfIds ->
                                        SharedLibraryEditor.deleteShelvesInState(state, shelfIds)
                                            ?.let { state = it }
                                    },
                                    onRenameShelf = { shelf, name ->
                                        SharedLibraryEditor.renameShelfInState(state, shelf.id, name)
                                            ?.let { state = it }
                                    },
                                    onNavigateShelfBack = {
                                        state = state.copy(
                                            viewingShelfId = null,
                                            isAddingBooksToShelf = false,
                                            addBooksSource = AddBooksSource.UNSHELVED,
                                            booksSelectedForAdding = emptySet(),
                                        )
                                    },
                                    onShelfAddBooksStateChange = { isAdding, source ->
                                        state = state.copy(
                                            isAddingBooksToShelf = isAdding,
                                            addBooksSource = source,
                                            booksSelectedForAdding = emptySet(),
                                        )
                                    },
                                    onOpenCatalog = { catalog ->
                                        scope.launch {
                                            opdsController.openCatalog(catalog) { opdsState = it }
                                        }
                                    },
                                    onOpenFeedUrl = { url ->
                                        scope.launch {
                                            opdsController.openFeedUrl(url) { opdsState = it }
                                        }
                                    },
                                    onOpdsNavigateBack = {
                                        scope.launch {
                                            opdsController.navigateBack { opdsState = it }
                                        }
                                    },
                                    onOpdsSearch = { query ->
                                        scope.launch {
                                            opdsController.search(query) { opdsState = it }
                                        }
                                    },
                                    onOpdsLoadNextPage = {
                                        scope.launch {
                                            opdsController.loadNextPage { opdsState = it }
                                        }
                                    },
                                    onAddCatalog = { title, url, username, password ->
                                        opdsState = opdsController.addCatalog(title, url, username, password)
                                    },
                                    onUpdateCatalog = { id, title, url, username, password ->
                                        opdsState = opdsController.updateCatalog(id, title, url, username, password)
                                    },
                                    onRemoveCatalog = { catalog ->
                                        opdsState = opdsController.removeCatalog(catalog.id)
                                    },
                                    onDeleteCatalogStreams = { catalogId ->
                                        val streamIds = state.rawLibraryBooks
                                            .opdsStreamBooksForCatalog(catalogId)
                                            .mapTo(linkedSetOf()) { it.id }
                                        state = state.removeIosBooks(streamIds)
                                    },
                                    onDownloadOpdsBook = { entry, acquisition ->
                                        scope.launch {
                                            opdsState = opdsController.updateDownloadState(
                                                entry.id,
                                                SharedOpdsDownloadState(isDownloading = true, progress = 0f)
                                            )
                                            val catalog = opdsState.currentCatalog
                                            val destinationFolder = opdsState.downloadLocation
                                                ?.takeIf { it.folderUriString != null }
                                                ?.let { location ->
                                                    state.syncedFolders.firstOrNull {
                                                        location.matchesFolderUri(it.uriString)
                                                    }
                                                }
                                            opdsRepository.downloadBook(
                                                entry,
                                                acquisition,
                                                catalog?.username,
                                                catalog?.password,
                                                destinationFolder,
                                                onProgress = { transfer: SharedOpdsTransferProgress ->
                                                    transfer.fraction?.let { progress ->
                                                        scope.launch(Dispatchers.Main) {
                                                            if (opdsState.downloadingState[entry.id]?.isDownloading == true) {
                                                                opdsState = opdsController.updateDownloadState(
                                                                    entry.id,
                                                                    SharedOpdsDownloadState(isDownloading = true, progress = progress),
                                                                )
                                                            }
                                                        }
                                                    }
                                                },
                                            ).onSuccess { result ->
                                                val folderName = result.folderName
                                                if (folderName == null) {
                                                    bridge.recordImportedFiles(
                                                        fileNames = listOf(result.book.name),
                                                        filePaths = listOf(result.book.path),
                                                        autoOpen = false,
                                                    )
                                                    showMessage("Downloaded ${result.book.name}")
                                                } else {
                                                    refreshFolders()
                                                    showMessage("Downloaded ${result.book.name} to $folderName")
                                                }
                                            }.onFailure { error ->
                                                opdsState = opdsController.setErrorMessage(
                                                    "Download failed: ${error.message ?: "unknown error"}"
                                                )
                                            }
                                            opdsState = opdsController.updateDownloadState(entry.id, null)
                                        }
                                    },
                                    onStreamOpdsBook = { entry, catalog ->
                                        val count = entry.pseCount
                                        val template = entry.pseUrlTemplate
                                        if (count == null || template.isNullOrBlank()) {
                                            opdsState = opdsController.setErrorMessage("This OPDS entry cannot be streamed.")
                                        } else {
                                            val streamBook = entry.toIosStreamBook(catalog?.id)
                                            addBooksToLibrary(listOf(streamBook), "Added ${entry.title} stream")
                                            openLibraryBook(streamBook)
                                        }
                                    },
                                    onClearOpdsError = { opdsState = opdsController.clearError() },
                                    opdsCoverContent = { entry, coverModifier ->
                                        IosOpdsCoverImage(
                                            url = entry.coverUrl,
                                            contentDescription = entry.title,
                                            repository = opdsRepository,
                                            username = opdsState.currentCatalog?.username,
                                            password = opdsState.currentCatalog?.password,
                                            modifier = coverModifier,
                                        )
                                    },
                                    onOpdsDownloadLocationChange = {
                                        opdsState = opdsController.setDownloadLocation(it)
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )

                                // Material drawers are leading by default. Mirroring only the
                                // account drawer makes this surface open from the right while
                                // the app content stays LTR, matching Android's unified library.
                                SharedMobileMainDestination.UNIFIED_LIBRARY -> {
                                    val accountDrawerState = rememberDrawerState(DrawerValue.Closed)
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                                        ModalNavigationDrawer(
                                            drawerState = accountDrawerState,
                                            drawerContent = {
                                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                                    // The account sidebar opens from the trailing edge. On a
                                                    // Duo display whose status lives in a side column it is
                                                    // inset past that column, exactly as the library rail is.
                                                    // The upright inner display has no side column: its status
                                                    // runs across the top, so there the sidebar is flush with
                                                    // the edge and starts below the top strip that now carries
                                                    // the destinations. Both insets are zero on every other
                                                    // device.
                                                    BoxWithConstraints {
                                                        val deviceLayout = LocalSharedDeviceLayout.current
                                                        val drawerEndInset =
                                                            DuoLayoutPolicy.accountSidebarEndInset(deviceLayout, maxWidth)
                                                        val drawerTopInset =
                                                            DuoLayoutPolicy.accountSidebarTopInset(deviceLayout, maxHeight)
                                                        IosAppDrawerContent(
                                                            capabilities = iosUnifiedAccountDrawerCapabilities,
                                                            closeDrawer = { scope.launch { accountDrawerState.close() } },
                                                            topInset = drawerTopInset,
                                                            modifier = Modifier.padding(end = drawerEndInset),
                                                        )
                                                    }
                                                }
                                            }
                                        ) {
                                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                                SharedMobileUnifiedLibraryScreen(
                                    state = state,
                                    onOpenBook = ::openLibraryBook,
                                    onLongPressBook = { book -> state = state.toggleBookSelection(book.id) },
                                    onTogglePinned = { book -> state = state.toggleLibraryPinned(book.id) },
                                    onUpdateBook = { book -> updateIosBookMetadata(book) },
                                    selectionCapabilities = iosUnifiedLibrarySelectionCapabilities(),
                                    onOpenTagEditor = { bookIds -> openTagEditorForBooks(bookIds) },
                                    // Inside-files search: toggle + results +
                                    // keystroke mirror ride the shared screen;
                                    // snippet taps deep-link, header/cover resume.
                                    onSearchInsideFilesChange = ::setIosSearchInsideFiles,
                                    contentSearchResults = iosContentSearchResults,
                                    onLibrarySearchQueryChange = { iosLibrarySearchQuery = it },
                                    onContentHitClick = { book, hit, hitQuery ->
                                        openIosLibrarySearchHit(book, hit, hitQuery)
                                    },
                                    onRefreshLibrary = {
                                        refreshFolders()
                                        if (state.isSyncEnabled) {
                                            requestCloudSyncIfEligible()
                                        } else {
                                            showMessage("Refreshing local folders")
                                        }
                                    },
                                    selectionActions = object : SharedMobileUnifiedLibraryActions {
                                        override fun clearSelection() {
                                            state = state.copy(selectedBookIds = emptySet())
                                        }

                                        override fun selectAll(visibleBookIds: Set<String>) {
                                            state = SharedLibraryEditor.toggleVisibleBookSelectionInState(
                                                state = state,
                                                visibleBookIds = visibleBookIds,
                                            )
                                        }

                                        override fun toggleSelectedPins() {
                                            SharedLibraryEditor.toggleSelectedPinsInState(
                                                state = state,
                                                bookIds = state.selectedBookIds,
                                                isHome = false,
                                            )?.let { state = it }
                                        }

                                        override fun addSelectedBooksToShelves(shelfIds: Set<String>) {
                                            SharedLibraryEditor.addBooksToShelvesInState(
                                                state = state,
                                                bookIds = state.selectedBookIds,
                                                shelfIds = shelfIds,
                                            )?.let { state = it }
                                        }

                                        override fun createShelfFromSelectedBooks(name: String) {
                                            state = state.createIosShelf(name, state.selectedBookIds)
                                        }

                                        override fun createAndAssignTag(name: String) {
                                            SharedLibraryEditor.createAndAssignTagInState(
                                                state = state,
                                                name = name,
                                                bookIds = state.selectedBookIds,
                                            )?.let { state = it }
                                        }

                                        override fun toggleTagForSelectedBooks(tagId: String, assign: Boolean) {
                                            SharedLibraryEditor.toggleTagForBooksInState(
                                                state = state,
                                                tagId = tagId,
                                                bookIds = state.selectedBookIds,
                                                assign = assign,
                                            )?.let { state = it }
                                        }

                                        override fun deleteTag(tagId: String) {
                                            SharedLibraryEditor.deleteTagInState(state, tagId)?.let { state = it }
                                        }

                                        override fun saveBook(book: BookItem) {
                                            if (!bridge.exportFile(book.path.orEmpty())) {
                                                showMessage("The original file is not available to save")
                                            }
                                        }

                                        override fun shareBook(book: BookItem) {
                                            if (!bridge.shareFile(book.path.orEmpty())) {
                                                showMessage("The original file is not available to share")
                                            }
                                        }

                                        override fun exportAnnotations(book: BookItem) {
                                            annotationExportBook = book
                                        }

                                        override fun deleteBooks(bookIds: Set<String>) {
                                            val removedBooks = state.rawLibraryBooks.filter { it.id in bookIds }
                                            val cloudRemoved = removedBooks.filter { it.sourceFolder == null }
                                            bridge.purgeDeletedBookArtifacts(
                                                bookIds = cloudRemoved.map { it.id },
                                                bookPaths = cloudRemoved.mapNotNull { it.path },
                                                coverPaths = cloudRemoved.mapNotNull { it.coverImagePath },
                                                notifyNativeEvent = true,
                                            )
                                            removedBooks.filter { it.sourceFolder != null }
                                                .groupBy { it.sourceFolder.orEmpty() }
                                                .forEach { (folder, books) ->
                                                    bridge.removeFolderManagedFiles(folder, books.mapNotNull { it.path })
                                                }
                                            val next = state.removeIosBooks(bookIds, recordCloudDeletion = true)
                                            state = next
                                            persistIosLibrarySnapshot(next)
                                            requestCloudSyncIfEligible()
                                        }
                                    },
                                    onCreateShelf = { name -> state = state.createIosShelf(name, emptySet()) },
                                    onAddBooksToShelves = { bookIds, shelfIds ->
                                        SharedLibraryEditor.addBooksToShelvesInState(
                                            state = state,
                                            bookIds = bookIds,
                                            shelfIds = shelfIds,
                                        )?.let { state = it }
                                    },
                                    // Inside a shelf, selection delete removes the books from that
                                    // shelf (Android's `removeContextualItemsFromShelf`) instead of
                                    // purging them; the shelf stays open.
                                    onRemoveBooksFromShelf = { shelfId, bookIds ->
                                        SharedLibraryEditor.removeBooksFromShelf(state, shelfId, bookIds)
                                            ?.let { state = it }
                                    },
                                    onImportBooks = onImportBooks,
                                    onAddAudiobookFile = onImportAudiobookFile,
                                    onAddAudiobookMultiple = onImportAudiobookMultiple,
                                    // iOS's folder importer currently shares the
                                    // managed-folder scan path. The shared Add
                                    // sheet still exposes the dedicated action;
                                    // the host can specialize its scan later.
                                    onAddAudiobookFolder = onImportAudiobookFolder,
                                    onAddFolder = onImportFolder,
                                    onScanFolders = ::refreshFolders,
                                    onSyncFolderMetadata = ::refreshFolders,
                                    onFolderLocalSyncChange = { folder, enabled ->
                                        state = state.copy(
                                            syncedFolders = state.syncedFolders.map {
                                                if (it.uriString == folder.uriString) it.copy(localSyncEnabled = enabled) else it
                                            },
                                        )
                                        if (enabled) refreshFolders()
                                    },
                                    onFolderFileTypesChange = { folder, types ->
                                        state = state.withMobileFolderFileTypes(folder, types).state
                                        refreshFolders()
                                    },
                                    onRemoveFolder = { folder ->
                                        onRemoveFolder(folder.name)
                                        val folderBookIds = state.rawLibraryBooks
                                            .filter { it.sourceFolder == folder.name || it.sourceFolder == folder.uriString }
                                            .mapTo(mutableSetOf()) { it.id }
                                        state = state.copy(
                                            syncedFolders = state.syncedFolders.filterNot { it.uriString == folder.uriString },
                                            libraryFilters = state.libraryFilters.withoutFolderFilter(folder),
                                        ).removeIosBooks(folderBookIds)
                                    },
                                    onOpenSettings = { utilityScreen = IosUtilityScreen.SETTINGS },
                                    onOpenAppTheme = { showAppThemePanel = true },
                                    onOpenFonts = { utilityScreen = IosUtilityScreen.FONTS },
                                    onViewingShelfIdChange = { shelfId ->
                                        state = state.copy(
                                            viewingShelfId = shelfId,
                                            isAddingBooksToShelf = false,
                                            addBooksSource = AddBooksSource.UNSHELVED,
                                            booksSelectedForAdding = emptySet(),
                                        )
                                    },
                                    onOpenAiSettings = { utilityScreen = IosUtilityScreen.AI_SETTINGS },
                                    onOpenAccountDrawer = { scope.launch { accountDrawerState.open() } },
                                    accountAvatar = {
                                        IosAccountAvatar(state.currentUser, Modifier.size(32.dp))
                                    },
                                    onSortOrderChange = { sortOrder ->
                                        state = state.reduce(LibraryAction.SortChanged(sortOrder))
                                    },
                                    onFiltersChange = { filters ->
                                        state = state.reduce(LibraryAction.FiltersChanged(filters))
                                    },
                                    drawerCapabilities = MobileUnifiedLibraryDrawerCapabilities(
                                        catalogsAvailable = true,
                                        aiSettingsAvailable = true,
                                    ),
                                    catalogContent = { catalogModifier ->
                                        SharedOpdsScreen(
                                            state = opdsState,
                                            localLibraryBooks = state.rawLibraryBooks,
                                            onOpenCatalog = { catalog ->
                                                scope.launch { opdsController.openCatalog(catalog) { opdsState = it } }
                                            },
                                            onOpenFeedUrl = { url ->
                                                scope.launch { opdsController.openFeedUrl(url) { opdsState = it } }
                                            },
                                            onNavigateBack = {
                                                scope.launch { opdsController.navigateBack { opdsState = it } }
                                            },
                                            onSearch = { query ->
                                                scope.launch { opdsController.search(query) { opdsState = it } }
                                            },
                                            onLoadNextPage = {
                                                scope.launch { opdsController.loadNextPage { opdsState = it } }
                                            },
                                            onAddCatalog = { title, url, username, password ->
                                                opdsState = opdsController.addCatalog(title, url, username, password)
                                            },
                                            onUpdateCatalog = { id, title, url, username, password ->
                                                opdsState = opdsController.updateCatalog(id, title, url, username, password)
                                            },
                                            onRemoveCatalog = { catalog ->
                                                opdsState = opdsController.removeCatalog(catalog.id)
                                            },
                                            onDeleteCatalogStreams = { catalogId ->
                                                val streamIds = state.rawLibraryBooks
                                                    .opdsStreamBooksForCatalog(catalogId)
                                                    .mapTo(linkedSetOf()) { it.id }
                                                state = state.removeIosBooks(streamIds)
                                            },
                                            onDownloadBook = { entry, acquisition ->
                                                scope.launch {
                                                    opdsState = opdsController.updateDownloadState(
                                                        entry.id,
                                                        SharedOpdsDownloadState(isDownloading = true, progress = 0f),
                                                    )
                                                    val catalog = opdsState.currentCatalog
                                                    val destinationFolder = opdsState.downloadLocation
                                                        ?.takeIf { it.folderUriString != null }
                                                        ?.let { location ->
                                                            state.syncedFolders.firstOrNull {
                                                                location.matchesFolderUri(it.uriString)
                                                            }
                                                        }
                                                    opdsRepository.downloadBook(
                                                        entry,
                                                        acquisition,
                                                        catalog?.username,
                                                        catalog?.password,
                                                        destinationFolder,
                                                        onProgress = { transfer: SharedOpdsTransferProgress ->
                                                            transfer.fraction?.let { progress ->
                                                                scope.launch(Dispatchers.Main) {
                                                                    if (opdsState.downloadingState[entry.id]?.isDownloading == true) {
                                                                        opdsState = opdsController.updateDownloadState(
                                                                            entry.id,
                                                                            SharedOpdsDownloadState(isDownloading = true, progress = progress),
                                                                        )
                                                                    }
                                                                }
                                                            }
                                                        },
                                                    ).onSuccess { result ->
                                                        val folderName = result.folderName
                                                        if (folderName == null) {
                                                            bridge.recordImportedFiles(
                                                                fileNames = listOf(result.book.name),
                                                                filePaths = listOf(result.book.path),
                                                                autoOpen = false,
                                                            )
                                                            showMessage("Downloaded ${result.book.name}")
                                                        } else {
                                                            refreshFolders()
                                                            showMessage("Downloaded ${result.book.name} to $folderName")
                                                        }
                                                    }.onFailure { error ->
                                                        opdsState = opdsController.setErrorMessage(
                                                            "Download failed: ${error.message ?: "unknown error"}",
                                                        )
                                                    }
                                                    opdsState = opdsController.updateDownloadState(entry.id, null)
                                                }
                                            },
                                            onDownloadLocationChange = {
                                                opdsState = opdsController.setDownloadLocation(it)
                                            },
                                            syncedFolders = state.syncedFolders,
                                            onReadBook = ::openLibraryBook,
                                            onStreamBook = { entry, catalog ->
                                                val count = entry.pseCount
                                                val template = entry.pseUrlTemplate
                                                if (count == null || template.isNullOrBlank()) {
                                                    opdsState = opdsController.setErrorMessage("This OPDS entry cannot be streamed.")
                                                } else {
                                                    val streamBook = entry.toIosStreamBook(catalog?.id)
                                                    addBooksToLibrary(listOf(streamBook), "Added ${entry.title} stream")
                                                    openLibraryBook(streamBook)
                                                }
                                            },
                                            onClearError = { opdsState = opdsController.clearError() },
                                            coverContent = { entry, coverModifier ->
                                                IosOpdsCoverImage(
                                                    url = entry.coverUrl,
                                                    contentDescription = entry.title,
                                                    repository = opdsRepository,
                                                    username = opdsState.currentCatalog?.username,
                                                    password = opdsState.currentCatalog?.password,
                                                    modifier = coverModifier,
                                                )
                                            },
                                            mobileLayout = true,
                                            modifier = catalogModifier,
                                        )
                                    },
                                    initialSection = loadIosUnifiedLibrarySection(),
                                    onSectionChange = ::persistIosUnifiedLibrarySection,
                                    useListView = bridge.iosUnifiedLibraryListView,
                                    onListViewChange = { useList ->
                                        bridge.iosUnifiedLibraryListView = useList
                                        persistIosUnifiedLibraryListView(useList)
                                    },
                                    useShelfListView = bridge.iosUnifiedShelfListView,
                                    onShelfListViewChange = { useList ->
                                        bridge.iosUnifiedShelfListView = useList
                                        persistIosUnifiedShelfListView(useList)
                                    },
                                    audiobooks = state.audiobooks,
                                    audiobookPlayback = audiobookPlaybackSnapshot,
                                    onPlayAudiobook = { audiobook ->
                                        listeningArbiter.onAudiobookStarting()
                                        val request = audiobook.toPlaybackRequest()
                                        audiobookPlayer.connect(
                                            request.copy(
                                                filePath = request.filePath.resolvedIosImportedFilePath(),
                                                positionMs = sharedAudiobookResumePosition(request.positionMs),
                                                parts = request.parts.map { part ->
                                                    part.copy(filePath = part.filePath.resolvedIosImportedFilePath())
                                                },
                                            )
                                        )
                                    },
                                    onToggleAudiobookPlayback = {
                                        listeningArbiter.onAudiobookStarting()
                                        audiobookPlayer.togglePlayPause()
                                    },
                                    onSeekAudiobook = audiobookPlayer::seekTo,
                                    onAudiobookSpeedChange = audiobookPlayer::setSpeed,
                                    onAudiobookSleepTimer = { minutes -> if (minutes == null) audiobookPlayer.cancelSleepTimer() else audiobookPlayer.setSleepTimer(minutes) },
                                    customSleepTimerMinutes = customSleepTimerMinutes,
                                    onCustomSleepTimerMinutesChange = { values ->
                                        customSleepTimerMinutes = sanitizeCustomSleepTimerMinutes(values)
                                        persistIosCustomSleepTimerMinutes(customSleepTimerMinutes)
                                    },
                                    onStopAudiobookPlayback = {
                                        audiobookPlayer.stop()
                                    },
                                    ttsListenState = ttsListenController.state,
                                    ttsProgress = ttsListenController.progressByBook.values.toList(),
                                    ttsChapterTitles = ttsListenController.chapterTitlesByBook,
                                    ttsOverlayInfoByBook = ttsListenController.overlayInfoByBook,
                                    listenSourceByBook = ttsListenController.listenSourceByBook,
                                    onListenSourceChange = { book, source ->
                                        if (source.isOverlay()) {
                                            listeningArbiter.onMediaOverlayStarting()
                                        } else {
                                            listeningArbiter.onListenSessionStarting()
                                        }
                                        ttsListenController.selectListenSource(book, source)
                                    },
                                    onStartTtsListen = { book, policy, chapterIndex ->
                                        iosTtsListenLog(
                                            "onStartTtsListen ENTRY bookId=${book.id} name=${book.displayName} " +
                                                "type=${book.type} policy=$policy chapterIndex=$chapterIndex " +
                                                "path=${book.path ?: "<null>"}"
                                        )
                                        listeningArbiter.onListenSessionStarting()
                                        ttsListenController.start(
                                            book,
                                            policy,
                                            chapterIndex,
                                            replacements = state.readerTtsReplacementPreferences,
                                        )
                                    },
                                    onPrepareTtsListen = { book ->
                                        ttsListenController.ensureContent(
                                            book,
                                            replacements = state.readerTtsReplacementPreferences,
                                        )
                                    },
                                    onToggleTtsPlayback = ttsListenController::togglePlay,
                                    onSeekTtsChunk = ttsListenController::seekToChunk,
                                    onSeekTtsChapter = ttsListenController::selectChapter,
                                    onTtsSpeedChange = { rate ->
                                        ttsListenController.setListenSpeed(rate)
                                    },
                                    onTtsSleepTimer = { minutes ->
                                        if (minutes == null) {
                                            ttsListenController.cancelSleepTimer()
                                        } else {
                                            ttsListenController.startSleepTimer(minutes)
                                        }
                                    },
                                    onStopTtsPlayback = ttsListenController::stop,
                                    onOpenTtsVoiceSettings = { showListenTtsVoiceSettings = true },
                                    modifier = Modifier.fillMaxSize(),
                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Library Beta is the only destination, so the app drawer always wraps it.
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    // While a utility screen is open, an edge drag belongs to that screen (its own
                    // navigation), not to the drawer home is transitioning out from.
                    gesturesEnabled = utilityScreen == null,
                    drawerContent = {
                        IosAppDrawerContent(
                            capabilities = appDrawerCapabilities,
                            closeDrawer = { scope.launch { drawerState.close() } },
                        )
                    }
                ) {
                    MainScaffoldContent()
                }
            }

            // Route-level swap (Android AppNavigation parity): the home scaffold and the
            // utility screen are both composed for the duration of the transition, so the pair
            // slides as one rigid surface instead of the incoming screen appearing over a
            // blank background. `utilityScreen` is null on home, which is what makes the
            // hub and every utility page return to the library with the mirrored motion.
            val utilitySwapRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            AnimatedContent(
                targetState = utilityScreen,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    if (appReduceMotion) {
                        sharedReducedMotionSwap()
                    } else {
                        val forward = iosUtilitySwapForwards(initialState, targetState)
                        sharedScreenEnter(rtl = utilitySwapRtl, forward = forward) togetherWith
                            sharedScreenExit(rtl = utilitySwapRtl, forward = forward)
                    }
                },
                label = "ios-utility-screen",
            ) { screen ->
                if (screen == null) {
                    IosHomeRouteContent()
                } else {
                    when (screen) {
                        IosUtilityScreen.ACCOUNT -> IosAccountScreen(
                            account = bridge.accountState,
                            onBack = {
                                // Setup intents are one-shot: leaving the
                                // account screen abandons the interrupted
                                // action instead of firing it at the next
                                // unrelated link.
                                pendingCloudSyncSetup = false
                                pendingFolderSyncSetup = false
                                utilityScreen = null
                            },
                            onAuthenticate = bridge::requestAuthentication,
                            onSignOut = { showSignOutConfirmation = true },
                            onDeleteAccount = { showDeleteAccountConfirmation = true },
                        )
                        IosUtilityScreen.PRO -> IosLocalStoreKitScreen(
                            store = bridge.localStoreKitState,
                            account = bridge.accountState,
                            onBack = { utilityScreen = null },
                            onPurchase = bridge::requestLocalStoreKitPurchase,
                            onRestore = bridge::requestLocalStoreKitRestore,
                            // Android parity (`HomeScreen.AppDrawerContent.onSignInClick` ->
                            // `viewModel.signIn`): trigger Apple sign-in directly instead of
                            // opening the account screen.
                            onSignInClick = { bridge.requestAuthentication("APPLE") },
                        )
                        IosUtilityScreen.DEVICES -> IosDeviceManagementScreen(
                            devices = bridge.registeredDevices,
                            isLoading = bridge.isDeviceManagementLoading,
                            status = bridge.deviceManagementStatus,
                            onBack = { utilityScreen = null },
                            onRefresh = bridge::requestDeviceManagement,
                            onRevoke = bridge::requestDeviceRevoke,
                        )
                        IosUtilityScreen.SETTINGS -> {
                            val cloudSyncSetupIntent = resolveCloudSyncSetupIntent(
                                isProUser = state.isProUser,
                                providers = bridge.accountState.providers,
                                hasGoogleDrivePermission = bridge.accountState.googleDriveAuthorized,
                                requiresGoogle = IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC,
                            )
                            // Model build allocates section/item lists; remember on its
                            // real inputs so unrelated state emissions (progress,
                            // sync ticks) skip it. Android SettingsScreen parity.
                            // readerString is composable, so the summary resolves
                            // outside remember; appLanguageTag keys it.
                            val languageSummary = sharedAppLanguageOption(state.appLanguageTag).let { option ->
                                readerString(option.labelKey, sharedAppLanguageLabel(state.appLanguageTag))
                            }
                            // Android parity (`SettingsScreen.androidSettingsItemValues`): the host owns
                            // the persisted defaults, so it supplies the row previews. The formatting is
                            // shared, keeping "Sepia", "12 of 24 tools", and the version identical on
                            // both platforms; iOS adds the current language, which Android does not show.
                            val baseSettingsItemValues = rememberSharedSettingsItemValues(
                                epubDefaults = state.readerDefaultSettings,
                                pdfDefaults = state.pdfReaderDefaultSettings,
                                toolbarPreferences = state.readerToolbarPreferences,
                                customFontCount = state.customFonts.count { !it.isDeleted },
                                appVersion = iosAppVersionName(),
                            )
                            val startupBehaviorValue = rememberStartupBehaviorValue(startupBehavior)
                            val settingsItemValues = remember(
                                baseSettingsItemValues,
                                languageSummary,
                                startupBehaviorValue,
                            ) {
                                baseSettingsItemValues +
                                    (SharedSettingsAction.LANGUAGE.name to languageSummary) +
                                    (SharedSettingsAction.STARTUP_BEHAVIOR.name to startupBehaviorValue)
                            }
                            val settingsModel = remember(
                                bridge.isDebugBuild,
                                bridge.accountState.uid,
                                state.isProUser,
                                cloudSyncSetupIntent,
                                state.isTabsEnabled,
                                state.isSyncEnabled,
                                state.isFolderSyncEnabled,
                                state.useStrictFileFilter,
                                state.usePdfFileNameAsDisplayName,
                                state.hideReaderAi,
                                state.appLanguageTag,
                                settingsItemValues,
                            ) {
                                sharedSettingsHubModel(
                                SharedSettingsHubInput(
                                    platform = SharedSettingsPlatform.IOS,
                                    isDebugBuild = bridge.isDebugBuild,
                                    isSignedIn = bridge.accountState.uid != null,
                                    isProUser = state.isProUser,
                                    accountAvailable = true,
                                    includeAccountAuthActions = true,
                                    // Library sync is exposed on the CloudKit
                                    // backend; Android benchmark inputs are
                                    // unchanged.
                                    syncAvailable = IosFeatureGating.SHOW_CLOUD_SYNC,
                                    cloudSyncSetupIntent = cloudSyncSetupIntent,
                                    // Drive folder mirror is not ported to CloudKit.
                                    folderSyncAvailable = IosFeatureGating.SHOW_FOLDER_SYNC,
                                    aiSettingsAvailable = true,
                                    ttsSettingsAvailable = true,
                                    bookCacheMaintenanceAvailable = true,
                                    reflowCacheMaintenanceAvailable = true,
                                    includeLanguage = true,
                                    includeScreenCaptureProtection = false,
                                    // The destructive clear action deletes Drive +
                                    // Firestore content, which is not this CloudKit
                                    // silo, so it stays hidden until a CloudKit
                                    // zone reset exists.
                                    includeCloudLocalDataClear = IosFeatureGating.SHOW_CLOUD_DATA_CLEAR,
                                    // Account deletion is always available on iOS
                                    // (Apple review requirement); sync rows above
                                    // use their own backend flags.
                                    includeAccountDeletion = true,
                                    includeDiagnosticLogExport = true,
                                    includeFpsOverlayToggle = bridge.isDebugBuild,
                                    fpsOverlayEnabled = fpsOverlayEnabled,
                                    includeHideReaderAi = true,
                                    // App Review 3.1.1: the Support project screen linked out to
                                    // GitHub Sponsors and Patreon for donations. Apple permits
                                    // external tip links, but this surface is withdrawn to keep
                                    // review unambiguous. Set to true to restore it.
                                    supportProjectAvailable = false,
                                    isTabsEnabled = state.isTabsEnabled,
                                    isSyncEnabled = state.isSyncEnabled,
                                    isFolderSyncEnabled = state.isFolderSyncEnabled,
                                    useStrictFileFilter = state.useStrictFileFilter,
                                    includePdfFileNameDisplayName = true,
                                    usePdfFileNameAsDisplayName = state.usePdfFileNameAsDisplayName,
                                    hideReaderAi = state.hideReaderAi,
                                    // Android parity: the row shows the translated language name as
                                    // its current value instead of overwriting the shared copy.
                                    itemValues = settingsItemValues,
                                )
                              )
                            }
                            val settingsPage = remember(settingsModel, settingsDestination) {
                                settingsModel.page(settingsDestination)
                            }
                             Scaffold(
                                 topBar = {
                                     SharedMobileTopAppBar(
                                         title = {
                                             // The title follows the page, so it fades through with it
                                             // (Android SettingsScreen parity): cutting to a new title
                                             // while the body slides made the bar look detached.
                                             AnimatedContent(
                                                 targetState = readerSharedText(settingsPage.title),
                                                 transitionSpec = { sharedFadeThrough() },
                                                 label = "settings-title"
                                             ) { title ->
                                                 Text(title)
                                             }
                                         },
                                         navigationIcon = {
                                             IconButton(onClick = ::navigateIosSettingsUp) {
                                                 Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = readerString("action_back", "Back"))
                                             }
                                         },
                                     )
                                 },
                                 contentWindowInsets = WindowInsets.navigationBars
                             ) { settingsPadding ->
                             SharedSettingsHub(
                                model = settingsModel,
                                query = settingsQuery,
                                onQueryChange = { settingsQuery = it },
                                modifier = Modifier.fillMaxSize(),
                                readerDefaultSettings = state.readerDefaultSettings,
                                onReaderDefaultSettingsChange = {
                                    state = state.reduce(AppAction.ReaderDefaultSettingsChanged(it))
                                },
                                pdfReaderDefaultSettings = state.pdfReaderDefaultSettings,
                                onPdfReaderDefaultSettingsChange = {
                                    state = state.reduce(AppAction.PdfReaderDefaultSettingsChanged(it))
                                },
                                ttsReplacementPreferences = state.readerTtsReplacementPreferences,
                                onTtsReplacementPreferencesChange = {
                                    state = state.reduce(AppAction.ReaderTtsReplacementPreferencesChanged(it))
                                },
                                readerToolbarPreferences = state.readerToolbarPreferences,
                                onReaderToolbarPreferencesChange = {
                                    state = state.reduce(AppAction.ReaderToolbarPreferencesChanged(it))
                                },
                                customFonts = state.customFonts,
                                customReaderThemes = state.customReaderThemes,
                                onCustomReaderThemesChange = {
                                    state = state.reduce(AppAction.CustomReaderThemesChanged(it))
                                },
                                destination = settingsDestination,
                                onDestinationChange = { settingsDestination = it },
                                onBack = { navigateIosSettingsUp() },
                                contentPadding = settingsPadding,
                                onAction = { action ->
                                    // Android parity (SettingsScreen.kt:385-398): FOLDER_SYNC
                                    // opens the cloud-folder selection surface and
                                    // nulls the legacy toggle mutation. Toggling
                                    // the local-indexing switch merely by opening
                                    // the dialog would diverge from Android.
                                    val portableMutation = if (action == SharedSettingsAction.FOLDER_SYNC) {
                                        null
                                    } else {
                                        planMobileSettingsMutation(
                                            action = action,
                                            state = MobileSettingsMutationState(
                                                tabsEnabled = state.isTabsEnabled,
                                                strictFileFilterEnabled = state.useStrictFileFilter,
                                                pdfFileNameAsDisplayName = state.usePdfFileNameAsDisplayName,
                                                folderSyncEnabled = state.isFolderSyncEnabled,
                                                hideReaderAi = state.hideReaderAi,
                                            ),
                                        )
                                    }
                                    when (portableMutation) {
                                        is MobileSettingsMutation.SetTabsEnabled -> {
                                            setMobileTabsEnabled(portableMutation.enabled)
                                        }
                                        is MobileSettingsMutation.ChangeStrictFileFilter -> {
                                            when (portableMutation.effect) {
                                                MobileStrictFileFilterEffect.DISABLE -> {
                                                    state = state.copy(useStrictFileFilter = false)
                                                }
                                                MobileStrictFileFilterEffect.CONFIRM_ENABLE -> {
                                                    showStrictFilterConfirmation = true
                                                }
                                            }
                                        }
                                        is MobileSettingsMutation.SetPdfFileNameAsDisplayName -> {
                                            state = state.copy(usePdfFileNameAsDisplayName = portableMutation.enabled)
                                        }
                                        is MobileSettingsMutation.SetFolderSyncEnabled -> {
                                            setFolderSyncEnabled(portableMutation.enabled)
                                        }
                                        is MobileSettingsMutation.SetHideReaderAi -> state = state.copy(hideReaderAi = portableMutation.hidden)
                                        null -> Unit
                                    }
                                    when (action) {
                                        SharedSettingsAction.APP_THEME -> showAppThemePanel = true
                                        SharedSettingsAction.LANGUAGE -> {
                                            languageReturnScreen = IosUtilityScreen.SETTINGS
                                            utilityScreen = IosUtilityScreen.LANGUAGE
                                        }
                                        SharedSettingsAction.CUSTOM_FONTS -> utilityScreen = IosUtilityScreen.FONTS
                                        SharedSettingsAction.SIGN_IN -> utilityScreen = IosUtilityScreen.ACCOUNT
                                        SharedSettingsAction.SIGN_OUT -> showSignOutConfirmation = true
                                        SharedSettingsAction.DELETE_ACCOUNT -> showDeleteAccountConfirmation = true
                                        SharedSettingsAction.CLOUD_SYNC -> {
                                            val enabled = !state.isSyncEnabled
                                            if (!enabled) {
                                                state = state.reduce(AppAction.SyncEnabledChanged(enabled))
                                            } else {
                                                when (cloudSyncSetupRoute(cloudSyncSetupIntent)) {
                                                    CloudSyncSetupRoute.TOGGLE_SYNC -> {
                                                        state = state.reduce(AppAction.SyncEnabledChanged(true))
                                                        requestCloudSyncIfEligible()
                                                    }
                                                    CloudSyncSetupRoute.OPEN_PRO -> {
                                                        pendingCloudSyncSetup = false
                                                        utilityScreen = IosUtilityScreen.PRO
                                                    }
                                                    CloudSyncSetupRoute.OPEN_ACCOUNT -> {
                                                        pendingCloudSyncSetup = true
                                                        utilityScreen = IosUtilityScreen.ACCOUNT
                                                    }
                                                    CloudSyncSetupRoute.AUTHORIZE_GOOGLE_DRIVE -> {
                                                        pendingCloudSyncSetup = true
                                                        showMessage(
                                                            stringResolver.string(
                                                                "account_authorize_google_drive",
                                                                "Authorize Google Drive to enable full library sync.",
                                                            )
                                                        )
                                                        bridge.requestAuthentication("GOOGLE")
                                                    }
                                                }
                                            }
                                        }
                                        SharedSettingsAction.HELP_FEEDBACK -> utilityScreen = IosUtilityScreen.FEEDBACK
                                        SharedSettingsAction.SUPPORT -> Unit // Removed for App Review 3.1.1; donations must use IAP.
                                        SharedSettingsAction.ABOUT -> utilityScreen = IosUtilityScreen.ABOUT
                                        SharedSettingsAction.AI_SETTINGS -> utilityScreen = IosUtilityScreen.AI_SETTINGS
                                        SharedSettingsAction.DEVICE_MANAGEMENT -> utilityScreen = IosUtilityScreen.DEVICES
                                        SharedSettingsAction.EXTERNAL_FILE_BEHAVIOR -> {
                                            showExternalFileBehaviorDialog = true
                                        }
                                        SharedSettingsAction.STARTUP_BEHAVIOR -> {
                                            showStartupBehaviorDialog = true
                                        }
                                        SharedSettingsAction.TTS_SETTINGS -> {
                                            showTtsSettings = true
                                        }
                                        SharedSettingsAction.CLEAR_REFLOW_CACHE -> {
                                            showClearReflowCacheConfirmation = true
                                        }
                                        SharedSettingsAction.CLEAR_BOOK_CACHE -> {
                                            showClearBookCacheConfirmation = true
                                        }
                                        SharedSettingsAction.TEXT_READER_DEFAULTS,
                                        SharedSettingsAction.PDF_READER_DEFAULTS,
                                        SharedSettingsAction.READER_TOOLBAR,
                                        SharedSettingsAction.TTS_REPLACEMENTS,
                                        SharedSettingsAction.LOCAL_OVERRIDE_NOTE,
                                        SharedSettingsAction.TABS_TOGGLE,
                                        SharedSettingsAction.STRICT_FILE_FILTER,
                                        SharedSettingsAction.PDF_FILENAME_DISPLAY_NAME,
                                        SharedSettingsAction.HIDE_READER_AI -> Unit
                                        SharedSettingsAction.FOLDER_SYNC -> openIosFolderSync()
                                        // Intentional platform differences (IosSettingsParity.kt): hidden by the
                                        // shared settings model (includeScreenCaptureProtection=false), so
                                        // unreachable — no error toast.
                                        SharedSettingsAction.SCREEN_CAPTURE_PROTECTION -> Unit
                                        SharedSettingsAction.CLEAR_CLOUD_LOCAL_DATA -> {
                                            showClearCloudLocalDataConfirmation = true
                                        }
                                        // DEBUG_ONLY per IosSettingsParity.kt: hidden unless debug Android,
                                        // so unreachable on iOS — no error toast.
                                        SharedSettingsAction.TEST_PANEL_DETECTION,
                                        SharedSettingsAction.TEST_SPEECH_BUBBLE_DETECTION,
                                        SharedSettingsAction.DEBUG_MARKETING_THEME -> Unit
                                        SharedSettingsAction.EXPORT_LOGS -> {
                                            if (!bridge.exportDiagnosticLogs()) {
                                                showMessage("Unable to export diagnostic logs")
                                            }
                                        }
                                        SharedSettingsAction.FPS_OVERLAY -> {
                                            val next = !fpsOverlayEnabled
                                            fpsOverlayEnabled = next
                                            IosDebugFpsStore.setEnabled(next)
                                        }
                                    }
                                },
                                reduceMotion = appReduceMotion,
                             )
                             }
                        }
                        IosUtilityScreen.FONTS -> {
                            val selectedCountLabel = readerString("items_selected_count", "%1\$d selected")
                            val fileCountLabel = readerString("file_count_one", "%1\$d file")
                            val fileCountLabelPlural = readerString("file_count_other", "%1\$d files")
                            val deleteSingleBodyLabel = readerString("desktop_delete_font_desc", "Delete %1\$s? Books using it will fall back to the default font.")
                            val deleteMultipleBodyLabel = readerString("dialog_delete_fonts_desc", "Delete %1\$d fonts? Books using them will fall back to the default font.")
                            SharedMobileFontsScreen(
                                fonts = state.customFonts,
                                appFontPreference = state.appFontPreference,
                                showGoogleFontsOption = true,
                                isLoading = false,
                                strings = SharedMobileFontsStrings(
                                    title = readerString("custom_fonts", "Custom fonts"),
                                    backDescription = readerString("action_back", "Back"),
                                    selectAllDescription = readerString("select_all", "Select all"),
                                    selectedCount = { count -> selectedCountLabel.replace("%1\$d", count.toString()) },
                                    clearSelectionDescription = readerString("clear_selection", "Clear selection"),
                                    deleteDescription = readerString("action_delete", "Delete"),
                                    googleFonts = readerString("google_fonts", "Google Fonts"),
                                    importFont = readerString("import_font", "Import font"),
                                    emptyTitle = readerString("no_custom_fonts", "No custom fonts"),
                                    emptyMessage = readerString("import_fonts_desc", "Import TTF, OTF, or WOFF2 files to use them in books."),
                                    selectFile = readerString("empty_select_file", "Select file"),
                                    browseGoogleFonts = readerString("action_browse_google_fonts", "Browse Google Fonts"),
                                    previewText = readerString("font_preview_text", "The quick brown fox jumps over the lazy dog"),
                                    previewError = readerString("font_preview_error", "Preview unavailable"),
                                    variableWeight = readerString("font_variable_weight", "Variable weight"),
                                    fileCount = { count ->
                                        (if (count == 1) fileCountLabel else fileCountLabelPlural).replace("%1\$d", count.toString())
                                    },
                                    deleteSingleTitle = readerString("dialog_delete_font", "Delete font?"),
                                    deleteMultipleTitle = readerString("dialog_delete_fonts", "Delete fonts?"),
                                    deleteSingleBody = { name -> deleteSingleBodyLabel.replace("%1\$s", name) },
                                    deleteMultipleBody = { count -> deleteMultipleBodyLabel.replace("%1\$d", count.toString()) },
                                    cancelAction = readerString("action_cancel", "Cancel"),
                                ),
                                onBackClick = { utilityScreen = null },
                                onImportFonts = onImportFonts,
                                onDeleteFonts = { fontIds ->
                                    val fontsToDelete = state.customFonts.filter { it.id in fontIds }
                                    fontsToDelete.forEach { font ->
                                        bridge.deleteImportedFont(font.path)
                                    }
                                    state = state.reduce(
                                        AppAction.CustomFontsChanged(state.customFonts.filterNot { it.id in fontIds })
                                    )
                                },
                                onAppFontPreferenceChange = {
                                    state = state.reduce(AppAction.AppFontPreferenceChanged(it))
                                },
                                fontFamilyForPreview = { font ->
                                    font?.path?.let { path ->
                                        runCatching {
                                            val family = FontFamily(
                                                Font(identity = "app-font-${font.id}", getData = {
                                                    NSData.dataWithContentsOfFile(path)?.toByteArray()
                                                        ?: error("font file unavailable: $path")
                                                })
                                            )
                                            family
                                        }.getOrNull()
                                    }
                                },
                                googleFontsSheet = { onDismiss ->
                                    val noMatchesLabel = readerString("google_fonts_no_matches", "No fonts match \"%1\$s\"")
                                    SharedGoogleFontsBottomSheet(
                                        onDismiss = onDismiss,
                                        existingFontNames = state.customFonts.filterNot { it.isDeleted }.map { it.displayName },
                                        getFullFontList = { googleFontNames },
                                        onDownloadFont = { fontName, onComplete ->
                                            downloadGoogleFont(fontName, onComplete)
                                        },
                                        labels = SharedGoogleFontsLabels(
                                            title = readerString("action_browse_google_fonts", "Browse Google Fonts"),
                                            searchPlaceholder = readerString("google_fonts_search_placeholder", "Search fonts"),
                                            popularChoices = readerString("google_fonts_popular_choices", "Popular choices"),
                                            noMatches = { query -> noMatchesLabel.replace("%1\$s", query) },
                                            alreadyDownloadedContentDescription = readerString(
                                                "content_desc_already_downloaded",
                                                "Already downloaded",
                                            ),
                                            downloadContentDescription = readerString("action_download", "Download"),
                                        ),
                                    )
                                },
                                platformBackHandler = { _, _ -> },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        IosUtilityScreen.AI_SETTINGS -> {
                            SharedAiSettingsScreen(
                            settings = effectiveReaderAiSettings,
                            maskedKeys = readerAiSettingsStore.maskedKeys(),
                            strings = SharedAiSettingsStrings(
                                // Cloud TTS ships on iOS now, so the full title applies.
                                title = if (IosFeatureGating.SHOW_CLOUD_TTS) {
                                    readerString("ai_settings_title", "AI and cloud TTS")
                                } else {
                                    readerString("ai_settings_title_no_cloud_tts", "AI settings")
                                },
                                backDescription = readerString("action_back", "Back"),
                                savedKeys = readerString("ai_settings_saved_keys", "Saved API keys"),
                                noKeySaved = readerString("ai_settings_no_key_saved", "No key saved"),
                                addOrReplaceKey = readerString("ai_settings_add_or_replace_key", "Add or replace a key"),
                                providerLabel = readerString("label_provider", "Provider"),
                                apiKeyLabel = readerString("label_api_key", "API key"),
                                saveKey = readerString("ai_settings_save_key", "Save key"),
                                useOneModel = readerString("ai_settings_use_one_model", "Use one model for all AI features"),
                                useOneModelDescription = readerString(
                                    "ai_settings_use_one_model_desc",
                                    "Use the same model for definitions, summaries, and recaps.",
                                ),
                                allFeatures = readerString("ai_settings_all_features", "All AI features"),
                                allFeaturesDescription = readerString("ai_settings_all_features_desc", "Choose the default text model."),
                                smartDictionary = readerString("ai_settings_smart_dictionary", "Smart dictionary"),
                                smartDictionaryDescription = readerString(
                                    "ai_settings_smart_dictionary_desc",
                                    "Define selected words and passages.",
                                ),
                                summaries = readerString("ai_settings_summaries", "Summaries"),
                                summariesDescription = readerString("ai_settings_summaries_desc", "Generate concise summaries."),
                                recaps = readerString("ai_settings_recaps", "Recaps"),
                                recapsDescription = readerString("ai_settings_recaps_desc", "Catch up from earlier reading context."),
                                cloudTts = readerString("credits_cloud_tts_title", "Cloud TTS"),
                                cloudTtsDescription = readerString(
                                    "ai_settings_cloud_tts_desc",
                                    "Natural reading aloud via the wallet when signed in, or your own Gemini/Fish key.",
                                ),
                                modelLabel = readerString("label_model", "Model"),
                                noModelSelected = readerString("ai_settings_no_model_selected", "No model selected"),
                                saveDialogDescription = readerString(
                                    "dialog_save_key_desc",
                                    "The key is stored securely in the iOS Keychain.",
                                ),
                                deleteDialogDescription = readerString(
                                    "dialog_delete_key_desc",
                                    "This removes the saved key from this device.",
                                ),
                                saveAction = readerString("action_save", "Save"),
                                deleteAction = readerString("action_delete", "Delete"),
                                cancelAction = readerString("action_cancel", "Cancel"),
                                providerLabels = mapOf("gemini" to "Gemini", "groq" to "Groq", "fish" to "Fish Audio"),
                                saveDialogTitle = { provider ->
                                    stringResolver.string("dialog_save_provider_key", "Save %1\$s key?", provider)
                                },
                                deleteDialogTitle = { provider ->
                                    stringResolver.string("dialog_delete_provider_key", "Delete %1\$s key?", provider)
                                },
                                deleteKeyDescription = { provider ->
                                    stringResolver.string("content_desc_delete_provider_key", "Delete saved %1\$s key", provider)
                                },
                                languageFilterLabel = readerString("tts_language_filter", "Language"),
                                favoritesLabel = readerString("tts_favorites", "Favorites"),
                                allLanguagesLabel = readerString("filter_all", "All"),
                                noFishVoicesFound = readerString(
                                    "ai_settings_no_fish_voices",
                                    "No Fish voices found. Save a Fish API key and create voices at fish.audio.",
                                ),
                                noFavoriteVoices = readerString(
                                    "tts_no_favorite_voices",
                                    "No favorite voices yet. Tap the star on any voice to add it here.",
                                ),
                                noVoicesForLanguage = { _ ->
                                    stringResolver.string("tts_no_voices_for_language", "No voices found for this language.")
                                },
                                addFavoriteDescription = readerString("tts_add_favorite", "Add to favorites"),
                                removeFavoriteDescription = readerString("tts_remove_favorite", "Remove from favorites"),
                                voicesSectionTitle = readerString("ai_settings_voices_title", "Read aloud voice"),
                                voicesSectionDescription = readerString(
                                    "ai_settings_voices_desc",
                                    "Pick the voice used for read aloud. The model above decides which engine speaks.",
                                ),
                                // Android appends "Key saved." after the provider label.
                                keySavedMessage = readerString("ai_settings_key_saved", "Key saved."),
                                backendStatusSignedIn = bridge.accountState.uid != null,
                                backendStatusHasToken = !bridge.accountState.authToken.isNullOrBlank(),
                                backendStatusHasWorkerUrl = IOS_READER_AI_WORKER_URL.isNotBlank(),
                            ),
                            onBackClick = { utilityScreen = null },
                            onSaveKey = { provider, key ->
                                // Report the real outcome: a keychain write that is
                                // rejected used to look identical to a successful
                                // save that then did not stick.
                                val result = readerAiSettingsStore.saveKey(provider, key)
                                if (result.isSaved) readerAiSettings = readerAiSettingsStore.load()
                                result
                            },
                            onDeleteKey = { provider ->
                                readerAiSettingsStore.deleteKey(provider)
                                readerAiSettings = readerAiSettingsStore.load()
                            },
                            onSettingsChange = { updated ->
                                readerAiSettings = updated.sanitized()
                                readerAiSettingsStore.save(readerAiSettings)
                            },
                            loadModels = { provider, apiKey ->
                                readerAiAdapter.fetchModels(provider, apiKey)
                            },
                            ttsModelOptions = iosGeminiTtsOptions,
                            cloudCacheSummary = readerCloudTts.state.cacheSummary,
                            onClearCloudTtsCache = readerCloudTts::clearCache,
                            showCloudTts = IosFeatureGating.SHOW_CLOUD_TTS,
                            fishVoices = iosReaderFishVoices,
                            fishVoicesLoading = iosReaderFishVoicesLoading,
                            favoriteFishVoiceIds = iosFavoriteCloudVoices,
                            onToggleFavoriteFishVoice = { referenceId ->
                                iosFavoriteCloudVoices =
                                    if (referenceId in iosFavoriteCloudVoices) {
                                        iosFavoriteCloudVoices - referenceId
                                    } else {
                                        iosFavoriteCloudVoices + referenceId
                                    }
                                iosSaveTtsFavoriteVoices(iosFavoriteCloudVoices)
                            },
                            fishLanguageSelection = iosCloudVoiceLanguage,
                            onFishLanguageSelectionChange = { selection ->
                                iosCloudVoiceLanguage = selection
                                iosSaveFishLanguageFilter(selection)
                            },
                            modifier = Modifier.fillMaxSize().statusBarsPadding(),
                        )
                        }
                        IosUtilityScreen.LANGUAGE -> IosUtilityPage(title = readerString("options_language", "Language"), onBack = { utilityScreen = languageReturnScreen }) {
                            // Android parity: the same search-filtered, radio-buttoned
                            // list as HomeScreen's LanguageSelectionDialog, with the
                            // localized labels resolving from the Android catalog.
                            SharedMobileLanguageSelectionList(
                                selectedTag = state.appLanguageTag,
                                onSelect = { tag ->
                                    state = state.copy(appLanguageTag = tag)
                                    utilityScreen = languageReturnScreen
                                },
                                modifier = Modifier.fillMaxSize().statusBarsPadding(),
                            )
                        }
                        IosUtilityScreen.FEEDBACK -> IosUtilityPage(title = readerString("feedback_title", "Feedback"), onBack = { utilityScreen = null }) {
                            SharedHelpFeedbackScreen(
                                onOpenGitHubIssues = {
                                    openSharedMobileExternalUrl("https://github.com/Aryan-Raj3112/episteme/issues")
                                },
                                onEmailSupport = {
                                    openSharedMobileExternalUrl("mailto:epistemereader@gmail.com?subject=Episteme%20iOS%20feedback")
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        IosUtilityScreen.ABOUT -> IosUtilityPage(title = readerString("about_title", "About"), onBack = { utilityScreen = null }) {
                            SharedAboutScreen(
                                versionName = iosAppVersionName(),
                                buildLabel = iosAppBuildLabel(),
                                subtitle = readerString("ios_reader_subtitle", "iOS reader"),
                                onOpenSource = {
                                    openSharedMobileExternalUrl("https://github.com/Aryan-Raj3112/episteme")
                                },
                                onOpenIssues = {
                                    openSharedMobileExternalUrl("https://github.com/Aryan-Raj3112/episteme/issues")
                                },
                                onOpenPrivacyPolicy = {
                                    openSharedMobileExternalUrl(IosLegalLinks.privacyPolicyUrl)
                                },
                                onOpenTerms = {
                                    openSharedMobileExternalUrl(IosLegalLinks.termsUrl)
                                },
                                onOpenLicenses = {
                                    openSharedMobileExternalUrl(IosLegalLinks.licensesUrl)
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        IosUtilityScreen.FOLDER_SYNC -> {
                            val folderOptions = projectCloudFolderSyncOptions(
                                localFolders = state.syncedFolders.map { it.toLocalBindingView() },
                                repositoryRoots = bridge.cloudFolderRootsState,
                                deviceBindings = bridge.cloudFolderBindingsState,
                                syncProgress = bridge.cloudFolderProgressState,
                            )
                            val folderUiState = CloudFolderSyncSettingsUiState(
                                selection = cloudFolderSelection,
                                folders = folderOptions,
                                conflicts = bridge.cloudFolderConflictsState,
                            ).normalized()
                            IosCloudFolderSyncScreen(
                                uiState = folderUiState,
                                isSyncEnabled = state.isSyncEnabled,
                                isProUser = state.isProUser,
                                isLoading = false,
                                onBack = { utilityScreen = null },
                                onSelectionChange = ::setIosCloudFolderSelection,
                                onConflictResolution = ::resolveIosCloudFolderConflict,
                                onBindLocalFolder = { prompt ->
                                    pendingFolderBindPrompt = prompt
                                    onImportFolder()
                                },
                                incomingPrompt = cloudFolderIncomingPrompt,
                                onIncomingChoice = ::recordIosIncomingCloudFolderChoice,
                                onDismissIncoming = ::dismissIosIncomingCloudFolderPrompt,
                                onRemoveFromDevice = ::removeIosCloudFolderFromDevice,
                                onDeleteEverywhere = ::deleteIosCloudFolderEverywhere,
                                onAddFolder = onImportFolder,
                                onSyncNow = {
                                    // An explicit pass: same entry point the
                                    // toggle and foreground pull use.
                                    bridge.requestCloudFolderSync("sync", null, true)
                                },
                            )
                        }
                    }
                }
            }
        }
        // Global read-aloud mini bar (Android `AppNavigation` overlay parity).
        // Shown when the user leaves the reader with an active local-TTS
        // session; tap returns to the book. Hidden on reader routes.
        val showReaderTtsMiniBar = shouldShowSharedReaderTtsMiniBar(
            readerTtsMiniBarState,
            isOnReaderRoute = activeReaderBook != null
        )
        if (showReaderTtsMiniBar && readerTtsMiniBarState != null) {
            val miniBarState = readerTtsMiniBarState!!
            val isOnMainRoute = activeReaderBook == null
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                SharedReaderTtsMiniBar(
                    state = miniBarState,
                    onOpenReader = {
                        state.rawLibraryBooks.firstOrNull { it.id == miniBarState.bookId }?.let { openLibraryBook(it) }
                    },
                    onTogglePlayPause = {
                        if (readerTtsEngine.state == SharedMobileEpubLocalTtsState.SPEAKING) readerTtsEngine.pause()
                        else readerTtsEngine.resume()
                    },
                    onPreviousChunk = { readerTtsEngine.skipPrevious() },
                    onNextChunk = { readerTtsEngine.skipNext() },
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = sharedReaderTtsMiniBarBottomPaddingDp(isOnMainRoute).dp)
                )
            }
        }
    }
    if (tagEditorBookIds.isNotEmpty()) {
        SharedMobileTagSheet(
            allTags = state.allTags,
            selectedBookIds = tagEditorBookIds,
            books = state.rawLibraryBooks,
            onCreateAndAssign = { name -> createTagForEditor(name) },
            onToggleTag = { tagId, assign -> toggleTagForEditor(tagId, assign) },
            onDeleteTag = { tagId -> deleteTagForEditor(tagId) },
            onDismiss = { tagEditorBookIds = emptySet() },
        )
    }
    annotationExportBook?.let { book ->
        SharedAnnotationExportFormatDialog(
            title = readerString("dialog_export_annotations_title", "Export annotations"),
            cancelLabel = readerString("action_cancel", "Cancel"),
            options = sharedAnnotationExportFormatOptions(
                markdownLabel = readerString("export_annotations_markdown", "Markdown"),
                markdownDescription = readerString("export_annotations_markdown_description", "Formatted document with headings and quotes"),
                textLabel = readerString("export_annotations_text", "Plain text"),
                textDescription = readerString("export_annotations_text_description", "Simple readable list of highlights and notes"),
                jsonLabel = readerString("export_annotations_json", "JSON"),
                jsonDescription = readerString("export_annotations_json_description", "Structured data for apps and backups"),
                csvLabel = readerString("export_annotations_csv", "CSV"),
                csvDescription = readerString("export_annotations_csv_description", "Spreadsheet-friendly table of annotations")
            ),
            onDismiss = { annotationExportBook = null },
            onExport = { format ->
                annotationExportBook = null
                if (!bridge.exportAnnotations(book, format)) {
                    showMessage(stringResolver.string("banner_no_annotations_to_export", "This book has no annotations to export"))
                }
            }
        )
    }
    if (showStartupBehaviorDialog) {
        IosStartupBehaviorDialog(
            currentBehavior = startupBehavior,
            onSelect = {
                startupBehavior = it
                saveIosStartupBehavior(it)
                showStartupBehaviorDialog = false
            },
            onDismiss = { showStartupBehaviorDialog = false },
        )
    }
    if (showExternalFileBehaviorDialog) {
        IosExternalFileBehaviorDialog(
            currentBehavior = state.externalFileBehavior,
            onSelect = {
                state = state.copy(externalFileBehavior = it)
                showExternalFileBehaviorDialog = false
            },
            onDismiss = { showExternalFileBehaviorDialog = false },
        )
    }
    pendingExternalClosePrompt?.let { book ->
        IosExternalFileSaveDialog(
            onConfirm = { keep, dontAskAgain ->
                if (dontAskAgain) {
                    state = state.copy(externalFileBehavior = if (keep) "KEEP" else "DELETE")
                }
                if (keep) {
                    bridge.consumeExternalOpen(activeExternalRequestId)
                    clearPendingIosExternalFileRemoval()
                    requestCloudSyncIfEligible()
                } else {
                    removeManagedExternalBook(book)
                    bridge.consumeExternalOpen(activeExternalRequestId)
                }
                activeExternalBookId = null
                activeExternalRequestId = null
                activeExternalBehavior = null
                pendingExternalClosePrompt = null
            },
        )
    }
    if (showStrictFilterConfirmation) {
        IosConfirmationDialog(
            title = readerString("dialog_strict_file_filter_title", "Enable Strict File Filter"),
            message = readerString(
                "dialog_strict_file_filter_desc",
                "If you enable this, some supported file types like AZW3, CB7, and FB2 might not show up depending on your file manager.\n\nAre you sure you want to enable this filter?",
            ),
            confirmLabel = readerString("action_enable", "Enable"),
            onConfirm = {
                state = state.copy(useStrictFileFilter = true)
                showStrictFilterConfirmation = false
            },
            onDismiss = { showStrictFilterConfirmation = false },
        )
    }
    if (showClearReflowCacheConfirmation) {
        IosConfirmationDialog(
            title = readerString("dialog_clear_reflow_cache", "Clear Reflow Cache"),
            message = readerString(
                "dialog_clear_reflow_cache_desc",
                "This removes every generated Text View (PDF reflow) book. Text Views are recreated the next time you open one.",
            ),
            confirmLabel = readerString("action_clear", "Clear"),
            onConfirm = {
                val reflowBooks = state.rawLibraryBooks.filter { it.id.endsWith("_reflow") }
                val reflowPaths = reflowBooks.mapNotNull { it.path }
                bridge.removeImportedFiles(reflowPaths)
                if (reflowBooks.isNotEmpty()) {
                    state = state.removeIosBooks(
                        bookIds = reflowBooks.map { it.id }.toSet(),
                        recordCloudDeletion = true,
                    )
                } else {
                    showMessage("No reflow cache found")
                }
                showClearReflowCacheConfirmation = false
            },
            onDismiss = { showClearReflowCacheConfirmation = false },
        )
    }
    if (showClearBookCacheConfirmation) {
        // Resolved outside `onConfirm`: `readerString` is @Composable, and the callback is not.
        val bookCacheClearedMessage = readerString("banner_book_cache_cleared", "Book cache cleared")
        IosConfirmationDialog(
            title = readerString("dialog_clear_book_cache", "Clear Book Cache"),
            message = readerString(
                "dialog_clear_book_cache_desc",
                "This will clear all processed pages in pagination mode. This helps fix layout issues but will require books to be re-processed next time you open them.",
            ),
            confirmLabel = readerString("action_clear", "Clear"),
            onConfirm = {
                clearIosBookCaches()
                showMessage(bookCacheClearedMessage)
                showClearBookCacheConfirmation = false
            },
            onDismiss = { showClearBookCacheConfirmation = false },
        )
    }
    if (showSignOutConfirmation) {
        IosConfirmationDialog(
            title = readerString("dialog_confirm_sign_out", "Confirm Sign Out"),
            message = readerString("dialog_confirm_sign_out_desc", "Are you sure you want to sign out?"),
            confirmLabel = readerString("drawer_sign_out", "Sign Out"),
            onConfirm = {
                showSignOutConfirmation = false
                bridge.requestSignOut()
            },
            onDismiss = { showSignOutConfirmation = false },
        )
    }
    if (showDeleteAccountConfirmation) {
        IosConfirmationDialog(
            title = readerString("dialog_delete_account", "Delete account?"),
            message = readerString(
                "dialog_delete_account_desc",
                "This permanently deletes your Episteme account, cloud books, shelves, fonts, and devices. Remaining credits are lost. App Store purchases are not refunded (refunds are handled by Apple). If you sign in again with the same Apple ID you can restore Pro with Restore Purchases. This cannot be undone.",
            ),
            confirmLabel = readerString("action_continue", "Continue"),
            onConfirm = {
                showDeleteAccountConfirmation = false
                showDeleteAccountFinalConfirmation = true
            },
            onDismiss = { showDeleteAccountConfirmation = false },
        )
    }
    if (showDeleteAccountFinalConfirmation) {
        IosConfirmationDialog(
            title = readerString("dialog_delete_account_final", "Delete your account?"),
            message = readerString(
                "dialog_delete_account_final_desc",
                "You will be asked to sign in with Apple again to confirm. Are you sure you want to delete your account?",
            ),
            confirmLabel = readerString("action_delete_account", "Delete account"),
            onConfirm = {
                showDeleteAccountFinalConfirmation = false
                // Drop back to home immediately; the native deletion pipeline
                // (Apple re-auth + worker release + cleanup) continues in the
                // background with a persistent banner until it completes and
                // replaces the banner with the result.
                settingsDestination = SharedSettingsDestination.ROOT
                utilityScreen = null
                selectMainPage(SharedMobileMainDestination.HOME)
                state = state.reduce(
                    AppAction.BannerShown(
                        BannerMessage(
                            message = "Deleting your account...",
                            isPersistent = true,
                        ),
                    ),
                )
                bridge.requestAccountDeletion()
            },
            onDismiss = { showDeleteAccountFinalConfirmation = false },
        )
    }
    if (showClearCloudLocalDataConfirmation) {
        IosConfirmationDialog(
            title = readerString("settings_clear_cloud_local_title", "Clear cloud and local data?"),
            message = readerString(
                "settings_clear_cloud_local_desc",
                "This permanently deletes your synced books, shelves, fonts, PDF sidecars, and matching local library files. Your account and purchases remain. This action cannot be undone.",
            ),
            confirmLabel = readerString("action_delete", "Delete"),
            onConfirm = {
                showClearCloudLocalDataConfirmation = false
                bridge.requestCloudLocalDataClear()
            },
            onDismiss = { showClearCloudLocalDataConfirmation = false },
        )
    }
    LaunchedEffect(state.bannerMessage) {
            val banner = state.bannerMessage ?: return@LaunchedEffect
            if (banner.isPersistent) return@LaunchedEffect
            delay(3_000L)
            state = state.reduce(AppAction.BannerDismissed)
        }
        state.bannerMessage?.let { banner ->
            IosAppTopBanner(
                bannerMessage = banner,
            )
        }
        // Android parity (SettingsScreen.kt:614-620, HomeScreen.kt:681-687):
        // blocking device-limit overlay. Remove = replace with this device
        // (MainViewModel.replaceDevice parity); the manual DEVICES screen stays
        // for routine management.
        if (shouldShowDeviceLimitOverlay(state.deviceLimitState)) {
            IosDeviceLimitReachedOverlay(
                devices = state.deviceLimitState.registeredDevices.ifEmpty { bridge.registeredDevices },
                isReplacing = state.isReplacingDevice || bridge.isDeviceManagementLoading,
                onRemoveDevice = { deviceId ->
                    state = state.copy(isReplacingDevice = true)
                    bridge.requestDeviceReplace(deviceId)
                },
            )
        }
        }
        // Debug-only global FPS meter: beneath the status bar, top-left,
        // above every destination. Sibling of Surface (not inside it) so it
        // never inherits screen-specific padding. Non-clickable; touches pass
        // through. Gated on the debug flag so release builds pay nothing.
        if (bridge.isDebugBuild && fpsOverlayEnabled) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopStart
            ) {
                IosDebugFpsGlobalOverlay(enabled = true)
            }
        }
    }
}

@Composable
private fun IosAppTopBanner(
    bannerMessage: BannerMessage,
) {
    AnimatedVisibility(
        visible = true,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = Modifier.fillMaxWidth()
    ) {
        // Android parity (SharedMobileTopBanner): keep the banner below the
        // status bar. Without this the message renders under the notch area
        // on library, custom fonts, and every other surface using this overlay.
        Box(
            Modifier.fillMaxWidth().statusBarsPadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Surface(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                color = if (bannerMessage.isError) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer
                },
                shape = MaterialTheme.shapes.medium,
                shadowElevation = 8.dp
            ) {
                Text(
                    text = readerBannerMessage(bannerMessage),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    color = if (bannerMessage.isError) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

private fun iosAppVersionName(): String =
    (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String)
        ?.takeIf(String::isNotBlank)
        ?: "Unknown version"

private fun iosAppBuildLabel(): String {
    val buildNumber = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleVersion") as? String)
        ?.takeIf(String::isNotBlank)
    return if (buildNumber == null) "Standard edition" else "Standard edition · Build $buildNumber"
}

/**
 * Startup behaviour chooser. The remembered reader session is never cleared here, so switching back
 * to "reopen the last book" resumes the previous book on the next launch.
 */
@Composable
private fun IosStartupBehaviorDialog(
    currentBehavior: MobileStartupBehavior,
    onSelect: (MobileStartupBehavior) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(
        Triple(
            MobileStartupBehavior.OPEN_LAST_READING,
            readerString("startup_behavior_open_last", "Reopen the last book"),
            readerString(
                "startup_behavior_open_last_desc",
                "The book you were reading opens automatically when the app starts",
            ),
        ),
        Triple(
            MobileStartupBehavior.HOME,
            readerString("startup_behavior_home", "Start at your library"),
            readerString(
                "startup_behavior_home_desc",
                "The app always opens on your library so you can pick what to read",
            ),
        ),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(readerString("startup_behavior_title", "On startup")) },
        text = {
            Column {
                options.forEach { (behavior, label, description) ->
                    // The whole row is the selectable target so VoiceOver announces "selected" for
                    // the current choice; the radio itself is decorative.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = currentBehavior == behavior,
                                role = Role.RadioButton,
                                onClick = { onSelect(behavior) },
                            )
                            .padding(vertical = 12.dp),
                    ) {
                        RadioButton(selected = currentBehavior == behavior, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(label)
                            Text(
                                description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(readerString("action_cancel", "Cancel"))
            }
        },
    )
}

@Composable
private fun IosExternalFileBehaviorDialog(
    currentBehavior: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val options = listOf(
        Triple(
            "ASK",
            readerString("external_file_behavior_ask", "Ask Every Time"),
            readerString("external_file_behavior_ask_desc", "After closing an externally opened file, ask whether to keep it in the library or remove it."),
        ),
        Triple(
            "KEEP",
            readerString("external_file_behavior_keep", "Always Keep"),
            readerString("external_file_behavior_keep_desc", "Externally opened files are copied into the library and kept after closing."),
        ),
        Triple(
            "DELETE",
            readerString("external_file_behavior_delete", "Always Remove"),
            readerString("external_file_behavior_delete_desc", "Externally opened files are copied for reading, then removed after closing."),
        ),
        Triple(
            "TEMPORARY",
            readerString("external_file_behavior_temporary", "Open Temporarily"),
            readerString("external_file_behavior_temporary_desc", "Open directly from the source app in a temporary reader. Back returns to that app without adding the file to the library."),
        ),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(readerString("options_external_file_behavior", "External File Behavior")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { (value, label, description) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(value) }
                            .padding(vertical = 12.dp),
                    ) {
                        RadioButton(selected = currentBehavior == value, onClick = null)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(label)
                            Text(
                                description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(readerString("action_cancel", "Cancel"))
            }
        },
    )
}

@Composable
private fun IosDeviceLimitReachedOverlay(
    devices: List<com.aryan.reader.shared.DeviceItem>,
    isReplacing: Boolean,
    onRemoveDevice: (String) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background.copy(alpha = 0.98f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = readerString("device_limit_reached", "Device Limit Reached"),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = readerString(
                    "device_limit_reached_desc",
                    "To use Episteme Pro on this device, please remove one of your existing registered devices.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(24.dp))
            if (isReplacing) {
                CircularProgressIndicator()
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(devices, key = { it.deviceId }) { device ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            tonalElevation = 2.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(device.deviceName, fontWeight = FontWeight.SemiBold)
                                    device.lastSeenEpochMillis?.let { lastSeen ->
                                        Text(
                                            readerString(
                                                "settings_device_management_last_seen",
                                                "Last seen %1\$s",
                                                formatSharedMobileDateTime(lastSeen),
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                TextButton(onClick = { onRemoveDevice(device.deviceId) }) {
                                    Text(readerString("action_remove", "Remove"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IosDeviceManagementScreen(
    devices: List<com.aryan.reader.shared.DeviceItem>,
    isLoading: Boolean,
    status: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onRevoke: (String) -> Unit,
) {
    var pendingRevoke by remember { mutableStateOf<com.aryan.reader.shared.DeviceItem?>(null) }
    LaunchedEffect(Unit) { onRefresh() }
    IosUtilityPage(title = readerString("settings_device_management_title", "Device management"), onBack = onBack) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                readerString("settings_device_management_title", "Device management"),
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                readerString(
                    "settings_device_management_desc",
                    "Review devices signed in to this account. Revoking a device stops it from participating in account sync.",
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(
                onClick = onRefresh,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(readerString("settings_device_management_refresh", "Refresh devices"))
            }
            status?.let {
                Text(
                    iosOperationStatusText(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (isLoading && devices.isEmpty()) {
                CircularProgressIndicator()
            } else if (devices.isEmpty()) {
                Text(readerString("settings_device_management_empty", "No active devices are registered for this account."))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(devices, key = { it.deviceId }) { device ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                            tonalElevation = 2.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(device.deviceName, fontWeight = FontWeight.SemiBold)
                                    device.lastSeenEpochMillis?.let { lastSeen ->
                                        Text(
                                            readerString(
                                                "settings_device_management_last_seen",
                                                "Last seen %1\$s",
                                                formatSharedMobileDateTime(lastSeen),
                                            ),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                TextButton(onClick = { pendingRevoke = device }) {
                                    Text(readerString("settings_device_management_revoke", "Revoke"))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    pendingRevoke?.let { device ->
        IosConfirmationDialog(
            title = readerString("settings_device_management_revoke_title", "Revoke device?"),
            message = readerString(
                "settings_device_management_revoke_desc",
                "%1\$s will no longer be allowed to participate in account sync.",
                device.deviceName,
            ),
            confirmLabel = readerString("settings_device_management_revoke", "Revoke"),
            onConfirm = {
                pendingRevoke = null
                onRevoke(device.deviceId)
            },
            onDismiss = { pendingRevoke = null },
        )
    }
}

@Composable
private fun iosOperationStatusText(status: String): String {
    val parts = status.split('|', limit = 2)
    return when (parts.firstOrNull()) {
        "device_empty" -> readerString(
            "settings_device_status_no_active",
            "No active devices are registered for this account.",
        )
        "device_active" -> readerString(
            "settings_device_status_cannot_revoke_active",
            "This device cannot be revoked while it is active.",
        )
        "device_revoked" -> readerString(
            "settings_device_status_revoked",
            "Device revoked.",
        )
        "device_revoke_failed" -> readerString(
            "settings_device_status_revoke_failed",
            "Unable to revoke the selected device.",
        )
        "device_unavailable" -> readerString(
            "settings_device_status_unavailable",
            "Device management is unavailable.",
        )
        "clear_confirmation_required" -> readerString(
            "settings_clear_cloud_local_confirmation_required",
            "Confirmation is required before clearing cloud and local data.",
        )
        "clear_authorization_required" -> readerString(
            "settings_clear_cloud_local_authorization_required",
            "Sign in and authorize Google Drive before clearing cloud and local data.",
        )
        "clear_in_progress" -> readerString(
            "settings_clear_cloud_local_in_progress",
            "Cloud sync is busy. Try clearing cloud and local data again shortly.",
        )
        "clear_unavailable" -> readerString(
            "settings_clear_cloud_local_unavailable",
            "Cloud and local data clearing is unavailable in this build.",
        )
        "clear_cleared" -> readerString(
            "settings_clear_cloud_local_success",
            "Cloud and local data cleared (removed %1\$d cloud file(s)).",
            parts.getOrNull(1)?.toIntOrNull() ?: 0,
        )
        "clear_local_cleanup_unavailable" -> readerString(
            "settings_clear_cloud_local_cleanup_missing",
            "Cloud data cleared, but local cleanup was not available.",
        )
        "clear_failed" -> readerString(
            "settings_clear_cloud_local_failed",
            "Unable to clear cloud and local data: %1\$s",
            parts.getOrNull(1).orEmpty(),
        )
        else -> readerLiteral(status)
    }
}

@Composable
private fun IosExternalFileSaveDialog(
    onConfirm: (keep: Boolean, dontAskAgain: Boolean) -> Unit,
) {
    var dontAskAgain by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
        ),
        title = { Text(readerString("external_file_prompt_title", "Save File?")) },
        text = {
            Column {
                Text(
                    readerString(
                        "external_file_prompt_desc",
                        "Do you want to save this external file in the app's library? If not, it will be removed.",
                    )
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { dontAskAgain = !dontAskAgain },
                ) {
                    Checkbox(
                        checked = dontAskAgain,
                        onCheckedChange = { dontAskAgain = it },
                    )
                    Text(readerString("external_file_dont_ask", "Don't ask again"))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(true, dontAskAgain) }) {
                Text(readerString("external_file_keep", "Keep in Library"))
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onConfirm(false, dontAskAgain) },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(readerString("external_file_delete", "Remove"))
            }
        },
    )
}

@Composable
private fun IosConfirmationDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirmLabel) } },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(readerString("action_cancel", "Cancel"))
            }
        },
    )
}

@Composable
private fun IosAccountScreen(
    account: IosAccountState,
    onBack: () -> Unit,
    onAuthenticate: (String) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
) {
    IosUtilityPage(title = readerString("account_title", "Episteme Account"), onBack = onBack) {
        Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
            Text(readerString("account_title", "Episteme Account"))
            Text(
                account.displayName ?: account.email ?: if (account.uid == null) {
                    readerString("unified_library_signed_out", "Not signed in")
                } else {
                    readerString("desktop_signed_in", "Signed in")
                },
                modifier = Modifier.padding(vertical = 12.dp),
            )
            TextButton(onClick = { onAuthenticate("APPLE") }) {
                Text(
                    when {
                        AccountAuthProvider.APPLE in account.providers ->
                            readerString("account_apple_linked", "Apple linked")
                        account.uid != null ->
                            readerString("account_link_apple", "Link Apple sign-in")
                        else -> readerString("account_continue_apple", "Continue with Apple")
                    }
                )
            }
            // Intentional temporary iOS scope: no Google identity is offered
            // here at all (auth/linking logic kept for later); Apple remains
            // the only way in. Nothing on iOS needs a Google account any
            // more: library and folder sync both run on CloudKit.
            // To restore full Google sign-in: remove this `if` gate.
            if (IosFeatureGating.SHOW_GOOGLE_SIGN_IN) {
                TextButton(onClick = { onAuthenticate("GOOGLE") }) {
                    Text(
                        when {
                            AccountAuthProvider.GOOGLE in account.providers ->
                                readerString("account_google_linked", "Google linked")
                            account.uid != null ->
                                readerString("account_link_google", "Link Google sign-in")
                            else -> readerString("drawer_sign_in", "Continue with Google")
                        }
                    )
                }
            }
            // Intentional temporary iOS scope: linking copy only makes sense
            // with a second provider visible, so it is hidden with Google.
            if (IosFeatureGating.SHOW_GOOGLE_SIGN_IN && account.uid != null &&
                AccountAuthProvider.GOOGLE !in account.providers
            ) {
                Text(
                    readerString(
                        "account_linking_desc",
                        "Linking adds another way to sign in to this Episteme account. It does not create or purchase a separate account.",
                    ),
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }

            // Sync status copy follows the active backend: the CloudKit path never
            // mentions Google, the Drive path keeps the benchmark strings.
            if (IosFeatureGating.SHOW_CLOUD_SYNC) {
                Text(
                    when {
                        !IosFeatureGating.REQUIRES_GOOGLE_DRIVE_FOR_SYNC && account.uid != null ->
                            readerString(
                                "account_icloud_sync_available",
                                "iCloud sync is available.",
                            )
                        account.canSync -> readerString(
                            "account_google_drive_sync_available",
                            "Google Drive sync is available.",
                        )
                        AccountAuthProvider.GOOGLE in account.providers ->
                            readerString(
                                "account_authorize_google_drive",
                                "Authorize Google Drive to enable full library sync.",
                            )
                        else ->
                            readerString(
                                "account_google_required_for_sync",
                                "Sync requires Google. Apple-only accounts can use Pro and credits but cannot sync.",
                            )
                    },
                    modifier = Modifier.padding(vertical = 12.dp),
                )
            }
            if (account.uid != null) {
                TextButton(onClick = onSignOut) {
                    Text(readerString("drawer_sign_out", "Sign out"))
                }
                TextButton(
                    onClick = onDeleteAccount,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(readerString("action_delete_account", "Delete account"))
                }
            }
            account.status?.let {
                Text(readerLiteral(it), modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun IosLocalStoreKitScreen(
    store: IosLocalStoreKitState,
    account: IosAccountState,
    onBack: () -> Unit,
    onPurchase: (String) -> Unit,
    onRestore: () -> Unit,
    onSignInClick: () -> Unit,
) {
    var showExistingPurchaseDialog by remember { mutableStateOf(false) }
    var showSignInRequiredDialog by remember { mutableStateOf(false) }
    if (showExistingPurchaseDialog) {
        IosConfirmationDialog(
            title = readerString("existing_purchase_found", "Existing Purchase Found"),
            message = readerString(
                "dialog_existing_purchase_desc",
                "This device already has a Pro purchase, but it's linked to a different account. Please sign in to the account that was used for the original purchase to restore your Pro features.",
            ),
            confirmLabel = readerString("action_ok", "OK"),
            onConfirm = { showExistingPurchaseDialog = false },
            onDismiss = { showExistingPurchaseDialog = false },
        )
    }
    if (showSignInRequiredDialog) {
        IosConfirmationDialog(
            title = readerString("sign_in_required", "Sign in Required"),
            message = readerString(
                // Intentional temporary iOS scope: Apple-only copy. The shared
                // `dialog_sign_in_required_desc` key resolves to Google copy.
                "dialog_sign_in_required_apple_desc",
                "Please sign in with Apple to purchase Pro and unlock all premium features.",
            ),
            // Same Apple-only key/copy as the drawer sign-in button: the
            // shared `drawer_sign_in` key resolves to Google copy.
            confirmLabel = readerString("account_sign_in", "Sign in with Apple"),
            onConfirm = {
                showSignInRequiredDialog = false
                onSignInClick()
            },
            onDismiss = { showSignInRequiredDialog = false },
        )
    }
    // Android parity (`ProScreen`): pill TabRow + pager, empty top-bar title,
    // Pro tab first. The credits tab/card is kept but gated (see
    // IosFeatureGating): for now only the Pro purchase remains visible.
    // `onRestore` drives both the visible Restore Purchases button below and
    // the automatic reconciliation on foreground/auth change.
    // Intentional temporary iOS scope: empty title matches Android's
    // `TopAppBar(title = { })`.
    IosUtilityPage(title = "", onBack = onBack) {
        // Android parity (`ProScreen`): Pro tab + Wallet tab.
        val tabCount = 2
        val pagerState = rememberPagerState(initialPage = 0) { tabCount }
        var selectedTabIndex by remember { mutableStateOf(0) }
        val scope = rememberCoroutineScope()
        LaunchedEffect(pagerState.currentPage) {
            selectedTabIndex = pagerState.currentPage
        }
        LaunchedEffect(selectedTabIndex, tabCount) {
            scope.launch {
                pagerState.animateScrollToPage(selectedTabIndex.coerceAtMost(tabCount - 1))
            }
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(16.dp))
            // Pro + Wallet tabs (Android `ProScreen` parity).
            if (tabCount > 1) {
            TabRow(
                selectedTabIndex = selectedTabIndex,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.extraLarge)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                indicator = {},
                divider = {},
            ) {
                Tab(
                    selected = selectedTabIndex == 0,
                    onClick = { selectedTabIndex = 0 },
                    modifier = Modifier
                        .height(56.dp)
                        .clip(CircleShape)
                        .background(
                            if (selectedTabIndex == 0) MaterialTheme.colorScheme.surface else Color.Transparent,
                        )
                        .border(
                            width = if (selectedTabIndex == 0) 2.dp else 0.dp,
                            color = if (selectedTabIndex == 0) MaterialTheme.colorScheme.primary else Color.Transparent,
                            shape = CircleShape,
                        ),
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (selectedTabIndex == 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                readerString("drawer_pro_unlocked", "Episteme Pro"),
                                color = if (selectedTabIndex == 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    },
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Intentional temporary iOS scope: credits tab hidden with
                // Wallet tab (Android `ProScreen` parity).
                if (IosFeatureGating.SHOW_WALLET_TOPUP) {
                    Tab(
                        selected = selectedTabIndex == 1,
                        onClick = { selectedTabIndex = 1 },
                        modifier = Modifier
                            .height(56.dp)
                            .clip(CircleShape)
                            .background(
                                if (selectedTabIndex == 1) MaterialTheme.colorScheme.surface else Color.Transparent,
                            )
                            .border(
                                width = if (selectedTabIndex == 1) 2.dp else 0.dp,
                                color = if (selectedTabIndex == 1) MaterialTheme.colorScheme.primary else Color.Transparent,
                                shape = CircleShape,
                            ),
                        text = {
                            Text(
                                readerString("credits_tab", "Wallet"),
                                color = if (selectedTabIndex == 1) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = FontWeight.SemiBold,
                            )
                        },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                userScrollEnabled = tabCount > 1,
            ) { page ->
                when (page) {
                    0 -> IosProTierCard(
                        store = store,
                        isSignedIn = account.uid != null,
                        onBuyPro = { onPurchase(IosStoreKitProductIds.PRO_LIFETIME) },
                        onShowExistingPurchaseDialog = { showExistingPurchaseDialog = true },
                        onSignInRequiredClick = { showSignInRequiredDialog = true },
                    )
                    // Wallet tab (Android `ProScreen` parity).
                    1 -> if (IosFeatureGating.SHOW_WALLET_TOPUP) {
                        IosWalletTierCard(
                            store = store,
                            isSignedIn = account.uid != null,
                            onBuyCredits = onPurchase,
                            onSignInRequiredClick = { showSignInRequiredDialog = true },
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            // Explicit restore for lifetime Pro (App Store convention) next to
            // the automatic reconciliation on foreground/auth change. Signed-out
            // users are routed to Apple sign-in first.
            TextButton(
                onClick = {
                    if (account.uid != null) {
                        onRestore()
                    } else {
                        showSignInRequiredDialog = true
                    }
                },
            ) {
                Text(readerString("action_restore_purchases", "Restore Purchases"))
            }
            store.status?.let {
                Text(readerLiteral(it), modifier = Modifier.padding(vertical = 8.dp))
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

/**
 * Android parity (`ProScreen.ProTierCard`): crown header, strikethrough
 * anchor price, one-time/lifetime pill, feature list, gated CTA, footer.
 * The crown drawable has no iOS counterpart; a tinted star carries the same
 * visual role. Feature icons map Android drawables to Material icons
 * (sync -> Sync, summarize -> Ai, dictionary -> Book, priority/chat -> Feedback).
 */
@Composable
private fun IosProTierCard(
    store: IosLocalStoreKitState,
    isSignedIn: Boolean,
    onBuyPro: () -> Unit,
    onShowExistingPurchaseDialog: () -> Unit,
    onSignInRequiredClick: () -> Unit,
) {
    val showConflict = !store.proUnlocked && store.hasAccountConflict
    Card(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    readerString("drawer_pro_unlocked", "Episteme Pro"),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (!store.proUnlocked) {
                val price = store.proPrice
                if (price != null) {
                    Text(
                        text = buildAnnotatedString {
                            store.proOriginalPrice?.let { original ->
                                withStyle(style = SpanStyle(textDecoration = TextDecoration.LineThrough)) {
                                    append(original)
                                }
                                append(" ")
                            }
                            append(readerString("pro_sale_off", "50% OFF"))
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = price,
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 48.sp),
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Text(
                        readerString("loading_price", "Loading price…"),
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = 32.sp),
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        readerString("one_time_payment", "One-time payment"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = MaterialTheme.shapes.extraSmall,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            readerString("lifetime_access", "Lifetime Access"),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                Text(
                    readerString("pro_includes", "Features:"),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                // Android parity (`ProScreen`): Cloud Sync ships in the
                // feature list now that the offerings match. iOS syncs via
                // iCloud (CloudKit backend); copy stays close to Android's.
                IosProFeatureItem(
                    icon = Icons.Default.Sync,
                    title = readerString("feature_cloud_sync", "Cloud Sync Across Devices"),
                    description = readerString(
                        "feature_cloud_sync_desc",
                        "Keep your library and reading progress synced across your Apple devices via iCloud.",
                    ),
                )
                IosProFeatureItem(
                    icon = Icons.Default.Ai,
                    title = readerString("feature_summarize", "Summarization"),
                    description = readerString(
                        "feature_summarize_desc",
                        "Get 10 free summaries of chapters or pages per day",
                    ),
                )
                IosProFeatureItem(
                    icon = Icons.Default.Book,
                    title = readerString("feature_smart_dict", "Smart Dictionary"),
                    description = readerString(
                        "feature_smart_dict_desc",
                        "Search phrases and even paragraphs, not just single words",
                    ),
                )
                IosProFeatureItem(
                    icon = Icons.Default.Feedback,
                    title = readerString("feature_priority", "Priority Feature Requests"),
                    description = readerString(
                        "feature_priority_desc",
                        "Your suggestions get prioritized",
                    ),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            if (store.proUnlocked) {
                // Android parity: fixed 48.dp banner (was wrap-content Surface).
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                            MaterialTheme.shapes.medium,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        readerString("pro_unlocked", "Pro Features Unlocked!"),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            } else {
                when {
                    !isSignedIn -> {
                        Button(
                            onClick = onSignInRequiredClick,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = MaterialTheme.shapes.medium,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text(
                                readerString("sign_in_required", "Sign in Required"),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    store.isVerifying -> {
                        Button(
                            onClick = {},
                            enabled = false,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.size(ButtonDefaults.IconSpacing))
                            Text(readerString("verifying_purchase", "Verifying purchase…"))
                        }
                    }
                    store.proPrice != null -> {
                        Button(
                            onClick = onBuyPro,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = MaterialTheme.shapes.medium,
                            enabled = store.available,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.size(ButtonDefaults.IconSpacing))
                            Text(
                                readerString("get_lifetime_access", "Get Lifetime Access"),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    !store.available -> {
                        Box(modifier = Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    else -> {
                        Text(
                            readerString(
                                "upgrade_unavailable",
                                "Upgrade currently unavailable. Please check your internet and try again.",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.height(48.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                when {
                    !isSignedIn -> {
                        Text(
                            readerString(
                                // Intentional temporary iOS scope: Apple-only copy. The shared
                                // `storekit_sign_in_before_purchase` key resolves to Apple-or-Google copy.
                                "storekit_sign_in_before_purchase_apple",
                                "Sign in with Apple before purchasing or restoring.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    store.isVerifying -> {
                        Text(
                            readerString(
                                "verifying_purchase_desc",
                                "This may take a few moments. Your Pro status will be updated automatically.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                    showConflict -> {
                        TextButton(onClick = onShowExistingPurchaseDialog) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.size(ButtonDefaults.IconSpacing))
                            Text(readerString("existing_purchase_found", "Existing Purchase Found"))
                        }
                    }
                    else -> {
                        Text(
                            readerString(
                                "storekit_purchase_legal",
                                "By purchasing, you agree to the Terms of Service and Privacy Policy.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IosProFeatureItem(
    title: String,
    description: String,
    // Android parity (`ProScreen.FeatureListItem`): per-feature icon instead
    // of a shared check. Defaults to Check for existing call sites.
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Default.Check,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(text = title, style = MaterialTheme.typography.bodyLarge)
    }
    Text(
        description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 36.dp, bottom = 8.dp),
    )
}

/**
 * Android parity (`ProScreen.CreditTierCard`): USD wallet balance, per-product
 * top-up cards with App Store names/descriptions, estimated cost breakdown.
 */
@Composable
private fun IosWalletTierCard(
    store: IosLocalStoreKitState,
    isSignedIn: Boolean,
    onBuyCredits: (String) -> Unit,
    onSignInRequiredClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                readerString("credits_title", "Wallet"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = com.aryan.reader.shared.formatMicrosUsd(store.walletMicros),
                style = MaterialTheme.typography.displaySmall.copy(fontSize = 48.sp),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                readerString("credits_available", "Balance Available"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(24.dp))
            if (store.isVerifying) {
                CircularProgressIndicator(modifier = Modifier.padding(16.dp))
                Text(
                    readerString("verifying_purchase", "Verifying purchase…"),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else if (store.topupPrices.isEmpty()) {
                Text(
                    readerString("loading_price", "Loading price…"),
                    modifier = Modifier.padding(16.dp),
                )
            } else {
                listOf(
                    IosStoreKitProductIds.TOPUP_1,
                    IosStoreKitProductIds.TOPUP_5,
                    IosStoreKitProductIds.TOPUP_10,
                    IosStoreKitProductIds.TOPUP_20,
                ).filter { store.topupPrices.containsKey(it) }.forEach { productId ->
                    OutlinedCard(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    store.topupNames[productId] ?: productId,
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                store.topupDescriptions[productId]?.takeIf { it.isNotBlank() }?.let { desc ->
                                    Text(
                                        desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    if (isSignedIn) onBuyCredits(productId) else onSignInRequiredClick()
                                },
                                modifier = Modifier.wrapContentWidth(),
                            ) {
                                Text(store.topupPrices[productId].orEmpty())
                            }
                        }
                    }
                }
            }
            if (!isSignedIn) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    readerString(
                        "sign_in_to_purchase_credits",
                        "Please sign in to your Episteme account to top up.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )
            }
            Spacer(modifier = Modifier.height(32.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                readerString("credits_estimated_cost_breakdown", "Estimated Cost Breakdown"),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Start),
            )
            Spacer(modifier = Modifier.height(16.dp))
            IosCostBreakdownItem(
                icon = Icons.Default.Cloud,
                title = readerString("credits_cloud_tts_title", "Cloud TTS"),
                description = readerString(
                    "credits_cloud_tts_desc",
                    "Cost: ~$0.04 per minute of audio generated.",
                ),
            )
            IosCostBreakdownItem(
                icon = Icons.Default.Info,
                title = readerString("credits_ai_summaries_title", "AI Summaries & Recap"),
                description = readerString(
                    "credits_ai_summaries_desc",
                    "Cost: up to $0.05 per request based on chapter length.\nPro Users get 10 free summaries daily.",
                ),
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun IosCostBreakdownItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp).padding(top = 2.dp),
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    val result = ByteArray(size)
    result.usePinned { pinned ->
        memcpy(pinned.addressOf(0), bytes, length)
    }
    return result
}

@Composable
internal fun IosUtilityPage(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        SharedMobileTopAppBar(
            title = { Text(title) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = readerString("action_back", "Back"))
                }
            },
        )
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
        ) {
            content()
        }
    }
}

private fun SharedReaderScreenState.toggleBookSelection(bookId: String): SharedReaderScreenState {
    val nextSelection = if (bookId in selectedBookIds) {
        selectedBookIds - bookId
    } else {
        selectedBookIds + bookId
    }
    return copy(selectedBookIds = nextSelection)
}

private fun SharedReaderScreenState.toggleHomePinned(bookId: String): SharedReaderScreenState {
    val nextPinned = if (bookId in pinnedHomeBookIds) {
        pinnedHomeBookIds - bookId
    } else {
        pinnedHomeBookIds + bookId
    }
    return copy(pinnedHomeBookIds = nextPinned)
}

private fun SharedReaderScreenState.toggleLibraryPinned(bookId: String): SharedReaderScreenState {
    val nextPinned = if (bookId in pinnedLibraryBookIds) {
        pinnedLibraryBookIds - bookId
    } else {
        pinnedLibraryBookIds + bookId
    }
    return copy(pinnedLibraryBookIds = nextPinned)
}

private fun SharedReaderScreenState.closeTab(bookId: String): SharedReaderScreenState {
    // Home and the library rows close a tab by id alone, so the set is resolved from the
    // library row: a book belongs to exactly one reader.
    val kind = rawLibraryBooks.firstOrNull { it.id == bookId }?.readerTabKind()
        ?: ReaderTabKind.FIXED_LAYOUT
    return withMobileBookClosed(kind, bookId)
}

private fun SharedReaderScreenState.withIosImportsFolder(importedBooks: List<BookItem>): SharedReaderScreenState {
    val sourceNames = importedBooks.mapNotNullTo(mutableSetOf()) {
        it.sourceFolder?.takeUnless { source -> source == "iOS import" }
    }
    val folderIds = sourceNames.associateWith { name -> "ios_folder_${name.normalizedId()}" }
    val folders = sourceNames.map { sourceName ->
        val books = sortBooks(rawLibraryBooks.filter { it.sourceFolder == sourceName }, sortOrder)
        Shelf(
            id = folderIds.getValue(sourceName),
            name = sourceName,
            type = ShelfType.FOLDER,
            books = books,
            directBooks = books,
        )
    }
    return copy(shelves = shelves.filterNot { it.id in folderIds.values } + folders)
}

private fun SharedReaderScreenState.withoutLegacyIosImportsFolder(): SharedReaderScreenState {
    fun BookItem.migrated() = if (sourceFolder == "iOS import") copy(sourceFolder = null) else this
    val migratedRaw = rawLibraryBooks.map { it.migrated() }
    val legacyIds = shelves
        .filter { it.type == ShelfType.FOLDER && (it.name == "iOS Imports" || it.name == "iOS import") }
        .mapTo(mutableSetOf()) { it.id }
    return copy(
        rawLibraryBooks = migratedRaw,
        libraryBooks = libraryBooks.map { it.migrated() },
        recentBooks = recentBooks.map { it.migrated() },
        openTabs = openTabs.map { it.migrated() },
        shelves = shelves.filterNot { it.id in legacyIds },
        syncedFolders = syncedFolders.filterNot {
            it.name == "iOS import" || it.name == "iOS Imports" || it.uriString == "iOS import"
        },
    )
}

private fun SharedReaderScreenState.createIosShelf(
    name: String,
    bookIds: Set<String>
): SharedReaderScreenState {
    val trimmedName = name.trim()
    if (trimmedName.isBlank()) return this
    val id = "ios_shelf_${currentTimestamp()}"
    val books = rawLibraryBooks.filter { it.id in bookIds }
    val addedAt = currentTimestamp()
    // New shelves are built straight into state, so they must already carry the active sort order.
    val sortedBooks = sortBooks(books, sortOrder)
    return copy(
        shelves = shelves + Shelf(
            id = id,
            name = trimmedName,
            type = ShelfType.MANUAL,
            books = sortedBooks,
            directBooks = sortedBooks,
            directBookAddedAt = books.associate { it.id to addedAt },
        ),
        selectedBookIds = emptySet(),
        bannerMessage = BannerMessage("Created shelf \"$trimmedName\"")
    )
}

private fun SharedReaderScreenState.removeIosBooks(
    bookIds: Set<String>,
    recordCloudDeletion: Boolean = false,
): SharedReaderScreenState {
    if (bookIds.isEmpty()) return this
    val deletedAt = currentTimestamp()
    val newTombstones = if (recordCloudDeletion) {
        val deletedBooks = rawLibraryBooks.filter { book ->
            book.id in bookIds &&
                book.sourceFolder == null &&
                book.path?.startsWith("opds-pse://") != true &&
                SharedFileCapabilities.capabilityFor(book.type)?.syncEligible == true &&
                !SharedFileCapabilities.isManualOnlyReaderFileName(book.displayName)
        }
        mergeCloudBookTombstones(
            cloudBookTombstones + deletedBooks.map { book ->
                CloudBookTombstone(
                    bookId = book.id,
                    type = book.type.name,
                    deletedAt = deletedAt,
                )
            }
        )
    } else {
        cloudBookTombstones
    }
    fun List<BookItem>.withoutRemoved() = filterNot { it.id in bookIds }
    val remainingRawBooks = rawLibraryBooks.withoutRemoved()
    val remainingActiveTabBookId = activeTabBookId?.takeUnless { it in bookIds }
    // Android parity: a deleted open book falls back to the active tab
    // instead of leaving the reader selection on a missing file. The open
    // reader itself is synced by the deletion effect below.
    val nextSelectedBook: BookItem? = if (selectedBookId in bookIds) {
        remainingActiveTabBookId?.let { nextId ->
            remainingRawBooks.firstOrNull { it.id == nextId }
        }
    } else {
        selectedBookId?.let { currentId ->
            remainingRawBooks.firstOrNull { it.id == currentId }
        }
    }
    // Session-only (temporary/external) selections are not in the raw
    // library; keep them unless that exact session was removed.
    val keepExternalSelection = selectedBookId !in bookIds &&
        selectedBookId != null &&
        nextSelectedBook == null &&
        rawLibraryBooks.none { it.id == selectedBookId }
    return copy(
        rawLibraryBooks = remainingRawBooks,
        libraryBooks = libraryBooks.withoutRemoved(),
        recentBooks = recentBooks.withoutRemoved(),
        openTabs = openTabs.withoutRemoved(),
        openTabIds = openTabIds.filterNot { it in bookIds },
        activeTabBookId = remainingActiveTabBookId,
        selectedBookId = if (keepExternalSelection) selectedBookId else nextSelectedBook?.id,
        selectedUriString = if (keepExternalSelection) selectedUriString else nextSelectedBook?.path,
        selectedFileType = if (keepExternalSelection) selectedFileType else nextSelectedBook?.type,
        pinnedHomeBookIds = pinnedHomeBookIds - bookIds,
        pinnedLibraryBookIds = pinnedLibraryBookIds - bookIds,
        cloudBookTombstones = newTombstones,
        selectedBookIds = emptySet(),
        shelves = shelves.map { shelf ->
            shelf.copy(
                books = shelf.books.withoutRemoved(),
                directBooks = shelf.directBooks.withoutRemoved()
            )
        },
        bannerMessage = BannerMessage("Removed ${bookIds.size} book(s) from library")
    )
}

private fun SharedReaderScreenState.withMessage(message: String): SharedReaderScreenState {
    return reduce(AppAction.BannerShown(BannerMessage(message)))
}

private fun BookItem.withIosPdfReaderProgress(
    state: SharedPdfReaderState,
    spreadSettings: com.aryan.reader.shared.reader.ReaderSettings,
): BookItem {
    return withPdfReadingProgress(
        pageIndex = state.pageIndex,
        progressPercentage = state.progressPercent(spreadSettings),
    )
}

private fun SharedReaderScreenState.withUpdatedIosBook(book: BookItem): SharedReaderScreenState {
    fun List<BookItem>.updated(): List<BookItem> {
        return map { item -> if (item.id == book.id) book else item }
    }
    return copy(
        rawLibraryBooks = rawLibraryBooks.updated(),
        recentBooks = recentBooks.updated(),
        libraryBooks = libraryBooks.updated(),
        shelves = shelves.map { shelf ->
            shelf.copy(
                books = shelf.books.updated(),
                directBooks = shelf.directBooks.updated(),
            )
        },
        allTags = (allTags + book.tags).distinctBy { it.id }.sortedWith(compareByNatural { it.name }),
    )
}

private fun SharedReaderScreenState.withUpdatedIosMetadata(edited: BookItem): SharedReaderScreenState {
    val current = rawLibraryBooks.firstOrNull { it.id == edited.id } ?: return this
    return withUpdatedIosBook(current.withUserEditedMetadata(edited))
}

private fun persistIosEpubMetadataEdit(current: BookItem, edited: BookItem): Result<BookItem> = runCatching {
    val updated = current.withUserEditedMetadata(edited)
    if (current.type != FileType.EPUB || updated === current) return@runCatching updated
    // A linked-folder book is the user's own file, not an app-owned import.
    // Rewriting the EPUB in place would modify a file the user may sync through
    // another app, and the sidecar in `EpistemeSyncData/` is the supported way
    // to carry a title/author edit for a folder book. Refuse rather than
    // silently touching their data; the in-memory edit still applies.
    if (SharedIosBookSourceRef.isProviderRef(current.path)) {
        IosDiagnosticLogStore.record(
            LOCAL_FOLDER_SCAN_LOG_TAG,
            "epubMetadata.skipped id=${current.id} reason=linked_folder_book path=${current.path}",
        )
        return@runCatching updated
    }
    val sourcePath = current.path?.takeIf(String::isNotBlank)
        ?: error("Book file is not available.")
    require(NSFileManager.defaultManager.fileExistsAtPath(sourcePath)) {
        "Book file is not available."
    }
    val appSupport = NSFileManager.defaultManager.URLsForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomains = NSUserDomainMask,
    ).firstOrNull() as? NSURL ?: error("Application Support is unavailable.")
    val backupDirectory = appSupport.URLByAppendingPathComponent("MetadataBackups", isDirectory = true)
        ?.path ?: error("Metadata backup directory is unavailable.")
    NSFileManager.defaultManager.createDirectoryAtPath(
        path = backupDirectory,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    val backupPath = "$backupDirectory/${current.id.normalizedId()}.epub"
    if (!NSFileManager.defaultManager.fileExistsAtPath(backupPath)) {
        require(NSFileManager.defaultManager.copyItemAtPath(sourcePath, backupPath, error = null)) {
            "Could not preserve the original EPUB."
        }
    }
    val temporaryPath = "${NSTemporaryDirectory().trimEnd('/')}/${current.id.normalizedId()}-metadata.epub"
    NSFileManager.defaultManager.removeItemAtPath(temporaryPath, error = null)
    try {
        val restoringOriginalMetadata =
            updated.title == (current.originalTitle?.takeIf(String::isNotBlank)
                ?: current.displayName.substringBeforeLast('.', current.displayName)) &&
                updated.author == current.originalAuthor &&
                updated.description == current.originalDescription &&
                updated.seriesName == current.originalSeriesName &&
                updated.seriesIndex == current.originalSeriesIndex &&
                current.originalMetadataExists()
        val result = rewriteIosEpubMetadata(
            sourcePath = sourcePath,
            destinationPath = temporaryPath,
            title = updated.title,
            author = updated.author,
            description = updated.description,
            seriesName = updated.seriesName,
            seriesIndex = updated.seriesIndex,
            coverPath = updated.coverImagePath?.takeIf { it != current.coverImagePath },
            restoreCoverFromPath = backupPath.takeIf { restoringOriginalMetadata },
        )
        require(rename(temporaryPath, sourcePath) == 0) {
            "Could not replace the EPUB with the edited copy."
        }
        val attributes = NSFileManager.defaultManager.attributesOfItemAtPath(sourcePath, error = null)
        val fileSize = (attributes?.get(NSFileSize) as? NSNumber)?.longLongValue ?: updated.fileSize
        val modifiedAt = currentTimestamp()
        val generatedCoverPath = result.coverBytes
            ?.takeIf(ByteArray::isNotEmpty)
            ?.let { persistIosGeneratedCover(updated, it) }
        updated.copy(
            title = result.title,
            author = result.author,
            description = result.description,
            seriesName = result.seriesName,
            seriesIndex = result.seriesIndex,
            coverImagePath = generatedCoverPath ?: updated.coverImagePath,
            fileSize = fileSize,
            fileContentModifiedTimestamp = modifiedAt,
        )
    } finally {
        NSFileManager.defaultManager.removeItemAtPath(temporaryPath, error = null)
    }
}

private fun BookItem.originalMetadataExists(): Boolean =
    listOf(originalTitle, originalAuthor, originalSeriesName, originalDescription)
        .any { !it.isNullOrBlank() } || originalSeriesIndex != null

private fun performIosPdfNativeAction(
    book: BookItem,
    action: SharedMobilePdfNativeAction,
): Boolean {
    val path = book.path?.takeIf(NSFileManager.defaultManager::fileExistsAtPath) ?: return false
    val url = NSURL.fileURLWithPath(path)
    if (iosPrimaryWindow()?.rootViewController == null) {
        println("[$PDF_SHARE_SAVE_TRACE_TAG] noRootWindow action=$action path=$path")
        return false
    }
    return when (action) {
        SharedMobilePdfNativeAction.SHARE -> presentIosFileTransfer(
            url,
            iosFileTransferPresentation(IosFileTransferIntent.USER_SHARE),
        )
        SharedMobilePdfNativeAction.SAVE_COPY -> presentIosFileTransfer(
            url,
            iosFileTransferPresentation(IosFileTransferIntent.PDF_SAVE_COPY),
        )
        SharedMobilePdfNativeAction.PRINT -> {
            if (!UIPrintInteractionController.canPrintURL(url)) return false
            UIPrintInteractionController.sharedPrintController().apply {
                printingItem = url
                presentAnimated(true, completionHandler = null)
            }
            true
        }
        else -> false
    }
}

/**
 * Scene-aware window lookup. `UIApplication.keyWindow` is unreliable when Compose hosts
 * dialogs/alerts in their own `UIWindow` (it can point at a window that is about to be
 * torn down), which made `presentViewController` silently no-op while logs still said
 * "presented".
 */
private fun iosApplicationWindows(): List<UIWindow> {
    val app = UIApplication.sharedApplication
    val fromScenes = app.connectedScenes
        .filterIsInstance<UIWindowScene>()
        .flatMap { scene -> scene.windows.filterIsInstance<UIWindow>() }
    if (fromScenes.isNotEmpty()) return fromScenes
    return app.windows.filterIsInstance<UIWindow>()
}

private fun iosWindowTrace(): String = iosApplicationWindows().joinToString(prefix = "[", postfix = "]") { window ->
    val root = window.rootViewController
    "key=${window.isKeyWindow()} level=${window.windowLevel} hidden=${window.isHidden()} " +
        "root=${root?.description} rootAttached=${root?.viewIfLoaded?.window != null}"
}

private fun iosPrimaryWindow(): UIWindow? {
    val windows = iosApplicationWindows()
    val attachedRoots = windows.filter { window ->
        window.windowLevel == UIWindowLevelNormal &&
            !window.isHidden() &&
            window.rootViewController?.viewIfLoaded?.window != null
    }
    // Prefer an attached normal-level key window, then any attached normal-level window,
    // then whatever key window UIKit reports (including Compose dialog windows as last resort).
    return attachedRoots.firstOrNull { it.isKeyWindow() }
        ?: attachedRoots.firstOrNull()
        ?: windows.firstOrNull { it.isKeyWindow() && it.rootViewController != null }
        ?: windows.firstOrNull { it.rootViewController != null }
        ?: appKeyWindow()
}

private fun appKeyWindow(): UIWindow? = UIApplication.sharedApplication.keyWindow

private fun topmostIosPresenter(): UIViewController? {
    val window = iosPrimaryWindow()
    val root = window?.rootViewController
    if (root == null) {
        println("[$PDF_SHARE_SAVE_TRACE_TAG] presenter rootUnavailable windowTrace=${iosWindowTrace()}")
        return null
    }
    // Presenting on a controller that is already presenting silently does nothing and reports
    // success, which surfaces as "tap share, dialog dismisses, nothing happens". Walk to the
    // topmost presented controller so the sheet/picker always has a live presenter, but never
    // land on a controller mid-dismissal (UIKit also refuses those without an error).
    var presenter: UIViewController = root
    while (true) {
        val presented = presenter.presentedViewController ?: break
        if (presented.isBeingDismissed()) break
        presenter = presented
    }
    if (presenter.viewIfLoaded?.window == null) {
        println(
            "[$PDF_SHARE_SAVE_TRACE_TAG] presenter detached presenter=${presenter.description} " +
                "root=${root.description} rootAttached=${root.viewIfLoaded?.window != null} " +
                "windowTrace=${iosWindowTrace()}",
        )
        return if (root.viewIfLoaded?.window != null) root else null
    }
    return presenter
}

private const val PDF_SHARE_SAVE_TRACE_TAG = "PdfShareSave"
private const val IOS_PDF_PRESENT_MAX_ATTEMPTS = 4
private const val IOS_PDF_PRESENT_RETRY_DELAY_NANOS = 150_000_000L

private fun iosTransferFileSizeBytes(path: String?): Long? {
    if (path.isNullOrBlank()) return null
    if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
    val attributes = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)
        ?: return null
    return (attributes[NSFileSize] as? NSNumber)?.longLongValue
}

private fun scheduleIosPdfPresentRetry(block: () -> Unit) {
    dispatch_after(
        dispatch_time(DISPATCH_TIME_NOW, IOS_PDF_PRESENT_RETRY_DELAY_NANOS),
        dispatch_get_main_queue(),
    ) {
        block()
    }
}

/**
 * Presents [makeController] on the topmost live presenter and verifies UIKit actually
 * attached it. `presentViewController` never throws on refusal — it only logs to the
 * system console — so a bare call plus an unconditional "presented" log hid real failures.
 *
 * Returns false only when presentation cannot be arranged (caller shows a banner).
 * Mid-transition refusals are retried on the next runloop turns and still report true
 * because the deferred attempt will either land or log a hard rejection.
 */
private fun presentIosPdfController(
    label: String,
    fileSize: Long?,
    path: String?,
    attempt: Int = 0,
    makeController: () -> UIViewController?,
): Boolean {
    val presenter = topmostIosPresenter()
    println(
        "[$PDF_SHARE_SAVE_TRACE_TAG] $label presenter=${presenter?.description} " +
            "attempt=$attempt fileSize=$fileSize path=$path windowTrace=${iosWindowTrace()}",
    )
    if (presenter == null || fileSize == null) return false

    val midTransition = presenter.isBeingDismissed() ||
        presenter.isBeingPresented() ||
        presenter.presentedViewController?.isBeingDismissed() == true
    if (midTransition) {
        if (attempt < IOS_PDF_PRESENT_MAX_ATTEMPTS) {
            println("[$PDF_SHARE_SAVE_TRACE_TAG] $label deferred midTransition attempt=$attempt")
            scheduleIosPdfPresentRetry {
                presentIosPdfController(label, fileSize, path, attempt + 1, makeController)
            }
            return true
        }
        println("[$PDF_SHARE_SAVE_TRACE_TAG] $label failed midTransition attempt=$attempt")
        return false
    }

    val controller = makeController() ?: run {
        println("[$PDF_SHARE_SAVE_TRACE_TAG] $label controllerUnavailable attempt=$attempt")
        return false
    }
    if (controller is UIActivityViewController) {
        controller.modalPresentationStyle = UIModalPresentationFullScreen
    }

    presenter.presentViewController(controller, animated = true, completion = null)
    if (presenter.presentedViewController === controller) {
        println("[$PDF_SHARE_SAVE_TRACE_TAG] $label accepted attempt=$attempt")
        return true
    }

    println(
        "[$PDF_SHARE_SAVE_TRACE_TAG] $label rejected attempt=$attempt " +
            "actual=${presenter.presentedViewController?.description} " +
            "viewInWindow=${presenter.viewIfLoaded?.window != null}",
    )
    if (attempt < IOS_PDF_PRESENT_MAX_ATTEMPTS) {
        scheduleIosPdfPresentRetry {
            presentIosPdfController(label, fileSize, path, attempt + 1, makeController)
        }
        return true
    }
    return false
}

private fun presentIosShareSheet(url: NSURL): Boolean {
    // Never throw: callers treat a thrown exception as a silent no-op (no banner), which
    // surfaces as "tap share, dialog dismisses, nothing happens".
    return try {
        val size = iosTransferFileSizeBytes(url.path)
        presentIosPdfController(
            label = "shareSheet",
            fileSize = size,
            path = url.path,
        ) {
            UIActivityViewController(
                activityItems = listOf(url),
                applicationActivities = null,
            )
        }
    } catch (e: Throwable) {
        println("[$PDF_SHARE_SAVE_TRACE_TAG] shareSheet failed message=${e.message}")
        false
    }
}

private fun presentIosDocumentExport(url: NSURL): Boolean {
    return try {
        val size = iosTransferFileSizeBytes(url.path)
        presentIosPdfController(
            label = "documentExport",
            fileSize = size,
            path = url.path,
        ) {
            UIDocumentPickerViewController(forExportingURLs = listOf(url), asCopy = true)
        }
    } catch (e: Throwable) {
        println("[$PDF_SHARE_SAVE_TRACE_TAG] documentExport failed message=${e.message}")
        false
    }
}

private fun presentIosFileTransfer(
    url: NSURL,
    presentation: IosFileTransferPresentation,
): Boolean = when (presentation) {
    IosFileTransferPresentation.DOCUMENT_PICKER_EXPORT -> presentIosDocumentExport(url)
    IosFileTransferPresentation.SHARE_SHEET -> presentIosShareSheet(url)
}

private fun writeIosUtf8File(path: String, content: String): Boolean {
    val bytes = content.encodeToByteArray()
    val file = fopen(path, "wb") ?: return false
    val written = try {
        if (bytes.isEmpty()) {
            0uL
        } else {
            bytes.usePinned { pinned ->
                fwrite(pinned.addressOf(0), 1u, bytes.size.toULong(), file)
            }
        }
    } finally {
        fclose(file)
    }
    return written == bytes.size.toULong()
}

private fun persistIosGeneratedCover(book: BookItem, bytes: ByteArray): String? {
    val appSupport = (NSFileManager.defaultManager.URLsForDirectory(
        directory = NSApplicationSupportDirectory,
        inDomains = NSUserDomainMask,
    ).firstOrNull() as? NSURL) ?: return null
    val directory = appSupport.URLByAppendingPathComponent("Covers", isDirectory = true) ?: return null
    val directoryPath = directory.path ?: return null
    NSFileManager.defaultManager.createDirectoryAtPath(
        path = directoryPath,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
    val storedBytes = runCatching { normalizeBookCoverBytesWithSkia(bytes) }.getOrNull() ?: bytes
    val extension = when {
        storedBytes.size >= 3 &&
            storedBytes[0] == 0xFF.toByte() &&
            storedBytes[1] == 0xD8.toByte() &&
            storedBytes[2] == 0xFF.toByte() -> "jpg"
        storedBytes.size >= 8 &&
            storedBytes[0] == 0x89.toByte() &&
            storedBytes[1] == 0x50.toByte() &&
            storedBytes[2] == 0x4E.toByte() &&
            storedBytes[3] == 0x47.toByte() -> "png"
        storedBytes.size >= 6 && storedBytes.decodeToString(0, 6) in setOf("GIF87a", "GIF89a") -> "gif"
        else -> "img"
    }
    val outputPath = "$directoryPath/${book.id.normalizedId()}.$extension"
    val file = fopen(outputPath, "wb")
    if (file == null) {
        IosDiagnosticLogStore.record(
            LIBRARY_COVER_LOG_TAG,
            "persist.open-failed id=${book.id} path=$outputPath bytes=${storedBytes.size}",
        )
        return null
    }
    val written = try {
        storedBytes.usePinned { pinned ->
            fwrite(pinned.addressOf(0), 1u, storedBytes.size.toULong(), file)
        }
    } finally {
        fclose(file)
    }
    val succeeded = outputPath.takeIf { written == storedBytes.size.toULong() }
    // The whole point of logging the resolved path: the renderer is later handed
    // whatever this returns, and a mismatch between the two is invisible otherwise.
    IosDiagnosticLogStore.record(
        LIBRARY_COVER_LOG_TAG,
        "persist.done id=${book.id} path=$outputPath expected=${storedBytes.size} written=$written " +
            "exists=${NSFileManager.defaultManager.fileExistsAtPath(outputPath)} ok=${succeeded != null}",
    )
    // Covers are rewritten in place at a stable path, so any decoded bitmap still
    // held for it is stale. Dropping it here is what lets a replaced or newly
    // generated cover show up without waiting for a relaunch.
    if (succeeded != null) {
        BookCoverImageCache.invalidate(succeeded)
    }
    return succeeded
}

private fun List<IosImportedFile>.toImportedBooks(existingBooks: List<BookItem>): List<BookItem> {
    if (isEmpty()) return emptyList()
    val existingPaths = existingBooks.mapNotNullTo(mutableSetOf()) { it.path }
    val candidates = distinctBy { it.contentId.takeIf(String::isNotBlank) ?: it.path }
        .filterNot { it.path in existingPaths }
    return SharedImportPlanner.plan(
        files = candidates.map { file ->
            ImportedBookFile(
                name = file.name,
                uriString = null,
                localPath = file.path,
                size = 0L,
                sourceFolder = file.sourceFolder.takeIf { it.isNotBlank() },
                // Content hash before the path fallback, for the same reason as the
                // other import site: the id is the CloudKit record name and must be
                // identical on every device for the same bytes.
                id = file.contentId.takeIf { it.isNotBlank() }
                    ?: iosFileContentSha256Hex(file.path)
                    ?: "ios_import_${file.path.stableIosImportedFilePath().normalizedId()}",
            )
        },
        existingBookIds = existingBooks.mapTo(mutableSetOf()) { it.id },
        platform = ReaderPlatform.IOS,
    ).importedBooks.mapIndexed { index, book ->
        book.copy(
            timestamp = currentTimestamp() - index,
            progressPercentage = 0f,
        )
    }
}

private fun OpdsEntry.toIosStreamBook(catalogId: String?): BookItem {
    val streamUri = SharedOpdsStreamUri.build(
        OpdsStreamReference(
            id = id,
            count = pseCount ?: 0,
            urlTemplate = pseUrlTemplate.orEmpty(),
            catalogId = catalogId
        )
    )
    return BookItem(
        id = "ios_opds_stream_${streamUri.normalizedId()}",
        path = streamUri,
        type = FileType.CBZ,
        displayName = title,
        timestamp = currentTimestamp(),
        title = title,
        author = author,
        description = summary,
        sourceFolder = "OPDS Stream",
        progressPercentage = 0f
    )
}

private fun String.normalizedId(): String {
    return lowercase()
        .map { char -> if (char.isLetterOrDigit()) char else '_' }
        .joinToString("")
        .trim('_')
        .ifBlank { "file" }
}

/**
 * Stable logical cloud-root identity for a newly added local folder.
 * Mirrors Android's `cloudFolderRootId("android-root:UUID")` at folder
 * creation: generated once, never derived from a local path (the same folder
 * on another device has a different provider URI).
 */
private fun newIosCloudRootId(): String =
    cloudFolderRootId("ios-root:${NSUUID.UUID().UUIDString}")
