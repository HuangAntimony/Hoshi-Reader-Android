package moe.antimony.hoshi.features.dictionary

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.dictionary.DictionaryInfo
import moe.antimony.hoshi.dictionary.DictionaryType
import moe.antimony.hoshi.ui.HoshiRemovalDialog
import moe.antimony.hoshi.ui.ReorderDragHandle
import moe.antimony.hoshi.ui.ReorderableGroup
import moe.antimony.hoshi.ui.ReorderableLazyColumn
import moe.antimony.hoshi.ui.reorderableItemShape
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import kotlin.math.roundToInt

@Composable
internal fun DictionaryReorderableList(
    dictionaries: List<DictionaryInfo>,
    profileId: String?,
    type: DictionaryType,
    listState: LazyListState,
    enabled: Boolean,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onEnabledChange: (DictionaryInfo, Boolean) -> Unit,
    onDelete: (DictionaryInfo) -> Unit,
    onDraggingChange: ((Boolean) -> Unit)? = null,
    emptyContent: @Composable () -> Unit,
    header: @Composable () -> Unit,
) {
    var revealedFileName by remember(profileId, type) { mutableStateOf<String?>(null) }
    var pendingDelete by remember(profileId, type, dictionaries, enabled) { mutableStateOf<DictionaryInfo?>(null) }
    pendingDelete?.let { dictionary ->
        HoshiRemovalDialog(
            title = stringResource(R.string.dictionary_delete_title, dictionary.index.title),
            onDismiss = { pendingDelete = null },
            onConfirm = { onDelete(dictionary) },
        )
    }
    LaunchedEffect(dictionaries) {
        if (dictionaries.none { it.path.name == revealedFileName }) revealedFileName = null
    }
    LaunchedEffect(listState, profileId, type) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) revealedFileName = null
        }
    }
    val group = ReorderableGroup(
        id = "dictionary:$profileId:$type",
        items = dictionaries,
        itemKey = { it.path.name },
        onMove = onMove,
        enabled = enabled,
        rowHeight = 72.dp,
        horizontalPadding = 16.dp,
        onDragStarted = { revealedFileName = null },
    ) { dictionary, handle, longPress, lifted, reordering ->
        if (lifted) {
            DictionaryRowContent(
                dictionary = dictionary,
                onEnabledChange = null,
                enabled = true,
                lifted = true,
            )
        } else {
            val key = dictionary.path.name
            DictionaryRow(
                dictionary = dictionary,
                onEnabledChange = { if (!reordering) onEnabledChange(dictionary, it) },
                onDelete = {
                    if (!reordering) {
                        revealedFileName = null
                        pendingDelete = dictionary
                    }
                },
                isRevealed = revealedFileName == key,
                onRevealChange = { revealed ->
                    revealedFileName = when {
                        revealed && !reordering -> key
                        revealedFileName == key -> null
                        else -> revealedFileName
                    }
                },
                enabled = enabled,
                swipeEnabled = !reordering && enabled,
                handle = handle,
                longPress = longPress,
            )
        }
    }
    ReorderableLazyColumn(
        groups = listOf(group),
        listState = listState,
        onDraggingChange = onDraggingChange,
    ) { reorder ->
        item { header() }
        if (dictionaries.isEmpty()) item { emptyContent() }
        with(reorder) { reorderableItems(group) }
    }
}

private enum class DictionarySwipeRevealValue {
    Covered,
    Revealed,
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DictionaryRow(
    dictionary: DictionaryInfo,
    onEnabledChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
    isRevealed: Boolean,
    onRevealChange: (Boolean) -> Unit,
    enabled: Boolean,
    swipeEnabled: Boolean,
    handle: Modifier,
    longPress: Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val actionWidth = 84.dp
    val actionWidthPx = with(density) { actionWidth.toPx() }
    val anchors = remember(actionWidthPx) {
        DraggableAnchors {
            DictionarySwipeRevealValue.Covered at 0f
            DictionarySwipeRevealValue.Revealed at -actionWidthPx
        }
    }
    val revealState = remember(dictionary.path.name, anchors) {
        AnchoredDraggableState<DictionarySwipeRevealValue>(
            initialValue = DictionarySwipeRevealValue.Covered,
            anchors = anchors,
        )
    }
    val settleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val flingBehavior = AnchoredDraggableDefaults.flingBehavior(
        state = revealState,
        positionalThreshold = { distance -> distance * 0.45f },
        animationSpec = settleSpec,
    )

    LaunchedEffect(isRevealed, settleSpec) {
        val target = if (isRevealed) {
            DictionarySwipeRevealValue.Revealed
        } else {
            DictionarySwipeRevealValue.Covered
        }
        revealState.animateTo(target, settleSpec)
    }

    LaunchedEffect(revealState.currentValue) {
        onRevealChange(revealState.currentValue == DictionarySwipeRevealValue.Revealed)
    }

    Box(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.matchParentSize(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier
                    .width(actionWidth)
                    .fillMaxHeight()
                    .clickable(enabled = enabled) { onDelete() },
                shape = reorderableItemShape,
                color = colorScheme.error,
                border = hoshiContainerBorder(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = stringResource(R.string.dictionary_delete_action),
                        tint = colorScheme.onError,
                    )
                }
            }
        }

        val offsetX = revealState.requireOffset().roundToInt()
        Surface(
            modifier = Modifier
                .offset { IntOffset(offsetX, 0) }
                .anchoredDraggable(
                    state = revealState,
                    orientation = Orientation.Horizontal,
                    enabled = swipeEnabled,
                    flingBehavior = flingBehavior,
                )
                .clickable(
                    enabled = isRevealed,
                    onClick = { onRevealChange(false) },
                ),
            shape = reorderableItemShape,
            color = hoshiSurfaces.group,
            border = hoshiContainerBorder(),
            tonalElevation = 0.dp,
        ) {
            DictionaryRowContent(
                dictionary = dictionary,
                onEnabledChange = onEnabledChange,
                enabled = enabled,
                handle = handle,
                longPress = longPress,
            )
        }
    }
}

@Composable
private fun DictionaryRowContent(
    dictionary: DictionaryInfo,
    onEnabledChange: ((Boolean) -> Unit)?,
    enabled: Boolean,
    handle: Modifier = Modifier,
    longPress: Modifier = Modifier,
    lifted: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .padding(start = 6.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReorderDragHandle(
            description = stringResource(R.string.dictionary_reorder_action),
            modifier = handle,
            lifted = lifted,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .then(longPress)
                .padding(start = 6.dp, end = 12.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = dictionary.index.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = dictionary.index.revision.ifBlank { dictionary.path.name },
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Switch(
            checked = dictionary.isEnabled,
            onCheckedChange = onEnabledChange,
            enabled = enabled,
            // A display-only switch needs the same space as the interactive one.
            modifier = Modifier.width(52.dp),
        )
    }
}
