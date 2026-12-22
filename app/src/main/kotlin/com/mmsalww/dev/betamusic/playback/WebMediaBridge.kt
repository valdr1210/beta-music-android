package com.mmsalww.dev.betamusic.playback

import com.mmsalww.dev.betamusic.data.Track

data class WebMediaSnapshot(
    val active: Boolean = false,
    val track: Track? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isLiked: Boolean = false,
)

object WebMediaBridge {
    @Volatile var onPlayPause: (() -> Unit)? = null
    @Volatile var onNext: (() -> Unit)? = null
    @Volatile var onPrevious: (() -> Unit)? = null
    @Volatile var onSeek: ((Long) -> Unit)? = null
    @Volatile var onToggleLike: (() -> Unit)? = null

    @Volatile var onStateUpdated: ((WebMediaSnapshot) -> Unit)? = null
    @Volatile var currentSnapshot: WebMediaSnapshot = WebMediaSnapshot()

    fun publish(snapshot: WebMediaSnapshot) {
        currentSnapshot = snapshot
        onStateUpdated?.invoke(snapshot)
    }

    fun clearCallbacks() {
        onPlayPause = null
        onNext = null
        onPrevious = null
        onSeek = null
        onToggleLike = null
    }
}
