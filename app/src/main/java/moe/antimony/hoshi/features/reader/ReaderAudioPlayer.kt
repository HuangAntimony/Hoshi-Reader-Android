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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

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
internal fun ReaderAudioPlayerCard(
    title: String,
    subtitle: String?,
    transport: @Composable () -> Unit,
    expandedContent: @Composable ColumnScope.() -> Unit,
) {
    val compact = LocalCompactReaderSheet.current
    val colors = MaterialTheme.colorScheme
    val ink = LocalHoshiEInkMode.current
    Surface(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = if (compact) 4.dp else 10.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = if (ink) hoshiSurfaces.group else colors.tertiaryContainer,
        contentColor = if (ink) hoshiSurfaces.content else colors.onTertiaryContainer,
        border = hoshiContainerBorder(),
    ) {
        if (compact) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!subtitle.isNullOrBlank()) {
                        Text(subtitle, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                transport()
            }
        } else {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                expandedContent()
                Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) { transport() }
            }
        }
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
) {
    val colors = MaterialTheme.colorScheme
    val ink = LocalHoshiEInkMode.current
    val previousShape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp, topEnd = 8.dp, bottomEnd = 8.dp)
    val nextShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp, topStart = 8.dp, bottomStart = 8.dp)
    val skipColors = IconButtonDefaults.filledTonalIconButtonColors(
        containerColor = if (ink) hoshiSurfaces.group else colors.surface,
        contentColor = if (ink) hoshiSurfaces.content else colors.onSurface,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(
            onClick = onPrevious, enabled = previousEnabled,
            modifier = Modifier.size(48.dp).hoshiContainerOutline(previousShape),
            shape = previousShape, colors = skipColors,
        ) { Icon(previousIcon, previousLabel) }
        val toggleShape = if (playing) IconButtonDefaults.mediumSquareShape else IconButtonDefaults.mediumRoundShape
        FilledIconButton(
            onClick = onToggle, enabled = toggleEnabled, modifier = Modifier.size(width = if (LocalCompactReaderSheet.current) 48.dp else 72.dp, height = 48.dp),
            shapes = IconButtonDefaults.shapes(
                shape = toggleShape,
                pressedShape = if (ink) toggleShape else IconButtonDefaults.mediumPressedShape,
            ),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (ink) hoshiSurfaces.selected else colors.tertiary,
                contentColor = if (ink) hoshiSurfaces.onSelected else colors.onTertiary,
            ),
        ) { Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, toggleLabel, Modifier.size(30.dp)) }
        FilledTonalIconButton(
            onClick = onNext, enabled = nextEnabled,
            modifier = Modifier.size(48.dp).hoshiContainerOutline(nextShape),
            shape = nextShape, colors = skipColors,
        ) { Icon(nextIcon, nextLabel) }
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
