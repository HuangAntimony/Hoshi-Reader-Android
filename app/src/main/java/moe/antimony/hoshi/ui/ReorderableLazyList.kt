package moe.antimony.hoshi.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import kotlin.math.abs
import kotlin.math.roundToInt

internal val reorderableItemShape = RoundedCornerShape(20.dp)

private const val HoldMenuDelayAfterLiftMillis = 300L

internal enum class ReorderHoldMenuPhase { Lifted, Held, Released, Dismissed }

internal data class ReorderGestures(
    val handle: Modifier = Modifier,
    val longPress: Modifier = Modifier,
)

internal class ReorderableGroup<T>(
    val id: String,
    items: List<T>,
    itemKey: (T) -> String,
    val onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    val enabled: Boolean = true,
    val rowHeight: Dp? = null,
    val horizontalPadding: Dp = 0.dp,
    val verticalPadding: Dp = 6.dp,
    val itemShape: Shape = reorderableItemShape,
    val liftedSurface: @Composable (@Composable () -> Unit) -> Unit = { content -> ReorderLiftedSurface(itemShape, content) },
    val onDragStarted: () -> Unit = {},
    val menuOnEarlyRelease: Boolean = false,
    val eInkSlotPreview: (@Composable (@Composable () -> Unit) -> Unit)? = null,
    private val itemZIndex: (T) -> Float = { 0f },
    private val onHoldMenu: ((item: T, phase: ReorderHoldMenuPhase) -> Unit)? = null,
    private val row: @Composable (item: T, gestures: ReorderGestures, lifted: Boolean, reordering: Boolean) -> Unit,
) {
    private val itemsByKey = items.associateBy { "$id:${itemKey(it)}" }
    internal val keys = itemsByKey.keys.toList()
    internal fun item(key: String): T = itemsByKey.getValue(key)
    internal fun zIndex(key: String): Float = itemZIndex(item(key))
    internal val hasHoldMenu = onHoldMenu != null

    internal fun showHoldMenu(key: String, phase: ReorderHoldMenuPhase) {
        if (key in itemsByKey) onHoldMenu?.invoke(itemsByKey.getValue(key), phase)
    }

    @Composable
    internal fun Content(key: String, gestures: ReorderGestures, lifted: Boolean, reordering: Boolean) {
        row(itemsByKey.getValue(key), gestures, lifted, reordering)
    }
}

private fun Modifier.reorderRow(group: ReorderableGroup<*>, measuredContentHeight: Dp? = null): Modifier =
    padding(horizontal = group.horizontalPadding, vertical = group.verticalPadding)
        .fillMaxWidth()
        .then((group.rowHeight ?: measuredContentHeight)?.let { Modifier.height(it) } ?: Modifier)

internal class ReorderableLazyListScope(
    private val displayedKeys: (ReorderableGroup<*>) -> List<String>,
    private val content: @Composable LazyItemScope.(ReorderableGroup<*>, String) -> Unit,
) {
    fun LazyListScope.reorderableItems(group: ReorderableGroup<*>) {
        items(displayedKeys(group), key = { it }) { key ->
            content(group, key)
        }
    }
}

internal class ReorderableLazyGridScope(
    private val displayedKeys: (ReorderableGroup<*>) -> List<String>,
    private val content: @Composable LazyGridItemScope.(ReorderableGroup<*>, String) -> Unit,
) {
    fun <T> LazyGridScope.reorderableItems(
        group: ReorderableGroup<T>,
        span: LazyGridItemSpanScope.(T) -> GridItemSpan = { GridItemSpan(1) },
    ) {
        items(displayedKeys(group), key = { it }, span = { key -> span(group.item(key)) }) { key ->
            content(group, key)
        }
    }
}

