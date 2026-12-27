package com.sarim.sfxvault.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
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
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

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

/**
 * Local-cache-first SFX player:
 * Downloads remote SFX previews into a small local cache file before playback so
 * ExoPlayer plays from local storage with default smooth buffering — eliminating
 * network underrun creaking/crackling and making repeat plays instantaneous.
 */
class SfxPreviewPlayer(
    context: Context,
    private val httpClient: OkHttpClient,
    private val scope: CoroutineScope
) {
    private val previewCacheDir = File(context.cacheDir, "sfx_preview_cache").apply { mkdirs() }

    private val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .build()

    // Use ExoPlayer's default LoadControl (no aggressive micro-buffers that cause underrun creaking)
    private val exoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(audioAttributes, true)
        .setHandleAudioBecomingNoisy(true)
        .build().apply {
            volume = 1.0f
        }

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var tickerJob: Job? = null
    private var fetchJob: Job? = null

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
                    errorMessage = "Audio format unsupported (${error.errorCodeName})"
                )
            }
        })
    }

    fun togglePlay(
        id: String,
        title: String,
        subtitle: String,
        urlOrUri: String,
        fileExtension: String = "mp3",
        authBearerToken: String? = null
    ) {
        val current = _state.value
        if (current.activeId == id && current.errorMessage == null && !current.isBuffering) {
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

        fetchJob?.cancel()
        stopTicker()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()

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

        if (!urlOrUri.startsWith("http://") && !urlOrUri.startsWith("https://")) {
            playLocalUri(Uri.parse(urlOrUri))
            return
        }

        fetchJob = scope.launch {
            val result = runCatching {
                fetchOrGetCachedPreview(id, urlOrUri, fileExtension, authBearerToken)
            }
            result.onSuccess { localFile ->
                if (_state.value.activeId == id) {
                    playLocalUri(Uri.fromFile(localFile))
                }
            }.onFailure { err ->
                if (_state.value.activeId == id) {
                    _state.value = _state.value.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = err.message ?: "Preview failed to load"
                    )
                }
            }
        }
    }

    private fun playLocalUri(uri: Uri) {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        exoPlayer.setMediaItem(MediaItem.fromUri(uri))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    private suspend fun fetchOrGetCachedPreview(
        id: String,
        url: String,
        ext: String,
        authBearerToken: String?
    ): File = withContext(Dispatchers.IO) {
        val safeExt = ext.lowercase().trimStart('.').ifBlank { "mp3" }
        val key = "${id.hashCode().toUInt()}_${url.hashCode().toUInt()}.$safeExt"
        val target = File(previewCacheDir, key)
        if (target.exists() && target.length() > 512L) {
            target.setLastModified(System.currentTimeMillis())
            return@withContext target
        }

        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", MediaStoreSaver.USER_AGENT)
            .header("Accept", "audio/*,*/*;q=0.8")
        if (!authBearerToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $authBearerToken")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("Server returned HTTP ${resp.code}")
            }
            val contentType = resp.header("Content-Type").orEmpty().lowercase()
            if (contentType.contains("text/html") || contentType.contains("application/json")) {
                throw IllegalStateException("Source did not return audio")
            }
            val body = resp.body ?: throw IllegalStateException("Empty audio response")
            val tmp = File(previewCacheDir, "$key.tmp")
            FileOutputStream(tmp).use { out ->
                body.byteStream().use { input ->
                    input.copyTo(out, bufferSize = 16 * 1024)
                }
            }
            if (tmp.length() < 256L) {
                tmp.delete()
                throw IllegalStateException("Audio file too small or empty")
            }
            if (target.exists()) target.delete()
            tmp.renameTo(target)
        }

        pruneCacheIfNeeded()
        target
    }

    private fun pruneCacheIfNeeded() {
        val files = previewCacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        if (files.size > 35) {
            files.sortedBy { it.lastModified() }.take(files.size - 25).forEach { it.delete() }
        }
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
        fetchJob?.cancel()
        stopTicker()
        exoPlayer.stop()
        _state.value = PlaybackUiState()
    }

    fun release() {
        fetchJob?.cancel()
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
