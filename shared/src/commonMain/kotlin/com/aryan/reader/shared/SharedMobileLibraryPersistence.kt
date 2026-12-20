package com.aryan.reader.shared

/**
 * Converts a persisted library snapshot into the state consumed by the shared
 * mobile home and library screens.
 */
fun SharedLibrarySnapshot.toSharedMobileReaderState(): SharedReaderScreenState {
    val legacyAudiobooks = books.filter { it.type == FileType.AUDIOBOOK }
    val allAudiobooks = (audiobooks + legacyAudiobooks.map { it.toLegacySharedAudiobook() })
        .distinctBy { audiobook ->
            audiobook.effectiveParts.firstOrNull()?.filePath
                ?.trim()?.removePrefix("file://")
                ?: audiobook.bookId
        }
    val base = SharedReaderScreenState(
        syncedFolders = syncedFolders,
        audiobooks = allAudiobooks,
        pinnedHomeBookIds = pinnedHomeBookIds,
        pinnedLibraryBookIds = pinnedLibraryBookIds,
        isTabsEnabled = isTabsEnabled,
        isFolderSyncEnabled = isFolderSyncEnabled,
        sortOrder = sortOrder,
        libraryFilters = libraryFilters,
        mainScreenStartPage = mainScreenStartPage,
        libraryScreenStartPage = libraryScreenStartPage,
        openTabIds = openTabIds,
        activeTabBookId = activeTabBookId,
        textOpenTabIds = textOpenTabIds,
        activeTextTabBookId = activeTextTabBookId,
        useStrictFileFilter = useStrictFileFilter,
        externalFileBehavior = externalFileBehavior,
        usePdfFileNameAsDisplayName = usePdfFileNameAsDisplayName,
        hideReaderAi = hideReaderAi,
        appLanguageTag = appLanguageTag,
        appThemeMode = appThemeMode,
        appContrastOption = appContrastOption,
        appTextDimFactorLight = appTextDimFactorLight,
        appTextDimFactorDark = appTextDimFactorDark,
        appSeedColor = appSeedColor,
        appWinterThemeEnabled = appWinterThemeEnabled,
        appFontPreference = appFontPreference,
        customAppThemes = customAppThemes,
        customReaderThemes = customReaderThemes,
        customFonts = customFonts,
        readerDefaultSettings = readerDefaultSettings,
        pdfReaderDefaultSettings = pdfReaderDefaultSettings,
        allTags = tags,
        readerToolbarPreferences = readerToolbarPreferences,
        readerHighlightPalette = readerHighlightPalette,
        pdfHighlighterPalette = pdfHighlighterPalette,
        pdfHighlighterSnapEnabled = pdfHighlighterSnapEnabled,
        readerTtsReplacementPreferences = readerTtsReplacementPreferences,
        readerBookReplacementPreferences = readerBookReplacementPreferences,
        cloudBookTombstones = bookTombstones,
    )
    return SharedLibraryStateProjector().project(
        SharedLibraryProjectionInput(
            state = base.toLibraryFeatureState(),
            // Older snapshots stored tags in whatever order they were assigned. The
            // chips and pickers show natural tag order on both platforms.
            booksFromStore = books
                .filterNot { it.type == FileType.AUDIOBOOK }
                .map { it.withNaturallySortedTags() },
            shelfRecords = shelfRecords,
            shelfRefs = shelfRefs,
            tags = tags,
        )
    ).let(base::withLibraryFeatureState).withoutAudiobookLibraryProjection()
}

private fun BookItem.toLegacySharedAudiobook(): SharedAudiobook = SharedAudiobook(
    bookId = id,
    filePath = path.orEmpty(),
    format = path.orEmpty().substringAfterLast('.', "").uppercase(),
    title = title ?: displayName,
    author = author,
    album = seriesName,
    narrator = null,
    durationMs = 0L,
    positionMs = 0L,
    addedAt = timestamp,
    coverPath = coverImagePath,
)

/**
 * Carries forward the state a library snapshot does not own.
 *
 * [toSharedMobileReaderState] builds a brand new [SharedReaderScreenState]
 * from the snapshot's own fields, so every field it does not set falls back to
 * its constructor default. The account/entitlement layer owns the fields below
 * and is completely independent of the library snapshot, so a snapshot rebuild
 * silently discarded them. That is why a completed sync logged the user out:
 * `currentUser` reverted to `null`, which the account screen renders as
 * signed out, alongside Pro going false, the wallet resetting to zero, and the
 * sync toggle flipping back off. The native auth layer was never involved —
 * the Firebase session stayed valid the whole time.
 *
 * The reader-selection fields are preserved for the same reason: a background
 * sync completing mid-read would otherwise drop the reader back to the library.
 */
fun SharedReaderScreenState.preservingSessionFrom(
    previous: SharedReaderScreenState,
): SharedReaderScreenState = copy(
    currentUser = previous.currentUser,
    isProUser = previous.isProUser,
    credits = previous.credits,
    walletMicros = previous.walletMicros,
    walletMigrated = previous.walletMigrated,
    isSyncEnabled = previous.isSyncEnabled,
    deviceLimitState = previous.deviceLimitState,
    isReplacingDevice = previous.isReplacingDevice,
    isRequestingDrivePermission = previous.isRequestingDrivePermission,
    isAuthMenuExpanded = previous.isAuthMenuExpanded,
    bannerMessage = previous.bannerMessage,
    selectedBookId = previous.selectedBookId,
    selectedUriString = previous.selectedUriString,
    selectedFileType = previous.selectedFileType,
    renderMode = previous.renderMode,
    viewingShelfId = previous.viewingShelfId,
)

