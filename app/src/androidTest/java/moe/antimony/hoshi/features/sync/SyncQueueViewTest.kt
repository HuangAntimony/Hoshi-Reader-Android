package moe.antimony.hoshi.features.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import org.junit.Assert.assertEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.antimony.hoshi.ui.theme.HoshiReaderTheme
import androidx.test.platform.app.InstrumentationRegistry
import android.graphics.Bitmap
import java.io.File
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.LoadingIndicatorDelayMillis
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Generated state only. Never reads or mutates the installed library/account. */
@RunWith(AndroidJUnit4::class)
class SyncQueueViewTest {
    @get:Rule val compose = createComposeRule()
    private val indeterminateProgress = SemanticsMatcher.expectValue(
        SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate,
    )

    private fun queue(keys: List<Int>, active: Set<Int>): GoogleDriveSyncState = GoogleDriveSyncState(
        queue = keys.map { SyncQueueItem("$it", "Book $it", SyncTransferDirection.Upload, null) },
        activeTransfers = active.associate { "$it" to SyncFileTransfer(it.toLong(), SyncTransferDirection.Upload,
            SyncFileType.epub, SyncTransferPhase.Transferring, 512, 1024, 0, 1024.0) },
        transferSummaries = if (active.isEmpty()) emptyMap() else mapOf(
            SyncTransferDirection.Upload to SyncTransferSummary(512L * active.size, 1024L * keys.size, 1024.0 * active.size, 4.0),
        ),
    )

    @Test fun fileProgressUsesTheActualFractionOnlyOnceTheSizeIsKnown() {
        val known = queue(listOf(1), setOf(1)).copy(transferSummaries = emptyMap())
        val state = mutableStateOf(known.copy(activeTransfers = known.activeTransfers.mapValues {
            it.value.copy(totalBytes = null)
        }))
        compose.setContent { HoshiReaderTheme { SyncQueueContent(state.value, {}) } }
        compose.mainClock.advanceTimeBy(250)
        compose.onNode(indeterminateProgress).assertIsDisplayed()
        compose.runOnIdle { state.value = known }
        compose.onNode(indeterminateProgress).assertDoesNotExist()
        compose.onNode(SemanticsMatcher.expectValue(
            SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo(.5f, 0f..1f),
        )).assertIsDisplayed()
    }

    @Test fun keepsQueueTopWhenActiveBooksReorderAndCompletedBooksLeave() {
        val keys = (0..39).toList()
        val state = mutableStateOf(queue(keys, (0..7).toSet()))
        compose.setContent { HoshiReaderTheme { Box(Modifier.height(420.dp)) { SyncQueueContent(state.value, {}) } } }
        compose.onNodeWithText("Book 0").assertIsDisplayed()
        // Book 0 finishes one file but remains queued for its next file; active books move ahead.
        compose.runOnIdle { state.value = queue((1..7).toList() + 0 + (8..39), (1..7).toSet()) }
        compose.onNodeWithText("Book 1").assertIsDisplayed()
        compose.runOnIdle { state.value = queue((2..7).toList() + 0 + (8..39), (2..7).toSet()) }
        compose.onNodeWithText("Book 2").assertIsDisplayed()
        compose.runOnIdle { state.value = queue(listOf(0) + (2..39), setOf(0, 2, 3, 4)) }
        compose.onNodeWithText("Book 0").assertIsDisplayed()
        compose.onNodeWithText("Book 2").assertIsDisplayed()
    }

    @Test fun preservesManualPositionAndFollowsTopAgainAfterReturning() {
        val state = mutableStateOf(queue((0..39).toList(), (0..7).toSet()))
        val restoration = StateRestorationTester(compose)
        restoration.setContent { HoshiReaderTheme { Box(Modifier.height(420.dp)) { SyncQueueContent(state.value, {}) } } }
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("book:20")
        compose.onNodeWithText("8.0 KiB/s", substring = true).assertIsDisplayed()
        val before = compose.onNodeWithText("Book 20").fetchSemanticsNode().boundsInRoot.top
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("Book 20").assertIsDisplayed()
        assertEquals(before, compose.onNodeWithText("Book 20").fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.runOnIdle { state.value = queue((1..39).toList() + 0, (1..7).toSet()) }
        compose.onNodeWithText("Book 20").assertIsDisplayed()
        assertEquals(before, compose.onNodeWithText("Book 20").fetchSemanticsNode().boundsInRoot.top, 1f)
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(0)
        compose.onNodeWithText("Book 1").assertIsDisplayed()
        compose.runOnIdle { state.value = queue(listOf(0) + (1..39), (0..7).toSet()) }
        compose.onNodeWithText("Book 0").assertIsDisplayed()
    }

    @Test fun queuePageShowsErrorDetailsWithoutLosingTheQueue() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val state = GoogleDriveSyncState(queue = listOf(SyncQueueItem(
            "failed", "Failed fixture", SyncTransferDirection.Upload,
            moe.antimony.hoshi.ui.UiText.Literal("Network fixture detail"),
        )))
        compose.setContent { HoshiReaderTheme { SyncQueueScreen(state, {}) } }

        compose.onNodeWithText(context.getString(moe.antimony.hoshi.R.string.sync_error_details)).performClick()
        compose.onNodeWithText("Network fixture detail").assertIsDisplayed()
        compose.onNodeWithText(context.getString(moe.antimony.hoshi.R.string.action_ok)).performClick()
        compose.onNodeWithText("Failed fixture").assertIsDisplayed()
    }

