package com.aryan.reader.shared.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Ai
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Fonts
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tag as TagIcon
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.aryan.reader.shared.BookItem
import com.aryan.reader.shared.AddBooksSource
import com.aryan.reader.shared.FileType
import com.aryan.reader.shared.LibraryFilters
import com.aryan.reader.shared.IN_APP_STORAGE_SOURCE
import com.aryan.reader.shared.ReadStatusFilter
import com.aryan.reader.shared.currentTimestamp
import com.aryan.reader.shared.ReaderPlatform
import com.aryan.reader.shared.SharedAudiobook
import com.aryan.reader.shared.SharedAudiobookPlaybackState
import com.aryan.reader.shared.SharedBookTtsListenState
import com.aryan.reader.shared.SharedBookTtsListeningProgress
import com.aryan.reader.shared.SharedListenAudioSource
import com.aryan.reader.shared.SharedListenMediaOverlayInfo
import com.aryan.reader.shared.SharedReaderScreenState
import com.aryan.reader.shared.resolveSharedListenAudioSource
import com.aryan.reader.shared.SharedTtsListenItem
import com.aryan.reader.shared.SharedTtsListenStartPolicy
import com.aryan.reader.shared.Shelf
import com.aryan.reader.shared.ShelfType
import com.aryan.reader.shared.SortOrder
import com.aryan.reader.shared.SyncedFolder
import com.aryan.reader.shared.Tag
import com.aryan.reader.shared.SharedFileCapabilities
import com.aryan.reader.shared.cardAuthor
import com.aryan.reader.shared.cardTitle
import com.aryan.reader.shared.canExportOriginalFile
import com.aryan.reader.shared.booksAvailableForShelfAddition
import com.aryan.reader.shared.buildSharedTtsListenItems
import com.aryan.reader.shared.opds.OpdsAcquisition
import com.aryan.reader.shared.opds.OpdsCatalog
import com.aryan.reader.shared.opds.OpdsEntry
import com.aryan.reader.shared.opds.SharedOpdsDownloadLocation
import com.aryan.reader.shared.opds.SharedOpdsScreenState
import com.aryan.reader.shared.search.SharedGlobalSearchBookResult
import com.aryan.reader.shared.search.SharedGlobalSearchHit
import com.aryan.reader.shared.sortBooks
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt

@Composable
internal fun MobileUnifiedLibraryDrawerLabel.readerString(): String = when (this) {
    MobileUnifiedLibraryDrawerLabel.HOME -> readerString("unified_library_home", "Home")
    MobileUnifiedLibraryDrawerLabel.AUDIOBOOKS -> readerString("listen_title", "Listen")
    MobileUnifiedLibraryDrawerLabel.SHELVES -> readerString("tab_shelves", "Shelves")
    MobileUnifiedLibraryDrawerLabel.TAGS -> readerString("section_tags", "Tags")
    MobileUnifiedLibraryDrawerLabel.FOLDERS -> readerString("tab_folders", "Folders")
    MobileUnifiedLibraryDrawerLabel.CATALOGS -> readerString("tab_catalogs", "Catalogs")
    MobileUnifiedLibraryDrawerLabel.THEME -> readerString("app_theme_title", "App Theme")
    MobileUnifiedLibraryDrawerLabel.SETTINGS -> readerString("settings", "Settings")
    MobileUnifiedLibraryDrawerLabel.FONTS -> readerString("drawer_custom_fonts", "Custom fonts")
    MobileUnifiedLibraryDrawerLabel.AI -> readerString("ai_settings_title", "AI settings")
}

internal fun MobileUnifiedLibraryDrawerDestination.icon(): ImageVector = when (this) {
    MobileUnifiedLibraryDrawerDestination.HOME -> Icons.Default.Home
    MobileUnifiedLibraryDrawerDestination.AUDIOBOOKS -> Icons.AutoMirrored.Filled.VolumeUp
    MobileUnifiedLibraryDrawerDestination.SHELVES -> Icons.AutoMirrored.Filled.LibraryBooks
    MobileUnifiedLibraryDrawerDestination.TAGS -> Icons.Default.TagIcon
    MobileUnifiedLibraryDrawerDestination.FOLDERS -> Icons.Default.Folder
    MobileUnifiedLibraryDrawerDestination.CATALOGS -> Icons.Default.Cloud
}

