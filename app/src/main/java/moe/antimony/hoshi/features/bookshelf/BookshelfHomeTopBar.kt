package moe.antimony.hoshi.features.bookshelf

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookSortOption
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal data class BookshelfHomeOptions(
    val sortOption: BookSortOption,
    val homeLayout: BookshelfHomeLayout,
    val coverMode: BookshelfCoverMode,
    val showReading: Boolean,
    val showCompleted: Boolean,
    val hideCollapsedShelfThumbnails: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookshelfHomeTopBar(
    layoutSpec: MainShellLayoutSpec,
    options: BookshelfHomeOptions,
    enabled: Boolean,
    hasLoadedBooks: Boolean,
    onSelect: () -> Unit,
    onSort: (BookSortOption) -> Unit,
    onLayout: (BookshelfHomeLayout) -> Unit,
    onCover: (BookshelfCoverMode) -> Unit,
    onReading: (Boolean) -> Unit,
    onCompleted: (Boolean) -> Unit,
    onHideCollapsedPreviews: (Boolean) -> Unit,
    onImportFiles: () -> Unit,
    onImportFolder: () -> Unit,
    onCreateShelf: () -> Unit,
) {
    var addMenuExpanded by remember { mutableStateOf(false) }
    var settingsMenuExpanded by remember { mutableStateOf(false) }
    var menuPage by remember { mutableStateOf(BookshelfHomeMenuPage.Root) }
    LaunchedEffect(enabled) {
        if (!enabled) {
            addMenuExpanded = false
            settingsMenuExpanded = false
        }
    }
    val shape = MaterialTheme.shapes.large
    val actionColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = hoshiSurfaces.nested,
        contentColor = hoshiSurfaces.content,
    )

    CenterAlignedTopAppBar(
        title = {
            Text(
                text = stringResource(R.string.main_tab_books),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = hoshiSurfaces.page,
            scrolledContainerColor = hoshiSurfaces.page,
        ),
        actions = {
            Row(
                modifier = Modifier.padding(end = (layoutSpec.pageHorizontalPaddingDp - 4).coerceAtLeast(0).dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box {
                    FilledTonalIconButton(
                        onClick = { addMenuExpanded = true },
                        modifier = Modifier.size(48.dp).hoshiContainerOutline(CircleShape),
                        enabled = enabled,
                        shape = CircleShape,
                        colors = actionColors,
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.bookshelf_import_epub))
                    }
                    DropdownMenu(
                        expanded = addMenuExpanded && enabled,
                        onDismissRequest = { addMenuExpanded = false },
                        shape = shape,
                        containerColor = hoshiSurfaces.group,
                        border = hoshiContainerBorder(),
                    ) {
                        BookshelfMenuAction(R.string.bookshelf_import_files, Icons.Rounded.FileOpen) {
                            addMenuExpanded = false
                            onImportFiles()
                        }
                        BookshelfMenuAction(R.string.bookshelf_import_folder, Icons.Rounded.FolderOpen) {
                            addMenuExpanded = false
                            onImportFolder()
                        }
                        if (hasLoadedBooks) {
                            HorizontalDivider()
                            BookshelfMenuAction(R.string.bookshelf_new_shelf, Icons.Rounded.CreateNewFolder) {
                                addMenuExpanded = false
                                onCreateShelf()
                            }
                        }
                    }
                }
                Box {
                    FilledTonalIconButton(
                        onClick = {
                            // DropdownMenu keeps drawing its current page during the exit animation.
                            menuPage = BookshelfHomeMenuPage.Root
                            settingsMenuExpanded = true
                        },
                        modifier = Modifier.size(48.dp).hoshiContainerOutline(CircleShape),
                        enabled = enabled && hasLoadedBooks,
                        shape = CircleShape,
                        colors = actionColors,
                    ) {
                        Icon(Icons.Rounded.MoreHoriz, contentDescription = stringResource(R.string.action_more))
                    }
                    DropdownMenu(
                        expanded = settingsMenuExpanded && enabled && hasLoadedBooks,
                        onDismissRequest = { settingsMenuExpanded = false },
                        modifier = Modifier.widthIn(min = 232.dp),
                        shape = shape,
                        containerColor = hoshiSurfaces.group,
                        border = hoshiContainerBorder(),
                    ) {
                        if (menuPage != BookshelfHomeMenuPage.Root) {
                            BookshelfMenuAction(menuPage.labelRes, Icons.AutoMirrored.Rounded.ArrowBack) {
                                menuPage = BookshelfHomeMenuPage.Root
                            }
                            HorizontalDivider()
                        }
                        when (menuPage) {
                            BookshelfHomeMenuPage.Root -> {
                                BookshelfMenuAction(R.string.bookshelf_select_books, Icons.Rounded.CheckBoxOutlineBlank) {
                                    settingsMenuExpanded = false
                                    onSelect()
                                }
                                HorizontalDivider()
                                BookshelfMenuAction(
                                    labelRes = BookshelfHomeMenuPage.Layout.labelRes,
                                    icon = if (options.homeLayout == BookshelfHomeLayout.Grid) Icons.Rounded.GridView else Icons.AutoMirrored.Rounded.ViewList,
                                    opensChoices = true,
                                ) { menuPage = BookshelfHomeMenuPage.Layout }
                                BookshelfMenuAction(BookshelfHomeMenuPage.Sort.labelRes, Icons.AutoMirrored.Rounded.Sort, opensChoices = true) {
                                    menuPage = BookshelfHomeMenuPage.Sort
                                }
                                BookshelfMenuAction(BookshelfHomeMenuPage.Covers.labelRes, Icons.Rounded.Collections, opensChoices = true) {
                                    menuPage = BookshelfHomeMenuPage.Covers
                                }
                                HorizontalDivider()
                                BookshelfMenuToggle(R.string.bookshelf_reading_shelf, options.showReading, onReading)
                                BookshelfMenuToggle(R.string.bookshelf_completed_shelf, options.showCompleted, onCompleted)
                                BookshelfMenuToggle(
                                    R.string.bookshelf_hide_collapsed_shelf_thumbnails,
                                    options.hideCollapsedShelfThumbnails,
                                    onHideCollapsedPreviews,
                                )
                            }
                            BookshelfHomeMenuPage.Layout -> {
                                BookshelfMenuChoice(R.string.bookshelf_home_layout_grid, options.homeLayout == BookshelfHomeLayout.Grid) {
                                    settingsMenuExpanded = false
                                    onLayout(BookshelfHomeLayout.Grid)
                                }
                                BookshelfMenuChoice(R.string.bookshelf_home_layout_list, options.homeLayout == BookshelfHomeLayout.List) {
                                    settingsMenuExpanded = false
                                    onLayout(BookshelfHomeLayout.List)
                                }
                            }
                            BookshelfHomeMenuPage.Sort -> {
                                BookshelfMenuChoice(R.string.bookshelf_sort_recent, options.sortOption == BookSortOption.Recent) {
                                    settingsMenuExpanded = false
                                    onSort(BookSortOption.Recent)
                                }
                                BookshelfMenuChoice(R.string.bookshelf_sort_title, options.sortOption == BookSortOption.Title) {
                                    settingsMenuExpanded = false
                                    onSort(BookSortOption.Title)
                                }
                            }
                            BookshelfHomeMenuPage.Covers -> {
                                BookshelfCoverMode.entries.forEach { mode ->
                                    val labelRes = when (mode) {
                                        BookshelfCoverMode.Show -> R.string.bookshelf_cover_mode_show
                                        BookshelfCoverMode.Blur -> R.string.bookshelf_cover_mode_blur
                                        BookshelfCoverMode.Hide -> R.string.bookshelf_cover_mode_hide
                                    }
                                    BookshelfMenuChoice(labelRes, options.coverMode == mode) {
                                        settingsMenuExpanded = false
                                        onCover(mode)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

private enum class BookshelfHomeMenuPage(@param:StringRes val labelRes: Int) {
    Root(R.string.action_more),
    Layout(R.string.bookshelf_home_layout),
    Sort(R.string.bookshelf_sort_books),
    Covers(R.string.bookshelf_covers),
}

@Composable
private fun BookshelfMenuAction(
    @StringRes labelRes: Int,
    icon: ImageVector,
    opensChoices: Boolean = false,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = if (opensChoices) {
            { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null) }
        } else null,
        onClick = onClick,
    )
}

@Composable
private fun BookshelfMenuToggle(
    @StringRes labelRes: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        trailingIcon = { Switch(checked = checked, onCheckedChange = null) },
        onClick = { onChange(!checked) },
    )
}

@Composable
private fun BookshelfMenuChoice(
    @StringRes labelRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = { Text(stringResource(labelRes)) },
        trailingIcon = if (selected) {
            { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
        } else null,
        onClick = onClick,
    )
}
