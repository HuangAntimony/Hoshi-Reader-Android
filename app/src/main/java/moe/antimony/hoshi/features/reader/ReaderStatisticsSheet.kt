package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.ReadingTotal
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import kotlin.math.max

@Composable
internal fun ReaderStatisticsSheet(
    state: ReaderStatisticsState,
    currentCharacter: Int,
    currentChapterEndCharacter: Int,
    totalCharacters: Int,
    progressDisplay: ReaderProgressDisplay = ReaderProgressDisplay.characters(),
    onToggleTracking: () -> Unit,
    onDismiss: () -> Unit,
) {
    var period by rememberSaveable { mutableIntStateOf(0) }
    val total = when (period) {
        0 -> ReadingTotal(state.session.charactersRead, state.session.readingTime)
        1 -> state.today
        else -> state.allTime
    }
    ReaderBottomPanel(readerSheetStyle(), onDismiss) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                ReaderSheetHeading(stringResource(R.string.reader_statistics))
                ReaderSheetChoiceGroup(
                    listOf(
                        stringResource(R.string.reader_statistics_session),
                        stringResource(R.string.reader_statistics_today),
                        stringResource(R.string.reader_statistics_all_time),
                    ),
                    selectedIndex = period,
                    onSelected = { period = it },
                )
            }
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = if (LocalHoshiEInkMode.current) hoshiSurfaces.group else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (LocalHoshiEInkMode.current) hoshiSurfaces.content else MaterialTheme.colorScheme.onPrimaryContainer,
                    border = hoshiContainerBorder(),
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.statistics_reading_time), style = MaterialTheme.typography.labelLarge)
                        Text(formatDurationSeconds(total.readingTime), style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.SemiBold)
                        if (period == 0) {
                            Button(onClick = onToggleTracking) {
                                Icon(if (state.isTracking) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null)
                                Text(stringResource(if (state.isTracking) R.string.reader_statistics_pause else R.string.reader_statistics_start),
                                    modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatisticTile(
                        stringResource(if (progressDisplay.usesWords) R.string.reader_statistics_words_read else R.string.statistics_characters_read),
                        progressDisplay.countText(total.charactersRead), Modifier.weight(1f),
                    )
                    StatisticTile(stringResource(R.string.reader_statistics_reading_speed),
                        progressDisplay.speedText(total.readingSpeed), Modifier.weight(1f))
                }
            }
            if (period == 0) {
                item {
                    StatisticTile(stringResource(R.string.reader_statistics_time_to_finish_chapter),
                        formatDurationSeconds(secondsRemaining(currentChapterEndCharacter - currentCharacter,
                            state.session.readingSpeed, progressDisplay)), Modifier.fillMaxWidth(), estimate = true)
                }
                item {
                    StatisticTile(stringResource(R.string.reader_statistics_time_to_finish_book),
                        formatDurationSeconds(secondsRemaining(totalCharacters - currentCharacter,
                            state.session.readingSpeed, progressDisplay)), Modifier.fillMaxWidth(), estimate = true)
                }
            }
        }
    }
}

@Composable
private fun StatisticTile(label: String, value: String, modifier: Modifier, estimate: Boolean = false) {
    val tintEstimate = estimate && !LocalHoshiEInkMode.current
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = if (tintEstimate) colors.secondaryContainer else hoshiSurfaces.group,
        contentColor = if (tintEstimate) colors.onSecondaryContainer else hoshiSurfaces.content,
        border = hoshiContainerBorder(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge,
                color = if (tintEstimate) colors.onSecondaryContainer else hoshiSurfaces.muted)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
        }
    }
}

internal fun formatDurationSeconds(seconds: Double): String {
    val totalSeconds = max(seconds.toLong(), 0L)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val remainingSeconds = totalSeconds % 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m ${remainingSeconds}s"
        minutes > 0 -> "${minutes}m ${remainingSeconds}s"
        else -> "${remainingSeconds}s"
    }
}

private fun secondsRemaining(
    remainingCharacters: Int,
    speed: Int,
    progressDisplay: ReaderProgressDisplay,
): Double {
    val displayedSpeed = progressDisplay.displayCount(speed)
    if (displayedSpeed <= 0) return 0.0
    return progressDisplay.displayCount(max(remainingCharacters, 0)).toDouble() / (displayedSpeed.toDouble() / 3600.0)
}
