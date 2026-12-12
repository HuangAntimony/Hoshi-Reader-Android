package moe.antimony.hoshi.features.statistics

import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TextButton
import moe.antimony.hoshi.ui.HoshiAlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.HoshiPageLoading
import moe.antimony.hoshi.features.bookshelf.MainShellLayoutSpec

@Composable
internal fun StatisticsView(
    layoutSpec: MainShellLayoutSpec,
    onOpenSettings: () -> Unit,
    onOpenBook: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatisticsViewModel = hiltViewModel(),
) {
    // The dashboard keeps its last values during refresh. A loading flag alone must
    // not recompose the chart, heatmap and book rows twice when resuming the tab.
    val state = viewModel.uiState.collectAsStateWithLifecycle()
    val uiState by remember(state) {
        derivedStateOf(structuralEqualityPolicy()) {
            val current = state.value
            if (current.hasSnapshot && current.isLoading) current.copy(isLoading = false) else current
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scrollState = rememberScrollState()
    val heatmapScrollState = rememberLazyListState()
    var heatmapInitiallyScrolled by rememberSaveable { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = StatisticsLifecycleReloader(viewModel::reload)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    uiState.loadError?.let { message ->
        HoshiAlertDialog(
            onDismissRequest = viewModel::dismissLoadError,
            text = { ErrorDetailsText(message.asString()) },
            confirmButton = {
                TextButton(onClick = viewModel::reload) { Text(stringResource(R.string.settings_retry)) }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissLoadError) { Text(stringResource(R.string.action_close)) }
            },
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = hoshiSurfaces.page,
        contentColor = MaterialTheme.colorScheme.onBackground,
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        topBar = { StatisticsHeader(onOpenSettings = onOpenSettings) },
    ) { innerPadding ->
        if (!uiState.hasSnapshot) {
            // A retained, hidden dashboard stops collecting snapshots. Stop its spinner too.
            if (!lifecycleOwner.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.STARTED)) return@Scaffold
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                when {
                    !uiState.isLoading -> TextButton(onClick = viewModel::reload) {
                        Text(stringResource(R.string.settings_retry))
                    }
                    else -> HoshiPageLoading()
                }
            }
            return@Scaffold
        }
        // These fixed dashboard sections stay composed when scrolled out of view.
        // Recreating whole cards also recreates the heatmap and chart during a fling.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(
                    start = layoutSpec.pageHorizontalPaddingDp.dp,
                    end = layoutSpec.pageHorizontalPaddingDp.dp,
                    top = 16.dp,
                    bottom = statisticsListBottomPaddingDp().dp,
                ),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            if (uiState.emptyState?.hasPartialReadError == true) {
                CenteredStatisticsColumn(layoutSpec = layoutSpec) {
                    Text(
                        text = uiState.emptyState?.readError?.asString() ?: stringResource(R.string.statistics_partial_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            CenteredStatisticsColumn(layoutSpec = layoutSpec) {
                TodayStatisticsSection(
                    today = uiState.today,
                    settings = uiState.settings.values,
                    history = uiState.history,
                    heatmap = uiState.heatmap,
                    heatmapScrollState = heatmapScrollState,
                    heatmapInitiallyScrolled = heatmapInitiallyScrolled,
                    onHeatmapInitiallyScrolled = { heatmapInitiallyScrolled = true },
                    targetEditor = uiState.settings,
                    onEvent = viewModel::onEvent,
                )
            }
            CenteredStatisticsColumn(layoutSpec = layoutSpec) {
                StatisticsReadingTimeSection(
                    currentRange = uiState.currentRange,
                    today = uiState.today.date,
                    onEvent = viewModel::onEvent,
                )
            }
            if (uiState.currentRange.distributionRows.isNotEmpty()) {
                CenteredStatisticsColumn(layoutSpec = layoutSpec) {
                    StatisticsBooksSection(
                        rows = uiState.currentRange.distributionRows,
                        range = uiState.currentRange.range,
                        selectedBucket = uiState.currentRange.selectedBucket,
                        onOpenBook = onOpenBook,
                    )
                }
            }
        }
    }
}

internal fun statisticsListBottomPaddingDp(): Int = 24

internal class StatisticsLifecycleReloader(
    private val reload: () -> Unit,
) : LifecycleEventObserver {
    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        if (event == Lifecycle.Event.ON_RESUME) {
            reload()
        }
    }
}

@Composable
private fun CenteredStatisticsColumn(
    layoutSpec: MainShellLayoutSpec,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = layoutSpec.contentMaxWidthDp.dp),
            content = content,
        )
    }
}
