package moe.antimony.hoshi.features.reader

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

internal data class ReaderPageTurnStart(val x: Float, val y: Float, val claimedAtMs: Long) {
    fun pickupFraction(nowMs: Long, durationScale: Float): Float {
        if (durationScale <= 0f) return 1f
        return ((nowMs - claimedAtMs) / (250f * durationScale)).coerceIn(0f, 1f)
    }
}

/** The sign of a committed drag in screen coordinates, independent of the UI locale. */
internal fun readerPageTurnSign(vertical: Boolean, forward: Boolean): Float =
    if (vertical == forward) 1f else -1f

// UP may reuse the last MOVE's velocity. Allow a frame for delivery, then
// smoothly forget the stale sample over the remainder of the 100 ms window.
internal fun readerReleaseVelocity(velocity: Float, ageMs: Long): Float {
    val t = ((ageMs - 16L) / 84f).coerceIn(0f, 1f)
    return velocity * (1f - t * t * (3f - 2f * t))
}

private const val curlFlickSpeed = 300f
internal val ReaderPageTurnAnimation.flickSpeedDp get() = if (this == ReaderPageTurnAnimation.Card) 400f else curlFlickSpeed

/** Speed is positive toward the requested page, including on a reversed drag. */
internal fun ReaderPageTurnAnimation.completesTurn(
    startX: Float, x: Float, width: Float, sign: Float, speedDp: Float,
): Boolean {
    if (this == ReaderPageTurnAnimation.Card) {
        return speedDp > flickSpeedDp || (speedDp > -flickSpeedDp && (x - startX) * sign > width / 3)
    }
    if (abs(speedDp) > curlFlickSpeed) return speedDp > 0f
    // UIKit includes the exact midpoint in the left half in both writing modes.
    return (x > width / 2) == (sign > 0f)
}

internal object ReaderCurlTiming {
    const val settleLimitMs = 200L
    const val lastFlickMs = 100L
    const val catchUpMs = 50L

    // Hoshi iOS retimes pageCurl at release. Keep shorter UIKit travel times
    // when a fast drag has already brought the sheet close to its landing.
    fun durationMillis(widthDp: Float, remaining: Float, speedDp: Float): Long {
        val speed = abs(speedDp)
        if (speed <= curlFlickSpeed) return settleLimitMs
        val travel = 2000f * widthDp * remaining / speed.coerceIn(2048f, 4096f)
        return travel.roundToLong().coerceAtMost(settleLimitMs)
    }
}

// Measured on UIKit pageCurl. The cylinder and its angle use separate clocks.
private val rollEasing = CubicBezierEasing(.44f, 0f, .56f, 1f)
private val outgoingTilt = CubicBezierEasing(0f, 0f, .44f, 1f)
private val incomingTilt = CubicBezierEasing(.56f, 0f, 1f, 1f)
private val releaseTilt = CubicBezierEasing(.25f, .1f, .25f, 1f)

internal data class ReaderCurlPose(val progress: Float, val angle: Float, val radius: Float, val reflectionShift: Float)

// In the Apple Books reference frames the crease reaches about 42.5° from
// vertical, then moves parallel to itself as the corner keeps travelling.
private val maxFoldTilt = Math.toRadians(42.5)
private val maxFoldSlope = tan(maxFoldTilt).toFloat()
private val maxFoldCosine = cos(maxFoldTilt).toFloat()

/**
 * The same sheet moves out on a forward turn and back in on a backward turn.
 * Offset 0 is flat, 1 is two widths away on the other side of the spine.
 * The grip is on the free edge at the original touch height, in screen pixels.
 */
internal class ReaderCurlGeometry(val width: Float, val height: Float, val vertical: Boolean, private var gripY: Float) {
    private val minimumRun = .2f * width
    private var pickupFrom: ReaderCurlPose? = null
    var nx = 0f
        private set
    var ny = 0f
        private set
    var axis = 0f
        private set
    var radius = 0f
        private set
    var reflectionShift = 0f
        private set

    // Project the page rectangle onto the cylinder normal. A complete turn
    // takes the axis from the nearest corner to one radius past the far one.
    private val origin get() = max(0f, nx * width) + max(0f, ny * height)
    private val span get() = abs(nx) * width + abs(ny) * height + radius
    private val progress get() = ((origin - axis) / span).coerceIn(0f, 1f)
    private val initialAngle = Math.toRadians(if (vertical) 10.0 else -10.0).toFloat()
    private val initialRadius = width * .04065f

    // Keep the sheet continuous at interception, then use the new touch's
    // height for the same absolute edge tracking as a fresh drag.
    fun regrip(y: Float) {
        pickupFrom = pose()
        gripY = y
    }

