package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import moe.antimony.hoshi.ui.HoshiLoadingIndicator

@Composable
internal fun ReaderLoadingPage(
    backgroundColor: Color,
    modifier: Modifier = Modifier,
) {
    val indicatorColor = if (backgroundColor.luminance() > 0.5f) {
        Color.Black
    } else {
        Color.White
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        event.changes.forEach { it.consume() }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        HoshiLoadingIndicator(color = indicatorColor.copy(alpha = 0.62f))
    }
}
