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

data class ResolvedStream(
    val url: String,
    val userAgent: String,
    val clientName: String,
    val mimeType: String = "",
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
            ?: extractCookieValue(cookie, "__Secure-1PAPISID")
            ?: return null
        val ts = System.currentTimeMillis() / 1000L
        val raw = "$ts $sapisid $ORIGIN"
        val digest = MessageDigest.getInstance("SHA-1").digest(raw.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(Locale.ROOT, it) }
        return "SAPISIDHASH ${ts}_$hex"
    }

    internal fun accountCacheKey(cookie: String?): String {
        if (cookie.isNullOrBlank()) return "anon"
        val digest = MessageDigest.getInstance("SHA-256").digest(cookie.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(Locale.ROOT, it) }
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
        return runCatching { json.parseToJsonElement(text).asObj() }.getOrNull()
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
            put("params", "EgWKAQIIAWoKEAMQBBAJEAoQBQ==")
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

    suspend fun fetchSearchSuggestions(
        query: String,
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): List<String> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("input", query.trim())
        }
        val root = postJson(
            endpoint = "music/get_search_suggestions",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext emptyList()
        val out = mutableListOf<String>()
        collectSuggestions(root, out)
        out.distinct().take(8)
    }

    private fun collectSuggestions(node: JsonElement, out: MutableList<String>) {
        when (node) {
            is JsonObject -> {
                val sugg = node["searchSuggestionRenderer"].asObj()
                if (sugg != null) {
                    val text = sugg["navigationEndpoint"].asObj()
                        ?.get("searchEndpoint").asObj()
                        ?.get("query").asStr()
                        ?: plainRunsText(sugg["suggestion"])
                    if (text.isNotBlank()) out.add(text)
                    return
                }
                node.values.forEach { collectSuggestions(it, out) }
            }
            is JsonArray -> node.forEach { collectSuggestions(it, out) }
            else -> Unit
        }
    }

    suspend fun searchFiltered(
        query: String,
        filter: String,
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): SearchResults = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext SearchResults()
        if (filter == "all") return@withContext searchAll(query, hl = hl, gl = gl, cookie = cookie)
        val params = when (filter) {
            "songs" -> "EgWKAQIIAWoKEAMQBBAJEAoQBQ=="
            "artists" -> "EgWKAQIgAWoKEAMQBBAJEAoQBQ=="
            "albums" -> "EgWKAQIYAWoKEAMQBBAJEAoQBQ=="
            "playlists" -> "EgWKAQIoAWoKEAMQBBAJEAoQBQ=="
            else -> null
        }
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("query", query.trim())
            if (params != null) put("params", params)
        }
        val root = postJson(
            endpoint = "search",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext SearchResults()

        val artists = mutableListOf<ArtistResult>()
        val tracks = mutableListOf<Track>()
        val albums = mutableListOf<AlbumSearchResult>()
        val playlists = mutableListOf<RemotePlaylist>()
        when (filter) {
            "songs" -> collectResponsiveItems(root, tracks)
            "artists" -> collectSearchResults(root, artists, mutableListOf())
            "albums" -> collectBrowseCards(root, albums, null)
            "playlists" -> collectBrowseCards(root, null, playlists)
            else -> collectSearchResults(root, artists, tracks)
        }
        SearchResults(
            artists = artists.distinctBy { it.browseId }.take(20),
            tracks = tracks.distinctBy { it.videoId }.take(40),
            albums = albums.distinctBy { it.browseId }.take(20),
            playlists = playlists.distinctBy { it.playlistId }.take(20),
        )
    }

    private fun collectBrowseCards(
        node: JsonElement,
        albums: MutableList<AlbumSearchResult>?,
        playlists: MutableList<RemotePlaylist>?,
    ) {
        when (node) {
            is JsonObject -> {
                val item = node["musicResponsiveListItemRenderer"].asObj()
                if (item != null) {
                    val browseId = item["navigationEndpoint"].asObj()
                        ?.get("browseEndpoint").asObj()
                        ?.get("browseId").asStr()
                        .orEmpty()
                    val flex = item["flexColumns"].asArr().orEmpty()
                    val title = runText(flex.getOrNull(0)).orEmpty()
                    val subtitle = runsJoined(flex.getOrNull(1))
                    val art = item["thumbnail"].asObj()
                        ?.get("musicThumbnailRenderer").asObj()
                        ?.get("thumbnail").asObj()
                        ?.get("thumbnails").asArr()
                        ?.lastOrNull().asObj()?.get("url").asStr()
                        .orEmpty()
                    if (title.isNotBlank() && browseId.isNotBlank()) {
                        if (albums != null && (browseId.startsWith("MPREb_") || browseId.startsWith("OLAK"))) {
                            albums.add(AlbumSearchResult(browseId, title, subtitle, art))
                        }
                        if (playlists != null && (browseId.startsWith("VL") || browseId.startsWith("PL") || browseId.startsWith("RDCLAK"))) {
                            val pid = browseId.removePrefix("VL")
                            playlists.add(RemotePlaylist(pid, title, subtitle, art))
                        }
                    }
                    return
                }
                node.values.forEach { collectBrowseCards(it, albums, playlists) }
            }
            is JsonArray -> node.forEach { collectBrowseCards(it, albums, playlists) }
            else -> Unit
        }
    }

    suspend fun setLikeStatus(
        videoId: String,
        status: String,
        cookie: String,
        hl: String = "ru",
        gl: String = "RU",
    ): Boolean = withContext(Dispatchers.IO) {
        if (videoId.isBlank() || cookie.isBlank()) return@withContext false
        val endpoint = when (status) {
            "like" -> "like/like"
            "dislike" -> "like/dislike"
            else -> "like/removelike"
        }
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = true))
            putJsonObject("target") {
                put("videoId", videoId)
            }
        }
        postJson(endpoint = endpoint, body = body, userAgent = WEB_UA, cookie = cookie) != null
    }

    suspend fun fetchUserPlaylists(
        cookie: String,
        hl: String = "ru",
        gl: String = "RU",
    ): List<RemotePlaylist> = withContext(Dispatchers.IO) {
        if (cookie.isBlank()) return@withContext emptyList()
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = true))
            put("browseId", "FEmusic_liked_playlists")
        }
        val root = postJson(
            endpoint = "browse",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext emptyList()
        val out = mutableListOf<RemotePlaylist>()
        collectUserPlaylists(root, out)
        out.distinctBy { it.playlistId }
    }

    private fun collectUserPlaylists(node: JsonElement, out: MutableList<RemotePlaylist>) {
        when (node) {
            is JsonObject -> {
                val twoRow = node["musicTwoRowItemRenderer"].asObj()
                if (twoRow != null) {
                    val browseId = twoRow["navigationEndpoint"].asObj()
                        ?.get("browseEndpoint").asObj()
                        ?.get("browseId").asStr()
                        .orEmpty()
                    val title = plainRunsText(twoRow["title"])
                    val subtitle = plainRunsText(twoRow["subtitle"])
                    val art = twoRow["thumbnailRenderer"].asObj()
                        ?.get("musicThumbnailRenderer").asObj()
                        ?.get("thumbnail").asObj()
                        ?.get("thumbnails").asArr()
                        ?.lastOrNull().asObj()?.get("url").asStr()
                        .orEmpty()
                    if (browseId.startsWith("VL") && title.isNotBlank() && browseId != "VLLM") {
                        out.add(RemotePlaylist(browseId.removePrefix("VL"), title, subtitle, art))
                    }
                    return
                }
                node.values.forEach { collectUserPlaylists(it, out) }
            }
            is JsonArray -> node.forEach { collectUserPlaylists(it, out) }
            else -> Unit
        }
    }

    suspend fun fetchPlaylistPage(
        playlistId: String,
        fallbackTitle: String = "",
        fallbackSubtitle: String = "",
        fallbackArtwork: String = "",
        hl: String = "ru",
        gl: String = "RU",
        cookie: String? = null,
    ): AlbumPage? = withContext(Dispatchers.IO) {
        val cleanId = playlistId.removePrefix("VL").trim()
        if (cleanId.isBlank()) return@withContext null
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = !cookie.isNullOrBlank()))
            put("browseId", "VL$cleanId")
        }
        val root = postJson(
            endpoint = "browse",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext null
        val tracks = mutableListOf<Track>()
        collectResponsiveItems(root, tracks)
        AlbumPage(
            browseId = "VL$cleanId",
            title = fallbackTitle.ifBlank { cleanId },
            subtitle = fallbackSubtitle,
            artworkUrl = fallbackArtwork.ifBlank { tracks.firstOrNull()?.artworkUrl.orEmpty() },
            tracks = tracks.distinctBy { it.videoId },
        )
    }

    suspend fun createPlaylist(
        title: String,
        cookie: String,
        hl: String = "ru",
        gl: String = "RU",
    ): String? = withContext(Dispatchers.IO) {
        val clean = title.trim()
        if (clean.isBlank() || cookie.isBlank()) return@withContext null
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = true))
            put("title", clean)
            put("privacyStatus", "PRIVATE")
        }
        val root = postJson(
            endpoint = "playlist/create",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) ?: return@withContext null
        root["playlistId"].asStr()
    }

    suspend fun deletePlaylist(
        playlistId: String,
        cookie: String,
        hl: String = "ru",
        gl: String = "RU",
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanId = playlistId.removePrefix("VL").trim()
        if (cleanId.isBlank() || cookie.isBlank()) return@withContext false
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = true))
            put("playlistId", cleanId)
        }
        postJson(
            endpoint = "playlist/delete",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) != null
    }

    suspend fun addTrackToPlaylist(
        playlistId: String,
        videoId: String,
        cookie: String,
        hl: String = "ru",
        gl: String = "RU",
    ): Boolean = withContext(Dispatchers.IO) {
        val cleanId = playlistId.removePrefix("VL").trim()
        if (cleanId.isBlank() || videoId.isBlank() || cookie.isBlank()) return@withContext false
        val body = buildJsonObject {
            put("context", webContext(hl, gl, signedIn = true))
            put("playlistId", cleanId)
            put("actions", JsonArray(listOf(
                buildJsonObject {
                    put("action", "ACTION_ADD_VIDEO")
                    put("addedVideoId", videoId)
                },
            )))
        }
        postJson(
            endpoint = "browse/edit_playlist",
            body = body,
            userAgent = WEB_UA,
            cookie = cookie,
        ) != null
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
        val name = header["accountName"].asObj()
            ?.get("runs").asArr()?.firstOrNull().asObj()
            ?.get("text").asStr()
            ?: header["accountName"].asObj()?.get("simpleText").asStr()
            ?: ""
        var email = header["email"].asObj()
            ?.get("runs").asArr()?.firstOrNull().asObj()
            ?.get("text").asStr()
            ?: header["email"].asObj()?.get("simpleText").asStr()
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
            email = header["channelHandle"].asObj()
                ?.get("runs").asArr()?.firstOrNull().asObj()
                ?.get("text").asStr()
                ?: header["channelHandle"].asObj()?.get("simpleText").asStr()
                ?: ""
        }
        val avatar = header["accountPhoto"].asObj()
            ?.get("thumbnails").asArr()
            ?.lastOrNull().asObj()?.get("url").asStr()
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
        val cacheKey = "$browseId|$hl|$gl|${accountCacheKey(cookie)}"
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

        val headerObj = root["header"].asObj()
        val immersive = headerObj?.get("musicImmersiveHeaderRenderer").asObj()
        val visual = headerObj?.get("musicVisualHeaderRenderer").asObj()
        val basic = headerObj?.get("musicHeaderRenderer").asObj()
        val hdr = immersive ?: visual ?: basic

        val name = plainRunsText(hdr?.get("title")).ifBlank { fallbackName }
        val description = plainRunsText(hdr?.get("description"))
        val subtitle = plainRunsText(hdr?.get("monthlyListenerCount"))
            .ifBlank { plainRunsText(hdr?.get("subtitle")) }
            .ifBlank { fallbackSubtitle }
        val artwork = hdr?.get("thumbnail").asObj()
            ?.get("musicThumbnailRenderer").asObj()
            ?.get("thumbnail").asObj()
            ?.get("thumbnails").asArr()
            ?.lastOrNull().asObj()?.get("url").asStr()
            ?: hdr?.get("foregroundThumbnail").asObj()
                ?.get("musicThumbnailRenderer").asObj()
                ?.get("thumbnail").asObj()
                ?.get("thumbnails").asArr()
                ?.lastOrNull().asObj()?.get("url").asStr()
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
        val cacheKey = "$browseId|$hl|$gl|${accountCacheKey(cookie)}"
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
        val artwork = respHeader?.get("thumbnail").asObj()
            ?.get("musicThumbnailRenderer").asObj()
            ?.get("thumbnail").asObj()
            ?.get("thumbnails").asArr()
            ?.lastOrNull().asObj()?.get("url").asStr()
            ?: respHeader?.get("thumbnail").asObj()
                ?.get("croppedSquareThumbnailRenderer").asObj()
                ?.get("thumbnail").asObj()
                ?.get("thumbnails").asArr()
                ?.lastOrNull().asObj()?.get("url").asStr()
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
                val shelf = node["musicShelfRenderer"].asObj()
                if (shelf != null) {
                    shelf["contents"]?.let { collectResponsiveItems(it, out) }
                    return shelf["bottomEndpoint"].asObj()
                        ?.get("browseEndpoint").asObj()
                        ?.get("browseId").asStr()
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
                val shelf = node["musicCarouselShelfRenderer"].asObj()
                if (shelf != null) {
                    val title = shelf["header"].asObj()
                        ?.get("musicCarouselShelfBasicHeaderRenderer").asObj()
                        ?.get("title").asObj()
                        ?.get("runs").asArr()
                        ?.firstOrNull().asObj()
                        ?.get("text").asStr()
                        .orEmpty()
                    val items = mutableListOf<ArtistShelfItem>()
                    shelf["contents"].asArr()?.forEach { elem ->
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
        val item = elem.asObj()?.get("musicTwoRowItemRenderer").asObj() ?: return null
        val nav = item["navigationEndpoint"].asObj()
        val videoId = nav?.get("watchEndpoint").asObj()?.get("videoId").asStr()
        val browseId = nav?.get("browseEndpoint").asObj()?.get("browseId").asStr()
        val itemId = videoId?.takeIf { it.isNotBlank() } ?: browseId?.takeIf { it.isNotBlank() } ?: return null

        val title = item["title"].asObj()?.get("runs").asArr()
            ?.firstOrNull().asObj()?.get("text").asStr()
            ?: return null
        val subtitle = item["subtitle"].asObj()?.get("runs").asArr()
            ?.joinToString("") { it.asObj()?.get("text").asStr().orEmpty() }
            ?.trim()
            .orEmpty()
        val art = item["thumbnailRenderer"].asObj()
            ?.get("musicThumbnailRenderer").asObj()
            ?.get("thumbnail").asObj()
            ?.get("thumbnails").asArr()
            ?.lastOrNull().asObj()?.get("url").asStr()
            .orEmpty()
        val isArtist = browseId?.startsWith("UC") == true
        return ArtistShelfItem(
            id = itemId,
            title = title,
            subtitle = subtitle,
            artworkUrl = art,
            videoId = videoId,
            browseId = browseId,
            isArtist = isArtist,
        )
    }

    suspend fun resolveAudioStreamUrl(videoId: String, cookie: String? = null): String? =
        resolveAudioStreamCandidates(videoId, cookie = cookie).firstOrNull()?.url

    suspend fun resolveAudioStreamCandidates(
        videoId: String,
        cookie: String? = null,
    ): List<ResolvedStream> =
        withContext(Dispatchers.IO) {
            data class PlayerClient(
                val url: String,
                val clientName: String,
                val clientVersion: String,
                val userAgent: String,
                val useCookie: Boolean,
                val extraOs: String? = null,
                val extraOsVersion: String? = null,
                val deviceMake: String? = null,
                val deviceModel: String? = null,
                val androidSdkVersion: Int? = null,
            )

            val clients = listOf(
                PlayerClient(
                    url = "https://www.youtube.com/youtubei/v1/player",
                    clientName = "IOS",
                    clientVersion = "20.10.4",
                    userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                    useCookie = false,
                    extraOs = "iOS",
                    extraOsVersion = "18.3.2.22D82",
                    deviceMake = "Apple",
                    deviceModel = "iPhone16,2",
                ),
                PlayerClient(
                    url = "https://www.youtube.com/youtubei/v1/player",
                    clientName = "ANDROID_VR",
                    clientVersion = "1.62.27",
                    userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                    useCookie = false,
                    extraOs = "Android",
                    extraOsVersion = "12L",
                    deviceMake = "Oculus",
                    deviceModel = "Quest 3",
                    androidSdkVersion = 32,
                ),
                PlayerClient(
                    url = "$BASE/player",
                    clientName = "ANDROID_MUSIC",
                    clientVersion = ANDROID_MUSIC_VERSION,
                    userAgent = "com.google.android.apps.youtube.music/$ANDROID_MUSIC_VERSION (Linux; U; Android 14)",
                    useCookie = !cookie.isNullOrBlank(),
                    extraOs = "Android",
                    extraOsVersion = "14",
                    androidSdkVersion = 34,
                ),
            )

            val results = mutableListOf<ResolvedStream>()
            val seenUrls = mutableSetOf<String>()

            for (c in clients) {
                val t0 = android.os.SystemClock.elapsedRealtime()
                val body = buildJsonObject {
                    putJsonObject("context") {
                        putJsonObject("client") {
                            put("clientName", c.clientName)
                            put("clientVersion", c.clientVersion)
                            put("hl", "en")
                            put("gl", "US")
                            c.extraOs?.let { put("osName", it) }
                            c.extraOsVersion?.let { put("osVersion", it) }
                            c.deviceMake?.let { put("deviceMake", it) }
                            c.deviceModel?.let { put("deviceModel", it) }
                            c.androidSdkVersion?.let { put("androidSdkVersion", it) }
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
                    AppLog.i("ITUBE", "${c.clientName} vid=$videoId NULL ms=${android.os.SystemClock.elapsedRealtime() - t0}")
                    continue
                }

                val playability = root["playabilityStatus"].asObj()
                val status = playability?.get("status").asStr()
                val reason = playability?.get("reason").asStr()
                val streamingData = root["streamingData"].asObj()
                if (streamingData == null) {
                    AppLog.i("ITUBE", "${c.clientName} vid=$videoId status=$status reason=$reason ms=${android.os.SystemClock.elapsedRealtime() - t0}")
                    continue
                }
                val adaptive = streamingData["adaptiveFormats"].asArr().orEmpty()
                val formats = streamingData["formats"].asArr().orEmpty()

                val audioFormats = adaptive
                    .mapNotNull { it.asObj() }
                    .filter {
                        it["mimeType"].asStr()?.startsWith("audio/") == true &&
                            !it["url"].asStr().isNullOrBlank()
                    }

                fun bitrateOf(obj: JsonObject): Int =
                    obj["bitrate"].asStr()?.toIntOrNull()
                        ?: obj["averageBitrate"].asStr()?.toIntOrNull()
                        ?: 0

                val bestMp4 = audioFormats
                    .filter { it["mimeType"].asStr()?.startsWith("audio/mp4") == true }
                    .maxByOrNull(::bitrateOf)
                val bestAny = audioFormats.maxByOrNull(::bitrateOf)
                val fallbackMuxed = formats.mapNotNull { it.asObj() }
                    .firstOrNull { !it["url"].asStr().isNullOrBlank() }

                val picked = bestMp4 ?: bestAny ?: fallbackMuxed
                val foundUrl = picked?.get("url").asStr()
                val mimeType = picked?.get("mimeType").asStr().orEmpty()

                if (!foundUrl.isNullOrBlank() && foundUrl.startsWith("https://", ignoreCase = true)) {
                    if (seenUrls.add(foundUrl)) {
                        AppLog.i("ITUBE", "${c.clientName} vid=$videoId OK mime=$mimeType host=${runCatching { java.net.URI(foundUrl).host }.getOrNull()} ms=${android.os.SystemClock.elapsedRealtime() - t0}")
                        results.add(
                            ResolvedStream(
                                url = foundUrl,
                                userAgent = c.userAgent,
                                clientName = c.clientName,
                                mimeType = mimeType,
                            ),
                        )
                    }
                } else {
                    AppLog.i("ITUBE", "${c.clientName} vid=$videoId NO_URL status=$status reason=$reason ms=${android.os.SystemClock.elapsedRealtime() - t0}")
                }
            }
            results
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
        return runCatching { json.parseToJsonElement(text).asObj() }.getOrNull()
    }

    private fun collectChips(node: JsonElement, out: MutableList<String>) {
        when (node) {
            is JsonObject -> {
                val chip = node["chipCloudChipRenderer"].asObj()
                if (chip != null) {
                    val text = chip["text"].asObj()?.get("runs").asArr()
                        ?.firstOrNull().asObj()?.get("text").asStr()
                    if (!text.isNullOrBlank()) out.add(text)
                } else {
                    node.values.forEach { collectChips(it, out) }
                }
            }
            is JsonArray -> node.forEach { collectChips(it, out) }
            else -> Unit
        }
    }

    internal fun collectShelves(node: JsonElement, out: MutableList<HomeShelf>) {
        when (node) {
            is JsonObject -> {
                val shelf = node["musicCarouselShelfRenderer"].asObj()
                if (shelf != null) {
                    val title = shelf["header"].asObj()
                        ?.get("musicCarouselShelfBasicHeaderRenderer").asObj()
                        ?.get("title").asObj()
                        ?.get("runs").asArr()
                        ?.firstOrNull().asObj()
                        ?.get("text").asStr()
                        ?: ""
                    val items = mutableListOf<Track>()
                    shelf["contents"].asArr()?.forEach { elem ->
                        parseTwoRowItem(elem)?.let(items::add)
                        collectResponsiveItems(elem, items)
                    }
                    if (items.isNotEmpty()) {
                        out.add(HomeShelf(title, items.distinctBy { it.videoId }))
                    }
                } else {
                    node.values.forEach { collectShelves(it, out) }
                }
            }
            is JsonArray -> node.forEach { collectShelves(it, out) }
            else -> Unit
        }
    }

    internal fun collectSearchResults(
        node: JsonElement,
        artists: MutableList<ArtistResult>,
        tracks: MutableList<Track>,
    ) {
        when (node) {
            is JsonObject -> {
                val card = node["musicCardShelfRenderer"].asObj()
                if (card != null) {
                    val titleRuns = card["title"].asObj()?.get("runs").asArr()
                    val name = titleRuns?.firstOrNull().asObj()?.get("text").asStr()
                    val browseId = titleRuns?.firstOrNull().asObj()
                        ?.get("navigationEndpoint").asObj()
                        ?.get("browseEndpoint").asObj()
                        ?.get("browseId").asStr()
                    val subtitle = card["subtitle"].asObj()?.get("runs").asArr()
                        ?.joinToString("") { it.asObj()?.get("text").asStr().orEmpty() }
                        ?.trim()
                        .orEmpty()
                    val art = card["thumbnail"].asObj()
                        ?.get("musicThumbnailRenderer").asObj()
                        ?.get("thumbnail").asObj()
                        ?.get("thumbnails").asArr()
                        ?.lastOrNull().asObj()?.get("url").asStr()
                        .orEmpty()
                    if (!name.isNullOrBlank() && browseId?.startsWith("UC") == true) {
                        artists.add(ArtistResult(browseId, name, subtitle, art))
                    }
                    card["contents"]?.let { collectSearchResults(it, artists, tracks) }
                    return
                }

                val item = node["musicResponsiveListItemRenderer"].asObj()
                if (item != null) {
                    val navBrowse = item["navigationEndpoint"].asObj()
                        ?.get("browseEndpoint").asObj()
                        ?.get("browseId").asStr()
                    if (navBrowse?.startsWith("UC") == true) {
                        val flex = item["flexColumns"].asArr().orEmpty()
                        val name = runText(flex.getOrNull(0))
                        val subtitle = runsJoined(flex.getOrNull(1))
                        val art = item["thumbnail"].asObj()
                            ?.get("musicThumbnailRenderer").asObj()
                            ?.get("thumbnail").asObj()
                            ?.get("thumbnails").asArr()
                            ?.lastOrNull().asObj()?.get("url").asStr()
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
                val item = node["musicResponsiveListItemRenderer"].asObj()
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
        val videoId = item["playlistItemData"].asObj()
            ?.get("videoId").asStr()
            ?: item["overlay"].asObj()
                ?.get("musicItemThumbnailOverlayRenderer").asObj()
                ?.get("content").asObj()
                ?.get("musicPlayButtonRenderer").asObj()
                ?.get("playNavigationEndpoint").asObj()
                ?.get("watchEndpoint").asObj()
                ?.get("videoId").asStr()
            ?: return null

        val flex = item["flexColumns"].asArr().orEmpty()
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

        val thumbs = item["thumbnail"].asObj()
            ?.get("musicThumbnailRenderer").asObj()
            ?.get("thumbnail").asObj()
            ?.get("thumbnails").asArr()
        val art = thumbs?.lastOrNull().asObj()?.get("url").asStr().orEmpty()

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
        val item = elem.asObj()?.get("musicTwoRowItemRenderer").asObj() ?: return null
        val videoId = item["navigationEndpoint"].asObj()
            ?.get("watchEndpoint").asObj()
            ?.get("videoId").asStr()
            ?: return null
        val title = item["title"].asObj()?.get("runs").asArr()
            ?.firstOrNull().asObj()?.get("text").asStr()
            ?: return null
        val subtitleRuns = item["subtitle"].asObj()?.get("runs").asArr()
        val rawArtist = subtitleRuns
            ?.joinToString("") { it.asObj()?.get("text").asStr().orEmpty() }
            ?.trim()
            .orEmpty()
        val artist = cleanArtistLabel(rawArtist)
        val artistBrowseId = subtitleRuns
            ?.mapNotNull { run ->
                run.asObj()
                    ?.get("navigationEndpoint").asObj()
                    ?.get("browseEndpoint").asObj()
                    ?.get("browseId").asStr()
                    ?.takeIf { it.startsWith("UC") }
            }
            ?.firstOrNull()
            .orEmpty()
        val art = item["thumbnailRenderer"].asObj()
            ?.get("musicThumbnailRenderer").asObj()
            ?.get("thumbnail").asObj()
            ?.get("thumbnails").asArr()
            ?.lastOrNull().asObj()?.get("url").asStr()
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
                val bid = node["browseId"].asStr()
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
        root["videoDetails"].asObj()
            ?.get("channelId").asStr()
            ?.takeIf { it.startsWith("UC") }
    }

    private fun extractArtistBrowseId(flexColumn: JsonElement?): String {
        val runs = flexColumn.asObj()
            ?.get("musicResponsiveListItemFlexColumnRenderer").asObj()
            ?.get("text").asObj()
            ?.get("runs").asArr()
            ?: return ""
        return runs.mapNotNull { run ->
            run.asObj()
                ?.get("navigationEndpoint").asObj()
                ?.get("browseEndpoint").asObj()
                ?.get("browseId").asStr()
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
            val vid = panel["videoId"].asStr()?.takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            if (vid == seedVideoId) return@mapNotNull null
            val title = plainRunsText(panel["title"])
            if (title.isBlank()) return@mapNotNull null
            val byline = panel["shortBylineText"].asObj()
            val artist = cleanArtistLabel(plainRunsText(byline).ifBlank { "YouTube Music" })
            val artistBrowseId = byline?.get("runs").asArr()
                ?.mapNotNull { run ->
                    run.asObj()
                        ?.get("navigationEndpoint").asObj()
                        ?.get("browseEndpoint").asObj()
                        ?.get("browseId").asStr()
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
        val obj = node.asObj() ?: return ""
        val runs = obj["runs"].asArr()
        if (runs != null) {
            return runs.joinToString("") {
                it.asObj()?.get("text").asStr().orEmpty()
            }.trim()
        }
        return obj["simpleText"].asStr().orEmpty().trim()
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
