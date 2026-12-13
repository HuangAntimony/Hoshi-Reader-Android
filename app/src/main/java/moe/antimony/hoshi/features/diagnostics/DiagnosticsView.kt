package moe.antimony.hoshi.features.diagnostics

import moe.antimony.hoshi.ui.theme.hoshiSurfaces
import android.content.Intent
import android.net.Uri
import android.content.ClipData
import android.content.ClipDescription
import android.os.Build
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import moe.antimony.hoshi.features.settings.SettingsContent
import moe.antimony.hoshi.features.settings.SettingsGroupSpacing
import moe.antimony.hoshi.features.settings.SettingsLoadState
import moe.antimony.hoshi.features.settings.SettingsPagePadding
import moe.antimony.hoshi.features.settings.StaticSettingsDetailScaffold
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.io.OutputStream
import java.text.DateFormat
import java.util.Date
import moe.antimony.hoshi.ui.withErrorDetails
import moe.antimony.hoshi.ui.HoshiAlertDialog
import androidx.compose.material3.TextButton
import kotlinx.coroutines.launch
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.ErrorDetailsText
import moe.antimony.hoshi.ui.asString
import moe.antimony.hoshi.features.settings.SectionTitle
import moe.antimony.hoshi.features.settings.SettingsGroup
import moe.antimony.hoshi.features.settings.SettingsNavigationRow
import moe.antimony.hoshi.features.settings.SettingsItem
import moe.antimony.hoshi.features.settings.settingsItems

@Composable
fun DiagnosticsView(
    onClose: () -> Unit,
    onOpenRecords: (DiagnosticsRecordKind) -> Unit,
    records: DiagnosticsRecordKind? = null,
    modifier: Modifier = Modifier,
) {
    val viewModel: DiagnosticsViewModel = hiltViewModel()
    DiagnosticsScreen(viewModel, onClose, onOpenRecords, records, modifier, webViewDebugging = { WebViewDebuggingSetting() })
}

