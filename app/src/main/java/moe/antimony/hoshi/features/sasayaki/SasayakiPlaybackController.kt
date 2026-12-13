package moe.antimony.hoshi.features.sasayaki

import moe.antimony.hoshi.epub.SasayakiPlaybackData
import moe.antimony.hoshi.epub.SasayakiMatchData
import moe.antimony.hoshi.epub.SasayakiMatch

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import moe.antimony.hoshi.ui.UiText
import java.io.File

internal interface SasayakiPlaybackControllerContract {
    val playback: SasayakiPlaybackData
    val currentTime: Double
    val duration: Double
    val isPlaying: Boolean
    val errorMessage: UiText?
    var autoScroll: Boolean
    var readerSkipButtonAction: SasayakiReaderSkipButtonAction
    /** Null when the controls can actually navigate between cues. */
    val readerSkipSeconds: Int?
    val hasAudio: Boolean
    val hasMatch: Boolean
    val delay: Double
    val rate: Float
    val volumeGainError: UiText?
    val audioStorageSummary: String

    suspend fun flushSaves()
    fun applySyncedPlayback(value: SasayakiPlaybackData)
    fun setDelay(value: Double)
    fun saveDelay()
    fun setRate(value: Float)
    fun saveRate()
    fun setVolumeGainDb(value: Int)
    fun saveVolumeGain()
    fun importAudio(audioUri: Uri, copiedAudioFileName: String?)
    fun clearAudio()
    fun togglePlayback()
    fun pausePlayback(restoreTemporaryPosition: Boolean)
    fun pauseForAutoPageHold(): Boolean
    fun resumeAfterAutoPageHold()
    fun nextCue()
    fun previousCue()
    fun restartCurrentCue()
    fun skipForward(seconds: Int)
    fun skipBackward(seconds: Int)
    fun seekTo(seconds: Double)
    fun updateMatchData(matchData: SasayakiMatchData?)
    fun handlePageChanged(chapterIndex: Int, cueIds: List<String>, play: Boolean?)
    fun clearPageRange()
    fun restoreCueDisplay()
    fun findCue(chapterIndex: Int, offset: Int): SasayakiMatch?
    fun playCue(cue: SasayakiMatch, stop: Boolean)
    fun exportCueAudio(cue: SasayakiMatch, sentence: String): File?
    fun release()
}