@Composable
internal fun ReorderableLazyColumn(
    groups: List<ReorderableGroup<*>>,
    modifier: Modifier = Modifier,
    listModifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    onDraggingChange: ((Boolean) -> Unit)? = null,
    content: LazyListScope.(ReorderableLazyListScope) -> Unit,
) {
    val padding by rememberUpdatedState(contentPadding.horizontalPixels())
    val layout = remember(listState) {
        val viewport by derivedStateOf {
            val info = listState.layoutInfo
            val width = (info.viewportSize.width - padding.left - padding.right).coerceAtLeast(0)
            val items = info.visibleItemsInfo.map { item ->
                ReorderItem(
                    item.index,
                    item.key,
                    IntOffset(padding.left, item.offset - info.viewportStartOffset),
                    IntSize(width, item.size),
                )
            }
            ReorderViewport(info.viewportSize, padding, info.totalItemsCount, items)
        }
        ReorderLayout(
            state = listState,
            isGrid = false,
            viewport = { viewport },
            keepPosition = { listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset) },
        )
    }
    ReorderableContainer(groups, modifier.fillMaxSize(), layout, onDraggingChange) { input, rows ->
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            modifier = Modifier.fillMaxWidth().then(listModifier).then(input),
        ) {
            content(ReorderableLazyListScope(rows::displayedKeys) { group, key ->
                rows.Item(
                    group, key,
                    Modifier.animateItem(fadeInSpec = null, placementSpec = rows.placementSpec(key), fadeOutSpec = null),
                )
            })
        }
    }
}

@Composable
internal fun ReorderableLazyGrid(
    groups: List<ReorderableGroup<*>>,
    columns: GridCells,
    modifier: Modifier = Modifier,
    gridModifier: Modifier = Modifier,
    gridState: LazyGridState = rememberLazyGridState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    onDraggingChange: ((Boolean) -> Unit)? = null,
    content: LazyGridScope.(ReorderableLazyGridScope) -> Unit,
) {
    val padding by rememberUpdatedState(contentPadding.horizontalPixels())
    val layout = remember(gridState) {
        val viewport by derivedStateOf {
            val info = gridState.layoutInfo
            val origin = IntOffset(padding.left, -info.viewportStartOffset)
            val items = info.visibleItemsInfo.mapNotNull { item ->
                if (item.row == LazyGridItemInfo.UnknownRow) return@mapNotNull null
                // Grid offsets already account for RTL within the content area.
                ReorderItem(item.index, item.key, item.offset + origin, item.size)
            }
            ReorderViewport(info.viewportSize, padding, info.totalItemsCount, items)
        }
        ReorderLayout(
            state = gridState,
            isGrid = true,
            viewport = { viewport },
            keepPosition = { gridState.requestScrollToItem(gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset) },
        )
    }
    ReorderableContainer(groups, modifier.fillMaxSize(), layout, onDraggingChange) { input, rows ->
        LazyVerticalGrid(
            columns = columns,
            state = gridState,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            horizontalArrangement = horizontalArrangement,
            modifier = Modifier.fillMaxWidth().then(input).then(gridModifier),
        ) {
            content(ReorderableLazyGridScope(rows::displayedKeys) { group, key ->
                val zIndex by remember(group, key) { derivedStateOf { group.zIndex(key) } }
                rows.Item(
                    group, key,
                    Modifier.zIndex(zIndex).animateItem(fadeInSpec = null, placementSpec = rows.gridPlacementSpec(group, key), fadeOutSpec = null),
                )
            })
        }
    }
}

@Composable
private fun PaddingValues.horizontalPixels(): HorizontalPadding {
    val direction = LocalLayoutDirection.current
    return with(LocalDensity.current) {
        HorizontalPadding(calculateLeftPadding(direction).roundToPx(), calculateRightPadding(direction).roundToPx())
    }
}

