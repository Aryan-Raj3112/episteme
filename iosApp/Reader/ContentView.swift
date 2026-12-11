//
//  ContentView.swift
//  Reader
//
//  Created by Aryan Raj on 08/07/26.
//

import SwiftUI
import ReaderShared
import UniformTypeIdentifiers
import CryptoKit
import OSLog

struct ContentView: View {
    private enum ImportKind {
        case books
        case audiobookFile
        case audiobookMultiple
        case audiobookFolder
        case folder
        case fonts
        case cover
    }

    private let bridge = ReaderIosBridge()
    private let audiobookPlayer = AudiobookPlayerController()
    private let mediaOverlayPlayer = MediaOverlayPlayerController()
    private let cloudFolderSync = LocalCloudFolderSyncController()
    @StateObject private var localStoreKit = LocalStoreKitController()
    @StateObject private var localAccount = LocalAccountController()
    @Environment(\.scenePhase) private var scenePhase
    @State private var isImportPickerPresented = false
    @State private var importKind: ImportKind = .books
    @State private var isReaderSystemUiHidden = false

    var body: some View {
        ReaderComposeHost(
            bridge: bridge,
            isSystemUiHidden: $isReaderSystemUiHidden,
            onImportBooks: {
                importKind = .books
                isImportPickerPresented = true
            },
            onImportAudiobookFile: {
                importKind = .audiobookFile
                isImportPickerPresented = true
            },
            onImportAudiobookMultiple: {
                importKind = .audiobookMultiple
                isImportPickerPresented = true
            },
            onImportAudiobookFolder: {
                importKind = .audiobookFolder
                isImportPickerPresented = true
            },
            onImportFolder: {
                importKind = .folder
                isImportPickerPresented = true
            },
            onRefreshFolders: {
                refreshImportedFolders(bridge: bridge)
            },
            onImportFonts: {
                importKind = .fonts
                isImportPickerPresented = true
            },
            onImportCover: {
                importKind = .cover
                isImportPickerPresented = true
            },
            onRemoveFolder: { folderName in
                removeImportedFolder(named: folderName)
            }
        )
        .ignoresSafeArea()
        .statusBarHidden(isReaderSystemUiHidden)
        .persistentSystemOverlays(isReaderSystemUiHidden ? .hidden : .visible)
        .task {
            // Live reachability for the shared Kotlin AI gates (idempotent;
            // the NWPathMonitor itself starts once per process).
            IosReachability.start(bridge: bridge)
        }
        .fileImporter(
            isPresented: $isImportPickerPresented,
            allowedContentTypes: importKind == .fonts
                ? allowedFontImportTypes
                : (
                    importKind == .folder || importKind == .audiobookFolder
                        ? [.folder]
                        : (
                            importKind == .cover
                                ? [.image]
                                : (importKind == .audiobookFile || importKind == .audiobookMultiple
                                    ? [.audio]
                                    : allowedReaderImportTypes)
                        )
                ),
            allowsMultipleSelection: importKind != .folder &&
                importKind != .audiobookFolder &&
                importKind != .audiobookFile &&
                importKind != .cover
        ) { result in
            switch result {
            case .success(let urls):
                if importKind == .audiobookFolder, let folderURL = urls.first {
                    let scan = copyImportedAudiobookFolderToAppSupport(folderURL)
                    bridge.recordImportedFiles(
                        fileNames: scan.files.map(\.name),
                        filePaths: scan.files.map(\.path),
                        contentIds: scan.files.map(\.contentId),
                        failedCount: scan.succeeded && !scan.files.isEmpty ? 0 : 1,
                        wasCancelled: false,
                        autoOpen: false,
                        enqueueHandoff: true,
                    )
                    return
                }
                if importKind == .folder, let folderURL = urls.first {
                    guard let folderName = rememberImportedFolder(folderURL, bridge: bridge) else {
                        // No bookmark means no durable access. Report the link as
                        // failed instead of importing books whose refs die with
                        // the picker callback.
                        bridge.recordImportedFolder(
                            folderName: folderURL.lastPathComponent,
                            fileNames: [],
                            filePaths: [],
                            contentIds: [],
                            relativePaths: [],
                            fileSizes: [],
                            lastModifiedTimestamps: [],
                            scanSucceeded: false,
                            scanStatusRaw: ImportedFolderScanStatus.unavailable.rawValue,
                            scanDetail: "bookmark_failed: the folder could not be linked. Remove it and add it again."
                        )
                        return
                    }
                    scheduleImportedFolderScan(
                        bridge: bridge,
                        folderName: folderName,
                        sourceURL: sourceURLForFolder(named: folderName, fallback: folderURL, bridge: bridge)
                    )
                    return
                }
                let fontFiles = importKind == .fonts
                    ? urls.filter { self.supportedFontExtensions.contains($0.pathExtension.lowercased()) }
                    : urls
                let copyDirectoryName = importKind == .fonts ? "Fonts" : (importKind == .cover ? "Covers" : "Imports")
                // Copying and hashing a book reads the whole file, so it runs off the main actor. The
                // results come back as Sendable values and are reported to the bridge on main.
                Task {
                    let importedFiles = await Task.detached(priority: .userInitiated) {
                        fontFiles.compactMap { url in
                            copyImportedFileToAppSupport(url, directoryName: copyDirectoryName)
                        }
                    }.value
                    recordImportedFiles(
                        importKind: importKind,
                        importedFiles: importedFiles,
                        requestedCount: urls.count,
                        bridge: bridge
                    )
                }
            case .failure(let error):
                let nsError = error as NSError
                let wasCancelled = error is CancellationError ||
                    (nsError.domain == NSCocoaErrorDomain && nsError.code == NSUserCancelledError)
                if importKind == .fonts {
                    bridge.recordImportedFonts(fileNames: [], filePaths: [], wasCancelled: wasCancelled)
                } else if importKind == .cover {
                    bridge.recordImportedCover(filePath: nil)
                } else if importKind == .folder {
                    let detail = wasCancelled ? "user_cancelled" : "picker_failed \(folderScanErrorDetail(error))"
                    logFolderScan("picker.failed \(detail)", bridge: bridge)
                    bridge.recordImportedFolder(
                        folderName: "folder",
                        fileNames: [],
                        filePaths: [],
                        contentIds: [],
                        relativePaths: [],
                        fileSizes: [],
                        lastModifiedTimestamps: [],
                        scanSucceeded: false,
                        scanStatusRaw: ImportedFolderScanStatus.unavailable.rawValue,
                        scanDetail: detail
                    )
                } else if importKind == .audiobookFolder {
                    bridge.recordImportedFiles(
                        fileNames: [],
                        filePaths: [],
                        contentIds: [],
                        failedCount: wasCancelled ? 0 : 1,
                        wasCancelled: wasCancelled,
                        autoOpen: false,
                        enqueueHandoff: true,
                    )
                } else {
                    bridge.recordImportedFiles(
                        fileNames: [],
                        filePaths: [],
                        contentIds: [],
                        failedCount: wasCancelled ? 0 : 1,
                        wasCancelled: wasCancelled,
                        autoOpen: importKind != .audiobookFile && importKind != .audiobookMultiple,
                        enqueueHandoff: true
                    )
                }
            }
        }
        .onOpenURL { url in
            if !localAccount.handleOpenURL(url) {
                handleExternalURL(url)
            }
        }
        .task {
#if DEBUG
            bridge.setDebugBuild(enabled: true)
#endif
            // Startup orphan sweep (Android MainViewModel.sweepOrphanedCache
            // parity, temp-only). The pending-external-removal drain already
            // runs in Kotlin startup state; this covers crash-orphaned temp
            // staging that has no owner record.
            sweepStaleTemporaryFiles()
            localStoreKit.attach(to: bridge)
            localAccount.attach(to: bridge)
            // Pure-CloudKit library sync is Pro-gated. Forward StoreKit truth;
            // sync data plane itself needs no login (iCloud identity only).
            localAccount.setProSyncEnabled(localStoreKit.proSyncEnabled)
            localAccount.setLocalCloudDataClearHandler {
                bridge.clearLocalCloudData()
            }
            let legacyPaths = bridge.importedFilePathsMissingContentId()
            // Backfill hashes every legacy file, so the hashing runs off the main actor and only the
            // finished ids are handed back to the bridge on main.
            Task {
                let legacyContentIds = await Task.detached(priority: .utility) {
                    legacyPaths.map { sha256FileId(URL(fileURLWithPath: $0)) ?? "" }
                }.value
                bridge.backfillImportedContentIds(
                    filePaths: legacyPaths,
                    contentIds: legacyContentIds
                )
            }
            bridge.setFolderFileDeletionHandler { folderName, managedPaths in
                deleteImportedFolderFiles(folderName: folderName, managedPaths: managedPaths)
            }
            bridge.setFolderFileReplacementHandler { folderName, managedPath in
                replaceImportedFolderFile(folderName: folderName, managedPath: managedPath)
            }
            bridge.setFolderFileAdditionHandler { folderName, sourcePath, fileName in
                addImportedFolderFile(folderName: folderName, sourcePath: sourcePath, fileName: fileName)
            }
            // Lets Kotlin resolve an in-place book ref through the bookmark.
            // Installed before any folder state is read. The weak capture keeps
            // the bridge from retaining itself through the handler it owns.
            bridge.setFolderBookmarkResolver { [weak bridge] folderName in
                resolveImportedFolderPath(folderName, bridge: bridge)
            }
            // Lets Kotlin hold scope across a byte read, SAF-style. The
            // resolver above stops scope on return (resolve+stat only); every
            // actual file read must go through acquire/release instead, or it
            // fails on device while passing in the simulator.
            bridge.setFolderScopeAcquireHandler { [weak bridge] folderName in
                acquireImportedFolderScope(folderName, bridge: bridge)
            }
            bridge.setFolderScopeReleaseHandler { folderName in releaseImportedFolderScope(folderName) }
            audiobookPlayer.onPlaybackUpdate = { isPlaying, isLoading, positionMs, durationMs, speed, sleepTimerRemainingMs, error in
                bridge.updateAudiobookPlaybackState(
                    isPlaying: isPlaying,
                    isLoading: isLoading,
                    positionMs: positionMs,
                    durationMs: durationMs,
                    speed: speed,
                    sleepTimerRemainingMs: sleepTimerRemainingMs,
                    error: error
                )
            }
            audiobookPlayer.onPlaybackSessionEnded = {
                bridge.notifyAudiobookSessionEnded()
            }
            bridge.setAudiobookPlayHandler { queueJSON, positionMs, speed in
                audiobookPlayer.play(
                    queueJSON: queueJSON,
                    positionMs: positionMs.doubleValue,
                    speed: speed.doubleValue
                )
            }
            bridge.setAudiobookPauseHandler {
                audiobookPlayer.pause()
            }
            bridge.setAudiobookSpeedAndResumeHandler { speed in
                audiobookPlayer.resume(speed: speed.floatValue)
            }
            bridge.setAudiobookSeekHandler { positionMs in
                audiobookPlayer.seek(to: positionMs.doubleValue)
            }
            bridge.setAudiobookSpeedHandler { speed in
                audiobookPlayer.setSpeed(speed.doubleValue)
            }
            bridge.setAudiobookSleepTimerHandler { minutes in
                audiobookPlayer.setSleepTimer(minutes: Int(minutes.intValue))
            }
            bridge.setAudiobookCancelSleepHandler {
                audiobookPlayer.cancelSleepTimer()
            }
            bridge.setAudiobookStopHandler {
                audiobookPlayer.stop()
            }
            // EPUB media overlay narration. The clip table, the clip bounds and the "advance now"
            // decisions all live in Kotlin; Swift only moves audio and reports where it is, because
            // AVPlayerItem cannot clip a MediaItem the way ExoPlayer's ClippingConfiguration can.
            //
            // The bridge goes first and separately: it is the pipe through which the resource loader
            // reaches the archive, and the archive is Kotlin's — an IosZipEpubArchive holds the zip in
            // memory, which is exactly why the recording is never written to disk.
            mediaOverlayPlayer.bridge = bridge
            bridge.setMediaOverlayPlayHandler { setup in
                // The explicit `-> MediaOverlayClipRequest?` is load-bearing. Swift ships two `compactMap`
                // overloads, one taking an optional-returning closure and one taking a plain one, and
                // `return nil` makes it pick the plain one and fail. Naming the return type picks the
                // overload that actually drops the element.
                let clips: [MediaOverlayClipRequest] = setup.clips.compactMap { clip -> MediaOverlayClipRequest? in
                    // The plan already dropped clips with no audio, so a nil path here would mean
                    // the contract was broken upstream. Dropping the clip keeps a bad entry from
                    // becoming a `reader-epub-audio:` URI naming the empty path, which is the one
                    // failure that reads as "narration is broken" rather than "one clip is".
                    guard let audioPath = clip.audioPath, !audioPath.isEmpty else { return nil }
                    return MediaOverlayClipRequest(
                        clipIndex: Int(clip.clipIndex),
                        // The scheme and its percent-encoding are Kotlin's, byte-identical to the
                        // URI Android's data source routes, so one book is addressed the same way
                        // on both platforms.
                        audioUri: SharedMediaOverlayAudioUri.shared.uriFor(entryPath: audioPath),
                        clipBeginMs: Double(clip.clipBeginMs),
                        clipEndMs: clip.clipEndMs.map { Double($0.int64Value) }
                    )
                }
                mediaOverlayPlayer.play(
                    MediaOverlayPlaybackSetup(
                        spineItemIndex: Int(setup.spineItemIndex),
                        title: setup.bookTitle,
                        narrator: setup.narrator,
                        totalDurationMs: nil,
                        clips: clips,
                        startPlaybackIndex: Int(setup.startClipIndex),
                        playWhenReady: setup.playWhenReady
                    )
                )
            }
            bridge.setMediaOverlayPauseHandler {
                mediaOverlayPlayer.pause()
            }
            bridge.setMediaOverlayResumeHandler {
                mediaOverlayPlayer.resume()
            }
            bridge.setMediaOverlayStopHandler {
                mediaOverlayPlayer.stop()
            }
            bridge.setMediaOverlaySpeedHandler { speed in
                mediaOverlayPlayer.setSpeed(speed.floatValue)
            }
            bridge.setMediaOverlayRestartClipHandler {
                mediaOverlayPlayer.restartClip()
            }
            bridge.setMediaOverlaySeekToClipHandler { spineItemIndex, clipIndex in
                mediaOverlayPlayer.seek(
                    toClip: clipIndex.intValue,
                    spineItemIndex: spineItemIndex.intValue
                )
            }
            mediaOverlayPlayer.onUpdate = { spineItemIndex, clipIndex, positionMs, isPlaying, isLoading, error in
                // The other direction of the same asymmetry: a Kotlin `Int` *passed into* Swift is
                // `Int32`, so going back out converts again. The controller deliberately speaks plain
                // `Int` so these conversions stay at this one boundary.
                bridge.updateMediaOverlayPlayback(
                    spineItemIndex: Int32(spineItemIndex),
                    clipIndex: Int32(clipIndex),
                    positionMs: positionMs,
                    isPlaying: isPlaying,
                    isLoading: isLoading,
                    error: error
                )
            }
            mediaOverlayPlayer.onChapterFinished = { spineItemIndex in
                bridge.notifyMediaOverlayChapterFinished(spineItemIndex: Int32(spineItemIndex))
            }
            mediaOverlayPlayer.onPlaybackSessionEnded = {
                bridge.notifyMediaOverlaySessionEnded()
            }
            bridge.setAudiobookMetadataHandler { filePath, fallbackTitle, completion in
                audiobookPlayer.extractMetadata(
                    filePath: filePath,
                    fallbackTitle: fallbackTitle
                ) { title, author, album, durationMs in
                    completion(title, author, album, KotlinLong(longLong: durationMs))
                }
            }
            bridge.setUnifiedDiagnosticsProvider { captureUnifiedLogEntries() }
            // "Export logs" gains a "Linked folders" section: each stored
            // bookmark is re-verified (resolve, scope, root) at export time, so
            // one export answers whether the link itself is broken.
            bridge.setFolderDiagnosticsProvider { captureImportedFolderDiagnostics() }
            // Folder-transfer executor (P0 #4): Swift owns the Drive/Firestore
            // orchestration; Kotlin owns selection/prefs/Compose state. The
            // controller publishes executor state back through the bridge
            // after every pass.
            cloudFolderSync.localAccount = localAccount
            cloudFolderSync.bridgeProvider = { [bridge] in bridge }
            bridge.setCloudFolderSyncRequestHandler { [cloudFolderSync] direction, rootId, replace in
                switch direction {
                case "pull":
                    if let rootId {
                        cloudFolderSync.requestSyncRoot(rootId, direction: .pull, replace: replace.boolValue)
                    } else {
                        cloudFolderSync.requestSyncAllPull(replace: replace.boolValue)
                    }
                case "push":
                    if let rootId {
                        cloudFolderSync.requestSyncRoot(rootId, direction: .push, replace: replace.boolValue)
                    }
                default:
                    if let rootId {
                        cloudFolderSync.requestSyncRoot(rootId, direction: .sync, replace: replace.boolValue)
                    } else {
                        cloudFolderSync.requestSyncAll(replace: replace.boolValue)
                    }
                }
            }
            bridge.setCloudFolderBindHandler { [cloudFolderSync, localAccount] rootId, folderName in
                cloudFolderSync.ensureLocalFolderBinding(
                    folderName: folderName,
                    rootId: rootId,
                    deviceId: localAccount.folderSyncDeviceID()
                )
            }
            bridge.setCloudFolderMaterializationHandler { [cloudFolderSync] rootId, modeRaw, revision in
                // Kotlin function-type parameters box `Long`.
                cloudFolderSync.ensureMaterializationBinding(
                    rootId: rootId, modeRaw: modeRaw, revision: revision.int64Value
                )
            }
            bridge.setCloudFolderConflictResolveHandler { [cloudFolderSync, localAccount] rootId, conflictId, resolution in
                guard let uid = localAccount.folderSyncAccountID() else { return }
                cloudFolderSync.resolveConflict(uid: uid, rootId: rootId, conflictId: conflictId, resolutionRaw: resolution)
            }
            bridge.setCloudFolderDeleteHandler { [cloudFolderSync, localAccount] rootId, deleteEverywhere in
                guard let uid = localAccount.folderSyncAccountID() else { return }
                if deleteEverywhere.boolValue {
                    Task { await cloudFolderSync.deleteRootEverywhere(uid: uid, rootId: rootId) }
                } else {
                    cloudFolderSync.removeBindingOnly(uid: uid, rootId: rootId)
                }
            }
            // P0 #1: BG task bodies run the same foreground-only reconciliation
            // Android does (outbox retry + StoreKit re-query, no background
            // purchase queue). The shared retry math lives in
            // SharedBackgroundSyncPolicy; Swift only owns scheduling.
            IosBackgroundSync.refreshHandler = { [localAccount, localStoreKit] in
                await localAccount.handleBackgroundRefresh()
                await localStoreKit.handleBackgroundRefresh()
            }
            IosBackgroundSync.processingHandler = { [localAccount, cloudFolderSync] in
                await localAccount.handleBackgroundRefresh()
                cloudFolderSync.requestSyncAll(replace: false)
                await cloudFolderSync.awaitIdle()
            }
            // CloudKit silent push accelerates sync; it is never required for it.
            // A notification that launches the app fires before this closure
            // exists, so IosPushNotifications completes those with .noData and
            // the BGTaskScheduler/foreground paths handle the work instead.
            // Same pull-only entry point the BG task uses, so the push path
            // cannot diverge from the scheduled one.
            // A zone-change push can come from either CloudKit zone, so the
            // wake drives both: the library outbox and the folder executor.
            // Folder requests coalesce by key, so a burst of pushes still
            // costs one pass.
            IosPushNotifications.pullHandler = { [localAccount, cloudFolderSync] in
                await localAccount.handleBackgroundRefresh()
                cloudFolderSync.requestSyncAll(replace: false)
                await cloudFolderSync.awaitIdle()
            }
            #if DEBUG
            // Verifies the push -> pull -> completion chain on a simulator,
            // where APNs is never delivered. Opt in with the
            // -episteme.simulate-cloudkit-push launch argument.
            if ProcessInfo.processInfo.arguments.contains(IosPushNotifications.simulatePushLaunchArgument) {
                IosPushNotifications.simulateCloudKitPushAfterStartup()
            }
            #endif
        }
        .onChange(of: localStoreKit.proSyncEnabled) { _, isPro in
            localAccount.setProSyncEnabled(isPro)
        }
        .onChange(of: scenePhase, perform: { phase in
            if phase == .active {
                IosBackgroundSync.endGrace()
                bridge.updateAppActive(active: true)
                // `scenePhase` becomes `.active` on every app switch and
                // notification dismissal, not only on a cold start, so the scan
                // is gated on a per-folder cooldown. The user-initiated
                // refresh path stays ungated.
                if bridge.shouldRescanFoldersOnForeground() {
                    refreshImportedFolders(bridge: bridge)
                }
                // Android parity: Billing re-queries on every foreground/auth
                // emission (no Worker). Reconcile StoreKit + re-arm the cloud
                // outbox on every foreground transition.
                Task { @MainActor in
                    await localStoreKit.handleForegroundResume()
                    localAccount.handleForegroundResume()
                }
            } else {
                bridge.updateAppActive(active: false)
                // Give in-flight cloud sync a grace period to finish, mirroring
                // WorkManager continuing after the activity stops. Sync work
                // is idempotent so expiration mid-pass is safe to retry.
                IosBackgroundSync.beginGrace()
                IosBackgroundSync.scheduleRefresh()
            }
        })
    }

