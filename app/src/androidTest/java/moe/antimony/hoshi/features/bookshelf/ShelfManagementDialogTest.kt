package moe.antimony.hoshi.features.bookshelf

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import moe.antimony.hoshi.R
import moe.antimony.hoshi.epub.BookShelf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ShelfManagementDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun text(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    @Test
    fun renameRejectsCanonicalDuplicateAndSubmitsCanonicalNewName() {
        val renamed = mutableListOf<Pair<String, String>>()
        setShelfManagementDialogContent(
            shelves = listOf(BookShelf("で", emptyList()), BookShelf("Other", emptyList())),
            onRenameShelf = { old, new -> renamed += old to new },
        )
        composeRule.onAllNodesWithContentDescription(text(R.string.action_more))[1].performClick()
        composeRule.onNodeWithText(text(R.string.bookshelf_rename_shelf)).performClick()
        val input = composeRule.onAllNodes(hasSetTextAction())[0]

        input.performTextReplacement("て\u3099")
        composeRule.onNodeWithContentDescription(text(R.string.bookshelf_save_shelf_name)).assertIsNotEnabled()
        composeRule.onNodeWithText(text(R.string.bookshelf_shelf_name_exists)).assertIsDisplayed()
        assertEquals(emptyList<Pair<String, String>>(), renamed)

        input.performTextReplacement(" Cafe\u0301 ")
        composeRule.onNodeWithContentDescription(text(R.string.bookshelf_save_shelf_name)).performClick()
        assertEquals(listOf("Other" to "Café"), renamed)
    }

    @Test
    fun creationRejectsCanonicalDuplicateAndSubmitsCanonicalNewName() {
        val created = mutableListOf<String>()
        setShelfManagementDialogContent(
            shelves = listOf(BookShelf("で", emptyList())),
            onCreateShelf = { created += it },
        )
        composeRule.onNodeWithTag(ShelfManagementShelfListTag).performScrollToNode(hasSetTextAction())
        val input = composeRule.onNode(hasSetTextAction())

        input.performTextReplacement("て\u3099")
        composeRule.onNodeWithContentDescription(text(R.string.bookshelf_add_shelf)).assertIsNotEnabled()
        assertEquals(emptyList<String>(), created)

        input.performTextReplacement(" Cafe\u0301 ")
        composeRule.onNodeWithContentDescription(text(R.string.bookshelf_add_shelf)).performClick()
        assertEquals(listOf("Café"), created)
    }

    @Test
    fun manyShelfRowsAreComposedLazilyAndRemainReachable() {
        val shelves = (1..40).map { index ->
            BookShelf(name = "Shelf $index", bookIds = emptyList())
        }

        composeRule.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .requiredSize(width = 360.dp, height = 640.dp),
                ) {
                    ShelfManagementDialog(
                        shelves = shelves,
                        showReading = true,
                        coverMode = BookshelfCoverMode.Show,
                        hideCollapsedShelfThumbnails = false,
                        onHideCollapsedShelfThumbnailsChange = {},
                        onShowReadingChange = {},
                        onCoverModeChange = {},
                        onCreateShelf = {},
                        onDeleteShelf = {},
                        onRenameShelf = { _, _ -> },
                        onReorderShelves = { _, _ -> },
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.onAllNodesWithText("Shelf 40").assertCountEquals(0)

        composeRule.onNodeWithTag(ShelfManagementShelfListTag)
            .performScrollToNode(hasText("Shelf 40"))

        composeRule.onNodeWithText("Shelf 40").assertIsDisplayed()
    }

    @Test
    fun shelfRenameActionIsShownInMoreMenu() {
        setShelfManagementDialogContent(
            shelves = listOf(BookShelf(name = "Shelf 1", bookIds = emptyList())),
        )

        composeRule.onNodeWithContentDescription(text(R.string.action_more)).performClick()

        composeRule.onNodeWithText(text(R.string.bookshelf_rename_shelf)).assertIsDisplayed()
    }

    @Test
    fun releasingDraggedShelfAppliesCustomOrderInManagementDialog() {
        val moveRequests = mutableListOf<Pair<List<String>, List<String>>>()
        setShelfManagementDialogContent(
            shelves = listOf(
                BookShelf(name = "て\u3099", bookIds = emptyList()),
                BookShelf(name = "Shelf 2", bookIds = emptyList()),
            ),
            onReorderShelves = { original, updated -> moveRequests += original to updated },
        )

        composeRule.onNodeWithTag(ShelfManagementShelfListTag).performScrollToNode(hasText("Shelf 2"))
        val handles = composeRule.onAllNodesWithContentDescription(text(R.string.action_reorder), useUnmergedTree = true)
        handles.assertCountEquals(2)
        handles[1].performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(0f, -12.dp.toPx())) }
            up()
        }

        composeRule.runOnIdle {
            assertEquals(listOf(listOf("で", "Shelf 2") to listOf("Shelf 2", "で")), moveRequests)
        }
        composeRule.onNodeWithText(text(R.string.action_done)).assertIsDisplayed()
    }

    @Test
    fun longPressingShelfTitleCanStartADrag() {
        val moves = mutableListOf<List<String>>()
        setShelfManagementDialogContent(
            shelves = listOf(BookShelf("Shelf 1", emptyList()), BookShelf("Shelf 2", emptyList())),
            onReorderShelves = { _, updated -> moves += updated },
        )

        val list = composeRule.onNodeWithTag(ShelfManagementShelfListTag)
        list.performScrollToNode(hasText("Shelf 2"))
        val origin = list.fetchSemanticsNode().boundsInRoot.topLeft
        val start = composeRule.onNodeWithText("Shelf 2").fetchSemanticsNode().boundsInRoot.center - origin
        val target = composeRule.onNodeWithText("Shelf 1").fetchSemanticsNode().boundsInRoot.center - origin
        val handles = composeRule.onAllNodesWithContentDescription(text(R.string.action_reorder), useUnmergedTree = true)
        handles.assertCountEquals(2)
        list.performTouchInput { down(start) }
        composeRule.waitUntil(3_000) { handles.fetchSemanticsNodes().size == 1 }
        list.performTouchInput {
            moveTo(target)
            up()
        }

        composeRule.runOnIdle { assertEquals(listOf(listOf("Shelf 2", "Shelf 1")), moves) }
    }

    @Test
    fun continuingToHoldShelfTitleOpensThatShelfsMenuWithoutReordering() {
        val moves = mutableListOf<List<String>>()
        val deleted = mutableListOf<String>()
        setShelfManagementDialogContent(
            shelves = listOf(BookShelf("Shelf 1", emptyList()), BookShelf("Shelf 2", emptyList())),
            onReorderShelves = { _, updated -> moves += updated },
            onDeleteShelf = { deleted += it },
        )

        holdShelfTitleUntilMenuOpens("Shelf 2")

        composeRule.onNodeWithText(text(R.string.bookshelf_rename_shelf)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.bookshelf_delete_shelf)).assertIsDisplayed().performClick()
        composeRule.runOnIdle {
            assertEquals(listOf("Shelf 2"), deleted)
            assertEquals(emptyList<List<String>>(), moves)
        }
    }

    @Test
    fun singleShelfTitleHoldOpensMenuWithoutShowingReorderHandle() {
        setShelfManagementDialogContent(shelves = listOf(BookShelf("Shelf 1", emptyList())))
        composeRule.onAllNodesWithContentDescription(text(R.string.action_reorder), useUnmergedTree = true)
            .assertCountEquals(0)

        holdShelfTitleUntilMenuOpens("Shelf 1")

        composeRule.onNodeWithText(text(R.string.bookshelf_rename_shelf)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.bookshelf_delete_shelf)).assertIsDisplayed()
    }

    @Test
    fun movingHeldFingerAfterShelfMenuOpensClosesMenuAndResumesDrag() {
        val moves = mutableListOf<List<String>>()
        setShelfManagementDialogContent(
            shelves = listOf(BookShelf("Shelf 1", emptyList()), BookShelf("Shelf 2", emptyList())),
            onReorderShelves = { _, updated -> moves += updated },
        )

        holdShelfTitleUntilMenuOpens("Shelf 2") {
            val list = composeRule.onNodeWithTag(ShelfManagementShelfListTag)
            val target = composeRule.onNodeWithText("Shelf 1").fetchSemanticsNode().boundsInRoot.center -
                list.fetchSemanticsNode().boundsInRoot.topLeft
            list.performTouchInput { moveTo(target) }
            val rename = composeRule.onAllNodesWithText(text(R.string.bookshelf_rename_shelf))
            composeRule.waitUntil(3_000) { rename.fetchSemanticsNodes().isEmpty() }
        }

        composeRule.runOnIdle { assertEquals(listOf(listOf("Shelf 2", "Shelf 1")), moves) }
    }

    private fun holdShelfTitleUntilMenuOpens(name: String, whileHeld: () -> Unit = {}) {
        val list = composeRule.onNodeWithTag(ShelfManagementShelfListTag)
        list.performScrollToNode(hasText(name))
        val start = composeRule.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.center -
            list.fetchSemanticsNode().boundsInRoot.topLeft
        val rename = composeRule.onAllNodesWithText(text(R.string.bookshelf_rename_shelf))
        list.performTouchInput { down(start) }
        try {
            composeRule.waitUntil(3_000) { rename.fetchSemanticsNodes().size == 1 }
            whileHeld()
        } finally {
            list.performTouchInput { up() }
        }
    }

    private fun setShelfManagementDialogContent(
        shelves: List<BookShelf>,
        onReorderShelves: (List<String>, List<String>) -> Unit = { _, _ -> },
        onCreateShelf: (String) -> Unit = {},
        onDeleteShelf: (String) -> Unit = {},
        onRenameShelf: (String, String) -> Unit = { _, _ -> },
    ) {
        composeRule.setContent {
            MaterialTheme {
                Box(
                    modifier = Modifier
                        .requiredSize(width = 360.dp, height = 640.dp),
                ) {
                    ShelfManagementDialog(
                        shelves = shelves,
                        showReading = true,
                        coverMode = BookshelfCoverMode.Show,
                        hideCollapsedShelfThumbnails = false,
                        onHideCollapsedShelfThumbnailsChange = {},
                        onShowReadingChange = {},
                        onCoverModeChange = {},
                        onCreateShelf = onCreateShelf,
                        onDeleteShelf = onDeleteShelf,
                        onRenameShelf = onRenameShelf,
                        onReorderShelves = onReorderShelves,
                        onDismiss = {},
                    )
                }
            }
        }
    }
}
