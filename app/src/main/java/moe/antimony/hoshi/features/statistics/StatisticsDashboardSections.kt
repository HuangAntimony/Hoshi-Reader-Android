package moe.antimony.hoshi.features.statistics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@Composable
internal fun TodayStatisticsSection(
    today: TodayStatisticsUi,
    history: StatisticsHistoryUi,
    heatmap: StatisticsHeatmapUi,
    heatmapScrollState: LazyListState,
    targetEditor: StatisticsTargetSettingsUi,
    onEvent: (StatisticsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    StatisticsSection(
        title = stringResource(R.string.statistics_today),
        modifier = modifier,
        action = {
            Box {
                TextButton(onClick = { onEvent(StatisticsEvent.OpenTargetSettings) }) {
                    Icon(Icons.Rounded.Edit, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.statistics_daily_target), Modifier.padding(start = 6.dp))
                }
                if (targetEditor.isEditorVisible) StatisticsGoalPicker(targetEditor, onEvent)
            }
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (maxWidth >= 680.dp) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DailyGoalGauge(today, targetEditor.values, Modifier.weight(1f))
                    StatisticsHistoryGrid(history, targetEditor.values, today.date, Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DailyGoalGauge(today, targetEditor.values)
                    StatisticsHistoryGrid(history, targetEditor.values, today.date)
                }
            }
        }
        Surface(
            shape = MaterialTheme.shapes.large,
            color = hoshiSurfaces.group,
            border = hoshiContainerBorder(),
        ) {
            Box(Modifier.padding(16.dp)) { StatisticsHeatmap(heatmap, heatmapScrollState) }
        }
    }
}

@Composable
internal fun StatisticsSection(
    title: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
                color = hoshiSurfaces.content,
                fontWeight = FontWeight.SemiBold,
            )
            action?.invoke()
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
private fun DailyGoalGauge(
    today: TodayStatisticsUi,
    settings: StatisticsTargetSettings,
    modifier: Modifier = Modifier,
) {
    val characters = settings.dailyTargetType == DailyTargetType.Characters
    val seconds = today.readingSeconds.roundToInt().coerceAtLeast(0)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = hoshiSurfaces.group,
        border = hoshiContainerBorder(),
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            val ringSize = (maxWidth * 0.36f).coerceAtMost(128.dp)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                GoalProgressRing(statisticsDailyGoalProgress(today, settings), today.targetPercent, Modifier.size(ringSize))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TodayMetric(
                        label = stringResource(R.string.statistics_target_type_characters),
                        value = formatStatisticsGroupedCount(today.totalCharacters),
                        target = if (characters) formatStatisticsGroupedCount(settings.dailyCharacterTarget) else null,
                    )
                    TodayMetric(
                        label = stringResource(if (characters) R.string.statistics_target_type_duration else R.string.statistics_today_clock),
                        value = if (characters) formatStatisticsDuration(today.readingSeconds)
                            else stringResource(R.string.statistics_goal_clock_format, seconds / 60, seconds % 60),
                        target = if (characters) null else stringResource(
                            R.string.statistics_goal_clock_format, settings.dailyDurationTargetMinutes, 0,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun TodayMetric(label: String, value: String, target: String?) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, color = hoshiSurfaces.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                value,
                modifier = Modifier.alignByBaseline(),
                style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (target != null) MaterialTheme.colorScheme.primary else hoshiSurfaces.content,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 28.sp),
            )
            if (target != null) {
                Text(
                    stringResource(R.string.statistics_goal_limit_format, target),
                    modifier = Modifier.alignByBaseline(),
                    style = MaterialTheme.typography.titleMedium,
                    color = hoshiSurfaces.muted,
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 16.sp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun GoalProgressRing(progress: Float, percent: Int, modifier: Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    Box(modifier, contentAlignment = Alignment.Center) {
        if (LocalHoshiEInkMode.current) {
            CircularProgressIndicator(
                progress = { progress }, modifier = Modifier.fillMaxSize(),
                color = primary, strokeWidth = 7.dp, trackColor = primary.copy(alpha = 0.15f),
            )
        } else {
            val stroke = Stroke(with(LocalDensity.current) { 7.dp.toPx() }, cap = StrokeCap.Round)
            CircularWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxSize(),
                color = primary,
                trackColor = primary.copy(alpha = 0.16f),
                stroke = stroke,
                trackStroke = stroke,
                wavelength = 24.dp,
                waveSpeed = 0.dp,
            )
        }
        if (progress >= 1f) {
            Icon(Icons.Rounded.CheckCircle, null, Modifier.fillMaxSize(0.48f), tint = primary)
        } else {
            Text(
                text = stringResource(R.string.statistics_goal_percent_format, percent.coerceAtMost(99)),
                modifier = Modifier.fillMaxWidth(0.70f),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 26.sp),
            )
        }
    }
}

internal fun statisticsDailyGoalProgress(
    today: TodayStatisticsUi,
    settings: StatisticsTargetSettings,
): Float {
    val ratio = when (settings.dailyTargetType) {
        DailyTargetType.Characters -> today.totalCharacters.toDouble() / settings.dailyCharacterTarget
        DailyTargetType.Duration -> today.readingSeconds / (settings.dailyDurationTargetMinutes * 60.0)
    }
    return ratio.toFloat().coerceIn(0f, 1f)
}

internal fun formatStatisticsGroupedCount(value: Int): String =
    java.text.NumberFormat.getIntegerInstance().format(value)

internal fun formatInteger(value: Int): String =
    value.toString()

@Composable
internal fun formatStatisticsDuration(seconds: Double): String {
    val minutes = (seconds / 60.0).roundToInt().coerceAtLeast(0)
    val hours = minutes / 60
    val remainingMinutes = minutes % 60
    return when {
        hours <= 0 -> stringResource(R.string.statistics_duration_minutes_format, minutes)
        remainingMinutes == 0 -> stringResource(R.string.statistics_duration_hours_format, hours)
        else -> stringResource(R.string.statistics_duration_hours_minutes_format, hours, remainingMinutes)
    }
}

@Composable
internal fun formatStatisticsCharacters(characters: Int): String =
    stringResource(R.string.statistics_characters_value_format, formatStatisticsGroupedCount(characters))

@Composable
internal fun formatStatisticsDays(days: Int): String =
    pluralStringResource(R.plurals.statistics_days_value, days, days)

@Composable
internal fun statisticsWeekdayLabels(firstDay: java.time.DayOfWeek): List<String> =
    (0..6).map { statisticsWeekdayLabel(firstDay.plus(it.toLong()).value) }

@Composable
private fun statisticsWeekdayLabel(dayOfWeekValue: Int): String = stringResource(
    when (dayOfWeekValue) {
        1 -> R.string.statistics_weekday_monday_short
        2 -> R.string.statistics_weekday_tuesday_short
        3 -> R.string.statistics_weekday_wednesday_short
        4 -> R.string.statistics_weekday_thursday_short
        5 -> R.string.statistics_weekday_friday_short
        6 -> R.string.statistics_weekday_saturday_short
        else -> R.string.statistics_weekday_sunday_short
    },
)
