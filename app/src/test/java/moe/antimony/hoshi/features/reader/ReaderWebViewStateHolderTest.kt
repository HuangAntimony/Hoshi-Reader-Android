package moe.antimony.hoshi.features.reader

import androidx.compose.ui.unit.IntSize
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import moe.antimony.hoshi.content.ContentLanguageProfile
import moe.antimony.hoshi.epub.BookInfo
import moe.antimony.hoshi.epub.EpubBook
import moe.antimony.hoshi.epub.EpubChapter
import moe.antimony.hoshi.epub.SasayakiMatch
import moe.antimony.hoshi.features.dictionary.LookupPopupItem
import moe.antimony.hoshi.features.dictionary.LookupPopupState
import moe.antimony.hoshi.features.sasayaki.SasayakiCueRevealSource
import moe.antimony.hoshi.features.sasayaki.SasayakiSheetTab
import moe.antimony.hoshi.features.sasayaki.SasayakiSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderWebViewStateHolderTest {
    @Test
    fun fullscreenImagesReturnToContentsOrLeaveTheReadingPageInFocus() {
        val holder = stateHolder()
        val image = ReaderFullscreenImage("cover", ReaderWebResource("image/png", null, byteArrayOf(1)))
        holder.openGoToFromMenu()
        holder.selectGoToTab(ReaderGoToTab.Gallery)
        holder.showFullscreenImage(image)
        assertEquals(image, holder.fullscreenImage)
        holder.dismissFullscreenImage()
        assertNull(holder.fullscreenImage)
        assertTrue(holder.showGoTo)
        assertEquals(ReaderGoToTab.Gallery, holder.selectedGoToTab)
        assertFalse(holder.focusMode)

        holder.dismissGoTo()
        holder.showReaderMenu()
        holder.showFullscreenImage(image)
        assertTrue(holder.focusMode)
        assertFalse(holder.showReaderMenu)
        holder.dismissFullscreenImage()
        assertTrue(holder.focusMode)
        assertFalse(holder.showGoTo)
    }

    @Test
    fun syncedBookmarkRestoresSamePositionWithoutAddingJumpHistory() {
        val holder = stateHolder(initialIndex = 2)
        holder.jumpToWithHistory(ReaderChapterPosition(3, 0.1))
        holder.markWebViewRestored()
        val epoch = holder.webViewRestoreEpoch
        holder.applySyncedBookmark(ReaderChapterPosition(3, 0.1))
        assertEquals(epoch + 1, holder.webViewRestoreEpoch)
        assertTrue(holder.isWebViewRestoring)
        assertEquals(ReaderChapterPosition(2, 0.0), holder.backTargetPosition)
        assertNull(holder.recordContinuousScrollProgress(ReaderChapterPosition(holder.readerPosition.loadPosition.index, 0.9), epoch))
        holder.markWebViewRestored()
        assertEquals(ReaderChapterPosition(3, 0.1), holder.readerPosition.displayedPosition)
    }

    @Test
    fun ordinaryRestoreRepaintsOnlyAnUnchangedCueInTheInstalledChapter() {
        val cue = PendingSasayakiCue(sasayakiProgressCue(80), true, SasayakiCueRevealSource.NaturalPlayback)
        val next = cue.copy(cue = sasayakiProgressCue(120))
        assertEquals(
            """window.hoshiReader.highlightSasayakiCue("cue", false)""",
            readerSasayakiRestoreHighlight(cue, null, 0),
        )
        assertEquals(readerSasayakiRestoreHighlight(cue, null, 0),
            readerSasayakiRestoreHighlight(cue.copy(reveal = false), null, 0))
        assertNull(readerSasayakiRestoreHighlight(null, null, 0))
        assertNull(readerSasayakiRestoreHighlight(cue, next, 0))
        assertNull(readerSasayakiRestoreHighlight(cue, null, 1))
    }

    @Test
    fun rendererRecoveryPreservesUnfinishedCueLandingButDoesNotRevealCompletedCue() {
        val cue = PendingSasayakiCue(sasayakiProgressCue(80), true, SasayakiCueRevealSource.DirectJump)
        val queued = cue.copy(cue = sasayakiProgressCue(120))
        assertEquals(cue, readerSasayakiCueAfterRendererTermination(null, cue, null, cue))
        assertEquals(cue, readerSasayakiCueAfterRendererTermination(null, null, cue.cue, cue))
        assertEquals(queued, readerSasayakiCueAfterRendererTermination(queued, cue, null, cue))
        assertEquals(cue.copy(reveal = false), readerSasayakiCueAfterRendererTermination(null, null, null, cue))
        assertNull(readerSasayakiCueAfterRendererTermination(null, null, null, null))
    }

    @Test
    fun rendererTerminationRestoresLatestAcceptedPositionAndKeepsHistory() {
        val holder = stateHolder(initialIndex = 2)
        holder.jumpToWithHistory(ReaderChapterPosition(3, 0.1))
        holder.markWebViewRestored()
        val oldEpoch = holder.webViewRestoreEpoch
        holder.recordContinuousScrollProgress(ReaderChapterPosition(holder.readerPosition.loadPosition.index, 0.67), oldEpoch)

        assertTrue(holder.onRendererTerminated(ReaderRendererTermination(0)))

        assertEquals(ReaderChapterPosition(3, 0.67), holder.readerPosition.loadPosition)
        assertEquals(ReaderChapterPosition(2, 0.0), holder.backTargetPosition)
        assertEquals(1, holder.webViewGeneration)
        assertTrue(holder.isWebViewRestoring)
        assertFalse(holder.canAcceptReaderNavigationInput())
        assertNull(holder.recordContinuousScrollProgress(ReaderChapterPosition(holder.readerPosition.loadPosition.index, 0.9), oldEpoch))
        assertFalse(holder.onRendererTerminated(ReaderRendererTermination(0)))
        assertEquals(1, holder.webViewGeneration)
        holder.markWebViewRestored()
        assertNull(holder.recordContinuousScrollProgress(ReaderChapterPosition(holder.readerPosition.loadPosition.index, 0.9), oldEpoch))
        assertEquals(ReaderChapterPosition(3, 0.67), holder.readerPosition.displayedPosition)
    }

    @Test
    fun repeatedTerminationDuringRestoreKeepsPendingNavigationTarget() {
        val holder = stateHolder(initialIndex = 2)
        holder.jumpTo(ReaderChapterPosition(4, 0.3), "section")
        assertTrue(holder.onRendererTerminated(ReaderRendererTermination(0)))
        assertEquals("section", holder.readerPosition.loadFragment)
        assertTrue(holder.onRendererTerminated(ReaderRendererTermination(1)))
        assertEquals(ReaderChapterPosition(4, 0.3), holder.readerPosition.loadPosition)
        holder.markWebViewRestored()
        holder.recordDisplayedProgress(0.55)
        assertTrue(holder.onRendererTerminated(ReaderRendererTermination(2)))
        assertNull(holder.readerPosition.loadFragment)
        assertEquals(ReaderChapterPosition(4, 0.55), holder.readerPosition.loadPosition)
    }

    @Test
    fun recordsDisplayedProgressWithoutChangingLoadTarget() {
        val holder = stateHolder(initialIndex = 2)

        val saved = holder.recordDisplayedProgress(0.42)

        assertEquals(ReaderChapterPosition(index = 2, progress = 0.0), holder.readerPosition.loadPosition)
        assertEquals(ReaderChapterPosition(index = 2, progress = 0.42), holder.readerPosition.displayedPosition)
        assertEquals(holder.readerPosition.displayedPosition, saved)
    }

    @Test
    fun chapterLimitNavigationUpdatesLoadAndDisplayedPositions() {
        val holder = stateHolder(initialIndex = 2)

        val next = holder.goToNextChapter(lastIndex = 3)
        val previous = holder.goToPreviousChapter()

        assertEquals(ReaderChapterPosition(index = 3, progress = 0.0), next)
        assertEquals(ReaderChapterPosition(index = 2, progress = 1.0), previous)
        assertEquals(previous, holder.readerPosition.loadPosition)
        assertEquals(previous, holder.readerPosition.displayedPosition)
    }

    @Test
    fun activeJumpRecordsDisplayedOriginAndClearsForwardHistory() {
        val holder = stateHolder(initialIndex = 2)
        holder.recordDisplayedProgress(0.42)

        holder.jumpToWithHistory(ReaderChapterPosition(index = 5, progress = 0.0))
        holder.navigateBackInJumpHistory()
        holder.navigateForwardInJumpHistory()
        holder.jumpToWithHistory(ReaderChapterPosition(index = 7, progress = 0.0))

        assertEquals(ReaderChapterPosition(index = 5, progress = 0.0), holder.backTargetPosition)
        assertNull(holder.forwardTargetPosition)
        assertEquals(ReaderChapterPosition(index = 7, progress = 0.0), holder.readerPosition.displayedPosition)
    }

    @Test
    fun jumpingToCurrentDisplayedPositionDoesNotStartRestoreOrRecordHistory() {
        val holder = stateHolder(initialIndex = 2)
        holder.markWebViewRestored()
        holder.recordDisplayedProgress(0.42)

        val saved = holder.jumpToWithHistory(ReaderChapterPosition(index = 2, progress = 0.42))

        assertEquals(ReaderChapterPosition(index = 2, progress = 0.42), saved)
        assertEquals(ReaderChapterPosition(index = 2, progress = 0.42), holder.readerPosition.displayedPosition)
        assertTrue(holder.canAcceptReaderNavigationInput())
        assertNull(holder.backTargetPosition)
    }

    @Test
    fun jumpingToCurrentLoadPositionAfterDisplayedProgressMovedStartsNewRestoreEpoch() {
        val holder = stateHolder(initialIndex = 2, initialProgress = 0.42)
        holder.markWebViewRestored()
        holder.recordDisplayedProgress(0.50)
        val previousEpoch = holder.webViewRestoreEpoch

        val saved = holder.jumpToWithHistory(ReaderChapterPosition(index = 2, progress = 0.42))

        assertEquals(ReaderChapterPosition(index = 2, progress = 0.42), saved)
        assertTrue(holder.isWebViewRestoring)
        assertEquals(previousEpoch + 1, holder.webViewRestoreEpoch)
    }

    @Test
    fun jumpHistoryBackAndForwardMirrorIosReaderBehavior() {
        val holder = stateHolder(initialIndex = 2)
        holder.recordDisplayedProgress(0.42)
        holder.jumpToWithHistory(ReaderChapterPosition(index = 5, progress = 0.0))
        holder.recordDisplayedProgress(0.25)

        val back = holder.navigateBackInJumpHistory()
        val forward = holder.navigateForwardInJumpHistory()

        assertEquals(ReaderChapterPosition(index = 2, progress = 0.42), back)
        assertEquals(ReaderChapterPosition(index = 5, progress = 0.25), forward)
        assertEquals(ReaderChapterPosition(index = 2, progress = 0.42), holder.backTargetPosition)
        assertNull(holder.forwardTargetPosition)
    }

    @Test
    fun ordinaryChapterNavigationDoesNotRecordJumpHistory() {
        val holder = stateHolder(initialIndex = 2)

        holder.goToNextChapter(lastIndex = 3)
        holder.goToPreviousChapter()

        assertNull(holder.backTargetPosition)
        assertNull(holder.forwardTargetPosition)
    }

    @Test
    fun manualProgressClearsForwardHistoryWhenNoBackTargetRemains() {
        val holder = stateHolder(initialIndex = 2)
        holder.jumpToWithHistory(ReaderChapterPosition(index = 5, progress = 0.0))
        holder.navigateBackInJumpHistory()

        holder.recordDisplayedProgress(0.6)
        holder.clearForwardHistoryAfterManualMovement()

        assertNull(holder.backTargetPosition)
        assertNull(holder.forwardTargetPosition)
    }

    @Test
    fun manualMovementClearsTheOldForwardBranchAndBackCreatesANewOne() {
        val holder = stateHolder(initialIndex = 1)
        holder.jumpToWithHistory(ReaderChapterPosition(index = 2, progress = 0.0))
        holder.jumpToWithHistory(ReaderChapterPosition(index = 3, progress = 0.0))
        holder.navigateBackInJumpHistory()

        holder.recordDisplayedProgress(0.6)
        holder.clearForwardHistoryAfterManualMovement()

        assertEquals(ReaderChapterPosition(index = 1, progress = 0.0), holder.backTargetPosition)
        assertNull(holder.navigateForwardInJumpHistory())
        assertEquals(ReaderChapterPosition(index = 1), holder.navigateBackInJumpHistory())
        assertEquals(ReaderChapterPosition(index = 2, progress = 0.6), holder.navigateForwardInJumpHistory())
        assertNull(holder.forwardTargetPosition)
    }

    @Test
    fun attemptingToTurnPastTheBookBoundaryKeepsForwardHistory() {
        val holder = stateHolder(initialIndex = 0)
        val destination = ReaderChapterPosition(index = 1)
        holder.jumpToWithHistory(destination)
        holder.navigateBackInJumpHistory()
        holder.markWebViewRestored()

        assertNull(holder.goToPreviousChapter())
        assertEquals(destination, holder.navigateForwardInJumpHistory())
    }

    @Test
    fun continuousScrollProgressIsIgnoredWhileWebViewIsRestoringLikeIos() {
        val holder = stateHolder(initialIndex = 2)

        val next = holder.goToNextChapter(lastIndex = 3)
        val ignored = holder.recordContinuousScrollProgress(ReaderChapterPosition(holder.readerPosition.loadPosition.index, 0.72), holder.webViewRestoreEpoch)

        assertEquals(ReaderChapterPosition(index = 3, progress = 0.0), next)
        assertNull(ignored)
        assertEquals(ReaderChapterPosition(index = 3, progress = 0.0), holder.readerPosition.displayedPosition)

        holder.markWebViewRestored()
        val saved = holder.recordContinuousScrollProgress(ReaderChapterPosition(4, 0.12), holder.webViewRestoreEpoch)

        assertEquals(ReaderChapterPosition(index = 4, progress = 0.12), saved)
        assertEquals(next, holder.readerPosition.loadPosition)
        assertEquals(saved, holder.readerPosition.displayedPosition)
    }

    @Test
    fun restoreCompletionActionKeepsReaderRestoringUntilWebViewIsVisible() {
        var restoreCompletedCount = 0

        val afterVisible = readerRestoreCompletionAfterVisibleAction(
            chapterFragment = null,
            evaluateProgress = { error("Progress should not be evaluated without a fragment") },
            onSaveProgress = { error("Progress should not be saved without a fragment") },
            onRestoreCompleted = { restoreCompletedCount += 1 },
        )

        assertEquals(0, restoreCompletedCount)

        var finishReveal: (() -> Unit)? = null
        afterVisible { finishReveal = it }
        assertEquals(0, restoreCompletedCount)
        requireNotNull(finishReveal).invoke()

        assertEquals(1, restoreCompletedCount)
    }

    @Test
    fun fragmentRestoreCompletionEvaluatesProgressOnlyAfterWebViewIsVisible() {
        val events = mutableListOf<String>()

        val afterVisible = readerRestoreCompletionAfterVisibleAction(
            chapterFragment = "chapter-anchor",
            evaluateProgress = { callback ->
                events += "evaluate"
                callback("\"0.42\"")
            },
            onSaveProgress = { progress -> events += "save $progress" },
            onRestoreCompleted = { events += "restored" },
        )

        assertTrue(events.isEmpty())

        afterVisible { onShown ->
            events += "visible"
            onShown()
        }

        assertEquals(listOf("visible", "evaluate", "save 0.42", "restored"), events)
    }

    @Test
    fun restoreCompletionCanRunSasayakiLandingBeforeWebViewIsVisible() {
        val events = mutableListOf<String>()

        val completion = readerRestoreCompletionAfterVisibleAction(
            chapterFragment = null,
            evaluateProgress = { error("Progress should not be evaluated without a fragment") },
            onSaveProgress = { error("Progress should not be saved without a fragment") },
            onRestoreCompleted = { events += "restored" },
            beforeVisible = { show, completeAfterVisible ->
                events += "sasayaki"
                show {
                    events += "save"
                    completeAfterVisible()
                }
            },
        )

        completion { onShown ->
            events += "visible"
            onShown()
        }

        assertEquals(listOf("sasayaki", "visible", "save", "restored"), events)
    }

    @Test
    fun staleRestoreCompletionDoesNotMarkReaderRestoredWhenShowIsRejected() {
        val events = mutableListOf<String>()

        val completion = readerRestoreCompletionAfterVisibleAction(
            chapterFragment = null,
            evaluateProgress = { error("Progress should not be evaluated without a fragment") },
            onSaveProgress = { error("Progress should not be saved without a fragment") },
            onRestoreCompleted = { events += "restored" },
            beforeVisible = { show, completeAfterVisible ->
                events += "sasayaki"
                show {
                    events += "save"
                    completeAfterVisible()
                }
            },
        )

        completion {
            events += "stale"
        }

        assertEquals(listOf("sasayaki", "stale"), events)
    }

    @Test
    fun sasayakiChapterLoadResetsStatisticsBaselineAfterSavingHiddenJumpTarget() {
        val events = mutableListOf<String>()
        val statistics = mapOf("session" to moe.antimony.hoshi.features.sync.Timestamped<moe.antimony.hoshi.epub.ReadingSession?>(1, moe.antimony.hoshi.epub.ReadingSession(0, 1, 12)))
        val target = ReaderChapterPosition(index = 3, progress = 0.75)

        val saved = readerSasayakiChapterLoadPosition(
            saveStatistics = {
                events += "flush"
                statistics
            },
            jumpToTarget = {
                events += "jump"
                target
            },
            resetStatisticsBaseline = {
                events += "reset"
            },
            saveReaderPosition = { position, savedStatistics ->
                events += "save ${position.index}:${position.progress} ${savedStatistics?.values?.single()?.value?.charactersRead}"
            },
        )

        assertEquals(target, saved)
        assertEquals(listOf("flush", "jump", "save 3:0.75 12", "reset"), events)
    }

    @Test
    fun sasayakiCueProgressUsesCueStartWithinTargetChapter() {
        val book = sasayakiProgressBook(chapterCount = 1_000)

        assertEquals(0.75, readerSasayakiCueProgress(book, sasayakiProgressCue(start = 750)), 0.0)
    }

    @Test
    fun sasayakiCueProgressClampsCueStartToChapterBounds() {
        val book = sasayakiProgressBook(chapterCount = 1_000)

        assertEquals(0.0, readerSasayakiCueProgress(book, sasayakiProgressCue(start = -1)), 0.0)
        assertEquals(1.0, readerSasayakiCueProgress(book, sasayakiProgressCue(start = 1_001)), 0.0)
    }

    @Test
    fun sasayakiCueProgressFallsBackWithoutUsableChapterMetadata() {
        val zeroCountBook = sasayakiProgressBook(chapterCount = 0)
        val missingInfoBook = zeroCountBook.copy(
            bookInfo = BookInfo(characterCount = 0, chapterInfo = emptyMap()),
        )
        val missingChapterCue = sasayakiProgressCue(start = 10).copy(chapterIndex = 2)

        assertEquals(0.0, readerSasayakiCueProgress(zeroCountBook, sasayakiProgressCue(start = 10)), 0.0)
        assertEquals(0.0, readerSasayakiCueProgress(missingInfoBook, sasayakiProgressCue(start = 10)), 0.0)
        assertEquals(0.0, readerSasayakiCueProgress(zeroCountBook, missingChapterCue), 0.0)
    }

    @Test
    fun sasayakiCrossChapterInitialProgressTargetsCueOnlyWhenJumpingBackward() {
        val book = sasayakiProgressBook(chapterCount = 1_000)
        val cue = sasayakiProgressCue(start = 750)

        assertEquals(
            0.75,
            readerSasayakiCrossChapterInitialProgress(book, cue, currentChapterIndex = 1),
            0.0,
        )
        assertEquals(
            0.0,
            readerSasayakiCrossChapterInitialProgress(book, cue, currentChapterIndex = -1),
            0.0,
        )
    }

    @Test
    fun readerNavigationInputIsIgnoredWhileWebViewIsRestoring() {
        val holder = stateHolder(initialIndex = 2)

        assertFalse(holder.canAcceptReaderNavigationInput())

        holder.markWebViewRestored()
        assertTrue(holder.canAcceptReaderNavigationInput())

        holder.goToNextChapter(lastIndex = 3)
        assertFalse(holder.canAcceptReaderNavigationInput())
    }

    @Test
    fun restorationStartsOnOpenAndRestartsWhenChangingChapters() {
        val holder = stateHolder(initialIndex = 2)
        assertTrue(holder.isWebViewRestoring)
        holder.markWebViewRestored()
        assertFalse(holder.isWebViewRestoring)
        holder.goToNextChapter(lastIndex = 3)
        assertTrue(holder.isWebViewRestoring)
    }

    @Test
    fun staleContinuousScrollProgressFromPreviousRestoreEpochIsIgnored() {
        val holder = stateHolder(initialIndex = 2)
        holder.markWebViewRestored()
        val oldEpoch = holder.webViewRestoreEpoch

        holder.goToNextChapter(lastIndex = 3)
        holder.markWebViewRestored()
        val staleProgress = holder.recordContinuousScrollProgress(ReaderChapterPosition(holder.readerPosition.loadPosition.index, 0.72), oldEpoch)

        assertNull(staleProgress)
        assertEquals(ReaderChapterPosition(index = 3, progress = 0.0), holder.readerPosition.displayedPosition)
    }

    @Test
    fun staleContinuousScrollDisplayProgressFromPreviousRestoreEpochIsIgnored() {
        val holder = stateHolder(initialIndex = 2)
        holder.markWebViewRestored()
        val oldEpoch = holder.webViewRestoreEpoch

        holder.goToNextChapter(lastIndex = 3)
        holder.markWebViewRestored()
        val staleProgress = holder.recordContinuousScrollProgress(ReaderChapterPosition(holder.readerPosition.loadPosition.index, 1.0), oldEpoch)

        assertNull(staleProgress)
        assertEquals(ReaderChapterPosition(index = 3, progress = 0.0), holder.readerPosition.displayedPosition)
    }

    @Test
    fun viewportResizeAfterInitialMeasureReloadsAtDisplayedPosition() {
        val holder = stateHolder(initialIndex = 1)

        holder.updateViewportSize(IntSize(800, 1200))
        holder.recordDisplayedProgress(0.35)
        holder.updateViewportSize(IntSize(900, 1200))

        assertEquals(ReaderChapterPosition(index = 1, progress = 0.35), holder.readerPosition.loadPosition)
        assertEquals(IntSize(900, 1200), holder.webViewViewportSize)
    }

    @Test
    fun viewportResizeAfterInitialMeasureDismissesLookupPopups() {
        val holder = stateHolder(initialIndex = 1)
        holder.updateViewportSize(IntSize(800, 1200))
        holder.markWebViewRestored()
        holder.sasayakiLookupPause.pauseIfPlaying(true, true) { {} }
        holder.updateLookupPopups(listOf(lookupPopup()))

        holder.updateViewportSize(IntSize(900, 1200))

        assertTrue(holder.lookupPopups.isEmpty())
        assertFalse(holder.sasayakiLookupPause.pending)
    }

    @Test
    fun readerWebViewWaitsForMeasuredViewportBeforeInitialLoad() {
        assertFalse(readerWebViewReadyToLoad(IntSize.Zero))
        assertTrue(readerWebViewReadyToLoad(IntSize(800, 1200)))
    }

    @Test
    fun readerWebViewLoadKeyTracksContentReloadKey() {
        val baseSettings = ReaderSettings()
        val changedSettings = baseSettings.copy(fontSize = 28)
        val setupReloadKey = ReaderWebViewSetupReloadKey(
            initialProgress = 0.2,
            initialFragment = null,
            scanNonJapaneseText = false,
            contentLanguageProfile = ContentLanguageProfile.Default,
            fontFaceUrl = "https://appassets.androidplatform.net/fonts/default.ttf",
        )
        val viewportSize = IntSize(800, 1200)

        val baseLoadKey = readerWebViewLoadKey(
            baseUrl = "https://appassets.androidplatform.net/epub/chapter.xhtml",
            readerContentReloadKey = baseSettings.readerContentReloadKey(),
            readerSetupReloadKey = setupReloadKey,
            webViewViewportSize = viewportSize,
        )
        val changedLoadKey = readerWebViewLoadKey(
            baseUrl = "https://appassets.androidplatform.net/epub/chapter.xhtml",
            readerContentReloadKey = changedSettings.readerContentReloadKey(),
            readerSetupReloadKey = setupReloadKey,
            webViewViewportSize = viewportSize,
        )

        assertFalse(baseLoadKey == changedLoadKey)
    }

    @Test
    fun readerWebViewLoadKeyTracksChapterRestoreTarget() {
        val settings = ReaderSettings()
        val viewportSize = IntSize(800, 1200)

        val baseLoadKey = readerWebViewLoadKey(
            baseUrl = "https://appassets.androidplatform.net/epub/chapter.xhtml",
            readerContentReloadKey = settings.readerContentReloadKey(),
            readerSetupReloadKey = ReaderWebViewSetupReloadKey(
                initialProgress = 0.2,
                initialFragment = null,
                scanNonJapaneseText = false,
                contentLanguageProfile = ContentLanguageProfile.Default,
                fontFaceUrl = "https://appassets.androidplatform.net/fonts/default.ttf",
            ),
            webViewViewportSize = viewportSize,
        )
        val changedLoadKey = readerWebViewLoadKey(
            baseUrl = "https://appassets.androidplatform.net/epub/chapter.xhtml",
            readerContentReloadKey = settings.readerContentReloadKey(),
            readerSetupReloadKey = ReaderWebViewSetupReloadKey(
                initialProgress = 0.6,
                initialFragment = null,
                scanNonJapaneseText = false,
                contentLanguageProfile = ContentLanguageProfile.Default,
                fontFaceUrl = "https://appassets.androidplatform.net/fonts/default.ttf",
            ),
            webViewViewportSize = viewportSize,
        )

        assertFalse(baseLoadKey == changedLoadKey)
    }

    @Test
    fun readerWebViewRestoreTokenTracksRestoreEpochEvenWhenLoadKeyIsUnchanged() {
        val loadKey = "https://appassets.androidplatform.net/epub/chapter.xhtml#reader-load"

        val baseToken = readerWebViewRestoreToken(loadKey, restoreEpoch = 1)
        val changedToken = readerWebViewRestoreToken(loadKey, restoreEpoch = 2)

        assertFalse(baseToken == changedToken)
    }

    @Test
    fun readerWebViewLoadKeyIgnoresThemeOnlySettings() {
        val baseSettings = ReaderSettings(theme = ReaderTheme.Light)
        val changedSettings = baseSettings.copy(theme = ReaderTheme.Dark)
        val setupReloadKey = ReaderWebViewSetupReloadKey(
            initialProgress = 0.2,
            initialFragment = null,
            scanNonJapaneseText = false,
            contentLanguageProfile = ContentLanguageProfile.Default,
            fontFaceUrl = "https://appassets.androidplatform.net/fonts/default.ttf",
        )
        val viewportSize = IntSize(800, 1200)

        val baseLoadKey = readerWebViewLoadKey(
            baseUrl = "https://appassets.androidplatform.net/epub/chapter.xhtml",
            readerContentReloadKey = baseSettings.readerContentReloadKey(),
            readerSetupReloadKey = setupReloadKey,
            webViewViewportSize = viewportSize,
        )
        val changedLoadKey = readerWebViewLoadKey(
            baseUrl = "https://appassets.androidplatform.net/epub/chapter.xhtml",
            readerContentReloadKey = changedSettings.readerContentReloadKey(),
            readerSetupReloadKey = setupReloadKey,
            webViewViewportSize = viewportSize,
        )

        assertEquals(baseLoadKey, changedLoadKey)
    }

    @Test
    fun sasayakiTopToggleSpaceIsReservedBeforeSidecarsAreParsed() {
        val root = createTempDirectory("hoshi-sasayaki-sidecar").toFile()
        try {
            assertFalse(readerShouldReserveSasayakiTopToggle(root, SasayakiSettings()))

            root.resolve("sasayaki_match.json").writeText("{}")
            root.resolve("sasayaki_playback.json").writeText("{}")

            assertTrue(readerShouldReserveSasayakiTopToggle(root, SasayakiSettings()))
            assertFalse(readerShouldReserveSasayakiTopToggle(root, SasayakiSettings(enabled = false)))
            assertFalse(readerShouldReserveSasayakiTopToggle(root, SasayakiSettings(showReaderToggle = false)))
        } finally {
            root.deleteRecursively()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun rapidAppearanceEditsRestoreOnlyTheFinalLayoutAndDismissalFlushesThePreview() = runTest {
        val holder = stateHolder(initialIndex = 1)
        val initial = holder.effectiveSettings
        holder.markWebViewRestored()
        holder.recordDisplayedProgress(0.35)
        holder.openAppearanceFromMenu()
        val epoch = holder.webViewRestoreEpoch
        var preview: Job? = null
        repeat(5) { step ->
            preview?.cancel()
            preview = launch { holder.syncSettings(initial.copy(fontSize = initial.fontSize + step + 1)) }
            advanceTimeBy(150)
            assertEquals(epoch, holder.webViewRestoreEpoch)
        }
        preview?.join()
        assertEquals(initial.fontSize + 5, holder.effectiveSettings.fontSize)
        assertEquals(epoch + 1, holder.webViewRestoreEpoch)
        assertEquals(ReaderChapterPosition(1, 0.35), holder.readerPosition.loadPosition)

        val final = holder.effectiveSettings.copy(horizontalPadding = 12)
        val pending = launch { holder.syncSettings(final) }
        runCurrent()
        holder.dismissAppearance()
        pending.cancel()
        val dismissedAt = testScheduler.currentTime
        holder.syncSettings(final)
        assertEquals(dismissedAt, testScheduler.currentTime)
        assertEquals(final, holder.effectiveSettings)
    }

    @Test
    fun syncedLayoutSettingsReloadAtDisplayedPosition() = runTest {
        val holder = stateHolder(initialIndex = 1)
        holder.markWebViewRestored()
        holder.recordDisplayedProgress(0.35)
        val previousEpoch = holder.webViewRestoreEpoch

        holder.syncSettings(ReaderSettings(verticalPadding = 22))

        assertEquals(ReaderChapterPosition(index = 1, progress = 0.35), holder.readerPosition.loadPosition)
        assertEquals(22, holder.effectiveSettings.verticalPadding)
        assertTrue(holder.isWebViewRestoring)
        assertEquals(previousEpoch + 1, holder.webViewRestoreEpoch)
    }

    @Test
    fun syncedChromeOnlySettingsDoNotReloadWebView() = runTest {
        val holder = stateHolder(initialIndex = 1)
        holder.markWebViewRestored()
        val previousEpoch = holder.webViewRestoreEpoch

        holder.syncSettings(ReaderSettings(showTitle = false, alwaysShowProgress = false, showProgressTop = false))

        assertFalse(holder.isWebViewRestoring)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)
    }

    @Test
    fun syncedEInkModeDoesNotReloadWebView() = runTest {
        val holder = stateHolder(initialIndex = 1)
        holder.markWebViewRestored()
        val previousEpoch = holder.webViewRestoreEpoch

        holder.syncSettings(ReaderSettings(eInkMode = true))

        assertFalse(holder.isWebViewRestoring)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)
    }

    @Test
    fun paragraphEInkSwitchReloadsAtDisplayedPositionInBothDirections() = runTest {
        for (eInk in listOf(false, true)) {
            val settings = ReaderSettings(paragraphMode = true, eInkMode = eInk)
            val holder = ReaderWebViewStateHolder(settings, ReaderChapterPosition(1, 0.1))
            holder.markWebViewRestored()
            holder.recordDisplayedProgress(0.35)
            val epoch = holder.webViewRestoreEpoch

            holder.syncSettings(settings.copy(eInkMode = !eInk))

            assertEquals(ReaderChapterPosition(1, 0.35), holder.readerPosition.loadPosition)
            assertEquals(epoch + 1, holder.webViewRestoreEpoch)
            assertTrue(holder.isWebViewRestoring)
            assertFalse(holder.canAcceptReaderNavigationInput())
        }
        val continuous = ReaderSettings(viewMode = ReaderViewMode.Continuous, paragraphMode = true)
        assertEquals(continuous.readerContentReloadKey(), continuous.copy(eInkMode = true).readerContentReloadKey())
    }

    @Test
    fun centeringReloadsOnlyPaginatedParagraphsAtTheDisplayedPosition() = runTest {
        val settings = ReaderSettings(paragraphMode = true)
        val holder = ReaderWebViewStateHolder(settings, ReaderChapterPosition(1, 0.1))
        for (center in listOf(false, true)) {
            holder.markWebViewRestored()
            holder.recordDisplayedProgress(0.35)
            val epoch = holder.webViewRestoreEpoch
            holder.syncSettings(settings.copy(centerText = center))
            assertEquals(ReaderChapterPosition(1, 0.35), holder.readerPosition.loadPosition)
            assertEquals(epoch + 1, holder.webViewRestoreEpoch)
            assertTrue(holder.isWebViewRestoring)
        }
        for (inactive in listOf(ReaderSettings(), settings.copy(viewMode = ReaderViewMode.Continuous))) {
            assertEquals(inactive.readerContentReloadKey(), inactive.copy(centerText = false).readerContentReloadKey())
        }
    }

    @Test
    fun syncedPopupSettingsDoNotReloadWebView() = runTest {
        val holder = stateHolder(initialIndex = 1)
        holder.markWebViewRestored()
        val previousEpoch = holder.webViewRestoreEpoch

        holder.syncSettings(
            ReaderSettings(
                popupWidth = 420,
                popupHeight = 360,
                popupActionBar = true,
                popupFullWidth = true,
                popupSwipeToDismiss = false,
                popupSwipeThreshold = 45,
            ),
        )

        assertFalse(holder.isWebViewRestoring)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)
    }

    @Test
    fun readerContentReloadKeyIgnoresPopupSettings() {
        val base = ReaderSettings(viewMode = ReaderViewMode.Continuous)
        val popupOnly = base.copy(
            popupWidth = 420,
            popupHeight = 360,
            popupActionBar = true,
            popupFullWidth = true,
            popupSwipeToDismiss = false,
            popupSwipeThreshold = 45,
        )

        assertEquals(base.readerContentReloadKey(), popupOnly.readerContentReloadKey())
    }

    @Test
    fun readerContentReloadKeyIgnoresChromeSafeAreaSettings() {
        val base = ReaderSettings(viewMode = ReaderViewMode.Continuous)

        assertEquals(base.readerContentReloadKey(), base.copy(topSafeAreaDp = 72).readerContentReloadKey())
        assertEquals(base.readerContentReloadKey(), base.copy(bottomSafeAreaDp = 72).readerContentReloadKey())
    }

    @Test
    fun readerContentReloadKeyChangesForContentSettings() {
        val base = ReaderSettings()

        assertFalse(base.readerContentReloadKey() == base.copy(fontSize = 28).readerContentReloadKey())
        val furiganaKeys = FuriganaMode.entries.map { base.copy(furiganaMode = it).readerContentReloadKey() }
        assertEquals(4, furiganaKeys.toSet().size)
        assertFalse(base.readerContentReloadKey() == base.copy(verticalWriting = false).readerContentReloadKey())
        assertFalse(base.readerContentReloadKey() == base.copy(paragraphSpacing = 1.2).readerContentReloadKey())
    }

    @Test
    fun readerContentReloadKeyChangesForParagraphModeAndSplitSettings() {
        val base = ReaderSettings()
        val paragraph = base.copy(paragraphMode = true)

        assertFalse(base.readerContentReloadKey() == paragraph.readerContentReloadKey())
        assertFalse(
            paragraph.readerContentReloadKey() ==
                paragraph.copy(maxSentencesPerPage = 1).readerContentReloadKey(),
        )
        assertFalse(
            paragraph.readerContentReloadKey() ==
                paragraph.copy(maxSentencesPerPage = 4).readerContentReloadKey(),
        )
        assertFalse(
            paragraph.readerContentReloadKey() ==
                paragraph.copy(splitDialogue = true).readerContentReloadKey(),
        )
        assertEquals(paragraph.readerContentReloadKey(), paragraph.copy(textAnimation = true).readerContentReloadKey())
    }

    @Test
    fun readerContentReloadKeyIgnoresParagraphRevealSpeed() {
        val base = ReaderSettings(paragraphMode = true)
        val changedSpeed = base.copy(textAnimation = false)

        assertEquals(base.readerContentReloadKey(), changedSpeed.readerContentReloadKey())
    }

    @Test
    fun syncedParagraphRevealSpeedDoesNotReloadWebView() = runTest {
        val holder = stateHolder(initialIndex = 1)
        holder.markWebViewRestored()
        val previousEpoch = holder.webViewRestoreEpoch

        holder.syncSettings(ReaderSettings(textSpeed = 80))

        assertFalse(holder.isWebViewRestoring)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)
        assertEquals(80, holder.effectiveSettings.textSpeed)
    }

    @Test
    fun readerContentReloadKeyIgnoresParagraphClickAdvanceSetting() {
        val base = ReaderSettings(paragraphMode = true)

        assertEquals(base.readerContentReloadKey(), base.copy(paragraphClickAdvance = false).readerContentReloadKey())
    }

    @Test
    fun readerContentReloadKeyIgnoresAppearanceColors() {
        val base = ReaderSettings()

        assertEquals(base.readerContentReloadKey(), base.copy(theme = ReaderTheme.Dark).readerContentReloadKey())
        assertEquals(base.readerContentReloadKey(), base.copy(systemLightSepia = true).readerContentReloadKey())
        assertEquals(base.readerContentReloadKey(), base.copy(sepiaInvertInDark = true).readerContentReloadKey())
        assertEquals(base.readerContentReloadKey(), base.copy(eInkMode = true).readerContentReloadKey())
    }

    @Test
    fun readerAppearanceUpdateKeyTracksCustomContentColorsWithoutReloadingContent() {
        val base = ReaderSettings(
            theme = ReaderTheme.Custom,
            customBackgroundColor = 0xFF112233,
            customTextColor = 0xFF445566,
        )
        val backgroundChanged = base.copy(customBackgroundColor = 0xFF778899)
        val textChanged = base.copy(customTextColor = 0xFFABCDEF)

        assertEquals(base.readerContentReloadKey(), backgroundChanged.readerContentReloadKey())
        assertEquals(base.readerContentReloadKey(), textChanged.readerContentReloadKey())
        assertFalse(
            readerAppearanceUpdateKey(base, systemDark = false, sasayakiTextColor = 0xFF111111, sasayakiBackgroundColor = 0xFFFFFFFF) ==
                readerAppearanceUpdateKey(backgroundChanged, systemDark = false, sasayakiTextColor = 0xFF111111, sasayakiBackgroundColor = 0xFFFFFFFF),
        )
        assertFalse(
            readerAppearanceUpdateKey(base, systemDark = false, sasayakiTextColor = 0xFF111111, sasayakiBackgroundColor = 0xFFFFFFFF) ==
                readerAppearanceUpdateKey(textChanged, systemDark = false, sasayakiTextColor = 0xFF111111, sasayakiBackgroundColor = 0xFFFFFFFF),
        )
    }

    @Test
    fun readerAppearanceUpdateKeyTracksCustomTextColorWithoutReloadingContent() {
        val blue = ReaderSettings(theme = ReaderTheme.Custom, customTextColor = 0xFF5F8FFF)
        val red = blue.copy(customTextColor = 0xFFFF0000)
        val blueKey = readerAppearanceUpdateKey(blue, false, 0xFF111111, 0xFFFFFFFF)
        val redKey = readerAppearanceUpdateKey(red, false, 0xFF111111, 0xFFFFFFFF)

        assertEquals(blue.readerContentReloadKey(), red.readerContentReloadKey())
        assertEquals("#5f8fff", blueKey.textColorCss)
        assertEquals("#ff0000", redKey.textColorCss)
    }

    @Test
    fun readerAppearanceUpdateKeyTracksParagraphRevealSpeedWithoutReloadingContent() {
        val base = ReaderSettings(
            paragraphMode = true,
            textSpeed = 45,
        )
        val changedSpeed = base.copy(textSpeed = 90)

        assertEquals(base.readerContentReloadKey(), changedSpeed.readerContentReloadKey())
        assertFalse(
            readerAppearanceUpdateKey(base, systemDark = false, sasayakiTextColor = 0xFF111111, sasayakiBackgroundColor = 0xFFFFFFFF) ==
                readerAppearanceUpdateKey(changedSpeed, systemDark = false, sasayakiTextColor = 0xFF111111, sasayakiBackgroundColor = 0xFFFFFFFF),
        )
    }

    @Test
    fun focusModeTogglesWithoutReloadingTheReaderContent() {
        val holder = stateHolder(initialIndex = 1)
        holder.markWebViewRestored()
        val previousEpoch = holder.webViewRestoreEpoch

        holder.toggleFocusMode()

        assertTrue(holder.focusMode)
        assertFalse(holder.isWebViewRestoring)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)

        holder.toggleFocusMode()

        assertFalse(holder.focusMode)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)
    }

    @Test
    fun readerInteractionsEnterFocusModeWithoutReloadingTheReaderContent() {
        val holder = stateHolder(initialIndex = 1)
        holder.markWebViewRestored()
        val previousEpoch = holder.webViewRestoreEpoch

        holder.enterFocusModeForReaderInteraction()

        assertTrue(holder.focusMode)
        assertFalse(holder.isWebViewRestoring)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)

        holder.enterFocusModeForReaderInteraction()

        assertTrue(holder.focusMode)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)
    }

    @Test
    fun acceptedReaderNavigationInputEntersFocusModeWithoutReloadingTheReaderContent() {
        val holder = stateHolder(initialIndex = 1)
        holder.markWebViewRestored()
        holder.showReaderMenu()
        val previousEpoch = holder.webViewRestoreEpoch

        assertTrue(holder.beginReaderNavigationInput())

        assertTrue(holder.focusMode)
        assertFalse(holder.showReaderMenu)
        assertFalse(holder.isWebViewRestoring)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)
    }

    @Test
    fun readerNavigationInputIsRejectedWhileWebViewIsRestoringWithoutChangingFocus() {
        val holder = stateHolder(initialIndex = 1)

        assertFalse(holder.beginReaderNavigationInput())

        assertFalse(holder.focusMode)
        assertTrue(holder.isWebViewRestoring)
    }

    @Test
    fun readerTapTogglesFocusModeOnlyWhenNoPopupIsVisible() {
        val holder = stateHolder(initialIndex = 1)
        holder.markWebViewRestored()
        val previousEpoch = holder.webViewRestoreEpoch

        assertTrue(holder.toggleFocusModeFromReaderTap(hasVisiblePopups = false))
        assertTrue(holder.focusMode)

        assertFalse(holder.toggleFocusModeFromReaderTap(hasVisiblePopups = true))
        assertTrue(holder.focusMode)

        assertTrue(holder.toggleFocusModeFromReaderTap(hasVisiblePopups = false))
        assertFalse(holder.focusMode)
        assertEquals(previousEpoch, holder.webViewRestoreEpoch)
    }

    @Test
    fun continuousScrollFocusTrackerOnlyStartsFocusForRealScrollGestures() {
        val tracker = ReaderContinuousScrollFocusTracker()

        tracker.onDown()
        assertFalse(tracker.onMove(2f, 2f))
        assertTrue(tracker.onMove(12f, 1f))
        assertFalse(tracker.onMove(20f, 1f))

        assertTrue(tracker.scrollGestureStarted)
        tracker.onDown()
        assertFalse(tracker.scrollGestureStarted)
        assertFalse(tracker.onMove(2f, 2f))

        tracker.onDown()
        assertTrue(tracker.onMove(0f, -12f))
    }

    @Test
    fun enteringFocusModeClosesTheReaderMenu() {
        val holder = stateHolder()
        holder.showReaderMenu()
        assertTrue(holder.showReaderMenu)

        holder.enterFocusModeForReaderInteraction()

        assertTrue(holder.focusMode)
        assertFalse(holder.showReaderMenu)
    }

    @Test
    fun backNavigationExitsFocusModeBeforeClosingReader() {
        val holder = stateHolder()
        holder.enterFocusModeForReaderInteraction()

        assertFalse(holder.handleBackNavigation())
        assertFalse(holder.focusMode)

        assertTrue(holder.handleBackNavigation())
    }

    @Test
    fun firstBackCanCloseReaderWithoutRevealingChrome() = runTest {
        val holder = stateHolder()
        holder.syncSettings(ReaderSettings(exitReaderOnFirstBack = true))
        holder.enterFocusModeForReaderInteraction()

        assertTrue(holder.handleBackNavigation())
        assertTrue(holder.focusMode)
    }

    @Test
    fun backNavigationClosesReaderWithVisibleChromeForEitherPreference() = runTest {
        for (exitOnFirstBack in listOf(false, true)) {
            val holder = stateHolder()
            holder.syncSettings(ReaderSettings(exitReaderOnFirstBack = exitOnFirstBack))

            assertTrue(holder.handleBackNavigation())
            assertFalse(holder.focusMode)
        }
    }

    @Test
    fun changingFirstBackPreferencePreservesContentAndUsesLatestValue() = runTest {
        val holder = stateHolder(initialIndex = 2, initialProgress = 0.4)
        holder.markWebViewRestored()
        holder.enterFocusModeForReaderInteraction()
        val restoreEpoch = holder.webViewRestoreEpoch
        val position = holder.readerPosition

        holder.syncSettings(ReaderSettings(exitReaderOnFirstBack = true))

        assertTrue(holder.handleBackNavigation())
        assertTrue(holder.focusMode)
        assertEquals(restoreEpoch, holder.webViewRestoreEpoch)
        assertEquals(position, holder.readerPosition)
        assertFalse(holder.isWebViewRestoring)

        holder.syncSettings(ReaderSettings(exitReaderOnFirstBack = false))

        assertFalse(holder.handleBackNavigation())
        assertFalse(holder.focusMode)
        assertEquals(restoreEpoch, holder.webViewRestoreEpoch)
        assertEquals(position, holder.readerPosition)
        assertFalse(holder.isWebViewRestoring)
    }

    @Test
    fun replacingLookupStackKeepsBothNarrationSourcesPausedUntilFinalDismissal() {
        for (tts in listOf(false, true)) {
            val holder = stateHolder()
            val pauseState = if (tts) holder.ttsLookupPause else holder.sasayakiLookupPause
            var pauses = 0
            var resumes = 0
            pauseState.pauseIfPlaying(true, true) { pauses++; { resumes++ } }
            holder.updateLookupPopups(listOf(lookupPopup()))
            holder.updateLookupPopups(listOf(lookupPopup().copy(id = "replacement")))
            // A second selection must not replace the original resume even with a stale playing snapshot.
            pauseState.pauseIfPlaying(true, true) { pauses++; { resumes++ } }
            assertEquals(1, pauses)
            assertEquals(0, resumes)
            assertTrue(pauseState.pending)
            holder.updateLookupPopups(emptyList())
            holder.updateLookupPopups(emptyList())
            assertEquals(1, resumes)
            assertFalse(pauseState.pending)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun dismissedMiningContinuesWhileTheReopenedPopupCanPrepareIndependently() = runTest {
        val holder = stateHolder()
        val original = lookupPopup()
        val child = lookupPopup()
        val reopened = lookupPopup()
        val finishWrite = CompletableDeferred<Unit>()
        val written = mutableListOf<String>()
        val replies = mutableListOf<String>()
        fun submit(popup: LookupPopupItem, write: suspend () -> Unit) {
            holder.startLookupMining(backgroundScope, popup.id, onResult = { replies += popup.id }) {
                write()
                written += popup.id
                true
            }
        }
        holder.updateLookupPopups(listOf(original, child))
        submit(original) {
            finishWrite.await()
        }
        submit(child) {}
        advanceTimeBy(1_000)
        assertEquals(listOf(child.id), written)

        holder.updateLookupPopups(emptyList())
        holder.updateLookupPopups(listOf(reopened))
        submit(reopened) {}
        runCurrent()
        assertEquals(listOf(child.id, reopened.id), written)

        finishWrite.complete(Unit)
        runCurrent()
        assertEquals(listOf(child.id, reopened.id, original.id), written)
        assertEquals(listOf(child.id, reopened.id), replies)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun leavingReaderCancelsAcceptedMiningAfterPopupDismissal() = runTest {
        val holder = stateHolder()
        val popup = lookupPopup()
        val prepared = CompletableDeferred<Unit>()
        var completed = false
        holder.updateLookupPopups(listOf(popup))
        holder.startLookupMining(backgroundScope, popup.id, onResult = { error("Unexpected reply") }) {
            prepared.await()
            completed = true
            true
        }
        runCurrent()
        holder.updateLookupPopups(emptyList())
        backgroundScope.cancel()
        prepared.complete(Unit)
        runCurrent()
        assertFalse(completed)
    }

    @Test
    fun lookupPauseClearingOrDisabledAutoPauseNeverResumesPlayback() {
        val holder = stateHolder()
        for (pauseState in listOf(holder.sasayakiLookupPause, holder.ttsLookupPause)) {
            var resumes = 0
            pauseState.pauseIfPlaying(true, false) { error("Already paused") }
            assertFalse(pauseState.pending)
            pauseState.pauseIfPlaying(false, true) { error("Auto-pause disabled") }
            assertFalse(pauseState.pending)
            pauseState.pauseIfPlaying(true, true) { { resumes++ } }
            pauseState.clear()
            holder.updateLookupPopups(emptyList())
            assertEquals(0, resumes)
            pauseState.pauseIfPlaying(true, true) { { resumes++ } }
            pauseState.pauseIfPlaying(false, true) { error("Auto-pause disabled") }
            holder.updateLookupPopups(emptyList())
            assertEquals(0, resumes)
        }
    }

    @Test
    fun menuActionsOpenOnlyTheRequestedSheet() {
        val holder = stateHolder()

        holder.showReaderMenu()
        holder.openAppearanceFromMenu()
        assertFalse(holder.showReaderMenu)
        assertTrue(holder.showAppearance)

        holder.dismissAppearance()
        holder.showReaderMenu()
        holder.openDisplaySettingsFromMenu()
        assertFalse(holder.showReaderMenu)
        assertTrue(holder.showDisplaySettings)

        holder.dismissDisplaySettings()
        holder.showReaderMenu()
        holder.openGoToFromMenu()
        assertFalse(holder.showReaderMenu)
        assertTrue(holder.showGoTo)

        holder.dismissGoTo()
        holder.showReaderMenu()
        holder.openSasayakiFromMenu(SasayakiSheetTab.Resources)
        assertFalse(holder.showReaderMenu)
        assertTrue(holder.showSasayaki)
    }

    @Test
    fun contentsTabSelectionSurvivesSheetDismissalWithinReaderSession() {
        val holder = stateHolder()

        assertEquals(ReaderGoToTab.Chapters, holder.selectedGoToTab)
        holder.openGoToFromMenu()
        holder.selectGoToTab(ReaderGoToTab.Gallery)
        holder.dismissGoTo()
        holder.openGoToFromMenu()

        assertEquals(ReaderGoToTab.Gallery, holder.selectedGoToTab)

        holder.selectGoToTab(ReaderGoToTab.Highlights)
        holder.dismissGoTo()
        holder.openGoToFromMenu()

        assertEquals(ReaderGoToTab.Highlights, holder.selectedGoToTab)
    }

    @Test
    fun sasayakiFirstOpenUsesCurrentDefaultAndLaterOpensKeepExplicitSelection() {
        val holder = stateHolder()

        holder.openSasayakiFromMenu(SasayakiSheetTab.Chapters)
        assertEquals(SasayakiSheetTab.Chapters, holder.selectedSasayakiTab)

        holder.selectSasayakiTab(SasayakiSheetTab.Settings)
        holder.dismissSasayaki()
        holder.openSasayakiFromMenu(SasayakiSheetTab.Resources)

        assertEquals(SasayakiSheetTab.Settings, holder.selectedSasayakiTab)
    }

    @Test
    fun sasayakiDataChangesDoNotReplaceFirstOpenTabSelection() {
        val holder = stateHolder()

        holder.openSasayakiFromMenu(SasayakiSheetTab.Resources)
        holder.openSasayakiFromMenu(SasayakiSheetTab.Chapters)

        assertEquals(SasayakiSheetTab.Resources, holder.selectedSasayakiTab)
    }

    @Test
    fun newReaderSessionResetsRememberedSheetTabs() {
        val previousSession = stateHolder()
        previousSession.selectGoToTab(ReaderGoToTab.Highlights)
        previousSession.openSasayakiFromMenu(SasayakiSheetTab.Chapters)
        previousSession.selectSasayakiTab(SasayakiSheetTab.Settings)

        val newSession = stateHolder()

        assertEquals(ReaderGoToTab.Chapters, newSession.selectedGoToTab)
        newSession.openSasayakiFromMenu(SasayakiSheetTab.Resources)
        assertEquals(SasayakiSheetTab.Resources, newSession.selectedSasayakiTab)
    }

    @Test
    fun statisticsBlockingSheetStaysVisibleUntilEveryOpenSheetIsDismissed() {
        val holder = stateHolder()

        assertFalse(holder.hasStatisticsBlockingSheet)
        holder.openAppearanceFromMenu()
        holder.openGoToFromMenu()
        assertTrue(holder.hasStatisticsBlockingSheet)

        holder.dismissAppearance()
        assertTrue(holder.hasStatisticsBlockingSheet)

        holder.dismissGoTo()
        assertFalse(holder.hasStatisticsBlockingSheet)
    }

    @Test
    fun readerMenuButtonTogglesMenuVisibility() {
        val holder = stateHolder()

        holder.toggleReaderMenu()
        assertTrue(holder.showReaderMenu)

        holder.toggleReaderMenu()
        assertFalse(holder.showReaderMenu)
    }

    @Test
    fun searchLandingWaitsForMatchingRestoreAndIsConsumedOnce() {
        val holder = stateHolder()
        holder.markWebViewRestored()
        val target = ReaderChapterPosition(1, 0.5)
        holder.jumpToSearchResult(target, offset = 20, length = 3)
        val epoch = holder.webViewRestoreEpoch
        assertNull(holder.takeSearchHighlight(1, epoch))
        holder.markWebViewRestored()
        assertNull(holder.takeSearchHighlight(0, epoch))
        assertNull(holder.takeSearchHighlight(1, epoch - 1))
        assertEquals(ReaderSearchHighlight(1, 20, 3), holder.takeSearchHighlight(1, epoch))
        assertNull(holder.takeSearchHighlight(1, epoch))
    }

    @Test
    fun newerSearchAndOrdinaryNavigationInvalidatePendingLanding() {
        val holder = stateHolder()
        holder.markWebViewRestored()
        holder.jumpToSearchResult(ReaderChapterPosition(0, 0.3), 3, 1)
        val oldEpoch = holder.webViewRestoreEpoch
        holder.jumpToSearchResult(ReaderChapterPosition(0, 0.6), 6, 2)
        holder.markWebViewRestored()
        assertNull(holder.takeSearchHighlight(0, oldEpoch))
        assertEquals(ReaderSearchHighlight(0, 6, 2), holder.takeSearchHighlight(0, holder.webViewRestoreEpoch))
        holder.jumpToSearchResult(ReaderChapterPosition(0, 0.8), 8, 1)
        holder.navigateBackInJumpHistory()
        holder.markWebViewRestored()
        assertNull(holder.takeSearchHighlight(0, holder.webViewRestoreEpoch))
        holder.navigateForwardInJumpHistory()
        holder.markWebViewRestored()
        assertNull(holder.takeSearchHighlight(0, holder.webViewRestoreEpoch))
    }

    @Test
    fun samePositionSearchStillRestoresWithoutDuplicatingHistory() {
        val holder = stateHolder(initialProgress = 0.4)
        holder.markWebViewRestored()
        val epoch = holder.webViewRestoreEpoch
        holder.jumpToSearchResult(ReaderChapterPosition(0, 0.4), 4, 0)
        assertTrue(holder.isWebViewRestoring)
        assertTrue(holder.webViewRestoreEpoch > epoch)
        assertNull(holder.backTargetPosition)
        holder.markWebViewRestored()
        assertEquals(ReaderSearchHighlight(0, 4, 0), holder.takeSearchHighlight(0, holder.webViewRestoreEpoch))
    }

    private fun stateHolder(
        initialIndex: Int = 0,
        initialProgress: Double = 0.0,
    ): ReaderWebViewStateHolder =
        ReaderWebViewStateHolder(
            initialSettings = ReaderSettings(),
            initialPosition = ReaderChapterPosition(
                index = initialIndex,
                progress = initialProgress,
            ),
        )

    private fun sasayakiProgressBook(chapterCount: Int): EpubBook {
        val chapter = EpubChapter(
            id = "chapter-1",
            href = "chapter-1.xhtml",
            mediaType = "application/xhtml+xml",
            html = "<p>chapter</p>",
        )
        return EpubBook(
            title = "Book",
            chapters = listOf(chapter),
            bookInfo = BookInfo(
                characterCount = chapterCount,
                chapterInfo = mapOf(
                    chapter.href to BookInfo.ChapterInfo(
                        spineIndex = 0,
                        currentTotal = 0,
                        chapterCount = chapterCount,
                    ),
                ),
            ),
        )
    }

    private fun sasayakiProgressCue(start: Int): SasayakiMatch =
        SasayakiMatch(
            id = "cue",
            startTime = 10.0,
            endTime = 12.0,
            text = "cue",
            chapterIndex = 0,
            start = start,
            length = 3,
        )

    private fun lookupPopup(): LookupPopupItem =
        LookupPopupItem(
            state = LookupPopupState(
                selection = ReaderSelectionData(
                    text = "corner",
                    sentence = "corner",
                    rect = ReaderSelectionRect(x = 100.0, y = 100.0, width = 50.0, height = 24.0),
                    normalizedOffset = 0,
                ),
                results = emptyList(),
                isVertical = false,
            ),
        )
}
