package moe.antimony.hoshi.features.bookshelf

import android.graphics.Matrix
import android.graphics.RectF
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.size.Size
import moe.antimony.hoshi.R
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.epub.BookEntry
import moe.antimony.hoshi.epub.BookShelf
import moe.antimony.hoshi.features.sync.syncKey
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.ReorderHoldMenuPhase
import moe.antimony.hoshi.ui.hoshiContentKeyboardOptions
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal data class BookshelfHomeShelfMenu(val key: String, val phase: ReorderHoldMenuPhase = ReorderHoldMenuPhase.Released)

private val ShelfStackSideInset = 10.dp
private const val ShelfCardTitleLines = 2
private const val RearCoverMaxDimensionPx = 256
private val RearCoverBitmapLimit = Size(RearCoverMaxDimensionPx, RearCoverMaxDimensionPx)

internal const val SeriesCollapseKey = "__series_groups__"

internal fun LazyGridScope.seriesShelfSection(
    groups: List<BookSeriesGroup>,
    expanded: Boolean,
    enabled: Boolean,
    layoutSpec: MainShellLayoutSpec,
    contentWidthDp: Int,
    span: Int,
    coverHeight: Dp,
    coverSources: Map<String, BookCoverSource>,
    coverMode: BookshelfCoverMode,
    onToggle: (() -> Unit)?,
    onOpen: (BookSeriesGroup) -> Unit,
    onRename: ((BookSeriesGroup) -> Unit)?,
    onRemove: (BookSeriesGroup) -> Unit,
) {
    if (groups.isEmpty()) return
    item(key = "header:series", contentType = "sectionHeader", span = { GridItemSpan(maxLineSpan) }) {
        BookshelfSectionHeader(
            title = stringResource(R.string.bookshelf_section_series),
            count = groups.size,
            layoutSpec = layoutSpec,
            showChevron = onToggle != null,
            isExpanded = expanded,
            modifier = if (onToggle == null) Modifier else Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onToggle),
        )
    }
    if (expanded) {
        val details = groups.seriesDetails(duplicatesOnly = true)
        items(groups, key = { "series-card:${it.key}" }, contentType = { "seriesCard" }, span = { GridItemSpan(span) }) { group ->
            var menuOpen by remember { mutableStateOf(false) }
            val card: @Composable (Modifier) -> Unit = { modifier ->
                ShelfCardContent(
                    name = group.displayName, bookCount = group.books.size, modifier = modifier,
                    coverHeight = coverHeight, detail = details[group.key],
                ) { cover ->
                    ShelfCoverStack(group.books, coverSources, coverMode, compact = false, modifier = cover)
                }
            }
            if (menuOpen && enabled && onRename != null) {
                Box(Modifier.fillMaxWidth()) {
                    ShelfFocusMenu(
                        phase = ReorderHoldMenuPhase.Released,
                        onDismiss = { menuOpen = false },
                        onRename = { onRename(group) },
                        onDelete = { onRemove(group) },
                        renameLabel = R.string.bookshelf_rename_series,
                        deleteLabel = R.string.bookshelf_remove_series,
                    ) { card(Modifier.fillMaxSize()) }
                }
            } else {
                card(Modifier.fillMaxSize().combinedClickable(
                    enabled = enabled, role = Role.Button,
                    onClick = { onOpen(group) },
                    onLongClick = if (onRename != null) ({ menuOpen = true }) else null,
                ))
            }
        }
    } else if (onToggle != null) {
        collapsedShelfPreview(
            sectionKey = SeriesCollapseKey,
            label = R.string.bookshelf_section_series,
            shelves = groups,
            shelfKey = { it.key },
            books = { it.books },
            layoutSpec = layoutSpec,
            contentWidthDp = contentWidthDp,
            coverSources = coverSources,
            coverMode = coverMode,
            enabled = enabled,
            onExpand = onToggle,
        )
    }
}

internal fun <T> LazyGridScope.collapsedShelfPreview(
    sectionKey: String,
    @StringRes label: Int,
    shelves: List<T>,
    shelfKey: (T) -> String,
    books: (T) -> List<BookEntry>,
    layoutSpec: MainShellLayoutSpec,
    contentWidthDp: Int,
    coverSources: Map<String, BookCoverSource>,
    coverMode: BookshelfCoverMode,
    enabled: Boolean,
    onExpand: () -> Unit,
) {
    item(key = "preview:$sectionKey", contentType = "shelfPreview", span = { GridItemSpan(maxLineSpan) }) {
        val width = layoutSpec.collapsedShelfPreviewCoverWidthDp(contentWidthDp).dp
        val description = stringResource(label)
        Row(
            Modifier.fillMaxWidth()
                .clickable(enabled = enabled, onClick = onExpand)
                .semantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(CollapsedShelfCoverSpacingDp.dp),
        ) {
            shelves.take(layoutSpec.collapsedShelfPreviewColumns(contentWidthDp)).forEach { shelf ->
                key(shelfKey(shelf)) {
                    ShelfCoverStack(books(shelf), coverSources, coverMode, compact = true, modifier = Modifier.width(width))
                }
            }
        }
    }
}

