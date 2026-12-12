package moe.antimony.hoshi.features.anki

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ReportProblem
import moe.antimony.hoshi.ui.HoshiAlertDialog as AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.settings.SettingsDetailScaffold
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsEditRow
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.SettingsSwitchRow
import moe.antimony.hoshi.features.settings.settingsSegment

@Composable
fun AnkiConnectView(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: AnkiViewModel = hiltViewModel()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsDetailScaffold(
        state = uiState.settingsPageState,
        onRetry = viewModel::retrySettings,
        title = stringResource(R.string.anki_connect_title),
        onClose = onClose,
        modifier = modifier,
    ) { innerPadding, state ->
        AnkiConnectSettings(
            uiState = state,
            onBackendChange = viewModel::updateBackendKind,
            onAddressChange = viewModel::updateAnkiConnectUrl,
            onApiKeyChange = viewModel::updateAnkiConnectApiKey,
            onForceSyncChange = viewModel::updateAnkiConnectForceSync,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Composable
internal fun AnkiConnectSettings(
    uiState: AnkiUiState,
    onBackendChange: (AnkiBackendKind) -> Unit,
    onAddressChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onForceSyncChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val settings = uiState.settings
    val enabled = settings.backendKind == AnkiBackendKind.AnkiConnect
    val showSetupWarning = shouldShowAnkiConnectSetupWarning(settings.backendKind)
    var editing by remember(uiState.profileId, enabled) { mutableStateOf<AnkiConnectField?>(null) }
    editing?.let { field ->
        AnkiConnectEditor(
            field = field,
            initialValue = if (field == AnkiConnectField.Address) settings.ankiConnectUrl else settings.ankiConnectApiKey,
            onDismiss = { editing = null },
            onSave = { value ->
                when (field) {
                    AnkiConnectField.Address -> onAddressChange(value.trim())
                    AnkiConnectField.ApiKey -> onApiKeyChange(value)
                }
                editing = null
            },
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            SettingsGroup {
                SettingsSwitchRow(
                    label = stringResource(R.string.anki_connect_use),
                    supportingText = stringResource(R.string.anki_connect_use_description),
                    checked = enabled,
                    onCheckedChange = {
                        onBackendChange(if (it) AnkiBackendKind.AnkiConnect else AnkiBackendKind.AnkiDroid)
                    },
                )
                if (showSetupWarning) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier
                            .settingsSegment()
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ReportProblem,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = stringResource(R.string.anki_connect_setup_warning_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Text(
                                text = stringResource(R.string.anki_connect_setup_warning_message),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }
        if (enabled) {
            item {
                SettingsGroup {
                    SettingsEditRow(
                        label = stringResource(R.string.anki_connect_address),
                        value = settings.ankiConnectUrl.ifBlank { stringResource(R.string.none) },
                        onEdit = { editing = AnkiConnectField.Address },
                    )
                    SettingsEditRow(
                        label = stringResource(R.string.anki_connect_api_key),
                        value = stringResource(
                            if (settings.ankiConnectApiKey.isEmpty()) R.string.none
                            else R.string.anki_connect_api_key_configured,
                        ),
                        onEdit = { editing = AnkiConnectField.ApiKey },
                    )
                    SettingsItem(
                        headlineContent = { Text(stringResource(R.string.anki_connect_connection)) },
                        supportingContent = { Text(uiState.ankiConnectStatusText()) },
                    )
                }
            }
            item {
                SettingsGroup {
                    SettingsSwitchRow(
                        label = stringResource(R.string.anki_connect_force_sync),
                        checked = settings.ankiConnectForceSync,
                        onCheckedChange = onForceSyncChange,
                    )
                }
            }
        }
    }
}

@Composable
internal fun AnkiUiState.ankiConnectStatusText(): String = when {
    isConnectingAnkiConnect -> stringResource(R.string.anki_connect_connecting)
    isAnkiConnectReachable -> stringResource(R.string.anki_connect_connected)
    else -> ankiConnectMessage?.asString() ?: stringResource(R.string.anki_connect_not_connected)
}

private enum class AnkiConnectField { Address, ApiKey }

@Composable
private fun AnkiConnectEditor(
    field: AnkiConnectField,
    initialValue: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val input = remember(field) { TextFieldState(initialValue) }
    val isAddress = field == AnkiConnectField.Address
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isAddress) R.string.anki_connect_address else R.string.anki_connect_api_key)) },
        text = {
            if (isAddress) {
                OutlinedTextField(
                    state = input,
                    label = { Text(stringResource(R.string.anki_connect_url)) },
                    placeholder = { Text("https://anki.example.com:8765") },
                    supportingText = { Text(stringResource(R.string.anki_connect_address_help)) },
                    lineLimits = hoshiSingleLineTextFieldLineLimits(),
                    colors = hoshiOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                OutlinedSecureTextField(
                    state = input,
                    label = { Text(stringResource(R.string.anki_connect_api_key)) },
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    colors = hoshiOutlinedTextFieldColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(input.text.toString()) }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

internal fun shouldShowAnkiConnectSetupWarning(backendKind: AnkiBackendKind): Boolean =
    backendKind == AnkiBackendKind.AnkiDroid