    private var allowedReaderImportTypes: [UTType] {
        guard bridge.usesStrictFileFilter() else { return [.item] }
        let types = bridge.readableFileExtensions().compactMap {
            UTType(filenameExtension: $0)
        }
        return types.isEmpty ? [.item] : types
    }

    /// Android parity (`SharedFontFiles`): every supported font UTI, plus the
    /// `.font` parent and a generic `public.data` fallback. Document providers
    /// often hand fonts over as plain data, which a `.font`-only filter hides
    /// (Android passes `application/octet-stream` for the same reason).
    private var allowedFontImportTypes: [UTType] {
        let fontTypes = bridge.supportedFontExtensions().compactMap {
            UTType(filenameExtension: $0)
        }
        var seen = Set<UTType>()
        return ([.font] + fontTypes + [.data]).filter { seen.insert($0).inserted }
    }

    private var supportedFontExtensions: Set<String> {
        Set(bridge.supportedFontExtensions())
    }

    private func recordImportedFiles(
        importKind: ImportKind,
        importedFiles: [ImportedReaderFile],
        requestedCount: Int,
        bridge: ReaderIosBridge
    ) {
        if importKind == .fonts {
            bridge.recordImportedFonts(
                fileNames: importedFiles.map(\.name),
                filePaths: importedFiles.map(\.path),
                wasCancelled: false
            )
        } else if importKind == .cover {
            bridge.recordImportedCover(filePath: importedFiles.first?.path)
        } else {
            bridge.recordImportedFiles(
                fileNames: importedFiles.map(\.name),
                filePaths: importedFiles.map(\.path),
                contentIds: importedFiles.map(\.contentId),
                failedCount: Int32(requestedCount - importedFiles.count),
                wasCancelled: false,
                autoOpen: importKind != .audiobookFile && importKind != .audiobookMultiple,
                enqueueHandoff: true,
            )
        }
    }

    private func handleExternalURL(_ url: URL) {
        openExternalURL(url, addToLibrary: bridge.shouldAddExternalFileToLibrary())
    }

    private func openExternalURL(_ url: URL, addToLibrary: Bool) {
        let requestId = UUID().uuidString
        // Hashing the copy reads the whole file, so the copy runs off the main actor.
        Task {
            let imported = await Task.detached(priority: .userInitiated) {
                addToLibrary
                    ? copyImportedFileToAppSupport(url, directoryName: "Imports")
                    : copyExternalFileToTemporaryStorage(url, requestId: requestId)
            }.value
            guard let imported else {
                // Android reports this through a toast (error_external_open_failed);
                // surface the same banner in Compose instead of failing silently.
                bridge.reportExternalOpenFailure(fileName: url.lastPathComponent)
                return
            }
            bridge.openExternalFile(
                fileName: imported.name,
                filePath: imported.path,
                contentId: imported.contentId,
                addToLibrary: addToLibrary,
                requestId: requestId,
            )
        }
    }
}

