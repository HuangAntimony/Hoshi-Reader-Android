package moe.antimony.hoshi.features.reader

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubTocItem
import moe.antimony.hoshi.epub.readerHrefBase
import moe.antimony.hoshi.epub.tocCharacterStart
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.ui.rememberSyncedTextFieldState
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun ReaderGoToBookHeader(
    book: EpubBook,
    coverBitmap: ImageBitmap?,
    currentPosition: ReaderChapterPosition,
    progressDisplay: ReaderProgressDisplay,
    onJumpToCharacter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val eInkMode = LocalHoshiEInkMode.current
    val metrics = readerSheetDensityMetrics()
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // Keep the tabs and field usable when the keyboard or a short window shrinks the panel.
        val compact = maxHeight < 300.dp
        val showProgress = !compact || WindowInsets.ime.getBottom(LocalDensity.current) == 0
        Card(
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(
                containerColor = if (eInkMode) hoshiSurfaces.group else colors.primaryContainer,
                contentColor = if (eInkMode) hoshiSurfaces.content else colors.onPrimaryContainer,
            ),
            border = hoshiContainerBorder(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = if (compact) 4.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!compact) {
                    ReaderChapterCover(
                        coverBitmap = coverBitmap,
                        modifier = Modifier.size(
                            width = metrics.chapterHeaderCoverWidthDp.dp,
                            height = metrics.chapterHeaderCoverHeightDp.dp,
                        ),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = book.title,
                            modifier = Modifier.weight(1f),
                            style = if (compact) {
                                MaterialTheme.typography.titleMedium
                            } else {
                                MaterialTheme.typography.titleLarge
                            },
                            fontWeight = FontWeight.SemiBold,
                            maxLines = if (compact) 1 else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Button(onClick = onJumpToCharacter, contentPadding = ButtonDefaults.SmallContentPadding) {
                            Text(stringResource(R.string.reader_jump))
                        }
                    }
                    if (showProgress) {
                        val progress = book.contentsProgress(currentPosition, progressDisplay)
                        Text(
                            text = stringResource(R.string.reader_contents_book_progress, progress.book),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Text(
                            text = stringResource(R.string.reader_contents_chapter_progress, progress.chapter),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

internal data class ReaderContentsProgress(
    val book: String,
    val chapter: String,
)

internal fun EpubBook.contentsProgress(
    position: ReaderChapterPosition,
    progressDisplay: ReaderProgressDisplay,
): ReaderContentsProgress {
    val absoluteCharacter = characterCountAt(position.index, position.progress)
    val range = tocRangeAt(position)
    return ReaderContentsProgress(
        book = readerContentsProgressText(absoluteCharacter, bookInfo.characterCount, progressDisplay),
        chapter = readerContentsProgressText(range.currentCharacter(absoluteCharacter), range.totalCharacters, progressDisplay),
    )
}

private fun readerContentsProgressText(
    current: Int,
    total: Int,
    progressDisplay: ReaderProgressDisplay,
): String {
    val percent = if (total > 0) current.toDouble() / total.toDouble() * 100.0 else 0.0
    return "${progressDisplay.rangeText(current, total)} (${String.format(Locale.US, "%.1f", percent)}%)"
}

@Composable
internal fun ReaderChapterCover(
    coverBitmap: ImageBitmap?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = hoshiSurfaces.group,
        contentColor = hoshiSurfaces.muted,
        border = hoshiContainerBorder(),
    ) {
        if (coverBitmap == null) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(32.dp))
            }
        } else {
            Image(
                bitmap = coverBitmap,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.padding(3.dp).clip(MaterialTheme.shapes.small),
            )
        }
    }
}

internal fun EpubBook.decodeCoverImageBitmap(): ImageBitmap? =
    coverHref
        ?.let(::readResource)
        ?.let { bytes -> runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull() }
        ?.asImageBitmap()

@Composable
internal fun ReaderChapterListRow(
    row: ReaderChapterRow,
    progressDisplay: ReaderProgressDisplay,
    shapes: ListItemShapes,
    onClick: () -> Unit,
    pageIndex: ReaderPageIndex? = null,
) {
    val colors = MaterialTheme.colorScheme
    val count = row.characterCount
    val verticalPadding = readerSheetDensityMetrics().chapterRowVerticalPaddingDp.dp
    SegmentedListItem(
        selected = row.isCurrent,
        onClick = onClick,
        shapes = shapes,
        modifier = Modifier.hoshiContainerOutline(if (row.isCurrent) shapes.selectedShape else shapes.shape),
        colors = ListItemDefaults.segmentedColors(
            containerColor = hoshiSurfaces.group,
            selectedContainerColor = colors.secondaryContainer,
            selectedContentColor = colors.onSecondaryContainer,
            selectedLeadingContentColor = colors.onSecondaryContainer,
            selectedTrailingContentColor = colors.onSecondaryContainer,
        ),
        contentPadding = PaddingValues(
            start = (16 + row.indentLevel.coerceAtMost(4) * 12).dp,
            end = 16.dp,
            top = verticalPadding,
            bottom = verticalPadding,
        ),
        leadingContent = if (row.isCurrent) {
            { Icon(Icons.Rounded.Bookmark, contentDescription = null, modifier = Modifier.size(20.dp)) }
        } else null,
        trailingContent = if (count != null) {
            {
                Text(
                    text = pageIndex?.pageAt(count, row.spineIndex, preferSpineStart = true)?.toString()
                        ?: progressDisplay.countText(count),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        } else null,
    ) {
        Text(
            text = row.label.ifBlank { stringResource(R.string.reader_untitled_chapter) },
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (row.isCurrent) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

@Composable
internal fun JumpToCharacterDialog(
    totalCharacters: Int,
    progressDisplay: ReaderProgressDisplay,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val inputScrollState = rememberScrollState()
    val inputFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputState = rememberSyncedTextFieldState(
        value = input,
        onValueChange = { input = it.filter(Char::isDigit) },
        scrollState = inputScrollState,
    )
    val target = readerJumpTargetFromInput(
        input = input,
        totalCharacters = totalCharacters,
        progressDisplay = progressDisplay,
    )
    LaunchedEffect(inputFocusRequester) {
        inputFocusRequester.requestFocus()
        keyboardController?.show()
    }
    HoshiAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (progressDisplay.usesWords) {
                        R.string.reader_jump_to_word
                    } else {
                        R.string.reader_jump_to_character
                    },
                ),
            )
        },
        text = {
            OutlinedTextField(
                state = inputState,
                modifier = Modifier.focusRequester(inputFocusRequester),
                label = {
                    Text(
                        stringResource(
                            if (progressDisplay.usesWords) {
                                R.string.reader_word
                            } else {
                                R.string.reader_character
                            },
                        ),
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                    showKeyboardOnFocus = true,
                ),
                onKeyboardAction = {
                    readerJumpImeAction(
                        input = input,
                        totalCharacters = totalCharacters,
                        progressDisplay = progressDisplay,
                        onConfirm = onConfirm,
                        hideKeyboard = { keyboardController?.hide() },
                    )
                },
                lineLimits = hoshiSingleLineTextFieldLineLimits(),
                scrollState = inputScrollState,
                colors = hoshiOutlinedTextFieldColors(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = target != null,
                onClick = {
                    target?.let(onConfirm)
                },
            ) {
                Text(stringResource(R.string.reader_jump))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

internal data class ReaderChapterRow(
    val label: String,
    val spineIndex: Int,
    val fragment: String?,
    val characterCount: Int?,
    val isCurrent: Boolean,
    val indentLevel: Int,
)

internal fun EpubBook.chapterRows(currentCharacter: Int): List<ReaderChapterRow> {
    val tocRows = toc.flatMap { item ->
        flattenChapterRows(item, indentLevel = 0)
    }
    val rows = if (tocRows.isNotEmpty()) tocRows else chapters.mapIndexed { index, chapter ->
        ReaderChapterRow(
            label = chapter.href.substringAfterLast('/').substringBeforeLast('.').ifBlank { title },
            spineIndex = index,
            fragment = null,
            characterCount = bookInfo.chapterInfo[chapter.href]?.currentTotal,
            isCurrent = false,
            indentLevel = 0,
        )
    }
    val currentRowIndex = rows.indexOfLast { (it.characterCount ?: Int.MAX_VALUE) <= currentCharacter }
    return rows.mapIndexed { index, row -> row.copy(isCurrent = index == currentRowIndex) }
}

private fun EpubBook.flattenChapterRows(
    item: EpubTocItem,
    indentLevel: Int,
): List<ReaderChapterRow> {
    val row = item.href?.let { href ->
        val spineIndex = chapterIndexForHref(href) ?: return@let null
        ReaderChapterRow(
            label = item.label,
            spineIndex = spineIndex,
            fragment = href.substringAfter('#', "").ifBlank { null },
            characterCount = tocCharacterStart(href),
            isCurrent = false,
            indentLevel = indentLevel,
        )
    }
    return listOfNotNull(row) + item.children.flatMap { child ->
        flattenChapterRows(child, indentLevel = indentLevel + 1)
    }
}

private fun EpubBook.chapterIndexForHref(href: String): Int? {
    val tocPath = href.readerHrefBase()
    if (tocPath.isBlank()) return null
    return chapters.indexOfFirst { chapter ->
        val chapterPath = chapter.href.readerHrefBase()
        tocPath == chapterPath ||
            tocPath.endsWith("/$chapterPath") ||
            chapterPath.endsWith("/$tocPath")
    }.takeIf { it >= 0 }
}

internal fun EpubBook.chapterPositionForCharacter(characterCount: Int): ReaderChapterPosition {
    val targetCharacter = characterCount.coerceIn(0, bookInfo.characterCount)
    val index = chapters.indexOfLast { chapter ->
        bookInfo.chapterInfo[chapter.href]?.let { it.currentTotal <= targetCharacter } == true
    }.takeIf { it >= 0 } ?: chapters.indexOfFirst { it.href in bookInfo.chapterInfo }
    val info = chapters.getOrNull(index)?.let { bookInfo.chapterInfo[it.href] }
        ?: return ReaderChapterPosition(index = 0)
    val progress = if (info.chapterCount <= 0) {
        0.0
    } else {
        (targetCharacter - info.currentTotal).toDouble() / info.chapterCount.toDouble()
    }
    return ReaderChapterPosition(index = index, progress = progress.coerceIn(0.0, 1.0))
}
