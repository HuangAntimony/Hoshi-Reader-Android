package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal object BookshelfInkMotion : MotionScheme {
    override fun <T> defaultSpatialSpec() = snap<T>()
    override fun <T> fastSpatialSpec() = snap<T>()
    override fun <T> slowSpatialSpec() = snap<T>()
    override fun <T> defaultEffectsSpec() = snap<T>()
    override fun <T> fastEffectsSpec() = snap<T>()
    override fun <T> slowEffectsSpec() = snap<T>()
}

internal enum class BookshelfFabMenu { Tools, Add }

@Composable
internal fun BookshelfHomeControls(
    expandedMenu: BookshelfFabMenu?,
    onMenuChange: (BookshelfFabMenu?) -> Unit,
    hasLoadedBooks: Boolean,
    onSearch: () -> Unit,
    onSelect: () -> Unit,
    onView: () -> Unit,
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
    onCreateShelf: (() -> Unit)?,
) {
    val eInk = LocalHoshiEInkMode.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        if (expandedMenu != null) {
            Spacer(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { onMenuChange(null) } })
        }
        for (menu in BookshelfFabMenu.entries) {
            val tools = menu == BookshelfFabMenu.Tools
            val expanded = expandedMenu == menu
            FloatingActionButtonMenu(
                expanded = expanded,
                // Reserve the adjacent 56 dp Add button and a 12 dp gap.
                modifier = if (tools) Modifier.padding(end = 68.dp) else Modifier,
                button = {
                    ToggleFloatingActionButton(
                        checked = expanded,
                        onCheckedChange = { onMenuChange(if (it) menu else null) },
                    ) {
                        val icon = when {
                            expanded -> Icons.Rounded.Close
                            tools -> Icons.Rounded.MoreHoriz
                            else -> Icons.Rounded.Add
                        }
                        val label = when {
                            expanded -> R.string.action_close
                            tools -> R.string.action_more
                            else -> R.string.bookshelf_add_to_library
                        }
                        Icon(icon, stringResource(label), Modifier.animateIcon({ checkedProgress }))
                    }
                },
            ) {
                @Composable
                fun action(@StringRes label: Int, image: ImageVector, invoke: () -> Unit) {
                    FloatingActionButtonMenuItem(
                        text = { Text(stringResource(label)) },
                        icon = { Icon(image, null) },
                        onClick = { onMenuChange(null); invoke() },
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
                            .shadow(if (expanded && !eInk) 6.dp else 0.dp, CircleShape, clip = false)
                            .hoshiContainerOutline(CircleShape),
                        containerColor = hoshiSurfaces.overlay,
                        contentColor = hoshiSurfaces.content,
                    )
                }
                if (tools) {
                    action(R.string.bookshelf_tool_search, Icons.Rounded.Search, onSearch)
                    action(R.string.bookshelf_tool_select, Icons.Rounded.Checklist, onSelect)
                    if (hasLoadedBooks) action(R.string.bookshelf_tool_view, Icons.Rounded.Tune, onView)
                } else {
                    action(R.string.bookshelf_import_files, Icons.Rounded.FileOpen, onImportFiles)
                    action(R.string.bookshelf_import_folder, Icons.Rounded.FolderOpen, onImportFolder)
                    if (hasLoadedBooks && onCreateShelf != null) action(R.string.bookshelf_new_shelf, Icons.Rounded.CreateNewFolder, onCreateShelf)
                }
            }
        }
    }
}

