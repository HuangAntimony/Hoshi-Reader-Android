package moe.antimony.hoshi.features.sasayaki

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.io.File
import moe.antimony.hoshi.R
import moe.antimony.hoshi.ui.UiText
import moe.antimony.hoshi.ui.withErrorDetails

sealed interface SasayakiPlaybackSource {
    data class ExternalUri(val uri: Uri) : SasayakiPlaybackSource
    data class PrivateFile(val file: File) : SasayakiPlaybackSource
}

interface SasayakiPlaybackEngine {
    val durationMs: Int
    val currentPositionMs: Int
    val volumeGainError: UiText?

    fun start(rate: Float)
    fun pause()
    fun setRate(rate: Float)
    fun setVolumeGainDb(gainDb: Int)
    fun seekTo(positionMs: Int)
    fun release()
}

internal interface Media3SasayakiPlayerHandle {
    val player: Player
    val durationMs: Int
    val currentPositionMs: Int
    val volumeGainError: UiText?

    fun setAudioAttributes(audioAttributes: AudioAttributes, handleAudioFocus: Boolean)
    fun setMediaItem(mediaItem: MediaItem)
    fun addListener(listener: Player.Listener)
    fun removeListener(listener: Player.Listener)
    fun prepare()
    fun seekTo(positionMs: Long)
    fun setRate(rate: Float)
    fun setVolumeGainDb(gainDb: Int)
    fun play()
    fun pause()
    fun stop()
    fun clearMediaItems()
    fun release()
}

@OptIn(UnstableApi::class)
internal class ExoPlayerSasayakiPlayerHandle(
    private val exoPlayer: ExoPlayer,
) : Media3SasayakiPlayerHandle {
    override var volumeGainError by mutableStateOf<UiText?>(null)
        private set

    private val volumeGain = SasayakiVolumeGainOutput(
        setPlayerVolume = exoPlayer::setVolume,
        createEffect = ::AndroidSasayakiLoudnessEffect,
        onError = { error ->
            volumeGainError = error?.let {
                UiText.Resource(R.string.sasayaki_volume_boost_failed).withErrorDetails(it)
            }
        },
    )
    private val audioSessionListener = object : Player.Listener {
        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            volumeGain.setAudioSessionId(audioSessionId)
        }
    }

    init {
        exoPlayer.addListener(audioSessionListener)
        volumeGain.setAudioSessionId(exoPlayer.audioSessionId)
    }

    override val player: Player
        get() = exoPlayer
    override val durationMs: Int
        get() = media3DurationMs(exoPlayer)
    override val currentPositionMs: Int
        get() = exoPlayer.currentPosition.toInt()

    override fun setAudioAttributes(audioAttributes: AudioAttributes, handleAudioFocus: Boolean) {
        exoPlayer.setAudioAttributes(audioAttributes, handleAudioFocus)
    }

    override fun setMediaItem(mediaItem: MediaItem) {
        exoPlayer.setMediaItem(mediaItem)
    }

    override fun addListener(listener: Player.Listener) {
        exoPlayer.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        exoPlayer.removeListener(listener)
    }

    override fun prepare() {
        exoPlayer.prepare()
    }

    override fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs)
    }

    override fun setRate(rate: Float) {
        exoPlayer.playbackParameters = playbackParameters(rate)
    }

    override fun setVolumeGainDb(gainDb: Int) {
        volumeGain.setGainDb(gainDb)
    }

    override fun play() {
        exoPlayer.play()
    }

    override fun pause() {
        exoPlayer.pause()
    }

    override fun stop() {
        exoPlayer.stop()
    }

    override fun clearMediaItems() {
        exoPlayer.clearMediaItems()
    }

    override fun release() {
        exoPlayer.removeListener(audioSessionListener)
        setVolumeGainDb(0)
        exoPlayer.release()
    }

    companion object {
        fun createServicePlayer(context: Context): ExoPlayerSasayakiPlayerHandle =
            ExoPlayerSasayakiPlayerHandle(ExoPlayer.Builder(context).setWakeMode(C.WAKE_MODE_LOCAL).build())
    }
}

