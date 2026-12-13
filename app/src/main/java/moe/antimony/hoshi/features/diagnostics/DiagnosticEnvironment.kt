package moe.antimony.hoshi.features.diagnostics

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.webkit.WebViewCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.Serializable
import moe.antimony.hoshi.BuildCommit
import moe.antimony.hoshi.BuildConfig

/** Only build and platform information. Never put user or installation identifiers in exit history. */
@Serializable
data class DiagnosticEnvironment(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val sdkInt: Int,
    val buildCommitSha: String? = null,
    val androidRelease: String? = null,
    val device: String? = null,
    val webView: String? = null,
) {
    internal fun reportText(): String = buildString {
        appendLine("Package: $packageName")
        appendLine("Version: $versionName ($versionCode)")
        buildCommitSha?.let { appendLine("Build commit: $it") }
        device?.let { appendLine("Device: $it") }
        appendLine(if (androidRelease == null) "Android SDK: $sdkInt" else "Android: $androidRelease (API $sdkInt)")
        append("WebView: ${webView ?: "unavailable"}")
    }

    // ActivityManager allows 128 bytes. The package is implicit in our own exit history.
    internal fun processSummary(): ByteArray? {
        val required = listOf(
            "hoshi1", versionName, versionCode.toString(), sdkInt.toString(), buildCommitSha.orEmpty(), androidRelease.orEmpty(),
        )
        val fields = required + listOf(webView.orEmpty(), device.orEmpty())
        if (fields.any { '\n' in it }) return null
        for (count in fields.size downTo required.size) {
            val bytes = fields.take(count).joinToString("\n").encodeToByteArray()
            if (bytes.size <= 128) return bytes
        }
        return null
    }

    internal companion object {
        fun fromProcessSummary(packageName: String, bytes: ByteArray?): DiagnosticEnvironment? {
            val parts = bytes?.decodeToString()?.split('\n') ?: return null
            if (parts.size !in 6..8 || parts[0] != "hoshi1") return null
            return DiagnosticEnvironment(
                packageName, parts[1], parts[2].toLongOrNull() ?: return null, parts[3].toIntOrNull() ?: return null,
                buildCommitSha = BuildCommit.fromSha(parts[4])?.sha,
                androidRelease = parts[5].ifBlank { null },
                webView = parts.getOrNull(6)?.ifBlank { null },
                device = parts.getOrNull(7)?.ifBlank { null },
            )
        }
    }
}

/** The uncaught exception handler must work even before the background provider lookup finishes. */
@Singleton
internal class ProcessDiagnosticEnvironment @Inject constructor(@ApplicationContext private val context: Context) {
    @Volatile
    var current = DiagnosticEnvironment(
        packageName = BuildConfig.APPLICATION_ID,
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE.toLong(),
        sdkInt = Build.VERSION.SDK_INT,
        buildCommitSha = BuildCommit.current?.sha,
        androidRelease = Build.VERSION.RELEASE,
        device = "${Build.MANUFACTURER} ${Build.MODEL}",
    )
        private set

    fun initialize() {
        val provider = try {
            WebViewCompat.getCurrentWebViewPackage(context)
        } catch (_: RuntimeException) {
            null
        }
        if (provider != null) current = current.copy(webView = "${provider.packageName} ${provider.versionName ?: "unknown"}")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val summary = current.processSummary() ?: return
            try {
                context.getSystemService(ActivityManager::class.java).setProcessStateSummary(summary)
            } catch (_: RuntimeException) {
                // Android may throttle or reject process summaries. Local records still have their snapshot.
            }
        }
    }
}
