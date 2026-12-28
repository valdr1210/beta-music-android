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

    private class Lookup(
        val exact: Map<String, String>,
        val sorted: Map<String, String>,
        val byTitle: Map<String, List<Pair<String, String>>>,
    )

    @Volatile
    private var lookup: Lookup? = null
    @Volatile
    private var remoteLoaded: Boolean = false
    @Volatile
    private var lastRemoteAttemptMs: Long = 0L
    private val loadLock = Any()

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

    private fun buildLookup(urlMap: Map<String, String>): Lookup {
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
        return Lookup(exact = urlMap, sorted = sortedMap, byTitle = byTitle)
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
            if (lockedNow - lastRemoteAttemptMs >= REMOTE_RETRY_COOLDOWN_MS) {
                lastRemoteAttemptMs = lockedNow
                var anyOk = false
                fetchRemoteJson(INDEX_URL)?.let { raw ->
                    runCatching {
                        parseIndexObject(raw, urlMap)
                        anyOk = true
                    }
                }
                fetchRemoteJson(BETA_BD_URL)?.let { raw ->
                    runCatching {
                        parseIndexObject(raw, urlMap)
                        anyOk = true
                    }
                }
                if (anyOk) {
                    remoteLoaded = true
                }
            }

            // Optional bundled fallback only if GitHub couldn't be reached
            if (urlMap.isEmpty()) {
                runCatching {
                    val raw = context.assets.open("index.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                    parseIndexObject(raw, urlMap)
                }
            }

            val built = buildLookup(urlMap)
            lookup = built
            return built
        }
    }

    suspend fun findUrl(context: Context, artist: String, title: String): String? =
        withContext(Dispatchers.IO) {
            if (title.isBlank()) return@withContext null
            val data = ensureLoaded(context.applicationContext)
            if (data.exact.isEmpty()) return@withContext null

            val tNorm = normalizeText(title)
            val key = makeKey(artist, title)
            data.exact[key]?.let { return@withContext it }

            if (artist.isNotBlank() && tNorm.isNotEmpty()) {
                val collabArtist = normalizeArtistCollab(artist)
                if (collabArtist.isNotEmpty()) {
                    data.exact["$collabArtist|$tNorm"]?.let { return@withContext it }
                }
                val sortedKey = makeSortedArtistKey(artist, title)
                if (sortedKey.isNotEmpty()) {
                    data.sorted[sortedKey]?.let { return@withContext it }
                }
                val firstArtist = normalizeText(artist.split(firstArtistSplitRegex, limit = 2)[0])
                if (firstArtist.isNotEmpty()) {
                    data.exact["$firstArtist|$tNorm"]?.let { return@withContext it }
                }
                val cands = data.byTitle[tNorm]
                if (!cands.isNullOrEmpty()) {
                    val qTokens = collabArtist.split(' ').filter { it.isNotEmpty() }.toSet()
                    cands.firstOrNull { (eArtist, _) ->
                        val eTokens = normalizeArtistCollab(eArtist).split(' ').filter { it.isNotEmpty() }
                        eTokens.isNotEmpty() && eTokens.all { it in qTokens }
                    }?.second?.let { return@withContext it }
                }
            }
            null
        }
}
