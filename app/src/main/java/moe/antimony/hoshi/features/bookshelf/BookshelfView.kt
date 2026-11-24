package moe.antimony.hoshi.features.bookshelf

import moe.antimony.hoshi.features.sync.syncKey
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.Add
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
import moe.antimony.hoshi.ui.HoshiDropdownMenu as DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SearchBarValue
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.text.input.clearText
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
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
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.BookEntry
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
    var contextMenuTarget by remember { mutableStateOf<BookContextMenuTarget?>(null) }
    var remoteContextMenuTarget by remember { mutableStateOf<RemoteBookContextMenuTarget?>(null) }
    var deleteCandidate by remember { mutableStateOf<BookEntry?>(null) }
    var remoteDeleteCandidate by remember { mutableStateOf<RemoteBookEntry?>(null) }
    var exportCandidate by remember { mutableStateOf<BookEntry?>(null) }
    var markReadCandidate by remember { mutableStateOf<BookEntry?>(null) }
    var markUnreadCandidate by remember { mutableStateOf<BookEntry?>(null) }
    var renameCandidate by remember { mutableStateOf<BookEntry?>(null) }
    val folderScanner = remember(context) { SafImportDirectoryScanner(context.contentResolver) }
    val renameTextState = rememberTextFieldState()
    val renameScrollState = rememberScrollState()
    var showBulkDeleteConfirmation by remember { mutableStateOf(false) }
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
        onApplyView = booksViewModel::applyViewSettings,
        onStartSelecting = booksViewModel::startSelecting,
        onClearSelection = booksViewModel::clearSelection,
        onToggleSelectedBook = booksViewModel::toggleSelectedBook,
        onSetShelfBooksSelected = booksViewModel::setShelfBooksSelected,
        onMarkSelectedBooks = booksViewModel::markSelectedBooks,
        onShelfExpandedChange = booksViewModel::setShelfExpanded,
        onMoveSelectedBooks = booksViewModel::moveSelectedBooks,
        onCreateShelfForSelectedBooks = {
            booksViewModel.beginShelfCreationMoveForSelectedBooks()
        },
        onDeleteSelectedBooks = { showBulkDeleteConfirmation = true },
        onCreateShelf = { showCreateShelf = true },
        onRenameShelf = { renameShelfCandidate = it },
        onDeleteShelf = { deleteShelfCandidate = it },
        onReorderShelves = booksViewModel::reorderShelves,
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
        onMarkReadCandidate = { markReadCandidate = it },
        onMarkUnreadCandidate = { markUnreadCandidate = it },
        onRenameCandidate = {
            renameCandidate = it
            renameTextState.replaceTextAndSelectStart(it.displayTitle)
        },
        onMoveBook = booksViewModel::moveBook,
        onCreateShelfForBook = { entry ->
            contextMenuTarget = null
            booksViewModel.beginShelfCreationMoveForBook(entry)
        },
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

    markReadCandidate?.let { candidate ->
        AlertDialog(
            onDismissRequest = { markReadCandidate = null },
            title = { Text(stringResource(R.string.bookshelf_mark_read_title_format, candidate.displayTitle)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        booksViewModel.markRead(candidate)
                        markReadCandidate = null
                    },
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { markReadCandidate = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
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
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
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

    if (showBulkDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirmation = false },
            title = {
                Text(
                    pluralStringResource(
                        R.plurals.bookshelf_bulk_delete_title,
                        uiState.selectedBookIds.size,
                        uiState.selectedBookIds.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        booksViewModel.deleteSelectedBooks()
                        showBulkDeleteConfirmation = false
                    },
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirmation = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    if (showCreateShelf) {
        BookshelfShelfNameDialog(
            shelves = uiState.shelves,
            shelf = null,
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
            onSave = { name ->
                if (name != shelf.name.syncKey()) booksViewModel.renameShelf(shelf.name, name)
                renameShelfCandidate = null
            },
            onDismiss = { renameShelfCandidate = null },
        )
    }
    deleteShelfCandidate?.let { shelf ->
        BookshelfDeleteShelfDialog(
            shelf = shelf,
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
                            .padding(innerPadding),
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
        MainShellTextStyle.TitleLarge -> MaterialTheme.typography.titleLarge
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
    hideCollapsedShelfThumbnails: Boolean,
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
            isCollapsible = presentation.isCollapsible,
            isExpanded = presentation.isExpanded,
            enabled = presentation.allowsHitTesting && !fileTaskBlocked,
            onToggle = {
                onShelfExpandedChange(GoogleDriveSectionCollapseKey, !presentation.isExpanded)
            },
            modifier = Modifier.alpha(presentation.alpha),
        )
    }
    if (presentation.isExpanded) {
        items(
            items = remoteBookEntries,
            key = { "google-drive:${it.id}" },
            span = { GridItemSpan(itemSpan) },
            contentType = { "remoteBook" },
        ) { entry ->
            Box {
                RemoteBookGridCell(
                    entry = entry,
                    progress = remoteProgressById[entry.id] ?: 0.0,
                    downloadProgress = remoteImportProgressById[entry.id],
                    coverSource = remoteCoverSourcesById[entry.id],
                    coverMode = coverMode,
                    layoutSpec = layoutSpec,
                    listLayout = listLayout,
                    enabled = presentation.allowsHitTesting && !fileTaskBlocked && entry.id !in remoteBusyBookIds,
                    onImport = { onImportRemoteBook(entry) },
                    onOpenContextMenu = { onRemoteContextMenuTargetChange(remoteBookContextMenuTarget(entry)) },
                    modifier = Modifier.alpha(presentation.alpha),
                )
                RemoteBookContextMenu(
                    entry = entry,
                    expanded = isRemoteBookContextMenuExpanded(remoteContextMenuTarget, entry),
                    onDismiss = { onRemoteContextMenuTargetChange(null) },
                    onDeleteCandidate = onDeleteRemoteCandidate,
                )
            }
        }
    } else if (!hideCollapsedShelfThumbnails) {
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
    layoutSpec: MainShellLayoutSpec,
    state: BookshelfUiState,
    onApplyView: (BookshelfSettings, BookshelfSettings) -> Unit,
    onStartSelecting: (BookEntry?) -> Unit,
    onClearSelection: () -> Unit,
    onToggleSelectedBook: (BookEntry) -> Unit,
    onSetShelfBooksSelected: (List<BookEntry>, Boolean) -> Unit,
    onMarkSelectedBooks: (BookshelfMarkAction) -> Unit,
    onShelfExpandedChange: (String, Boolean) -> Unit,
    onMoveSelectedBooks: (String?) -> Unit,
    onCreateShelfForSelectedBooks: () -> Unit,
    onDeleteSelectedBooks: () -> Unit,
    onCreateShelf: () -> Unit,
    onRenameShelf: (BookShelf) -> Unit,
    onDeleteShelf: (BookShelf) -> Unit,
    onReorderShelves: (List<String>, List<String>) -> Unit,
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
    val home = remember(state.shelves, state.sections, state.bookEntries, state.bookProgressById, state.pendingShelfOrder, state.showCompleted) {
        bookshelfHomeContent(
            shelves = state.shelves,
            sections = state.sections,
            books = state.bookEntries,
            progressById = state.bookProgressById,
            pendingOrder = state.pendingShelfOrder,
            showCompleted = state.showCompleted,
        )
    }
    var openSectionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var searchResultShelfKey by rememberSaveable { mutableStateOf<String?>(null) }
    val query = rememberTextFieldState()
    var expandedMenu by rememberSaveable { mutableStateOf<BookshelfFabMenu?>(null) }
    var editingView by rememberSaveable { mutableStateOf<BookshelfSettings?>(null) }
    val scope = rememberCoroutineScope()
    val activeShelfKey = searchResultShelfKey ?: openSectionKey
    val openedSection = activeShelfKey?.let { key -> home.shelves.firstOrNull { it.section.layoutKey == key }?.section }
    val fileTaskBlocked = state.blockingProgressMessage != null || state.isMarkingBooks
    val homeGridState = rememberLazyGridState()
    val searchGridState = rememberLazyGridState()
    val shelfStates = rememberSaveableStateHolder()

    fun setSearchOrigin(shelfKey: String?) {
        if (openSectionKey != shelfKey) openSectionKey?.let(shelfStates::removeState)
        openSectionKey = shelfKey
        searchResultShelfKey = null
    }

    fun leaveShelf() {
        if (activeShelfKey != null && (searchResultShelfKey == null || activeShelfKey != openSectionKey)) {
            shelfStates.removeState(activeShelfKey)
        }
        if (searchResultShelfKey != null) searchResultShelfKey = null else openSectionKey = null
    }
    LaunchedEffect(activeShelfKey, openedSection, state.hasLoadedBooks) {
        if (state.hasLoadedBooks && activeShelfKey != null && openedSection == null) {
            leaveShelf()
        }
    }
    BackHandler(enabled = state.isSelecting || openedSection != null || expandedMenu != null) {
        when {
            state.isMarkingBooks -> Unit
            expandedMenu != null -> expandedMenu = null
            openedSection != null -> leaveShelf()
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
        // Search opens from the FAB menu, so there is no collapsed search field to expand from.
        val searchState = rememberSearchBarState(
            animationSpecForExpand = snap(),
            animationSpecForCollapse = snap(),
        )
        LaunchedEffect(query, searchGridState) {
            snapshotFlow { query.text.toString().trim() }.drop(1).collect { searchGridState.scrollToItem(0) }
        }
        fun startSelecting(entry: BookEntry?) {
            expandedMenu = null
            if (searchState.currentValue == SearchBarValue.Expanded) {
                val selectionShelf = if (searchResultShelfKey == null && entry != null) {
                    home.shelves.firstOrNull { it.shelf.name == shelfNamesByBook[entry.metadata.id] }?.section?.layoutKey
                } else activeShelfKey
                setSearchOrigin(selectionShelf)
                scope.launch { searchState.animateToCollapsed() }
            }
            onStartSelecting(entry)
        }
        val canShowSearch = !state.isSelecting && searchResultShelfKey == null
        val searchVisible = canShowSearch && searchState.currentValue == SearchBarValue.Expanded
        val libraryContent: @Composable (PaddingValues, Boolean, LazyGridState) -> Unit = { innerPadding, searching, gridState ->
            val detail = if (searching) null else openedSection
            val term = if (searching) query.text.toString().trim() else ""
            val homeFocusManager = LocalFocusManager.current
            var shelfMenu by remember { mutableStateOf<BookshelfHomeShelfMenu?>(null) }
            LaunchedEffect(home.shelves) {
                if (home.shelves.none { it.section.layoutKey == shelfMenu?.key }) shelfMenu = null
            }
            var draggingShelf by remember { mutableStateOf(false) }
            BoxWithConstraints(Modifier.fillMaxSize().padding(innerPadding)) {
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
                val emptyLibrary = state.bookEntries.isEmpty() && state.remoteBookEntries.isEmpty() && home.shelves.isEmpty()
                when {
                    state.isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                    !state.hasLoadedBooks || (searching && term.isEmpty()) -> Unit
                    emptyLibrary && !searching -> EmptyBooksView(
                        enabled = !fileTaskBlocked,
                        onImport = { onImportFiles(null) },
                        modifier = contentModifier
                            .align(Alignment.Center)
                            .padding(horizontal = layoutSpec.pageHorizontalPaddingDp.dp),
                    )
                    else -> {
                        val filteredLocalBooks = remember(state.bookEntries, term) { searchBookshelfBooks(state.bookEntries, term) }
                        val visibleRemoteBooks = remember(state.remoteBookEntries, term) {
                            if (searching) state.remoteBookEntries.filter { it.title.contains(term, ignoreCase = true) } else state.remoteBookEntries
                        }
                        val visibleShelfCards = remember(home.shelves, term) {
                            if (searching) home.shelves.filter { it.shelf.name.contains(term, ignoreCase = true) } else home.shelves
                        }
                        val pullRefreshState = rememberPullToRefreshState()
                        val pullRefreshEnabled = detail == null && !searching && shouldEnableBookshelfPullRefresh(
                            syncSettings = syncSettings,
                            authStatus = driveAuthStatus,
                            hasLoadedBooks = state.hasLoadedBooks,
                            isSelecting = state.isSelecting,
                            fileTaskBlocked = fileTaskBlocked,
                        )
                        val bookColumns = layoutSpec.bookGridColumns(contentWidthDp)
                        val shelfColumns = if (contentWidthDp < 310) 1 else if (contentWidthDp >= 680) 3 else 2
                        val gridColumns = bookColumns * shelfColumns
                        val bookSpan = if (listLayout) gridColumns else shelfColumns
                        val shelfWidth = (contentWidthDp - layoutSpec.pageHorizontalPaddingDp * 2 -
                            (shelfColumns - 1) * layoutSpec.bookGridSpacingDp) / shelfColumns
                        val shelfHeight = ((shelfWidth - 16) / BookCoverAspectRatio + 48).coerceIn(205f, 346f).dp
                        val shelvesExpanded = searching || (state.shelfExpansionState[CustomShelvesCollapseKey] ?: true)
                        val shelfKeysAreUnique = home.shelves.distinctBy { it.shelf.name.syncKey() }.size == home.shelves.size
                        val canReorderShelves = detail == null && !searching && !state.isSelecting && shelvesExpanded &&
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
                            rowHeight = shelfHeight,
                            verticalPadding = 0.dp,
                            itemShape = MaterialTheme.shapes.large,
                            liftedSurface = { content -> LiftedShelfPreview(content) },
                            onMove = ::moveShelf,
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
                            val coverEntry = card.section.books.firstOrNull { it.metadata.id in state.coverSourcesById }
                            val cover: (@Composable (Modifier) -> Unit)? = coverEntry?.let { entry ->
                                { coverModifier ->
                                    BookCoverCard(
                                        title = entry.displayTitle,
                                        author = entry.metadata.author,
                                        coverSource = state.coverSourcesById[entry.metadata.id],
                                        coverMode = state.coverMode,
                                        modifier = coverModifier,
                                        framed = false,
                                    )
                                }
                            }
                            val menu = shelfMenu?.takeIf { !lifted && it.key == shelfKey }
                            val moveIndex = if (menu != null && LocalHoshiEInkMode.current && canReorderShelves)
                                home.shelves.indexOf(card) else -1
                            BookshelfHomeShelfCard(
                                shelf = card.shelf,
                                bookCount = card.section.books.size,
                                enabled = !fileTaskBlocked,
                                lifted = lifted,
                                canReorder = canReorderShelves,
                                longPress = longPress,
                                menu = menu,
                                onMoveEarlier = if (moveIndex > 0) ({ moveShelf(moveIndex, moveIndex - 1) }) else null,
                                onMoveLater = if (moveIndex in 0 until home.shelves.lastIndex) ({ moveShelf(moveIndex, moveIndex + 1) }) else null,
                                onOpen = {
                                    shelfMenu = null
                                    homeFocusManager.clearFocus()
                                    if (searching) searchResultShelfKey = shelfKey else openSectionKey = shelfKey
                                },
                                onShowMenu = if (state.isSelecting) null else ({ shelfMenu = BookshelfHomeShelfMenu(shelfKey) }),
                                onDismissMenu = { if (shelfMenu?.key == shelfKey) shelfMenu = null },
                                onRename = { onRenameShelf(card.shelf) },
                                onDelete = { onDeleteShelf(card.shelf) },
                                cover = cover,
                            )
                        }
                        val renderBook: @Composable (BookshelfSectionModel, BookEntry, Boolean) -> Unit = { section, entry, preview ->
                            val id = entry.metadata.id
                            val showMenu = {
                                if (!state.isSelecting) onContextMenuTargetChange(bookContextMenuTarget(section, entry))
                            }
                            Box {
                                if (preview) {
                                    BookCoverCard(
                                        title = entry.displayTitle,
                                        author = entry.metadata.author,
                                        coverSource = state.coverSourcesById[id],
                                        coverMode = state.coverMode,
                                        modifier = Modifier
                                            .width(layoutSpec.collapsedShelfPreviewCoverWidthDp(contentWidthDp).dp)
                                            .combinedClickable(
                                                enabled = !fileTaskBlocked,
                                                onClick = { onShelfExpandedChange(section.layoutKey, true) },
                                                onLongClick = showMenu.takeUnless { state.isSelecting },
                                            ),
                                        framed = false,
                                    )
                                } else {
                                    BookGridCell(
                                        entry = entry,
                                        progress = state.bookProgressById[id] ?: 0.0,
                                        downloadProgress = state.remoteImportProgressById[id],
                                        coverSource = state.coverSourcesById[id],
                                        coverMode = state.coverMode,
                                        framedCover = detail != null,
                                        layoutSpec = layoutSpec,
                                        listLayout = listLayout,
                                        isSelecting = state.isSelecting,
                                        isSelected = id in state.selectedBookIds,
                                        enabled = !fileTaskBlocked,
                                        onOpen = { onOpenBook(entry) },
                                        onToggleSelected = { onToggleSelectedBook(entry) },
                                        onLongPress = showMenu,
                                    )
                                }
                                BookContextMenu(
                                    entry = entry,
                                    readingState = state.bookReadingStateById[id] ?: BookReadingState(),
                                    shelves = state.shelves,
                                    currentShelfName = section.shelfName ?: shelfNamesByBook[id],
                                    hideMove = section.isReading,
                                    expanded = (searching == searchVisible) &&
                                        isBookContextMenuExpanded(contextMenuTarget, section, entry),
                                    onDismiss = { onContextMenuTargetChange(null) },
                                    onSelect = {
                                        if (preview) onShelfExpandedChange(section.layoutKey, true)
                                        startSelecting(entry)
                                    },
                                    onMoveBook = onMoveBook,
                                    onCreateShelfForBook = onCreateShelfForBook.takeIf { openedSection == null },
                                    onMarkReadCandidate = onMarkReadCandidate,
                                    onMarkUnreadCandidate = onMarkUnreadCandidate,
                                    onRenameCandidate = onRenameCandidate,
                                    onDeleteCandidate = onDeleteCandidate,
                                    onExportCandidate = onExportCandidate,
                                    profileState = profileState,
                                    onSetBookProfile = onSetBookProfile,
                                    syncSettings = syncSettings,
                                    onSyncBook = onSyncBook,
                                    onDownloadBook = onDownloadBook,
                                )
                            }
                        }
                        fun LazyGridScope.bookItems(section: BookshelfSectionModel) {
                            items(
                                items = section.books,
                                key = { "${section.layoutKey}:${it.metadata.id}" },
                                span = { GridItemSpan(bookSpan) },
                                contentType = { "book" },
                            ) { entry -> renderBook(section, entry, false) }
                        }

                        fun LazyGridScope.expandableBookSection(section: BookshelfSectionModel) {
                            val expanded = state.shelfExpansionState[section.layoutKey] == true
                            homeSectionHeader(section, layoutSpec, expanded, enabled = !fileTaskBlocked) {
                                onShelfExpandedChange(section.layoutKey, !expanded)
                            }
                            if (expanded) {
                                bookItems(section)
                            } else if (section.isReading && !state.hideCollapsedShelfThumbnails) {
                                item(key = "preview:reading", span = { GridItemSpan(maxLineSpan) }) {
                                    LazyRow(
                                        contentPadding = PaddingValues(vertical = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(CollapsedShelfCoverSpacingDp.dp),
                                    ) {
                                        items(section.books, key = { it.metadata.id }) { entry ->
                                            renderBook(section, entry, true)
                                        }
                                    }
                                }
                            }
                        }

                        Box(contentModifier.fillMaxHeight()) {
                            ReorderableLazyGrid(
                                groups = listOf(shelfGroup),
                                onDraggingChange = { draggingShelf = it },
                                columns = GridCells.Fixed(gridColumns),
                                gridState = gridState,
                                gridModifier = Modifier
                                    .fillMaxSize()
                                    .testTag(BookshelfHomeGridTag)
                                    .pullToRefresh(
                                        isRefreshing = false,
                                        state = pullRefreshState,
                                        enabled = pullRefreshEnabled,
                                        onRefresh = onRefreshRemoteBooks,
                                    ),
                                contentPadding = PaddingValues(
                                    start = layoutSpec.pageHorizontalPaddingDp.dp,
                                    end = layoutSpec.pageHorizontalPaddingDp.dp,
                                    top = 8.dp,
                                    bottom = if (!searching) 104.dp else 20.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(layoutSpec.bookGridSpacingDp.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) { reorder ->
                                if (detail == null && !searching) {
                                    home.reading?.let { expandableBookSection(it) }
                                }
                                if (detail == null && visibleShelfCards.isNotEmpty()) {
                                    item(key = "header:custom-shelves", span = { GridItemSpan(maxLineSpan) }) {
                                        BookshelfSectionHeader(
                                            title = stringResource(R.string.bookshelf_shelves),
                                            count = visibleShelfCards.size,
                                            layoutSpec = layoutSpec,
                                            isCollapsible = !searching,
                                            isExpanded = shelvesExpanded,
                                            enabled = !fileTaskBlocked,
                                            onToggle = { onShelfExpandedChange(CustomShelvesCollapseKey, !shelvesExpanded) },
                                        )
                                    }
                                    with(reorder) { reorderableItems(shelfGroup, span = { GridItemSpan(bookColumns) }) }
                                    if (!shelvesExpanded && !state.hideCollapsedShelfThumbnails) {
                                        val representativeBooks = visibleShelfCards
                                            .take(layoutSpec.collapsedShelfPreviewColumns(contentWidthDp))
                                            .mapNotNull { card ->
                                                card.section.books.firstOrNull { it.metadata.id in state.coverSourcesById }
                                            }
                                        if (representativeBooks.isNotEmpty()) {
                                            item(key = "preview:custom-shelves", span = { GridItemSpan(maxLineSpan) }) {
                                                Row(
                                                    Modifier.fillMaxWidth().clickable(enabled = !fileTaskBlocked) {
                                                        onShelfExpandedChange(CustomShelvesCollapseKey, true)
                                                    },
                                                    horizontalArrangement = Arrangement.spacedBy(CollapsedShelfCoverSpacingDp.dp),
                                                ) {
                                                    representativeBooks.forEach { entry ->
                                                        BookCoverCard(
                                                            title = entry.displayTitle,
                                                            author = entry.metadata.author,
                                                            coverSource = state.coverSourcesById[entry.metadata.id],
                                                            coverMode = state.coverMode,
                                                            modifier = Modifier.width(layoutSpec.collapsedShelfPreviewCoverWidthDp(contentWidthDp).dp),
                                                            framed = false,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (detail == null && !searching) {
                                    home.completed?.let { expandableBookSection(it) }
                                }
                                if (detail == null) {
                                    googleDriveSection(
                                        remoteBookEntries = visibleRemoteBooks,
                                        remoteProgressById = state.remoteProgressById,
                                        remoteImportProgressById = state.remoteImportProgressById,
                                        remoteBusyBookIds = state.remoteBusyBookIds,
                                        remoteCoverSourcesById = state.remoteCoverSourcesById,
                                        hideCollapsedShelfThumbnails = state.hideCollapsedShelfThumbnails,
                                        coverMode = state.coverMode,
                                        layoutSpec = layoutSpec,
                                        contentWidthDp = contentWidthDp,
                                        fileTaskBlocked = fileTaskBlocked,
                                        isSelecting = state.isSelecting,
                                        shelfExpansionState = state.shelfExpansionState,
                                        onShelfExpandedChange = onShelfExpandedChange,
                                        onImportRemoteBook = onImportRemoteBook,
                                        onDeleteRemoteCandidate = onDeleteRemoteCandidate,
                                        remoteContextMenuTarget = if (searching == searchVisible) remoteContextMenuTarget else null,
                                        onRemoteContextMenuTargetChange = onRemoteContextMenuTargetChange,
                                        itemSpan = bookSpan,
                                        listLayout = listLayout,
                                        forceExpanded = searching,
                                    )
                                }
                                val booksSection = when {
                                    detail != null -> detail
                                    searching -> BookshelfSectionModel(
                                        title = "Search results",
                                        books = filteredLocalBooks,
                                        titleRes = R.string.bookshelf_home_search_results,
                                    )
                                    else -> home.unshelved
                                }
                                if (booksSection != null && booksSection.books.isNotEmpty()) {
                                    if (detail == null) {
                                        homeSectionHeader(booksSection, layoutSpec)
                                    }
                                    bookItems(booksSection)
                                } else if (detail != null) {
                                    item(key = "shelf-empty", span = { GridItemSpan(maxLineSpan) }) {
                                        BookshelfHomeMessage(R.string.bookshelf_home_shelf_empty)
                                    }
                                }
                                if (searching && visibleShelfCards.isEmpty() &&
                                    filteredLocalBooks.isEmpty() && visibleRemoteBooks.isEmpty()
                                ) {
                                    item(key = "search-empty", span = { GridItemSpan(maxLineSpan) }) {
                                        BookshelfHomeMessage(R.string.bookshelf_home_search_empty)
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
                if (!state.isSelecting && !searching && !fileTaskBlocked && !draggingShelf) {
                    BookshelfHomeControls(
                        expandedMenu = expandedMenu,
                        onMenuChange = { expandedMenu = it },
                        hasLoadedBooks = state.hasLoadedBooks,
                        onSearch = {
                            setSearchOrigin(activeShelfKey)
                            query.clearText()
                            scope.launch {
                                searchGridState.requestScrollToItem(0)
                                searchState.animateToExpanded()
                            }
                        },
                        onView = { editingView = state.viewSettings },
                        onSelect = { startSelecting(null) },
                        onImportFiles = { onImportFiles(detail?.shelfName) },
                        onImportFolder = { onImportFolder(detail?.shelfName) },
                        onCreateShelf = onCreateShelf.takeIf { detail == null },
                    )
                }
                if (state.isSelecting && !searching && !fileTaskBlocked) {
                    BookshelfSelectionControls(
                        state = state,
                        canMoveTo = { name -> state.selectedBookIds.any { shelfNamesByBook[it] != name } },
                        onFinish = onClearSelection,
                        onMove = onMoveSelectedBooks,
                        onCreateShelf = onCreateShelfForSelectedBooks.takeIf { detail == null },
                        onMark = onMarkSelectedBooks,
                        onDelete = onDeleteSelectedBooks,
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 16.dp),
                    )
                }
                if (searching == searchVisible) {
                    SnackbarHost(snackbarHostState, Modifier.align(Alignment.BottomCenter).padding(
                        start = 16.dp, end = 16.dp, bottom = if (!searching) 96.dp else 16.dp,
                    ))
                }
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
                when {
                    state.isSelecting || openedSection != null -> TopAppBar(
                        title = {
                            Column {
                                Text(
                                    openedSection?.title ?: stringResource(R.string.main_tab_books),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (state.isSelecting) Text(
                                    stringResource(R.string.bookshelf_selected_count_format, state.selectedBookIds.size),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        },
                        navigationIcon = {
                            if (openedSection != null) IconButton(onClick = ::leaveShelf, enabled = !fileTaskBlocked) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                            }
                        },
                        actions = {
                            if (state.isSelecting && openedSection != null) {
                                ShelfSelectionButton(openedSection, state.selectedBookIds, !fileTaskBlocked, onSetShelfBooksSelected)
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = hoshiSurfaces.page),
                    )
                    else -> CenterAlignedTopAppBar(
                        title = {
                            Text(stringResource(R.string.main_tab_books), style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold)
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = hoshiSurfaces.page),
                    )
                }
            },
        ) { innerPadding ->
            if (activeShelfKey == null) {
                libraryContent(innerPadding, false, homeGridState)
            } else shelfStates.SaveableStateProvider(activeShelfKey) {
                libraryContent(innerPadding, false, rememberLazyGridState())
            }
        }
        if (canShowSearch) {
            ExpandedFullScreenSearchBar(
                state = searchState,
                inputField = {
                    val keyboard = LocalSoftwareKeyboardController.current
                    SearchBarDefaults.InputField(
                        textFieldState = query, searchBarState = searchState,
                        onSearch = { keyboard?.hide() }, enabled = !fileTaskBlocked,
                        placeholder = { Text(stringResource(R.string.bookshelf_home_search)) },
                        leadingIcon = {
                            IconButton(onClick = { scope.launch { searchState.animateToCollapsed() } }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
                            }
                        },
                        trailingIcon = {
                            if (query.text.isNotEmpty()) IconButton(onClick = { query.clearText() }) {
                                Icon(Icons.Rounded.Close, stringResource(R.string.action_clear))
                            }
                        },
                    )
                },
            ) { libraryContent(PaddingValues(0.dp), true, searchGridState) }
        }
        editingView?.let { original ->
            BookshelfViewSheet(original, onDismiss = { editingView = null }) { edited ->
                editingView = null
                onApplyView(original, edited)
            }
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
            isCollapsible = onToggle != null,
            isExpanded = expanded,
            enabled = enabled,
            onToggle = { onToggle?.invoke() },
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
private fun ShelfSelectionButton(
    section: BookshelfSectionModel,
    selectedIds: Set<String>,
    enabled: Boolean,
    onSetSelected: (List<BookEntry>, Boolean) -> Unit,
) {
    val allSelected = section.books.isNotEmpty() && section.books.all { it.metadata.id in selectedIds }
    TextButton(onClick = { onSetSelected(section.books, !allSelected) }, enabled = enabled && section.books.isNotEmpty()) {
        Text(stringResource(if (allSelected) R.string.bookshelf_deselect_all else R.string.bookshelf_select_all))
    }
}

@Composable
private fun SortMenuHeader(text: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun BookshelfSectionHeader(
    title: String,
    count: Int,
    layoutSpec: MainShellLayoutSpec,
    isCollapsible: Boolean = false,
    isExpanded: Boolean = true,
    enabled: Boolean = true,
    onToggle: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val textLayout = bookshelfHeaderTextLayout()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = isCollapsible && enabled, onClick = onToggle)
            .padding(vertical = layoutSpec.shelfHeaderVerticalPaddingDp.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = if (textLayout.titleUsesRemainingWidth) Modifier.weight(1f, fill = false) else Modifier,
            style = layoutSpec.shelfTitleTextStyle.toTextStyle(),
            fontWeight = layoutSpec.shelfTitleFontWeight.toFontWeight(),
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = textLayout.titleMaxLines,
            overflow = textLayout.titleOverflow.toTextOverflow(),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = count.toString(),
            style = layoutSpec.shelfCountTextStyle.toTextStyle(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = textLayout.countMaxLines,
            softWrap = textLayout.countSoftWrap,
        )
        if (isCollapsible) {
            Spacer(Modifier.width(8.dp))
            ChevronRightGlyph(
                MaterialTheme.colorScheme.onBackground,
                Modifier
                    .size(20.dp)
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
    framedCover: Boolean,
    layoutSpec: MainShellLayoutSpec,
    listLayout: Boolean,
    isSelecting: Boolean,
    isSelected: Boolean,
    enabled: Boolean,
    onOpen: () -> Unit,
    onToggleSelected: () -> Unit,
    onLongPress: () -> Unit,
) {
    BookshelfBookCell(
        listLayout = listLayout,
        progress = progress,
        modifier = if (isSelecting) {
            Modifier.toggleable(value = isSelected, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggleSelected() })
        } else {
            Modifier.combinedClickable(enabled = enabled, onClick = onOpen, onLongClick = onLongPress)
        },
        cover = {
            Box {
                BookCoverCard(
                    title = entry.displayTitle,
                    author = entry.metadata.author,
                    coverSource = coverSource,
                    coverMode = coverMode,
                    framed = framedCover && !listLayout,
                )
                if (isSelecting) {
                    Icon(
                        imageVector = if (isSelected) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.RadioButtonUnchecked
                        },
                        contentDescription = null,
                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(if (listLayout) 2.dp else 8.dp)
                            .background(hoshiSurfaces.page, RoundedCornerShape(100))
                            .size(if (listLayout) 20.dp else 28.dp),
                    )
                } else if (isBookCompleted(progress)) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = stringResource(R.string.bookshelf_read),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(if (listLayout) 2.dp else 8.dp)
                            .background(hoshiSurfaces.page, RoundedCornerShape(100))
                            .size(if (listLayout) 20.dp else 28.dp),
                    )
                }
            }
        },
        summary = {
            BookshelfBookTitle(
                title = entry.displayTitle,
                cloudOnly = entry.metadata.epub == null,
                layoutSpec = layoutSpec,
                maxLines = if (downloadProgress == null) 2 else 1,
            )
            if (listLayout && !entry.metadata.author.isNullOrBlank()) {
                Text(
                    text = entry.metadata.author,
                    style = MaterialTheme.typography.bodyMedium,
                    color = hoshiSurfaces.muted,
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
                title = entry.title,
                author = null,
                coverSource = coverSource,
                coverMode = coverMode,
                framed = !listLayout,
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
    color: Color = MaterialTheme.colorScheme.onBackground,
) {
    Text(
        text = buildAnnotatedString {
            if (cloudOnly) {
                appendInlineContent("cloud")
                append(" ")
            }
            append(title)
        },
        inlineContent = mapOf(
            "cloud" to InlineTextContent(Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
                Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = color, modifier = Modifier.fillMaxSize())
            },
        ),
        style = layoutSpec.bookTitleTextStyle.toTextStyle(),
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
    cover: @Composable () -> Unit,
    summary: @Composable () -> Unit,
) {
    if (listLayout) {
        val coverWidth = 48.dp
        val spacing = 14.dp
        Column(modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing),
            ) {
                Box(Modifier.width(coverWidth)) { cover() }
                Column(Modifier.weight(1f).padding(vertical = 4.dp)) { summary() }
                Text(
                    text = bookshelfProgressText(progress, wholePercent = true),
                    style = MaterialTheme.typography.bodyMedium,
                    color = hoshiSurfaces.muted,
                    maxLines = 1,
                )
            }
            HorizontalDivider(Modifier.padding(start = coverWidth + spacing), color = hoshiSurfaces.divider)
        }
    } else {
        Column(modifier) {
            cover()
            Spacer(Modifier.height(6.dp))
            ReadingProgressPill(progress)
            Spacer(Modifier.height(6.dp))
            summary()
        }
    }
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
            style = MaterialTheme.typography.labelLarge,
            color = progressTextColor,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
internal fun BookContextMenu(
    entry: BookEntry,
    readingState: BookReadingState,
    shelves: List<BookShelf>,
    currentShelfName: String?,
    hideMove: Boolean,
    expanded: Boolean,
    onSelect: () -> Unit,
    onDismiss: () -> Unit,
    onMoveBook: (BookEntry, String?) -> Unit,
    onCreateShelfForBook: ((BookEntry) -> Unit)?,
    onMarkReadCandidate: (BookEntry) -> Unit,
    onMarkUnreadCandidate: (BookEntry) -> Unit,
    onRenameCandidate: (BookEntry) -> Unit,
    onDeleteCandidate: (BookEntry) -> Unit,
    onExportCandidate: (BookEntry) -> Unit,
    profileState: ProfileState,
    onSetBookProfile: (BookEntry, String?) -> Unit,
    syncSettings: SyncSettings,
    onSyncBook: (BookEntry, SyncDirection?) -> Unit,
    onDownloadBook: (BookEntry) -> Unit,
) {
    var moveMenuExpanded by remember { mutableStateOf(false) }
    var syncMenuExpanded by remember { mutableStateOf(false) }
    var profileMenuExpanded by remember { mutableStateOf(false) }
    var markMenuExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(expanded, hideMove) {
        if (!expanded || hideMove) {
            moveMenuExpanded = false
        }
        if (!expanded) {
            syncMenuExpanded = false
            profileMenuExpanded = false
            markMenuExpanded = false
        }
    }
    DropdownMenu(
        expanded = expanded && !moveMenuExpanded && !syncMenuExpanded && !profileMenuExpanded && !markMenuExpanded,
        onDismissRequest = onDismiss,
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.bookshelf_select_books)) },
            onClick = { onDismiss(); onSelect() },
        )
        if (syncSettings.enabled && (syncSettings.provider == SyncProvider.Ttu || entry.metadata.epub == null)) {
            if (syncSettings.provider == SyncProvider.Ttu && syncSettings.mode == SyncMode.Manual) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.bookshelf_sync)) },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                        )
                    },
                    onClick = { syncMenuExpanded = true },
                )
            } else if (syncSettings.provider == SyncProvider.Ttu) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.bookshelf_sync)) },
                    onClick = {
                        onSyncBook(entry, null)
                        onDismiss()
                    },
                )
            }
            if (syncSettings.provider == SyncProvider.Gdrive && entry.metadata.epub == null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.action_download)) },
                    onClick = {
                        onDownloadBook(entry)
                        onDismiss()
                    },
                )
            }
            HorizontalDivider()
        }
        if (!hideMove) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.bookshelf_move)) },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                    )
                },
                onClick = { moveMenuExpanded = true },
            )
            HorizontalDivider()
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.bookshelf_profile)) },
            trailingIcon = {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                )
            },
            onClick = { profileMenuExpanded = true },
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_rename)) },
            onClick = {
                onRenameCandidate(entry)
                onDismiss()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.bookshelf_mark)) },
            trailingIcon = {
                Icon(Icons.Rounded.ChevronRight, contentDescription = null)
            },
            onClick = { markMenuExpanded = true },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.bookshelf_export_epub)) },
            enabled = entry.metadata.epub != null,
            onClick = {
                onExportCandidate(entry)
                onDismiss()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_delete)) },
            onClick = {
                onDeleteCandidate(entry)
                onDismiss()
            },
        )
    }
    MoveDestinationMenu(
        shelves = shelves,
        canMoveTo = { it != currentShelfName },
        expanded = expanded && moveMenuExpanded,
        onDismiss = onDismiss,
        onMove = { onMoveBook(entry, it) },
        onCreateShelf = onCreateShelfForBook?.let { create -> { create(entry) } },
    )
    ProfileDestinationMenu(
        entry = entry,
        profileState = profileState,
        expanded = expanded && profileMenuExpanded,
        onDismiss = onDismiss,
        onSetBookProfile = onSetBookProfile,
    )
    SyncDirectionMenu(
        entry = entry,
        expanded = expanded && syncMenuExpanded,
        onDismiss = onDismiss,
        onSyncBook = onSyncBook,
    )
    ReadingStateMenu(
        canMarkRead = readingState.canMarkRead,
        canMarkUnread = readingState.canMarkUnread,
        expanded = expanded && markMenuExpanded,
        onDismiss = onDismiss,
        onMarkReadCandidate = { onMarkReadCandidate(entry) },
        onMarkUnreadCandidate = { onMarkUnreadCandidate(entry) },
    )
}