internal fun MobileUnifiedLibraryDrawerAppearance.icon(): ImageVector = when (this) {
    MobileUnifiedLibraryDrawerAppearance.THEME -> Icons.Default.Palette
    MobileUnifiedLibraryDrawerAppearance.SETTINGS -> Icons.Default.Settings
    MobileUnifiedLibraryDrawerAppearance.FONTS -> Icons.Default.Fonts
    MobileUnifiedLibraryDrawerAppearance.AI -> Icons.Default.Ai
}


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedMobileUnifiedLibraryScreen(
    state: SharedReaderScreenState,
    onOpenBook: (BookItem) -> Unit,
    onLongPressBook: (BookItem) -> Unit,
    onTogglePinned: (BookItem) -> Unit,
    onUpdateBook: (BookItem) -> Unit,
    onCreateShelf: (String) -> Unit,
    onImportBooks: () -> Unit,
    onAddFolder: () -> Unit,
    onScanFolders: () -> Unit,
    onSyncFolderMetadata: () -> Unit,
    onFolderLocalSyncChange: (SyncedFolder, Boolean) -> Unit,
    onFolderFileTypesChange: (SyncedFolder, Set<FileType>) -> Unit,
    onRemoveFolder: (SyncedFolder) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAppTheme: () -> Unit,
    onOpenFonts: () -> Unit,
    /**
     * The open shelf changed, or `null` for "back to the shelves grid". Hosts persist this in
     * [SharedReaderScreenState.viewingShelfId] so the shelf survives navigation and relaunch.
     */
    onViewingShelfIdChange: (String?) -> Unit = {},
    onAddBooksToShelves: (Set<String>, Set<String>) -> Unit = { _, _ -> },
    onRemoveBooksFromShelf: (String, Set<String>) -> Unit = { _, _ -> },
    onOpenAiSettings: () -> Unit = {},
    onOpenAccountDrawer: () -> Unit = {},
    onSortOrderChange: (SortOrder) -> Unit = {},
    onFiltersChange: (LibraryFilters) -> Unit = {},
    accountAvatar: @Composable () -> Unit = {
        Icon(
            Icons.Default.AccountCircle,
            contentDescription = readerString("content_desc_profile", "Profile"),
            modifier = Modifier.size(32.dp),
        )
    },
    drawerCapabilities: MobileUnifiedLibraryDrawerCapabilities = MobileUnifiedLibraryDrawerCapabilities(),
    catalogContent: @Composable (Modifier) -> Unit,
    initialSection: Int = 0,
    onSectionChange: (Int) -> Unit = {},
    useListView: Boolean = false,
    onListViewChange: (Boolean) -> Unit = {},
    /** Shelf books default to rows, matching the retired library column layout. */
    useShelfListView: Boolean = true,
    onShelfListViewChange: (Boolean) -> Unit = {},
    audiobooks: List<SharedAudiobook> = emptyList(),
    audiobookPlayback: SharedAudiobookPlaybackState = SharedAudiobookPlaybackState(),
    onPlayAudiobook: (SharedAudiobook) -> Unit = {},
    onToggleAudiobookPlayback: () -> Unit = {},
    onSeekAudiobook: (Long) -> Unit = {},
    onAudiobookSpeedChange: (Float) -> Unit = {},
    onAudiobookSleepTimer: (Int?) -> Unit = {},
    customSleepTimerMinutes: List<Int> = emptyList(),
    onCustomSleepTimerMinutesChange: (List<Int>) -> Unit = {},
    onStopAudiobookPlayback: () -> Unit = {},
    ttsListenState: SharedBookTtsListenState = SharedBookTtsListenState(),
    ttsProgress: List<SharedBookTtsListeningProgress> = emptyList(),
    ttsChapterTitles: Map<String, List<String>> = emptyMap(),
    /** Publisher-narration availability by book, for Listen badges and the source switcher. */
    ttsOverlayInfoByBook: Map<String, SharedListenMediaOverlayInfo> = emptyMap(),
    /** Explicit TTS/narration choice by book. Absent means "prefer narration when present". */
    listenSourceByBook: Map<String, SharedListenAudioSource> = emptyMap(),
    onListenSourceChange: (BookItem, SharedListenAudioSource) -> Unit = { _, _ -> },
    onStartTtsListen: (BookItem, SharedTtsListenStartPolicy, Int?) -> Unit = { _, _, _ -> },
    /**
     * Prepares a book's Listen content (chapters, narration availability)
     * without starting playback. Called when the player sheet opens idle so
     * badges, the TTS/narration switcher and chapter titles match Android's
     * connect-on-open; playback paths load through their start call instead.
     */
    onPrepareTtsListen: (BookItem) -> Unit = {},
    onToggleTtsPlayback: () -> Unit = {},
    onSeekTtsChunk: (Int) -> Unit = {},
    onSeekTtsChapter: (Int) -> Unit = {},
    onTtsSpeedChange: (Float) -> Unit = {},
    onTtsSleepTimer: (Int?) -> Unit = {},
    onStopTtsPlayback: () -> Unit = {},
    // Platform Listen voice-settings opener. Null hides the player menu entry.
    onOpenTtsVoiceSettings: (() -> Unit)? = null,
    /** Dedicated Listen import actions. Null keeps the legacy generic import fallback. */
    onAddAudiobookFile: (() -> Unit)? = null,
    onAddAudiobookMultiple: (() -> Unit)? = null,
    onAddAudiobookFolder: (() -> Unit)? = null,
    selectionCapabilities: SharedMobileUnifiedLibrarySelectionCapabilities =
        SharedMobileUnifiedLibrarySelectionCapabilities(),
    selectionActions: SharedMobileUnifiedLibraryActions? = null,
    /**
     * Host-owned tag sheet. Android and the iOS app host one shared
     * [SharedMobileTagSheet] above the whole UI so the info dialog and the
     * selection bar open the same editor. When null the screen falls back to
     * its own sheet (tests and previews).
     */
    onOpenTagEditor: ((Set<String>) -> Unit)? = null,
    /** Pull-to-sync trigger; hosts own the sync pipeline. */
    onRefreshLibrary: () -> Unit = {},
    /**
     * Inside-files search. Value comes from [state.searchInsideFiles]; the
     * chip shows only when [onSearchInsideFilesChange] is non-null and
     * content matches arrive via [contentSearchBookIds]. Hosts without a
     * content index keep the defaults and see no UI change.
     */
    onSearchInsideFilesChange: ((Boolean) -> Unit)? = null,
    contentSearchResults: List<SharedGlobalSearchBookResult> = emptyList(),
    /** Mirrors library keystrokes to the host (content-index search); local filtering is unchanged. */
    onLibrarySearchQueryChange: (String) -> Unit = {},
    /**
     * Inside-file hit tap: the book, the chunk hit, and the query at tap time.
     * The host deep-links into the reader (chapter/page + preloaded query).
     * Header/cover taps keep resuming via [onOpenBook].
     */
    onContentHitClick: (BookItem, SharedGlobalSearchHit, String) -> Unit = { _, _, _ -> },
    // Android benchmark: readable file types differ per platform (FileCapabilities.kt).
    // Defaults to IOS to preserve current iOS callers; Android must pass ANDROID on adoption.
    platform: ReaderPlatform = ReaderPlatform.IOS,
    modifier: Modifier = Modifier,
) {
    var filter by remember { mutableStateOf(MobileUnifiedLibraryFilter.ALL) }
    var query by remember { mutableStateOf("") }
    var showLibraryControls by remember { mutableStateOf(false) }
    var showFilters by remember { mutableStateOf(false) }
    var infoBook by remember { mutableStateOf<BookItem?>(null) }
    var section by remember(initialSection) {
        mutableStateOf(MobileUnifiedLibrarySection.fromPersisted(initialSection))
    }
    // The open shelf lives in the shared state (Android benchmark): selection delete, the shelf's
    // own actions and restore-after-relaunch all read the same [SharedReaderScreenState.viewingShelfId].
    val selectedShelfId = state.viewingShelfId
    var selectedTagId by remember { mutableStateOf<String?>(null) }
    var showCreateShelf by remember { mutableStateOf(false) }
    var showCreateShelfFromSelection by remember { mutableStateOf(false) }
    var showAddToShelf by remember { mutableStateOf(false) }
    var tagDialogBookIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showDeleteBooks by remember { mutableStateOf(false) }
    var showRemoveBooksFromShelf by remember { mutableStateOf(false) }
    var playerBook by remember { mutableStateOf<SharedAudiobook?>(null) }
    var showPlayerSheet by remember { mutableStateOf(false) }
    var ttsPlayerItem by remember { mutableStateOf<SharedTtsListenItem?>(null) }
    var showTtsPlayerSheet by remember { mutableStateOf(false) }
    var showAudiobookAddSheet by remember { mutableStateOf(false) }
    val unifiedDrawerState = rememberDrawerState(DrawerValue.Closed)
    val unifiedScope = rememberCoroutineScope()
    val drawerModel = remember(drawerCapabilities) {
        mobileUnifiedLibraryDrawerModel(drawerCapabilities)
    }
    val visibleBooks = remember(
        state.rawLibraryBooks,
        state.libraryFilters,
        state.syncedFolders,
        state.sortOrder,
        state.pinnedLibraryBookIds,
        filter,
        query,
        state.searchInsideFiles,
        contentSearchResults,
    ) {
        mobileUnifiedLibraryBooks(
            books = state.rawLibraryBooks,
            filter = filter,
            query = query,
            libraryFilters = state.libraryFilters.withCanonicalFolderFilterIdentities(state.syncedFolders),
            sortOrder = state.sortOrder,
            // iOS books record the folder name while selections store Android's uriString.
            folderAliases = state.syncedFolders.associate { it.name to it.uriString },
            // Pin state is the unified library set, matching the shared home cards
            // and the Android context-bar toggle.
            pinnedBookIds = state.pinnedLibraryBookIds,
            searchInsideFiles = state.searchInsideFiles,
            contentSearchResults = contentSearchResults,
        )
    }
    val continueReading = remember(state.rawLibraryBooks) {
        mobileUnifiedContinueReadingBook(state.rawLibraryBooks)
    }
    val unifiedLibraryModel = remember(
        section,
        selectedShelfId,
        filter,
        query,
        useListView,
        visibleBooks,
        continueReading,
    ) {
        mobileUnifiedLibraryModel(
            viewState = MobileUnifiedLibraryViewState(
                section = section,
                selectedShelfId = selectedShelfId,
                filter = filter,
                query = query,
                searchActive = query.isNotBlank(),
                useListView = useListView,
            ),
            visibleBooks = visibleBooks,
            continueReading = continueReading,
        )
    }
    val ttsItems = remember(state.rawLibraryBooks, ttsProgress, ttsOverlayInfoByBook) {
        buildSharedTtsListenItems(state.rawLibraryBooks, ttsProgress, ttsOverlayInfoByBook)
    }
    val advancedFilterCount = state.libraryFilters.fileTypes.size +
        state.libraryFilters.sourceFolders.size +
        state.libraryFilters.tagIds.size +
        if (state.libraryFilters.readStatus == ReadStatusFilter.ALL) 0 else 1
    val selectedIds = state.selectedBookIds
    val selectedBook = selectedIds.singleOrNull()?.let { id ->
        state.rawLibraryBooks.firstOrNull { it.id == id }
    }
    val contextualActions = selectionActions?.takeIf { selectionCapabilities.selectionActions }
    val isContextualMode = contextualActions != null && selectedIds.isNotEmpty()


    // The Tags destination owns its detail state; leaving it must not leave a
    // book-less tag detail behind (Android clears this in UnifiedLibraryScreen).
    LaunchedEffect(section) {
        if (section != MobileUnifiedLibrarySection.TAGS) selectedTagId = null
    }

    fun requestTagEditor(bookIds: Set<String>) {
        val available = state.rawLibraryBooks.mapTo(mutableSetOf()) { it.id }
        val clean = bookIds.filterTo(linkedSetOf()) { it in available }
        if (clean.isEmpty()) return
        val external = onOpenTagEditor
        if (external != null) external(clean) else tagDialogBookIds = clean
    }

    // The action set is the same whether the top bar or the floating toolbar draws it, so it is
    // built once here: the two cannot drift, and a capability that is off stays off in both.
    val selectionToolbarActions = contextualActions?.let { actions ->
        UnifiedSelectionActions(
            selectAll = if (selectionCapabilities.selectAll) {
                { actions.selectAll(visibleBooks.mapTo(linkedSetOf()) { it.id }) }
            } else null,
            pin = if (selectionCapabilities.pin) actions::toggleSelectedPins else null,
            addToShelf = if (selectionCapabilities.addToShelf) ({ showAddToShelf = true }) else null,
            tag = if (selectionCapabilities.tag) ({ requestTagEditor(selectedIds) }) else null,
            info = if (selectionCapabilities.info) {
                selectedBook?.let { book -> ({ infoBook = book }) }
            } else null,
            save = if (selectionCapabilities.save) {
                selectedBook?.takeIf { it.canExportOriginalFile() }?.let { book -> ({ actions.saveBook(book) }) }
            } else null,
            share = if (selectionCapabilities.share) {
                selectedBook?.takeIf { it.canExportOriginalFile() }?.let { book -> ({ actions.shareBook(book) }) }
            } else null,
            exportAnnotations = if (selectionCapabilities.exportAnnotations) {
                selectedBook?.let { book -> ({ actions.exportAnnotations(book) }) }
            } else null,
            // Inside a shelf, "delete" means remove from that shelf; on the library surface it
            // stays a destructive permanent delete. Same rule and icon as Android.
            delete = if (selectionCapabilities.delete) {
                if (selectedShelfId != null) {
                    { showRemoveBooksFromShelf = true }
                } else {
                    { showDeleteBooks = true }
                }
            } else null,
            clear = actions::clearSelection,
        )
    }

    fun applyUnifiedLibraryFilters(filters: LibraryFilters) {
        filter = filters.readStatus.toMobileUnifiedLibraryFilter()
        onFiltersChange(filters)
    }

    fun closeDrawerAnd(action: () -> Unit) {
        unifiedScope.launch {
            unifiedDrawerState.close()
            action()
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val deviceLayout = LocalSharedDeviceLayout.current
        val navMode = DuoLayoutPolicy.navMode(deviceLayout, maxWidth)
        val railWidth = DuoLayoutPolicy.railWidth(deviceLayout, maxWidth)
        val railTopInset = DuoLayoutPolicy.railTopInset(deviceLayout, maxHeight)
        // The cover display held landscape is the one Duo pose too short for the standard
        // chrome; it tightens the spaces around the content and never the content itself.
        val homeDensity = DuoLayoutPolicy.libraryDensity(deviceLayout, maxHeight)
        val duoGridCells = DuoLayoutPolicy.gridCells(deviceLayout, maxWidth, homeDensity)
        SharedMobileLibraryShell(
            navMode = navMode,
            railOnTrailing = DuoLayoutPolicy.railOnTrailing(deviceLayout),
            drawerState = unifiedDrawerState,
            drawerContent = {
            ModalDrawerSheet {
                Text(
                    readerString("unified_library_drawer_title", "Your library"),
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                drawerModel.destinations.forEach { destination ->
                    NavigationDrawerItem(
                        label = { Text(destination.label.readerString()) },
                        selected = section == destination.section,
                        icon = { Icon(destination.icon(), contentDescription = null) },
                        onClick = {
                            closeDrawerAnd {
                                section = destination.section
                                onViewingShelfIdChange(null)
                                selectedTagId = null
                                onSectionChange(section.persistedValue)
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
                Text(
                    readerString("unified_library_appearance", "Appearance"),
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 8.dp),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                drawerModel.appearance.forEach { appearance ->
                    NavigationDrawerItem(
                        label = { Text(appearance.label.readerString()) },
                        selected = false,
                        icon = { Icon(appearance.icon(), contentDescription = null) },
                        onClick = {
                            closeDrawerAnd {
                                when (appearance) {
                                    MobileUnifiedLibraryDrawerAppearance.THEME -> onOpenAppTheme()
                                    MobileUnifiedLibraryDrawerAppearance.SETTINGS -> onOpenSettings()
                                    MobileUnifiedLibraryDrawerAppearance.FONTS -> onOpenFonts()
                                    MobileUnifiedLibraryDrawerAppearance.AI -> onOpenAiSettings()
                                }
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                }
            }
            },
            railContent = {
                SharedMobileLibraryRail(
                    destinations = drawerModel.destinations,
                    selectedSection = section,
                    appearance = drawerModel.appearance,
                    width = railWidth,
                    topInset = railTopInset,
                    onDestinationSelected = { destination ->
                        section = destination.section
                        onViewingShelfIdChange(null)
                        selectedTagId = null
                        onSectionChange(section.persistedValue)
                    },
                    onAppearanceSelected = { appearance ->
                        when (appearance) {
                            MobileUnifiedLibraryDrawerAppearance.THEME -> onOpenAppTheme()
                            MobileUnifiedLibraryDrawerAppearance.SETTINGS -> onOpenSettings()
                            MobileUnifiedLibraryDrawerAppearance.FONTS -> onOpenFonts()
                            MobileUnifiedLibraryDrawerAppearance.AI -> onOpenAiSettings()
                        }
                    },
                )
            },
        ) {
        SharedAndroidUnifiedScaffold(
        section = section,
        showingShelf = selectedShelfId != null,
        importDescription = readerString("unified_library_import", "Import files"),
        addAudiobookDescription = readerString("audiobooks_add", "Add audiobook"),
        newShelfLabel = readerString("fab_new_shelf", "New shelf"),
        onImport = onImportBooks,
        onAddAudiobook = { showAudiobookAddSheet = true },
        onNewShelf = { showCreateShelf = true },
        showFloatingActionButton = !isContextualMode,
        // An empty selection must not float a toolbar: the action set is built whenever the
        // screen supports selection at all, so it needs the same `selectedIds` gate the Android
        // screen and the top bar use, or an unselected library shows a bar of actions for nothing.
        selectionToolbar = selectionToolbarActions
            ?.takeIf { sharedSelectionToolbarVisible(selectedIds.size) }
            ?.let { which ->
            {
                SharedSelectionToolbar(
                    selectedCount = selectedIds.size,
                    onSelectAll = which.selectAll,
                    onPin = which.pin,
                    onAddToShelf = which.addToShelf,
                    onTag = which.tag,
                    onInfo = which.info,
                    onSave = which.save,
                    onShare = which.share,
                    onExportAnnotations = which.exportAnnotations,
                    onDelete = which.delete,
                    onClear = which.clear,
                )
            }
        },
        canPullToSync = canPullToSyncLibrary(
            cloudSyncEnabled = state.isSyncEnabled,
            foldersWithLocalSyncEnabled = state.syncedFolders.map { it.localSyncEnabled },
        ),
        isRefreshing = state.isRefreshing,
        onRefresh = onRefreshLibrary,
        topBar = {
            if (isContextualMode) {
                val actions = requireNotNull(contextualActions)
                // Only the count and the way out stay in the bar; the actions float at the bottom.
                SharedSelectionTopBar(
                    selectedCount = selectedIds.size,
                    onClose = requireNotNull(contextualActions)::clearSelection,
                )
            } else {
                Box(Modifier.fillMaxWidth()) {
                SharedAndroidUnifiedTopBar(
                    title = selectedShelfId?.let { id -> state.shelves.firstOrNull { it.id == id }?.name }
                        ?: when (section) {
                            MobileUnifiedLibrarySection.HOME -> null
                            MobileUnifiedLibrarySection.SHELVES -> readerString("tab_shelves", "Shelves")
                            MobileUnifiedLibrarySection.TAGS -> selectedTagId
                                ?.let { id -> state.allTags.firstOrNull { it.id == id }?.name }
                                ?: readerString("section_tags", "Tags")
                            MobileUnifiedLibrarySection.FOLDERS -> readerString("tab_folders", "Folders")
                            MobileUnifiedLibrarySection.CATALOGS -> readerString("tab_catalogs", "Catalogs")
                            MobileUnifiedLibrarySection.AUDIOBOOKS -> readerString("listen_title", "Listen")
                        },
                    showingShelf = selectedShelfId != null ||
                        (section == MobileUnifiedLibrarySection.TAGS && selectedTagId != null),
                    drawerDescription = readerString("unified_library_drawer_title", "Your library"),
                    backToShelvesDescription = when {
                        section == MobileUnifiedLibrarySection.TAGS && selectedTagId != null ->
                            readerString("section_tags", "Tags")
                        else -> readerString("unified_library_back_to_shelves", "All shelves")
                    },
                    onMenu = if (navMode == SharedLibraryNavMode.DRAWER) {
                        { unifiedScope.launch { unifiedDrawerState.open() } }
                    } else {
                        null
                    },
                    onBackFromShelf = {
                        if (section == MobileUnifiedLibrarySection.TAGS && selectedTagId != null) {
                            selectedTagId = null
                        } else {
                            onViewingShelfIdChange(
                                selectedShelfId
                                    ?.let { id -> state.shelves.firstOrNull { it.id == id } }
                                    ?.parentShelfId,
                            )
                        }
                    },
                    onAccount = onOpenAccountDrawer,
                    accountAvatar = accountAvatar,
                    searchQuery = query.takeIf { section == MobileUnifiedLibrarySection.HOME },
                    searchPlaceholder = readerString("unified_library_search_books", "Search"),
                    clearSearchDescription = readerString("content_desc_clear_query", "Clear search"),
                    onSearchQueryChange = {
                        query = it
                        onLibrarySearchQueryChange(it)
                    },
                    searchInsideFiles = state.searchInsideFiles,
                    onSearchInsideFilesChange = onSearchInsideFilesChange,
                    searchInsideFilesLabel = readerString("unified_library_search_inside_files", "Search inside files"),
                    density = homeDensity,
                )
                // Upright inner display: Apple keeps horizontal bars there, so the whole
                // side column is transposed into the top strip, starting at the leading
                // edge and ending before the system's time and status indicator.
                if (navMode == SharedLibraryNavMode.HORIZONTAL) {
                    val statusStripHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                    Box(
                        Modifier.fillMaxWidth().height(statusStripHeight),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        SharedMobileLibraryHorizontalNav(
                            destinations = drawerModel.destinations,
                            selectedSection = section,
                            appearance = drawerModel.appearance,
                            onDestinationSelected = { destination ->
                                section = destination.section
                                onViewingShelfIdChange(null)
                                selectedTagId = null
                                onSectionChange(section.persistedValue)
                            },
                            onAppearanceSelected = { appearance ->
                                when (appearance) {
                                    MobileUnifiedLibraryDrawerAppearance.THEME -> onOpenAppTheme()
                                    MobileUnifiedLibraryDrawerAppearance.SETTINGS -> onOpenSettings()
                                    MobileUnifiedLibraryDrawerAppearance.FONTS -> onOpenFonts()
                                    MobileUnifiedLibraryDrawerAppearance.AI -> onOpenAiSettings()
                                }
                            },
                        )
                    }
                }
                }
            }
        },
        bottomBar = {
            val activeAudiobook = audiobooks.firstOrNull { it.bookId == audiobookPlayback.bookId }
            val activeTts = ttsItems.firstOrNull { it.book.id == ttsListenState.bookId && ttsListenState.connected }
            // iOS: the app's tab strip is drawn beneath this Scaffold's bottomBar, so the
            // compact player needs the navigation-bar inset to avoid sitting under the bottom
            // navigation / home indicator.
            Column(Modifier.navigationBarsPadding()) {
            when {
                activeAudiobook != null -> SharedMobileAudiobookMiniPlayer(
                    audiobook = activeAudiobook,
                    playback = audiobookPlayback,
                    onTogglePlayback = onToggleAudiobookPlayback,
                    onExpand = { playerBook = activeAudiobook; showPlayerSheet = true },
                    onStopPlayback = onStopAudiobookPlayback,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                )
                activeTts != null -> SharedMobileTtsMiniPlayer(
                    item = activeTts,
                    playback = ttsListenState,
                    onTogglePlayback = onToggleTtsPlayback,
                    onExpand = { ttsPlayerItem = activeTts; showTtsPlayerSheet = true },
                    onStopPlayback = onStopTtsPlayback,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            }
        },
        sectionContent = { displayedSection, padding ->
            when (displayedSection) {
                MobileUnifiedLibrarySection.HOME -> {
                    // Inside-files mode replaces the plain search grid with one
                    // row per book (Android benchmark:
                    // SharedAndroidUnifiedLibraryHome contentSearchActive).
                    // Metadata-only books still render as list items; books
                    // with chunk hits render snippets with deep-link taps.
                    val contentSearchActive = state.searchInsideFiles && query.isNotBlank()
                    if (unifiedLibraryModel.showSearchResults && !contentSearchActive) {
                        BoxWithConstraints(Modifier.padding(padding)) {
                            SharedAndroidUnifiedLibrarySearch(
                                books = unifiedLibraryModel.visibleBooks,
                                query = query,
                                searchPlaceholder = readerString("unified_library_search_books", "Search"),
                                clearDescription = readerString("content_desc_clear_query", "Clear search"),
                                closeDescription = readerString("action_close", "Close"),
                                resultLabel = readerQuantityString("unified_library_search_results", visibleBooks.size, "%1\$d result", "%1\$d results", visibleBooks.size),
                                noResultsLabel = readerString("no_results_found", "No results found for %1\$s", query),
                                showSearchField = false,
                                itemKey = { it.id },
                                onQueryChange = {
                                    query = it
                                    onLibrarySearchQueryChange(it)
                                },
                                onClose = {
                                    query = ""
                                    onLibrarySearchQueryChange("")
                                },
                                bookCard = { book ->
                                    SharedMobileBookCard(
                                        book = book,
                                        selected = book.id in selectedIds,
                                        pinned = book.id in state.pinnedLibraryBookIds,
                                        downloading = book.id in state.downloadingBookIds,
                                        onClick = { if (selectedIds.isEmpty()) onOpenBook(book) else onLongPressBook(book) },
                                        onLongClick = { if (shouldSelectBookOnLongPress(book.id, selectedIds)) onLongPressBook(book) },
                                        onTogglePinned = { onTogglePinned(book) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                },
                                widthClass = sharedMobileWidthClassForWidth(maxWidth),
                                gridCells = duoGridCells,
                                winterThemeEnabled = state.appWinterThemeEnabled,
                                winterReduceMotion = rememberReaderMotionPolicy().reduceMotion,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    } else {
                        BoxWithConstraints(Modifier.padding(padding)) {
                            SharedAndroidUnifiedLibraryHome(
                                books = unifiedLibraryModel.visibleBooks,
                                continueReading = unifiedLibraryModel.continueReading.takeIf { unifiedLibraryModel.showContinueReading },
                                filter = filter,
                                sortLabel = state.sortOrder.sharedMobileLabel(),
                                advancedFilterCount = advancedFilterCount,
                                useListView = useListView,
                                strings = SharedAndroidUnifiedHomeStrings(
                                    noBooks = if (contentSearchActive) {
                                        readerString("no_results_found", "No results found for %1\$s", query)
                                    } else {
                                        readerString("unified_library_no_books", "No books in this view")
                                    },
                                    filterBooks = readerString("content_desc_filter", "Filter"),
                                    gridView = readerString("unified_library_grid_view", "Grid view"),
                                    listView = readerString("unified_library_list_view", "List view"),
                                    filterLabels = MobileUnifiedLibraryFilter.entries.associateWith { option -> readerString(option.stringKey, option.fallbackLabel) },
                                ),
                                itemKey = { it.id },
                                sectionTitle = readerString("unified_library_your_books", "Your books"),
                                onFilterChange = { filter = it },
                                onControls = { showLibraryControls = true },
                                onAdvancedFilters = {
                                    showLibraryControls = false
                                    showFilters = true
                                },
                                onListViewChange = onListViewChange,
                            continueCard = { book, cardModifier ->
                                val progress = (book.progressPercentage ?: 0f).coerceIn(0f, 100f)
                                SharedAndroidUnifiedContinueCard(
                                    sectionLabel = readerString("unified_library_continue_reading", "Continue reading"),
                                    title = book.cardTitle(LocalUsePdfFileNameAsDisplayName.current),
                                    author = book.cardAuthor(),
                                    progressPercent = progress,
                                    progressLabel = readerString("progress_complete", "%1\$d%% complete", progress.roundToInt()),
                                    sourceLabel = book.sourceFolder?.let { readerString("source_local_folder", "· Local folder") },
                                    coverTone = sharedMobileFileTypeColor(book.type),
                                    cardLayoutDirection = LocalLayoutDirection.current,
                                    onClick = { onOpenBook(book) },
                                    cover = { coverModifier ->
                                        SharedMobileBookCover(
                                            book = book,
                                            selected = false,
                                            pinned = book.id in state.pinnedLibraryBookIds,
                                            onTogglePinned = { onTogglePinned(book) },
                                            modifier = coverModifier.size(
                                                homeDensity.continueCoverWidth,
                                                homeDensity.continueCoverHeight,
                                            ),
                                            compact = true,
                                        )
                                    },
                                    density = homeDensity,
                                    fileTypeBadge = {
                                        SharedMobileCoverTextBadge(
                                            text = book.type.name,
                                            containerColor = Color.Black.copy(alpha = 0.62f),
                                            contentColor = Color.White,
                                        )
                                    },
                                    modifier = cardModifier,
                                )
                            },
                            bookCard = { book ->
                                SharedMobileBookCard(
                                    book = book,
                                    selected = book.id in selectedIds,
                                    pinned = book.id in state.pinnedLibraryBookIds,
                                    downloading = book.id in state.downloadingBookIds,
                                    onClick = { if (selectedIds.isEmpty()) onOpenBook(book) else onLongPressBook(book) },
                                    onLongClick = { if (shouldSelectBookOnLongPress(book.id, selectedIds)) onLongPressBook(book) },
                                    onTogglePinned = { onTogglePinned(book) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                            bookListItem = { book ->
                                SharedMobileLibraryListItem(
                                    book = book,
                                    selected = book.id in selectedIds,
                                    pinned = book.id in state.pinnedLibraryBookIds,
                                    downloading = book.id in state.downloadingBookIds,
                                    onClick = { if (selectedIds.isEmpty()) onOpenBook(book) else onLongPressBook(book) },
                                    onLongClick = { if (shouldSelectBookOnLongPress(book.id, selectedIds)) onLongPressBook(book) },
                                    onTogglePinned = { onTogglePinned(book) },
                                )
                            },
                            widthClass = sharedMobileWidthClassForWidth(maxWidth),
                            gridCells = duoGridCells,
                            density = homeDensity,
                            modifier = Modifier.fillMaxSize(),
                            winterThemeEnabled = state.appWinterThemeEnabled,
                            winterReduceMotion = rememberReaderMotionPolicy().reduceMotion,
                            contentSearchActive = contentSearchActive,
                            contentSearchResults = contentSearchResults,
                            contentResultRow = { book, result, expanded, onToggleExpand ->
                                SharedMobileLibraryContentRow(
                                    book = book,
                                    result = result,
                                    expanded = expanded,
                                    onToggleExpanded = onToggleExpand,
                                    onOpenBook = { if (selectedIds.isEmpty()) onOpenBook(book) else onLongPressBook(book) },
                                    onLongPressBook = { if (shouldSelectBookOnLongPress(book.id, selectedIds)) onLongPressBook(book) },
                                    onHitClick = { hit -> onContentHitClick(book, hit, query) },
                                )
                            },
                        )
                        }
                    }
                }
                MobileUnifiedLibrarySection.SHELVES -> {
                    val selectedShelf = selectedShelfId?.let { id -> state.shelves.firstOrNull { it.id == id } }
                    val selectedChildShelves = remember(state.shelves, selectedShelf) {
                        selectedShelf?.childShelfIds?.mapNotNull { childId ->
                            state.shelves.firstOrNull { it.id == childId }
                        }.orEmpty()
                    }
                    val shelvesBreadcrumb = remember(state.shelves, selectedShelfId) {
                        shelfBreadcrumbPath(state.shelves, selectedShelfId)
                    }
                    BoxWithConstraints(Modifier.padding(padding)) {
                        SharedAndroidUnifiedShelves(
                            // Generated tag shelves belong to the Tags destination.
                            visibleShelves = state.shelves.filter { it.type != ShelfType.TAG && it.parentShelfId == null },
                            selectedShelf = selectedShelf,
                            selectedBooks = selectedShelf?.directBooks.orEmpty(),
                            noShelvesLabel = readerString("unified_library_no_shelves", "No shelves yet"),
                            shelfKey = { it.id },
                            shelfName = { it.name },
                            shelfBookCountLabel = { shelf -> shelf.subtitleLabel() },
                            bookKey = { it.id },
                            onShelfSelected = { onViewingShelfIdChange(it.id) },
                            bookCard = { book ->
                                SharedMobileBookCard(
                                    book = book,
                                    selected = book.id in selectedIds,
                                    pinned = book.id in state.pinnedLibraryBookIds,
                                    downloading = book.id in state.downloadingBookIds,
                                    onClick = { if (selectedIds.isEmpty()) onOpenBook(book) else onLongPressBook(book) },
                                    onLongClick = { if (shouldSelectBookOnLongPress(book.id, selectedIds)) onLongPressBook(book) },
                                    onTogglePinned = { onTogglePinned(book) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            },
                            bookListItem = { book ->
                                SharedMobileLibraryListItem(
                                    book = book,
                                    selected = book.id in selectedIds,
                                    pinned = book.id in state.pinnedLibraryBookIds,
                                    downloading = book.id in state.downloadingBookIds,
                                    onClick = { if (selectedIds.isEmpty()) onOpenBook(book) else onLongPressBook(book) },
                                    onLongClick = { if (shouldSelectBookOnLongPress(book.id, selectedIds)) onLongPressBook(book) },
                                    onTogglePinned = { onTogglePinned(book) },
                                )
                            },
                            useListView = useShelfListView,
                            onListViewChange = onShelfListViewChange,
                            listViewDescription = readerString("unified_library_list_view", "List view"),
                            gridViewDescription = readerString("unified_library_grid_view", "Grid view"),
                            widthClass = sharedMobileWidthClassForWidth(maxWidth),
                            gridCells = duoGridCells,
                            density = homeDensity,
                            modifier = Modifier.fillMaxSize(),
                            childShelves = selectedChildShelves,
                            onChildShelfSelected = { onViewingShelfIdChange(it.id) },
                            foldersSectionLabel = readerString("section_folders", "Folders"),
                            filesSectionLabel = readerString("section_files", "Files"),
                            emptyShelfLabel = readerString("shelf_empty", "This shelf is empty"),
                            breadcrumbContent = {
                                if (selectedShelf != null) {
                                    SharedMobileShelfBreadcrumb(
                                        entries = shelvesBreadcrumb,
                                        onNavigate = { entry ->
                                            onViewingShelfIdChange(entry.id)
                                        },
                                        homeContentDescription = readerString("tab_shelves", "Shelves"),
                                        modifier = Modifier.padding(horizontal = 20.dp).padding(top = 12.dp),
                                    )
                                }
                            },
                            sortOrder = state.sortOrder,
                            sortLabels = SortOrder.entries.associateWith { order -> order.sharedMobileLabel() },
                            sortDescription = readerString("content_desc_sort", "Sort"),
                            selectedSortDescription = readerString("content_desc_selected", "Selected"),
                            onSortOrderChange = onSortOrderChange,
                        )
                    }
                }
                MobileUnifiedLibrarySection.TAGS -> {
                    val selectedTag = selectedTagId?.let { id -> state.allTags.firstOrNull { it.id == id } }
                    if (selectedTag == null) {
                        SharedAndroidUnifiedTags(
                            tags = state.allTags,
                            bookCountLabel = { tag ->
                                val count = state.rawLibraryBooks.count { book ->
                                    book.tags.any { it.id == tag.id }
                                }
                                readerQuantityString(
                                    "book_count",
                                    count,
                                    "%1\$d book",
                                    "%1\$d books",
                                    count,
                                )
                            },
                            noTagsLabel = readerString("desktop_no_tags_yet", "No tags yet"),
                            onTagSelected = { tag -> selectedTagId = tag.id },
                            modifier = Modifier.fillMaxSize().padding(padding),
                        )
                    } else {
                        val tagBooks = remember(state.rawLibraryBooks, selectedTag.id, state.sortOrder) {
                            sortBooks(
                                state.rawLibraryBooks.filter { book ->
                                    book.tags.any { it.id == selectedTag.id }
                                },
                                state.sortOrder,
                            )
                        }
                        val tagShelf = remember(selectedTag, tagBooks) {
                            Shelf(
                                id = "tag_${selectedTag.id}",
                                name = selectedTag.name,
                                type = ShelfType.TAG,
                                books = tagBooks,
                                directBooks = tagBooks,
                            )
                        }
                        BoxWithConstraints(Modifier.padding(padding)) {
                            SharedAndroidUnifiedShelves(
                                visibleShelves = emptyList(),
                                selectedShelf = tagShelf,
                                selectedBooks = tagBooks,
                                noShelvesLabel = readerString("desktop_no_tags_yet", "No tags yet"),
                                shelfKey = { it.id },
                                shelfName = { it.name },
                                shelfBookCountLabel = { shelf ->
                                    readerQuantityString(
                                        "book_count",
                                        shelf.bookCount,
                                        "%1\$d book",
                                        "%1\$d books",
                                        shelf.bookCount,
                                    )
                                },
                                bookKey = { it.id },
                                onShelfSelected = {},
                                bookCard = { book ->
                                    SharedMobileBookCard(
                                        book = book,
                                        selected = book.id in selectedIds,
                                        pinned = book.id in state.pinnedLibraryBookIds,
                                        downloading = book.id in state.downloadingBookIds,
                                        onClick = { if (selectedIds.isEmpty()) onOpenBook(book) else onLongPressBook(book) },
                                        onLongClick = { if (shouldSelectBookOnLongPress(book.id, selectedIds)) onLongPressBook(book) },
                                        onTogglePinned = { onTogglePinned(book) },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                },
                                bookListItem = { book ->
                                    SharedMobileLibraryListItem(
                                        book = book,
                                        selected = book.id in selectedIds,
                                        pinned = book.id in state.pinnedLibraryBookIds,
                                        downloading = book.id in state.downloadingBookIds,
                                        onClick = { if (selectedIds.isEmpty()) onOpenBook(book) else onLongPressBook(book) },
                                        onLongClick = { if (shouldSelectBookOnLongPress(book.id, selectedIds)) onLongPressBook(book) },
                                        onTogglePinned = { onTogglePinned(book) },
                                    )
                                },
                                useListView = useShelfListView,
                                onListViewChange = onShelfListViewChange,
                                listViewDescription = readerString("unified_library_list_view", "List view"),
                                gridViewDescription = readerString("unified_library_grid_view", "Grid view"),
                                widthClass = sharedMobileWidthClassForWidth(maxWidth),
                                gridCells = duoGridCells,
                                density = homeDensity,
                                modifier = Modifier.fillMaxSize(),
                                emptyShelfLabel = readerString("shelf_empty", "This shelf is empty"),
                                sortOrder = state.sortOrder,
                                sortLabels = SortOrder.entries.associateWith { order -> order.sharedMobileLabel() },
                                sortDescription = readerString("content_desc_sort", "Sort"),
                                selectedSortDescription = readerString("content_desc_selected", "Selected"),
                                onSortOrderChange = onSortOrderChange,
                            )
                        }
                    }
                }
                MobileUnifiedLibrarySection.FOLDERS -> SharedMobileFolderSyncScreen(
                    folders = state.syncedFolders,
                    books = state.rawLibraryBooks,
                    isLoading = state.isRefreshing,
                    onAddFolder = onAddFolder,
                    onScanAll = onScanFolders,
                    onSyncMetadata = onSyncFolderMetadata,
                    onLocalSyncChange = onFolderLocalSyncChange,
                    onFileTypesChange = onFolderFileTypesChange,
                    onRemoveFolder = onRemoveFolder,
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
                MobileUnifiedLibrarySection.CATALOGS -> catalogContent(Modifier.fillMaxSize().padding(padding))
                MobileUnifiedLibrarySection.AUDIOBOOKS -> SharedMobileAudiobooksSection(
                    audiobooks = audiobooks,
                    playback = audiobookPlayback,
                    ttsItems = ttsItems,
                    ttsPlayback = ttsListenState,
                    onAddAudiobook = { showAudiobookAddSheet = true },
                    onOpenPlayer = { book ->
                        playerBook = book
                        showPlayerSheet = true
                    },
                    onPlayAudiobook = { book ->
                        onPlayAudiobook(book)
                        playerBook = book
                        showPlayerSheet = true
                    },
                    onOpenTtsPlayer = { item, _ ->
                        onPrepareTtsListen(item.book)
                        ttsPlayerItem = item
                        showTtsPlayerSheet = true
                    },
                    onPlayTtsPlayer = { item ->
                        onStartTtsListen(item.book, SharedTtsListenStartPolicy.RESUME, null)
                        ttsPlayerItem = item
                        showTtsPlayerSheet = true
                    },
                    modifier = Modifier.fillMaxSize().padding(padding),
                )
            }
        },
        modifier = modifier,
        )
        }
    }
    if (showLibraryControls) {
        SharedAndroidUnifiedLibraryControlsSheet(
            currentFilter = filter,
            currentSortOrder = state.sortOrder,
            strings = SharedAndroidUnifiedControlsStrings(
                title = readerString("unified_library_sort_filter", "Sort and filter"),
                readStatus = readerString("filter_read_status", "Read status"),
                sort = readerString("content_desc_sort", "Sort"),
                advancedFilters = readerString("filter_library", "Advanced filters"),
                filterLabels = MobileUnifiedLibraryFilter.entries.associateWith { option -> readerString(option.stringKey, option.fallbackLabel) },
                sortLabels = SortOrder.entries.associateWith { it.sharedMobileLabel() },
            ),
            onFilterChanged = { filter = it },
            onSortChanged = onSortOrderChange,
            onAdvancedFilters = {
                showLibraryControls = false
                showFilters = true
            },
            onDismiss = { showLibraryControls = false },
        )
    }
    if (showFilters) {
        SharedMobileLibraryFilterDialog(
            filters = state.libraryFilters.withCanonicalFolderFilterIdentities(state.syncedFolders),
            allTags = state.allTags,
            syncedFolders = state.syncedFolders,
            readableFileTypes = SharedFileCapabilities.readableTypesFor(platform),
            fileTypeLabels = FileType.entries.associateWith { SharedFileCapabilities.displayNameFor(it) },
            readStatusLabels = ReadStatusFilter.entries.associateWith { it.sharedMobileLabel() },
            labels = sharedMobileLibraryFilterLabels(),
            onApply = ::applyUnifiedLibraryFilters,
            onDismiss = { showFilters = false },
        )
    }

    infoBook?.let { book ->
        SharedBookInfoDialog(
            book = book,
            knownTags = state.allTags,
            formattedAddedDate = formatSharedMobileBookInfoDateTime(book.timestamp),
            formattedModifiedDate = book.fileContentModifiedTimestamp.takeIf { it > 0L }?.let(::formatSharedMobileBookInfoDateTime),
            displayLocation = mobileBookInfoDisplayLocation(
                book,
                opdsLabel = readerString("source_opds", "Source: OPDS Stream"),
                inAppLabel = readerString("source_in_app", "In-App Storage"),
            ),
            // Android benchmark: info shows chips plus a tri-state tag editor,
            // never the free-text comma field.
            editLibraryTags = false,
            tagChipsContent = book.tags.takeIf { it.isNotEmpty() }?.let { tags ->
                { SharedMobileBookTagChipsRow(tags = tags) }
            },
            onOpenTags = if (onOpenTagEditor != null || contextualActions != null) {
                {
                    infoBook = null
                    requestTagEditor(setOf(book.id))
                }
            } else {
                null
            },
            onDismiss = { infoBook = null },
            onSave = { updated -> onUpdateBook(updated); infoBook = null },
            onRestore = { restored -> onUpdateBook(restored); infoBook = null },
        )
    }
    if (showCreateShelf) {
        SharedMobileCreateShelfDialog(
            title = readerString("fab_new_shelf", "New shelf"),
            onDismiss = { showCreateShelf = false },
            onCreate = { name -> onCreateShelf(name); showCreateShelf = false },
        )
    }
    if (showCreateShelfFromSelection) {
        val actions = contextualActions
        if (actions != null) {
            SharedMobileCreateShelfDialog(
                title = readerString("desktop_add_to_shelf", "Add selected books to shelf"),
                onDismiss = { showCreateShelfFromSelection = false },
                onCreate = { name ->
                    actions.createShelfFromSelectedBooks(name)
                    showCreateShelfFromSelection = false
                },
            )
        }
    }
    if (showAddToShelf) {
        val actions = contextualActions
        if (actions != null) {
            SharedAddToShelfDialog(
                shelves = state.shelves.filter { it.type == ShelfType.MANUAL },
                onDismiss = { showAddToShelf = false },
                onCreateShelf = {
                    showAddToShelf = false
                    showCreateShelfFromSelection = true
                },
                onShelvesSelected = { shelfIds ->
                    actions.addSelectedBooksToShelves(shelfIds)
                    showAddToShelf = false
                },
            )
        }
    }
    if (showRemoveBooksFromShelf) {
        val shelf = selectedShelfId?.let { id -> state.shelves.firstOrNull { it.id == id } }
        val removeCount = selectedIds.size
        // Only books actually on this shelf leave it, so the copy counts those.
        val memberCount = selectedIds.count { id -> shelf?.books?.any { it.id == id } == true }
        SharedMobileDeleteConfirmationDialog(
            title = readerQuantityString(
                "dialog_remove_from_shelf",
                removeCount,
                "Remove book from shelf?",
                "Remove books from shelf?",
                removeCount,
            ),
            body = readerQuantityString(
                "dialog_remove_from_shelf_desc",
                removeCount,
                "Remove %1\$d book from \"%2\$s\"? The book will remain in the library.",
                "Remove %1\$d books from \"%2\$s\"? The books will remain in the library.",
                memberCount.takeIf { it > 0 } ?: removeCount,
                shelf?.name.orEmpty(),
            ),
            confirmLabel = readerString("action_remove", "Remove"),
            onDismiss = { showRemoveBooksFromShelf = false },
            onConfirm = {
                val shelfId = shelf?.id
                if (shelfId != null) onRemoveBooksFromShelf(shelfId, selectedIds)
                showRemoveBooksFromShelf = false
            },
        )
    }
    if (showDeleteBooks) {
        val actions = contextualActions
        if (actions != null) {
            val containsFolderBooks = state.rawLibraryBooks.any {
                it.id in selectedIds && it.sourceFolder != null
            }
            val deleteCount = selectedIds.size
            val deleteTitle = readerQuantityString(
                "library_delete_selected_books",
                deleteCount,
                "Permanently delete %1\$d selected book?",
                "Permanently delete %1\$d selected books?",
                deleteCount,
            )
            val folderWarning = readerString(
                "dialog_warning_folder_sync_delete",
                "Warning: Some selected items are synced from a local folder. Proceeding will delete the actual files from your device storage.\n\nThis action cannot be undone.",
            )
            val notUndoable = readerString(
                "library_delete_not_undoable",
                "This action cannot be undone.",
            )
            SharedMobileDeleteConfirmationDialog(
                // Localized rather than interpolated, so the count is pluralized per locale
                // instead of always reading "book(s)".
                title = deleteTitle,
                body = if (containsFolderBooks) {
                    folderWarning
                } else {
                    readerString(
                        "library_delete_body_with_count",
                        "%1\$s %2\$s",
                        deleteTitle,
                        notUndoable,
                    )
                },
                confirmLabel = readerString("action_delete", "Delete"),
                emphasizeConfirm = containsFolderBooks,
                onDismiss = { showDeleteBooks = false },
                onConfirm = {
                    actions.deleteBooks(selectedIds)
                    showDeleteBooks = false
                },
            )
        }
    }
    if (tagDialogBookIds.isNotEmpty()) {
        val actions = contextualActions
        if (actions != null) {
            SharedMobileTagSheet(
                allTags = state.allTags,
                selectedBookIds = tagDialogBookIds,
                books = state.rawLibraryBooks,
                onCreateAndAssign = actions::createAndAssignTag,
                onToggleTag = actions::toggleTagForSelectedBooks,
                onDeleteTag = actions::deleteTag,
                onDismiss = { tagDialogBookIds = emptySet() },
            )
        }
    }
    if (showAudiobookAddSheet) {
        SharedMobileAudiobookAddSheet(
            onChooseFiles = {
                showAudiobookAddSheet = false
                (onAddAudiobookMultiple ?: onAddAudiobookFile ?: onImportBooks)()
            },
            onChooseFolder = {
                showAudiobookAddSheet = false
                (onAddAudiobookFolder ?: onImportBooks)()
            },
            onDismiss = { showAudiobookAddSheet = false },
        )
    }
    if (showPlayerSheet) {
        playerBook?.let { book ->
            SharedMobileAudiobookPlayerSheet(
                audiobook = book,
                playback = audiobookPlayback,
                onTogglePlayback = {
                    if (audiobookPlayback.bookId != book.bookId) {
                        onPlayAudiobook(book)
                    } else {
                        onToggleAudiobookPlayback()
                    }
                },
                onSeek = onSeekAudiobook,
                onSpeedChange = onAudiobookSpeedChange,
                onSleepTimer = onAudiobookSleepTimer,
                customSleepTimerMinutes = customSleepTimerMinutes,
                onCustomSleepTimerMinutesChange = onCustomSleepTimerMinutesChange,
                onStopPlayback = onStopAudiobookPlayback,
                onDismiss = { showPlayerSheet = false },
            )
        }
    }
    if (showTtsPlayerSheet) {
        ttsPlayerItem?.let { rawItem ->
            // The captured row predates preparation: overlay facts arrive
            // asynchronously (Android's prepare, iOS's ensureContent), so the
            // sheet must read the live map or the switcher stays hidden until
            // the sheet is closed and reopened.
            val item = rawItem.copy(
                mediaOverlay = ttsOverlayInfoByBook[rawItem.book.id] ?: rawItem.mediaOverlay,
            )
            SharedMobileTtsPlayerSheet(
                item = item,
                playback = ttsListenState,
                chapterTitles = ttsChapterTitles[item.book.id],
                onTogglePlayback = {
                    if (ttsListenState.bookId != item.book.id || !ttsListenState.connected) {
                        onStartTtsListen(item.book, SharedTtsListenStartPolicy.RESUME, null)
                    } else {
                        onToggleTtsPlayback()
                    }
                },
                onSeekChunk = onSeekTtsChunk,
                onSeekChapter = { index ->
                    if (ttsListenState.bookId == item.book.id && ttsListenState.connected) {
                        onSeekTtsChapter(index)
                    } else {
                        onStartTtsListen(item.book, SharedTtsListenStartPolicy.CHAPTER, index)
                    }
                },
                onSpeedChange = onTtsSpeedChange,
                onSleepTimer = onTtsSleepTimer,
                customSleepTimerMinutes = customSleepTimerMinutes,
                onCustomSleepTimerMinutesChange = onCustomSleepTimerMinutesChange,
                onStopPlayback = onStopTtsPlayback,
                onDismiss = { showTtsPlayerSheet = false },
                onOpenVoiceSettings = onOpenTtsVoiceSettings,
                // Absent pick resolves here exactly like the controller does:
                // narration when present, TTS otherwise. Never a silent switch.
                listenSource = listenSourceByBook[item.book.id]
                    ?: resolveSharedListenAudioSource(item.hasMediaOverlayNarration, null),
                onListenSourceChange = { source -> onListenSourceChange(item.book, source) },
            )
        }
    }
}

private val MobileUnifiedLibraryFilter.stringKey: String
    get() = when (this) {
        MobileUnifiedLibraryFilter.ALL -> "unified_library_all"
        MobileUnifiedLibraryFilter.READING -> "unified_library_reading"
        MobileUnifiedLibraryFilter.FINISHED -> "unified_library_finished"
        MobileUnifiedLibraryFilter.UNREAD -> "unified_library_unread"
    }

private val MobileUnifiedLibraryFilter.fallbackLabel: String
    get() = name.lowercase().replaceFirstChar { it.uppercase() }

private fun ReadStatusFilter.toMobileUnifiedLibraryFilter(): MobileUnifiedLibraryFilter = when (this) {
    ReadStatusFilter.ALL -> MobileUnifiedLibraryFilter.ALL
    ReadStatusFilter.UNREAD -> MobileUnifiedLibraryFilter.UNREAD
    ReadStatusFilter.IN_PROGRESS -> MobileUnifiedLibraryFilter.READING
    ReadStatusFilter.COMPLETED -> MobileUnifiedLibraryFilter.FINISHED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SharedMobileHomeScreen(
    state: SharedReaderScreenState,
    actions: SharedMobileHomeActions,
    importedCoverPath: String? = null,
    showTopBar: Boolean = true,
    homeOverflowCapabilities: SharedMobileHomeOverflowCapabilities = SharedMobileHomeOverflowCapabilities(),
    fpsOverlayEnabled: Boolean = false,
    onFpsOverlayToggle: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val selectedIds = state.selectedBookIds
    val isContextualMode = selectedIds.isNotEmpty()
    var showCreateShelf by remember { mutableStateOf(false) }
    var showAddToShelf by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showRemoveFromRecents by remember { mutableStateOf(false) }
    var showCloseAllTabsConfirmation by remember { mutableStateOf(false) }
    var infoBook by remember { mutableStateOf<BookItem?>(null) }
    val model = remember(
        state.recentBooks,
        state.openTabs,
        state.openTabIds,
        state.activeTabBookId,
        state.isTabsEnabled,
        state.pinnedHomeBookIds,
        state.selectedBookIds,
        state.rawLibraryBooks
    ) {
        state.toNonReaderHomeLayoutModel()
    }
    // Every open tab, both readers. Home's old strip only listed fixed-layout tabs; the
    // top-bar switcher replaces it and answers "what is open?" for the whole library.
    val switcherTabs = remember(
        state.textOpenTabs,
        state.openTabs,
        state.activeTextTabBookId,
        state.activeTabBookId,
        state.isTabsEnabled,
        state.usePdfFileNameAsDisplayName
    ) {
        if (state.isTabsEnabled) state.openTabsForSwitcher() else emptyList()
    }
    val tabBooksById = remember(state.textOpenTabs, state.openTabs) {
        (state.textOpenTabs + state.openTabs).associateBy { it.id }
    }
    val tabsChapterTemplate = readerString("home_tabs_chapter", "Chapter %1\$d")
    val tabsPageTemplate = readerString("home_tabs_page", "Page %1\$d")
    val tabsPercentTemplate = readerString("home_tabs_percent", "%1\$d%%")

    Scaffold(
        modifier = modifier,
        topBar = {
            if (showTopBar) {
                if (isContextualMode) {
                    SharedSelectionTopBar(
                        selectedCount = selectedIds.size,
                        onClose = actions::clearSelection,
                    )
                } else {
                    SharedMobileHomeTopBar(
                        onDrawerClick = actions::openDrawer,
                        onSettingsClick = actions::openSettings,
                        onAppThemeClick = actions::openAppTheme,
                        isTabsEnabled = state.isTabsEnabled,
                        useStrictFileFilter = state.useStrictFileFilter,
                        usePdfFileNameAsDisplayName = state.usePdfFileNameAsDisplayName,
                        onAboutClick = actions::openAbout,
                        onTabsToggle = actions::toggleTabs,
                        onExternalFileBehaviorClick = actions::openExternalFileBehavior,
                        onStrictFilterToggle = actions::toggleStrictFileFilter,
                        onPdfFileNameToggle = actions::togglePdfFileNameDisplay,
                        onLanguageClick = actions::openLanguage,
                        hideReaderAi = state.hideReaderAi,
                        homeOverflowCapabilities = homeOverflowCapabilities,
                        onToggleReaderAi = actions::toggleReaderAi,
                        onClearReflowCache = actions::clearReflowCache,
                        onExportLogs = actions::exportLogs,
                        fpsOverlayEnabled = fpsOverlayEnabled,
                        onFpsOverlayToggle = onFpsOverlayToggle,
                        tabsMenu = {
                            if (switcherTabs.isNotEmpty()) {
                                SharedTabsMenuButton(
                                    tabs = switcherTabs,
                                    label = readerString("home_tabs_title", "Tabs"),
                                    openTabsDescription = readerString("content_desc_open_tabs", "Open tabs"),
                                    closeTabDescription = readerString("close_tab", "Close tab"),
                                    openCountLabel = readerString(
                                        "home_tabs_open_count",
                                        "%1\$d open",
                                        switcherTabs.size,
                                    ),
                                    epubLabel = readerString("home_tabs_epub", "EPUB"),
                                    pdfLabel = readerString("home_tabs_pdf", "PDF"),
                                    chapterLabel = { number ->
                                        formatAndroidString(tabsChapterTemplate, listOf(number))
                                    },
                                    pageLabel = { number ->
                                        formatAndroidString(tabsPageTemplate, listOf(number))
                                    },
                                    percentLabel = { percent ->
                                        formatAndroidString(tabsPercentTemplate, listOf(percent))
                                    },
                                    closeAllLabel = if (switcherTabs.size > 1) {
                                        readerString("home_tabs_close_all", "Close all tabs")
                                    } else {
                                        null
                                    },
                                    onCloseAllTabs = {
                                        showCloseAllTabsConfirmation = true
                                    },
                                    onTabSelected = { tab ->
                                        tabBooksById[tab.bookId]?.let(actions::openBook)
                                    },
                                    onTabClosed = { tab ->
                                        tabBooksById[tab.bookId]?.let(actions::closeTab)
                                    },
                                    dragToReorderDescription = readerString(
                                        "content_desc_drag_to_reorder",
                                        "Drag to reorder",
                                    ),
                                    onTabOrderCommitted = actions::reorderTabs,
                                    cover = { tab, coverModifier ->
                                        val book = tabBooksById[tab.bookId]
                                        if (book?.coverImagePath != null) {
                                            LocalBookCoverImage(
                                                path = book.coverImagePath,
                                                contentDescription = null,
                                                modifier = coverModifier,
                                            )
                                        } else {
                                            Box(
                                                coverModifier.background(
                                                    MaterialTheme.colorScheme.surfaceVariant,
                                                ),
                                            )
                                        }
                                    },
                                    modifier = Modifier.padding(end = 4.dp),
                                )
                            }
                        },
                    )
                }
            }
        }
    ) { padding ->
        val homeContent: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                if (model.isEmpty) {
                    SharedMobileEmptyLibrary(
                        title = if (model.isLibraryEmpty) {
                            readerString("library_empty_title", "Your library is empty")
                        } else {
                            readerString("recent_empty_title", "No recent files")
                        },
                        message = if (model.isLibraryEmpty) {
                            readerString("library_empty_desc", "Select a PDF, EPUB, comic, or document to start reading.")
                        } else {
                            readerString("recent_empty_desc", "Open books from the library and they will appear here.")
                        },
                        actionLabel = readerString("select_file", "Select file"),
                        onAction = actions::importBooks,
                        secondaryActionLabel = if (model.isLibraryEmpty) readerString("sync_folder", "Sync folder") else null,
                        onSecondaryAction = actions::navigateToFolderSync,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        item(key = "recent") {
                            SharedMobileBookGridSection(
                                title = readerString("recent_files", "Recent files"),
                                books = state.mobileRecentBooks(),
                                selectedBookIds = selectedIds,
                                pinnedBookIds = state.pinnedHomeBookIds,
                                downloadingBookIds = state.downloadingBookIds,
                                onOpenBook = { book ->
                                    when (mobileBookTapIntent(selectedIds)) {
                                        SharedMobileBookTapIntent.OPEN -> actions.openBook(book)
                                        SharedMobileBookTapIntent.TOGGLE_SELECTION -> actions.longPressBook(book)
                                    }
                                },
                                onLongPressBook = { book ->
                                    if (shouldSelectBookOnLongPress(book.id, selectedIds)) {
                                        actions.longPressBook(book)
                                    }
                                },
                                onTogglePinned = actions::togglePinned
                            )
                        }
                    }
                }
                if (!model.isEmpty) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(onClick = actions::importBooks) { Text(readerString("select_file", "Select file")) }
                        Button(onClick = actions::navigateToFolderSync) { Text(readerString("sync_folder", "Sync folder")) }
                    }
                }
                if (state.isLoading) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background.copy(alpha = 0.7f),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
        val canRefresh = state.isSyncEnabled || state.syncedFolders.any { it.localSyncEnabled }
        Box(Modifier.fillMaxSize()) {
            if (canRefresh) {
                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = actions::refresh,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    homeContent()
                }
            } else {
                homeContent()
            }
            // The count and the way out stay in the bar; the actions float within thumb reach.
            if (isContextualMode) {
                SharedSelectionToolbar(
                    selectedCount = selectedIds.size,
                    onSelectAll = actions::selectAll,
                    onPin = actions::toggleSelectedPins,
                    onAddToShelf = { showAddToShelf = true },
                    onTag = { showTagDialog = true },
                    onInfo = selectedIds.singleOrNull()?.let { id ->
                        state.recentBooks.firstOrNull { it.id == id }?.let { book -> { infoBook = book } }
                    },
                    onSave = selectedIds.singleOrNull()?.let { id ->
                        state.recentBooks.firstOrNull { it.id == id }
                            ?.takeIf { it.canExportOriginalFile() }
                            ?.let { book -> { actions.saveBook(book) } }
                    },
                    onShare = selectedIds.singleOrNull()?.let { id ->
                        state.recentBooks.firstOrNull { it.id == id }
                            ?.takeIf { it.canExportOriginalFile() }
                            ?.let { book -> { actions.shareBook(book) } }
                    },
                    onExportAnnotations = selectedIds.singleOrNull()?.let { id ->
                        state.recentBooks.firstOrNull { it.id == id }?.let { book -> { actions.exportAnnotations(book) } }
                    },
                    onDelete = { showRemoveFromRecents = true },
                    onClear = actions::clearSelection,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp),
                )
            }
        }
    }
    if (showRemoveFromRecents) {
        SharedMobileDeleteConfirmationDialog(
            title = readerString("dialog_remove_from_recents", "Remove from recent files?"),
            body = "Remove ${selectedIds.size} selected book(s) from recent files? They will remain in your library.",
            onDismiss = { showRemoveFromRecents = false },
            onConfirm = {
                actions.removeSelectedBooksFromRecents()
                showRemoveFromRecents = false
            },
        )
    }
    if (showCloseAllTabsConfirmation) {
        SharedMobileDeleteConfirmationDialog(
            title = readerString("dialog_close_all_tabs", "Close all tabs?"),
            body = readerString(
                "dialog_close_all_tabs_desc",
                "Are you sure you want to close all open tabs?",
            ),
            confirmLabel = readerString("action_close", "Close"),
            emphasizeConfirm = true,
            onDismiss = { showCloseAllTabsConfirmation = false },
            onConfirm = {
                actions.closeAllTabs()
                showCloseAllTabsConfirmation = false
            },
        )
    }
    if (showAddToShelf) {
        SharedAddToShelfDialog(
            shelves = state.shelves.filter { it.type == ShelfType.MANUAL },
            onDismiss = { showAddToShelf = false },
            onCreateShelf = {
                showAddToShelf = false
                showCreateShelf = true
            },
            onShelvesSelected = { shelfIds ->
                actions.addSelectedBooksToShelves(shelfIds)
                showAddToShelf = false
            },
        )
    }
    if (showCreateShelf) {
        SharedMobileCreateShelfDialog(
            title = readerString("desktop_add_to_shelf", "Add selected books to shelf"),
            onDismiss = { showCreateShelf = false },
            onCreate = { name ->
                actions.createShelfFromSelectedBooks(name)
                showCreateShelf = false
            }
        )
    }
    if (showTagDialog) {
        SharedMobileTagSheet(
            allTags = state.allTags,
            selectedBookIds = selectedIds,
            books = state.rawLibraryBooks,
            onCreateAndAssign = actions::createAndAssignTag,
            onToggleTag = actions::toggleTagForSelectedBooks,
            onDeleteTag = actions::deleteTag,
            onDismiss = { showTagDialog = false },
        )
    }
    infoBook?.let { book ->
        SharedBookInfoDialog(
            book = book,
            knownTags = state.allTags,
            formattedAddedDate = formatSharedMobileBookInfoDateTime(book.timestamp),
            formattedModifiedDate = book.fileContentModifiedTimestamp
                .takeIf { it > 0L }
                ?.let(::formatSharedMobileBookInfoDateTime),
            displayLocation = mobileBookInfoDisplayLocation(
                book,
                opdsLabel = readerString("source_opds", "Source: OPDS Stream"),
                inAppLabel = readerString("source_in_app", "In-App Storage"),
            ),
            onRequestCover = actions::importCover,
            externallySelectedCoverPath = importedCoverPath,
            onDismiss = { infoBook = null },
            onSave = {
                actions.updateBook(it)
                infoBook = null
            },
            onRestore = {
                actions.updateBook(it)
                infoBook = null
            }
        )
    }
}

@Composable
fun SharedMobileLibraryScreen(
    state: SharedReaderScreenState,
    selectedTab: SharedMobileLibraryTab,
    onTabChange: (SharedMobileLibraryTab) -> Unit,
    opdsState: SharedOpdsScreenState,
    onImportBooks: () -> Unit,
    onOpenBook: (BookItem) -> Unit,
    onLongPressBook: (BookItem) -> Unit,
    onSearchQueryChange: (String) -> Unit = {},
    onSearchActiveChange: (Boolean) -> Unit = {},
    onSortOrderChange: (SortOrder) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onSelectAll: (Set<String>) -> Unit = { _ -> },
    onFilterClick: () -> Unit = {},
    onClearFilters: () -> Unit = {},
    onRemoveFilters: (LibraryFilters) -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onNewShelfClick: () -> Unit = {},
    onOpenShelf: (Shelf) -> Unit = {},
    onLongPressShelf: (Shelf) -> Unit = {},
    onTogglePinned: (BookItem) -> Unit = {},
    onToggleSelectedPins: (Set<String>) -> Unit = {},
    onUpdateBook: (BookItem) -> Unit = {},
    onSaveBook: (BookItem) -> Unit = {},
    onShareBook: (BookItem) -> Unit = {},
    onExportAnnotations: (BookItem) -> Unit = {},
    onImportCover: () -> Unit = {},
    importedCoverPath: String? = null,
    onCreateAndAssignTag: (Set<String>, String) -> Unit = { _, _ -> },
    onToggleTagForBooks: (Set<String>, String, Boolean) -> Unit = { _, _, _ -> },
    onDeleteTag: (String) -> Unit = {},
    onCreateShelf: (String, Set<String>) -> Unit = { _, _ -> },
    onAddBooksToShelves: (Set<String>, Set<String>) -> Unit = { _, _ -> },
    onRemoveBooksFromShelf: (Shelf, Set<String>) -> Unit = { _, _ -> },
    onDeleteBooks: (Set<String>) -> Unit = {},
    onDeleteShelves: (Set<String>) -> Unit = {},
    onAddFolder: () -> Unit = {},
    onScanFolders: () -> Unit = {},
    onSyncFolderMetadata: () -> Unit = {},
    onFolderLocalSyncChange: (SyncedFolder, Boolean) -> Unit = { _, _ -> },
    onFolderFileTypesChange: (SyncedFolder, Set<FileType>) -> Unit = { _, _ -> },
    onRemoveFolder: (SyncedFolder) -> Unit = {},
    onRenameShelf: (Shelf, String) -> Unit = { _, _ -> },
    onNavigateShelfBack: () -> Unit = {},
    onShelfAddBooksStateChange: (Boolean, AddBooksSource) -> Unit = { _, _ -> },
    onOpenCatalog: (OpdsCatalog) -> Unit = {},
    onOpenFeedUrl: (String) -> Unit = {},
    onOpdsNavigateBack: () -> Unit = {},
    onOpdsSearch: (String) -> Unit = {},
    onOpdsLoadNextPage: () -> Unit = {},
    onAddCatalog: (String, String, String?, String?) -> Unit = { _, _, _, _ -> },
    onUpdateCatalog: (String, String, String, String?, String?) -> Unit = { _, _, _, _, _ -> },
    onRemoveCatalog: (OpdsCatalog) -> Unit = {},
    onDeleteCatalogStreams: (String) -> Unit = {},
    onDownloadOpdsBook: (OpdsEntry, OpdsAcquisition) -> Unit = { _, _ -> },
    onStreamOpdsBook: (OpdsEntry, OpdsCatalog?) -> Unit = { _, _ -> },
    onClearOpdsError: () -> Unit = {},
    onOpdsDownloadLocationChange: (SharedOpdsDownloadLocation) -> Unit = {},
    opdsCoverContent: (@Composable (OpdsEntry, Modifier) -> Unit)? = null,
    // Android benchmark: readable file types differ per platform (FileCapabilities.kt).
    // Defaults to IOS to preserve current iOS callers; Android must pass ANDROID on adoption.
    platform: ReaderPlatform = ReaderPlatform.IOS,
    modifier: Modifier = Modifier
) {
    val selectedIds = state.selectedBookIds
    val selectedShelves = state.selectedShelfIds
    val isBookContextualMode = selectedIds.isNotEmpty()
    val isShelfContextualMode = selectedShelves.isNotEmpty() &&
        selectedTab in setOf(SharedMobileLibraryTab.SHELVES, SharedMobileLibraryTab.FOLDERS)
    var showFilters by remember { mutableStateOf(false) }
    var showCreateShelf by remember { mutableStateOf(false) }
    var showAddToShelf by remember { mutableStateOf(false) }
    var showDeleteBooks by remember { mutableStateOf(false) }
    var showDeleteShelves by remember { mutableStateOf(false) }
    var infoBook by remember { mutableStateOf<BookItem?>(null) }
    var showTagDialog by remember { mutableStateOf(false) }
    val viewedShelf = state.viewingShelfId?.let { id -> state.shelves.firstOrNull { it.id == id } }
    val sortedSearchedBooks = remember(
        state.rawLibraryBooks,
        state.searchQuery,
        state.libraryFilters,
        state.syncedFolders,
        state.sortOrder,
        state.pinnedLibraryBookIds,
    ) {
        state.visibleIosLibraryBooks()
    }

    if (viewedShelf != null) {
        val shelfBreadcrumb = remember(state.shelves, viewedShelf.id) {
            shelfBreadcrumbPath(state.shelves, viewedShelf.id)
        }
        SharedMobileShelfDetail(
            shelf = viewedShelf,
            libraryBooks = state.rawLibraryBooks,
            shelves = state.shelves,
            knownTags = state.allTags,
            sortOrder = state.sortOrder,
            selectedBookIds = selectedIds,
            pinnedBookIds = state.pinnedLibraryBookIds,
            downloadingBookIds = state.downloadingBookIds,
            onBack = {
                viewedShelf.parentShelfId
                    ?.let { parentId -> state.shelves.firstOrNull { it.id == parentId } }
                    ?.let(onOpenShelf)
                    ?: onNavigateShelfBack()
            },
            onOpenChildShelf = onOpenShelf,
            onOpenBook = onOpenBook,
            onLongPressBook = onLongPressBook,
            onTogglePinned = onTogglePinned,
            onClearSelection = onClearSelection,
            onSortOrderChange = onSortOrderChange,
            onCreateAndAssignTag = onCreateAndAssignTag,
            onToggleTagForBooks = onToggleTagForBooks,
            onDeleteTag = onDeleteTag,
            onUpdateBook = onUpdateBook,
            onSaveBook = onSaveBook,
            onShareBook = onShareBook,
            onExportAnnotations = onExportAnnotations,
            onImportCover = onImportCover,
            importedCoverPath = importedCoverPath,
            onRemoveBooks = { ids -> onRemoveBooksFromShelf(viewedShelf, ids) },
            onAddBooks = { ids -> onAddBooksToShelves(ids, setOf(viewedShelf.id)) },
            onRenameShelf = { name -> onRenameShelf(viewedShelf, name) },
            onDeleteShelf = { onDeleteShelves(setOf(viewedShelf.id)) },
            initialIsAddingBooks = state.isAddingBooksToShelf,
            initialAddBooksSource = state.addBooksSource,
            onAddingBooksStateChange = onShelfAddBooksStateChange,
            modifier = modifier,
            breadcrumbEntries = shelfBreadcrumb,
            homeContentDescription = readerString("tab_shelves", "Shelves"),
            onBreadcrumbNavigate = { entry ->
                if (entry.id == null) {
                    onNavigateShelfBack()
                } else {
                    state.shelves.firstOrNull { it.id == entry.id }?.let(onOpenShelf)
                }
            },
        )
        return
    }

    val tabTitles = SharedMobileLibraryTab.entries.map { it.sharedMobileLabel() }
    val pagerState = rememberPagerState(
        initialPage = selectedTab.ordinal.coerceIn(0, SharedMobileLibraryTab.entries.lastIndex),
        pageCount = { SharedMobileLibraryTab.entries.size },
    )
    val pagerScope = rememberCoroutineScope()
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .drop(1)
            .distinctUntilChanged()
            .collect { page ->
                SharedMobileLibraryTab.entries.getOrNull(page)?.let(onTabChange)
            }
    }
    LaunchedEffect(selectedTab) {
        if (!pagerState.isScrollInProgress && pagerState.currentPage != selectedTab.ordinal) {
            pagerScope.launch { pagerState.animateScrollToPage(selectedTab.ordinal) }
        }
    }

    SharedAndroidLibraryScaffold(
        pagerState = pagerState,
        scope = pagerScope,
        tabTitles = tabTitles,
        hasBookSelection = isBookContextualMode,
        hasShelfSelection = isShelfContextualMode,
        isSearchActive = state.isSearchActive,
        searchQuery = state.searchQuery,
        showAddFileFab = sortedSearchedBooks.isNotEmpty(),
        strings = SharedAndroidLibraryScaffoldStrings(
            title = readerString("library_title", "Library"),
            searchPlaceholder = readerString("search_placeholder", "Search books"),
            closeSearchDescription = readerString("content_desc_close_search", "Close search"),
            clearQueryDescription = readerString("content_desc_clear_query", "Clear search"),
            addFile = readerString("select_file", "Add file"),
            newShelf = readerString("fab_new_shelf", "New shelf"),
        ),
        onSearchQueryChange = onSearchQueryChange,
        onSearchActiveChange = onSearchActiveChange,
        onSelectFile = onImportBooks,
        onNewShelf = { showCreateShelf = true; onNewShelfClick() },
        onTabAnimationStarted = { _, _ -> },
        onTabAnimationFinished = { _, _ -> },
        nowNanos = { currentTimestamp() },
        bookContextualTopBar = {
            SharedSelectionTopBar(
                selectedCount = selectedIds.size,
                onClose = onClearSelection,
            )
        },
        shelfContextualTopBar = {
            SharedSelectionTopBar(
                selectedCount = selectedShelves.size,
                onClose = onClearSelection,
            )
        },
        contextualToolbar = when {
            isBookContextualMode -> {
                {
                    SharedSelectionToolbar(
                        selectedCount = selectedIds.size,
                        onSelectAll = { onSelectAll(sortedSearchedBooks.mapTo(linkedSetOf()) { it.id }) },
                        onPin = { onToggleSelectedPins(selectedIds) },
                        onAddToShelf = { showAddToShelf = true },
                        onTag = { showTagDialog = true },
                        onShare = selectedIds.singleOrNull()?.let { id ->
                            state.libraryBooks.firstOrNull { it.id == id }
                                ?.takeIf { it.canExportOriginalFile() }
                                ?.let { book -> { onShareBook(book) } }
                        },
                        onExportAnnotations = selectedIds.singleOrNull()?.let { id ->
                            state.libraryBooks.firstOrNull { it.id == id }?.let { book -> { onExportAnnotations(book) } }
                        },
                        onInfo = selectedIds.singleOrNull()?.let { id ->
                            state.libraryBooks.firstOrNull { it.id == id }?.let { book -> { infoBook = book } }
                        },
                        onSave = selectedIds.singleOrNull()?.let { id ->
                            state.libraryBooks.firstOrNull { it.id == id }
                                ?.takeIf { it.canExportOriginalFile() }
                                ?.let { book -> { onSaveBook(book) } }
                        },
                        onDelete = { showDeleteBooks = true },
                        onClear = onClearSelection,
                    )
                }
            }
            isShelfContextualMode -> {
                {
                    SharedSelectionToolbar(
                        selectedCount = selectedShelves.size,
                        onSelectAll = null,
                        onPin = null,
                        onDelete = { showDeleteShelves = true },
                        onClear = onClearSelection,
                    )
                }
            }
            else -> null
        },
        normalTopBarActions = {
            if (pagerState.currentPage == 0) {
                IconButton(onClick = { showFilters = true; onFilterClick() }, modifier = Modifier.testTag("MobileLibraryFilter")) {
                    Icon(
                        Icons.Default.FilterList,
                        contentDescription = readerString("content_desc_filter", "Filter"),
                        tint = if (state.libraryFilters.isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SharedMobileLibrarySortControl(
                    sortOrder = state.sortOrder,
                    labels = SortOrder.entries.associateWith { it.sharedMobileLabel() },
                    selectedContentDescription = readerString("content_desc_selected", "Selected"),
                    onSortOrderChange = onSortOrderChange,
                    icon = {
                        Icon(
                            Icons.Default.Sort,
                            contentDescription = readerString("content_desc_sort", "Sort"),
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
                IconButton(onClick = { onSearchActiveChange(true) }, modifier = Modifier.testTag("MobileLibrarySearch")) {
                    Icon(Icons.Default.Search, contentDescription = readerString("action_search", "Search"))
                }
            }
            IconButton(onClick = onSettingsClick, modifier = Modifier.testTag("MobileLibrarySettings")) {
                Icon(Icons.Default.Settings, contentDescription = readerString("settings", "Settings"))
            }
        },
        filterChips = {
            AnimatedVisibility(visible = state.libraryFilters.isActive && pagerState.currentPage == 0) {
                SharedMobileLibraryFilterChips(
                    filters = state.libraryFilters,
                    fileTypesLabel = readerString(
                        "filter_types",
                        "Types: %1\$s",
                        state.libraryFilters.fileTypes.joinToString { it.name },
                    ),
                    foldersLabel = readerString(
                        "filter_folders",
                        "Folders: %1\$s",
                        state.libraryFilters.sourceFolders.size,
                    ),
                    statusLabel = readerString(
                        "filter_status",
                        "Status: %1\$s",
                        state.libraryFilters.readStatus.sharedMobileLabel(),
                    ),
                    tagsLabel = readerString(
                        "filter_tags",
                        "Tags: %1\$s",
                        state.libraryFilters.tagIds.size,
                    ),
                    clearContentDescription = readerString("action_clear", "Clear"),
                    onRemoveFilters = onRemoveFilters,
                )
            }
        },
        pageContent = { page ->
            when (SharedMobileLibraryTab.entries.getOrNull(page)) {
                SharedMobileLibraryTab.BOOKS -> when (
                    mobileLibraryBooksState(sortedSearchedBooks.size, state.searchQuery)
                ) {
                    SharedMobileLibraryBooksState.CONTENT -> SharedMobileBookList(
                        books = sortedSearchedBooks,
                        selectedBookIds = state.selectedBookIds,
                        pinnedBookIds = state.pinnedLibraryBookIds,
                        downloadingBookIds = state.downloadingBookIds,
                        onOpenBook = { book ->
                            when (mobileBookTapIntent(selectedIds)) {
                                SharedMobileBookTapIntent.OPEN -> onOpenBook(book)
                                SharedMobileBookTapIntent.TOGGLE_SELECTION -> onLongPressBook(book)
                            }
                        },
                        onLongPressBook = onLongPressBook,
                        onTogglePinned = onTogglePinned,
                        empty = {},
                        modifier = Modifier.fillMaxSize()
                    )

                    SharedMobileLibraryBooksState.SEARCH_NO_RESULTS -> Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            readerString(
                                "no_results_found",
                                "No results found for \"%1\$s\"",
                                state.searchQuery.trim(),
                            )
                        )
                    }

                    SharedMobileLibraryBooksState.EMPTY_LIBRARY -> SharedMobileEmptyLibrary(
                        title = readerString("library_empty_title", "Your library is empty"),
                        message = readerString("library_empty_desc", "Select a PDF, EPUB, comic, or document to start reading."),
                        actionLabel = readerString("select_file", "Select file"),
                        onAction = onImportBooks,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                SharedMobileLibraryTab.SHELVES -> SharedMobileShelfList(
                    shelves = topLevelMobileShelves(state.shelves),
                    onOpenShelf = { shelf ->
                        when (mobileShelfTapIntent(selectedShelves)) {
                            SharedMobileShelfTapIntent.OPEN -> onOpenShelf(shelf)
                            SharedMobileShelfTapIntent.TOGGLE_SELECTION -> onLongPressShelf(shelf)
                        }
                    },
                    onLongPressShelf = { shelf ->
                        if (
                            shelf.type == ShelfType.MANUAL &&
                            shelf.id != "unshelved" &&
                            shouldSelectShelfOnLongPress(shelf.id, selectedShelves)
                        ) {
                            onLongPressShelf(shelf)
                        }
                    },
                    selectedShelfIds = state.selectedShelfIds,
                    modifier = Modifier.fillMaxSize()
                )

                SharedMobileLibraryTab.FOLDERS -> SharedMobileFolderSyncScreen(
                    folders = state.syncedFolders,
                    books = state.rawLibraryBooks,
                    isLoading = state.isRefreshing,
                    onAddFolder = onAddFolder,
                    onScanAll = onScanFolders,
                    onSyncMetadata = onSyncFolderMetadata,
                    onLocalSyncChange = onFolderLocalSyncChange,
                    onFileTypesChange = onFolderFileTypesChange,
                    onRemoveFolder = onRemoveFolder,
                    modifier = Modifier.fillMaxSize()
                )

                SharedMobileLibraryTab.CATALOGS -> {
                    val catalogModifier = Modifier.fillMaxSize()
                    if (opdsCoverContent == null) {
                        SharedOpdsScreen(
                            state = opdsState, localLibraryBooks = state.rawLibraryBooks,
                            onOpenCatalog = onOpenCatalog, onOpenFeedUrl = onOpenFeedUrl,
                            onNavigateBack = onOpdsNavigateBack, onSearch = onOpdsSearch,
                            onLoadNextPage = onOpdsLoadNextPage, onAddCatalog = onAddCatalog,
                            onUpdateCatalog = onUpdateCatalog, onRemoveCatalog = onRemoveCatalog,
                            onDeleteCatalogStreams = onDeleteCatalogStreams,
                            onDownloadBook = onDownloadOpdsBook, onReadBook = onOpenBook,
                            onStreamBook = onStreamOpdsBook, onClearError = onClearOpdsError,
                            onDownloadLocationChange = onOpdsDownloadLocationChange,
                            syncedFolders = state.syncedFolders,
                            mobileLayout = true, modifier = catalogModifier,
                        )
                    } else {
                        SharedOpdsScreen(
                            state = opdsState, localLibraryBooks = state.rawLibraryBooks,
                            onOpenCatalog = onOpenCatalog, onOpenFeedUrl = onOpenFeedUrl,
                            onNavigateBack = onOpdsNavigateBack, onSearch = onOpdsSearch,
                            onLoadNextPage = onOpdsLoadNextPage, onAddCatalog = onAddCatalog,
                            onUpdateCatalog = onUpdateCatalog, onRemoveCatalog = onRemoveCatalog,
                            onDeleteCatalogStreams = onDeleteCatalogStreams,
                            onDownloadBook = onDownloadOpdsBook, onReadBook = onOpenBook,
                            onStreamBook = onStreamOpdsBook, onClearError = onClearOpdsError,
                            onDownloadLocationChange = onOpdsDownloadLocationChange,
                            syncedFolders = state.syncedFolders,
                            coverContent = opdsCoverContent, mobileLayout = true, modifier = catalogModifier,
                        )
                    }
                }

                null -> Unit
            }
        },
    )

    if (showFilters) {
        SharedMobileLibraryFilterDialog(
            filters = state.libraryFilters.withCanonicalFolderFilterIdentities(state.syncedFolders),
            allTags = state.allTags,
            syncedFolders = state.syncedFolders,
            readableFileTypes = SharedFileCapabilities.readableTypesFor(platform),
            fileTypeLabels = FileType.entries.associateWith { SharedFileCapabilities.displayNameFor(it) },
            readStatusLabels = ReadStatusFilter.entries.associateWith { it.sharedMobileLabel() },
            labels = sharedMobileLibraryFilterLabels(),
            onApply = onRemoveFilters,
            onDismiss = { showFilters = false },
        )
    }
    if (showCreateShelf) {
        SharedMobileCreateShelfDialog(
            title = if (selectedIds.isEmpty()) {
                readerString("fab_new_shelf", "New shelf")
            } else {
                readerString("desktop_add_to_shelf", "Add selected books to shelf")
            },
            onDismiss = { showCreateShelf = false },
            onCreate = { name ->
                onCreateShelf(name, selectedIds)
                showCreateShelf = false
            }
        )
    }
    if (showAddToShelf) {
        SharedAddToShelfDialog(
            shelves = state.shelves.filter { it.type == ShelfType.MANUAL },
            onDismiss = { showAddToShelf = false },
            onCreateShelf = {
                showAddToShelf = false
                showCreateShelf = true
            },
            onShelvesSelected = { shelfIds ->
                onAddBooksToShelves(selectedIds, shelfIds)
                showAddToShelf = false
            },
        )
    }
    if (showDeleteBooks) {
        val containsFolderBooks = state.rawLibraryBooks.any {
            it.id in selectedIds && it.sourceFolder != null
        }
        SharedMobileDeleteConfirmationDialog(
            title = "Permanently delete ${selectedIds.size} selected book(s)?",
            body = if (containsFolderBooks) {
                "Warning: Some selected items are synced from a local folder. Proceeding will delete the actual files from your device storage.\n\nThis action cannot be undone."
            } else {
                "Permanently delete ${selectedIds.size} selected book(s)? This action cannot be undone."
            },
            confirmLabel = readerString("action_delete", "Delete"),
            emphasizeConfirm = containsFolderBooks,
            onDismiss = { showDeleteBooks = false },
            onConfirm = {
                onDeleteBooks(selectedIds)
                showDeleteBooks = false
            }
        )
    }
    if (showDeleteShelves) {
        SharedMobileDeleteConfirmationDialog(
            title = readerString("dialog_delete_shelves_title", "Delete shelves?"),
            body = "Delete ${selectedShelves.size} selected shelf/shelves? Books will remain in the library.",
            confirmLabel = readerString("action_delete", "Delete"),
            onDismiss = { showDeleteShelves = false },
            onConfirm = {
                onDeleteShelves(selectedShelves)
                showDeleteShelves = false
            }
        )
    }
    infoBook?.let { book ->
        SharedBookInfoDialog(
            book = book,
            knownTags = state.allTags,
            formattedAddedDate = formatSharedMobileBookInfoDateTime(book.timestamp),
            formattedModifiedDate = book.fileContentModifiedTimestamp
                .takeIf { it > 0L }
                ?.let(::formatSharedMobileBookInfoDateTime),
            displayLocation = mobileBookInfoDisplayLocation(
                book,
                opdsLabel = readerString("source_opds", "Source: OPDS Stream"),
                inAppLabel = readerString("source_in_app", "In-App Storage"),
            ),
            onRequestCover = onImportCover,
            externallySelectedCoverPath = importedCoverPath,
            onDismiss = { infoBook = null },
            onSave = {
                onUpdateBook(it)
                infoBook = null
            },
            onRestore = {
                onUpdateBook(it)
                infoBook = null
            }
        )
    }
    if (showTagDialog) {
        SharedMobileTagSheet(
            allTags = state.allTags,
            selectedBookIds = selectedIds,
            books = state.rawLibraryBooks,
            onCreateAndAssign = { name -> onCreateAndAssignTag(selectedIds, name) },
            onToggleTag = { tagId, assign -> onToggleTagForBooks(selectedIds, tagId, assign) },
            onDeleteTag = onDeleteTag,
            onDismiss = { showTagDialog = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedMobileShelfDetail(
    shelf: Shelf,
    libraryBooks: List<BookItem>,
    shelves: List<Shelf>,
    knownTags: List<Tag>,
    sortOrder: SortOrder,
    selectedBookIds: Set<String>,
    pinnedBookIds: Set<String>,
    downloadingBookIds: Set<String>,
    onBack: () -> Unit,
    onOpenChildShelf: (Shelf) -> Unit,
    onOpenBook: (BookItem) -> Unit,
    onLongPressBook: (BookItem) -> Unit,
    onTogglePinned: (BookItem) -> Unit,
    onClearSelection: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onCreateAndAssignTag: (Set<String>, String) -> Unit,
    onToggleTagForBooks: (Set<String>, String, Boolean) -> Unit,
    onDeleteTag: (String) -> Unit,
    onUpdateBook: (BookItem) -> Unit,
    onSaveBook: (BookItem) -> Unit,
    onShareBook: (BookItem) -> Unit,
    onExportAnnotations: (BookItem) -> Unit,
    onImportCover: () -> Unit,
    importedCoverPath: String?,
    onRemoveBooks: (Set<String>) -> Unit,
    onAddBooks: (Set<String>) -> Unit,
    onRenameShelf: (String) -> Unit,
    onDeleteShelf: () -> Unit,
    initialIsAddingBooks: Boolean,
    initialAddBooksSource: AddBooksSource,
    onAddingBooksStateChange: (Boolean, AddBooksSource) -> Unit,
    modifier: Modifier = Modifier,
    breadcrumbEntries: List<SharedShelfBreadcrumbEntry> = emptyList(),
    homeContentDescription: String = "",
    onBreadcrumbNavigate: (SharedShelfBreadcrumbEntry) -> Unit = {},
) {
    var infoBook by remember { mutableStateOf<BookItem?>(null) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showRemoveBooks by remember { mutableStateOf(false) }
    var isAddingBooks by remember(shelf.id) { mutableStateOf(initialIsAddingBooks) }
    var addBooksSource by remember(shelf.id) { mutableStateOf(initialAddBooksSource) }
    var booksSelectedForAdding by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var isSearchActive by remember(shelf.id) { mutableStateOf(false) }
    var searchQuery by remember(shelf.id) { mutableStateOf("") }
    val shelfSearchFocusRequester = remember(shelf.id) { FocusRequester() }
    var showRenameShelf by remember { mutableStateOf(false) }
    var showDeleteShelf by remember { mutableStateOf(false) }
    val selectedShelfBooks = shelf.directBooks.filter { it.id in selectedBookIds }
    val normalizedQuery = searchQuery.trim()
    val childShelves = remember(shelves, shelf.childShelfIds) {
        shelf.childShelfIds.mapNotNull { childId -> shelves.firstOrNull { it.id == childId } }
    }
    val visibleChildShelves = remember(childShelves, normalizedQuery) {
        if (normalizedQuery.isBlank()) {
            childShelves
        } else {
            childShelves.filter { child ->
                child.name.contains(normalizedQuery, ignoreCase = true) ||
                    child.books.filteredSharedMobileBooks(normalizedQuery).isNotEmpty()
            }
        }
    }
    val visibleBooks = remember(shelf.directBooks, normalizedQuery) {
        shelf.directBooks.filteredSharedMobileBooks(normalizedQuery)
    }
    LaunchedEffect(isSearchActive, shelf.id) {
        if (isSearchActive) shelfSearchFocusRequester.requestFocus()
    }
    if (isAddingBooks) {
        SharedMobileAddBooksToShelfScreen(
            shelf = shelf,
            libraryBooks = libraryBooks,
            shelves = shelves,
            source = addBooksSource,
            sortOrder = sortOrder,
            selectedBookIds = booksSelectedForAdding,
            downloadingBookIds = downloadingBookIds,
            onSourceChange = {
                addBooksSource = it
                booksSelectedForAdding =
                    mobileAddBooksSelectionAfterSourceChange(booksSelectedForAdding)
                onAddingBooksStateChange(true, it)
            },
            onSortOrderChange = onSortOrderChange,
            onToggleBook = { id ->
                booksSelectedForAdding = if (id in booksSelectedForAdding) {
                    booksSelectedForAdding - id
                } else {
                    booksSelectedForAdding + id
                }
            },
            onBack = {
                isAddingBooks = false
                booksSelectedForAdding = emptySet()
                onAddingBooksStateChange(false, AddBooksSource.UNSHELVED)
            },
            onAddSelectedBooks = {
                onAddBooks(booksSelectedForAdding)
                isAddingBooks = false
                booksSelectedForAdding = emptySet()
                onAddingBooksStateChange(false, AddBooksSource.UNSHELVED)
            },
            modifier = modifier,
        )
        return
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            if (selectedShelfBooks.isNotEmpty()) {
                SharedSelectionTopBar(
                    selectedCount = selectedShelfBooks.size,
                    onClose = onClearSelection,
                )
            } else if (isSearchActive) {
                TopAppBar(
                    title = {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(readerString("search_placeholder", "Search title or author…")) },
                            singleLine = true,
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Default.Close, contentDescription = readerString("content_desc_clear_query", "Clear query"))
                                    }
                                }
                            } else {
                                null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(shelfSearchFocusRequester),
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                isSearchActive = false
                                searchQuery = ""
                            }
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = readerString("content_desc_close_search", "Close search"))
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(shelf.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (shelf.type == ShelfType.FOLDER && shelf.childShelfCount > 0) {
                                    "${shelf.childShelfCount} folder${if (shelf.childShelfCount == 1) "" else "s"} · ${shelf.directBookCount} book${if (shelf.directBookCount == 1) "" else "s"}"
                                } else {
                                    "${shelf.bookCount} book${if (shelf.bookCount == 1) "" else "s"}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        Box {
                            TextButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.Default.Sort, contentDescription = readerString("content_desc_sort", "Sort"))
                                Spacer(Modifier.width(8.dp))
                                Text(sortOrder.sharedMobileLabel())
                            }
                            SharedDropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                            ) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = { Text(order.sharedMobileLabel()) },
                                        onClick = {
                                            onSortOrderChange(order)
                                            showSortMenu = false
                                        },
                                        trailingIcon = if (order == sortOrder) {
                                            { Icon(Icons.Default.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { isSearchActive = true }) {
                            Icon(Icons.Default.Search, contentDescription = readerString("content_desc_search_shelf", "Search shelf"))
                        }
                        if (shelf.type == ShelfType.MANUAL && shelf.id != "unshelved") {
                            Box {
                                IconButton(onClick = { showMoreMenu = true }) {
                                    Icon(Icons.Default.MoreVert, contentDescription = readerString("content_desc_more_options", "More options"))
                                }
                                SharedDropdownMenu(
                                    expanded = showMoreMenu,
                                    onDismissRequest = { showMoreMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(readerString("menu_rename_shelf", "Rename shelf")) },
                                        onClick = {
                                            showMoreMenu = false
                                            showRenameShelf = true
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(readerString("menu_delete_shelf", "Delete shelf")) },
                                        onClick = {
                                            showMoreMenu = false
                                            showDeleteShelf = true
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
            }
        },
        floatingActionButton = {
            if (shelf.type == ShelfType.MANUAL && shelf.id != "unshelved" && selectedShelfBooks.isEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = {
                        isAddingBooks = true
                        addBooksSource = AddBooksSource.UNSHELVED
                        booksSelectedForAdding = emptySet()
                        onAddingBooksStateChange(true, AddBooksSource.UNSHELVED)
                    },
                    icon = { Icon(Icons.Default.Add, contentDescription = null) },
                    text = { Text(readerString("fab_add_books", "Add books")) },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
        Column(Modifier.fillMaxSize()) {
            if (breadcrumbEntries.size > 1 && normalizedQuery.isBlank()) {
                SharedMobileShelfBreadcrumb(
                    entries = breadcrumbEntries,
                    onNavigate = onBreadcrumbNavigate,
                    homeContentDescription = homeContentDescription,
                    modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp),
                )
            }
            if (visibleChildShelves.isEmpty() && visibleBooks.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (normalizedQuery.isBlank()) {
                        readerString("shelf_empty", "This shelf is empty")
                    } else {
                        readerString("no_results_found", "No results found for \"%1\$s\"", normalizedQuery)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                if (visibleChildShelves.isNotEmpty()) {
                    if (shelf.type == ShelfType.FOLDER) {
                        item("folder_section") {
                            Text(
                                readerString("section_folders", "Folders"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    items(visibleChildShelves, key = { "child_${it.id}" }) { child ->
                        SharedMobileShelfRow(
                            shelf = child,
                            selected = false,
                            onClick = { onOpenChildShelf(child) },
                            onLongClick = {},
                        )
                    }
                }
                if (visibleBooks.isNotEmpty() && shelf.type == ShelfType.FOLDER && visibleChildShelves.isNotEmpty()) {
                    item("file_section") {
                        Text(
                            readerString("section_files", "Files"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(visibleBooks, key = { "book_${it.id}" }) { book ->
                    SharedMobileLibraryListItem(
                        book = book,
                        selected = book.id in selectedBookIds,
                        pinned = book.id in pinnedBookIds,
                        downloading = book.id in downloadingBookIds,
                        onClick = {
                            when (mobileBookTapIntent(selectedBookIds)) {
                                SharedMobileBookTapIntent.OPEN -> onOpenBook(book)
                                SharedMobileBookTapIntent.TOGGLE_SELECTION -> onLongPressBook(book)
                            }
                        },
                        onLongClick = {
                            if (shouldSelectBookOnLongPress(book.id, selectedBookIds)) {
                                onLongPressBook(book)
                            }
                        },
                        onTogglePinned = { onTogglePinned(book) },
                    )
                }
                }
            }
        }
            // Removing books from a shelf is the shelf's own delete, so the icon stays the same
            // even though the book survives it.
            if (selectedShelfBooks.isNotEmpty()) {
                SharedSelectionToolbar(
                    selectedCount = selectedShelfBooks.size,
                    onSelectAll = null,
                    onPin = null,
                    onTag = { showTagDialog = true },
                    onInfo = selectedShelfBooks.singleOrNull()?.let { book -> { infoBook = book } },
                    onSave = selectedShelfBooks.singleOrNull()
                        ?.takeIf { it.canExportOriginalFile() }
                        ?.let { book -> { onSaveBook(book) } },
                    onShare = selectedShelfBooks.singleOrNull()
                        ?.takeIf { it.canExportOriginalFile() }
                        ?.let { book -> { onShareBook(book) } },
                    onExportAnnotations = selectedShelfBooks.singleOrNull()?.let { book -> { onExportAnnotations(book) } },
                    onDelete = { showRemoveBooks = true },
                    onClear = onClearSelection,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp),
                )
            }
        }
    }
    if (showRemoveBooks) {
        SharedMobileDeleteConfirmationDialog(
            title = readerString("dialog_remove_from_shelf", "Remove from shelf?"),
            body = "Remove ${selectedShelfBooks.size} selected book(s) from \"${shelf.name}\"? The books will remain in the library.",
            onDismiss = { showRemoveBooks = false },
            onConfirm = {
                onRemoveBooks(selectedShelfBooks.mapTo(mutableSetOf()) { it.id })
                showRemoveBooks = false
            },
        )
    }
    if (showRenameShelf) {
        SharedMobileCreateShelfDialog(
            title = readerString("dialog_rename_shelf", "Rename shelf"),
            initialName = shelf.name,
            confirmLabel = readerString("action_rename", "Rename"),
            onDismiss = { showRenameShelf = false },
            onCreate = { name ->
                onRenameShelf(name)
                showRenameShelf = false
            },
        )
    }
    if (showDeleteShelf) {
        SharedMobileDeleteConfirmationDialog(
            title = readerString("dialog_delete_shelf", "Delete shelf?"),
            body = readerString(
                "dialog_delete_shelf_desc",
                "Are you sure you want to delete \"%1\$s\"? All books will be moved to Unshelved.",
                shelf.name,
            ),
            confirmLabel = readerString("action_delete", "Delete"),
            onDismiss = { showDeleteShelf = false },
            onConfirm = {
                onDeleteShelf()
                showDeleteShelf = false
            },
        )
    }
    if (showTagDialog) {
        SharedMobileTagSheet(
            allTags = knownTags,
            selectedBookIds = selectedShelfBooks.mapTo(mutableSetOf()) { it.id },
            books = selectedShelfBooks,
            onCreateAndAssign = { name ->
                onCreateAndAssignTag(selectedShelfBooks.mapTo(mutableSetOf()) { it.id }, name)
            },
            onToggleTag = { tagId, assign ->
                onToggleTagForBooks(
                    selectedShelfBooks.mapTo(mutableSetOf()) { it.id },
                    tagId,
                    assign,
                )
            },
            onDeleteTag = onDeleteTag,
            onDismiss = { showTagDialog = false },
        )
    }
    infoBook?.let { book ->
        SharedBookInfoDialog(
            book = book,
            knownTags = knownTags,
            formattedAddedDate = formatSharedMobileBookInfoDateTime(book.timestamp),
            formattedModifiedDate = book.fileContentModifiedTimestamp
                .takeIf { it > 0L }
                ?.let(::formatSharedMobileBookInfoDateTime),
            displayLocation = mobileBookInfoDisplayLocation(
                book,
                opdsLabel = readerString("source_opds", "Source: OPDS Stream"),
                inAppLabel = readerString("source_in_app", "In-App Storage"),
            ),
            onRequestCover = onImportCover,
            externallySelectedCoverPath = importedCoverPath,
            onDismiss = { infoBook = null },
            onSave = {
                onUpdateBook(it)
                infoBook = null
            },
            onRestore = {
                onUpdateBook(it)
                infoBook = null
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedMobileAddBooksToShelfScreen(
    shelf: Shelf,
    libraryBooks: List<BookItem>,
    shelves: List<Shelf>,
    source: AddBooksSource,
    sortOrder: SortOrder,
    selectedBookIds: Set<String>,
    downloadingBookIds: Set<String>,
    onSourceChange: (AddBooksSource) -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onToggleBook: (String) -> Unit,
    onBack: () -> Unit,
    onAddSelectedBooks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showSortMenu by remember { mutableStateOf(false) }
    val availableBooks = remember(libraryBooks, shelves, shelf.id, source, sortOrder) {
        sortBooks(
            booksAvailableForShelfAddition(libraryBooks, shelves, shelf.id, source),
            sortOrder,
        )
    }
    Scaffold(
        modifier = modifier,
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(readerString("add_to_shelf", "Add to %1\$s", shelf.name)) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = readerString("action_back", "Back"))
                        }
                    },
                    actions = {
                        Box {
                            TextButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.Default.Sort, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(sortOrder.sharedMobileLabel())
                            }
                            SharedDropdownMenu(
                                expanded = showSortMenu,
                                onDismissRequest = { showSortMenu = false },
                            ) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = { Text(order.sharedMobileLabel()) },
                                        onClick = {
                                            onSortOrderChange(order)
                                            showSortMenu = false
                                        },
                                        trailingIcon = if (order == sortOrder) {
                                            { Icon(Icons.Default.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                    )
                                }
                            }
                        }
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    AddBooksSource.entries.forEach { candidate ->
                        FilterChip(
                            selected = candidate == source,
                            onClick = { onSourceChange(candidate) },
                            label = {
                                Text(
                                    when (candidate) {
                                        AddBooksSource.UNSHELVED -> readerString("add_books_source_unshelved", "Unshelved")
                                        AddBooksSource.ALL_BOOKS -> readerString("add_books_source_all_books", "All books")
                                    }
                                )
                            },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (selectedBookIds.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = onAddSelectedBooks,
                    icon = { Icon(Icons.Default.Check, contentDescription = null) },
                    text = { Text(readerString("fab_add_count", "Add (%1\$d)", selectedBookIds.size)) },
                )
            }
        },
    ) { padding ->
        if (availableBooks.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (source == AddBooksSource.UNSHELVED) {
                        readerString("no_unshelved_books", "No unshelved books")
                    } else {
                        readerString("all_books_in_shelf", "All books are already in this shelf")
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        } else {
            SharedMobileBookList(
                books = availableBooks,
                selectedBookIds = selectedBookIds,
                pinnedBookIds = emptySet(),
                downloadingBookIds = downloadingBookIds,
                onOpenBook = { onToggleBook(it.id) },
                onLongPressBook = { onToggleBook(it.id) },
                onTogglePinned = {},
                empty = {},
                modifier = Modifier.fillMaxSize().padding(padding),
            )
        }
    }
}

internal fun <T> Set<T>.toggleMember(value: T): Set<T> = if (value in this) this - value else this + value

@Composable
private fun SharedMobileCreateShelfDialog(
    title: String,
    initialName: String = "",
    fieldLabel: String = "Shelf name",
    confirmLabel: String = "Create",
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(fieldLabel) },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(readerString("action_cancel", "Cancel")) } }
    )
}

@Composable
private fun SharedMobileDeleteConfirmationDialog(
    title: String,
    body: String,
    confirmLabel: String = "Remove",
    emphasizeConfirm: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = if (emphasizeConfirm) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                } else {
                    ButtonDefaults.textButtonColors()
                },
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(readerString("action_cancel", "Cancel")) } }
    )
}

enum class SharedMobileLibraryTab {
    BOOKS,
    SHELVES,
    FOLDERS,
    CATALOGS,
}

@Composable
private fun SharedMobileLibraryTab.sharedMobileLabel(): String = when (this) {
    SharedMobileLibraryTab.BOOKS -> readerString("tab_all_books", "All Books")
    SharedMobileLibraryTab.SHELVES -> readerString("tab_shelves", "Shelves")
    SharedMobileLibraryTab.FOLDERS -> readerString("tab_folders", "Folders")
    SharedMobileLibraryTab.CATALOGS -> readerString("tab_catalogs", "Catalogs")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedMobileHomeTopBar(
    onDrawerClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onAppThemeClick: () -> Unit,
    isTabsEnabled: Boolean,
    useStrictFileFilter: Boolean,
    usePdfFileNameAsDisplayName: Boolean,
    onAboutClick: () -> Unit,
    onTabsToggle: () -> Unit,
    onExternalFileBehaviorClick: () -> Unit,
    onStrictFilterToggle: () -> Unit,
    onPdfFileNameToggle: () -> Unit,
    onLanguageClick: () -> Unit,
    hideReaderAi: Boolean,
    homeOverflowCapabilities: SharedMobileHomeOverflowCapabilities,
    onToggleReaderAi: () -> Unit,
    onClearReflowCache: () -> Unit,
    onExportLogs: () -> Unit,
    fpsOverlayEnabled: Boolean = false,
    onFpsOverlayToggle: () -> Unit = {},
    /** Open-tabs switcher rendered before the settings actions, e.g. the library's "Tabs" pill. */
    tabsMenu: @Composable () -> Unit = {},
) {
    var showOptionsMenu by remember { mutableStateOf(false) }
    val overflowItems = sharedMobileHomeOverflowItems(
        state = SharedMobileHomeOverflowState(
            tabsEnabled = isTabsEnabled,
            screenCaptureProtectionEnabled = false,
            strictFileFilterEnabled = useStrictFileFilter,
            usePdfFileNameAsDisplayName = usePdfFileNameAsDisplayName,
            hideReaderAi = hideReaderAi,
            fpsOverlayEnabled = fpsOverlayEnabled,
        ),
        capabilities = homeOverflowCapabilities,
    )

    @Composable
    fun itemLabel(action: SharedMobileHomeOverflowAction): String = when (action) {
        SharedMobileHomeOverflowAction.ABOUT -> readerString("about_title", "About")
        SharedMobileHomeOverflowAction.TABS_TOGGLE -> readerString(
            "options_enable_multi_tab_reading",
            "Enable multi-tab reading",
        )
        SharedMobileHomeOverflowAction.SCREEN_CAPTURE_PROTECTION -> readerString(
            "options_screen_capture_protection",
            "Screen capture protection",
        )
        SharedMobileHomeOverflowAction.EXTERNAL_FILE_BEHAVIOR -> readerString(
            "options_external_file_behavior",
            "External file behavior",
        )
        SharedMobileHomeOverflowAction.STRICT_FILE_FILTER -> readerString(
            "options_use_strict_file_filter",
            "Use strict file filter",
        )
        SharedMobileHomeOverflowAction.PDF_FILENAME_DISPLAY_NAME -> readerString(
            "options_use_pdf_filename_display_name",
            "Use PDF filename as display name",
        )
        SharedMobileHomeOverflowAction.LANGUAGE -> readerString("options_language", "Language")
        SharedMobileHomeOverflowAction.TOGGLE_READER_AI -> if (hideReaderAi) {
            readerString("options_show_ai_in_reader", "Show AI in reader")
        } else {
            readerString("options_hide_ai_in_reader", "Hide AI in reader")
        }
        SharedMobileHomeOverflowAction.CLEAR_BOOK_CACHE -> readerString(
            "options_clear_book_cache",
            "Clear book cache",
        )
        SharedMobileHomeOverflowAction.CLEAR_REFLOW_CACHE -> readerString(
            "options_clear_reflow_cache",
            "Clear reflow cache",
        )
        SharedMobileHomeOverflowAction.TEST_PANEL_DETECTION -> readerString(
            "options_test_panel_ml_detection",
            "Test panel detection",
        )
        SharedMobileHomeOverflowAction.TEST_SPEECH_BUBBLE_DETECTION -> readerString(
            "options_test_speech_bubble_ml_detection",
            "Test speech bubble detection",
        )
        SharedMobileHomeOverflowAction.EXPORT_LOGS -> readerString(
            "options_export_logs_last_lines",
            "Export Logs (Last 5000 lines)",
            5000,
        )
        SharedMobileHomeOverflowAction.SHOW_FPS_OVERLAY -> readerString(
            "debug_show_fps_overlay",
            "Show FPS overlay",
        )
        SharedMobileHomeOverflowAction.DEVICE_MANAGEMENT -> readerString(
            "debug_show_device_management",
            "Device management",
        )
        SharedMobileHomeOverflowAction.CLEAR_CLOUD_LOCAL_DATA -> readerString(
            "debug_clear_cloud_local_data",
            "Clear cloud and local data",
        )
    }

    fun onItemClick(action: SharedMobileHomeOverflowAction) {
        when (action) {
            SharedMobileHomeOverflowAction.ABOUT -> onAboutClick()
            SharedMobileHomeOverflowAction.TABS_TOGGLE -> onTabsToggle()
            SharedMobileHomeOverflowAction.SCREEN_CAPTURE_PROTECTION -> Unit
            SharedMobileHomeOverflowAction.EXTERNAL_FILE_BEHAVIOR -> onExternalFileBehaviorClick()
            SharedMobileHomeOverflowAction.STRICT_FILE_FILTER -> onStrictFilterToggle()
            SharedMobileHomeOverflowAction.PDF_FILENAME_DISPLAY_NAME -> onPdfFileNameToggle()
            SharedMobileHomeOverflowAction.LANGUAGE -> onLanguageClick()
            SharedMobileHomeOverflowAction.TOGGLE_READER_AI -> onToggleReaderAi()
            SharedMobileHomeOverflowAction.CLEAR_BOOK_CACHE -> Unit
            SharedMobileHomeOverflowAction.CLEAR_REFLOW_CACHE -> onClearReflowCache()
            SharedMobileHomeOverflowAction.TEST_PANEL_DETECTION -> Unit
            SharedMobileHomeOverflowAction.TEST_SPEECH_BUBBLE_DETECTION -> Unit
            SharedMobileHomeOverflowAction.EXPORT_LOGS -> onExportLogs()
            SharedMobileHomeOverflowAction.SHOW_FPS_OVERLAY -> onFpsOverlayToggle()
            SharedMobileHomeOverflowAction.DEVICE_MANAGEMENT -> Unit
            SharedMobileHomeOverflowAction.CLEAR_CLOUD_LOCAL_DATA -> Unit
        }
    }

    CenterAlignedTopAppBar(
        title = {},
        navigationIcon = {
            IconButton(onClick = onDrawerClick, modifier = Modifier.testTag("MobileHomeMenu")) {
                Icon(Icons.Default.Menu, contentDescription = readerString("content_desc_open_drawer", "Open Drawer"))
            }
        },
        actions = {
            tabsMenu()
            IconButton(onClick = onSettingsClick, modifier = Modifier.testTag("MobileHomeSettings")) {
                Icon(Icons.Default.Settings, contentDescription = "Settings")
            }
            IconButton(onClick = onAppThemeClick, modifier = Modifier.testTag("MobileHomeTheme")) {
                Icon(Icons.Default.Palette, contentDescription = readerString("app_theme_title", "App Theme"))
            }
            Box {
                IconButton(onClick = { showOptionsMenu = true }, modifier = Modifier.testTag("MobileHomeMore")) {
                    Icon(Icons.Default.MoreVert, contentDescription = readerString("tooltip_more_options", "More Options"))
                }
                SharedDropdownMenu(
                    expanded = showOptionsMenu,
                    onDismissRequest = { showOptionsMenu = false },
                ) {
                    overflowItems.forEachIndexed { index, item ->
                        if (index > 0 && overflowItems[index - 1].section != item.section) {
                            HorizontalDivider()
                        }
                        SharedMobileHomeOption(
                            label = itemLabel(item.action),
                            checked = item.checked,
                            onClick = {
                                showOptionsMenu = false
                                onItemClick(item.action)
                            },
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun SharedMobileHomeOption(
    label: String,
    checked: Boolean? = null,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick,
        trailingIcon = if (checked == true) {
            { Icon(Icons.Default.Check, contentDescription = readerString("content_desc_enabled", "Enabled")) }
        } else {
            null
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharedMobileLibraryTopBar(
    selectedTab: SharedMobileLibraryTab,
    sortOrder: SortOrder,
    isFilterActive: Boolean,
    onFilterClick: () -> Unit,
    onSortOrderChange: (SortOrder) -> Unit,
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit
) {
    TopAppBar(
        title = { Text(readerString("library_title", "Library")) },
        actions = {
            if (selectedTab == SharedMobileLibraryTab.BOOKS) {
                IconButton(onClick = onFilterClick, modifier = Modifier.testTag("MobileLibraryFilter")) {
                    Icon(
                        Icons.Default.FilterList,
                        contentDescription = readerString("content_desc_filter", "Filter"),
                        tint = if (isFilterActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                SharedMobileLibrarySortControl(
                    sortOrder = sortOrder,
                    labels = SortOrder.entries.associateWith { it.sharedMobileLabel() },
                    selectedContentDescription = readerString("content_desc_selected", "Selected"),
                    onSortOrderChange = onSortOrderChange,
                    icon = {
                        Icon(
                            Icons.Default.Sort,
                            contentDescription = readerString("content_desc_sort", "Sort"),
                            modifier = Modifier.size(20.dp),
                        )
                    },
                )
                IconButton(onClick = onSearchClick, modifier = Modifier.testTag("MobileLibrarySearch")) {
                    Icon(Icons.Default.Search, contentDescription = readerString("action_search", "Search"))
                }
            }
            IconButton(onClick = onSettingsClick, modifier = Modifier.testTag("MobileLibrarySettings")) {
                Icon(Icons.Default.Settings, contentDescription = readerString("settings", "Settings"))
            }
        }
    )
}

/** Default English labels for the shared library filter dialog. */
@Composable
private fun sharedMobileLibraryFilterLabels(): SharedMobileLibraryFilterLabels {
    return SharedMobileLibraryFilterLabels(
        title = readerString("filter_library", "Filter library"),
        fileType = readerString("filter_file_type", "File type"),
        sourceFolder = readerString("filter_source_folder", "Source folder"),
        inAppStorage = readerString("filter_in_app_storage", "In-app storage"),
        readStatus = readerString("filter_read_status", "Reading status"),
        tags = readerString("section_tags", "Tags"),
        clearAll = readerString("clear_all", "Clear all"),
        apply = readerString("action_apply", "Apply"),
    )
}

/**
 * The selection actions for the unified library, resolved once so the contextual top bar and the
 * floating toolbar can never disagree about which capabilities are available.
 */
private data class UnifiedSelectionActions(
    val selectAll: (() -> Unit)?,
    val pin: (() -> Unit)?,
    val addToShelf: (() -> Unit)?,
    val tag: (() -> Unit)?,
    val info: (() -> Unit)?,
    val save: (() -> Unit)?,
    val share: (() -> Unit)?,
    val exportAnnotations: (() -> Unit)?,
    val delete: (() -> Unit)?,
    val clear: () -> Unit,
)
