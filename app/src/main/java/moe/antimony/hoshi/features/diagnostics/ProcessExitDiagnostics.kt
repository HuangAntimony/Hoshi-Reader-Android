package moe.antimony.hoshi.features.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.pm.PackageInfo
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.webkit.WebViewCompat
import moe.antimony.hoshi.BuildCommit
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.system.exitProcess

enum class ProcessExitReason(val label: String) {
    Anr("ANR"),
    JavaCrash("Java crash"),
    NativeCrash("Native crash"),
    LowMemory("Low memory kill"),
    ExcessiveResourceUsage("Excessive resource usage"),
    InitializationFailure("Initialization failure"),
    UserRequested("User requested"),
    Signaled("Signaled"),
    Other("Other"),
    Unknown("Unknown"),
}

data class ProcessExitRecord(
    val timestampMillis: Long,
    val reason: ProcessExitReason,
    val status: Int,
    val importance: Int,
    val pssKb: Long,
    val rssKb: Long,
    val description: String?,
    val trace: String?,
    val environment: DiagnosticEnvironment? = null,
)

data class CapturedCrashRecord(
    val timestampMillis: Long,
    val text: String,
)

internal class DiagnosticRecordDetails(
    val preview: String,
    val copyText: () -> String = { preview },
)

data class NonfatalDiagnosticsLabels(
    val title: String,
    val time: (String) -> String,
    val operation: (String) -> String,
    val exception: (String) -> String,
    val details: String,
    val trace: String,
)

