package moe.antimony.hoshi.features.bookshelf

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.FloatingActionButtonMenuScope
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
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
    onSelect: () -> Unit,
    onResetOrder: (() -> Unit)? = null,
    onView: () -> Unit,
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
    onCreateShelf: (() -> Unit)?,
) {
    val toolsExpanded = expandedMenu == BookshelfFabMenu.Tools
    val addExpanded = expandedMenu == BookshelfFabMenu.Add
    fun toggle(menu: BookshelfFabMenu) = onMenuChange(menu.takeUnless { it == expandedMenu })
    fun choose(action: () -> Unit) {
        onMenuChange(null)
        action()
    }
    BookshelfFabMenus(
        moreExpanded = toolsExpanded,
        onMoreClick = { toggle(BookshelfFabMenu.Tools) },
        onDismiss = { onMenuChange(null) },
        moreItems = {
            MenuAction(R.string.bookshelf_tool_select, Icons.Rounded.Checklist, toolsExpanded) { choose(onSelect) }
            if (onResetOrder != null) MenuAction(R.string.bookshelf_order_reset, Icons.Rounded.Restore, toolsExpanded) { choose(onResetOrder) }
            if (hasLoadedBooks) MenuAction(R.string.bookshelf_tool_view, Icons.Rounded.Tune, toolsExpanded) { choose(onView) }
        },
        endExpanded = addExpanded,
        endButton = {
            MenuToggle(addExpanded, R.string.bookshelf_add_to_library, Icons.Rounded.Add) { toggle(BookshelfFabMenu.Add) }
        },
        endItems = {
            MenuAction(R.string.bookshelf_import_files, Icons.Rounded.FileOpen, addExpanded) { choose(onImportFiles) }
            MenuAction(R.string.bookshelf_import_folder, Icons.Rounded.FolderOpen, addExpanded) { choose(onImportFolder) }
            if (hasLoadedBooks && onCreateShelf != null) {
                MenuAction(R.string.bookshelf_new_shelf, Icons.Rounded.CreateNewFolder, addExpanded) { choose(onCreateShelf) }
            }
        },
    )
}

@Composable
private fun BookshelfFabMenus(
    moreExpanded: Boolean,
    onMoreClick: (() -> Unit)?,
    onDismiss: () -> Unit,
    moreItems: @Composable FloatingActionButtonMenuScope.(Dp) -> Unit,
    endButton: @Composable () -> Unit,
    moreShowsBack: Boolean = false,
    endExpanded: Boolean = false,
    endItems: @Composable FloatingActionButtonMenuScope.() -> Unit = {},
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        // Leave room below grouped actions for the toggle FAB and its Material spacing.
        val groupMaxHeight = (maxHeight - 96.dp).coerceIn(0.dp, 320.dp)
        if (moreExpanded || endExpanded) {
            Spacer(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { onDismiss() } })
        }
        if (onMoreClick != null) {
            FloatingActionButtonMenu(
                expanded = moreExpanded,
                // Reserve the adjacent 56 dp FAB and a 12 dp gap.
                modifier = Modifier.padding(end = 68.dp),
                button = {
                    MenuToggle(moreExpanded, R.string.action_more, Icons.Rounded.MoreHoriz, moreShowsBack, onMoreClick)
                },
                content = { moreItems(groupMaxHeight) },
            )
        }
        FloatingActionButtonMenu(expanded = endExpanded, button = endButton, content = endItems)
    }
}

@Composable
private fun MenuToggle(expanded: Boolean, @StringRes label: Int, image: ImageVector, showsBack: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ToggleFloatingActionButton(checked = expanded, onCheckedChange = { onClick() }) {
        val description = stringResource(when {
            showsBack -> R.string.bookshelf_back_to_actions
            expanded -> R.string.action_close
            else -> label
        })
        val progress = checkedProgress.coerceIn(0f, 1f)
        val iconSize = ToggleFloatingActionButtonDefaults.iconSize()
        Box(Modifier.size(iconSize(progress)).semantics { contentDescription = description }) {
            val isAdd = image == Icons.Rounded.Add
            val rotation = if (isAdd) Modifier.rotate(45f * progress) else Modifier
            val openIcon = when {
                isAdd -> image
                showsBack -> Icons.AutoMirrored.Rounded.ArrowBack
                else -> Icons.Rounded.Close
            }
            // Reveal the new ink across the glyph. Blending both ink colors would wash it out
            // halfway through Material's container color transition.
            Icon(image, null, Modifier.matchParentSize().drawWithContent {
                clipRect(left = size.width * progress) { this@drawWithContent.drawContent() }
            }.then(rotation), tint = colors.onPrimaryContainer)
            Icon(openIcon, null, Modifier.matchParentSize().drawWithContent {
                clipRect(right = size.width * progress) { this@drawWithContent.drawContent() }
            }.then(rotation), tint = colors.onPrimary)
        }
    }
}

@Composable
private fun FloatingActionButtonMenuScope.MenuAction(
    @StringRes label: Int,
    image: ImageVector,
    expanded: Boolean,
    contentColor: Color = hoshiSurfaces.content,
    onClick: () -> Unit,
) {
    val shadowVisibility = animateFloatAsState(
        targetValue = if (expanded && !LocalHoshiEInkMode.current) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.slowEffectsSpec(),
        label = "Menu item shadow",
    )
    FloatingActionButtonMenuItem(
        text = { Text(stringResource(label)) },
        icon = { Icon(image, null) },
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 3.dp)
            .dropShadow(CircleShape) {
                radius = 6.dp.toPx()
                offset = Offset(0f, 3.dp.toPx())
                alpha = 0.24f * shadowVisibility.value
            }
            .hoshiContainerOutline(CircleShape),
        containerColor = hoshiSurfaces.overlay,
        contentColor = contentColor,
    )
}