/// A linked folder is read in place, so its bookmark must keep resolving to a
/// URL that can start a security scope.
///
/// Note there is deliberately no `.withSecurityScope` here. That option is
/// `API_UNAVAILABLE(ios)` — `NSURLBookmarkCreationWithSecurityScope` and
/// `NSURLBookmarkResolutionWithSecurityScope` exist only on macOS and
/// Mac Catalyst. On iOS the picker grants an implicit ephemeral scope that
/// `NSURLBookmarkCreationWithoutImplicitSecurityScope` documents as valid
/// "until reboot at the latest", which is what makes an in-place read survive
/// relaunch without the macOS-only option.
///
/// Full-fidelity bookmarks (no `.minimalBookmark`): minimal bookmarks drop
/// metadata the resolver needs after a reboot / provider eviction on device.
/// The bytes are small (one per folder); durability beats size here, matching
/// Android's indefinite SAF grant.
private let importedFolderBookmarkOptions: URL.BookmarkCreationOptions = []

private let importedFolderBookmarksKey = "reader.ios.importedFolderBookmarks.v1"

/// Resolves a stored folder bookmark. The resolution must ask for the security
/// scope, and that scope must be held for as long as the caller reads from the
/// URL, which is why every read site goes through `withImportedFolderScope`
/// rather than resolving a URL and using it directly.
private func resolveImportedFolderBookmark(
    _ bookmark: Data,
    folderName: String,
    bridge: ReaderIosBridge? = nil
) throws -> (url: URL, isStale: Bool) {
    var isStale = false
    let url = try URL(
        resolvingBookmarkData: bookmark,
        // `.withSecurityScope` is macOS-only (API_UNAVAILABLE(ios)). On iOS the
        // bookmark carries an implicit ephemeral scope, and
        // `.withoutImplicitStartAccessing` (iOS 14.2+) keeps that scope from
        // being torn down when this call returns, so the caller can decide when
        // to stop it.
        options: [.withoutUI, .withoutImplicitStartAccessing],
        relativeTo: nil,
        bookmarkDataIsStale: &isStale
    )
    if isStale {
        logFolderScan("bookmark.stale folder=\(folderName) reissuing", bridge: bridge)
        updateImportedFolderBookmark(url, folderName: folderName, bridge: bridge)
    }
    return (url, isStale)
}

private func storedImportedFolderBookmark(folderName: String) -> Data? {
    let bookmarks = UserDefaults.standard.dictionary(forKey: importedFolderBookmarksKey) as? [String: Data] ?? [:]
    return bookmarks[folderName]
}

/// Swift-owned scope holds for SAF-like in-place reads.
///
/// Android's SAF grant is process-wide; iOS scope is per-URL and dies with
/// `stopAccessingSecurityScopedResource`. Kotlin cannot hold the
/// bookmark-resolved `NSURL` (it only ever sees a `String` path — and a
/// `fileURLWithPath` rebuilt from that path carries no entitlement), so Swift
/// retains the resolved URL here across an acquire/release pair. Refcounted:
/// nested acquires on the same folder reuse the live scope.
private let importedFolderScopeLock = NSLock()
private var importedFolderScopeHolds: [String: (url: URL, count: Int)] = [:]

/// Acquires scope for `folderName` and returns its root path. The scope stays
/// held until a matching `releaseImportedFolderScope` — unlike
/// `resolveImportedFolderPath`, which stops scope on return and is only safe
/// for resolve+stat, never for byte reads on device.
nonisolated func acquireImportedFolderScope(_ folderName: String, bridge: ReaderIosBridge? = nil) -> String? {
    guard let bookmark = UserDefaults.standard
        .dictionary(forKey: importedFolderBookmarksKey)?[folderName] as? Data else {
        // The old "no bookmark" state: silent here used to mean a library of
        // "path not found" with nothing in the export to explain it.
        logFolderScan("scope.acquire_no_bookmark folder=\(folderName)", bridge: bridge)
        return nil
    }
    importedFolderScopeLock.lock()
    if let held = importedFolderScopeHolds[folderName] {
        importedFolderScopeHolds[folderName] = (held.url, held.count + 1)
        let path = held.url.standardizedFileURL.path
        importedFolderScopeLock.unlock()
        return path
    }
    importedFolderScopeLock.unlock()
    var isStale = false
    let url: URL
    do {
        url = try URL(
            resolvingBookmarkData: bookmark,
            options: [.withoutUI, .withoutImplicitStartAccessing],
            relativeTo: nil,
            bookmarkDataIsStale: &isStale
        )
    } catch {
        logFolderScan(
            "scope.acquire_resolve_failed folder=\(folderName) \(folderScanErrorDetail(error))",
            bridge: bridge
        )
        return nil
    }
    if isStale {
        updateImportedFolderBookmark(url, folderName: folderName, bridge: bridge)
    }
    guard url.startAccessingSecurityScopedResource() else {
        logFolderScan("scope.acquire_denied folder=\(folderName) stale=\(isStale)", bridge: bridge)
        return nil
    }
    importedFolderScopeLock.lock()
    // Re-check under lock: a concurrent acquire may have won while we resolved.
    if let held = importedFolderScopeHolds[folderName] {
        // Balance the start we just took; reuse the live hold.
        url.stopAccessingSecurityScopedResource()
        importedFolderScopeHolds[folderName] = (held.url, held.count + 1)
        let path = held.url.standardizedFileURL.path
        importedFolderScopeLock.unlock()
        return path
    }
    importedFolderScopeHolds[folderName] = (url, 1)
    let path = url.standardizedFileURL.path
    importedFolderScopeLock.unlock()
    return path
}

/// Balances one `acquireImportedFolderScope`. Stops scope when the last holder
/// releases, mirroring Android's `releasePersistableUriPermission` on unlink.
nonisolated func releaseImportedFolderScope(_ folderName: String) {
    importedFolderScopeLock.lock()
    guard let held = importedFolderScopeHolds[folderName] else {
        importedFolderScopeLock.unlock()
        return
    }
    if held.count <= 1 {
        importedFolderScopeHolds.removeValue(forKey: folderName)
        importedFolderScopeLock.unlock()
        held.url.stopAccessingSecurityScopedResource()
    } else {
        importedFolderScopeHolds[folderName] = (held.url, held.count - 1)
        importedFolderScopeLock.unlock()
    }
}

/// Drops any held scope for `folderName`; used when unlinking a folder.
nonisolated func releaseAllImportedFolderScopes(_ folderName: String) {
    importedFolderScopeLock.lock()
    guard let held = importedFolderScopeHolds.removeValue(forKey: folderName) else {
        importedFolderScopeLock.unlock()
        return
    }
    importedFolderScopeLock.unlock()
    held.url.stopAccessingSecurityScopedResource()
}

/// Shared diagnostics tag with Kotlin's `LOCAL_FOLDER_SCAN_LOG_TAG`. Filter
/// the exported diagnostics for this single string to see the whole
/// folder-scan pipeline (bookmark resolution, security-scoped copy,
/// managed-copy swap, scan consumption).
let localFolderScanLogTag = "LocalFolderScan"
private let localFolderScanLogger = Logger(subsystem: "com.aryan.reader", category: localFolderScanLogTag)

private enum ImportedFolderScanStatus: String {
    case complete = "COMPLETE"
    case partial = "PARTIAL"
    case unavailable = "UNAVAILABLE"
}

/// Single-line pipeline log that lands in both the unified log and the Kotlin
/// diagnostic export (via the bridge), so one tag covers both stores.
func logFolderScan(_ message: String, bridge: ReaderIosBridge?) {
    let singleLine = message.replacingOccurrences(of: "\n", with: " ")
    localFolderScanLogger.info("\(singleLine, privacy: .public)")
    bridge?.logFolderScanDiagnostic(message: singleLine)
}

private func folderScanErrorDetail(_ error: Error) -> String {
    let nsError = error as NSError
    let description = nsError.localizedDescription.replacingOccurrences(of: "\n", with: " ")
    return "domain=\(nsError.domain) code=\(nsError.code) desc=\(String(description.prefix(200)))"
}

@MainActor
private var importedFolderScanTasks: [String: Task<Void, Never>] = [:]

@MainActor
private var importedFolderScanGenerations: [String: Int] = [:]

/// Creates bookmark data while the URL's security scope is started.
///
/// This is the durable half of Android's persisted SAF grant, and the reason a
/// linked folder used to die on device but not in the simulator. A picker URL
/// is security-scoped, and iOS only embeds the provider's access grant in the
/// bookmark when the scope is active. Creating it without starting access
/// succeeds on the simulator (which does not enforce the app sandbox) and
/// fails on device with `NSCocoaErrorDomain` 257 — which left the folder with
/// no bookmark at all, so every book in it resolved to nothing once the
/// picker URL went away.
///
/// `startAccessingSecurityScopedResource` returns false for URLs that are not
/// security-scoped (an app-container folder, a resolved bookmark that already
/// carries no scope). That is not an error for bookmarking: the call is only
/// needed to keep an existing grant active. Only the bookmark call itself can
/// fail, and its error is what callers report.
private func scopedBookmarkData(for url: URL, folderName: String, bridge: ReaderIosBridge? = nil) throws -> Data {
    let didStartAccessing = url.startAccessingSecurityScopedResource()
    defer {
        if didStartAccessing {
            url.stopAccessingSecurityScopedResource()
        }
    }
    logFolderScan(
        "bookmark.create folder=\(folderName) scope_started=\(didStartAccessing) provider=\(folderProviderKind(url))",
        bridge: bridge
    )
    let bookmark = try url.bookmarkData(
        options: importedFolderBookmarkOptions,
        includingResourceValuesForKeys: nil,
        relativeTo: nil
    )
    logFolderScan("bookmark.created folder=\(folderName) bytes=\(bookmark.count)", bridge: bridge)
    return bookmark
}

private func normalizedFolderPath(_ url: URL) -> String {
    // `/private/var/...` and `/var/...` name the same container entry; the
    // picker and a resolved bookmark disagree on the prefix.
    let path = url.standardizedFileURL.path
    return path.hasPrefix("/private/") ? String(path.dropFirst("/private".count)) : path
}

/// Coarse classification of where a picked folder actually lives. These
/// families fail differently on device — sandbox scope, iCloud eviction and
/// third-party File Providers — so the diagnostics have to tell them apart;
/// "path not found" alone does not.
private func folderProviderKind(_ url: URL) -> String {
    let values = try? url.resourceValues(
        forKeys: [.isUbiquitousItemKey, .ubiquitousItemDownloadingStatusKey]
    )
    if values?.isUbiquitousItem == true {
        let status = values?.ubiquitousItemDownloadingStatus
        if status == .current { return "icloud_current" }
        if status == .downloaded { return "icloud_downloaded" }
        if status == .notDownloaded { return "icloud_not_downloaded" }
        return "icloud"
    }
    let path = url.standardizedFileURL.path
    if path.contains("/Mobile Documents/") { return "icloud" }
    if path.contains("/File Provider Storage/") { return "file_provider" }
    if path.contains("/Containers/") { return "app_container" }
    return "local"
}

/// One bookmark's verdict: does it resolve, and does the resolved URL yield a
/// scoped, existing root? Logged at link time and in "Export logs" so both
/// reports use the same vocabulary.
///
/// Diagnostic only. A bookmark that cannot be re-resolved right after creation
/// is proof the link is dead — the state the old build shipped silently — but
/// a slow provider must not turn into a failed link, so linking still succeeds
/// and the verdict carries the evidence instead.
private func importedFolderBookmarkVerdict(_ bookmark: Data) -> String {
    var isStale = false
    let url: URL
    do {
        url = try URL(
            resolvingBookmarkData: bookmark,
            options: [.withoutUI, .withoutImplicitStartAccessing],
            relativeTo: nil,
            bookmarkDataIsStale: &isStale
        )
    } catch {
        return "resolve_failed stale=\(isStale) \(folderScanErrorDetail(error))"
    }
    let provider = folderProviderKind(url)
    let didStartAccessing = url.startAccessingSecurityScopedResource()
    defer {
        if didStartAccessing {
            url.stopAccessingSecurityScopedResource()
        }
    }
    let rootPath = normalizedFolderPath(url)
    guard didStartAccessing else {
        return "scope_denied stale=\(isStale) provider=\(provider) root=\(rootPath)"
    }
    let rootExists = FileManager.default.fileExists(atPath: url.path)
    return "ok stale=\(isStale) provider=\(provider) root_exists=\(rootExists) root=\(rootPath)"
}

