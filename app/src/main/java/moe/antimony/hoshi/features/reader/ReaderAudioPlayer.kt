package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

internal val ReaderAudioPlayButtonSize = 63.dp

@Composable
internal fun ReaderAudioPanelLayout(
    modifier: Modifier = Modifier,
    player: (@Composable () -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (player == null) {
        Column(modifier, content = content)
        return
    }
    BoxWithConstraints(modifier) {
        if (maxWidth >= 600.dp) {
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(.85f).verticalScroll(rememberScrollState())) { player() }
                Column(Modifier.weight(1f), content = content)
            }
        } else {
            val playerHeightLimit = (maxHeight - 180.dp).coerceAtLeast(64.dp)
            Column {
                // In short windows the player can scroll independently of the selected tab.
                Column(Modifier.heightIn(max = playerHeightLimit)
                    .verticalScroll(rememberScrollState())) { player() }
                content()
            }
        }
    }
}

@Composable
internal fun ReaderAudioPlayerCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val ink = LocalHoshiEInkMode.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (ink) hoshiSurfaces.group else colors.tertiaryContainer,
        contentColor = if (ink) hoshiSurfaces.content else colors.onTertiaryContainer,
        border = hoshiContainerBorder(),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), content = content)
    }
}

@Composable
internal fun ReaderAudioTransport(
    playing: Boolean,
    previousIcon: ImageVector,
    nextIcon: ImageVector,
    previousLabel: String,
    toggleLabel: String,
    nextLabel: String,
    previousEnabled: Boolean,
    toggleEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    preparing: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val ink = LocalHoshiEInkMode.current
    val skipColors = IconButtonDefaults.iconButtonColors(
        contentColor = if (ink) hoshiSurfaces.content else colors.onTertiaryContainer,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious, enabled = previousEnabled, modifier = Modifier.size(50.dp), colors = skipColors) {
            Icon(previousIcon, previousLabel, Modifier.size(24.dp))
        }
        FilledIconButton(
            onClick = onToggle,
            enabled = toggleEnabled,
            modifier = Modifier.size(ReaderAudioPlayButtonSize),
            shapes = IconButtonDefaults.shapes(
                shape = CircleShape,
                pressedShape = if (ink) CircleShape else IconButtonDefaults.mediumPressedShape,
            ),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (ink) hoshiSurfaces.selected else colors.tertiary,
                contentColor = if (ink) hoshiSurfaces.onSelected else colors.onTertiary,
            ),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (preparing && !ink) {
                    CircularProgressIndicator(Modifier.size(51.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
                }
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, toggleLabel, Modifier.size(40.dp))
            }
        }
        IconButton(onClick = onNext, enabled = nextEnabled, modifier = Modifier.size(50.dp), colors = skipColors) {
            Icon(nextIcon, nextLabel, Modifier.size(24.dp))
        }
    }
}

@Composable
internal fun ReaderAudioSettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    ReaderSheetCard(verticalPadding = 8.dp, horizontalPadding = 0.dp) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp),
        )
        content()
    }
}
