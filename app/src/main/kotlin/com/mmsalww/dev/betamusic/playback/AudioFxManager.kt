package com.mmsalww.dev.betamusic.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.util.Log

data class AudioFxConfig(
    val eqEnabled: Boolean = false,
    val preset: String = "default",
    val bandsMb: List<Int> = emptyList(),
    val bassBoostStrength: Int = 0,
    val loudnessNormEnabled: Boolean = false,
)

object AudioFxBridge {
    @Volatile var config: AudioFxConfig = AudioFxConfig()
    @Volatile var onConfigUpdated: ((AudioFxConfig) -> Unit)? = null

    fun update(newConfig: AudioFxConfig) {
        config = newConfig
        onConfigUpdated?.invoke(newConfig)
    }
}

class AudioFxManager {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudness: LoudnessEnhancer? = null
    private var boundSessionId: Int = 0

    fun attachSession(audioSessionId: Int, cfg: AudioFxConfig) {
        if (audioSessionId <= 0) return
        if (audioSessionId != boundSessionId) {
            release()
            boundSessionId = audioSessionId
            runCatching { equalizer = Equalizer(0, audioSessionId) }
                .onFailure { Log.w("BetterMusicFx", "Equalizer unavailable: ${it.message}") }
            runCatching { bassBoost = BassBoost(0, audioSessionId) }
                .onFailure { Log.w("BetterMusicFx", "BassBoost unavailable: ${it.message}") }
            runCatching { loudness = LoudnessEnhancer(audioSessionId) }
                .onFailure { Log.w("BetterMusicFx", "LoudnessEnhancer unavailable: ${it.message}") }
        }
        applyConfig(cfg)
    }

    fun applyConfig(cfg: AudioFxConfig) {
        equalizer?.let { eq ->
            runCatching {
                eq.enabled = cfg.eqEnabled
                if (cfg.eqEnabled) {
                    val range = eq.bandLevelRange
                    val minMb = range.getOrElse(0) { -1500 }.toInt()
                    val maxMb = range.getOrElse(1) { 1500 }.toInt()
                    val numBands = eq.numberOfBands.toInt()
                    val baseGains = if ((cfg.preset == "custom" || cfg.preset.startsWith("user:")) && cfg.bandsMb.isNotEmpty()) {
                        interpolateGains(cfg.bandsMb.map { it.toFloat() }.toFloatArray(), numBands)
                    } else {
                        presetGains(cfg.preset, numBands)
                    }
                    // Add punchy sub-bass lift & subtle mid-scoop from Bass Boost slider so it never sounds flat
                    val bbFrac = (cfg.bassBoostStrength.coerceIn(0, 1000)) / 1000f
                    val bassLift = if (bbFrac > 0f) {
                        interpolateGains(
                            floatArrayOf(480f * bbFrac, 180f * bbFrac, -120f * bbFrac, 0f, 60f * bbFrac),
                            numBands,
                        )
                    } else {
                        IntArray(numBands)
                    }
                    for (band in 0 until numBands) {
                        val level = (baseGains[band] + bassLift[band]).coerceIn(minMb, maxMb).toShort()
                        eq.setBandLevel(band.toShort(), level)
                    }
                }
            }
        }
        bassBoost?.let { bb ->
            runCatching {
                val strength = cfg.bassBoostStrength.coerceIn(0, 1000).toShort()
                bb.enabled = cfg.eqEnabled && strength > 0
                if (bb.strengthSupported && strength > 0) {
                    bb.setStrength(strength)
                }
            }
        }
        loudness?.let { le ->
            runCatching {
                le.enabled = cfg.loudnessNormEnabled
                if (cfg.loudnessNormEnabled) {
                    le.setTargetGain(350) // gentle +3.5 dB loudness normalization boost
                }
            }
        }
    }

    private fun interpolateGains(base: FloatArray, bands: Int): IntArray {
        if (bands <= 0 || base.isEmpty()) return IntArray(0)
        return IntArray(bands) { i ->
            val pos = if (bands == 1) 0f else (i.toFloat() / (bands - 1)) * (base.size - 1)
            val lo = pos.toInt().coerceIn(0, base.lastIndex)
            val hi = (lo + 1).coerceIn(0, base.lastIndex)
            val frac = pos - lo
            (base[lo] * (1f - frac) + base[hi] * frac).toInt()
        }
    }

    private fun presetGains(preset: String, bands: Int): IntArray {
        val base = when (preset) {
            // Deep sub-bass punch, controlled upper bass, scooped mud, crisp presence
            "bass" -> floatArrayOf(850f, 350f, -200f, 50f, 200f)
            "vocal" -> floatArrayOf(-200f, -100f, 450f, 400f, 100f)
            "rock" -> floatArrayOf(450f, 200f, -150f, 300f, 500f)
            "electronic" -> floatArrayOf(650f, 250f, -180f, 250f, 600f)
            else -> floatArrayOf(0f, 0f, 0f, 0f, 0f)
        }
        return interpolateGains(base, bands)
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudness?.release() }
        equalizer = null
        bassBoost = null
        loudness = null
        boundSessionId = 0
    }
}
