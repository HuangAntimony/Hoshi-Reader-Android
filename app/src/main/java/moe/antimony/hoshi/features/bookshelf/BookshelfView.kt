package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.ui.HoshiIcons
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.navigation.DetailTopAppBar
import moe.antimony.hoshi.navigation.MainTabScaffold
import moe.antimony.hoshi.navigation.headingScroll
import moe.antimony.hoshi.navigation.rememberHeadingScrollBehavior
import moe.antimony.hoshi.navigation.MainShellNavigationLayout
import moe.antimony.hoshi.ui.HoshiEditDialog
import moe.antimony.hoshi.ui.HoshiMenuChoice
import moe.antimony.hoshi.ui.HoshiMenuDivider
import moe.antimony.hoshi.ui.HoshiMenuGroup
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import moe.antimony.hoshi.ui.HoshiSubmenu
import moe.antimony.hoshi.features.sync.syncKey
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import androidx.compose.runtime.produceState
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import moe.antimony.hoshi.ui.HoshiButton as Button
import androidx.compose.material.icons.outlined.LibraryAddCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.foundation.text.input.clearText
import moe.antimony.hoshi.navigation.BooksRailAction
import moe.antimony.hoshi.navigation.BooksSelectionMode
import moe.antimony.hoshi.navigation.LocalBottomBarHeight
import moe.antimony.hoshi.navigation.LocalMainShellLayoutSpec
import moe.antimony.hoshi.ui.HoshiFabAction
import moe.antimony.hoshi.ui.fabScroll
import moe.antimony.hoshi.ui.rememberFabScrollState
import moe.antimony.hoshi.ui.hoshiContentKeyboardOptions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.State
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.onEach
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookEpubFile
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.SettingsLoader
import moe.antimony.hoshi.features.settings.rememberSettingsLoader
import moe.antimony.hoshi.features.sync.DriveAuthStatus
import moe.antimony.hoshi.features.sync.SyncDirection
import moe.antimony.hoshi.features.sync.SyncMode
import moe.antimony.hoshi.features.sync.SyncProvider
import moe.antimony.hoshi.features.sync.SyncSettings
import moe.antimony.hoshi.importing.DirectoryImportContent
import moe.antimony.hoshi.importing.ImportFileType
import moe.antimony.hoshi.importing.MultipleFileImportContent
import moe.antimony.hoshi.importing.SafImportDirectoryScanner
import moe.antimony.hoshi.profiles.ProfileState
import moe.antimony.hoshi.importing.importDisplayName
import moe.antimony.hoshi.ui.HoshiBlockingProgressOverlay
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.ReorderHoldMenuPhase
import moe.antimony.hoshi.ui.ReorderableGroup
import moe.antimony.hoshi.ui.ReorderableLazyGrid
import moe.antimony.hoshi.ui.ReorderableListGeometry
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.ui.replaceTextAndSelectStart
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.HoshiPageLoading
import moe.antimony.hoshi.ui.HoshiLinearProgressIndicator

