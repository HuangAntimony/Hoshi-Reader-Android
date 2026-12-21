package moe.antimony.hoshi.features.settings

import android.content.ClipData
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.features.dictionary.DictionaryDeepLinkDestination
import moe.antimony.hoshi.features.dictionary.DictionaryDeepLinkRequest
import moe.antimony.hoshi.features.dictionary.ProcessTextLookupActivity
import moe.antimony.hoshi.profiles.ProfileState
import moe.antimony.hoshi.ui.hoshiContentKeyboardOptions
import moe.antimony.hoshi.ui.hoshiOutlinedTextFieldColors
import moe.antimony.hoshi.ui.hoshiSingleLineTextFieldLineLimits
import moe.antimony.hoshi.ui.withErrorDetails

@Composable
internal fun ExternalLookupView(
    profileState: ProfileState,
    onClose: () -> Unit,
    openLink: (Intent) -> Unit = LocalContext.current::startActivity,
) {
    val context = LocalContext.current
    val appLabel = remember(context) { context.applicationInfo.loadLabel(context.packageManager) }
    val clipboard = LocalClipboard.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val title = stringResource(R.string.advanced_external_lookup)
    val testFailed = stringResource(R.string.external_lookup_test_failed)
    val copyFailed = stringResource(R.string.external_lookup_copy_failed)
    StaticSettingsDetailScaffold(
        title = title,
        onClose = onClose,
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(SettingsPagePadding),
            verticalArrangement = Arrangement.spacedBy(SettingsGroupSpacing),
        ) {
            LookupUrlBuilder(profileState, onTest = { url ->
                try {
                    openLink(Intent(context, ProcessTextLookupActivity::class.java).apply {
                        action = Intent.ACTION_VIEW
                        data = url.toUri()
                    })
                } catch (error: Exception) {
                    val message = testFailed.withErrorDetails(error)
                    scope.launch { snackbar.showSnackbar(message) }
                }
            }) { url ->
                scope.launch {
                    try {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(title, url)))
                        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                            Toast.makeText(context, R.string.external_lookup_copied, Toast.LENGTH_SHORT).show()
                        }
                    } catch (error: Exception) {
                        snackbar.showSnackbar(copyFailed.withErrorDetails(error))
                    }
                }
            }
            SettingsSection(
                title = stringResource(R.string.external_lookup_parameters),
                footer = stringResource(R.string.external_lookup_template_hint),
            ) {
                LookupHint(DictionaryDeepLinkRequest.TextParameter, stringResource(R.string.external_lookup_text_hint))
                LookupHint(DictionaryDeepLinkRequest.ModeParameter, stringResource(R.string.external_lookup_mode_hint))
                LookupHint(DictionaryDeepLinkRequest.ProfileParameter, stringResource(R.string.external_lookup_profile_hint))
            }
            SettingsSection(
                title = stringResource(R.string.external_lookup_actions),
                footer = stringResource(R.string.external_lookup_actions_hint),
            ) {
                LookupHint(
                    stringResource(R.string.external_lookup_selection),
                    stringResource(R.string.external_lookup_selection_hint, stringResource(R.string.process_text_lookup_label)),
                )
                LookupHint(
                    stringResource(R.string.action_share),
                    stringResource(R.string.external_lookup_share_hint, appLabel),
                )
                LookupHint(
                    stringResource(R.string.external_lookup_translate),
                    stringResource(R.string.external_lookup_translate_hint, appLabel),
                )
            }
        }
    }
}

@Composable
private fun LookupUrlBuilder(profileState: ProfileState, onTest: (String) -> Unit, onCopy: (String) -> Unit) {
    val query = rememberTextFieldState(initialText = stringResource(R.string.external_lookup_example))
    var openInApp by rememberSaveable { mutableStateOf(false) }
    var profileId by rememberSaveable { mutableStateOf<String?>(null) }
    val profile = profileId?.let(profileState::profileById)
    val contentLanguageProfile = profile?.contentLanguageProfile ?: profileState.effectiveContentLanguageProfile
    val text = query.text.toString()
    val blank = text.isBlank()
    val destination = if (blank || openInApp) {
        DictionaryDeepLinkDestination.MainApp
    } else {
        DictionaryDeepLinkDestination.Overlay
    }
    val url = remember(text, destination, profile?.id) {
        DictionaryDeepLinkRequest(text, destination, profile?.id).toUrl()
    }

    SettingsSection(title = stringResource(R.string.external_lookup_builder)) {
        Box(Modifier.settingsSegment().padding(horizontal = SettingsPageMargin, vertical = 12.dp)) {
            OutlinedTextField(
                state = query,
                modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.external_lookup_query)) },
                lineLimits = hoshiSingleLineTextFieldLineLimits(),
                keyboardOptions = hoshiContentKeyboardOptions(contentLanguageProfile, ImeAction.Done),
                colors = hoshiOutlinedTextFieldColors(),
                trailingIcon = {
                    if (text.isNotEmpty()) {
                        IconButton(onClick = { query.clearText() }) {
                            Icon(Icons.Rounded.Clear, stringResource(R.string.action_clear))
                        }
                    }
                },
            )
        }
        val follow = stringResource(R.string.external_lookup_follow_profile)
        SettingsMenuRow(
            label = stringResource(R.string.bookshelf_profile),
            value = profile?.name ?: follow,
            options = listOf(null) + profileState.profiles,
            isSelected = { it?.id == profile?.id },
            itemLabel = { it?.name ?: follow },
            itemSupportingText = { item ->
                if (item == null) profileState.effectiveProfile.name else stringResource(item.contentLanguageProfile.displayNameRes)
            },
            onSelect = { profileId = it?.id },
        )
        SettingsSwitchRow(
            label = stringResource(R.string.external_lookup_in_app),
            checked = destination == DictionaryDeepLinkDestination.MainApp,
            enabled = !blank,
            supportingText = stringResource(
                when {
                    blank -> R.string.external_lookup_empty_hint
                    openInApp -> R.string.external_lookup_app_hint
                    else -> R.string.external_lookup_popup_hint
                },
            ),
            onCheckedChange = { openInApp = it },
        )
        SettingsActionRow(
            label = stringResource(R.string.external_lookup_copy),
            supportingContent = { Text(url, fontFamily = FontFamily.Monospace) },
            trailingIcon = Icons.Rounded.ContentCopy,
            onClick = { onCopy(url) },
        )
        SettingsActionRow(
            label = stringResource(R.string.external_lookup_test),
            supportingContent = if (blank) null else ({ Text(stringResource(R.string.external_lookup_test_hint)) }),
            trailingIcon = Icons.Rounded.PlayArrow,
            onClick = { onTest(url) },
        )
    }
}

@Composable
private fun LookupHint(label: String, hint: String) {
    SettingsItem(headlineContent = { Text(label) }, supportingContent = { Text(hint) })
}
