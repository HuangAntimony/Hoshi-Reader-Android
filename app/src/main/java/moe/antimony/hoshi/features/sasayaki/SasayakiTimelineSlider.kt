package moe.antimony.hoshi.features.sasayaki

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.features.reader.ReaderAudioPlayButtonSize
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

// The SystemUI media timeline pairs these dimensions with a 48dp play button.
private val TimelineScale = ReaderAudioPlayButtonSize / 48.dp
private val PlayedStroke = 2.dp * TimelineScale

@Composable
internal fun SasayakiTimelineSlider(
    state: SliderState,
    enabled: Boolean,
    showWave: Boolean,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val color = LocalContentColor.current
    Slider(
        state = state,
        enabled = enabled,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        thumb = {
            Spacer(
                Modifier.size(width = 4.dp * TimelineScale, height = 16.dp * TimelineScale)
                    .background(if (enabled) color else Color.Transparent, CircleShape),
            )
        },
        track = {
            WaveTrack(state, if (enabled) color else SliderDefaults.colors().disabledActiveTrackColor, showWave)
        },
    )
}

@Composable
private fun WaveTrack(state: SliderState, color: Color, showWave: Boolean) {
    val ink = LocalHoshiEInkMode.current
    val phase = remember { Animatable(0f) }
    LaunchedEffect(showWave, ink) {
        if (showWave && !ink) {
            // Cancellation leaves the last drawn phase in place throughout the amplitude decay.
            val start = phase.value % 1f
            phase.snapTo(start)
            phase.animateTo(start + 1f, infiniteRepeatable(tween(2500, easing = LinearEasing)))
        }
    }
    val targetAmplitude = if (showWave) 1f else 0f
    val animatedAmplitude = if (ink) null else animateFloatAsState(
        targetValue = targetAmplitude,
        animationSpec = tween(if (showWave) 800 else 550),
        label = "Audiobook wave amplitude",
    )
    Spacer(
        Modifier.fillMaxWidth().height(5.dp * TimelineScale).drawWithCache {
            val wavelength = (20.dp * TimelineScale).toPx()
            val stroke = Stroke(width = PlayedStroke.toPx(), cap = StrokeCap.Round)
            val controlHeight = (size.height - stroke.width) * (animatedAmplitude?.value ?: targetAmplitude)
            val trackColor = color.copy(alpha = color.alpha * 0.3f)
            val centerY = size.height / 2f
            val path = Path().apply {
                moveTo(0f, centerY)
                var x = 0f
                var dy = controlHeight
                while (controlHeight > 0f && x < size.width + wavelength) {
                    quadraticTo(x + wavelength / 4f, centerY + dy, x + wavelength / 2f, centerY)
                    x += wavelength / 2f
                    dy = -dy
                }
            }
            onDrawBehind {
                val position = Offset(size.width * state.coercedValueAsFraction, center.y)
                scale(scaleX = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, scaleY = 1f) {
                    if (position.x < size.width) {
                        drawLine(trackColor, position, Offset(size.width, center.y), stroke.width, StrokeCap.Round)
                    }
                    if (position.x > 0f) {
                        if (controlHeight == 0f) {
                            drawLine(color, Offset(0f, center.y), position, stroke.width, StrokeCap.Round)
                        } else {
                            clipRect(right = position.x) {
                                val offset = if (ink) 0f else (phase.value % 1f) * wavelength
                                translate(left = -offset) {
                                    drawPath(path, color, style = stroke)
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}
