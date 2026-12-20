package moe.antimony.hoshi.features.reader

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityManager
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.util.lerp
import androidx.core.view.isVisible
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray

private const val maxPendingTurns = 3
private const val cardSettleMs = 500L

internal enum class ReaderTurnCommit { Direct, Preview, Chapter }

internal val WebView.pageTurnHost: ReaderPageTurnHost? get() = parent as? ReaderPageTurnHost

/** Owns the visual transition only. All accepted navigation, including chapter
 * boundaries, returns to ReaderWebView through the same commit callback. */
@SuppressLint("ViewConstructor") // Only created by ChapterWebView with its Compose sheet and navigation callback.
internal class ReaderPageTurnHost(
    context: Context,
    private val sheet: ReaderPageSheet,
    private val navigateAgain: (ReaderNavigationDirection) -> Unit,
) : FrameLayout(context) {
    val reader = HoshiReaderWebView(context)
    init { addView(reader, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT) }

    private var style = ReaderPageTurnAnimation.Off
    private var paper = 0
    private var vertical = false
    private var active: Turn? = null
    val snapshots = ReaderPageSnapshot(this, sheet.windowBounds)
    private var waitingForSettledFrame = false
    private var chapterIndex = 0
    private var restoreEpoch = 0
    private var showProgress = false
    private val location = IntArray(2)
    private val pageTop: Int get() {
        getLocationInWindow(location)
        return location[1] - sheet.windowBounds.top
    }
    fun containsPageTouch(y: Float): Boolean = y - pageTop in 0f..height.toFloat()

    // Allow four quick swipes (including the moving sheet), without holding
    // any extra snapshots or building an unbounded backlog after input stops.
    private class Pending(
        val direction: ReaderNavigationDirection,
        val start: ReaderPageTurnStart? = null,
        var releasedAt: Long? = null,
    ) {
        val isSwipe get() = start != null || releasedAt != null
        var x = start?.x ?: 0f
        var y = start?.y ?: 0f
        var speed = 0f
        var chapterWindowMs: Long? = null

        // Only released swipes that waited for a chapter restore can expire.
        fun expired(now: Long): Boolean {
            val window = chapterWindowMs ?: return false
            val up = releasedAt ?: return false
            return now - up >= window
        }
    }

    private val pending = ArrayDeque<Pending>(maxPendingTurns)
    private val queued get() = pending.firstOrNull()
    private val heldDrag get() = pending.lastOrNull()?.takeIf { it.start != null && it.releasedAt == null }
    private var resuming: Pending? = null
    private val resumeTurn = Runnable { resumePending(waitForPaint = true) }

    private fun resumePending(waitForPaint: Boolean) {
        val now = SystemClock.uptimeMillis()
        while (queued?.expired(now) == true) pending.removeFirst()
        val next = pending.removeFirstOrNull() ?: return
        if (active == null && !coveringChapter && isAttachedToWindow && hasWindowFocus() && canAnimate &&
            reader.acceptsReaderUpdates && !reader.isNativeSelectionActive()
        ) {
            waitingForSettledFrame = waitForPaint
            continueTurn(next)
        }
        if (active == null) pending.clear()
    }

    private fun scheduleNext(turn: Turn) {
        val next = queued ?: return
        if (Build.VERSION.SDK_INT >= 29 && isHardwareAccelerated &&
            turn.target == ReaderTurnCommit.Preview && turn.renderer != null
        ) {
            // The live document already painted this page behind the sheet.
            // PixelCopy only needs the first frame without the outgoing sheet.
            viewTreeObserver.registerFrameCommitCallback {
                if (queued === next) resumePending(waitForPaint = false)
            }
        } else postOnAnimation(resumeTurn)
    }

    private fun continueTurn(next: Pending) {
        // Navigate from the page that landed, including a return to the origin.
        resuming = next
        try {
            navigateAgain(next.direction)
        } finally {
            resuming = null
        }
    }

    val repeatDirection get() = active?.settleDirection ?: queued?.direction ?: coverDirection

    fun handingOffFrom(token: Any?): Boolean = cover?.let { it.origin == token } == true

    fun ownsDrag(start: ReaderPageTurnStart): Boolean =
        heldDrag?.start === start || active?.start === start

    fun queueDrag(direction: ReaderNavigationDirection, start: ReaderPageTurnStart): Boolean {
        // Curl normally queues on UP. At a chapter edge the primary document
        // can change before UP, so keep the live finger just as Card does.
        if (style != ReaderPageTurnAnimation.Card && active?.target != ReaderTurnCommit.Chapter && !coveringChapter) {
            return false
        }
        if (direction != repeatDirection ||
            pending.size >= maxPendingTurns || (queued != null && queued?.direction != direction)
        ) return false
        pending.addLast(Pending(direction, start = start))
        return true
    }

    fun repeatSwipe(direction: ReaderNavigationDirection, speed: Float, timeMs: Long) {
        if (speed <= style.flickSpeedDp * resources.displayMetrics.density) return
        val next = Pending(direction, releasedAt = timeMs)
        if (!busy) continueTurn(next)
        else if (direction == repeatDirection && pending.size < maxPendingTurns) {
            if (queued?.direction != direction) pending.clear()
            pending.addLast(next)
        }
    }

    private val lowRam = context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
    private var previewChapter: ((ReaderNavigationDirection) -> ReaderChapterPreview?)? = null
    private class ChapterCover(
        val origin: Any?,
        val face: ReaderChapterPreview,
        val direction: ReaderNavigationDirection,
        val expectedEpoch: Int,
        val swipeWindowMs: Long,
    )
    private var cover by mutableStateOf<ChapterCover?>(null)
    private val coverTimeout = Runnable {
        pending.clear()
        dismissCover()
    }
    val coverDirection get() = cover?.direction
    val coveringChapter get() = coverDirection != null
    val busy: Boolean get() = active != null || coveringChapter || queued != null
    val drawingTurn: Boolean get() = active?.renderer != null
    val canAnimate: Boolean get() = style != ReaderPageTurnAnimation.Off &&
        isHardwareAccelerated && width > 0 && height > 0 && ValueAnimator.areAnimatorsEnabled()

    fun bind(
        settings: ReaderSettings,
        background: Int,
        chapterIndex: Int,
        restoreToken: String,
        restoreEpoch: Int,
        restoring: Boolean,
        snapshotKey: Any,
        preview: (ReaderNavigationDirection) -> ReaderChapterPreview?,
    ) {
        val animation = if (settings.supportsPageTurnAnimation) settings.pageTurnAnimation else ReaderPageTurnAnimation.Off
        val turn = active
        val currentCover = cover
        if (busy) {
            if (style != animation || paper != background || vertical != settings.verticalWriting ||
                (settings.disablePageSwipes && (turn?.start != null || pending.any { it.isSwipe }))
            ) {
                abort()
            } else if (currentCover != null) {
                if (chapterIndex == currentCover.face.chapter.index) {
                    if (restoreEpoch != currentCover.expectedEpoch) abort()
                    else if (!restoring && reader.tag == restoreToken) dismissCover(restored = true)
                } else if (restoreToken != currentCover.origin) abort()
            } else if (restoring || restoreToken != (turn?.token ?: reader.tag)) abort()
        }
        this.chapterIndex = chapterIndex
        this.restoreEpoch = restoreEpoch
        showProgress = settings.alwaysShowProgress && (settings.showProgress || settings.showChapterProgress)
        style = animation
        paper = background
        vertical = settings.verticalWriting
        previewChapter = preview
        snapshots.bind(snapshotKey.takeIf {
            !restoring && animation != ReaderPageTurnAnimation.Off && !lowRam && Color.alpha(paper) == 255
        })
        if (animation == ReaderPageTurnAnimation.Off) snapshots.clear()
    }

    fun onPreviewRendererGone(preview: ReaderChapterPreview) {
        if (active?.chapter === preview || cover?.face === preview) abort()
    }

    private fun showCover(turn: Turn, face: ReaderChapterPreview) {
        val limit = if (style == ReaderPageTurnAnimation.Curl) ReaderCurlTiming.settleLimitMs else cardSettleMs
        cover = ChapterCover(reader.tag, face, turn.direction, restoreEpoch + 1, turn.scaledDuration(limit))
        postDelayed(coverTimeout, 5_000L)
        invalidate()
    }

    private fun dismissCover(restored: Boolean = false) {
        val current = cover ?: return
        removeCallbacks(coverTimeout)
        cover = null
        current.face.close(restored)
        if (restored && queued != null) {
            pending.forEach { it.chapterWindowMs = current.swipeWindowMs }
            postOnAnimation(resumeTurn)
        }
        invalidate()
    }

    private inner class Turn(
        val direction: ReaderNavigationDirection,
        var start: ReaderPageTurnStart?,
        val commit: (ReaderTurnCommit) -> Boolean,
    ) {
        val token = reader.tag
        val forward = direction == ReaderNavigationDirection.Forward
        val sign = readerPageTurnSign(vertical, forward)
        val inset = pageTop
        val pageHeight = sheet.windowBounds.height().toFloat()
        val curl = ReaderCurlGeometry(width.toFloat(), pageHeight, vertical, start?.y?.plus(inset) ?: pageHeight)
        var released = CompletableDeferred<Boolean>()
        var animator: ValueAnimator? = null
        var gripOffset: Float? = null
        lateinit var job: Job
        var preparation: Job? = null
        var target: ReaderTurnCommit? = ReaderTurnCommit.Direct
        var snapshot: Bitmap? = null
        var chapter: ReaderChapterPreview? = null
        var renderer: ReaderPageTurnRenderer? = null
        var accepted = false
        // A returning sheet moves opposite to the original navigation request.
        // A rejected gesture without a visible sheet has nothing to follow.
        val settleDirection: ReaderNavigationDirection?
            get() = when {
                !released.isCompleted -> null
                accepted -> direction
                renderer == null -> null
                forward -> ReaderNavigationDirection.Backward
                else -> ReaderNavigationDirection.Forward
            }
        var repeatedFlick = false
        var canContinue = false
        val primaryCommit = CompletableDeferred<Boolean>()
        var pendingPreview = false
        var fingerX = start?.x ?: 0f
        var fingerY = start?.y?.plus(inset) ?: 0f
        var pickupFraction = if (style == ReaderPageTurnAnimation.Curl) 0f else 1f
        var speed = 0f
        var cardOffset = if (forward) 0f else 1f
        private val durationScale = if (Build.VERSION.SDK_INT >= 33) {
            ValueAnimator.getDurationScale()
        } else {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }
        var releasePose: ReaderCurlPose? = null
            private set
        var settleDurationMs = 0L
            private set
        private var previewDeadline = Long.MAX_VALUE
        val previewExpired get() = SystemClock.uptimeMillis() >= previewDeadline
        val skipPreview = Runnable { preparation?.cancel() }

        fun scaledDuration(ms: Long) = (ms * durationScale).roundToLong()

        fun release(accept: Boolean, timeMs: Long) {
            releasePose = if (style == ReaderPageTurnAnimation.Curl) curl.pose() else null
            settleDurationMs = releasePose?.let { pose ->
                val density = resources.displayMetrics.density
                val remaining = abs((if (accept == forward) 1f else 0f) - pose.progress)
                ReaderCurlTiming.durationMillis(width / density, remaining, speed / density)
            } ?: cardSettleMs
            // A held drag has no release deadline. Once a face is visible, let
            // it settle normally, even if the UP arrived in a late event batch.
            if (accept && renderer == null) {
                previewDeadline = timeMs + scaledDuration(settleDurationMs)
                postDelayed(skipPreview, (previewDeadline - SystemClock.uptimeMillis()).coerceAtLeast(0L))
            }
            accepted = accept
            released.complete(accept)
        }

        // Time pickup from the MOVE that claimed the gesture, even if UP arrives
        // before the preview. Only request frames when there is a page to draw.
        val dragFrame = object : Runnable {
            override fun run() {
                if (renderer == null || released.isCompleted) return
                followFinger(SystemClock.uptimeMillis())
                drawFrame()
                if (pickupFraction < 1f) postOnAnimation(this)
            }
        }

        fun followFinger(nowMs: Long) {
            val down = start ?: return
            val offset = gripOffset
            if (offset != null) {
                val dx = (fingerX - down.x) * readerPageTurnSign(vertical, true)
                cardOffset = (offset + dx / width).coerceIn(0f, 1f)
            } else if (style == ReaderPageTurnAnimation.Curl) {
                // A batched UP can be older than the most recently presented frame.
                pickupFraction = max(pickupFraction, down.pickupFraction(nowMs, durationScale))
                // Taking back an accepted landing picks up the sheet in reverse.
                curl.follow(fingerX, fingerY, forward != accepted, pickupFraction)
            } else {
                val progress = ((fingerX - down.x) * sign / width).coerceIn(0f, 1f)
                cardOffset = if (forward) progress else 1f - progress
            }
        }

        fun drawFrame() {
            val current = renderer ?: return
            current.update(cardOffset)
            sheet.drawFrame(current)
        }

        fun revert() {
            if (!pendingPreview) return
            pendingPreview = false
            if (token == reader.tag && reader.acceptsReaderUpdates) {
                reader.evaluateJavascript(ReaderPaginationScripts.cancelTurn, null)
            }
        }
    }

    fun begin(
        direction: ReaderNavigationDirection,
        start: ReaderPageTurnStart?,
        clearOverlays: Boolean,
        commit: (ReaderTurnCommit) -> Boolean,
    ): Boolean {
        if (start == null && active?.let { it.released.isCompleted && it.accepted } == true) {
            if (heldDrag != null) return false
            pending.clear()
            pending.addLast(Pending(direction))
            return true
        }
        val next = resuming
        if ((busy && next == null) || reader.isNativeSelectionActive() || !reader.acceptsReaderUpdates) return false
        if (!canAnimate) return commit(ReaderTurnCommit.Direct)
        val scope = findViewTreeLifecycleOwner()?.lifecycleScope ?: return commit(ReaderTurnCommit.Direct)
        if (sheet.windowBounds.isEmpty) return commit(ReaderTurnCommit.Direct)
        val turn = Turn(direction, start ?: next?.start, commit)
        turn.repeatedFlick = next?.releasedAt != null
        active = turn
        turn.job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                if (next?.start != null) {
                    turn.fingerX = next.x
                    turn.fingerY = next.y + turn.inset
                    next.releasedAt?.let { up ->
                        turn.followFinger(up)
                        turn.speed = next.speed
                        turn.release(true, up)
                    }
                } else if (start == null) {
                    if (style == ReaderPageTurnAnimation.Curl) turn.curl.follow(turn.fingerX, turn.fingerY, turn.forward, 0f)
                    // A flick can finish before JS reports the chapter limit.
                    val chapterRelease = next?.takeIf { it.chapterWindowMs != null }?.releasedAt
                    turn.release(true, chapterRelease ?: SystemClock.uptimeMillis())
                }
                play(turn, clearOverlays)
            } finally {
                removeCallbacks(turn.dragFrame)
                turn.revert()
                sheet.clear()
                turn.chapter?.close()
                active = null
                if (!turn.canContinue) pending.clear()
                else if (!coveringChapter) scheduleNext(turn)
                invalidate()
                snapshots.schedule()
            }
        }
        if (turn.job.start()) return true
        active = null
        return false
    }

    fun takeOver(direction: ReaderNavigationDirection, grip: ReaderPageTurnStart, downY: Float = grip.y): Boolean {
        val turn = active ?: return false
        val animator = turn.animator ?: return false
        if (direction == turn.settleDirection) return false
        pending.clear()
        if (style == ReaderPageTurnAnimation.Curl) {
            turn.curl.regrip(downY + turn.inset)
            turn.pickupFraction = 0f
        } else turn.gripOffset = turn.cardOffset
        turn.start = grip
        turn.repeatedFlick = false
        turn.fingerX = grip.x
        turn.fingerY = grip.y + turn.inset
        // Install the next release first. cancel() resumes the settle coroutine
        // synchronously, and must not let it commit the old destination.
        turn.released = CompletableDeferred()
        animator.cancel()
        // A held finger may never send another MOVE.
        if (turn.pickupFraction < 1f) postOnAnimation(turn.dragFrame)
        return true
    }

    fun drag(x: Float, y: Float) {
        heldDrag?.let {
            it.x = x
            it.y = y
            return
        }
        val turn = active ?: return
        if (turn.start == null || turn.released.isCompleted) return
        if (turn.fingerX == x && turn.fingerY == y + turn.inset) return
        turn.fingerX = x
        turn.fingerY = y + turn.inset
        if (turn.pickupFraction == 1f) turn.dragFrame.run()
    }

    fun releaseDrag(velocityX: Float, timeMs: Long, cancelled: Boolean) {
        heldDrag?.let { next ->
            val sign = readerPageTurnSign(vertical, next.direction == ReaderNavigationDirection.Forward)
            val speed = velocityX * sign
            val completes = !cancelled && style.completesTurn(
                requireNotNull(next.start).x, next.x, width.toFloat(), sign, speed / resources.displayMetrics.density,
            )
            if (completes) {
                next.speed = speed
                next.releasedAt = timeMs
            } else pending.removeLast()
            return
        }
        val turn = active ?: return
        val start = turn.start ?: return
        if (turn.released.isCompleted) return
        removeCallbacks(turn.dragFrame)
        // The first settle frame submits this pose, including for an early flick.
        if (turn.pickupFraction < 1f || turn.renderer == null) turn.followFinger(timeMs)
        turn.speed = velocityX * turn.sign
        // A new release decides whether to reverse the previous landing.
        // A cancelled re-grab restores that landing.
        val returning = turn.accepted
        val multiplier = if (returning) -1f else 1f
        val completes = !cancelled && style.completesTurn(
            start.x, turn.fingerX, width.toFloat(), turn.sign * multiplier,
            turn.speed * multiplier / resources.displayMetrics.density,
        )
        val accept = if (returning) !completes else completes
        if (!accept && !turn.pendingPreview && turn.renderer == null) {
            // The primary document never moved. A late chapter load must not
            // keep input locked after the user has abandoned the turn.
            abort()
        } else {
            turn.release(accept, timeMs)
        }
    }

    // Capture the turn here. A late JS reply cannot complete a newer preview.
    fun previewCommitCallback(): (Boolean) -> Unit {
        val result = active?.primaryCommit
        return { advanced -> result?.complete(advanced) }
    }

    val canPrepareSnapshot: Boolean
        get() = canAnimate && !busy && !waitingForSettledFrame && reader.acceptsReaderUpdates &&
            !reader.isNativeSelectionActive() && !reader.chromeBackdropReady

    fun abort() {
        snapshots.clear()
        pending.clear()
        removeCallbacks(resumeTurn)
        active?.job?.cancel()
        dismissCover()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> snapshots.touch(true)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> snapshots.touch(false)
        }
        return super.dispatchTouchEvent(event)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        sheet.host = this
        context.applicationContext.registerComponentCallbacks(snapshots)
        snapshots.schedule()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) snapshots.touch(false)
        else {
            pending.clear()
            if (!coveringChapter) abort()
        }
    }

    override fun onDetachedFromWindow() {
        if (sheet.host === this) sheet.host = null
        context.applicationContext.unregisterComponentCallbacks(snapshots)
        abort()
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        abort()
        snapshots.schedule()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val turn = active
        val chapter = cover?.face ?: turn?.chapter?.takeIf {
            turn.renderer != null && turn.target == ReaderTurnCommit.Chapter
        }
        if (chapter != null) {
            drawChild(canvas, chapter.view, drawingTime)
        } else {
            // Keep the on-demand preview hidden until its first frame is ready.
            if (childCount == 1) super.dispatchDraw(canvas)
            else if (reader.isVisible) drawChild(canvas, reader, drawingTime)
            waitingForSettledFrame = false
        }
    }

    private suspend fun play(turn: Turn, clearOverlays: Boolean) {
        val destination = awaitDestination(turn, clearOverlays)
        val target = turn.target ?: return
        // An outstanding JS request may already have moved the viewport.
        // Once confirmed, commit that exact preview instead of navigating again.
        if (target == ReaderTurnCommit.Direct) turn.revert()
        val animated = destination != null && (!turn.released.isCompleted || turn.released.await())
        if (animated) {
            turn.renderer = ReaderPageTurnRenderer(
                style, turn.forward, paper, turn.snapshot!!, turn.curl, sheet.layer, resources.displayMetrics.density,
            )
            invalidate()
            turn.dragFrame.run()
        }
        // A translated Card would otherwise replay Chromium's draw every frame.
        // Curl already records the incoming sheet for its shader.
        val layer = destination?.takeIf {
            animated && style == ReaderPageTurnAnimation.Card && !lowRam &&
                it.layerType == View.LAYER_TYPE_NONE &&
                it.width.toLong() * it.height <= readerSnapshotMaxPixels
        }
        layer?.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        try {
            do {
                val release = turn.released
                val accept = release.await()
                if (turn.renderer != null) settle(turn, accept)
            } while (turn.released !== release)
        } finally {
            layer?.setLayerType(View.LAYER_TYPE_NONE, null)
        }
        if (turn.accepted && current(turn)) {
            if (destination == null) waitingForSettledFrame = true
            if (turn.commit(target)) {
                turn.pendingPreview = false
                turn.canContinue = when (target) {
                    ReaderTurnCommit.Preview -> withTimeoutOrNull(1_000L) { turn.primaryCommit.await() } == true
                    ReaderTurnCommit.Chapter -> destination != null
                    ReaderTurnCommit.Direct -> false
                }
                if (target == ReaderTurnCommit.Chapter && destination != null) {
                    showCover(turn, requireNotNull(turn.chapter))
                    turn.chapter = null
                }
            }
            return
        }
        if (turn.pendingPreview) {
            turn.revert()
            withTimeoutOrNull(300L) { reader.awaitTurnPaint() } ?: return
        }
        // A chapter preview never moved the primary. An in-document preview
        // must paint the original page again before the next snapshot.
        turn.canContinue = !turn.accepted && turn.renderer != null && current(turn)
    }

    private fun current(turn: Turn): Boolean = active === turn && turn.token == reader.tag &&
        reader.acceptsReaderUpdates && !reader.isNativeSelectionActive()

    private suspend fun awaitDestination(turn: Turn, clearOverlays: Boolean): WebView? {
        var ready: WebView? = null
        try {
            // Cancelling only this child skips the animation. Cancelling the
            // parent (document replacement, detach) also stops navigation.
            coroutineScope {
                turn.preparation = launch(start = CoroutineStart.UNDISPATCHED) {
                    ready = withTimeoutOrNull(1_500L) { prepareFace(turn, clearOverlays) }
                }
            }
        } finally {
            turn.preparation = null
            removeCallbacks(turn.skipPreview)
        }
        // A busy main thread can deliver the paint callback before the timer.
        return if (turn.previewExpired) null else ready
    }

    private suspend fun prepareFace(turn: Turn, clearOverlays: Boolean): WebView? {
        turn.target = prepareTarget(turn, clearOverlays)
        return when (turn.target) {
            ReaderTurnCommit.Preview -> reader.also { it.awaitTurnPaint() }
            ReaderTurnCommit.Chapter -> {
                val chapter = requireNotNull(turn.chapter)
                if (!chapter.ready.await()) return null
                chapter.view
            }
            else -> return null
        }
    }

    private suspend fun prepareTarget(turn: Turn, clearOverlays: Boolean): ReaderTurnCommit? {
        // PixelCopy includes the entire window. Drop the ordinary controls
        // before the clean frame so their Material exit cannot freeze on paper.
        if (clearOverlays) sheet.hideBottomChrome = true
        val wait = clearOverlays || waitingForSettledFrame
        if (wait) {
            // Let Compose remove the chrome and Chromium remove lookup overlays
            // before PixelCopy reads the last submitted window buffer.
            nextFrame()
            reader.awaitTurnPaint()
            nextFrame()
            nextFrame()
        }
        if (!current(turn)) return null
        val snapshot = snapshots.capture(!wait) ?: return ReaderTurnCommit.Direct
        turn.snapshot = snapshot
        if (turn.released.isCompleted && !turn.released.await()) return null
        if (!current(turn)) return null
        sheet.freeze(snapshot)
        turn.pendingPreview = true
        val result = suspendCancellableCoroutine { continuation ->
            reader.evaluateJavascript(ReaderPaginationScripts.previewTurn(turn.direction, showProgress)) {
                continuation.resume(it?.trim('"'))
            }
        }
        val label = if (result?.startsWith("[") == true) runCatching {
            val values = JSONArray(result)
            val page = values.getInt(0)
            val progress = values.getDouble(1)
            require(page >= 0 && progress in 0.0..1.0)
            ReaderTurnPosition(ReaderChapterPosition(chapterIndex, progress), page)
        }.getOrNull() else null
        turn.pendingPreview = result == "preview" || result?.startsWith("[") == true
        if (!current(turn)) return null
        return when {
            turn.pendingPreview -> {
                sheet.position = label
                ReaderTurnCommit.Preview
            }
            result == "limit" -> {
                if (turn.released.isCompleted && !turn.released.await()) return null
                val face = previewChapter?.invoke(turn.direction) ?: return null
                turn.chapter = face
                if (showProgress) sheet.position = ReaderTurnPosition(face.chapter)
                ReaderTurnCommit.Chapter
            }
            else -> null
        }
    }

    private suspend fun settle(turn: Turn, accept: Boolean) {
        val curlStart = turn.releasePose
        val from = curlStart?.progress ?: turn.cardOffset
        val end = if (accept == turn.forward) 1f else 0f
        val remaining = abs(end - from)
        if (!canAnimate || remaining == 0f) return
        suspendCancellableCoroutine { continuation ->
            val animator = ValueAnimator.ofFloat(0f, 1f)
            turn.animator = animator
            val duration = if (curlStart != null && turn.repeatedFlick) {
                turn.settleDurationMs.coerceAtMost(ReaderCurlTiming.lastFlickMs)
            } else turn.settleDurationMs
            animator.duration = duration
            animator.interpolator = LinearInterpolator()
            val easing = if (curlStart == null) {
                val velocity = if (accept) turn.speed else -turn.speed
                val initialVelocity = (velocity / max(1f, remaining * width)).coerceIn(0f, 25f)
                android.animation.TimeInterpolator { fraction ->
                    // Critically damped spring with the signed release speed.
                    val t = fraction * .5f
                    (1f - (1f + (18f - initialVelocity) * t) * exp(-18f * t)).coerceIn(0f, 1f)
                }
            } else LinearInterpolator()
            // Keep the current pose when a further flick arrives. Compress
            // only the remaining time, without jumping to the last frame.
            var fasterFrom = -1f
            var rate = 1f
            var handoff = -1f
            animator.addUpdateListener {
                val elapsed = it.animatedFraction
                val next = queued
                if (next != null && fasterFrom < 0f && elapsed < 1f) {
                    fasterFrom = elapsed
                    val limit = when {
                        // Compressing the spring's long tail would put nearly
                        // all the remaining travel into one frame. Instead finish
                        // from its current position at a steady speed.
                        curlStart == null && next.start != null -> {
                            handoff = easing.getInterpolation(elapsed)
                            max(16L, (remaining * (1f - handoff) * 40f).roundToLong())
                        }
                        curlStart != null && next.isSwipe -> ReaderCurlTiming.catchUpMs
                        else -> 100L
                    }
                    rate = max(1f, (1f - elapsed) * duration / limit)
                }
                val fraction = if (fasterFrom < 0f) elapsed else {
                    (fasterFrom + (elapsed - fasterFrom) * rate).coerceAtMost(1f)
                }
                val f = if (handoff < 0f) easing.getInterpolation(fraction) else {
                    lerp(handoff, 1f, (fraction - fasterFrom) / (1f - fasterFrom))
                }
                if (curlStart != null) {
                    turn.curl.settle(curlStart, end, accept, f)
                } else {
                    // The spring approaches its endpoint asymptotically. Land
                    // exactly on the last frame so the WebView can return in place.
                    turn.cardOffset = if (fraction >= 1f) end else from + (end - from) * f
                }
                turn.drawFrame()
                if (fraction >= 1f && elapsed < 1f) it.cancel()
            }
            animator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    turn.animator = null
                    if (continuation.isActive) continuation.resume(Unit)
                }
            })
            continuation.invokeOnCancellation { animator.cancel() }
            animator.start()
        }
    }

    private suspend fun nextFrame() = suspendCancellableCoroutine { continuation ->
        postOnAnimation { continuation.resume(Unit) }
    }
}

internal suspend fun WebView.awaitTurnPaint() = suspendCancellableCoroutine { continuation ->
    postVisualStateCallback(0L, object : WebView.VisualStateCallback() {
        override fun onComplete(requestId: Long) = continuation.resume(Unit)
    })
    postInvalidateOnAnimation()
}
