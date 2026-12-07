package moe.antimony.hoshi.features.audio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.HoshiAlertDialog
import moe.antimony.hoshi.ui.HoshiButton
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.ui.withErrorDetails

@Composable
internal fun AudioSourceEditor(
    onDismiss: () -> Unit,
    onSave: suspend (AudioSource) -> Boolean,
) {
    val name = rememberTextFieldState()
    val url = rememberTextFieldState()
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var rejectedUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var saveError by remember { mutableStateOf<UiText?>(null) }
    val duplicate = rejectedUrl == url.text.toString().trim()

    HoshiAlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text(stringResource(R.string.audio_add_source)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    state = name,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                    label = { Text(stringResource(R.string.audio_name)) },
                    colors = hoshiOutlinedTextFieldColors(),
                    lineLimits = hoshiSingleLineTextFieldLineLimits(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                )
                OutlinedTextField(
                    state = url,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                    label = { Text(stringResource(R.string.audio_url)) },
                    supportingText = {
                        Text(stringResource(if (duplicate) R.string.audio_source_duplicate_url else R.string.audio_yomitan_json_supported))
                    },
                    isError = duplicate,
                    colors = hoshiOutlinedTextFieldColors(),
                    lineLimits = hoshiSingleLineTextFieldLineLimits(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                )
                saveError?.let { ErrorDetailsText(it.asString()) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text(stringResource(R.string.action_cancel)) }
        },
        confirmButton = {
            HoshiButton(
                enabled = !saving && name.text.isNotBlank() && url.text.isNotBlank(),
                onClick = {
                    val source = AudioSource(name = name.text.toString().trim(), url = url.text.toString().trim())
                    saving = true
                    saveError = null
                    scope.launch {
                        try {
                            if (onSave(source)) onDismiss() else rejectedUrl = source.url
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            saveError = UiText.Resource(R.string.audio_source_add_failed).withErrorDetails(error)
                        } finally {
                            saving = false
                        }
                    }
                },
            ) {
                Text(stringResource(R.string.action_save))
            }
        },
    )
}
