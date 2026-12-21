package moe.antimony.hoshi.features.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.bookshelf.toBookCoverSource
import moe.antimony.hoshi.features.settings.SettingsActionRow
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.SettingsNavigationIcon
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun StatisticsBooksSection(
    rows: List<BookDistributionRow>,
    visibleCount: Int,
    onShowMore: () -> Unit,
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    StatisticsSection(stringResource(R.string.statistics_books), modifier) {
        if (rows.isEmpty()) {
            Text(
                stringResource(R.string.statistics_no_reading_records),
                style = MaterialTheme.typography.bodyMedium,
                color = hoshiSurfaces.muted,
            )
        }
        SettingsGroup {
            // Rows have no book-local state. Rebind the visible positions when changing periods
            // instead of disposing and rebuilding the entire group when the ranking changes.
            rows.take(visibleCount).forEach { row ->
                DistributionRow(row = row, onClick = { onOpenBook(row.folder) })
            }
            if (visibleCount < rows.size) {
                SettingsActionRow(
                    label = stringResource(R.string.statistics_show_more_books),
                    trailingIcon = Icons.Rounded.ExpandMore,
                    onClick = onShowMore,
                )
            }
        }
    }
}

@Composable
private fun DistributionRow(row: BookDistributionRow, onClick: () -> Unit) {
    SettingsItem(
        onClick = onClick,
        leadingContent = { DistributionCover(row) },
        trailingContent = { SettingsNavigationIcon() },
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (row.isArchived || row.epubRemoved) {
                    Icon(
                        if (row.isArchived) Icons.Outlined.Delete else Icons.Outlined.Inventory2,
                        contentDescription = if (row.epubRemoved) stringResource(R.string.bookshelf_archive_icon) else null,
                        tint = hoshiSurfaces.muted,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(row.title, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        supportingContent = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        formatStatisticsCharacters(row.characters),
                        modifier = Modifier.padding(end = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(formatStatisticsDuration(row.readingSeconds), style = MaterialTheme.typography.labelLarge)
                }
                Spacer(
                    Modifier.fillMaxWidth(row.timeFraction).height(6.dp)
                        .clip(MaterialTheme.shapes.extraLarge)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        },
    )
}

@Composable
private fun DistributionCover(row: BookDistributionRow) {
    val coverSource = remember(row.coverPath) {
        row.coverPath?.let { path ->
            runCatching { File(path).toBookCoverSource() }.getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 54.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = row.title.firstOrNull()?.uppercase() ?: "",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
        if (coverSource != null) {
            AsyncImage(
                model = coverSource,
                contentDescription = row.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}
