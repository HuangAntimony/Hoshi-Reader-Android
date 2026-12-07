package moe.antimony.hoshi.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.FilledTonalToggleButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun HoshiChoiceButtonGroup(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    optionEnabled: (Int) -> Boolean = { true },
) {
    if (labels.isEmpty()) return
    val ink = LocalHoshiEInkMode.current
    val surfaces = hoshiSurfaces
    val scheme = MaterialTheme.colorScheme
    val colors = FilledTonalToggleButtonDefaults.colors(
        containerColor = if (ink) surfaces.group else scheme.surfaceContainer,
        contentColor = scheme.onSurface,
        checkedContainerColor = if (ink) surfaces.selected else scheme.secondaryContainer,
        checkedContentColor = if (ink) surfaces.onSelected else scheme.onSecondaryContainer,
    )
    // Tonal toggle buttons otherwise use identical disabled colors for both states.
    val selectedColors = if (ink) colors.copy(
        disabledContainerColor = surfaces.selected,
        disabledContentColor = surfaces.onSelected.copy(alpha = 0.7f),
    ) else colors
    val border = hoshiContainerBorder()
    Row(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        labels.forEachIndexed { index, label ->
            val checked = index == selectedIndex
            FilledTonalToggleButton(
                checked = checked,
                onCheckedChange = { onSelected(index) },
                enabled = enabled && optionEnabled(index),
                modifier = Modifier.weight(1f),
                shapes = when {
                    labels.size == 1 -> FilledTonalToggleButtonDefaults.shapesFor(FilledTonalToggleButtonDefaults.size)
                    index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                    index == labels.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = if (checked) selectedColors else colors,
                border = border,
                contentPadding = PaddingValues(horizontal = if (labels.size > 2) 4.dp else 12.dp),
            ) {
                Text(
                    label,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 14.sp),
                )
            }
        }
    }
}