data class ProcessExitDiagnosticsReport(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val sdkInt: Int,
    val webViewPackageName: String? = null,
    val webViewVersionName: String? = null,
    val capturedCrashes: List<CapturedCrashRecord> = emptyList(),
    val nonfatalErrors: List<NonfatalDiagnosticRecord> = emptyList(),
    val records: List<ProcessExitRecord>,
    val buildCommitSha: String? = null,
) {
    internal val buildCommit: BuildCommit? get() = BuildCommit.fromSha(buildCommitSha)
    internal val currentEnvironment: DiagnosticEnvironment
        get() = DiagnosticEnvironment(
            packageName, versionName, versionCode, sdkInt, buildCommit?.sha,
            androidRelease = Build.VERSION.RELEASE,
            device = "${Build.MANUFACTURER} ${Build.MODEL}",
            webView = webViewPackageName?.takeIf { it.isNotBlank() }?.let {
                "$it ${webViewVersionName?.takeIf { name -> name.isNotBlank() } ?: "unknown"}"
            },
        )
    internal val crashes: List<CrashDiagnosticRecord> get() = buildList {
        capturedCrashes.forEach { add(CrashDiagnosticRecord.Captured(it)) }
        records.filter { it.reason.isCrash }.forEach { add(CrashDiagnosticRecord.SystemExit(it)) }
    }.sortedByDescending { it.timestampMillis }
    internal val processExits: List<ProcessExitRecord> get() = records.filterNot { it.reason.isCrash }

    internal fun detailsFor(record: ProcessExitRecord, header: String): DiagnosticRecordDetails {
        val trace = record.trace?.readableDiagnosticTextOrNull()
        val summary = buildString {
            append(header)
            appendLine("Time: ${Instant.ofEpochMilli(record.timestampMillis)}")
            appendExitDetails(record)
            if (trace != null) appendLine("Trace:")
        }
        if (trace == null) return DiagnosticRecordDetails(summary)
        return DiagnosticRecordDetails(summary + trace.takeBoundedTrace()) { summary + trace }
    }

    fun toShareText(
        nonfatalLabels: NonfatalDiagnosticsLabels? = null,
        buildCommitLabel: String? = null,
    ): String = buildString {
        appendLine("Hoshi Diagnostics")
        appendLine("Current environment")
        appendLine("Package: $packageName")
        appendLine("Version: $versionName ($versionCode)")
        buildCommit?.let { commit ->
            buildCommitLabel?.let { append("$it: ") }
            appendLine(commit.sha)
            appendLine(commit.snapshotUrl)
        }
        appendLine("Android SDK: $sdkInt")
        appendLine(
            if (webViewPackageName.isNullOrBlank()) {
                "WebView: unavailable"
            } else {
                "WebView: $webViewPackageName ${webViewVersionName?.takeIf { it.isNotBlank() } ?: "unknown"}"
            },
        )
        appendLine()

        if (nonfatalErrors.isNotEmpty()) {
            nonfatalLabels?.let { appendLine(it.title) }
            nonfatalErrors.forEach { error ->
                append(error.environment.recordedHeader())
                appendLine(error.toReportText(nonfatalLabels))
            }
        }

        val crashHistory = crashes
        if (crashHistory.isNotEmpty()) {
            appendLine("Crashes")
            crashHistory.forEachIndexed { index, crash ->
                appendLine("Crash ${index + 1}")
                when (crash) {
                    is CrashDiagnosticRecord.Captured -> {
                        appendLine("Time: ${Instant.ofEpochMilli(crash.timestampMillis)}")
                        appendLine("Reason: ${crash.reason.label}")
                        appendLine("Trace:")
                        appendLine(crash.record.text.takeBoundedTrace())
                    }
                    is CrashDiagnosticRecord.SystemExit -> {
                        appendLine(detailsFor(crash.record, crash.record.environment.recordedHeader()).preview.trimEnd())
                    }
                }
                if (index != crashHistory.lastIndex) appendLine()
            }
            appendLine()
        }

        val exits = processExits
        if (exits.isEmpty()) {
            if (sdkInt < Build.VERSION_CODES.R) {
                appendLine("Process exit history is available on Android 11 and later.")
            } else if (records.isEmpty()) {
                appendLine("No recent process exits recorded by Android.")
            }
            return@buildString
        }

        exits.forEachIndexed { index, record ->
            appendLine("Exit ${index + 1}")
            appendLine(detailsFor(record, header = "").preview.trimEnd())
            if (index != exits.lastIndex) appendLine()
        }
    }

    private fun StringBuilder.appendExitDetails(record: ProcessExitRecord) {
        appendLine("Reason: ${record.reason.label}")
        appendLine("Status: ${record.status}")
        appendLine("Importance: ${record.importance}")
        appendLine("PSS: ${record.pssKb} kB")
        appendLine("RSS: ${record.rssKb} kB")
        record.description?.takeIf { it.isNotBlank() }?.let { appendLine("Description: $it") }
    }

    private fun String.takeBoundedTrace(): String =
        if (length <= MAX_TRACE_CHARS) {
            this
        } else {
            val trace = this
            val headLength = MAX_TRACE_CHARS / 2
            val tailLength = MAX_TRACE_CHARS - headLength
            buildString {
                append(trace.take(headLength))
                appendLine()
                appendLine("[trace truncated to first and last $MAX_TRACE_CHARS characters]")
                append(trace.takeLast(tailLength))
            }
        }

    companion object {
        const val MAX_TRACE_CHARS = 12_000
        const val MAX_TRACE_BYTES = 64_000
    }
}

internal fun DiagnosticEnvironment?.recordedHeader(
    title: String = "Environment at time of event",
    missing: String = "No environment was recorded.",
): String = "$title\n${this?.reportText() ?: missing}\n\n"

internal fun NonfatalDiagnosticRecord.toReportText(labels: NonfatalDiagnosticsLabels?): String = buildString {
    val time = Instant.ofEpochMilli(timestampMillis).toString()
    appendLine(labels?.time?.invoke(time) ?: time)
    appendLine(labels?.operation?.invoke(operation) ?: operation)
    if (exceptionType.isNotBlank()) appendLine(labels?.exception?.invoke(exceptionType) ?: exceptionType)
    labels?.let { appendLine(it.details) }
    appendLine(message)
    if (stackTrace.isNotBlank()) {
        labels?.let { appendLine(it.trace) }
        appendLine(stackTrace)
    }
}

