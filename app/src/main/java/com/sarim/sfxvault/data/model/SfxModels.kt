package com.sarim.sfxvault.data.model

import kotlinx.serialization.Serializable

enum class SfxSource(val displayName: String) {
    ALL("All"),
    OPENVERSE("Openverse"),
    SFXMINT("SFXMint"),
    WIKIMEDIA("Wikimedia"),
    ARCHIVE("Archive.org"),
    FREESOUND("Freesound"),
    DIRECT_URL("Direct URL")
}

enum class DurationFilter(val label: String, val minSec: Double?, val maxSec: Double?) {
    ANY("Any length", null, null),
    SHORT("< 2s", 0.0, 2.0),
    MEDIUM("2–10s", 2.0, 10.0),
    LONG("10s+", 10.0, null)
}

@Serializable
data class SfxItem(
    val id: String,
    val title: String,
    val author: String,
    val source: String,
    val durationSec: Double,
    val license: String,
    val isCc0: Boolean,
    val previewUrl: String,
    val downloadUrl: String,
    val mimeType: String = "audio/mpeg",
    val fileExtension: String = "mp3",
    val tags: List<String> = emptyList(),
    val pageUrl: String = "",
    val attributionOverride: String = ""
)

@Serializable
data class DownloadedSfx(
    val id: String,
    val title: String,
    val author: String,
    val source: String,
    val category: String,
    val license: String,
    val durationSec: Double,
    val contentUri: String,
    val displayPath: String,
    val mimeType: String,
    val downloadedAtMs: Long,
    val attributionText: String
)

sealed interface DownloadState {
    data object Idle : DownloadState
    data class Downloading(val progress: Float) : DownloadState
    data class Done(val path: String) : DownloadState
    data class Error(val message: String) : DownloadState
}
