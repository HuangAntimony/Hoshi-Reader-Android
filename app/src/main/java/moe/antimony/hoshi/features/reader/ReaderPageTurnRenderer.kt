package moe.antimony.hoshi.features.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.roundToInt

/** The live page is always the destination. Only the order of the two faces changes. */
internal class ReaderPageTurnRenderer(
    private val style: ReaderPageTurnAnimation,
    private val forward: Boolean,
    private val paper: Int,
    private val snapshot: Bitmap,
    private val curl: ReaderCurlGeometry,
    destination: GraphicsLayer,
    density: Float,
) {
    val usesDestinationLayer = !forward && style == ReaderPageTurnAnimation.Curl
    private val pageWidth = curl.width
    private val pageHeight = curl.height
    private val viewport = Rect(0, 0, pageWidth.toInt(), pageHeight.toInt())
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val exit = readerPageTurnSign(curl.vertical, forward = true)
    private val dark = ColorUtils.calculateLuminance(paper) < .25
    private val opaquePaper = Color.alpha(paper) == 255
    private val cardShadowRadius = density * 12f
    private val cardShadowAlpha = 255f * if (dark) .6f else .3f
    private val shadowWidth = density * if (style == ReaderPageTurnAnimation.Card) 28f else 24f
    private val shadow = Paint().apply {
        shader = if (this@ReaderPageTurnRenderer.style == ReaderPageTurnAnimation.Card) {
            // Hoshi iOS PageCard's 12 pt blur, sampled every 4 pt outside the
            // sheet. Only half the shadow is visible at the edge before tinting.
            val stops = intArrayOf(128, 94, 63, 39, 22, 11, 4, 0)
            for (i in stops.indices) stops[i] = Color.argb(stops[i], 0, 0, 0)
            LinearGradient(0f, 0f, shadowWidth, 0f, stops, null, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, 0f, shadowWidth, 0f, 0x29000000, 0, Shader.TileMode.CLAMP)
        }
    }
    private val outline = Paint().apply { this.style = Paint.Style.STROKE }
    private val shader = if (style == ReaderPageTurnAnimation.Curl && Build.VERSION.SDK_INT >= 33) {
        try {
            ReaderPageCurlShader(curl, destination.takeUnless { forward }, snapshot, paper)
        } catch (failure: IllegalArgumentException) {
            Log.w("ReaderPageTurn", "Using Canvas fold on this graphics driver", failure)
            null
        }
    } else null
    private val fold = Matrix()
    private val inverse = Matrix()
    private var cardOffset = 0f

    fun update(value: Float) {
        cardOffset = value
        if (Build.VERSION.SDK_INT >= 33) shader?.update()
    }

    fun release() {
        if (Build.VERSION.SDK_INT >= 33) shader?.release()
    }

    fun draw(canvas: Canvas, drawDestination: () -> Unit) {
        if (style == ReaderPageTurnAnimation.Card) {
            drawCards(canvas, drawDestination)
            return
        }
        drawFace(canvas, drawDestination, live = forward)
        if (Build.VERSION.SDK_INT >= 33 && shader != null) {
            if (forward) shader.drawSnapshot(canvas) else drawDestination()
        } else {
            drawFold(canvas, drawDestination)
        }
    }

    private fun drawFace(canvas: Canvas, drawDestination: () -> Unit, live: Boolean) {
        if (live) {
            // The sheet already paints its background over the full page.
            drawDestination()
        } else {
            canvas.drawBitmap(snapshot, null, viewport, bitmapPaint)
        }
    }

    // PageCardController's 1:5 parallax, directional tint and dark outline.
    private fun drawCards(canvas: Canvas, drawDestination: () -> Unit) {
        val offset = cardOffset
        if (!forward && offset == 1f) {
            // The previous page has slid fully offscreen. Let the WebView
            // draw at its restored bounds behind the original snapshot before
            // removing the sheet, or its first visible frame can be empty.
            drawDestination()
            drawFace(canvas, drawDestination, live = false)
            return
        }
        val amount = 1f - offset
        canvas.withSave {
            // Skip the part underneath the top card. Leave a pixel of
            // overlap so a fractional translation can't open a seam.
            if (opaquePaper) {
                val visible = offset * pageWidth + 1f
                if (exit > 0) clipRect(0f, 0f, visible, pageHeight)
                else clipRect(pageWidth - visible, 0f, pageWidth, pageHeight)
            }
            translate(-exit * .2f * pageWidth * amount, 0f)
            clipRect(viewport)
            drawFace(this, drawDestination, live = forward)
            if (dark && !forward) drawColor(white(.12f * amount))
            else drawColor(Color.argb(.2f * amount, 0f, 0f, 0f))
        }
        canvas.withSave {
            translate(exit * pageWidth * offset, 0f)
            // At full travel the shadow still lies inside the viewport. Fade
            // over one radius at either end, also when a drag reverses.
            val t = (min(offset, amount) * pageWidth / cardShadowRadius).coerceIn(0f, 1f)
            shadow.alpha = (cardShadowAlpha * t * t * (3f - 2f * t)).roundToInt()
            withSave {
                if (exit > 0) scale(-1f, 1f) else translate(pageWidth, 0f)
                drawRect(0f, 0f, shadowWidth, pageHeight, shadow)
            }
            clipRect(viewport)
            drawFace(this, drawDestination, live = !forward)
            if (dark) {
                if (forward) drawColor(white(.12f * offset))
                outline.color = white(.15f * minOf(1f, offset * 10, amount * 10))
                drawRect(.5f, .5f, pageWidth - .5f, pageHeight - .5f, outline)
            }
        }
    }

    private fun white(alpha: Float): Int = Color.argb((alpha * 255).roundToInt(), 255, 255, 255)

    // Older hardware canvases have no RuntimeShader. Keep the same constrained
    // fold, reflection and paper tint, approximating the cylinder with a gradient.
    private fun drawFold(canvas: Canvas, drawDestination: () -> Unit) = canvas.withSave {
        val span = 2f * (pageWidth + pageHeight)
        val edge = curl.axis + curl.radius
        fold.setRotate(Math.toDegrees(atan2(curl.ny, curl.nx).toDouble()).toFloat())
        fold.postTranslate(edge * curl.nx, edge * curl.ny)
        fold.invert(inverse)
        concat(fold)
        drawRect(0f, -span, shadowWidth, span, shadow)
        clipRect(-span, -span, 0f, span)
        withSave {
            concat(inverse)
            drawFace(this, drawDestination, live = !forward)
        }
        withSave {
            // Match the projected grip even when it lies on the cylinder.
            translate(curl.reflectionShift, 0f)
            scale(-1f, 1f)
            concat(inverse)
            clipRect(viewport)
            drawFace(this, drawDestination, live = !forward)
            drawColor(ColorUtils.setAlphaComponent(paper, 199))
        }
        scale(-min(2f, curl.radius / shadowWidth), 1f)
        shadow.alpha = 55
        drawRect(0f, -span, shadowWidth, span, shadow)
        shadow.alpha = 255
    }
}
