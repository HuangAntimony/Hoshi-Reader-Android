package moe.antimony.hoshi.features.dictionary

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.R
import moe.antimony.hoshi.dictionary.DictionaryIndex
import moe.antimony.hoshi.dictionary.DictionaryInfo
import moe.antimony.hoshi.dictionary.DictionaryType
import moe.antimony.hoshi.ui.ReorderDragHandle
import moe.antimony.hoshi.ui.ReorderableGroup
import moe.antimony.hoshi.ui.ReorderableLazyColumn
import moe.antimony.hoshi.ui.ReorderableListGeometry
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class DictionaryReorderableListTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var listState: LazyListState
    private val moves = mutableListOf<Pair<Int, Int>>()
    private val reorderLabel by lazy { compose.activity.getString(R.string.dictionary_reorder_action) }

    @Test fun importButtonYieldsToTheLastRowAndReturnsOnReverseScroll() = checkImportButton(false)

    @Test fun inkImportButtonYieldsToTheLastRowAndReturnsOnReverseScroll() = checkImportButton(true)

    private fun checkImportButton(ink: Boolean) {
        listState = LazyListState()
        var imports = 0
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, eInkMode = ink, dynamicColor = false) {
                DictionaryImportLayout(listState, showImport = true, onImport = { imports++ }, modifier = Modifier.fillMaxSize()) {
                    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                        items(30) { Text("Row $it", Modifier.height(84.dp)) }
                    }
                }
            }
        }
        val button = compose.onNodeWithContentDescription(compose.activity.getString(R.string.dictionary_import_action))
        button.assertIsDisplayed().assertWidthIsEqualTo(80.dp).performClick()
        compose.runOnIdle { listState.requestScrollToItem(12) }
        compose.waitForIdle()
        // Stay away from both edges so they cannot mask a reversal at finger lift.
        for (direction in listOf(-1, 1)) {
            compose.onRoot().performTouchInput {
                down(center)
                repeat(6) { moveBy(Offset(0f, direction * 16.dp.toPx()), 32L) }
            }
            if (direction < 0) button.assertDoesNotExist() else button.assertIsDisplayed()
            compose.onRoot().performTouchInput {
                moveBy(Offset(0f, -direction * 2.dp.toPx()), 150L)
                advanceEventTime(100L)
                up()
            }
            compose.waitForIdle()
            compose.runOnIdle { assertTrue(listState.canScrollBackward && listState.canScrollForward) }
            if (direction < 0) button.assertDoesNotExist() else button.assertIsDisplayed()
        }
        compose.onRoot().performTouchInput { swipeUp(durationMillis = 700) }
        compose.waitForIdle()
        button.assertDoesNotExist()
        compose.runOnIdle { listState.requestScrollToItem(29) }
        compose.onNodeWithText("Row 29").assertIsDisplayed()
        button.assertDoesNotExist()
        compose.onRoot().performTouchInput { swipeDown(durationMillis = 700) }
        button.assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, imports) }
    }

    @Test
    fun draggingAcrossAnotherGroupStopsAtTheLastRowOfTheOriginalGroup() {
        listState = LazyListState()
        var firstOrder by mutableStateOf(listOf(0, 1, 2))
        var otherMoves = 0
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                val first = ReorderableGroup("first", firstOrder, Int::toString, onMove = { from, to ->
                    moves += from to to
                    firstOrder = ReorderableListGeometry.previewOrder(firstOrder, from, to)
                }) { item, gestures, lifted, _ ->
                    Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                        ReorderDragHandle(reorderLabel, gestures.handle, lifted)
                        Text("Dictionary $item")
                    }
                }
                val next = ReorderableGroup("next", (3..22).toList(), Int::toString, onMove = { _, _ -> otherMoves++ }) {
                    item, gestures, lifted, _ ->
                    Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                        ReorderDragHandle(reorderLabel, gestures.handle, lifted)
                        Text("Dictionary $item")
                    }
                }
                ReorderableLazyColumn(listOf(first, next), listState = listState) { reorder ->
                    with(reorder) { reorderableItems(first) }
                    item { Text("Other sources") }
                    with(reorder) { reorderableItems(next) }
                }
            }
        }
        beginDrag(0, towardBottom = true)
        compose.mainClock.advanceTimeBy(400)
        endDrag()
        compose.runOnIdle {
            assertEquals(listOf(0 to 2), moves)
            assertEquals(0, otherMoves)
            assertEquals(0, listState.firstVisibleItemIndex)
            assertEquals(0, listState.firstVisibleItemScrollOffset)
        }
    }

    @Test
    fun longPressOnTheDictionaryTitleStartsReordering() {
        showList()
        val root = compose.onRoot()
        val origin = root.fetchSemanticsNode().boundsInRoot.topLeft
        val start = compose.onNodeWithText("Dictionary 0").fetchSemanticsNode().boundsInRoot.center - origin
        val target = compose.onNodeWithText("Dictionary 2").fetchSemanticsNode().boundsInRoot.center - origin
        val handles = compose.onAllNodesWithContentDescription(reorderLabel, useUnmergedTree = true)
        val initialCount = handles.fetchSemanticsNodes().size
        root.performTouchInput { down(start) }
        compose.waitUntil(3_000) { handles.fetchSemanticsNodes().size == initialCount - 1 }
        root.performTouchInput {
            moveTo(target)
            up()
        }
        compose.runOnIdle { assertEquals(listOf(0 to 2), moves) }
        assertAdjacent("Dictionary 2", "Dictionary 0")
    }

    @Test
    fun horizontalSwipeStillRevealsAnExplicitDeleteAction() {
        val deleted = mutableListOf<String>()
        showList(onDelete = { deleted += it.path.name })
        val rowY = handlePosition(0).y
        val root = compose.onRoot()
        root.performTouchInput {
            down(Offset(center.x, rowY))
            repeat(7) { moveBy(Offset(-width / 16f, 0f)) }
            up()
        }
        compose.runOnIdle { assertTrue(deleted.isEmpty()) }
        root.performTouchInput { click(Offset(width - 42.dp.toPx(), rowY)) }
        compose.onNodeWithText(compose.activity.getString(R.string.dictionary_delete_title, "Dictionary 0")).assertIsDisplayed()
        compose.runOnIdle { assertTrue(deleted.isEmpty()) }
        compose.onNodeWithText(compose.activity.getString(R.string.action_delete)).performClick()
        compose.runOnIdle {
            assertEquals(listOf("dictionary-0"), deleted)
            assertTrue(moves.isEmpty())
        }
    }

    @Test
    fun draggingWithinTheViewportInsertsBetweenAdjacentRows() {
        showList()
        val start = handlePosition(0)
        val target = handlePosition(2)
        compose.onRoot().performTouchInput {
            down(start)
            moveTo(target)
            up()
        }
        compose.runOnIdle { assertEquals(listOf(0 to 2), moves) }
        assertAdjacent("Dictionary 2", "Dictionary 0")
        assertAdjacent("Dictionary 0", "Dictionary 3")
    }

    @Test
    fun holdingAtBothEdgesMovesTheSameRowAcrossScreensAndLandsInItsSlot() {
        showList()
        val topRowY = handleY(0)
        beginDrag(0, towardBottom = true)
        compose.waitUntil(10_000) { !listState.canScrollForward }
        endDrag()
        compose.runOnIdle { assertEquals(listOf(0 to 19), moves) }
        assertAdjacent("Dictionary 19", "Dictionary 0")

        beginDrag(0, towardBottom = false)
        compose.waitUntil(10_000) { listState.firstVisibleItemIndex == 1 && listState.firstVisibleItemScrollOffset == 0 }
        endDrag()
        compose.runOnIdle { assertEquals(listOf(0 to 19, 19 to 0), moves) }
        assertAdjacent("Dictionary 0", "Dictionary 1")
        assertTrue(handleY(0) < topRowY)
    }

    @Test
    fun cancellingAfterEdgeScrollRestoresOriginalOrderWithoutCommitting() {
        showList()
        compose.mainClock.autoAdvance = false
        beginDrag(0, towardBottom = true)
        compose.mainClock.advanceTimeUntil(10_000) { listState.firstVisibleItemIndex >= 9 }
        compose.onRoot().performTouchInput { cancel() }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            assertTrue(moves.isEmpty())
            listState.requestScrollToItem(1)
        }
        assertAdjacent("Dictionary 0", "Dictionary 1")
        compose.onRoot().performTouchInput {
            down(center)
            moveTo(center - Offset(0f, center.y / 2f))
            up()
        }
        compose.runOnIdle {
            assertTrue(moves.isEmpty())
            assertTrue(listState.firstVisibleItemIndex > 1 || listState.firstVisibleItemScrollOffset > 0)
        }
    }

    @Test
    fun releasingDuringEdgeScrollStopsTheViewportAndCommitsOnce() {
        showList()
        compose.mainClock.autoAdvance = false
        beginDrag(0, towardBottom = true)
        compose.mainClock.advanceTimeUntil(10_000) { listState.firstVisibleItemIndex >= 7 }
        val position = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        endDrag()
        val target = compose.runOnIdle {
            val (_, to) = moves.single()
            assertTrue("Expected a cross-screen drop, got $to", to in 9..18)
            to
        }
        compose.mainClock.advanceTimeBy(300)
        assertAdjacent("Dictionary $target", "Dictionary 0")
        compose.runOnIdle {
            assertEquals(1, moves.size)
            assertEquals(position, listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset)
        }
    }

    private fun showList(onDelete: (DictionaryInfo) -> Unit = {}) {
        var rows by mutableStateOf(
            List(20) { index ->
                DictionaryInfo(
                    index = DictionaryIndex(title = "Dictionary $index", revision = "1.0"),
                    path = File("dictionary-$index"),
                )
            },
        )
        listState = LazyListState()
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                DictionaryReorderableList(
                    dictionaries = rows,
                    profileId = "fixture",
                    type = DictionaryType.Term,
                    listState = listState,
                    enabled = true,
                    onMove = { from, to ->
                        moves += from to to
                        rows = rows.toMutableList().apply { add(to, removeAt(from)) }
                    },
                    onEnabledChange = { _, _ -> },
                    onDelete = onDelete,
                    emptyContent = {},
                    header = { Spacer(Modifier.height(136.dp)) },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun beginDrag(row: Int, towardBottom: Boolean) {
        val start = handlePosition(row)
        compose.onRoot().performTouchInput {
            down(start)
            moveTo(Offset(start.x, if (towardBottom) height - 2f else 2f))
        }
    }

    private fun handlePosition(row: Int): Offset {
        val rowY = handleY(row)
        val handle = compose.onAllNodesWithContentDescription(reorderLabel, useUnmergedTree = true).fetchSemanticsNodes()
            .minBy { abs(it.boundsInRoot.center.y - rowY) }
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        return handle.boundsInRoot.center - root.topLeft
    }

    private fun endDrag() {
        compose.onRoot().performTouchInput { up() }
    }

    private fun handleY(row: Int): Float =
        compose.onNodeWithText("Dictionary $row").fetchSemanticsNode().boundsInRoot.center.y

    private fun assertAdjacent(first: String, second: String) {
        val firstTop = compose.onNodeWithText(first).fetchSemanticsNode().boundsInRoot.top
        val secondTop = compose.onNodeWithText(second).fetchSemanticsNode().boundsInRoot.top
        val rowStep = with(compose.density) { 72.dp.roundToPx() + 2 * 6.dp.roundToPx() }
        assertEquals(rowStep.toFloat(), secondTop - firstTop, 1f)
    }
}
