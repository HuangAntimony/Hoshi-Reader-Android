package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import moe.antimony.hoshi.ui.hoshiContentKeyboardOptions
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.ui.rememberInitiallyCenteredLazyListState
import moe.antimony.hoshi.ui.rememberSyncedTextFieldState
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.withErrorDetails

internal enum class ReaderGoToTab {
    Chapters,
    Highlights,
    Gallery,
    Search,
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
    val searchState = remember(book) { ReaderSearchSheetState() }
    val searchEngine = remember(book) { ReaderSearchEngine(book) }

    LaunchedEffect(book, searchState.searchNonce) {
        if (searchState.searchNonce == searchState.handledSearchNonce) {
            return@LaunchedEffect
        }
        searchState.handledSearchNonce = searchState.searchNonce
        val captured = searchState.submittedQuery
        if (!readerSearchQueryHasMatchableText(captured)) {
            searchState.clearSubmittedSearch()
            return@LaunchedEffect
        }
        searchState.searching = true
        searchState.failure = null
        when (val searchResult = loadReaderSearchResults { withContext(Dispatchers.IO) { searchEngine.search(captured) } }) {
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

    ReaderBottomPanel(
        sheetStyle = readerSheetStyle(),
        onDismiss = onDismiss,
        allowHalfHeight = false,
    ) {
        ReaderGoToBookHeader(
            book = book,
            currentPosition = currentPosition,
            progressDisplay = progressDisplay,
            onJumpToCharacter = { showJumpDialog = true },
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        ReaderGoToTabs(
            selectedTab = selectedTab,
            onSelectedTabChange = onSelectedTabChange,
        )
        when (selectedTab) {
            ReaderGoToTab.Chapters -> ReaderGoToChaptersTab(
                pageIndex = pageIndex,
                book = book,
                currentPosition = currentPosition,
                progressDisplay = progressDisplay,
                onJump = onChapterJump,
                modifier = Modifier.weight(1f),
            )
            ReaderGoToTab.Highlights -> ReaderGoToHighlightsTab(
                progressDisplay = progressDisplay,
                pageIndex = pageIndex,
                book = book,
                highlights = highlights,
                onJump = onHighlightJump,
                onDelete = onHighlightDelete,
                modifier = Modifier.weight(1f),
            )
            ReaderGoToTab.Search -> ReaderSearchTab(
                pageIndex = pageIndex,
                searchState = searchState,
                contentLanguageProfile = contentLanguageProfile,
                progressDisplay = progressDisplay,
                totalCharacters = book.bookInfo.characterCount,
                onJump = onSearchResultJump,
                modifier = Modifier.weight(1f),
            )
            ReaderGoToTab.Gallery -> ReaderGalleryTab(
                book = book,
                onImageSelected = onGalleryImageSelected,
                modifier = Modifier.weight(1f),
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
    var searchNonce by mutableStateOf(0)
    var handledSearchNonce by mutableStateOf(0)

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
        searchNonce += 1
    }

    fun clearSubmittedSearch() {
        submittedQuery = ""
        results = emptyList()
        searching = false
        failure = null
    }
}

@Composable
private fun ReaderGoToTabs(
    selectedTab: ReaderGoToTab,
    onSelectedTabChange: (ReaderGoToTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        PrimaryScrollableTabRow(
            selectedTabIndex = selectedTab.ordinal,
            minTabWidth = maxWidth / ReaderGoToTab.entries.size,
            edgePadding = 0.dp,
            containerColor = Color.Transparent,
        ) {
            ReaderGoToTab.entries.forEach { tab ->
                val label = when (tab) {
                    ReaderGoToTab.Chapters -> R.string.reader_chapters
                    ReaderGoToTab.Highlights -> R.string.reader_highlights
                    ReaderGoToTab.Gallery -> R.string.reader_gallery
                    ReaderGoToTab.Search -> R.string.reader_search
                }
                Tab(
                    selected = tab == selectedTab,
                    onClick = { onSelectedTabChange(tab) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    selectedContentColor = MaterialTheme.colorScheme.primary,
                    unselectedContentColor = hoshiSurfaces.muted,
                ) {
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (tab == selectedTab) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderSearchTab(
    searchState: ReaderSearchSheetState,
    contentLanguageProfile: ContentLanguageProfile,
    progressDisplay: ReaderProgressDisplay,
    totalCharacters: Int,
    onJump: (ReaderSearchResult) -> Unit,
    modifier: Modifier = Modifier,
    pageIndex: ReaderPageIndex? = null,
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        readerSearchTabActivationAction(
            requestFocus = { focusRequester.requestFocus() },
            showKeyboard = { keyboardController?.show() },
        )
    }

    Column(modifier = modifier.fillMaxWidth()) {
        ReaderBookSearchField(
            query = searchState.query,
            contentLanguageProfile = contentLanguageProfile,
            onQueryChange = searchState::updateQuery,
            onSearch = {
                readerSearchImeAction(
                    onSearch = searchState::submitQuery,
                    clearFocus = { focusManager.clearFocus() },
                    hideKeyboard = { keyboardController?.hide() },
                )
            },
            focusRequester = focusRequester,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        ReaderSearchResultsContent(
            pageIndex = pageIndex,
            query = searchState.submittedQuery,
            searching = searchState.searching,
            failure = searchState.failure,
            results = searchState.results,
            progressDisplay = progressDisplay,
            totalCharacters = totalCharacters,
            onJump = onJump,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ReaderBookSearchField(
    query: String,
    contentLanguageProfile: ContentLanguageProfile,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val fieldScrollState = rememberScrollState()
    val fieldState = rememberSyncedTextFieldState(
        value = query,
        onValueChange = onQueryChange,
        scrollState = fieldScrollState,
    )

    OutlinedTextField(
        state = fieldState,
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyUp && event.key == Key.Enter) {
                    onSearch()
                    true
                } else {
                    false
                }
            },
        placeholder = { Text(stringResource(R.string.reader_search_in_book)) },
        trailingIcon = {
            FilledIconButton(onClick = onSearch, enabled = readerSearchQueryHasMatchableText(query)) {
                Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.reader_search))
            }
        },
        shape = MaterialTheme.shapes.extraLarge,
        colors = hoshiOutlinedTextFieldColors().copy(
            focusedContainerColor = hoshiSurfaces.group,
            unfocusedContainerColor = hoshiSurfaces.group,
        ),
        lineLimits = hoshiSingleLineTextFieldLineLimits(),
        scrollState = fieldScrollState,
        keyboardOptions = hoshiContentKeyboardOptions(contentLanguageProfile, imeAction = ImeAction.Search),
        onKeyboardAction = { onSearch() },
    )
}

@Composable
private fun ReaderSearchResultsContent(
    query: String,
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
        !readerSearchQueryHasMatchableText(query) -> ReaderGoToEmptyState(
            icon = Icons.Rounded.Search,
            text = stringResource(R.string.reader_search_empty_prompt),
            modifier = modifier,
        )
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
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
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
                itemsIndexed(chapterResults) { index, result ->
                    ReaderSearchResultRow(
                        shapes = ListItemDefaults.segmentedShapes(index, chapterResults.size),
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
        modifier = Modifier
            .hoshiContainerOutline(shapes.shape)
            .semantics { contentDescription = "$chapterLabel $positionText ${result.snippet}" },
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
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        itemsIndexed(rows) { index, row ->
            ReaderChapterListRow(
                shapes = ListItemDefaults.segmentedShapes(index, rows.size),
                pageIndex = pageIndex,
                row = row,
                isCurrent = index == currentIndex,
                progressDisplay = progressDisplay,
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
            icon = Icons.Rounded.Edit,
            text = stringResource(R.string.reader_no_highlights),
            modifier = modifier,
        )
    } else {
        LazyColumn(
            modifier = modifier.fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            sections.forEach { section ->
                item {
                    ReaderContentsSectionHeading(
                        title = section.label.ifBlank { stringResource(R.string.reader_untitled_chapter) },
                    )
                }
                itemsIndexed(section.highlights) { index, highlight ->
                    ReaderHighlightRow(
                        shapes = ListItemDefaults.segmentedShapes(index, section.highlights.size),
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
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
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

internal fun readerSearchTabActivationAction(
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
