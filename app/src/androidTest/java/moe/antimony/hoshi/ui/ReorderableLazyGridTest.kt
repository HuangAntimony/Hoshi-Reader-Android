package moe.antimony.hoshi.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReorderableLazyGridTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val gridState = LazyGridState()
    private val moves = mutableListOf<Pair<Int, Int>>()
    private var phases by mutableStateOf(emptyList<ReorderHoldMenuPhase>())
    private var sectionExpanded by mutableStateOf(false)

    @Test
    fun cardsMoveWithTheGridWhenTheSectionAboveExpandsOrCollapses() {
        showGrid()
        val cards = listOf("Card 0", "Card 1", "Card 2")
        val collapsed = cards.map(::cardCenter)
        compose.mainClock.autoAdvance = false
        try {
            for (expanded in listOf(true, false)) {
                compose.runOnIdle { sectionExpanded = expanded }
                compose.mainClock.advanceTimeByFrame()
                val firstFrame = cards.map(::cardCenter)
                compose.mainClock.advanceTimeBy(300)
                val settled = cards.map(::cardCenter)
                if (expanded) assertTrue(settled.first().y > collapsed.first().y)
                else assertEquals(collapsed, settled)
                assertEquals(settled, firstFrame)
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun releasingOrDraggingBeforeTheMenuAppearsCancelsThePendingActions() {
        showGrid(LayoutDirection.Rtl)
        val start = cardCenter("Card 0")
        val target = cardCenter("Card 1")
        val root = compose.onRoot()
        compose.mainClock.autoAdvance = false
        try {
            val liftTime = android.view.ViewConfiguration.getLongPressTimeout().toLong() + 64
            root.performTouchInput { down(start) }
            compose.mainClock.advanceTimeBy(liftTime)
            root.performTouchInput { up() }
            compose.mainClock.advanceTimeBy(300)
            assertEquals(listOf(ReorderHoldMenuPhase.Lifted, ReorderHoldMenuPhase.Dismissed), phases)
            assertTrue(moves.isEmpty())

            root.performTouchInput { down(start) }
            compose.mainClock.advanceTimeBy(liftTime)
            root.performTouchInput { moveTo(target) }
            compose.mainClock.advanceTimeBy(80)
            val neighborX = cardCenter("Card 1").x
            assertTrue(neighborX > target.x && neighborX < start.x)
            compose.mainClock.advanceTimeBy(300)
            root.performTouchInput { up() }
            assertEquals(listOf(ReorderHoldMenuPhase.Lifted, ReorderHoldMenuPhase.Dismissed), phases.drop(2))
            assertEquals(listOf(0 to 1), moves)
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test
    fun stationaryHoldHandsOffToHorizontalDragInRtl() {
        showGrid(LayoutDirection.Rtl)
        val start = cardCenter("Card 0")
        val target = cardCenter("Card 1")
        val root = compose.onRoot()
        root.performTouchInput { down(start) }
        compose.waitUntil(3_000) { phases == listOf(ReorderHoldMenuPhase.Lifted, ReorderHoldMenuPhase.Held) }
        compose.runOnIdle { assertEquals(emptyList<Pair<Int, Int>>(), moves) }
        root.performTouchInput { moveTo(target) }
        compose.onNodeWithTag("lifted-Card 0").assertIsDisplayed()
        assertEquals(target.x, cardCenter("Card 0").x, 1f)
        root.performTouchInput { up() }
        compose.runOnIdle {
            assertEquals(listOf(ReorderHoldMenuPhase.Lifted, ReorderHoldMenuPhase.Held, ReorderHoldMenuPhase.Dismissed), phases)
            assertEquals(listOf(0 to 1), moves)
        }
        assertEquals(target.x, cardCenter("Card 0").x, 1f)
        assertEquals(target.y, cardCenter("Card 0").y, 1f)
    }

    @Test
    fun edgeHoldMovesIntoTheLastGridCellAndCommitsOnce() {
        showGrid()
        val start = cardCenter("Card 0")
        val targetX = cardCenter("Card 1").x
        val root = compose.onRoot()
        val rootTop = root.fetchSemanticsNode().boundsInRoot.top
        val gridBottom = compose.onNodeWithTag("fixture-grid").fetchSemanticsNode().boundsInRoot.bottom - rootTop
        root.performTouchInput {
            down(start)
            moveTo(Offset(targetX, gridBottom - 2f))
        }
        compose.waitUntil(10_000) {
            gridState.layoutInfo.visibleItemsInfo.any { item ->
                item.index == 20 && item.offset.y + item.size.height <= gridState.layoutInfo.viewportEndOffset
            }
        }
        root.performTouchInput { up() }
        compose.runOnIdle {
            assertTrue(gridState.firstVisibleItemIndex > 1)
            assertEquals(listOf(0 to 19), moves)
        }
        assertEquals(targetX, cardCenter("Card 0").x, 1f)
    }

    private fun showGrid(direction: LayoutDirection = LayoutDirection.Ltr) {
        var items by mutableStateOf(List(20) { "Card $it" })
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, dynamicColor = false) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    val group = ReorderableGroup(
                        id = "test-cards",
                        items = items,
                        itemKey = { it },
                        rowHeight = 104.dp,
                        onMove = { from, to ->
                            moves += from to to
                            items = ReorderableListGeometry.previewOrder(items, from, to)
                        },
                        onHoldMenu = { _, phase -> phases = phases + phase },
                    ) { name, (handle, longPress), lifted, _ ->
                        val press = if (direction == LayoutDirection.Rtl) longPress else handle
                        Box(
                            Modifier.fillMaxSize()
                                .then(press)
                                .then(if (lifted) Modifier.testTag("lifted-$name") else Modifier),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(name)
                        }
                    }
                    Box(Modifier.fillMaxSize()) {
                        ReorderableLazyGrid(
                            groups = listOf(group),
                            columns = GridCells.Fixed(4),
                            modifier = Modifier.fillMaxWidth().height(442.dp),
                            gridModifier = Modifier.testTag("fixture-grid"),
                            gridState = gridState,
                            contentPadding = PaddingValues(start = 17.dp, top = 22.dp, end = 31.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) { reorder ->
                            item(span = { GridItemSpan(maxLineSpan) }) { Text("Header") }
                            if (sectionExpanded) {
                                item(key = "section-content", span = { GridItemSpan(maxLineSpan) }) {
                                    Box(Modifier.height(80.dp))
                                }
                            }
                            with(reorder) { reorderableItems(group) { GridItemSpan(2) } }
                        }
                    }
                }
            }
        }
    }

    private fun cardCenter(name: String): Offset {
        val origin = compose.onRoot().fetchSemanticsNode().boundsInRoot.topLeft
        return compose.onNodeWithText(name).fetchSemanticsNode().boundsInRoot.center - origin
    }
}
