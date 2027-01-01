package com.mmsalww.dev.betamusic.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.mmsalww.dev.betamusic.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.URI
import java.util.Locale

sealed interface TrackDownloadState {
    data class Downloading(val percent: Int, val isUncut: Boolean) : TrackDownloadState
    data class Done(val fileName: String, val isUncut: Boolean) : TrackDownloadState
    data class Error(val message: String) : TrackDownloadState
}

internal data class AudioFormat(val extension: String, val mimeType: String)

object TrackDownloader {
    private const val MAX_AUDIO_BYTES = 100L * 1024L * 1024L
    private const val MAX_ARTWORK_BYTES = 5 * 1024 * 1024
    private const val CHUNK_SIZE = 512L * 1024L
    private const val IO_BUFFER_SIZE = 16 * 1024
    private const val FOLDER_NAME = "Beta Music"
    private val APP_UA = "BetaMusicAndroid/${BuildConfig.VERSION_NAME}"

    private val ALLOWED_REPLACEMENT_HOSTS = setOf("raw.githubusercontent.com")
    private val ALLOWED_ARTWORK_HOSTS = setOf(
        "lh3.googleusercontent.com",
        "i.ytimg.com",
        "i9.ytimg.com",
        "yt3.ggpht.com",
        "yt3.googleusercontent.com",
        "cdn-images.dzcdn.net",
    )
    private val googleWhRegex = Regex("""=w\d+-h\d+""")
    private val googleSRegex = Regex("""=s\d+""")
    private val invalidCharsRegex = Regex("""[\\/:*?"<>|\u0000-\u001F]""")
    private val contentRangeRegex = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)

    private fun isAllowedHost(rawUrl: String, allowed: Set<String>): Boolean {
        return runCatching {
            val uri = URI(rawUrl.trim())
            uri.scheme.equals("https", ignoreCase = true) &&
                uri.userInfo == null &&
                uri.host?.lowercase(Locale.ROOT) in allowed
        }.getOrDefault(false)
    }

    internal fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(invalidCharsRegex, "_")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .trim('.')
            .take(110)
            .trimEnd('.', ' ')
        return cleaned.ifEmpty { "track" }
    }

    private fun upgradeArtworkUrl(raw: String): String {
        val s = raw.trim()
        if (!s.contains("googleusercontent.com") && !s.contains("ggpht.com")) return s
        return when {
            googleWhRegex.containsMatchIn(s) -> googleWhRegex.replace(s, "=w544-h544")
            googleSRegex.containsMatchIn(s) -> googleSRegex.replace(s, "=s544")
            else -> s
        }
    }

    private fun detectImageMime(bytes: ByteArray): String? {
        return when {
            bytes.size >= 8 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 'P'.code.toByte() &&
                bytes[2] == 'N'.code.toByte() &&
                bytes[3] == 'G'.code.toByte() -> "image/png"
            bytes.size >= 3 &&
                bytes[0] == 0xFF.toByte() &&
                bytes[1] == 0xD8.toByte() &&
                bytes[2] == 0xFF.toByte() -> "image/jpeg"
            else -> null
        }
    }

    internal fun detectAudioFormat(header: ByteArray, contentType: String?): AudioFormat {
        if (header.size >= 3 &&
            header[0] == 'I'.code.toByte() &&
            header[1] == 'D'.code.toByte() &&
            header[2] == '3'.code.toByte()
        ) {
            return AudioFormat("mp3", "audio/mpeg")
        }
        if (header.size >= 2 &&
            (header[0].toInt() and 0xFF) == 0xFF &&
            (header[1].toInt() and 0xE0) == 0xE0
        ) {
            return AudioFormat("mp3", "audio/mpeg")
        }
        if (header.size >= 4 &&
            header[0] == 'f'.code.toByte() &&
            header[1] == 'L'.code.toByte() &&
            header[2] == 'a'.code.toByte() &&
            header[3] == 'C'.code.toByte()
        ) {
            return AudioFormat("flac", "audio/flac")
        }
        if (header.size >= 4 &&
            header[0] == 'O'.code.toByte() &&
            header[1] == 'g'.code.toByte() &&
            header[2] == 'g'.code.toByte() &&
            header[3] == 'S'.code.toByte()
        ) {
            return AudioFormat("ogg", "audio/ogg")
        }
        if (header.size >= 8 &&
            header[4] == 'f'.code.toByte() &&
            header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() &&
            header[7] == 'p'.code.toByte()
        ) {
            return AudioFormat("m4a", "audio/mp4")
        }
        if (header.size >= 4 &&
            (header[0].toInt() and 0xFF) == 0x1A &&
            (header[1].toInt() and 0xFF) == 0x45 &&
            (header[2].toInt() and 0xFF) == 0xDF &&
            (header[3].toInt() and 0xFF) == 0xA3
        ) {
            return AudioFormat("webm", "audio/webm")
        }
        val cleanCt = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)
        if (cleanCt != null && (cleanCt.startsWith("text/") || cleanCt.contains("json") || cleanCt.contains("xml"))) {
            error("invalid_audio_response")
        }
        val prefix = header.take(16).toByteArray().toString(Charsets.US_ASCII).trimStart().lowercase(Locale.ROOT)
        if (prefix.startsWith("<!doctype") || prefix.startsWith("<html") || prefix.startsWith("{\"error\"")) {
            error("invalid_audio_response")
        }
        return when (cleanCt) {
            "audio/mpeg", "audio/mp3" -> AudioFormat("mp3", "audio/mpeg")
            "audio/flac" -> AudioFormat("flac", "audio/flac")
            "audio/ogg", "application/ogg" -> AudioFormat("ogg", "audio/ogg")
            "audio/webm" -> AudioFormat("webm", "audio/webm")
            "audio/mp4", "audio/m4a", "audio/x-m4a", "audio/aac" -> AudioFormat("m4a", "audio/mp4")
            else -> error("unsupported_audio_format")
        }
    }

    internal fun computeId3Bounds(file: File): Pair<Long, Long> {
        val len = file.length()
        if (len <= 0L) return 0L to 0L
        var start = 0L
        var end = len
        RandomAccessFile(file, "r").use { raf ->
            val hdr = ByteArray(10)
            while (len - start >= 10L) {
                raf.seek(start)
                if (raf.read(hdr) != 10) break
                if (hdr[0] != 'I'.code.toByte() ||
                    hdr[1] != 'D'.code.toByte() ||
                    hdr[2] != '3'.code.toByte()
                ) {
                    break
                }
                val flags = hdr[5].toInt() and 0xFF
                val size = ((hdr[6].toInt() and 0x7F) shl 21) or
                    ((hdr[7].toInt() and 0x7F) shl 14) or
                    ((hdr[8].toInt() and 0x7F) shl 7) or
                    (hdr[9].toInt() and 0x7F)
                val footer = if ((flags and 0x10) != 0) 10L else 0L
                val total = 10L + size.toLong() + footer
                if (start + total >= end) return 0L to 0L
                start += total
            }
            if (end - start >= 128L) {
                val tail = ByteArray(3)
                raf.seek(end - 128L)
                if (raf.read(tail) == 3 &&
                    tail[0] == 'T'.code.toByte() &&
                    tail[1] == 'A'.code.toByte() &&
                    tail[2] == 'G'.code.toByte()
                ) {
                    end -= 128L
                }
            }
        }
        return start to end
    }

    private fun streamFileRange(file: File, start: Long, end: Long, out: OutputStream) {
        var remaining = (end - start).coerceAtLeast(0L)
        if (remaining == 0L) return
        val buf = ByteArray(IO_BUFFER_SIZE)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val n = raf.read(buf, 0, toRead)
                if (n <= 0) break
                out.write(buf, 0, n)
                remaining -= n
            }
        }
    }

    private fun readHeaderBytes(file: File, count: Int = 16): ByteArray {
        val out = ByteArray(minOf(count.toLong(), file.length()).toInt())
        if (out.isEmpty()) return out
        FileInputStream(file).use { input ->
            var offset = 0
            while (offset < out.size) {
                val n = input.read(out, offset, out.size - offset)
                if (n <= 0) break
                offset += n
            }
            return if (offset == out.size) out else out.copyOf(offset)
        }
    }

    private fun fetchCoverArt(rawUrl: String): Pair<ByteArray, String>? {
        if (rawUrl.isBlank()) return null
        val upgraded = upgradeArtworkUrl(rawUrl)
        val url = when {
            isAllowedHost(upgraded, ALLOWED_ARTWORK_HOSTS) -> upgraded
            isAllowedHost(rawUrl, ALLOWED_ARTWORK_HOSTS) -> rawUrl.trim()
            else -> return null
        }
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", APP_UA)
                .build()
            HttpClient.client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val stream = res.body?.byteStream() ?: return@use null
                val out = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                while (true) {
                    val n = stream.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > MAX_ARTWORK_BYTES) return@use null
                    out.write(buf, 0, n)
                }
                val bytes = out.toByteArray()
                val mime = detectImageMime(bytes) ?: return@use null
                bytes to mime
            }
        }.getOrNull()
    }

    private fun encodeSyncsafe(value: Int): ByteArray = byteArrayOf(
        ((value ushr 21) and 0x7F).toByte(),
        ((value ushr 14) and 0x7F).toByte(),
        ((value ushr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte(),
    )

    private fun writeBeInt(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun pushTextFrame(out: ByteArrayOutputStream, id: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val utf16 = trimmed.toByteArray(Charsets.UTF_16LE)
        val payloadLen = 3 + utf16.size
        out.write(id.toByteArray(Charsets.ISO_8859_1))
        writeBeInt(out, payloadLen)
        out.write(0)
        out.write(0)
        out.write(0x01) // UTF-16 with BOM
        out.write(0xFF)
        out.write(0xFE)
        out.write(utf16)
    }

    private fun buildId3v23Tag(
        title: String,
        artist: String,
        album: String,
        cover: Pair<ByteArray, String>?,
    ): ByteArray {
        val frames = ByteArrayOutputStream()
        pushTextFrame(frames, "TIT2", title)
        pushTextFrame(frames, "TPE1", artist)
        pushTextFrame(frames, "TALB", album)
        if (cover != null) {
            val (imgBytes, mime) = cover
            val mimeBytes = mime.toByteArray(Charsets.ISO_8859_1)
            val payloadLen = 1 + mimeBytes.size + 1 + 1 + 1 + imgBytes.size
            frames.write("APIC".toByteArray(Charsets.ISO_8859_1))
            writeBeInt(frames, payloadLen)
            frames.write(0)
            frames.write(0)
            frames.write(0x00) // ISO-8859-1
            frames.write(mimeBytes)
            frames.write(0x00)
            frames.write(0x03) // Front cover
            frames.write(0x00) // Empty description
            frames.write(imgBytes)
        }
        val frameBytes = frames.toByteArray()
        val tag = ByteArrayOutputStream(10 + frameBytes.size)
        tag.write("ID3".toByteArray(Charsets.ISO_8859_1))
        tag.write(0x03) // ID3v2.3
        tag.write(0x00)
        tag.write(0x00)
        tag.write(encodeSyncsafe(frameBytes.size))
        tag.write(frameBytes)
        return tag.toByteArray()
    }

    private fun saveToMediaStore(
        context: Context,
        videoId: String,
        displayName: String,
        mimeType: String,
        writeBody: (OutputStream) -> Unit,
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val relativePath = "${Environment.DIRECTORY_MUSIC}/$FOLDER_NAME/"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/$FOLDER_NAME")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("media_store_insert_failed")
            try {
                resolver.openOutputStream(uri)?.use(writeBody)
                    ?: error("media_store_open_failed")
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                // Only remove any previous duplicate AFTER the new file is safely committed
                val newId = runCatching { ContentUris.parseId(uri) }.getOrNull()
                if (newId != null) {
                    runCatching {
                        resolver.delete(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            "${MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${MediaStore.Audio.Media.RELATIVE_PATH} = ? AND ${MediaStore.Audio.Media._ID} != ?",
                            arrayOf(displayName, relativePath, newId.toString()),
                        )
                    }
                }
                DownloadedLibrary.register(context, videoId, uri.toString(), displayName)
                return displayName
            } catch (e: Throwable) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                FOLDER_NAME,
            )
            if (!dir.exists() && !dir.mkdirs()) {
                error("storage_dir_create_failed")
            }
            val outFile = File(dir, displayName)
            val partFile = File(dir, ".${displayName}.${System.nanoTime()}.part")
            try {
                FileOutputStream(partFile).use(writeBody)
                if (outFile.exists() && !outFile.delete()) {
                    // On some OEMs renameTo overwrites directly even if delete fails
                }
                if (!partFile.renameTo(outFile)) {
                    partFile.copyTo(outFile, overwrite = true)
                    partFile.delete()
                }
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(outFile.absolutePath),
                    arrayOf(mimeType),
                    null,
                )
                DownloadedLibrary.register(context, videoId, android.net.Uri.fromFile(outFile).toString(), outFile.name)
                return outFile.name
            } catch (e: Throwable) {
                runCatching { partFile.delete() }
                throw e
            }
        }
    }

    private suspend fun downloadDirectToFile(
        url: String,
        userAgent: String,
        destFile: File,
        onProgress: (Int) -> Unit,
    ): String? {
        val ctx = currentCoroutineContext()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .build()
        var activeCall: okhttp3.Call? = null
        val handle = ctx[Job]?.invokeOnCompletion { cause ->
            if (cause != null) activeCall?.cancel()
        }
        try {
            HttpClient.executeWithAllowedRedirects(
                initialRequest = req,
                isAllowedUrl = { isAllowedHost(it, ALLOWED_REPLACEMENT_HOSTS) },
                onCallCreated = { activeCall = it },
            ).use { res ->
                if (!res.isSuccessful) error("http_${res.code}")
                val body = res.body ?: error("empty_body")
                val contentType = res.header("Content-Type")
                val total = body.contentLength()
                if (total > MAX_AUDIO_BYTES) error("file_too_large")
                val buf = ByteArray(IO_BUFFER_SIZE)
                var received = 0L
                var lastPct = -1
                body.byteStream().use { input ->
                    FileOutputStream(destFile).use { output ->
                        while (true) {
                            ctx.ensureActive()
                            val n = input.read(buf)
                            if (n <= 0) break
                            received += n
                            if (received > MAX_AUDIO_BYTES) error("file_too_large")
                            output.write(buf, 0, n)
                            if (total > 0L) {
                                val pct = ((received * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                }
                if (received == 0L) error("empty_download")
                return contentType
            }
        } finally {
            handle?.dispose()
        }
    }

    private suspend fun downloadChunkedToFile(
        url: String,
        userAgent: String,
        destFile: File,
        onProgress: (Int) -> Unit,
    ): String {
        val ctx = currentCoroutineContext()
        var pos = 0L
        var total = -1L
        var mime = "audio/mp4"
        var lastPct = -1
        val buf = ByteArray(IO_BUFFER_SIZE)
        FileOutputStream(destFile).use { output ->
            while (total < 0L || pos < total) {
                ctx.ensureActive()
                val end = if (total > 0L) (pos + CHUNK_SIZE - 1L).coerceAtMost(total - 1L) else (pos + CHUNK_SIZE - 1L)
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", userAgent)
                    .header("Range", "bytes=$pos-$end")
                    .build()
                var activeCall: okhttp3.Call? = null
                val handle = ctx[Job]?.invokeOnCompletion { cause ->
                    if (cause != null) activeCall?.cancel()
                }
                try {
                    HttpClient.executeWithAllowedRedirects(
                        initialRequest = req,
                        isAllowedUrl = { u ->
                            val host = runCatching { URI(u).host?.lowercase(Locale.ROOT) }.getOrNull() ?: ""
                            host == "googlevideo.com" || host.endsWith(".googlevideo.com") ||
                                host == "gvt1.com" || host.endsWith(".gvt1.com")
                        },
                        onCallCreated = { activeCall = it },
                    ).use { res ->
                        if (!res.isSuccessful) error("http_${res.code}")
                        if (pos > 0L && res.code != 206) {
                            error("range_not_supported_http_${res.code}")
                        }
                        if (res.code == 206) {
                            val cr = res.header("Content-Range")
                            val match = cr?.let { contentRangeRegex.find(it.trim()) }
                            if (match != null) {
                                val rangeStart = match.groupValues[1].toLongOrNull()
                                if (rangeStart != null && rangeStart != pos) {
                                    error("unexpected_range_start")
                                }
                                val rangeTotal = match.groupValues[3].toLongOrNull()
                                if (total < 0L && rangeTotal != null && rangeTotal > 0L) {
                                    total = rangeTotal
                                }
                            } else if (pos > 0L) {
                                error("missing_content_range")
                            }
                        }
                        if (pos == 0L) {
                            res.header("Content-Type")?.substringBefore(';')?.trim()
                                ?.takeIf { it.startsWith("audio/") }
                                ?.let { mime = it }
                            if (res.code == 200) {
                                val cl = res.body?.contentLength() ?: -1L
                                if (cl > MAX_AUDIO_BYTES) error("file_too_large")
                                total = cl
                            } else if (total > MAX_AUDIO_BYTES) {
                                error("file_too_large")
                            }
                        }
                        val body = res.body ?: error("empty_body")
                        var got = 0L
                        body.byteStream().use { input ->
                            while (true) {
                                ctx.ensureActive()
                                val n = input.read(buf)
                                if (n <= 0) break
                                got += n
                                if (pos + got > MAX_AUDIO_BYTES) error("file_too_large")
                                output.write(buf, 0, n)
                            }
                        }
                        if (got == 0L) {
                            if (pos == 0L) error("empty_download")
                            return mime
                        }
                        pos += got
                        if (res.code == 200) {
                            onProgress(100)
                            return mime
                        }
                        if (total < 0L && got < CHUNK_SIZE) {
                            // Server returned Content-Range: .../* and fewer bytes than requested -> EOF
                            onProgress(100)
                            return mime
                        }
                        if (total > 0L) {
                            val pct = ((pos * 100L) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                } finally {
                    handle?.dispose()
                }
            }
        }
        return mime
    }

    suspend fun downloadTrack(
        context: Context,
        track: Track,
        uncutEnabled: Boolean,
        cookie: String?,
        onState: (TrackDownloadState) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        val tmpDir = File(context.cacheDir, "downloads_tmp").apply { mkdirs() }
        val cutoff = System.currentTimeMillis() - 60L * 60L * 1000L
        tmpDir.listFiles()?.forEach { old ->
            if (old.isFile && old.name.startsWith("bm_dl_") && old.lastModified() < cutoff) {
                runCatching { old.delete() }
            }
        }
        val tmpFile = File.createTempFile("bm_dl_", ".tmp", tmpDir)
        try {
            val isRemoved = UncutClient.isRemovedTrackId(track.videoId)
            val uncutUrl = if (isRemoved || uncutEnabled) {
                UncutClient.findUrl(context, track)
            } else {
                null
            }
            val isUncut = !uncutUrl.isNullOrBlank() && isAllowedHost(uncutUrl, ALLOWED_REPLACEMENT_HOSTS)
            if (isRemoved && !isUncut) error("stream_unavailable")
            onState(TrackDownloadState.Downloading(0, isUncut))

            val base = sanitizeFileName(
                listOf(track.artist, track.title).filter { it.isNotBlank() }.joinToString(" - ").ifBlank { track.videoId },
            )

            val fileName = if (isUncut) {
                val contentType = downloadDirectToFile(uncutUrl, APP_UA, tmpFile) { pct ->
                    onState(TrackDownloadState.Downloading((pct * 90) / 100, true))
                }
                val header = readHeaderBytes(tmpFile, 16)
                val fmt = detectAudioFormat(header, contentType)
                if (fmt.extension == "mp3") {
                    val cover = fetchCoverArt(track.artworkUrl)
                    val (cleanStart, cleanEnd) = computeId3Bounds(tmpFile)
                    val id3 = buildId3v23Tag(track.title, track.artist, track.album, cover)
                    saveToMediaStore(context, track.videoId, "$base.mp3", "audio/mpeg") { out ->
                        out.write(id3)
                        streamFileRange(tmpFile, cleanStart, cleanEnd, out)
                    }
                } else {
                    saveToMediaStore(context, track.videoId, "$base.${fmt.extension}", fmt.mimeType) { out ->
                        streamFileRange(tmpFile, 0L, tmpFile.length(), out)
                    }
                }
            } else {
                val candidates = InnerTubeClient.resolveAudioStreamCandidates(track.videoId, cookie)
                if (candidates.isEmpty()) error("stream_unavailable")
                var lastErr: Throwable? = null
                var mime: String? = null
                for (cand in candidates) {
                    try {
                        mime = downloadChunkedToFile(cand.url, cand.userAgent, tmpFile) { pct ->
                            onState(TrackDownloadState.Downloading(pct, false))
                        }
                        lastErr = null
                        break
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (err: Throwable) {
                        lastErr = err
                    }
                }
                if (lastErr != null || mime == null) {
                    throw lastErr ?: IllegalStateException("stream_unavailable")
                }
                val header = readHeaderBytes(tmpFile, 16)
                val detected = detectAudioFormat(header, mime)
                saveToMediaStore(context, track.videoId, "$base.${detected.extension}", detected.mimeType) { out ->
                    streamFileRange(tmpFile, 0L, tmpFile.length(), out)
                }
            }

            onState(TrackDownloadState.Done(fileName, isUncut))
            Result.success(fileName)
        } catch (ce: CancellationException) {
            throw ce
        } catch (err: Throwable) {
            onState(TrackDownloadState.Error(err.message ?: "download_error"))
            Result.failure(err)
        } finally {
            runCatching { tmpFile.delete() }
        }
    }
}