@Composable
internal fun BookshelfViewModel.collectBookshelfState(
    onOpenReader: (String, Boolean) -> Unit,
): State<BookshelfUiState> {
    val openReader by rememberUpdatedState(onOpenReader)
    val initialState = remember(this, calculation = uiState::value)
    // Navigate in the same update as the last-access sort, before a frame of reordered covers.
    return remember(this) {
        uiState.onEach { state ->
            state.openReaderBookId?.let { bookId ->
                openReader(bookId, state.openReaderSkipSync)
                consumeOpenReaderEvent()
            }
        }
    }.collectAsStateWithLifecycle(initialValue = initialState)
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun BookshelfView(
    booksViewModel: BookshelfViewModel,
    readerSettings: ReaderSettings,
    onHardwareKeyEventHandlerChange: (((KeyEvent) -> Boolean)?) -> Unit,
    playback: SettingsLoadState<SasayakiSettings>,
    profileState: ProfileState,
    homeRequests: Flow<Unit>,
    modifier: Modifier = Modifier,
    pendingImportUri: Uri? = null,
    onPendingImportConsumed: () -> Unit = {},
    onOpenReader: (String, Boolean) -> Unit,
    layoutSpec: MainShellLayoutSpec,
) {
    val context = LocalContext.current
    val appContainer = LocalHoshiUiDependencies.current
    val sync = appContainer.syncSettingsRepository.settings.rememberSettingsLoader()
    val syncSettings = (sync.state as? SettingsLoadState.Loaded)?.value
    val syncAudio = (playback as? SettingsLoadState.Loaded)?.value?.let { it.enabled && it.syncEnabled }
    var driveAuthStatus by remember { mutableStateOf<DriveAuthStatus?>(null) }
    val uiState by booksViewModel.collectBookshelfState(onOpenReader)
    BooksSelectionMode { uiState.isSelecting }
    val contentLanguageProfile = profileState.effectiveContentLanguageProfile
    var contextMenuTarget by remember { mutableStateOf<BookContextMenuTarget?>(null) }
    var remoteContextMenuTarget by remember { mutableStateOf<RemoteBookContextMenuTarget?>(null) }
    var deleteCandidate by remember { mutableStateOf<BookEntry?>(null) }
    var remoteDeleteCandidate by remember { mutableStateOf<RemoteBookEntry?>(null) }
    var exportCandidate by remember { mutableStateOf<BookEntry?>(null) }
    var completionIds by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var completingSelection by rememberSaveable { mutableStateOf(false) }
    var markUnreadCandidate by remember { mutableStateOf<BookEntry?>(null) }
    var seriesCandidateId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameCandidate by remember { mutableStateOf<BookEntry?>(null) }
    val folderScanner = remember(context) { SafImportDirectoryScanner(context.contentResolver) }
    val renameTextState = rememberTextFieldState()
    val renameScrollState = rememberScrollState()
    var bulkDeleteIds by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var showCreateShelf by rememberSaveable { mutableStateOf(false) }
    var renameShelfCandidate by remember { mutableStateOf<BookShelf?>(null) }
    var deleteShelfCandidate by remember { mutableStateOf<BookShelf?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    var importShelf by rememberSaveable { mutableStateOf<String?>(null) }
    val importer = rememberLauncherForActivityResult(MultipleFileImportContent()) { uris: List<Uri> ->
        val targetShelf = importShelf
        importShelf = null
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val imports = uris.map { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            BookImportItem(
                uri = uri,
                displayName = context.contentResolver.importDisplayName(uri),
            )
        }
        booksViewModel.importBooks(imports, targetShelf)
    }

    val folderImporter = rememberLauncherForActivityResult(DirectoryImportContent()) { uri: Uri? ->
        val targetShelf = importShelf
        importShelf = null
        if (uri == null) return@rememberLauncherForActivityResult
        booksViewModel.importBookFolderItems(targetShelf) {
            withContext(Dispatchers.IO) {
                folderScanner.scan(uri, ImportFileType.Epub).map { file ->
                    BookImportItem(
                        uri = file.key,
                        displayName = file.displayName,
                    )
                }
            }
        }
    }

    val epubExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/epub+zip")) { uri ->
        val candidate = exportCandidate
        exportCandidate = null
        if (uri == null || candidate == null) return@rememberLauncherForActivityResult
        booksViewModel.exportBook(candidate, uri)
    }

    fun launchBookImporter(shelfName: String?) {
        importShelf = shelfName
        importer.launch(ImportFileType.Epub.mimeTypes)
    }

    fun launchBookFolderImporter(shelfName: String?) {
        importShelf = shelfName
        folderImporter.launch(Unit)
    }

    LaunchedEffect(syncSettings?.enabled, syncSettings?.provider) {
        driveAuthStatus = if (syncSettings?.enabled == true) {
            appContainer.googleDriveAuth.status()
        } else {
            null
        }
    }

    LaunchedEffect(pendingImportUri) {
        val uri = pendingImportUri ?: return@LaunchedEffect
        onPendingImportConsumed()
        booksViewModel.importBook(uri)
    }

    val shelfMoveSuccess = uiState.shelfCreationMoveStatus as? ShelfCreationMoveStatus.Succeeded
    val shelfMoveSuccessMessage = shelfMoveSuccess?.let { success ->
        pluralStringResource(
            R.plurals.bookshelf_created_shelf_and_moved_books,
            success.bookCount,
            success.shelfName,
            success.bookCount,
        )
    }
    LaunchedEffect(shelfMoveSuccess, shelfMoveSuccessMessage) {
        if (shelfMoveSuccess != null && shelfMoveSuccessMessage != null) {
            presentShelfCreationMoveSuccess(
                message = shelfMoveSuccessMessage,
                showSnackbar = { snackbarHostState.showSnackbar(it) },
                consumeSuccess = booksViewModel::consumeShelfCreationMoveStatus,
            )
        }
    }

    BooksTab(
        homeRequests = homeRequests,
        readerSettings = readerSettings,
        onHardwareKeyEventHandlerChange = onHardwareKeyEventHandlerChange,
        modifier = modifier,
        snackbarHostState = snackbarHostState,
        layoutSpec = layoutSpec,
        state = uiState,
        onViewSettingsChange = booksViewModel::updateViewSettings,
        onStartSelecting = booksViewModel::startSelecting,
        onClearSelection = booksViewModel::clearSelection,
        onToggleSelectedBook = booksViewModel::toggleSelectedBook,
        onSetShelfBooksSelected = booksViewModel::setShelfBooksSelected,
        onMarkSelectedBooks = { action ->
            if (action == BookshelfMarkAction.Read) {
                completingSelection = true
                completionIds = ArrayList(uiState.markTargets(action).map { it.metadata.id })
            } else booksViewModel.markSelectedBooks(action)
        },
        onShelfExpandedChange = booksViewModel::setShelfExpanded,
        onMoveSelectedBooks = booksViewModel::moveSelectedBooks,
        onSetSelectedSeries = { ids, choice -> booksViewModel.assignSeries(ids, choice, finishSelection = true) },
        onCreateShelfForSelectedBooks = {
            booksViewModel.beginShelfCreationMoveForSelectedBooks()
        },
        onDeleteSelectedBooks = { bulkDeleteIds = ArrayList(uiState.selectedBookIds) },
        onCreateShelf = { showCreateShelf = true },
        onRenameShelf = { renameShelfCandidate = it },
        onRenameSeries = booksViewModel::renameSeries,
        onRemoveSeries = booksViewModel::removeSeries,
        onDeleteShelf = { deleteShelfCandidate = it },
        onReorderShelves = booksViewModel::reorderShelves,
        onSetShelfBookOrder = booksViewModel::setShelfBookOrder,
        onImportFiles = ::launchBookImporter,
        onImportFolder = ::launchBookFolderImporter,
        onOpenBook = booksViewModel::openBook,
        onRefreshRemoteBooks = booksViewModel::refreshRemoteBooks,
        onImportRemoteBook = { entry ->
            if (syncSettings != null && syncAudio != null) booksViewModel.importRemoteBook(
                entry = entry,
                syncStats = syncSettings.enabled && readerSettings.statisticsSyncEnabled,
                syncAudioBook = syncAudio,
            )
        },
        onDeleteRemoteCandidate = { remoteDeleteCandidate = it },
        contextMenuTarget = contextMenuTarget,
        onContextMenuTargetChange = { contextMenuTarget = it },
        remoteContextMenuTarget = remoteContextMenuTarget,
        onRemoteContextMenuTargetChange = { remoteContextMenuTarget = it },
        onDeleteCandidate = { deleteCandidate = it },
        onExportCandidate = { entry ->
            exportCandidate = entry
            epubExporter.launch("${entry.displayTitle.sanitizeExportFileName()}.epub")
        },
        onMarkReadCandidate = {
            completingSelection = false
            completionIds = arrayListOf(it.metadata.id)
        },
        onMarkUnreadCandidate = { markUnreadCandidate = it },
        onEditSeries = { seriesCandidateId = it.metadata.id },
        onRenameCandidate = {
            renameCandidate = it
            renameTextState.replaceTextAndSelectStart(it.displayTitle)
        },
        onMoveBook = booksViewModel::moveBook,
        onCreateShelfForBook = booksViewModel::beginShelfCreationMoveForBook,
        profileState = profileState,
        onSetBookProfile = booksViewModel::setBookProfile,
        syncSettings = syncSettings?.takeIf { it.provider != SyncProvider.Ttu || syncAudio != null },
        driveAuthStatus = driveAuthStatus,
        onSyncBook = { entry, direction ->
            if (syncAudio != null) booksViewModel.syncBook(
                entry = entry,
                direction = direction,
                syncStats = readerSettings.statisticsSyncEnabled,
                statsSyncMode = readerSettings.statisticsSyncMode,
                syncAudioBook = syncAudio,
            )
        },
        onDownloadBook = { booksViewModel.downloadBooks(listOf(it)) },
    )

    uiState.statusMessage?.let { message ->
        AlertDialog(
            onDismissRequest = booksViewModel::consumeStatusMessage,
            text = { Text(message.asString()) },
            confirmButton = {
                TextButton(onClick = booksViewModel::consumeStatusMessage) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }

    uiState.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = booksViewModel::consumeErrorMessage,
            title = { Text(stringResource(R.string.dialog_error_title)) },
            text = { ErrorDetailsText(message.asString()) },
            confirmButton = {
                TextButton(onClick = booksViewModel::consumeErrorMessage) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }

    deleteCandidate?.let { candidate ->
        BookDeletionDialog(
            title = stringResource(R.string.bookshelf_delete_book_title_format, candidate.displayTitle),
            sync = sync,
            localCount = if (candidate.metadata.id in uiState.canDeleteLocalBookIds) 1 else 0,
            totalCount = 1,
            onDeleteLocal = { booksViewModel.deleteLocalBook(candidate) },
            onDelete = { booksViewModel.deleteBook(candidate) },
            onDismiss = { deleteCandidate = null },
        )
    }

    remoteDeleteCandidate?.let { candidate ->
        HoshiRemovalDialog(
            title = stringResource(R.string.bookshelf_delete_remote_book_title_format, candidate.title),
            message = stringResource(R.string.bookshelf_delete_remote_book_confirmation),
            onDismiss = { remoteDeleteCandidate = null },
            onConfirm = { booksViewModel.deleteRemoteBook(candidate) },
        )
    }

    completionIds?.let { ids ->
        val confirmedIds = remember(ids) { ids.toSet() }
        val targets = remember(uiState.bookEntries, confirmedIds) {
            uiState.bookEntries.filter { it.metadata.id in confirmedIds }
        }
        if (targets.isNotEmpty()) {
            val single = targets.singleOrNull()
            val sizedTargets by produceState<Pair<List<BookEntry>, Map<String, BookEpubFile>>?>(null, targets) {
                value = targets to booksViewModel.bookEpubFiles(targets)
            }
            val files = sizedTargets?.takeIf { it.first == targets }?.second.orEmpty()
            val epubSize = files.values.takeIf { it.isNotEmpty() }?.sumOf { it.size }
            CompletionDateDialog(targets, epubSize, onDismiss = { completionIds = null }, removalFiles = files.values.toSet()) { date, remove ->
                completionIds = null
                val removeFiles = if (remove) files else emptyMap()
                if (completingSelection) booksViewModel.markSelectedBooks(BookshelfMarkAction.Read, date, confirmedIds,
                    removeEpubFiles = removeFiles)
                else if (single != null) booksViewModel.markRead(single, date, removeFiles[single.metadata.id])
            }
        } else if (uiState.hasLoadedBooks) {
            LaunchedEffect(ids) { completionIds = null }
        }
    }

    markUnreadCandidate?.let { candidate ->
        MarkUnreadConfirmationDialog(
            entry = candidate,
            onConfirm = {
                booksViewModel.markUnread(candidate)
                markUnreadCandidate = null
            },
            onDismiss = { markUnreadCandidate = null },
        )
    }

    seriesCandidateId?.let { id ->
        uiState.bookEntries.firstOrNull { it.metadata.id == id }?.let { entry ->
            BookSeriesEditDialog(
                entry, uiState.seriesCatalog, uiState.seriesLibrary,
                contentLanguageProfile = contentLanguageProfile,
                onSetSeries = { choice -> booksViewModel.assignSeries(setOf(id), choice) },
                onSaveVolume = { volume, done -> booksViewModel.setSeriesVolume(entry, volume, done) },
                onDismiss = { seriesCandidateId = null },
            )
        }
    }

    renameCandidate?.let { candidate ->
        LaunchedEffect(candidate.metadata.id) {
            renameScrollState.scrollTo(0)
        }

        HoshiEditDialog(
            onDismiss = { renameCandidate = null },
            onSave = {
                booksViewModel.renameBook(candidate, renameTextState.text.toString())
                renameCandidate = null
            },
            title = { Text(stringResource(R.string.action_rename)) },
            text = {
                OutlinedTextField(
                    state = renameTextState,
                    label = { Text(stringResource(R.string.bookshelf_title_label)) },
                    lineLimits = hoshiSingleLineTextFieldLineLimits(),
                    scrollState = renameScrollState,
                    colors = hoshiOutlinedTextFieldColors(),
                    keyboardOptions = hoshiContentKeyboardOptions(contentLanguageProfile, imeAction = ImeAction.Done),
                )
            },
        )
    }

    bulkDeleteIds?.let { ids ->
        val confirmedIds = uiState.selectedBookIds.intersect(ids.toSet())
        val localIds = confirmedIds.intersect(uiState.canDeleteLocalBookIds)
        if (confirmedIds.isEmpty()) {
            if (uiState.hasLoadedBooks) LaunchedEffect(ids) { bulkDeleteIds = null }
            return@let
        }
        BookDeletionDialog(
            title = pluralStringResource(R.plurals.bookshelf_bulk_delete_title, confirmedIds.size, confirmedIds.size),
            sync = sync,
            localCount = localIds.size,
            totalCount = confirmedIds.size,
            onDeleteLocal = { booksViewModel.deleteSelectedLocalBooks(localIds) },
            onDelete = { booksViewModel.deleteSelectedBooks(confirmedIds) },
            onDismiss = { bulkDeleteIds = null },
        )
    }

    if (showCreateShelf) {
        BookshelfShelfNameDialog(
            shelves = uiState.shelves,
            shelf = null,
            contentLanguageProfile = contentLanguageProfile,
            onSave = { name ->
                booksViewModel.createShelf(name)
                showCreateShelf = false
            },
            onDismiss = { showCreateShelf = false },
        )
    }
    renameShelfCandidate?.let { shelf ->
        BookshelfShelfNameDialog(
            shelves = uiState.shelves,
            shelf = shelf,
            contentLanguageProfile = contentLanguageProfile,
            onSave = { name ->
                if (name != shelf.name.syncKey()) booksViewModel.renameShelf(shelf.name, name)
                renameShelfCandidate = null
            },
            onDismiss = { renameShelfCandidate = null },
        )
    }
    deleteShelfCandidate?.let { shelf ->
        BookshelfGroupRemovalDialog(
            title = stringResource(R.string.bookshelf_delete_book_title_format, shelf.name),
            message = stringResource(R.string.bookshelf_delete_shelf_preserves_books),
            confirmLabel = R.string.action_delete,
            onConfirm = {
                booksViewModel.deleteShelf(shelf.name)
                deleteShelfCandidate = null
            },
            onDismiss = { deleteShelfCandidate = null },
        )
    }

    uiState.shelfCreationMoveDialog?.let { dialog ->
        NewShelfMoveDialog(
            shelves = uiState.shelves,
            contentLanguageProfile = contentLanguageProfile,
            name = dialog.name,
            status = uiState.shelfCreationMoveStatus,
            onNameChanged = booksViewModel::updateShelfCreationMoveName,
            onConfirm = booksViewModel::confirmShelfCreationMove,
            onDismiss = booksViewModel::dismissShelfCreationMoveDialog,
        )
    }
}

@Composable
internal fun BookDeletionDialog(
    title: String,
    sync: SettingsLoader<SyncSettings>,
    localCount: Int,
    totalCount: Int,
    onDeleteLocal: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    // Do not present a local-only confirmation until we know whether deletion propagates to Drive.
    val driveSync = when (val state = sync.state) {
        SettingsLoadState.Loading -> return HoshiBlockingProgressOverlay(stringResource(R.string.loading), delayFeedback = true)
        is SettingsLoadState.Failed -> return AlertDialog(
            onDismissRequest = onDismiss,
            text = { ErrorDetailsText(state.message.asString()) },
            confirmButton = { TextButton(onClick = sync.retry) { Text(stringResource(R.string.settings_retry)) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
        )
        is SettingsLoadState.Loaded -> state.value.enabled && state.value.provider == SyncProvider.Gdrive
    }
    val deleteLabel = stringResource(if (driveSync) R.string.sync_delete_everywhere else R.string.action_delete)
    if (!driveSync || localCount == 0) {
        HoshiRemovalDialog(title = title, label = deleteLabel, onDismiss = onDismiss, onConfirm = onDelete)
        return
    }

    // Keep the two deletion scopes distinct when the longer labels need multiple lines.
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = {
                    onDismiss()
                    onDeleteLocal()
                }) {
                    Text(
                        if (localCount == totalCount) stringResource(R.string.sync_delete_local)
                        else pluralStringResource(R.plurals.bookshelf_bulk_delete_local, localCount, localCount),
                    )
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text(deleteLabel) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            }
        },
    )
}

internal suspend fun presentShelfCreationMoveSuccess(
    message: String,
    showSnackbar: suspend (String) -> Unit,
    consumeSuccess: () -> Unit,
) {
    showSnackbar(message)
    consumeSuccess()
}

internal data class BookContextMenuTarget(
    val sectionKey: String,
    val bookId: String,
)

internal data class RemoteBookContextMenuTarget(
    val remoteBookId: String,
)

internal fun bookContextMenuTarget(
    section: BookshelfSectionModel,
    entry: BookEntry,
): BookContextMenuTarget =
    BookContextMenuTarget(
        sectionKey = section.layoutKey,
        bookId = entry.metadata.id,
    )

internal fun isBookContextMenuExpanded(
    activeTarget: BookContextMenuTarget?,
    section: BookshelfSectionModel,
    entry: BookEntry,
): Boolean =
    activeTarget == bookContextMenuTarget(section, entry)

internal fun remoteBookContextMenuTarget(entry: RemoteBookEntry): RemoteBookContextMenuTarget =
    RemoteBookContextMenuTarget(remoteBookId = entry.id)

internal fun isRemoteBookContextMenuExpanded(
    activeTarget: RemoteBookContextMenuTarget?,
    entry: RemoteBookEntry,
): Boolean =
    activeTarget == remoteBookContextMenuTarget(entry)

internal fun shouldEnableBookshelfPullRefresh(
    syncSettings: SyncSettings,
    authStatus: DriveAuthStatus?,
    hasLoadedBooks: Boolean,
    isSelecting: Boolean,
    fileTaskBlocked: Boolean,
): Boolean =
    syncSettings.enabled && authStatus?.isLinked == true &&
        hasLoadedBooks &&
        !isSelecting &&
        !fileTaskBlocked

private fun LazyGridScope.googleDriveSection(
    remoteBookEntries: List<RemoteBookEntry>,
    remoteProgressById: Map<String, Double>,
    remoteImportProgressById: Map<String, Double>,
    remoteBusyBookIds: Set<String>,
    remoteCoverSourcesById: Map<String, BookCoverSource>,
    coverMode: BookshelfCoverMode,
    layoutSpec: MainShellLayoutSpec,
    contentWidthDp: Int,
    fileTaskBlocked: Boolean,
    isSelecting: Boolean,
    shelfExpansionState: Map<String, Boolean>,
    onShelfExpandedChange: (String, Boolean) -> Unit,
    onImportRemoteBook: (RemoteBookEntry) -> Unit,
    onDeleteRemoteCandidate: (RemoteBookEntry) -> Unit,
    remoteContextMenuTarget: RemoteBookContextMenuTarget?,
    onRemoteContextMenuTargetChange: (RemoteBookContextMenuTarget?) -> Unit,
    itemSpan: Int,
    spineShelf: SpineShelfDimensions?,
    spineGestures: BookshelfSpineGestures,
    listLayout: Boolean,
    forceExpanded: Boolean,
) {
    if (remoteBookEntries.isEmpty()) return
    val presentation = googleDriveSectionPresentation(shelfExpansionState, isSelecting).let {
        if (forceExpanded) it.copy(isExpanded = true, isCollapsible = false) else it
    }
    item(
        key = "header:google-drive",
        contentType = "sectionHeader",
        span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) },
    ) {
        BookshelfSectionHeader(
            title = stringResource(R.string.bookshelf_section_google_drive),
            count = remoteBookEntries.size,
            showChevron = presentation.isCollapsible,
            isExpanded = presentation.isExpanded,
            modifier = Modifier.alpha(presentation.alpha).then(
                if (presentation.isCollapsible) Modifier.clickable(enabled = presentation.allowsHitTesting && !fileTaskBlocked) {
                    onShelfExpandedChange(GoogleDriveSectionCollapseKey, !presentation.isExpanded)
                } else Modifier,
            ),
        )
    }
    if (spineShelf != null) {
        spineRows(
            gestures = spineGestures,
            sectionKey = GoogleDriveSectionCollapseKey,
            books = remoteBookEntries, firstRowOnly = !presentation.isExpanded,
            characterCount = { it.characterCount },
            shelf = spineShelf, menuBookId = remoteContextMenuTarget?.remoteBookId,
            id = { it.id },
            describe = { entry ->
                SpineBook(
                    title = entry.title, author = null, cover = remoteCoverSourcesById[entry.id],
                    progress = remoteProgressById[entry.id] ?: 0.0, cloudOnly = true,
                    downloadProgress = remoteImportProgressById[entry.id], busy = presentation.isExpanded && entry.id in remoteBusyBookIds,
                )
            },
            coverMode = coverMode, enabled = presentation.allowsHitTesting && !fileTaskBlocked,
            onClick = if (presentation.isExpanded) onImportRemoteBook else ({ onShelfExpandedChange(GoogleDriveSectionCollapseKey, true) }),
            onLongClick = if (presentation.isExpanded) ({ onRemoteContextMenuTargetChange(remoteBookContextMenuTarget(it)) }) else null,
            menu = { entry, preview ->
                if (presentation.isExpanded) RemoteBookContextMenu(entry, isRemoteBookContextMenuExpanded(remoteContextMenuTarget, entry),
                    onDismiss = { onRemoteContextMenuTargetChange(null) }, onDeleteCandidate = onDeleteRemoteCandidate, preview = preview)
            },
        )
    } else if (presentation.isExpanded) {
        items(
            items = remoteBookEntries,
            key = { "google-drive:${it.id}" },
            span = { GridItemSpan(itemSpan) },
            contentType = { "remoteBook" },
        ) { entry ->
            val focused = isRemoteBookContextMenuExpanded(remoteContextMenuTarget, entry)
            BookMenuCell(focused, cell = { preview ->
                RemoteBookGridCell(
                    entry = entry,
                    progress = remoteProgressById[entry.id] ?: 0.0,
                    downloadProgress = remoteImportProgressById[entry.id],
                    coverSource = remoteCoverSourcesById[entry.id],
                    coverMode = coverMode,
                    listLayout = listLayout,
                    enabled = !preview && presentation.allowsHitTesting && !fileTaskBlocked && entry.id !in remoteBusyBookIds,
                    onImport = { onImportRemoteBook(entry) },
                    onOpenContextMenu = { onRemoteContextMenuTargetChange(remoteBookContextMenuTarget(entry)) },
                    modifier = Modifier.alpha(presentation.alpha),
                )
            }) { preview ->
                RemoteBookContextMenu(
                    entry = entry,
                    expanded = focused,
                    onDismiss = { onRemoteContextMenuTargetChange(null) },
                    onDeleteCandidate = onDeleteRemoteCandidate,
                    preview = preview,
                )
            }
        }
    } else {
        item(
            key = "preview:google-drive",
            contentType = "collapsedPreview",
            span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(presentation.alpha)
                    .clickable(enabled = presentation.allowsHitTesting && !fileTaskBlocked) {
                        onShelfExpandedChange(GoogleDriveSectionCollapseKey, true)
                    },
                horizontalArrangement = Arrangement.spacedBy(CollapsedShelfCoverSpacingDp.dp),
            ) {
                val collapsedCoverWidthDp = layoutSpec.collapsedShelfPreviewCoverWidthDp(contentWidthDp)
                remoteBookEntries
                    .take(layoutSpec.collapsedShelfPreviewColumns(contentWidthDp))
                    .forEach { entry ->
                        BookCoverCard(
                            bookId = entry.id,
                            title = entry.title,
                            author = null,
                            coverSource = remoteCoverSourcesById[entry.id],
                            coverMode = coverMode,
                            modifier = Modifier.width(collapsedCoverWidthDp.dp),
                        )
                    }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BooksTab(
    homeRequests: Flow<Unit>,
    readerSettings: ReaderSettings,
    onHardwareKeyEventHandlerChange: (((KeyEvent) -> Boolean)?) -> Unit,
    layoutSpec: MainShellLayoutSpec,
    state: BookshelfUiState,
    onViewSettingsChange: ((BookshelfSettings) -> BookshelfSettings) -> Unit,
    onStartSelecting: () -> Unit,
    onClearSelection: () -> Unit,
    onToggleSelectedBook: (BookEntry) -> Unit,
    onSetShelfBooksSelected: (List<BookEntry>, Boolean) -> Unit,
    onMarkSelectedBooks: (BookshelfMarkAction) -> Unit,
    onShelfExpandedChange: (String, Boolean) -> Unit,
    onMoveSelectedBooks: (String?) -> Unit,
    onSetSelectedSeries: (Set<String>, SeriesChoice) -> Unit,
    onCreateShelfForSelectedBooks: () -> Unit,
    onDeleteSelectedBooks: () -> Unit,
    onCreateShelf: () -> Unit,
    onRenameShelf: (BookShelf) -> Unit,
    onRenameSeries: (String, String) -> Unit,
    onRemoveSeries: (String) -> Unit,
    onDeleteShelf: (BookShelf) -> Unit,
    onReorderShelves: (List<String>, List<String>) -> Unit,
    onSetShelfBookOrder: (BookShelf, List<String>?) -> Unit,
    onImportFiles: (String?) -> Unit,
    onImportFolder: (String?) -> Unit,
    onOpenBook: (BookEntry) -> Unit,
    onRefreshRemoteBooks: () -> Unit,
    onImportRemoteBook: (RemoteBookEntry) -> Unit,
    onDeleteRemoteCandidate: (RemoteBookEntry) -> Unit,
    contextMenuTarget: BookContextMenuTarget?,
    onContextMenuTargetChange: (BookContextMenuTarget?) -> Unit,
    remoteContextMenuTarget: RemoteBookContextMenuTarget?,
    onRemoteContextMenuTargetChange: (RemoteBookContextMenuTarget?) -> Unit,
    onDeleteCandidate: (BookEntry) -> Unit,
    onExportCandidate: (BookEntry) -> Unit,
    onMarkReadCandidate: (BookEntry) -> Unit,
    onMarkUnreadCandidate: (BookEntry) -> Unit,
    onRenameCandidate: (BookEntry) -> Unit,
    onEditSeries: (BookEntry) -> Unit,
    onMoveBook: (BookEntry, String?) -> Unit,
    onCreateShelfForBook: (BookEntry) -> Unit,
    profileState: ProfileState,
    onSetBookProfile: (BookEntry, String?) -> Unit,
    syncSettings: SyncSettings?,
    driveAuthStatus: DriveAuthStatus?,
    onSyncBook: (BookEntry, SyncDirection?) -> Unit,
    onDownloadBook: (BookEntry) -> Unit,
    snackbarHostState: SnackbarHostState,
    modifier: Modifier = Modifier,
) {
    val contentLanguageProfile = profileState.effectiveContentLanguageProfile
    val visibleSeries = if (state.showSeries) state.seriesCatalog.groups else emptyList()
    val home = remember(state.shelves, state.sections, state.bookEntries, state.bookProgressById, state.pendingShelfOrder,
        state.pendingBookOrders, state.showCompleted, state.sortOption, state.sortReversed, visibleSeries) {
        bookshelfHomeContent(
            shelves = state.shelves,
            sections = state.sections,
            books = state.bookEntries,
            progressById = state.bookProgressById,
            pendingOrder = state.pendingShelfOrder,
            pendingBookOrders = state.pendingBookOrders,
            visibleSeries = visibleSeries,
            showCompleted = state.showCompleted,
            sortOption = state.sortOption,
            sortReversed = state.sortReversed,
        )
    }
    var openSectionKey by rememberSaveable { mutableStateOf<String?>(null) }
    val query = rememberTextFieldState()
    var addExpanded by remember { mutableStateOf(false) }
    var assigningSeriesBookIds by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var showViewSettings by rememberSaveable { mutableStateOf(false) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val atHome = openSectionKey == null
    val searchVisible = atHome && searchActive
    val term = if (searchVisible) query.text.toString().trim() else ""
    val openedShelf = openSectionKey?.let { key -> home.shelves.firstOrNull { it.section.layoutKey == key } }
    val openedSection = remember(openSectionKey, openedShelf, home.series) {
        openedShelf?.section ?: openSectionKey?.let { key ->
            home.series.find { "series:${it.key}" == key }?.section()
        }
    }
    var openedSectionHadBooks by rememberSaveable(openSectionKey) { mutableStateOf(false) }
    var removeSeriesKey by rememberSaveable { mutableStateOf<String?>(null) }
    var renameSeriesKey by rememberSaveable { mutableStateOf<String?>(null) }
    var resetOrderShelf by remember(openSectionKey) { mutableStateOf<BookShelf?>(null) }
    val emptyLibrary = state.bookEntries.isEmpty() && state.remoteBookEntries.isEmpty() && home.shelves.isEmpty()
    val fileTaskBlocked = state.blockingProgressMessage != null || state.isMarkingBooks
    val homeGridState = rememberLazyGridState()
    val homeFab = rememberFabScrollState(homeGridState)
    val searchGridState = rememberLazyGridState()

    // A refresh can remove the menu's anchor without calling onDismiss.
    remoteContextMenuTarget?.let { target ->
        LaunchedEffect(target, state.remoteBookEntries) {
            if (state.remoteBookEntries.none { it.id == target.remoteBookId }) onRemoteContextMenuTargetChange(null)
        }
    }

    fun openSearch() {
        addExpanded = false
        searchActive = true
    }

    fun releaseSearchFocus() {
        focusManager.clearFocus()
        keyboard?.hide()
    }

    fun closeSearch() {
        addExpanded = false
        searchActive = false
        releaseSearchFocus()
        query.clearText()
    }

    // A tab re-tap leaves the entire drill-down, including a search behind a shelf.
    // Back still unwinds one level and restores the previous search.
    LaunchedEffect(homeRequests) {
        homeRequests.collect {
            if (openSectionKey != null || searchActive) {
                openSectionKey = null
                addExpanded = false
                if (searchActive) closeSearch()
            }
        }
    }

    fun openShelf(key: String) {
        if (searchActive) releaseSearchFocus()
        openSectionKey = key
    }
    val openedSectionHasBooks = openedSection?.books?.isNotEmpty()
    LaunchedEffect(openSectionKey, openedSectionHasBooks, state.hasLoadedBooks) {
        if (!state.hasLoadedBooks || atHome) return@LaunchedEffect
        if (openedSectionHasBooks == null || (openedSectionHadBooks && !openedSectionHasBooks)) {
            addExpanded = false
            openSectionKey = null
        } else if (openedSectionHasBooks) {
            openedSectionHadBooks = true
        }
    }
    BackHandler(enabled = fileTaskBlocked || searchVisible || state.isSelecting || openedSection != null || addExpanded) {
        when {
            fileTaskBlocked -> Unit
            addExpanded -> addExpanded = false
            searchVisible -> closeSearch()
            openedSection != null -> openSectionKey = null
            else -> onClearSelection()
        }
    }

    val libraryWidth = Modifier.widthIn(max = layoutSpec.contentMaxWidthDp.dp).fillMaxWidth()
    val libraryAlignment = if (layoutSpec.navigationLayout == MainShellNavigationLayout.NavigationRail) {
        Alignment.TopStart
    } else {
        Alignment.TopCenter
    }

    val inRail = layoutSpec.navigationLayout == MainShellNavigationLayout.NavigationRail && LocalMainShellLayoutSpec.current != null
    var dragging by remember(openSectionKey, searchVisible) { mutableStateOf(false) }
    val canAdd = !searchVisible && !dragging && !fileTaskBlocked
    val showAdd = !state.isSelecting && canAdd
    val showSelectionToolbar = state.isSelecting && state.selectedBookIds.isNotEmpty()
    val hasBottomToolbar = showSelectionToolbar && !inRail
    val gridBottomPadding = bookshelfGridBottomPadding(LocalBottomBarHeight.current, inRail)
    // The shell toggles the registered rail action in the same frame as selection.
    if (inRail && canAdd) {
        BooksRailAction {
            HoshiFabAction(R.string.bookshelf_add_to_library, Icons.Rounded.Add) { addExpanded = true }
        }
    }

    val listLayout = state.homeLayout == BookshelfHomeLayout.List
    val shelfNamesByBook = remember(state.shelves) {
        buildMap {
            state.shelves.forEach { shelf ->
                shelf.bookIds.forEach { id -> putIfAbsent(id, shelf.name) }
            }
        }
    }

    val searchResults = remember(home.shelves, home.series, state.bookEntries, shelfNamesByBook, term) {
        if (term.isEmpty()) null else home.searchResults(state.bookEntries, shelfNamesByBook, term)
    }

    val dismissKeyboard = if (searchVisible && term.isNotEmpty()) {
        Modifier.dismissSearchKeyboard(::releaseSearchFocus)
    } else Modifier

    MaterialTheme(shapes = bookshelfHomeShapes) {
        val shelfMenuItems: @Composable (BookShelf, () -> Unit) -> Unit = { shelf, dismiss ->
            ShelfMenuItems(
                onDismiss = dismiss,
                onRename = { onRenameShelf(shelf) },
                onDelete = { onDeleteShelf(shelf) },
                onResetOrder = if (shelf.bookOrder?.value != null && shelf !in state.pendingBookOrders) {
                    { resetOrderShelf = shelf }
                } else null,
            )
        }
        LaunchedEffect(query, searchGridState) {
            snapshotFlow { query.text.toString().trim() }.drop(1).collect { searchGridState.requestScrollToItem(0) }
        }
        val libraryContent: @Composable (Boolean, LazyGridState) -> Unit = { searching, gridState ->
            val detail = if (searching) null else openedSection
            val fab = if (atHome) homeFab else rememberFabScrollState(gridState)
            val floating = !inRail && !searching
            val hideInPlace = floating && !state.isSelecting && gridState.canHideFabInPlace()
            val fabScroll = when {
                !floating -> Modifier
                hideInPlace -> Modifier.singlePageFabScroll(fab)
                else -> Modifier.fabScroll(fab)
            }
            val fabVisible = when {
                addExpanded || emptyLibrary || !state.hasLoadedBooks -> true
                hideInPlace -> fab.expanded
                else -> fab.visible
            }
            var shelfMenu by remember { mutableStateOf<BookshelfHomeShelfMenu?>(null) }
            LaunchedEffect(home.shelves) {
                if (home.shelves.none { it.section.layoutKey == shelfMenu?.key }) shelfMenu = null
            }
            var heldBookId by remember(detail?.layoutKey, state.homeLayout) { mutableStateOf<String?>(null) }
            BoxWithConstraints(Modifier.fillMaxSize().then(dismissKeyboard).then(fabScroll)) {
                val searchImePadding = if (searchVisible) Modifier.imePadding() else Modifier
                val contentWidthDp = layoutSpec.constrainedContentWidthDp(maxWidth.value.toInt())
                when {
                    searching && term.isEmpty() -> {
                        Spacer(
                            Modifier.fillMaxSize().testTag(BookshelfSearchBlankTag)
                                .pointerInput(Unit) { detectTapGestures { closeSearch() } },
                        )
                    }
                    !state.hasLoadedBooks || (emptyLibrary && !searching) -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (state.hasLoadedBooks) {
                                EmptyBooksView(
                                    enabled = !fileTaskBlocked,
                                    onImport = { onImportFiles(null) },
                                    modifier = libraryWidth.padding(horizontal = layoutSpec.pageHorizontalPaddingDp.dp),
                                )
                            } else if (state.isLoading && !fileTaskBlocked) {
                                HoshiPageLoading()
                            }
                        }
                    }
                    else -> {
                        val visibleRemoteBooks = remember(state.remoteBookEntries, term) {
                            if (searching) state.remoteBookEntries.filter { it.title.contains(term, ignoreCase = true) } else state.remoteBookEntries
                        }
                        val visibleShelfCards = searchResults?.shelfMatches ?: home.shelves
                        val pullRefreshState = rememberPullToRefreshState()
                        val pullRefreshEnabled = detail == null && !searchVisible && syncSettings != null && shouldEnableBookshelfPullRefresh(
                            syncSettings = syncSettings,
                            authStatus = driveAuthStatus,
                            hasLoadedBooks = state.hasLoadedBooks,
                            isSelecting = state.isSelecting,
                            fileTaskBlocked = fileTaskBlocked,
                        )
                        val spineGestures = remember(gridState, detail?.layoutKey) { BookshelfSpineGestures() }
                        if (readerSettings.volumeKeysNavigateLibrary) {
                            BookshelfVolumeKeys(
                                gridState = gridState,
                                reverseDirection = readerSettings.reverseVolumeKeyDirection,
                                hasBottomToolbar = hasBottomToolbar,
                                onHandlerChange = onHardwareKeyEventHandlerChange,
                                onPage = { forward -> if (floating) fab.expanded = hideInPlace && !forward },
                                canPage = {
                                    !fileTaskBlocked && !dragging && !addExpanded && !showViewSettings &&
                                        shelfMenu == null && heldBookId == null && contextMenuTarget == null &&
                                        remoteContextMenuTarget == null && spineGestures.revealedBookId == null
                                },
                            )
                        }
                        val spineShelf = if (state.homeLayout == BookshelfHomeLayout.Spines) {
                            val width = (contentWidthDp - layoutSpec.pageHorizontalPaddingDp * 2).coerceAtLeast(1)
                            val titleSize = with(LocalDensity.current) { SpineTitleSize.toDp() }
                            remember(width, titleSize) { SpineShelfDimensions(width, titleSize) }
                        } else null
                        val bookColumns = layoutSpec.bookGridColumns(contentWidthDp)
                        val shelfColumns = if (contentWidthDp < 310) 1 else if (contentWidthDp >= 680) 3 else 2
                        val gridColumns = bookColumns * shelfColumns
                        val bookSpan = if (listLayout) gridColumns else shelfColumns
                        val shelfWidth = (contentWidthDp - layoutSpec.pageHorizontalPaddingDp * 2 -
                            (shelfColumns - 1) * layoutSpec.bookGridSpacingDp) / shelfColumns
                        val shelvesExpanded = searching || (state.shelfExpansionState[CustomShelvesCollapseKey] ?: true)
                        val seriesExpanded = state.shelfExpansionState[SeriesCollapseKey] == true
                        val coverHeight = shelfCoverHeight(shelfWidth.dp)
                        val shelfKeysAreUnique = home.shelves.distinctBy { it.shelf.name.syncKey() }.size == home.shelves.size
                        val canReorderShelves = detail == null && !searchVisible && !state.isSelecting && shelvesExpanded &&
                            state.pendingShelfOrder == null && !fileTaskBlocked && shelfKeysAreUnique
                        fun moveShelf(from: Int, to: Int) {
                            val order = home.shelves.map { it.shelf.name.syncKey() }
                            onReorderShelves(order, ReorderableListGeometry.previewOrder(order, from, to))
                        }
                        val shelfGroup = ReorderableGroup(
                            id = "bookshelf-home",
                            items = if (detail == null && shelvesExpanded) visibleShelfCards else emptyList(),
                            itemKey = { it.section.layoutKey },
                            enabled = canReorderShelves,
                            verticalPadding = 0.dp,
                            itemShape = MaterialTheme.shapes.large,
                            liftedSurface = { content -> LiftedShelfPreview(content) },
                            onMove = ::moveShelf,
                            eInkSlotPreview = { content -> LiftedShelfPreview(content) },
                            onDragStarted = { shelfMenu = null },
                            onHoldMenu = { card, phase ->
                                val shelfKey = card.section.layoutKey
                                when (phase) {
                                    ReorderHoldMenuPhase.Lifted, ReorderHoldMenuPhase.Held -> shelfMenu = BookshelfHomeShelfMenu(shelfKey, phase)
                                    ReorderHoldMenuPhase.Released -> {
                                        if (shelfMenu?.key == shelfKey) shelfMenu = BookshelfHomeShelfMenu(shelfKey)
                                    }
                                    ReorderHoldMenuPhase.Dismissed -> {
                                        if (shelfMenu?.key == shelfKey) shelfMenu = null
                                    }
                                }
                            },
                        ) { card, gestures, lifted, _ ->
                            val shelfKey = card.section.layoutKey
                            val menu = shelfMenu?.takeIf { !lifted && it.key == shelfKey }
                            BookshelfHomeShelfCard(
                                shelf = card.shelf,
                                bookCount = card.section.books.size,
                                coverHeight = coverHeight,
                                enabled = !fileTaskBlocked,
                                lifted = lifted,
                                canReorder = canReorderShelves,
                                gestures = gestures,
                                menu = menu,
                                onOpen = {
                                    shelfMenu = null
                                    openShelf(shelfKey)
                                },
                                onShowMenu = if (state.isSelecting) null else ({ shelfMenu = BookshelfHomeShelfMenu(shelfKey) }),
                                onDismissMenu = { if (shelfMenu?.key == shelfKey) shelfMenu = null },
                                menuItems = { dismiss -> shelfMenuItems(card.shelf, dismiss) },
                                cover = { modifier ->
                                    ShelfCoverStack(card.section.books, state.coverSourcesById, state.coverMode, compact = false, modifier = modifier)
                                },
                            )
                        }
                        @Composable
                        fun BookMenu(section: BookshelfSectionModel, entry: BookEntry, preview: FocusedBookPreview?) {
                            if (preview == null) return
                            val id = entry.metadata.id
                            val expanded = isBookContextMenuExpanded(contextMenuTarget, section, entry)
                            BookContextMenu(
                                entry = entry,
                                readingState = state.bookReadingStateById[id] ?: BookReadingState(),
                                shelves = state.shelves,
                                currentShelfName = section.shelfName ?: shelfNamesByBook[id],
                                hideMove = section.isReading,
                                expanded = expanded,
                                focusable = heldBookId == null,
                                onDismiss = { onContextMenuTargetChange(null) },
                                onMoveBook = onMoveBook,
                                onCreateShelfForBook = onCreateShelfForBook,
                                onMarkReadCandidate = onMarkReadCandidate,
                                onMarkUnreadCandidate = onMarkUnreadCandidate,
                                onRenameCandidate = onRenameCandidate,
                                onEditSeries = onEditSeries,
                                onDeleteCandidate = onDeleteCandidate,
                                onExportCandidate = onExportCandidate,
                                profileState = profileState,
                                onSetBookProfile = onSetBookProfile,
                                syncSettings = syncSettings,
                                onSyncBook = onSyncBook,
                                onDownloadBook = onDownloadBook,
                                preview = preview,
                            )
                        }

                        fun describeSpine(entry: BookEntry): SpineBook {
                            val id = entry.metadata.id
                            return SpineBook(
                                title = entry.displayTitle, author = entry.metadata.author, cover = state.coverSourcesById[id],
                                progress = state.bookProgressById[id] ?: 0.0, cloudOnly = entry.metadata.epub == null,
                                archived = entry.metadata.epubRemoved, downloadProgress = state.remoteImportProgressById[id],
                                selected = if (state.isSelecting) id in state.selectedBookIds else null,
                                volumeLabel = state.seriesCatalog.byBookId[id]?.volumeLabel,
                            )
                        }

                        fun characters(entry: BookEntry) = state.bookReadingStateById[entry.metadata.id]?.totalCharacters ?: entry.metadata.characterCount

                        @Composable
                        fun BookCell(entry: BookEntry, modifier: Modifier, lifted: Boolean, showMenu: (() -> Unit)?) {
                            val id = entry.metadata.id
                            BookGridCell(
                                entry = entry,
                                progress = state.bookProgressById[id] ?: 0.0,
                                downloadProgress = state.remoteImportProgressById[id],
                                coverSource = state.coverSourcesById[id],
                                coverMode = state.coverMode,
                                neutralFallback = detail == null || listLayout,
                                listLayout = listLayout,
                                isSelecting = state.isSelecting,
                                isSelected = id in state.selectedBookIds,
                                enabled = !fileTaskBlocked && !lifted,
                                onOpen = { onOpenBook(entry) },
                                onToggleSelected = { onToggleSelectedBook(entry) },
                                onLongPress = showMenu,
                                modifier = modifier,
                            )
                        }

                        // A custom shelf has only books. Give each spine its own keyed grid item
                        // so Compose can place and animate it across rows when the preview changes.
                        val spineGrid = spineShelf?.takeIf { openedShelf != null && detail?.books?.isNotEmpty() == true }
                        val spinePulls = if (spineGrid != null) key(spineGestures) {
                            rememberShelfSpinePulls(LocalHoshiEInkMode.current) {
                                heldBookId ?: contextMenuTarget?.bookId ?: spineGestures.revealedBookId
                            }
                        } else null
                        val spineSlots = remember(detail?.books, spineGrid, state.bookReadingStateById) {
                            if (detail == null || spineGrid == null) emptyMap()
                            else packSpineRows(detail.books, spineGrid, false, ::characters).flatten().associateBy { it.entry.metadata.id }
                        }
                        val canReorderBooks = openedShelf != null && openedShelf.shelf !in state.pendingBookOrders &&
                            detail != null && detail.books.size > 1 && !state.isSelecting && !fileTaskBlocked
                        val bookGroup = if (detail != null && openedShelf != null) shelfBookGroup(
                            shelf = openedShelf.shelf, section = detail, layout = state.homeLayout, enabled = canReorderBooks,
                            frontBookId = { heldBookId ?: contextMenuTarget?.bookId ?: spineGestures.frontBookId },
                            onHold = { entry, phase ->
                                heldBookId = when (phase) {
                                    ReorderHoldMenuPhase.Lifted, ReorderHoldMenuPhase.Held -> entry.metadata.id
                                    else -> null
                                }
                                onContextMenuTargetChange(when (phase) {
                                    ReorderHoldMenuPhase.Held, ReorderHoldMenuPhase.Released -> bookContextMenuTarget(detail, entry)
                                    else -> null
                                })
                            },
                            onSave = onSetShelfBookOrder,
                        ) { entry, modifier, lifted ->
                            val id = entry.metadata.id
                            val showMenu: (() -> Unit)? = if (canReorderBooks || state.isSelecting || lifted) null else
                                ({ onContextMenuTargetChange(bookContextMenuTarget(detail, entry)) })
                            if (spineGrid == null) {
                                val focused = !lifted && isBookContextMenuExpanded(contextMenuTarget, detail, entry)
                                BookMenuCell(focused, cell = { preview ->
                                    BookCell(entry, if (preview) Modifier else modifier, lifted || preview, if (preview) null else showMenu)
                                }) { preview ->
                                    if (!lifted) BookMenu(detail, entry, preview)
                                }
                            } else {
                                val slot = spineSlots.getValue(id)
                                val pull by remember(id, spinePulls) { derivedStateOf { spinePulls?.invoke(id) } }
                                ShelfSpineItem(
                                    describeSpine(entry), id, spineGrid, slot.widthDp, slot.startDp, spineGestures,
                                    heldBookId ?: contextMenuTarget?.bookId, state.coverMode, !fileTaskBlocked && !lifted,
                                    onClick = { if (state.isSelecting) onToggleSelectedBook(entry) else onOpenBook(entry) },
                                    onLongClick = showMenu, modifier = modifier, sharedPull = pull,
                                    menuFocused = !lifted && isBookContextMenuExpanded(contextMenuTarget, detail, entry),
                                ) { preview -> if (!lifted) BookMenu(detail, entry, preview) }
                            }
                        } else null

                        fun LazyGridScope.bookItems(section: BookshelfSectionModel, firstSpineRowOnly: Boolean = false) {
                            val showMenu: (BookEntry) -> Unit = { onContextMenuTargetChange(bookContextMenuTarget(section, it)) }
                            if (spineShelf != null) {
                                spineRows(
                                    gestures = spineGestures, sectionKey = section.layoutKey,
                                    books = section.books, firstRowOnly = firstSpineRowOnly, characterCount = ::characters,
                                    shelf = spineShelf, menuBookId = contextMenuTarget?.takeIf { it.sectionKey == section.layoutKey }?.bookId,
                                    id = { it.metadata.id }, describe = ::describeSpine, coverMode = state.coverMode,
                                    enabled = !fileTaskBlocked, onClick = if (state.isSelecting) onToggleSelectedBook else onOpenBook,
                                    onLongClick = showMenu, menu = { entry, preview -> BookMenu(section, entry, preview) },
                                )
                            } else items(
                                items = section.books, key = { "${section.layoutKey}:${it.metadata.id}" },
                                span = { GridItemSpan(bookSpan) }, contentType = { "book" },
                            ) { entry ->
                                BookMenuCell(isBookContextMenuExpanded(contextMenuTarget, section, entry), cell = { preview ->
                                    BookCell(entry, Modifier, preview, if (preview) null else ({ showMenu(entry) }))
                                }) { preview ->
                                    BookMenu(section, entry, preview)
                                }
                            }
                        }

                        fun LazyGridScope.expandableBookSection(section: BookshelfSectionModel) {
                            val expanded = state.shelfExpansionState[section.layoutKey] ?: section.isReading
                            homeSectionHeader(section, expanded, enabled = !fileTaskBlocked) {
                                onShelfExpandedChange(section.layoutKey, !expanded)
                            }
                            if (expanded) {
                                bookItems(section)
                            } else if (section.isReading && spineShelf != null) {
                                bookItems(section, firstSpineRowOnly = true)
                            } else if (section.isReading) {
                                item(key = "preview:reading", span = { GridItemSpan(maxLineSpan) }) {
                                    val previewWidth = layoutSpec.collapsedShelfPreviewCoverWidthDp(contentWidthDp).dp
                                    LazyRow(
                                        contentPadding = PaddingValues(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(CollapsedShelfCoverSpacingDp.dp),
                                    ) {
                                        items(section.books, key = { it.metadata.id }) { entry ->
                                            BookCoverCard(
                                                bookId = entry.metadata.id,
                                                title = entry.displayTitle,
                                                author = entry.metadata.author,
                                                coverSource = state.coverSourcesById[entry.metadata.id],
                                                coverMode = state.coverMode,
                                                modifier = Modifier.width(previewWidth).clickable(enabled = !fileTaskBlocked) {
                                                    onShelfExpandedChange(section.layoutKey, true)
                                                },
                                                neutralFallback = true,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Box(libraryWidth.align(libraryAlignment).fillMaxHeight().then(searchImePadding)) {
                            ReorderableLazyGrid(
                                groups = listOfNotNull(shelfGroup, bookGroup),
                                onDraggingChange = { dragging = it },
                                columns = spineGrid?.let { SpineGridCells(it.rowWidthDp) } ?: GridCells.Fixed(gridColumns),
                                gridState = gridState,
                                gridModifier = Modifier
                                    .fillMaxSize()
                                    .testTag(if (searching) BookshelfSearchListTag else BookshelfHomeGridTag)
                                    .then(if (spineGrid != null) Modifier.spineLedges(gridState, layoutSpec.pageHorizontalPaddingDp.dp) else Modifier)
                                    .then(if (spineShelf != null && !fileTaskBlocked) spineGestures.modifier else Modifier)
                                    .pullToRefresh(
                                        isRefreshing = false,
                                        state = pullRefreshState,
                                        enabled = pullRefreshEnabled,
                                        onRefresh = onRefreshRemoteBooks,
                                    ),
                                contentPadding = PaddingValues(
                                    start = layoutSpec.pageHorizontalPaddingDp.dp,
                                    end = layoutSpec.pageHorizontalPaddingDp.dp,
                                    // The first spine row needs room for a pulled cover above its slot.
                                    top = if (spineGrid != null) {
                                        16.dp + spineGrid.bookHeight * 0.08f
                                    } else BookGridTopPadding,
                                    bottom = gridBottomPadding,
                                ),
                                horizontalArrangement = if (spineGrid != null) Arrangement.Start else Arrangement.spacedBy(layoutSpec.bookGridSpacingDp.dp),
                                verticalArrangement = Arrangement.spacedBy(BookGridVerticalSpacing +
                                    (spineGrid?.let { it.bookHeight * 0.08f + ShelfFoot } ?: 0.dp)),
                            ) { reorder ->
                                if (detail == null && !searching) {
                                    home.reading?.let { expandableBookSection(it) }
                                }
                                if (detail == null && visibleShelfCards.isNotEmpty()) {
                                    item(key = "header:custom-shelves", span = { GridItemSpan(maxLineSpan) }) {
                                        BookshelfSectionHeader(
                                            title = stringResource(R.string.bookshelf_shelves),
                                            count = visibleShelfCards.size,
                                            showChevron = !searching,
                                            isExpanded = shelvesExpanded,
                                            modifier = if (searching) Modifier else Modifier.clickable(enabled = !fileTaskBlocked) {
                                                onShelfExpandedChange(CustomShelvesCollapseKey, !shelvesExpanded)
                                            },
                                        )
                                    }
                                    with(reorder) { reorderableItems(shelfGroup, span = { GridItemSpan(bookColumns) }) }
                                    if (!shelvesExpanded) {
                                        collapsedShelfPreview(
                                            sectionKey = CustomShelvesCollapseKey,
                                            label = R.string.bookshelf_shelves,
                                            shelves = visibleShelfCards,
                                            shelfKey = { it.section.layoutKey },
                                            books = { it.section.books },
                                            layoutSpec = layoutSpec,
                                            contentWidthDp = contentWidthDp,
                                            coverSources = state.coverSourcesById,
                                            coverMode = state.coverMode,
                                            enabled = !fileTaskBlocked,
                                            onExpand = { onShelfExpandedChange(CustomShelvesCollapseKey, true) },
                                        )
                                    }
                                }
                                if (detail == null) {
                                    seriesShelfSection(
                                        groups = searchResults?.seriesMatches ?: home.series,
                                        expanded = searching || seriesExpanded,
                                        enabled = !fileTaskBlocked,
                                        layoutSpec = layoutSpec,
                                        contentWidthDp = contentWidthDp,
                                        span = bookColumns,
                                        coverHeight = coverHeight,
                                        coverSources = state.coverSourcesById,
                                        coverMode = state.coverMode,
                                        onToggle = if (searching) null else ({ onShelfExpandedChange(SeriesCollapseKey, !seriesExpanded) }),
                                        onOpen = { group -> openShelf("series:${group.key}") },
                                        onRename = if (state.isSelecting) null else ({ group -> renameSeriesKey = group.key }),
                                        onRemove = { group -> removeSeriesKey = group.key },
                                    )
                                    if (!searching) home.completed?.let { expandableBookSection(it) }
                                    googleDriveSection(
                                        remoteBookEntries = visibleRemoteBooks,
                                        remoteProgressById = state.remoteProgressById,
                                        remoteImportProgressById = state.remoteImportProgressById,
                                        remoteBusyBookIds = state.remoteBusyBookIds,
                                        remoteCoverSourcesById = state.remoteCoverSourcesById,
                                        coverMode = state.coverMode,
                                        layoutSpec = layoutSpec,
                                        contentWidthDp = contentWidthDp,
                                        fileTaskBlocked = fileTaskBlocked || syncSettings == null,
                                        isSelecting = state.isSelecting,
                                        shelfExpansionState = state.shelfExpansionState,
                                        onShelfExpandedChange = onShelfExpandedChange,
                                        onImportRemoteBook = onImportRemoteBook,
                                        onDeleteRemoteCandidate = onDeleteRemoteCandidate,
                                        remoteContextMenuTarget = remoteContextMenuTarget,
                                        onRemoteContextMenuTargetChange = onRemoteContextMenuTargetChange,
                                        itemSpan = bookSpan,
                                        spineShelf = spineShelf,
                                        spineGestures = spineGestures,
                                        listLayout = listLayout,
                                        forceExpanded = searching,
                                    )
                                }
                                searchResults?.groups?.forEach { section ->
                                    item(key = "header:${section.layoutKey}", span = { GridItemSpan(maxLineSpan) }) {
                                        BookshelfSearchHeading(
                                            section = section, enabled = !fileTaskBlocked,
                                            allowShelfMenu = !state.isSelecting,
                                            onOpen = { openShelf(section.layoutKey) },
                                            menuItems = { dismiss ->
                                                state.shelves.find { it.name == section.shelfName }?.let { shelfMenuItems(it, dismiss) }
                                            },
                                        )
                                    }
                                    bookItems(section)
                                }
                                val booksSection = if (searching) null else detail ?: home.unshelved
                                if (booksSection != null && booksSection.books.isNotEmpty()) {
                                    if (detail == null) {
                                        homeSectionHeader(booksSection)
                                    }
                                    if (bookGroup == null) bookItems(booksSection)
                                    else with(reorder) {
                                        reorderableItems(bookGroup) { entry -> GridItemSpan(spineSlots[entry.metadata.id]?.widthDp ?: bookSpan) }
                                    }
                                } else if (detail != null) {
                                    item(key = "shelf-empty", span = { GridItemSpan(maxLineSpan) }) {
                                        BookshelfHomeMessage(R.string.bookshelf_home_shelf_empty)
                                    }
                                }
                                if (searching && visibleShelfCards.isEmpty() &&
                                    searchResults?.groups.isNullOrEmpty() && searchResults?.seriesMatches.isNullOrEmpty() && visibleRemoteBooks.isEmpty()
                                ) {
                                    item(key = "search-empty", span = { GridItemSpan(maxLineSpan) }) {
                                        BookshelfSearchEmpty()
                                    }
                                }
                            }
                            if (pullRefreshEnabled) {
                                PullToRefreshDefaults.Indicator(
                                    modifier = Modifier.align(Alignment.TopCenter),
                                    isRefreshing = false,
                                    state = pullRefreshState,
                                )
                            }
                        }
                    }
                }
                if (showAdd) {
                    BookshelfAddMenu(
                        inRail = inRail,
                        visible = fabVisible,
                        expanded = addExpanded,
                        onExpandedChange = { addExpanded = it },
                        onImportFiles = { onImportFiles(openedSection?.shelfName) },
                        onImportFolder = { onImportFolder(openedSection?.shelfName) },
                        onCreateShelf = onCreateShelf.takeIf { state.hasLoadedBooks && openedSection == null },
                    )
                }
                SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).then(searchImePadding).padding(
                    start = 16.dp, end = 16.dp,
                    bottom = when {
                        hasBottomToolbar -> BookshelfToolbarClearance
                        showAdd && floating && fabVisible -> BookshelfFabClearance
                        else -> 16.dp
                    },
                ))
                val progressMessage = state.blockingProgressMessage?.asString()
                    ?: if (state.isMarkingBooks) stringResource(R.string.bookshelf_marking_books) else null
                progressMessage?.let { message ->
                    HoshiBlockingProgressOverlay(message = message, delayFeedback = true)
                }
            }
        }

        val homeScroll = rememberHeadingScrollBehavior()
        val scroll = when {
            openedSection != null -> key(openSectionKey) { rememberHeadingScrollBehavior() }
            searchVisible -> null
            else -> homeScroll
        }
        MainTabScaffold(
            modifier = modifier.headingScroll(scroll),
            topBar = {
                val enabled = !fileTaskBlocked && state.hasLoadedBooks
                val actions: @Composable RowScope.() -> Unit = {
                    if (state.isSelecting) {
                        val books = remember(openedSection, searchVisible, searchResults, state.bookEntries) {
                            when {
                                openedSection != null -> openedSection.books
                                searchVisible -> searchResults?.groups.orEmpty().flatMap { it.books }
                                else -> state.bookEntries
                            }
                        }
                        BookshelfSelectAllButton(books, state.selectedBookIds, enabled) { entries, selected ->
                            if (searchVisible) releaseSearchFocus()
                            onSetShelfBooksSelected(entries, selected)
                        }
                    } else {
                        IconButton(enabled = enabled, onClick = {
                            if (searchVisible) releaseSearchFocus()
                            addExpanded = false
                            showViewSettings = true
                        }) {
                            Icon(Icons.Rounded.Tune, stringResource(R.string.bookshelf_tool_view))
                        }
                    }
                    BookshelfSelectionToggle(
                        selecting = state.isSelecting,
                        enabled = enabled && (state.isSelecting || state.bookEntries.isNotEmpty()),
                    ) { selecting ->
                        if (searchVisible) releaseSearchFocus()
                        addExpanded = false
                        if (selecting) onStartSelecting() else onClearSelection()
                    }
                }
                if (openedSection != null) {
                    DetailTopAppBar(
                        title = openedSection.title,
                        onBack = { openSectionKey = null; addExpanded = false },
                        backEnabled = enabled,
                        scrollBehavior = scroll,
                        actions = actions,
                    )
                } else {
                    BookshelfHomeBar(
                        scroll = homeScroll,
                        search = query.takeIf { searchVisible },
                        contentLanguageProfile = contentLanguageProfile,
                        enabled = !fileTaskBlocked,
                        onSearch = ::openSearch,
                        onSubmit = ::releaseSearchFocus,
                        onClose = ::closeSearch,
                        actions = actions,
                    )
                }
            },
        ) {
            if (atHome) {
                libraryContent(searchVisible, if (searchVisible) searchGridState else homeGridState)
            } else key(openSectionKey) {
                libraryContent(false, rememberLazyGridState())
            }
            if (showSelectionToolbar) {
                BookshelfSelectionToolbar(
                    modifier = Modifier.align(if (inRail) Alignment.CenterEnd else Alignment.BottomCenter).imePadding().then(dismissKeyboard),
                    vertical = inRail,
                    state = state,
                    canMoveTo = { name -> state.selectedBookIds.any { shelfNamesByBook[it] != name } },
                    onMove = onMoveSelectedBooks,
                    onSetSeries = { assigningSeriesBookIds = ArrayList(state.selectedBookIds) },
                    onCreateShelf = onCreateShelfForSelectedBooks,
                    onMark = onMarkSelectedBooks,
                    onDelete = onDeleteSelectedBooks,
                )
            }
        }
        assigningSeriesBookIds?.let { ids ->
            val targets = remember(ids) { ids.toSet() }
            val choice = remember(targets, state.seriesLibrary, state.bookEntries) {
                state.bookEntries.filter { it.metadata.id in targets }
                    .map(state.seriesLibrary::seriesChoiceFor).distinct().singleOrNull()
            }
            SeriesPickerDialog(
                catalog = state.seriesCatalog, current = choice,
                contentLanguageProfile = contentLanguageProfile,
                onChoose = { selected ->
                    assigningSeriesBookIds = null
                    onSetSelectedSeries(targets, selected)
                },
                onDismiss = { assigningSeriesBookIds = null },
            )
        }
        removeSeriesKey?.let { key ->
            val group = home.series.find { it.key == key }
            if (group != null) BookshelfGroupRemovalDialog(
                title = stringResource(R.string.bookshelf_remove_series_title, group.displayName),
                message = stringResource(R.string.bookshelf_remove_series_message),
                confirmLabel = R.string.action_remove,
                onConfirm = {
                    removeSeriesKey = null
                    onRemoveSeries(key)
                },
                onDismiss = { removeSeriesKey = null },
            )
        }
        renameSeriesKey?.let { key ->
            val group = home.series.find { it.key == key }
            if (group != null) BookshelfNameDialog(
                initialName = group.displayName,
                contentLanguageProfile = contentLanguageProfile,
                titleRes = R.string.bookshelf_rename_series,
                labelRes = R.string.bookshelf_series_name,
                isDuplicate = { name -> home.series.seriesNameTaken(group, name) },
                resetName = group.name.takeIf { it != group.displayName },
                onSave = { name ->
                    onRenameSeries(key, name)
                    renameSeriesKey = null
                },
                onDismiss = { renameSeriesKey = null },
            )
        }
        resetOrderShelf?.let { shelf ->
            HoshiRemovalDialog(
                title = stringResource(R.string.bookshelf_order_reset),
                message = stringResource(R.string.bookshelf_order_reset_message, shelf.name),
                label = stringResource(R.string.action_confirm),
                onDismiss = { resetOrderShelf = null },
                onConfirm = { onSetShelfBookOrder(shelf, null) },
            )
        }
        if (showViewSettings && state.hasLoadedBooks) {
            BookshelfViewSheet(
                settings = state.viewSettings,
                onDismiss = { showViewSettings = false },
                onSettingsChange = onViewSettingsChange,
            )
        }
    }
}

private fun LazyGridScope.homeSectionHeader(
    section: BookshelfSectionModel,
    expanded: Boolean = false,
    enabled: Boolean = true,
    onToggle: (() -> Unit)? = null,
) {
    item(
        key = "header:${section.layoutKey}",
        contentType = "sectionHeader",
        span = { GridItemSpan(maxLineSpan) },
    ) {
        BookshelfSectionHeader(
            title = section.titleRes?.let { stringResource(it) } ?: section.title,
            count = section.books.size,
            showChevron = onToggle != null,
            isExpanded = expanded,
            modifier = if (onToggle == null) Modifier else Modifier.clickable(enabled = enabled, onClick = onToggle),
        )
    }
}

@Composable
private fun BookshelfHomeMessage(@androidx.annotation.StringRes message: Int) {
    Text(
        stringResource(message),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 28.dp),
    )
}

internal const val BookshelfHomeGridTag = "bookshelf-home-grid"

private val bookshelfHomeShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
private fun BookshelfSelectionToggle(selecting: Boolean, enabled: Boolean, onCheckedChange: (Boolean) -> Unit) {
    IconToggleButton(checked = selecting, onCheckedChange = onCheckedChange, enabled = enabled) {
        Icon(
            if (selecting) Icons.Rounded.LibraryAddCheck else Icons.Outlined.LibraryAddCheck,
            stringResource(if (selecting) R.string.bookshelf_finish_selection else R.string.bookshelf_tool_select),
        )
    }
}

@Composable
private fun BookshelfSelectAllButton(
    books: List<BookEntry>,
    selectedIds: Set<String>,
    enabled: Boolean,
    onSetSelected: (List<BookEntry>, Boolean) -> Unit,
) {
    val allSelected = books.isNotEmpty() && books.all { it.metadata.id in selectedIds }
    val label = stringResource(if (allSelected) R.string.bookshelf_deselect_all else R.string.bookshelf_select_all)
    IconButton(onClick = { onSetSelected(books, !allSelected) }, enabled = enabled && books.isNotEmpty()) {
        Icon(if (allSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll, label)
    }
}

@Composable
internal fun BookshelfSectionHeader(
    title: String,
    count: Int,
    showChevron: Boolean,
    modifier: Modifier = Modifier,
    isExpanded: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.titleMedium,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
        if (showChevron) {
            Spacer(Modifier.width(4.dp))
            ChevronRightGlyph(
                MaterialTheme.colorScheme.onBackground,
                Modifier
                    .size(18.dp)
                    .rotate(if (isExpanded) 90f else 0f),
            )
        }
    }
}

@Composable
private fun BookGridCell(
    entry: BookEntry,
    progress: Double,
    downloadProgress: Double?,
    coverSource: BookCoverSource?,
    coverMode: BookshelfCoverMode,
    neutralFallback: Boolean,
    listLayout: Boolean,
    isSelecting: Boolean,
    isSelected: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onToggleSelected: () -> Unit,
    onLongPress: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    BookshelfBookCell(
        listLayout = listLayout,
        progress = progress,
        selected = if (isSelecting) isSelected else null,
        modifier = if (isSelecting) {
            Modifier.toggleable(value = isSelected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggleSelected() })
        } else {
            modifier.combinedClickable(enabled = enabled, onClick = onOpen, onLongClick = onLongPress)
        },
        cover = {
            BookCoverCard(
                bookId = entry.metadata.id,
                title = entry.displayTitle,
                author = entry.metadata.author,
                coverSource = coverSource,
                coverMode = coverMode,
                neutralFallback = neutralFallback,
                dimmed = isSelecting && !isSelected,
            )
            if (!listLayout && !isSelecting && (entry.metadata.completed?.value != null || isBookCompleted(progress))) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = stringResource(R.string.bookshelf_read),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .background(hoshiSurfaces.page, RoundedCornerShape(100))
                        .size(28.dp),
                )
            }
        },
        summary = {
            BookshelfBookTitle(
                title = entry.displayTitle,
                cloudOnly = entry.metadata.epub == null, archived = entry.metadata.epubRemoved,
                maxLines = if (downloadProgress == null) 2 else 1,
            )
            if (listLayout && !entry.metadata.author.isNullOrBlank()) {
                val surfaces = hoshiSurfaces
                Text(
                    text = entry.metadata.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = lerp(surfaces.muted, surfaces.outline, 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            downloadProgress?.let { value ->
                HoshiLinearProgressIndicator(progress = { value.toFloat() }, modifier = Modifier.fillMaxWidth())
            }
        },
    )
}

@Composable
private fun RemoteBookGridCell(
    entry: RemoteBookEntry,
    progress: Double,
    downloadProgress: Double?,
    coverSource: BookCoverSource?,
    coverMode: BookshelfCoverMode,
    listLayout: Boolean,
    enabled: Boolean,
    onImport: () -> Unit,
    onOpenContextMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BookshelfBookCell(
        listLayout = listLayout,
        progress = progress,
        modifier = modifier.combinedClickable(
            enabled = enabled,
            onClick = onImport,
            onLongClick = onOpenContextMenu,
        ),
        cover = {
            BookCoverCard(
                bookId = entry.id,
                title = entry.title,
                author = null,
                coverSource = coverSource,
                coverMode = coverMode,
                neutralFallback = listLayout,
            )
        },
        summary = {
            BookshelfBookTitle(
                title = entry.title,
                cloudOnly = listLayout,
                color = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            downloadProgress?.let { value ->
                Spacer(Modifier.height(4.dp))
                HoshiLinearProgressIndicator(
                    progress = { value.coerceIn(0.0, 1.0).toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )
}

@Composable
private fun BookshelfBookTitle(
    title: String,
    cloudOnly: Boolean,
    maxLines: Int = 2,
    archived: Boolean = false,
    color: Color = MaterialTheme.colorScheme.onBackground,
) {
    val archivedLabel = stringResource(R.string.bookshelf_archive_icon)
    Text(
        text = buildAnnotatedString {
            if (cloudOnly) {
                appendInlineContent("availability", if (archived) archivedLabel else "☁")
                append(" ")
            }
            append(title)
        },
        inlineContent = mapOf(
            "availability" to InlineTextContent(Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
                Icon(if (archived) Icons.Rounded.Inventory2 else Icons.Rounded.CloudDownload, contentDescription = null, tint = color, modifier = Modifier.fillMaxSize())
            },
        ),
        style = MaterialTheme.typography.bodyLarge.bookshelfItemTitle(),
        fontWeight = FontWeight.Normal,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun BookshelfBookCell(
    listLayout: Boolean,
    progress: Double,
    modifier: Modifier,
    selected: Boolean? = null,
    cover: @Composable BoxScope.() -> Unit,
    summary: @Composable () -> Unit,
) {
    if (listLayout) {
        val coverWidth = 44.dp
        val spacing = 12.dp
        Column(modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                Box(Modifier.width(coverWidth), content = cover)
                Column(Modifier.weight(1f).padding(vertical = 2.dp)) { summary() }
                if (selected != null) {
                    BookSelectionIcon(selected, Modifier.size(24.dp))
                } else {
                    Text(
                        text = bookshelfProgressText(progress, wholePercent = true),
                        style = MaterialTheme.typography.bodyMedium,
                        color = hoshiSurfaces.muted,
                        maxLines = 1,
                    )
                }
            }
            HorizontalDivider(Modifier.padding(start = coverWidth + spacing), color = hoshiSurfaces.divider)
        }
    } else {
        Column(modifier) {
            Box {
                cover()
                if (selected != null) {
                    BookSelectionIcon(
                        selected,
                        Modifier.align(Alignment.TopEnd).padding(8.dp)
                            .background(hoshiSurfaces.page, RoundedCornerShape(100)).size(28.dp),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            ReadingProgressPill(progress)
            Spacer(Modifier.height(4.dp))
            summary()
        }
    }
}

@Composable
internal fun BookSelectionIcon(selected: Boolean, modifier: Modifier) {
    Icon(
        imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
        contentDescription = null,
        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        modifier = modifier.testTag("book-selection-indicator"),
    )
}

@Composable
private fun ReadingProgressPill(progress: Double, modifier: Modifier = Modifier) {
    val clamped = progress.coerceIn(0.0, 1.0).toFloat()
    val eInkMode = LocalHoshiEInkMode.current
    val colorScheme = MaterialTheme.colorScheme
    val progressTrackColor = if (eInkMode) hoshiSurfaces.group else hoshiSurfaces.nested
    val progressFillColor = if (eInkMode) colorScheme.onSurface else colorScheme.primary
    val progressBorderColor = if (eInkMode) colorScheme.outline else Color.Transparent
    val progressTextColor = colorScheme.onSurfaceVariant
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .height(5.dp)
                .weight(1f)
                .clip(RoundedCornerShape(100))
                .background(progressTrackColor)
                .border(BorderStroke(1.dp, progressBorderColor), RoundedCornerShape(100)),
        ) {
            if (clamped > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(clamped)
                        .height(5.dp)
                        .clip(RoundedCornerShape(100))
                        .background(progressFillColor),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = bookshelfProgressText(progress),
            style = MaterialTheme.typography.labelSmall,
            color = progressTextColor,
            fontWeight = FontWeight.Bold,
        )
    }
}

private enum class BookSubmenu { Move, Profile, Mark, Sync }

@Composable
internal fun BookContextMenu(
    entry: BookEntry,
    readingState: BookReadingState,
    shelves: List<BookShelf>,
    currentShelfName: String?,
    hideMove: Boolean,
    expanded: Boolean,
    focusable: Boolean = true,
    onDismiss: () -> Unit,
    onMoveBook: (BookEntry, String?) -> Unit,
    onCreateShelfForBook: (BookEntry) -> Unit,
    onMarkReadCandidate: (BookEntry) -> Unit,
    onMarkUnreadCandidate: (BookEntry) -> Unit,
    onRenameCandidate: (BookEntry) -> Unit,
    onEditSeries: (BookEntry) -> Unit,
    onDeleteCandidate: (BookEntry) -> Unit,
    onExportCandidate: (BookEntry) -> Unit,
    profileState: ProfileState,
    onSetBookProfile: (BookEntry, String?) -> Unit,
    syncSettings: SyncSettings?,
    onSyncBook: (BookEntry, SyncDirection?) -> Unit,
    onDownloadBook: (BookEntry) -> Unit,
    preview: FocusedBookPreview,
) {
    var submenu by remember(entry.metadata.id, expanded, hideMove) { mutableStateOf<BookSubmenu?>(null) }
    fun dismiss() {
        submenu = null
        onDismiss()
    }
    BookFocusPopup(preview, expanded, focusable, onDismiss) {
        val ttuMode = syncSettings?.takeIf { it.enabled && it.provider == SyncProvider.Ttu }?.mode
        val showDownload = syncSettings?.enabled == true && syncSettings.provider == SyncProvider.Gdrive &&
            entry.metadata.epub == null && !entry.metadata.epubRemoved
        val organizationCount = if (hideMove) 4 else 5
        val transferCount = if (ttuMode != null || showDownload) 2 else 1
        val itemCount = organizationCount + transferCount + 1
        Box(Modifier.padding(BookMenuShadowGutter)) {
            HoshiMenuGroup {
                if (!hideMove) {
                    HoshiSubmenu(
                        stringResource(R.string.bookshelf_move), HoshiIcons.MoveToShelf, submenu == BookSubmenu.Move,
                        index = 0, count = itemCount,
                        onExpandedChange = { submenu = if (it) BookSubmenu.Move else null },
                    ) {
                        MoveDestinationItems(
                            shelves = shelves, canMoveTo = { it != currentShelfName },
                            onMove = { onMoveBook(entry, it); dismiss() },
                            onCreateShelf = { dismiss(); onCreateShelfForBook(entry) },
                        )
                    }
                }
                HoshiSubmenu(
                    stringResource(R.string.bookshelf_profile), Icons.Rounded.Person, submenu == BookSubmenu.Profile,
                    index = organizationCount - 4, count = itemCount,
                    onExpandedChange = { submenu = if (it) BookSubmenu.Profile else null },
                ) {
                    ProfileDestinationItems(entry, profileState) { id -> onSetBookProfile(entry, id); dismiss() }
                }
                HoshiSubmenu(
                    stringResource(R.string.bookshelf_mark), Icons.Rounded.TaskAlt, submenu == BookSubmenu.Mark,
                    index = organizationCount - 3, count = itemCount,
                    onExpandedChange = { submenu = if (it) BookSubmenu.Mark else null },
                ) {
                    ReadingStateActions(readingState.canMarkRead, readingState.canMarkUnread, editDate = entry.metadata.completed?.value != null) { action ->
                        when (action) {
                            BookshelfMarkAction.Read -> onMarkReadCandidate(entry)
                            BookshelfMarkAction.Unread -> onMarkUnreadCandidate(entry)
                        }
                        dismiss()
                    }
                }
                BookActionItem(R.string.bookshelf_series_edit, Icons.Rounded.CollectionsBookmark, index = organizationCount - 2, count = itemCount) { onEditSeries(entry); onDismiss() }
                BookActionItem(R.string.action_rename, Icons.Rounded.Edit, index = organizationCount - 1, count = itemCount) { onRenameCandidate(entry); onDismiss() }

                HoshiMenuDivider()
                if (ttuMode == SyncMode.Manual) {
                    HoshiSubmenu(
                        stringResource(R.string.bookshelf_sync), Icons.Rounded.Sync, submenu == BookSubmenu.Sync,
                        index = organizationCount, count = itemCount,
                        onExpandedChange = { submenu = if (it) BookSubmenu.Sync else null },
                    ) {
                        BookActionItem(R.string.action_import, Icons.Rounded.CloudDownload, index = 0, count = 2) {
                            onSyncBook(entry, SyncDirection.ImportFromTtu)
                            dismiss()
                        }
                        BookActionItem(R.string.action_export, Icons.Rounded.CloudUpload, index = 1, count = 2) {
                            onSyncBook(entry, SyncDirection.ExportToTtu)
                            dismiss()
                        }
                    }
                } else if (ttuMode != null) {
                    BookActionItem(R.string.bookshelf_sync, Icons.Rounded.Sync, index = organizationCount, count = itemCount) {
                        onSyncBook(entry, null)
                        dismiss()
                    }
                } else if (showDownload) {
                    BookActionItem(R.string.action_download, Icons.Rounded.CloudDownload, index = organizationCount, count = itemCount) {
                        onDownloadBook(entry)
                        dismiss()
                    }
                }
                BookActionItem(R.string.action_export, HoshiIcons.SaveFile, index = itemCount - 2, count = itemCount,
                    enabled = entry.metadata.epub != null) {
                    onExportCandidate(entry)
                    dismiss()
                }

                HoshiMenuDivider()
                BookActionItem(R.string.action_delete, Icons.Rounded.Delete, index = itemCount - 1, count = itemCount,
                    contentColor = MaterialTheme.colorScheme.error) {
                    onDeleteCandidate(entry)
                    dismiss()
                }
            }
        }
    }
}

@Composable
private fun RemoteBookContextMenu(
    entry: RemoteBookEntry,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onDeleteCandidate: (RemoteBookEntry) -> Unit,
    preview: FocusedBookPreview?,
) {
    if (preview == null) return
    BookFocusPopup(preview, expanded, focusable = true, onDismiss = onDismiss) {
        Box(Modifier.padding(BookMenuShadowGutter)) {
            HoshiMenuGroup {
                BookActionItem(R.string.bookshelf_delete_remote_book, Icons.Rounded.Delete, contentColor = MaterialTheme.colorScheme.error) {
                    onDeleteCandidate(entry)
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun ProfileDestinationItems(entry: BookEntry, profileState: ProfileState, onSelect: (String?) -> Unit) {
    val selectedId = selectedBookProfileId(entry.metadata.profileId, profileState)
    val automaticProfile = profileState.automaticBookProfile(entry.metadata.bookLanguage)
    val count = profileState.profiles.size + 1
    @Composable
    fun option(id: String?, label: String, detail: String, index: Int) {
        HoshiMenuChoice(label, id == selectedId, index, count,
            supportingText = { Text(detail) },
            leadingIcon = { Icon(Icons.Rounded.Person, null) },
            onClick = { onSelect(id) },
        )
    }
    option(null, stringResource(R.string.bookshelf_profile_automatic),
        stringResource(R.string.bookshelf_profile_automatic_uses_format, automaticProfile.name), 0)
    profileState.profiles.forEachIndexed { index, profile ->
        val language = ContentLanguageProfile.fromDictionaryLanguageId(profile.dictionaryLanguageId) ?: ContentLanguageProfile.Default
        option(profile.id, profile.name, stringResource(language.displayNameRes), index + 1)
    }
}

internal fun selectedBookProfileId(
    bookProfileId: String?,
    profileState: ProfileState,
): String? = bookProfileId?.takeIf { profileState.profileById(it) != null }

@Composable
private fun EmptyBooksView(
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(
        modifier = modifier.padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.bookshelf_empty_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.bookshelf_empty_message),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Row(Modifier.fillMaxWidth()) {
            Button(onClick = onImport, enabled = enabled) {
                Text(stringResource(R.string.bookshelf_import_epub))
            }
        }
    }
}

@Composable
private fun ChevronRightGlyph(color: Color, modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = color,
        modifier = modifier,
    )
}

private fun String.sanitizeExportFileName(): String =
    split(Regex("[\\\\/:*?\"<>|\\n\\r\\u0000-\\u001F]"))
        .joinToString("_")
        .trim()
        .ifBlank { "book" }
