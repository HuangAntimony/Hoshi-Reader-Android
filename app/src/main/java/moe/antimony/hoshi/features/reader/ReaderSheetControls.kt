package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsPageMargin
import moe.antimony.hoshi.features.settings.settingsSegment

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
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    showTicks: Boolean = false,
    supportingText: String? = null,
    onDecrease: (() -> Unit)? = null,
    onIncrease: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.settingsSegment().padding(
            horizontal = 16.dp,
            vertical = readerSheetDensityMetrics().sliderVerticalPaddingDp.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Text(valueText, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (onDecrease != null) {
                FilledTonalIconButton(onClick = onDecrease, enabled = value > range.start) {
                    Icon(Icons.Rounded.Remove, stringResource(R.string.action_decrease))
                }
            }
            ReaderSheetSlider(
                modifier = Modifier.weight(1f).semantics { contentDescription = label },
                value = value.coerceIn(range),
                onValueChange = onValueChange,
                valueRange = range,
                steps = steps,
                onValueChangeFinished = onValueChangeFinished,
                colors = if (showTicks) SliderDefaults.colors() else readerSliderColorsWithoutTicks(),
            )
            if (onIncrease != null) {
                FilledTonalIconButton(onClick = onIncrease, enabled = value < range.endInclusive) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.action_increase))
                }
            }
        }
        supportingText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = hoshiSurfaces.muted) }
    }
}

@Composable
internal fun ReaderSheetIntegerSliderRow(
    label: String,
    value: Int,
    range: IntRange,
    suffix: String = "",
    onChange: ((Int) -> Int) -> Unit,
) {
    var dragValue by remember { mutableStateOf<Int?>(null) }
    val shown = dragValue ?: value
    ReaderSheetSliderRow(
        label = label,
        valueText = "$shown$suffix",
        value = shown.toFloat(),
        range = range.first.toFloat()..range.last.toFloat(),
        steps = range.last - range.first - 1,
        onValueChange = { dragValue = it.roundToInt() },
        onValueChangeFinished = {
            dragValue?.let { selected -> if (selected != value) onChange { selected } }
            dragValue = null
        },
        onDecrease = { onChange { (it - 1).coerceIn(range) } },
        onIncrease = { onChange { (it + 1).coerceIn(range) } },
    )
}

@Composable
internal fun ReaderSheetCard(
    verticalPadding: Dp = 14.dp,
    shape: Shape = MaterialTheme.shapes.large,
    horizontalPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsPageMargin, vertical = SettingsGroupSpacing / 2),
        shape = shape,
        color = hoshiSurfaces.group,
        border = hoshiContainerBorder(),
    ) {
        Column(Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding), content = content)
    }
}