/// Per-folder state dump appended to "Export logs". Every stored bookmark is
/// re-verified here, so a single user-triggered export separates a broken link
/// from a broken read.
private func captureImportedFolderDiagnostics() -> String? {
    let bookmarks = UserDefaults.standard.dictionary(forKey: importedFolderBookmarksKey) as? [String: Data] ?? [:]
    if bookmarks.isEmpty { return "No linked folders." }
    return bookmarks
        .sorted { $0.key < $1.key }
        .map { entry in
            "folder=\(entry.key) bookmark_bytes=\(entry.value.count) \(importedFolderBookmarkVerdict(entry.value))"
        }
        .joined(separator: "\n")
}

/// Links `url` (a folder the picker just returned) and returns the name it is
/// stored under, or nil when no durable bookmark could be created.
///
/// A nil return is deliberate and must not fall back to a name anyway: the
/// scan would still succeed from the picker URL, adding books whose refs can
/// never be resolved after the callback returns. That is exactly the
/// "path not found for every book" state this replaces.
private func rememberImportedFolder(_ url: URL, bridge: ReaderIosBridge) -> String? {
    let baseName = url.lastPathComponent
    var bookmarks = UserDefaults.standard.dictionary(forKey: importedFolderBookmarksKey) as? [String: Data] ?? [:]
    do {
        let bookmark = try scopedBookmarkData(for: url, folderName: baseName, bridge: bridge)
        logFolderScan(
            "bookmark.verify picked=\(baseName) \(importedFolderBookmarkVerdict(bookmark))",
            bridge: bridge
        )
        var matchedFolderName: String?
        var shouldRefreshMatch = false
        let pickedPath = normalizedFolderPath(url)
        for (folderName, existingBookmark) in bookmarks {
            var isStale = false
            // NB: `.withoutImplicitStartAccessing` — the main resolve path
            // defers scope start to the caller. Resolving here without it
            // would implicitly start access and never stop it (leak).
            let resolvedExisting = try? URL(
                resolvingBookmarkData: existingBookmark,
                options: [.withoutUI, .withoutImplicitStartAccessing],
                relativeTo: nil,
                bookmarkDataIsStale: &isStale
            )
            if existingBookmark == bookmark || (resolvedExisting.map(normalizedFolderPath) == pickedPath) {
                matchedFolderName = folderName
                shouldRefreshMatch = isStale
                break
            }
        }
        if let matchedFolderName {
            if shouldRefreshMatch { bookmarks[matchedFolderName] = bookmark }
            UserDefaults.standard.set(bookmarks, forKey: importedFolderBookmarksKey)
            logFolderScan(
                "remember matched folder=\(matchedFolderName) refreshed=\(shouldRefreshMatch)",
                bridge: bridge
            )
            return matchedFolderName
        }
        let folderName = bridge.availableImportedFolderName(
            preferredName: baseName,
            existingNames: Array(bookmarks.keys)
        )
        bookmarks[folderName] = bookmark
        UserDefaults.standard.set(bookmarks, forKey: importedFolderBookmarksKey)
        logFolderScan("remember created folder=\(folderName) bookmarks=\(bookmarks.count)", bridge: bridge)
        return folderName
    } catch {
        logFolderScan(
            "remember bookmark_failed folder=\(baseName) \(folderScanErrorDetail(error))",
            bridge: bridge
        )
        // The bookmark was not created, but an earlier link to the same folder
        // may still be valid (a re-pick of a working folder). Reuse it instead
        // of linking a second, unusable folder name.
        let resolvedPath = normalizedFolderPath(url)
        for (folderName, existingBookmark) in bookmarks {
            var isStale = false
            guard let existingURL = try? URL(
                resolvingBookmarkData: existingBookmark,
                options: [.withoutUI, .withoutImplicitStartAccessing],
                relativeTo: nil,
                bookmarkDataIsStale: &isStale
            ) else { continue }
            if normalizedFolderPath(existingURL) == resolvedPath {
                logFolderScan("remember reusing folder=\(folderName) after bookmark_failed", bridge: bridge)
                return folderName
            }
        }
        return nil
    }
}

private func updateImportedFolderBookmark(_ url: URL, folderName: String, bridge: ReaderIosBridge? = nil) {
    guard let bookmark = try? scopedBookmarkData(for: url, folderName: folderName, bridge: bridge) else {
        logFolderScan("bookmark.reissue_failed folder=\(folderName)", bridge: bridge)
        return
    }
    var bookmarks = UserDefaults.standard.dictionary(forKey: importedFolderBookmarksKey) as? [String: Data] ?? [:]
    bookmarks[folderName] = bookmark
    UserDefaults.standard.set(bookmarks, forKey: importedFolderBookmarksKey)
}

/// Captures the process unified log (os_log/NSLog included) for diagnostics
/// export — the app-readable counterpart of Android's `logcat -d -t 5000`.
/// Bounded to the last 24 hours; Kotlin clamps the line count.
private func captureUnifiedLogEntries() -> String? {
    if #available(iOS 15.0, *) {
        return autoreleasepool { () -> String? in
            guard let store = try? OSLogStore(scope: .currentProcessIdentifier) else { return nil }
            // Reverse order yields newest first; cap at Android's logcat export size.
            guard let entries = try? store.getEntries(with: .reverse) else { return nil }
            var lines: [String] = []
            let cutoff = Date().addingTimeInterval(-60 * 60 * 24)
            for case let entry as any OSLogEntry & OSLogEntryWithPayload in entries {
                if entry.date < cutoff { break }
                if lines.count >= 5_000 { break }
                lines.append(entry.composedMessage)
            }
            lines.reverse()
            return lines.isEmpty ? nil : lines.joined(separator: "\n")
        }
    }
    return nil
}

@MainActor
private func refreshImportedFolders(bridge: ReaderIosBridge) {
    let bookmarks = UserDefaults.standard.dictionary(forKey: importedFolderBookmarksKey) as? [String: Data] ?? [:]
    logFolderScan("refresh.begin folders=\(bookmarks.count)", bridge: bridge)
    for (folderName, bookmark) in bookmarks {
        let folderURL: URL
        do {
            let resolved = try resolveImportedFolderBookmark(bookmark, folderName: folderName)
            folderURL = resolved.url
        } catch {
            logFolderScan(
                "refresh.resolve_failed folder=\(folderName) \(folderScanErrorDetail(error))",
                bridge: bridge
            )
            recordImportedFolderScan(
                bridge: bridge,
                folderName: folderName,
                scan: ImportedFolderScan(
                    files: [],
                    succeeded: false,
                    status: .unavailable,
                    detail: "resolve_failed \(folderScanErrorDetail(error))"
                )
            )
            continue
        }
        scheduleImportedFolderScan(
            bridge: bridge,
            folderName: folderName,
            sourceURL: folderURL
        )
    }

    // A folder the library still references but that has no bookmark cannot be
    // linked at all. Skipping it left the user with books that only ever said
    // "not found"; reporting it lets the UI tell them to add the folder again.
    for folderName in bridge.foldersNeedingRelink(linkedFolderNames: Array(bookmarks.keys)) {
        logFolderScan("refresh.no_bookmark folder=\(folderName)", bridge: bridge)
        recordImportedFolderScan(
            bridge: bridge,
            folderName: folderName,
            scan: ImportedFolderScan(
                files: [],
                succeeded: false,
                status: .unavailable,
                detail: "no_bookmark: access was never granted; remove and re-add the folder"
            )
        )
    }
}

/// Re-resolves the scan URL from the stored bookmark. The picker URL is only
/// guaranteed valid inside the fileImporter callback, while the scan runs
/// detached afterwards; the bookmark created in the same callback is the
/// durable handle.
private func sourceURLForFolder(named folderName: String, fallback: URL, bridge: ReaderIosBridge) -> URL {
    guard let bookmark = storedImportedFolderBookmark(folderName: folderName) else {
        logFolderScan("picker.no_bookmark folder=\(folderName) using_picker_url", bridge: bridge)
        return fallback
    }
    do {
        let resolved = try resolveImportedFolderBookmark(bookmark, folderName: folderName)
        logFolderScan(
            "picker.url_resolved folder=\(folderName) stale=\(resolved.isStale) path=\(normalizedFolderPath(resolved.url))",
            bridge: bridge
        )
        return resolved.url
    } catch {
        logFolderScan(
            "picker.resolve_failed folder=\(folderName) \(folderScanErrorDetail(error)) using_picker_url",
            bridge: bridge
        )
        return fallback
    }
}

/// Folder enumeration, copying, and hashing can be arbitrarily expensive. Keep it off the
/// main actor, while serializing scans for the same folder so an app-activation refresh cannot
/// replace a user-triggered import halfway through. Only the newest completed scan is applied.
@MainActor
private func scheduleImportedFolderScan(
    bridge: ReaderIosBridge,
    folderName: String,
    sourceURL: URL
) {
    let generation = (importedFolderScanGenerations[folderName] ?? 0) &+ 1
    importedFolderScanGenerations[folderName] = generation
    let previousTask = importedFolderScanTasks[folderName]
    let task = Task { @MainActor in
        if let previousTask {
            _ = await previousTask.value
        }
        guard importedFolderScanGenerations[folderName] == generation else { return }
        let scan = await Task.detached(priority: .userInitiated) {
            scanImportedFolderInPlace(sourceURL, folderName: folderName) {
                Task.isCancelled
            }
        }.value
        // A newer scan (or an unlink) superseded this one while it ran. Applying
        // a stale result would reconcile against a folder view that no longer
        // exists and could infer deletions from it.
        guard importedFolderScanGenerations[folderName] == generation else { return }
        if !scan.succeeded && scan.status == .unavailable && scan.detail.hasPrefix("cancelled") {
            localFolderScanLogger.info("scan.cancelled folder=\(folderName, privacy: .public)")
            importedFolderScanTasks.removeValue(forKey: folderName)
            return
        }
        recordImportedFolderScan(bridge: bridge, folderName: folderName, scan: scan)
        importedFolderScanTasks.removeValue(forKey: folderName)
    }
    importedFolderScanTasks[folderName] = task
}

@MainActor
private func removeImportedFolder(named folderName: String) {
    let pendingTask = importedFolderScanTasks[folderName]
    importedFolderScanGenerations[folderName] = (importedFolderScanGenerations[folderName] ?? 0) &+ 1
    pendingTask?.cancel()

    // Do not remove the managed copy until an in-flight detached scan has finished. Otherwise
    // that scan can atomically replace the folder after the user just deleted it.
    Task { @MainActor in
        if let pendingTask {
            _ = await pendingTask.value
        }
        importedFolderScanTasks.removeValue(forKey: folderName)
        releaseAllImportedFolderScopes(folderName)
        var bookmarks = UserDefaults.standard.dictionary(forKey: importedFolderBookmarksKey) as? [String: Data] ?? [:]
        bookmarks.removeValue(forKey: folderName)
        UserDefaults.standard.set(bookmarks, forKey: importedFolderBookmarksKey)
        guard let appSupport = try? FileManager.default.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
        ) else {
            return
        }
        let managedFolder = appSupport
            .appendingPathComponent("LocalFolders", isDirectory: true)
            .appendingPathComponent(safeLocalFolderName(folderName), isDirectory: true)
        if FileManager.default.fileExists(atPath: managedFolder.path) {
            try? FileManager.default.removeItem(at: managedFolder)
        }
    }
}

private func deleteImportedFolderFiles(folderName: String, managedPaths: [String]) {
    guard let bookmark = storedImportedFolderBookmark(folderName: folderName),
          let sourceRoot = try? resolveImportedFolderBookmark(bookmark, folderName: folderName).url,
          let appSupport = try? FileManager.default.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
    ) else {
        return
    }

    let managedRoot = appSupport
        .appendingPathComponent("LocalFolders", isDirectory: true)
        .appendingPathComponent(safeLocalFolderName(folderName), isDirectory: true)
        .standardizedFileURL
    let sourceRootPath = sourceRoot.standardizedFileURL.path
    let managedRootPath = managedRoot.path
    let didStartAccessing = sourceRoot.startAccessingSecurityScopedResource()
    defer {
        if didStartAccessing {
            sourceRoot.stopAccessingSecurityScopedResource()
        }
    }

    for managedPath in managedPaths {
        let managedURL = URL(fileURLWithPath: managedPath).standardizedFileURL
        guard managedURL.path.hasPrefix(managedRootPath + "/") else { continue }
        let relativePath = String(managedURL.path.dropFirst(managedRootPath.count + 1))
        let sourceURL = sourceRoot.appendingPathComponent(relativePath).standardizedFileURL
        guard sourceURL.path.hasPrefix(sourceRootPath + "/") else { continue }
        try? FileManager.default.removeItem(at: sourceURL)
        try? FileManager.default.removeItem(at: managedURL)
    }
}