@Composable
private fun ReorderableContainer(
    groups: List<ReorderableGroup<*>>,
    modifier: Modifier,
    layout: ReorderLayout,
    onDraggingChange: ((Boolean) -> Unit)? = null,
    content: @Composable (input: Modifier, rows: ReorderRows) -> Unit,
) {
    val density = LocalDensity.current
    val edgeThreshold = with(density) { 72.dp.toPx() }
    val maxScrollPerSecond = with(density) { 1_100.dp.toPx() }
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    val currentGroups by rememberUpdatedState(groups)
    val layoutKeys = groups.map { it.id to it.keys }
    val currentLayoutKeys by rememberUpdatedState(layoutKeys)
    val eInk = LocalHoshiEInkMode.current
    val reorder = remember(layout) { ListReorder(layout) }
    val session = reorder.session
    val landing = session?.landing

    val notifyDrag by rememberUpdatedState(onDraggingChange)
    if (session?.moved == true) {
        DisposableEffect(Unit) {
            notifyDrag?.invoke(true)
            onDispose { notifyDrag?.invoke(false) }
        }
    }

    LaunchedEffect(layoutKeys, groups.map { it.enabled }) {
        val active = reorder.session
        if (active != null && active.landing == null) {
            val group = groups.firstOrNull { it.id == active.groupId }
            if (active.layoutKeys != layoutKeys || group?.enabled != true) {
                if (active.holdMenuPhase != null) group?.showHoldMenu(active.key, ReorderHoldMenuPhase.Dismissed)
                reorder.session = null
            }
        }
    }
    LaunchedEffect(session, session?.moved) {
        if (session == null || session.holdMenuPhase != ReorderHoldMenuPhase.Lifted) return@LaunchedEffect
        val group = currentGroups.firstOrNull { it.id == session.groupId && it.hasHoldMenu } ?: return@LaunchedEffect
        delay(HoldMenuDelayAfterLiftMillis)
        if (reorder.session === session && !session.moved && session.layoutKeys == currentLayoutKeys) {
            session.holdMenuPhase = ReorderHoldMenuPhase.Held
            group.showHoldMenu(session.key, ReorderHoldMenuPhase.Held)
        }
    }
    LaunchedEffect(session, landing) {
        if (session == null) return@LaunchedEffect
        if (landing != null) {
            try {
                if (!eInk) {
                    Animatable(0f).animateTo(1f, tween(180, easing = FastOutSlowInEasing)) {
                        // Repacking variable spans can move the destination to another line on the drop frame.
                        session.settlingPosition = lerp(landing.start, reorder.landingPosition(session) ?: landing.end, value)
                    }
                }
            } finally {
                reorder.session = null
            }
        } else {
            if (!session.moved) snapshotFlow { session.moved }.first { it }
            var previousFrame: Long? = null
            while (reorder.session === session && session.landing == null) {
                if (!reorder.matchesLayout(session)) {
                    reorder.session = null
                    break
                }
                reorder.updateTarget(session)
                val pointer = session.pointer
                if (reorder.scrollDelta(session, edgeThreshold, maxScrollPerSecond) == 0f) {
                    snapshotFlow { session.pointer }.first { it != pointer }
                    previousFrame = null
                    continue
                }
                val frame = withFrameMillis { it }
                if (reorder.session !== session || session.landing != null) break
                val frameSeconds = previousFrame?.let { (frame - it).coerceAtMost(32L) / 1_000f } ?: 0f
                previousFrame = frame
                val delta = reorder.scrollDelta(session, edgeThreshold, maxScrollPerSecond * frameSeconds)
                if (delta != 0f && layout.state.scrollBy(delta) != 0f) {
                    reorder.updateTarget(session, scrolled = true)
                }
            }
        }
    }

    val input = Modifier.pointerInput(reorder) {
        // The list owns the gesture because a lifted row's contents are removed from its lazy slot.
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val press = reorder.takePress(down.id) ?: return@awaitEachGesture
            val group = currentGroups.firstOrNull { press.key in it.keys && it.enabled }
                ?: return@awaitEachGesture
            val canHoldMenu = press.longPress && group.hasHoldMenu
            if (reorder.session != null || (group.keys.size < 2 && !canHoldMenu)) return@awaitEachGesture
            var drag: DragSession? = null
            try {
                if (press.longPress) {
                    val held = awaitLongPressOrCancellation(down.id)
                        ?: return@awaitEachGesture
                    if (held.id != down.id) return@awaitEachGesture
                    val latest = currentGroups.firstOrNull {
                        it.id == group.id && it.enabled && it.keys == group.keys
                    } ?: return@awaitEachGesture
                    drag = reorder.start(
                        press.key, latest, currentLayoutKeys, down.position, held.position, fromHold = true,
                    ) ?: return@awaitEachGesture
                    latest.onDragStarted()
                    if (latest.hasHoldMenu) {
                        drag.holdMenuPhase = ReorderHoldMenuPhase.Lifted
                        latest.showHoldMenu(drag.key, ReorderHoldMenuPhase.Lifted)
                    }
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                }
                while (reorder.session === drag) {
                    // Handle movement is claimed before the scrollable sees it on the main pass.
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed) break
                    val active = drag
                    if (active != null) {
                        val holdOrigin = active.holdOrigin
                        if (active.moved || (holdOrigin != null &&
                                (change.position - holdOrigin).getDistance() > viewConfiguration.touchSlop)
                        ) {
                            if (active.holdMenuPhase != null) {
                                group.showHoldMenu(active.key, ReorderHoldMenuPhase.Dismissed)
                                active.holdMenuPhase = null
                            }
                            active.moved = true
                            active.pointer = change.position
                        }
                        change.consume()
                        if (change.changedToUpIgnoreConsumed()) {
                            if (active.holdMenuPhase == ReorderHoldMenuPhase.Held ||
                                (active.holdMenuPhase == ReorderHoldMenuPhase.Lifted && group.menuOnEarlyRelease)
                            ) {
                                reorder.session = null
                                group.showHoldMenu(active.key, ReorderHoldMenuPhase.Released)
                            } else {
                                val latest = currentGroups.firstOrNull { it.id == active.groupId && it.enabled }
                                if (active.moved && latest != null && active.layoutKeys == currentLayoutKeys &&
                                    reorder.matchesLayout(active)
                                ) reorder.drop(active, group.onMove)
                            }
                            break
                        }
                    } else {
                        if (change.changedToUp()) break
                        val distance = change.position - down.position
                        val slop = viewConfiguration.touchSlop
                        val horizontalDrag = abs(distance.x) > slop && abs(distance.x) > abs(distance.y)
                        if (!layout.isGrid && horizontalDrag) {
                            break
                        }
                        if ((if (layout.isGrid) distance.getDistance() else abs(distance.y)) <= slop) {
                            continue
                        }
                        val latest = currentGroups.firstOrNull { it.id == group.id && it.enabled }
                            ?: break
                        drag = reorder.start(
                            press.key, latest, currentLayoutKeys, down.position, change.position, fromHold = false,
                        ) ?: break
                        latest.onDragStarted()
                        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                        change.consume()
                    }
                }
            } finally {
                if (drag != null && reorder.session === drag && drag.landing == null) {
                    if (drag.holdMenuPhase != null) group.showHoldMenu(drag.key, ReorderHoldMenuPhase.Dismissed)
                    reorder.session = null
                }
            }
        }
    }

    Box(modifier.clipToBounds()) {
        // The slot owns the stationary preview. Keep the drag surface measured and ready
        // to follow the original pointer as soon as the user moves.
        content(input, ReorderRows(reorder, session?.takeIf { it.holdMenuPhase == null }, eInk))
        val presentedDrag = session
        val activeGroup = presentedDrag?.let { active -> groups.firstOrNull { it.id == active.groupId && active.key in it.keys } }
        if (presentedDrag != null && activeGroup != null && !(eInk && activeGroup.eInkSlotPreview != null)) {
            val measuredHeight = with(density) {
                (presentedDrag.size.height - 2 * activeGroup.verticalPadding.roundToPx()).coerceAtLeast(0).toDp()
            }
            Box(
                modifier = Modifier
                    .align(AbsoluteAlignment.TopLeft)
                    .absoluteOffset {
                        val position = reorder.overlayPosition(presentedDrag)
                        IntOffset(position.x.roundToInt(), position.y.roundToInt())
                    }
                    .width(with(density) { presentedDrag.size.width.toDp() })
                    .reorderRow(activeGroup, measuredHeight)
                    .graphicsLayer { alpha = if (presentedDrag.holdMenuPhase == null) 1f else 0f }
                    .then(if (presentedDrag.holdMenuPhase != null) Modifier.clearAndSetSemantics {} else Modifier),
                propagateMinConstraints = true,
            ) {
                activeGroup.liftedSurface {
                    activeGroup.Content(presentedDrag.key, ReorderGestures(), lifted = true, reordering = true)
                }
            }
        }
    }
}

