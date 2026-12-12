package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TabRowDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import kotlin.enums.EnumEntries
import kotlin.math.abs
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import moe.antimony.hoshi.ui.HoshiTabRow
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

internal val LocalReaderSheetTabContent = staticCompositionLocalOf { false }

@Composable
internal fun <T : Enum<T>> rememberReaderSheetPager(
    tabs: EnumEntries<T>,
    selectedTab: T,
    onSelectedTabChange: (T) -> Unit,
): PagerState {
    val pager = rememberPagerState(initialPage = selectedTab.ordinal) { tabs.size }
    val onSelected by rememberUpdatedState(onSelectedTabChange)
    LaunchedEffect(pager, selectedTab) {
        if (pager.settledPage != selectedTab.ordinal) pager.scrollToPage(selectedTab.ordinal)
        snapshotFlow { if (pager.isScrollInProgress) null else pager.settledPage }
            .filterNotNull().collect { if (tabs[it] != selectedTab) onSelected(tabs[it]) }
    }
    return pager
}

@Composable
internal fun <T : Enum<T>> ColumnScope.ReaderSheetTabPager(
    tabs: EnumEntries<T>,
    pager: PagerState,
    labelRes: (T) -> Int,
    tabModifier: Modifier = Modifier,
    labelStyle: TextStyle = MaterialTheme.typography.titleSmall,
    selectedWeight: FontWeight? = labelStyle.fontWeight,
    unselectedColor: Color = TabRowDefaults.primaryContentColor,
    content: @Composable (T) -> Unit,
) {
    HoshiTabRow(
        labels = tabs.map { stringResource(labelRes(it)) },
        selectedIndex = pager.targetPage,
        onSelected = rememberReaderPagerSelection(pager, animateDistantPages = false),
        modifier = tabModifier,
        labelStyle = labelStyle,
        selectedWeight = selectedWeight,
        unselectedColor = unselectedColor,
    )
    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), key = { tabs[it].name }) { page ->
        CompositionLocalProvider(LocalReaderSheetTabContent provides true) { content(tabs[page]) }
    }
}

/** Panel tabs skip intermediate settings pages. Gallery thumbnails can animate over any distance. */
@Composable
internal fun rememberReaderPagerSelection(pager: PagerState, animateDistantPages: Boolean): (Int) -> Unit {
    val scope = rememberCoroutineScope()
    val ink = LocalHoshiEInkMode.current
    return { page ->
        if (!ink && (animateDistantPages || abs(page - pager.currentPage) == 1)) {
            scope.launch { pager.animateScrollToPage(page) }
        } else {
            pager.requestScrollToPage(page)
        }
    }
}