fun loadProcessExitDiagnosticsReport(
    context: Context,
    maxRecords: Int = 10,
    nonfatalErrors: List<NonfatalDiagnosticRecord> = emptyList(),
): ProcessExitDiagnosticsReport {
    val packageInfo = context.packageManager.getHoshiPackageInfo(context.packageName)
    val webViewPackageInfo = WebViewCompat.getCurrentWebViewPackage(context.applicationContext)
    val records = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        loadProcessExitRecords(context, maxRecords)
    } else {
        emptyList()
    }
    return ProcessExitDiagnosticsReport(
        packageName = context.packageName,
        versionName = packageInfo.versionName ?: "unknown",
        versionCode = packageInfo.hoshiLongVersionCode(),
        buildCommitSha = BuildCommit.current?.sha,
        sdkInt = Build.VERSION.SDK_INT,
        webViewPackageName = webViewPackageInfo?.packageName,
        webViewVersionName = webViewPackageInfo?.versionName,
        capturedCrashes = loadCapturedCrashDiagnostics(context.crashDiagnosticsDir()),
        nonfatalErrors = nonfatalErrors,
        records = records,
    )
}

fun diagnosticsExportFileName(nowMillis: Long = System.currentTimeMillis()): String =
    "hoshi-diagnostics-${DiagnosticsFileNameFormatter.format(Instant.ofEpochMilli(nowMillis))}.txt"

internal fun installCrashDiagnostics(context: Context, environment: ProcessDiagnosticEnvironment) {
    val appContext = context.applicationContext
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    if (previous is HoshiCrashDiagnosticsHandler) return
    Thread.setDefaultUncaughtExceptionHandler(HoshiCrashDiagnosticsHandler(appContext, environment, previous))
}

private class HoshiCrashDiagnosticsHandler(
    private val context: Context,
    private val environment: ProcessDiagnosticEnvironment,
    private val previous: Thread.UncaughtExceptionHandler?,
) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        runCatching {
            saveCapturedCrashDiagnostic(
                diagnosticsDir = context.crashDiagnosticsDir(),
                thread = thread,
                throwable = throwable,
                timestampMillis = System.currentTimeMillis(),
                environment = environment.current,
            )
        }
        previous?.uncaughtException(thread, throwable) ?: run {
            android.os.Process.killProcess(android.os.Process.myPid())
            exitProcess(10)
        }
    }
}

internal fun saveCapturedCrashDiagnostic(
    diagnosticsDir: File,
    thread: Thread,
    throwable: Throwable,
    timestampMillis: Long,
    environment: DiagnosticEnvironment,
): File {
    diagnosticsDir.mkdirs()
    val file = File(diagnosticsDir, "crash-$timestampMillis.txt")
    file.writeText(
        buildString {
            appendLine("Captured Hoshi crash")
            appendLine(environment.reportText())
            appendLine()
            appendLine("Time: ${Instant.ofEpochMilli(timestampMillis)}")
            appendLine("Thread: ${thread.name}")
            appendLine()
            appendLine(throwable.stackTraceText())
        },
    )
    pruneCapturedCrashDiagnostics(diagnosticsDir)
    return file
}

internal fun loadCapturedCrashDiagnostics(
    diagnosticsDir: File,
    maxRecords: Int = MAX_CAPTURED_CRASH_RECORDS,
): List<CapturedCrashRecord> =
    diagnosticsDir.listFiles { file -> file.isFile && file.name.startsWith("crash-") && file.extension == "txt" }
        .orEmpty()
        .sortedByDescending { it.name }
        .take(maxRecords)
        .mapNotNull { file ->
            val text = runCatching { file.readText().readableDiagnosticTextOrNull() }.getOrNull() ?: return@mapNotNull null
            CapturedCrashRecord(
                timestampMillis = file.name.removePrefix("crash-").removeSuffix(".txt").toLongOrNull() ?: file.lastModified(),
                text = text,
            )
        }