@Composable
internal fun ReorderLiftedSurface(shape: Shape, content: @Composable () -> Unit) {
    val eInk = LocalHoshiEInkMode.current
    Surface(
        shape = shape,
        color = if (eInk) hoshiSurfaces.group else MaterialTheme.colorScheme.secondaryContainer,
        border = if (eInk) BorderStroke(2.dp, MaterialTheme.colorScheme.outline) else null,
        shadowElevation = if (eInk) 0.dp else 6.dp,
        content = content,
    )
}

private class ReorderRows(
    private val reorder: ListReorder,
    private val drag: DragSession?,
    private val eInk: Boolean,
) {
    fun displayedKeys(group: ReorderableGroup<*>): List<String> =
        if (drag?.groupId == group.id && drag.original == group.keys) drag.preview else group.keys

    fun placementSpec(key: String) = if (drag?.key == key || eInk) null else tween<IntOffset>(160)

    // Arm the group's neighbors on pickup so the first swap animates too.
    fun gridPlacementSpec(group: ReorderableGroup<*>, key: String) =
        if (reorder.session?.groupId == group.id) placementSpec(key) else null

    @Composable
    fun Item(group: ReorderableGroup<*>, key: String, modifier: Modifier) {
        if (drag?.key == key) {
            val measuredHeight = with(LocalDensity.current) {
                (drag.size.height - 2 * group.verticalPadding.roundToPx()).coerceAtLeast(0).toDp()
            }
            val slot = modifier.reorderRow(group, measuredHeight)
            val preview = group.eInkSlotPreview
            if (eInk && preview != null) {
                Box(slot.zIndex(1f), propagateMinConstraints = true) {
                    preview { group.Content(key, ReorderGestures(), lifted = true, reordering = true) }
                }
            } else {
                val primary = MaterialTheme.colorScheme.primary
                Surface(
                    modifier = slot,
                    shape = group.itemShape,
                    color = if (eInk) hoshiSurfaces.group else primary.copy(alpha = 0.08f),
                    border = if (eInk) {
                        BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
                    } else {
                        BorderStroke(1.dp, primary.copy(alpha = 0.35f))
                    },
                    content = {},
                )
            }
        } else {
            Box(modifier.reorderRow(group)) {
                group.Content(
                    key = key,
                    gestures = ReorderGestures(
                        handle = Modifier.reorderPress(reorder, key, longPress = false),
                        longPress = Modifier.reorderPress(reorder, key, longPress = true),
                    ),
                    lifted = false,
                    reordering = drag != null,
                )
            }
        }
    }
}