private func addImportedFolderFile(folderName: String, sourcePath: String, fileName: String) -> String? {
    guard let bookmark = storedImportedFolderBookmark(folderName: folderName) else { return nil }
    guard let sourceRoot = try? resolveImportedFolderBookmark(bookmark, folderName: folderName).url,
          let appSupport = try? FileManager.default.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
          ) else {
        return nil
    }

    let managedRoot = appSupport
        .appendingPathComponent("LocalFolders", isDirectory: true)
        .appendingPathComponent(safeLocalFolderName(folderName), isDirectory: true)
    let sourceURL = URL(fileURLWithPath: sourcePath)
    let uniqueName = uniqueImportedFolderFileName(
        sourceRoot: sourceRoot.standardizedFileURL,
        managedRoot: managedRoot.standardizedFileURL,
        preferredName: fileName
    )

    let didStartAccessing = sourceRoot.startAccessingSecurityScopedResource()
    defer {
        if didStartAccessing {
            sourceRoot.stopAccessingSecurityScopedResource()
        }
    }
    do {
        let fileManager = FileManager.default
        try fileManager.createDirectory(at: managedRoot, withIntermediateDirectories: true)
        let managedURL = managedRoot.appendingPathComponent(uniqueName)
        try fileManager.copyItem(at: sourceURL, to: managedURL)
        try? fileManager.copyItem(at: sourceURL, to: sourceRoot.appendingPathComponent(uniqueName))
        return managedURL.path
    } catch {
        try? FileManager.default.removeItem(at: managedRoot.appendingPathComponent(uniqueName))
        return nil
    }
}

private func uniqueImportedFolderFileName(
    sourceRoot: URL,
    managedRoot: URL,
    preferredName: String
) -> String {
    let stem = (preferredName as NSString).deletingPathExtension
    let fileExtension = (preferredName as NSString).pathExtension
    var candidate = preferredName
    var suffix = 1
    func exists(_ url: URL) -> Bool {
        FileManager.default.fileExists(atPath: url.path)
    }
    while exists(sourceRoot.appendingPathComponent(candidate)) || exists(managedRoot.appendingPathComponent(candidate)) {
        candidate = fileExtension.isEmpty
            ? "\(stem)_\(suffix)"
            : "\(stem)_\(suffix).\(fileExtension)"
        suffix += 1
    }
    return candidate
}

private func replaceImportedFolderFile(folderName: String, managedPath: String) -> String? {
    guard let bookmark = storedImportedFolderBookmark(folderName: folderName) else { return nil }
    guard let sourceRoot = try? resolveImportedFolderBookmark(bookmark, folderName: folderName).url,
          let appSupport = try? FileManager.default.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
          ) else {
        return nil
    }

    let managedRoot = appSupport
        .appendingPathComponent("LocalFolders", isDirectory: true)
        .appendingPathComponent(safeLocalFolderName(folderName), isDirectory: true)
        .standardizedFileURL
    let managedURL = URL(fileURLWithPath: managedPath).standardizedFileURL
    guard managedURL.path.hasPrefix(managedRoot.path + "/") else { return nil }
    let relativePath = String(managedURL.path.dropFirst(managedRoot.path.count + 1))
    let sourceURL = sourceRoot.appendingPathComponent(relativePath).standardizedFileURL
    guard sourceURL.path.hasPrefix(sourceRoot.standardizedFileURL.path + "/") else { return nil }

    let didStartAccessing = sourceRoot.startAccessingSecurityScopedResource()
    defer {
        if didStartAccessing {
            sourceRoot.stopAccessingSecurityScopedResource()
        }
    }
    let temporaryURL = sourceURL.deletingLastPathComponent()
        .appendingPathComponent(".reader-\(UUID().uuidString).tmp")
    do {
        let fileManager = FileManager.default
        try fileManager.copyItem(at: managedURL, to: temporaryURL)
        _ = try fileManager.replaceItemAt(sourceURL, withItemAt: temporaryURL)
        let values = try sourceURL.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey])
        let fileSize = Int64(values.fileSize ?? 0)
        let modifiedAt = Int64((values.contentModificationDate?.timeIntervalSince1970 ?? 0) * 1000)
        return "\(fileSize)\t\(modifiedAt)"
    } catch {
        try? FileManager.default.removeItem(at: temporaryURL)
        return nil
    }
}

private struct ImportedFolderScan: Sendable {
    let files: [ImportedReaderFile]
    let succeeded: Bool
    let status: ImportedFolderScanStatus
    let detail: String

    init(
        files: [ImportedReaderFile],
        succeeded: Bool,
        status: ImportedFolderScanStatus? = nil,
        detail: String = ""
    ) {
        self.files = files
        self.succeeded = succeeded
        self.status = status ?? (succeeded ? .complete : .unavailable)
        self.detail = detail
    }
}

private func recordImportedFolderScan(
    bridge: ReaderIosBridge,
    folderName: String,
    scan: ImportedFolderScan
) {
    logFolderScan(
        "scan.recorded folder=\(folderName) succeeded=\(scan.succeeded) " +
            "status=\(scan.status.rawValue) files=\(scan.files.count) detail=\(scan.detail)",
        bridge: bridge
    )
    bridge.recordImportedFolder(
        folderName: folderName,
        fileNames: scan.files.map(\.name),
        filePaths: scan.files.map(\.path),
        contentIds: scan.files.map(\.contentId),
        relativePaths: scan.files.map(\.relativePath),
        fileSizes: scan.files.map { String($0.fileSize) },
        lastModifiedTimestamps: scan.files.map { String($0.lastModifiedTimestamp) },
        scanSucceeded: scan.succeeded,
        scanStatusRaw: scan.status.rawValue,
        scanDetail: scan.detail
    )
}

private enum FolderScanCopyError: Error {
    case hashFailed(String)

    var detail: String {
        switch self {
        case .hashFailed(let relative):
            return "hash_failed relative=\(relative)"
        }
    }
}

/// Enumerates a linked folder without copying it.
///
/// This replaces the previous whole-folder copy. The app does not need its
/// own duplicate of files the user already has on the device, and a copy-based
/// scan can never be cheap because the copy is the point. This one reads
/// metadata only — name, relative path, size, mtime — which is what Android's
/// `FolderSyncWorker.scanFolderFiles` does over SAF.
///
/// Filters mirror `FolderSyncWorker.scanFolderFiles`: dotfiles and the
/// sidecar directory are skipped so the sidecars never become books, and a
/// single unreadable child marks the pass PARTIAL rather than letting the
/// engine infer deletions from a view it could not see.
nonisolated private func scanImportedFolderInPlace(
    _ sourceURL: URL,
    folderName: String,
    isCancelled: @Sendable () -> Bool = { false }
) -> ImportedFolderScan {
    let didStartAccessing = sourceURL.startAccessingSecurityScopedResource()
    guard didStartAccessing else {
        localFolderScanLogger.error("scan.access_denied folder=\(folderName, privacy: .public)")
        return ImportedFolderScan(
            files: [],
            succeeded: false,
            status: .unavailable,
            detail: "access_denied startAccessingSecurityScopedResource=false"
        )
    }
    defer { sourceURL.stopAccessingSecurityScopedResource() }

    let fileManager = FileManager.default
    let resourceKeys: [URLResourceKey] = [
        .isRegularFileKey,
        .isDirectoryKey,
        .fileSizeKey,
        .contentModificationDateKey,
        .ubiquitousItemDownloadingStatusKey,
        .ubiquitousItemIsDownloadingKey,
    ]
    // Android skips dotfiles and the sidecar directory during recursion
    // (FolderSyncWorker.kt:927). The sidecar files themselves are dot-prefixed
    // JSON, so the per-file guards below never turn them into books.

    // Coordinate the enumeration so File Provider / iCloud materialises the
    // directory listing, mirroring Android's ContentResolver query which
    // forces the provider to publish entries. Scope is already held above and
    // stays held for the whole coordinated block.
    var coordError: NSError?
    var coordinatedSource: URL = sourceURL
    NSFileCoordinator().coordinate(readingItemAt: sourceURL, options: [], error: &coordError) { url in
        coordinatedSource = url
    }
    if let coordError {
        localFolderScanLogger.error("scan.coordinate_failed folder=\(folderName, privacy: .public) \(folderScanErrorDetail(coordError), privacy: .public)")
        // Fall through to direct enumeration: local On-My-iPhone folders need
        // no coordination, and failing the whole scan on a coordination miss
        // would regress them.
    }
    let sourcePrefix = coordinatedSource.standardizedFileURL.path

    var sawChildError = false
    var skippedCount = 0
    var firstSkipDetail = ""
    func noteSkipped(_ detail: String) {
        skippedCount += 1
        if firstSkipDetail.isEmpty { firstSkipDetail = String(detail.prefix(200)) }
    }

    guard let enumerator = fileManager.enumerator(
        at: coordinatedSource,
        includingPropertiesForKeys: resourceKeys,
        options: [.skipsHiddenFiles, .skipsPackageDescendants],
        errorHandler: { url, error in
            sawChildError = true
            let nsError = error as NSError
            let detail = "child=\(url.lastPathComponent) domain=\(nsError.domain) code=\(nsError.code)"
            if firstSkipDetail.isEmpty { firstSkipDetail = detail }
            localFolderScanLogger.error("scan.child_error folder=\(folderName, privacy: .public) \(detail, privacy: .public)")
            return true
        }
    ) else {
        localFolderScanLogger.error("scan.enumerator_nil folder=\(folderName, privacy: .public)")
        return ImportedFolderScan(files: [], succeeded: false, status: .unavailable, detail: "enumerator_nil")
    }

    var scanned: [ImportedReaderFile] = []
    var wasCancelled = false
    var rootFileCount = 0
    var nestedFileCount = 0
    var directoryCount = 0
    for case let itemURL as URL in enumerator {
        // Abort the walk rather than finishing a result nobody will apply.
        // Android does the same via its `isStopped` checks (FolderSyncWorker).
        if isCancelled() {
            wasCancelled = true
            break
        }
        do {
            let values = try itemURL.resourceValues(forKeys: Set(resourceKeys))
            let itemPath = itemURL.standardizedFileURL.path
            guard itemPath.hasPrefix(sourcePrefix + "/") else {
                noteSkipped("outside_root relative=\(itemURL.lastPathComponent)")
                continue
            }
            let relativePath = String(itemPath.dropFirst(sourcePrefix.count + 1))
            var directoryFlag = ObjCBool(false)
            let isDirectory = values.isDirectory == true || (
                values.isRegularFile == nil &&
                    fileManager.fileExists(atPath: itemPath, isDirectory: &directoryFlag) &&
                    directoryFlag.boolValue
            )
            if isDirectory {
                directoryCount += 1
                // The enumerator already descends; directory entries are not
                // books themselves. Sidecars live under a directory Android
                // prunes too.
                continue
            }
            // A File Provider (Dropbox, other third-party providers) can omit
            // `.isRegularFileKey` for an item it has not materialised. This
            // used to `continue` for every such child, so a Dropbox folder
            // whose nested books were not locally realised imported only its
            // root files. Treat "not a directory" as a candidate file and let
            // the shared library filter by supported type; only an explicit
            // non-regular entry (symlink, socket, …) is skipped.
            if values.isRegularFile == false { continue }
            // Sidecars and the app's own temp files are dot-prefixed; skip them
            // the way Android does so they never become books.
            guard !itemURL.lastPathComponent.hasPrefix(".") else { continue }
            guard !itemURL.lastPathComponent.lowercased().hasSuffix(".json") else { continue }
            // iCloud / File Provider stub: entry listed but bytes not local
            // yet. Trigger download and mark PARTIAL (Android parity: never
            // infer deletions from a view it could not see). Next foreground
            // rescan picks the file up once materialised. `.downloaded` is
            // readable locally (possibly an older version), so only
            // `.notDownloaded` is skipped.
            if let status = try? itemURL.resourceValues(forKeys: [.ubiquitousItemDownloadingStatusKey]).ubiquitousItemDownloadingStatus,
               status == .notDownloaded {
                try? fileManager.startDownloadingUbiquitousItem(at: itemURL)
                sawChildError = true
                noteSkipped("not_downloaded relative=\(relativePath) status=\(status.rawValue)")
                localFolderScanLogger.info("scan.not_downloaded folder=\(folderName, privacy: .public) relative=\(relativePath, privacy: .public)")
                continue
            }
            if relativePath.contains("/") { nestedFileCount += 1 } else { rootFileCount += 1 }
            scanned.append(
                ImportedReaderFile(
                    name: itemURL.lastPathComponent,
                    // The book keeps a provider ref, not this absolute path: the
                    // app container moves, and a provider path is only valid
                    // while its scope is held.
                    path: encodedFolderBookRef(folderName: folderName, relativePath: relativePath),
                    // No content hash: hashing every file on every scan is the
                    // cost this change exists to remove. Android's folder scan
                    // does not hash either.
                    contentId: "",
                    relativePath: relativePath,
                    fileSize: Int64(values.fileSize ?? 0),
                    lastModifiedTimestamp: Int64(
                        (values.contentModificationDate?.timeIntervalSince1970 ?? 0) * 1000
                    )
                )
            )
        } catch {
            let detail: String
            if let copyError = error as? FolderScanCopyError {
                detail = copyError.detail
            } else {
                detail = folderScanErrorDetail(error)
            }
            noteSkipped(detail)
            localFolderScanLogger.error("scan.file_skipped folder=\(folderName, privacy: .public) \(detail, privacy: .public)")
        }
    }

    if wasCancelled {
        localFolderScanLogger.info("scan.cancelled folder=\(folderName, privacy: .public) seen=\(scanned.count, privacy: .public)")
        return ImportedFolderScan(
            files: [],
            succeeded: false,
            status: .unavailable,
            detail: "cancelled after \(scanned.count) entries"
        )
    }

    let isPartial = sawChildError || skippedCount > 0
    let status: ImportedFolderScanStatus = isPartial ? .partial : .complete
    let detail = isPartial ? "partial skipped=\(skippedCount) first=\(firstSkipDetail)" : ""
    localFolderScanLogger.info(
        "scan.succeeded folder=\(folderName, privacy: .public) status=\(status.rawValue, privacy: .public) files=\(scanned.count, privacy: .public) root=\(rootFileCount, privacy: .public) nested=\(nestedFileCount, privacy: .public) dirs=\(directoryCount, privacy: .public) skipped=\(skippedCount, privacy: .public) in_place=true"
    )
    return ImportedFolderScan(files: scanned, succeeded: true, status: status, detail: detail)
}