private fun pruneCapturedCrashDiagnostics(diagnosticsDir: File) {
    diagnosticsDir.listFiles { file -> file.isFile && file.name.startsWith("crash-") && file.extension == "txt" }
        .orEmpty()
        .sortedByDescending { it.name }
        .drop(MAX_CAPTURED_CRASH_RECORDS)
        .forEach { it.delete() }
}

private fun Throwable.stackTraceText(): String =
    StringWriter().use { writer ->
        PrintWriter(writer).use { printStackTrace(it) }
        writer.toString()
    }

private fun Context.crashDiagnosticsDir(): File =
    File(filesDir, "diagnostics/crashes")

@RequiresApi(Build.VERSION_CODES.R)
private fun loadProcessExitRecords(context: Context, maxRecords: Int): List<ProcessExitRecord> {
    val activityManager = context.getSystemService(ActivityManager::class.java)
    return activityManager
        .getHistoricalProcessExitReasons(context.packageName, 0, maxRecords)
        .map { it.toProcessExitRecord(context.packageName) }
}

@RequiresApi(Build.VERSION_CODES.R)
private fun ApplicationExitInfo.toProcessExitRecord(packageName: String): ProcessExitRecord {
    val exitReason = reason.toProcessExitReason()
    return ProcessExitRecord(
        timestampMillis = timestamp,
        reason = exitReason,
        status = status,
        importance = importance,
        pssKb = pss,
        rssKb = rss,
        description = description,
        trace = readProcessExitTrace(exitReason) { traceInputStream },
        environment = if (exitReason.isCrash) {
            DiagnosticEnvironment.fromProcessSummary(packageName, processStateSummary)
        } else null,
    )
}

internal fun String.readableDiagnosticTextOrNull(): String? {
    if (isBlank()) return null
    val badCharacters = count {
        it == '\uFFFD' || (Character.isISOControl(it) && it != '\n' && it != '\r' && it != '\t')
    }
    if (badCharacters.toDouble() / length.toDouble() > 0.05) return null

    val recognizableCharacters = count {
        it.isLetterOrDigit() ||
            it.isWhitespace() ||
            when (it) {
                '.', ',', ':', ';', '/', '\\', '-', '_', '+', '#', '$', '%',
                '(', ')', '[', ']', '{', '}', '<', '>', '=', '"', '\'' -> true
                else -> false
            }
    }
    return if (recognizableCharacters.toDouble() / length.toDouble() >= 0.75) this else null
}

@RequiresApi(Build.VERSION_CODES.R)
private fun Int.toProcessExitReason(): ProcessExitReason = when (this) {
    ApplicationExitInfo.REASON_ANR -> ProcessExitReason.Anr
    ApplicationExitInfo.REASON_CRASH -> ProcessExitReason.JavaCrash
    ApplicationExitInfo.REASON_CRASH_NATIVE -> ProcessExitReason.NativeCrash
    ApplicationExitInfo.REASON_LOW_MEMORY -> ProcessExitReason.LowMemory
    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> ProcessExitReason.ExcessiveResourceUsage
    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> ProcessExitReason.InitializationFailure
    ApplicationExitInfo.REASON_USER_REQUESTED -> ProcessExitReason.UserRequested
    ApplicationExitInfo.REASON_SIGNALED -> ProcessExitReason.Signaled
    ApplicationExitInfo.REASON_OTHER -> ProcessExitReason.Other
    else -> ProcessExitReason.Unknown
}

@Suppress("DEPRECATION")
private fun android.content.pm.PackageManager.getHoshiPackageInfo(packageName: String): PackageInfo =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getPackageInfo(packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
    } else {
        getPackageInfo(packageName, 0)
    }

@Suppress("DEPRECATION")
private fun PackageInfo.hoshiLongVersionCode(): Long =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else versionCode.toLong()

private val DiagnosticsFileNameFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC)

private const val MAX_CAPTURED_CRASH_RECORDS = 5
