package moe.antimony.hoshi.features.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import moe.antimony.hoshi.features.dictionary.LookupPopupItem
import moe.antimony.hoshi.features.sasayaki.SasayakiSheetTab

private const val AppearancePreviewDelayMs = 250L

internal data class ReaderSearchHighlight(val chapterIndex: Int, val offset: Int, val length: Int)

internal class ReaderWebViewStateHolder(
    initialSettings: ReaderSettings,
    initialPosition: ReaderChapterPosition,
) {
    var effectiveSettings by mutableStateOf(initialSettings)
        private set

    var showAppearance by mutableStateOf(false)
        private set

    var showDisplaySettings by mutableStateOf(false)
        private set

    var showGoTo by mutableStateOf(false)
        private set

    var fullscreenImage by mutableStateOf<ReaderFullscreenImage?>(null)
        private set

    var selectedGoToTab by mutableStateOf(readerGoToDefaultTab())
        private set

    var showSasayaki by mutableStateOf(false)
        private set

    var selectedSasayakiTab by mutableStateOf(SasayakiSheetTab.Resources)
        private set

    private var hasInitializedSasayakiTab = false

    var showStatistics by mutableStateOf(false)
        private set

    val hasStatisticsBlockingSheet: Boolean
        get() = showAppearance || showDisplaySettings || showGoTo || showSasayaki || showStatistics

    var showReaderMenu by mutableStateOf(false)
        private set

    var focusMode by mutableStateOf(false)
        private set

    var lookupPopups by mutableStateOf<List<LookupPopupItem>>(emptyList())
        private set
    private val miningPopupIds = mutableSetOf<String>()

    var readerPosition by mutableStateOf(ReaderPositionState(initialPosition))
        private set

    private var backHistory by mutableStateOf<List<ReaderChapterPosition>>(emptyList())
    private var forwardHistory by mutableStateOf<List<ReaderChapterPosition>>(emptyList())

    val backTargetPosition: ReaderChapterPosition? get() = backHistory.lastOrNull()
    val forwardTargetPosition: ReaderChapterPosition? get() = forwardHistory.lastOrNull()

    var webViewViewportSize by mutableStateOf(IntSize.Zero)
        private set

    var isWebViewRestoring by mutableStateOf(true)
        private set

    var webViewGeneration by mutableIntStateOf(0)
        private set

    var webViewRestoreEpoch by mutableIntStateOf(0)
        private set

    val sasayakiLookupPause = ReaderLookupPauseState()
    val ttsLookupPause = ReaderLookupPauseState()

    suspend fun syncSettings(settings: ReaderSettings) {
        val shouldReloadContent = effectiveSettings.readerContentReloadKey() != settings.readerContentReloadKey()
        val safeAreaChanged = effectiveSettings.topSafeAreaDp != settings.topSafeAreaDp ||
            effectiveSettings.bottomSafeAreaDp != settings.bottomSafeAreaDp
        if (showAppearance && (shouldReloadContent || safeAreaChanged)) {
            // The settings effect cancels this wait on the next edit and flushes on sheet dismissal.
            delay(AppearancePreviewDelayMs)
        }
        effectiveSettings = settings
        if (shouldReloadContent) {
            prepareReloadAtDisplayedPosition()
        }
    }

    fun showReaderMenu() {
        showReaderMenu = true
    }

    fun toggleReaderMenu() {
        showReaderMenu = !showReaderMenu
    }

    fun dismissReaderMenu() {
        showReaderMenu = false
    }

    fun toggleFocusMode() {
        focusMode = !focusMode
        if (focusMode) {
            showReaderMenu = false
        }
    }

    fun enterFocusModeForReaderInteraction() {
        focusMode = true
        showReaderMenu = false
    }

    fun exitFocusMode() {
        focusMode = false
    }

    fun handleBackNavigation(): Boolean {
        if (focusMode && !effectiveSettings.exitReaderOnFirstBack) {
            exitFocusMode()
            return false
        }
        return true
    }

    fun toggleFocusModeFromReaderTap(hasVisiblePopups: Boolean): Boolean {
        if (hasVisiblePopups) return false
        toggleFocusMode()
        return true
    }

    fun openGoToFromMenu() {
        showReaderMenu = false
        showGoTo = true
    }

    fun showFullscreenImage(image: ReaderFullscreenImage) {
        if (!showGoTo) enterFocusModeForReaderInteraction()
        fullscreenImage = image
    }

    fun dismissFullscreenImage() {
        fullscreenImage = null
    }

    fun dismissGoTo() {
        showGoTo = false
    }

    fun selectGoToTab(tab: ReaderGoToTab) {
        selectedGoToTab = tab
    }

    fun openAppearanceFromMenu() {
        showReaderMenu = false
        showAppearance = true
    }

    fun dismissAppearance() {
        showAppearance = false
    }

    fun openDisplaySettingsFromMenu() {
        showReaderMenu = false
        showDisplaySettings = true
    }

    fun dismissDisplaySettings() {
        showDisplaySettings = false
    }

    fun openSasayakiFromMenu(initialTab: SasayakiSheetTab) {
        showReaderMenu = false
        if (!hasInitializedSasayakiTab) {
            selectedSasayakiTab = initialTab
            hasInitializedSasayakiTab = true
        }
        showSasayaki = true
    }

    fun dismissSasayaki() {
        showSasayaki = false
    }

    fun selectSasayakiTab(tab: SasayakiSheetTab) {
        selectedSasayakiTab = tab
    }

    fun openStatisticsFromMenu() {
        showReaderMenu = false
        showStatistics = true
    }

    fun dismissStatistics() {
        showStatistics = false
    }

    fun updateLookupPopups(popups: List<LookupPopupItem>) {
        lookupPopups = popups
        if (popups.isEmpty()) {
            sasayakiLookupPause.resume()
            ttsLookupPause.resume()
        }
    }

    fun startLookupMining(
        readerScope: CoroutineScope,
        popupId: String,
        onResult: (Boolean) -> Unit,
        mine: suspend () -> Boolean,
    ) {
        if (!readerScope.isActive || !miningPopupIds.add(popupId)) return
        readerScope.launch {
            try {
                val added = mine()
                if (lookupPopups.any { it.id == popupId }) onResult(added)
            } finally {
                miningPopupIds.remove(popupId)
            }
        }
    }

    fun recordDisplayedProgress(progress: Double): ReaderChapterPosition {
        readerPosition = readerPosition.recordPageProgress(progress)
        return readerPosition.displayedPosition
    }

    fun recordContinuousScrollProgress(position: ReaderChapterPosition, restoreEpoch: Int): ReaderChapterPosition? {
        if (isWebViewRestoring || restoreEpoch != webViewRestoreEpoch) return null
        readerPosition = readerPosition.copy(displayedPosition = position)
        return position
    }

    fun canAcceptReaderNavigationInput(): Boolean =
        !isWebViewRestoring

    fun beginReaderNavigationInput(): Boolean {
        if (!canAcceptReaderNavigationInput()) return false
        enterFocusModeForReaderInteraction()
        return true
    }

    fun prepareReloadAtDisplayedPosition() {
        readerPosition = readerPosition.prepareReloadAtDisplayedPosition()
        markWebViewRestoring()
    }

    private var pendingSearchHighlight: ReaderSearchHighlight? = null

    fun jumpToSearchResult(position: ReaderChapterPosition, offset: Int, length: Int): ReaderChapterPosition {
        if (!isCurrentDisplayedTarget(position, null)) recordJumpOrigin()
        readerPosition = readerPosition.jumpTo(position)
        pendingSearchHighlight = ReaderSearchHighlight(position.index, offset, length)
        // Even a result at the current position needs a fresh, token-guarded restore.
        markWebViewRestoring()
        return readerPosition.displayedPosition
    }

    fun takeSearchHighlight(chapterIndex: Int, restoreEpoch: Int): ReaderSearchHighlight? {
        if (isWebViewRestoring || restoreEpoch != webViewRestoreEpoch) return null
        val pending = pendingSearchHighlight ?: return null
        if (pending.chapterIndex != chapterIndex) return null
        pendingSearchHighlight = null
        return pending
    }

    fun applySyncedBookmark(position: ReaderChapterPosition) {
        pendingSearchHighlight = null
        readerPosition = readerPosition.jumpTo(position)
        markWebViewRestoring()
    }

    fun jumpTo(position: ReaderChapterPosition, fragment: String? = null): ReaderChapterPosition {
        pendingSearchHighlight = null
        if (isCurrentDisplayedTarget(position, fragment)) {
            return readerPosition.displayedPosition
        }
        readerPosition = readerPosition.jumpTo(position, fragment)
        markWebViewRestoring()
        return readerPosition.displayedPosition
    }

    fun jumpToWithHistory(position: ReaderChapterPosition, fragment: String? = null): ReaderChapterPosition {
        if (!isCurrentDisplayedTarget(position, fragment)) {
            recordJumpOrigin()
        }
        return jumpTo(position, fragment)
    }

    fun navigateBackInJumpHistory(): ReaderChapterPosition? {
        val target = backHistory.lastOrNull() ?: return null
        backHistory = backHistory.dropLast(1)
        forwardHistory = forwardHistory + readerPosition.displayedPosition
        return jumpTo(target)
    }

    fun navigateForwardInJumpHistory(): ReaderChapterPosition? {
        val target = forwardHistory.lastOrNull() ?: return null
        forwardHistory = forwardHistory.dropLast(1)
        backHistory = backHistory + readerPosition.displayedPosition
        return jumpTo(target)
    }

    fun clearForwardHistoryAfterManualMovement() {
        forwardHistory = emptyList()
    }

    fun onRendererTerminated(event: ReaderRendererTermination): Boolean {
        if (event.generation != webViewGeneration) return false
        // An unfinished navigation still owns its fragment/target. Otherwise recover
        // the latest accepted display position, including scrolls not yet persisted.
        if (!isWebViewRestoring) {
            readerPosition = readerPosition.prepareReloadAtDisplayedPosition()
        }
        webViewGeneration += 1
        markWebViewRestoring()
        return true
    }

    fun markWebViewRestoring() {
        webViewRestoreEpoch += 1
        isWebViewRestoring = true
    }

    fun markWebViewRestored() {
        isWebViewRestoring = false
    }

    fun pageProgress(index: ReaderPageIndex?, currentPage: Int?): ReaderPageProgress? {
        if (!effectiveSettings.usesPageCounts) return null
        return index?.progress(readerPosition.displayedPosition, currentPage)
    }

    fun goToNextChapter(lastIndex: Int): ReaderChapterPosition? {
        val next = readerPosition.displayedPosition.nextOrNull(lastIndex) ?: return null
        return jumpTo(next)
    }

    fun goToPreviousChapter(): ReaderChapterPosition? {
        val previous = readerPosition.displayedPosition.previousOrNull() ?: return null
        return jumpTo(previous)
    }

    fun updateViewportSize(size: IntSize): Boolean {
        if (size == webViewViewportSize) return false
        val resizedExistingViewport = webViewViewportSize != IntSize.Zero
        if (resizedExistingViewport) {
            prepareReloadAtDisplayedPosition()
        }
        webViewViewportSize = size
        if (resizedExistingViewport) updateLookupPopups(emptyList())
        return resizedExistingViewport
    }

    private fun recordJumpOrigin() {
        backHistory = backHistory + readerPosition.displayedPosition
        forwardHistory = emptyList()
    }

    private fun isCurrentDisplayedTarget(position: ReaderChapterPosition, fragment: String?): Boolean =
        fragment == null && position == readerPosition.displayedPosition
}

