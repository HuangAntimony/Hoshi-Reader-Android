package moe.antimony.hoshi.features.statistics

import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

@Composable
internal fun TodayStatisticsSection(
    today: TodayStatisticsUi,
    history: StatisticsHistoryUi,
    heatmap: StatisticsHeatmapUi,
    heatmapScrollState: LazyListState,
    heatmapInitiallyScrolled: Boolean,
    onHeatmapInitiallyScrolled: () -> Unit,
    settings: StatisticsTargetSettings,
    targetEditor: StatisticsTargetSettingsUi,
    onEvent: (StatisticsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    StatisticsSection(
        title = stringResource(R.string.statistics_daily_target),
        modifier = modifier,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            if (maxWidth >= 640.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DailyGoalGauge(
                        today = today,
                        settings = settings,
                        targetEditor = targetEditor,
                        onEvent = onEvent,
                        modifier = Modifier.width(320.dp),
                    )
                    StatisticsHistoryGrid(
                        history = history,
                        settings = settings,
                        today = today.date,
                        modifier = Modifier.weight(1f),
                    )
                }
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    DailyGoalGauge(
                        today = today,
                        settings = settings,
                        targetEditor = targetEditor,
                        onEvent = onEvent,
                        modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                    )
                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Spacer(Modifier.height(14.dp))
                    StatisticsHistoryGrid(history = history, settings = settings, today = today.date)
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(12.dp))
        StatisticsHeatmap(
            heatmap = heatmap,
            scrollState = heatmapScrollState,
            initiallyScrolled = heatmapInitiallyScrolled,
            onInitiallyScrolled = onHeatmapInitiallyScrolled,
        )
    }
}

@Composable
internal fun StatisticsSection(
    title: String,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StatisticsSectionHeading(title, Modifier.padding(horizontal = 16.dp))
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = hoshiSurfaces.group,
            border = hoshiContainerBorder(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(contentPadding), content = content)
        }
    }
}

@Composable
internal fun StatisticsSectionHeading(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        modifier = modifier,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun DailyGoalGauge(
    today: TodayStatisticsUi,
    settings: StatisticsTargetSettings,
    targetEditor: StatisticsTargetSettingsUi,
    onEvent: (StatisticsEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress = statisticsDailyGoalProgress(today, settings)
    val colors = MaterialTheme.colorScheme
    val eInkMode = LocalHoshiEInkMode.current
    val headline = when (settings.dailyTargetType) {
        DailyTargetType.Characters -> formatStatisticsGroupedCount(today.totalCharacters)
        DailyTargetType.Duration -> {
            val seconds = today.readingSeconds.roundToInt().coerceAtLeast(0)
            stringResource(R.string.statistics_goal_clock_format, seconds / 60, seconds % 60)
        }
    }
    val secondary = when (settings.dailyTargetType) {
        DailyTargetType.Characters -> stringResource(R.string.statistics_duration_minutes_format, (today.readingSeconds / 60).roundToInt())
        DailyTargetType.Duration -> formatStatisticsCharacters(today.totalCharacters)
    }
    BoxWithConstraints(modifier = modifier.padding(horizontal = 20.dp)) {
        val gaugeHeight = maxWidth / 2 + 5.dp
        Box(modifier = Modifier.fillMaxWidth().height(gaugeHeight), contentAlignment = Alignment.BottomCenter) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val strokeWidth = 9.dp.toPx()
                val diameter = size.width - strokeWidth
                val arcSize = Size(diameter, diameter)
                val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)
                fun arc(color: Color, sweep: Float, width: Float) = drawArc(
                    color = color,
                    startAngle = 180f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = width, cap = StrokeCap.Round),
                )
                if (eInkMode) {
                    arc(colors.onSurface, 180f, strokeWidth)
                    arc(colors.surface, 180f, 7.dp.toPx())
                } else {
                    arc(colors.surfaceContainerHighest, 180f, strokeWidth)
                }
                if (progress > 0f) arc(colors.primary, 180f * progress, strokeWidth)
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.statistics_today),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (progress >= 1f) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
                Text(
                    text = headline,
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.Normal,
                        lineHeight = 54.sp,
                        fontFeatureSettings = "tnum",
                        letterSpacing = 0.sp,
                    ),
                    autoSize = TextAutoSize.StepBased(minFontSize = 26.sp, maxFontSize = 46.sp, stepSize = 1.sp),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                )
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onEvent(StatisticsEvent.OpenTargetSettings) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = when (settings.dailyTargetType) {
                                DailyTargetType.Characters -> stringResource(
                                    R.string.statistics_goal_characters_link_format,
                                    formatStatisticsGroupedCount(settings.dailyCharacterTarget),
                                )
                                DailyTargetType.Duration -> stringResource(
                                    R.string.statistics_goal_minutes_link_format,
                                    settings.dailyDurationTargetMinutes,
                                )
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f, fill = false),
                            maxLines = 2,
                        )
                        Icon(
                            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (targetEditor.isEditorVisible) {
                        StatisticsGoalPicker(targetEditor, onEvent)
                    }
                }
            }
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
    stringResource(R.string.statistics_characters_value_format, formatInteger(characters))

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