private fun Modifier.reorderPress(reorder: ListReorder, key: String, longPress: Boolean): Modifier =
    pointerInput(reorder, key, longPress) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            reorder.press(down.id, key, longPress)
        }
    }

@Composable
internal fun ReorderDragHandle(
    description: String,
    modifier: Modifier = Modifier,
    lifted: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .width(48.dp)
            .height(48.dp)
            .semantics { if (!lifted) contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.DragIndicator,
            contentDescription = null,
            tint = if (lifted && !LocalHoshiEInkMode.current) colors.onSecondaryContainer else colors.onSurfaceVariant,
        )
    }
}

private class ReorderLayout(
    val state: ScrollableState,
    val isGrid: Boolean,
    val viewport: () -> ReorderViewport,
    val keepPosition: () -> Unit,
)

private data class HorizontalPadding(val left: Int, val right: Int)

private data class ReorderViewport(
    val size: IntSize,
    val padding: HorizontalPadding,
    val totalItems: Int,
    val items: List<ReorderItem>,
)

private data class ReorderItem(
    val index: Int,
    val key: Any,
    val offset: IntOffset,
    val size: IntSize,
) {
    val position: Offset get() = Offset(offset.x.toFloat(), offset.y.toFloat())
    val center: Offset get() = position + Offset(size.width / 2f, size.height / 2f)
}

