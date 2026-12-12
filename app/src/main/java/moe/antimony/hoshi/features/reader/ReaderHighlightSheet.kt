package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.math.roundToLong
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.ReaderHighlight
import moe.antimony.hoshi.features.settings.SettingsRemoveButton
import moe.antimony.hoshi.ui.theme.hoshiContainerOutline
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun ReaderHighlightRow(
    shapes: ListItemShapes,
    highlight: ReaderHighlight,
    createdAtText: String,
    onJump: () -> Unit,
    onDelete: () -> Unit,
    positionText: String = highlight.character.toString(),
) {
    SegmentedListItem(
        onClick = onJump,
        shapes = shapes,
        modifier = Modifier.hoshiContainerOutline(shapes.shape),
        colors = ListItemDefaults.segmentedColors(containerColor = hoshiSurfaces.group),
        leadingContent = {
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .height(40.dp)
                    .background(Color(highlight.color.swatchArgb), CircleShape),
            )
        },
        supportingContent = {
            Text(
                text = "$createdAtText ($positionText)",
                style = MaterialTheme.typography.labelMedium,
            )
        },
        trailingContent = {
            SettingsRemoveButton(
                targetKey = highlight.id,
                iconLabel = stringResource(R.string.reader_delete_highlight),
                confirmationTitle = stringResource(R.string.reader_delete_highlight_title),
                enabled = true,
                onConfirm = onDelete,
            )
        },
    ) {
        Text(
            text = (highlight.textFurigana ?: highlight.text).trim(),
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun ReaderHighlight.createdAtDisplayText(formatter: DateTimeFormatter): String {
    val epochMillis = ((createdAt + AppleReferenceEpochSeconds) * 1_000.0).roundToLong()
    return formatter.format(Instant.ofEpochMilli(epochMillis))
}

private const val AppleReferenceEpochSeconds = 978_307_200.0
