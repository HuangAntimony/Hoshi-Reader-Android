package moe.antimony.hoshi.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import kotlin.math.abs
import kotlin.math.roundToInt

internal val reorderableItemShape = RoundedCornerShape(20.dp)

internal enum class ReorderHoldMenuPhase { Held, Released, Dismissed }

internal class ReorderableGroup<T>(
    val id: String,
    items: List<T>,
    itemKey: (T) -> String,
    val onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    val enabled: Boolean = true,
    val rowHeight: Dp? = null,
    val horizontalPadding: Dp = 0.dp,
    val verticalPadding: Dp = 6.dp,
    val onDragStarted: () -> Unit = {},
    private val onHoldMenu: ((item: T, phase: ReorderHoldMenuPhase) -> Unit)? = null,
    private val row: @Composable (item: T, handle: Modifier, longPress: Modifier, lifted: Boolean, reordering: Boolean) -> Unit,
) {
    private val itemsByKey = items.associateBy { "$id:${itemKey(it)}" }
    internal val keys = itemsByKey.keys.toList()
    internal val hasHoldMenu = onHoldMenu != null

    internal fun showHoldMenu(key: String, phase: ReorderHoldMenuPhase) {
        if (key in itemsByKey) onHoldMenu?.invoke(itemsByKey.getValue(key), phase)
    }

    @Composable
    internal fun Content(key: String, handle: Modifier, longPress: Modifier, lifted: Boolean, reordering: Boolean) {
        row(itemsByKey.getValue(key), handle, longPress, lifted, reordering)
    }

    internal fun rowModifier(measuredContentHeight: Dp? = null): Modifier =
        Modifier
            .padding(horizontal = horizontalPadding, vertical = verticalPadding)
            .fillMaxWidth()
            .then((rowHeight ?: measuredContentHeight)?.let { Modifier.height(it) } ?: Modifier)
}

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