private enum class SelectionMenu { Actions, Move, Mark }

@Composable
internal fun BookshelfSelectionControls(
    state: BookshelfUiState,
    canMoveTo: (String?) -> Boolean,
    onFinish: () -> Unit,
    onMove: (String?) -> Unit,
    onCreateShelf: () -> Unit,
    onSetSeries: () -> Unit,
    onMark: (BookshelfMarkAction) -> Unit,
    onDelete: () -> Unit,
) {
    val selected = state.selectedBookIds
    var menu by rememberSaveable(selected.isEmpty()) { mutableStateOf<SelectionMenu?>(null) }
    var confirmUnread by rememberSaveable { mutableStateOf(false) }
    val canMarkRead = selected.any { BookshelfMarkAction.Read.appliesTo(state.bookReadingStateById[it]) }
    val canMarkUnread = selected.any { BookshelfMarkAction.Unread.appliesTo(state.bookReadingStateById[it]) }
    val editDate = selected.singleOrNull()?.let { id -> state.bookEntries.find { it.metadata.id == id }?.metadata?.completed?.value } != null
    val submenu = menu == SelectionMenu.Move || menu == SelectionMenu.Mark
    val expanded = menu != null
    fun back() { menu = if (submenu) SelectionMenu.Actions else null }
    BackHandler(enabled = expanded) { back() }
    BookshelfFabMenus(
        moreExpanded = expanded,
        moreShowsBack = submenu,
        onMoreClick = if (selected.isEmpty()) null else ({ if (expanded) back() else menu = SelectionMenu.Actions }),
        onDismiss = { menu = null },
        moreItems = { groupMaxHeight ->
            if (submenu) {
                Box(Modifier.padding(horizontal = 4.dp, vertical = 3.dp).width(IntrinsicSize.Max).widthIn(min = 144.dp)) {
                    BookActionGroup(contentModifier = Modifier.heightIn(max = groupMaxHeight).verticalScroll(rememberScrollState())) {
                        if (menu == SelectionMenu.Move) {
                            MoveDestinationItems(
                                shelves = state.shelves,
                                canMoveTo = canMoveTo,
                                onMove = { name -> menu = null; onMove(name) },
                                onCreateShelf = { menu = null; onCreateShelf() },
                            )
                        } else {
                            ReadingStateActions(canMarkRead, canMarkUnread, editDate) { action ->
                                menu = null
                                if (action == BookshelfMarkAction.Read) onMark(action) else confirmUnread = true
                            }
                        }
                    }
                }
            } else {
                MenuAction(R.string.bookshelf_move, Icons.Rounded.FolderOpen, expanded) { menu = SelectionMenu.Move }
                MenuAction(R.string.bookshelf_set_series, Icons.Rounded.CollectionsBookmark, expanded) {
                    menu = null
                    onSetSeries()
                }
                if (canMarkRead || canMarkUnread || editDate) {
                    MenuAction(R.string.bookshelf_mark, Icons.Rounded.TaskAlt, expanded) { menu = SelectionMenu.Mark }
                }
                MenuAction(R.string.action_delete, Icons.Rounded.Delete, expanded, MaterialTheme.colorScheme.error) {
                    menu = null
                    onDelete()
                }
            }
        },
        endButton = {
            FloatingActionButton(onClick = onFinish, shape = MaterialTheme.shapes.medium) {
                Icon(Icons.Rounded.Check, stringResource(R.string.bookshelf_finish_selection))
            }
        },
    )
    if (confirmUnread) {
        val count = selected.count { BookshelfMarkAction.Unread.appliesTo(state.bookReadingStateById[it]) }
        HoshiAlertDialog(
            onDismissRequest = { confirmUnread = false },
            title = { Text(pluralStringResource(R.plurals.bookshelf_bulk_mark_unread_title, count, count)) },
            text = { Text(stringResource(R.string.bookshelf_bulk_unread_confirmation)) },
            confirmButton = {
                TextButton(enabled = count > 0, onClick = {
                    confirmUnread = false
                    onMark(BookshelfMarkAction.Unread)
                }) { Text(stringResource(R.string.bookshelf_mark_unread)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmUnread = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookshelfViewSheet(
    settings: BookshelfSettings,
    onDismiss: () -> Unit,
    onSettingsChange: ((BookshelfSettings) -> BookshelfSettings) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = hoshiSurfaces.overlay,
    ) {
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
                ViewToggle(R.string.bookshelf_sort_reverse, settings.sortReversed) {
                    onSettingsChange { it.copy(sortReversed = !it.sortReversed) }
                }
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
    val colors = if (LocalHoshiEInkMode.current) {
        val surfaces = hoshiSurfaces
        FilledTonalToggleButtonDefaults.colors(
            containerColor = surfaces.overlay,
            contentColor = surfaces.content,
            checkedContainerColor = surfaces.selected,
            checkedContentColor = surfaces.onSelected,
        )
    } else FilledTonalToggleButtonDefaults.colors()
    Text(stringResource(title), Modifier.padding(top = 16.dp, bottom = 6.dp), style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        values.forEachIndexed { index, value ->
            val checked = selected == value
            FilledTonalToggleButton(
                checked = checked,
                onCheckedChange = { onSelect(value) },
                modifier = Modifier.weight(1f),
                colors = colors,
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
