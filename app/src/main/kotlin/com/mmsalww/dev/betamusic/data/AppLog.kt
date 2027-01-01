package com.mmsalww.dev.betamusic.data

import android.content.Context
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.FileOutputStream

object AppLog {
    private const val TAG = "BetaLog"
    private const val MAX_BYTES = 256 * 1024L
    private val startMs = SystemClock.elapsedRealtime()
    @Volatile private var logFile: File? = null
    private val lock = Any()

    fun init(context: Context) {
        runCatching {
            val dir = context.getExternalFilesDir(null) ?: context.filesDir
            val f = File(dir, "latest.log")
            f.writeText("")
            logFile = f
            i("APP", "latest.log initialized at ${f.absolutePath}")
        }
    }

    fun i(scope: String, msg: String) {
        val elapsed = SystemClock.elapsedRealtime() - startMs
        val line = "[%8dms] [%s] %s".format(java.util.Locale.ROOT, elapsed, scope, msg)
        Log.i(TAG, line)
        val f = logFile ?: return
        runCatching {
            synchronized(lock) {
                val append = f.length() < MAX_BYTES
                FileOutputStream(f, append).use { out ->
                    out.write((line + "\n").toByteArray(Charsets.UTF_8))
                }
            }
        }
    }
}