    fun follow(x: Float, y: Float, forward: Boolean, fraction: Float) {
        val from = pickupFrom
        val start = from?.progress ?: if (forward) 0f else 1f
        val angle = from?.angle ?: initialAngle
        val rollRadius = from?.radius ?: initialRadius
        val shift = from?.reflectionShift ?: flatShift(initialRadius)
        if (fraction <= 0f) {
            project(start, angle, rollRadius, shift)
            return
        }
        val dy = y - gripY
        update(offsetAt(x, dy), dy)
        if (fraction >= 1f) return
        val roll = rollEasing.transform(fraction)
        val tilt = if (forward) outgoingTilt else incomingTilt
        project(
            lerp(start, progress, roll),
            lerp(angle, asin(ny), tilt.transform(fraction)),
            lerp(rollRadius, radius, roll),
            lerp(shift, reflectionShift, roll),
        )
    }

    fun pose() = ReaderCurlPose(progress, asin(ny), radius, reflectionShift)

    fun settle(from: ReaderCurlPose, end: Float, completed: Boolean, fraction: Float) {
        val roll = rollEasing.transform(fraction)
        val targetRadius = if (completed) width * .30488f else initialRadius
        project(
            lerp(from.progress, end, roll),
            lerp(from.angle, if (completed) 0f else initialAngle, releaseTilt.transform(fraction)),
            lerp(from.radius, targetRadius, roll),
            lerp(from.reflectionShift, flatShift(targetRadius), roll),
        )
    }

    private fun flatShift(radius: Float) = (PI.toFloat() - 2f) * radius

    private fun project(progress: Float, angle: Float, rollRadius: Float, shift: Float) {
        nx = if (vertical) -cos(angle) else cos(angle)
        ny = sin(angle)
        radius = rollRadius
        axis = origin - progress * span
        reflectionShift = shift
    }

    fun offsetAt(x: Float, lift: Float): Float {
        val fingerTravel = if (vertical) x else width - x
        // While held, UIKit leaves a small visible roll at the outside edge.
        // Count the corner already exposed by tilt. Settling can still reach zero.
        val cornerDistance = if (lift >= 0f) gripY else height - gripY
        val minimumTravel = max(0f, .067f * width - cornerDistance * abs(lift) / minimumRun)
        val travel = fingerTravel.coerceIn(minimumTravel, width)
        if (abs(lift) <= maxFoldSlope * max(minimumRun, travel)) return travel / (2f * width)

        // Rotate the pull onto the limiting direction without shortening it.
        // Within the minimum run the vertical component is fixed instead.
        // The resulting offset and clamped lift also anchor the release animation.
        val length = hypot(travel, lift)
        val projected = length * maxFoldCosine
        val alongPage = if (projected >= minimumRun) {
            projected
        } else {
            val rise = minimumRun * maxFoldSlope
            sqrt(max(0f, length * length - rise * rise))
        }
        return min(alongPage, width) / (2f * width)
    }

    fun update(offset: Float, requestedLift: Float) {
        val travel = 2f * width * offset.coerceIn(0f, 1f)
        val remaining = 2f * width - travel
        // Measured from UIKit pageCurl on Mac Catalyst. Inside the first fifth
        // of the page, only the slope's denominator stops shrinking. This also
        // keeps a tilted sheet continuous when the finger crosses the edge.
        val run = max(minimumRun, travel)
        val limit = maxFoldSlope * min(run, remaining)
        val lift = requestedLift.coerceIn(-limit, limit)
        val norm = hypot(run, lift)
        nx = (if (vertical) -run else run) / norm
        ny = -lift / norm

        val length = if (travel >= minimumRun) norm else hypot(travel, lift)
        val grip = nx * (if (vertical) 0f else width) + ny * gripY
        val spine = nx * (if (vertical) width else 0f) + max(0f, ny * height)
        // Fit the free roll to the measured crest. At the binding it first
        // tightens, then pivots with a small radius until the sheet unrolls.
        val free = minOf(length, .075f * width + .52f * length, .27f * width + .12f * length)
        val bound = (2f * (grip - spine) - length) / PI.toFloat()
        val pivot = min(.088f * width, remaining / PI.toFloat())
        radius = min(free, max(bound, pivot))
        val inset = gripInset(length)
        axis = max(grip - inset, spine)
        reflectionShift = 2f * (inset - radius) - length
    }

    private fun gripInset(length: Float): Float {
        // Past half a revolution the grip lies on the flat back.
        if (length >= PI * radius) return (length + PI.toFloat() * radius) * .5f

        // On the cylinder its displacement is arc length minus projection.
        // Solve angle - sin(angle) = length / radius, once per frame.
        val pull = length.toDouble() / radius
        var angle = (PI + pull) * .5
        repeat(3) { angle -= (angle - sin(angle) - pull) / (1.0 - cos(angle)) }
        return (radius * angle).toFloat()
    }
}