    @Test fun emptyQueueOnlyClaimsBooksSyncedAfterACompletedCheck() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val allSynced = context.getString(moe.antimony.hoshi.R.string.sync_queue_all_synced)
        val state = mutableStateOf(GoogleDriveSyncState(
            isSyncing = true,
            isCheckingForChanges = true,
            errorMessage = moe.antimony.hoshi.ui.UiText.Literal("Earlier check failed"),
        ))
        compose.setContent { HoshiReaderTheme { SyncQueueContent(state.value, {}) } }

        compose.onNodeWithText(allSynced).assertDoesNotExist()
        compose.onNodeWithText(context.getString(moe.antimony.hoshi.R.string.sync_queue_checking)).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis.toLong() + 32)
        compose.onNode(indeterminateProgress).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.sync_upload_speed, "0 B/s")).assertDoesNotExist()
        compose.runOnIdle { state.value = GoogleDriveSyncState(isSyncing = true, lastSync = 1L) }
        compose.onNodeWithText(context.getString(R.string.sync_queue_syncing_books)).assertIsDisplayed()
        compose.onNodeWithText(allSynced).assertDoesNotExist()
        compose.runOnIdle { state.value = queue(listOf(0), setOf(0)).copy(isSyncing = true, isCheckingForChanges = true) }
        compose.onNodeWithText(context.getString(R.string.sync_queue_syncing_section)).assertIsDisplayed()
        compose.onNodeWithText("Book 0").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.sync_queue_checking)).assertDoesNotExist()
        compose.runOnIdle { state.value = GoogleDriveSyncState(errorMessage = moe.antimony.hoshi.ui.UiText.Literal("State fixture failed")) }
        compose.onNodeWithText(allSynced).assertDoesNotExist()
        compose.onNodeWithText(context.getString(moe.antimony.hoshi.R.string.sync_queue_interrupted)).assertIsDisplayed()
        compose.runOnIdle { state.value = GoogleDriveSyncState() }
        compose.onNodeWithText(allSynced).assertDoesNotExist()
        compose.onNodeWithText(context.getString(moe.antimony.hoshi.R.string.sync_queue_not_checked)).assertIsDisplayed()
        compose.runOnIdle { state.value = GoogleDriveSyncState(lastSync = 1L) }
        compose.onNodeWithText(allSynced).assertIsDisplayed()
    }

    @Test fun accountActionsFollowStatusAndPreserveRecovery() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val auth = mutableStateOf<DriveAuthStatus>(DriveAuthStatus.Connected)
        val actions = mutableListOf<String>()
        compose.setContent {
            HoshiReaderTheme {
                SyncConnectionGroup(
                    authStatus = auth.value,
                    choiceNeeded = false,
                    showClearCache = auth.value.isLinked,
                    isAuthorizing = false,
                    browserAuthorization = false,
                    onConnect = { actions += "connect" },
                    onClearCache = { actions += "clear" },
                    onSignOut = { actions += "signOut" },
                )
            }
        }
        val status = compose.onNodeWithText(context.getString(R.string.sync_status_connected))
        val clear = compose.onNodeWithText(context.getString(R.string.sync_clear_cache))
        val signOut = compose.onNodeWithText(context.getString(R.string.action_sign_out))
        val connect = compose.onNodeWithText(context.getString(R.string.sync_connect_google_drive))
        connect.assertDoesNotExist()
        assertTrue(status.fetchSemanticsNode().boundsInRoot.bottom < clear.fetchSemanticsNode().boundsInRoot.top)
        assertTrue(clear.fetchSemanticsNode().boundsInRoot.bottom < signOut.fetchSemanticsNode().boundsInRoot.top)
        clear.performClick()
        signOut.performClick()
        compose.runOnIdle { auth.value = DriveAuthStatus.RecoveryRequired }
        compose.onNodeWithText(context.getString(R.string.sync_restore_google_drive_authorization)).performClick()
        signOut.assertIsEnabled()
        compose.runOnIdle { auth.value = DriveAuthStatus.NotConnected }
        clear.assertDoesNotExist()
        signOut.assertDoesNotExist()
        connect.performClick()
        compose.runOnIdle { assertEquals(listOf("clear", "signOut", "connect", "connect"), actions) }
    }

    @Test fun downloadAllUsesTheWholeRowOnlyWhileBooksAreMissing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val state = mutableStateOf(GoogleDriveSyncState(lastSync = 1L, missingBooks = 1))
        var requests = 0
        compose.setContent {
            HoshiReaderTheme {
                Box(Modifier.testTag("syncActions")) {
                    SyncActionsGroup(state.value, onOpenQueue = {}, onSyncNow = {}, onDownloadAll = { requests++ }, onError = {})
                }
            }
        }
        val label = context.getString(R.string.sync_download_all_books)
        val row = compose.onNodeWithText(label)
        val group = compose.onNodeWithTag("syncActions").fetchSemanticsNode().boundsInRoot
        val bounds = row.fetchSemanticsNode().boundsInRoot
        assertEquals(group.right, bounds.right, 1f)
        assertEquals(group.left, bounds.left, 1f)
        val text = compose.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue(text.right < bounds.left + bounds.width * .95f)
        row.assertIsEnabled().performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.runOnIdle {
            assertEquals(1, requests)
            state.value = state.value.copy(missingBooks = 0)
        }
        row.assertIsNotEnabled().performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.runOnIdle { assertEquals(1, requests) }
    }

    @Test fun queueSettingsShowActivityUntilFileProgressIsAvailable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val state = mutableStateOf(GoogleDriveSyncState(isSyncing = true, isCheckingForChanges = true))
        var opened = 0
        var started = 0
        var details = 0
        compose.setContent {
            HoshiReaderTheme {
                SyncActionsGroup(state.value, { opened++ }, { started++ }, onDownloadAll = {}, onError = { details++ })
            }
        }
        val checking = context.getString(R.string.sync_queue_checking_short)
        val syncNow = compose.onNodeWithText(context.getString(R.string.sync_now))
        compose.onNodeWithText(checking).assertIsDisplayed()
        val entry = compose.onNodeWithText(context.getString(R.string.sync_queue))
        entry.assertDoesNotExist()
        compose.mainClock.advanceTimeBy(LoadingIndicatorDelayMillis.toLong() + 32)
        compose.onNode(indeterminateProgress).assertIsDisplayed()
        syncNow.assertIsNotEnabled()
        compose.runOnIdle { state.value = state.value.copy(isCheckingForChanges = false) }
        compose.onNodeWithText(context.getString(R.string.sync_queue_syncing_section)).assertIsDisplayed()
        entry.assertDoesNotExist()
        compose.runOnIdle { state.value = state.value.copy(isCheckingForChanges = true, progress = SyncProgress(1, 3)) }
        entry.assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.sync_queue_progress, 1, 3)).assertIsDisplayed()
        compose.onNodeWithText(checking).assertDoesNotExist()
        compose.runOnIdle {
            state.value = state.value.copy(progress = null, queue = listOf(SyncQueueItem(
                "failed", "Failed book", null, moe.antimony.hoshi.ui.UiText.Literal("Earlier check failed"),
            )))
        }
        compose.onNodeWithText(context.resources.getQuantityString(R.plurals.sync_queue_failed, 1, 1)).assertIsDisplayed()
        compose.onNodeWithText(checking).assertDoesNotExist()
        entry.assertIsDisplayed().performClick()
        compose.runOnIdle { state.value = queue(listOf(1, 2), setOf(1)) }
        entry.assertIsDisplayed().performClick()
        compose.runOnIdle { state.value = queue(listOf(2), emptySet()) }
        entry.assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(3, opened)
            state.value = GoogleDriveSyncState()
        }
        entry.assertDoesNotExist()
        compose.onNode(indeterminateProgress).assertDoesNotExist()
        syncNow.assertIsEnabled().performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.runOnIdle {
            assertEquals(1, started)
            state.value = GoogleDriveSyncState(errorMessage = moe.antimony.hoshi.ui.UiText.Literal("Failure"))
        }
        entry.assertDoesNotExist()
        compose.onNodeWithText(context.getString(R.string.sync_error_details)).performTouchInput { click(percentOffset(.95f, .5f)) }
        compose.runOnIdle { assertEquals(1, details) }
    }

    @Test fun shrinkingEInkQueueStaysFullScreenWithoutBackdrop() {
        val state = mutableStateOf(queue(listOf(0, 1, 2), setOf(0, 1, 2)))
        var closed = 0
        compose.setContent {
            HoshiReaderTheme(darkTheme = false, eInkMode = true) {
                Box(Modifier.fillMaxSize().background(Color.Magenta)) {
                    SyncQueueScreen(state.value, { closed++ })
                }
            }
        }
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val title = context.getString(moe.antimony.hoshi.R.string.sync_queue)
        val back = context.getString(moe.antimony.hoshi.R.string.action_back)
        compose.onNodeWithContentDescription(back).assertIsDisplayed()
        val titleTop = compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top
        for (count in listOf(3, 1, 0)) {
            compose.runOnIdle {
                state.value = if (count == 0) GoogleDriveSyncState(isSyncing = true, isCheckingForChanges = true)
                else queue((0 until count).toList(), (0 until count).toSet())
            }
            compose.waitForIdle()
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)).assertCountEquals(0)
            assertEquals(titleTop, compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top, 1f)
            val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            try {
                File(context.cacheDir, "sync-queue-page-$count.png").outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                // The page must paint its own white background through the full content height,
                // even after the last transfer leaves; neither backdrop nor scrim may show.
                for (y in bitmap.height / 4 until bitmap.height * 9 / 10) {
                    val pixel = bitmap.getPixel(bitmap.width / 40, y)
                    assertTrue("$count books: non-white page margin at y=$y",
                        android.graphics.Color.red(pixel) > 245 &&
                            android.graphics.Color.green(pixel) > 245 &&
                            android.graphics.Color.blue(pixel) > 245)
                }
            } finally { bitmap.recycle() }
        }
        compose.onNodeWithText(context.getString(R.string.sync_queue_checking)).assertIsDisplayed()
        compose.onNode(indeterminateProgress).assertDoesNotExist()
        compose.onNodeWithContentDescription(back).performClick()
        compose.runOnIdle { assertEquals(1, closed) }
        androidx.test.espresso.Espresso.pressBack()
        compose.runOnIdle { assertEquals(2, closed) }
    }

    @Test fun showsEveryActiveTransferAndSeparateTotals() {
        val active = linkedMapOf(
            "a" to SyncFileTransfer(1, SyncTransferDirection.Upload, SyncFileType.epub, SyncTransferPhase.Transferring, 512, 1024, 0, 1024.0),
            "b" to SyncFileTransfer(2, SyncTransferDirection.Download, SyncFileType.epub, SyncTransferPhase.Transferring, 256, 1024, 256, 2048.0),
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val waitingSize = context.getString(R.string.sync_transfer_amount, "512 B", "2.0 KiB")
        compose.setContent {
            HoshiReaderTheme {
                SyncQueueScreen(GoogleDriveSyncState(
                    queue = listOf(SyncQueueItem("a", "Upload fixture", SyncTransferDirection.Upload, null),
                        SyncQueueItem("b", "Download fixture", SyncTransferDirection.Download, null),
                        SyncQueueItem("c", "Waiting fixture", SyncTransferDirection.Upload, null, pendingBytes = 3072),
                        SyncQueueItem("d", "Interrupted fixture", SyncTransferDirection.Upload,
                            moe.antimony.hoshi.ui.UiText.Literal("Disconnected"),
                            interruptedTransfer = active.getValue("a").copy(bytesPerSecond = 0.0))),
                    activeTransfers = active,
                    transferSummaries = mapOf(
                        SyncTransferDirection.Upload to SyncTransferSummary(512, 2048, 1024.0, 59.9),
                        SyncTransferDirection.Download to SyncTransferSummary(256, 1024, 2048.0, 60.0),
                    ),
                ), {})
            }
        }
        compose.onNodeWithText("Upload fixture").assertIsDisplayed()
        compose.onNodeWithText("Download fixture").assertIsDisplayed()
        compose.onNodeWithText("Waiting fixture").assertIsDisplayed()
        compose.onNodeWithText("3.0 KiB").assertIsDisplayed()
        compose.onNodeWithText(waitingSize).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.sync_transfer_remaining_under_minute)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.sync_transfer_remaining_minutes, 1)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.sync_queue_syncing_section)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.sync_queue_waiting_section)).assertIsDisplayed()
        compose.onAllNodesWithText("1.0 KiB/s", substring = true).assertCountEquals(2)
        compose.onAllNodesWithText("2.0 KiB/s", substring = true).assertCountEquals(2)
        compose.onNode(hasScrollToIndexAction()).performScrollToKey("book:d")
        compose.onNodeWithText(context.getString(R.string.sync_queue_failed_section)).assertExists()
        compose.onNodeWithText(context.getString(R.string.sync_transfer_stage,
            context.getString(R.string.sync_file_epub), context.getString(R.string.sync_transfer_interrupted))).assertIsDisplayed()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(instrumentation.targetContext.cacheDir, "sync-queue-fixture.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            bitmap.recycle()
        }
    }
}
