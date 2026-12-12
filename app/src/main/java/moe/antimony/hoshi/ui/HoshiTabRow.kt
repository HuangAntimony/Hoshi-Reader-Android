package moe.antimony.hoshi.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

// Keep label layouts across settings entries, scoped to the shell's density and fonts.
internal val LocalTabTextMeasurer = staticCompositionLocalOf<TextMeasurer?> { null }

@Composable
internal fun HoshiTabRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    labelStyle: TextStyle = MaterialTheme.typography.titleSmall,
    selectedWeight: FontWeight? = labelStyle.fontWeight,
    unselectedColor: Color = TabRowDefaults.primaryContentColor,
) {
    if (labels.isEmpty()) return
    val measurer = LocalTabTextMeasurer.current ?: rememberTextMeasurer()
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
                enabled = enabled,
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
