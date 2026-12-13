package moe.antimony.hoshi.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.waterfall
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TwoRowsTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

/** Main tab content, including overlays, shares one safe viewport below its optional app bar. */
@Composable
internal fun MainTabScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = hoshiSurfaces.page,
        contentColor = MaterialTheme.colorScheme.onBackground,
        topBar = topBar,
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                // Only unconsumed space remains, including navigation while returning from Reader.
                .windowInsetsPadding(WindowInsets.navigationBarsIgnoringVisibility.union(WindowInsets.waterfall)),
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainTabHeadingScaffold(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scroll = rememberHeadingScrollBehavior()
    MainTabScaffold(
        modifier = modifier.headingScroll(scroll),
        topBar = { MainTabHeadingBar(title, scroll) },
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainTabHeadingBar(
    title: String,
    scroll: TopAppBarScrollBehavior?,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val heading: @Composable () -> Unit = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    val colors = TopAppBarDefaults.topAppBarColors(containerColor = hoshiSurfaces.page)
    if (scroll == null) {
        CenterAlignedTopAppBar(title = heading, navigationIcon = navigationIcon, actions = actions, colors = colors)
    } else {
        TwoRowsTopAppBar(
            title = { expanded ->
                if (expanded) ExpandedAppBarTitle(title, maxLines = 1) else heading()
            },
            navigationIcon = navigationIcon,
            actions = actions,
            titleHorizontalAlignment = Alignment.CenterHorizontally,
            colors = colors,
            scrollBehavior = scroll,
        )
    }
}

@Composable
private fun ExpandedAppBarTitle(title: String, maxLines: Int) {
    // Fill the expanded row so its text starts at the leading edge even with a centered small title.
    // TwoRowsTopAppBar leaves the medium flexible title's bottom inset to the caller.
    Box(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Text(title, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberHeadingScrollBehavior(): TopAppBarScrollBehavior? {
    if (LocalHoshiEInkMode.current || LocalMainShellLayoutSpec.current?.compactHeight == true) return null
    return TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
}

@OptIn(ExperimentalMaterial3Api::class)
internal fun Modifier.headingScroll(behavior: TopAppBarScrollBehavior?): Modifier =
    if (behavior == null) this else nestedScroll(behavior.nestedScrollConnection)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DetailTopAppBar(
    title: String,
    onBack: () -> Unit,
    backEnabled: Boolean,
    scrollBehavior: TopAppBarScrollBehavior?,
    actions: @Composable RowScope.() -> Unit,
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(containerColor = hoshiSurfaces.page),
    fixedTitleMaxLines: Int = 1,
) {
    val back: @Composable () -> Unit = {
        IconButton(enabled = backEnabled, onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
        }
    }
    if (scrollBehavior == null) {
        TopAppBar(
            title = { Text(title, maxLines = fixedTitleMaxLines, overflow = TextOverflow.Ellipsis) },
            navigationIcon = back,
            actions = actions,
            colors = colors,
        )
    } else {
        TwoRowsTopAppBar(
            title = { expanded ->
                if (expanded) ExpandedAppBarTitle(title, maxLines = 2)
                else Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            navigationIcon = back,
            actions = actions,
            colors = colors,
            scrollBehavior = scrollBehavior,
        )
    }
}
