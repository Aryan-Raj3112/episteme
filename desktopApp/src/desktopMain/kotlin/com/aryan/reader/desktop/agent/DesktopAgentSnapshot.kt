package com.aryan.reader.desktop.agent

import com.aryan.reader.desktop.DesktopReadableFileTypes
import com.aryan.reader.shared.BookShelfRef
import com.aryan.reader.shared.CustomFontItem
import com.aryan.reader.shared.SharedLibrarySnapshot
import com.aryan.reader.shared.SharedReaderScreenState
import com.aryan.reader.shared.ShelfRecord
import com.aryan.reader.desktop.collectTags
import com.aryan.reader.desktop.toDesktopLibrarySnapshot

/**
 * The live state as a snapshot. `toDesktopLibrarySnapshot` predates several fields, so the
 * values it does not carry are added here rather than left to default — otherwise an agent
 * write would silently reset a filter, a start page, or a toggle.
 */
internal fun desktopAgentSnapshot(
    state: SharedReaderScreenState,
    shelfRecords: List<ShelfRecord>,
    shelfRefs: List<BookShelfRef>,
    customFonts: List<CustomFontItem>,
    languageTag: String?,
): SharedLibrarySnapshot = state
    .toDesktopLibrarySnapshot(
        shelfRecords = shelfRecords,
        shelfRefs = shelfRefs,
        customFonts = customFonts,
    )
    .copy(
        sortOrder = state.sortOrder,
        libraryFilters = state.libraryFilters,
        mainScreenStartPage = state.mainScreenStartPage,
        libraryScreenStartPage = state.libraryScreenStartPage,
        textOpenTabIds = state.textOpenTabIds,
        activeTextTabBookId = state.activeTextTabBookId,
        isFolderSyncEnabled = state.isFolderSyncEnabled,
        externalFileBehavior = state.externalFileBehavior,
        usePdfFileNameAsDisplayName = state.usePdfFileNameAsDisplayName,
        hideReaderAi = state.hideReaderAi,
        appLanguageTag = languageTag ?: state.appLanguageTag,
        pdfHighlighterSnapEnabled = state.pdfHighlighterSnapEnabled,
        readerBookReplacementPreferences = state.readerBookReplacementPreferences,
    )

/**
 * Applies a snapshot to the live screen state. Only snapshot-owned fields are copied, so
 * transient UI state (selection, dialogs, account, loading) survives an agent write.
 */
internal fun SharedLibrarySnapshot.applyToDesktopState(
    current: SharedReaderScreenState,
): SharedReaderScreenState {
    val readableBooks = books.filter { it.type in DesktopReadableFileTypes }
    return current.copy(
        rawLibraryBooks = readableBooks,
        allTags = tags.ifEmpty { readableBooks.collectTags() },
        customFonts = customFonts,
        syncedFolders = syncedFolders,
        isTabsEnabled = isTabsEnabled,
        openTabIds = openTabIds,
        activeTabBookId = activeTabBookId,
        textOpenTabIds = textOpenTabIds,
        activeTextTabBookId = activeTextTabBookId,
        pinnedHomeBookIds = pinnedHomeBookIds,
        pinnedLibraryBookIds = pinnedLibraryBookIds,
        libraryFilters = libraryFilters,
        sortOrder = sortOrder,
        mainScreenStartPage = mainScreenStartPage,
        libraryScreenStartPage = libraryScreenStartPage,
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
        isFolderSyncEnabled = isFolderSyncEnabled,
        cloudBookTombstones = bookTombstones,
    )
}