@Composable
internal fun ReorderableLazyColumn(
    groups: List<ReorderableGroup<*>>,
    modifier: Modifier = Modifier.fillMaxSize(),
    listModifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(0.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: LazyListScope.(ReorderableLazyListScope) -> Unit,
) {
    val density = LocalDensity.current
    val edgeThreshold = with(density) { 72.dp.toPx() }
    val maxScrollPerSecond = with(density) { 1_100.dp.toPx() }
    val menuHoldMillis = LocalViewConfiguration.current.longPressTimeoutMillis
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    val currentGroups by rememberUpdatedState(groups)
    val layoutKeys = groups.map { it.id to it.keys }
    val currentLayoutKeys by rememberUpdatedState(layoutKeys)
    val eInk = LocalHoshiEInkMode.current
    val reorder = remember(listState) { ListReorder(listState) }
    val session = reorder.session
    val landing = session?.landing
    val presentedDrag = session?.takeUnless { it.menuVisible }

    LaunchedEffect(layoutKeys, groups.map { it.enabled }) {
        val active = reorder.session
        if (active != null && active.landing == null) {
            val group = groups.firstOrNull { it.id == active.groupId }
            if (active.layoutKeys != layoutKeys || group?.enabled != true) {
                if (active.menuVisible) group?.showHoldMenu(active.key, ReorderHoldMenuPhase.Dismissed)
                reorder.session = null
            }
        }
    }
    LaunchedEffect(session, session?.moved) {
        if (session == null || session.holdOrigin == null || session.moved) return@LaunchedEffect
        val group = currentGroups.firstOrNull { it.id == session.groupId && it.hasHoldMenu } ?: return@LaunchedEffect
        delay(menuHoldMillis)
        if (reorder.session === session && !session.moved && session.layoutKeys == currentLayoutKeys) {
            session.menuVisible = true
            group.showHoldMenu(session.key, ReorderHoldMenuPhase.Held)
        }
    }
    LaunchedEffect(session, landing) {
        if (session == null) return@LaunchedEffect
        if (landing != null) {
            try {
                if (!eInk) {
                    Animatable(landing.start).animateTo(landing.end, tween(180, easing = FastOutSlowInEasing)) {
                        session.settlingTop = value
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
                val pointerY = session.pointerY
                if (reorder.scrollDelta(session, edgeThreshold, maxScrollPerSecond) == 0f) {
                    snapshotFlow { session.pointerY }.first { it != pointerY }
                    previousFrame = null
                    continue
                }
                val frame = withFrameMillis { it }
                if (reorder.session !== session || session.landing != null) break
                val frameSeconds = previousFrame?.let { (frame - it).coerceAtMost(32L) / 1_000f } ?: 0f
                previousFrame = frame
                val delta = reorder.scrollDelta(session, edgeThreshold, maxScrollPerSecond * frameSeconds)
                if (delta != 0f) listState.scrollBy(delta)
            }
        }
    }

    Box(modifier.clipToBounds()) {
        LazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            modifier = Modifier
                .fillMaxWidth()
                .then(listModifier)
                .pointerInput(reorder) {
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
                                    press.key, latest, currentLayoutKeys, down.position.y, held.position, fromHold = true,
                                ) ?: return@awaitEachGesture
                                latest.onDragStarted()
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
                                            (change.position - holdOrigin).getDistance() > viewConfiguration.touchSlop &&
                                            active.original.size > 1)
                                    ) {
                                        if (active.menuVisible) {
                                            group.showHoldMenu(active.key, ReorderHoldMenuPhase.Dismissed)
                                            active.menuVisible = false
                                        }
                                        active.moved = true
                                        active.pointerY = reorder.layoutY(change.position.y)
                                    }
                                    change.consume()
                                    if (change.changedToUpIgnoreConsumed()) {
                                        if (active.menuVisible) {
                                            reorder.session = null
                                            group.showHoldMenu(active.key, ReorderHoldMenuPhase.Released)
                                        } else {
                                            val latest = currentGroups.firstOrNull { it.id == active.groupId && it.enabled }
                                            if (active.moved && latest != null && active.layoutKeys == currentLayoutKeys &&
                                                reorder.matchesLayout(active)
                                            ) reorder.drop(active, latest.onMove)
                                        }
                                        break
                                    }
                                } else {
                                    if (change.changedToUp()) break
                                    val distance = change.position - down.position
                                    val slop = viewConfiguration.touchSlop
                                    val horizontalDrag = abs(distance.x) > slop && abs(distance.x) > abs(distance.y)
                                    if (horizontalDrag) {
                                        break
                                    }
                                    if (abs(distance.y) <= slop) {
                                        continue
                                    }
                                    val latest = currentGroups.firstOrNull { it.id == group.id && it.enabled }
                                        ?: break
                                    drag = reorder.start(
                                        press.key, latest, currentLayoutKeys, down.position.y, change.position, fromHold = false,
                                    ) ?: break
                                    latest.onDragStarted()
                                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                                    change.consume()
                                }
                            }
                        } finally {
                            if (drag != null && reorder.session === drag && drag.landing == null) {
                                if (drag.menuVisible) group.showHoldMenu(drag.key, ReorderHoldMenuPhase.Dismissed)
                                reorder.session = null
                            }
                        }
                    }
                },
        ) {
            val scope = ReorderableLazyListScope(
                displayedKeys = { group ->
                    if (presentedDrag?.groupId == group.id && presentedDrag.original == group.keys) {
                        presentedDrag.preview
                    } else {
                        group.keys
                    }
                },
                content = { group, key ->
                    val slot = presentedDrag?.key == key
                    val placement = Modifier.animateItem(
                        fadeInSpec = null,
                        fadeOutSpec = null,
                        placementSpec = if (slot || eInk) null else tween(160),
                    )
                    if (presentedDrag != null && slot) {
                        val measuredHeight = with(density) {
                            (presentedDrag.height - 2 * group.verticalPadding.roundToPx()).coerceAtLeast(0).toDp()
                        }
                        val primary = MaterialTheme.colorScheme.primary
                        Surface(
                            modifier = placement.then(group.rowModifier(measuredHeight)),
                            shape = reorderableItemShape,
                            color = if (eInk) hoshiSurfaces.group else primary.copy(alpha = 0.08f),
                            border = if (eInk) {
                                BorderStroke(2.dp, MaterialTheme.colorScheme.outline)
                            } else {
                                BorderStroke(1.dp, primary.copy(alpha = 0.35f))
                            },
                            content = {},
                        )
                    } else {
                        Box(placement.then(group.rowModifier())) {
                            group.Content(
                                key = key,
                                handle = Modifier.reorderPress(reorder, key, longPress = false),
                                longPress = Modifier.reorderPress(reorder, key, longPress = true),
                                lifted = false,
                                reordering = presentedDrag != null,
                            )
                        }
                    }
                },
            )
            content(scope)
        }
        val activeGroup = presentedDrag?.let { active -> groups.firstOrNull { it.id == active.groupId && active.key in it.keys } }
        if (presentedDrag != null && activeGroup != null) {
            val measuredHeight = with(density) {
                (presentedDrag.height - 2 * activeGroup.verticalPadding.roundToPx()).coerceAtLeast(0).toDp()
            }
            Surface(
                modifier = Modifier
                    .offset { IntOffset(0, reorder.overlayTop(presentedDrag).roundToInt() - listState.layoutInfo.viewportStartOffset) }
                    .then(activeGroup.rowModifier(measuredHeight)),
                shape = reorderableItemShape,
                color = if (eInk) hoshiSurfaces.group else MaterialTheme.colorScheme.secondaryContainer,
                border = if (eInk) BorderStroke(2.dp, MaterialTheme.colorScheme.outline) else null,
                shadowElevation = if (eInk) 0.dp else 6.dp,
            ) {
                activeGroup.Content(presentedDrag.key, Modifier, Modifier, lifted = true, reordering = true)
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

private class ListReorder(private val listState: LazyListState) {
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

    fun layoutY(y: Float): Float = y + listState.layoutInfo.viewportStartOffset

    fun start(
        key: String,
        group: ReorderableGroup<*>,
        layoutKeys: List<Pair<String, List<String>>>,
        downY: Float,
        pointer: Offset,
        fromHold: Boolean,
    ): DragSession? {
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return null
        val index = group.keys.indexOf(key)
        if (index < 0) return null
        return DragSession(
            key = key,
            groupId = group.id,
            layoutKeys = layoutKeys,
            original = group.keys,
            firstIndex = item.index - index,
            sourceIndex = index,
            totalItems = listState.layoutInfo.totalItemsCount,
            height = item.size,
            grabOffset = layoutY(downY) - item.offset,
            initialPointerY = layoutY(pointer.y),
            holdOrigin = pointer.takeIf { fromHold },
        ).also { session = it }
    }

    fun matchesLayout(drag: DragSession): Boolean {
        val info = listState.layoutInfo
        return info.totalItemsCount == drag.totalItems && info.visibleItemsInfo.none { item ->
            (item.index in drag.firstIndex..drag.lastIndex) != (item.key in drag.original)
        }
    }

    fun overlayTop(drag: DragSession, info: LazyListLayoutInfo = listState.layoutInfo): Float {
        if (drag.landing != null) return drag.settlingTop
        val firstRow = info.visibleItemsInfo.firstOrNull { it.index == drag.firstIndex }
        val lastRow = info.visibleItemsInfo.lastOrNull { it.index == drag.lastIndex }
        val maxTop = (info.viewportEndOffset - drag.height).coerceAtLeast(info.viewportStartOffset)
        val top = (firstRow?.offset ?: info.viewportStartOffset).coerceIn(info.viewportStartOffset, maxTop)
        val bottom = (lastRow?.offset ?: maxTop).coerceIn(top, maxTop)
        return (drag.pointerY - drag.grabOffset).coerceIn(top.toFloat(), bottom.toFloat())
    }

    fun scrollDelta(drag: DragSession, threshold: Float, maxDelta: Float): Float {
        val info = listState.layoutInfo
        val delta = ReorderableListGeometry.autoScrollDelta(
            pointerY = drag.pointerY,
            viewportStart = info.viewportStartOffset.toFloat(),
            viewportEnd = info.viewportEndOffset.toFloat(),
            edgeThreshold = threshold,
            maxDelta = maxDelta,
        )
        if (delta > 0f && listState.canScrollForward) {
            val last = info.visibleItemsInfo.lastOrNull { it.index == drag.lastIndex } ?: return delta
            return delta.coerceAtMost((last.offset + last.size - info.viewportEndOffset).coerceAtLeast(0).toFloat())
        }
        if (delta < 0f && listState.canScrollBackward) {
            val first = info.visibleItemsInfo.firstOrNull { it.index == drag.firstIndex } ?: return delta
            return delta.coerceAtLeast((first.offset - info.viewportStartOffset).coerceAtMost(0).toFloat())
        }
        return 0f
    }

    fun updateTarget(drag: DragSession) {
        val info = listState.layoutInfo
        val visibleRows = info.visibleItemsInfo.mapNotNull { item ->
            val index = item.index - drag.firstIndex
            if (index !in drag.original.indices || item.key !in drag.original) return@mapNotNull null
            ReorderableListGeometry.RowBounds(index, item.offset.toFloat(), (item.offset + item.size).toFloat())
        }
        val target = ReorderableListGeometry.targetIndex(
            startIndex = drag.targetIndex,
            draggedCenterY = overlayTop(drag, info) + drag.height / 2f,
            visibleRows = visibleRows,
        )
        if (target == drag.targetIndex) return
        drag.targetIndex = target
        // Equal-height slots keep their viewport positions when the order changes.
        listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
    }

    fun drop(drag: DragSession, onMove: (Int, Int) -> Unit) {
        updateTarget(drag)
        val top = overlayTop(drag)
        val slot = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == drag.firstIndex + drag.targetIndex }
        if (slot != null) {
            drag.settlingTop = top
            drag.landing = DragLanding(top, slot.offset.toFloat())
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
    val height: Int,
    val grabOffset: Float,
    initialPointerY: Float,
    val holdOrigin: Offset?,
) {
    val lastIndex = firstIndex + original.lastIndex
    var moved by mutableStateOf(holdOrigin == null)
    var menuVisible by mutableStateOf(false)
    var pointerY by mutableFloatStateOf(initialPointerY)
    var targetIndex by mutableIntStateOf(sourceIndex)
    var landing by mutableStateOf<DragLanding?>(null)
    var settlingTop by mutableFloatStateOf(0f)
    val preview: List<String>
        get() = ReorderableListGeometry.previewOrder(original, sourceIndex, targetIndex)
}

private data class DragLanding(val start: Float, val end: Float)
