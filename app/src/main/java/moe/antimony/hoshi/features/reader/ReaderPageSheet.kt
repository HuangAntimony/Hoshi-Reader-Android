package moe.antimony.hoshi.features.reader

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import kotlin.math.roundToInt

internal data class ReaderTurnPosition(val chapter: ReaderChapterPosition, val page: Int? = null)

@Composable
internal fun rememberReaderPageSheet(): ReaderPageSheet {
    val layer = rememberGraphicsLayer()
    return remember(layer) { ReaderPageSheet(layer) }
}

/** The sheet includes the focus controls and both margins. The embedded
 * WebView keeps its original layout, hit coordinates and pagination viewport. */
internal class ReaderPageSheet(val layer: GraphicsLayer) {
    val windowBounds = Rect()
    private val localBounds = Rect()
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var source: Bitmap? = null
    private var frame: ReaderPageTurnRenderer? = null
    private var drawing: SheetNode? = null
    private var recorded = false
    var position by mutableStateOf<ReaderTurnPosition?>(null)
    var hideBottomChrome by mutableStateOf(false)
    var host: ReaderPageTurnHost? = null

    fun freeze(snapshot: Bitmap) {
        source = snapshot
        drawing?.invalidateDraw()
    }

    fun drawFrame(renderer: ReaderPageTurnRenderer) {
        frame = renderer
        drawing?.invalidateDraw()
    }

    fun clear() {
        frame?.release()
        frame = null
        recorded = false
        source = null
        position = null
        hideBottomChrome = false
        drawing?.invalidateDraw()
    }

    val modifier = Modifier
        .onGloballyPositioned {
            val origin = it.positionInWindow()
            val size = it.size
            localBounds.set(0, 0, size.width, size.height)
            windowBounds.set(localBounds)
            windowBounds.offset(origin.x.roundToInt(), origin.y.roundToInt())
        }
        .pointerInput(this) {
            // Swallow the whole stream even when UP falls after settlement.
            // Body input stays with the native swipe recognizer for repeat turns.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val view = host ?: return@awaitEachGesture
                if (!view.busy || view.containsPageTouch(down.position.y)) return@awaitEachGesture
                down.consume()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
        .graphicsLayer()
        .then(SheetElement(this))
        .graphicsLayer()

    // The animator is already on the frame clock. Invalidate just the sheet
    // directly so Compose doesn't schedule a second frame to observe each pose.
    private data class SheetElement(val sheet: ReaderPageSheet) : ModifierNodeElement<SheetNode>() {
        override fun create() = SheetNode(sheet)
        override fun update(node: SheetNode) = node.bind(sheet)
        override fun InspectorInfo.inspectableProperties() { name = "readerPageSheet" }
    }

    private class SheetNode(var sheet: ReaderPageSheet) : Modifier.Node(), DrawModifierNode {
        override fun onAttach() { sheet.drawing = this }
        override fun onDetach() { sheet.drawing = null }
        fun bind(value: ReaderPageSheet) {
            sheet.drawing = null
            sheet = value
            if (isAttached) sheet.drawing = this
        }

        override fun ContentDrawScope.draw() {
            val snapshot = sheet.source
            val renderer = sheet.frame
            val canvas = drawContext.canvas.nativeCanvas
            when {
                renderer != null && renderer.usesDestinationLayer -> {
                    // The inner graphics layer retains the live WebView and
                    // controls. Record its reference once for the curl shader.
                    if (!sheet.recorded) {
                        sheet.layer.record { this@draw.drawContent() }
                        sheet.recorded = true
                    }
                    renderer.draw(canvas) { drawLayer(sheet.layer) }
                }
                renderer != null -> renderer.draw(canvas) { drawContent() }
                snapshot != null -> canvas.drawBitmap(snapshot, null, sheet.localBounds, sheet.paint)
                else -> drawContent()
            }
        }
    }
}
