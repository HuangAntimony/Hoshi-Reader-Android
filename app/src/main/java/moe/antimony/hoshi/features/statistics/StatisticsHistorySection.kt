package moe.antimony.hoshi.features.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun StatisticsHistoryGrid(
    history: StatisticsHistoryUi,
    settings: StatisticsTargetSettings,
    today: LocalDate,
    modifier: Modifier = Modifier,
) {
    val shortDatePattern = stringResource(R.string.statistics_history_short_date_pattern)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        HistoryMetricRow(
            HistoryMetricValue(
                icon = Icons.Rounded.LocalFireDepartment,
                title = stringResource(R.string.statistics_current_streak),
                value = formatStatisticsDays(history.currentStreak.count),
                detail = history.currentStreak.range?.let {
                    stringResource(
                        R.string.statistics_history_since_format,
                        formatStatisticsHistoryDate(it.start, today, shortDatePattern),
                    )
                },
            ),
            HistoryMetricValue(
                icon = Icons.Rounded.EmojiEvents,
                title = stringResource(R.string.statistics_longest_streak),
                value = formatStatisticsDays(history.longestStreak.count),
                detail = history.longestStreak.range?.let { range ->
                    val start = formatStatisticsHistoryDate(range.start, today, shortDatePattern)
                    if (range.start == range.end) start else stringResource(
                        R.string.statistics_date_interval_format,
                        start,
                        formatStatisticsHistoryDate(
                            range.end,
                            if (range.start.year == range.end.year) range.end else today,
                            shortDatePattern,
                        ),
                    )
                },
            ),
        )
        HistoryMetricRow(
            HistoryMetricValue(
                icon = Icons.Rounded.EventAvailable,
                title = stringResource(R.string.statistics_target_days),
                value = formatStatisticsDays(history.metDays),
                detail = androidx.compose.ui.res.pluralStringResource(
                    R.plurals.statistics_history_reading_days, history.readingDays, history.readingDays,
                ),
            ),
            HistoryMetricValue(
                icon = Icons.Rounded.Star,
                title = stringResource(R.string.statistics_best_day),
                value = when (settings.dailyTargetType) {
                    DailyTargetType.Characters -> formatStatisticsGroupedCount(history.bestDay?.totalCharacters ?: 0)
                    DailyTargetType.Duration -> formatStatisticsDuration(history.bestDay?.readingSeconds ?: 0.0)
                },
                detail = history.bestDay?.let { formatStatisticsHistoryDate(it.date, today, shortDatePattern) },
            ),
        )
    }
}

private data class HistoryMetricValue(val icon: ImageVector, val title: String, val value: String, val detail: String?)

@Composable
private fun HistoryMetricRow(first: HistoryMetricValue, second: HistoryMetricValue) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (metric in listOf(first, second)) {
            Surface(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = MaterialTheme.shapes.large,
                color = hoshiSurfaces.group,
                border = hoshiContainerBorder(),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(metric.icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(metric.title, style = MaterialTheme.typography.labelLarge, color = hoshiSurfaces.muted)
                    }
                    Text(
                        metric.value,
                        style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp),
                        maxLines = 1,
                    )
                    metric.detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = hoshiSurfaces.muted) }
                }
            }
        }
    }
}

internal fun formatStatisticsDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()))

internal fun formatStatisticsHistoryDate(
    date: LocalDate,
    today: LocalDate,
    shortPattern: String,
    locale: Locale = Locale.getDefault(),
): String = date.format(
    if (date.year == today.year) DateTimeFormatter.ofPattern(shortPattern, locale)
    else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale),
)
