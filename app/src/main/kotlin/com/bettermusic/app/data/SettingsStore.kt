package com.bettermusic.app.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("better_music_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _likedTracks = MutableStateFlow<List<Track>>(emptyList())
    val likedTracks: StateFlow<List<Track>> = _likedTracks.asStateFlow()

    private val _history = MutableStateFlow<List<Track>>(emptyList())
    val history: StateFlow<List<Track>> = _history.asStateFlow()

    private val _historyLoaded = MutableStateFlow(false)
    val historyLoaded: StateFlow<Boolean> = _historyLoaded.asStateFlow()

    init {
        ioScope.launch {
            _likedTracks.value = loadTracks("liked_tracks")
            _history.value = loadTracks("history_tracks")
            _historyLoaded.value = true
        }
    }

    private val _authCookie = MutableStateFlow(prefs.getString("auth_cookie", null)?.takeIf { it.isNotBlank() })
    val authCookie: StateFlow<String?> = _authCookie.asStateFlow()

    private val _accountInfo = MutableStateFlow(
        AccountInfo(
            name = prefs.getString("account_name", "").orEmpty(),
            email = prefs.getString("account_email", "").orEmpty(),
            avatarUrl = prefs.getString("account_avatar", "").orEmpty(),
        ),
    )
    val accountInfo: StateFlow<AccountInfo> = _accountInfo.asStateFlow()

    private fun loadSettings(): AppSettings = AppSettings(
        themeStyle = prefs.getString("theme_style", "md3") ?: "md3",
        palette = prefs.getString("palette", "lavender") ?: "lavender",
        customAccentHex = prefs.getString("custom_accent_hex", "#EADDFF") ?: "#EADDFF",
        gruvboxAccent = prefs.getString("gruvbox_accent", "yellow") ?: "yellow",
        darkMode = prefs.getBoolean("dark_mode", true),
        dynamicColor = prefs.getBoolean("dynamic_color", false),
        language = prefs.getString("language", "ru_RU") ?: "ru_RU",
        sponsorBlockEnabled = prefs.getBoolean("sponsor_block", true),
        sponsorCategories = prefs.getStringSet(
            "sponsor_categories",
            setOf("sponsor", "selfpromo", "interaction"),
        )?.toSet() ?: setOf("sponsor", "selfpromo", "interaction"),
        syncedLyricsEnabled = prefs.getBoolean("synced_lyrics", true),
        lyricsProvider = prefs.getString("lyrics_provider", "auto") ?: "auto",
        hidePodcasts = prefs.getBoolean("hide_podcasts", false),
        hideMixes = prefs.getBoolean("hide_mixes", false),
        hideVideos = prefs.getBoolean("hide_videos", false),
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString("theme_style", next.themeStyle)
            .putString("palette", next.palette)
            .putString("custom_accent_hex", next.customAccentHex)
            .putString("gruvbox_accent", next.gruvboxAccent)
            .putBoolean("dark_mode", next.darkMode)
            .putBoolean("dynamic_color", next.dynamicColor)
            .putString("language", next.language)
            .putBoolean("sponsor_block", next.sponsorBlockEnabled)
            .putStringSet("sponsor_categories", next.sponsorCategories)
            .putBoolean("synced_lyrics", next.syncedLyricsEnabled)
            .putString("lyrics_provider", next.lyricsProvider)
            .putBoolean("hide_podcasts", next.hidePodcasts)
            .putBoolean("hide_mixes", next.hideMixes)
            .putBoolean("hide_videos", next.hideVideos)
            .apply()
    }

    fun setAuthCookie(cookie: String?) {
        val clean = cookie?.trim()?.takeIf { it.isNotEmpty() }
        _authCookie.value = clean
        if (clean == null) {
            _accountInfo.value = AccountInfo()
            prefs.edit()
                .remove("auth_cookie")
                .remove("account_name")
                .remove("account_email")
                .remove("account_avatar")
                .apply()
        } else {
            prefs.edit().putString("auth_cookie", clean).apply()
        }
    }

    fun setAccountInfo(info: AccountInfo) {
        _accountInfo.value = info
        prefs.edit()
            .putString("account_name", info.name)
            .putString("account_email", info.email)
            .putString("account_avatar", info.avatarUrl)
            .apply()
    }

    private fun loadTracks(key: String): List<Track> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<Track>>(raw) }.getOrDefault(emptyList())
    }

    private fun saveTracks(key: String, tracks: List<Track>) {
        ioScope.launch {
            prefs.edit().putString(key, json.encodeToString(tracks)).apply()
        }
    }

    fun toggleLike(track: Track) {
        val current = _likedTracks.value
        val exists = current.any { it.videoId == track.videoId }
        val next = if (exists) current.filterNot { it.videoId == track.videoId } else listOf(track) + current
        _likedTracks.value = next
        saveTracks("liked_tracks", next)
    }

    fun recordHistory(track: Track) {
        val next = (listOf(track) + _history.value.filterNot { it.videoId == track.videoId }).take(50)
        _history.value = next
        saveTracks("history_tracks", next)
    }
}
