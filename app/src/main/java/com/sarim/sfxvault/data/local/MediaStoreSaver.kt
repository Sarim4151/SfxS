package com.sarim.sfxvault.data.local

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

data class SavedAudioResult(
    val uri: Uri,
    val displayPath: String,
    val mimeType: String
)

class MediaStoreSaver(
    private val context: Context,
    private val httpClient: OkHttpClient
) {

    suspend fun downloadToPublicSfxFolder(
        url: String,
        rawTitle: String,
        extension: String,
        mimeType: String,
        category: String,
        authBearerToken: String? = null,
        onProgress: (Float) -> Unit
    ): SavedAudioResult = withContext(Dispatchers.IO) {
        val safeCategory = sanitizeSegment(category).ifBlank { "General" }
        val ext = extension.lowercase().trimStart('.').ifBlank { "mp3" }
        val safeName = sanitizeSegment(rawTitle).ifBlank { "sfx_${System.currentTimeMillis()}" }
        val fileName = "${safeName.take(60)}_${System.currentTimeMillis() % 10000}.$ext"

        val reqBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
        if (!authBearerToken.isNullOrBlank()) {
            reqBuilder.header("Authorization", "Bearer $authBearerToken")
        }

        httpClient.newCall(reqBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Download failed (HTTP ${response.code})")
            }
            val body = response.body ?: throw IOException("Empty response body")
            val totalBytes = body.contentLength()
            val resolvedMime = resolveMimeType(response.header("Content-Type"), mimeType, ext)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/SFX/$safeCategory"
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, resolvedMime)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }

                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Could not create MediaStore entry")

                try {
                    resolver.openOutputStream(uri)?.use { output ->
                        body.byteStream().use { input ->
                            copyWithProgress(input, output, totalBytes, onProgress)
                        }
                    } ?: throw IOException("Could not open output stream")

                    val doneValues = ContentValues().apply {
                        put(MediaStore.MediaColumns.IS_PENDING, 0)
                    }
                    resolver.update(uri, doneValues, null, null)

                    SavedAudioResult(
                        uri = uri,
                        displayPath = "Downloads/SFX/$safeCategory/$fileName",
                        mimeType = resolvedMime
                    )
                } catch (e: Exception) {
                    resolver.delete(uri, null, null)
                    throw e
                }
            } else {
                @Suppress("DEPRECATION")
                val baseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val targetDir = File(baseDir, "SFX/$safeCategory").apply { mkdirs() }
                val outFile = File(targetDir, fileName)
                FileOutputStream(outFile).use { output ->
                    body.byteStream().use { input ->
                        copyWithProgress(input, output, totalBytes, onProgress)
                    }
                }
                SavedAudioResult(
                    uri = Uri.fromFile(outFile),
                    displayPath = "Downloads/SFX/$safeCategory/$fileName",
                    mimeType = resolvedMime
                )
            }
        }
    }

    private fun copyWithProgress(
        input: java.io.InputStream,
        output: java.io.OutputStream,
        totalBytes: Long,
        onProgress: (Float) -> Unit
    ) {
        val buffer = ByteArray(16 * 1024)
        var copied = 0L
        var read: Int
        while (input.read(buffer).also { read = it } != -1) {
            output.write(buffer, 0, read)
            copied += read
            if (totalBytes > 0) {
                onProgress((copied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
            } else {
                onProgress(0.5f)
            }
        }
        output.flush()
        onProgress(1f)
    }

    private fun resolveMimeType(headerType: String?, fallback: String, ext: String): String {
        val cleanHeader = headerType?.substringBefore(';')?.trim().orEmpty()
        if (cleanHeader.startsWith("audio/")) return cleanHeader
        return when (ext) {
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg", "oga" -> "audio/ogg"
            "flac" -> "audio/flac"
            "m4a" -> "audio/mp4"
            else -> fallback
        }
    }

    private fun sanitizeSegment(raw: String): String {
        return raw.replace(Regex("[^a-zA-Z0-9._ -]"), "")
            .trim()
            .replace(Regex("\\s+"), "_")
    }

    companion object {
        const val USER_AGENT = "SfxVaultAndroid/1.2 (https://github.com/Sarim4151/SfxS)"
    }
}
