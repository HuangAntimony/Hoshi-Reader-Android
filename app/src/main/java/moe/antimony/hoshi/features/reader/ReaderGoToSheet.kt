package moe.antimony.hoshi.features.reader

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubContentsEntry
import moe.antimony.hoshi.epub.ReaderHighlight
import moe.antimony.hoshi.features.settings.SettingsLazyRow
import moe.antimony.hoshi.ui.HoshiLoadingIndicator
import moe.antimony.hoshi.ui.HoshiSearchHeader
import moe.antimony.hoshi.ui.HoshiSearchInput
import moe.antimony.hoshi.ui.SearchHeaderTransition
import moe.antimony.hoshi.ui.rememberInitiallyCenteredLazyListState
import moe.antimony.hoshi.ui.rememberSyncedTextFieldState
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.withErrorDetails

internal enum class ReaderGoToTab(@get:StringRes val labelRes: Int) {
    Chapters(R.string.reader_chapters),
    Highlights(R.string.reader_highlights),
    Gallery(R.string.reader_gallery),
}

internal fun readerGoToDefaultTab(): ReaderGoToTab = ReaderGoToTab.Chapters

@Composable
internal fun ReaderGoToSheet(
    book: EpubBook,
    contentLanguageProfile: ContentLanguageProfile,
    currentPosition: ReaderChapterPosition,
    progressDisplay: ReaderProgressDisplay,
    highlights: List<ReaderHighlight>,
    selectedTab: ReaderGoToTab,
    onSelectedTabChange: (ReaderGoToTab) -> Unit,
    onChapterJump: (ReaderChapterPosition, String?) -> Unit,
    onCharacterJump: (Int) -> Unit,
    onSearchResultJump: (ReaderSearchResult) -> Unit,
    onHighlightJump: (ReaderHighlight) -> Unit,
    onHighlightDelete: (ReaderHighlight) -> Unit,
    onGalleryImageSelected: (String) -> Unit,
    onDismiss: () -> Unit,
    pageIndex: ReaderPageIndex? = null,
) {
    var showJumpDialog by remember { mutableStateOf(false) }
    val searchEngine = remember(book) { ReaderSearchEngine(book) }
    var search by remember(book) { mutableStateOf<ReaderSearchSheetState?>(null) }

    ReaderBottomPanel(
        onDismiss = onDismiss,
        allowHalfHeight = false,
    ) {
        HoshiSearchHeader(
            search = search,
            // Keep the sheet header's measurement independent of the changing keyboard inset.
            modifier = Modifier.wrapContentHeight(Alignment.Top, unbounded = true),
        ) { state, transition ->
            if (state == null) {
                ReaderGoToBookHeader(
                    book = book,
                    currentPosition = currentPosition,
                    progressDisplay = progressDisplay,
                    onJumpToCharacter = { showJumpDialog = true },
                    searchButton = {
                        transition.SearchButton(stringResource(R.string.reader_search_in_book)) {
                            search = ReaderSearchSheetState()
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            } else {
                ReaderBookSearchInput(
                    searchState = state,
                    contentLanguageProfile = contentLanguageProfile,
                    onClose = { search = null },
                    transition = transition,
                )
            }
        }

        // Keep the pager and its scroll positions, but skip measuring hidden lists as the IME moves.
        val pagerModifier = if (search == null) Modifier.weight(1f) else Modifier.layout { _, _ -> layout(0, 0) {} }
        Column(pagerModifier) {
            val tabs = ReaderGoToTab.entries
            val pager = rememberReaderSheetPager(tabs, selectedTab, onSelectedTabChange)
            ReaderSheetTabPager(
                tabs = tabs, pager = pager, labelRes = { it.labelRes },
                labelStyle = MaterialTheme.typography.labelLarge, selectedWeight = FontWeight.Bold,
                unselectedColor = hoshiSurfaces.muted,
            ) { tab ->
                when (tab) {
                    ReaderGoToTab.Chapters -> ReaderGoToChaptersTab(
                        pageIndex = pageIndex,
                        book = book,
                        currentPosition = currentPosition,
                        progressDisplay = progressDisplay,
                        onJump = onChapterJump,
                        modifier = Modifier.fillMaxSize(),
                    )
                    ReaderGoToTab.Highlights -> ReaderGoToHighlightsTab(
                        progressDisplay = progressDisplay,
                        pageIndex = pageIndex,
                        book = book,
                        highlights = highlights,
                        onJump = onHighlightJump,
                        onDelete = onHighlightDelete,
                        modifier = Modifier.fillMaxSize(),
                    )
                    ReaderGoToTab.Gallery -> ReaderGalleryTab(
                        book = book,
                        onImageSelected = onGalleryImageSelected,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        search?.let { state ->
            ReaderBookSearchResults(
                searchState = state,
                searchEngine = searchEngine,
                progressDisplay = progressDisplay,
                totalCharacters = book.bookInfo.characterCount,
                pageIndex = pageIndex,
                onJump = onSearchResultJump,
            )
        }
    }

    if (showJumpDialog) {
        JumpToCharacterDialog(
            totalCharacters = book.bookInfo.characterCount,
            progressDisplay = progressDisplay,
            onDismiss = { showJumpDialog = false },
            onConfirm = { count ->
                showJumpDialog = false
                onCharacterJump(count)
            },
        )
    }
}

internal class ReaderSearchSheetState {
    var query by mutableStateOf("")
    var submittedQuery by mutableStateOf("")
    var results by mutableStateOf(emptyList<ReaderSearchResult>())
    var searching by mutableStateOf(false)
    var failure by mutableStateOf<Throwable?>(null)
    var searchNonce by mutableIntStateOf(0)

    fun updateQuery(value: String) {
        query = value
        if (!readerSearchQueryHasMatchableText(value)) {
            clearSubmittedSearch()
        }
    }

    fun submitQuery() {
        if (!readerSearchQueryHasMatchableText(query)) {
            clearSubmittedSearch()
            return
        }
        submittedQuery = query
        searching = true
        failure = null
        searchNonce += 1
    }

    private fun clearSubmittedSearch() {
        submittedQuery = ""
        results = emptyList()
        searching = false
        failure = null
    }
}

@Composable
private fun ReaderBookSearchInput(
    searchState: ReaderSearchSheetState,
    contentLanguageProfile: ContentLanguageProfile,
    onClose: () -> Unit,
    transition: SearchHeaderTransition,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scrollState = rememberScrollState()
    val field = rememberSyncedTextFieldState(searchState.query, searchState::updateQuery, scrollState)

    fun focusSearch() {
        readerSearchActivationAction(
            requestFocus = { focusRequester.requestFocus() },
            showKeyboard = { keyboard?.show() },
        )
    }
    fun submit() {
        readerSearchImeAction(
            onSearch = searchState::submitQuery,
            clearFocus = { focusManager.clearFocus() },
            hideKeyboard = { keyboard?.hide() },
        )
    }
    fun close() {
        focusManager.clearFocus()
        keyboard?.hide()
        onClose()
    }
    BackHandler(onBack = ::close)
    LaunchedEffect(Unit) { focusSearch() }

    HoshiSearchInput(
        state = field,
        contentLanguageProfile = contentLanguageProfile,
        placeholder = stringResource(R.string.reader_search_in_book),
        onSubmit = ::submit,
        onClear = {
            searchState.updateQuery("")
            focusSearch()
        },
        onClose = ::close,
        containerColor = hoshiSurfaces.group,
        scrollState = scrollState,
        transition = transition,
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && event.key == Key.Enter) {
                    submit()
                    true
                } else false
            },
    )
}

@Composable
private fun ColumnScope.ReaderBookSearchResults(
    searchState: ReaderSearchSheetState,
    searchEngine: ReaderSearchEngine,
    progressDisplay: ReaderProgressDisplay,
    totalCharacters: Int,
    pageIndex: ReaderPageIndex?,
    onJump: (ReaderSearchResult) -> Unit,
) {
    val query = searchState.submittedQuery
    if (query.isEmpty()) return

    LaunchedEffect(searchEngine, searchState.searchNonce, query) {
        when (val searchResult = loadReaderSearchResults { withContext(Dispatchers.IO) { searchEngine.search(query) } }) {
            is ReaderSearchLoadResult.Success -> {
                searchState.results = searchResult.value
                searchState.searching = false
            }
            is ReaderSearchLoadResult.Failure -> {
                searchState.results = emptyList()
                searchState.searching = false
                searchState.failure = searchResult.cause
            }
        }
    }

    ReaderSearchResultsContent(
        pageIndex = pageIndex,
        searching = searchState.searching,
        failure = searchState.failure,
        results = searchState.results,
        progressDisplay = progressDisplay,
        totalCharacters = totalCharacters,
        onJump = onJump,
        modifier = Modifier.weight(1f),
    )
}

@Composable
private fun ReaderSearchResultsContent(
    searching: Boolean,
    failure: Throwable?,
    results: List<ReaderSearchResult>,
    progressDisplay: ReaderProgressDisplay,
    totalCharacters: Int,
    onJump: (ReaderSearchResult) -> Unit,
    modifier: Modifier = Modifier,
    pageIndex: ReaderPageIndex? = null,
) {
    val resultsByChapter = remember(results) { results.groupBy { it.chapterIndex } }
    when {
        searching -> ReaderGoToLoadingState(modifier = modifier)
        failure != null -> Box(
            modifier = modifier.fillMaxSize().padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            ReaderSheetErrorMessage(stringResource(R.string.reader_search_failed).withErrorDetails(failure))
        }
        results.isEmpty() -> ReaderGoToEmptyState(
            icon = Icons.Rounded.Search,
            text = stringResource(R.string.reader_no_search_results),
            modifier = modifier,
        )
        else -> LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = contentsArrangement(),
        ) {
            resultsByChapter.forEach { (_, chapterResults) ->
                val label = chapterResults.first().chapterLabel
                item {
                    ReaderContentsSectionHeading(
                        title = label.ifBlank { stringResource(R.string.reader_untitled_chapter) },
                        detail = pluralStringResource(
                            R.plurals.reader_search_result_count,
                            chapterResults.size,
                            chapterResults.size,
                        ),
                    )
                }
                contentsItems(chapterResults) { _, result, shapes ->
                    ReaderSearchResultRow(
                        shapes = shapes,
                        pageIndex = pageIndex,
                        result = result,
                        progressDisplay = progressDisplay,
                        totalCharacters = totalCharacters,
                        chapterLabel = label.ifBlank { stringResource(R.string.reader_untitled_chapter) },
                        onClick = { onJump(result) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderSearchResultRow(
    shapes: ListItemShapes,
    result: ReaderSearchResult,
    progressDisplay: ReaderProgressDisplay,
    totalCharacters: Int,
    chapterLabel: String,
    onClick: () -> Unit,
    pageIndex: ReaderPageIndex? = null,
) {
    val positionText = progressDisplay.countWithPercentText(
        result.character,
        totalCharacters,
        pageIndex?.pageAt(result.character, result.chapterIndex)?.toString(),
    )
    SegmentedListItem(
        onClick = onClick,
        shapes = shapes,
        colors = ListItemDefaults.segmentedColors(containerColor = hoshiSurfaces.group),
        modifier = Modifier.semantics { contentDescription = "$chapterLabel $positionText ${result.snippet}" },
        supportingContent = { Text(positionText, style = MaterialTheme.typography.labelMedium) },
    ) {
        Text(result.highlightedSnippet(), style = MaterialTheme.typography.bodyLarge, maxLines = 4)
    }
}

@Composable
private fun ReaderSearchResult.highlightedSnippet() =
    buildAnnotatedString {
        val start = snippet.codePointIndex(snippetMatchStart)
        val end = snippet.codePointIndex(snippetMatchEnd)
        append(snippet.substring(0, start))
        withStyle(
            SpanStyle(
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                background = MaterialTheme.colorScheme.tertiaryContainer,
                fontWeight = FontWeight.Bold,
            ),
        ) {
            append(snippet.substring(start, end))
        }
        append(snippet.substring(end))
    }

@Composable
private fun ReaderGoToChaptersTab(
    book: EpubBook,
    currentPosition: ReaderChapterPosition,
    progressDisplay: ReaderProgressDisplay,
    onJump: (ReaderChapterPosition, String?) -> Unit,
    modifier: Modifier = Modifier,
    pageIndex: ReaderPageIndex? = null,
) {
    val currentCharacter = book.characterCountAt(currentPosition.index, currentPosition.progress)
    val rows = book.contentsEntries
    val currentIndex = remember(book, currentCharacter) { readerCurrentChapterRowIndex(rows, currentCharacter) }
    val centeredListState = rememberInitiallyCenteredLazyListState(
        targetIndex = currentIndex,
        itemCount = rows.size,
    )
    LazyColumn(
        state = centeredListState.listState,
        userScrollEnabled = centeredListState.contentVisible,
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (centeredListState.contentVisible) 1f else 0f),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = contentsArrangement(),
    ) {
        contentsItems(rows, highlightedIndex = currentIndex) { index, row, shapes ->
            ReaderChapterListRow(
                shapes = shapes,
                title = row.label.ifBlank { stringResource(R.string.reader_untitled_chapter) },
                positionText = row.characterStart?.let { count ->
                    pageIndex?.pageAt(count, row.spineIndex, preferSpineStart = true)?.toString()
                        ?: progressDisplay.countText(count)
                },
                depth = row.depth,
                isCurrent = index == currentIndex,
                onClick = {
                    onJump(ReaderChapterPosition(index = row.spineIndex, progress = 0.0), row.fragment)
                },
            )
        }
    }
}

internal fun readerCurrentChapterRowIndex(rows: List<EpubContentsEntry>, currentCharacter: Int): Int? =
    rows.indexOfLast { (it.characterStart ?: Int.MAX_VALUE) <= currentCharacter }.takeIf { it >= 0 }

@Composable
private fun ReaderGoToHighlightsTab(
    book: EpubBook,
    progressDisplay: ReaderProgressDisplay,
    highlights: List<ReaderHighlight>,
    onJump: (ReaderHighlight) -> Unit,
    onDelete: (ReaderHighlight) -> Unit,
    modifier: Modifier = Modifier,
    pageIndex: ReaderPageIndex? = null,
) {
    val sections = remember(book, highlights) { ReaderHighlightSections.sections(book, highlights) }
    val formatter = remember {
        DateTimeFormatter
            .ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(Locale.getDefault())
            .withZone(ZoneId.systemDefault())
    }
    if (highlights.isEmpty()) {
        ReaderGoToEmptyState(
            icon = Icons.Rounded.BorderColor,
            text = stringResource(R.string.reader_no_highlights),
            modifier = modifier,
        )
    } else {
        LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = contentsArrangement(),
        ) {
            sections.forEach { section ->
                item {
                    ReaderContentsSectionHeading(
                        title = section.label.ifBlank { stringResource(R.string.reader_untitled_chapter) },
                    )
                }
                contentsItems(section.highlights) { _, highlight, shapes ->
                    ReaderHighlightRow(
                        shapes = shapes,
                        highlight = highlight,
                        createdAtText = highlight.createdAtDisplayText(formatter),
                        positionText = pageIndex?.pageAt(highlight.character)?.toString() ?: progressDisplay.countText(highlight.character),
                        onJump = { onJump(highlight) },
                        onDelete = { onDelete(highlight) },
                    )
                }
            }
        }
    }
}

// In E-ink mode the gap belongs inside each row's outline.
@Composable
private fun contentsArrangement(): Arrangement.Vertical =
    if (LocalHoshiEInkMode.current) Arrangement.Top else Arrangement.spacedBy(ListItemDefaults.SegmentedGap)

private fun <T> LazyListScope.contentsItems(
    rows: List<T>,
    highlightedIndex: Int? = null,
    content: @Composable (Int, T, ListItemShapes) -> Unit,
) {
    itemsIndexed(rows) { index, row ->
        SettingsLazyRow(index, rows.size, highlightedIndex) { shapes -> content(index, row, shapes) }
    }
}

@Composable
private fun ReaderContentsSectionHeading(title: String, detail: String? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, end = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
        )
        if (detail != null) {
            Text(text = detail, style = MaterialTheme.typography.labelMedium, color = hoshiSurfaces.muted)
        }
    }
}

@Composable
internal fun ReaderGoToEmptyState(
    icon: ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            ) {
                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.padding(12.dp))
            }
            Text(
                text = text,
                color = hoshiSurfaces.muted,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
private fun ReaderGoToLoadingState(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HoshiLoadingIndicator(modifier = Modifier.size(20.dp))
            Text(
                text = stringResource(R.string.reader_searching),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

private fun String.codePointIndex(codePointOffset: Int): Int =
    offsetByCodePoints(0, codePointOffset.coerceIn(0, codePointCount(0, length)))

internal fun readerSearchImeAction(
    onSearch: () -> Unit,
    clearFocus: () -> Unit,
    hideKeyboard: () -> Unit,
) {
    onSearch()
    clearFocus()
    hideKeyboard()
}

internal fun readerSearchActivationAction(
    requestFocus: () -> Unit,
    showKeyboard: () -> Unit,
) {
    requestFocus()
    showKeyboard()
}

internal fun readerJumpImeAction(
    input: String,
    totalCharacters: Int,
    progressDisplay: ReaderProgressDisplay,
    onConfirm: (Int) -> Unit,
    hideKeyboard: () -> Unit,
): Boolean {
    val target = readerJumpTargetFromInput(
        input = input,
        totalCharacters = totalCharacters,
        progressDisplay = progressDisplay,
    ) ?: return false
    onConfirm(target)
    hideKeyboard()
    return true
}

internal fun readerJumpTargetFromInput(
    input: String,
    totalCharacters: Int,
    progressDisplay: ReaderProgressDisplay,
): Int? {
    val parsed = input.filter(Char::isDigit).toIntOrNull() ?: return null
    return progressDisplay.rawTargetFromDisplayCount(
        displayCount = parsed,
        totalCharacters = totalCharacters,
    )
}
