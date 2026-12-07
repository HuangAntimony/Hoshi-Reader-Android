package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.VerticalAlignmentLine
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp

private val ThumbCenter = VerticalAlignmentLine(::minOf)

@Composable
internal fun ReaderSheetSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    colors: SliderColors,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    if (!LocalReaderSheetTabContent.current) {
        Slider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished,
            colors = colors,
        )
        return
    }
    val slider = remember(steps, valueRange) { SliderState(value, steps, valueRange) }
    slider.value = value
    val interactions = remember { MutableInteractionSource() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var sliderWidth by remember { mutableIntStateOf(0) }
    var thumbWidth by remember { mutableIntStateOf(0) }

    fun tapTrack(x: Float) {
        val trackWidth = sliderWidth - thumbWidth
        if (trackWidth <= 0) return
        val distance = if (rtl) sliderWidth - x else x
        val fraction = ((distance - thumbWidth / 2f) / trackWidth).coerceIn(0f, 1f)
        val previous = slider.value
        slider.value = lerp(valueRange.start, valueRange.endInclusive, fraction)
        if (slider.value != previous) onValueChange(slider.value)
        onValueChangeFinished?.invoke()
    }

    Layout(modifier = modifier, content = {
        Slider(
            state = slider,
            enabled = enabled,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            interactionSource = interactions,
            colors = colors,
            thumb = {
                SliderDefaults.Thumb(
                    interactionSource = interactions,
                    enabled = enabled,
                    colors = colors,
                    modifier = Modifier.layout { measurable, constraints ->
                        val thumb = measurable.measure(constraints)
                        thumbWidth = thumb.width
                        layout(thumb.width, thumb.height, mapOf(ThumbCenter to thumb.width / 2)) {
                            thumb.place(0, 0)
                        }
                    },
                )
            },
        )
        TrackTapArea { x, _ -> tapTrack(x) }
        TrackTapArea { x, width -> tapTrack(sliderWidth - width + x) }
    }) { children, constraints ->
        val control = children[0].measure(constraints)
        sliderWidth = control.width
        val center = control[ThumbCenter]
        val radius = 24.dp.roundToPx()
        val leftWidth = (center - radius).coerceIn(0, control.width)
        val rightStart = (center + radius).coerceIn(0, control.width)
        val left = children[1].measure(Constraints.fixed(leftWidth, control.height))
        val right = children[2].measure(Constraints.fixed(control.width - rightStart, control.height))
        layout(control.width, control.height) {
            control.place(0, 0)
            // A down inside the gap goes directly to Material's thumb. Outside it the pager
            // and vertical list can take a drag, even when it later crosses the thumb.
            if (enabled && left.width > 0) left.place(0, 0)
            if (enabled && right.width > 0) right.place(rightStart, 0)
        }
    }
}

@Composable
private fun TrackTapArea(onTap: (x: Float, width: Int) -> Unit) {
    val currentOnTap by rememberUpdatedState(onTap)
    Spacer(Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val slop = viewConfiguration.touchSlop
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.singleOrNull() ?: break
                if (change.id != down.id || change.isConsumed ||
                    change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis ||
                    (change.position - down.position).getDistance() > slop ||
                    change.historical.any { (it.position - down.position).getDistance() > slop }
                ) break
                if (!change.pressed) {
                    change.consume()
                    currentOnTap(down.position.x, size.width)
                    break
                }
            }
        }
    })
}
