package com.mmsalww.dev.betamusic.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

object UncutClient {
    private const val BETA_BD_URL = "https://raw.githubusercontent.com/valdr1210/beta-bd/refs/heads/main/BetaBD.json"
    private const val MAX_REMOTE_BYTES = 4 * 1024 * 1024
    private const val REMOTE_RETRY_COOLDOWN_MS = 10 * 60 * 1000L
    private val ALLOWED_HOSTS = setOf("raw.githubusercontent.com")

    private val json = Json { ignoreUnknownKeys = true }
    private val featParenRegex = Regex("""\s*[\(\[]\s*(?:feat\.?|ft\.?)[^)\]]*[\)\]]""", RegexOption.IGNORE_CASE)
    private val featTailRegex = Regex("""\s+(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE)
    private val nonWordRegex = Regex("""[^\p{L}\p{N}\s]+""")
    private val multiSpaceRegex = Regex("""\s+""")
    private val firstArtistSplitRegex = Regex(""",|&|\s+и\s+|\s+x\s+|\bfeat\b|\bft\b""", RegexOption.IGNORE_CASE)
    private val collabConnectorRegex = Regex("""(?:^|\s)(?:и|and|with|x|feat|ft)(?=\s|$)""", RegexOption.IGNORE_CASE)

    @Volatile
    private var entries: Map<String, String>? = null
    @Volatile
    private var remoteLoaded: Boolean = false
    @Volatile
    private var lastRemoteAttemptMs: Long = 0L
    private val loadLock = Any()

    private fun isAllowedAudioUrl(value: String): Boolean {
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

    private fun makeKey(artist: String, title: String): String {
        return "${normalizeText(artist)}|${normalizeText(title)}"
    }

    private fun fetchRemoteBetaBd(): String? {
        return runCatching {
            val conn = (URL(BETA_BD_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 6000
                requestMethod = "GET"
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val len = conn.contentLengthLong
                if (len > MAX_REMOTE_BYTES) return@runCatching null
                conn.inputStream.use { input ->
                    val buf = ByteArray(8192)
                    val out = ByteArrayOutputStream()
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_REMOTE_BYTES) return@runCatching null
                        out.write(buf, 0, n)
                    }
                    out.toString(Charsets.UTF_8.name())
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun parseIndexObject(raw: String, urlMap: MutableMap<String, String>) {
        val root = json.parseToJsonElement(raw).jsonObject
        for ((k, v) in root) {
            val obj = v as? JsonObject ?: continue
            val isRemoved = obj["removed"]?.jsonPrimitive?.booleanOrNull == true
            if (isRemoved) continue
            val url = obj["url"]?.jsonPrimitive?.contentOrNull?.trim() ?: continue
            if (!isAllowedAudioUrl(url)) continue
            urlMap[k] = url
        }
    }

    private fun ensureLoaded(context: Context): Map<String, String> {
        val now = System.currentTimeMillis()
        val cur = entries
        if (cur != null && (remoteLoaded || now - lastRemoteAttemptMs < REMOTE_RETRY_COOLDOWN_MS)) {
            return cur
        }
        synchronized(loadLock) {
            val existing = entries
            val lockedNow = System.currentTimeMillis()
            if (existing != null && (remoteLoaded || lockedNow - lastRemoteAttemptMs < REMOTE_RETRY_COOLDOWN_MS)) {
                return existing
            }

            val urlMap = HashMap<String, String>()
            runCatching {
                val raw = context.assets.open("index.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseIndexObject(raw, urlMap)
            }

            if (!remoteLoaded && lockedNow - lastRemoteAttemptMs >= REMOTE_RETRY_COOLDOWN_MS) {
                lastRemoteAttemptMs = lockedNow
                val remoteRaw = fetchRemoteBetaBd()
                if (remoteRaw != null) {
                    val freshRemote = HashMap<String, String>()
                    runCatching {
                        parseIndexObject(remoteRaw, freshRemote)
                        urlMap.putAll(freshRemote)
                        remoteLoaded = true
                    }
                }
            }

            entries = urlMap
            return urlMap
        }
    }

    suspend fun findUrl(context: Context, artist: String, title: String): String? =
        withContext(Dispatchers.IO) {
            if (title.isBlank()) return@withContext null
            val map = ensureLoaded(context.applicationContext)
            if (map.isEmpty()) return@withContext null

            val tNorm = normalizeText(title)
            val key = makeKey(artist, title)
            map[key]?.let { return@withContext it }

            if (artist.isNotBlank() && tNorm.isNotEmpty()) {
                val collabArtist = normalizeText(artist)
                    .replace(collabConnectorRegex, " ")
                    .replace(multiSpaceRegex, " ")
                    .trim()
                if (collabArtist.isNotEmpty()) {
                    map["$collabArtist|$tNorm"]?.let { return@withContext it }
                }
                val firstArtist = normalizeText(artist.split(firstArtistSplitRegex, limit = 2)[0])
                if (firstArtist.isNotEmpty()) {
                    map["$firstArtist|$tNorm"]?.let { return@withContext it }
                }
            }
            null
        }
}
