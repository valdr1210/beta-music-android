package com.mmsalww.dev.betamusic.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object UncutClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val featParenRegex = Regex("""\s*[\(\[]\s*(?:feat\.?|ft\.?)[^)\]]*[\)\]]""", RegexOption.IGNORE_CASE)
    private val featTailRegex = Regex("""\s+(?:feat\.?|ft\.?)\s+.*$""", RegexOption.IGNORE_CASE)
    private val nonWordRegex = Regex("""[^\p{L}\p{N}\s]+""")
    private val multiSpaceRegex = Regex("""\s+""")
    private val firstArtistSplitRegex = Regex(""",|&|\bfeat\b|\bft\b""", RegexOption.IGNORE_CASE)

    @Volatile
    private var entries: Map<String, String>? = null
    private val loadLock = Any()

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

    private fun ensureLoaded(context: Context): Map<String, String> {
        entries?.let { return it }
        synchronized(loadLock) {
            entries?.let { return it }
            val loaded = runCatching {
                val raw = context.assets.open("index.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
                val root = json.parseToJsonElement(raw).jsonObject
                buildMap(root.size) {
                    for ((k, v) in root) {
                        val url = (v as? kotlinx.serialization.json.JsonObject)
                            ?.get("url")?.jsonPrimitive?.contentOrNull
                            ?.trim()
                        if (!url.isNullOrEmpty() && url.startsWith("https://", ignoreCase = true)) {
                            put(k, url)
                        }
                    }
                }
            }.getOrDefault(emptyMap())
            entries = loaded
            return loaded
        }
    }

    suspend fun findUrl(context: Context, artist: String, title: String): String? =
        withContext(Dispatchers.IO) {
            if (title.isBlank()) return@withContext null
            val map = ensureLoaded(context.applicationContext)
            if (map.isEmpty()) return@withContext null

            val key = makeKey(artist, title)
            map[key]?.let { return@withContext it }

            if (artist.isNotBlank()) {
                val firstArtist = normalizeText(artist.split(firstArtistSplitRegex, limit = 2)[0])
                val tNorm = normalizeText(title)
                if (firstArtist.isNotEmpty() && tNorm.isNotEmpty()) {
                    map["$firstArtist|$tNorm"]?.let { return@withContext it }
                }
            }
            null
        }
}
