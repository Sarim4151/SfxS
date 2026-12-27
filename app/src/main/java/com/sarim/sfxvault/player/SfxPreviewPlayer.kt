package com.sarim.sfxvault.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.sarim.sfxvault.data.local.MediaStoreSaver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

data class PlaybackUiState(
    val activeId: String? = null,
    val title: String = "",
    val subtitle: String = "",
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val errorMessage: String? = null
)

@OptIn(UnstableApi::class)
class SfxPreviewPlayer(
    context: Context,
    httpClient: OkHttpClient,
    private val scope: CoroutineScope
) {
    private val okHttpDataSourceFactory = OkHttpDataSource.Factory(httpClient)
        .setUserAgent(MediaStoreSaver.USER_AGENT)

    private val dataSourceFactory = DefaultDataSource.Factory(context, okHttpDataSourceFactory)

    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            /* minBufferMs = */ 500,
            /* maxBufferMs = */ 5000,
            /* bufferForPlaybackMs = */ 200,
            /* bufferForPlaybackAfterRebufferMs = */ 400
        )
        .build()

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    private val exoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
        .setLoadControl(loadControl)
        .setAudioAttributes(audioAttributes, true)
        .setHandleAudioBecomingNoisy(true)
        .build()

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var tickerJob: Job? = null

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(
                    isPlaying = isPlaying,
                    isBuffering = if (isPlaying) false else _state.value.isBuffering,
                    errorMessage = if (isPlaying) null else _state.value.errorMessage
                )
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

            override fun onPlayerError(error: PlaybackException) {
                stopTicker()
                _state.value = _state.value.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Preview unavailable (${error.errorCodeName})"
                )
            }
        })
    }

    fun togglePlay(id: String, title: String, subtitle: String, urlOrUri: String) {
        val current = _state.value
        if (current.activeId == id && current.errorMessage == null) {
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
            durationMs = 0L,
            errorMessage = null
        )
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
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
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0L)
            exoPlayer.play()
        }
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
                delay(80L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }
}
