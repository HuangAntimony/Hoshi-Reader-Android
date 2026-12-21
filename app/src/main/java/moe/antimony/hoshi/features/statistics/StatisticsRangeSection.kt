package moe.antimony.hoshi.features.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowCircleDown
import androidx.compose.material.icons.rounded.ArrowCircleUp
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.settingsSegment
import moe.antimony.hoshi.ui.HoshiTabRow
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

@Composable
internal fun StatisticsReadingTimeSection(
    currentRange: CurrentRangeStatisticsUi,
    today: java.time.LocalDate,
    onEvent: (StatisticsEvent) -> Unit,
    modifier: Modifier = Modifier,
    books: @Composable (StatisticsChartPage) -> Unit = {},
) {
    val onSelectBucket: (String?) -> Unit = { onEvent(StatisticsEvent.SelectTrendBucket(it)) }
    val pager = rememberStatisticsChartPagerState(currentRange) { onEvent(StatisticsEvent.SelectPeriodPage(it)) }
    val page = currentRange.selected
    val summary = page.summary
    val selectedBucket = page.selectedBucket
    val showTotal = selectedBucket != null
    StatisticsSection(stringResource(R.string.statistics_reading_time), modifier) {
        SettingsGroup {
            Column(Modifier.settingsSegment().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                HoshiTabRow(
                    labels = StatisticsRangeMode.entries.map { rangeModeLabel(it) },
                    selectedIndex = currentRange.mode.ordinal,
                    onSelected = { index ->
                        val mode = StatisticsRangeMode.entries[index]
                        if (mode != currentRange.mode) onEvent(StatisticsEvent.SelectRangeMode(mode))
                    },
                )
                val title = selectedBucket?.let { statisticsBucketTitle(currentRange.mode, it) }
                    ?: statisticsCompactRangeTitle(currentRange.mode, page.range, today)
                StatisticsPeriodNavigation(title, pager, currentRange)
                val caption = when {
                    selectedBucket != null -> R.string.statistics_total_time
                    currentRange.mode == StatisticsRangeMode.Week || currentRange.mode == StatisticsRangeMode.Month ->
                        R.string.statistics_period_daily_average
                    else -> R.string.statistics_period_monthly_average
                }
                Text(
                    stringResource(caption),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val change = summary.averageReadingTimeChangePercent
                StatisticsReadingTimeHeadline(
                    duration = formatStatisticsDuration(if (showTotal) summary.readingSeconds else summary.averageReadingSecondsPerBucket),
                    change = change,
                    comparison = change?.let {
                        stringResource(
                            when (currentRange.mode) {
                                StatisticsRangeMode.Week -> R.string.statistics_average_change_week_format
                                StatisticsRangeMode.Month -> R.string.statistics_average_change_month_format
                                else -> R.string.statistics_average_change_year_format
                            },
                            formatStatisticsGroupedCount(abs(it).roundToInt()),
                        )
                    },
                )
                Spacer(Modifier.height(12.dp))
                StatisticsChartPager(
                    range = currentRange,
                    pager = pager,
                    today = today,
                    onSelectBucket = onSelectBucket,
                )
            }
            StatisticsSummaryRow(Icons.Rounded.TextFields, stringResource(R.string.statistics_characters_read), formatStatisticsGroupedCount(summary.totalCharacters))
            StatisticsSummaryRow(
                Icons.Rounded.Speed, stringResource(R.string.statistics_average_speed),
                stringResource(R.string.statistics_speed_value_format, formatStatisticsGroupedCount(summary.averageSpeedPerHour)),
            )
            if (!showTotal) {
                StatisticsSummaryRow(Icons.Rounded.Schedule, stringResource(R.string.statistics_total_time), formatStatisticsDuration(summary.readingSeconds))
            }
        }
    }
    books(page)
}

@Composable
private fun StatisticsPeriodNavigation(title: String, pager: PagerState, range: CurrentRangeStatisticsUi) = key(pager) {
    val eInk = LocalHoshiEInkMode.current
    var destination by remember { mutableStateOf<Int?>(null) }
    val lastPage = range.pageCount - 1
    fun navigate(offset: Int) {
        destination = ((destination ?: pager.settledPage) + offset).coerceIn(0, lastPage)
    }
    // Taps change one destination. Each settled page prepares the next adjacent chart.
    destination?.let { target ->
        LaunchedEffect(range.selectedPage) {
            val next = target.coerceIn(range.selectedPage - 1, range.selectedPage + 1)
            try {
                if (eInk || next != target) pager.scrollToPage(next)
                else pager.animateScrollToPage(next, animationSpec = StatisticsPageAnimation)
            } finally {
                if (destination == next || pager.settledPage != next) destination = null
            }
        }
    }
    val navigable = range.mode != StatisticsRangeMode.All
    val moving = destination != null
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (navigable) {
            PeriodButton(Icons.Rounded.ChevronLeft, "statistics_previous_period", moving || range.selectedPage > 0) { navigate(-1) }
        }
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 16.sp),
        )
        if (navigable) {
            PeriodButton(Icons.Rounded.ChevronRight, "statistics_next_period", moving || range.selectedPage < lastPage) { navigate(1) }
        }
    }
}

