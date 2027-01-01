package com.mmsalww.dev.betamusic.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.net.URI

object UncutClient {
    private const val INDEX_URL = "https://raw.githubusercontent.com/valdr1210/beta-bd/refs/heads/main/index.json"
    private const val BETA_BD_URL = "https://raw.githubusercontent.com/valdr1210/beta-bd/refs/heads/main/BetaBD.json"
    private const val MAX_REMOTE_BYTES = 8 * 1024 * 1024
    private const val REMOTE_RETRY_COOLDOWN_MS = 10 * 60 * 1000L
    private val ALLOWED_HOSTS = setOf("raw.githubusercontent.com")

    private val json = Json { ignoreUnknownKeys = true }
    private val featParenRegex = Regex("""\s*[\(\[]\s*(?:feat\.?|ft\.?)[^)\]]*[\)\]]""", RegexOption.IGNORE_CASE)
    private val featTailRegex = Regex("""\s+(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE)
    private val nonWordRegex = Regex("""[^\p{L}\p{N}\s]+""")
    private val multiSpaceRegex = Regex("""\s+""")
    private val firstArtistSplitRegex = Regex(""",|&|\s+и\s+|\s+x\s+|\bfeat\b|\bft\b""", RegexOption.IGNORE_CASE)
    private val collabConnectorRegex = Regex("""(?:^|\s)(?:и|and|with|x|feat|ft)(?=\s|$)""", RegexOption.IGNORE_CASE)

    data class RemovedEntry(
        val videoId: String,
        val title: String,
        val artist: String,
        val album: String,
        val trackNum: Int,
        val year: String,
        val durationSec: Int,
        val artworkUrl: String,
        val audioUrl: String,
    ) {
        fun toTrack(): Track = Track(
            videoId = videoId,
            title = title,
            artist = artist,
            album = album,
            durationText = if (durationSec > 0) "%d:%02d".format(java.util.Locale.ROOT, durationSec / 60, durationSec % 60) else "",
            artworkUrl = artworkUrl,
        )
    }

    data class RemovedAlbum(
        val browseId: String,
        val title: String,
        val artist: String,
        val year: String,
        val artworkUrl: String,
        val tracks: List<RemovedEntry>,
    )

    data class RemovedArtist(
        val browseId: String,
        val name: String,
        val artworkUrl: String,
        val tracks: List<RemovedEntry>,
        val albums: List<RemovedAlbum>,
    )

    private class Lookup(
        val exact: Map<String, String>,
        val sorted: Map<String, String>,
        val byTitle: Map<String, List<Pair<String, String>>>,
        val removedById: Map<String, RemovedEntry>,
        val removedTracks: List<RemovedEntry>,
        val removedAlbums: List<RemovedAlbum>,
        val removedAlbumsById: Map<String, RemovedAlbum>,
        val removedArtistsById: Map<String, RemovedArtist>,
    )

    fun isRemovedTrackId(videoId: String): Boolean = videoId.startsWith("removed:")
    fun isRemovedBrowseId(browseId: String): Boolean =
        browseId.startsWith("removed-album:") || browseId.startsWith("removed-artist:")

    @Volatile
    private var lookup: Lookup? = null
    @Volatile
    private var remoteLoaded: Boolean = false
    @Volatile
    private var lastRemoteAttemptMs: Long = 0L
    private val loadLock = Any()
    private val _indexVersion = MutableStateFlow(0)
    val indexVersion: StateFlow<Int> = _indexVersion.asStateFlow()

    private val noRedirectClient by lazy {
        HttpClient.client.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    internal fun isAllowedAudioUrl(value: String): Boolean {
        return runCatching {
            val uri = URI(value)
            uri.scheme.equals("https", ignoreCase = true) &&
                uri.userInfo == null &&
                uri.host?.lowercase(java.util.Locale.ROOT) in ALLOWED_HOSTS
        }.getOrDefault(false)
    }

    private fun normalizeText(value: String): String {
        return value
            .lowercase(java.util.Locale.ROOT)
            .trim()
            .replace(featParenRegex, "")
            .replace(featTailRegex, "")
            .replace(nonWordRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    private fun normalizeArtistCollab(value: String): String {
        return normalizeText(value)
            .replace(collabConnectorRegex, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    private fun makeSortedArtistKey(artist: String, title: String): String {
        val t = normalizeText(title)
        val tokens = normalizeArtistCollab(artist).split(' ').filter { it.isNotEmpty() }.sorted()
        return if (tokens.isNotEmpty() && t.isNotEmpty()) "${tokens.joinToString(" ")}|$t" else ""
    }

    private fun makeKey(artist: String, title: String): String {
        return "${normalizeText(artist)}|${normalizeText(title)}"
    }

    private fun fetchRemoteJson(urlStr: String, redirectsLeft: Int = 2): String? {
        if (!isAllowedAudioUrl(urlStr)) return null
        return runCatching {
            val req = Request.Builder()
                .url(urlStr)
                .get()
                .build()
            noRedirectClient.newCall(req).execute().use { res ->
                if (res.code in 301..308 && redirectsLeft > 0) {
                    val loc = res.header("Location") ?: return@use null
                    val resolved = URI(urlStr).resolve(loc).toString()
                    return@use if (isAllowedAudioUrl(resolved)) {
                        fetchRemoteJson(resolved, redirectsLeft - 1)
                    } else {
                        null
                    }
                }
                if (!res.isSuccessful) return@use null
                val body = res.body ?: return@use null
                val len = body.contentLength()
                if (len > MAX_REMOTE_BYTES) return@use null
                body.byteStream().use { input ->
                    val buf = ByteArray(8192)
                    val out = ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_REMOTE_BYTES) return@use null
                        out.write(buf, 0, n)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            }
        }.getOrNull()
    }

    private val slugCleanRegex = Regex("""[^a-z0-9а-яё_-]+""", RegexOption.IGNORE_CASE)
    private val albumShelfTitleRegex = Regex("""^(альбомы|albums|релизы|releases|синглы|singles)""", RegexOption.IGNORE_CASE)
    private val yearRegex = Regex("""\b(19|20)\d{2}\b""")

    private fun parseYearNum(value: String): Int =
        yearRegex.find(value)?.value?.toIntOrNull() ?: 0

    private fun isDirectTitleMatch(query: String, artist: String, title: String): Boolean {
        val qTokens = normalizeText(query).split(' ').filter { it.isNotEmpty() }
        if (qTokens.isEmpty()) return false
        val aSet = normalizeArtistCollab(artist).split(' ').filter { it.isNotEmpty() }.toSet()
        val nonArtist = qTokens.filter { it !in aSet }
        if (nonArtist.isEmpty()) return false
        val titleNorm = normalizeText(title)
        return titleNorm.isNotEmpty() && nonArtist.all { it in titleNorm }
    }

    fun <T> mergeRestoredSearchItems(
        query: String,
        remote: List<T>,
        restored: List<T>,
        getKey: (T) -> String,
        getArtist: (T) -> String,
        getTitle: (T) -> String,
    ): List<T> {
        if (restored.isEmpty()) return remote
        val existingKeys = remote.mapTo(HashSet(), getKey)
        val fresh = restored.filter { getKey(it) !in existingKeys }
        if (fresh.isEmpty()) return remote

        val direct = mutableListOf<T>()
        val trailing = mutableListOf<T>()
        for (item in fresh) {
            if (isDirectTitleMatch(query, getArtist(item), getTitle(item))) {
                direct.add(item)
            } else {
                trailing.add(item)
            }
        }

        val out = remote.toMutableList()
        if (direct.isNotEmpty()) {
            val qTokens = normalizeText(query).split(' ').filter { it.isNotEmpty() }
            val aSet = normalizeArtistCollab(getArtist(direct[0])).split(' ').filter { it.isNotEmpty() }.toSet()
            val titleTokens = qTokens.filter { it !in aSet }
            var insertAt = 0
            val scanCap = minOf(out.size, 4)
            for (i in 0 until scanCap) {
                val rTitle = normalizeText(getTitle(out[i]))
                if (titleTokens.isNotEmpty() && titleTokens.all { it in rTitle }) {
                    insertAt = i + 1
                }
            }
            out.addAll(insertAt, direct)
        }
        if (trailing.isNotEmpty()) {
            out.addAll(trailing)
        }
        return out
    }

    private fun slugifyId(raw: String): String =
        raw.lowercase(java.util.Locale.ROOT)
            .replace(slugCleanRegex, "-")
            .trim('-')
            .take(80)
            .ifEmpty { "track" }

    private fun isAllowedCoverUrl(value: String): Boolean {
        if (value.isBlank()) return false
        return runCatching {
            val uri = URI(value.trim())
            val scheme = uri.scheme?.lowercase(java.util.Locale.ROOT)
            (scheme == "https" || scheme == "http") && uri.userInfo == null
        }.getOrDefault(false)
    }

    private fun artistNamesMatch(a: String, b: String): Boolean {
        val na = normalizeArtistCollab(a)
        val nb = normalizeArtistCollab(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        val ta = na.split(' ').filter { it.isNotEmpty() }
        val tb = nb.split(' ').filter { it.isNotEmpty() }
        if (ta.isEmpty() || tb.isEmpty()) return false
        val sa = ta.toSet()
        val sb = tb.toSet()
        return ta.all { it in sb } || tb.all { it in sa }
    }

    private fun parseIndexObject(
        raw: String,
        urlMap: MutableMap<String, String>,
        removedMap: MutableMap<String, RemovedEntry>,
    ) {
        val root = json.parseToJsonElement(raw).jsonObject
        for ((k, v) in root) {
            val obj = v as? JsonObject ?: continue
            val url = obj["url"]?.jsonPrimitive?.contentOrNull?.trim() ?: continue
            if (!isAllowedAudioUrl(url)) continue
            val isRemoved = obj["removed"]?.jsonPrimitive?.booleanOrNull == true
            if (isRemoved) {
                val sep = k.indexOf('|')
                val fbArtist = if (sep >= 0) k.substring(0, sep) else ""
                val fbTitle = if (sep >= 0) k.substring(sep + 1) else k
                val title = obj["title"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { fbTitle }
                val artist = obj["artist"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { fbArtist }
                if (title.isBlank()) continue
                val rawId = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifEmpty { "$artist-$title" }
                val vid = "removed:${slugifyId(rawId)}"
                val durSec = (obj["duration_sec"]?.jsonPrimitive?.doubleOrNull ?: 0.0).toInt().coerceAtLeast(0)
                val trackNum = obj["track_num"]?.jsonPrimitive?.intOrNull?.coerceAtLeast(0) ?: 0
                val year = obj["year"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val album = obj["album"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                val cover = obj["cover_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    .takeIf { isAllowedCoverUrl(it) }
                    .orEmpty()
                removedMap[vid] = RemovedEntry(
                    videoId = vid,
                    title = title,
                    artist = artist,
                    album = album,
                    trackNum = trackNum,
                    year = year,
                    durationSec = durSec,
                    artworkUrl = cover,
                    audioUrl = url,
                )
            } else {
                urlMap[k] = url
            }
        }
    }

    private fun buildLookup(
        urlMap: Map<String, String>,
        removedMap: Map<String, RemovedEntry>,
    ): Lookup {
        val sortedMap = HashMap<String, String>(urlMap.size)
        val byTitle = HashMap<String, MutableList<Pair<String, String>>>()
        for ((k, url) in urlMap) {
            val sep = k.indexOf('|')
            if (sep < 0) continue
            val a = k.substring(0, sep)
            val t = k.substring(sep + 1)
            val sk = makeSortedArtistKey(a, t)
            if (sk.isNotEmpty() && !sortedMap.containsKey(sk)) {
                sortedMap[sk] = url
            }
            if (t.isNotEmpty()) {
                byTitle.getOrPut(t) { mutableListOf() }.add(a to url)
            }
        }

        val trackComparator = compareBy<RemovedEntry>(
            { if (it.trackNum > 0) it.trackNum else 9999 },
            { it.title.lowercase(java.util.Locale.ROOT) },
        )

        val albumBuckets = LinkedHashMap<String, MutableList<RemovedEntry>>()
        val artistBuckets = LinkedHashMap<String, MutableList<RemovedEntry>>()
        for (entry in removedMap.values) {
            if (entry.album.isNotBlank()) {
                val albKey = "${normalizeText(entry.artist)}|${normalizeText(entry.album)}"
                albumBuckets.getOrPut(albKey) { mutableListOf() }.add(entry)
            }
            val normA = normalizeText(entry.artist)
            if (normA.isNotBlank()) {
                artistBuckets.getOrPut(normA) { mutableListOf() }.add(entry)
            }
        }

        val albumsList = mutableListOf<RemovedAlbum>()
        val albumsById = HashMap<String, RemovedAlbum>()
        val albumsByNormArtist = HashMap<String, MutableList<RemovedAlbum>>()
        for ((albKey, list) in albumBuckets) {
            val sortedTracks = list.sortedWith(trackComparator)
            val first = sortedTracks.first()
            val bid = "removed-album:$albKey"
            val alb = RemovedAlbum(
                browseId = bid,
                title = first.album,
                artist = first.artist,
                year = sortedTracks.firstNotNullOfOrNull { it.year.ifBlank { null } }.orEmpty(),
                artworkUrl = sortedTracks.firstNotNullOfOrNull { it.artworkUrl.ifBlank { null } }.orEmpty(),
                tracks = sortedTracks,
            )
            albumsList.add(alb)
            albumsById[bid] = alb
            val normA = normalizeText(alb.artist)
            if (normA.isNotBlank()) {
                albumsByNormArtist.getOrPut(normA) { mutableListOf() }.add(alb)
            }
        }

        val artistsById = HashMap<String, RemovedArtist>()
        for ((normA, list) in artistBuckets) {
            val sortedTracks = list.sortedWith(trackComparator)
            val bid = "removed-artist:$normA"
            val first = sortedTracks.first()
            artistsById[bid] = RemovedArtist(
                browseId = bid,
                name = first.artist,
                artworkUrl = sortedTracks.firstNotNullOfOrNull { it.artworkUrl.ifBlank { null } }.orEmpty(),
                tracks = sortedTracks,
                albums = albumsByNormArtist[normA].orEmpty(),
            )
        }

        val allRemoved = removedMap.values.sortedWith(
            compareBy<RemovedEntry>(
                { it.artist.lowercase(java.util.Locale.ROOT) },
                { if (it.trackNum > 0) it.trackNum else 9999 },
                { it.title.lowercase(java.util.Locale.ROOT) },
            ),
        )

        return Lookup(
            exact = urlMap,
            sorted = sortedMap,
            byTitle = byTitle,
            removedById = removedMap,
            removedTracks = allRemoved,
            removedAlbums = albumsList,
            removedAlbumsById = albumsById,
            removedArtistsById = artistsById,
        )
    }

    private fun ensureLoaded(context: Context): Lookup {
        val now = System.currentTimeMillis()
        val cur = lookup
        if (cur != null && (remoteLoaded || now - lastRemoteAttemptMs < REMOTE_RETRY_COOLDOWN_MS)) {
            return cur
        }
        synchronized(loadLock) {
            val existing = lookup
            val lockedNow = System.currentTimeMillis()
            if (existing != null && (remoteLoaded || lockedNow - lastRemoteAttemptMs < REMOTE_RETRY_COOLDOWN_MS)) {
                return existing
            }

            val urlMap = HashMap<String, String>()
            val removedMap = LinkedHashMap<String, RemovedEntry>()
            if (lockedNow - lastRemoteAttemptMs >= REMOTE_RETRY_COOLDOWN_MS) {
                lastRemoteAttemptMs = lockedNow
                var anyOk = false
                fetchRemoteJson(INDEX_URL)?.let { raw ->
                    runCatching {
                        parseIndexObject(raw, urlMap, removedMap)
                        anyOk = true
                    }
                }
                fetchRemoteJson(BETA_BD_URL)?.let { raw ->
                    runCatching {
                        parseIndexObject(raw, urlMap, removedMap)
                        anyOk = true
                    }
                }
                if (anyOk) {
                    remoteLoaded = true
                }
            }

            // Optional bundled fallback only if GitHub couldn't be reached
            if (urlMap.isEmpty() && removedMap.isEmpty()) {
                runCatching {
                    val raw = context.assets.open("index.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                    parseIndexObject(raw, urlMap, removedMap)
                }
            }

            val built = buildLookup(urlMap, removedMap)
            lookup = built
            _indexVersion.value += 1
            return built
        }
    }

    suspend fun prewarm(context: Context) {
        withContext(Dispatchers.IO) {
            ensureLoaded(context.applicationContext)
        }
    }

    private fun lookupUrl(data: Lookup, artist: String, title: String): String? {
        if (title.isBlank() || data.exact.isEmpty()) return null
        val tNorm = normalizeText(title)
        val key = makeKey(artist, title)
        data.exact[key]?.let { return it }

        if (artist.isNotBlank() && tNorm.isNotEmpty()) {
            val collabArtist = normalizeArtistCollab(artist)
            if (collabArtist.isNotEmpty()) {
                data.exact["$collabArtist|$tNorm"]?.let { return it }
            }
            val sortedKey = makeSortedArtistKey(artist, title)
            if (sortedKey.isNotEmpty()) {
                data.sorted[sortedKey]?.let { return it }
            }
            val firstArtist = normalizeText(artist.split(firstArtistSplitRegex, limit = 2)[0])
            if (firstArtist.isNotEmpty()) {
                data.exact["$firstArtist|$tNorm"]?.let { return it }
            }
            val cands = data.byTitle[tNorm]
            if (!cands.isNullOrEmpty()) {
                val qList = collabArtist.split(' ').filter { it.isNotEmpty() }
                val qTokens = qList.toSet()
                if (qList.isNotEmpty()) {
                    cands.firstOrNull { (eArtist, _) ->
                        val eList = normalizeArtistCollab(eArtist).split(' ').filter { it.isNotEmpty() }
                        if (eList.isEmpty()) return@firstOrNull false
                        val eTokens = eList.toSet()
                        eList.all { it in qTokens } || qList.all { it in eTokens }
                    }?.second?.let { return it }
                }
            }
        }
        return null
    }

    fun hasMatchSync(artist: String, title: String): Boolean {
        val data = lookup ?: return false
        return lookupUrl(data, artist, title) != null
    }

    fun hasMatchSync(track: Track): Boolean {
        if (isRemovedTrackId(track.videoId)) return true
        return hasMatchSync(track.artist, track.title)
    }

    suspend fun findUrl(context: Context, artist: String, title: String): String? =
        withContext(Dispatchers.IO) {
            if (title.isBlank()) return@withContext null
            val data = ensureLoaded(context.applicationContext)
            lookupUrl(data, artist, title)
        }

    suspend fun findUrl(context: Context, track: Track): String? =
        withContext(Dispatchers.IO) {
            val data = ensureLoaded(context.applicationContext)
            if (isRemovedTrackId(track.videoId)) {
                return@withContext data.removedById[track.videoId]?.audioUrl
            }
            if (track.title.isBlank()) return@withContext null
            lookupUrl(data, track.artist, track.title)
        }

    private fun matchesQueryTokens(query: String, vararg fields: String): Boolean {
        val tokens = normalizeText(query).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        val hay = normalizeText(fields.filter { it.isNotBlank() }.joinToString(" "))
        return tokens.all { it in hay }
    }

    fun searchRemovedTracks(query: String, limit: Int = 15): List<Track> {
        val data = lookup ?: return emptyList()
        val qNorm = normalizeText(query)
        if (qNorm.isEmpty()) return emptyList()
        return data.removedTracks
            .filter { matchesQueryTokens(query, it.artist, it.title, it.album) }
            .sortedWith(
                compareBy<RemovedEntry>(
                    { if (normalizeText(it.title) == qNorm || normalizeText(it.artist) == qNorm) 0 else 1 },
                    { if (it.trackNum > 0) it.trackNum else 9999 },
                ),
            )
            .take(limit)
            .map { it.toTrack() }
    }

    fun searchRemovedAlbums(query: String, limit: Int = 10): List<AlbumSearchResult> {
        val data = lookup ?: return emptyList()
        if (normalizeText(query).isEmpty()) return emptyList()
        return data.removedAlbums
            .filter { matchesQueryTokens(query, it.artist, it.title) }
            .take(limit)
            .map { alb ->
                AlbumSearchResult(
                    browseId = alb.browseId,
                    title = alb.title,
                    subtitle = listOf(alb.artist, alb.year).filter { it.isNotBlank() }.joinToString(" • "),
                    artworkUrl = alb.artworkUrl,
                )
            }
    }

    fun searchRemovedArtists(query: String, limit: Int = 5): List<ArtistResult> {
        val data = lookup ?: return emptyList()
        if (normalizeText(query).isEmpty()) return emptyList()
        return data.removedArtistsById.values
            .filter { matchesQueryTokens(query, it.name) }
            .take(limit)
            .map { art ->
                ArtistResult(
                    browseId = art.browseId,
                    name = art.name,
                    artworkUrl = art.artworkUrl,
                )
            }
    }

    fun searchRemovedSuggestions(query: String, limit: Int = 3): List<String> {
        val data = lookup ?: return emptyList()
        if (query.trim().length < 2) return emptyList()
        val out = LinkedHashSet<String>()
        for (alb in data.removedAlbums) {
            if (out.size >= limit) break
            if (matchesQueryTokens(query, alb.artist, alb.title)) {
                out.add("${alb.artist} ${alb.title}".trim())
            }
        }
        for (tr in data.removedTracks) {
            if (out.size >= limit) break
            if (matchesQueryTokens(query, tr.artist, tr.title, tr.album)) {
                out.add("${tr.artist} ${tr.title}".trim())
            }
        }
        return out.toList()
    }

    fun getRemovedArtistByName(name: String): ArtistResult? {
        val data = lookup ?: return null
        val norm = normalizeText(name)
        if (norm.isEmpty()) return null
        val art = data.removedArtistsById["removed-artist:$norm"]
            ?: data.removedArtistsById.values.firstOrNull { artistNamesMatch(it.name, name) }
            ?: return null
        return ArtistResult(browseId = art.browseId, name = art.name, artworkUrl = art.artworkUrl)
    }

    fun getRemovedTracksForArtist(artistName: String): List<Track> {
        val data = lookup ?: return emptyList()
        if (artistName.isBlank()) return emptyList()
        return data.removedTracks.filter { artistNamesMatch(it.artist, artistName) }.map { it.toTrack() }
    }

    fun getRemovedAlbumPage(browseId: String): AlbumPage? {
        val data = lookup ?: return null
        val alb = data.removedAlbumsById[browseId] ?: return null
        return AlbumPage(
            browseId = alb.browseId,
            title = alb.title,
            subtitle = listOf(alb.artist, alb.year).filter { it.isNotBlank() }.joinToString(" • "),
            artworkUrl = alb.artworkUrl,
            tracks = alb.tracks.map { it.toTrack() },
        )
    }

    fun getRemovedArtistPage(browseId: String, albumsLabel: String = "Альбомы"): ArtistPage? {
        val data = lookup ?: return null
        val art = data.removedArtistsById[browseId] ?: return null
        val shelves = if (art.albums.isNotEmpty()) {
            listOf(
                ArtistShelf(
                    title = albumsLabel,
                    items = art.albums.map { a ->
                        ArtistShelfItem(
                            id = a.browseId,
                            title = a.title,
                            subtitle = listOf(albumsLabel, a.year).filter { it.isNotBlank() }.joinToString(" • "),
                            artworkUrl = a.artworkUrl,
                            browseId = a.browseId,
                        )
                    },
                ),
            )
        } else {
            emptyList()
        }
        return ArtistPage(
            browseId = art.browseId,
            name = art.name,
            artworkUrl = art.artworkUrl,
            topSongs = art.tracks.map { it.toTrack() },
            shelves = shelves,
        )
    }

    fun enrichArtistPage(page: ArtistPage, albumsLabel: String = "Альбомы"): ArtistPage {
        val data = lookup ?: return page
        if (isRemovedBrowseId(page.browseId) || page.name.isBlank()) return page
        val matchingAlbums = data.removedAlbums.filter { artistNamesMatch(it.artist, page.name) }
        if (matchingAlbums.isEmpty()) return page

        val existingAlbumTitles = page.shelves.flatMap { it.items }
            .mapTo(HashSet()) { normalizeText(it.title) }
        val albumsToAdd = matchingAlbums
            .filter { normalizeText(it.title) !in existingAlbumTitles }
            .map { a ->
                parseYearNum(a.year) to ArtistShelfItem(
                    id = a.browseId,
                    title = a.title,
                    subtitle = a.year.ifBlank { albumsLabel },
                    artworkUrl = a.artworkUrl,
                    browseId = a.browseId,
                )
            }

        val mergedShelves = if (albumsToAdd.isEmpty()) {
            page.shelves
        } else {
            val idx = page.shelves.indexOfFirst { albumShelfTitleRegex.containsMatchIn(it.title.trim()) }
            if (idx >= 0) {
                page.shelves.mapIndexed { i, shelf ->
                    if (i == idx) {
                        val updated = shelf.items.toMutableList()
                        for ((yearNum, item) in albumsToAdd) {
                            if (yearNum > 0) {
                                val pos = updated.indexOfFirst { existing ->
                                    val y = parseYearNum(existing.subtitle)
                                    y in 1..yearNum
                                }
                                if (pos >= 0) {
                                    updated.add(pos, item)
                                    continue
                                }
                            }
                            updated.add(item)
                        }
                        shelf.copy(items = updated)
                    } else {
                        shelf
                    }
                }
            } else {
                page.shelves + listOf(ArtistShelf(title = albumsLabel, items = albumsToAdd.map { it.second }))
            }
        }
        return page.copy(shelves = mergedShelves)
    }

    fun enrichAlbumPage(page: AlbumPage, fallbackArtist: String = ""): AlbumPage {
        val data = lookup ?: return page
        if (isRemovedBrowseId(page.browseId) || page.title.isBlank()) return page
        val albNorm = normalizeText(page.title)
        if (albNorm.isEmpty()) return page
        val candidateArtist = page.tracks.firstOrNull { it.artist.isNotBlank() }?.artist
            ?: page.subtitle.substringBefore('•').trim().takeIf { it.isNotBlank() }
            ?: fallbackArtist
        val matching = data.removedTracks.filter { e ->
            e.album.isNotBlank() &&
                normalizeText(e.album) == albNorm &&
                (candidateArtist.isBlank() || artistNamesMatch(e.artist, candidateArtist))
        }
        if (matching.isEmpty()) return page
        val existingTitles = page.tracks.mapTo(HashSet()) { normalizeText(it.title) }
        val missing = matching
            .filter { normalizeText(it.title) !in existingTitles }
            .sortedBy { if (it.trackNum > 0) it.trackNum else 9999 }
        if (missing.isEmpty()) return page

        val merged = page.tracks.toMutableList()
        for (m in missing) {
            val track = m.toTrack()
            if (m.trackNum > 0 && m.trackNum - 1 <= merged.size) {
                merged.add(m.trackNum - 1, track)
            } else {
                merged.add(track)
            }
        }
        return page.copy(tracks = merged)
    }
}
