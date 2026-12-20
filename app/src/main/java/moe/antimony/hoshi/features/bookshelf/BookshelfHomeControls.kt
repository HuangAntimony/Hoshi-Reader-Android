package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.HoshiIcons
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.features.settings.SettingsActionRow
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.ui.HoshiChoiceButtonGroup
import moe.antimony.hoshi.ui.AddFabSize
import moe.antimony.hoshi.ui.FabScrollState
import moe.antimony.hoshi.ui.HoshiAddFabVisibility
import moe.antimony.hoshi.ui.HoshiFabMenuItem
import moe.antimony.hoshi.ui.HoshiFabMenuToggle
import moe.antimony.hoshi.ui.HoshiVerticalMenu
import moe.antimony.hoshi.ui.HoshiModalBottomSheet
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline

private val BookshelfFabMargin = 16.dp
private val BookshelfFabFootprint = AddFabSize + BookshelfFabMargin
internal val BookshelfFabClearance = BookshelfFabFootprint + BookshelfFabMargin
private val VerticalToolbarMargin = 24.dp
internal val BookshelfToolbarClearance =
    FloatingToolbarDefaults.ContainerSize + FloatingToolbarDefaults.ScreenOffset * 2

// The bottom bar and selection toolbar take turns occupying the same space.
internal fun bookshelfGridBottomPadding(bottomBarHeight: Dp, inRail: Boolean): Dp =
    if (inRail) 16.dp else (BookshelfToolbarClearance - bottomBarHeight).coerceAtLeast(0.dp)

@Composable
internal fun LazyGridState.canHideFabInPlace(): Boolean {
    val footprint = with(LocalDensity.current) { BookshelfFabFootprint.roundToPx() }
    val overlaps by remember(this, footprint) {
        derivedStateOf {
            if (canScrollBackward || canScrollForward) return@derivedStateOf false
            val layout = layoutInfo
            layout.visibleItemsInfo.any {
                it.offset.y + it.size.height > layout.viewportEndOffset - footprint
            }
        }
    }
    return overlaps
}

// A full single page consumes no scroll distance. Let swipes reveal its last
// row or bring the button back without moving the grid or consuming the gesture.
@Composable
internal fun Modifier.singlePageFabScroll(fab: FabScrollState): Modifier {
    val threshold = with(LocalDensity.current) { FloatingToolbarDefaults.ScrollDistanceThreshold.toPx() }
    val expanded = fab.expanded
    return nestedScroll(remember(fab, expanded, threshold) {
        object : NestedScrollConnection {
            private var distance = 0f

            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    val delta = if (expanded) -available.y else available.y
                    distance = (distance + delta).coerceAtLeast(0f)
                    if (distance >= threshold) fab.expanded = !expanded
                }
                return Offset.Zero
            }
        }
    })
}

@Composable
internal fun BookshelfAddMenu(
    inRail: Boolean,
    visible: Boolean,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
    onCreateShelf: (() -> Unit)?,
) {
    fun choose(action: () -> Unit) {
        onExpandedChange(false)
        action()
    }
    if (inRail) {
        if (expanded) HoshiModalBottomSheet(onDismissRequest = { onExpandedChange(false) }) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(stringResource(R.string.bookshelf_add_to_library), style = MaterialTheme.typography.titleLarge)
                SettingsGroup {
                    SettingsActionRow(stringResource(R.string.bookshelf_import_files), leadingContent = {
                        Icon(Icons.Rounded.FileOpen, null)
                    }) { choose(onImportFiles) }
                    SettingsActionRow(stringResource(R.string.bookshelf_import_folder), leadingContent = {
                        Icon(Icons.Rounded.FolderOpen, null)
                    }) { choose(onImportFolder) }
                    if (onCreateShelf != null) {
                        SettingsActionRow(stringResource(R.string.bookshelf_new_shelf), leadingContent = {
                            Icon(Icons.Rounded.CreateNewFolder, null)
                        }) { choose(onCreateShelf) }
                    }
                }
            }
        }
        return
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        if (expanded) {
            Spacer(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { onExpandedChange(false) } })
        }
        FloatingActionButtonMenu(
            expanded = expanded,
            button = {
                HoshiAddFabVisibility(visible) {
                    HoshiFabMenuToggle(
                        expanded, R.string.bookshelf_add_to_library, Icons.Rounded.Add,
                        medium = true,
                    ) {
                        if (visible) onExpandedChange(!expanded)
                    }
                }
            },
        ) {
            HoshiFabMenuItem(R.string.bookshelf_import_files, Icons.Rounded.FileOpen, expanded) { choose(onImportFiles) }
            HoshiFabMenuItem(R.string.bookshelf_import_folder, Icons.Rounded.FolderOpen, expanded) { choose(onImportFolder) }
            if (onCreateShelf != null) {
                HoshiFabMenuItem(R.string.bookshelf_new_shelf, Icons.Rounded.CreateNewFolder, expanded) { choose(onCreateShelf) }
            }
        }
    }
}

