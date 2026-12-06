package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.ui.HoshiMenuChoice
import moe.antimony.hoshi.ui.HoshiMenuGroup
import moe.antimony.hoshi.ui.HoshiMenuPopup
import moe.antimony.hoshi.ui.HoshiSubmenu
import moe.antimony.hoshi.features.sync.syncKey
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import androidx.compose.runtime.produceState
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.MenuDefaults
import androidx.compose.ui.window.PopupProperties
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Translate
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import moe.antimony.hoshi.ui.HoshiButton as Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Shapes
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import moe.antimony.hoshi.ui.HoshiSearchButton
import moe.antimony.hoshi.ui.HoshiSearchField
import moe.antimony.hoshi.ui.hoshiContentKeyboardOptions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookEpubFile
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.epub.BookReadingState
import moe.antimony.hoshi.features.reader.ReaderSettings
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
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.ui.replaceTextAndSelectStart
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun BookshelfView(
    pendingImportUri: Uri? = null,
    onPendingImportConsumed: () -> Unit = {},
    onOpenReader: (String, Boolean) -> Unit,
    refreshKey: Int = 0,
    layoutSpec: MainShellLayoutSpec,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContainer = LocalHoshiUiDependencies.current
    val syncSettings by appContainer.syncSettingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = SyncSettings(),
    )
    var driveAuthStatus by remember { mutableStateOf<DriveAuthStatus?>(null) }
    val readerSettings by appContainer.readerSettingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = ReaderSettings(),
    )
    val sasayakiSettings by appContainer.sasayakiSettingsRepository.settings.collectAsStateWithLifecycle(
        initialValue = moe.antimony.hoshi.features.sasayaki.SasayakiSettings(),
    )
    val booksViewModel: BookshelfViewModel = hiltViewModel()
    val uiState by booksViewModel.uiState.collectAsStateWithLifecycle()
    val profileState by appContainer.profileRepository.state.collectAsStateWithLifecycle()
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
    var bulkDeleteIds by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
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

    LaunchedEffect(refreshKey) {
        booksViewModel.onBookshelfVisible()
    }

    LaunchedEffect(syncSettings.enabled, syncSettings.provider, refreshKey) {
        driveAuthStatus = if (syncSettings.enabled) {
            appContainer.googleDriveAuth.status()
        } else {
            null
        }
    }

    LaunchedEffect(Unit) {
        booksViewModel.rebuildLookupQuery()
    }

    LaunchedEffect(pendingImportUri) {
        val uri = pendingImportUri ?: return@LaunchedEffect
        onPendingImportConsumed()
        booksViewModel.importBook(uri)
    }

    LaunchedEffect(uiState.openReaderBookId) {
        val bookId = uiState.openReaderBookId ?: return@LaunchedEffect
        onOpenReader(bookId, uiState.openReaderSkipSync)
        booksViewModel.consumeOpenReaderEvent()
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
            booksViewModel.importRemoteBook(
                entry = entry,
                syncStats = syncSettings.enabled && readerSettings.statisticsSyncEnabled,
                syncAudioBook = sasayakiSettings.enabled && sasayakiSettings.syncEnabled,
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
        syncSettings = syncSettings,
        driveAuthStatus = driveAuthStatus,
        onSyncBook = { entry, direction ->
            booksViewModel.syncBook(
                entry = entry,
                direction = direction,
                syncStats = readerSettings.statisticsSyncEnabled,
                statsSyncMode = readerSettings.statisticsSyncMode,
                syncAudioBook = sasayakiSettings.enabled && sasayakiSettings.syncEnabled,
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
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text(stringResource(R.string.bookshelf_delete_book_title_format, candidate.displayTitle)) },
            confirmButton = {
                Column(Modifier.fillMaxWidth()) {
                    if (syncSettings.enabled && syncSettings.provider == SyncProvider.Gdrive && candidate.metadata.id in uiState.canDeleteLocalBookIds) {
                        TextButton(
                            onClick = {
                                booksViewModel.deleteLocalBook(candidate)
                                deleteCandidate = null
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(stringResource(R.string.sync_delete_local))
                        }
                    }
                    TextButton(
                        onClick = {
                            booksViewModel.deleteBook(candidate)
                            deleteCandidate = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(stringResource(if (syncSettings.enabled && syncSettings.provider == SyncProvider.Gdrive) R.string.sync_delete_everywhere else R.string.action_delete))
                    }
                    TextButton(onClick = { deleteCandidate = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            },
        )
    }

    remoteDeleteCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { remoteDeleteCandidate = null },
            title = { Text(stringResource(R.string.bookshelf_delete_remote_book_title_format, candidate.title)) },
            text = { Text(stringResource(R.string.bookshelf_delete_remote_book_confirmation)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        booksViewModel.deleteRemoteBook(candidate)
                        remoteDeleteCandidate = null
                    },
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { remoteDeleteCandidate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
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

        AlertDialog(
            onDismissRequest = { renameCandidate = null },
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
            confirmButton = {
                TextButton(
                    onClick = {
                        booksViewModel.renameBook(candidate, renameTextState.text.toString())
                        renameCandidate = null
                    },
                ) {
                    Text(stringResource(R.string.action_ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { renameCandidate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    bulkDeleteIds?.let { ids ->
        val confirmedIds = uiState.selectedBookIds.intersect(ids.toSet())
        val driveSync = syncSettings.enabled && syncSettings.provider == SyncProvider.Gdrive
        val localIds = confirmedIds.intersect(uiState.canDeleteLocalBookIds)
        if (confirmedIds.isEmpty()) {
            if (uiState.hasLoadedBooks) LaunchedEffect(ids) { bulkDeleteIds = null }
            return@let
        }
        AlertDialog(
            onDismissRequest = { bulkDeleteIds = null },
            title = {
                Text(
                    pluralStringResource(
                        R.plurals.bookshelf_bulk_delete_title,
                        confirmedIds.size,
                        confirmedIds.size,
                    ),
                )
            },
            confirmButton = {
                Column(Modifier.fillMaxWidth()) {
                    if (driveSync && localIds.isNotEmpty()) {
                        TextButton(onClick = {
                            booksViewModel.deleteSelectedLocalBooks(localIds)
                            bulkDeleteIds = null
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (localIds.size == confirmedIds.size) stringResource(R.string.sync_delete_local)
                                else pluralStringResource(R.plurals.bookshelf_bulk_delete_local, localIds.size, localIds.size))
                        }
                    }
                    TextButton(
                        onClick = {
                            booksViewModel.deleteSelectedBooks(confirmedIds)
                            bulkDeleteIds = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Text(stringResource(if (driveSync) R.string.sync_delete_everywhere else R.string.action_delete))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { bulkDeleteIds = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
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

internal suspend fun presentShelfCreationMoveSuccess(
    message: String,
    showSnackbar: suspend (String) -> Unit,
    consumeSuccess: () -> Unit,
) {
    showSnackbar(message)
    consumeSuccess()
}

@Composable
internal fun HoshiMainShell(
    selectedTab: MainTab,
    onSelectedTabChange: (MainTab) -> Unit,
    visibleTabs: List<MainTab> = MainTab.entries,
    modifier: Modifier = Modifier,
    content: @Composable (Modifier, MainShellLayoutSpec) -> Unit,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val layoutSpec = MainShellLayoutSpec.forWidthDp(maxWidth.value.toInt())
        if (layoutSpec.navigationLayout == MainShellNavigationLayout.BottomBar) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = hoshiSurfaces.page,
                contentColor = MaterialTheme.colorScheme.onBackground,
                contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
                bottomBar = {
                    HoshiCompactBottomNavigation(
                        selectedTab = selectedTab,
                        onSelectedTabChange = onSelectedTabChange,
                        visibleTabs = visibleTabs,
                        layoutSpec = layoutSpec,
                    )
                },
            ) { innerPadding ->
                Box(Modifier.fillMaxSize()) {
                    content(
                        Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding),
                        layoutSpec,
                    )
                }
            }
        } else {
            NavigationSuiteScaffold(
                modifier = Modifier.fillMaxSize(),
                layoutType = layoutSpec.toNavigationSuiteType(),
                navigationSuiteColors = androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults.colors(
                    navigationBarContainerColor = hoshiSurfaces.navigation,
                    navigationRailContainerColor = hoshiSurfaces.navigation,
                    navigationDrawerContainerColor = hoshiSurfaces.navigation,
                ),
                navigationSuiteItems = {
                    visibleTabs.forEach { tab ->
                        item(
                            selected = tab == selectedTab,
                            onClick = { onSelectedTabChange(tab) },
                            icon = { BottomTabGlyph(tab, Modifier.size(24.dp)) },
                            label = { Text(stringResource(tab.labelRes)) },
                        )
                    }
                },
                containerColor = hoshiSurfaces.page,
                contentColor = MaterialTheme.colorScheme.onBackground,
            ) {
                content(
                    Modifier.fillMaxSize(),
                    layoutSpec,
                )
            }
        }
    }
}

internal const val CompactNavigationBarTag = "compact-navigation-bar"

@Composable
private fun HoshiCompactBottomNavigation(
    selectedTab: MainTab,
    onSelectedTabChange: (MainTab) -> Unit,
    visibleTabs: List<MainTab>,
    layoutSpec: MainShellLayoutSpec,
) {
    val containerColor = hoshiSurfaces.navigation
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(CompactNavigationBarTag),
        color = containerColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column {
            Spacer(Modifier.height(4.dp))
            NavigationBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(layoutSpec.compactNavigationHeightDp.dp),
                containerColor = containerColor,
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
            ) {
                visibleTabs.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selectedTab,
                        onClick = { onSelectedTabChange(tab) },
                        icon = { BottomTabGlyph(tab, Modifier.size(24.dp)) },
                        label = {
                            Text(
                                text = stringResource(tab.labelRes),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                    )
                }
            }
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
            )
        }
    }
}

private fun MainShellLayoutSpec.toNavigationSuiteType(): NavigationSuiteType =
    when (navigationLayout) {
        MainShellNavigationLayout.BottomBar -> NavigationSuiteType.NavigationBar
        MainShellNavigationLayout.NavigationRail -> NavigationSuiteType.NavigationRail
    }

@Composable
private fun MainShellTextStyle.toTextStyle(): TextStyle =
    when (this) {
        MainShellTextStyle.BodyLarge -> MaterialTheme.typography.bodyLarge
        MainShellTextStyle.TitleMedium -> MaterialTheme.typography.titleMedium
        MainShellTextStyle.BodyMedium -> MaterialTheme.typography.bodyMedium
    }

private fun MainShellFontWeight.toFontWeight(): FontWeight =
    when (this) {
        MainShellFontWeight.Normal -> FontWeight.Normal
        MainShellFontWeight.Medium -> FontWeight.Medium
        MainShellFontWeight.SemiBold -> FontWeight.SemiBold
    }

private fun MainShellTextOverflow.toTextOverflow(): TextOverflow =
    when (this) {
        MainShellTextOverflow.Clip -> TextOverflow.Clip
        MainShellTextOverflow.Ellipsis -> TextOverflow.Ellipsis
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
            layoutSpec = layoutSpec,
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
                    layoutSpec = layoutSpec,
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun BooksTab(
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
    syncSettings: SyncSettings,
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
    var expandedMenu by rememberSaveable { mutableStateOf<BookshelfFabMenu?>(null) }
    var assigningSeriesBookIds by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    var showViewSettings by rememberSaveable { mutableStateOf(false) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val atHome = openSectionKey == null
    val searchVisible = atHome && searchActive
    val showSearchEntry = atHome && !searchActive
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
    val searchGridState = rememberLazyGridState()

    fun openSearch() {
        expandedMenu = null
        query.clearText()
        searchGridState.requestScrollToItem(0)
        searchActive = true
    }

    fun closeSearch() {
        expandedMenu = null
        searchActive = false
        keyboard?.hide()
        focusManager.clearFocus()
        query.clearText()
    }

    fun openShelf(key: String) {
        focusManager.clearFocus()
        if (searchActive) keyboard?.hide()
        openSectionKey = key
    }
    val openedSectionHasBooks = openedSection?.books?.isNotEmpty()
    LaunchedEffect(openSectionKey, openedSectionHasBooks, state.hasLoadedBooks) {
        if (!state.hasLoadedBooks || atHome) return@LaunchedEffect
        if (openedSectionHasBooks == null || (openedSectionHadBooks && !openedSectionHasBooks)) {
            expandedMenu = null
            openSectionKey = null
        } else if (openedSectionHasBooks) {
            openedSectionHadBooks = true
        }
    }
    BackHandler(enabled = searchVisible || state.isSelecting || openedSection != null || expandedMenu != null) {
        when {
            state.isMarkingBooks -> Unit
            expandedMenu != null -> expandedMenu = null
            searchVisible -> closeSearch()
            openedSection != null -> openSectionKey = null
            else -> onClearSelection()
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

    MaterialExpressiveTheme(
        colorScheme = MaterialTheme.colorScheme,
        motionScheme = if (LocalHoshiEInkMode.current) BookshelfInkMotion else MotionScheme.expressive(),
        shapes = bookshelfHomeShapes,
        typography = MaterialTheme.typography,
    ) {
        LaunchedEffect(query, searchGridState) {
            snapshotFlow { query.text.toString().trim() }.drop(1).collect { searchGridState.requestScrollToItem(0) }
        }
        val libraryContent: @Composable (PaddingValues, Boolean, LazyGridState) -> Unit = { innerPadding, searching, gridState ->
            val detail = if (searching) null else openedSection
            var shelfMenu by remember { mutableStateOf<BookshelfHomeShelfMenu?>(null) }
            LaunchedEffect(home.shelves) {
                if (home.shelves.none { it.section.layoutKey == shelfMenu?.key }) shelfMenu = null
            }
            var dragging by remember { mutableStateOf(false) }
            var heldBookId by remember(detail?.layoutKey, state.homeLayout) { mutableStateOf<String?>(null) }
            BoxWithConstraints(Modifier.fillMaxSize().padding(innerPadding)) {
                val searchImePadding = if (searchVisible) Modifier.imePadding() else Modifier
                val searchKeyboardVisible = searchVisible && WindowInsets.isImeVisible
                val contentWidthDp = layoutSpec.constrainedContentWidthDp(maxWidth.value.toInt())
                val bookContentAlignment = if (layoutSpec.navigationLayout == MainShellNavigationLayout.NavigationRail) {
                    Alignment.TopStart
                } else {
                    Alignment.TopCenter
                }
                val contentModifier = Modifier
                    .align(bookContentAlignment)
                    .widthIn(max = layoutSpec.contentMaxWidthDp.dp)
                    .fillMaxWidth()
                when {
                    state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    !state.hasLoadedBooks -> Unit
                    emptyLibrary && !searching -> EmptyBooksView(
                        enabled = !fileTaskBlocked,
                        onImport = { onImportFiles(null) },
                        modifier = contentModifier
                            .align(Alignment.Center)
                            .padding(horizontal = layoutSpec.pageHorizontalPaddingDp.dp),
                    )
                    else -> {
                        val searchResults = remember(searching, home.shelves, home.series, state.bookEntries, shelfNamesByBook, term) {
                            if (searching) home.searchResults(state.bookEntries, shelfNamesByBook, term) else null
                        }
                        val visibleRemoteBooks = remember(state.remoteBookEntries, term) {
                            if (searching) state.remoteBookEntries.filter { it.title.contains(term, ignoreCase = true) } else state.remoteBookEntries
                        }
                        val visibleShelfCards = searchResults?.shelfMatches ?: home.shelves
                        val pullRefreshState = rememberPullToRefreshState()
                        val pullRefreshEnabled = detail == null && !searchVisible && shouldEnableBookshelfPullRefresh(
                            syncSettings = syncSettings,
                            authStatus = driveAuthStatus,
                            hasLoadedBooks = state.hasLoadedBooks,
                            isSelecting = state.isSelecting,
                            fileTaskBlocked = fileTaskBlocked,
                        )
                        val spineGestures = remember(gridState, detail?.layoutKey) { BookshelfSpineGestures() }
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
                        ) { card, _, longPress, lifted, _ ->
                            val shelfKey = card.section.layoutKey
                            val menu = shelfMenu?.takeIf { !lifted && it.key == shelfKey }
                            BookshelfHomeShelfCard(
                                shelf = card.shelf,
                                bookCount = card.section.books.size,
                                coverHeight = coverHeight,
                                enabled = !fileTaskBlocked,
                                lifted = lifted,
                                canReorder = canReorderShelves,
                                longPress = longPress,
                                menu = menu,
                                onOpen = {
                                    shelfMenu = null
                                    openShelf(shelfKey)
                                },
                                onShowMenu = if (state.isSelecting) null else ({ shelfMenu = BookshelfHomeShelfMenu(shelfKey) }),
                                onDismissMenu = { if (shelfMenu?.key == shelfKey) shelfMenu = null },
                                onRename = { onRenameShelf(card.shelf) },
                                onDelete = { onDeleteShelf(card.shelf) },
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
                                layoutSpec = layoutSpec,
                                listLayout = listLayout,
                                isSelecting = state.isSelecting,
                                isSelected = id in state.selectedBookIds,
                                enabled = !fileTaskBlocked && !lifted,
                                onOpen = { onOpenBook(entry) },
                                onToggleSelected = { onToggleSelectedBook(entry) },
                                onLongPress = showMenu,
                                bookModifier = modifier,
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
                            homeSectionHeader(section, layoutSpec, expanded, enabled = !fileTaskBlocked) {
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

                        Box(contentModifier.fillMaxHeight().then(searchImePadding)) {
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
                                    top = if (spineGrid != null) 16.dp + spineGrid.bookHeight * 0.08f else 8.dp,
                                    bottom = if (searchKeyboardVisible) 20.dp else 104.dp,
                                ),
                                horizontalArrangement = if (spineGrid != null) Arrangement.Start else Arrangement.spacedBy(layoutSpec.bookGridSpacingDp.dp),
                                verticalArrangement = Arrangement.spacedBy(layoutSpec.bookGridVerticalSpacingDp.dp +
                                    (spineGrid?.let { it.bookHeight * 0.08f + ShelfFoot } ?: 0.dp)),
                            ) { reorder ->
                                if (showSearchEntry) {
                                    item(key = "library-search", span = { GridItemSpan(maxLineSpan) }) {
                                        HoshiSearchButton(
                                            placeholder = stringResource(R.string.bookshelf_home_search),
                                            onOpen = {
                                                gridState.requestScrollToItem(0)
                                                openSearch()
                                            },
                                            enabled = !fileTaskBlocked,
                                        )
                                    }
                                }
                                if (detail == null && !searching) {
                                    home.reading?.let { expandableBookSection(it) }
                                }
                                if (detail == null && visibleShelfCards.isNotEmpty()) {
                                    item(key = "header:custom-shelves", span = { GridItemSpan(maxLineSpan) }) {
                                        BookshelfSectionHeader(
                                            title = stringResource(R.string.bookshelf_shelves),
                                            count = visibleShelfCards.size,
                                            layoutSpec = layoutSpec,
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
                                        fileTaskBlocked = fileTaskBlocked,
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
                                            layoutSpec = layoutSpec,
                                            allowShelfMenu = !state.isSelecting,
                                            onOpen = { openShelf(section.layoutKey) },
                                            onRename = { state.shelves.find { it.name == section.shelfName }?.let(onRenameShelf) },
                                            onDelete = { state.shelves.find { it.name == section.shelfName }?.let(onDeleteShelf) },
                                        )
                                    }
                                    bookItems(section)
                                }
                                val booksSection = if (searching) null else detail ?: home.unshelved
                                if (booksSection != null && booksSection.books.isNotEmpty()) {
                                    if (detail == null) {
                                        homeSectionHeader(booksSection, layoutSpec)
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
                if (!state.isSelecting && !fileTaskBlocked && !dragging) {
                    BookshelfHomeControls(
                        expandedMenu = expandedMenu,
                        onMenuChange = { expandedMenu = it },
                        hasLoadedBooks = state.hasLoadedBooks,
                        onView = { showViewSettings = true },
                        onSelect = onStartSelecting,
                        onResetOrder = openedShelf?.shelf?.takeIf { it.bookOrder?.value != null && it !in state.pendingBookOrders }?.let { shelf ->
                            { resetOrderShelf = shelf }
                        },
                        onImportFiles = { onImportFiles(openedSection?.shelfName) },
                        onImportFolder = { onImportFolder(openedSection?.shelfName) },
                        onCreateShelf = onCreateShelf.takeIf { openedSection == null },
                    )
                }
                if (state.isSelecting && !fileTaskBlocked) {
                    BookshelfSelectionControls(
                        state = state,
                        canMoveTo = { name -> state.selectedBookIds.any { shelfNamesByBook[it] != name } },
                        onFinish = onClearSelection,
                        onMove = onMoveSelectedBooks,
                        onSetSeries = { assigningSeriesBookIds = ArrayList(state.selectedBookIds) },
                        onCreateShelf = onCreateShelfForSelectedBooks,
                        onMark = onMarkSelectedBooks,
                        onDelete = onDeleteSelectedBooks,
                    )
                }
                SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).then(searchImePadding).padding(
                    start = 16.dp, end = 16.dp, bottom = if (searchKeyboardVisible) 16.dp else 96.dp,
                ))
                val progressMessage = state.blockingProgressMessage?.asString()
                    ?: if (state.isMarkingBooks) stringResource(R.string.bookshelf_marking_books) else null
                progressMessage?.let { message ->
                    HoshiBlockingProgressOverlay(message = message, modifier = Modifier.fillMaxSize())
                }
            }
        }

        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = hoshiSurfaces.page,
            contentColor = MaterialTheme.colorScheme.onBackground,
            contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
            topBar = {
                Column {
                    if (!searchVisible) {
                        BookshelfTopBar(
                            shelf = openedSection, selecting = state.isSelecting, selectedIds = state.selectedBookIds,
                            enabled = !fileTaskBlocked, onBack = { openSectionKey = null }, onSetSelected = onSetShelfBooksSelected,
                        )
                    }
                    if (searchVisible) {
                        val focus = remember { FocusRequester() }
                        HoshiSearchField(
                            state = query,
                            contentLanguageProfile = contentLanguageProfile,
                            placeholder = stringResource(R.string.bookshelf_home_search),
                            onSubmit = { keyboard?.hide() },
                            onClear = query::clearText,
                            onClose = ::closeSearch,
                            enabled = !fileTaskBlocked,
                            modifier = Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets)
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            inputModifier = Modifier.focusRequester(focus),
                        )
                        LaunchedEffect(Unit) {
                            focus.requestFocus()
                            keyboard?.show()
                        }
                    } else if (showSearchEntry && (state.isLoading || !state.hasLoadedBooks || emptyLibrary)) {
                        HoshiSearchButton(
                            placeholder = stringResource(R.string.bookshelf_home_search),
                            enabled = !fileTaskBlocked,
                            onOpen = ::openSearch,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                }
            },
        ) { innerPadding ->
            if (searchVisible) {
                libraryContent(innerPadding, term.isNotEmpty(), searchGridState)
            } else if (atHome) {
                libraryContent(innerPadding, false, homeGridState)
            } else key(openSectionKey) {
                libraryContent(innerPadding, false, rememberLazyGridState())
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
                confirmLabel = R.string.bookshelf_remove_series,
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
            AlertDialog(
                onDismissRequest = { resetOrderShelf = null },
                title = { Text(stringResource(R.string.bookshelf_order_reset)) },
                text = { Text(stringResource(R.string.bookshelf_order_reset_message)) },
                confirmButton = { TextButton(onClick = {
                    resetOrderShelf = null
                    onSetShelfBookOrder(shelf, null)
                }) { Text(stringResource(R.string.action_confirm)) } },
                dismissButton = { TextButton(onClick = { resetOrderShelf = null }) { Text(stringResource(R.string.action_cancel)) } },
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
    layoutSpec: MainShellLayoutSpec,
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
            layoutSpec = layoutSpec,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BookshelfTopBar(
    shelf: BookshelfSectionModel?,
    selecting: Boolean,
    selectedIds: Set<String>,
    enabled: Boolean,
    onBack: () -> Unit,
    onSetSelected: (List<BookEntry>, Boolean) -> Unit,
) {
    CenterAlignedTopAppBar(
        title = {
            val title = if (selecting) stringResource(R.string.bookshelf_selected_count_format, selectedIds.size)
                else shelf?.title ?: stringResource(R.string.main_tab_books)
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            if (shelf != null) IconButton(onClick = onBack, enabled = enabled) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
            }
        },
        actions = {
            if (shelf != null) {
                if (selecting) {
                    val books = shelf.books
                    val allSelected = books.isNotEmpty() && books.all { it.metadata.id in selectedIds }
                    TextButton(onClick = { onSetSelected(books, !allSelected) }, enabled = enabled && books.isNotEmpty()) {
                        Text(stringResource(if (allSelected) R.string.bookshelf_deselect_all else R.string.bookshelf_select_all))
                    }
                } else {
                    // Balance the back button so even an ellipsized shelf name stays centered.
                    Spacer(Modifier.width(48.dp))
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = hoshiSurfaces.page),
    )
}

@Composable
internal fun BookshelfSectionHeader(
    title: String,
    count: Int,
    layoutSpec: MainShellLayoutSpec,
    showChevron: Boolean,
    isExpanded: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val textLayout = bookshelfHeaderTextLayout()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics { heading() }
            .padding(vertical = layoutSpec.shelfHeaderVerticalPaddingDp.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = if (textLayout.titleUsesRemainingWidth) Modifier.weight(1f, fill = false) else Modifier,
            style = layoutSpec.shelfTitleTextStyle.toTextStyle(),
            fontSize = 18.sp,
            fontWeight = layoutSpec.shelfTitleFontWeight.toFontWeight(),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = textLayout.titleMaxLines,
            overflow = textLayout.titleOverflow.toTextOverflow(),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = count.toString(),
            style = layoutSpec.shelfCountTextStyle.toTextStyle(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = textLayout.countMaxLines,
            softWrap = textLayout.countSoftWrap,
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
    layoutSpec: MainShellLayoutSpec,
    listLayout: Boolean,
    isSelecting: Boolean,
    isSelected: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onToggleSelected: () -> Unit,
    onLongPress: (() -> Unit)?,
    bookModifier: Modifier = Modifier,
) {
    BookshelfBookCell(
        listLayout = listLayout,
        progress = progress,
        selected = if (isSelecting) isSelected else null,
        modifier = if (isSelecting) {
            Modifier.toggleable(value = isSelected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggleSelected() })
        } else {
            bookModifier.combinedClickable(enabled = enabled, onClick = onOpen, onLongClick = onLongPress)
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
                layoutSpec = layoutSpec,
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
                LinearProgressIndicator(progress = { value.toFloat() }, modifier = Modifier.fillMaxWidth())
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
    layoutSpec: MainShellLayoutSpec,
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
                layoutSpec = layoutSpec,
                color = if (enabled) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            downloadProgress?.let { value ->
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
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
    layoutSpec: MainShellLayoutSpec,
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
        style = layoutSpec.bookTitleTextStyle.toTextStyle().bookshelfItemTitle(),
        fontWeight = layoutSpec.bookTitleFontWeight.toFontWeight(),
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
    syncSettings: SyncSettings,
    onSyncBook: (BookEntry, SyncDirection?) -> Unit,
    onDownloadBook: (BookEntry) -> Unit,
    preview: FocusedBookPreview? = null,
) {
    var submenu by remember(entry.metadata.id, expanded, hideMove) { mutableStateOf<BookSubmenu?>(null) }
    fun dismiss() {
        submenu = null
        onDismiss()
    }
    val menu: @Composable () -> Unit = {
        val organizationCount = if (hideMove) 4 else 5
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(BookMenuShadowGutter),
            verticalArrangement = Arrangement.spacedBy(MenuDefaults.GroupSpacing),
        ) {
            HoshiMenuGroup(index = 0, count = 3) {
                if (!hideMove) {
                    HoshiSubmenu(
                        stringResource(R.string.bookshelf_move), Icons.Rounded.FolderOpen, submenu == BookSubmenu.Move,
                        index = 0, count = organizationCount,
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
                    index = organizationCount - 4, count = organizationCount,
                    onExpandedChange = { submenu = if (it) BookSubmenu.Profile else null },
                ) {
                    ProfileDestinationItems(entry, profileState) { id -> onSetBookProfile(entry, id); dismiss() }
                }
                HoshiSubmenu(
                    stringResource(R.string.bookshelf_mark), Icons.Rounded.TaskAlt, submenu == BookSubmenu.Mark,
                    index = organizationCount - 3, count = organizationCount,
                    vibrant = true,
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
                BookActionItem(R.string.bookshelf_series_edit, Icons.Rounded.CollectionsBookmark, index = organizationCount - 2, count = organizationCount) { onEditSeries(entry); onDismiss() }
                BookActionItem(R.string.action_rename, Icons.Rounded.Edit, index = organizationCount - 1, count = organizationCount) { onRenameCandidate(entry); onDismiss() }
            }
            val showSync = syncSettings.enabled && syncSettings.provider == SyncProvider.Ttu
            val showDownload = syncSettings.enabled && syncSettings.provider == SyncProvider.Gdrive &&
                entry.metadata.epub == null && !entry.metadata.epubRemoved
            val transferCount = if (showSync || showDownload) 2 else 1
            HoshiMenuGroup(index = 1, count = 3) {
                if (showSync && syncSettings.mode == SyncMode.Manual) {
                    HoshiSubmenu(
                        stringResource(R.string.bookshelf_sync), Icons.Rounded.Sync, submenu == BookSubmenu.Sync,
                        index = 0, count = transferCount,
                        vibrant = true,
                        onExpandedChange = { submenu = if (it) BookSubmenu.Sync else null },
                    ) {
                        BookActionItem(R.string.action_import, Icons.Rounded.CloudDownload, index = 0, count = 2) {
                            onSyncBook(entry, SyncDirection.ImportFromTtu)
                            dismiss()
                        }
                        BookActionItem(R.string.action_export, Icons.Rounded.Share, index = 1, count = 2) {
                            onSyncBook(entry, SyncDirection.ExportToTtu)
                            dismiss()
                        }
                    }
                } else if (showSync) {
                    BookActionItem(R.string.bookshelf_sync, Icons.Rounded.Sync, index = 0, count = transferCount) {
                        onSyncBook(entry, null)
                        dismiss()
                    }
                } else if (showDownload) {
                    BookActionItem(R.string.action_download, Icons.Rounded.CloudDownload, index = 0, count = transferCount) {
                        onDownloadBook(entry)
                        dismiss()
                    }
                }
                BookActionItem(R.string.action_export, Icons.Rounded.Share, index = transferCount - 1, count = transferCount,
                    enabled = entry.metadata.epub != null) {
                    onExportCandidate(entry)
                    dismiss()
                }
            }
            HoshiMenuGroup(index = 2, count = 3) {
                BookActionItem(R.string.action_delete, Icons.Rounded.Delete, contentColor = MaterialTheme.colorScheme.error) {
                    onDeleteCandidate(entry)
                    dismiss()
                }
            }
        }
    }
    if (preview != null) {
        BookFocusPopup(preview, expanded, focusable, onDismiss, menu)
    } else {
        HoshiMenuPopup(expanded, onDismissRequest = onDismiss, properties = PopupProperties(focusable = focusable)) { menu() }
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

private data class ShelfManagementMenu(val shelfName: String, val held: Boolean = false)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun SettingsTab(
    onDestination: (SettingsDestination) -> Unit,
    layoutSpec: MainShellLayoutSpec,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = hoshiSurfaces.page,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.main_tab_settings),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = hoshiSurfaces.page,
                    scrolledContainerColor = hoshiSurfaces.page,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            LazyColumn(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = layoutSpec.contentMaxWidthDp.dp)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(
                    start = layoutSpec.pageHorizontalPaddingDp.dp,
                    end = layoutSpec.pageHorizontalPaddingDp.dp,
                    top = 16.dp,
                    bottom = 24.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                settingsGroups().forEach { group ->
                    item {
                        SettingsGroupCard(rows = group, onDestination = onDestination)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    rows: List<SettingsRowModel>,
    onDestination: (SettingsDestination) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = hoshiSurfaces.group,
        border = hoshiContainerBorder(),
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            rows.forEachIndexed { index, row ->
                SettingsRow(row = row, onClick = { onDestination(row.destination) })
                if (index != rows.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(row: SettingsRowModel, onClick: () -> Unit) {
    val tint = if (row.destination == SettingsDestination.ReportIssue) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    ListItem(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = {
            SettingsGlyph(row.destination, tint, Modifier.size(24.dp))
        },
        headlineContent = {
            Text(
                text = stringResource(row.labelRes),
                style = MaterialTheme.typography.bodyLarge,
                color = tint,
            )
        },
        trailingContent = {
            ChevronRightGlyph(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
    )
}

@Composable
private fun EmptyBooksView(
    onImport: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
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
private fun BottomTabGlyph(tab: MainTab, modifier: Modifier = Modifier) {
    val icon = when (tab) {
        MainTab.Books -> Icons.AutoMirrored.Rounded.MenuBook
        MainTab.Dictionary -> Icons.Rounded.Translate
        MainTab.Statistics -> Icons.AutoMirrored.Rounded.ShowChart
        MainTab.Settings -> Icons.Rounded.Settings
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = LocalContentColor.current,
        modifier = modifier,
    )
}

@Composable
private fun SettingsGlyph(destination: SettingsDestination, color: Color, modifier: Modifier = Modifier) {
    val icon = when (destination) {
        SettingsDestination.Dictionaries -> Icons.AutoMirrored.Rounded.MenuBook
        SettingsDestination.Anki -> Icons.Rounded.Inventory2
        SettingsDestination.Profiles -> Icons.Rounded.Person
        SettingsDestination.Display -> Icons.Rounded.Palette
        SettingsDestination.Appearance -> Icons.Rounded.FormatSize
        SettingsDestination.Behavior -> Icons.Rounded.Keyboard
        SettingsDestination.Advanced -> Icons.Rounded.Settings
        SettingsDestination.ReportIssue -> Icons.Rounded.ReportProblem
        SettingsDestination.Diagnostics -> Icons.Rounded.BugReport
        SettingsDestination.About -> Icons.Rounded.Info
    }
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = color,
        modifier = modifier,
    )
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
