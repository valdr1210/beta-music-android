package com.mmsalww.dev.betamusic.playback

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.util.Log
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.mmsalww.dev.betamusic.data.InnerTubeClient
import com.mmsalww.dev.betamusic.data.LyricLine
import com.mmsalww.dev.betamusic.data.LyricsClient
import com.mmsalww.dev.betamusic.data.SponsorBlockClient
import com.mmsalww.dev.betamusic.data.SponsorSegment
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.data.UncutClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

data class PlaybackState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val queueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lyrics: List<LyricLine> = emptyList(),
    val sleepMinutesLeft: Int? = null,
    val errorMessage: String? = null,
)

class PlayerController(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controller: MediaController? = null
    private var webView: WebView? = null
    private var usingWebFallback: Boolean = false
    private var usingUncutStream: Boolean = false
    private var uncutFailedForId: String? = null
    private var webHasSeenCurrentId: Boolean = false
    private var webPollGeneration: Long = 0L
    private var unexpectedVidStreak: Int = 0
    private var sponsorSegments: List<SponsorSegment> = emptyList()
    private var sleepJob: Job? = null
    private var playJob: Job? = null
    private var lyricsJob: Job? = null
    private var sponsorJob: Job? = null
    private var sponsorEnabled: Boolean = true
    private var sponsorCategories: Set<String> = setOf("sponsor", "selfpromo", "interaction")
    private var lyricsEnabled: Boolean = true
    private var lyricsProvider: String = "auto"
    private var uncutEnabled: Boolean = false
    private var authCookie: String? = null
    private var currentIsLiked: Boolean = false
    private var onToggleLikeCallback: ((Track) -> Unit)? = null
    private var onStartedCallback: ((Track) -> Unit)? = null

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    init {
        WebMediaBridge.onPlayPause = { togglePlayPause() }
        WebMediaBridge.onNext = { skipNext() }
        WebMediaBridge.onPrevious = { skipPrevious() }
        WebMediaBridge.onSeek = { seekTo(it) }
        WebMediaBridge.onToggleLike = {
            _state.value.currentTrack?.let { onToggleLikeCallback?.invoke(it) }
        }
        val token = SessionToken(appContext, ComponentName(appContext, MusicService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        future.addListener(
            {
                controller = runCatching { future.get() }.getOrNull()
                controller?.addListener(
                    object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            if (!usingWebFallback) {
                                _state.value = _state.value.copy(isPlaying = isPlaying)
                            }
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (!usingWebFallback) {
                                _state.value = _state.value.copy(
                                    isBuffering = playbackState == Player.STATE_BUFFERING,
                                )
                                if (playbackState == Player.STATE_ENDED) {
                                    if (_state.value.queue.size > 1) {
                                        skipNext()
                                    } else {
                                        _state.value = _state.value.copy(
                                            isPlaying = false,
                                            isBuffering = false,
                                        )
                                    }
                                }
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            if (usingWebFallback) return
                            Log.e("BetterMusic", "ExoPlayer error: ${error.errorCodeName} ${error.message}", error)
                            val t = _state.value.currentTrack
                            if (t != null && usingUncutStream) {
                                Log.w("BetterMusic", "Uncut stream failed for ${t.videoId}, falling back to YouTube stream")
                                usingUncutStream = false
                                uncutFailedForId = t.videoId
                                playTrack(t, _state.value.queue.ifEmpty { listOf(t) })
                            } else if (t != null) {
                                playViaWebFallback(t)
                            } else {
                                _state.value = _state.value.copy(
                                    isBuffering = false,
                                    isPlaying = false,
                                    errorMessage = "${error.errorCodeName}: ${error.message ?: "error"}",
                                )
                            }
                        }
                    },
                )
            },
            ContextCompat.getMainExecutor(appContext),
        )

        scope.launch {
            while (true) {
                val cur = _state.value
                val active = cur.currentTrack != null && (cur.isPlaying || cur.isBuffering)
                if (active) {
                    if (usingWebFallback && webView != null) {
                        pollWebViewState()
                    } else {
                        val c = controller
                        if (c != null) {
                            val pos = c.currentPosition.coerceAtLeast(0L)
                            val dur = c.duration.takeIf { it > 0L } ?: cur.durationMs
                            _state.value = _state.value.copy(positionMs = pos, durationMs = dur)

                            if (sponsorEnabled && !usingUncutStream && c.isPlaying) {
                                val hit = sponsorSegments.firstOrNull {
                                    it.category in sponsorCategories &&
                                        pos in it.startMs until (it.endMs - 500) &&
                                        (it.category == "outro" || dur <= 0L || it.endMs < dur - 500L)
                                }
                                if (hit != null) {
                                    c.seekTo(hit.endMs)
                                }
                            }
                        }
                    }
                    delay(500)
                } else {
                    delay(1000)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(): WebView {
        webView?.let { return it }
        return WebView(appContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: android.webkit.WebResourceRequest?,
                ): Boolean {
                    val uri = request?.url ?: return true
                    val scheme = uri.scheme?.lowercase(java.util.Locale.ROOT)
                    val host = uri.host?.lowercase(java.util.Locale.ROOT).orEmpty()
                    if (scheme != "https") return true
                    val allowed = host == "music.youtube.com" ||
                        host.endsWith(".youtube.com") ||
                        host.endsWith(".google.com") ||
                        host.endsWith(".gstatic.com")
                    return !allowed
                }
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (!usingWebFallback) {
                        view?.evaluateJavascript(
                            "window.__bm_allow_play = false; if (window.__bm_play_timer) { clearInterval(window.__bm_play_timer); window.__bm_play_timer = null; } var v = document.querySelector('video'); if (v) v.pause();",
                            null,
                        )
                        return
                    }
                    view?.evaluateJavascript(
                        """
                        (function() {
                          if (window.__bm_allow_play === false) return;
                          window.__bm_ended = false;
                          if (window.__bm_play_timer) { clearInterval(window.__bm_play_timer); window.__bm_play_timer = null; }
                          function hook(vid) {
                            if (!vid || vid.__bm_hooked) return;
                            vid.__bm_hooked = true;
                            vid.addEventListener('ended', function() { window.__bm_ended = true; });
                          }
                          var v = document.querySelector('video');
                          if (v && window.__bm_allow_play !== false) { hook(v); v.play().catch(function(){}); }
                          var tries = 0;
                          window.__bm_play_timer = setInterval(function() {
                            if (window.__bm_allow_play === false) { clearInterval(window.__bm_play_timer); window.__bm_play_timer = null; return; }
                            var vid = document.querySelector('video');
                            if (vid) {
                              hook(vid);
                              vid.play().catch(function(){});
                              if (!vid.paused) { clearInterval(window.__bm_play_timer); window.__bm_play_timer = null; }
                            }
                            if (++tries > 20) { clearInterval(window.__bm_play_timer); window.__bm_play_timer = null; }
                          }, 400);
                        })();
                        """.trimIndent(),
                        null,
                    )
                }
            }
            webView = this
        }
    }

    private fun publishWebBridge() {
        val s = _state.value
        WebMediaBridge.publish(
            WebMediaSnapshot(
                active = usingWebFallback && s.currentTrack != null,
                track = s.currentTrack,
                isPlaying = s.isPlaying,
                isBuffering = s.isBuffering,
                positionMs = s.positionMs,
                durationMs = s.durationMs,
                isLiked = currentIsLiked,
            ),
        )
    }

    fun updateLikeState(liked: Boolean, onToggle: (Track) -> Unit) {
        currentIsLiked = liked
        onToggleLikeCallback = onToggle
        publishWebBridge()
    }

    private fun playViaWebFallback(track: Track) {
        playJob?.cancel()
        webPollGeneration += 1L
        unexpectedVidStreak = 0
        Log.d("BetterMusic", "Switching to authenticated WebView fallback for ${track.videoId}")
        usingWebFallback = true
        webHasSeenCurrentId = false
        controller?.stop()
        _state.value = _state.value.copy(
            isBuffering = true,
            isPlaying = false,
            errorMessage = null,
        )
        publishWebBridge()
        val safeId = java.net.URLEncoder.encode(track.videoId, "UTF-8")
        val wv = ensureWebView()
        wv.evaluateJavascript("window.__bm_allow_play = true; window.__bm_ended = false; var v=document.querySelector('video'); if(v) v.pause();", null)
        wv.loadUrl("https://music.youtube.com/watch?v=$safeId")
    }

    private fun pollWebViewState() {
        val wv = webView ?: return
        val pollGen = webPollGeneration
        wv.evaluateJavascript(
            """
            (function() {
              var v = document.querySelector('video');
              if (v && !v.__bm_hooked) {
                v.__bm_hooked = true;
                v.addEventListener('ended', function() { window.__bm_ended = true; });
              }
              var pos = v ? Math.floor((v.currentTime || 0) * 1000) : 0;
              var dur = v ? Math.floor((v.duration || 0) * 1000) : 0;
              var playing = v ? (!v.paused && !v.ended) : false;
              var ended = (v ? !!v.ended : false) || (window.__bm_ended === true);
              var vid = '';
              try {
                vid = new URLSearchParams(location.search).get('v') || '';
              } catch (e) {}
              var ms = (navigator.mediaSession && navigator.mediaSession.metadata) ? navigator.mediaSession.metadata : null;
              var title = (ms && ms.title) ? ms.title : '';
              var artist = (ms && ms.artist) ? ms.artist : '';
              var art = '';
              if (ms && ms.artwork && ms.artwork.length) {
                art = ms.artwork[ms.artwork.length - 1].src || '';
              }
              if (!title) {
                var tEl = document.querySelector('ytmusic-player-bar .title');
                if (tEl) title = (tEl.textContent || '').trim();
              }
              if (!artist) {
                var aEl = document.querySelector('ytmusic-player-bar .byline a') || document.querySelector('ytmusic-player-bar .byline');
                if (aEl) artist = (aEl.textContent || '').trim();
              }
              if (!art) {
                var iEl = document.querySelector('ytmusic-player-bar img.image');
                if (iEl && iEl.src) art = iEl.src;
              }
              return JSON.stringify({ pos: pos, dur: dur, playing: playing, ended: ended, vid: vid, title: title, artist: artist, art: art });
            })();
            """.trimIndent(),
        ) { raw ->
            if (pollGen != webPollGeneration || !usingWebFallback) return@evaluateJavascript
            if (raw.isNullOrBlank() || raw == "null") return@evaluateJavascript
            val decoded = runCatching {
                org.json.JSONTokener(raw).nextValue()?.toString()
            }.getOrNull() ?: return@evaluateJavascript
            val obj = runCatching { JSONObject(decoded) }.getOrNull() ?: return@evaluateJavascript

            val pos = obj.optLong("pos", 0L)
            val dur = obj.optLong("dur", 0L)
            val playing = obj.optBoolean("playing", false)
            val ended = obj.optBoolean("ended", false)
            val vid = obj.optString("vid", "")
            val title = obj.optString("title", "")
            val artist = obj.optString("artist", "")
            val art = obj.optString("art", "")

            val current = _state.value.currentTrack
            if (current != null && vid.isNotBlank()) {
                if (vid == current.videoId) {
                    webHasSeenCurrentId = true
                    unexpectedVidStreak = 0
                } else if (!webHasSeenCurrentId) {
                    // Still on the previous page while WebView navigates to the new track — ignore stale pos/dur.
                    return@evaluateJavascript
                } else {
                    // YouTube Music Web player auto-advanced to a new videoId
                    if (_state.value.queue.size > 1 && _state.value.queue.none { it.videoId == vid }) {
                        unexpectedVidStreak += 1
                        if (unexpectedVidStreak < 2) {
                            return@evaluateJavascript
                        }
                        unexpectedVidStreak = 0
                        wv.evaluateJavascript("window.__bm_ended = false;", null)
                        skipNext()
                        return@evaluateJavascript
                    }
                    unexpectedVidStreak = 0
                    wv.evaluateJavascript("window.__bm_ended = false;", null)
                    val nextTrack = _state.value.queue.firstOrNull { it.videoId == vid } ?: Track(
                        videoId = vid,
                        title = title.ifBlank { current.title },
                        artist = artist.ifBlank { current.artist },
                        artworkUrl = art.ifBlank { current.artworkUrl },
                    )
                    val newIdx = _state.value.queue.indexOfFirst { it.videoId == vid }
                    _state.value = _state.value.copy(
                        currentTrack = nextTrack,
                        queueIndex = if (newIdx >= 0) newIdx else _state.value.queueIndex,
                        positionMs = pos,
                        durationMs = if (dur > 0L) dur else 0L,
                        isPlaying = playing,
                        isBuffering = !playing && pos == 0L,
                        lyrics = emptyList(),
                        errorMessage = null,
                    )
                    onStartedCallback?.invoke(nextTrack)
                    sponsorSegments = emptyList()
                    fetchExtrasForTrack(nextTrack)
                    publishWebBridge()
                    return@evaluateJavascript
                }
            }

            val effDur = if (dur > 0L) dur else _state.value.durationMs
            _state.value = _state.value.copy(
                positionMs = pos,
                durationMs = effDur,
                isPlaying = playing,
                isBuffering = !playing && pos == 0L && dur == 0L,
            )
            publishWebBridge()
            if (sponsorEnabled && playing) {
                val hit = sponsorSegments.firstOrNull {
                    it.category in sponsorCategories &&
                        pos in it.startMs until (it.endMs - 500) &&
                        (it.category == "outro" || effDur <= 0L || it.endMs < effDur - 500L)
                }
                if (hit != null) {
                    seekTo(hit.endMs)
                }
            }
            if (ended) {
                wv.evaluateJavascript("window.__bm_ended = false;", null)
                if (_state.value.queue.size > 1) {
                    skipNext()
                } else {
                    _state.value = _state.value.copy(isPlaying = false, isBuffering = false)
                    publishWebBridge()
                }
            }
        }
    }

    private fun fetchExtrasForTrack(track: Track) {
        lyricsJob?.cancel()
        sponsorJob?.cancel()
        if (lyricsEnabled) {
            val prov = lyricsProvider
            val ck = authCookie
            lyricsJob = scope.launch {
                val lines = LyricsClient.fetchLyrics(
                    videoId = track.videoId,
                    title = track.title,
                    artist = track.artist,
                    provider = prov,
                    cookie = ck,
                )
                if (_state.value.currentTrack?.videoId == track.videoId) {
                    _state.value = _state.value.copy(lyrics = lines)
                }
            }
        }
        if (sponsorEnabled && sponsorCategories.isNotEmpty()) {
            val cats = sponsorCategories
            sponsorJob = scope.launch {
                val segs = SponsorBlockClient.fetchSegments(track.videoId, cats)
                if (_state.value.currentTrack?.videoId == track.videoId) {
                    sponsorSegments = segs
                }
            }
        }
    }

    fun updateFlags(
        sponsorBlock: Boolean,
        syncedLyrics: Boolean,
        cookie: String? = null,
        categories: Set<String> = sponsorCategories,
        provider: String = lyricsProvider,
        uncut: Boolean = uncutEnabled,
    ) {
        sponsorEnabled = sponsorBlock
        sponsorCategories = categories
        lyricsEnabled = syncedLyrics
        lyricsProvider = provider
        uncutEnabled = uncut
        authCookie = cookie
    }

    fun restoreLastTrack(track: Track, queue: List<Track> = listOf(track)) {
        val idx = queue.indexOfFirst { it.videoId == track.videoId }.takeIf { it >= 0 } ?: 0
        _state.value = _state.value.copy(
            currentTrack = track,
            queue = queue,
            queueIndex = idx,
            isBuffering = false,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L,
            errorMessage = null,
        )
        publishWebBridge()
    }

    fun playTrack(track: Track, queue: List<Track> = listOf(track), onStarted: ((Track) -> Unit)? = null) {
        webPollGeneration += 1L
        unexpectedVidStreak = 0
        val idx = queue.indexOfFirst { it.videoId == track.videoId }.takeIf { it >= 0 } ?: 0
        _state.value = _state.value.copy(
            currentTrack = track,
            queue = queue,
            queueIndex = idx,
            isBuffering = true,
            isPlaying = false,
            positionMs = 0L,
            durationMs = 0L,
            lyrics = emptyList(),
            errorMessage = null,
        )
        playJob?.cancel()
        lyricsJob?.cancel()
        sponsorJob?.cancel()
        sponsorSegments = emptyList()
        if (onStarted != null) {
            onStartedCallback = onStarted
            onStarted(track)
        } else {
            onStartedCallback?.invoke(track)
        }

        playJob = scope.launch {
            val uncutUrl = if (uncutEnabled && uncutFailedForId != track.videoId) {
                UncutClient.findUrl(appContext, track.artist, track.title)
            } else {
                null
            }
            val streamUrl = uncutUrl ?: InnerTubeClient.resolveAudioStreamUrl(track.videoId, cookie = authCookie)
            usingUncutStream = uncutUrl != null
            if (uncutUrl != null) {
                Log.d("BetterMusic", "Using uncut stream for ${track.videoId}")
            } else {
                Log.d("BetterMusic", "Resolved stream for ${track.videoId}: ${if (streamUrl != null) "OK" else "NULL"}")
            }
            if (streamUrl != null) {
                usingWebFallback = false
                publishWebBridge()
                webView?.evaluateJavascript(
                    "window.__bm_allow_play=false;if(window.__bm_play_timer){clearInterval(window.__bm_play_timer);window.__bm_play_timer=null;}var v=document.querySelector('video');if(v)v.pause();",
                    null,
                )
                var waitCount = 0
                while (controller == null && waitCount < 20) {
                    delay(150)
                    waitCount++
                }
                val c = controller
                if (c != null) {
                    val item = MediaItem.Builder()
                        .setMediaId(track.videoId)
                        .setUri(streamUrl)
                        .setMediaMetadata(
                            MediaMetadata.Builder()
                                .setTitle(track.title)
                                .setArtist(track.artist)
                                .setAlbumTitle(track.album)
                                .setArtworkUri(track.artworkUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
                                .build(),
                        )
                        .build()
                    c.setMediaItem(item)
                    c.prepare()
                    c.play()
                    return@launch
                }
            }
            // Fallback to authenticated WebView (works behind any VPN when InnerTube hits bot-check)
            playViaWebFallback(track)
        }

        fetchExtrasForTrack(track)
    }

    fun togglePlayPause() {
        val curTrack = _state.value.currentTrack
        if (playJob?.isActive == true) return
        if (curTrack != null && !usingWebFallback && (controller == null || controller?.mediaItemCount == 0)) {
            playTrack(curTrack, _state.value.queue.ifEmpty { listOf(curTrack) })
            return
        }
        if (usingWebFallback) {
            val nextPlaying = !_state.value.isPlaying
            _state.value = _state.value.copy(isPlaying = nextPlaying)
            publishWebBridge()
            webView?.evaluateJavascript(
                "(function(){var v=document.querySelector('video');if(!v)return;if(v.paused)v.play();else v.pause();})();",
                null,
            )
            return
        }
        val c = controller ?: return
        if (c.mediaItemCount == 0 && curTrack != null) {
            playTrack(curTrack, _state.value.queue.ifEmpty { listOf(curTrack) })
            return
        }
        if (c.isPlaying) c.pause() else c.play()
    }

    fun seekTo(ms: Long) {
        val safe = ms.coerceAtLeast(0L)
        if (usingWebFallback) {
            val sec = safe / 1000.0
            webView?.evaluateJavascript(
                "(function(){var v=document.querySelector('video');if(v)v.currentTime=$sec;})();",
                null,
            )
            _state.value = _state.value.copy(positionMs = safe)
            publishWebBridge()
            return
        }
        controller?.seekTo(safe)
        _state.value = _state.value.copy(positionMs = safe)
        publishWebBridge()
    }

    fun skipNext() {
        val s = _state.value
        if (s.queue.size <= 1) return
        val nextIdx = (s.queueIndex + 1) % s.queue.size
        playTrack(s.queue[nextIdx], s.queue)
    }

    fun appendMixTracks(extraTracks: List<Track>, recentIds: Set<String> = emptySet()) {
        if (extraTracks.isEmpty()) return
        val s = _state.value
        val existingIds = s.queue.mapTo(mutableSetOf()) { it.videoId }
        val fresh = extraTracks.filter { it.videoId !in existingIds && it.videoId !in recentIds }
        if (fresh.isEmpty()) return
        val updated = s.queue.toMutableList()
        // Insert discovery tracks starting 2 songs after current, preserving multi-seed artist spacing
        val insertAt = (s.queueIndex + 2).coerceAtMost(updated.size)
        updated.addAll(insertAt, fresh)
        _state.value = s.copy(queue = updated)
    }

    fun skipPrevious() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        if (s.positionMs > 4000L || s.queue.size == 1) {
            seekTo(0L)
            return
        }
        val prevIdx = if (s.queueIndex - 1 < 0) s.queue.lastIndex else s.queueIndex - 1
        playTrack(s.queue[prevIdx], s.queue)
    }

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        _state.value = _state.value.copy(sleepMinutesLeft = minutes)
        if (minutes == null || minutes <= 0) return
        sleepJob = scope.launch {
            var remaining = minutes
            while (remaining > 0) {
                delay(60_000L)
                remaining -= 1
                _state.value = _state.value.copy(sleepMinutesLeft = remaining.takeIf { it > 0 })
            }
            if (usingWebFallback) {
                webView?.evaluateJavascript("document.querySelector('video')?.pause();", null)
            } else {
                controller?.pause()
            }
        }
    }

    fun release() {
        webPollGeneration += 1L
        unexpectedVidStreak = 0
        WebMediaBridge.clearCallbacks()
        sleepJob?.cancel()
        playJob?.cancel()
        lyricsJob?.cancel()
        sponsorJob?.cancel()
        scope.cancel()
        webView?.destroy()
        webView = null
        controller?.release()
        controller = null
    }
}
