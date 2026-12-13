package moe.antimony.hoshi.features.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class ProcessExitDiagnosticsTest {
    @Test
    fun crashHistoryIsNewestFirstAndNativeCrashesRemainVisibleWithoutATrace() {
        val report = report(
            captured = listOf(CapturedCrashRecord(10_000, "old local stack")),
            exits = listOf(exit(30_000, ProcessExitReason.NativeCrash, "crash")),
        )

        assertEquals(listOf(30_000L, 10_000L), report.crashes.map { it.timestampMillis })
        assertEquals(ProcessExitReason.NativeCrash, report.crashes.first().reason)
        assertTrue(report.toShareText().contains("Reason: Native crash"))
    }

    @Test
    fun nativeAndJavaSystemCrashesBelongToCrashHistoryRatherThanOtherExits() {
        val report = report(
            exits = listOf(
                exit(30_000, ProcessExitReason.NativeCrash, "native abort"),
                exit(20_000, ProcessExitReason.JavaCrash, "java failure"),
                exit(10_000, ProcessExitReason.LowMemory, "low memory"),
            ),
        )

        val text = report.toShareText()

        assertEquals(2, Regex("(?m)^Crash \\d+$").findAll(text).count())
        assertEquals(1, Regex("(?m)^Exit \\d+$").findAll(text).count())
        assertTrue(text.substringBefore("Exit 1").contains("Reason: Native crash"))
        assertTrue(text.substringBefore("Exit 1").contains("Reason: Java crash"))
        assertTrue(text.substringAfter("Exit 1").contains("Reason: Low memory kill"))
    }

    @Test
    fun localAndSystemCrashRecordsStaySeparateWhileAppearingOnlyInCrashHistory() {
        val report = report(
            captured = listOf(CapturedCrashRecord(10_000, "Captured Hoshi crash\njava.lang.IllegalStateException: captured detail")),
            exits = listOf(exit(10_000, ProcessExitReason.JavaCrash, "system detail")),
        )

        val text = report.toShareText()

        assertEquals(2, Regex("(?m)^Crash \\d+$").findAll(text).count())
        assertFalse(text.contains("Exit 1"))
        assertEquals(1, Regex("java.lang.IllegalStateException: captured detail").findAll(text).count())
        assertTrue(text.contains("Description: system detail"))
    }

    @Test
    fun diagnosticsExportPreservesOutputFailureAndRejectsMissingStream() {
        val failure = java.io.IOException("Document provider revoked access")
        val result = runCatching { saveDiagnosticsReport("report") { throw failure } }
        org.junit.Assert.assertSame(failure, result.exceptionOrNull())
        val missing = runCatching { saveDiagnosticsReport("report") { null } }.exceptionOrNull()
        org.junit.Assert.assertTrue(missing is java.io.IOException)
        org.junit.Assert.assertTrue(missing?.message.orEmpty().contains("output stream unavailable"))
    }

    @Test
    fun shareTextIncludesAppDeviceAndRecentExitDetails() {
        val report = ProcessExitDiagnosticsReport(
            packageName = "moe.antimony.hoshi.debug",
            versionName = "0.1.5",
            versionCode = 105,
            buildCommitSha = "0123456789abcdef0123456789abcdef01234567",
            sdkInt = 35,
            webViewPackageName = "com.google.android.webview",
            webViewVersionName = "125.0.6422.165",
            capturedCrashes = listOf(
                CapturedCrashRecord(
                    timestampMillis = 1_700_000_000_123,
                    text = """
                        Captured Hoshi crash
                        Thread: main
                        java.util.regex.PatternSyntaxException: Syntax error in regexp pattern near index 8
                        \{[^}]+}
                            at moe.antimony.hoshi.features.anki.AnkiRepositoryKt.<clinit>(AnkiRepository.kt:237)
                    """.trimIndent(),
                ),
            ),
            records = listOf(
                ProcessExitRecord(
                    timestampMillis = 1_700_000_000_000,
                    reason = ProcessExitReason.JavaCrash,
                    status = 0,
                    importance = 100,
                    pssKb = 12_345,
                    rssKb = 67_890,
                    description = "FATAL EXCEPTION: main",
                    trace = "java.lang.IllegalStateException: boom",
                ),
            ),
        )

        val text = report.toShareText()

        assertTrue(text.contains("Hoshi Diagnostics"))
        assertTrue(text.contains("Package: moe.antimony.hoshi.debug"))
        assertTrue(text.contains("Version: 0.1.5 (105)"))
        assertTrue(text.contains("0123456789abcdef0123456789abcdef01234567"))
        assertTrue(text.contains("https://github.com/HuangAntimony/Hoshi-Reader-Android/tree/0123456789abcdef0123456789abcdef01234567"))
        assertTrue(text.contains("Android SDK: 35"))
        assertTrue(text.contains("WebView: com.google.android.webview 125.0.6422.165"))
        assertTrue(text.contains("Crash 1"))
        assertTrue(text.contains("java.util.regex.PatternSyntaxException"))
        assertTrue(text.contains("AnkiRepositoryKt.<clinit>"))
        assertTrue(text.contains("Reason: Java crash"))
        assertTrue(text.contains("Description: FATAL EXCEPTION: main"))
        assertTrue(text.contains("java.lang.IllegalStateException: boom"))
    }

    @Test
    fun sharedReportKeepsEachRecordedEnvironmentSeparateFromTheCurrentVersion() {
        val previous = DiagnosticEnvironment("moe.antimony.hoshi.debug", "1.3.0", 10300, 33)
        val report = report(
            exits = listOf(
                exit(30, ProcessExitReason.NativeCrash, "native").copy(environment = previous),
                exit(20, ProcessExitReason.JavaCrash, "old"),
                exit(10, ProcessExitReason.LowMemory, "exit").copy(environment = previous),
            ),
        ).copy(
            nonfatalErrors = listOf(NonfatalDiagnosticRecord(40, "Import", "IOException", "Failed", "", previous)),
        )

        val text = report.toShareText()
        assertTrue(text.substringBefore("Environment at time of event").contains("Version: 1.4.0 (10400)"))
        assertTrue(text.substringBefore("Import").contains(previous.reportText()))
        assertTrue(text.substringAfter("Crash 1").substringBefore("Crash 2").contains(previous.reportText()))
        assertTrue(text.substringAfter("Crash 2").contains("No environment was recorded."))
        assertFalse(text.substringAfter("Exit 1").contains(previous.reportText()))
    }

    @Test
    fun unknownBuildDoesNotProduceASnapshotLink() {
        for (sha in listOf(null, "", "unknown", "abcdef0", "../main")) {
            val report = ProcessExitDiagnosticsReport(
                packageName = "moe.antimony.hoshi", versionName = "1.4.0",
                versionCode = 10400, sdkInt = 35, records = emptyList(), buildCommitSha = sha,
            )
            assertEquals(null, report.buildCommit)
            assertFalse(report.toShareText().contains("/tree/"))
        }
    }

    @Test
    fun shareTextExplainsWhenCurrentWebViewPackageIsUnavailable() {
        val report = ProcessExitDiagnosticsReport(
            packageName = "moe.antimony.hoshi.debug",
            versionName = "0.1.5",
            versionCode = 105,
            sdkInt = 35,
            webViewPackageName = null,
            webViewVersionName = null,
            records = emptyList(),
        )

        val text = report.toShareText()

        assertTrue(text.contains("WebView: unavailable"))
    }

    @Test
    fun shareTextUsesAHelpfulUnsupportedMessageWhenExitHistoryIsUnavailable() {
        val report = ProcessExitDiagnosticsReport(
            packageName = "moe.antimony.hoshi.debug",
            versionName = "0.1.5",
            versionCode = 105,
            sdkInt = 29,
            records = emptyList(),
        )

        val text = report.toShareText()

        assertTrue(text.contains("Android SDK: 29"))
        assertTrue(text.contains("Process exit history is available on Android 11 and later."))
    }

    @Test
    fun shareTextIsBoundedForAndroidShareTargets() {
        val tracePrefix = "java.lang.IllegalStateException: root cause\n"
        val traceSuffix = "\n\tat android.os.Looper.loop(Looper.java:313)"
        val omittedMiddle = "x".repeat(ProcessExitDiagnosticsReport.MAX_TRACE_CHARS + 500)
        val longTrace = tracePrefix + omittedMiddle + traceSuffix
        val report = ProcessExitDiagnosticsReport(
            packageName = "moe.antimony.hoshi.debug",
            versionName = "0.1.5",
            versionCode = 105,
            sdkInt = 35,
            records = listOf(
                ProcessExitRecord(
                    timestampMillis = 1_700_000_000_000,
                    reason = ProcessExitReason.NativeCrash,
                    status = 11,
                    importance = 100,
                    pssKb = 0,
                    rssKb = 0,
                    description = null,
                    trace = longTrace,
                ),
            ),
        )

        val text = report.toShareText()

        assertTrue("missing trace prefix in ${text.take(500)}", text.contains(tracePrefix.trimEnd()))
        assertTrue("missing trace suffix in ${text.takeLast(500)}", text.contains(traceSuffix.trimStart()))
        assertTrue(text.contains("[trace truncated to first and last"))
        assertFalse(text.contains(longTrace))
    }

    @Test
    fun copyIncludesTheWholeSelectedTraceWhilePreviewAndExportStayBounded() {
        val trace = "first\n" + "x".repeat(7_000) + "MIDDLE_FRAME" + "y".repeat(7_000) + "\nlast"
        for (reason in listOf(ProcessExitReason.NativeCrash, ProcessExitReason.Anr)) {
            val selected = exit(30_000, reason, "selected").copy(trace = trace)
            val report = report(
                captured = listOf(CapturedCrashRecord(10_000, "unrelated local crash")),
                exits = listOf(selected, exit(20_000, reason, "unrelated exit")),
            )
            val details = report.detailsFor(selected, "Current environment\n")
            assertFalse(details.preview.contains("MIDDLE_FRAME"))
            assertFalse(report.toShareText().contains("MIDDLE_FRAME"))
            val copied = details.copyText()
            assertTrue(copied.contains("Description: selected"))
            assertTrue(copied.contains(trace))
            assertFalse(copied.contains("[trace truncated"))
            assertFalse(copied.contains("unrelated"))
        }
    }

    @Test
    fun shareTextOmitsUnreadableBinaryTracePayloads() {
        val report = ProcessExitDiagnosticsReport(
            packageName = "moe.antimony.hoshi.debug",
            versionName = "0.1.5",
            versionCode = 105,
            sdkInt = 35,
            records = listOf(
                ProcessExitRecord(
                    timestampMillis = 1_700_000_000_000,
                    reason = ProcessExitReason.NativeCrash,
                    status = 11,
                    importance = 100,
                    pssKb = 0,
                    rssKb = 0,
                    description = "crash",
                    trace = "\u0000\u0001\u0002\u0003\u0004\u0005binary tombstone payload",
                ),
            ),
        )

        val text = report.toShareText()

        assertTrue(text.contains("Reason: Native crash"))
        assertTrue(text.contains("Description: crash"))
        assertFalse(text.contains("Trace:"))
        assertFalse(text.contains("binary tombstone payload"))
    }

    @Test
    fun processSummaryKeepsTheBuildWhenOptionalFieldsExceedAndroidsByteLimit() {
        val original = DiagnosticEnvironment(
            "moe.antimony.hoshi", "1.5.0", 10500, 33, "a".repeat(40), "13",
            "samsung SM-G9860", "com.google.android.webview 158.0.8127.92",
        )
        fun restored(environment: DiagnosticEnvironment): DiagnosticEnvironment? {
            val bytes = requireNotNull(environment.processSummary())
            assertTrue(bytes.size <= 128)
            return DiagnosticEnvironment.fromProcessSummary(original.packageName, bytes)
        }
        assertEquals(original, restored(original))
        assertEquals(original.copy(device = null), restored(original.copy(device = "设备".repeat(50))))
        assertEquals(original.copy(device = null, webView = null), restored(original.copy(webView = "w".repeat(200))))
        assertEquals(null, DiagnosticEnvironment.fromProcessSummary(original.packageName, null))
        assertEquals(null, DiagnosticEnvironment.fromProcessSummary(original.packageName, "unrelated".encodeToByteArray()))
    }

    @Test
    fun capturedCrashWriterPersistsConcreteStackTraceBeforeAndroidHandlesTheCrash() {
        val dir = Files.createTempDirectory("hoshi-crash-diagnostics").toFile()
        val throwable = IllegalStateException(
            "outer",
            java.util.regex.PatternSyntaxException("Syntax error in regexp pattern", "\\{[^}]+}", 8),
        )

        saveCapturedCrashDiagnostic(
            diagnosticsDir = dir,
            thread = Thread("main"),
            throwable = throwable,
            timestampMillis = 1_700_000_000_000,
            environment = DiagnosticEnvironment(
                "moe.antimony.hoshi.debug", "0.3.4", 304, 35, "c".repeat(40), "15", "old device", "old.webview 100",
            ),
        )

        val crashes = loadCapturedCrashDiagnostics(dir)

        assertEquals(1, crashes.size)
        assertTrue(crashes.first().text.contains("Version: 0.3.4 (304)"))
        assertTrue(crashes.first().text.contains("Build commit: " + "c".repeat(40)))
        assertTrue(crashes.first().text.contains("WebView: old.webview 100"))
        assertTrue(crashes.first().text.contains("Thread: main"))
        assertTrue(crashes.first().text.contains("java.lang.IllegalStateException: outer"))
        assertTrue(crashes.first().text.contains("java.util.regex.PatternSyntaxException"))
        assertTrue(crashes.first().text.contains("""\{[^}]+}"""))
    }

    @Test
    fun exportFileNameIsStableAndSafeForAndroidDocumentPicker() {
        assertEquals(
            "hoshi-diagnostics-20231114-221320.txt",
            diagnosticsExportFileName(1_700_000_000_000),
        )
    }

    private fun report(
        captured: List<CapturedCrashRecord> = emptyList(),
        exits: List<ProcessExitRecord> = emptyList(),
    ) = ProcessExitDiagnosticsReport(
        packageName = "moe.antimony.hoshi.debug", versionName = "1.4.0", versionCode = 10400,
        sdkInt = 34, capturedCrashes = captured, records = exits,
    )

    private fun exit(time: Long, reason: ProcessExitReason, description: String) = ProcessExitRecord(
        timestampMillis = time, reason = reason, status = 0, importance = 100,
        pssKb = 0, rssKb = 0, description = description, trace = null,
    )
}