internal const val BookshelfSelectionToolbarTag = "bookshelf-selection-toolbar"

private enum class SelectionMenu { Move, Mark }

@Composable
internal fun BookshelfSelectionToolbar(
    state: BookshelfUiState,
    vertical: Boolean,
    canMoveTo: (String?) -> Boolean,
    onMove: (String?) -> Unit,
    onCreateShelf: () -> Unit,
    onSetSeries: () -> Unit,
    onMark: (BookshelfMarkAction) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val selected = state.selectedBookIds
    var menu by rememberSaveable { mutableStateOf<SelectionMenu?>(null) }
    var confirmUnread by rememberSaveable { mutableStateOf(false) }
    val canMarkRead = selected.any { BookshelfMarkAction.Read.appliesTo(state.bookReadingStateById[it]) }
    val canMarkUnread = selected.any { BookshelfMarkAction.Unread.appliesTo(state.bookReadingStateById[it]) }
    val editDate = selected.singleOrNull()?.let { id -> state.bookEntries.find { it.metadata.id == id }?.metadata?.completed?.value } != null
    val menuAnchor = if (vertical) MenuAnchorPosition.Start else MenuAnchorPosition.Above
    val eInk = LocalHoshiEInkMode.current
    val colors = if (eInk) FloatingToolbarDefaults.standardFloatingToolbarColors()
        else FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    val dividerColor = if (eInk) colors.toolbarContentColor else MaterialTheme.colorScheme.outline
    val deleteColor = if (eInk) colors.toolbarContentColor else MaterialTheme.colorScheme.error
    val actions: @Composable () -> Unit = {
        Box {
            IconButton(onClick = { menu = SelectionMenu.Move }) {
                Icon(HoshiIcons.MoveToShelf, stringResource(R.string.bookshelf_move))
            }
            HoshiVerticalMenu(menu == SelectionMenu.Move, onDismissRequest = { menu = null }, anchor = menuAnchor) {
                MoveDestinationItems(
                    shelves = state.shelves,
                    canMoveTo = canMoveTo,
                    onMove = { name -> menu = null; onMove(name) },
                    onCreateShelf = { menu = null; onCreateShelf() },
                )
            }
        }
        IconButton(onClick = onSetSeries) {
            Icon(Icons.Rounded.CollectionsBookmark, stringResource(R.string.bookshelf_set_series))
        }
        Box {
            IconButton(enabled = canMarkRead || canMarkUnread || editDate, onClick = { menu = SelectionMenu.Mark }) {
                Icon(Icons.Rounded.TaskAlt, stringResource(R.string.bookshelf_mark))
            }
            HoshiVerticalMenu(menu == SelectionMenu.Mark, onDismissRequest = { menu = null }, anchor = menuAnchor) {
                ReadingStateActions(canMarkRead, canMarkUnread, editDate) { action ->
                    menu = null
                    if (action == BookshelfMarkAction.Read) onMark(action) else confirmUnread = true
                }
            }
        }
        IconButton(
            colors = IconButtonDefaults.iconButtonColors(contentColor = deleteColor),
            onClick = onDelete,
        ) {
            Icon(Icons.Rounded.Delete, stringResource(R.string.action_delete))
        }
    }
    val count: @Composable () -> Unit = {
        Box(Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp), contentAlignment = Alignment.Center) {
            Text(selected.size.toString(), style = MaterialTheme.typography.titleMedium, maxLines = 1)
        }
    }
    val toolbar = modifier
        .padding(if (vertical) VerticalToolbarMargin else FloatingToolbarDefaults.ScreenOffset)
        // Like Material Surface, hit-test the whole bar without adding a click action or ripple.
        .pointerInput(Unit) {}
        .testTag(BookshelfSelectionToolbarTag)
        .hoshiContainerOutline(FloatingToolbarDefaults.ContainerShape)
    // Keep the first button at the start of the main slot. Material balances
    // toolbar padding using that button's minimum touch target alignment lines.
    if (vertical) {
        VerticalFloatingToolbar(
            expanded = true,
            modifier = toolbar,
            colors = colors,
            leadingContent = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    count()
                    HorizontalDivider(Modifier.width(24.dp), color = dividerColor)
                }
            },
        ) {
            Column(Modifier.verticalScroll(rememberScrollState())) { actions() }
        }
    } else {
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = toolbar,
            colors = colors,
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    count()
                    VerticalDivider(Modifier.height(24.dp), color = dividerColor)
                }
            },
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState())) { actions() }
        }
    }
    if (confirmUnread) {
        val count = selected.count { BookshelfMarkAction.Unread.appliesTo(state.bookReadingStateById[it]) }
        HoshiRemovalDialog(
            title = pluralStringResource(R.plurals.bookshelf_bulk_mark_unread_title, count, count),
            message = stringResource(R.string.bookshelf_bulk_unread_confirmation),
            label = stringResource(R.string.bookshelf_mark_unread),
            enabled = count > 0,
            onDismiss = { confirmUnread = false },
            onConfirm = { onMark(BookshelfMarkAction.Unread) },
        )
    }
}

