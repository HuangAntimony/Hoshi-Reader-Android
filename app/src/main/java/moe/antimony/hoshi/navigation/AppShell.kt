package moe.antimony.hoshi.navigation

import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.scene.Scene
import androidx.navigation3.ui.NavDisplay
import moe.antimony.hoshi.LocalHoshiUiDependencies
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.features.anki.AnkiView
import moe.antimony.hoshi.features.anki.AnkiConnectView
import moe.antimony.hoshi.features.anki.AnkiQueueView
import moe.antimony.hoshi.features.anki.AnkiAdvancedView
import moe.antimony.hoshi.features.anki.AnkiCardFormatView
import moe.antimony.hoshi.features.bookshelf.BookshelfView
import moe.antimony.hoshi.features.bookshelf.MainTab
import moe.antimony.hoshi.features.bookshelf.SettingsDestination
import moe.antimony.hoshi.features.bookshelf.SettingsTab
import moe.antimony.hoshi.features.diagnostics.DiagnosticsView
import moe.antimony.hoshi.features.diagnostics.DiagnosticsRecordKind
import moe.antimony.hoshi.features.dictionary.DictionarySearchSession
import moe.antimony.hoshi.features.dictionary.rememberDictionarySearchSession
import moe.antimony.hoshi.features.dictionary.DictionarySearchView
import moe.antimony.hoshi.features.dictionary.DictionaryView
import moe.antimony.hoshi.features.dictionary.PendingDictionaryLookupRequest
import moe.antimony.hoshi.features.display.DisplaySettingsScreen
import moe.antimony.hoshi.features.reader.ReaderAppearanceScreen
import moe.antimony.hoshi.features.reader.ReaderBehaviorScreen
import moe.antimony.hoshi.features.reader.ReaderFontManager
import moe.antimony.hoshi.features.reader.ReaderSettings
import moe.antimony.hoshi.features.profiles.ProfilesView
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.rememberSettingsLoader
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import moe.antimony.hoshi.features.settings.AdvancedSettingsView
import moe.antimony.hoshi.features.statistics.StatisticsView
import moe.antimony.hoshi.features.statistics.StatisticsSettingsView
import moe.antimony.hoshi.features.statistics.StatisticsBookView
import moe.antimony.hoshi.features.update.AboutAcknowledgementsScreen
import moe.antimony.hoshi.features.update.AboutDependenciesScreen
import moe.antimony.hoshi.features.update.AboutScreen
import kotlinx.coroutines.launch

private const val ReportIssueUrl = "https://github.com/HuangAntimony/Hoshi-Reader-Android/issues"

private val NoNavContentTransition: AnimatedContentTransitionScope<Scene<NavKey>>.() -> ContentTransform = {
    EnterTransition.None togetherWith ExitTransition.None
}

private val NoPredictiveNavContentTransition:
    AnimatedContentTransitionScope<Scene<NavKey>>.(Int) -> ContentTransform = { _ ->
        EnterTransition.None togetherWith ExitTransition.None
    }

