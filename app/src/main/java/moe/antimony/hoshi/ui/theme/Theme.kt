package moe.antimony.hoshi.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private object HoshiInkMotion : MotionScheme {
    override fun <T> defaultSpatialSpec() = snap<T>()
    override fun <T> fastSpatialSpec() = snap<T>()
    override fun <T> slowSpatialSpec() = snap<T>()
    override fun <T> defaultEffectsSpec() = snap<T>()
    override fun <T> fastEffectsSpec() = snap<T>()
    override fun <T> slowEffectsSpec() = snap<T>()
}

private val DarkColorScheme = darkColorScheme(
    primary = Purple80,
    secondary = PurpleGrey80,
    tertiary = Pink80
)

private val LightColorScheme = lightColorScheme(
    primary = Purple40,
    secondary = PurpleGrey40,
    tertiary = Pink40

    /* Other default colors to override
    background = Color(0xFFFFFBFE),
    surface = Color(0xFFFFFBFE),
    onPrimary = Color.White,
    onSecondary = Color.White,
    onTertiary = Color.White,
    onBackground = Color(0xFF1C1B1F),
    onSurface = Color(0xFF1C1B1F),
    */
)

val LocalHoshiEInkMode = staticCompositionLocalOf { false }
val LocalHoshiDarkTheme = staticCompositionLocalOf { false }

internal fun hoshiColorScheme(
    darkTheme: Boolean,
    eInkMode: Boolean,
    accentSeed: Long? = null,
    systemColorScheme: ColorScheme? = null,
): ColorScheme {
    if (eInkMode) return eInkColorScheme(dark = darkTheme)
    val source = when {
        accentSeed != null -> hoshiSeedColorScheme(accentSeed, darkTheme)
        systemColorScheme != null -> systemColorScheme
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    return source.withHoshiSurfaceColors(darkTheme)
}

private fun eInkColorScheme(dark: Boolean) = if (dark) {
    pureColorScheme(
        background = Color.Black,
        content = Color.White,
        inverseBackground = Color.White,
        inverseContent = Color.Black,
    )
} else {
    pureColorScheme(
        background = Color.White,
        content = Color.Black,
        inverseBackground = Color.Black,
        inverseContent = Color.White,
    )
}

private fun pureColorScheme(
    background: Color,
    content: Color,
    inverseBackground: Color,
    inverseContent: Color,
) = lightColorScheme(
    primary = content,
    onPrimary = background,
    primaryContainer = content,
    onPrimaryContainer = background,
    inversePrimary = inverseContent,
    secondary = content,
    onSecondary = background,
    secondaryContainer = content,
    onSecondaryContainer = background,
    tertiary = content,
    onTertiary = background,
    tertiaryContainer = content,
    onTertiaryContainer = background,
    background = background,
    onBackground = content,
    surface = background,
    onSurface = content,
    surfaceVariant = background,
    onSurfaceVariant = content,
    surfaceTint = Color.Transparent,
    inverseSurface = inverseBackground,
    inverseOnSurface = inverseContent,
    error = content,
    onError = background,
    errorContainer = content,
    onErrorContainer = background,
    outline = content,
    outlineVariant = content,
    scrim = content,
    surfaceBright = background,
    surfaceContainer = background,
    surfaceContainerHigh = background,
    surfaceContainerHighest = background,
    surfaceContainerLow = background,
    surfaceContainerLowest = background,
    surfaceDim = background,
    primaryFixed = content,
    primaryFixedDim = content,
    onPrimaryFixed = background,
    onPrimaryFixedVariant = background,
    secondaryFixed = content,
    secondaryFixedDim = content,
    onSecondaryFixed = background,
    onSecondaryFixedVariant = background,
    tertiaryFixed = content,
    tertiaryFixedDim = content,
    onTertiaryFixed = background,
    onTertiaryFixedVariant = background,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HoshiReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    systemDarkTheme: Boolean = isSystemInDarkTheme(),
    eInkMode: Boolean = false,
    useDarkSystemBarIcons: Boolean = !darkTheme,
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    accentSeed: Long? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val systemColorScheme = if (dynamicColor && !eInkMode && accentSeed == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else null
    val colorScheme = remember(darkTheme, eInkMode, accentSeed, systemColorScheme) {
        hoshiColorScheme(darkTheme, eInkMode, accentSeed, systemColorScheme)
    }

    SideEffect {
        val activity = context.findActivity() ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(activity.window, view)
        controller.isAppearanceLightStatusBars = useDarkSystemBarIcons
        controller.isAppearanceLightNavigationBars = useDarkSystemBarIcons
    }

    CompositionLocalProvider(
        LocalSystemDarkTheme provides systemDarkTheme,
        LocalHoshiEInkMode provides eInkMode,
        LocalHoshiDarkTheme provides darkTheme,
        LocalOverscrollFactory provides null,
        LocalRippleConfiguration provides if (eInkMode) null else LocalRippleConfiguration.current,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            motionScheme = if (eInkMode) HoshiInkMotion else MotionScheme.expressive(),
            typography = Typography,
            content = content
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