@Composable
internal fun BookshelfSelectionControls(
    state: BookshelfUiState,
    canMoveTo: (String?) -> Boolean,
    onFinish: () -> Unit,
    onMove: (String?) -> Unit,
    onCreateShelf: (() -> Unit)?,
    onMark: (BookshelfMarkAction) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var moveMenu by rememberSaveable { mutableStateOf(false) }
    var markMenu by rememberSaveable { mutableStateOf(false) }
    var pendingMark by rememberSaveable { mutableStateOf<BookshelfMarkAction?>(null) }
    val selected = state.selectedBookIds
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier.hoshiContainerOutline(FloatingToolbarDefaults.ContainerShape),
            colors = FloatingToolbarDefaults.standardFloatingToolbarColors(toolbarContainerColor = hoshiSurfaces.overlay),
            expandedShadowElevation = if (LocalHoshiEInkMode.current) 0.dp else 6.dp,
        ) {
            Box {
                IconButton(onClick = { moveMenu = true }, enabled = selected.isNotEmpty()) {
                    Icon(Icons.Rounded.FolderOpen, stringResource(R.string.bookshelf_move_selected_books))
                }
                MoveDestinationMenu(
                    shelves = state.shelves, canMoveTo = canMoveTo, expanded = moveMenu,
                    onDismiss = { moveMenu = false }, onMove = onMove, onCreateShelf = onCreateShelf,
                )
            }
            Box {
                val read = BookshelfMarkAction.Read
                val unread = BookshelfMarkAction.Unread
                val canMarkRead = selected.any { read.appliesTo(state.bookReadingStateById[it]) }
                val canMarkUnread = selected.any { unread.appliesTo(state.bookReadingStateById[it]) }
                IconButton(onClick = { markMenu = true }, enabled = canMarkRead || canMarkUnread) {
                    Icon(Icons.Rounded.Bookmark, stringResource(R.string.bookshelf_mark))
                }
                ReadingStateMenu(
                    canMarkRead = canMarkRead, canMarkUnread = canMarkUnread, expanded = markMenu,
                    onDismiss = { markMenu = false },
                    onMarkReadCandidate = { pendingMark = read },
                    onMarkUnreadCandidate = { pendingMark = unread },
                )
            }
            IconButton(onClick = onDelete, enabled = selected.isNotEmpty()) {
                Icon(Icons.Rounded.Delete, stringResource(R.string.bookshelf_delete_selected_books))
            }
        }
        FloatingActionButton(onClick = onFinish) {
            Icon(Icons.Rounded.Check, stringResource(R.string.bookshelf_finish_selection))
        }
    }
    pendingMark?.let { action ->
        val unread = action == BookshelfMarkAction.Unread
        val count = selected.count { action.appliesTo(state.bookReadingStateById[it]) }
        HoshiAlertDialog(
            onDismissRequest = { pendingMark = null },
            title = {
                Text(pluralStringResource(
                    if (unread) R.plurals.bookshelf_bulk_mark_unread_title else R.plurals.bookshelf_bulk_mark_read_title,
                    count, count,
                ))
            },
            text = if (unread) ({ Text(stringResource(R.string.bookshelf_bulk_unread_confirmation)) }) else null,
            confirmButton = {
                TextButton(onClick = { pendingMark = null; onMark(action) }, enabled = count > 0) {
                    Text(stringResource(if (unread) R.string.bookshelf_mark_unread else R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingMark = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookshelfViewSheet(
    original: BookshelfSettings,
    onDismiss: () -> Unit,
    onApply: (BookshelfSettings) -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf(original) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = hoshiSurfaces.overlay,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.bookshelf_view_options), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { onApply(draft) }) { Text(stringResource(R.string.action_done)) }
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                ViewChoice(R.string.bookshelf_home_layout, BookshelfHomeLayout.entries, draft.homeLayout, {
                    if (it == BookshelfHomeLayout.Grid) R.string.bookshelf_home_layout_grid else R.string.bookshelf_home_layout_list
                }) { draft = draft.copy(homeLayout = it) }
                ViewChoice(R.string.bookshelf_sort_books, BookSortOption.entries, draft.sortOption, {
                    if (it == BookSortOption.Recent) R.string.bookshelf_sort_recent else R.string.bookshelf_sort_title
                }) { draft = draft.copy(sortOption = it) }
                ViewChoice(R.string.bookshelf_covers, BookshelfCoverMode.entries, draft.coverMode, {
                    when (it) {
                        BookshelfCoverMode.Show -> R.string.bookshelf_cover_mode_show
                        BookshelfCoverMode.Blur -> R.string.bookshelf_cover_mode_blur
                        BookshelfCoverMode.Hide -> R.string.bookshelf_cover_mode_hide
                    }
                }) { draft = draft.copy(coverMode = it) }
                ViewToggle(R.string.bookshelf_reading_shelf, draft.showReading) { draft = draft.copy(showReading = it) }
                ViewToggle(R.string.bookshelf_completed_shelf, draft.showCompleted) { draft = draft.copy(showCompleted = it) }
                ViewToggle(R.string.bookshelf_hide_collapsed_shelf_thumbnails, draft.hideCollapsedShelfThumbnails) {
                    draft = draft.copy(hideCollapsedShelfThumbnails = it)
                }
            }
        }
    }
}

@Composable
private fun <T> ViewChoice(@StringRes title: Int, values: List<T>, selected: T, label: (T) -> Int, onSelect: (T) -> Unit) {
    Text(stringResource(title), Modifier.padding(top = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        values.forEachIndexed { index, value ->
            val checked = selected == value
            FilledTonalToggleButton(
                checked = checked,
                onCheckedChange = { onSelect(value) },
                modifier = Modifier.weight(1f),
                border = hoshiContainerBorder(),
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    values.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                contentPadding = PaddingValues(horizontal = 4.dp),
                icon = if (checked) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
            ) { Text(stringResource(label(value))) }
        }
    }
}

@Composable
private fun ViewToggle(@StringRes label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(label), Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
