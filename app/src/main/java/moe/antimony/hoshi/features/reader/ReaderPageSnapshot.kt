package moe.antimony.hoshi.features.reader

import android.content.ComponentCallbacks2
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.view.PixelCopy
import android.view.ViewTreeObserver
import androidx.core.graphics.createBitmap
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CompletableDeferred

internal const val readerSnapshotMaxPixels = 3_000_000

/** At most one window readback at a time. An idle copy is valid only
 * until the next window draw, including changes outside the WebView. */
internal class ReaderPageSnapshot(private val host: ReaderPageTurnHost, private val bounds: Rect) :
    ViewTreeObserver.OnPreDrawListener, ComponentCallbacks2 {
    private var key: Any? = null
    private var touching = false
    private var buffer: Bitmap? = null
    private var copying: CompletableDeferred<Bitmap?>? = null
    private var early: CompletableDeferred<Bitmap?>? = null
    private val source = Rect()
    private val expire = Runnable { buffer = null }
    val prepared get() = early?.isCompleted == true

    fun bind(newKey: Any?) {
        if (key === newKey) return
        discard()
        key = newKey
        schedule()
    }

    fun touch(down: Boolean) {
        touching = down
        if (!down) schedule()
    }

    fun schedule() {
        host.removeCallbacks(prepare)
        if (key != null && !touching && !host.busy && host.isShown && host.hasWindowFocus()) {
            host.postDelayed(prepare, 180L)
        }
    }

    private val prepare = Runnable {
        if (key == null || touching || !host.isShown || !host.hasWindowFocus() || !host.canPrepareSnapshot ||
            early != null || copying != null || bounds.isEmpty()
        ) return@Runnable
        source.set(bounds)
        early = request() ?: return@Runnable
        host.viewTreeObserver.addOnPreDrawListener(this)
    }

    override fun onPreDraw(): Boolean {
        discard()
        return true
    }

    private fun discard() {
        if (early == null) return
        early = null
        host.viewTreeObserver.removeOnPreDrawListener(this)
        expireSpare()
    }

    private fun expireSpare() {
        host.removeCallbacks(expire)
        host.postDelayed(expire, 5_000L)
    }

    override fun onConfigurationChanged(newConfig: Configuration) = clear()
    override fun onTrimMemory(level: Int) = clear()
    @Deprecated("Legacy memory pressure callback")
    override fun onLowMemory() = clear()

    fun clear() {
        host.removeCallbacks(prepare)
        discard()
        host.removeCallbacks(expire)
        buffer = null
    }

    suspend fun capture(allowEarly: Boolean): Bitmap? {
        val candidate = early
        if (allowEarly && candidate != null && source == bounds) {
            val result = candidate.await()
            if (result != null && early === candidate && source == bounds) {
                discard()
                return result
            }
        }
        discard()
        // PixelCopy cannot be cancelled. Even an abandoned copy must finish
        // before another request can write to the same bitmap.
        copying?.await()
        val fresh = request() ?: return null
        expireSpare()
        return fresh.await()
    }

    private fun request(): CompletableDeferred<Bitmap?>? {
        val window = host.context.findActivity()?.window ?: return null
        if (bounds.isEmpty) return null
        val result = CompletableDeferred<Bitmap?>()
        val scale = sqrt(readerSnapshotMaxPixels.toFloat() / bounds.width() / bounds.height()).coerceAtMost(1f)
        val w = (bounds.width() * scale).roundToInt().coerceAtLeast(1)
        val h = (bounds.height() * scale).roundToInt().coerceAtLeast(1)
        val bitmap = buffer?.takeIf { it.width == w && it.height == h } ?: createBitmap(w, h)
        buffer = bitmap
        host.removeCallbacks(expire)
        copying = result
        try {
            PixelCopy.request(window, Rect(bounds), bitmap, { status ->
                copying = null
                if (status != PixelCopy.SUCCESS && early === result) discard()
                result.complete(if (status == PixelCopy.SUCCESS) bitmap else null)
            }, host.handler)
        } catch (_: IllegalArgumentException) {
            copying = null
            expireSpare()
            return null
        }
        return result
    }
}