private class ListReorder(private val layout: ReorderLayout) {
    var session by mutableStateOf<DragSession?>(null)
    private var pressed: Press? = null

    fun press(pointer: PointerId, key: String, longPress: Boolean) {
        pressed = Press(pointer, key, longPress)
    }

    fun takePress(pointer: PointerId): Press? {
        val press = pressed?.takeIf { it.pointer == pointer }
        pressed = null
        return press
    }

    fun start(
        key: String,
        group: ReorderableGroup<*>,
        layoutKeys: List<Pair<String, List<String>>>,
        down: Offset,
        pointer: Offset,
        fromHold: Boolean,
    ): DragSession? {
        val viewport = layout.viewport()
        val item = viewport.items.firstOrNull { it.key == key } ?: return null
        val index = group.keys.indexOf(key)
        if (index < 0) return null
        return DragSession(
            key = key,
            groupId = group.id,
            layoutKeys = layoutKeys,
            original = group.keys,
            firstIndex = item.index - index,
            sourceIndex = index,
            totalItems = viewport.totalItems,
            size = item.size,
            grabOffset = down - item.position,
            initialPointer = pointer,
            holdOrigin = pointer.takeIf { fromHold },
        ).also { session = it }
    }

    fun matchesLayout(drag: DragSession): Boolean {
        val viewport = layout.viewport()
        return viewport.totalItems == drag.totalItems && viewport.items.none { item ->
            (item.index in drag.firstIndex..drag.lastIndex) != (item.key in drag.original)
        }
    }

    fun overlayPosition(drag: DragSession, viewport: ReorderViewport = layout.viewport()): Offset {
        if (drag.landing != null) return drag.settlingPosition
        val first = viewport.items.firstOrNull { it.index == drag.firstIndex }
        val last = viewport.items.lastOrNull { it.index == drag.lastIndex }
        val maxTop = (viewport.size.height - drag.size.height).coerceAtLeast(0)
        val top = (first?.offset?.y ?: 0).coerceIn(0, maxTop)
        val bottom = (last?.offset?.y ?: maxTop).coerceIn(top, maxTop)
        val left = viewport.padding.left
        val right = (viewport.size.width - viewport.padding.right - drag.size.width).coerceAtLeast(left)
        val position = drag.pointer - drag.grabOffset
        return Offset(position.x.coerceIn(left.toFloat(), right.toFloat()), position.y.coerceIn(top.toFloat(), bottom.toFloat()))
    }