internal data class ReaderContentReloadKey(
    val verticalWriting: Boolean,
    val selectedFont: String,
    val selectedFontFamilyId: String?,
    val selectedFontVariantId: String?,
    val fontSize: Int,
    val furiganaMode: FuriganaMode,
    val viewMode: ReaderViewMode,
    val paragraphMode: Boolean,
    val paragraphEInkMode: Boolean,
    val maxSentencesPerPage: Int,
    val splitDialogue: Boolean,
    val centerText: Boolean,
    val horizontalPadding: Int,
    val verticalPadding: Int,
    val avoidPageBreak: Boolean,
    val justifyText: Boolean,
    val layoutAdvanced: Boolean,
    val lineHeight: Double,
    val characterSpacing: Double,
    val paragraphSpacing: Double,
)

internal fun ReaderSettings.readerContentReloadKey(): ReaderContentReloadKey =
    ReaderContentReloadKey(
        verticalWriting = verticalWriting,
        selectedFont = selectedFont,
        selectedFontFamilyId = selectedFontFamilyId,
        selectedFontVariantId = selectedFontVariantId,
        fontSize = fontSize,
        furiganaMode = furiganaMode,
        viewMode = viewMode,
        paragraphMode = paragraphMode,
        paragraphEInkMode = viewMode == ReaderViewMode.Paginated && paragraphMode && eInkMode,
        maxSentencesPerPage = maxSentencesPerPage.coerceIn(0, 10),
        splitDialogue = splitDialogue,
        centerText = viewMode == ReaderViewMode.Paginated && paragraphMode && centerText,
        horizontalPadding = horizontalPadding,
        verticalPadding = verticalPadding,
        avoidPageBreak = avoidPageBreak,
        justifyText = justifyText,
        layoutAdvanced = layoutAdvanced,
        lineHeight = lineHeight,
        characterSpacing = characterSpacing,
        paragraphSpacing = paragraphSpacing,
    )

internal data class ReaderRendererTermination(val generation: Int)