@Composable
internal fun BookshelfViewSheet(
    settings: BookshelfSettings,
    onDismiss: () -> Unit,
    onSettingsChange: ((BookshelfSettings) -> BookshelfSettings) -> Unit,
) {
    HoshiModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Text(stringResource(R.string.bookshelf_view_options), style = MaterialTheme.typography.titleLarge)
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                ViewChoice(R.string.bookshelf_home_layout, BookshelfHomeLayout.entries, settings.homeLayout, {
                    when (it) {
                        BookshelfHomeLayout.Grid -> R.string.bookshelf_home_layout_grid
                        BookshelfHomeLayout.List -> R.string.bookshelf_home_layout_list
                        BookshelfHomeLayout.Spines -> R.string.bookshelf_home_layout_spines
                    }
                }) { value -> onSettingsChange { it.copy(homeLayout = value) } }
                ViewChoice(R.string.bookshelf_sort_books, BookSortOption.entries, settings.sortOption, {
                    if (it == BookSortOption.Recent) R.string.bookshelf_sort_recent else R.string.bookshelf_sort_title
                }) { value -> onSettingsChange { it.copy(sortOption = value) } }
                ViewChoice(R.string.bookshelf_sort_direction, BookSortDirection.entries, settings.sortDirection, {
                    when (it) {
                        BookSortDirection.Ascending -> R.string.sort_ascending
                        BookSortDirection.Descending -> R.string.sort_descending
                    }
                }) { direction -> onSettingsChange { it.withSortDirection(direction) } }
                ViewChoice(R.string.bookshelf_covers, BookshelfCoverMode.entries, settings.coverMode, {
                    when (it) {
                        BookshelfCoverMode.Show -> R.string.bookshelf_cover_mode_show
                        BookshelfCoverMode.Blur -> R.string.bookshelf_cover_mode_blur
                        BookshelfCoverMode.Hide -> R.string.bookshelf_cover_mode_hide
                    }
                }) { value -> onSettingsChange { it.copy(coverMode = value) } }
                ViewToggle(R.string.bookshelf_reading_shelf, settings.showReading) {
                    onSettingsChange { it.copy(showReading = !it.showReading) }
                }
                ViewToggle(R.string.bookshelf_series_shelf, settings.showSeries) {
                    onSettingsChange { it.copy(showSeries = !it.showSeries) }
                }
                ViewToggle(R.string.bookshelf_completed_shelf, settings.showCompleted) {
                    onSettingsChange { it.copy(showCompleted = !it.showCompleted) }
                }
            }
        }
    }
}

@Composable
private fun <T> ViewChoice(@StringRes title: Int, values: List<T>, selected: T, label: (T) -> Int, onSelect: (T) -> Unit) {
    Text(stringResource(title), Modifier.padding(top = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.titleSmall)
    HoshiChoiceButtonGroup(
        labels = values.map { stringResource(label(it)) },
        selectedIndex = values.indexOf(selected),
        onSelected = { onSelect(values[it]) },
    )
}

@Composable
private fun ViewToggle(@StringRes label: Int, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = { onToggle() }).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
