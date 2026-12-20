package moe.antimony.hoshi.features.reader

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View

/** Observe DOWN alongside Chromium. Claim only a horizontal drag, cancelling
 * Chromium's pending link/tap/long-press before the first preview can move. */
internal class ReaderPageTurnTouchListener(
    private val host: ReaderPageTurnHost,
    private val vertical: Boolean,
    private val ordinary: SwipePageTouchListener,
    private val begin: (ReaderNavigationDirection, ReaderPageTurnStart) -> Boolean,
) : View.OnTouchListener {
    private var watching = false
    private var claimed = false
    private var blocked = false
    private var coverDirectionAtDown: ReaderNavigationDirection? = null
    private var repeat: ReaderNavigationDirection? = null
    private var startX = 0f
    private var startY = 0f
    private var lastMove = 0L
    private var token: Any? = null
    private var queuedStart: ReaderPageTurnStart? = null
    private var velocity: VelocityTracker? = null

    // Chromium and the ordinary listener continue to handle all clicks.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouch(view: View, event: MotionEvent): Boolean {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN) {
            reset()
            blocked = host.busy
            watching = ordinary.swipesEnabled && host.canAnimate && !ordinary.shouldIgnoreReaderGesture(event)
            if (watching) {
                coverDirectionAtDown = host.coverDirection
                startX = event.x
                startY = event.y
                token = view.tag
                velocity = VelocityTracker.obtain().also { it.addMovement(event) }
            }
            return blocked || ordinary.onTouch(view, event)
        }
        if (!watching) return claimed || blocked || ordinary.onTouch(view, event)
        // A same-direction drag can outlive its outgoing document. Only the
        // expected chapter handoff and this exact drag may cross that boundary.
        val handingOff = blocked && host.handingOffFrom(token)
        val changedDocument = view.tag != token && !handingOff && queuedStart?.let(host::ownsDrag) != true
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN ||
            changedDocument || (!claimed && ordinary.shouldIgnoreReaderGesture(event))) {
            val consume = claimed || blocked || changedDocument
            if (claimed) host.releaseDrag(0f, event.eventTime, cancelled = true)
            else if (changedDocument && !blocked) cancelTouch(view, event)
            reset()
            claimed = consume
            return consume || ordinary.onTouch(view, event)
        }
        val tracker = velocity ?: return false
        tracker.addMovement(event)
        if (action == MotionEvent.ACTION_MOVE) lastMove = event.eventTime
        val dx = event.x - startX
        if (!claimed && action == MotionEvent.ACTION_MOVE) {
            if (!startsReaderSwipe(dx, event.y - startY, ordinary.touchSlop)) {
                return blocked || ordinary.onTouch(view, event)
            }
            val direction = readerNavigationDirectionForSwipe(
                vertical, if (dx < 0) ReaderSwipeDirection.Left else ReaderSwipeDirection.Right,
            )
            // The cover may disappear between DOWN and the first horizontal MOVE.
            // Only a continuation of the committed turn can start under it.
            if (coverDirectionAtDown != null && direction != coverDirectionAtDown) {
                reset()
                blocked = true
                return true
            }
            if (blocked && host.busy) {
                val start = ReaderPageTurnStart(startX, startY, event.eventTime)
                val reversing = host.takeOver(direction, ReaderPageTurnStart(event.x, event.y, event.eventTime), startY)
                if (reversing || host.queueDrag(direction, start)) {
                    if (!reversing) queuedStart = start
                    claimed = true
                    repeat = null
                    host.drag(event.x, event.y)
                } else {
                    repeat = direction.takeIf { it == host.repeatDirection }
                }
                return true
            }
            if (!blocked) cancelTouch(view, event)
            claimed = true
            repeat = null
            if (!begin(direction, ReaderPageTurnStart(startX, startY, event.eventTime))) {
                reset()
                claimed = true
                return true
            }
        }
        val consume = claimed || blocked
        if (claimed && (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP)) {
            host.drag(event.x, event.y)
        }
        if (action == MotionEvent.ACTION_UP) {
            if (claimed || repeat != null) {
                tracker.computeCurrentVelocity(1000)
                val velocityX = readerReleaseVelocity(tracker.xVelocity, event.eventTime - lastMove)
                if (claimed) host.releaseDrag(velocityX, event.eventTime, cancelled = false)
                else repeat?.let { direction ->
                    val sign = readerPageTurnSign(vertical, direction == ReaderNavigationDirection.Forward)
                    if (dx * sign > ordinary.touchSlop) host.repeatSwipe(direction, velocityX * sign, event.eventTime)
                }
            }
            reset()
        }
        return consume || ordinary.onTouch(view, event)
    }

    private fun cancelTouch(view: View, event: MotionEvent) {
        val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
        try {
            ordinary.onTouch(view, cancel)
            view.onTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
    }

    private fun reset() {
        velocity?.recycle()
        velocity = null
        watching = false
        blocked = false
        coverDirectionAtDown = null
        repeat = null
        claimed = false
        token = null
        queuedStart = null
    }
}