@Composable
internal fun ReadingStateMenu(
    canMarkRead: Boolean,
    canMarkUnread: Boolean,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onMarkReadCandidate: () -> Unit,
    onMarkUnreadCandidate: () -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        SortMenuHeader(text = stringResource(R.string.bookshelf_mark))
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.bookshelf_read)) },
            enabled = canMarkRead,
            onClick = {
                onMarkReadCandidate()
                onDismiss()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.bookshelf_unread)) },
            enabled = canMarkUnread,
            onClick = {
                onMarkUnreadCandidate()
                onDismiss()
            },
        )
    }
}

@Composable
private fun RemoteBookContextMenu(
    entry: RemoteBookEntry,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onDeleteCandidate: (RemoteBookEntry) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.bookshelf_delete_remote_book)) },
            onClick = {
                onDeleteCandidate(entry)
                onDismiss()
            },
        )
    }
}

@Composable
private fun SyncDirectionMenu(
    entry: BookEntry,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onSyncBook: (BookEntry, SyncDirection?) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        SortMenuHeader(text = stringResource(R.string.bookshelf_sync))
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_import)) },
            onClick = {
                onSyncBook(entry, SyncDirection.ImportFromTtu)
                onDismiss()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.action_export)) },
            onClick = {
                onSyncBook(entry, SyncDirection.ExportToTtu)
                onDismiss()
            },
        )
    }
}

