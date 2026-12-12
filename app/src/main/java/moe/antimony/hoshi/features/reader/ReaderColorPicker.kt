package moe.antimony.hoshi.features.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.round
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.theme.LocalHoshiEInkMode

@Composable
internal fun ReaderColorSettingRow(
    label: String,
    color: Long,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    SettingsItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(color.toReaderColorHexInput(includeAlpha = color.readerColorAlpha() != 0xFF)) },
        trailingContent = { ReaderColorSwatch(Color(color)) },
        enabled = enabled,
        onClick = onClick,
    )
}

private val colorPickerRing = Brush.sweepGradient(
    listOf(
        Color(0xFFFF5252), Color(0xFFDA42CD), Color(0xFF6558FF), Color(0xFF37C8FF),
        Color(0xFF36D88C), Color(0xFFA6E443), Color(0xFFFFD444), Color(0xFFFF5252),
    ),
)

@Composable
private fun ReaderColorSwatch(color: Color) {
    val ringWidth = 2.5.dp
    val ring = if (LocalHoshiEInkMode.current) SolidColor(MaterialTheme.colorScheme.outline) else colorPickerRing
    Box(
        Modifier.size(28.dp)
            .border(ringWidth, ring, CircleShape)
            .padding(ringWidth + 1.dp)
            .background(color, CircleShape),
    )
}

@Composable
internal fun ReaderColorPickerDialog(
    title: String,
    initialColor: Long,
    defaultColor: Long,
    onColorChange: (Long) -> Unit,
    onDismiss: () -> Unit,
    previewBorderColor: Color? = null,
    cursorColor: Color? = null,
) {
    var draftColor by remember(initialColor) { mutableStateOf(initialColor) }
    var hexInput by remember(initialColor) {
        mutableStateOf(initialColor.toReaderColorHexInput(includeAlpha = initialColor.readerColorAlpha() != 0xFF))
    }
    val parsedColor = readerColorFromHexInput(hexInput)
    val inputError = hexInput.isNotBlank() && parsedColor == null
    val colorScheme = MaterialTheme.colorScheme

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { value ->
                        hexInput = value
                        readerColorFromHexInput(value)?.let { draftColor = it }
                    },
                    label = { Text(stringResource(R.string.reader_appearance_color_hex)) },
                    trailingIcon = {
                        Surface(
                            modifier = Modifier.size(32.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = Color(draftColor),
                            border = BorderStroke(1.dp, previewBorderColor ?: colorScheme.outlineVariant),
                        ) {}
                    },
                    singleLine = true,
                    isError = inputError,
                    supportingText = if (inputError) {
                        { Text(stringResource(R.string.reader_appearance_color_invalid)) }
                    } else {
                        null
                    },
                    colors = hoshiOutlinedTextFieldColors(cursorColor = cursorColor ?: colorScheme.onSurface),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                ReaderColorChannelSlider(
                    label = stringResource(R.string.reader_appearance_color_alpha),
                    value = draftColor.readerColorAlpha(),
                    onValueChange = { value ->
                        draftColor = draftColor.withReaderColorAlpha(value)
                        hexInput = draftColor.toReaderColorHexInput(includeAlpha = true)
                    },
                )
                ReaderColorChannelSlider(
                    label = stringResource(R.string.reader_appearance_color_red),
                    value = draftColor.readerColorRed(),
                    onValueChange = { value ->
                        draftColor = draftColor.withReaderColorRed(value)
                        hexInput = draftColor.toReaderColorHexInput(includeAlpha = draftColor.readerColorAlpha() != 0xFF)
                    },
                )
                ReaderColorChannelSlider(
                    label = stringResource(R.string.reader_appearance_color_green),
                    value = draftColor.readerColorGreen(),
                    onValueChange = { value ->
                        draftColor = draftColor.withReaderColorGreen(value)
                        hexInput = draftColor.toReaderColorHexInput(includeAlpha = draftColor.readerColorAlpha() != 0xFF)
                    },
                )
                ReaderColorChannelSlider(
                    label = stringResource(R.string.reader_appearance_color_blue),
                    value = draftColor.readerColorBlue(),
                    onValueChange = { value ->
                        draftColor = draftColor.withReaderColorBlue(value)
                        hexInput = draftColor.toReaderColorHexInput(includeAlpha = draftColor.readerColorAlpha() != 0xFF)
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !inputError,
                onClick = { onColorChange(parsedColor ?: draftColor) },
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(
                    onClick = {
                        draftColor = defaultColor
                        hexInput = defaultColor.toReaderColorHexInput(includeAlpha = defaultColor.readerColorAlpha() != 0xFF)
                    },
                ) {
                    Text(stringResource(R.string.action_reset))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}

@Composable
internal fun ReaderColorChannelSlider(
    label: String,
    value: Int,
    enabled: Boolean = true,
    onValueChange: (Int) -> Unit,
) {
    val style = MaterialTheme.typography.bodyMedium
    val labelWidth = with(LocalDensity.current) { 48.sp.toDp() }
    val valueWidth = with(LocalDensity.current) { 30.sp.toDp() }
    val state = remember { SliderState(value.toFloat(), 254, 0f..255f) }
    state.value = value.toFloat()
    val slider: @Composable (Modifier) -> Unit = { modifier ->
        Slider(
            modifier = modifier,
            state = state,
            onValueChange = { onValueChange(round(it).toInt()) },
            enabled = enabled,
            colors = readerSliderColorsWithoutTicks(),
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= labelWidth + valueWidth + 112.dp) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(label, modifier = Modifier.width(labelWidth), style = style)
                slider(Modifier.weight(1f))
                Text(value.toString(), modifier = Modifier.width(valueWidth), style = style, textAlign = TextAlign.End)
            }
        } else {
            Column {
                Row(Modifier.fillMaxWidth()) {
                    Text(label, modifier = Modifier.weight(1f), style = style)
                    Text(value.toString(), style = style)
                }
                slider(Modifier.fillMaxWidth())
            }
        }
    }
}
