package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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
    ReaderBottomPanel(readerSheetStyle(), onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            ReaderSheetHeading(stringResource(R.string.reader_statistics))
            StatisticsPeriod(
                title = stringResource(R.string.reader_statistics_session),
                total = ReadingTotal(state.session.charactersRead, state.session.readingTime),
                display = progressDisplay,
                trackingAction = {
                    FilledIconButton(onClick = onToggleTracking, modifier = Modifier.size(56.dp), shape = CircleShape) {
                        Icon(
                            imageVector = if (state.isTracking) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(
                                if (state.isTracking) R.string.reader_statistics_pause else R.string.reader_statistics_start,
                            ),
                            modifier = Modifier.size(32.dp),
                        )
                    }
                },
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatisticTile(
                    stringResource(R.string.reader_statistics_time_to_finish_chapter),
                    formatDurationSeconds(secondsRemaining(currentChapterEndCharacter - currentCharacter, state.session.readingSpeed, progressDisplay)),
                    Modifier.weight(1f).fillMaxHeight(), estimate = true,
                )
                StatisticTile(
                    stringResource(R.string.reader_statistics_time_to_finish_book),
                    formatDurationSeconds(secondsRemaining(totalCharacters - currentCharacter, state.session.readingSpeed, progressDisplay)),
                    Modifier.weight(1f).fillMaxHeight(), estimate = true,
                )
            }
            StatisticsPeriod(
                title = stringResource(R.string.reader_statistics_today),
                total = state.today,
                display = progressDisplay,
                modifier = Modifier.padding(top = 16.dp),
            )
            StatisticsPeriod(
                title = stringResource(R.string.reader_statistics_all_time),
                total = state.allTime,
                display = progressDisplay,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

@Composable
private fun StatisticsPeriod(
    title: String,
    total: ReadingTotal,
    display: ReaderProgressDisplay,
    modifier: Modifier = Modifier,
    trackingAction: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val eInk = LocalHoshiEInkMode.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = if (eInk) hoshiSurfaces.group else colors.primaryContainer,
            contentColor = if (eInk) hoshiSurfaces.content else colors.onPrimaryContainer,
            border = hoshiContainerBorder(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.statistics_reading_time), style = MaterialTheme.typography.titleMedium)
                    Text(
                        formatDurationSeconds(total.readingTime),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                trackingAction?.invoke()
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatisticTile(
                stringResource(if (display.usesWords) R.string.reader_statistics_words_read else R.string.statistics_characters_read),
                display.countText(total.charactersRead),
                Modifier.weight(1f),
            )
            StatisticTile(
                stringResource(R.string.reader_statistics_reading_speed),
                display.speedText(total.readingSpeed),
                Modifier.weight(1f),
            )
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
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.titleMedium,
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
