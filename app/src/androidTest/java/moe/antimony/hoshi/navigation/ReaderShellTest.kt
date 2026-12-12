package moe.antimony.hoshi.navigation

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.features.bookshelf.MainTab
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderShellTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun bottomBarAndReaderNeverResizeTheDepartingPage() = checkRoundTrip(360)

    @Test
    fun sideRailAndReaderNeverResizeTheDepartingPage() = checkRoundTrip(840)

    private fun checkRoundTrip(width: Int) {
        compose.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        val window = compose.activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        val navigationBars = WindowInsetsCompat.Type.navigationBars()
        val librarySizes = mutableListOf<IntSize>()
        val readerSizes = mutableListOf<IntSize>()
        val shelfVisits = mutableListOf<Int>()
        lateinit var insets: WindowInsets
        lateinit var open: () -> Unit
        lateinit var close: () -> Unit
        compose.setContent {
            insets = WindowInsets.navigationBars
            val stack = rememberNavBackStack(AppRoute.BooksRoute)
            val entries = rememberDecoratedNavEntries(
                backStack = stack,
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator<NavKey>()),
            ) { key ->
                val route = key as AppRoute
                NavEntry<NavKey>(route, metadata = appShellNavEntryMetadata(route)) {
                    if (route is AppRoute.ReaderRoute) {
                        DisposableEffect(Unit) {
                            controller.hide(navigationBars)
                            onDispose { controller.show(navigationBars) }
                        }
                        close = { stack.popAppRoute() }
                        Box(Modifier.fillMaxSize().onSizeChanged { readerSizes.add(it) })
                    } else {
                        var position by rememberSaveable { mutableStateOf(0) }
                        DisposableEffect(Unit) {
                            shelfVisits.add(position)
                            onDispose {}
                        }
                        open = {
                            position = 42
                            stack.openReaderRoute("test")
                        }
                        Box(Modifier.fillMaxSize().onSizeChanged { librarySizes.add(it) })
                    }
                }
            }
            CompositionLocalProvider(LocalDensity provides Density(1f)) {
                MaterialTheme {
                    HoshiMainShell(
                        MainTab.Books,
                        onSelectedTabChange = {},
                        modifier = Modifier.requiredSize(width.dp, 720.dp),
                        showNavigation = appShellMainShellRoute(entries) != null,
                    ) {
                        MainTabContent(MainTab.Books, entries, emptyList(), emptyList(), emptyList()) { stack.popAppRoute() }
                    }
                }
            }
        }

        fun bottomInset() = insets.getBottom(compose.density)
        val initial = compose.runOnIdle { librarySizes.last() }
        val bottom = bottomInset()
        compose.runOnIdle {
            librarySizes.clear()
            open()
        }
        // Wait for actual immersive insets, not just the composition that requested them.
        compose.waitUntil(5_000) { bottomInset() == 0 }
        compose.runOnIdle { close() }
        compose.waitUntil(5_000) { bottomInset() == bottom }
        compose.runOnIdle {
            assertEquals(listOf(0, 42), shelfVisits)
            assertEquals(listOf(IntSize(width, 720)), readerSizes.distinct())
            assertEquals(listOf(initial), librarySizes.distinct())
        }
    }
}
