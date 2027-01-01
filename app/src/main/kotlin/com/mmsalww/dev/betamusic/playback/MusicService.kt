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
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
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

object StreamHeadersRegistry {
    private const val MAX_ENTRIES = 64
    private val userAgents = object : LinkedHashMap<String, String>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > MAX_ENTRIES
    }

    @Synchronized
    fun register(uri: String, userAgent: String) {
        if (uri.isNotBlank() && userAgent.isNotBlank()) {
            userAgents[uri] = userAgent
        }
    }

    @Synchronized
    fun getUserAgent(uri: String): String? = userAgents[uri]
}

@OptIn(UnstableApi::class)
class MusicService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var webBridgePlayer: WebBridgePlayer? = null
    private var audioCache: SimpleCache? = null
    private val audioFx = AudioFxManager()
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

        val defaultUserAgent =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(defaultUserAgent)
            .setAllowCrossProtocolRedirects(false)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)

        val resolvingFactory = ResolvingDataSource.Factory(httpFactory) { dataSpec ->
            val ua = StreamHeadersRegistry.getUserAgent(dataSpec.uri.toString())
            if (ua != null) {
                dataSpec.buildUpon()
                    .setHttpRequestHeaders(dataSpec.httpRequestHeaders + ("User-Agent" to ua))
                    .build()
            } else {
                dataSpec
            }
        }

        val cache = getOrCreateCache(this)
        audioCache = cache

        val localDataSourceFactory = DefaultDataSource.Factory(this, resolvingFactory)
        val cacheFactory = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(resolvingFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        // Route local content:// and file:// downloads directly to DefaultDataSource
        // (bypasses SimpleCache: zero disk duplication, zero cache-key collision with YT streams)
        val routingFactory = DataSource.Factory {
            RoutingLocalOrCacheDataSource(
                localDelegate = localDataSourceFactory.createDataSource(),
                networkDelegate = cacheFactory.createDataSource(),
            )
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000, // minBufferMs
                60_000, // maxBufferMs
                1_500,  // bufferForPlaybackMs
                3_000,  // bufferForPlaybackAfterRebufferMs
            )
            .build()

        val loadErrorPolicy = object : DefaultLoadErrorHandlingPolicy() {
            override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                val cause = loadErrorInfo.exception
                if (cause is HttpDataSource.InvalidResponseCodeException) {
                    val code = cause.responseCode
                    if (code == 403 || code == 404 || code == 410) {
                        return C.TIME_UNSET // Fail fast instead of wasting ~8-10s retrying HTTP 403
                    }
                }
                return super.getRetryDelayMsFor(loadErrorInfo)
            }
        }

        val exo = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(routingFactory)
                    .setLoadErrorHandlingPolicy(loadErrorPolicy),
            )
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true,
            )
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                audioFx.attachSession(audioSessionId, AudioFxBridge.config)
            }
        })
        if (exo.audioSessionId > 0) {
            audioFx.attachSession(exo.audioSessionId, AudioFxBridge.config)
        }
        AudioFxBridge.onConfigUpdated = { cfg ->
            val run = {
                if (exoPlayer != null) {
                    exoPlayer?.audioSessionId?.takeIf { it > 0 }?.let { sid ->
                        audioFx.attachSession(sid, cfg)
                    } ?: audioFx.applyConfig(cfg)
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) run() else android.os.Handler(Looper.getMainLooper()).post(run)
        }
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
                    val isTrusted = controller.uid == android.os.Process.myUid() ||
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
                    val isTrusted = controller.uid == android.os.Process.myUid() ||
                        session.isMediaNotificationController(controller)
                    if (!isTrusted) {
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
                    }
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
        val applySnapshot: (WebMediaSnapshot) -> Unit = { snap ->
            val run = {
                val s = mediaSession
                if (s != null) {
                    var playerSwapped = false
                    if (snap.active && snap.track != null) {
                        bridge.updateSnapshot(snap)
                        if (s.player !== bridge) {
                            // Synchronously silence & clear ExoPlayer before handing session to WebBridgePlayer
                            exoPlayer?.let { p ->
                                p.pause()
                                p.stop()
                                p.clearMediaItems()
                            }
                            s.player = bridge
                            playerSwapped = true
                        }
                    } else {
                        exoPlayer?.let { p ->
                            if (s.player !== p) {
                                s.player = p
                                playerSwapped = true
                            }
                        }
                    }
                    if (snap.isLiked != lastLiked || playerSwapped) {
                        lastLiked = snap.isLiked
                        updateLikeButton(snap.isLiked)
                    }
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) run() else mainHandler.post(run)
        }
        WebMediaBridge.onStateUpdated = applySnapshot
        // Replay any snapshot published before MusicService finished onCreate()
        val initialSnap = WebMediaBridge.currentSnapshot
        if (initialSnap.active && initialSnap.track != null) {
            applySnapshot(initialSnap)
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
        AudioFxBridge.onConfigUpdated = null
        audioFx.release()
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
private class RoutingLocalOrCacheDataSource(
    private val localDelegate: DataSource,
    private val networkDelegate: DataSource,
) : DataSource {
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        localDelegate.addTransferListener(transferListener)
        networkDelegate.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val scheme = dataSpec.uri.scheme?.lowercase()
        val chosen = if (scheme == "content" || scheme == "file") localDelegate else networkDelegate
        active = chosen
        return chosen.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
    }

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        active?.responseHeaders ?: emptyMap()

    override fun close() {
        val cur = active
        active = null
        cur?.close()
    }
}

@OptIn(UnstableApi::class)
private class WebBridgePlayer(looper: Looper) : SimpleBasePlayer(looper) {
    private var snapshot: WebMediaSnapshot = WebMediaSnapshot()
    private var lastInvalidatedAtMs: Long = 0L

    fun updateSnapshot(newSnapshot: WebMediaSnapshot) {
        val prev = snapshot
        snapshot = newSnapshot
        val now = android.os.SystemClock.elapsedRealtime()
        val meaningfulChange =
            prev.active != newSnapshot.active ||
                prev.track?.videoId != newSnapshot.track?.videoId ||
                prev.track?.title != newSnapshot.track?.title ||
                prev.track?.artist != newSnapshot.track?.artist ||
                prev.track?.artworkUrl != newSnapshot.track?.artworkUrl ||
                prev.isPlaying != newSnapshot.isPlaying ||
                prev.isBuffering != newSnapshot.isBuffering ||
                prev.durationMs != newSnapshot.durationMs ||
                prev.isLiked != newSnapshot.isLiked
        val expectedPos = if (prev.isPlaying) {
            prev.positionMs + (now - lastInvalidatedAtMs).coerceAtLeast(0L)
        } else {
            prev.positionMs
        }
        val posDrifted = kotlin.math.abs(newSnapshot.positionMs - expectedPos) > 1500L
        if (meaningfulChange || posDrifted || lastInvalidatedAtMs == 0L) {
            lastInvalidatedAtMs = now
            invalidateState()
        }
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

        val wantPlay = snap.isPlaying || (track != null && snap.isBuffering)
        val posSupplier = PositionSupplier.getExtrapolating(
            snap.positionMs.coerceAtLeast(0L),
            if (snap.isPlaying) 1f else 0f,
        )

        val builder = State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(wantPlay, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(
                when {
                    track == null -> Player.STATE_IDLE
                    snap.isBuffering -> Player.STATE_BUFFERING
                    else -> Player.STATE_READY
                },
            )
            .setContentPositionMs(posSupplier)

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
        val effectiveWantPlay = snapshot.isPlaying || (snapshot.track != null && snapshot.isBuffering)
        if (playWhenReady != effectiveWantPlay) {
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
