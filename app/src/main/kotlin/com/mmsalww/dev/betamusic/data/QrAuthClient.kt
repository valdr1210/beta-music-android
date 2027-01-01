package com.mmsalww.dev.betamusic.data

import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

object QrAuthClient {
    private const val FIREBASE_RTDB_URL = "https://beta-music-e154e-default-rtdb.firebaseio.com"
    private val SID_REGEX = Regex("^[0-9a-f]{32}$")
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private fun extractCookieValue(cookie: String, name: String): String? {
        return cookie.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    suspend fun sendAuthToPc(rawQr: String, cookie: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(rawQr.trim())
            require(
                uri.scheme.equals("betamusic", ignoreCase = true) &&
                    uri.host.equals("qr-auth", ignoreCase = true),
            ) { "invalid_qr_scheme" }
            val sid = uri.getQueryParameter("sid")?.trim()?.lowercase().orEmpty()
            val keyB64 = uri.getQueryParameter("k")?.trim()?.trimEnd('=').orEmpty()
            require(SID_REGEX.matches(sid)) { "invalid_sid" }
            require(keyB64.isNotEmpty()) { "missing_key" }

            val keyBytes = Base64.decode(keyB64, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            require(keyBytes.size == 32) { "invalid_key_len" }

            val sapisid = extractCookieValue(cookie, "SAPISID")
                ?: extractCookieValue(cookie, "__Secure-3PAPISID")
                ?: extractCookieValue(cookie, "__Secure-1PAPISID")
                ?: error("missing_sapisid")

            val plainJson = buildJsonObject {
                put("cookie", cookie.trim())
                put("sapisid", sapisid)
            }.toString().toByteArray(Charsets.UTF_8)

            val iv = ByteArray(12)
            SecureRandom().nextBytes(iv)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
            val ct = cipher.doFinal(plainJson)

            val bodyJson = buildJsonObject {
                put("ct", Base64.encodeToString(ct, Base64.NO_WRAP))
                put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
                put("ts", System.currentTimeMillis())
            }.toString()

            val request = Request.Builder()
                .url("$FIREBASE_RTDB_URL/qr_sessions/$sid.json")
                .put(bodyJson.toRequestBody(JSON_MEDIA))
                .build()

            HttpClient.client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("http_${resp.code}")
                }
            }
        }
    }
}
