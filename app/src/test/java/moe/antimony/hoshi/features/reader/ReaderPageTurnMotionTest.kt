package moe.antimony.hoshi.features.reader

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.hypot
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPageTurnMotionTest {
    @Test
    fun takingOverStartsAtTheRenderedPoseAndPicksUpTheNewGrip() {
        for (vertical in listOf(true, false)) for (forward in listOf(true, false)) {
            val curl = ReaderCurlGeometry(1080f, 2400f, vertical, 950f)
            curl.follow(520f, 1310f, forward, .7f)
            curl.settle(curl.pose(), if (forward) 1f else 0f, true, .42f)
            val captured = curl.pose()
            val axis = curl.axis
            curl.regrip(1600f)
            curl.follow(490f, 1580f, !forward, 0f)
            assertEquals(axis, curl.axis, .001f)
            assertEquals(captured.radius, curl.radius, 0f)
            assertEquals(captured.reflectionShift, curl.reflectionShift, 0f)

            val fresh = ReaderCurlGeometry(1080f, 2400f, vertical, 1600f)
            fresh.follow(570f, 1675f, !forward, 1f)
            curl.follow(570f, 1675f, !forward, .5f)
            assertEquals((captured.progress + fresh.pose().progress) / 2, curl.pose().progress, .0001f)
            assertEquals((captured.radius + fresh.radius) / 2, curl.radius, .001f)

            for ((x, y) in listOf(570f to 1675f, 480f to 1460f, 570f to 1675f)) {
                fresh.follow(x, y, !forward, 1f)
                curl.follow(x, y, !forward, 1f)
                assertEquals(fresh.pose(), curl.pose())
                assertEquals(fresh.axis, curl.axis, 0f)
            }
        }
    }

    @Test
    fun animationIsAppearanceOnlyAndKeepsTheUserChoiceWhileSuppressed() {
        val defaults = Json.decodeFromString<ReaderSettings>("{}")
        assertEquals(ReaderPageTurnAnimation.Curl, defaults.pageTurnAnimation)
        val settings = defaults.copy(pageTurnAnimation = ReaderPageTurnAnimation.Card)
        assertEquals(settings, Json.decodeFromString<ReaderSettings>(Json.encodeToString(settings)))
        assertEquals(defaults.readerContentReloadKey(), settings.readerContentReloadKey())
        assertEquals(settings.readerContentReloadKey(), settings.copy(disablePageSwipes = true).readerContentReloadKey())
        assertTrue(settings.supportsPageTurnAnimation)
        assertTrue(settings.copy(pageTurnAnimation = ReaderPageTurnAnimation.Off).supportsPageTurnAnimation)
        for (suppressed in listOf(
            settings.copy(paragraphMode = true),
            settings.copy(viewMode = ReaderViewMode.Continuous),
            settings.copy(eInkMode = true),
        )) {
            assertFalse(suppressed.supportsPageTurnAnimation)
            assertEquals(ReaderPageTurnAnimation.Card, suppressed.pageTurnAnimation)
        }
    }

    @Test
    fun aSlowCurlLandsByScreenHalfAndAFlickUsesTheReleaseDirection() {
        for (sign in listOf(-1f, 1f)) {
            fun turn(start: Float, end: Float, speed: Float = 0f) =
                ReaderPageTurnAnimation.Curl.completesTurn(
                    600f + sign * start, 600f + sign * end, 1200f, sign, speed,
                )
            assertFalse(turn(-500f, -1f))
            assertEquals(sign < 0f, turn(-500f, 0f))
            assertEquals(sign < 0f, turn(-500f, 0f, 300f))
            assertTrue(turn(-50f, 1f))
            assertTrue(turn(100f, 200f))
            assertFalse(turn(-500f, -450f, 300f))
            assertTrue(turn(-500f, -450f, 301f))
            assertTrue(turn(-500f, 400f, -300f))
            assertFalse(turn(-500f, 400f, -301f))
        }
        val card = ReaderPageTurnAnimation.Card
        assertFalse(card.completesTurn(300f, 700f, 1200f, 1f, 0f))
        assertTrue(card.completesTurn(300f, 701f, 1200f, 1f, 0f))
        assertTrue(card.completesTurn(300f, 350f, 1200f, 1f, 401f))
        assertFalse(card.completesTurn(300f, 1200f, 1200f, 1f, -401f))
    }

    @Test
    fun aHeldFlickLosesSpeedContinuouslyAndRetainsItsDirection() {
        for (velocity in listOf(1140f, -1140f)) {
            val values = (0L..120L).map { readerReleaseVelocity(velocity, it) / velocity }
            assertEquals(1f, values[16], 0f)
            assertEquals(.5f, values[58], .001f)
            assertEquals(0f, values[100], 0f)
            assertTrue(values.zipWithNext().all { (a, b) -> a >= b && a - b < .02f })
        }
    }

    @Test
    fun curlSettlingCapsLongReleasesAndKeepsShorterFlicks() {
        val timing = ReaderCurlTiming
        for (sign in listOf(-1f, 1f)) {
            assertEquals(200L, timing.durationMillis(390f, .03f, sign * 300f))
            assertEquals(200L, timing.durationMillis(390f, .96f, sign * 301f))
            assertEquals(200L, timing.durationMillis(390f, .96f, sign * 2400f))
            assertEquals(183L, timing.durationMillis(390f, .96f, sign * 4800f))
            assertEquals(150L, timing.durationMillis(320f, .48f, sign * 900f))
        }
    }

    @Test
    fun pickupFollowsTheClaimClockEvenWhenTheFirstFrameArrivesLate() {
        val start = ReaderPageTurnStart(120f, 400f, claimedAtMs = 1_000)
        assertEquals(0f, start.pickupFraction(999, 1f), 0f)
        assertEquals(.5f, start.pickupFraction(1_125, 1f), 0f)
        assertEquals(1f, start.pickupFraction(1_250, 1f), 0f)
        assertEquals(1f, start.pickupFraction(1_500, 1f), 0f)
        assertEquals(.25f, start.pickupFraction(1_125, 2f), 0f)
        assertEquals(1f, start.pickupFraction(1_125, 0f), 0f)
    }

    @Test
    fun pickupTracksTheMovingTargetWithSeparateRollAndAngleCurves() {
        for (vertical in listOf(true, false)) {
            val curl = ReaderCurlGeometry(390f, 825f, vertical, 412.5f)
            val x = if (vertical) 234f else 156f
            for (forward in listOf(true, false)) {
                curl.follow(x, 412.5f, forward, 1f)
                val held = curl.pose()
                assertEquals(.612f, held.progress, .01f)
                curl.follow(195f, 412.5f, forward, 0f)
                val initial = curl.pose()
                assertEquals(if (forward) 0f else 1f, initial.progress, .0001f)
                assertEquals(15.85f, initial.radius, .02f)
                assertEquals(if (vertical) 10.0 else -10.0, Math.toDegrees(initial.angle.toDouble()), .01)
                curl.follow(x, 412.5f, forward, .5f)
                val half = curl.pose()
                assertEquals((initial.progress + held.progress) / 2, half.progress, .0001f)
                assertEquals((initial.radius + held.radius) / 2, half.radius, .0001f)
                assertEquals(if (forward) .251f else .749f, half.angle / initial.angle, .002f)
            }
        }
    }

    @Test
    fun releasingAtAnyPickupPhasePreservesTheCylinderAndUnwindsToTheCorrectSide() {
        for (vertical in listOf(true, false)) for (forward in listOf(true, false)) {
            val curl = ReaderCurlGeometry(390f, 825f, vertical, 310f)
            for (phase in listOf(0f, .1f, .5f, .99f, 1f)) for (accept in listOf(true, false)) {
                curl.follow(245f, 460f, forward, phase)
                val from = curl.pose()
                val axis = curl.axis
                val end = if (forward == accept) 1f else 0f
                curl.settle(from, end, accept, 0f)
                assertEquals(axis, curl.axis, .001f)
                assertEquals(from.radius, curl.radius, .001f)
                assertEquals(from.angle, curl.pose().angle, .0001f)
                assertEquals(from.reflectionShift, curl.reflectionShift, .001f)
                curl.settle(from, end, accept, .5f)
                assertEquals((from.progress + end) / 2, curl.pose().progress, .001f)
                curl.settle(from, end, accept, 1f)
                assertEquals(end, curl.pose().progress, .001f)
                assertEquals(if (accept) 118.9f else 15.85f, curl.radius, .02f)
            }
        }
    }

    @Test
    fun theSamePointOnTheFreeEdgeTracksTheFingerEvenAcrossTheTouchOrigin() {
        for (vertical in listOf(true, false)) {
            val edge = if (vertical) 0f else 1080f
            for (startY in listOf(120f, 1142.5f, 1980f)) {
                val curl = ReaderCurlGeometry(1080f, 2285f, vertical, startY)
                for (forward in listOf(true, false)) {
                    val sign = readerPageTurnSign(vertical, forward)
                    for (dx in listOf(150f, 1f, 0f, -1f, -100f)) {
                        val x = 540f + dx * sign
                        for (dy in listOf(0f, 75f, -75f)) {
                            val y = startY + dy
                            curl.update(curl.offsetAt(x, dy), dy)
                            // Invert the shader at the finger, including the curved part of the back.
                            val depth = curl.nx * x + curl.ny * y - curl.axis
                            assertTrue(depth < curl.radius)
                            val arc = if (depth <= 0f) depth else curl.radius * asin(depth / curl.radius)
                            val shift = PI.toFloat() * curl.radius - depth - arc
                            assertEquals(edge, x + curl.nx * shift, .001f)
                            assertEquals(startY, y + curl.ny * shift, .001f)
                            val reflected = curl.reflectionShift + 2f * (curl.radius - depth)
                            assertEquals(shift, reflected, .001f)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun crestFollowsNativePageCurlFromAFreeRollToTheSpine() {
        // UIPageViewController.pageCurl, Mac Catalyst, 390 × 825 pt, central grip.
        // The visible boundary between solid pages is x = intercept * width - slope * y.
        val width = 390f
        val height = 825f
        val curl = ReaderCurlGeometry(width, height, true, height / 2)
        fun checkPose(x: Float, dy: Float, intercept: Float, slope: Float) {
            for (side in listOf(-1, 1)) {
                val lift = side * dy * height
                curl.update(curl.offsetAt(x * width, lift), lift)
                val nearY = if (side > 0) 0f else height
                val crest = (curl.axis + curl.radius - curl.ny * nearY) / curl.nx
                assertEquals("x=$x, dy=$dy", intercept, crest / width, .009f)
                assertEquals(side * slope, curl.ny / curl.nx, .006f)
            }
        }
        checkPose(0f, 0f, .0628f, 0f)
        checkPose(.2f, 0f, .1833f, 0f)
        checkPose(.5f, 0f, .4231f, 0f)
        checkPose(.65f, 0f, .5154f, 0f)
        checkPose(.8f, 0f, .6090f, 0f)
        checkPose(.95f, 0f, .6654f, 0f)
        checkPose(.65f, .08f, .7610f, .2603f)
        checkPose(.65f, .15f, .9019f, .4881f)
        checkPose(.65f, .26f, .8845f, .8461f)
        checkPose(.1f, .08f, .8845f, .8461f)
    }

    @Test
    fun aSteepPullSlidesTheFoldAtConstantTiltThenStopsAtTheSpine() {
        val width = 588f
        val height = 1280f
        for (vertical in listOf(true, false)) {
            for (side in listOf(-1, 1)) {
                val nearY = if (side > 0) 0f else height
                val curl = ReaderCurlGeometry(width, height, vertical, nearY + side * .155f * height)
                val x = width * if (vertical) .191f else .809f
                fun crest(pull: Float): Float {
                    val dy = side * pull * width
                    val offset = curl.offsetAt(x, dy)
                    curl.update(offset, dy)
                    assertEquals(-side * 42.5, Math.toDegrees(asin(curl.ny.toDouble())), .01)
                    val edge = (curl.axis + curl.radius - curl.ny * nearY) / curl.nx
                    return if (vertical) edge else width - edge
                }
                val start = crest(.184f)
                val middle = crest(.4f)
                val end = crest(.8f)
                assertTrue(start < middle && middle < end)
                assertEquals(518f, end, 2f)
                assertEquals(end, crest(1.15f), .001f)
                assertEquals(middle, crest(.4f), .001f)
                assertEquals(start, crest(.184f), .001f)
            }
        }
    }

    @Test
    fun theAngleLimitPreservesPullDistanceAcrossTheMinimumRun() {
        val curl = ReaderCurlGeometry(1000f, 2100f, true, 325f)
        for (x in listOf(0f, 191f, 200f, 201f, 320f)) {
            for (dy in 175..500) {
                val offset = curl.offsetAt(x, dy.toFloat())
                curl.update(offset, dy.toFloat())
                val travel = offset * 2000
                val lift = maxOf(200f, travel) * curl.ny / curl.nx
                assertEquals(hypot(x, dy.toFloat()), hypot(travel, lift), .001f)
                assertTrue(abs(curl.ny / curl.nx) <= .91634f)
            }
        }
    }

    @Test
    fun crossingThePaperEdgeWithVerticalDriftKeepsTheFoldContinuous() {
        val width = 1080f
        val height = 2285f
        for (vertical in listOf(true, false)) {
            val pageEdge = if (vertical) 0f else width
            for (fromBottom in listOf(true, false)) {
                val startY = if (fromBottom) 1520f else height - 1520f
                val farY = if (fromBottom) 0f else height
                val fingerY = startY + if (fromBottom) 190f else -190f
                val curl = ReaderCurlGeometry(width, height, vertical, startY)
                curl.update(0f, fingerY - startY)
                val heldX = (curl.axis + curl.radius - curl.ny * farY) / curl.nx
                assertTrue(abs(heldX - pageEdge) > width / 2)
                // Repeatedly cross the outside edge without lifting.
                for (dx in listOf(-.53f, .26f, -.26f, 1f, 0f)) {
                    val x = pageEdge + readerPageTurnSign(vertical, true) * dx
                    curl.update(curl.offsetAt(x, fingerY - startY), fingerY - startY)
                    val foldX = (curl.axis + curl.radius - curl.ny * farY) / curl.nx
                    assertEquals("Far edge at dx=$dx", heldX, foldX, 2f)
                }
                curl.update(0f, 0f)
                assertEquals(pageEdge, curl.axis / curl.nx, .001f)
                assertEquals(0f, curl.radius, .001f)
            }
        }
    }

    @Test
    fun verticalAndHorizontalSheetsAreReflectionsWithFixedSpines() {
        for ((w, h) in listOf(1080f to 2200f, 2200f to 1080f, 1024f to 1024f)) {
            for (y in listOf(0f, h * .5f, h)) {
                val left = ReaderCurlGeometry(w, h, false, y)
                val right = ReaderCurlGeometry(w, h, true, y)
                for (i in 0..100) {
                    val distance = w * i / 100
                    for (lift in listOf(-h * .4f, 0f, h * .4f)) {
                        assertEquals(left.offsetAt(w - distance, lift), right.offsetAt(distance, lift), .0001f)
                        left.update(i * .01f, lift)
                        right.update(i * .01f, lift)
                        assertEquals(left.nx, -right.nx, .0001f)
                        assertEquals(left.ny, right.ny, .0001f)
                        assertEquals(left.axis, right.axis + w * left.nx, .001f)
                        assertTrue(left.axis >= -.001f && left.ny * h <= left.axis + .001f)
                        assertTrue(left.radius in 0f..(.38f * w))
                        assertEquals(1f, left.nx * left.nx + left.ny * left.ny, .0001f)
                    }
                }
                left.update(.5f, 0f)
                assertTrue(abs(left.axis - (w - PI * left.radius) / 2) < .001)
                left.update(1f, 0f)
                assertEquals(0f, left.axis, .001f)
                assertEquals(0f, left.radius, .001f)
            }
        }
    }
}
