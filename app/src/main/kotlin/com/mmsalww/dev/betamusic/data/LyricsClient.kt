package com.mmsalww.dev.betamusic.data

import com.mmsalww.dev.betamusic.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

object LyricsClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val timeRegex = Regex("""\[(\d{1,3}):(\d{2})(?:\.(\d{1,3}))?]""")
    private val cache = object : LinkedHashMap<String, List<LyricLine>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<LyricLine>>?): Boolean = size > 40
    }

    suspend fun fetchLyrics(
        videoId: String,
        title: String,
        artist: String,
        provider: String = "auto",
        cookie: String? = null,
    ): List<LyricLine> = withContext(Dispatchers.IO) {
        val key = "$provider|$videoId|$artist|$title"
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        val result = when (provider) {
            "lrclib" -> fetchLrclib(title, artist)
            "ytmusic" -> InnerTubeClient.fetchLyrics(videoId, cookie = cookie)
            "lyricsovh" -> fetchLyricsOvh(title, artist)
            else -> {
                fetchLrclib(title, artist).takeIf { it.isNotEmpty() }
                    ?: InnerTubeClient.fetchLyrics(videoId, cookie = cookie).takeIf { it.isNotEmpty() }
                    ?: fetchLyricsOvh(title, artist)
            }
        }
        if (result.isNotEmpty()) {
            synchronized(cache) { cache[key] = result }
        }
        result
    }

    private fun fetchLrclib(title: String, artist: String): List<LyricLine> {
        if (title.isBlank()) return emptyList()
        val qTitle = URLEncoder.encode(title, "UTF-8")
        val qArtist = URLEncoder.encode(artist, "UTF-8")

        // 1. Exact get
        getJsonString("https://lrclib.net/api/get?track_name=$qTitle&artist_name=$qArtist")?.let { body ->
            val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
            val lines = obj?.let(::parseLrclibObj).orEmpty()
            if (lines.isNotEmpty()) return lines
        }

        // 2. Fuzzy search fallback (verify title token overlap to avoid mismatched songs)
        val q = URLEncoder.encode("$artist $title".trim(), "UTF-8")
        getJsonString("https://lrclib.net/api/search?q=$q")?.let { body ->
            val arr = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull().orEmpty()
            val matching = arr.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                .filter {
                    isTitleMatch(title, it["trackName"]?.jsonPrimitive?.contentOrNull) &&
                        isArtistMatch(artist, it["artistName"]?.jsonPrimitive?.contentOrNull)
                }
            for (obj in matching) {
                val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull
                if (!synced.isNullOrBlank()) return parseLrc(synced)
            }
            for (obj in matching) {
                val lines = parseLrclibObj(obj)
                if (lines.isNotEmpty()) return lines
            }
        }
        return emptyList()
    }

    private val tokenSplitRegex = Regex("""[^\p{L}\p{N}]+""")

    private fun isTitleMatch(expectedTitle: String, candidateTitle: String?): Boolean {
        if (candidateTitle.isNullOrBlank()) return false
        val expNorm = expectedTitle.lowercase(java.util.Locale.ROOT).trim()
        val candNorm = candidateTitle.lowercase(java.util.Locale.ROOT).trim()
        if (expNorm == candNorm) return true
        val shorter = minOf(expNorm.length, candNorm.length)
        if (shorter >= 4 && (candNorm.contains(expNorm) || expNorm.contains(candNorm))) {
            return true
        }
        val expTokens = expNorm.split(tokenSplitRegex).filter { it.length >= 2 }.toSet()
        val candTokens = candNorm.split(tokenSplitRegex).filter { it.length >= 2 }.toSet()
        if (expTokens.isEmpty() || candTokens.isEmpty()) return false
        val overlap = expTokens.intersect(candTokens).size
        return overlap * 2 >= expTokens.size
    }

    private fun isArtistMatch(expectedArtist: String, candidateArtist: String?): Boolean {
        if (expectedArtist.isBlank()) return true
        if (candidateArtist.isNullOrBlank()) return false
        val expNorm = expectedArtist.lowercase(java.util.Locale.ROOT).trim()
        val candNorm = candidateArtist.lowercase(java.util.Locale.ROOT).trim()
        if (expNorm == candNorm) return true
        val expTokens = expNorm.split(tokenSplitRegex).filter { it.length >= 2 }.toSet()
        val candTokens = candNorm.split(tokenSplitRegex).filter { it.length >= 2 }.toSet()
        if (expTokens.isEmpty() || candTokens.isEmpty()) return false
        return expTokens.any { it in candTokens }
    }

    private fun parseLrclibObj(obj: kotlinx.serialization.json.JsonObject): List<LyricLine> {
        val synced = obj["syncedLyrics"]?.jsonPrimitive?.contentOrNull
        if (!synced.isNullOrBlank()) return parseLrc(synced)
        val plain = obj["plainLyrics"]?.jsonPrimitive?.contentOrNull.orEmpty()
        return plain.lines().filter { it.isNotBlank() }.map { LyricLine(0L, it.trim()) }
    }

    private fun fetchLyricsOvh(title: String, artist: String): List<LyricLine> {
        if (title.isBlank() || artist.isBlank()) return emptyList()
        val pArtist = URLEncoder.encode(artist, "UTF-8").replace("+", "%20")
        val pTitle = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
        val body = getJsonString("https://api.lyrics.ovh/v1/$pArtist/$pTitle") ?: return emptyList()
        val lyrics = runCatching {
            json.parseToJsonElement(body).jsonObject["lyrics"]?.jsonPrimitive?.contentOrNull
        }.getOrNull().orEmpty()
        return lyrics.lines().filter { it.isNotBlank() }.map { LyricLine(0L, it.trim()) }
    }

    private fun getJsonString(url: String): String? =
        HttpClient.getString(url, mapOf("User-Agent" to "BetaMusicAndroid/${BuildConfig.VERSION_NAME}"))

    internal fun parseLrc(lrc: String): List<LyricLine> {
        val out = mutableListOf<LyricLine>()
        for (line in lrc.lines()) {
            val matches = timeRegex.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.replace(timeRegex, "").trim()
            if (text.isEmpty()) continue
            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val msRaw = match.groupValues[3]
                val ms = when (msRaw.length) {
                    1 -> msRaw.toLong() * 100
                    2 -> msRaw.toLong() * 10
                    3 -> msRaw.toLong()
                    else -> 0L
                }
                out.add(LyricLine(min * 60_000L + sec * 1_000L + ms, text))
            }
        }
        return out.sortedBy { it.timeMs }
    }

    suspend fun translateAndRomanize(
        lines: List<LyricLine>,
        targetLang: String,
    ): Pair<List<LyricLine>, List<LyricLine>> = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext emptyList<LyricLine>() to emptyList()
        val tl = targetLang.substringBefore('_').lowercase(java.util.Locale.ROOT).ifBlank { "en" }
        val joined = lines.joinToString("\n") { it.text.replace("\n", " ") }
        val encoded = URLEncoder.encode(joined, "UTF-8")
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$tl&dt=t&dt=rm&q=$encoded"
        val body = getJsonString(url) ?: return@withContext emptyList<LyricLine>() to emptyList()
        val translatedFull = StringBuilder()
        val romanFull = StringBuilder()
        runCatching {
            val root = json.parseToJsonElement(body).jsonArray
            val sentences = root.getOrNull(0)?.jsonArray.orEmpty()
            for (el in sentences) {
                val seg = el.jsonArray
                val tr = seg.getOrNull(0)?.jsonPrimitive?.contentOrNull
                if (!tr.isNullOrEmpty()) translatedFull.append(tr)
                val rm = seg.getOrNull(3)?.jsonPrimitive?.contentOrNull
                if (!rm.isNullOrEmpty()) romanFull.append(rm)
            }
        }
        val trLines = translatedFull.toString().split("\n")
        val rmLines = romanFull.toString().split("\n")
        val translated = if (trLines.size == lines.size) {
            lines.mapIndexed { i, l -> LyricLine(l.timeMs, trLines[i].trim().ifBlank { l.text }) }
        } else {
            emptyList()
        }
        val romanized = if (rmLines.size == lines.size && romanFull.isNotBlank()) {
            lines.mapIndexed { i, l -> LyricLine(l.timeMs, rmLines[i].trim().ifBlank { l.text }) }
        } else {
            emptyList()
        }
        translated to romanized
    }
}
