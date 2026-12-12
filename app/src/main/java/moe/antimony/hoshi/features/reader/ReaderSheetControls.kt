package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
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
    steps: Int,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    showTicks: Boolean = true,
    supportingText: String? = null,
) {
    val metrics = readerSheetDensityMetrics()
    Column(Modifier.settingsSegment().padding(horizontal = 16.dp, vertical = metrics.sasayakiSliderVerticalPaddingDp.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f))
            Text(valueText, fontWeight = FontWeight.SemiBold)
        }
        ReaderSheetSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
            colors = if (showTicks) SliderDefaults.colors() else readerSliderColorsWithoutTicks(),
        )
        supportingText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = hoshiSurfaces.muted) }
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