/// Scheme for a book that lives in a linked folder, matching Kotlin's
/// `SharedIosBookSourceRef.providerScheme`. The Kotlin side owns the decoder;
/// this must stay byte-compatible with it, including the percent-encoding.
private let folderBookRefScheme = "ios-folder-book://"

/// Percent-encodes a single path segment. Lossless by necessity: a folder name
/// is arbitrary user text, and a lossy scheme would make a ref resolve to a
/// *different* folder, which reads the wrong book rather than failing.
/// Keep in sync with `SharedIosBookSourceRef.encodeComponent`.
private func encodeRefComponent(_ value: String) -> String {
    let allowed = Set("ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._")
    var out = ""
    for byte in Array(value.utf8) {
        let scalar = Character(UnicodeScalar(byte))
        if allowed.contains(scalar) {
            out.append(scalar)
        } else {
            out.append(String(format: "%%%02X", byte))
        }
    }
    return out.isEmpty ? "%20" : out
}

nonisolated private func encodedFolderBookRef(folderName: String, relativePath: String) -> String {
    let normalized = relativePath
        .split(separator: "/")
        .filter { !$0.isEmpty && $0 != "." }
        .joined(separator: "/")
    return folderBookRefScheme + encodeRefComponent(folderName) + "/" + normalized
}

/// Legacy whole-folder copy, retained but no longer called.
///
/// `scanImportedFolderInPlace` replaced this: it enumerates without copying, so
/// the app no longer keeps a second copy of files the user already has on the
/// device. This stays until the in-place path has proven itself across a
/// release, because it is the fallback that restores a folder from a backup if
/// the ref migration turns out to be wrong. Delete it with the managed copy
/// cleanup in the migration phase, not before.
nonisolated private func copyImportedFolderToAppSupport(_ sourceURL: URL, folderName: String? = nil) -> ImportedFolderScan {
    let name = folderName ?? sourceURL.lastPathComponent
    let didStartAccessing = sourceURL.startAccessingSecurityScopedResource()
    guard didStartAccessing else {
        localFolderScanLogger.error("scan.access_denied folder=\(name, privacy: .public)")
        return ImportedFolderScan(
            files: [],
            succeeded: false,
            status: .unavailable,
            detail: "access_denied startAccessingSecurityScopedResource=false"
        )
    }
    defer {
        sourceURL.stopAccessingSecurityScopedResource()
    }

    var pendingStagingRoot: URL?
    do {
        let fileManager = FileManager.default
        let appSupport = try fileManager.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
        )
        let folderRoot = appSupport
            .appendingPathComponent("LocalFolders", isDirectory: true)
            .appendingPathComponent(safeLocalFolderName(name), isDirectory: true)
        let stagingRoot = folderRoot.deletingLastPathComponent()
            .appendingPathComponent(".\(folderRoot.lastPathComponent)-\(UUID().uuidString).staging", isDirectory: true)
        pendingStagingRoot = stagingRoot
        try fileManager.createDirectory(at: stagingRoot, withIntermediateDirectories: true)

        let resourceKeys: [URLResourceKey] = [
            .isRegularFileKey,
            .isDirectoryKey,
            .fileSizeKey,
            .contentModificationDateKey
        ]
        // A single unreadable child must not discard the whole folder (Android
        // marks the same situation PARTIAL). Keep going and let the engine
        // keep books the partial pass could not see.
        var sawChildError = false
        var skippedCount = 0
        var firstSkipDetail = ""
        func noteSkipped(_ detail: String) {
            skippedCount += 1
            if firstSkipDetail.isEmpty { firstSkipDetail = String(detail.prefix(200)) }
        }
        guard let enumerator = fileManager.enumerator(
            at: sourceURL,
            includingPropertiesForKeys: resourceKeys,
            options: [.skipsHiddenFiles, .skipsPackageDescendants],
            errorHandler: { url, error in
                sawChildError = true
                let nsError = error as NSError
                let detail = "child=\(url.lastPathComponent) domain=\(nsError.domain) code=\(nsError.code)"
                if firstSkipDetail.isEmpty { firstSkipDetail = detail }
                localFolderScanLogger.error("scan.child_error folder=\(name, privacy: .public) \(detail, privacy: .public)")
                return true
            }
        ) else {
            try? fileManager.removeItem(at: stagingRoot)
            pendingStagingRoot = nil
            localFolderScanLogger.error("scan.enumerator_nil folder=\(name, privacy: .public)")
            return ImportedFolderScan(files: [], succeeded: false, status: .unavailable, detail: "enumerator_nil")
        }

        var imported: [ImportedReaderFile] = []
        for case let itemURL as URL in enumerator {
            do {
                let values = try itemURL.resourceValues(forKeys: Set(resourceKeys))
                let relativePath = itemURL.path.replacingOccurrences(
                    of: sourceURL.path + "/",
                    with: "",
                    options: [.anchored]
                )
                let stagingURL = stagingRoot.appendingPathComponent(relativePath)
                let destinationURL = folderRoot.appendingPathComponent(relativePath)
                if values.isDirectory == true {
                    try fileManager.createDirectory(at: stagingURL, withIntermediateDirectories: true)
                } else if values.isRegularFile == true {
                    try fileManager.createDirectory(
                        at: stagingURL.deletingLastPathComponent(),
                        withIntermediateDirectories: true
                    )
                    try fileManager.copyItem(at: itemURL, to: stagingURL)
                    guard let contentId = sha256FileId(stagingURL) else {
                        try? fileManager.removeItem(at: stagingURL)
                        throw FolderScanCopyError.hashFailed(relativePath)
                    }
                    imported.append(
                        ImportedReaderFile(
                            name: itemURL.lastPathComponent,
                            path: destinationURL.path,
                            contentId: contentId,
                            relativePath: relativePath,
                            fileSize: Int64(values.fileSize ?? 0),
                            lastModifiedTimestamp: Int64(
                                (values.contentModificationDate?.timeIntervalSince1970 ?? 0) * 1000
                            )
                        )
                    )
                }
            } catch {
                let detail: String
                if let copyError = error as? FolderScanCopyError {
                    detail = copyError.detail
                } else {
                    detail = folderScanErrorDetail(error)
                }
                noteSkipped(detail)
                localFolderScanLogger.error("scan.file_skipped folder=\(name, privacy: .public) \(detail, privacy: .public)")
            }
        }
        let isPartial = sawChildError || skippedCount > 0
        let status: ImportedFolderScanStatus = isPartial ? .partial : .complete
        let detail = isPartial ? "partial skipped=\(skippedCount) first=\(firstSkipDetail)" : ""
        // Swap the staging copy into place without ever destroying the previous
        // managed copy on failure: move the old directory aside first, so a
        // failed second rename can restore it and "keeping the previous scan"
        // stays true. `replaceItemAt` on a directory can remove the
        // destination and then fail, which deleted books out from under the
        // library rows that still reference them.
        if fileManager.fileExists(atPath: folderRoot.path) {
            let backupRoot = folderRoot.deletingLastPathComponent()
                .appendingPathComponent(".\(folderRoot.lastPathComponent)-\(UUID().uuidString).backup", isDirectory: true)
            do {
                try fileManager.moveItem(at: folderRoot, to: backupRoot)
            } catch {
                try? fileManager.removeItem(at: stagingRoot)
                pendingStagingRoot = nil
                let swapDetail = "swap_backup_failed \(folderScanErrorDetail(error))"
                localFolderScanLogger.error("scan.swap_failed folder=\(name, privacy: .public) \(swapDetail, privacy: .public)")
                return ImportedFolderScan(files: [], succeeded: false, status: .unavailable, detail: swapDetail)
            }
            do {
                try fileManager.moveItem(at: stagingRoot, to: folderRoot)
                pendingStagingRoot = nil
                try? fileManager.removeItem(at: backupRoot)
            } catch {
                let swapDetail = "swap_failed \(folderScanErrorDetail(error))"
                if fileManager.fileExists(atPath: folderRoot.path) {
                    try? fileManager.removeItem(at: folderRoot)
                }
                do {
                    try fileManager.moveItem(at: backupRoot, to: folderRoot)
                    try? fileManager.removeItem(at: stagingRoot)
                    pendingStagingRoot = nil
                    localFolderScanLogger.error("scan.swap_restored folder=\(name, privacy: .public) \(swapDetail, privacy: .public)")
                    return ImportedFolderScan(
                        files: [],
                        succeeded: false,
                        status: .unavailable,
                        detail: "\(swapDetail) restored_previous"
                    )
                } catch {
                    let restoreDetail = "\(swapDetail) restore_failed \(folderScanErrorDetail(error))"
                    localFolderScanLogger.error("scan.swap_failed folder=\(name, privacy: .public) \(restoreDetail, privacy: .public)")
                    return ImportedFolderScan(files: [], succeeded: false, status: .unavailable, detail: restoreDetail)
                }
            }
        } else {
            do {
                try fileManager.moveItem(at: stagingRoot, to: folderRoot)
                pendingStagingRoot = nil
            } catch {
                try? fileManager.removeItem(at: stagingRoot)
                pendingStagingRoot = nil
                let swapDetail = "first_move_failed \(folderScanErrorDetail(error))"
                localFolderScanLogger.error("scan.swap_failed folder=\(name, privacy: .public) \(swapDetail, privacy: .public)")
                return ImportedFolderScan(files: [], succeeded: false, status: .unavailable, detail: swapDetail)
            }
        }
        localFolderScanLogger.info("scan.succeeded folder=\(name, privacy: .public) status=\(status.rawValue, privacy: .public) files=\(imported.count, privacy: .public) skipped=\(skippedCount, privacy: .public)")
        return ImportedFolderScan(files: imported, succeeded: true, status: status, detail: detail)
    } catch {
        if let pendingStagingRoot {
            try? FileManager.default.removeItem(at: pendingStagingRoot)
        }
        let scanDetail = "copy_failed \(folderScanErrorDetail(error))"
        localFolderScanLogger.error("scan.failed folder=\(name, privacy: .public) \(scanDetail, privacy: .public)")
        return ImportedFolderScan(files: [], succeeded: false, status: .unavailable, detail: scanDetail)
    }
}