@Composable
internal fun DiagnosticsScreen(
    viewModel: DiagnosticsViewModel,
    onClose: () -> Unit,
    onOpenRecords: (DiagnosticsRecordKind) -> Unit,
    records: DiagnosticsRecordKind? = null,
    modifier: Modifier = Modifier,
    webViewDebugging: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val report = state.report
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.reload() }
    var operationError by remember { mutableStateOf<String?>(null) }
    var selectedDetails by remember { mutableStateOf<DiagnosticRecordDetails?>(null) }
    val pageTitle = stringResource(when (records) {
        null -> R.string.settings_diagnostics
        DiagnosticsRecordKind.Crashes -> R.string.diagnostics_crash_records
        DiagnosticsRecordKind.RuntimeErrors -> R.string.diagnostics_handled_errors
        DiagnosticsRecordKind.ProcessExits -> R.string.diagnostics_process_exits
    })
    state.loadError?.let { error ->
        HoshiAlertDialog(
            onDismissRequest = onClose,
            text = { ErrorDetailsText(error.asString()) },
            confirmButton = {
                TextButton(onClick = viewModel::reload) { Text(stringResource(R.string.settings_retry)) }
            },
            dismissButton = {
                TextButton(onClick = onClose) { Text(stringResource(R.string.action_close)) }
            },
        )
    }
    (operationError ?: state.linkError?.asString())?.let { message ->
        HoshiAlertDialog(
            onDismissRequest = {
                operationError = null
                viewModel.dismissLinkError()
            },
            text = { ErrorDetailsText(message) },
            confirmButton = {
                TextButton(onClick = {
                    operationError = null
                    viewModel.dismissLinkError()
                }) { Text(stringResource(R.string.action_ok)) }
            },
        )
    }
    val nonfatalLabels = NonfatalDiagnosticsLabels(
        title = stringResource(R.string.diagnostics_handled_errors),
        time = { resources.getString(R.string.diagnostics_runtime_time, it) },
        operation = { resources.getString(R.string.diagnostics_runtime_operation, it) },
        exception = { resources.getString(R.string.diagnostics_runtime_exception, it) },
        details = stringResource(R.string.diagnostics_runtime_details),
        trace = stringResource(R.string.diagnostics_runtime_trace),
    )
    val recordedTitle = stringResource(R.string.diagnostics_recorded_environment, pageTitle)
    val currentTitle = stringResource(R.string.diagnostics_current_environment, pageTitle)
    val missingEnvironment = stringResource(R.string.diagnostics_missing_environment)
    fun recordedHeader(environment: DiagnosticEnvironment?): String =
        "$recordedTitle\n${environment?.reportText() ?: missingEnvironment}\n\n"

    val locale = resources.configuration.locales.toLanguageTags()
    selectedDetails?.let { details ->
        val clipboard = LocalClipboard.current
        HoshiAlertDialog(
            onDismissRequest = { selectedDetails = null },
            title = { Text(pageTitle) },
            text = {
                ProvideTextStyle(MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)) {
                    ErrorDetailsText(details.preview)
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedDetails = null }) { Text(stringResource(R.string.action_close)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            clipboard.setClipEntry(details.clipEntry(pageTitle))
                            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                Toast.makeText(context, R.string.diagnostics_copied, Toast.LENGTH_SHORT).show()
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            operationError = resources.getString(R.string.diagnostics_copy_failed).withErrorDetails(error)
                        }
                    }
                }) { Text(stringResource(R.string.diagnostics_copy_all)) }
            },
        )
    }
    val buildCommitLabel = stringResource(R.string.build_commit)
    val shareText = remember(report, locale) { report?.toShareText(nonfatalLabels, buildCommitLabel).orEmpty() }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null || shareText.isBlank()) return@rememberLauncherForActivityResult
        scope.launch {
            try {
                viewModel.save(uri, shareText)
                snackbarHostState.showSnackbar(resources.getString(R.string.diagnostics_saved))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                operationError = resources.getString(R.string.diagnostics_save_failed).withErrorDetails(error)
            }
        }
    }

    StaticSettingsDetailScaffold(
        title = pageTitle,
        loading = report == null && state.loadError == null,
        onClose = onClose,
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        actions = {
            IconButton(
                enabled = shareText.isNotBlank(),
                onClick = { saveLauncher.launch(diagnosticsExportFileName()) },
            ) {
                Icon(Icons.Rounded.SaveAlt, contentDescription = stringResource(R.string.diagnostics_save))
            }
            IconButton(
                enabled = shareText.isNotBlank(),
                onClick = {
                    scope.launch {
                        try {
                            val file = viewModel.shareFile(shareText)
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                            val sendIntent = Intent(Intent.ACTION_SEND)
                                .setType("text/plain")
                                .putExtra(Intent.EXTRA_SUBJECT, resources.getString(R.string.diagnostics_share_subject))
                                .putExtra(Intent.EXTRA_STREAM, uri)
                                .apply { clipData = ClipData.newRawUri("", uri) }
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            context.startActivity(Intent.createChooser(sendIntent, resources.getString(R.string.diagnostics_share)))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            operationError = resources.getString(R.string.diagnostics_share_failed).withErrorDetails(error)
                        }
                    }
                },
            ) {
                Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.diagnostics_share))
            }
        },
    ) { innerPadding ->
        SettingsContent(
            state = if (report == null) SettingsLoadState.Loading else SettingsLoadState.Loaded(report),
            alreadyWaited = true,
            modifier = Modifier.fillMaxSize().padding(innerPadding),
        ) { report ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = SettingsPagePadding,
            ) {
                when (records) {
                    null -> {
                        item {
                            SettingsGroup {
                                DiagnosticsInfoRow(stringResource(R.string.diagnostics_package_name), report.packageName)
                                DiagnosticsInfoRow(stringResource(R.string.diagnostics_version_name), report.versionName)
                                DiagnosticsInfoRow(stringResource(R.string.diagnostics_version_code), report.versionCode.toString())
                                val commit = report.buildCommit
                                val commitLabel = stringResource(R.string.build_commit)
                                if (commit != null) {
                                    SettingsNavigationRow(commitLabel, external = true, supportingText = commit.shortSha) {
                                        viewModel.openBuildCommit { url ->
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }
                                    }
                                } else {
                                    DiagnosticsInfoRow(commitLabel, stringResource(R.string.diagnostics_unavailable))
                                }
                                DiagnosticsInfoRow(stringResource(R.string.diagnostics_android_sdk), report.sdkInt.toString())
                            }
                            Spacer(Modifier.height(SettingsGroupSpacing))
                            SectionTitle(stringResource(R.string.diagnostics_webview))
                            SettingsGroup {
                                DiagnosticsInfoRow(stringResource(R.string.diagnostics_package_name),
                                    report.webViewPackageName ?: stringResource(R.string.diagnostics_unavailable))
                                DiagnosticsInfoRow(stringResource(R.string.diagnostics_version_name),
                                    report.webViewVersionName ?: stringResource(R.string.diagnostics_unavailable))
                                webViewDebugging()
                            }
                            Spacer(Modifier.height(SettingsGroupSpacing))
                            SettingsGroup {
                                SettingsNavigationRow(stringResource(R.string.diagnostics_crash_records)) {
                                    onOpenRecords(DiagnosticsRecordKind.Crashes)
                                }
                                SettingsNavigationRow(stringResource(R.string.diagnostics_handled_errors)) {
                                    onOpenRecords(DiagnosticsRecordKind.RuntimeErrors)
                                }
                                SettingsNavigationRow(stringResource(R.string.diagnostics_process_exits)) {
                                    onOpenRecords(DiagnosticsRecordKind.ProcessExits)
                                }
                            }
                        }
                    }
                    DiagnosticsRecordKind.RuntimeErrors -> {
                        if (report.nonfatalErrors.isEmpty()) {
                            item { DiagnosticsEmptyText(stringResource(R.string.diagnostics_no_handled_errors)) }
                        }
                        settingsItems(report.nonfatalErrors) { error, shapes ->
                            DiagnosticsRecordRow(shapes, error.operation, error.timestampMillis, error.message) {
                                selectedDetails = DiagnosticRecordDetails(
                                    recordedHeader(error.environment) + error.toReportText(nonfatalLabels),
                                )
                            }
                        }
                    }
                    DiagnosticsRecordKind.Crashes -> {
                        val crashes = report.crashes
                        if (crashes.isEmpty()) {
                            item { DiagnosticsEmptyText(stringResource(R.string.diagnostics_no_crashes)) }
                        } else {
                            settingsItems(crashes) { crash, shapes ->
                                val title = if (crash is CrashDiagnosticRecord.Captured) {
                                    R.string.diagnostics_captured_crash
                                } else {
                                    crash.reason.messageRes()
                                }
                                DiagnosticsRecordRow(shapes, stringResource(title), crash.timestampMillis,
                                    crash.summary) {
                                    selectedDetails = when (crash) {
                                        is CrashDiagnosticRecord.Captured -> DiagnosticRecordDetails(
                                            "$recordedTitle\n${crash.record.text}",
                                        )
                                        is CrashDiagnosticRecord.SystemExit -> report.detailsFor(
                                            crash.record, recordedHeader(crash.record.environment),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    DiagnosticsRecordKind.ProcessExits -> {
                        val exits = report.processExits
                        if (exits.isEmpty()) {
                            item { DiagnosticsEmptyText(stringResource(R.string.diagnostics_no_process_exits)) }
                        }
                        settingsItems(exits) { exit, shapes ->
                            DiagnosticsRecordRow(shapes, stringResource(exit.reason.messageRes()), exit.timestampMillis,
                                exit.description.orEmpty()) {
                                selectedDetails = report.detailsFor(
                                    exit, "$currentTitle\n${report.currentEnvironment.reportText()}\n\n",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun DiagnosticRecordDetails.clipEntry(label: String): ClipEntry {
    val clip = ClipData.newPlainText(label, copyText())
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    return ClipEntry(clip)
}

@Composable
private fun DiagnosticsInfoRow(label: String, value: String) {
    SettingsItem(
        headlineContent = { Text(label) },
        supportingContent = { SelectionContainer { Text(value) } },
    )
}

@Composable
private fun DiagnosticsRecordRow(shapes: ListItemShapes, title: String, timestampMillis: Long, summary: String, onClick: () -> Unit) {
    val locale = LocalResources.current.configuration.locales.toLanguageTags()
    val time = remember(timestampMillis, locale) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM).format(Date(timestampMillis))
    }
    SettingsItem(
        shapes = shapes,
        onClick = onClick,
        headlineContent = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Column {
                Text(time)
                if (summary.isNotBlank()) Text(summary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}

@Composable
private fun DiagnosticsEmptyText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = hoshiSurfaces.muted,
        modifier = Modifier.padding(vertical = 12.dp))
}

private fun ProcessExitReason.messageRes(): Int = when (this) {
    ProcessExitReason.Anr -> R.string.diagnostics_exit_anr
    ProcessExitReason.JavaCrash -> R.string.diagnostics_exit_java_crash
    ProcessExitReason.NativeCrash -> R.string.diagnostics_exit_native_crash
    ProcessExitReason.LowMemory -> R.string.diagnostics_exit_low_memory
    ProcessExitReason.ExcessiveResourceUsage -> R.string.diagnostics_exit_resources
    ProcessExitReason.InitializationFailure -> R.string.diagnostics_exit_initialization
    ProcessExitReason.UserRequested -> R.string.diagnostics_exit_user_requested
    ProcessExitReason.Signaled -> R.string.diagnostics_exit_signaled
    ProcessExitReason.Other -> R.string.diagnostics_exit_other
    ProcessExitReason.Unknown -> R.string.diagnostics_exit_unknown
}

internal fun saveDiagnosticsReport(text: String, openOutputStream: () -> OutputStream?) {
    val output = openOutputStream() ?: throw IOException("Diagnostics destination output stream unavailable")
    output.bufferedWriter().use { it.write(text) }
}