@Composable
fun AppShell(
    pendingImportUri: Uri? = null,
    onPendingImportConsumed: () -> Unit = {},
    pendingSasayakiReaderBookId: String? = null,
    onPendingSasayakiReaderConsumed: () -> Unit = {},
    pendingDictionaryLookupRequest: PendingDictionaryLookupRequest? = null,
    onPendingDictionaryLookupConsumed: () -> Unit = {},
    readerSettings: ReaderSettings,
    readerSettingsLoadState: SettingsLoadState<ReaderSettings>,
    onRetryReaderSettings: () -> Unit,
    onReaderSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onReaderKeyEventHandlerChange: (((KeyEvent) -> Boolean)?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val appContainer = LocalHoshiUiDependencies.current
    val profileState by appContainer.profileRepository.state.collectAsStateWithLifecycle()
    val dictionarySettingsRepository = appContainer.dictionarySettingsRepository
    val launchRouteStateHolder = remember { AppLaunchRouteStateHolder() }
    val pendingImportRouteCoordinator = remember { PendingImportRouteCoordinator() }
    var selectedTab by rememberSaveable { mutableStateOf(MainTab.Books) }
    val booksBackStack = rememberNavBackStack(AppRoute.BooksRoute)
    val dictionaryBackStack = rememberNavBackStack(AppRoute.DictionaryRoute)
    val dictionarySession = rememberDictionarySearchSession()
    val statisticsBackStack = rememberNavBackStack(AppRoute.StatisticsRoute)
    val settingsBackStack = rememberNavBackStack(AppRoute.SettingsRoute)
    val bookRepository = appContainer.bookRepository
    val epubBookParser = appContainer.epubBookParser
    val readerRouteStateHolder = remember(bookRepository, epubBookParser) {
        ReaderRouteStateHolder(bookRepository, DefaultReaderRouteEpubParser(epubBookParser))
    }
    val readerFontManager = appContainer.readerFontManager
    val sasayakiSettingsRepository = appContainer.sasayakiSettingsRepository
    val scope = rememberCoroutineScope()
    val currentReaderSettings by rememberUpdatedState(readerSettings)
    val currentReaderSettingsLoadState by rememberUpdatedState(readerSettingsLoadState)
    val currentOnRetryReaderSettings by rememberUpdatedState(onRetryReaderSettings)
    val currentOnPendingImportConsumed by rememberUpdatedState(onPendingImportConsumed)
    val currentOnPendingSasayakiReaderConsumed by rememberUpdatedState(onPendingSasayakiReaderConsumed)
    val currentOnPendingDictionaryLookupConsumed by rememberUpdatedState(onPendingDictionaryLookupConsumed)
    val currentOnReaderSettingsChange by rememberUpdatedState(onReaderSettingsChange)
    val currentOnReaderKeyEventHandlerChange by rememberUpdatedState(onReaderKeyEventHandlerChange)
    val currentPendingImportUri by rememberUpdatedState(pendingImportUri)
    val currentPendingSasayakiReaderBookId by rememberUpdatedState(pendingSasayakiReaderBookId)
    val currentPendingDictionaryLookupRequest by rememberUpdatedState(pendingDictionaryLookupRequest)
    val readerBookmarkRefreshState = remember { ReaderBookmarkRefreshState() }
    var bookshelfRefreshKey by remember { mutableIntStateOf(0) }
    var dictionaryFocusRequestKey by rememberSaveable { mutableIntStateOf(0) }
    val sasayakiSettingsLoader = sasayakiSettingsRepository.settings.rememberSettingsLoader()
    val currentSasayakiSettingsLoader by rememberUpdatedState(sasayakiSettingsLoader)
    val visibleMainTabs = MainTab.entries

    fun updateSasayakiSettings(update: (SasayakiSettings) -> SasayakiSettings) {
        scope.launch {
            sasayakiSettingsRepository.update(update)
        }
    }

    fun selectedBackStack(): MutableList<NavKey> = when (selectedTab) {
        MainTab.Books -> booksBackStack
        MainTab.Dictionary -> dictionaryBackStack
        MainTab.Statistics -> statisticsBackStack
        MainTab.Settings -> settingsBackStack
    }

    fun selectTopLevelRoute(route: AppRoute) {
        selectedTab = route.toMainTab()
    }

    fun selectMainTab(tab: MainTab) {
        dictionaryFocusRequestKey = nextDictionaryFocusRequestKey(
            selectedTab = selectedTab,
            requestedTab = tab,
            currentKey = dictionaryFocusRequestKey,
        )
        selectedTab = tab
    }

    fun clearLoadedReaderProfile() {
        appContainer.profileActivationService.clearLoadedProfile()
    }

    fun clearReaderRoutesOutsideBooks() {
        statisticsBackStack.removeReaderRoutes(onReaderRouteRemoved = ::clearLoadedReaderProfile)
    }

    LaunchedEffect(dictionarySettingsRepository) {
        dictionarySettingsRepository.settings.collect { settings ->
            launchRouteStateHolder.defaultRouteAfterSettingsLoad(
                readerSettings = currentReaderSettings,
                dictionarySettings = settings,
                hasPendingImport = currentPendingImportUri != null || currentPendingSasayakiReaderBookId != null,
                hasPendingDictionaryLookup = currentPendingDictionaryLookupRequest != null,
                isBooksTabSelected = selectedTab == MainTab.Books,
                backStack = booksBackStack,
                recentBookIdProvider = {
                    runCatching {
                        bookRepository.loadBookEntries(BookSortOption.Recent)
                            .firstOrNull()
                            ?.metadata
                            ?.id
                    }.getOrNull()
                },
            )?.let { route ->
                when (route) {
                    is AppRoute.ReaderRoute -> {
                        clearReaderRoutesOutsideBooks()
                        selectedTab = MainTab.Books
                        booksBackStack.openReaderRoute(route.bookId, route.skipSyncOnOpen)
                    }
                    else -> selectTopLevelRoute(route)
                }
            }
        }
    }

    fun popRoute() {
        selectedBackStack().popAppRoute(onReaderRouteRemoved = ::clearLoadedReaderProfile)
    }

    fun closeReaderRoute() {
        if (readerBookmarkRefreshState.consumeDirty()) {
            bookshelfRefreshKey += 1
        }
        selectedBackStack().popAppRoute(onReaderRouteRemoved = ::clearLoadedReaderProfile)
    }

    fun openSettingsDetail(section: SettingsDetailSection) {
        selectedTab = MainTab.Settings
        settingsBackStack.add(AppRoute.SettingsDetailRoute(section))
    }

    fun openAnkiFormat(formatId: String) {
        selectedTab = MainTab.Settings
        settingsBackStack.add(AppRoute.AnkiCardFormatRoute(formatId))
    }

    fun openAnkiAdvanced() {
        selectedTab = MainTab.Settings
        settingsBackStack.add(AppRoute.AnkiAdvancedRoute)
    }

    fun returnFromDuplicatedAnkiFormat() {
        settingsBackStack.returnFromAnkiFormatDuplicate()
    }

    fun openReader(bookId: String, skipSyncOnOpen: Boolean) {
        clearReaderRoutesOutsideBooks()
        selectedTab = MainTab.Books
        booksBackStack.openReaderRoute(bookId, skipSyncOnOpen)
    }

    fun returnToSasayakiReader(bookId: String) {
        clearReaderRoutesOutsideBooks()
        selectedTab = MainTab.Books
        booksBackStack.returnFromMediaSession(
            bookId = bookId,
            onReaderRouteRemoved = ::clearLoadedReaderProfile,
        )
    }

    LaunchedEffect(pendingImportUri) {
        val hasPendingImport = pendingImportUri != null
        if (hasPendingImport) {
            clearReaderRoutesOutsideBooks()
        }
        pendingImportRouteCoordinator.routePendingImport(
            hasPendingImport = hasPendingImport,
            backStack = booksBackStack,
            onReaderRouteRemoved = ::clearLoadedReaderProfile,
        )
        if (hasPendingImport) {
            selectedTab = MainTab.Books
        }
    }

    LaunchedEffect(pendingSasayakiReaderBookId) {
        val bookId = pendingSasayakiReaderBookId?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        returnToSasayakiReader(bookId)
        currentOnPendingSasayakiReaderConsumed()
    }

    LaunchedEffect(pendingDictionaryLookupRequest?.requestId) {
        if (pendingDictionaryLookupRequest != null) {
            selectedTab = MainTab.Dictionary
        }
    }

    val entryProvider: (NavKey) -> NavEntry<NavKey> = { key ->
        val route = key as AppRoute
        NavEntry(route, metadata = appShellNavEntryMetadata(route)) {
            when (route) {
                AppRoute.BooksRoute -> TopLevelRouteContent(
                    selectedTab = MainTab.Books,
                    pendingImportUri = currentPendingImportUri,
                    onPendingImportConsumed = currentOnPendingImportConsumed,
                    readerSettings = currentReaderSettings,
                    onReaderSettingsChange = currentOnReaderSettingsChange,
                    onOpenReader = ::openReader,
                    bookshelfRefreshKey = bookshelfRefreshKey,
                    dictionaryFocusRequestKey = dictionaryFocusRequestKey,
                )
                AppRoute.DictionaryRoute -> TopLevelRouteContent(
                    selectedTab = MainTab.Dictionary,
                    dictionarySession = dictionarySession,
                    isActive = selectedTab == MainTab.Dictionary,
                    pendingImportUri = currentPendingImportUri,
                    onPendingImportConsumed = currentOnPendingImportConsumed,
                    readerSettings = currentReaderSettings,
                    onReaderSettingsChange = currentOnReaderSettingsChange,
                    onOpenReader = ::openReader,
                    bookshelfRefreshKey = bookshelfRefreshKey,
                    dictionaryFocusRequestKey = dictionaryFocusRequestKey,
                    pendingDictionaryLookupRequest = currentPendingDictionaryLookupRequest,
                    onPendingDictionaryLookupConsumed = currentOnPendingDictionaryLookupConsumed,
                )
                AppRoute.StatisticsRoute -> TopLevelRouteContent(
                    selectedTab = MainTab.Statistics,
                    onOpenStatisticsSettings = { statisticsBackStack.add(AppRoute.StatisticsSettingsRoute) },
                    onOpenBookStatistics = { folder -> statisticsBackStack.add(AppRoute.StatisticsBookRoute(folder)) },
                    pendingImportUri = currentPendingImportUri,
                    onPendingImportConsumed = currentOnPendingImportConsumed,
                    readerSettings = currentReaderSettings,
                    onReaderSettingsChange = currentOnReaderSettingsChange,
                    onOpenReader = ::openReader,
                    bookshelfRefreshKey = bookshelfRefreshKey,
                    dictionaryFocusRequestKey = dictionaryFocusRequestKey,
                )
                AppRoute.SettingsRoute -> TopLevelRouteContent(
                    selectedTab = MainTab.Settings,
                    pendingImportUri = currentPendingImportUri,
                    onPendingImportConsumed = currentOnPendingImportConsumed,
                    readerSettings = currentReaderSettings,
                    onReaderSettingsChange = currentOnReaderSettingsChange,
                    onOpenReader = ::openReader,
                    bookshelfRefreshKey = bookshelfRefreshKey,
                    dictionaryFocusRequestKey = dictionaryFocusRequestKey,
                    onSettingsDestination = { destination ->
                        when (destination) {
                            SettingsDestination.Anki -> openSettingsDetail(destination.toSection())
                            SettingsDestination.ReportIssue -> context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(ReportIssueUrl),
                                ),
                            )
                            else -> openSettingsDetail(destination.toSection())
                        }
                    },
                )
                AppRoute.StatisticsSettingsRoute -> StatisticsSettingsView(onClose = ::popRoute)
                is AppRoute.StatisticsBookRoute -> StatisticsBookView(folder = route.folder, onClose = ::popRoute)
                is AppRoute.SettingsDetailRoute -> SettingsDetailDestination(
                    route = route,
                    effectiveProfileName = profileState.effectiveProfile.name,
                    readerSettings = currentReaderSettingsLoadState,
                    onRetryReaderSettings = currentOnRetryReaderSettings,
                    onReaderSettingsChange = currentOnReaderSettingsChange,
                    sasayakiSettings = currentSasayakiSettingsLoader.state,
                    onRetrySasayakiSettings = currentSasayakiSettingsLoader.retry,
                    onSasayakiSettingsChange = ::updateSasayakiSettings,
                    readerFontManager = readerFontManager,
                    onClose = ::popRoute,
                    onBooksRestored = { bookshelfRefreshKey += 1 },
                    onSelectedTabChange = ::selectMainTab,
                    onOpenAnkiFormat = ::openAnkiFormat,
                    onOpenAnkiAdvanced = ::openAnkiAdvanced,
                    onOpenAnkiConnect = { settingsBackStack.add(AppRoute.AnkiConnectRoute) },
                    onOpenAnkiQueue = { settingsBackStack.add(AppRoute.AnkiQueueRoute) },
                    onOpenAcknowledgements = { settingsBackStack.add(AppRoute.SettingsDetailRoute(SettingsDetailSection.Acknowledgements)) },
                    onOpenDependencies = { settingsBackStack.add(AppRoute.SettingsDetailRoute(SettingsDetailSection.Dependencies)) },
                    onOpenTts = { settingsBackStack.add(AppRoute.TtsSettingsRoute) },
                    onOpenSync = { settingsBackStack.add(AppRoute.SyncSettingsRoute) },
                    onOpenDiagnosticsRecords = { kind -> settingsBackStack.add(AppRoute.DiagnosticsRecordsRoute(kind)) },
                )
                AppRoute.SyncSettingsRoute -> moe.antimony.hoshi.features.sync.SyncSettingsView(
                    onClose = ::popRoute,
                    onOpenQueue = { settingsBackStack.add(AppRoute.SyncQueueRoute) },
                )
                AppRoute.SyncQueueRoute -> moe.antimony.hoshi.features.sync.SyncQueueView(onClose = ::popRoute)
                is AppRoute.DiagnosticsRecordsRoute -> DiagnosticsView(
                    onClose = ::popRoute,
                    records = route.kind,
                    onOpenRecords = { kind -> settingsBackStack.add(AppRoute.DiagnosticsRecordsRoute(kind)) },
                    modifier = Modifier.fillMaxSize(),
                )
                is AppRoute.AnkiCardFormatRoute -> AnkiCardFormatView(
                    formatId = route.formatId,
                    onClose = ::popRoute,
                    onDuplicated = ::returnFromDuplicatedAnkiFormat,
                    modifier = Modifier.fillMaxSize(),
                )
                AppRoute.TtsSettingsRoute -> moe.antimony.hoshi.features.tts.TtsSettingsView(onClose = ::popRoute,
                    onOpenSection = { section -> settingsBackStack.add(when (section) {
                        moe.antimony.hoshi.features.tts.TtsSettingsSection.Voice -> AppRoute.TtsVoiceSettingsRoute
                        moe.antimony.hoshi.features.tts.TtsSettingsSection.Replacements -> AppRoute.TtsReplacementsSettingsRoute
                        moe.antimony.hoshi.features.tts.TtsSettingsSection.Reading -> AppRoute.TtsReadingSettingsRoute
                    }) })
                AppRoute.TtsVoiceSettingsRoute -> moe.antimony.hoshi.features.tts.TtsSettingsSectionView(moe.antimony.hoshi.features.tts.TtsSettingsSection.Voice, ::popRoute)
                AppRoute.TtsReplacementsSettingsRoute -> moe.antimony.hoshi.features.tts.TtsSettingsSectionView(moe.antimony.hoshi.features.tts.TtsSettingsSection.Replacements, ::popRoute)
                AppRoute.TtsReadingSettingsRoute -> moe.antimony.hoshi.features.tts.TtsSettingsSectionView(moe.antimony.hoshi.features.tts.TtsSettingsSection.Reading, ::popRoute)
                AppRoute.AnkiConnectRoute -> AnkiConnectView(onClose = ::popRoute)
                AppRoute.AnkiQueueRoute -> AnkiQueueView(onClose = ::popRoute)
                AppRoute.AnkiAdvancedRoute -> AnkiAdvancedView(
                    onClose = ::popRoute,
                    modifier = Modifier.fillMaxSize(),
                )
                is AppRoute.ReaderRoute -> {
                    ReaderRouteDestination(
                        bookId = route.bookId,
                        skipSyncOnOpen = route.skipSyncOnOpen,
                        stateHolder = readerRouteStateHolder,
                        readerSettings = currentReaderSettings,
                        onReaderSettingsChange = currentOnReaderSettingsChange,
                        onReaderKeyEventHandlerChange = currentOnReaderKeyEventHandlerChange,
                        onBookmarkSaved = readerBookmarkRefreshState::markDirty,
                        onBookLoaded = dictionarySession::clearLookup,
                        onClose = ::closeReaderRoute,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                AppRoute.MainRoute -> TopLevelRouteContent(
                    selectedTab = MainTab.Books,
                    pendingImportUri = currentPendingImportUri,
                    onPendingImportConsumed = currentOnPendingImportConsumed,
                    readerSettings = currentReaderSettings,
                    onReaderSettingsChange = currentOnReaderSettingsChange,
                    onOpenReader = ::openReader,
                    bookshelfRefreshKey = bookshelfRefreshKey,
                    dictionaryFocusRequestKey = dictionaryFocusRequestKey,
                )
            }
        }
    }
    val mainShellSceneDecorator = rememberMainShellSceneDecoratorStrategy(
        selectedTab = selectedTab,
        visibleTabs = visibleMainTabs,
        onSelectedTabChange = ::selectMainTab,
    )
    val booksEntries = rememberDecoratedNavEntries(
        backStack = booksBackStack,
        entryDecorators = rememberAppNavEntryDecorators(),
        entryProvider = entryProvider,
    )
    val dictionaryEntries = rememberDecoratedNavEntries(
        backStack = dictionaryBackStack,
        entryDecorators = rememberAppNavEntryDecorators(),
        entryProvider = entryProvider,
    )
    val settingsEntries = rememberDecoratedNavEntries(
        backStack = settingsBackStack,
        entryDecorators = rememberAppNavEntryDecorators(),
        entryProvider = entryProvider,
    )
    val statisticsEntries = rememberDecoratedNavEntries(
        backStack = statisticsBackStack,
        entryDecorators = rememberAppNavEntryDecorators(),
        entryProvider = entryProvider,
    )
    val currentEntries = when (selectedTab) {
        MainTab.Books -> booksEntries
        MainTab.Dictionary -> dictionaryEntries
        MainTab.Statistics -> statisticsEntries
        MainTab.Settings -> settingsEntries
    }

    Box(modifier) {
        RetainedTabContent(active = selectedTab == MainTab.Dictionary) {
            NavDisplay(
                entries = dictionaryEntries,
                modifier = Modifier.fillMaxSize(),
                onBack = ::popRoute,
                sceneDecoratorStrategies = listOf(mainShellSceneDecorator),
                transitionSpec = NoNavContentTransition,
                popTransitionSpec = NoNavContentTransition,
                predictivePopTransitionSpec = NoPredictiveNavContentTransition,
            )
        }
        if (selectedTab != MainTab.Dictionary) {
            NavDisplay(
                entries = currentEntries,
                modifier = Modifier.fillMaxSize(),
                onBack = ::popRoute,
                sceneDecoratorStrategies = listOf(mainShellSceneDecorator),
                transitionSpec = NoNavContentTransition,
                popTransitionSpec = NoNavContentTransition,
                predictivePopTransitionSpec = NoPredictiveNavContentTransition,
            )
        }
    }
}

@Composable
private fun rememberAppNavEntryDecorators(): List<NavEntryDecorator<NavKey>> = listOf(
    rememberSaveableStateHolderNavEntryDecorator(),
    rememberViewModelStoreNavEntryDecorator(),
)

internal class ReaderBookmarkRefreshState {
    private var dirty = false

    fun markDirty() {
        dirty = true
    }

    fun consumeDirty(): Boolean {
        val wasDirty = dirty
        dirty = false
        return wasDirty
    }
}

@Composable
private fun TopLevelRouteContent(
    selectedTab: MainTab,
    pendingImportUri: Uri?,
    onPendingImportConsumed: () -> Unit,
    readerSettings: ReaderSettings,
    onReaderSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    onOpenReader: (String, Boolean) -> Unit,
    bookshelfRefreshKey: Int,
    dictionaryFocusRequestKey: Int,
    pendingDictionaryLookupRequest: PendingDictionaryLookupRequest? = null,
    onPendingDictionaryLookupConsumed: () -> Unit = {},
    dictionarySession: DictionarySearchSession? = null,
    isActive: Boolean = true,
    onSettingsDestination: (SettingsDestination) -> Unit = {},
    onOpenStatisticsSettings: () -> Unit = {},
    onOpenBookStatistics: (String) -> Unit = {},
) {
    val layoutSpec = currentMainShellLayoutSpec()
    when (selectedTab) {
        MainTab.Books -> BookshelfView(
            pendingImportUri = pendingImportUri,
            onPendingImportConsumed = onPendingImportConsumed,
            onOpenReader = onOpenReader,
            refreshKey = bookshelfRefreshKey,
            layoutSpec = layoutSpec,
            modifier = Modifier.fillMaxSize(),
        )
        MainTab.Dictionary -> DictionarySearchView(
            session = requireNotNull(dictionarySession),
            isActive = isActive,
            readerSettings = readerSettings,
            focusRequestKey = dictionaryFocusRequestKey,
            pendingLookupRequest = pendingDictionaryLookupRequest,
            onPendingLookupConsumed = onPendingDictionaryLookupConsumed,
            modifier = Modifier.fillMaxSize(),
        )
        MainTab.Statistics -> StatisticsView(
            onOpenSettings = onOpenStatisticsSettings,
            onOpenBook = onOpenBookStatistics,
            layoutSpec = layoutSpec,
            modifier = Modifier.fillMaxSize(),
        )
        MainTab.Settings -> SettingsTab(
            modifier = Modifier.fillMaxSize(),
            layoutSpec = layoutSpec,
            onDestination = onSettingsDestination,
        )
    }
}

@Composable
private fun SettingsDetailDestination(
    route: AppRoute.SettingsDetailRoute,
    effectiveProfileName: String,
    readerSettings: SettingsLoadState<ReaderSettings>,
    onRetryReaderSettings: () -> Unit,
    onReaderSettingsChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
    sasayakiSettings: SettingsLoadState<SasayakiSettings>,
    onRetrySasayakiSettings: () -> Unit,
    onSasayakiSettingsChange: ((SasayakiSettings) -> SasayakiSettings) -> Unit,
    readerFontManager: ReaderFontManager,
    onClose: () -> Unit,
    onBooksRestored: () -> Unit,
    onSelectedTabChange: (MainTab) -> Unit,
    onOpenAnkiFormat: (String) -> Unit,
    onOpenAnkiAdvanced: () -> Unit,
    onOpenAnkiConnect: () -> Unit,
    onOpenAnkiQueue: () -> Unit,
    onOpenTts: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenDependencies: () -> Unit,
    onOpenAcknowledgements: () -> Unit,
    onOpenDiagnosticsRecords: (DiagnosticsRecordKind) -> Unit,
) {
    when (route.section) {
        SettingsDetailSection.Dictionaries -> DictionaryView(
            onClose = onClose,
            modifier = Modifier.fillMaxSize(),
        )
        SettingsDetailSection.Anki -> AnkiView(
            onClose = onClose,
            onOpenFormat = onOpenAnkiFormat,
            onOpenAdvanced = onOpenAnkiAdvanced,
            onOpenConnect = onOpenAnkiConnect,
            onOpenQueue = onOpenAnkiQueue,
            modifier = Modifier.fillMaxSize(),
        )
        SettingsDetailSection.Profiles -> ProfilesView(
            onClose = onClose,
            modifier = Modifier.fillMaxSize(),
        )
        SettingsDetailSection.Display -> DisplaySettingsScreen(
            onClose = onClose,
            modifier = Modifier.fillMaxSize(),
        )
        SettingsDetailSection.Appearance -> ReaderAppearanceScreen(
            settings = readerSettings,
            onRetrySettings = onRetryReaderSettings,
            profileName = effectiveProfileName,
            onSettingsChange = onReaderSettingsChange,
            sasayakiSettings = sasayakiSettings,
            onRetrySasayakiSettings = onRetrySasayakiSettings,
            onSasayakiSettingsChange = onSasayakiSettingsChange,
            fontManager = readerFontManager,
            onClose = onClose,
            modifier = Modifier.fillMaxSize(),
        )
        SettingsDetailSection.Behavior -> ReaderBehaviorScreen(
            settings = readerSettings,
            onRetrySettings = onRetryReaderSettings,
            onSettingsChange = onReaderSettingsChange,
            onClose = onClose,
            modifier = Modifier.fillMaxSize(),
        )
        SettingsDetailSection.Advanced -> AdvancedSettingsView(
            onOpenTts = onOpenTts,
            onOpenSync = onOpenSync,
            onClose = onClose,
            onBooksRestored = onBooksRestored,
            modifier = Modifier.fillMaxSize(),
        )
        SettingsDetailSection.Diagnostics -> DiagnosticsView(
            onClose = onClose,
            onOpenRecords = onOpenDiagnosticsRecords,
            modifier = Modifier.fillMaxSize(),
        )
        SettingsDetailSection.Acknowledgements -> AboutAcknowledgementsScreen(onClose = onClose)
        SettingsDetailSection.Dependencies -> AboutDependenciesScreen(onClose = onClose)
        SettingsDetailSection.About -> AboutScreen(
            onOpenDependencies = onOpenDependencies,
            onOpenAcknowledgements = onOpenAcknowledgements,
            onClose = onClose,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun MainTab.toRoute(): AppRoute = when (this) {
    MainTab.Books -> AppRoute.BooksRoute
    MainTab.Dictionary -> AppRoute.DictionaryRoute
    MainTab.Statistics -> AppRoute.StatisticsRoute
    MainTab.Settings -> AppRoute.SettingsRoute
}

internal fun nextDictionaryFocusRequestKey(
    selectedTab: MainTab,
    requestedTab: MainTab,
    currentKey: Int,
): Int =
    if (selectedTab == MainTab.Dictionary && requestedTab == MainTab.Dictionary) {
        currentKey + 1
    } else {
        currentKey
    }

private fun AppRoute.toMainTab(): MainTab = when (this) {
    AppRoute.MainRoute, AppRoute.BooksRoute -> MainTab.Books
    AppRoute.DictionaryRoute -> MainTab.Dictionary
    AppRoute.StatisticsRoute, AppRoute.StatisticsSettingsRoute, is AppRoute.StatisticsBookRoute -> MainTab.Statistics
    AppRoute.SettingsRoute -> MainTab.Settings
    is AppRoute.ReaderRoute -> MainTab.Books
    is AppRoute.SettingsDetailRoute, is AppRoute.DiagnosticsRecordsRoute,
    AppRoute.SyncSettingsRoute, AppRoute.SyncQueueRoute -> MainTab.Settings
    AppRoute.AnkiConnectRoute, AppRoute.AnkiQueueRoute -> MainTab.Settings
    is AppRoute.AnkiCardFormatRoute, AppRoute.AnkiAdvancedRoute, AppRoute.TtsSettingsRoute, AppRoute.TtsVoiceSettingsRoute, AppRoute.TtsReplacementsSettingsRoute, AppRoute.TtsReadingSettingsRoute -> MainTab.Settings
}

private fun SettingsDestination.toSection(): SettingsDetailSection = when (this) {
    SettingsDestination.Dictionaries -> SettingsDetailSection.Dictionaries
    SettingsDestination.Anki -> SettingsDetailSection.Anki
    SettingsDestination.Profiles -> SettingsDetailSection.Profiles
    SettingsDestination.Display -> SettingsDetailSection.Display
    SettingsDestination.Appearance -> SettingsDetailSection.Appearance
    SettingsDestination.Behavior -> SettingsDetailSection.Behavior
    SettingsDestination.Advanced -> SettingsDetailSection.Advanced
    SettingsDestination.Diagnostics -> SettingsDetailSection.Diagnostics
    SettingsDestination.About -> SettingsDetailSection.About
    SettingsDestination.ReportIssue -> error("Report issue is handled outside Navigation3.")
}
