package com.sarim.sfxvault.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sarim.sfxvault.data.model.DownloadedSfx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

private val Context.dataStore by preferencesDataStore(name = "sfx_vault_prefs")

class VaultPreferences(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
    }

    private val libraryFile: File
        get() = File(context.filesDir, "downloaded_sfx_library.json")

    companion object {
        private val KEY_FREESOUND_API = stringPreferencesKey("freesound_api_key")
        private val KEY_SFXMINT_API = stringPreferencesKey("sfxmint_api_key")
        private val KEY_DEFAULT_CATEGORY = stringPreferencesKey("default_category")
    }

    val freesoundApiKey: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_FREESOUND_API].orEmpty()
    }

    val sfxMintApiKey: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_SFXMINT_API].orEmpty()
    }

    val defaultCategory: Flow<String> = context.dataStore.data.map { prefs ->
        prefs[KEY_DEFAULT_CATEGORY] ?: "General"
    }

    suspend fun saveFreesoundApiKey(key: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_FREESOUND_API] = key.trim()
        }
    }

    suspend fun saveSfxMintApiKey(key: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SFXMINT_API] = key.trim()
        }
    }

    suspend fun saveDefaultCategory(category: String) {
        context.dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_CATEGORY] = category.trim().ifBlank { "General" }
        }
    }

    suspend fun loadLibrary(): List<DownloadedSfx> = withContext(Dispatchers.IO) {
        if (!libraryFile.exists()) return@withContext emptyList()
        runCatching {
            json.decodeFromString<List<DownloadedSfx>>(libraryFile.readText())
        }.getOrDefault(emptyList())
    }

    suspend fun saveLibrary(items: List<DownloadedSfx>) = withContext(Dispatchers.IO) {
        runCatching {
            libraryFile.writeText(json.encodeToString(items))
        }
    }
}
