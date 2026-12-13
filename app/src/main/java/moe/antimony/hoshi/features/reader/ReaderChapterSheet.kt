package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Shortcut
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.EpubBook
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
    currentPosition: ReaderChapterPosition,
    progressDisplay: ReaderProgressDisplay,
    onJumpToCharacter: () -> Unit,
    searchButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val eInkMode = LocalHoshiEInkMode.current
    val compact = LocalWindowInfo.current.containerDpSize.height < 480.dp
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor = if (eInkMode) hoshiSurfaces.group else colors.primaryContainer,
            contentColor = if (eInkMode) hoshiSurfaces.content else colors.onPrimaryContainer,
        ),
        border = hoshiContainerBorder(),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (compact) 4.dp else 8.dp),
        ) {
            Text(
                text = book.title,
                modifier = Modifier.fillMaxWidth(),
                style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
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
                JumpIconButton(progressDisplay, onJumpToCharacter)
                searchButton()
            }
        }
    }
}

private val ReaderProgressDisplay.jumpTitleRes: Int
    get() = if (usesWords) R.string.reader_jump_to_word else R.string.reader_jump_to_character

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JumpIconButton(progressDisplay: ReaderProgressDisplay, onClick: () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(stringResource(progressDisplay.jumpTitleRes)) } },
        state = rememberTooltipState(),
    ) {
        IconButton(onClick = onClick) {
            Icon(Icons.AutoMirrored.Rounded.Shortcut, stringResource(R.string.reader_jump))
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
internal fun ReaderChapterListRow(
    title: String,
    positionText: String?,
    isCurrent: Boolean,
    shapes: ListItemShapes,
    onClick: () -> Unit,
    depth: Int = 0,
) {
    val colors = MaterialTheme.colorScheme
    val shape = if (isCurrent) shapes.selectedShape else shapes.shape
    val ink = LocalHoshiEInkMode.current
    val selectedColor = if (ink) hoshiSurfaces.selected else colors.secondaryContainer
    val selectedText = if (ink) hoshiSurfaces.onSelected else colors.onSecondaryContainer
    val titleColor = if (isCurrent) selectedText else colors.onSurface
    val verticalPadding = readerSheetDensityMetrics().chapterRowVerticalPaddingDp.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isCurrent) selectedColor else hoshiSurfaces.group)
            .hoshiContainerOutline(shape)
            .selectable(selected = isCurrent, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(
                start = (16 + depth.coerceAtMost(4) * 12).dp,
                end = 16.dp,
                top = verticalPadding,
                bottom = verticalPadding,
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = titleColor,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
        )
        positionText?.let { position ->
            Text(
                text = position,
                style = MaterialTheme.typography.labelLarge,
                color = if (isCurrent) titleColor else colors.onSurfaceVariant,
            )
        }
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
        title = { Text(stringResource(progressDisplay.jumpTitleRes)) },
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
