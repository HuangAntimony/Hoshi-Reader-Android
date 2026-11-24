package moe.antimony.hoshi.features.bookshelf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.withSave
import kotlin.math.ceil

/** Keep lettering face-on. Only the exposed pages recede to the left and below the cover. */
internal fun Modifier.bookCover3D(eInk: Boolean): Modifier = drawWithCache {
    if (size.width <= 0f || size.height <= 0f) return@drawWithCache onDrawWithContent {}
    val fit = Matrix().apply {
        setRectToRect(BookBinding.bounds, RectF(0f, 0f, size.width, size.height), Matrix.ScaleToFit.CENTER)
    }
    val scaleX = BookBinding.width / size.width
    val scaleY = BookBinding.height / size.height
    onDrawWithContent {
        drawContext.canvas.nativeCanvas.withSave {
            concat(fit)
            withSave {
                clipRect(0f, 0f, BookBinding.width, BookBinding.height)
                scale(scaleX, scaleY)
                this@onDrawWithContent.drawContent()
            }
            BookBinding.drawFinish(this, eInk)
        }
    }
}

private object BookBinding {
    const val width = 256f
    const val height = width / BookCoverAspectRatio
    private const val edge = 6f
    private const val drop = 4f
    private const val corner = 2f
    private const val shadowMargin = 6f
    val bounds = RectF(-edge - shadowMargin, -shadowMargin, width + shadowMargin, height + drop + shadowMargin)
    private val pages = Path().apply {
        moveTo(0f, 0f)
        lineTo(-edge, drop)
        lineTo(-edge, height + drop - corner)
        quadTo(-edge, height + drop, -edge + corner, height + drop)
        lineTo(width - edge, height + drop)
        lineTo(width, height)
        lineTo(0f, height)
        close()
    }
    private val inkPaper = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xffbdbdbd.toInt() }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val finish by lazy { makeFinish() }

    fun drawFinish(canvas: Canvas, eInk: Boolean) {
        if (eInk) canvas.drawPath(pages, inkPaper)
        else canvas.drawBitmap(finish, null, bounds, bitmapPaint)
    }

    // Only the binding is rasterized. All sizes and books share this transparent texture.
    private fun makeFinish(): Bitmap {
        val bitmap = Bitmap.createBitmap(ceil(bounds.width()).toInt(), ceil(bounds.height()).toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(bitmap.width / bounds.width(), bitmap.height / bounds.height())
        canvas.translate(-bounds.left, -bounds.top)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xffaaa8a3.toInt()
            setShadowLayer(3.5f, 0f, 1.5f, 0x32000000)
        }
        canvas.drawRoundRect(-edge, drop, width - edge, height + drop, corner, corner, paint)
        paint.clearShadowLayer()

        // Successive sheet edges run continuously around the lower-left corner.
        for (layer in 1..4) {
            val distance = 1f - layer / 5f
            val x = -edge * distance
            val y = drop * distance
            paint.color = if (layer % 2 == 0) 0xffd1cfc9.toInt() else 0xffeeece6.toInt()
            canvas.drawRoundRect(x, y, width + x, height + y, corner, corner, paint)
        }

        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        canvas.drawRect(0f, 0f, width, height, paint)
        paint.xfermode = null
        paint.color = android.graphics.Color.WHITE
        paint.shader = LinearGradient(
            width * 0.965f, 0f, width, 0f, intArrayOf(0, 0x14000000, 0x22ffffff, 0x18000000),
            floatArrayOf(0f, 0.45f, 0.75f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(width * 0.965f, 0f, width, height, paint)
        return bitmap
    }
}
