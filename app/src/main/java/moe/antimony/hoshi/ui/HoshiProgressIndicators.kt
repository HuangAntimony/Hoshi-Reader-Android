package moe.antimony.hoshi.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.WavyProgressIndicatorDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

internal const val LoadingIndicatorDelayMillis = 200

// Only delay feedback. Completion removes the call and cancels the timer.
@Composable
internal fun loadingIndicatorDue(): Boolean = produceState(false) {
    delay(LoadingIndicatorDelayMillis.toLong())
    value = true
}.value

@Composable
internal fun HoshiPageLoading(alreadyWaited: Boolean = false) {
    if (!alreadyWaited && !loadingIndicatorDue()) return
    if (LocalHoshiEInkMode.current) Text(stringResource(R.string.loading))
    else HoshiLoadingIndicator(alreadyWaited = true)
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun HoshiLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    alreadyWaited: Boolean = false,
) {
    if (!alreadyWaited && !loadingIndicatorDue()) {
        Spacer(modifier.size(LoadingIndicatorDefaults.ContainerWidth, LoadingIndicatorDefaults.ContainerHeight))
    } else if (LocalHoshiEInkMode.current) {
        Icon(Icons.Rounded.HourglassTop, null, modifier.size(24.dp), tint = color)
    } else {
        LoadingIndicator(modifier = modifier, color = color)
    }
}

@Composable
internal fun HoshiLinearProgressIndicator(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
    color: Color = MaterialTheme.colorScheme.primary,
    active: Boolean = true,
    alreadyWaited: Boolean = false,
) {
    // The timer belongs to the transfer, including when the total becomes known.
    val show = alreadyWaited || !active || loadingIndicatorDue()
    val ink = LocalHoshiEInkMode.current
    when {
        progress == null && (!active || ink) -> Unit
        !show -> Spacer(modifier.height(WavyProgressIndicatorDefaults.LinearContainerHeight))
        progress == null -> LinearWavyProgressIndicator(modifier = modifier, color = color)
        !active || ink ->
            LinearProgressIndicator(progress = progress, modifier = modifier, color = color)
        else -> LinearWavyProgressIndicator(progress = progress, modifier = modifier, color = color)
    }
}
