package com.mmsalww.dev.betamusic.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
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
        val catsJson = json.encodeToString(categories.sorted())
        val encodedCats = URLEncoder.encode(catsJson, "UTF-8")
        val url = "https://sponsor.ajay.app/api/skipSegments?videoID=$encodedId&categories=$encodedCats"
        val text = HttpClient.getStringAsync(url)
        if (text == null) {
            return@withContext emptyList()
        }
        val parsed = try {
            val arr = json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonArray
                ?: return@withContext emptyList()
            arr.mapNotNull { elem ->
                val obj = elem as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                val seg = obj["segment"] as? kotlinx.serialization.json.JsonArray ?: return@mapNotNull null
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