internal fun shelfCoverHeight(width: Dp): Dp =
    ((width - ShelfStackSideInset * 2) / BookCoverAspectRatio).coerceIn(0.dp, 300.dp)

internal fun TextStyle.bookshelfItemTitle(): TextStyle = copy(fontSize = 14.sp, lineHeight = 20.sp)

@Composable
internal fun BookshelfHomeShelfCard(
    shelf: BookShelf,
    bookCount: Int,
    coverHeight: Dp,
    enabled: Boolean,
    lifted: Boolean,
    canReorder: Boolean,
    longPress: Modifier,
    menu: BookshelfHomeShelfMenu?,
    onOpen: () -> Unit,
    onShowMenu: (() -> Unit)?,
    onDismissMenu: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    cover: @Composable (Modifier) -> Unit,
) {
    val bodyEnabled = enabled && !lifted
    val body = Modifier.fillMaxSize().then(
        if (canReorder) {
            Modifier.clickable(enabled = bodyEnabled, role = Role.Button, onClick = onOpen).then(longPress)
        } else {
            Modifier.combinedClickable(enabled = bodyEnabled, role = Role.Button, onClick = onOpen, onLongClick = onShowMenu)
        },
    )
    if (menu != null) {
        ShelfFocusMenu(menu.phase, onDismissMenu, onRename, onDelete) {
            ShelfCardContent(shelf.name, bookCount, Modifier.fillMaxSize(), coverHeight, cover = cover)
        }
    } else {
        ShelfCardContent(shelf.name, bookCount, body, coverHeight, cover = cover)
    }
}

@Composable
private fun ShelfCardContent(
    name: String,
    bookCount: Int,
    modifier: Modifier,
    coverHeight: Dp,
    detail: String? = null,
    cover: @Composable (Modifier) -> Unit,
) {
    Layout(
        modifier = modifier,
        content = {
            cover(Modifier.fillMaxWidth())
            ShelfCardText(name, bookCount, detail)
        },
    ) { (coverContent, captionContent), constraints ->
        // Keep same-row covers aligned and reserve room for the caption in a bounded preview.
        val caption = captionContent.measure(constraints.copy(minHeight = 0))
        val height = coverHeight.roundToPx().coerceAtMost(constraints.maxHeight - caption.height)
        val artwork = coverContent.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(maxOf(artwork.width, caption.width), (height + caption.height).coerceAtLeast(constraints.minHeight)) {
            artwork.placeRelative(0, 0)
            caption.placeRelative(0, height)
        }
    }
}

@Composable
internal fun ShelfCoverStack(
    books: List<BookEntry>,
    coverSources: Map<String, BookCoverSource>,
    coverMode: BookshelfCoverMode,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val spacingScale = if (compact) 0.5f else 1f
    val eInk = LocalHoshiEInkMode.current
    val sideInset = ShelfStackSideInset * spacingScale
    Box(
        modifier = modifier.clearAndSetSemantics {}
            .then(if (eInk) Modifier.clipToBounds() else Modifier)
            .padding(horizontal = sideInset),
        contentAlignment = Alignment.Center,
    ) {
        // Size the face once per layer. The cover uses those bounds directly, including for decoding.
        val face = Modifier.aspectRatio(BookCoverAspectRatio)
        if (books.isEmpty()) {
            Box(face.background(hoshiSurfaces.nested, RoundedCornerShape(3.dp)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.FolderOpen, null, Modifier.size(if (compact) 18.dp else 26.dp), tint = hoshiSurfaces.muted)
            }
        }
        for (index in minOf(books.size, 3) - 1 downTo 0) {
            val book = books[index]
            key(book.metadata.id) {
                val transform = if (index == 0) Modifier else Modifier.drawWithCache {
                    val direction = if (index == 1) 1f else -1f
                    val px = 1.dp.toPx() * spacingScale
                    val shrink = 1f - 0.06f * index
                    val angle = 5f * direction
                    val center = Offset(size.width / 2, size.height / 2)
                    val pivot = Offset(center.x, size.height)
                    val desiredOffset = Offset(10f * px * direction, -4f * px * index)
                    val offset = if (eInk) {
                        val bounds = RectF(0f, 0f, size.width, size.height)
                        Matrix().apply {
                            setScale(shrink, shrink, center.x, center.y)
                            postRotate(angle, pivot.x, pivot.y)
                            mapRect(bounds)
                        }
                        val inset = sideInset.toPx()
                        val minX = -inset - bounds.left
                        val maxX = size.width + inset - bounds.right
                        val minY = -bounds.top
                        val maxY = size.height - bounds.bottom
                        Offset(
                            desiredOffset.x.coerceIn(minX, maxX.coerceAtLeast(minX)),
                            desiredOffset.y.coerceIn(minY, maxY.coerceAtLeast(minY)),
                        )
                    } else desiredOffset
                    onDrawWithContent {
                        withTransform({
                            translate(offset.x, offset.y)
                            rotate(angle, pivot = pivot)
                            scale(shrink, shrink, pivot = center)
                        }) { this@onDrawWithContent.drawContent() }
                    }
                }
                SizedBookCoverCard(
                    bookId = book.metadata.id,
                    title = book.displayTitle,
                    author = book.metadata.author,
                    coverSource = coverSources[book.metadata.id],
                    coverMode = coverMode,
                    modifier = face.then(transform),
                    neutralFallback = true,
                    bitmapLimit = if (compact && index > 0) RearCoverBitmapLimit else null,
                )
            }
        }
    }
}

