package com.mmsalww.dev.betamusic.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.mmsalww.dev.betamusic.MainActivity
import com.mmsalww.dev.betamusic.R
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import java.io.File

@OptIn(UnstableApi::class)
class MusicService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var webBridgePlayer: WebBridgePlayer? = null
    private var audioCache: SimpleCache? = null
    private var lastLiked: Boolean = false

    companion object {
        const val ACTION_TOGGLE_LIKE = "com.mmsalww.dev.betamusic.ACTION_TOGGLE_LIKE"
        @Volatile
        private var sharedAudioCache: SimpleCache? = null

        @Synchronized
        private fun getOrCreateCache(context: android.content.Context): SimpleCache {
            sharedAudioCache?.let { return it }
            val dir = File(context.cacheDir, "audio_cache")
            val maxCacheBytes = 100L * 1024L * 1024L // 100 MB LRU audio cache
            val created = SimpleCache(
                dir,
                LeastRecentlyUsedCacheEvictor(maxCacheBytes),
                StandaloneDatabaseProvider(context.applicationContext),
            )
            sharedAudioCache = created
            return created
        }
    }

    override fun onCreate() {
        super.onCreate()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
            .setAllowCrossProtocolRedirects(false)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(10_000)

        val cache = getOrCreateCache(this)
        audioCache = cache

        val cacheFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(httpFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        exoPlayer = exo

        val bridge = WebBridgePlayer(Looper.getMainLooper())
        webBridgePlayer = bridge

        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val likeCommand = SessionCommand(ACTION_TOGGLE_LIKE, Bundle.EMPTY)

        val session = MediaSession.Builder(this, exo)
            .setSessionActivity(pendingIntent)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult {
                    val isTrusted = controller.packageName == packageName ||
                        controller.packageName == "com.android.systemui" ||
                        session.isMediaNotificationController(controller)
                    val cmds = if (isTrusted) {
                        MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                            .buildUpon()
                            .add(likeCommand)
                            .build()
                    } else {
                        MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    }
                    return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(cmds)
                        .build()
                }

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (customCommand.customAction == ACTION_TOGGLE_LIKE) {
                        WebMediaBridge.onToggleLike?.invoke()
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    return super.onCustomCommand(session, controller, customCommand, args)
                }
            })
            .build()
        mediaSession = session
        updateLikeButton(liked = false)

        val mainHandler = android.os.Handler(Looper.getMainLooper())
        WebMediaBridge.onStateUpdated = { snap ->
            mainHandler.post {
                val s = mediaSession ?: return@post
                if (snap.active && snap.track != null) {
                    if (s.player !== bridge) {
                        s.player = bridge
                    }
                    bridge.updateSnapshot(snap)
                } else {
                    exoPlayer?.let { p ->
                        if (s.player !== p) {
                            s.player = p
                        }
                    }
                }
                if (snap.isLiked != lastLiked) {
                    lastLiked = snap.isLiked
                    updateLikeButton(snap.isLiked)
                }
            }
        }
    }

    private fun updateLikeButton(liked: Boolean) {
        val likeButton = CommandButton.Builder()
            .setDisplayName(if (liked) "Liked" else "Like")
            .setSessionCommand(SessionCommand(ACTION_TOGGLE_LIKE, Bundle.EMPTY))
            .setIconResId(if (liked) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline)
            .build()
        mediaSession?.setCustomLayout(listOf(likeButton))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onDestroy() {
        WebMediaBridge.onStateUpdated = null
        mediaSession?.release()
        mediaSession = null
        exoPlayer?.release()
        exoPlayer = null
        webBridgePlayer = null
        audioCache = null
        super.onDestroy()
    }
}

@OptIn(UnstableApi::class)
private class WebBridgePlayer(looper: Looper) : SimpleBasePlayer(looper) {
    private var snapshot: WebMediaSnapshot = WebMediaSnapshot()

    fun updateSnapshot(newSnapshot: WebMediaSnapshot) {
        snapshot = newSnapshot
        invalidateState()
    }

    override fun getState(): State {
        val snap = snapshot
        val track = snap.track
        val commands = Player.Commands.Builder()
            .addAll(
                Player.COMMAND_PLAY_PAUSE,
                Player.COMMAND_SEEK_TO_NEXT,
                Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_PREVIOUS,
                Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_CURRENT_MEDIA_ITEM,
                Player.COMMAND_GET_METADATA,
                Player.COMMAND_GET_TIMELINE,
            )
            .build()

        val builder = State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(snap.isPlaying, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(
                when {
                    track == null -> Player.STATE_IDLE
                    snap.isBuffering -> Player.STATE_BUFFERING
                    else -> Player.STATE_READY
                },
            )
            .setContentPositionMs(snap.positionMs.coerceAtLeast(0L))

        if (track != null) {
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .setArtworkUri(track.artworkUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
                .build()
            val mediaItem = MediaItem.Builder()
                .setMediaId(track.videoId)
                .setMediaMetadata(metadata)
                .build()
            val itemData = MediaItemData.Builder(track.videoId)
                .setMediaItem(mediaItem)
                .setMediaMetadata(metadata)
                .setDurationUs(
                    if (snap.durationMs > 0L) snap.durationMs * 1000L else C.TIME_UNSET,
                )
                .setIsSeekable(true)
                .build()
            builder.setPlaylist(listOf(itemData))
            builder.setCurrentMediaItemIndex(0)
        }
        return builder.build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady != snapshot.isPlaying) {
            WebMediaBridge.onPlayPause?.invoke()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int,
    ): ListenableFuture<*> {
        when (seekCommand) {
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            -> WebMediaBridge.onNext?.invoke()
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
            -> WebMediaBridge.onPrevious?.invoke()
            else -> if (positionMs >= 0L) {
                WebMediaBridge.onSeek?.invoke(positionMs)
            }
        }
        return Futures.immediateVoidFuture()
    }
}