/// Audiobook folder imports are app-owned files, matching Android's
/// AudiobookImporter.importFolder semantics. They must not become a generic
/// synced folder (which would also import EPUB/PDF files and remove audio on
/// folder-bookmark deletion).
nonisolated private func copyImportedAudiobookFolderToAppSupport(_ sourceURL: URL) -> ImportedFolderScan {
    let didStartAccessing = sourceURL.startAccessingSecurityScopedResource()
    defer {
        if didStartAccessing {
            sourceURL.stopAccessingSecurityScopedResource()
        }
    }

    let audiobookExtensions: Set<String> = ["mp3", "m4a", "m4b", "aac", "ogg", "opus", "flac"]
    do {
        let fileManager = FileManager.default
        let appSupport = try fileManager.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
        )
        let importsRoot = appSupport
            .appendingPathComponent("Imports", isDirectory: true)
            .appendingPathComponent("Audiobooks-\(UUID().uuidString)", isDirectory: true)
        try fileManager.createDirectory(at: importsRoot, withIntermediateDirectories: true)
        let resourceKeys: [URLResourceKey] = [
            .isRegularFileKey,
            .isDirectoryKey,
            .fileSizeKey,
            .contentModificationDateKey,
        ]
        var enumerationFailed = false
        guard let enumerator = fileManager.enumerator(
            at: sourceURL,
            includingPropertiesForKeys: resourceKeys,
            options: [.skipsHiddenFiles, .skipsPackageDescendants],
            errorHandler: { _, _ in
                enumerationFailed = true
                return false
            }
        ) else {
            return ImportedFolderScan(files: [], succeeded: false)
        }

        var imported: [ImportedReaderFile] = []
        for case let itemURL as URL in enumerator {
            let values = try itemURL.resourceValues(forKeys: Set(resourceKeys))
            guard values.isRegularFile == true else { continue }
            guard audiobookExtensions.contains(itemURL.pathExtension.lowercased()) else { continue }
            let relativePath = itemURL.path.replacingOccurrences(
                of: sourceURL.path + "/",
                with: "",
                options: [.anchored]
            )
            let destinationURL = importsRoot.appendingPathComponent(relativePath)
            try fileManager.createDirectory(
                at: destinationURL.deletingLastPathComponent(),
                withIntermediateDirectories: true
            )
            try fileManager.copyItem(at: itemURL, to: destinationURL)
            guard let contentId = sha256FileId(destinationURL) else {
                try? fileManager.removeItem(at: destinationURL)
                enumerationFailed = true
                break
            }
            imported.append(
                ImportedReaderFile(
                    name: itemURL.lastPathComponent,
                    path: destinationURL.path,
                    contentId: contentId,
                    relativePath: relativePath,
                    fileSize: Int64(values.fileSize ?? 0),
                    lastModifiedTimestamp: Int64(
                        (values.contentModificationDate?.timeIntervalSince1970 ?? 0) * 1000
                    )
                )
            )
        }
        guard !enumerationFailed else {
            try? fileManager.removeItem(at: importsRoot)
            return ImportedFolderScan(files: [], succeeded: false)
        }
        return ImportedFolderScan(files: imported, succeeded: true)
    } catch {
        return ImportedFolderScan(files: [], succeeded: false)
    }
}

/// Resolves a linked folder's root path for the Kotlin side, holding the
/// security scope for the duration of the call. Kotlin cannot read the
/// bookmark itself, so this is the bridge that lets an in-place book ref
/// (`ios-folder-book://<folder>/<relative path>`) become a real path.
///
/// The scope is released when this returns. That is correct for enumeration,
/// stat and hashing, but a long-lived read (a PDF keeps its fd for the whole
/// session) must hold a scope token instead — see `IosFolderScopeRegistry`.
nonisolated func resolveImportedFolderPath(_ folderName: String, bridge: ReaderIosBridge? = nil) -> String? {
    guard let bookmark = UserDefaults.standard
        .dictionary(forKey: importedFolderBookmarksKey)?[folderName] as? Data else {
        logFolderScan("ref.resolve_no_bookmark folder=\(folderName)", bridge: bridge)
        return nil
    }
    var isStale = false
    let url: URL
    do {
        url = try URL(
            resolvingBookmarkData: bookmark,
            // `.withSecurityScope` is macOS-only (API_UNAVAILABLE(ios)); on iOS the
            // bookmark carries an implicit ephemeral scope.
            options: [.withoutUI, .withoutImplicitStartAccessing],
            relativeTo: nil,
            bookmarkDataIsStale: &isStale
        )
    } catch {
        logFolderScan("ref.resolve_failed folder=\(folderName) \(folderScanErrorDetail(error))", bridge: bridge)
        return nil
    }
    guard url.startAccessingSecurityScopedResource() else {
        // A resolved-but-unscoped URL is worse than none: reads through it can
        // silently return nothing, so report the folder as unreachable.
        logFolderScan("ref.resolve_access_denied folder=\(folderName) stale=\(isStale)", bridge: bridge)
        return nil
    }
    defer { url.stopAccessingSecurityScopedResource() }
    return url.standardizedFileURL.path
}

nonisolated private func safeLocalFolderName(_ name: String) -> String {
    let cleaned = name.replacingOccurrences(of: "/", with: "_").trimmingCharacters(in: .whitespacesAndNewlines)
    return cleaned.isEmpty ? "Imported Folder" : cleaned
}

private struct ImportedReaderFile: Sendable {
    let name: String
    let path: String
    let contentId: String
    let relativePath: String
    let fileSize: Int64
    let lastModifiedTimestamp: Int64
}

nonisolated private func sha256FileId(_ url: URL) -> String? {
    guard let handle = try? FileHandle(forReadingFrom: url) else { return nil }
    defer { try? handle.close() }
    var hasher = SHA256()
    do {
        while true {
            let data = try handle.read(upToCount: 1024 * 1024) ?? Data()
            if data.isEmpty { break }
            hasher.update(data: data)
        }
        return hasher.finalize().map { String(format: "%02x", $0) }.joined()
    } catch {
        return nil
    }
}

nonisolated private func copyImportedFileToAppSupport(_ sourceURL: URL, directoryName: String) -> ImportedReaderFile? {
    let didStartAccessing = sourceURL.startAccessingSecurityScopedResource()
    defer {
        if didStartAccessing {
            sourceURL.stopAccessingSecurityScopedResource()
        }
    }

    do {
        let fileManager = FileManager.default
        let appSupport = try fileManager.url(
            for: .applicationSupportDirectory,
            in: .userDomainMask,
            appropriateFor: nil,
            create: true
        )
        let importsDirectory = appSupport.appendingPathComponent(directoryName, isDirectory: true)
        try fileManager.createDirectory(at: importsDirectory, withIntermediateDirectories: true)

        let fileName = sourceURL.lastPathComponent
        let destinationURL = importsDirectory.appendingPathComponent(uniqueImportedFileName(fileName))
        if fileManager.fileExists(atPath: destinationURL.path) {
            try fileManager.removeItem(at: destinationURL)
        }
        try fileManager.copyItem(at: sourceURL, to: destinationURL)
        guard let contentId = sha256FileId(destinationURL) else {
            try? fileManager.removeItem(at: destinationURL)
            return nil
        }
        let values = try destinationURL.resourceValues(forKeys: [.fileSizeKey, .contentModificationDateKey])
        return ImportedReaderFile(
            name: fileName,
            path: destinationURL.path,
            contentId: contentId,
            relativePath: fileName,
            fileSize: Int64(values.fileSize ?? 0),
            lastModifiedTimestamp: Int64(
                (values.contentModificationDate?.timeIntervalSince1970 ?? 0) * 1000
            )
        )
    } catch {
        return nil
    }
}

nonisolated private func copyExternalFileToTemporaryStorage(_ sourceURL: URL, requestId: String) -> ImportedReaderFile? {
    let fileManager = FileManager.default
    var requestDirectory: URL?
    var keepRequestDirectory = false
    defer {
        if !keepRequestDirectory, let requestDirectory {
            try? fileManager.removeItem(at: requestDirectory)
        }
    }
    let didStartAccessing = sourceURL.startAccessingSecurityScopedResource()
    defer {
        if didStartAccessing {
            sourceURL.stopAccessingSecurityScopedResource()
        }
    }
    do {
        let rootDirectory = fileManager.temporaryDirectory.appendingPathComponent("ExternalOpen", isDirectory: true)
        let safeRequestId = requestId.replacingOccurrences(of: "/", with: "_")
        let directory = rootDirectory.appendingPathComponent(safeRequestId, isDirectory: true)
        requestDirectory = directory
        try fileManager.createDirectory(at: directory, withIntermediateDirectories: true)
        let destination = directory.appendingPathComponent(uniqueImportedFileName(sourceURL.lastPathComponent))
        let sourceModifiedAt = (try? sourceURL.resourceValues(forKeys: [.contentModificationDateKey]))?
            .contentModificationDate ?? Date()
        try fileManager.copyItem(at: sourceURL, to: destination)
        // `copyItem` keeps the source's modification date, so a book opened from
        // another app landed here with its original (possibly years old) date and
        // the startup orphan sweep (`sweepStaleTemporaryFiles`, 1h threshold)
        // deleted the freshly staged copy. That is why external opens of books
        // that were already imported worked (they resolve to the Application
        // Support copy, which is never swept) while fresh opens failed with a
        // missing-file error once the sweep ran. Android always stages a newly
        // written copy, so stamp the staged file's date and keep the source's
        // date only in the metadata we report.
        try? fileManager.setAttributes([.modificationDate: Date()], ofItemAtPath: destination.path)
        guard let contentId = sha256FileId(destination) else {
            return nil
        }
        let values = try destination.resourceValues(forKeys: [.fileSizeKey])
        keepRequestDirectory = true
        return ImportedReaderFile(
            name: sourceURL.lastPathComponent,
            path: destination.path,
            contentId: contentId,
            relativePath: sourceURL.lastPathComponent,
            fileSize: Int64(values.fileSize ?? 0),
            lastModifiedTimestamp: Int64(sourceModifiedAt.timeIntervalSince1970 * 1000)
        )
    } catch {
        return nil
    }
}

nonisolated private func uniqueImportedFileName(_ fileName: String) -> String {
    let source = URL(fileURLWithPath: fileName)
    let baseName = source.deletingPathExtension().lastPathComponent
    let fileExtension = source.pathExtension
    let suffix = UUID().uuidString.prefix(8)
    if fileExtension.isEmpty {
        return "\(baseName)-\(suffix)"
    }
    return "\(baseName)-\(suffix).\(fileExtension)"
}

/// Startup orphan sweep (Android `MainViewModel.sweepOrphanedCache` parity,
/// temp-only): removes crash-orphaned `tmp/ExternalOpen/<requestId>/`
/// staging directories older than 1 hour (Android's
/// `deleteStaleTemporaryBookDirs(1h)` threshold) and PDF share/save staging
/// copies older than 24h (Android `AndroidShareArtifactManager`
/// `DEFAULT_TTL_MILLIS`; the share sheet / document picker has no completion
/// callback, so copies are retained with a bounded TTL instead of immediate
/// deletion).
/// Library storage (`Imports/`, `LocalFolders/`) is never touched: those
/// files ARE the library, and Android only sweeps cache/tmp patterns too.
/// The pending-external-removal drain already runs in Kotlin startup state
/// (`loadPendingIosExternalFileRemoval`), mirroring Android's
/// `cleanupPendingExternalFileRemovals`.
private func sweepStaleTemporaryFiles(maxAge: TimeInterval = 3600) {
    let fileManager = FileManager.default
    let cutoff = Date().addingTimeInterval(-maxAge)
    let shareCutoff = Date().addingTimeInterval(-86400)
    func removeIfStale(_ url: URL, cutoff: Date = Date().addingTimeInterval(-3600)) {
        guard let modified = try? url.resourceValues(forKeys: [.contentModificationDateKey]).contentModificationDate,
              modified < cutoff else { return }
        try? fileManager.removeItem(at: url)
    }
    let tempRoot = fileManager.temporaryDirectory
    // External-open staging from crashed or expired share intents. No request
    // is in flight at cold start, so any entry older than the cutoff is an
    // orphan; content-hashed library copies live under Application Support.
    let externalOpen = tempRoot.appendingPathComponent("ExternalOpen", isDirectory: true)
    if let entries = try? fileManager.contentsOfDirectory(
        at: externalOpen,
        includingPropertiesForKeys: [.contentModificationDateKey],
        options: [.skipsHiddenFiles]
    ) {
        for entry in entries { removeIfStale(entry, cutoff: cutoff) }
    }
    // Leftover nested staging dirs from an earlier layout
    // (`tmp/shared_files/share-<UUID>/`); flat staging replaced them because
    // `UIActivityViewController` item loading fails for the nested path.
    let shareRoot = tempRoot.appendingPathComponent("shared_files", isDirectory: true)
    if let entries = try? fileManager.contentsOfDirectory(
        at: shareRoot,
        includingPropertiesForKeys: [.contentModificationDateKey],
        options: [.skipsHiddenFiles]
    ) {
        for entry in entries where entry.lastPathComponent.hasPrefix("share-") {
            removeIfStale(entry, cutoff: shareCutoff)
        }
    }
    // One-shot PDF share/save copies (Kotlin `IosShareArtifactManager`): flat
    // `tmp/<base>[_annotated]_NNNN.pdf` plus legacy `tmp/reader-export-*`.
    // The share sheet consumes them immediately, so survivors are crash leftovers.
    // Match the 4-digit suffix without NSRegularExpression: `<name>_NNNN.pdf`.
    func isStagedPdfCopy(_ name: String) -> Bool {
        guard name.hasSuffix(".pdf") else { return false }
        if name.hasPrefix("reader-export-") { return true }
        let stem = name.dropLast(4)
        guard stem.count > 6 else { return false }
        let suffix = stem.suffix(5)
        guard suffix.first == "_" else { return false }
        return suffix.dropFirst().allSatisfy { $0.isNumber }
    }
    if let entries = try? fileManager.contentsOfDirectory(
        at: tempRoot,
        includingPropertiesForKeys: [.contentModificationDateKey],
        options: [.skipsHiddenFiles]
    ) {
        for entry in entries where isStagedPdfCopy(entry.lastPathComponent) {
            removeIfStale(entry, cutoff: shareCutoff)
        }
    }
}

