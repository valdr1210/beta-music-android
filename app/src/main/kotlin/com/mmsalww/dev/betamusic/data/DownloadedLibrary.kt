package com.mmsalww.dev.betamusic.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object DownloadedLibrary {
    private const val PREFS_NAME = "bm_downloads_index"
    private const val KEY_PREFIX = "uri_"
    private const val FOLDER_NAME = "Beta Music"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun register(context: Context, videoId: String, uri: String, fileName: String) {
        if (videoId.isBlank() || uri.isBlank()) return
        val p = prefs(context)
        p.edit().putString("$KEY_PREFIX$videoId", uri).putString("fn_$fileName", videoId).apply()
        scannedUriByFileName[fileName] = uri
    }

    fun unregister(context: Context, videoId: String, fileName: String? = null) {
        val e = prefs(context).edit()
        if (videoId.isNotBlank()) e.remove("$KEY_PREFIX$videoId")
        if (!fileName.isNullOrBlank()) e.remove("fn_$fileName")
        e.apply()
    }

    private val scannedUriByFileName = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun findLocalUri(context: Context, videoId: String): String? {
        if (videoId.isBlank()) return null
        if (videoId.startsWith("local:")) {
            val fileName = videoId.removePrefix("local:")
            val uri = scannedUriByFileName[fileName] ?: return null
            return if (isUriReadable(context, uri)) uri else null
        }
        val saved = prefs(context).getString("$KEY_PREFIX$videoId", null)?.takeIf { it.isNotBlank() }
            ?: return null
        return if (isUriReadable(context, saved)) {
            saved
        } else {
            prefs(context).edit().remove("$KEY_PREFIX$videoId").apply()
            null
        }
    }

    private fun isUriReadable(context: Context, rawUri: String): Boolean {
        return runCatching {
            val uri = Uri.parse(rawUri)
            when (uri.scheme?.lowercase(Locale.ROOT)) {
                "file" -> uri.path?.let { File(it).let { f -> f.isFile && f.length() > 0L } } ?: false
                "content" -> context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize != 0L } ?: false
                else -> false
            }
        }.getOrDefault(false)
    }

    suspend fun scan(context: Context): List<DownloadedTrack> = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        val p = prefs(app)
        val out = mutableListOf<DownloadedTrack>()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.RELATIVE_PATH,
            )
            val selection = "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?"
            val args = arrayOf("%$FOLDER_NAME%")
            runCatching {
                app.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    selection,
                    args,
                    "${MediaStore.Audio.Media.DATE_ADDED} DESC",
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                    val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                    val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                    val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                    val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                    val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                    while (cursor.moveToNext()) {
                        val id = cursor.getLong(idCol)
                        val fileName = cursor.getString(nameCol).orEmpty()
                        val rawTitle = cursor.getString(titleCol).orEmpty()
                        val rawArtist = cursor.getString(artistCol).orEmpty()
                        val album = cursor.getString(albumCol).orEmpty()
                        val size = cursor.getLong(sizeCol)
                        val dur = cursor.getLong(durCol)
                        val added = cursor.getLong(addedCol) * 1000L
                        val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString()
                        scannedUriByFileName[fileName] = uri
                        val vid = p.getString("fn_$fileName", null).orEmpty()
                        val (parsedArtist, parsedTitle) = parseFromFileName(fileName)
                        val title = rawTitle.takeIf { it.isNotBlank() && it != "<unknown>" } ?: parsedTitle
                        val artist = rawArtist.takeIf { it.isNotBlank() && it != "<unknown>" } ?: parsedArtist
                        out.add(
                            DownloadedTrack(
                                videoId = vid.ifBlank { "local:$fileName" },
                                title = title,
                                artist = artist,
                                album = album,
                                fileUri = uri,
                                fileName = fileName,
                                sizeBytes = size,
                                durationMs = dur,
                                addedAtMs = added,
                            ),
                        )
                    }
                }
            }
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                FOLDER_NAME,
            )
            if (dir.isDirectory) {
                dir.listFiles()
                    ?.filter { it.isFile && it.length() > 0L }
                    ?.sortedByDescending { it.lastModified() }
                    ?.forEach { file ->
                        val vid = p.getString("fn_${file.name}", null).orEmpty()
                        scannedUriByFileName[file.name] = Uri.fromFile(file).toString()
                        val (parsedArtist, parsedTitle) = parseFromFileName(file.name)
                        out.add(
                            DownloadedTrack(
                                videoId = vid.ifBlank { "local:${file.name}" },
                                title = parsedTitle,
                                artist = parsedArtist,
                                fileUri = Uri.fromFile(file).toString(),
                                fileName = file.name,
                                sizeBytes = file.length(),
                                addedAtMs = file.lastModified(),
                            ),
                        )
                    }
            }
        }
        out
    }

    suspend fun delete(context: Context, track: DownloadedTrack): Boolean = withContext(Dispatchers.IO) {
        val ok = runCatching {
            val uri = Uri.parse(track.fileUri)
            when (uri.scheme?.lowercase(Locale.ROOT)) {
                "content" -> context.contentResolver.delete(uri, null, null) > 0
                "file" -> uri.path?.let { File(it).delete() } ?: false
                else -> false
            }
        }.getOrDefault(false)
        if (ok) {
            unregister(context, track.videoId, track.fileName)
        }
        ok
    }

    private fun parseFromFileName(fileName: String): Pair<String, String> {
        val base = fileName.substringBeforeLast('.')
        val sep = base.indexOf(" - ")
        return if (sep > 0) {
            base.substring(0, sep).trim() to base.substring(sep + 3).trim()
        } else {
            "" to base.trim()
        }
    }
}
