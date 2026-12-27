package com.mmsalww.dev.betamusic.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.security.MessageDigest
import java.util.Locale

data class HomeFeed(
    val chips: List<String> = emptyList(),
    val speedDial: List<Track> = emptyList(),
    val shelves: List<HomeShelf> = emptyList(),
)

object InnerTubeClient {
    private val json = Json { ignoreUnknownKeys = true }
    private const val BASE = "https://music.youtube.com/youtubei/v1"
    private const val ORIGIN = "https://music.youtube.com"
    private const val WEB_REMIX_VERSION = "1.20250101.01.00"
    private const val ANDROID_MUSIC_VERSION = "7.27.52"
    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private val durationRegex = Regex("""^(?:\d+:)?\d{1,2}:\d{2}$""")
    private val noiseWords = setOf(
        "композиция", "песня", "видео", "клип", "сингл", "альбом", "эпизод",
        "song", "video", "single", "album", "episode", "track",
        "曲", "動画", "シングル", "アルバム",
        "歌曲", "视频", "单曲", "专辑",
        "titel", "lied", "titre", "canción", "música",
    )

    private fun JsonElement?.asObj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.asStr(): String? = (this as? JsonPrimitive)?.contentOrNull
    private val artistCache = object : LinkedHashMap<String, ArtistPage>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtistPage>?): Boolean = size > 20
    }
    private val albumCache = object : LinkedHashMap<String, AlbumPage>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, AlbumPage>?): Boolean = size > 20
    }

    fun clearCaches() {
        synchronized(artistCache) { artistCache.clear() }
        synchronized(albumCache) { albumCache.clear() }
    }

    private fun extractCookieValue(cookie: String, name: String): String? {
        return cookie.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter("=")
            ?.takeIf { it.isNotBlank() }
    }

    private fun buildSapisidHash(cookie: String): String? {
        val sapisid = extractCookieValue(cookie, "SAPISID")
            ?: extractCookieValue(cookie, "__Secure-3PAPISID")
            ?: return null
        val ts = System.currentTimeMillis() / 1000L
        val raw = "$ts $sapisid $ORIGIN"
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(Locale.ROOT, it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    private fun postJson(
        endpoint: String,
        body: JsonObject,
        userAgent: String,
        cookie: String? = null,
    ): JsonObject? {
        val headers = buildMap {
            put("User-Agent", userAgent)
            put("Origin", ORIGIN)
            put("Referer", "$ORIGIN/")
            put("X-Origin", ORIGIN)
            if (!cookie.isNullOrBlank()) {
                put("Cookie", cookie)
                buildSapisidHash(cookie)?.let { put("Authorization", it) }
                put("X-Goog-AuthUser", "0")
            }
        }
        val text = HttpClient.postJsonString(
            url = "$BASE/$endpoint",
            jsonBody = body.toString(),
            headers = headers,
            allowErrorBody = true,
        ) ?: return null
        return runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
    }

    private fun webContext(hl: String = "ru", gl: String = "RU", signedIn: Boolean = false): JsonObject =
        buildJsonObject {
            putJsonObject("client") {
                put("clientName", "WEB_REMIX")
                put("clientVersion", WEB_REMIX_VERSION)
                put("hl", hl)
                if (!signedIn) put("gl", gl)
            }
        }

    suspend fun searchAll(
        query: String,
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): SearchResults = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext SearchResults()
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("query", query.trim())
        }
        val root = postJson(
            endpoint = "search",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext SearchResults()

        val artists = mutableListOf<ArtistResult>()
        val tracks = mutableListOf<Track>()
        collectSearchResults(root, artists, tracks)
        SearchResults(
            artists = artists.distinctBy { it.browseId }.take(5),
            tracks = tracks.distinctBy { it.videoId },
        )
    }

    suspend fun searchSongs(
        query: String,
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): List<Track> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("query", query.trim())
            put("params", "EgWKAQIIAWoMEAMQBBAJEAoQBRAV")
        }
        val root = postJson(
            endpoint = "search",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext emptyList()

        val found = mutableListOf<Track>()
        collectResponsiveItems(root, found)
        found.distinctBy { it.videoId }
    }

    suspend fun fetchHomeFeed(
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): HomeFeed = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("browseId", "FEmusic_home")
        }
        val root = postJson(
            endpoint = "browse",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext HomeFeed()

        val chips = mutableListOf<String>()
        collectChips(root, chips)

        val shelves = mutableListOf<HomeShelf>()
        collectShelves(root, shelves)

        val cleanShelves = shelves.filter { it.items.isNotEmpty() }
        val speedDial = cleanShelves
            .flatMap { it.items }
            .distinctBy { it.videoId }
            .take(18)

        HomeFeed(
            chips = chips.distinct().take(12),
            speedDial = speedDial,
            shelves = cleanShelves.take(10),
        )
    }

    suspend fun fetchAccountInfo(
        cookie: String,
        hl: String = "ru",
        gl: String = "RU",
    ): AccountInfo? = withContext(Dispatchers.IO) {
        if (cookie.isBlank()) return@withContext null
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = true))
        }
        val root = postJson(
            endpoint = "account/account_menu",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext null

        val header = findObjectByKey(root, "activeAccountHeaderRenderer") ?: return@withContext null
        val name = header["accountName"]?.jsonObject
            ?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.contentOrNull
            ?: header["accountName"]?.jsonObject?.get("simpleText")?.jsonPrimitive?.contentOrNull
            ?: ""
        var email = header["email"]?.jsonObject
            ?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.contentOrNull
            ?: header["email"]?.jsonObject?.get("simpleText")?.jsonPrimitive?.contentOrNull
            ?: ""

        // YouTube Music account_menu often omits email and returns only @handle;
        // fetch account/accounts_list to get the real email (accountByline).
        if (!email.contains(".") || !email.contains("@")) {
            val listRoot = postJson(
                endpoint = "account/accounts_list",
                body = buildJsonObject {
                    put("context", webContext(hl, gl, signedIn = true))
                },
                userAgent = WEB_UA,
                cookie = cookie,
            )
            if (listRoot != null) {
                email = findEmailString(listRoot) ?: email
            }
        }
        if (email.isBlank()) {
            email = findEmailString(root) ?: ""
        }
        if (email.isBlank()) {
            email = header["channelHandle"]?.jsonObject
                ?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("text")?.jsonPrimitive?.contentOrNull
                ?: header["channelHandle"]?.jsonObject?.get("simpleText")?.jsonPrimitive?.contentOrNull
                ?: ""
        }
        val avatar = header["accountPhoto"]?.jsonObject
            ?.get("thumbnails")?.jsonArray
            ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: ""

        if (name.isBlank() && email.isBlank() && avatar.isBlank()) null
        else AccountInfo(name = name, email = email, avatarUrl = avatar)
    }

    private val emailRegex = Regex("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")

    private fun findEmailString(node: JsonElement): String? {
        when (node) {
            is JsonObject -> {
                for ((k, v) in node) {
                    if (v is JsonPrimitive) {
                        if (k == "text" || k == "simpleText" || k == "email") {
                            val s = v.contentOrNull
                            if (s != null) {
                                val m = emailRegex.find(s)
                                if (m != null) return m.value
                            }
                        }
                    } else {
                        findEmailString(v)?.let { return it }
                    }
                }
            }
            is JsonArray -> {
                for (v in node) {
                    findEmailString(v)?.let { return it }
                }
            }
            else -> Unit
        }
        return null
    }

    private fun findObjectByKey(node: JsonElement, key: String): JsonObject? {
        when (node) {
            is JsonObject -> {
                node[key].asObj()?.let { return it }
                for (v in node.values) {
                    findObjectByKey(v, key)?.let { return it }
                }
            }
            is JsonArray -> {
                for (v in node) {
                    findObjectByKey(v, key)?.let { return it }
                }
            }
            else -> Unit
        }
        return null
    }

    private fun cleanArtistLabel(raw: String): String {
        val parts = raw.split("•").map { it.trim() }.filter { it.isNotEmpty() }
        val filtered = parts.filterNot { it.lowercase(Locale.ROOT) in noiseWords }
        return if (filtered.isNotEmpty()) filtered.first() else parts.firstOrNull().orEmpty()
    }

    suspend fun fetchLikedSongs(
        cookie: String,
        hl: String = "ru",
        gl: String = "RU",
    ): List<Track> = withContext(Dispatchers.IO) {
        if (cookie.isBlank()) return@withContext emptyList()
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = true))
            put("browseId", "VLLM")
        }
        val root = postJson(
            endpoint = "browse",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext emptyList()

        val found = mutableListOf<Track>()
        collectResponsiveItems(root, found)
        found.distinctBy { it.videoId }
    }

    suspend fun fetchArtistPage(
        browseId: String,
        fallbackName: String = "",
        fallbackSubtitle: String = "",
        fallbackArtwork: String = "",
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): ArtistPage? = withContext(Dispatchers.IO) {
        if (browseId.isBlank()) return@withContext null
        val signedIn = !cookie.isNullOrBlank()
        val cacheKey = "$browseId|$hl|$gl|$signedIn"
        synchronized(artistCache) { artistCache[cacheKey] }?.let { return@withContext it }
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = signedIn))
            put("browseId", browseId)
        }
        val root = postJson(
            endpoint = "browse",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext null

        val headerObj = root["header"]?.jsonObject
        val immersive = headerObj?.get("musicImmersiveHeaderRenderer")?.jsonObject
        val visual = headerObj?.get("musicVisualHeaderRenderer")?.jsonObject
        val basic = headerObj?.get("musicHeaderRenderer")?.jsonObject
        val hdr = immersive ?: visual ?: basic

        val name = plainRunsText(hdr?.get("title")).ifBlank { fallbackName }
        val description = plainRunsText(hdr?.get("description"))
        val subtitle = plainRunsText(hdr?.get("monthlyListenerCount"))
            .ifBlank { plainRunsText(hdr?.get("subtitle")) }
            .ifBlank { fallbackSubtitle }
        val artwork = hdr?.get("thumbnail")?.jsonObject
            ?.get("musicThumbnailRenderer")?.jsonObject
            ?.get("thumbnail")?.jsonObject
            ?.get("thumbnails")?.jsonArray
            ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: hdr?.get("foregroundThumbnail")?.jsonObject
                ?.get("musicThumbnailRenderer")?.jsonObject
                ?.get("thumbnail")?.jsonObject
                ?.get("thumbnails")?.jsonArray
                ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: fallbackArtwork

        val topSongs = mutableListOf<Track>()
        var allSongsBrowseId: String? = null
        allSongsBrowseId = collectTopSongShelf(root, topSongs)
        if (topSongs.isEmpty()) {
            collectResponsiveItems(root, topSongs)
        }

        val artistShelves = mutableListOf<ArtistShelf>()
        collectArtistShelves(root, artistShelves)

        val result = ArtistPage(
            browseId = browseId,
            name = name,
            subtitle = subtitle,
            description = description,
            artworkUrl = artwork,
            topSongs = topSongs.distinctBy { it.videoId },
            allSongsBrowseId = allSongsBrowseId,
            shelves = artistShelves,
        )
        synchronized(artistCache) { artistCache[cacheKey] = result }
        result
    }

    suspend fun fetchAlbumPage(
        browseId: String,
        fallbackTitle: String = "",
        fallbackSubtitle: String = "",
        fallbackArtwork: String = "",
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): AlbumPage? = withContext(Dispatchers.IO) {
        if (browseId.isBlank()) return@withContext null
        val signedIn = !cookie.isNullOrBlank()
        val cacheKey = "$browseId|$hl|$gl|$signedIn"
        synchronized(albumCache) { albumCache[cacheKey] }?.let { return@withContext it }
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = signedIn))
            put("browseId", browseId)
        }
        val root = postJson(
            endpoint = "browse",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext null

        val respHeader = findObjectByKey(root, "musicResponsiveHeaderRenderer")
            ?: findObjectByKey(root, "musicDetailHeaderRenderer")
        val title = plainRunsText(respHeader?.get("title")).ifBlank { fallbackTitle }
        val subtitle = plainRunsText(respHeader?.get("subtitle")).ifBlank { fallbackSubtitle }
        val artwork = respHeader?.get("thumbnail")?.jsonObject
            ?.get("musicThumbnailRenderer")?.jsonObject
            ?.get("thumbnail")?.jsonObject
            ?.get("thumbnails")?.jsonArray
            ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: respHeader?.get("thumbnail")?.jsonObject
                ?.get("croppedSquareThumbnailRenderer")?.jsonObject
                ?.get("thumbnail")?.jsonObject
                ?.get("thumbnails")?.jsonArray
                ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            ?: fallbackArtwork

        val tracks = mutableListOf<Track>()
        collectResponsiveItems(root, tracks)
        val cleaned = tracks.distinctBy { it.videoId }.map { t ->
            if (t.artworkUrl.isBlank() && artwork.isNotBlank()) t.copy(artworkUrl = artwork) else t
        }
        val result = AlbumPage(
            browseId = browseId,
            title = title,
            subtitle = subtitle,
            artworkUrl = artwork,
            tracks = cleaned,
        )
        synchronized(albumCache) { albumCache[cacheKey] = result }
        result
    }

    private fun collectTopSongShelf(node: JsonElement, out: MutableList<Track>): String? {
        when (node) {
            is JsonObject -> {
                val shelf = node["musicShelfRenderer"]?.jsonObject
                if (shelf != null) {
                    shelf["contents"]?.let { collectResponsiveItems(it, out) }
                    return shelf["bottomEndpoint"]?.jsonObject
                        ?.get("browseEndpoint")?.jsonObject
                        ?.get("browseId")?.jsonPrimitive?.contentOrNull
                }
                for (v in node.values) {
                    val found = collectTopSongShelf(v, out)
                    if (out.isNotEmpty()) return found
                }
            }
            is JsonArray -> {
                for (v in node) {
                    val found = collectTopSongShelf(v, out)
                    if (out.isNotEmpty()) return found
                }
            }
            else -> Unit
        }
        return null
    }

    private fun collectArtistShelves(node: JsonElement, out: MutableList<ArtistShelf>) {
        when (node) {
            is JsonObject -> {
                val shelf = node["musicCarouselShelfRenderer"]?.jsonObject
                if (shelf != null) {
                    val title = shelf["header"]?.jsonObject
                        ?.get("musicCarouselShelfBasicHeaderRenderer")?.jsonObject
                        ?.get("title")?.jsonObject
                        ?.get("runs")?.jsonArray
                        ?.firstOrNull()?.jsonObject
                        ?.get("text")?.jsonPrimitive?.contentOrNull
                        .orEmpty()
                    val items = mutableListOf<ArtistShelfItem>()
                    shelf["contents"]?.jsonArray?.forEach { elem ->
                        parseArtistShelfItem(elem)?.let(items::add)
                    }
                    if (items.isNotEmpty() && title.isNotBlank()) {
                        out.add(ArtistShelf(title = title, items = items.distinctBy { it.id }))
                    }
                } else {
                    node.values.forEach { collectArtistShelves(it, out) }
                }
            }
            is JsonArray -> node.forEach { collectArtistShelves(it, out) }
            else -> Unit
        }
    }

    private fun parseArtistShelfItem(elem: JsonElement): ArtistShelfItem? {
        val item = (elem as? JsonObject)?.get("musicTwoRowItemRenderer")?.jsonObject ?: return null
        val nav = item["navigationEndpoint"]?.jsonObject
        val videoId = nav?.get("watchEndpoint")?.jsonObject?.get("videoId")?.jsonPrimitive?.contentOrNull
        val browseId = nav?.get("browseEndpoint")?.jsonObject?.get("browseId")?.jsonPrimitive?.contentOrNull
        if (videoId.isNullOrBlank() && browseId.isNullOrBlank()) return null

        val title = item["title"]?.jsonObject?.get("runs")?.jsonArray
            ?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
            ?: return null
        val subtitle = item["subtitle"].asObj()?.get("runs").asArr()
            ?.joinToString("") { it.asObj()?.get("text").asStr().orEmpty() }
            ?.trim()
            .orEmpty()
        val art = item["thumbnailRenderer"]?.jsonObject
            ?.get("musicThumbnailRenderer")?.jsonObject
            ?.get("thumbnail")?.jsonObject
            ?.get("thumbnails")?.jsonArray
            ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            .orEmpty()
        val isArtist = browseId?.startsWith("UC") == true
        return ArtistShelfItem(
            id = videoId ?: browseId!!,
            title = title,
            subtitle = subtitle,
            artworkUrl = art,
            videoId = videoId,
            browseId = browseId,
            isArtist = isArtist,
        )
    }

    suspend fun resolveAudioStreamUrl(videoId: String, cookie: String? = null): String? =
        withContext(Dispatchers.IO) {
            data class PlayerClient(
                val url: String,
                val clientName: String,
                val clientVersion: String,
                val userAgent: String,
                val useCookie: Boolean,
                val extraOs: String? = null,
            )

            val clients = listOf(
                PlayerClient(
                    url = "https://www.youtube.com/youtubei/v1/player",
                    clientName = "IOS",
                    clientVersion = "20.10.4",
                    userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                    useCookie = false,
                    extraOs = "iOS",
                ),
                PlayerClient(
                    url = "https://www.youtube.com/youtubei/v1/player",
                    clientName = "ANDROID_VR",
                    clientVersion = "1.62.27",
                    userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                    useCookie = false,
                ),
                PlayerClient(
                    url = "$BASE/player",
                    clientName = "ANDROID_MUSIC",
                    clientVersion = ANDROID_MUSIC_VERSION,
                    userAgent = "com.google.android.apps.youtube.music/$ANDROID_MUSIC_VERSION (Linux; U; Android 14)",
                    useCookie = false,
                ),
            )

            for (c in clients) {
                val body = buildJsonObject {
                    putJsonObject("context") {
                        putJsonObject("client") {
                            put("clientName", c.clientName)
                            put("clientVersion", c.clientVersion)
                            put("hl", "en")
                            put("gl", "US")
                            if (c.extraOs != null) {
                                put("osName", c.extraOs)
                                put("osVersion", "18.3.2.22D82")
                            }
                        }
                    }
                    put("videoId", videoId)
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                }

                val root = postAbsoluteJson(
                    fullUrl = c.url,
                    body = body,
                    userAgent = c.userAgent,
                    cookie = if (c.useCookie) cookie else null,
                )
                if (root == null) {
                    Log.d("BetterMusic", "player ${c.clientName} returned null for $videoId")
                    continue
                }

                val playability = root["playabilityStatus"]?.jsonObject
                val status = playability?.get("status")?.jsonPrimitive?.contentOrNull
                val reason = playability?.get("reason")?.jsonPrimitive?.contentOrNull
                val streamingData = root["streamingData"]?.jsonObject
                if (streamingData == null) {
                    Log.d("BetterMusic", "player ${c.clientName} no streamingData: status=$status reason=$reason")
                    continue
                }
                val adaptive = streamingData["adaptiveFormats"]?.jsonArray.orEmpty()
                val formats = streamingData["formats"]?.jsonArray.orEmpty()

                val audioFormats = adaptive
                    .mapNotNull { it as? JsonObject }
                    .filter {
                        it["mimeType"]?.jsonPrimitive?.contentOrNull?.startsWith("audio/") == true &&
                            it["url"]?.jsonPrimitive?.contentOrNull != null
                    }

                val bestAudio = audioFormats
                    .filter { it["mimeType"]?.jsonPrimitive?.contentOrNull?.startsWith("audio/mp4") == true }
                    .maxByOrNull { it["bitrate"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0 }
                    ?: audioFormats.maxByOrNull { it["bitrate"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0 }

                val foundUrl = bestAudio?.get("url")?.jsonPrimitive?.contentOrNull
                    ?: formats.mapNotNull { it as? JsonObject }
                        .firstOrNull { it["url"]?.jsonPrimitive?.contentOrNull != null }
                        ?.get("url")?.jsonPrimitive?.contentOrNull

                if (!foundUrl.isNullOrBlank() && foundUrl.startsWith("https://", ignoreCase = true)) {
                    Log.d("BetterMusic", "player ${c.clientName} OK for $videoId")
                    return@withContext foundUrl
                }
                Log.d("BetterMusic", "player ${c.clientName} no playable URL: status=$status reason=$reason")
            }
            null
        }

    private fun postAbsoluteJson(
        fullUrl: String,
        body: JsonObject,
        userAgent: String,
        cookie: String? = null,
    ): JsonObject? {
        val headers = buildMap {
            put("User-Agent", userAgent)
            if (!cookie.isNullOrBlank()) {
                val origin = if (fullUrl.contains("music.youtube.com")) "https://music.youtube.com" else "https://www.youtube.com"
                put("Origin", origin)
                put("Referer", "$origin/")
                put("X-Origin", origin)
                put("Cookie", cookie)
                buildSapisidHash(cookie)?.let { put("Authorization", it) }
                put("X-Goog-AuthUser", "0")
            }
        }
        val text = HttpClient.postJsonString(
            url = fullUrl,
            jsonBody = body.toString(),
            headers = headers,
            allowErrorBody = true,
        ) ?: return null
        return runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
    }

    private fun collectChips(node: JsonElement, out: MutableList<String>) {
        when (node) {
            is JsonObject -> {
                val chip = node["chipCloudChipRenderer"]?.jsonObject
                if (chip != null) {
                    val text = chip["text"]?.jsonObject?.get("runs")?.jsonArray
                        ?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
                    if (!text.isNullOrBlank()) out.add(text)
                } else {
                    node.values.forEach { collectChips(it, out) }
                }
            }
            is JsonArray -> node.forEach { collectChips(it, out) }
            else -> Unit
        }
    }

    private fun collectShelves(node: JsonElement, out: MutableList<HomeShelf>) {
        when (node) {
            is JsonObject -> {
                val shelf = node["musicCarouselShelfRenderer"]?.jsonObject
                if (shelf != null) {
                    val title = shelf["header"]?.jsonObject
                        ?.get("musicCarouselShelfBasicHeaderRenderer")?.jsonObject
                        ?.get("title")?.jsonObject
                        ?.get("runs")?.jsonArray
                        ?.firstOrNull()?.jsonObject
                        ?.get("text")?.jsonPrimitive?.contentOrNull
                        ?: ""
                    val items = mutableListOf<Track>()
                    shelf["contents"]?.jsonArray?.forEach { elem ->
                        parseTwoRowItem(elem)?.let(items::add)
                        collectResponsiveItems(elem, items)
                    }
                    if (items.isNotEmpty()) {
                        out.add(HomeShelf(title.ifBlank { "Рекомендации" }, items.distinctBy { it.videoId }))
                    }
                } else {
                    node.values.forEach { collectShelves(it, out) }
                }
            }
            is JsonArray -> node.forEach { collectShelves(it, out) }
            else -> Unit
        }
    }

    private fun collectSearchResults(
        node: JsonElement,
        artists: MutableList<ArtistResult>,
        tracks: MutableList<Track>,
    ) {
        when (node) {
            is JsonObject -> {
                val card = node["musicCardShelfRenderer"]?.jsonObject
                if (card != null) {
                    val titleRuns = card["title"]?.jsonObject?.get("runs")?.jsonArray
                    val name = titleRuns?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
                    val browseId = titleRuns?.firstOrNull()?.jsonObject
                        ?.get("navigationEndpoint")?.jsonObject
                        ?.get("browseEndpoint")?.jsonObject
                        ?.get("browseId")?.jsonPrimitive?.contentOrNull
                    val subtitle = card["subtitle"].asObj()?.get("runs").asArr()
                        ?.joinToString("") { it.asObj()?.get("text").asStr().orEmpty() }
                        ?.trim()
                        .orEmpty()
                    val art = card["thumbnail"]?.jsonObject
                        ?.get("musicThumbnailRenderer")?.jsonObject
                        ?.get("thumbnail")?.jsonObject
                        ?.get("thumbnails")?.jsonArray
                        ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                        .orEmpty()
                    if (!name.isNullOrBlank() && browseId?.startsWith("UC") == true) {
                        artists.add(ArtistResult(browseId, name, subtitle, art))
                    }
                    card["contents"]?.let { collectSearchResults(it, artists, tracks) }
                    return
                }

                val item = node["musicResponsiveListItemRenderer"]?.jsonObject
                if (item != null) {
                    val navBrowse = item["navigationEndpoint"]?.jsonObject
                        ?.get("browseEndpoint")?.jsonObject
                        ?.get("browseId")?.jsonPrimitive?.contentOrNull
                    if (navBrowse?.startsWith("UC") == true) {
                        val flex = item["flexColumns"]?.jsonArray.orEmpty()
                        val name = runText(flex.getOrNull(0))
                        val subtitle = runsJoined(flex.getOrNull(1))
                        val art = item["thumbnail"]?.jsonObject
                            ?.get("musicThumbnailRenderer")?.jsonObject
                            ?.get("thumbnail")?.jsonObject
                            ?.get("thumbnails")?.jsonArray
                            ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
                            .orEmpty()
                        if (!name.isNullOrBlank()) {
                            artists.add(ArtistResult(navBrowse, name, subtitle, art))
                        }
                    } else {
                        parseResponsiveItem(item)?.let(tracks::add)
                    }
                    return
                }

                node.values.forEach { collectSearchResults(it, artists, tracks) }
            }
            is JsonArray -> node.forEach { collectSearchResults(it, artists, tracks) }
            else -> Unit
        }
    }

    private fun collectResponsiveItems(node: JsonElement, out: MutableList<Track>) {
        when (node) {
            is JsonObject -> {
                val item = node["musicResponsiveListItemRenderer"]?.jsonObject
                if (item != null) {
                    parseResponsiveItem(item)?.let(out::add)
                } else {
                    node.values.forEach { collectResponsiveItems(it, out) }
                }
            }
            is JsonArray -> node.forEach { collectResponsiveItems(it, out) }
            else -> Unit
        }
    }

    private fun parseResponsiveItem(item: JsonObject): Track? {
        val videoId = item["playlistItemData"]?.jsonObject
            ?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: item["overlay"]?.jsonObject
                ?.get("musicItemThumbnailOverlayRenderer")?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("musicPlayButtonRenderer")?.jsonObject
                ?.get("playNavigationEndpoint")?.jsonObject
                ?.get("watchEndpoint")?.jsonObject
                ?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: return null

        val flex = item["flexColumns"]?.jsonArray.orEmpty()
        val title = runText(flex.getOrNull(0)) ?: return null
        val meta = runsJoined(flex.getOrNull(1))
        val parts = meta.split("•").map { it.trim() }.filter { it.isNotEmpty() }
        val artist = cleanArtistLabel(meta)
        val duration = parts.lastOrNull()?.takeIf { it.matches(durationRegex) }.orEmpty()
        val album = parts
            .filterNot { p ->
                val low = p.lowercase(Locale.ROOT)
                low in noiseWords || p.matches(durationRegex) || p == artist ||
                    low.contains("просмотр") || low.contains("views")
            }
            .firstOrNull()
            .orEmpty()

        val thumbs = item["thumbnail"]?.jsonObject
            ?.get("musicThumbnailRenderer")?.jsonObject
            ?.get("thumbnail")?.jsonObject
            ?.get("thumbnails")?.jsonArray
        val art = thumbs?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull.orEmpty()

        val artistBrowseId = extractArtistBrowseId(flex.getOrNull(1))
        return Track(
            videoId = videoId,
            title = title,
            artist = artist,
            album = album,
            durationText = duration,
            artworkUrl = art,
            artistBrowseId = artistBrowseId,
        )
    }

    private fun parseTwoRowItem(elem: JsonElement): Track? {
        val item = (elem as? JsonObject)?.get("musicTwoRowItemRenderer")?.jsonObject ?: return null
        val videoId = item["navigationEndpoint"]?.jsonObject
            ?.get("watchEndpoint")?.jsonObject
            ?.get("videoId")?.jsonPrimitive?.contentOrNull
            ?: return null
        val title = item["title"]?.jsonObject?.get("runs")?.jsonArray
            ?.firstOrNull()?.jsonObject?.get("text")?.jsonPrimitive?.contentOrNull
            ?: return null
        val subtitleRuns = item["subtitle"].asObj()?.get("runs").asArr()
        val rawArtist = subtitleRuns
            ?.joinToString("") { it.asObj()?.get("text").asStr().orEmpty() }
            ?.trim()
            .orEmpty()
        val artist = cleanArtistLabel(rawArtist)
        val artistBrowseId = subtitleRuns
            ?.mapNotNull { run ->
                (run as? JsonObject)
                    ?.get("navigationEndpoint")?.jsonObject
                    ?.get("browseEndpoint")?.jsonObject
                    ?.get("browseId")?.jsonPrimitive?.contentOrNull
                    ?.takeIf { it.startsWith("UC") }
            }
            ?.firstOrNull()
            .orEmpty()
        val art = item["thumbnailRenderer"]?.jsonObject
            ?.get("musicThumbnailRenderer")?.jsonObject
            ?.get("thumbnail")?.jsonObject
            ?.get("thumbnails")?.jsonArray
            ?.lastOrNull()?.jsonObject?.get("url")?.jsonPrimitive?.contentOrNull
            .orEmpty()
        return Track(
            videoId = videoId,
            title = title,
            artist = artist,
            artworkUrl = art,
            artistBrowseId = artistBrowseId,
        )
    }

    suspend fun fetchLyrics(
        videoId: String,
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): List<LyricLine> = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext emptyList()
        val nextBody = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("videoId", videoId)
        }
        val nextRoot = postJson(
            endpoint = "next",
            body = nextBody,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext emptyList()

        val lyricsBrowseId = findLyricsBrowseId(nextRoot) ?: return@withContext emptyList()
        val browseBody = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("browseId", lyricsBrowseId)
        }
        val browseRoot = postJson(
            endpoint = "browse",
            body = browseBody,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext emptyList()

        val descShelf = findObjectByKey(browseRoot, "musicDescriptionShelfRenderer") ?: return@withContext emptyList()
        val descRuns = descShelf["description"].asObj()?.get("runs").asArr()
        val rawText = descRuns?.joinToString("") {
            it.asObj()?.get("text").asStr().orEmpty()
        }?.trim().orEmpty()
        if (rawText.isBlank()) return@withContext emptyList()
        rawText.lines().filter { it.isNotBlank() }.map { LyricLine(0L, it.trim()) }
    }

    private fun findLyricsBrowseId(node: JsonElement): String? {
        when (node) {
            is JsonObject -> {
                val bid = node["browseId"]?.jsonPrimitive?.contentOrNull
                if (bid != null && bid.startsWith("MPLYt_")) return bid
                for (v in node.values) {
                    findLyricsBrowseId(v)?.let { return it }
                }
            }
            is JsonArray -> {
                for (v in node) {
                    findLyricsBrowseId(v)?.let { return it }
                }
            }
            else -> Unit
        }
        return null
    }

    suspend fun fetchTrackArtistBrowseId(
        videoId: String,
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): String? = withContext(Dispatchers.IO) {
        if (videoId.isBlank()) return@withContext null
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("videoId", videoId)
        }
        val root = postJson(
            endpoint = "player",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext null
        root["videoDetails"]?.jsonObject
            ?.get("channelId")?.jsonPrimitive?.contentOrNull
            ?.takeIf { it.startsWith("UC") }
    }

    private fun extractArtistBrowseId(flexColumn: JsonElement?): String {
        val runs = flexColumn?.jsonObject
            ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
            ?.get("text")?.jsonObject
            ?.get("runs")?.jsonArray
            ?: return ""
        return runs.mapNotNull { run ->
            (run as? JsonObject)
                ?.get("navigationEndpoint")?.jsonObject
                ?.get("browseEndpoint")?.jsonObject
                ?.get("browseId")?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.startsWith("UC") }
        }.firstOrNull().orEmpty()
    }

    /**
     * Fetches related/discovery tracks from YouTube Music's Automix radio endpoint (`next`).
     */
    suspend fun fetchMixRecommendations(
        seedVideoId: String,
        cookie: String? = null,
        hl: String = "ru",
        gl: String = "RU",
    ): List<Track> = withContext(Dispatchers.IO) {
        if (seedVideoId.isBlank()) return@withContext emptyList()
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("videoId", seedVideoId)
            put("playlistId", "RDAMVM$seedVideoId")
            put("isAudioOnly", true)
            put("enablePersistentPlaylistPanel", true)
            put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        }
        val root = postJson(
            endpoint = "next",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext emptyList()
        val panels = mutableListOf<JsonObject>()
        fun walk(el: JsonElement) {
            when (el) {
                is JsonObject -> {
                    val p = el["playlistPanelVideoRenderer"] as? JsonObject
                    if (p != null) panels.add(p)
                    el.values.forEach { walk(it) }
                }
                is JsonArray -> el.forEach { walk(it) }
                else -> {}
            }
        }
        walk(root)
        panels.mapNotNull { panel ->
            val vid = panel["videoId"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            if (vid == seedVideoId) return@mapNotNull null
            val title = plainRunsText(panel["title"])
            if (title.isBlank()) return@mapNotNull null
            val byline = panel["shortBylineText"] as? JsonObject
            val artist = cleanArtistLabel(plainRunsText(byline).ifBlank { "YouTube Music" })
            val artistBrowseId = (byline?.get("runs") as? JsonArray)
                ?.mapNotNull { run ->
                    (run as? JsonObject)
                        ?.get("navigationEndpoint")?.jsonObject
                        ?.get("browseEndpoint")?.jsonObject
                        ?.get("browseId")?.jsonPrimitive?.contentOrNull
                        ?.takeIf { it.startsWith("UC") }
                }?.firstOrNull().orEmpty()
            val thumbs = panel["thumbnail"].asObj()?.get("thumbnails").asArr()
            val art = thumbs?.lastOrNull().asObj()?.get("url").asStr().orEmpty()
            val durationText = plainRunsText(panel["lengthText"])
            Track(
                videoId = vid,
                title = title,
                artist = artist,
                artistBrowseId = artistBrowseId,
                artworkUrl = art,
                durationText = durationText,
            )
        }.distinctBy { it.videoId }
    }

    /**
     * Multi-seed βeta Music Mix engine (v1.1.0):
     * Queries several distinct seed radios in parallel, round-robin interleaves them,
     * deduplicates tracks, enforces artist cooldown (no repeat within 3 songs), and caps
     * each artist so one single-song radio never dominates the queue.
     */
    suspend fun fetchMultiSeedMix(
        seedVideoIds: List<String>,
        excludeIds: Set<String> = emptySet(),
        cookie: String? = null,
        hl: String = "ru",
        gl: String = "RU",
    ): List<Track> = withContext(Dispatchers.IO) {
        val uniqueSeeds = seedVideoIds.filter { it.isNotBlank() }.distinct().take(4)
        if (uniqueSeeds.isEmpty()) return@withContext emptyList()
        val buckets = coroutineScope {
            uniqueSeeds.map { seed ->
                async {
                    try {
                        fetchMixRecommendations(seed, cookie = cookie, hl = hl, gl = gl)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }.awaitAll()
        }.filter { it.isNotEmpty() }
        if (buckets.isEmpty()) return@withContext emptyList()

        val derivativeRegex = Regex(
            """\b(sped\s*up|speed\s*up|slowed|reverb|nightcore|8d|bass\s*boost(?:ed)?|tik\s*tok|remix|rmx|mash\s*up|bootleg|pitch(?:ed)?|hardstyle|karaoke|instrumental|flip|rework|vip\s*mix|club\s*mix|extended\s*mix|radio\s*edit)\b|(?:ремикс|спид\s*ап|замедл|мэшап|бутлег|караоке|инструментал|эдит)""",
            RegexOption.IGNORE_CASE,
        )
        fun baseTitle(title: String): String = title
            .lowercase(Locale.ROOT)
            .replace(Regex("""\(.*?\)|\[.*?\]|\{.*?\}"""), " ")
            .replace(Regex("""\b(feat\.?|ft\.?|prod\.?|official|audio|video|lyrics?)\b.*"""), " ")
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
        fun durSec(dur: String): Int {
            val parts = dur.trim().split(":").map { it.toIntOrNull() ?: return 0 }
            return when (parts.size) {
                2 -> parts[0] * 60 + parts[1]
                3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
                else -> 0
            }
        }

        val seen = excludeIds.toMutableSet()
        val seenTitles = mutableSetOf<String>()
        val maxLen = buckets.maxOf { it.size }
        val flat = mutableListOf<Track>()
        for (i in 0 until maxLen) {
            for (bucket in buckets) {
                if (i >= bucket.size) continue
                val tr = bucket[i]
                if (tr.videoId in seen) continue
                val sec = durSec(tr.durationText)
                if (sec in 1..54) continue
                val base = baseTitle(tr.title)
                if (base.isNotEmpty() && base in seenTitles) continue
                seen.add(tr.videoId)
                if (base.isNotEmpty()) seenTitles.add(base)
                flat.add(tr)
            }
        }

        val ordered = flat.sortedBy { if (derivativeRegex.containsMatchIn(it.title)) 1 else 0 }
        val remaining = ordered.toMutableList()
        val merged = mutableListOf<Track>()
        val artistCounts = mutableMapOf<String, Int>()
        val lastArtists = ArrayDeque<String>()
        var derivativeCount = 0
        val maxDerivatives = 1
        val maxPerArtist = 2

        while (remaining.isNotEmpty()) {
            var pickIdx = remaining.indexOfFirst { tr ->
                val isDer = derivativeRegex.containsMatchIn(tr.title)
                if (isDer && (derivativeCount >= maxDerivatives || merged.size < 3)) return@indexOfFirst false
                val a = tr.artist.trim().lowercase(Locale.ROOT)
                if (a.isEmpty()) return@indexOfFirst true
                if ((artistCounts[a] ?: 0) >= maxPerArtist) return@indexOfFirst false
                a !in lastArtists
            }
            if (pickIdx == -1) {
                pickIdx = remaining.indexOfFirst { tr ->
                    if (derivativeRegex.containsMatchIn(tr.title) && derivativeCount >= maxDerivatives) return@indexOfFirst false
                    val a = tr.artist.trim().lowercase(Locale.ROOT)
                    a.isEmpty() || (artistCounts[a] ?: 0) < maxPerArtist
                }
            }
            if (pickIdx == -1) break
            val picked = remaining.removeAt(pickIdx)
            if (derivativeRegex.containsMatchIn(picked.title)) derivativeCount += 1
            merged.add(picked)
            val a = picked.artist.trim().lowercase(Locale.ROOT)
            if (a.isNotEmpty()) {
                artistCounts[a] = (artistCounts[a] ?: 0) + 1
                lastArtists.addLast(a)
                if (lastArtists.size > 3) lastArtists.removeFirst()
            }
        }
        merged
    }

    private fun plainRunsText(node: JsonElement?): String {
        val obj = node as? JsonObject ?: return ""
        val runs = obj["runs"] as? JsonArray
        if (runs != null) {
            return runs.joinToString("") {
                (it as? JsonObject)?.get("text")?.jsonPrimitive?.contentOrNull.orEmpty()
            }.trim()
        }
        return (obj["simpleText"]?.jsonPrimitive?.contentOrNull).orEmpty().trim()
    }

    private fun runText(flexColumn: JsonElement?): String? =
        flexColumn.asObj()
            ?.get("musicResponsiveListItemFlexColumnRenderer").asObj()
            ?.get("text").asObj()
            ?.get("runs").asArr()
            ?.firstOrNull().asObj()
            ?.get("text").asStr()

    private fun runsJoined(flexColumn: JsonElement?): String =
        flexColumn.asObj()
            ?.get("musicResponsiveListItemFlexColumnRenderer").asObj()
            ?.get("text").asObj()
            ?.get("runs").asArr()
            ?.joinToString("") { it.asObj()?.get("text").asStr().orEmpty() }
            ?.trim()
            .orEmpty()
}
