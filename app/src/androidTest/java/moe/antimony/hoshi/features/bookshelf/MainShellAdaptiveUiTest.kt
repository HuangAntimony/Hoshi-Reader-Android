package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainShellAdaptiveUiTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun booksTitleIsCenteredAndLibraryToolsShareTheBottomEdge() {
        composeRule.setContent { MaterialTheme { BookshelfFixture(BookshelfUiState(hasLoadedBooks = true)) } }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val title = composeRule.onNodeWithText(context.getString(R.string.main_tab_books)).fetchSemanticsNode().boundsInRoot
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(root.center.x, title.center.x, 1f)
        for (action in listOf(R.string.bookshelf_add_to_library, R.string.bookshelf_view_options, R.string.bookshelf_home_search)) {
            val button = composeRule.onNodeWithContentDescription(context.getString(action)).fetchSemanticsNode().boundsInRoot
            assertTrue(button.center.y > root.center.y)
        }
    }

    @Test
    fun compactWindowUsesBottomNavigationAndReservesBottomSpace() {
        setShellContent(widthDp = 360, heightDp = 780)

        composeRule.onNodeWithTag(LayoutTag).assertTextEquals(MainShellNavigationLayout.BottomBar.name)

        val rootBounds = composeRule.onNodeWithTag(RootTag).getUnclippedBoundsInRoot()
        val contentBounds = composeRule.onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()
        val navigationBounds = composeRule.onNodeWithTag(CompactNavigationBarTag).getUnclippedBoundsInRoot()

        assertEquals(navigationBounds.top.value, contentBounds.bottom.value, 0.5f)
        assertTrue(
            "navigationBounds=$navigationBounds rootBounds=$rootBounds contentBounds=$contentBounds",
            navigationBounds.height >= MainShellLayoutSpec.forWidthDp(360).compactNavigationHeightDp,
        )
        assertTrue(
            "navigationBounds=$navigationBounds rootBounds=$rootBounds contentBounds=$contentBounds",
            navigationBounds.bottom <= rootBounds.bottom,
        )
    }

    @Test
    fun mediumWindowUsesNavigationRailAndReservesStartSpace() {
        setShellContent(widthDp = 700, heightDp = 780)

        composeRule.onNodeWithTag(LayoutTag).assertTextEquals(MainShellNavigationLayout.NavigationRail.name)

        val contentBounds = composeRule.onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()

        val rootBounds = composeRule.onNodeWithTag(RootTag).getUnclippedBoundsInRoot()
        assertTrue(contentBounds.left > rootBounds.left)
    }

    @Test
    fun expandedSettingsListStaysVisibleAndConstrained() {
        composeRule.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .requiredSize(width = 840.dp, height = 900.dp)
                        .testTag(RootTag),
                ) {
                    SettingsTab(
                        onDestination = {},
                        layoutSpec = MainShellLayoutSpec.forWidthDp(840),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        val rootBounds = composeRule.onNodeWithTag(RootTag).getUnclippedBoundsInRoot()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val firstRowBounds = composeRule.onNodeWithText(context.getString(R.string.settings_dictionaries)).getUnclippedBoundsInRoot()
        val lastRowBounds = composeRule.onNodeWithText(context.getString(R.string.settings_about)).getUnclippedBoundsInRoot()

        assertTrue(firstRowBounds.top > rootBounds.top)
        assertTrue(lastRowBounds.bottom <= rootBounds.bottom)
        assertTrue(firstRowBounds.width < rootBounds.width)
    }

    private fun setShellContent(widthDp: Int, heightDp: Int) {
        composeRule.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .requiredSize(width = widthDp.dp, height = heightDp.dp)
                        .testTag(RootTag),
                ) {
                    HoshiMainShell(
                        selectedTab = MainTab.Books,
                        onSelectedTabChange = {},
                        modifier = Modifier.fillMaxSize(),
                    ) { modifier, layoutSpec ->
                        Box(modifier = modifier.testTag(ContentTag)) {
                            Text(
                                text = layoutSpec.navigationLayout.name,
                                modifier = Modifier.testTag(LayoutTag),
                            )
                        }
                    }
                }
            }
        }
    }

    private val DpRect.width
        get() = right - left

    private val DpRect.height: Float
        get() = (bottom - top).value

    private companion object {
        const val RootTag = "main-shell-root"
        const val ContentTag = "main-shell-content"
        const val LayoutTag = "main-shell-layout"
    }
}
