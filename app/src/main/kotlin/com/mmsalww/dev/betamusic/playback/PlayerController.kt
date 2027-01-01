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
import com.mmsalww.dev.betamusic.data.DownloadedLibrary
import com.mmsalww.dev.betamusic.data.InnerTubeClient
import com.mmsalww.dev.betamusic.data.LyricLine
import com.mmsalww.dev.betamusic.data.LyricsClient
import com.mmsalww.dev.betamusic.data.ResolvedStream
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
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    @Volatile private var released: Boolean = false
    private var webView: WebView? = null
    private var usingWebFallback: Boolean = false
    private val _usingWebFallbackFlow = MutableStateFlow(false)
    private fun setWebFallback(active: Boolean) {
        usingWebFallback = active
        _usingWebFallbackFlow.value = active
    }
    private var usingUncutStream: Boolean = false
    private val prefetchedIsUncutById = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private var currentStreamCandidates: List<ResolvedStream> = emptyList()
    private var currentStreamIndex: Int = 0
    private var didRefreshStreamForCurrentTrack: Boolean = false
    private var playGeneration: Long = 0L
    private val uncutFailedIds = java.util.Collections.newSetFromMap(
        object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean = size > 200
        },
    )
    private var webHasSeenCurrentId: Boolean = false
    private var webLoggedPlayingForId: String? = null
    private var pendingWebAllowPlay: Boolean = true
    private var webPollGeneration: Long = 0L
    private var unexpectedVidStreak: Int = 0
    private var staleWebVidPolls: Int = 0
    private var pendingWantPlay: Boolean? = null
    private var sponsorSegments: List<SponsorSegment> = emptyList()
    private var sleepJob: Job? = null
    private var playJob: Job? = null
    private var prefetchJob: Job? = null
    private var lyricsJob: Job? = null
    private var sponsorJob: Job? = null
    private var sponsorEnabled: Boolean = false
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
        controllerFuture = future
        future.addListener(
            {
                val c = runCatching { future.get() }.getOrNull()
                if (released) {
                    c?.release()
                    return@addListener
                }
                controller = c
                controller?.addListener(
                    object : Player.Listener {
                        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                            if (usingWebFallback || playJob?.isActive == true) return
                            val newId = mediaItem?.mediaId ?: return
                            val cur = _state.value
                            if (cur.currentTrack?.videoId == newId) return
                            val nextIdx = cur.queue.indexOfFirst { it.videoId == newId }
                            val nextTrack = if (nextIdx >= 0) cur.queue[nextIdx] else return
                            Log.d("BetterMusic", "Gapless transition to ${nextTrack.videoId} (reason=$reason)")
                            // Reset retry state and restore whether the prefetched next item was uncut
                            currentStreamCandidates = emptyList()
                            currentStreamIndex = 0
                            didRefreshStreamForCurrentTrack = false
                            usingUncutStream = prefetchedIsUncutById.remove(nextTrack.videoId) ?: false
                            _state.value = cur.copy(
                                currentTrack = nextTrack,
                                queueIndex = nextIdx,
                                positionMs = 0L,
                                durationMs = 0L,
                                lyrics = emptyList(),
                                errorMessage = null,
                            )
                            sponsorSegments = emptyList()
                            onStartedCallback?.invoke(nextTrack)
                            fetchExtrasForTrack(nextTrack)
                            publishWebBridge()
                            scheduleGaplessPrefetch(playGeneration)
                        }

                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            if (!usingWebFallback && playJob?.isActive != true) {
                                val c = controller
                                val curId = _state.value.currentTrack?.videoId
                                if (curId != null && c?.currentMediaItem?.mediaId != null && c.currentMediaItem?.mediaId != curId) {
                                    return
                                }
                                _state.value = _state.value.copy(isPlaying = isPlaying)
                            }
                        }

                            override fun onPlaybackStateChanged(playbackState: Int) {
                                if (!usingWebFallback && playJob?.isActive != true) {
                                    val c = controller
                                    val curId = _state.value.currentTrack?.videoId
                                    if (curId != null && c?.currentMediaItem?.mediaId != null && c.currentMediaItem?.mediaId != curId) {
                                        return
                                    }
                                    val stName = when (playbackState) {
                                        Player.STATE_IDLE -> "IDLE"
                                        Player.STATE_BUFFERING -> "BUFFERING"
                                        Player.STATE_READY -> "READY"
                                        Player.STATE_ENDED -> "ENDED"
                                        else -> "$playbackState"
                                    }
                                    com.mmsalww.dev.betamusic.data.AppLog.i("EXO", "state=$stName vid=$curId pos=${c?.currentPosition ?: -1} dur=${c?.duration ?: -1}")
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
                            if (usingWebFallback || playJob?.isActive == true) return
                            val c = controller
                            val curId = _state.value.currentTrack?.videoId
                            if (curId != null && c?.currentMediaItem?.mediaId != null && c.currentMediaItem?.mediaId != curId) {
                                return
                            }
                            com.mmsalww.dev.betamusic.data.AppLog.i("EXO", "ERROR vid=$curId code=${error.errorCodeName} msg=${error.message} cause=${error.cause?.message} pos=${c?.currentPosition ?: -1} candIdx=$currentStreamIndex/${currentStreamCandidates.size} uncut=$usingUncutStream")
                            Log.e("BetterMusic", "ExoPlayer error: ${error.errorCodeName} ${error.message}", error)
                            val t = _state.value.currentTrack
                            val resumePos = (c?.currentPosition ?: _state.value.positionMs).coerceAtLeast(0L)
                            if (t != null && (t.videoId.startsWith("local:") || !isNetworkAvailable())) {
                                _state.value = _state.value.copy(
                                    isBuffering = false,
                                    isPlaying = false,
                                    errorMessage = if (!isNetworkAvailable()) "Нет подключения к интернету" else "Не удалось открыть локальный файл",
                                )
                            } else if (t != null && UncutClient.isRemovedTrackId(t.videoId)) {
                                _state.value = _state.value.copy(
                                    isBuffering = false,
                                    isPlaying = false,
                                    errorMessage = "Не удалось загрузить восстановленный трек",
                                )
                            } else if (t != null && usingUncutStream) {
                                Log.w("BetterMusic", "Uncut stream failed for ${t.videoId}, falling back to YouTube stream")
                                usingUncutStream = false
                                uncutFailedIds.add(t.videoId)
                                retryWithYouTubeStreams(t, resumePositionMs = 0L, forceRefresh = false)
                            } else if (t != null && currentStreamIndex + 1 < currentStreamCandidates.size) {
                                currentStreamIndex += 1
                                val next = currentStreamCandidates[currentStreamIndex]
                                Log.w("BetterMusic", "Stream candidate failed for ${t.videoId}, trying ${next.clientName} at ${resumePos}ms")
                                playJob?.cancel()
                                val gen = playGeneration
                                playJob = scope.launch {
                                    val ok = startExoStream(t, next, resumePositionMs = resumePos, expectedGen = gen)
                                    if (!ok && gen == playGeneration) {
                                        playViaWebFallback(t)
                                    }
                                }
                            } else if (t != null && error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS && resumePos == 0L && currentStreamIndex + 1 >= currentStreamCandidates.size) {
                                // Immediate fallback on 403 at pos=0 (don't waste 6s retrying the same blocked IOS URL)
                                com.mmsalww.dev.betamusic.data.AppLog.i("EXO", "FAST_FALLBACK_403 vid=${t.videoId}")
                                playViaWebFallback(t)
                            } else if (t != null && !didRefreshStreamForCurrentTrack) {
                                Log.w("BetterMusic", "All cached candidates failed for ${t.videoId}, refreshing stream URLs at ${resumePos}ms")
                                didRefreshStreamForCurrentTrack = true
                                retryWithYouTubeStreams(t, resumePositionMs = resumePos, forceRefresh = true)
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
            kotlinx.coroutines.flow.combine(
                _state.map { it.currentTrack != null && (it.isPlaying || it.isBuffering) }.distinctUntilChanged(),
                _usingWebFallbackFlow,
            ) { mediaActive, webActive ->
                mediaActive || (webActive && _state.value.currentTrack != null)
            }
                .distinctUntilChanged()
                .collectLatest { active ->
                    if (!active) return@collectLatest
                    while (true) {
                        val cur = _state.value
                        if (usingWebFallback && webView != null) {
                            pollWebViewState()
                        } else if (playJob?.isActive != true) {
                            val c = controller
                            val curId = cur.currentTrack?.videoId
                            val itemMatches = c?.currentMediaItem?.mediaId == null || curId == null || c.currentMediaItem?.mediaId == curId
                            if (c != null && itemMatches) {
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
                        delay(if (usingWebFallback) 150L else 100L)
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
            // Remove WebView marker "; wv" so music.youtube.com treats it as standard mobile Chrome
            val defaultUa = settings.userAgentString.orEmpty()
            if (defaultUa.contains("; wv")) {
                settings.userAgentString = defaultUa.replace("; wv", "")
            }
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
                    val allowPlay = pendingWebAllowPlay
                    view?.evaluateJavascript(
                        """
                        (function() {
                          window.__bm_allow_play = $allowPlay;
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

    fun refreshNotification() {
        publishWebBridge()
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
        staleWebVidPolls = 0
        com.mmsalww.dev.betamusic.data.AppLog.i("WEB", "Switching to WebView fallback vid=${track.videoId}")
        Log.d("BetterMusic", "Switching to authenticated WebView fallback for ${track.videoId}")
        // Stop & clear ExoPlayer so a gapless-prefetched next track never bleeds through!
        runCatching {
            controller?.pause()
            controller?.stop()
            controller?.clearMediaItems()
        }
        setWebFallback(true)
        webHasSeenCurrentId = false
        webLoggedPlayingForId = null
        controller?.stop()
        _state.value = _state.value.copy(
            isBuffering = true,
            isPlaying = false,
            errorMessage = null,
        )
        publishWebBridge()
        val safeId = java.net.URLEncoder.encode(track.videoId, "UTF-8")
        val wv = ensureWebView()
        val allowPlay = pendingWantPlay ?: true
        pendingWantPlay = null
        pendingWebAllowPlay = allowPlay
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
              var nearEnd = (v && dur > 5000 && pos >= dur - 350);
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
              return JSON.stringify({ pos: pos, dur: dur, playing: playing, ended: ended, nearEnd: nearEnd, vid: vid, title: title, artist: artist, art: art });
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
            val nearEnd = obj.optBoolean("nearEnd", false)
            val vid = obj.optString("vid", "")
            val title = obj.optString("title", "")
            val artist = obj.optString("artist", "")
            val art = obj.optString("art", "")

            val current = _state.value.currentTrack
            if (current != null && vid.isNotBlank()) {
                if (vid == current.videoId) {
                    webHasSeenCurrentId = true
                    unexpectedVidStreak = 0
                    staleWebVidPolls = 0
                } else if (!webHasSeenCurrentId) {
                    staleWebVidPolls += 1
                    if (staleWebVidPolls == 1) {
                        com.mmsalww.dev.betamusic.data.AppLog.i("WEB", "stale vid=$vid expected=${current.videoId} playing=$playing pos=$pos")
                    }
                    // Still navigating from previous page — silence stale audio while the requested track loads
                    if (playing) {
                        wv.evaluateJavascript("var v=document.querySelector('video'); if(v) v.pause();", null)
                    }
                    if (staleWebVidPolls < 12) {
                        return@evaluateJavascript
                    }
                    // If after 12 polls we are still on an unrelated video while in a queue, advance instead of playing it
                    if (_state.value.queue.size > 1 && _state.value.queue.none { it.videoId == vid }) {
                        com.mmsalww.dev.betamusic.data.AppLog.i("WEB", "stuck on unexpected vid=$vid -> skipNext (expected=${current.videoId})")
                        wv.evaluateJavascript("window.__bm_ended = false; var v=document.querySelector('video'); if(v) v.pause();", null)
                        staleWebVidPolls = 0
                        skipNext()
                        return@evaluateJavascript
                    }
                    com.mmsalww.dev.betamusic.data.AppLog.i("WEB", "accept redirected vid=$vid (expected=${current.videoId})")
                    staleWebVidPolls = 0
                    webHasSeenCurrentId = true
                } else {
                    // YouTube Music Web player auto-advanced to a new videoId
                    if (_state.value.queue.size > 1 && _state.value.queue.none { it.videoId == vid }) {
                        com.mmsalww.dev.betamusic.data.AppLog.i("WEB", "unexpected autoplay vid=$vid -> skipNext (expected=${current.videoId})")
                        unexpectedVidStreak = 0
                        wv.evaluateJavascript("window.__bm_ended = false; var v=document.querySelector('video'); if(v) v.pause();", null)
                        skipNext()
                        return@evaluateJavascript
                    }
                    com.mmsalww.dev.betamusic.data.AppLog.i("WEB", "auto-advance vid=$vid from=${current.videoId} title=$title")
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

            if (playing && current != null && webLoggedPlayingForId != current.videoId) {
                webLoggedPlayingForId = current.videoId
                com.mmsalww.dev.betamusic.data.AppLog.i("WEB", "PLAYING vid=${current.videoId} webVid=$vid pos=$pos dur=$dur")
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
            if (ended || (nearEnd && _state.value.queue.size > 1)) {
                com.mmsalww.dev.betamusic.data.AppLog.i("WEB", "track ended vid=${current?.videoId} ended=$ended nearEnd=$nearEnd pos=$pos dur=$dur")
                wv.evaluateJavascript("window.__bm_ended = false; var v=document.querySelector('video'); if(v) v.pause();", null)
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
        if (sponsorEnabled && sponsorCategories.isNotEmpty() && !track.videoId.startsWith("local:") && !UncutClient.isRemovedTrackId(track.videoId)) {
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

    private fun isNetworkAvailable(): Boolean {
        return runCatching {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
                ?: return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    private fun cacheKeyFor(videoId: String, clientName: String): String? = when (clientName) {
        "LOCAL" -> null
        "UNCUT" -> "uncut_$videoId"
        else -> "yt_$videoId"
    }

    private suspend fun startExoStream(
        track: Track,
        stream: ResolvedStream,
        resumePositionMs: Long,
        expectedGen: Long,
    ): Boolean {
        if (expectedGen != playGeneration) return true
        setWebFallback(false)
        publishWebBridge()
        webView?.evaluateJavascript(
            "window.__bm_allow_play=false;if(window.__bm_play_timer){clearInterval(window.__bm_play_timer);window.__bm_play_timer=null;}var v=document.querySelector('video');if(v)v.pause();",
            null,
        )
        com.mmsalww.dev.betamusic.data.AppLog.i("EXO", "startStream vid=${track.videoId} client=${stream.clientName} mime=${stream.mimeType} resume=$resumePositionMs")
        StreamHeadersRegistry.register(stream.url, stream.userAgent)
        var waitCount = 0
        while (controller == null && waitCount < 20 && expectedGen == playGeneration) {
            delay(150)
            waitCount++
        }
        if (expectedGen != playGeneration) return true
        val c = controller ?: return false
        val itemBuilder = MediaItem.Builder()
            .setMediaId(track.videoId)
            .setUri(stream.url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(track.artworkUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
                    .build(),
            )
        cacheKeyFor(track.videoId, stream.clientName)?.let { itemBuilder.setCustomCacheKey(it) }
        val item = itemBuilder.build()
        c.setMediaItem(item)
        if (resumePositionMs > 0L) {
            c.seekTo(resumePositionMs)
        }
        c.prepare()
        val shouldPlay = pendingWantPlay ?: true
        pendingWantPlay = null
        if (shouldPlay) c.play() else c.pause()
        scheduleGaplessPrefetch(expectedGen)
        return true
    }

    private fun scheduleGaplessPrefetch(expectedGen: Long) {
        prefetchJob?.cancel()
        val s = _state.value
        if (s.queue.size <= 1 || usingWebFallback) return
        val nextIdx = (s.queueIndex + 1) % s.queue.size
        val nextTrack = s.queue.getOrNull(nextIdx) ?: return
        if (nextTrack.videoId == s.currentTrack?.videoId) return
        prefetchJob = scope.launch {
            val localUri = DownloadedLibrary.findLocalUri(appContext, nextTrack.videoId)
            val stream = if (localUri != null) {
                ResolvedStream(url = localUri, userAgent = "", clientName = "LOCAL")
            } else if (nextTrack.videoId.startsWith("local:") || !isNetworkAvailable()) {
                null
            } else {
                val isNextRemoved = UncutClient.isRemovedTrackId(nextTrack.videoId)
                val uncutUrl = if ((isNextRemoved || uncutEnabled) && nextTrack.videoId !in uncutFailedIds) {
                    UncutClient.findUrl(appContext, nextTrack)
                } else {
                    null
                }
                if (uncutUrl != null) {
                    ResolvedStream(
                        url = uncutUrl,
                        userAgent = "BetaMusicAndroid/${com.mmsalww.dev.betamusic.BuildConfig.VERSION_NAME}",
                        clientName = "UNCUT",
                    )
                } else if (isNextRemoved) {
                    null
                } else {
                    val cands = InnerTubeClient.resolveAudioStreamCandidates(nextTrack.videoId, cookie = authCookie)
                    cands.firstOrNull()
                }
            } ?: return@launch
            if (expectedGen != playGeneration || usingWebFallback) return@launch
            val c = controller ?: return@launch
            val curId = _state.value.currentTrack?.videoId
            if (c.currentMediaItem?.mediaId != curId) return@launch
            val nextPos = c.currentMediaItemIndex + 1
            if (nextPos < c.mediaItemCount && c.getMediaItemAt(nextPos).mediaId == nextTrack.videoId) {
                return@launch
            }
            if (stream.userAgent.isNotBlank()) {
                com.mmsalww.dev.betamusic.data.AppLog.i("EXO", "prefetchStream vid=${nextTrack.videoId} client=${stream.clientName} mime=${stream.mimeType}")
                StreamHeadersRegistry.register(stream.url, stream.userAgent)
            }
            prefetchedIsUncutById[nextTrack.videoId] = (stream.clientName == "UNCUT")
            val nextItemBuilder = MediaItem.Builder()
                .setMediaId(nextTrack.videoId)
                .setUri(stream.url)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(nextTrack.title)
                        .setArtist(nextTrack.artist)
                        .setAlbumTitle(nextTrack.album)
                        .setArtworkUri(nextTrack.artworkUrl.takeIf { it.isNotBlank() }?.let(Uri::parse))
                        .build(),
                )
            cacheKeyFor(nextTrack.videoId, stream.clientName)?.let { nextItemBuilder.setCustomCacheKey(it) }
            val nextItem = nextItemBuilder.build()
            if (nextPos < c.mediaItemCount) {
                c.replaceMediaItem(nextPos, nextItem)
            } else {
                c.addMediaItem(nextItem)
            }
            Log.d("BetterMusic", "Gapless prefetched ${nextTrack.videoId} (${stream.clientName})")
        }
    }

    private fun retryWithYouTubeStreams(
        track: Track,
        resumePositionMs: Long,
        forceRefresh: Boolean,
    ) {
        playJob?.cancel()
        val gen = playGeneration
        _state.value = _state.value.copy(isBuffering = true, errorMessage = null)
        playJob = scope.launch {
            val candidates = if (!forceRefresh && currentStreamCandidates.isNotEmpty()) {
                currentStreamCandidates
            } else {
                InnerTubeClient.resolveAudioStreamCandidates(track.videoId, cookie = authCookie)
            }
            if (gen != playGeneration) return@launch
            currentStreamCandidates = candidates
            currentStreamIndex = 0
            val first = candidates.firstOrNull()
            if (first != null) {
                usingUncutStream = false
                val ok = startExoStream(track, first, resumePositionMs = resumePositionMs, expectedGen = gen)
                if (!ok && gen == playGeneration) {
                    playViaWebFallback(track)
                }
            } else {
                playViaWebFallback(track)
            }
        }
    }

    fun playTrack(
        track: Track,
        queue: List<Track> = listOf(track),
        startIndex: Int? = null,
        onStarted: ((Track) -> Unit)? = null,
    ) {
        playGeneration += 1L
        val myGen = playGeneration
        com.mmsalww.dev.betamusic.data.AppLog.i("PLAY", "START vid=${track.videoId} title=${track.title} uncutOn=$uncutEnabled")
        webPollGeneration += 1L
        unexpectedVidStreak = 0
        staleWebVidPolls = 0
        pendingWantPlay = null
        currentStreamCandidates = emptyList()
        currentStreamIndex = 0
        didRefreshStreamForCurrentTrack = false
        val idx = if (startIndex != null && startIndex in queue.indices && queue[startIndex].videoId == track.videoId) {
            startIndex
        } else {
            queue.indexOfFirst { it.videoId == track.videoId }.takeIf { it >= 0 } ?: 0
        }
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
        // Immediately stop any active WebView fallback track so stale audio/events don't bleed into the new track
        if (usingWebFallback || webView != null) {
            setWebFallback(false)
            webHasSeenCurrentId = false
            webLoggedPlayingForId = null
            pendingWebAllowPlay = false
            webView?.evaluateJavascript(
                "window.__bm_allow_play=false;window.__bm_ended=false;if(window.__bm_play_timer){clearInterval(window.__bm_play_timer);window.__bm_play_timer=null;}var v=document.querySelector('video');if(v){v.pause();v.removeAttribute('src');v.load();}",
                null,
            )
            webView?.stopLoading()
        }
        // Immediately update media notification / lock screen metadata on track skip
        publishWebBridge()
        playJob?.cancel()
        prefetchJob?.cancel()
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
            // 1. Smart offline priority: play directly from local file if downloaded
            val localUri = DownloadedLibrary.findLocalUri(appContext, track.videoId)
            if (localUri != null && myGen == playGeneration) {
                Log.d("BetterMusic", "Playing offline file for ${track.videoId}")
                usingUncutStream = false
                currentStreamCandidates = emptyList()
                currentStreamIndex = 0
                val localStream = ResolvedStream(
                    url = localUri,
                    userAgent = "",
                    clientName = "LOCAL",
                )
                val ok = startExoStream(track, localStream, resumePositionMs = 0L, expectedGen = myGen)
                if (ok) return@launch
            }

            if (track.videoId.startsWith("local:") || !isNetworkAvailable()) {
                if (myGen == playGeneration) {
                    _state.value = _state.value.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = if (track.videoId.startsWith("local:")) "Локальный файл недоступен" else "Нет подключения к интернету",
                    )
                }
                return@launch
            }

            val isRemoved = UncutClient.isRemovedTrackId(track.videoId)
            val uncutUrl = if ((isRemoved || uncutEnabled) && track.videoId !in uncutFailedIds) {
                UncutClient.findUrl(appContext, track)
            } else {
                null
            }
            if (myGen != playGeneration) return@launch

            if (uncutUrl != null) {
                usingUncutStream = true
                Log.d("BetterMusic", "Using uncut stream for ${track.videoId}")
                val uncutStream = ResolvedStream(
                    url = uncutUrl,
                    userAgent = "BetaMusicAndroid/${com.mmsalww.dev.betamusic.BuildConfig.VERSION_NAME}",
                    clientName = "UNCUT",
                )
                val ok = startExoStream(track, uncutStream, resumePositionMs = 0L, expectedGen = myGen)
                if (ok) return@launch
            }

            if (isRemoved) {
                if (myGen == playGeneration) {
                    _state.value = _state.value.copy(
                        isBuffering = false,
                        isPlaying = false,
                        errorMessage = "Восстановленный трек временно недоступен",
                    )
                }
                return@launch
            }

            val candidates = InnerTubeClient.resolveAudioStreamCandidates(track.videoId, cookie = authCookie)
            if (myGen != playGeneration) return@launch
            currentStreamCandidates = candidates
            currentStreamIndex = 0
            usingUncutStream = false
            val first = candidates.firstOrNull()
            Log.d("BetterMusic", "Resolved streams for ${track.videoId}: ${candidates.size} candidates")
            if (first != null) {
                val ok = startExoStream(track, first, resumePositionMs = 0L, expectedGen = myGen)
                if (ok) return@launch
            }
            // Fallback to authenticated WebView (works behind any VPN when InnerTube hits bot-check)
            playViaWebFallback(track)
        }

        fetchExtrasForTrack(track)
    }

    fun togglePlayPause() {
        val curTrack = _state.value.currentTrack
        if (playJob?.isActive == true) {
            pendingWantPlay = !(pendingWantPlay ?: true)
            return
        }
        if (curTrack != null && !usingWebFallback && (controller == null || controller?.mediaItemCount == 0)) {
            playTrack(curTrack, _state.value.queue.ifEmpty { listOf(curTrack) })
            return
        }
        if (usingWebFallback) {
            val nextPlaying = !(_state.value.isPlaying || _state.value.isBuffering)
            pendingWebAllowPlay = nextPlaying
            _state.value = _state.value.copy(isPlaying = nextPlaying, isBuffering = if (!nextPlaying) false else _state.value.isBuffering)
            publishWebBridge()
            webView?.evaluateJavascript(
                "window.__bm_allow_play=$nextPlaying;(function(){var v=document.querySelector('video');if(!v)return;if($nextPlaying)v.play();else v.pause();})();",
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
        playTrack(s.queue[nextIdx], s.queue, startIndex = nextIdx)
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

    fun playNextInQueue(track: Track) {
        val s = _state.value
        val updated = s.queue.toMutableList()
        val insertAt = (s.queueIndex + 1).coerceAtLeast(0).coerceAtMost(updated.size)
        if (insertAt < updated.size && updated[insertAt].videoId == track.videoId) return
        updated.add(insertAt, track)
        _state.value = s.copy(queue = updated)
    }

    fun addToQueue(track: Track) {
        val s = _state.value
        if (s.queue.lastOrNull()?.videoId == track.videoId) return
        _state.value = s.copy(queue = s.queue + track)
    }

    fun clearQueue() {
        val s = _state.value
        val current = s.currentTrack
        _state.value = if (current != null) {
            s.copy(queue = listOf(current), queueIndex = 0)
        } else {
            s.copy(queue = emptyList(), queueIndex = -1)
        }
    }

    fun skipPrevious() {
        val s = _state.value
        if (s.queue.isEmpty()) return
        val curPos = if (!usingWebFallback) (controller?.currentPosition ?: s.positionMs) else s.positionMs
        if (curPos > 4000L || s.queue.size == 1) {
            seekTo(0L)
            return
        }
        val prevIdx = if (s.queueIndex - 1 < 0) s.queue.lastIndex else s.queueIndex - 1
        playTrack(s.queue[prevIdx], s.queue, startIndex = prevIdx)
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
                _state.value = _state.value.copy(isPlaying = false)
                publishWebBridge()
            } else {
                controller?.pause()
            }
        }
    }

    fun stop() {
        playGeneration += 1L
        playJob?.cancel()
        prefetchJob?.cancel()
        lyricsJob?.cancel()
        sponsorJob?.cancel()
        sleepJob?.cancel()
        sponsorSegments = emptyList()
        currentStreamCandidates = emptyList()
        currentStreamIndex = 0
        didRefreshStreamForCurrentTrack = false
        setWebFallback(false)
        usingUncutStream = false
        webHasSeenCurrentId = false
        pendingWebAllowPlay = false
        pendingWantPlay = null
        controller?.stop()
        controller?.clearMediaItems()
        webView?.evaluateJavascript(
            "window.__bm_allow_play=false;window.__bm_ended=false;if(window.__bm_play_timer){clearInterval(window.__bm_play_timer);window.__bm_play_timer=null;}var v=document.querySelector('video');if(v)v.pause();",
            null,
        )
        webView?.stopLoading()
        _state.value = PlaybackState()
        publishWebBridge()
    }

    private fun destroyWebViewSafe() {
        val wv = webView ?: return
        webView = null
        val cleanup = {
            runCatching {
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.destroy()
            }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            cleanup()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post { cleanup() }
        }
    }

    fun onSignOut() {
        stop()
        webPollGeneration += 1L
        unexpectedVidStreak = 0
        staleWebVidPolls = 0
        destroyWebViewSafe()
    }

    fun release() {
        released = true
        playGeneration += 1L
        webPollGeneration += 1L
        unexpectedVidStreak = 0
        WebMediaBridge.clearCallbacks()
        sleepJob?.cancel()
        playJob?.cancel()
        prefetchJob?.cancel()
        lyricsJob?.cancel()
        sponsorJob?.cancel()
        scope.cancel()
        destroyWebViewSafe()
        val f = controllerFuture
        controllerFuture = null
        val c = controller
        controller = null
        val releaseController = {
            f?.let { runCatching { MediaController.releaseFuture(it) } }
            runCatching { c?.release() }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            releaseController()
        } else {
            android.os.Handler(android.os.Looper.getMainLooper()).post { releaseController() }
        }
    }
}
