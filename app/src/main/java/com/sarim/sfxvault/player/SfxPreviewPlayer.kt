package com.sarim.sfxvault.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val activeId: String? = null,
    val title: String = "",
    val subtitle: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

class SfxPreviewPlayer(
    context: Context,
    private val scope: CoroutineScope
) {
    private val exoPlayer = ExoPlayer.Builder(context).build()

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var tickerJob: Job? = null

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(isPlaying = isPlaying)
                if (isPlaying) startTicker() else stopTicker()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val buffering = playbackState == Player.STATE_BUFFERING
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                _state.value = _state.value.copy(
                    isBuffering = buffering,
                    durationMs = if (dur > 0) dur else _state.value.durationMs
                )
                if (playbackState == Player.STATE_ENDED) {
                    exoPlayer.seekTo(0L)
                    exoPlayer.pause()
                    _state.value = _state.value.copy(isPlaying = false, positionMs = 0L)
                }
            }
        })
    }

    fun togglePlay(id: String, title: String, subtitle: String, urlOrUri: String) {
        val current = _state.value
        if (current.activeId == id) {
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
            } else {
                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                    exoPlayer.seekTo(0L)
                }
                exoPlayer.play()
            }
            return
        }

        _state.value = PlaybackUiState(
            activeId = id,
            title = title,
            subtitle = subtitle,
            isPlaying = false,
            isBuffering = true,
            positionMs = 0L,
            durationMs = 0L
        )
        exoPlayer.stop()
        exoPlayer.setMediaItem(MediaItem.fromUri(Uri.parse(urlOrUri)))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun seekTo(fraction: Float) {
        val dur = exoPlayer.duration
        if (dur > 0L) {
            val pos = (dur * fraction.coerceIn(0f, 1f)).toLong()
            exoPlayer.seekTo(pos)
            _state.value = _state.value.copy(positionMs = pos)
        }
    }

    fun togglePauseResume() {
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    fun stop() {
        stopTicker()
        exoPlayer.stop()
        _state.value = PlaybackUiState()
    }

    fun release() {
        stopTicker()
        exoPlayer.release()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                _state.value = _state.value.copy(
                    positionMs = pos,
                    durationMs = if (dur > 0) dur else _state.value.durationMs
                )
                delay(100L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }
}