@Composable
internal fun MoveDestinationMenu(
    shelves: List<BookShelf>,
    canMoveTo: (String?) -> Boolean,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onMove: (String?) -> Unit,
    onCreateShelf: (() -> Unit)?,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        SortMenuHeader(text = stringResource(R.string.bookshelf_move))
        HorizontalDivider()
        if (onCreateShelf != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.bookshelf_new_shelf)) },
                leadingIcon = {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                },
                onClick = {
                    onCreateShelf()
                    onDismiss()
                },
            )
            HorizontalDivider()
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.bookshelf_no_shelf)) },
            enabled = canMoveTo(null),
            onClick = {
                onMove(null)
                onDismiss()
            },
        )
        shelves.forEach { shelf ->
            DropdownMenuItem(
                text = { Text(shelf.name) },
                enabled = canMoveTo(shelf.name),
                onClick = {
                    onMove(shelf.name)
                    onDismiss()
                },
            )
        }
    }
}

@Composable
private fun ProfileDestinationMenu(
    entry: BookEntry,
    profileState: ProfileState,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onSetBookProfile: (BookEntry, String?) -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
    ) {
        SortMenuHeader(text = stringResource(R.string.bookshelf_profile))
        HorizontalDivider()
        val automaticProfile = profileState.automaticBookProfile(entry.metadata.bookLanguage)
        val selectedProfileId = selectedBookProfileId(entry.metadata.profileId, profileState)
        DropdownMenuItem(
            text = {
                Column {
                    Text(stringResource(R.string.bookshelf_profile_automatic))
                    Text(
                        text = stringResource(R.string.bookshelf_profile_automatic_uses_format, automaticProfile.name),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            leadingIcon = {
                if (selectedProfileId == null) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                }
            },
            onClick = {
                onSetBookProfile(entry, null)
                onDismiss()
            },
        )
        profileState.profiles.forEach { profile ->
            val language = ContentLanguageProfile.fromDictionaryLanguageId(profile.dictionaryLanguageId)
                ?: ContentLanguageProfile.Default
            DropdownMenuItem(
                text = {
                    Column {
                        Text(profile.name)
                        Text(
                            text = stringResource(language.displayNameRes),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                leadingIcon = {
                    if (selectedProfileId == profile.id) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                    }
                },
                onClick = {
                    onSetBookProfile(entry, profile.id)
                    onDismiss()
                },
            )
        }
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