    fun scrollDelta(drag: DragSession, threshold: Float, maxDelta: Float): Float {
        val viewport = layout.viewport()
        val delta = ReorderableListGeometry.autoScrollDelta(
            pointerY = drag.pointer.y,
            viewportStart = 0f,
            viewportEnd = viewport.size.height.toFloat(),
            edgeThreshold = threshold,
            maxDelta = maxDelta,
        )
        if (delta > 0f && layout.state.canScrollForward) {
            val last = viewport.items.lastOrNull { it.index == drag.lastIndex } ?: return delta
            return delta.coerceAtMost((last.offset.y + last.size.height - viewport.size.height).coerceAtLeast(0).toFloat())
        }
        if (delta < 0f && layout.state.canScrollBackward) {
            val first = viewport.items.firstOrNull { it.index == drag.firstIndex } ?: return delta
            return delta.coerceAtLeast(first.offset.y.coerceAtMost(0).toFloat())
        }
        return 0f
    }

    fun landingPosition(drag: DragSession): Offset? =
        layout.viewport().items.firstOrNull { it.key == drag.key && it.index == drag.firstIndex + drag.targetIndex }?.position

    fun updateTarget(drag: DragSession, viewport: ReorderViewport = layout.viewport(), scrolled: Boolean = false) {
        // Neighbor placement alone is not a second move. In particular, releasing a still
        // finger must commit the preview even if a wide book has wrapped beneath that finger.
        if (!scrolled && drag.lastTargetPointer == drag.pointer) return
        drag.lastTargetPointer = drag.pointer
        val center = overlayPosition(drag, viewport) + Offset(drag.size.width / 2f, drag.size.height / 2f)
        if (!scrolled && drag.lastHit?.contains(center) == true) return
        drag.lastHit = null
        val centers = viewport.items.mapNotNull { item ->
            val index = item.index - drag.firstIndex
            if (index !in drag.original.indices || item.key !in drag.original) return@mapNotNull null
            ReorderableListGeometry.ItemCenter(index, item.center)
        }
        val target = ReorderableListGeometry.targetIndex(
            startIndex = drag.targetIndex,
            draggedCenter = center,
            visibleItems = centers,
        )
        if (target == drag.targetIndex) return
        drag.targetIndex = target
        // A width change can wrap the hit item away from a nearly stationary finger.
        // Keep this insertion while the drag is still inside the slot it just entered.
        drag.lastHit = viewport.items.firstOrNull { it.index == drag.firstIndex + target }?.let {
            Rect(it.position, it.size.toSize())
        }
        // Keep the current viewport when a new slot order moves its first visible key.
        layout.keepPosition()
    }

    fun drop(drag: DragSession, onMove: (Int, Int) -> Unit) {
        val viewport = layout.viewport()
        updateTarget(drag, viewport)
        val start = overlayPosition(drag, viewport)
        val slot = viewport.items.firstOrNull { it.index == drag.firstIndex + drag.targetIndex }
        if (slot != null) {
            drag.settlingPosition = start
            drag.landing = DragLanding(start, slot.position)
        }
        if (drag.targetIndex != drag.sourceIndex) onMove(drag.sourceIndex, drag.targetIndex)
    }
}

private data class Press(val pointer: PointerId, val key: String, val longPress: Boolean)

private class DragSession(
    val key: String,
    val groupId: String,
    val layoutKeys: List<Pair<String, List<String>>>,
    val original: List<String>,
    val firstIndex: Int,
    val sourceIndex: Int,
    val totalItems: Int,
    val size: IntSize,
    val grabOffset: Offset,
    initialPointer: Offset,
    val holdOrigin: Offset?,
) {
    val lastIndex = firstIndex + original.lastIndex
    var moved by mutableStateOf(holdOrigin == null)
    var lastHit: Rect? = null
    var lastTargetPointer: Offset? = null
    var holdMenuPhase by mutableStateOf<ReorderHoldMenuPhase?>(null)
    var pointer by mutableStateOf(initialPointer)
    var targetIndex by mutableIntStateOf(sourceIndex)
    var landing by mutableStateOf<DragLanding?>(null)
    var settlingPosition by mutableStateOf(Offset.Zero)
    val preview: List<String>
        get() = ReorderableListGeometry.previewOrder(original, sourceIndex, targetIndex)
}

private data class DragLanding(val start: Offset, val end: Offset)
