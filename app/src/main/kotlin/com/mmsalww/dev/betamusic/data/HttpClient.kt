package com.mmsalww.dev.betamusic.data

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

object HttpClient {
    private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun getString(url: String, headers: Map<String, String> = emptyMap()): String? {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) null else resp.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun getStringAsync(url: String, headers: Map<String, String> = emptyMap()): String? =
        suspendCancellableCoroutine { cont ->
            val reqBuilder = Request.Builder().url(url).get()
            headers.forEach { (k, v) -> reqBuilder.header(k, v) }
            val call = client.newCall(reqBuilder.build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resume(null)
                }

                override fun onResponse(call: Call, response: Response) {
                    val body = try {
                        response.use { if (!it.isSuccessful) null else it.body?.string() }
                    } catch (_: Exception) {
                        null
                    }
                    if (cont.isActive) cont.resume(body)
                }
            })
        }

    fun postJsonString(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap(),
        allowErrorBody: Boolean = false,
    ): String? {
        val reqBuilder = Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(jsonMediaType))
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!allowErrorBody && !resp.isSuccessful) null else resp.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }
}
