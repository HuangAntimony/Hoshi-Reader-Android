package moe.antimony.hoshi.features.reader

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.ViewTreeObserver
import android.view.Window
import android.webkit.JavascriptInterface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.BookRepository
import moe.antimony.hoshi.epub.Bookmark
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubChapter
import moe.antimony.hoshi.epub.EpubResource
import moe.antimony.hoshi.features.audio.AudioRequestHandler
import moe.antimony.hoshi.features.audio.LocalAudioRepository
import moe.antimony.hoshi.features.audio.RemoteWordAudioRepository
import moe.antimony.hoshi.features.dictionary.DictionaryImageRequestHandler
import moe.antimony.hoshi.features.dictionary.LookupPopupAssets
import moe.antimony.hoshi.features.dictionary.LookupPopupItem
import moe.antimony.hoshi.features.dictionary.LookupPopupState
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Actual Reader WebView, document restore, selection and native touch paths.
 * All books, fonts and bookmarks live under the fixture's own private root. */
class ReaderPageTurnWebViewTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val temp = TemporaryFolder()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var state: ReaderWebViewStateHolder
    private lateinit var web: HoshiReaderWebView
    private lateinit var sheet: ReaderPageSheet
    private val popupFrames = mutableStateOf<List<ReaderLookupPopupFramePayload>>(emptyList())
    private var taps = 0
    private val host get() = requireNotNull(web.pageTurnHost)
    private val saved = mutableListOf<ReaderChapterPosition>()
    private val reported = mutableListOf<Pair<Int, Int>>()
    private var lastChapter = 1
    private var beforeVisible: ReaderRestoreBeforeVisibleAction? = null
    private var down = 0L
    private var sign = 1f

    @Test fun curlVertical() = checkTurns(ReaderPageTurnAnimation.Curl, vertical = true)
    @Test fun curlHorizontal() = checkTurns(ReaderPageTurnAnimation.Curl, vertical = false)
    @Test fun cardVertical() = checkTurns(ReaderPageTurnAnimation.Card, vertical = true)
    @Test fun cardHorizontal() = checkTurns(ReaderPageTurnAnimation.Card, vertical = false)

    @SdkSuppress(minSdkVersion = 29)
    @Test fun backwardCardBounceShowsTheWholePageOnTheFirstUncoveredFrame() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Card, vertical = true, paragraphs = 0, margins = true)
        painted("bounce-start", GREEN)
        drag(false, .25f)
        painted("bounce-drag", RED or GREEN)
        SystemClock.sleep(120)

        // A retry loop misses the single frame where the snapshot gives way
        // to the previously translated WebView. Copy that exact submission.
        val image = Bitmap.createBitmap(300, 600, Bitmap.Config.ARGB_8888)
        val copied = CountDownLatch(1)
        var code = -1
        main {
            val window = requireNotNull(host.context.findActivity()).window
            val bounds = Rect(sheet.windowBounds)
            host.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (host.busy) return true
                    host.viewTreeObserver.removeOnPreDrawListener(this)
                    host.viewTreeObserver.registerFrameCommitCallback {
                        PixelCopy.request(window, bounds, image, { code = it; copied.countDown() }, host.handler)
                    }
                    return true
                }
            })
        }
        finish(.25f)
        assertTrue(copied.await(3, TimeUnit.SECONDS))
        assertEquals(PixelCopy.SUCCESS, code)
        idle()
        val margin = image.getPixel(8, 300)
        val body = image.getPixel(150, 300)
        image.recycle()
        assertTrue("Expected white margin, got ${Color.valueOf(margin)}", Color.red(margin) > 230)
        assertTrue("Expected green page, got ${Color.valueOf(body)}", Color.green(body) > Color.red(body) + 34)
        assertEquals("1", js("hoshiReader.currentPage()"))
    }

    @Test fun cardShadowFadesBeforeTheOverlayIsRemoved() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Card, vertical = true, margins = true)
        painted("card-shadow-start", RED)
        sign = 1f
        down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, 0f, start = 0f)
        send(MotionEvent.ACTION_MOVE, .5f, start = 0f)
        // Compare the exposed edge against the same dimmed white margin.
        painted("card-shadow-middle", RED or GREEN) {
            val paper = Color.red(it.getPixel(it.width / 4, 5))
            val edge = Color.red(it.getPixel(it.width / 2 - 1, 5))
            paper - edge in 22..40
        }
        val halfRadius = main { 6f * host.resources.displayMetrics.density / host.width }
        send(MotionEvent.ACTION_MOVE, 1f - halfRadius, start = 0f)
        painted("card-shadow-leaving", GREEN) {
            val x = (it.width * (1f - halfRadius)).toInt() - 1
            Color.red(it.getPixel(it.width / 2, 5)) - Color.red(it.getPixel(x, 5)) in 9..24
        }
        send(MotionEvent.ACTION_MOVE, 1f, start = 0f)
        painted("card-shadow-gone", GREEN) {
            Color.red(it.getPixel(it.width - 1, 5)) >= 252 &&
                Color.red(it.getPixel((it.width * (1f - halfRadius)).toInt() - 1, 5)) >= 252
        }
        main { assertTrue(host.drawingTurn) }
        send(MotionEvent.ACTION_UP, 1f, start = 0f)
        idle(1)
        painted("card-shadow-finished", GREEN)
    }

    @Test fun curlDoesNotCaptureDismissingButtons() = checkDismissingButtons(ReaderPageTurnAnimation.Curl)
    @Test fun cardDoesNotCaptureDismissingButtons() = checkDismissingButtons(ReaderPageTurnAnimation.Card)

    private fun checkDismissingButtons(style: ReaderPageTurnAnimation) {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(style, vertical = true, blockHeightVh = 48, bottomChrome = true)
        // The lower half of each page is blank. Check the stationary menu
        // on Curl and the translated back button on Card.
        fun Bitmap.hasButton(left: Float, right: Float): Boolean {
            for (y in height * 3 / 4 until height) {
                for (x in (left * width).toInt() until (right * width).toInt()) {
                    if (Color.red(getPixel(x, y)) < 235) return true
                }
            }
            return false
        }
        painted("buttons-open", RED) { it.hasButton(0f, .25f) && it.hasButton(.75f, 1f) }
        sign = 1f
        down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, 0f)
        send(MotionEvent.ACTION_MOVE, .25f)
        // Let Compose apply focus mode and start the exit while the host
        // prepares its window capture. Finish the exit on the live face.
        compose.mainClock.advanceTimeBy(48)
        compose.waitUntil(3_000) { main { host.drawingTurn } }
        compose.waitForIdle()
        painted("buttons-drag", RED or GREEN) {
            if (style == ReaderPageTurnAnimation.Curl) !it.hasButton(.75f, 1f)
            else !it.hasButton(.28f, .50f)
        }
        finish(.25f, cancel = true)
        idle()
        main { state.exitFocusMode() }
        compose.waitForIdle()
        painted("buttons-return", RED) { it.hasButton(0f, .25f) && it.hasButton(.75f, 1f) }
    }

    @Test fun idleSnapshotExpiresOnRedrawAndCardReleasesItsLayerOnCancel() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled() &&
            context.getSystemService(ActivityManager::class.java)?.isLowRamDevice != true)
        open(ReaderPageTurnAnimation.Card, vertical = true, paragraphs = 0, margins = true)
        compose.waitUntil(4_000) { main { host.snapshots.prepared } }
        painted("snapshot-origin", GREEN)
        js("document.getElementById('second').style.setProperty('background-color', '#305ac5', 'important')")
        painted("snapshot-changed", BLUE)
        main { assertFalse(host.snapshots.prepared) }

        drag(false, .45f)
        painted("snapshot-drag", BLUE or RED)
        main {
            if (web.width.toLong() * web.height <= readerSnapshotMaxPixels) {
                assertEquals(View.LAYER_TYPE_HARDWARE, web.layerType)
            }
        }
        finish(.45f, cancel = true)
        idle()
        painted("snapshot-cancel", BLUE)
        main { assertEquals(View.LAYER_TYPE_NONE, web.layerType) }
        assertEquals("1", js("hoshiReader.currentPage()"))
    }

    @Test fun largeCachedChapterLoadsOnlyOnAnActualTurn() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        val loading = CountDownLatch(1)
        open(ReaderPageTurnAnimation.Curl, vertical = true, paragraphs = 0,
            previewHighlights = { loading.countDown(); null },
            prepareBook = { book ->
                // Reopening with cached book facts leaves empty chapter HTML.
                // Markup can be large even with very few countable characters.
                val chapter = book.chapters.last()
                val file = temp.newFile("neighbor.html")
                file.writeText(chapter.html.replace("</body>", "<span></span>".repeat(4_000) + "</body>"))
                book.copy(
                    chapters = listOf(book.chapters.first(), chapter.copy(html = "")),
                    resources = book.resources + (chapter.href to EpubResource.file(chapter.mediaType, file)),
                )
            },
        )
        painted("large-origin", GREEN)
        assertEquals("1", js("hoshiReader.currentPage()"))
        // Wait past the former 1.1 s timer, then exercise the foreground selection and swipe paths.
        assertFalse("Started a speculative preview", loading.await(2, TimeUnit.SECONDS))
        main { assertEquals(1, host.childCount) }
        js("window.taps = 0; window.hoshiSelection.selectText = () => { window.taps++; return null; }")
        tapWindow(.5f, .5f)
        assertEquals("1", js("window.taps"))
        drag(false, .45f)
        painted("large-away", GREEN or RED)
        finish(.45f, cancel = true)
        idle()
        assertEquals(1L, loading.count)
        drag(true, .55f)
        painted("large-requested", GREEN or BLUE)
        assertEquals(0L, loading.count)
        finish(.55f)
        idle(1)
        painted("large-landed", BLUE)
        assertEquals(ReaderChapterPosition(1, 0.0), saved.single())
    }

    @Test fun directTurnsUseOnlyThePrimaryViewForSinglePageChapters() = checkDirectChapters(eInk = false)

    @Test fun eInkTurnsUseOnlyThePrimaryViewForSinglePageChapters() = checkDirectChapters(eInk = true)

    private fun checkDirectChapters(eInk: Boolean) {
        val loading = CountDownLatch(1)
        val style = if (eInk) ReaderPageTurnAnimation.Curl else ReaderPageTurnAnimation.Off
        open(style, vertical = !eInk, singlePages = true, previewHighlights = { loading.countDown(); null })
        if (eInk) changeSettings { it.copy(eInkMode = true) }
        val colors = listOf(RED, GREEN, BLUE)
        for ((step, target) in listOf(1, 2, 1, 0).withIndex()) {
            // The middle chapter is a single illustration with both neighbors available.
            if (step == 1) assertFalse(loading.await(2, TimeUnit.SECONDS))
            val forward = step < 2
            painted("direct-$step-origin", colors[if (forward) target - 1 else target + 1])
            main {
                assertFalse(host.canAnimate)
                assertEquals(1, host.childCount)
            }
            withoutPreviewFrames {
                if (step % 2 == 0) {
                    drag(forward, .5f)
                    finish(.5f)
                } else {
                    val direction = if (forward) ReaderNavigationDirection.Forward else ReaderNavigationDirection.Backward
                    main { assertTrue(navigate(direction, null)) }
                }
                idle(step + 1)
                painted("direct-$step-main", colors[target])
            }
            assertEquals(1L, loading.count)
            assertEquals(ReaderChapterPosition(target, if (forward) 0.0 else 1.0), saved.last())
        }
        checkBookmark(saved.last())
    }

    @Test fun curlPicksUpTheSameEdgeOnBothTurnsAndLandsByReleaseHalf() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        // Keep the second page visible inside the triangle at maximum tilt.
        open(ReaderPageTurnAnimation.Curl, vertical = true, blockHeightVh = 90)
        painted("grip-start", RED)
        val aspect = main { host.width.toFloat() / host.height }
        // The first diagonal pull must fit between the central grip and either end.
        assumeTrue(aspect <= .65f)
        for (forward in listOf(true, false)) {
            sign = if (forward) 1f else -1f
            val start = if (forward) .5f else .8f
            down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, 0f, .5f, start)
            send(MotionEvent.ACTION_MOVE, .15f, .5f, start)
            // Hold still until the paper catches up. The red first page is
            // outgoing on the way there and incoming on the way back.
            painted("grip-$forward", RED or GREEN) { it.hasRedEdge(.65f, .5f) }
            for (side in listOf(-1, 1)) {
                val y = .5f + side * .12f * aspect
                send(MotionEvent.ACTION_MOVE, .15f, y, start)
                painted("follow-$forward-$side", RED or GREEN) {
                    it.hasRedEdge(.65f, y) && !it.hasRedEdge(.65f, .5f)
                }
                // With a central grip the roll has already reached the spine
                // when it hits the 42.5° limit. A further pull leaves it there.
                for (pull in listOf(.68f, .91f)) {
                    if (pull * aspect >= .5f) continue
                    send(MotionEvent.ACTION_MOVE, .15f, .5f + side * pull * aspect, start)
                    painted("tilt-$forward-$side-$pull", RED or GREEN) {
                        it.hasTurnedEdge(.3f, .860f * aspect, side) && it.hasTurnedEdge(.7f, .826f * aspect, side)
                    }
                }
            }
            send(MotionEvent.ACTION_MOVE, .15f, .5f, start)
            SystemClock.sleep(150)
            send(MotionEvent.ACTION_UP, .15f, .5f, start)
            // Both releases are at 65%. Commit forward, cancel backward.
            idle(1)
            painted("land-$forward", GREEN)
        }
    }

    @Test fun curlSlidesToTheSpineAndBackDuringOneSteepDrag() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true, blockHeightVh = 90)
        painted("slide-start", RED)
        val aspect = main { host.width.toFloat() / host.height }
        assumeTrue(aspect in 0.4f..0.65f)
        sign = 1f
        for (side in listOf(-1, 1)) {
            val near = if (side > 0) 0f else 1f
            val startY = near + side * .337f * aspect
            down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, 0f, startY, .5f)
            send(MotionEvent.ACTION_MOVE, .15f, startY, .5f)
            painted("slide-grip-$side", RED or GREEN) { it.hasRedEdge(.65f, startY) }

            // Keep x at 19.1% of the page. Sample the exposed green page
            // along a row 0.28 widths from the corner, clear of the margins.
            fun checkFold(label: String, pull: Float, edge: Float) {
                send(MotionEvent.ACTION_MOVE, -.309f, startY + side * pull * aspect, .5f)
                painted("slide-$side-$label", RED or GREEN) {
                    it.hasFoldAt(edge, near + side * .28f * aspect) &&
                        (pull != .4f || Build.VERSION.SDK_INT < 33 || it.hasCurvedShadow(near, side, aspect))
                }
            }
            checkFold("limit", .184f, .37f)
            checkFold("middle", .4f, .50f)
            checkFold("spine", .8f, .625f)
            checkFold("beyond", 1.1f, .625f)
            checkFold("return", .4f, .50f)
            send(MotionEvent.ACTION_CANCEL, -.309f, startY + side * .4f * aspect, .5f)
            idle()
            painted("slide-cancel-$side", RED)
        }
    }

    // At this pull the straight crease would meet the end and left margins
    // at 0.75 and 0.82 page widths. Both sides of each crossing still show
    // the same underlying page. Its shadow should continue around the bend.
    private fun Bitmap.hasCurvedShadow(near: Float, side: Int, aspect: Float): Boolean {
        fun green(x: Float, inset: Float) = Color.green(
            getPixel((width * x).toInt(), (height * (near + side * inset * aspect)).toInt()),
        )
        fun continuous(lit: Int, before: Int, after: Int) =
            before in (lit * .80f).toInt()..(lit * .98f).toInt() &&
                after in (lit * .80f).toInt()..(lit * .98f).toInt() && abs(before - after) < 16
        return continuous(green(.60f, .005f), green(.74f, .005f), green(.76f, .005f)) &&
            continuous(green(.005f, .67f), green(.005f, .81f), green(.005f, .83f))
    }

    private fun Bitmap.hasFoldAt(x: Float, y: Float): Boolean {
        fun exposed(at: Float): Boolean {
            val pixel = getPixel((width * at).toInt(), (height * y).toInt())
            return Color.green(pixel) > Color.red(pixel) + 34
        }
        return exposed(x - .02f) && !exposed(x + .02f)
    }

    // The reflected outer margin is white. Look for its boundary with the
    // solid red face, allowing for the shadow and PixelCopy downsampling.
    private fun Bitmap.hasRedEdge(x: Float, y: Float): Boolean {
        val row = (height * y).toInt()
        val left = getPixel((width * (x - .01f)).toInt(), row)
        val right = getPixel((width * (x + .01f)).toInt(), row)
        return isMarginAndFace(left, right)
    }

    private fun Bitmap.hasTurnedEdge(x: Float, inset: Float, side: Int): Boolean {
        val y = if (side > 0) inset else 1f - inset
        val gap = .014f * side * width / height
        val column = (width * x).toInt()
        return isMarginAndFace(getPixel(column, (height * (y - gap)).toInt()), getPixel(column, (height * (y + gap)).toInt()))
    }

    private fun isMarginAndFace(margin: Int, face: Int) =
        Color.green(margin) > 200 && Color.red(face) - Color.green(face) > 90

    @Test fun curlFlickCanCommitWhereAHeldReleaseWouldCancel() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true)
        painted("flick-start", RED)
        drag(true, .3f)
        painted("flick-hold", RED or GREEN)
        SystemClock.sleep(150)
        finish(.3f)
        idle()
        painted("flick-cancel", RED)

        fun flick(forward: Boolean) {
            sign = if (forward) 1f else -1f
            down = SystemClock.uptimeMillis() - 40
            send(MotionEvent.ACTION_DOWN, 0f, time = down)
            for (step in 1..4) send(MotionEvent.ACTION_MOVE, .06f * step, time = down + step * 8)
            send(MotionEvent.ACTION_UP, .3f, time = down + 40)
        }
        flick(true)
        idle(1)
        painted("flick-end", GREEN)

        // Release before either adjacent chapter can finish preparing.
        flick(true)
        idle(2)
        painted("flick-next", BLUE)
        assertEquals(ReaderChapterPosition(1, 0.0), saved.last())
        flick(false)
        idle(3)
        painted("flick-back", GREEN)
        assertEquals(ReaderChapterPosition(0, 1.0), saved.last())
        main { assertEquals(1, host.childCount) }
    }

    @Test fun curlReversesOnTheSameSheet() = checkRegrab(ReaderPageTurnAnimation.Curl)
    @Test fun cardReversesOnTheSameSheet() = checkRegrab(ReaderPageTurnAnimation.Card)

    @Test fun curlContinuesAfterReversingAPage() = checkReturnFlick(ReaderPageTurnAnimation.Curl, crossing = false)
    @Test fun cardContinuesAfterReversingAPage() = checkReturnFlick(ReaderPageTurnAnimation.Card, crossing = false)
    @Test fun curlContinuesAfterReversingAChapter() = checkReturnFlick(ReaderPageTurnAnimation.Curl, crossing = true)
    @Test fun cardContinuesAfterReversingAChapter() = checkReturnFlick(ReaderPageTurnAnimation.Card, crossing = true)

    private fun checkReturnFlick(style: ReaderPageTurnAnimation, crossing: Boolean) {
        reverseAndContinue(style, crossing)
        compose.waitUntil(4_000) { main { !host.busy && !state.isWebViewRestoring } }
        assertEquals(listOf(if (crossing) 0 else 1), saved.map { it.index })
        painted("continued", if (crossing) RED else BLUE)
        assertEquals("null", js("hoshiReader.turnPreview"))
    }

    @Test fun heldCardAfterReversalStartsOnTheRestoredPage() {
        reverseAndContinue(ReaderPageTurnAnimation.Card, crossing = false, hold = true)
        painted("held-after-return", GREEN or BLUE)
        assertTrue(saved.isEmpty())
        finish(.44f, cancel = true)
        idle()
        painted("return-cancelled", GREEN)
        assertEquals("1", js("hoshiReader.currentPage()"))
    }

    private fun reverseAndContinue(style: ReaderPageTurnAnimation, crossing: Boolean, hold: Boolean = false) {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        // Start on green. Blue is in the next chapter and red is on the previous page.
        open(style, vertical = true, paragraphs = 0)
        painted("return-origin", GREEN)
        drag(crossing, .6f)
        painted("return-outbound", if (crossing) GREEN or BLUE else RED or GREEN)
        SystemClock.sleep(150)
        main {
            // Deliver both flicks in one batch so even a short Curl is still
            // returning when the second flick finishes.
            val now = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_UP, .6f, time = now - 90)
            sign = -sign
            fun flick(start: Long, keepDown: Boolean = false) {
                down = start
                send(MotionEvent.ACTION_DOWN, 0f, time = start)
                for (step in 1..4) send(MotionEvent.ACTION_MOVE, step * .06f, time = start + step * 8)
                if (keepDown) send(MotionEvent.ACTION_MOVE, .44f, time = start + 40)
                else send(MotionEvent.ACTION_UP, .3f, time = start + 40)
                assertTrue(host.drawingTurn && saved.isEmpty())
            }
            flick(now - 85)
            flick(now - 40, keepDown = hold)
        }
    }

    @Test fun aHeldReverseDragPicksUpTheCurlAtTheNewFinger() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true, blockHeightVh = 90, margins = true)
        painted("regrip-start", RED)
        val aspect = main { host.width.toFloat() / host.height }
        for (forward in listOf(true, false)) {
            drag(forward, .6f)
            painted("regrip-drag-$forward", RED or GREEN)
            SystemClock.sleep(260)
            finish(.6f)
            sign = -sign
            down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, 0f, .5f, .5f)
            send(MotionEvent.ACTION_MOVE, .1f, .5f, .5f)
            // No more MOVE events until the edge has reached the stationary finger.
            val x = .5f + sign * .1f
            painted("regrip-held-$forward", RED or GREEN) { it.hasRedEdge(x, .5f) }
            assertEquals(if (forward) 0 else 1, saved.size)

            val y = .5f + .12f * aspect
            send(MotionEvent.ACTION_MOVE, .1f, y, .5f)
            val row = main { .5f + .12f * host.width / sheet.windowBounds.height() }
            painted("regrip-follow-$forward", RED or GREEN) {
                it.hasRedEdge(x, row) && !it.hasRedEdge(x, .5f)
            }
            // Cancel the second gesture to finish the first turn exactly once.
            send(MotionEvent.ACTION_CANCEL, .1f, y, .5f)
            idle(if (forward) 1 else 2)
            painted("regrip-end-$forward", if (forward) GREEN else RED)
        }
    }

    private fun checkRegrab(style: ReaderPageTurnAnimation) {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(style, vertical = true, margins = true)
        painted("paper", RED)
        // An accepted turn can be folded back before either the live viewport
        // or the adjacent chapter publishes any change.
        for (crossing in listOf(false, true)) {
            if (crossing) {
                main { assertTrue(navigate(ReaderNavigationDirection.Forward, null)) }
                idle(1)
                painted("paper-next", GREEN)
            }
            val count = saved.size
            val reports = reported.toList()
            val pages = if (crossing) GREEN or BLUE else RED or GREEN
            drag(true, .43f)
            compose.waitUntil(2_000) { main { host.drawingTurn && sheet.position != null } }
            compose.waitForIdle()
            painted("paper-$crossing", pages) { bitmap ->
                if (style != ReaderPageTurnAnimation.Card) return@painted true
                // At this offset the moving card carries the top button and
                // footer rightward. The next footer is visible on the left.
                fun ink(xRange: IntRange, yRange: IntRange) = xRange.any { x ->
                    yRange.any { y -> Color.green(bitmap.getPixel(x, y)) < 165 }
                }
                ink(132..203, 0..32) && ink(230..299, 574..599) && ink(54..118, 574..599)
            }
            SystemClock.sleep(150)
            finish(.43f)
            sign = -1f
            down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, 0f)
            send(MotionEvent.ACTION_MOVE, .04f)
            SystemClock.sleep(570)
            compose.waitForIdle()
            main {
                assertTrue(host.drawingTurn)
                assertEquals(count, saved.size)
                assertEquals(reports, reported.toList())
                assertEquals(if (crossing) 1 else 0, sheet.position?.chapter?.index)
                if (!crossing) {
                    assertEquals(1, sheet.position?.page)
                    assertTrue(requireNotNull(sheet.position).chapter.progress in 0.01..0.99)
                }
            }
            painted("retaken-$crossing", pages)
            send(MotionEvent.ACTION_MOVE, .18f)
            send(MotionEvent.ACTION_MOVE, .49f)
            finish(.5f)
            idle(count)
            painted("folded-back-$crossing", if (crossing) GREEN else RED)
            assertEquals("null", js("hoshiReader.turnPreview"))
            assertEquals(reports, reported.toList())
            main { assertEquals(null, sheet.position) }
        }
    }

    @Test fun paragraphBlankTapDismissesPopupBeforeTheNextTapAdvances() {
        open(ReaderPageTurnAnimation.Off, vertical = false)
        changeSettings { it.copy(paragraphMode = true, paragraphClickAdvance = true) }
        val popup = LookupPopupItem(state = LookupPopupState(
            selection = ReaderSelectionData("春", "春の夜", ReaderSelectionRect(100.0, 100.0, 18.0, 18.0), 0),
            results = emptyList(), isVertical = false,
        ))
        val viewport = ReaderLookupPopupViewport(js("innerWidth").toDouble(), js("innerHeight").toDouble())
        main { popupFrames.value = listOf(ReaderLookupPopupFramePayload.fromPopup(popup, 0, viewport)) }
        compose.waitForIdle()

        tapWindow(.05f, .05f)
        compose.waitUntil(2_000) { popupFrames.value.isEmpty() }
        assertEquals("Dismissing the lookup must keep the current page", "0", js("hoshiReader.currentPage()"))
        idle()

        tapWindow(.05f, .05f)
        idle(1)
        assertEquals("1", js("hoshiReader.currentPage()"))
    }

    @Test fun tapsDuringSettlementDoNotReachThePageOrItsControls() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Card, vertical = true, margins = true)
        painted("taps-start", RED)
        js("window.taps = 0; window.hoshiSelection.selectText = () => { window.taps++; return null; }")
        drag(true, .42f)
        painted("margins", RED or GREEN)
        finish(.42f)
        for ((x, y) in listOf(.5f to .5f, .015f to .65f, .5f to .98f, .08f to .033f)) {
            tapWindow(x, y)
            main { assertTrue(host.drawingTurn) }
        }
        idle(1)
        painted("taps-done", GREEN)
        assertEquals(0, taps)
        assertEquals("0", js("window.taps"))
        tapWindow(.5f, .98f)
        compose.waitUntil(2_000) { main { taps == 1 } }
        tapWindow(.5f, .5f)
        assertEquals("1", js("window.taps"))
    }

    @Test fun reversingABackwardCurlCanResumeTheOriginalLanding() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = false, margins = true)
        main { assertTrue(navigate(ReaderNavigationDirection.Forward, null)) }
        idle(1)
        painted("return-start", GREEN)
        drag(false, .43f)
        compose.waitUntil(2_000) { main { host.drawingTurn } }
        compose.waitForIdle()
        painted("return-drag", RED or GREEN)
        finish(.43f)
        sign = -1f
        down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, 0f, .5f)
        send(MotionEvent.ACTION_MOVE, .04f, .5f)
        // Move during pickup. The initial grip at 86% is inside the black
        // outer margin, so bring the edge over the colored page faces.
        send(MotionEvent.ACTION_MOVE, .4f, .5f)
        SystemClock.sleep(320)
        painted("return-regrab", RED or GREEN) {
            Color.red(it.getPixel(147, 300)) > 150 && Color.red(it.getPixel(153, 300)) < 80
        }
        assertEquals(1, saved.size)
        // System cancellation of the second gesture preserves the first UP.
        send(MotionEvent.ACTION_CANCEL, .4f, .5f)
        idle(2)
        painted("return-end", RED)
        assertEquals(ReaderChapterPosition(0, 0.0), saved.last())
    }

    private fun tapWindow(x: Float, y: Float) = main {
        val bounds = sheet.windowBounds
        val activity = requireNotNull(host.context.findActivity())
        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, bounds.left + x * bounds.width(), bounds.top + y * bounds.height(), 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { activity.dispatchTouchEvent(event) } finally { event.recycle() }
        }
    }

    @Test fun sameDirectionFlickContinuesAfterThePreviousAnimation() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true)
        painted("chain-start", RED)
        main { assertTrue(navigate(ReaderNavigationDirection.Forward, null)) }
        compose.waitUntil(2_000) { main { host.drawingTurn } }
        sign = 1f
        down = SystemClock.uptimeMillis() - 40
        send(MotionEvent.ACTION_DOWN, 0f, time = down)
        for (step in 1..4) send(MotionEvent.ACTION_MOVE, .06f * step, time = down + step * 8)
        send(MotionEvent.ACTION_UP, .3f, time = down + 40)
        main { assertTrue(host.drawingTurn && saved.isEmpty()) }
        // Hold the second sheet to check the actual PixelCopy source. The
        // first (red) page must be gone before the green page starts turning.
        compose.waitUntil(3_000) {
            main {
                saved.size == 1 && host.drawingTurn && host.takeOver(
                    ReaderNavigationDirection.Backward,
                    ReaderPageTurnStart(host.width * .25f, host.height * .5f, SystemClock.uptimeMillis()),
                )
            }
        }
        main { host.drag(host.width * .85f, host.height * .5f) }
        painted("chain-second", GREEN or BLUE)
        main { host.releaseDrag(0f, SystemClock.uptimeMillis(), cancelled = true) }
        idle(2)
        painted("chain-end", BLUE)
        assertEquals(listOf(0, 1), saved.map { it.index })
    }

    @Test fun fourQuickFlicksTurnFourSheets() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true, paragraphs = 160)
        val lastPage = js("hoshiReader.currentPage()").toInt()
        assertTrue(lastPage >= 4)
        for (style in listOf(ReaderPageTurnAnimation.Curl, ReaderPageTurnAnimation.Card)) {
            val forward = style == ReaderPageTurnAnimation.Card
            if (forward) changeSettings { it.copy(pageTurnAnimation = style) }
            val start = saved.size
            val drawn = mutableSetOf<Int>()
            val draw = ViewTreeObserver.OnDrawListener {
                if (host.drawingTurn) drawn += saved.size - start
            }
            main { host.viewTreeObserver.addOnDrawListener(draw) }
            try {
                sign = readerPageTurnSign(vertical = true, forward = forward)
                repeat(4) {
                    if (it > 0) SystemClock.sleep(40)
                    down = SystemClock.uptimeMillis()
                    send(MotionEvent.ACTION_DOWN, 0f)
                    for (step in 1..4) {
                        SystemClock.sleep(16)
                        send(MotionEvent.ACTION_MOVE, .075f * step)
                    }
                    finish(.32f)
                }
                compose.waitUntil(5_000) { main { !host.busy } }
            } finally {
                main { host.viewTreeObserver.removeOnDrawListener(draw) }
            }
            assertEquals("$style commits", 4, saved.size - start)
            assertEquals("$style animations", setOf(0, 1, 2, 3), drawn)
            assertEquals(if (forward) lastPage else lastPage - 4, js("hoshiReader.currentPage()").toInt())
        }
    }

    @Test fun sameDirectionCardDragFollowsTheFingerBeforeRelease() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Card, vertical = true, margins = true)
        drag(true, .45f)
        painted("card-first", RED or GREEN)
        finish(.45f)
        main { assertTrue(host.drawingTurn && saved.isEmpty()) }

        // Claim the next card during the first spring, then hold without UP.
        down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, 0f)
        send(MotionEvent.ACTION_MOVE, .12f)
        send(MotionEvent.ACTION_MOVE, .42f)
        painted("card-following", GREEN or BLUE) { image ->
            // The blue chapter stops exactly at the translated white margin,
            // even when no further MOVE arrives after the handoff.
            val edge = (image.width * .42f).toInt()
            val left = image.getPixel(edge - 3, image.height / 2)
            val right = image.getPixel(edge + 3, image.height / 2)
            Color.blue(left) > Color.red(left) + 34 && Color.red(right) > 230
        }
        main {
            assertEquals(1, saved.size)
            assertEquals(1, sheet.position?.chapter?.index)
        }
        send(MotionEvent.ACTION_MOVE, .2f)
        finish(.2f, cancel = true)
        idle(1)
        painted("card-following-cancelled", GREEN)
        assertEquals("1", js("hoshiReader.currentPage()"))
    }

    @Test fun cancellingACardBeforeHandoffKeepsOnlyTheFirstTurn() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Card, vertical = false)
        painted("card-before-handoff", RED)
        main {
            // No PixelCopy or animation callback can run between these events.
            assertTrue(navigate(ReaderNavigationDirection.Forward, null))
            sign = -1f
            down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, 0f)
            send(MotionEvent.ACTION_MOVE, .48f)
            finish(.48f, cancel = true)
            assertTrue(host.busy && saved.isEmpty())
        }
        idle(1)
        painted("card-cancel-before-handoff", GREEN)
        assertEquals("1", js("hoshiReader.currentPage()"))
    }

    @Test fun curlFollowsAHeldSwipeAcrossChapters() = checkChapterDrag(ReaderPageTurnAnimation.Curl)
    @Test fun cardFollowsAHeldSwipeAcrossChapters() = checkChapterDrag(ReaderPageTurnAnimation.Card)

    private fun startChapterPair(forward: Boolean = true) {
        drag(forward, .55f)
        painted("first-drag", if (forward) RED or GREEN else GREEN or BLUE)
        main {
            // Start the second swipe while the first sheet is still moving.
            finish(.55f)
            assertTrue(host.drawingTurn)
            down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, 0f)
            send(MotionEvent.ACTION_MOVE, .15f)
            send(MotionEvent.ACTION_MOVE, .48f)
        }
    }

    private fun checkChapterDrag(style: ReaderPageTurnAnimation) {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(style, vertical = true, singlePages = true)
        // Advance Compose through the document swap with the finger stationary.
        // PixelCopy by itself only waits for Android frames.
        fun awaitHeldTurn(commits: Int) = compose.waitUntil(4_000) {
            main { saved.size == commits && !state.isWebViewRestoring && host.drawingTurn }
        }
        startChapterPair()
        awaitHeldTurn(1)
        painted("held-across-chapter", GREEN or BLUE)
        send(MotionEvent.ACTION_MOVE, .58f)
        finish(.58f)
        idle(2)
        painted("third", BLUE)
        assertEquals(listOf(1, 2), saved.map { it.index })

        startChapterPair(forward = false)
        awaitHeldTurn(3)
        painted("held-backward", GREEN or RED)
        finish(.48f, cancel = true)
        idle(3)
        painted("cancelled-backward", GREEN)
        assertEquals(listOf(1, 2, 1), saved.map { it.index })
    }

    @Test fun curlReleasedDuringRestoreContinuesWhenFresh() = checkCoveredRelease(ReaderPageTurnAnimation.Curl, expire = false)
    @Test fun cardReleasedDuringRestoreContinuesWhenFresh() = checkCoveredRelease(ReaderPageTurnAnimation.Card, expire = false)
    @Test fun staleCurlNeverReplaysAfterSlowRestore() = checkCoveredRelease(ReaderPageTurnAnimation.Curl, expire = true)
    @Test fun staleCardNeverReplaysAfterSlowRestore() = checkCoveredRelease(ReaderPageTurnAnimation.Card, expire = true)

    @Test fun curlAcceptsSwipeStartingUnderChapterCover() =
        checkCoveredRelease(ReaderPageTurnAnimation.Curl, expire = false, startUnderCover = true)
    @Test fun cardAcceptsSwipeStartingUnderChapterCover() =
        checkCoveredRelease(ReaderPageTurnAnimation.Card, expire = false, startUnderCover = true)
    @Test fun swipeStartingUnderCoverExpiresFromLift() =
        checkCoveredRelease(ReaderPageTurnAnimation.Curl, expire = true, startUnderCover = true)

    private fun checkCoveredRelease(style: ReaderPageTurnAnimation, expire: Boolean, startUnderCover: Boolean = false) {
        val show = holdChapterCover(style, startUnderCover = startUnderCover)
        if (startUnderCover) drag(true, .48f)
        main {
            send(MotionEvent.ACTION_MOVE, .58f)
            finish(.58f)
        }
        if (expire) SystemClock.sleep(650)
        show()
        idle(if (expire) 1 else 2)
        painted("released-during-restore", if (expire) GREEN else BLUE)
        assertEquals(if (expire) listOf(1) else listOf(1, 2), saved.map { it.index })
    }

    // Hold the primary behind the visible preview so the second DOWN can
    // reliably land on either side of the first animation's final frame.
    private fun holdChapterCover(style: ReaderPageTurnAnimation, startUnderCover: Boolean = true): () -> Unit {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(style, vertical = true, singlePages = true)
        var showPrimary: (() -> Unit)? = null
        main { beforeVisible = { show, complete -> showPrimary = { show(complete) } } }
        if (startUnderCover) {
            drag(true, .55f)
            painted("first-drag", RED or GREEN)
            finish(.55f)
        } else {
            startChapterPair()
        }
        compose.waitUntil(4_000) { main { showPrimary != null && host.coveringChapter && state.isWebViewRestoring } }
        painted("covered", GREEN)
        return {
            main {
                assertEquals(1, saved.size)
                beforeVisible = null
                requireNotNull(showPrimary)()
            }
        }
    }

    @Test fun tapStartingUnderCoverDoesNotReachRestoredChapter() {
        val show = holdChapterCover(ReaderPageTurnAnimation.Curl)
        js("window.taps = 0; window.hoshiSelection.selectText = () => { window.taps++; return null; }")
        down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, 0f, start = .5f)
        show()
        idle(1)
        send(MotionEvent.ACTION_UP, 0f, start = .5f)
        assertEquals("0", js("window.taps"))
        assertEquals(0, taps)
        tapWindow(.5f, .5f)
        assertEquals("1", js("window.taps"))
    }

    @Test fun heldSwipeStartingUnderCoverCanBeCancelled() {
        val show = holdChapterCover(ReaderPageTurnAnimation.Card)
        drag(true, .48f)
        show()
        compose.waitUntil(4_000) { main { !state.isWebViewRestoring && host.drawingTurn } }
        painted("held-after-cover", GREEN or BLUE)
        finish(.48f, cancel = true)
        idle(1)
        painted("cancelled-after-cover", GREEN)
    }

    @Test fun reverseSwipeStartingUnderCoverStaysBlocked() {
        val show = holdChapterCover(ReaderPageTurnAnimation.Curl)
        drag(false, .46f)
        show()
        idle(1)
        send(MotionEvent.ACTION_MOVE, .58f)
        finish(.58f)
        idle(1)
        painted("blocked-reverse", GREEN)
        assertEquals(0, taps)
    }

    @Test fun independentRestoreDropsAHeldChapterSwipe() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Card, vertical = true, singlePages = true)
        var waiting = false
        main { beforeVisible = { _, _ -> waiting = true } }
        startChapterPair()
        compose.waitUntil(4_000) { main { waiting && host.coveringChapter } }
        main {
            beforeVisible = null
            state.prepareReloadAtDisplayedPosition()
        }
        idle(1)
        finish(.55f)
        idle(1)
        painted("reloaded", GREEN)
        assertEquals(listOf(1), saved.map { it.index })
    }

    @Test fun translucentPaperMatchesAcrossChapterHandoff() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Card, vertical = true, paragraphs = 0, blockHeightVh = 48)
        changeSettings { it.copy(theme = ReaderTheme.Custom, customBackgroundColor = 0x80000000L) }
        var reveal: (() -> Unit)? = null
        main { beforeVisible = { show, complete -> reveal = { show(complete) } } }
        drag(true, .58f)
        painted("translucent-drag", GREEN or BLUE)
        finish(.58f)
        compose.waitUntil(4_000) { main { reveal != null && host.coveringChapter } }
        var preview = 0
        painted("translucent-cover", BLUE) {
            preview = Color.red(it.getPixel(140, 520))
            true
        }
        main {
            beforeVisible = null
            requireNotNull(reveal)()
        }
        idle(1)
        painted("translucent-primary", BLUE) { abs(Color.red(it.getPixel(140, 520)) - preview) <= 3 }
    }

    @Test fun aQueuedTurnWaitsForTheCoveredChapterToRestore() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Card, vertical = true, singlePages = true)
        painted("queued-start", RED)
        var reveal: (() -> Unit)? = null
        main { beforeVisible = { show, complete -> reveal = { show(complete) } } }
        drag(true, .44f)
        painted("queued-first", RED or GREEN)
        finish(.44f)
        main { assertTrue(navigate(ReaderNavigationDirection.Forward, null)) }
        compose.waitUntil(4_000) { main { reveal != null } }
        painted("queued-cover", GREEN)
        main {
            assertTrue(host.coveringChapter)
            assertEquals(1, saved.size)
            beforeVisible = null
            requireNotNull(reveal)()
        }
        idle(2)
        painted("queued-end", BLUE)
        assertEquals(listOf(1, 2), saved.map { it.index })
    }

    @Test fun consecutiveTurnsBeforeCaptureAdvanceOncePerRequest() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true)
        painted("consecutive-start", RED)
        main {
            // Stay in one main-thread callback so the first PixelCopy cannot have returned.
            assertTrue(navigate(ReaderNavigationDirection.Forward, null))
            assertTrue(host.busy && !host.drawingTurn)
            assertTrue(navigate(ReaderNavigationDirection.Forward, null))
        }
        idle(2)
        painted("consecutive-end", BLUE)
        assertEquals(0, saved.first().index)
        assertTrue(saved.first().progress in 0.01..0.99)
        assertEquals(ReaderChapterPosition(1, 0.0), saved.last())
        main { assertEquals(1, host.childCount) }
    }

    @Test fun delayedPreviewReplyCannotAdvanceTwiceAfterTheReleaseDeadline() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        val requested = CountDownLatch(1)
        val reply = CountDownLatch(1)
        open(ReaderPageTurnAnimation.Curl, vertical = true) { view ->
            view.addJavascriptInterface(object {
                @JavascriptInterface fun waitForReply() {
                    requested.countDown()
                    reply.await(4, TimeUnit.SECONDS)
                }
            }, "PreviewGate")
        }
        painted("delayed-start", RED)
        // The viewport has already moved. Hold only the JS result, leaving
        // the main thread free to receive UP and expire the animation.
        js("""(() => {
            const preview = hoshiReader.previewPageTurn;
            hoshiReader.previewPageTurn = function(direction) {
                const result = preview.call(this, direction);
                PreviewGate.waitForReply();
                return result;
            };
        })()""")
        try {
            drag(true, .6f)
            assertTrue(requested.await(1, TimeUnit.SECONDS))
            main { assertTrue(host.busy && !host.drawingTurn) }
            finish(.6f)
            compose.waitUntil(1_200) { main { !host.busy } }
        } finally {
            reply.countDown()
        }
        idle(1)
        painted("delayed-end", GREEN)
        assertEquals("null", js("hoshiReader.turnPreview"))
        assertEquals("1", js("hoshiReader.currentPage()"))
        assertEquals(0, saved.single().index)
        assertEquals(saved.single().progress, js("hoshiReader.calculateProgress()").toDouble(), .00001)
    }

    @Test fun cancellingWhileChapterSetupIsBusyReleasesThePageImmediately() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        val preparing = CountDownLatch(1)
        val resume = CountDownLatch(1)
        open(ReaderPageTurnAnimation.Card, vertical = false, paragraphs = 0, previewHighlights = {
            preparing.countDown()
            resume.await(5, TimeUnit.SECONDS)
            null
        })
        try {
            drag(true, .4f)
            assertTrue(preparing.await(2, TimeUnit.SECONDS))
            finish(.4f, cancel = true)
            compose.waitUntil(1_000) { main { !host.busy && host.childCount == 1 } }
            assertTrue(saved.isEmpty())
            assertEquals("1", js("hoshiReader.currentPage()"))
        } finally {
            resume.countDown()
        }
    }

    @Test fun nextTouchWhileChapterPreviewIsLoadingDoesNotSkipTheAnimation() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        val preparing = CountDownLatch(1)
        val resume = CountDownLatch(1)
        open(ReaderPageTurnAnimation.Card, vertical = true, paragraphs = 0, previewHighlights = {
            // Hold the preview setup on the worker, before its restore can run.
            preparing.countDown()
            resume.await(4, TimeUnit.SECONDS)
            null
        })
        painted("loading-start", GREEN)
        try {
            drag(true, .6f)
            assertTrue(preparing.await(1, TimeUnit.SECONDS))
            main { assertEquals(2, host.childCount) }
            finish(.6f)
            down = SystemClock.uptimeMillis()
            send(MotionEvent.ACTION_DOWN, 0f)
            send(MotionEvent.ACTION_CANCEL, 0f)
            main { assertTrue(host.busy && saved.isEmpty()) }
        } finally {
            resume.countDown()
        }
        compose.waitUntil(2_000) { main { host.drawingTurn } }
        idle(1)
        painted("loading-end", BLUE)
        assertEquals(ReaderChapterPosition(1, 0.0), saved.single())
    }

    @Test fun lateReleaseSkipsUnseenTurnsButNeverPublishesACancelledPage() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true)
        painted("late-start", RED)
        // Deliver a batched gesture whose entire settle interval has already elapsed.
        fun swipe(cancel: Boolean) {
            sign = 1f
            down = SystemClock.uptimeMillis() - 10_000
            send(MotionEvent.ACTION_DOWN, 0f, time = down)
            send(MotionEvent.ACTION_MOVE, .25f, time = down + 20)
            send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, .55f, time = down + 40)
        }
        withoutPreviewFrames {
            swipe(cancel = true)
            idle()
            painted("late-cancel", RED)
            swipe(cancel = false)
            idle(1)
            painted("late-page", GREEN)
            assertEquals("1", js("hoshiReader.currentPage()"))
            assertEquals("null", js("hoshiReader.turnPreview"))
            changeSettings { it.copy(pageTurnAnimation = ReaderPageTurnAnimation.Card) }
            swipe(cancel = false)
            idle(2)
            painted("late-chapter", BLUE)
            assertEquals(ReaderChapterPosition(1, 0.0), saved.last())
        }
    }

    private fun withoutPreviewFrames(block: () -> Unit) {
        var draws = 0
        val observer = ViewTreeObserver.OnDrawListener {
            if (host.drawingTurn || host.coveringChapter) draws++
        }
        main { host.viewTreeObserver.addOnDrawListener(observer) }
        try {
            block()
            main {
                assertEquals(1, host.childCount)
                assertEquals(0, draws)
            }
        } finally {
            main { host.viewTreeObserver.removeOnDrawListener(observer) }
        }
    }

    @Test fun reverseFlickCancelsEvenWhenReleasedPastTheMidpoint() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true)
        painted("reverse-start", RED)
        drag(true, .72f)
        painted("reverse-held", RED or GREEN)
        SystemClock.sleep(150)
        // From 82% back to 62% in 40 ms. A stationary release here would turn.
        val end = SystemClock.uptimeMillis()
        for (step in 0..5) send(MotionEvent.ACTION_MOVE, .72f - .04f * step, time = end - 40 + step * 8)
        send(MotionEvent.ACTION_UP, .52f, time = end)
        idle()
        painted("reverse-restored", RED)
        assertEquals("0", js("hoshiReader.currentPage()"))
    }

    @Test fun disablingSwipesAbortsADiagonalCurlAndAlsoBlocksDirectPaging() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true)
        painted("switch-start", RED)
        val aspect = main { host.width.toFloat() / host.height }
        sign = 1f
        down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, 0f, .4f, .3f)
        send(MotionEvent.ACTION_MOVE, .08f, .4f + .12f * aspect, .3f)
        painted("switch-diagonal", RED or GREEN)
        changeSettings { it.copy(disablePageSwipes = true) }
        send(MotionEvent.ACTION_UP, .30f, .4f, .3f)
        idle()
        painted("switch-restored", RED)
        changeSettings { it.copy(pageTurnAnimation = ReaderPageTurnAnimation.Off) }
        drag(true, .55f)
        finish(.55f)
        idle()
        painted("switch-direct", RED)
        assertEquals("0", js("hoshiReader.currentPage()"))
    }

    @Test fun curlKeepsItsGripWhenDraggingAcrossTheStartingX() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true)
        painted("drift-start", RED)
        sign = 1f
        down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, 0f, .55f, .43f)
        send(MotionEvent.ACTION_MOVE, .25f, .55f, .43f)
        painted("drift-open", RED or GREEN)
        // Repeatedly cross DOWN by one pixel with the same finger still 8% lower.
        val pixel = main { 1f / host.width }
        for (side in listOf(-1, 1)) {
            send(MotionEvent.ACTION_MOVE, side * pixel, .63f, .43f)
            painted("drift-$side", RED or GREEN) { it.hasRedEdge(.43f, .63f) }
        }
        main { assertTrue(host.drawingTurn) }
        SystemClock.sleep(150)
        send(MotionEvent.ACTION_UP, -pixel, .63f, .43f)
        idle()
        painted("drift-end", RED)
    }

    @Test fun closingDuringChapterDragDisposesThePreviewWithoutSaving() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Curl, vertical = true, paragraphs = 0)
        painted("close-start", GREEN)
        drag(true, .44f)
        painted("close-drag", GREEN or BLUE)
        main {
            assertEquals(2, host.childCount)
            web.beginClose()
        }
        finish(.44f, cancel = true)
        idle()
        main {
            assertEquals(1, host.childCount)
            assertFalse(host.coveringChapter)
            assertFalse(web.acceptsReaderUpdates)
        }
        assertEquals(ReaderChapterPosition(0, 1.0), state.readerPosition.displayedPosition)
    }

    @Test fun reversingAndInterruptingTurnsCannotPublishThePreview() {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(ReaderPageTurnAnimation.Card, vertical = true)
        painted("start", RED)
        main { navigate(ReaderNavigationDirection.Backward, null) }
        idle()
        main { assertEquals(1, host.childCount) }
        drag(true, .18f)
        SystemClock.sleep(150)
        finish(.18f)
        idle()
        painted("short", RED)
        drag(true, .52f)
        painted("reversing", RED or GREEN)
        send(MotionEvent.ACTION_MOVE, .18f)
        finish(.09f)
        idle()
        painted("reversed", RED)

        drag(true, .45f)
        painted("before-switch", RED or GREEN)
        changeSettings { it.copy(pageTurnAnimation = ReaderPageTurnAnimation.Off) }
        finish(.45f, cancel = true)
        idle()
        painted("after-switch", RED)
        assertEquals("0", js("hoshiReader.currentPage()"))
        drag(true, .45f)
        finish(.45f)
        idle(1)
        painted("off", GREEN)

        changeSettings { it.copy(pageTurnAnimation = ReaderPageTurnAnimation.Curl, disablePageSwipes = true) }
        drag(false, .6f)
        finish(.6f)
        idle(1)
        painted("disabled-swipe", GREEN)
        main { assertTrue(navigate(ReaderNavigationDirection.Backward, null)) }
        compose.waitUntil(3_000) { main { host.drawingTurn } }
        main {
            assertTrue(navigate(ReaderNavigationDirection.Forward, null))
            assertTrue(host.drawingTurn)
        }
        idle(3)
        painted("rapid", GREEN)
        assertEquals(ReaderChapterPosition(0, 0.0), saved[1])
        assertEquals(saved.first(), saved.last())
        changeSettings { it.copy(eInkMode = true) }
        main {
            assertFalse(host.canAnimate)
            assertTrue(navigate(ReaderNavigationDirection.Backward, null))
            assertFalse(host.busy)
        }
        idle(4)
        painted("eink", RED)
    }

    private fun changeSettings(update: (ReaderSettings) -> ReaderSettings) {
        runBlocking(Dispatchers.Main) { state.syncSettings(update(state.effectiveSettings)) }
        compose.waitForIdle()
        idle(saved.size)
    }

    /** Opt in separately from visual checks. No PixelCopy sampling or recording during timings. */
    @SdkSuppress(minSdkVersion = 31)
    @Test fun measureTurns() {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("turnPerformance") == "true" && ValueAnimator.areAnimatorsEnabled())
        val destination = requireNotNull(evidenceDirectory())
        val vertical = args.getString("vertical") != "false"
        val paragraphs = args.getString("turnParagraphs")?.toInt() ?: 0
        // Use a settled reading pause and swipes for every animated image turn.
        val image = args.getString("turnImage") == "true"
        require(!image || paragraphs == 0)
        open(ReaderPageTurnAnimation.Off, vertical, paragraphs, margins = image, imageChapter = image)
        val lastPage = js("hoshiReader.currentPage()").toInt()
        assertTrue(lastPage >= 1)
        val thread = HandlerThread("ReaderFrameSamples").apply { start() }
        val frames = JSONArray()
        val samples = JSONArray()
        val metrics = Window.OnFrameMetricsAvailableListener { _, frame, dropped ->
            frames.put(JSONArray().put(frame.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP))
                .put(frame.getMetric(FrameMetrics.TOTAL_DURATION)).put(frame.getMetric(FrameMetrics.DEADLINE))
                .put(frame.getMetric(FrameMetrics.DRAW_DURATION)).put(frame.getMetric(FrameMetrics.GPU_DURATION))
                .put(dropped))
        }
        var firstDraw = 0L
        var lastDraw = 0L
        var firstCover = 0L
        val draw = ViewTreeObserver.OnDrawListener {
            if (host.drawingTurn) {
                lastDraw = System.nanoTime()
                if (firstDraw == 0L) firstDraw = lastDraw
            }
            if (host.coveringChapter && firstCover == 0L) firstCover = System.nanoTime()
        }
        val window = main { requireNotNull(host.context.findActivity()).window }
        main {
            window.addOnFrameMetricsAvailableListener(metrics, Handler(thread.looper))
            host.viewTreeObserver.addOnDrawListener(draw)
            if (image) state.beginReaderNavigationInput()
        }
        try {
            repeat(4) { round ->
                for (style in ReaderPageTurnAnimation.entries) {
                    runBlocking(Dispatchers.Main) { state.syncSettings(state.effectiveSettings.copy(pageTurnAnimation = style)) }
                    compose.waitForIdle()
                    for (step in 0..3) {
                        val boundary = step >= 2
                        SystemClock.sleep(if (image) 250 else 100)
                        val forward = step == 1 || step == 2
                        val direction = if (forward) ReaderNavigationDirection.Forward else ReaderNavigationDirection.Backward
                        val expected = saved.size + 1
                        val gesture = (image || round % 2 == 1) && style != ReaderPageTurnAnimation.Off
                        var start = 0L
                        var prepared = false
                        main {
                            prepared = host.snapshots.prepared
                            firstDraw = 0
                            lastDraw = 0
                            firstCover = 0
                            start = System.nanoTime()
                            if (!gesture) check(navigate(direction, null))
                        }
                        if (gesture) {
                            drag(forward, .5f)
                            finish(.5f)
                        }
                        idle(expected)
                        val end = System.nanoTime()
                        val expectedPage = when (step) {
                            0 -> lastPage - 1
                            2 -> 0
                            else -> lastPage
                        }
                        assertEquals(expectedPage, js("hoshiReader.currentPage()").toInt())
                        main { assertEquals(1, host.childCount) }
                        if (style == ReaderPageTurnAnimation.Off) {
                            assertEquals(0L, firstDraw)
                            assertEquals(0L, firstCover)
                        }
                        samples.put(JSONObject().put("round", round).put("style", style.name)
                            .put("boundary", boundary).put("gesture", gesture).put("direction", direction.name)
                            .put("start", start).put("end", end).put("firstDraw", firstDraw).put("firstCover", firstCover)
                            .put("lastDraw", lastDraw).put("prepared", prepared)
                            .put("heap", Debug.getNativeHeapAllocatedSize()))
                    }
                }
            }
        } finally {
            main {
                window.removeOnFrameMetricsAvailableListener(metrics)
                host.viewTreeObserver.removeOnDrawListener(draw)
            }
            thread.quitSafely()
            thread.join(2_000)
            val geometry = main {
                JSONObject().put("width", host.width).put("height", host.height).put("hz", host.display.refreshRate.toDouble())
            }
            File(destination, "frames-$vertical.json").writeText(geometry
                .put("paragraphs", paragraphs).put("lastPage", lastPage)
                .put("image", image).put("samples", samples).put("frames", frames).toString())
        }
    }

    private fun checkTurns(style: ReaderPageTurnAnimation, vertical: Boolean) {
        assumeTrue(ValueAnimator.areAnimatorsEnabled())
        open(style, vertical)
        painted("start", RED)
        assertEquals("0", js("hoshiReader.currentPage()"))
        val initialReports = reported.toList()
        drag(true, .4f)
        painted("drag", RED or GREEN)
        assertEquals("0", js("hoshiReader.currentPage()"))
        assertEquals(initialReports, reported)
        finish(.4f, cancel = true)
        idle()
        painted("cancel", RED)
        assertTrue(saved.isEmpty())
        assertEquals("0", js("document.body.scrollTop + document.body.scrollLeft"))

        drag(true, .45f)
        finish(.45f)
        idle(1)
        painted("second", GREEN)
        assertEquals(1, reported.last().second)
        assertEquals(0, saved.single().index)
        assertTrue(saved.single().progress in 0.01..0.99)
        assertEquals(saved.single().progress, js("hoshiReader.calculateProgress()").toDouble(), .00001)
        checkBookmark(saved.single())

        drag(true, .45f)
        painted("chapter-cancel", GREEN or BLUE)
        assertEquals(1, saved.size)
        finish(.45f, cancel = true)
        idle(1)
        painted("chapter-restored", GREEN)
        main { assertEquals(1, host.childCount) }

        drag(true, .44f)
        painted("chapter", GREEN or BLUE)
        finish(.44f)
        idle(2)
        painted("next", BLUE)
        assertEquals(ReaderChapterPosition(1, 0.0), saved.last())
        main { assertEquals(1, host.childCount) }
        assertEquals("0", js("hoshiReader.currentPage()"))
        checkBookmark(saved.last())

        drag(false, .56f)
        painted("chapter-back", GREEN or BLUE)
        finish(.56f)
        idle(3)
        painted("previous", GREEN)
        assertEquals(ReaderChapterPosition(0, 1.0), saved.last())
        assertEquals("1", js("hoshiReader.currentPage()"))
        main { assertEquals(1, host.childCount) }

        js("""(() => {
            const range = document.createRange();
            range.selectNodeContents(document.querySelector('#second span'));
            getSelection().removeAllRanges();
            getSelection().addRange(range);
        })()""")
        compose.waitUntil(3_000) { web.nativeSelectionState.value }
        assertEquals("\"第二頁\"", js("getSelection().toString()"))
        main { assertFalse(navigate(ReaderNavigationDirection.Backward, null)) }
        assertEquals(3, saved.size)
        js("getSelection().removeAllRanges()")
        compose.waitUntil(3_000) { !web.nativeSelectionState.value }

        drag(false, .5f)
        painted("back", RED or GREEN)
        finish(.5f)
        idle(4)
        painted("first", RED)
        assertEquals(ReaderChapterPosition(0, 0.0), saved.last())
        main { assertTrue(navigate(ReaderNavigationDirection.Forward, null)) }
        idle(5)
        painted("key", GREEN)
    }

    private fun checkBookmark(position: ReaderChapterPosition) = runBlocking {
        val books = BookRepository(temp.root)
        val root = temp.newFolder()
        books.saveBookmark(root, Bookmark(position.index, position.progress, 0))
        val stored = requireNotNull(BookRepository(temp.root).loadBookmark(root))
        assertEquals(position, ReaderChapterPosition(stored.chapterIndex, stored.progress))
    }

    private fun open(
        style: ReaderPageTurnAnimation, vertical: Boolean, paragraphs: Int? = null, blockHeightVh: Int = 78,
        singlePages: Boolean = false, margins: Boolean = false, imageChapter: Boolean = false,
        bottomChrome: Boolean = false,
        prepareBook: (EpubBook) -> EpubBook = { it },
        previewHighlights: (Int) -> String? = { null },
        beforeLoad: (HoshiReaderWebView) -> Unit = {},
    ) {
        fun page(color: String, label: String, second: Boolean = false): String {
            val id = if (second) "second" else "first"
            val split = if (second) "break-before:column;" else ""
            return """<p id="$id" style="${split}background-color:#$color!important;width:76vw;height:${blockHeightVh}vh">
                <span>$label</span>　${"春の夜、月が窓を照らす。".repeat(5)}</p>"""
        }
        val illustration = """<p><img src="page.svg"></p>"""
        val chapters = if (singlePages) {
            listOf(page("d53535", "第一章"), illustration, page("305ac5", "第三章"))
        } else if (paragraphs != null && paragraphs > 0) {
            List(2) { chapter ->
                buildString {
                    append("<h2>第$chapter 章</h2>")
                    repeat(paragraphs) { append("<p>${"春の夜、月が窓を照らす。".repeat(4)}</p>") }
                }
            }
        } else listOf(
            page("d53535", "第一頁") + page("35be45", "第二頁", true),
            if (imageChapter) illustration else page("305ac5", "次の章"),
        )
        val html = chapters.map { "<!doctype html><html><head></head><body>$it</body></html>" }
        val paths = listOf("章 一.html", "章 二.html", "章 三.html")
        val resources = html.indices.associate { paths[it] to EpubResource("text/html", html[it].toByteArray()) }.toMutableMap()
        if (singlePages || imageChapter) {
            val fill = if (imageChapter) "#305ac5" else "#35be45"
            val svg = """<svg xmlns="http://www.w3.org/2000/svg" width="600" height="900">
                <rect width="600" height="900" fill="$fill"/></svg>"""
            resources["page.svg"] = EpubResource("image/svg+xml", svg.toByteArray())
        }
        lastChapter = html.lastIndex
        val book = EpubBook("Turns", chapters = html.mapIndexed { index, content ->
            EpubChapter("$index", paths[index], "text/html", content)
        }, resources = resources).let(prepareBook)
        val fonts = ReaderFontManager(temp.root)
        val popup = ReaderLookupPopupResourceHandler(context, LookupPopupAssets.load(context), fonts,
            AudioRequestHandler(LocalAudioRepository(temp.root),
                RemoteWordAudioRepository({ _, _ -> error("No network") }, Dispatchers.IO)),
            DictionaryImageRequestHandler { _, _ -> null }, { "" })
        val bridge = ReaderLookupPopupBridgeCallbackHolder()
        val settings = ReaderSettings(verticalWriting = vertical, selectedFont = ReaderFontManager.publisherFont,
            fontSize = 18, pageTurnAnimation = style, progressCount = ReaderProgressCount.Pages,
            theme = if (vertical) ReaderTheme.Light else ReaderTheme.Dark)
        state = ReaderWebViewStateHolder(settings, ReaderChapterPosition(0, if (paragraphs == null) 0.0 else 1.0))
        compose.setContent {
            HoshiReaderTheme {
                val epoch = state.webViewRestoreEpoch
                val position = state.readerPosition.loadPosition
                sheet = rememberReaderPageSheet()
                val current = state.effectiveSettings
                val paper = androidx.compose.ui.graphics.Color(current.backgroundColor(false))
                Box(Modifier.fillMaxSize().then(sheet.modifier).background(paper)) {
                    ChapterWebView(
                        pageSheet = sheet,
                        book = book, chapterPosition = position, chapterFragment = null,
                        webViewViewportSize = state.webViewViewportSize,
                        onReaderViewportSizeChanged = { state.updateViewportSize(it) },
                        modifier = Modifier.fillMaxSize().padding(vertical = if (margins) 48.dp else 0.dp),
                        onPageChanged = { reported += position.index to it },
                        onWebViewReady = { web = it as HoshiReaderWebView; web.keepScreenOn = true; beforeLoad(web) },
                        onRendererTerminated = { error("Renderer terminated") },
                        isWebViewRestoring = state.isWebViewRestoring, webViewRestoreEpoch = epoch,
                        isRestoreCurrent = { state.webViewRestoreEpoch == epoch },
                        onBeforeRestoreVisible = { beforeVisible },
                        onRestoreStarted = state::markWebViewRestoring, onRestoreCompleted = state::markWebViewRestored,
                        onSaveBookmark = {}, onContinuousPosition = { _, _, _ -> }, onInternalLink = {},
                        scanNonJapaneseText = false, selectionScanLength = 16,
                        contentLanguageProfile = ContentLanguageProfile.Japanese,
                        readerSettings = state.effectiveSettings, chapterHighlightsJson = null, previewHighlights = previewHighlights,
                        chapterSasayakiCuesJson = null, onNavigatePage = ::navigate, onPageCuesReady = {},
                        sasayakiTextColor = 0xff000000, sasayakiBackgroundColor = 0xffffffff,
                        onTextSelected = { _, _ -> taps++ }, onClearLookupPopup = { popupFrames.value = emptyList() },
                        onReaderTapOutside = { taps++; popupFrames.value = emptyList() },
                        onReaderInteraction = {}, onImageTapped = {}, onHighlightChanged = { _, _, _ -> },
                        readerPopupBridgeHolder = bridge, readerPopupResourceHandler = popup, readerPopupFrames = popupFrames.value,
                        fontManager = fonts, chromeBackdrop = { ReaderChromeBackdrop(0, 0, false) }, systemDark = false,
                    )
                    if (bottomChrome) {
                        val chrome = ReaderChromeState(book.title, 0, book.bookInfo.characterCount)
                        ReaderBottomChrome(
                            pageSheet = sheet, visible = !state.focusMode, state = chrome, settings = current,
                            layout = readerChromeLayout(chrome, current),
                            progressDisplay = ReaderProgressDisplay.characters(), colors = readerChromeColors(current, false),
                            onClose = {}, onMenu = {}, menuExpanded = false, onDismissMenu = {},
                            onGoTo = {}, onDisplaySettings = {}, onReadingSettings = {}, onStatistics = null, onSasayaki = null,
                            metrics = readerBottomChromeMetrics(48), modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                    if (margins) {
                        val target = sheet.position?.chapter ?: state.readerPosition.displayedPosition
                        val chrome = ReaderChromeState(book.title, book.characterCountAt(target.index, target.progress),
                            book.bookInfo.characterCount)
                        val labels = current.copy(showProgressTop = false, progressCount = ReaderProgressCount.Characters)
                        val colors = readerChromeColors(current, false)
                        ReaderTopInfo(chrome, labels, ReaderProgressDisplay.characters(), colors, { taps++ }, false,
                            null, null, null, false, readerChromeVisibility(true, true, false, false, false),
                            readerTopChromeMetrics(44), Modifier.align(Alignment.TopCenter))
                        ReaderBottomSafeProgress(chrome, labels, ReaderProgressDisplay.characters(), colors,
                            readerBottomChromeMetrics(48), true, ReaderSasayakiBottomPlaybackControls(false, 0, 0, 0, 0),
                            false, { taps++ }, {}, {}, {}, {}, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
        idle()
    }

    private fun navigate(direction: ReaderNavigationDirection, drag: ReaderPageTurnStart?): Boolean {
        val clear = !state.focusMode
        if (!state.beginReaderNavigationInput()) return false
        return web.navigatePage(direction,
            onLimit = {
                val target = if (direction == ReaderNavigationDirection.Forward) state.goToNextChapter(lastChapter)
                    else state.goToPreviousChapter()
                if (target != null) saved += target
                target != null
            },
            onDisplayedProgress = { state.recordDisplayedProgress(it) },
            onSaveProgress = { saved += state.recordDisplayedProgress(it) },
            clearOverlays = clear, drag = drag,
        )
    }

    private fun <T> main(task: () -> T): T = compose.runOnUiThread(task)

    private fun idle(count: Int = 0) {
        compose.waitUntil(8_000) {
            main { !state.isWebViewRestoring && !host.busy && saved.size >= count }
        }
        compose.waitForIdle()
        assertEquals(count, saved.size)
    }

    private fun js(script: String): String {
        val latch = CountDownLatch(1)
        var result = ""
        main { web.evaluateJavascript(script) { result = it.orEmpty(); latch.countDown() } }
        assertTrue(latch.await(3, TimeUnit.SECONDS))
        return result
    }

    private fun drag(forward: Boolean, fraction: Float) {
        sign = readerPageTurnSign(state.effectiveSettings.verticalWriting, forward)
        down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, 0f)
        for (step in 1..8) {
            SystemClock.sleep(16)
            send(MotionEvent.ACTION_MOVE, fraction * step / 8)
        }
    }

    private fun finish(fraction: Float, cancel: Boolean = false) {
        send(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, fraction)
    }

    private fun send(
        action: Int, fraction: Float, yFraction: Float = .55f - fraction * .025f,
        start: Float = if (sign > 0) .1f else .9f, time: Long = SystemClock.uptimeMillis(),
    ) = main {
        val event = MotionEvent.obtain(down, time, action, 1,
            arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }),
            arrayOf(MotionEvent.PointerCoords().apply {
                x = host.width * (start + sign * fraction)
                // Cross the painted content, away from the blank outer margin.
                y = host.height * yFraction
                pressure = if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) 0f else 1f
            }), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { host.dispatchTouchEvent(event) } finally { event.recycle() }
    }

    private fun painted(label: String, mask: Int, matches: (Bitmap) -> Boolean = { true }) {
        val image = Bitmap.createBitmap(300, 600, Bitmap.Config.ARGB_8888)
        val until = SystemClock.uptimeMillis() + 3_000
        var actual: Int
        var matched: Boolean
        do {
            val latch = CountDownLatch(1)
            var code = -1
            main {
                val rect = Rect(sheet.windowBounds)
                PixelCopy.request(requireNotNull(host.context.findActivity()).window, rect, image,
                    { code = it; latch.countDown() }, host.handler)
            }
            assertTrue(latch.await(2, TimeUnit.SECONDS))
            assertEquals(PixelCopy.SUCCESS, code)
            val colors = IntArray(3)
            for (y in 0 until image.height step 6) for (x in 0 until image.width step 6) {
                val pixel = image.getPixel(x, y)
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                if (r > maxOf(g, b) + 34) colors[0]++
                if (g > maxOf(r, b) + 34) colors[1]++
                if (b > maxOf(r, g) + 34) colors[2]++
            }
            actual = colors.indices.fold(0) { bits, i -> if (colors[i] > 80) bits or (1 shl i) else bits }
            matched = actual == mask && matches(image)
            if (matched) break
            SystemClock.sleep(32)
        } while (SystemClock.uptimeMillis() < until)
        evidenceDirectory()?.let { dir ->
            val settings = state.effectiveSettings
            val file = File(dir, "${settings.pageTurnAnimation}-${settings.verticalWriting}-$label.png")
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        image.recycle()
        assertEquals("Paint at $label, page=" + js("hoshiReader.currentPage()"), mask, actual)
        assertTrue("Unexpected paper edge at $label", matched)
    }

    private fun evidenceDirectory() = InstrumentationRegistry.getArguments().getString("turnEvidence")?.let { id ->
        require(id.matches(Regex("[a-z0-9-]+")))
        File(context.cacheDir, "turn-evidence-$id").apply { mkdirs() }
    }

    private companion object {
        const val RED = 1
        const val GREEN = 2
        const val BLUE = 4
    }
}