internal class SasayakiPlaybackController(
    context: Context,
    bookRoot: File,
    playbackRepository: SasayakiPlaybackRepository,
    bookTitle: String?,
    bookCoverFile: File?,
    private var matchData: SasayakiMatchData?,
    initialPlayback: SasayakiPlaybackData?,
    persistenceScope: CoroutineScope,
    private val getCurrentChapterIndex: () -> Int?,
    onCue: (SasayakiMatch, Boolean, SasayakiCueRevealSource) -> Unit,
    onClearCue: () -> Unit,
    playbackPreparer: SasayakiPlaybackPreparer,
    persistenceDispatcher: CoroutineDispatcher,
    private val onPlaybackStartRequested: (() -> Unit) -> Unit = { onReady -> onReady() },
    private val onForegroundPlaybackRequestedChanged: (Boolean) -> Unit = {},
    restoreAudioOnCreate: Boolean = true,
    tickScheduler: SasayakiTickScheduler? = null,
    private val onMediaSentenceChanged: (String?) -> Unit = {},
) : SasayakiPlaybackControllerContract {
    private val appContext = context.applicationContext
    private val audioSourceRepository = SasayakiAudioRepository(bookRoot)
    private val cueAudioExporter = SasayakiCueAudioExporter(
        context = appContext,
    )
    private val playbackPersistence = SasayakiPlaybackPersistenceState(
        playbackRepository = playbackRepository,
        audioSourceRepository = audioSourceRepository,
        initialPlayback = initialPlayback,
        persistenceScope = persistenceScope,
        persistenceDispatcher = persistenceDispatcher,
        onVolumeGainChanged = ::applyVolumeGain,
    )
    private val handler = if (tickScheduler == null) Handler(Looper.getMainLooper()) else null
    private val cueNavigation = SasayakiCueNavigationController(matchData)
    private val playbackState = SasayakiPlaybackStateCoordinator(
        initialPosition = playback.lastPosition,
    )
    private val cueDisplay = SasayakiCueDisplayCoordinator()
    private val cueDisplayActionDispatcher = SasayakiCueDisplayActionDispatcher(
        onCue = onCue,
        onClearCue = onClearCue,
    )
    private val tickRunnable = object : Runnable {
        override fun run() {
            if (!isPlaying) return
            tick()
            if (isPlaying) handler?.postDelayed(this, 125L)
        }
    }
    private val playbackLifecycle = SasayakiPlaybackLifecycleController(
        playbackState = playbackState,
        tickScheduler = tickScheduler ?: HandlerSasayakiTickScheduler(
            handler = requireNotNull(handler),
            tickRunnable = tickRunnable,
        ),
    )
    private val playbackCommands = SasayakiPlaybackCommandCoordinator(
        playbackState = playbackState,
        playbackLifecycle = playbackLifecycle,
        cueNavigation = cueNavigation,
        beforeSeek = { target ->
            if (!issuingPageSeek) cancelPendingPageSeek()
            if (pageRange?.contains(target, delay) == false) clearPageRange()
        },
    )
    private val playbackEvents = SasayakiPlaybackEventCoordinator(
        playbackState = playbackState,
        playbackPersistence = playbackPersistence,
        cueNavigation = cueNavigation,
        cueDisplay = cueDisplay,
    )
    private val deferredPlaybackCommand = SasayakiDeferredPlaybackCommand()
    private val audioRestore = SasayakiAudioRestoreController(
        bookRoot = bookRoot,
        bookTitle = bookTitle,
        bookCoverFile = bookCoverFile,
        audioSourceRepository = audioSourceRepository,
        playbackLifecycle = playbackLifecycle,
        playbackPreparer = playbackPreparer,
    )
    private val audioAvailability = SasayakiAudioAvailabilityState(
        initialHasAudio = audioSourceRepository.playbackSource(playbackPersistence.playback) != null,
    )
    private val cuePresentation = SasayakiCuePresentationState()
    private var released = false
    private var issuingPageSeek = false
    private var pendingPageSeek: Long? = null
    private var pageChapter: Int? = null
    private var pageCueIds: Set<String>? = null
    private var pageRange: SasayakiPageRange? = null
    private var pageRequest = 0L
    private var autoPageHoldResumePending = false
    private var hasCues by mutableStateOf(matchData?.matches?.isNotEmpty() == true)
    private var mediaSentence: String? = null
    // Progress saves use the playback snapshot, so keep slider previews out of it.
    private var delayPreview by mutableStateOf<Double?>(null)
    private var ratePreview by mutableStateOf<Float?>(null)

    override val playback: SasayakiPlaybackData get() = playbackPersistence.playback
    override val currentTime: Double get() = playbackState.currentTime
    override val duration: Double get() = playbackState.duration
    override val isPlaying: Boolean get() = playbackState.isPlaying
    override val errorMessage: UiText? get() = audioAvailability.errorMessage
    override var autoScroll: Boolean
        get() = cuePresentation.autoScroll
        set(value) {
            cuePresentation.autoScroll = value
        }
    override var readerSkipButtonAction by mutableStateOf(SasayakiReaderSkipButtonAction.Cue)
    override val readerSkipSeconds: Int?
        get() = readerSkipButtonAction.seconds ?: SasayakiCueFallbackSkipSeconds.takeUnless { hasCues }
    override val hasAudio: Boolean get() = audioAvailability.hasAudio
    override val hasMatch: Boolean get() = matchData != null
    override val delay: Double get() = delayPreview ?: playback.delay
    override val rate: Float get() = ratePreview ?: playback.rate
    override val volumeGainError: UiText?
        get() = playbackPersistence.volumeGainSaveError ?: playbackLifecycle.volumeGainError
    override val audioStorageSummary: String
        get() = playbackPersistence.audioStorageSummary

    init {
        if (restoreAudioOnCreate) {
            restoreAudio()
        }
    }

    override suspend fun flushSaves() {
        playbackPersistence.flush()
    }

    override fun applySyncedPlayback(value: SasayakiPlaybackData) {
        clearPageRange()
        playbackPersistence.applySyncedPlayback(value)
        playbackState.applySyncedPosition(value.lastPosition)
        updateMediaSentence(currentTime)
        playbackLifecycle.setRate(rate)
        playbackLifecycle.beginSeek(value.lastPosition, startPlayback = isPlaying, updateCue = false, savePosition = false, displayCue = null)
    }

    override fun setDelay(value: Double) {
        delayPreview = value
        updateCue(currentTime)
    }

    override fun saveDelay() {
        playbackPersistence.setDelay(delay)
        delayPreview = null
    }

    override fun setRate(value: Float) {
        ratePreview = value
        playbackLifecycle.setRate(value)
    }

    override fun saveRate() {
        playbackPersistence.setRate(rate)
        ratePreview = null
    }

    override fun setVolumeGainDb(value: Int) {
        if (!released && hasAudio) playbackPersistence.setVolumeGainDb(value)
    }

    override fun saveVolumeGain() = playbackPersistence.saveVolumeGain()

    private fun applyVolumeGain(value: Int) {
        playbackLifecycle.setVolumeGainDb(value)
    }

    override fun importAudio(audioUri: Uri, copiedAudioFileName: String?) {
        clearPageRange()
        clearAutoPageHoldResume()
        teardownPlayer(clearCue = false)
        playbackPersistence.importAudio(audioUri, copiedAudioFileName)
        audioAvailability.markAudioAvailable()
    }

    override fun clearAudio() {
        clearPageRange()
        clearAutoPageHoldResume()
        audioSourceRepository.clearAudioSource(playback, appContext.contentResolver)
        teardownPlayer(clearCue = true)
        playbackPersistence.clearAudioMetadata()
        playbackState.clearAudioState()
        audioAvailability.markAudioCleared()
    }

    override fun togglePlayback() {
        clearAutoPageHoldResume()
        playbackCommands.toggle(
            isPlaying = isPlaying,
            startPlayback = ::startPlayback,
            pausePlayback = { pausePlayback(restoreTemporaryPosition = true) },
        )
    }

    override fun pausePlayback(restoreTemporaryPosition: Boolean) {
        cancelPendingPageSeek()
        clearAutoPageHoldResume()
        deferredPlaybackCommand.cancel()
        onForegroundPlaybackRequestedChanged(false)
        playbackCommands.pause(
            restoreTemporaryPosition = restoreTemporaryPosition,
            restoreTemporaryPositionIfNeeded = ::restoreTemporaryPlaybackPositionIfNeeded,
        )
        refreshMediaSentence()
    }

    override fun pauseForAutoPageHold(): Boolean {
        if (!isPlaying) return false
        autoPageHoldResumePending = true
        playbackLifecycle.pause(
            restoreTemporaryPosition = false,
            restoreTemporaryPositionIfNeeded = {},
        )
        return true
    }

    override fun resumeAfterAutoPageHold() {
        if (!autoPageHoldResumePending) return
        autoPageHoldResumePending = false
        startPlaybackAfterAutoPageHold()
    }

    override fun nextCue() {
        runPlaybackPositionCommand { continuePlayback ->
            val seconds = readerSkipSeconds
            if (seconds == null) {
                playbackCommands.nextCue(
                    currentTime = currentTime,
                    delay = delay,
                    isPlaying = continuePlayback,
                )
            } else {
                playbackCommands.skipForward(
                    currentTime = currentTime,
                    duration = duration,
                    seconds = seconds,
                    isPlaying = continuePlayback,
                )
            }
        }
    }

    override fun previousCue() {
        runPlaybackPositionCommand { continuePlayback ->
            val seconds = readerSkipSeconds
            if (seconds == null) {
                playbackCommands.previousCue(
                    currentTime = currentTime,
                    delay = delay,
                    isPlaying = continuePlayback,
                )
            } else {
                playbackCommands.skipBackward(
                    currentTime = currentTime,
                    seconds = seconds,
                    isPlaying = continuePlayback,
                )
            }
        }
    }

    override fun skipForward(seconds: Int) {
        runPlaybackPositionCommand { continuePlayback ->
            playbackCommands.skipForward(
                currentTime = currentTime,
                duration = duration,
                seconds = seconds,
                isPlaying = continuePlayback,
            )
        }
    }

    override fun restartCurrentCue() {
        // Without a current/preceding cue this action must not even start the service.
        if (cueNavigation.restartCurrentCueSeekTime(currentTime, delay) == null) return
        clearAutoPageHoldResume()
        withPreparedPlayback { playbackCommands.restartCurrentCue(currentTime, delay) }
    }

    override fun skipBackward(seconds: Int) {
        runPlaybackPositionCommand { continuePlayback ->
            playbackCommands.skipBackward(
                currentTime = currentTime,
                seconds = seconds,
                isPlaying = continuePlayback,
            )
        }
    }

    override fun seekTo(seconds: Double) {
        runPlaybackPositionCommand { continuePlayback ->
            playbackCommands.seekTo(
                seconds = seconds,
                duration = duration,
                isPlaying = continuePlayback,
            )
        }
    }

    override fun updateMatchData(matchData: SasayakiMatchData?) {
        this.matchData = matchData
        if (matchData == null) clearPageRange()
        else pageChapter?.let { handlePageChanged(it, pageCueIds.orEmpty().toList(), null) }
        hasCues = matchData?.matches?.isNotEmpty() == true
        cueNavigation.updateMatchData(matchData)
        updateMediaSentence(currentTime)
        val cue = if (hasAudio && hasMatch) {
            cueNavigation.cueAtPlaybackTime(time = currentTime, delay = delay)
        } else {
            null
        }
        cueDisplayActionDispatcher.apply(cueDisplay.refresh(cue, getCurrentChapterIndex()))
    }

    override fun clearPageRange() {
        cancelPendingPageSeek()
        pageChapter = null
        pageCueIds = null
        pageRange = null
        pageRequest++
    }

    override fun handlePageChanged(chapterIndex: Int, cueIds: List<String>, play: Boolean?) {
        if (released) return
        val range = sasayakiPageRange(matchData?.matches.orEmpty(), chapterIndex, cueIds)
        pageChapter = chapterIndex
        pageCueIds = cueIds.toSet()
        if (play != null) {
            pausePlayback(restoreTemporaryPosition = false)
            playbackState.clearStopPlaybackTime()
            playbackState.setTemporaryPlaybackReturnPosition(null)
        }
        if (pageRange != range || play != null) {
            cancelPendingPageSeek()
            pageRequest++
        }
        pageRange = range
        if (play == null || range == null || range.audioEnd(delay, duration) <= range.audioStart(delay, duration)) return
        val request = pageRequest
        withPreparedPlayback {
            if (request != pageRequest) return@withPreparedPlayback false
            issuingPageSeek = true
            try {
                pendingPageSeek = request
                playbackCommands.seek(
                    seconds = range.audioStart(delay, duration),
                    startPlayback = play,
                    updateCue = false,
                )
            } finally {
                issuingPageSeek = false
            }
        }
    }

    private fun cancelPendingPageSeek() {
        if (pendingPageSeek != null) playbackState.cancelPendingSeek()
        pendingPageSeek = null
    }

    private fun stopAtPageEnd(previousTime: Double): Boolean {
        val end = pageRange?.audioEnd(delay, duration) ?: return false
        // Stop on crossing the boundary, not on every update after it (including resume).
        if (previousTime >= end || currentTime < end) return false
        if (isPlaying) pausePlayback(restoreTemporaryPosition = false)
        return true
    }

    override fun restoreCueDisplay() {
        updateCue(currentTime, forceDisplay = true)
    }

    override fun findCue(chapterIndex: Int, offset: Int): SasayakiMatch? =
        cueNavigation.findCue(chapterIndex = chapterIndex, offset = offset)

    override fun playCue(cue: SasayakiMatch, stop: Boolean) {
        clearAutoPageHoldResume()
        withPreparedPlayback {
            playbackCommands.playCue(
                cue = cue,
                stop = stop,
                isPlaying = isPlaying,
                lastPosition = playback.lastPosition,
                delay = delay,
                pauseWithoutRestore = { pausePlayback(restoreTemporaryPosition = false) },
            )
            true
        }
    }

    override fun exportCueAudio(cue: SasayakiMatch, sentence: String): File? {
        val source = audioSourceRepository.playbackSource(playback) ?: return null
        val range = SasayakiCueAudioRangeResolver.resolve(
            matchData = matchData,
            cue = cue,
            sentence = sentence,
            delay = delay,
        )
        return cueAudioExporter.export(
            source = source,
            cue = cue,
            range = range,
        )
    }

    override fun release() {
        released = true
        clearPageRange()
        teardownPlayer(clearCue = true)
    }

    internal fun onPlaybackServiceStopped() {
        val shouldSavePosition = hasAudio && playbackLifecycle.hasEngine
        releasePlaybackEngine()
        if (shouldSavePosition && currentTime != playback.lastPosition) {
            playbackPersistence.savePosition(currentTime)
        }
        cueDisplayActionDispatcher.apply(cueDisplay.clear())
    }

    private fun clearAutoPageHoldResume() {
        autoPageHoldResumePending = false
    }

    private fun consumeAutoPageHoldResumePending(): Boolean {
        val pending = autoPageHoldResumePending
        autoPageHoldResumePending = false
        return pending
    }

    private fun runPlaybackPositionCommand(runCommand: (continuePlayback: Boolean) -> Boolean) {
        val resumeHeldPlayback = consumeAutoPageHoldResumePending()
        val continuePlayback = isPlaying || resumeHeldPlayback
        withPreparedPlayback {
            val commandStarted = runCommand(continuePlayback)
            if (!commandStarted && resumeHeldPlayback) {
                startPreparedPlayback(updateCueAfterStart = false)
            }
            true
        }
    }

    private fun startPlayback() {
        withPreparedPlayback(::startPreparedPlayback)
    }

    private fun startPlaybackAfterAutoPageHold() {
        withPreparedPlayback {
            startPreparedPlayback(updateCueAfterStart = false)
        }
    }

    private fun startPreparedPlayback(updateCueAfterStart: Boolean = true): Boolean {
        val started = playbackCommands.start(
            rate = rate,
            beforeStart = {},
            markPlayedOnce = cuePresentation::markPlayedOnce,
            afterMarkedPlaying = {
                if (updateCueAfterStart) {
                    updateCue(currentTime, forceDisplay = true)
                }
            },
        )
        if (started) {
            onForegroundPlaybackRequestedChanged(true)
        }
        return started
    }

    private fun withPreparedPlayback(runPreparedCommand: () -> Boolean): Boolean {
        if (released) return false
        return deferredPlaybackCommand.run(
            hasPreparedEngine = playbackLifecycle.hasEngine,
            requestPlaybackEnvironment = onPlaybackStartRequested,
            runPreparedCommand = {
                (playbackLifecycle.hasEngine || restoreAudio()) && runPreparedCommand()
            },
        )
    }

    private fun handleSeekComplete() {
        val pageSeek = pendingPageSeek
        pendingPageSeek = null
        if (pageSeek != null && pageSeek != pageRequest) { playbackState.cancelPendingSeek(); return }
        playbackEvents.handleSeekComplete(
            hasAudio = hasAudio,
            hasMatch = hasMatch,
            delay = delay,
            currentChapterIndex = getCurrentChapterIndex(),
            autoScroll = cuePresentation.autoScroll,
            hasPlayedOnce = cuePresentation.hasPlayedOnce,
            startPlayback = ::startPlayback,
            applyCueDisplayAction = cueDisplayActionDispatcher::apply,
        )
        updateMediaSentence(currentTime)
    }

    internal fun restoreAudio(): Boolean {
        val result = runCatching {
            audioRestore.restore(
                playback = playback,
                callbacks = SasayakiAudioRestoreCallbacks(
                    onPrepared = { durationMs ->
                        handleAudioPrepared(durationMs = durationMs, currentTime = currentTime)
                    },
                    onCompletion = ::handlePlaybackCompleted,
                    onSeekComplete = ::handleSeekComplete,
                    onPlaybackActiveChanged = ::handlePlaybackActiveChanged,
                    onPositionChanged = ::handlePlayerPositionChanged,
                    onError = ::handleAudioRestoreFailure,
                ),
            )
        }.onFailure(::handleAudioRestoreFailure).getOrNull() ?: return false
        applyVolumeGain(playback.volumeGainDb)
        handleAudioPrepared(durationMs = result.durationMs, currentTime = currentTime)
        return true
    }

    private fun handleAudioRestoreFailure(error: Throwable) {
        clearAutoPageHoldResume()
        onForegroundPlaybackRequestedChanged(false)
        audioAvailability.markRestoreFailed(error)
        updateMediaSentence(currentTime)
    }

    private fun handlePlaybackCompleted() {
        clearAutoPageHoldResume()
        onForegroundPlaybackRequestedChanged(false)
        playbackLifecycle.markCompleted()
        refreshMediaSentence()
    }

    private fun handleAudioPrepared(durationMs: Int, currentTime: Double) {
        playbackState.updateDuration(durationMs)
        audioAvailability.markRestoreSucceeded()
        updateCue(currentTime)
    }

    private fun tick() {
        val previousTime = currentTime
        val tick = playbackLifecycle.updateTick() ?: return
        updateMediaSentence(currentTime)
        if (stopAtPageEnd(previousTime)) return
        if (tick.shouldSavePosition) {
            playbackPersistence.savePosition(currentTime)
        }
        if (tick.shouldStopPlayback) {
            pausePlayback(restoreTemporaryPosition = true)
        }
        playbackEvents.updateCue(
            hasAudio = hasAudio,
            hasMatch = hasMatch,
            time = currentTime,
            delay = delay,
            currentChapterIndex = getCurrentChapterIndex(),
            autoScroll = cuePresentation.autoScroll,
            hasPlayedOnce = cuePresentation.hasPlayedOnce,
            source = SasayakiCueRevealSource.NaturalPlayback,
            applyCueDisplayAction = cueDisplayActionDispatcher::apply,
        )
    }

    private fun handlePlaybackActiveChanged(active: Boolean) {
        playbackLifecycle.syncPlayerPlaybackActive(
            active = active,
            markPlayedOnce = cuePresentation::markPlayedOnce,
            afterMarkedPlaying = {
                updateCue(currentTime, forceDisplay = true)
            },
            restoreTemporaryPositionIfNeeded = ::restoreTemporaryPlaybackPositionIfNeeded,
        )
        if (!active) refreshMediaSentence()
    }

    private fun handlePlayerPositionChanged(positionMs: Int, durationMs: Int) {
        val previousTime = currentTime
        val shouldSavePosition = playbackLifecycle.syncPlayerPosition(
            currentPositionMs = positionMs,
            durationMs = durationMs,
        )
        updateMediaSentence(currentTime)
        if (shouldSavePosition) {
            playbackPersistence.savePosition(currentTime)
        }
        if (!stopAtPageEnd(previousTime)) updateCue(currentTime, forceDisplay = true)
    }

    private fun updateCue(time: Double, forceDisplay: Boolean = false) {
        updateMediaSentence(time)
        playbackEvents.updateCue(
            hasAudio = hasAudio,
            hasMatch = hasMatch,
            time = time,
            delay = delay,
            currentChapterIndex = getCurrentChapterIndex(),
            autoScroll = cuePresentation.autoScroll,
            hasPlayedOnce = cuePresentation.hasPlayedOnce,
            forceDisplay = forceDisplay,
            applyCueDisplayAction = cueDisplayActionDispatcher::apply,
        )
    }

    private fun restoreTemporaryPlaybackPositionIfNeeded() {
        val returnPosition = playbackState.restoreTemporaryPlaybackPositionIfNeeded() ?: return
        playbackLifecycle.seekTo((returnPosition * 1000.0).toInt())
        updateCue(returnPosition)
    }

    private fun releasePlaybackEngine() {
        playbackState.cancelPendingSeek()
        pausePlayback(restoreTemporaryPosition = true)
        playbackState.clearStopPlaybackTime()
        playbackLifecycle.releaseEngine()
    }

    private fun teardownPlayer(clearCue: Boolean) {
        releasePlaybackEngine()
        audioAvailability.markAudioUnavailable()
        updateMediaSentence(currentTime)
        if (clearCue) cueDisplayActionDispatcher.apply(cueDisplay.clear())
    }

    private fun updateMediaSentence(time: Double) {
        val sentence = if (hasAudio && !released) cueNavigation.cueAtPlaybackTime(time, delay)?.text else null
        if (sentence == mediaSentence) return
        mediaSentence = sentence
        onMediaSentenceChanged(sentence)
    }

    private fun refreshMediaSentence() {
        if (playbackLifecycle.refreshPlayerPosition()) playbackPersistence.savePosition(currentTime)
        updateMediaSentence(currentTime)
    }

    private companion object {
        const val SasayakiCueFallbackSkipSeconds = 15
    }
}

internal class SasayakiDeferredPlaybackCommand {
    private var pending: Any? = null

    fun run(
        hasPreparedEngine: Boolean,
        requestPlaybackEnvironment: (() -> Unit) -> Unit,
        runPreparedCommand: () -> Boolean,
    ): Boolean {
        if (hasPreparedEngine) {
            cancel()
            return runPreparedCommand()
        }
        if (pending != null) return false
        val request = Any()
        pending = request
        requestPlaybackEnvironment {
            if (pending !== request) return@requestPlaybackEnvironment
            pending = null
            runPreparedCommand()
        }
        return false
    }

    fun cancel() {
        pending = null
    }
}
