package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun ReaderSheetChoiceGroup(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (labels.isEmpty()) return
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            FilledTonalToggleButton(
                checked = selectedIndex == index,
                onCheckedChange = { onSelected(index) },
                enabled = enabled,
                modifier = Modifier.weight(1f),
                shapes = when (index) {
                    0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    labels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                border = hoshiContainerBorder(),
                colors = if (LocalHoshiEInkMode.current) {
                    FilledTonalToggleButtonDefaults.colors(
                        containerColor = hoshiSurfaces.overlay,
                        contentColor = hoshiSurfaces.content,
                        checkedContainerColor = hoshiSurfaces.selected,
                        checkedContentColor = hoshiSurfaces.onSelected,
                    )
                } else FilledTonalToggleButtonDefaults.colors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ),
                contentPadding = PaddingValues(horizontal = 12.dp),
            ) { Text(label, textAlign = TextAlign.Center) }
        }
    }
}

@Composable
internal fun ReaderSheetTabs(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    labelStyle: TextStyle = MaterialTheme.typography.titleSmall,
    selectedWeight: FontWeight? = labelStyle.fontWeight,
    unselectedColor: Color = TabRowDefaults.primaryContentColor,
) {
    if (labels.isEmpty()) return
    val measurer = rememberTextMeasurer()
    val widestLabelPx = remember(labels, labelStyle, selectedWeight, measurer) {
        val widestWeight = maxOf(labelStyle.fontWeight ?: FontWeight.Normal, selectedWeight ?: FontWeight.Normal)
        val style = labelStyle.copy(fontWeight = widestWeight)
        labels.maxOf { measurer.measure(it, style, maxLines = 1).size.width }
    }
    val labelPadding = 8.dp
    val tabWidth = maxOf(48.dp, with(LocalDensity.current) { widestLabelPx.toDp() } + labelPadding * 2)
    val scroll = rememberScrollState()
    val viewport = scroll.viewportSize
    val overflow = scroll.maxValue
    // Reveal a clipped selection immediately. An animated scroll consumes the next tap to stop it.
    LaunchedEffect(selectedIndex, labels.size, viewport, overflow) {
        if (viewport == 0 || overflow == 0 || overflow == Int.MAX_VALUE) return@LaunchedEffect
        val cellWidth = (viewport + overflow) / labels.size
        val start = selectedIndex * cellWidth
        val end = start + cellWidth
        val offset = scroll.value.coerceIn(minOf(start, end - viewport), start)
        if (offset != scroll.value) scroll.scrollTo(offset)
    }
    PrimaryTabRow(
        selectedTabIndex = selectedIndex,
        modifier = modifier.fillMaxWidth().horizontalScroll(scroll).width(tabWidth * labels.size),
        containerColor = Color.Transparent,
    ) {
        labels.forEachIndexed { index, label ->
            val selected = selectedIndex == index
            Tab(
                selected = selected,
                onClick = { onSelected(index) },
                modifier = Modifier.heightIn(min = 48.dp),
                unselectedContentColor = unselectedColor,
            ) {
                Text(
                    label,
                    modifier = Modifier.padding(horizontal = labelPadding, vertical = 8.dp),
                    style = labelStyle,
                    fontWeight = if (selected) selectedWeight else labelStyle.fontWeight,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
internal fun readerSliderColorsWithoutTicks() = SliderDefaults.colors(
    activeTickColor = Color.Transparent,
    inactiveTickColor = Color.Transparent,
)

@Composable
internal fun ReaderSheetErrorMessage(message: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.errorContainer,
        contentColor = colors.onErrorContainer,
    ) {
        ProvideTextStyle(MaterialTheme.typography.bodyMedium) {
            ErrorDetailsText(message, Modifier.padding(12.dp))
        }
    }
}

@Composable
internal fun ReaderSheetSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    showTicks: Boolean = true,
) {
    val metrics = readerSheetDensityMetrics()
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = metrics.sasayakiSliderVerticalPaddingDp.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f))
            Text(valueText, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
            colors = if (showTicks) SliderDefaults.colors() else readerSliderColorsWithoutTicks(),
        )
    }
}

@Composable
internal fun ReaderSheetCard(
    verticalPadding: Dp = 14.dp,
    shape: Shape = MaterialTheme.shapes.large,
    horizontalPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        shape = shape,
        color = hoshiSurfaces.group,
        border = hoshiContainerBorder(),
    ) {
        Column(Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding), content = content)
    }
}

@Composable
internal fun ReaderSheetSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    supportingText: String? = null,
    enabled: Boolean = true,
) {
    val metrics = readerSheetDensityMetrics()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 52.dp)
            .padding(horizontal = 20.dp, vertical = metrics.sasayakiRowVerticalPaddingDp.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (supportingText != null) {
                Text(supportingText, style = MaterialTheme.typography.bodySmall, color = hoshiSurfaces.muted)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
        )
    }
}
