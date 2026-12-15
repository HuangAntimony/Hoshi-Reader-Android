package moe.antimony.hoshi.features.reader

import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs

abstract class SwipePageTouchListener(
    configuration: ViewConfiguration,
    val swipesEnabled: Boolean,
) : View.OnTouchListener {
    val touchSlop = configuration.scaledTouchSlop.toFloat()
    private val tracker = ReaderSwipeGestureTracker(touchSlop, configuration.scaledPagingTouchSlop.toFloat(), swipesEnabled)

    override fun onTouch(view: View, event: MotionEvent): Boolean {
        if (shouldIgnoreReaderGesture(event)) {
            tracker.suppressCurrentGesture()
            return false
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> tracker.onDown(event.x, event.y, event.eventTime)
            MotionEvent.ACTION_POINTER_DOWN -> tracker.onAdditionalPointerDown()
            MotionEvent.ACTION_MOVE -> dispatch(tracker.onMove(event.x, event.y, event.eventTime))
            MotionEvent.ACTION_UP -> dispatch(tracker.onUp(event.x, event.y, event.eventTime))
            MotionEvent.ACTION_CANCEL -> tracker.onCancel()
        }
        return false
    }

    open fun onLeftSwipe() = Unit
    open fun onRightSwipe() = Unit
    open fun onTap(x: Float, y: Float) = Unit
    open fun shouldIgnoreReaderGesture(event: MotionEvent): Boolean = false

    private fun dispatch(result: ReaderSwipeGestureTracker.Result) {
        when (result) {
            ReaderSwipeGestureTracker.Result.LeftSwipe -> onLeftSwipe()
            ReaderSwipeGestureTracker.Result.RightSwipe -> onRightSwipe()
            is ReaderSwipeGestureTracker.Result.Tap -> onTap(result.x, result.y)
            ReaderSwipeGestureTracker.Result.None -> Unit
        }
    }
}

// Hoshi iOS allows up to two points of vertical travel per horizontal point.
// An animated drag can be reversed. Direct paging uses the larger paging slop.
internal fun startsReaderSwipe(dx: Float, dy: Float, slop: Float): Boolean =
    abs(dx) > slop && abs(dy) <= 2f * abs(dx)

internal class ReaderSwipeGestureTracker(
    private val touchSlop: Float,
    private val pagingSlop: Float,
    private val swipesEnabled: Boolean,
) {
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var hasDown = false
    private var moved = false

    fun onDown(x: Float, y: Float, eventTime: Long) {
        downX = x
        downY = y
        downTime = eventTime
        hasDown = true
        moved = false
    }

    fun onMove(x: Float, y: Float, eventTime: Long): Result {
        if (!hasDown) return Result.None
        val dx = x - downX
        val dy = y - downY
        if (abs(dx) > touchSlop || abs(dy) > touchSlop) moved = true
        if (!swipesEnabled || eventTime - downTime > MAX_EARLY_SWIPE_DURATION_MS ||
            !startsReaderSwipe(dx, dy, pagingSlop)
        ) return Result.None
        onCancel()
        return if (dx < 0f) Result.LeftSwipe else Result.RightSwipe
    }

    fun onUp(x: Float, y: Float, eventTime: Long): Result {
        if (!hasDown) return Result.None
        val dx = x - downX
        val dy = y - downY
        val elapsedMs = eventTime - downTime
        val wasTap = !moved
        onCancel()
        return if (
            wasTap &&
            elapsedMs <= MAX_TAP_DURATION_MS &&
            abs(dx) <= touchSlop &&
            abs(dy) <= touchSlop
        ) {
            Result.Tap(x, y)
        } else {
            Result.None
        }
    }

    fun onCancel() {
        hasDown = false
        moved = false
    }

    fun suppressCurrentGesture() {
        onCancel()
    }

    fun onAdditionalPointerDown() {
        suppressCurrentGesture()
    }

    sealed class Result {
        data object None : Result()
        data object LeftSwipe : Result()
        data object RightSwipe : Result()
        data class Tap(val x: Float, val y: Float) : Result()
    }

    private companion object {
        const val MAX_EARLY_SWIPE_DURATION_MS = 300L
        const val MAX_TAP_DURATION_MS = 500L
    }
}
