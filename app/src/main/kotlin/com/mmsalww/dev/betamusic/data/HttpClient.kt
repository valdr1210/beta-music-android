package com.mmsalww.dev.betamusic.data

import android.util.Log
import kotlinx.coroutines.CancellationException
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

data class HttpResponseText(
    val code: Int,
    val body: String?,
)

object HttpClient {
    private const val TAG = "BetterMusicHttp"
    private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    val downloadClient: OkHttpClient = client.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .callTimeout(180, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun executeWithAllowedRedirects(
        initialRequest: Request,
        isAllowedUrl: (String) -> Boolean,
        maxHops: Int = 5,
        onCallCreated: ((Call) -> Unit)? = null,
    ): Response {
        var req = initialRequest
        var hops = 0
        while (true) {
            if (!isAllowedUrl(req.url.toString())) {
                throw IOException("Disallowed URL host: ${req.url.host}")
            }
            val call = downloadClient.newCall(req)
            onCallCreated?.invoke(call)
            val resp = call.execute()
            if (resp.code in listOf(301, 302, 303, 307, 308)) {
                val loc = resp.header("Location")
                resp.close()
                if (loc.isNullOrBlank() || hops >= maxHops) {
                    throw IOException("Invalid or too many redirects")
                }
                val nextUrl = req.url.resolve(loc)
                    ?: throw IOException("Unresolvable redirect URL")
                if (!nextUrl.isHttps || !isAllowedUrl(nextUrl.toString())) {
                    throw IOException("Disallowed redirect host: ${nextUrl.host}")
                }
                req = req.newBuilder().url(nextUrl).build()
                hops += 1
                continue
            }
            return resp
        }
    }

    fun getString(url: String, headers: Map<String, String> = emptyMap()): String? {
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    Log.w(TAG, "GET HTTP ${resp.code} for ${resp.request.url.host}")
                    null
                } else {
                    resp.body?.string()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            Log.w(TAG, "GET IO error: ${e.message}")
            null
        } catch (e: Exception) {
            Log.e(TAG, "GET unexpected error", e)
            null
        }
    }

    suspend fun getStringAsync(url: String, headers: Map<String, String> = emptyMap()): String? =
        getResponseAsync(url, headers)?.let { if (it.code in 200..299) it.body else null }

    suspend fun getResponseAsync(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): HttpResponseText? = suspendCancellableCoroutine { cont ->
        val reqBuilder = Request.Builder().url(url).get()
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        val call = client.newCall(reqBuilder.build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!call.isCanceled()) {
                    Log.w(TAG, "Async GET IO error: ${e.message}")
                }
                if (cont.isActive) cont.resume(null)
            }

            override fun onResponse(call: Call, response: Response) {
                val result = try {
                    response.use { res ->
                        val body = if (res.isSuccessful) res.body?.string() else null
                        if (!res.isSuccessful && res.code != 404) {
                            Log.w(TAG, "Async GET HTTP ${res.code} for ${res.request.url.host}")
                        }
                        HttpResponseText(code = res.code, body = body)
                    }
                } catch (e: IOException) {
                    Log.w(TAG, "Async GET body read error: ${e.message}")
                    null
                } catch (e: Exception) {
                    Log.e(TAG, "Async GET unexpected error", e)
                    null
                }
                if (cont.isActive) cont.resume(result)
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
                if (!allowErrorBody && !resp.isSuccessful) {
                    Log.w(TAG, "POST HTTP ${resp.code} for ${resp.request.url.host}")
                    null
                } else {
                    resp.body?.string()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: IOException) {
            Log.w(TAG, "POST IO error: ${e.message}")
            null
        } catch (e: Exception) {
            Log.e(TAG, "POST unexpected error", e)
            null
        }
    }
}
