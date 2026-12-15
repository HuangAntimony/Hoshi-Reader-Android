package moe.antimony.hoshi.features.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderSwipeGestureTrackerTest {
    @Test
    fun horizontalMovePastThresholdTriggersBeforePointerUp() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)

        val result = tracker.onMove(150f, 104f, eventTime = 1_120L)

        assertTrue(result == ReaderSwipeGestureTracker.Result.LeftSwipe)
    }

    @Test
    fun shortFastHorizontalMoveTriggersBeforePointerUp() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)

        val result = tracker.onMove(196f, 104f, eventTime = 1_030L)

        assertTrue(result == ReaderSwipeGestureTracker.Result.LeftSwipe)
    }

    @Test
    fun diagonalDragUsesHorizontalSlopAndAllowsTwiceTheVerticalTravel() {
        for (sign in listOf(-1f, 1f)) {
            assertTrue(!startsReaderSwipe(16f * sign, 0f, 16f))
            assertTrue(startsReaderSwipe(17f * sign, -34f * sign, 16f))
            assertTrue(!startsReaderSwipe(17f * sign, 35f * sign, 16f))
        }
    }

    @Test
    fun aDragBackToTheTouchOriginIsNotATapEvenWithSwipesDisabled() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, false)
        tracker.onDown(30f, 100f, 0)
        assertEquals(ReaderSwipeGestureTracker.Result.None, tracker.onMove(150f, 100f, 100))
        assertEquals(ReaderSwipeGestureTracker.Result.None, tracker.onUp(30f, 100f, 200))
    }

    @Test
    fun disablingSwipesKeepsTaps() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, false)

        tracker.onDown(240f, 100f, eventTime = 1_000L)
        assertTrue(
            tracker.onMove(120f, 104f, eventTime = 1_100L) ==
                ReaderSwipeGestureTracker.Result.None,
        )
        assertTrue(
            tracker.onUp(120f, 104f, eventTime = 1_120L) ==
                ReaderSwipeGestureTracker.Result.None,
        )

        tracker.onDown(240f, 100f, eventTime = 2_000L)
        assertTrue(
            tracker.onUp(242f, 103f, eventTime = 2_120L) is
                ReaderSwipeGestureTracker.Result.Tap,
        )
    }

    @Test
    fun additionalPointerCancelsGestureUntilEveryPointerIsReleased() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(80f, 100f, eventTime = 1_000L)
        tracker.onAdditionalPointerDown()

        assertTrue(
            tracker.onMove(240f, 100f, eventTime = 1_040L) ==
                ReaderSwipeGestureTracker.Result.None,
        )
        assertTrue(
            tracker.onUp(240f, 100f, eventTime = 1_080L) ==
                ReaderSwipeGestureTracker.Result.None,
        )
    }

    @Test
    fun tinyFastHorizontalMoveDoesNotTriggerPageSwipe() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)

        val result = tracker.onMove(220f, 104f, eventTime = 1_010L)

        assertTrue(result == ReaderSwipeGestureTracker.Result.None)
    }

    @Test
    fun completedSwipeDoesNotTriggerAgainOnLaterMoveOrUp() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)

        assertTrue(tracker.onMove(150f, 104f, eventTime = 1_120L) == ReaderSwipeGestureTracker.Result.LeftSwipe)
        assertTrue(tracker.onMove(120f, 104f, eventTime = 1_140L) == ReaderSwipeGestureTracker.Result.None)
        assertTrue(tracker.onUp(120f, 104f, eventTime = 1_160L) == ReaderSwipeGestureTracker.Result.None)
    }

    @Test
    fun verticalMovePastThresholdDoesNotTriggerPageSwipe() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)

        val result = tracker.onMove(232f, 190f, eventTime = 1_120L)

        assertTrue(result == ReaderSwipeGestureTracker.Result.None)
    }

    @Test
    fun slowHorizontalDragDoesNotTriggerPageSwipe() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)

        val result = tracker.onMove(150f, 104f, eventTime = 1_900L)

        assertTrue(result == ReaderSwipeGestureTracker.Result.None)
    }

    @Test
    fun nativeTextSelectionSuppressesCurrentReaderGesture() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)
        tracker.suppressCurrentGesture()

        assertTrue(tracker.onMove(150f, 104f, eventTime = 1_120L) == ReaderSwipeGestureTracker.Result.None)
        assertTrue(tracker.onUp(150f, 104f, eventTime = 1_160L) == ReaderSwipeGestureTracker.Result.None)
    }

    @Test
    fun horizontalDragPastThresholdCanPageEvenWhenDiagonal() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)

        val result = tracker.onMove(150f, 152f, eventTime = 1_120L)

        assertTrue(result == ReaderSwipeGestureTracker.Result.LeftSwipe)
    }

    @Test
    fun shortTapIsReportedOnPointerUp() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)

        val result = tracker.onUp(242f, 103f, eventTime = 1_120L)

        assertTrue(result is ReaderSwipeGestureTracker.Result.Tap)
        result as ReaderSwipeGestureTracker.Result.Tap
        assertEquals(242f, result.x)
        assertEquals(103f, result.y)
    }

    @Test
    fun longPressIsNotReportedAsTapOnPointerUp() {
        val tracker = ReaderSwipeGestureTracker(16f, 32f, true)

        tracker.onDown(240f, 100f, eventTime = 1_000L)

        val result = tracker.onUp(242f, 103f, eventTime = 1_800L)

        assertTrue(result == ReaderSwipeGestureTracker.Result.None)
    }
}
