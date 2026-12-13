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
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularWavyProgressIndicator
import moe.antimony.hoshi.ui.loadingIndicatorDue
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsPageMargin
import moe.antimony.hoshi.features.settings.SettingsSection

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

internal data class ReaderSkipIcons(val previous: ImageVector, val next: ImageVector)

internal fun readerSkipIcons(seconds: Int?): ReaderSkipIcons = when (seconds) {
    null -> ReaderSkipIcons(Icons.Rounded.SkipPrevious, Icons.Rounded.SkipNext)
    5 -> ReaderSkipIcons(Icons.Rounded.Replay5, Icons.Rounded.Forward5)
    10 -> ReaderSkipIcons(Icons.Rounded.Replay10, Icons.Rounded.Forward10)
    30 -> ReaderSkipIcons(Icons.Rounded.Replay30, Icons.Rounded.Forward30)
    // Material Icons has no numbered pair for 15 seconds.
    else -> ReaderSkipIcons(Icons.Rounded.FastRewind, Icons.Rounded.FastForward)
}

@Composable
internal fun ReaderAudioTransport(
    playing: Boolean,
    previousLabel: String,
    toggleLabel: String,
    nextLabel: String,
    previousEnabled: Boolean,
    toggleEnabled: Boolean,
    nextEnabled: Boolean,
    onPrevious: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    skipSeconds: Int? = null,
    preparing: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    val ink = LocalHoshiEInkMode.current
    val skipIcons = readerSkipIcons(skipSeconds)
    val skipColors = IconButtonDefaults.iconButtonColors(
        contentColor = if (ink) hoshiSurfaces.content else colors.onTertiaryContainer,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevious, enabled = previousEnabled, modifier = Modifier.size(50.dp), colors = skipColors) {
            Icon(skipIcons.previous, previousLabel, Modifier.size(24.dp))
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
                if (preparing && !ink && loadingIndicatorDue()) {
                    CircularWavyProgressIndicator(Modifier.size(51.dp), color = LocalContentColor.current)
                }
                Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, toggleLabel, Modifier.size(40.dp))
            }
        }
        IconButton(onClick = onNext, enabled = nextEnabled, modifier = Modifier.size(50.dp), colors = skipColors) {
            Icon(skipIcons.next, nextLabel, Modifier.size(24.dp))
        }
    }
}

@Composable
internal fun ReaderAudioSettingsGroup(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    SettingsSection(
        title = title,
        modifier = Modifier.padding(horizontal = SettingsPageMargin, vertical = SettingsGroupSpacing / 2),
        content = content,
    )
}
