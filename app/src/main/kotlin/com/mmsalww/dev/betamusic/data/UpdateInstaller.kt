package com.mmsalww.dev.betamusic.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

object UpdateInstaller {
    private const val MAX_APK_BYTES = 64L * 1024L * 1024L
    private const val ALLOWED_PREFIX =
        "https://github.com/valdr1210/beta-music-android/releases/download/"

    fun isSafeApkUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(ALLOWED_PREFIX) || !trimmed.endsWith(".apk")) return false
        return runCatching {
            val u = java.net.URI(trimmed)
            u.scheme == "https" && u.host == "github.com" && u.port == -1 && u.userInfo == null
        }.getOrDefault(false)
    }

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        expectedSha256: String?,
        onProgress: (Int) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(isSafeApkUrl(apkUrl)) { "Unsafe APK URL" }

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile && old.name.endsWith(".apk")) {
                    runCatching { old.delete() }
                }
            }
            val outFile = File(updatesDir, "beta-music-update.apk")

            val req = Request.Builder()
                .url(apkUrl)
                .header("User-Agent", "BetaMusicAndroid-Updater")
                .build()

            HttpClient.client.newCall(req).execute().use { res ->
                check(res.isSuccessful) { "HTTP ${res.code}" }
                val body = res.body ?: error("Empty response body")
                val contentLen = body.contentLength()
                if (contentLen > MAX_APK_BYTES) error("APK exceeds size limit")

                val digest = MessageDigest.getInstance("SHA-256")
                val buf = ByteArray(16 * 1024)
                var total = 0L
                var lastPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(outFile).use { output ->
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > MAX_APK_BYTES) {
                                outFile.delete()
                                error("APK exceeds size limit")
                            }
                            digest.update(buf, 0, n)
                            output.write(buf, 0, n)
                            if (contentLen > 0) {
                                val pct = ((total * 100L) / contentLen).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }

                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                val expected = expectedSha256
                    ?.removePrefix("sha256:")
                    ?.trim()
                    ?.lowercase()
                    ?.takeIf { it.length == 64 && it.all { ch -> ch in '0'..'9' || ch in 'a'..'f' } }
                if (expected != null && actualHex != expected) {
                    outFile.delete()
                    error("SHA-256 mismatch")
                }
            }

            withContext(Dispatchers.Main) {
                launchInstaller(context, outFile)
            }
        }
    }

    private fun launchInstaller(context: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }
}
