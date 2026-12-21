package moe.antimony.hoshi.features.statistics

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.abs
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.HoshiChoiceButtonGroup
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

/** Keep the wheel anchored to the edit button as the goal changes. */
@Composable
internal fun StatisticsGoalPicker(
    state: StatisticsTargetSettingsUi,
    onEvent: (StatisticsEvent) -> Unit,
) {
    val margin = with(LocalDensity.current) { 8.dp.roundToPx() }
    val position = remember(margin) { GoalPickerPositionProvider(margin) }
    val settings = state.values
    val type = settings.dailyTargetType
    val eInk = LocalHoshiEInkMode.current
    Popup(
        popupPositionProvider = position,
        onDismissRequest = { onEvent(StatisticsEvent.DismissTargetSettings) },
        properties = PopupProperties(focusable = true),
    ) {
        Surface(
            modifier = Modifier.width(260.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = hoshiSurfaces.overlay,
            shadowElevation = if (eInk) 0.dp else 8.dp,
            border = hoshiContainerBorder(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.statistics_goal_picker_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(if (type == DailyTargetType.Characters) R.string.statistics_goal_characters_per_day else R.string.statistics_goal_minutes_per_day),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HoshiChoiceButtonGroup(
                    labels = listOf(
                        stringResource(R.string.statistics_target_type_duration),
                        stringResource(R.string.statistics_target_type_characters),
                    ),
                    selectedIndex = if (type == DailyTargetType.Duration) 0 else 1,
                    onSelected = { index ->
                        val target = if (index == 0) DailyTargetType.Duration else DailyTargetType.Characters
                        onEvent(StatisticsEvent.SelectDailyTargetType(target))
                    },
                )
                key(type) {
                    val values = remember(type) {
                        when (type) {
                            DailyTargetType.Characters -> (StatisticsTargetDefaults.MinDailyCharacterTarget..StatisticsTargetDefaults.MaxDailyCharacterTarget step StatisticsTargetDefaults.DailyCharacterTargetStep).toList()
                            DailyTargetType.Duration -> (StatisticsTargetDefaults.MinDailyDurationTargetMinutes..StatisticsTargetDefaults.MaxDailyDurationTargetMinutes step StatisticsTargetDefaults.DailyDurationTargetStepMinutes).toList()
                        }
                    }
                    GoalValueWheel(
                        values = values,
                        value = if (type == DailyTargetType.Characters) settings.dailyCharacterTarget else settings.dailyDurationTargetMinutes,
                        onSelect = { value ->
                            onEvent(when (type) {
                                DailyTargetType.Characters -> StatisticsEvent.UpdateDailyCharacterTarget(value)
                                DailyTargetType.Duration -> StatisticsEvent.UpdateDailyDurationTargetMinutes(value)
                            })
                        },
                    )
                }
                state.error?.let { error ->
                    SelectionContainer {
                        Text(
                            error.asString(),
                            modifier = Modifier.heightIn(max = 120.dp).verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun GoalValueWheel(values: List<Int>, value: Int, onSelect: (Int) -> Unit) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = values.indexOf(value).coerceAtLeast(0))
    val currentValue by rememberUpdatedState(value)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val scope = rememberCoroutineScope()
    val eInk = LocalHoshiEInkMode.current
    LaunchedEffect(list) {
        // Only a transition from scrolling to idle commits a wheel selection.
        snapshotFlow { list.isScrollInProgress }.drop(1).collect { scrolling ->
            if (scrolling) return@collect
            val layout = list.layoutInfo
            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            val index = layout.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - center) }?.index
                ?: return@collect
            if (values[index] != currentValue) currentOnSelect(values[index])
        }
    }
    val itemHeight = with(LocalDensity.current) { 32.sp.toDp() + 4.dp }
    val sideItems = if (itemHeight > 44.dp) 1 else 2
    BoxWithConstraints(Modifier.fillMaxWidth().height(itemHeight * (sideItems * 2 + 1)).clipToBounds(), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.fillMaxWidth().height(itemHeight),
            shape = MaterialTheme.shapes.medium,
            color = if (eInk) hoshiSurfaces.nested else MaterialTheme.colorScheme.secondaryContainer,
            border = hoshiContainerBorder(),
        ) {}
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = maxOf(0.dp, (maxHeight - itemHeight) / 2)),
            flingBehavior = rememberSnapFlingBehavior(list),
        ) {
            items(values.size, key = { values[it] }) { index ->
                Box(
                    modifier = Modifier.fillMaxWidth().height(itemHeight)
                        .clickable {
                            // A tap commits immediately, even if the popup closes during centering.
                            if (values[index] != currentValue) currentOnSelect(values[index])
                            scope.launch {
                                if (eInk) list.scrollToItem(index) else list.animateScrollToItem(index)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = formatStatisticsGroupedCount(values[index]),
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum", lineHeight = 32.sp),
                        maxLines = 1,
                        fontWeight = if (values[index] == value) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (eInk) hoshiSurfaces.content else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.graphicsLayer {
                            val layout = list.layoutInfo
                            val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
                            val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2f
                            val distance = item?.let { (it.offset + it.size / 2f - center) / it.size } ?: 0f
                            val fraction = (abs(distance) / 2.5f).coerceIn(0f, 1f)
                            alpha = if (eInk) 1f else 1f - fraction * 0.85f
                            scaleX = 1f - fraction * 0.12f
                            scaleY = 1f - fraction * 0.35f
                        },
                    )
                }
            }
        }
    }
}

internal class GoalPickerPositionProvider(private val margin: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
        val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
        val below = anchorBounds.bottom + margin
        val y = if (below <= maxY) below else anchorBounds.top - popupContentSize.height - margin
        return IntOffset(
            x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(margin, maxX),
            y = y.coerceIn(margin, maxY),
        )
    }
}