/**
 * Extracts the library-only slice consumed by [SharedLibraryStateProjector]
 * from the full reader screen state. Shared by every platform shell.
 */
fun SharedReaderScreenState.toLibraryFeatureState() = LibraryFeatureState(
    sortOrder = sortOrder,
    filters = libraryFilters,
    syncedFolders = syncedFolders,
    pinnedHomeBookIds = pinnedHomeBookIds,
    pinnedLibraryBookIds = pinnedLibraryBookIds,
    tabs = toTabState(),
)

/** Copies a projection result back onto the originating reader screen state. */
fun SharedReaderScreenState.withLibraryFeatureState(feature: LibraryFeatureState) = copy(
    sortOrder = feature.sortOrder,
    shelves = feature.shelves,
    viewingShelfId = feature.viewingShelfId,
    isAddingBooksToShelf = feature.isAddingBooksToShelf,
    addBooksSource = feature.addBooksSource,
    booksSelectedForAdding = feature.selectedBookIdsForAdding,
    selectedBookIds = feature.selectedBookIds,
    selectedShelfIds = feature.selectedShelfIds,
    recentBooks = feature.recentBooks,
    libraryBooks = feature.libraryBooks,
    rawLibraryBooks = feature.rawBooks,
    pinnedHomeBookIds = feature.pinnedHomeBookIds,
    pinnedLibraryBookIds = feature.pinnedLibraryBookIds,
    libraryFilters = feature.filters,
    isTabsEnabled = feature.tabs.isEnabled,
    openTabIds = feature.tabs.fixedLayout.openBookIds,
    openTabs = feature.openTabs,
    activeTabBookId = feature.tabs.fixedLayout.activeBookId,
    textOpenTabIds = feature.tabs.text.openBookIds,
    textOpenTabs = feature.textOpenTabs,
    activeTextTabBookId = feature.tabs.text.activeBookId,
    booksAvailableForAdding = feature.booksAvailableForAdding,
    allTags = feature.tags,
    syncedFolders = feature.syncedFolders,
)

/**
 * Captures all durable state owned by the shared mobile application shell.
 * Generated folder/tag/series shelves are deliberately excluded because they
 * are rebuilt by [SharedLibraryStateProjector].
 */
fun SharedReaderScreenState.toSharedMobileLibrarySnapshot(): SharedLibrarySnapshot {
    val persistentShelves = shelves.filter { it.type == ShelfType.MANUAL || it.type == ShelfType.SMART }
    val shelfRecords = persistentShelves.map { shelf ->
        ShelfRecord(
            id = shelf.id,
            name = shelf.name,
            isSmart = shelf.type == ShelfType.SMART,
            smartRulesJson = shelf.smartRulesJson,
            modifiedAt = shelf.modifiedAt,
        )
    }
    val shelfRefs = persistentShelves.filter { it.type == ShelfType.MANUAL }.flatMap { shelf ->
        shelf.directBooks.mapIndexed { index, book ->
            BookShelfRef(
                bookId = book.id,
                shelfId = shelf.id,
                addedAt = shelf.directBookAddedAt[book.id] ?: (book.timestamp + index),
            )
        }
    }
    return SharedLibrarySnapshot(
        books = rawLibraryBooks,
        audiobooks = audiobooks,
        bookTombstones = cloudBookTombstones,
        shelfRecords = shelfRecords,
        shelfRefs = shelfRefs,
        tags = allTags,
        customFonts = customFonts,
        syncedFolders = syncedFolders,
        isTabsEnabled = isTabsEnabled,
        isFolderSyncEnabled = isFolderSyncEnabled,
        sortOrder = sortOrder,
        libraryFilters = libraryFilters,
        mainScreenStartPage = mainScreenStartPage.coerceIn(0, 1),
        libraryScreenStartPage = libraryScreenStartPage.coerceIn(0, 3),
        openTabIds = openTabIds,
        activeTabBookId = activeTabBookId,
        textOpenTabIds = textOpenTabIds,
        activeTextTabBookId = activeTextTabBookId,
        pinnedHomeBookIds = pinnedHomeBookIds,
        pinnedLibraryBookIds = pinnedLibraryBookIds,
        useStrictFileFilter = useStrictFileFilter,
        externalFileBehavior = externalFileBehavior,
        usePdfFileNameAsDisplayName = usePdfFileNameAsDisplayName,
        hideReaderAi = hideReaderAi,
        appLanguageTag = appLanguageTag,
        appThemeMode = appThemeMode,
        appContrastOption = appContrastOption,
        appTextDimFactorLight = appTextDimFactorLight,
        appTextDimFactorDark = appTextDimFactorDark,
        appSeedColor = appSeedColor,
        appWinterThemeEnabled = appWinterThemeEnabled,
        appFontPreference = appFontPreference,
        customAppThemes = customAppThemes,
        customReaderThemes = customReaderThemes,
        readerDefaultSettings = readerDefaultSettings,
        pdfReaderDefaultSettings = pdfReaderDefaultSettings,
        readerToolbarPreferences = readerToolbarPreferences,
        readerHighlightPalette = readerHighlightPalette,
        pdfHighlighterPalette = pdfHighlighterPalette,
        pdfHighlighterSnapEnabled = pdfHighlighterSnapEnabled,
        readerTtsReplacementPreferences = readerTtsReplacementPreferences,
        readerBookReplacementPreferences = readerBookReplacementPreferences,
    )
}
