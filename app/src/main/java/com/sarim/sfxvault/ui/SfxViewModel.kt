package com.sarim.sfxvault.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sarim.sfxvault.data.local.MediaStoreSaver
import com.sarim.sfxvault.data.local.VaultPreferences
import com.sarim.sfxvault.data.model.DownloadState
import com.sarim.sfxvault.data.model.DownloadedSfx
import com.sarim.sfxvault.data.model.DurationFilter
import com.sarim.sfxvault.data.model.SfxItem
import com.sarim.sfxvault.data.model.SfxSource
import com.sarim.sfxvault.data.remote.SfxRepository
import com.sarim.sfxvault.player.PlaybackUiState
import com.sarim.sfxvault.player.SfxPreviewPlayer
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

data class SfxUiState(
    val query: String = "",
    val selectedSource: SfxSource = SfxSource.ALL,
    val durationFilter: DurationFilter = DurationFilter.ANY,
    val cc0Only: Boolean = false,
    val isSearching: Boolean = false,
    val results: List<SfxItem> = emptyList(),
    val notices: List<String> = emptyList(),
    val downloadStates: Map<String, DownloadState> = emptyMap(),
    val library: List<DownloadedSfx> = emptyList(),
    val snackbarMessage: String? = null
)

class SfxViewModel(application: Application) : AndroidViewModel(application) {

    private val httpClient = OkHttpClient.Builder()
        .cache(Cache(File(application.cacheDir, "sfx_http_cache"), 25L * 1024 * 1024))
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val prefs = VaultPreferences(application)
    private val repository = SfxRepository(httpClient)
    private val mediaSaver = MediaStoreSaver(application, httpClient)
    private val player = SfxPreviewPlayer(application, httpClient, viewModelScope)

    val playbackState: StateFlow<PlaybackUiState> = player.state

