package com.bettermusic.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder

object SponsorBlockClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = object : LinkedHashMap<String, List<SponsorSegment>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SponsorSegment>>?): Boolean = size > 60
    }

    suspend fun fetchSegments(
        videoId: String,
        categories: Set<String>,
    ): List<SponsorSegment> = withContext(Dispatchers.IO) {
        if (videoId.isBlank() || categories.isEmpty()) return@withContext emptyList()
        val key = "$videoId|${categories.sorted().joinToString(",")}"
        synchronized(cache) { cache[key] }?.let { return@withContext it }

        val encodedId = URLEncoder.encode(videoId, "UTF-8")
        val catsJson = categories.joinToString(",", prefix = "[", postfix = "]") { "\"$it\"" }
        val encodedCats = URLEncoder.encode(catsJson, "UTF-8")
        val url = "https://sponsor.ajay.app/api/skipSegments?videoID=$encodedId&categories=$encodedCats"
        val text = HttpClient.getStringAsync(url)
        if (text == null) {
            return@withContext emptyList()
        }
        val parsed = try {
            json.parseToJsonElement(text).jsonArray.mapNotNull { elem ->
                val obj = elem.jsonObject
                val seg = obj["segment"]?.jsonArray ?: return@mapNotNull null
                val start = seg.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                val end = seg.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                val cat = obj["category"]?.jsonPrimitive?.contentOrNull ?: "skip"
                SponsorSegment((start * 1000).toLong(), (end * 1000).toLong(), cat)
            }
        } catch (_: Exception) {
            return@withContext emptyList()
        }
        synchronized(cache) { cache[key] = parsed }
        parsed
    }
}
