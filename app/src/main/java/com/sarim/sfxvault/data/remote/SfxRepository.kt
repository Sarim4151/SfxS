package com.sarim.sfxvault.data.remote

import com.sarim.sfxvault.data.local.MediaStoreSaver
import com.sarim.sfxvault.data.model.DurationFilter
import com.sarim.sfxvault.data.model.SfxItem
import com.sarim.sfxvault.data.model.SfxSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder

data class SearchOutcome(
    val items: List<SfxItem>,
    val notices: List<String> = emptyList()
)

class SfxRepository(
    private val httpClient: OkHttpClient
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(
        query: String,
        source: SfxSource,
        durationFilter: DurationFilter,
        cc0Only: Boolean,
        freesoundApiKey: String
    ): SearchOutcome = withContext(Dispatchers.IO) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return@withContext SearchOutcome(emptyList())

        val notices = mutableListOf<String>()

        val rawResults: List<SfxItem> = coroutineScope {
            val openverseDeferred = if (source == SfxSource.ALL || source == SfxSource.OPENVERSE) {
                async {
                    runCatching {
                        searchOpenverse(cleanQuery, cc0Only)
                    }.getOrElse {
                        notices += "Openverse: ${it.message ?: "request failed"}"
                        emptyList()
                    }
                }
            } else null

            val sfxMintDeferred = if (source == SfxSource.ALL || source == SfxSource.SFXMINT) {
                async {
                    runCatching {
                        searchSfxMint(cleanQuery, durationFilter)
                    }.getOrElse {
                        notices += "SFXMint: ${it.message ?: "request failed"}"
                        emptyList()
                    }
                }
            } else null

            val freesoundDeferred = if (source == SfxSource.ALL || source == SfxSource.FREESOUND) {
                if (freesoundApiKey.isNotBlank()) {
                    async {
                        runCatching {
                            searchFreesound(cleanQuery, freesoundApiKey, durationFilter, cc0Only)
                        }.getOrElse {
                            notices += "Freesound: ${it.message ?: "request failed"}"
                            emptyList()
                        }
                    }
                } else {
                    if (source == SfxSource.FREESOUND) {
                        notices += "Add a free Freesound API key in URL & Setup (or use Openverse which searches Freesound without a key)."
                    }
                    null
                }
            } else null

            val wikimediaDeferred = if (source == SfxSource.ALL || source == SfxSource.WIKIMEDIA) {
                async {
                    runCatching {
                        searchWikimediaCommons(cleanQuery)
                    }.getOrElse {
                        notices += "Wikimedia: ${it.message ?: "request failed"}"
                        emptyList()
                    }
                }
            } else null

            val archiveDeferred = if (source == SfxSource.ALL || source == SfxSource.ARCHIVE) {
                async {
                    runCatching {
                        searchInternetArchive(cleanQuery)
                    }.getOrElse {
                        notices += "Archive.org: ${it.message ?: "request failed"}"
                        emptyList()
                    }
                }
            } else null

            buildList {
                openverseDeferred?.await()?.let { addAll(it) }
                sfxMintDeferred?.await()?.let { addAll(it) }
                freesoundDeferred?.await()?.let { addAll(it) }
                wikimediaDeferred?.await()?.let { addAll(it) }
                archiveDeferred?.await()?.let { addAll(it) }
            }
        }

        val filtered = rawResults.filter { item ->
            val cc0Ok = !cc0Only || item.isCc0
            val durOk = if (item.durationSec <= 0.0) {
                durationFilter == DurationFilter.ANY
            } else {
                val minOk = durationFilter.minSec?.let { item.durationSec >= it } ?: true
                val maxOk = durationFilter.maxSec?.let { item.durationSec <= it } ?: true
                minOk && maxOk
            }
            cc0Ok && durOk
        }

        SearchOutcome(items = filtered, notices = notices)
    }

    /**
     * Openverse Audio API — 100% free, zero API key required.
     * Indexes Freesound, Wikimedia, and Jamendo CC-licensed sound effects.
     */
    private fun searchOpenverse(query: String, cc0Only: Boolean): List<SfxItem> {
        val urlBuilder = "https://api.openverse.org/v1/audio/".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("category", "sound_effect")
            .addQueryParameter("page_size", "20")

        if (cc0Only) {
            urlBuilder.addQueryParameter("license", "cc0,pdm")
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", MediaStoreSaver.USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val results = root["results"]?.jsonArray ?: return emptyList()

            return results.mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val directUrl = obj["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull
                    ?.removeSuffix(".wav")?.removeSuffix(".mp3")?.removeSuffix(".ogg")
                    ?: "Openverse SFX"
                val creator = obj["creator"]?.jsonPrimitive?.contentOrNull ?: "Openverse"
                val provider = obj["provider"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val durationMs = obj["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val licenseRaw = obj["license"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: "CC"
                val isCc0 = licenseRaw == "CC0" || licenseRaw == "PDM"
                val filetype = obj["filetype"]?.jsonPrimitive?.contentOrNull?.lowercase()
                    ?: directUrl.substringAfterLast('.', "mp3").substringBefore('?').lowercase()
                val safeExt = if (filetype in listOf("mp3", "wav", "ogg", "oga", "flac", "m4a")) filetype else "mp3"
                val attribution = obj["attribution"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val landingUrl = obj["foreign_landing_url"]?.jsonPrimitive?.contentOrNull.orEmpty()

                SfxItem(
                    id = "ov_$id",
                    title = title,
                    author = if (provider.isNotBlank()) "$creator ($provider)" else creator,
                    source = SfxSource.OPENVERSE.displayName,
                    durationSec = durationMs / 1000.0,
                    license = if (isCc0) "CC0" else "CC $licenseRaw",
                    isCc0 = isCc0,
                    previewUrl = directUrl,
                    downloadUrl = directUrl,
                    mimeType = when (safeExt) {
                        "wav" -> "audio/wav"
                        "ogg", "oga" -> "audio/ogg"
                        "flac" -> "audio/flac"
                        else -> "audio/mpeg"
                    },
                    fileExtension = safeExt,
                    tags = listOfNotNull(provider.ifBlank { null }, safeExt),
                    pageUrl = landingUrl,
                    attributionOverride = attribution
                )
            }
        }
    }

    /**
     * SFXMint API — 10,300+ crisp CC0 sound effects for video editing, UI, impacts, and games.
     * Keyless search & MP3 preview; optional free API token in Settings unlocks higher download quota.
     */
    private fun searchSfxMint(query: String, durationFilter: DurationFilter): List<SfxItem> {
        val urlBuilder = "https://sfxmint.com/api/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", query)
            .addQueryParameter("limit", "15")
            .addQueryParameter("format", "mp3")

        durationFilter.maxSec?.let { maxS ->
            urlBuilder.addQueryParameter("max_duration_ms", (maxS * 1000).toInt().toString())
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", MediaStoreSaver.USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val rootElem = json.parseToJsonElement(resp.body?.string().orEmpty())
            val arr: JsonArray = when (rootElem) {
                is JsonArray -> rootElem
                is JsonObject -> rootElem["results"]?.jsonArray
                    ?: rootElem["sounds"]?.jsonArray
                    ?: rootElem["items"]?.jsonArray
                    ?: return emptyList()
                else -> return emptyList()
            }

            return arr.mapNotNull { elem ->
                val obj = elem.jsonObject
                val slug = obj["slug"]?.jsonPrimitive?.contentOrNull
                    ?: obj["id"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val title = obj["title"]?.jsonPrimitive?.contentOrNull
                    ?: obj["name"]?.jsonPrimitive?.contentOrNull
                    ?: slug.replace('-', ' ').replace('_', ' ')
                val mp3Url = obj["mp3_url"]?.jsonPrimitive?.contentOrNull
                    ?: obj["preview_url"]?.jsonPrimitive?.contentOrNull
                    ?: obj["url"]?.jsonPrimitive?.contentOrNull
                    ?: "https://sfxmint.com/dl/$slug.mp3"
                val durationMs = obj["duration_ms"]?.jsonPrimitive?.doubleOrNull
                    ?: ((obj["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0) * 1000.0)
                val pageUrl = obj["page_url"]?.jsonPrimitive?.contentOrNull
                    ?: "https://sfxmint.com/sound/$slug"

                SfxItem(
                    id = "sm_$slug",
                    title = title,
                    author = "SFXMint CC0",
                    source = SfxSource.SFXMINT.displayName,
                    durationSec = durationMs / 1000.0,
                    license = "CC0",
                    isCc0 = true,
                    previewUrl = mp3Url,
                    downloadUrl = mp3Url,
                    mimeType = "audio/mpeg",
                    fileExtension = "mp3",
                    tags = listOf("cc0", "sfxmint"),
                    pageUrl = pageUrl
                )
            }
        }
    }

    private fun searchFreesound(
        query: String,
        apiKey: String,
        durationFilter: DurationFilter,
        cc0Only: Boolean
    ): List<SfxItem> {
        val filters = mutableListOf<String>()
        if (cc0Only) {
            filters += "license:\"Creative Commons 0\""
        }
        if (durationFilter != DurationFilter.ANY) {
            val min = durationFilter.minSec?.toString() ?: "0"
            val max = durationFilter.maxSec?.toString() ?: "*"
            filters += "duration:[$min TO $max]"
        }

        val urlBuilder = "https://freesound.org/apiv2/search/text/".toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("token", apiKey)
            .addQueryParameter("page_size", "25")
            .addQueryParameter("fields", "id,name,username,duration,license,previews,tags,url")

        if (filters.isNotEmpty()) {
            urlBuilder.addQueryParameter("filter", filters.joinToString(" "))
        }

        val request = Request.Builder()
            .url(urlBuilder.build())
            .header("User-Agent", MediaStoreSaver.USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code} (check API key)")
            }
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val results = root["results"]?.jsonArray ?: return emptyList()

            return results.mapNotNull { elem ->
                val obj = elem.jsonObject
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: "Untitled SFX"
                val user = obj["username"]?.jsonPrimitive?.contentOrNull ?: "Freesound"
                val duration = obj["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0
                val licenseUrl = obj["license"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val previews = obj["previews"]?.jsonObject ?: return@mapNotNull null
                val mp3Url = previews["preview-hq-mp3"]?.jsonPrimitive?.contentOrNull
                    ?: previews["preview-lq-mp3"]?.jsonPrimitive?.contentOrNull
                    ?: return@mapNotNull null
                val tags = obj["tags"]?.jsonArray
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?.take(5)
                    .orEmpty()

                val isCc0 = licenseUrl.contains("zero", ignoreCase = true) ||
                    licenseUrl.contains("publicdomain", ignoreCase = true)
                val shortLicense = when {
                    isCc0 -> "CC0"
                    licenseUrl.contains("by-nc", ignoreCase = true) -> "CC BY-NC"
                    licenseUrl.contains("by", ignoreCase = true) -> "CC BY"
                    else -> "CC"
                }

                SfxItem(
                    id = "fs_$id",
                    title = name.removeSuffix(".wav").removeSuffix(".mp3"),
                    author = user,
                    source = SfxSource.FREESOUND.displayName,
                    durationSec = duration,
                    license = shortLicense,
                    isCc0 = isCc0,
                    previewUrl = mp3Url,
                    downloadUrl = mp3Url,
                    mimeType = "audio/mpeg",
                    fileExtension = "mp3",
                    tags = tags,
                    pageUrl = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty()
                )
            }
        }
    }

    private fun searchWikimediaCommons(query: String): List<SfxItem> {
        val url = "https://commons.wikimedia.org/w/api.php".toHttpUrl().newBuilder()
            .addQueryParameter("action", "query")
            .addQueryParameter("generator", "search")
            .addQueryParameter("gsrnamespace", "6")
            .addQueryParameter("gsrsearch", "filetype:audio $query")
            .addQueryParameter("gsrlimit", "15")
            .addQueryParameter("prop", "imageinfo")
            .addQueryParameter("iiprop", "url|mime|size|extmetadata|mediatype")
            .addQueryParameter("format", "json")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", MediaStoreSaver.USER_AGENT)
            .build()

        httpClient.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            val pages = root["query"]?.jsonObject?.get("pages")?.jsonObject ?: return emptyList()

            return pages.values.mapNotNull { pageElem ->
                val page = pageElem.jsonObject
                val pageId = page["pageid"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val rawTitle = page["title"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val infoArr = page["imageinfo"]?.jsonArray ?: return@mapNotNull null
                val info = infoArr.firstOrNull()?.jsonObject ?: return@mapNotNull null

                val mediaUrl = info["url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val mime = info["mime"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!isSupportedAudio(mediaUrl, mime)) return@mapNotNull null

                val meta = info["extmetadata"]?.jsonObject
                val licenseRaw = meta?.get("LicenseShortName")?.jsonObject
                    ?.get("value")?.jsonPrimitive?.contentOrNull
                    ?: "CC / PD"
                val authorRaw = meta?.get("Artist")?.jsonObject
                    ?.get("value")?.jsonPrimitive?.contentOrNull
                    ?.replace(Regex("<[^>]*>"), "")
                    ?.trim()
                    ?.take(40)
                    ?: "Wikimedia Commons"

                val isCc0 = licenseRaw.contains("CC0", ignoreCase = true) ||
                    licenseRaw.contains("Public domain", ignoreCase = true) ||
                    licenseRaw.equals("PD", ignoreCase = true)

                val cleanTitle = rawTitle.removePrefix("File:")
                    .substringBeforeLast('.')
                    .replace('_', ' ')
                val ext = mediaUrl.substringAfterLast('.', "ogg").substringBefore('?').lowercase()

                SfxItem(
                    id = "wm_$pageId",
                    title = cleanTitle,
                    author = authorRaw.ifBlank { "Wikimedia" },
                    source = SfxSource.WIKIMEDIA.displayName,
                    durationSec = 0.0,
                    license = licenseRaw.take(18),
                    isCc0 = isCc0,
                    previewUrl = mediaUrl,
                    downloadUrl = mediaUrl,
                    mimeType = if (mime.startsWith("audio/")) mime else "audio/ogg",
                    fileExtension = ext,
                    tags = listOf("wikimedia", ext),
                    pageUrl = info["descriptionurl"]?.jsonPrimitive?.contentOrNull.orEmpty()
                )
            }
        }
    }

    private fun searchInternetArchive(query: String): List<SfxItem> {
        val q = "($query) AND mediatype:(audio) AND (subject:(\"sound effects\") OR subject:(sfx) OR title:(sound) OR description:(sfx))"
        val searchUrl = "https://archive.org/advancedsearch.php".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("fl[]", "identifier")
            .addQueryParameter("fl[]", "title")
            .addQueryParameter("fl[]", "creator")
            .addQueryParameter("fl[]", "licenseurl")
            .addQueryParameter("rows", "6")
            .addQueryParameter("output", "json")
            .build()

        val searchReq = Request.Builder()
            .url(searchUrl)
            .header("User-Agent", MediaStoreSaver.USER_AGENT)
            .build()

        val docs: JsonArray = httpClient.newCall(searchReq).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            root["response"]?.jsonObject?.get("docs")?.jsonArray ?: return emptyList()
        }

        val items = mutableListOf<SfxItem>()
        for (docElem in docs.take(5)) {
            val doc = docElem.jsonObject
            val identifier = doc["identifier"]?.jsonPrimitive?.contentOrNull ?: continue
            val creator = extractFirstString(doc["creator"]) ?: "Internet Archive"
            val licenseUrl = extractFirstString(doc["licenseurl"]).orEmpty()
            val isCc0 = licenseUrl.contains("publicdomain", ignoreCase = true) ||
                licenseUrl.contains("zero", ignoreCase = true)

            val metaReq = Request.Builder()
                .url("https://archive.org/metadata/$identifier/files")
                .header("User-Agent", MediaStoreSaver.USER_AGENT)
                .build()

            runCatching {
                httpClient.newCall(metaReq).execute().use { metaResp ->
                    if (!metaResp.isSuccessful) return@use
                    val metaRoot = json.parseToJsonElement(metaResp.body?.string().orEmpty()).jsonObject
                    val files = metaRoot["result"]?.jsonArray ?: return@use

                    var addedFromItem = 0
                    for (fileElem in files) {
                        if (addedFromItem >= 3) break
                        val f = fileElem.jsonObject
                        val name = f["name"]?.jsonPrimitive?.contentOrNull ?: continue
                        val lower = name.lowercase()
                        if (!(lower.endsWith(".mp3") || lower.endsWith(".ogg") || lower.endsWith(".wav"))) {
                            continue
                        }
                        val lengthStr = f["length"]?.jsonPrimitive?.contentOrNull
                        val duration = parseArchiveLength(lengthStr)
                        if (duration > 60.0) continue

                        val ext = lower.substringAfterLast('.')
                        val encodedName = URLEncoder.encode(name, "UTF-8").replace("+", "%20").replace("%2F", "/")
                        val directUrl = "https://archive.org/download/$identifier/$encodedName"
                        val title = name.substringAfterLast('/').substringBeforeLast('.').replace('_', ' ')

                        items += SfxItem(
                            id = "ia_${identifier}_${name.hashCode()}",
                            title = title,
                            author = creator.take(36),
                            source = SfxSource.ARCHIVE.displayName,
                            durationSec = duration,
                            license = if (isCc0) "CC0 / PD" else "Archive",
                            isCc0 = isCc0,
                            previewUrl = directUrl,
                            downloadUrl = directUrl,
                            mimeType = when (ext) {
                                "mp3" -> "audio/mpeg"
                                "wav" -> "audio/wav"
                                else -> "audio/ogg"
                            },
                            fileExtension = ext,
                            tags = listOf("archive.org", ext),
                            pageUrl = "https://archive.org/details/$identifier"
                        )
                        addedFromItem++
                    }
                }
            }
        }
        return items
    }

    private fun extractFirstString(element: JsonElement?): String? {
        if (element == null) return null
        return when (element) {
            is JsonArray -> element.firstOrNull()?.jsonPrimitive?.contentOrNull
            is JsonObject -> null
            else -> element.jsonPrimitive.contentOrNull
        }
    }

    private fun parseArchiveLength(raw: String?): Double {
        if (raw.isNullOrBlank()) return 0.0
        raw.toDoubleOrNull()?.let { return it }
        val parts = raw.split(":").mapNotNull { it.toDoubleOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0.0
        }
    }

    private fun isSupportedAudio(url: String, mime: String): Boolean {
        val lower = url.lowercase()
        val extOk = lower.endsWith(".mp3") || lower.endsWith(".ogg") ||
            lower.endsWith(".oga") || lower.endsWith(".wav") || lower.endsWith(".flac")
        return extOk || mime.startsWith("audio/") || mime == "application/ogg"
    }
}
