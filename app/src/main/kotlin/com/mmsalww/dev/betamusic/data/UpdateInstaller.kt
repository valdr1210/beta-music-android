package com.mmsalww.dev.betamusic.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.mmsalww.dev.betamusic.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest

enum class UpdateInstallResult {
    LAUNCHED,
    NEEDS_PERMISSION,
}

object UpdateInstaller {
    private const val MAX_APK_BYTES = 64L * 1024L * 1024L
    private const val ALLOWED_PREFIX =
        "https://github.com/valdr1210/beta-music-android/releases/download/"
    private const val ALLOWED_PATH_PREFIX =
        "/valdr1210/beta-music-android/releases/download/"
    private val sha256HexRegex = Regex("^[0-9a-f]{64}$")

    fun isSafeApkUrl(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!trimmed.startsWith(ALLOWED_PREFIX) || !trimmed.endsWith(".apk")) return false
        if (trimmed.contains('\\') || trimmed.contains('?') || trimmed.contains('#')) return false
        return runCatching {
            val decoded = URLDecoder.decode(trimmed, Charsets.UTF_8.name())
            if (decoded.contains('\\') || decoded.contains('?') || decoded.contains('#')) return@runCatching false
            if (decoded.contains("..")) return@runCatching false

            val uri = URI(trimmed)
            if (uri.scheme != "https" || uri.host != "github.com" || uri.port != -1 || uri.userInfo != null) {
                return@runCatching false
            }
            if (uri.rawQuery != null || uri.rawFragment != null) return@runCatching false
            val rawPath = uri.rawPath ?: return@runCatching false
            if (rawPath.split('/').any { it == ".." || it == "." }) return@runCatching false

            val normalized = uri.normalize()
            val normPath = normalized.path ?: return@runCatching false
            normalized.scheme == "https" &&
                normalized.host == "github.com" &&
                normalized.port == -1 &&
                normalized.userInfo == null &&
                normPath.startsWith(ALLOWED_PATH_PREFIX) &&
                normPath.endsWith(".apk") &&
                normalized.toString().startsWith(ALLOWED_PREFIX)
        }.getOrDefault(false)
    }

    internal fun normalizeExpectedSha256(raw: String?): String? {
        val clean = raw
            ?.removePrefix("sha256:")
            ?.trim()
            ?.lowercase()
            ?: return null
        return clean.takeIf { sha256HexRegex.matches(it) }
    }

    private fun computeFileSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(16 * 1024)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        expectedSha256: String?,
        onProgress: (Int) -> Unit,
    ): Result<UpdateInstallResult> = withContext(Dispatchers.IO) {
        var outFile: File? = null
        try {
            require(isSafeApkUrl(apkUrl)) { "Unsafe APK URL" }
            val expected = normalizeExpectedSha256(expectedSha256)
                ?: error("Missing or invalid APK SHA-256 digest")

            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "beta-music-update.apk")
            outFile = apkFile

            val cachedOk = apkFile.isFile && apkFile.length() in 1L..MAX_APK_BYTES &&
                runCatching { computeFileSha256(apkFile) == expected }.getOrDefault(false)

            if (!cachedOk) {
                updatesDir.listFiles()?.forEach { old ->
                    if (old.isFile && old.name.endsWith(".apk")) {
                        runCatching { old.delete() }
                    }
                }
                val req = Request.Builder()
                    .url(apkUrl)
                    .header("User-Agent", "BetaMusicAndroid/${BuildConfig.VERSION_NAME}-Updater")
                    .build()

                var activeCall: okhttp3.Call? = null
                val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                    if (cause != null) activeCall?.cancel()
                }
                try {
                    HttpClient.executeWithAllowedRedirects(
                        initialRequest = req,
                        isAllowedUrl = ::isSafeApkUrl,
                        onCallCreated = { activeCall = it },
                    ).use { res ->
                        check(res.isSuccessful) { "HTTP ${res.code}" }
                        val body = res.body ?: error("Empty response body")
                        val contentLen = body.contentLength()
                        if (contentLen > MAX_APK_BYTES) error("APK exceeds size limit")

                        val digest = MessageDigest.getInstance("SHA-256")
                        val buf = ByteArray(16 * 1024)
                        var total = 0L
                        var lastPct = -1

                        body.byteStream().use { input ->
                            FileOutputStream(apkFile).use { output ->
                                while (true) {
                                    currentCoroutineContext().ensureActive()
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    total += n
                                    if (total > MAX_APK_BYTES) error("APK exceeds size limit")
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
                        if (actualHex != expected) error("SHA-256 mismatch")
                    }
                } finally {
                    handle?.dispose()
                }
            } else {
                onProgress(100)
            }

            verifyApkSignatureMatches(context, apkFile)

            val outcome = withContext(Dispatchers.Main) {
                launchInstaller(context, apkFile)
            }
            Result.success(outcome)
        } catch (ce: CancellationException) {
            runCatching { outFile?.delete() }
            throw ce
        } catch (err: Throwable) {
            runCatching { outFile?.delete() }
            Result.failure(err)
        }
    }

    private fun verifyApkSignatureMatches(context: Context, apkFile: File) {
        val pm = context.packageManager
        val pkgName = context.packageName
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val installed = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNING_CERTIFICATES)
            val archive = pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
                ?: error("Invalid APK archive")
            if (archive.packageName != pkgName) error("APK package name mismatch")
            val installedSigs = installed.signingInfo?.apkContentsSigners?.map { it.toByteArray() }.orEmpty()
            val archiveSigs = archive.signingInfo?.apkContentsSigners?.map { it.toByteArray() }.orEmpty()
            if (installedSigs.isEmpty() || archiveSigs.isEmpty()) error("Missing APK signing certificate")
            val installedHashes = installedSigs.map { sha256Hex(it) }.toSet()
            val archiveHashes = archiveSigs.map { sha256Hex(it) }.toSet()
            if (installedHashes.intersect(archiveHashes).isEmpty()) error("APK signing certificate mismatch")
        } else {
            @Suppress("DEPRECATION")
            val installed = pm.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            val archive = pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
                ?: error("Invalid APK archive")
            if (archive.packageName != pkgName) error("APK package name mismatch")
            @Suppress("DEPRECATION")
            val installedHashes = installed.signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
            @Suppress("DEPRECATION")
            val archiveHashes = archive.signatures?.map { sha256Hex(it.toByteArray()) }?.toSet().orEmpty()
            if (installedHashes.isEmpty() || archiveHashes.isEmpty() || installedHashes.intersect(archiveHashes).isEmpty()) {
                error("APK signing certificate mismatch")
            }
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun launchInstaller(context: Context, apkFile: File): UpdateInstallResult {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
            return UpdateInstallResult.NEEDS_PERMISSION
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
        return UpdateInstallResult.LAUNCHED
    }
}