    val freesoundApiKey: StateFlow<String> = prefs.freesoundApiKey.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), ""
    )

    val sfxMintApiKey: StateFlow<String> = prefs.sfxMintApiKey.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), ""
    )

    val defaultCategory: StateFlow<String> = prefs.defaultCategory.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5000), "General"
    )

    private val _uiState = MutableStateFlow(SfxUiState())
    val uiState: StateFlow<SfxUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            val saved = prefs.loadLibrary()
            _uiState.update { it.copy(library = saved) }
        }
    }

    fun updateQuery(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
    }

    fun selectSource(source: SfxSource) {
        _uiState.update { it.copy(selectedSource = source) }
        if (_uiState.value.query.isNotBlank()) runSearch()
    }

    fun selectDuration(filter: DurationFilter) {
        _uiState.update { it.copy(durationFilter = filter) }
        if (_uiState.value.query.isNotBlank()) runSearch()
    }

    fun toggleCc0Only() {
        _uiState.update { it.copy(cc0Only = !it.cc0Only) }
        if (_uiState.value.query.isNotBlank()) runSearch()
    }

    fun quickSearch(keyword: String) {
        _uiState.update { it.copy(query = keyword) }
        runSearch()
    }

    fun runSearch() {
        val state = _uiState.value
        if (state.query.isBlank()) return

        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isSearching = true, results = emptyList(), notices = emptyList())
            }
            val seenIds = LinkedHashSet<String>()
            repository.searchProgressive(
                query = state.query,
                source = state.selectedSource,
                durationFilter = state.durationFilter,
                cc0Only = state.cc0Only,
                freesoundApiKey = freesoundApiKey.value
            )
                .onCompletion {
                    _uiState.update { it.copy(isSearching = false) }
                }
                .collect { batch ->
                    _uiState.update { cur ->
                        val fresh = batch.items.filter { seenIds.add(it.id) }
                        val newNotices = if (batch.notice != null) cur.notices + batch.notice else cur.notices
                        cur.copy(
                            results = if (fresh.isNotEmpty()) cur.results + fresh else cur.results,
                            notices = newNotices
                        )
                    }
                }
        }
    }

    fun togglePlayRemote(item: SfxItem) {
        val bearer = if (item.source == SfxSource.SFXMINT.displayName && sfxMintApiKey.value.isNotBlank()) {
            sfxMintApiKey.value
        } else null
        player.togglePlay(
            id = item.id,
            title = item.title,
            subtitle = "${item.source} • ${item.license}",
            urlOrUri = item.previewUrl,
            fileExtension = item.fileExtension,
            authBearerToken = bearer
        )
    }

    fun togglePlayLocal(item: DownloadedSfx) {
        player.togglePlay(
            id = item.id,
            title = item.title,
            subtitle = "Offline • ${item.category}",
            urlOrUri = item.contentUri
        )
    }

    fun seekPlayer(fraction: Float) = player.seekTo(fraction)
    fun toggleMiniPlayerPause() = player.togglePauseResume()
    fun stopPlayer() = player.stop()

    fun downloadItem(item: SfxItem, categoryOverride: String? = null) {
        val category = categoryOverride ?: defaultCategory.value
        val bearer = if (item.source == SfxSource.SFXMINT.displayName && sfxMintApiKey.value.isNotBlank()) {
            sfxMintApiKey.value
        } else null

        viewModelScope.launch {
            _uiState.update {
                it.copy(downloadStates = it.downloadStates + (item.id to DownloadState.Downloading(0.05f)))
            }
            runCatching {
                mediaSaver.downloadToPublicSfxFolder(
                    url = item.downloadUrl,
                    rawTitle = item.title,
                    extension = item.fileExtension,
                    mimeType = item.mimeType,
                    category = category,
                    authBearerToken = bearer,
                    onProgress = { prog ->
                        _uiState.update {
                            it.copy(
                                downloadStates = it.downloadStates + (item.id to DownloadState.Downloading(prog))
                            )
                        }
                    }
                )
            }.onSuccess { saved ->
                val attribution = item.attributionOverride.ifBlank {
                    "${item.title} by ${item.author} (${item.license}) via ${item.source} ${item.pageUrl}".trim()
                }
                val record = DownloadedSfx(
                    id = item.id,
                    title = item.title,
                    author = item.author,
                    source = item.source,
                    category = category,
                    license = item.license,
                    durationSec = item.durationSec,
                    contentUri = saved.uri.toString(),
                    displayPath = saved.displayPath,
                    mimeType = saved.mimeType,
                    downloadedAtMs = System.currentTimeMillis(),
                    attributionText = attribution
                )
                val updatedLib = listOf(record) + _uiState.value.library.filterNot { it.id == item.id }
                prefs.saveLibrary(updatedLib)
                _uiState.update {
                    it.copy(
                        library = updatedLib,
                        downloadStates = it.downloadStates + (item.id to DownloadState.Done(saved.displayPath)),
                        snackbarMessage = "Saved to ${saved.displayPath}"
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        downloadStates = it.downloadStates + (
                            item.id to DownloadState.Error(err.message ?: "Download failed")
                        ),
                        snackbarMessage = "Error: ${err.message ?: "Download failed"}"
                    )
                }
            }
        }
    }

    fun downloadDirectUrl(url: String, customName: String, category: String) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://") && !cleanUrl.startsWith("https://")) {
            _uiState.update { it.copy(snackbarMessage = "Enter a valid http:// or https:// audio URL") }
            return
        }
        val ext = cleanUrl.substringAfterLast('.', "mp3").substringBefore('?').take(5).lowercase()
        val title = customName.trim().ifBlank {
            cleanUrl.substringAfterLast('/').substringBefore('?').substringBeforeLast('.').ifBlank { "direct_sfx" }
        }
        val syntheticItem = SfxItem(
            id = "url_${cleanUrl.hashCode()}",
            title = title,
            author = "Direct URL",
            source = SfxSource.DIRECT_URL.displayName,
            durationSec = 0.0,
            license = "User URL",
            isCc0 = false,
            previewUrl = cleanUrl,
            downloadUrl = cleanUrl,
            mimeType = "audio/mpeg",
            fileExtension = if (ext in listOf("mp3", "wav", "ogg", "m4a", "flac")) ext else "mp3",
            pageUrl = cleanUrl
        )
        downloadItem(syntheticItem, categoryOverride = category.ifBlank { defaultCategory.value })
    }

    fun removeFromLibrary(item: DownloadedSfx) {
        viewModelScope.launch {
            val updated = _uiState.value.library.filterNot { it.id == item.id }
            prefs.saveLibrary(updated)
            _uiState.update { it.copy(library = updated, snackbarMessage = "Removed from library list") }
        }
    }

    fun saveFreesoundApiKey(key: String) {
        viewModelScope.launch {
            prefs.saveFreesoundApiKey(key)
            _uiState.update { it.copy(snackbarMessage = "Freesound API key saved") }
        }
    }

    fun saveSfxMintApiKey(key: String) {
        viewModelScope.launch {
            prefs.saveSfxMintApiKey(key)
            _uiState.update { it.copy(snackbarMessage = "SFXMint API key saved") }
        }
    }

    fun saveDefaultCategory(category: String) {
        viewModelScope.launch {
            prefs.saveDefaultCategory(category)
            _uiState.update { it.copy(snackbarMessage = "Default folder set to Downloads/SFX/$category") }
        }
    }

    fun buildShareIntent(item: DownloadedSfx): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType
            putExtra(Intent.EXTRA_STREAM, Uri.parse(item.contentUri))
            putExtra(Intent.EXTRA_TEXT, item.attributionText)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    override fun onCleared() {
        super.onCleared()
        player.release()
    }
}