class Media3SasayakiPlaybackEngine private constructor(
    private val player: Media3SasayakiPlayerHandle,
    private val onSeekComplete: () -> Unit,
    private val onPlaybackActiveChanged: (Boolean) -> Unit,
    private val onPositionChanged: (Int, Int) -> Unit,
    private val postSeekCompletion: (() -> Unit) -> Unit,
    private val releasePlayer: (Media3SasayakiPlayerHandle) -> Unit,
) : SasayakiPlaybackEngine {
    private var pendingSeekToken = 0
    private var completedSeekToken = 0
    private var listener: Player.Listener? = null
    private var lastPlaybackActive: Boolean? = null

    override val durationMs: Int
        get() = player.durationMs

    override val currentPositionMs: Int
        get() = player.currentPositionMs

    override val volumeGainError: UiText?
        get() = player.volumeGainError

    override fun start(rate: Float) {
        player.setRate(rate)
        player.play()
    }

    override fun pause() {
        player.pause()
    }

    override fun setRate(rate: Float) {
        player.setRate(rate)
    }

    override fun setVolumeGainDb(gainDb: Int) {
        player.setVolumeGainDb(gainDb)
    }

    override fun seekTo(positionMs: Int) {
        val targetMs = positionMs.coerceAtLeast(0).toLong()
        val wasAlreadyAtTarget =
            kotlin.math.abs(player.currentPositionMs.toLong() - targetMs) <= NoOpSeekToleranceMs
        val token = ++pendingSeekToken
        player.seekTo(targetMs)
        if (wasAlreadyAtTarget) {
            postSeekCompletion { completePendingSeek(token) }
        }
    }

    override fun release() {
        listener?.let(player::removeListener)
        listener = null
        releasePlayer(player)
    }

    private fun completePendingSeekFromPlayer() {
        completePendingSeek(pendingSeekToken)
    }

    private fun notifyPlaybackActiveIfNeeded(player: Player) {
        val active = player.playWhenReady &&
            player.playbackState != Player.STATE_IDLE &&
            player.playbackState != Player.STATE_ENDED
        if (lastPlaybackActive == active) return
        lastPlaybackActive = active
        onPlaybackActiveChanged(active)
    }

    private fun completePendingSeek(token: Int) {
        if (listener == null || token != pendingSeekToken || token <= completedSeekToken) return
        completedSeekToken = token
        onSeekComplete()
    }

    companion object {
        private const val NoOpSeekToleranceMs = 1L

        internal fun prepare(
            player: Media3SasayakiPlayerHandle,
            mediaItem: MediaItem,
            startPositionMs: Int,
            onPrepared: (Int) -> Unit,
            onCompletion: () -> Unit,
            onSeekComplete: () -> Unit,
            onPlaybackActiveChanged: (Boolean) -> Unit,
            onPositionChanged: (Int, Int) -> Unit,
            onError: (PlaybackException) -> Unit,
            postSeekCompletion: (() -> Unit) -> Unit,
            releasePlayer: (Media3SasayakiPlayerHandle) -> Unit,
        ): Media3SasayakiPlaybackEngine {
            val engine = Media3SasayakiPlaybackEngine(
                player = player,
                onSeekComplete = onSeekComplete,
                onPlaybackActiveChanged = onPlaybackActiveChanged,
                onPositionChanged = onPositionChanged,
                postSeekCompletion = postSeekCompletion,
                releasePlayer = releasePlayer,
            )
            val listener = object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    engine.notifyPlaybackActiveIfNeeded(player)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_IDLE, Player.STATE_BUFFERING -> Unit
                        Player.STATE_READY -> onPrepared(player.durationMs)
                        Player.STATE_ENDED -> onCompletion()
                    }
                }

                override fun onPositionDiscontinuity(
                    oldPosition: Player.PositionInfo,
                    newPosition: Player.PositionInfo,
                    reason: Int,
                ) {
                    if (
                        reason == Player.DISCONTINUITY_REASON_SEEK ||
                        reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                    ) {
                        engine.completePendingSeekFromPlayer()
                        onPositionChanged(newPosition.positionMs.toMedia3PositionInt(), player.durationMs)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    onError(error)
                }
            }
            engine.listener = listener
            player.apply {
                setAudioAttributes(sasayakiMedia3AudioAttributes(), true)
                setMediaItem(mediaItem)
                addListener(listener)
                prepare()
                seekTo(startPositionMs.coerceAtLeast(0).toLong())
            }
            return engine
        }
    }
}

private fun playbackParameters(speed: Float): PlaybackParameters =
    PlaybackParameters(speed, 1f)

private fun Long.toMedia3PositionInt(): Int =
    coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

private fun media3DurationMs(player: Player): Int {
    val duration = player.duration
    return duration.takeUnless { it == C.TIME_UNSET }?.toInt() ?: 0
}

internal fun sasayakiMedia3AudioAttributes(): AudioAttributes =
    AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
        .setUsage(C.USAGE_MEDIA)
        .build()

internal fun sasayakiMediaItem(
    source: SasayakiPlaybackSource,
    metadata: MediaMetadata,
): MediaItem =
    MediaItem.Builder()
        .setUri(
            when (source) {
                is SasayakiPlaybackSource.ExternalUri -> source.uri
                is SasayakiPlaybackSource.PrivateFile -> Uri.fromFile(source.file)
            },
        )
        .setMediaMetadata(metadata)
        .build()