@Composable
private fun PeriodButton(icon: ImageVector, tag: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag(tag),
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.primary),
    ) {
        Icon(icon, null)
    }
}

@Composable
private fun StatisticsReadingTimeHeadline(duration: String, change: Double?, comparison: String?) {
    val durationStyle = MaterialTheme.typography.headlineLarge.copy(fontSize = 38.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
    val comparisonStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 16.sp)
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val comparisonIconSize = with(density) { 18.sp.toDp() }
    val comparisonSpacing = 4.dp
    val headlineSpacing = 10.dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minimumDurationWidth = measurer.measure(duration, durationStyle.copy(fontSize = 22.sp), softWrap = false).size.width
        // Reserve both lines even on pages with a short or missing comparison.
        val headlineHeight = maxOf(
            measurer.measure(duration, durationStyle, softWrap = false).size.height,
            measurer.measure("0\n0", comparisonStyle).size.height,
        )
        val comparisonTextWidth = comparison?.let { measurer.measure(it, comparisonStyle, softWrap = false).size.width } ?: 0
        val comparisonWidth = with(density) {
            minOf(
                comparisonTextWidth + (comparisonIconSize + comparisonSpacing).toPx(),
                (constraints.maxWidth - minimumDurationWidth - headlineSpacing.toPx()).coerceAtLeast(0f),
            ).toDp()
        }
        Row(
            Modifier.fillMaxWidth().height(with(density) { headlineHeight.toDp() }),
            horizontalArrangement = Arrangement.spacedBy(headlineSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(duration, Modifier.weight(1f), style = durationStyle, color = MaterialTheme.colorScheme.primary,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 22.sp, maxFontSize = 38.sp, stepSize = 1.sp))
            if (comparison != null && change != null) {
                Row(
                    Modifier.width(comparisonWidth),
                    horizontalArrangement = Arrangement.spacedBy(comparisonSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (change >= 0) Icons.Rounded.ArrowCircleUp else Icons.Rounded.ArrowCircleDown,
                        contentDescription = null, tint = color, modifier = Modifier.size(comparisonIconSize))
                    Text(comparison, style = comparisonStyle, color = color,
                        modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = comparisonStyle.fontSize, stepSize = 1.sp))
                }
            }
        }
    }
}

@Composable
private fun StatisticsSummaryRow(icon: ImageVector, label: String, value: String) {
    SettingsItem(
        leadingContent = { Icon(icon, null) },
        headlineContent = { Text(label) },
        trailingContent = {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        },
    )
}

@Composable
internal fun statisticsBucketTitle(mode: StatisticsRangeMode, bucket: StatisticsDateRange): String =
    if (mode == StatisticsRangeMode.Year || mode == StatisticsRangeMode.All) {
        rangeTitle(StatisticsRangeMode.Month, bucket)
    } else {
        formatStatisticsDate(bucket.start)
    }

@Composable
private fun statisticsCompactRangeTitle(mode: StatisticsRangeMode, range: StatisticsDateRange, today: java.time.LocalDate): String {
    if (mode != StatisticsRangeMode.Week) return rangeTitle(mode, range)
    val pattern = stringResource(R.string.statistics_history_short_date_pattern)
    return stringResource(
        R.string.statistics_date_interval_format,
        formatStatisticsHistoryDate(range.start, today, pattern),
        formatStatisticsHistoryDate(range.end, today, pattern),
    )
}

@Composable
internal fun rangeTitle(mode: StatisticsRangeMode, range: StatisticsDateRange): String = when (mode) {
    StatisticsRangeMode.Year -> stringResource(R.string.statistics_range_fixed_year_format, range.start.year)
    StatisticsRangeMode.All -> stringResource(R.string.statistics_range_all_time)
    StatisticsRangeMode.Month -> {
        val pattern = stringResource(R.string.statistics_range_month_title_pattern)
        val locale = LocalConfiguration.current.locales[0]
        val formatter = remember(pattern, locale) { DateTimeFormatter.ofPattern(pattern, locale) }
        formatter.format(range.start)
    }
    StatisticsRangeMode.Week -> stringResource(R.string.statistics_date_interval_format, formatStatisticsDate(range.start), formatStatisticsDate(range.end))
}

@Composable
internal fun rangeModeLabel(mode: StatisticsRangeMode): String = stringResource(when (mode) {
    StatisticsRangeMode.Week -> R.string.statistics_range_week
    StatisticsRangeMode.Month -> R.string.statistics_range_month
    StatisticsRangeMode.Year -> R.string.statistics_range_year
    StatisticsRangeMode.All -> R.string.statistics_range_all
})
