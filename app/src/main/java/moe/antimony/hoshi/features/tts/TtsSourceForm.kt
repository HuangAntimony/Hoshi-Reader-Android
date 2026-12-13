package moe.antimony.hoshi.features.tts

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.reader.ReaderSheetErrorMessage
import moe.antimony.hoshi.features.settings.SettingsActionRow
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsPageMargin
import moe.antimony.hoshi.features.settings.settingsSegment
import moe.antimony.hoshi.ui.HoshiSaveButton
import moe.antimony.hoshi.ui.HoshiLoadingIndicator
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiTextSelectionColors
import moe.antimony.hoshi.ui.theme.hoshiContainerBorder
import moe.antimony.hoshi.ui.theme.hoshiSurfaces

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TtsSourceForm(
    title: String,
    enabled: Boolean,
    testing: Boolean,
    verified: Boolean,
    failure: TtsError?,
    onBack: () -> Unit,
    onTest: () -> Unit,
    onSave: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = SettingsPageMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back))
            }
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = SettingsPageMargin, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
            content = content,
        )
        HorizontalDivider(color = hoshiSurfaces.divider)
        Column(
            Modifier.fillMaxWidth().padding(horizontal = SettingsPageMargin, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (failure != null) {
                ReaderSheetErrorMessage(failure.message.asString(), Modifier.heightIn(max = 120.dp))
            } else if (verified) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.tts_connection_success), style = MaterialTheme.typography.bodyMedium)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = onTest, enabled = enabled, modifier = Modifier.weight(1.4f),
                    shapes = ButtonDefaults.shapes(), border = hoshiContainerBorder(), elevation = null,
                ) {
                    if (testing) {
                        HoshiLoadingIndicator(Modifier.size(18.dp), color = LocalContentColor.current)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(stringResource(R.string.tts_test_connection))
                }
                HoshiSaveButton(onClick = onSave, enabled = enabled, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun TtsSourceField(
    @StringRes label: Int,
    value: String,
    enabled: Boolean,
    type: KeyboardType = KeyboardType.Text,
    multiline: Boolean = false,
    supportingText: String? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    TextField(
        value = value, onValueChange = onChange, modifier = Modifier.settingsSegment(),
        enabled = enabled, label = { Text(stringResource(label)) },
        singleLine = !multiline, minLines = if (multiline) 2 else 1, maxLines = if (multiline) 6 else 1,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = trailingIcon,
        supportingText = supportingText?.let { { Text(it) } },
        colors = ttsFormFieldColors(),
    )
}

@Composable
internal fun ttsFormFieldColors(): TextFieldColors = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent, errorContainerColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
    cursorColor = hoshiSurfaces.content, selectionColors = hoshiTextSelectionColors(),
)

@Composable
internal fun TtsDeleteRow(@StringRes label: Int, enabled: Boolean, onClick: () -> Unit) {
    SettingsActionRow(
        label = stringResource(label), enabled = enabled, color = MaterialTheme.colorScheme.error,
        trailingIcon = Icons.Rounded.Delete, onClick = onClick,
    )
}
