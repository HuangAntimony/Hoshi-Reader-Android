package moe.antimony.hoshi.features.reader

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode
import moe.antimony.hoshi.ui.theme.LocalSystemDarkTheme

private data class FabTones(val container: Color, val close: Color, val onClose: Color)

private val builtInTones = mapOf(
    (Color.White to Color.Black) to FabTones(Color(0xFFF1F1F1), Color(0xFF565656), Color(0xFFF8F8F8)),
    (Color.Black to Color.White) to FabTones(Color(0xFF292929), Color(0xFFBCBCBC), Color(0xFF1B1B1B)),
    (Color(0xFFF2E2C9) to Color(0xFF332A1B)) to FabTones(Color(0xFFF8F0E2), Color(0xFF655541), Color(0xFFF8F0E2)),
    (Color(0xFF17150F) to Color(0xFFF2E2C9)) to FabTones(Color(0xFF322D24), Color(0xFFCAB798), Color(0xFF29231A)),
)

@Composable
internal fun rememberReaderFabColorScheme(settings: ReaderSettings): ColorScheme {
    val scheme = MaterialTheme.colorScheme
    if (LocalHoshiEInkMode.current || settings.eInkMode) return scheme
    val systemDark = LocalSystemDarkTheme.current
    val page = settings.backgroundColor(systemDark)
    val text = settings.textColor(systemDark)
    return remember(scheme, page, text) {
        val paper = Color(page).compositeOver(scheme.surface)
        val ink = Color(text).compositeOver(paper)
        val tones = builtInTones[paper to ink] ?: customFabTones(paper, ink)
        scheme.copy(
            primaryContainer = tones.container,
            onPrimaryContainer = ink.readableOn(tones.container),
            primary = tones.close,
            onPrimary = tones.onClose.readableOn(tones.close),
        )
    }
}

private fun customFabTones(paper: Color, ink: Color): FabTones {
    val page = Hct.fromInt(paper.toArgb())
    val darkPaper = page.tone < 50
    val containerTone = if (darkPaper) page.tone + 10 else (page.tone + 4).coerceAtMost(96.0)
    val container = Color(Hct.from(page.hue, page.chroma * (if (darkPaper) 1.0 else 0.6), containerTone).toInt())
    val accent = Hct.fromInt(lerp(paper, ink, 0.65f).toArgb())
    val close = Color(Hct.from(accent.hue, maxOf(page.chroma, accent.chroma), if (darkPaper) 75.0 else 39.0).toInt())
    return FabTones(container, close, if (darkPaper) paper else container)
}

private fun Color.readableOn(background: Color): Color {
    val foregroundLuminance = luminance()
    val backgroundLuminance = background.luminance()
    val contrast = (maxOf(foregroundLuminance, backgroundLuminance) + 0.05f) /
        (minOf(foregroundLuminance, backgroundLuminance) + 0.05f)
    if (contrast >= 4.5f) return this
    val blackContrast = (backgroundLuminance + 0.05f) / 0.05f
    val whiteContrast = 1.05f / (backgroundLuminance + 0.05f)
    return if (blackContrast >= whiteContrast) Color.Black else Color.White
}