@Composable
private fun ShelfCardText(name: String, bookCount: Int, detail: String?) {
    Column {
        Text(
            name, style = MaterialTheme.typography.titleMedium.bookshelfItemTitle(),
            maxLines = ShelfCardTitleLines, overflow = TextOverflow.Ellipsis,
        )
        val count = pluralStringResource(R.plurals.bookshelf_card_book_count, bookCount, bookCount)
        Text(
            if (detail == null) count else stringResource(R.string.bookshelf_series_detail_count, detail, count),
            style = MaterialTheme.typography.bodySmall,
            color = hoshiSurfaces.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun BookshelfShelfNameDialog(
    shelves: List<BookShelf>,
    shelf: BookShelf?,
    contentLanguageProfile: ContentLanguageProfile,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val otherShelves = remember(shelves, shelf?.name) { shelves.filterNot { it.name == shelf?.name } }
    BookshelfNameDialog(
        initialName = shelf?.name.orEmpty(),
        contentLanguageProfile = contentLanguageProfile,
        titleRes = if (shelf == null) R.string.bookshelf_add_shelf else R.string.bookshelf_rename_shelf,
        labelRes = R.string.bookshelf_shelf_name,
        isDuplicate = { validateNewShelfName(it, otherShelves) == NewShelfNameValidation.Duplicate },
        onSave = onSave, onDismiss = onDismiss,
    )
}

@Composable
internal fun BookshelfNameDialog(
    initialName: String,
    contentLanguageProfile: ContentLanguageProfile,
    @StringRes titleRes: Int,
    @StringRes labelRes: Int,
    isDuplicate: (String) -> Boolean,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    resetName: String? = null,
) {
    key(initialName) {
        val nameState = rememberTextFieldState(initialName, TextRange(0, initialName.length))
        val name = nameState.text.toString().trim().syncKey()
        val duplicateName = isDuplicate(name)
        val canSave = name.isNotEmpty() && !duplicateName
        val save = { if (canSave) onSave(name) }
        val focusRequester = remember { FocusRequester() }

        HoshiAlertDialog(
            onDismissRequest = onDismiss,
            title = {
                Text(stringResource(titleRes))
            },
            text = {
                OutlinedTextField(
                    state = nameState,
                    label = { Text(stringResource(labelRes)) },
                    keyboardOptions = hoshiContentKeyboardOptions(contentLanguageProfile, imeAction = ImeAction.Done),
                    onKeyboardAction = { save() },
                    lineLimits = hoshiSingleLineTextFieldLineLimits(),
                    colors = hoshiOutlinedTextFieldColors(),
                    isError = duplicateName,
                    supportingText = if (duplicateName) {
                        { Text(stringResource(R.string.bookshelf_shelf_name_exists)) }
                    } else if (resetName != null) {
                        { TextButton(onClick = { nameState.setTextAndPlaceCursorAtEnd(resetName) }) {
                            Text(stringResource(R.string.bookshelf_restore_series_name))
                        } }
                    } else null,
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                )
                LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
            },
            confirmButton = {
                TextButton(onClick = save, enabled = canSave) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
internal fun BookshelfGroupRemovalDialog(
    title: String,
    message: String,
    @StringRes confirmLabel: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    HoshiAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(confirmLabel), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}