private struct ReaderComposeHost: UIViewControllerRepresentable {
    let bridge: ReaderIosBridge
    @Binding var isSystemUiHidden: Bool
    let onImportBooks: () -> Void
    let onImportAudiobookFile: () -> Void
    let onImportAudiobookMultiple: () -> Void
    let onImportAudiobookFolder: () -> Void
    let onImportFolder: () -> Void
    let onRefreshFolders: () -> Void
    let onImportFonts: () -> Void
    let onImportCover: () -> Void
    let onRemoveFolder: (String) -> Void

    func makeUIViewController(context: Context) -> UIViewController {
        let composeController = ReaderIosAppKt.readerComposeViewController(
            bridge: bridge,
            onImportBooks: onImportBooks,
            onImportAudiobookFile: onImportAudiobookFile,
            onImportAudiobookMultiple: onImportAudiobookMultiple,
            onImportAudiobookFolder: onImportAudiobookFolder,
            onImportFolder: onImportFolder,
            onRefreshFolders: onRefreshFolders,
            onImportFonts: onImportFonts,
            onImportCover: onImportCover,
            onRemoveFolder: onRemoveFolder
        )
        let hostController = ReaderStatusBarHostController(content: composeController)
        hostController.onDeviceLayoutChange = { foldPresent, foldActive, left, top, width, height, columnWidth, columnTop, columnOnTrailing, isDuoDevice in
            bridge.updateIosDeviceLayout(
                foldPresent: foldPresent,
                foldActive: foldActive,
                foldLeftFraction: left,
                foldTopFraction: top,
                foldWidthFraction: width,
                foldHeightFraction: height,
                controlColumnWidthFraction: columnWidth,
                controlColumnTopFraction: columnTop,
                controlColumnOnTrailing: columnOnTrailing,
                isDuoDevice: isDuoDevice
            )
        }
        bridge.setSystemUiHandler { statusHidden, navigationHidden, lightContent, backgroundArgb in
            DispatchQueue.main.async {
                isSystemUiHidden = statusHidden.boolValue
            }
            hostController.updateSystemUi(
                statusHidden: statusHidden.boolValue,
                navigationHidden: navigationHidden.boolValue,
                lightContent: lightContent.boolValue,
                backgroundArgb: backgroundArgb.int64Value
            )
        }
        bridge.setOrientationHandler { mode in
            hostController.updateReaderOrientation(mode: mode.int32Value)
        }
        return hostController
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
    }
}

private final class ReaderStatusBarHostController: UIViewController {
    private let contentController: UIViewController
    private var hidesStatusBar = false
    private var hidesHomeIndicator = false
    private var usesLightStatusBarContent = false
    private var readerOrientationMode: Int32 = 0
    private var pencilInteraction: UIPencilInteraction?

    /// Reports iPhone Duo fold geometry and the system's side control column to the shared
    /// layer. Values are fractions of the window so nothing has to be converted between
    /// points and dp in Kotlin.
    var onDeviceLayoutChange: ((_ foldPresent: Bool, _ foldActive: Bool, _ left: Double, _ top: Double, _ width: Double, _ height: Double, _ columnWidth: Float, _ columnTop: Float, _ columnOnTrailing: Bool, _ isDuoDevice: Bool) -> Void)?

    init(content: UIViewController) {
        self.contentController = content
        super.init(nibName: nil, bundle: nil)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    override func viewDidLoad() {
        super.viewDidLoad()
        IosPencilShortcutKt.resetIosPencilEraserOverride()
        addChild(contentController)
        contentController.view.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(contentController.view)
        // The Compose window is always edge-to-edge like Android's
        // enableEdgeToEdge: screens paint their own backgrounds beneath the
        // transparent system bars instead of the host insetting the content.
        NSLayoutConstraint.activate([
            contentController.view.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            contentController.view.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            contentController.view.topAnchor.constraint(equalTo: view.topAnchor),
            contentController.view.bottomAnchor.constraint(equalTo: view.bottomAnchor)
        ])
        contentController.didMove(toParent: self)

        // UIPencilInteraction is the public UIKit surface for Pencil side
        // gestures. Installing it on the stable host (instead of the Compose
        // view) keeps it alive across reader navigation and split panes.
        let interaction = UIPencilInteraction()
        interaction.delegate = self
        view.addInteraction(interaction)
        pencilInteraction = interaction

        // SwiftUI resolves the scene's status bar appearance before this child
        // is attached, so the first frame renders without any bar content until
        // an explicit appearance update is requested.
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            setNeedsStatusBarAppearanceUpdate()
            setNeedsUpdateOfHomeIndicatorAutoHidden()
        }
    }

    override func viewDidLayoutSubviews() {
        super.viewDidLayoutSubviews()
        publishDeviceLayout()
    }

    /// iPhone Duo is the only iPhone whose view exposes a fold *division* reserved region,
    /// so its presence is a capability signal rather than a size or idiom guess. It is
    /// queried including inactive regions because it is still present when the device is
    /// flat. Pre-27.1 SDKs and every non-phone idiom report a plain single-screen device.
    private func publishDeviceLayout() {
        guard let emit = onDeviceLayoutChange else { return }
        let singleScreen = { emit(false, false, 0, 0, 0, 0, 0, 0, true, false) }
        guard UIDevice.current.userInterfaceIdiom == .phone, #available(iOS 27.1, *) else {
            return singleScreen()
        }
        let bounds = view.bounds
        guard bounds.width > 0, bounds.height > 0 else { return singleScreen() }

        // Duo is the only iPhone that reports reserved regions: a fold *division* on the
        // inner display, and the camera / Dynamic Island *occlusion* on the outer display.
        // Either one means this is a Duo display, which is the capability the rail is
        // gated on. No other iPhone reports either, so this cannot false-positive.
        let fold = view.reservedRegions(kind: .division, options: .includeInactive).first
        let occlusions = view.reservedRegions(kind: .occlusion, options: .includeInactive)
        guard fold != nil || !occlusions.isEmpty else { return singleScreen() }

        // The system's side control column: the Dynamic Island and status bar share the
        // display's trailing edge with the app's rail, so the app must leave room for the
        // status area at the top of that column and put its rail on the same edge. In
        // portrait the status bar runs across the top instead, and only its right-hand
        // slice sits over the column.
        //
        // The safe-area insets describe the column exactly (the trailing inset measures
        // 84pt on both Duo displays, which is Apple's vertical-bar width), and a leading
        // inset means the app is in the left half of Split View and the column has moved
        // to the leading edge. The status area's *depth* is not queryable: the side status
        // bar's `statusBarFrame` is a degenerate rect and the safe area's top inset is 0
        // because the status is not at the top. Reserve the platform's own occlusion (the
        // camera + island block on the outer display, measured 174pt deep) and Apple's
        // published status depth (24 + 86pt) on the inner display, where the camera is
        // hidden and reports nothing.
        let window = view.window
        let windowBounds = window?.bounds ?? bounds
        let safeArea = window?.safeAreaInsets ?? .zero
        let sideColumnWidth = max(safeArea.left, safeArea.right)
        // Only occlusions anchored at the very top belong to the status/island block. The
        // inner display also reports one lower down (measured y 215-273 in portrait) that
        // has nothing to do with the top of the column; taking its maxY pushed the rail's
        // first item a third of the way down the display.
        let topAnchoredOcclusions = occlusions.filter { $0.frame.minY <= 1 }
        let occlusionBottom = topAnchoredOcclusions.map { $0.frame.maxY }.max() ?? 0
        let statusDepth: CGFloat = sideColumnWidth > 0 ? 110 : 0
        let topReserve = max(safeArea.top, max(occlusionBottom, statusDepth))
        let columnOnTrailing = safeArea.left <= safeArea.right

        emit(
            fold != nil,
            fold?.isActive ?? false,
            Double((fold?.frame.minX ?? 0) / bounds.width),
            Double((fold?.frame.minY ?? 0) / bounds.height),
            Double((fold?.frame.width ?? 0) / bounds.width),
            Double((fold?.frame.height ?? 0) / bounds.height),
            Float(sideColumnWidth / windowBounds.width),
            Float(topReserve / windowBounds.height),
            columnOnTrailing,
            true
        )
    }

    override var prefersStatusBarHidden: Bool { hidesStatusBar }
    override var prefersHomeIndicatorAutoHidden: Bool { hidesHomeIndicator }
    override var preferredStatusBarUpdateAnimation: UIStatusBarAnimation { .fade }

    // Android parity: the shared bridge always publishes an explicit style —
    // the app theme drives it on home/library and reader themes drive it while
    // reading — so the bar icons always contrast with the surface beneath.
    override var preferredStatusBarStyle: UIStatusBarStyle {
        usesLightStatusBarContent ? .lightContent : .darkContent
    }

    override var supportedInterfaceOrientations: UIInterfaceOrientationMask {
        switch readerOrientationMode {
        case 1: return .portrait
        case 2: return .landscape
        default: return .all
        }
    }

    func updateReaderOrientation(mode: Int32) {
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            readerOrientationMode = mode
            setNeedsUpdateOfSupportedInterfaceOrientations()
            guard let windowScene = view.window?.windowScene else { return }
            let preferences = UIWindowScene.GeometryPreferences.iOS(interfaceOrientations: supportedInterfaceOrientations)
            windowScene.requestGeometryUpdate(preferences)
        }
    }

    func updateSystemUi(
        statusHidden: Bool,
        navigationHidden: Bool,
        lightContent: Bool,
        backgroundArgb: Int64
    ) {
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            hidesStatusBar = statusHidden
            hidesHomeIndicator = navigationHidden
            usesLightStatusBarContent = lightContent
            let bits = UInt64(bitPattern: backgroundArgb)
            let red = CGFloat((bits >> 16) & 0xFF) / 255
            let green = CGFloat((bits >> 8) & 0xFF) / 255
            let blue = CGFloat(bits & 0xFF) / 255
            let alpha = CGFloat((bits >> 24) & 0xFF) / 255
            let themeColor = UIColor(red: red, green: green, blue: blue, alpha: alpha)
            view.backgroundColor = themeColor
            view.window?.backgroundColor = themeColor
            setNeedsStatusBarAppearanceUpdate()
            setNeedsUpdateOfHomeIndicatorAutoHidden()
        }
    }
}

extension ReaderStatusBarHostController: UIPencilInteractionDelegate {
    func pencilInteractionDidTap(_ interaction: UIPencilInteraction) {
        guard UIPencilInteraction.preferredTapAction == .switchEraser else { return }
        _ = IosPencilShortcutKt.toggleIosPencilEraserOverride()
    }

    @available(iOS 17.5, *)
    func pencilInteraction(
        _ interaction: UIPencilInteraction,
        didReceiveSqueeze squeeze: UIPencilInteraction.Squeeze
    ) {
        guard squeeze.phase == .ended,
              UIPencilInteraction.preferredSqueezeAction == .switchEraser else { return }
        _ = IosPencilShortcutKt.toggleIosPencilEraserOverride()
    }
}

#Preview {
    ContentView()
}
