package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import moe.antimony.hoshi.features.settings.SettingsTab
import moe.antimony.hoshi.navigation.MainShellLayoutSpec
import moe.antimony.hoshi.navigation.MainShellNavigationLayout
import moe.antimony.hoshi.navigation.MainTab
import moe.antimony.hoshi.features.settings.AdvancedSettingsView
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.navigation.HoshiMainShell
import moe.antimony.hoshi.navigation.LocalMainShellLayoutSpec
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
    fun booksTitleIsCenteredAndBothFabMenusShareTheBottomEdge() {
        composeRule.setContent { MaterialTheme { BookshelfFixture(BookshelfUiState(hasLoadedBooks = true)) } }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val title = composeRule.onNodeWithText(context.getString(R.string.main_tab_books)).fetchSemanticsNode().boundsInRoot
        val root = composeRule.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(root.center.x, title.center.x, 1f)
        val more = composeRule.onNodeWithContentDescription(context.getString(R.string.action_more))
        val add = composeRule.onNodeWithContentDescription(context.getString(R.string.bookshelf_add_to_library))
        assertTrue(add.fetchSemanticsNode().boundsInRoot.center.y > root.center.y)
        val toolsBounds = more.fetchSemanticsNode().boundsInRoot
        val addBounds = add.fetchSemanticsNode().boundsInRoot
        assertEquals(addBounds.center.y, toolsBounds.center.y, 1f)
        assertTrue(toolsBounds.right < addBounds.left)
        val actions = listOf(R.string.bookshelf_tool_select, R.string.bookshelf_tool_view)
        for (action in actions) {
            composeRule.onNodeWithContentDescription(context.getString(action)).assertDoesNotExist()
            composeRule.onNodeWithText(context.getString(action)).assertDoesNotExist()
        }
        more.performClick()
        for (action in actions) composeRule.onNodeWithText(context.getString(action)).assertIsDisplayed()
    }

    @Test
    fun longShelfHeaderLeavesRoomForItsCount() {
        val name = "Long shelf title ".repeat(12)
        composeRule.setContent {
            MaterialTheme {
                BookshelfSectionHeader(
                    title = name,
                    count = 1234,
                    showChevron = true,
                    modifier = Modifier.requiredSize(240.dp, 56.dp),
                )
            }
        }
        val title = composeRule.onNodeWithText(name).assertIsDisplayed().getUnclippedBoundsInRoot()
        val count = composeRule.onNodeWithText("1234").assertIsDisplayed().getUnclippedBoundsInRoot()
        assertTrue(title.right < count.left)
        assertTrue(count.right <= composeRule.onRoot().getUnclippedBoundsInRoot().right)
    }

    @Test
    fun compactWindowUsesBottomNavigationAndReservesBottomSpace() {
        setShellContent(widthDp = 360, heightDp = 780)

        composeRule.onNodeWithTag(LayoutTag).assertTextEquals(MainShellNavigationLayout.BottomBar.name)

        val rootBounds = composeRule.onNodeWithTag(RootTag).getUnclippedBoundsInRoot()
        val contentBounds = composeRule.onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()
        assertTrue(rootBounds.bottom - contentBounds.bottom >= 64.dp)
        for (tab in MainTab.entries) {
            val item = tabBounds(tab)
            assertTrue(item.top >= contentBounds.bottom)
            assertTrue(item.bottom <= rootBounds.bottom)
        }
    }

    @Test
    fun mediumWindowUsesNavigationRailAndReservesStartSpace() {
        setShellContent(widthDp = 700, heightDp = 780)

        composeRule.onNodeWithTag(LayoutTag).assertTextEquals(MainShellNavigationLayout.NavigationRail.name)

        val contentBounds = composeRule.onNodeWithTag(ContentTag).getUnclippedBoundsInRoot()

        val rootBounds = composeRule.onNodeWithTag(RootTag).getUnclippedBoundsInRoot()
        assertTrue(contentBounds.left > rootBounds.left)
        for (tab in MainTab.entries) {
            val item = tabBounds(tab)
            assertTrue(item.left >= rootBounds.left)
            assertTrue(item.right <= contentBounds.left)
        }
    }

    @Test
    fun expandedSettingsListStaysVisibleAndConstrained() {
        val detail = mutableStateOf(false)
        val layout = MainShellLayoutSpec.forWidthDp(1200)
        composeRule.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .requiredSize(width = 1200.dp, height = 900.dp)
                        .testTag(RootTag),
                ) {
                    CompositionLocalProvider(LocalMainShellLayoutSpec provides layout) {
                        if (detail.value) {
                            AdvancedSettingsView(onClose = {}, onOpen = {})
                        } else {
                            SettingsTab(onDestination = {}, layoutSpec = layout, modifier = Modifier.fillMaxSize())
                        }
                    }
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
        composeRule.runOnIdle { detail.value = true }
        val advanced = composeRule.onNodeWithText(context.getString(R.string.advanced_audio)).getUnclippedBoundsInRoot()
        assertEquals(firstRowBounds.left, advanced.left)
        assertEquals(firstRowBounds.right, advanced.right)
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
                    ) {
                        Box(Modifier.fillMaxSize().testTag(ContentTag)) {
                            Text(
                                text = checkNotNull(LocalMainShellLayoutSpec.current).navigationLayout.name,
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

    private fun tabBounds(tab: MainTab): DpRect {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        return composeRule.onNodeWithText(context.getString(tab.labelRes)).getUnclippedBoundsInRoot()
    }

    private companion object {
        const val RootTag = "main-shell-root"
        const val ContentTag = "main-shell-content"
        const val LayoutTag = "main-shell-layout"
    }
}
