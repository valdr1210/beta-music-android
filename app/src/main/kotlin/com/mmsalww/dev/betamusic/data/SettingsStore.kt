package com.mmsalww.dev.betamusic.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("better_music_prefs", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _likedTracks = MutableStateFlow<List<Track>>(emptyList())
    val likedTracks: StateFlow<List<Track>> = _likedTracks.asStateFlow()

    private val _history = MutableStateFlow<List<Track>>(emptyList())
    val history: StateFlow<List<Track>> = _history.asStateFlow()

    private val _historyLoaded = MutableStateFlow(false)
    val historyLoaded: StateFlow<Boolean> = _historyLoaded.asStateFlow()
    private val pendingLikesAdded = mutableListOf<Track>()
    private val pendingLikesRemoved = mutableSetOf<String>()
    private val pendingHistoryAdded = mutableListOf<Track>()
    private var diskLoaded = false

    init {
        ioScope.launch {
            val loadedLikes = loadTracks("liked_tracks")
            val loadedHistory = loadTracks("history_tracks")
            var mergedLikes: List<Track> = emptyList()
            var mergedHistory: List<Track> = emptyList()
            var needsSaveLikes = false
            var needsSaveHistory = false
            synchronized(pendingLikesAdded) {
                diskLoaded = true
                if (pendingLikesAdded.isNotEmpty() || pendingLikesRemoved.isNotEmpty()) {
                    needsSaveLikes = true
                    mergedLikes = (pendingLikesAdded + loadedLikes)
                        .distinctBy { it.videoId }
                        .filterNot { it.videoId in pendingLikesRemoved }
                } else {
                    mergedLikes = loadedLikes
                }
                if (pendingHistoryAdded.isNotEmpty()) {
                    needsSaveHistory = true
                    mergedHistory = (pendingHistoryAdded + loadedHistory)
                        .distinctBy { it.videoId }
                        .take(50)
                } else {
                    mergedHistory = loadedHistory
                }
                pendingLikesAdded.clear()
                pendingLikesRemoved.clear()
                pendingHistoryAdded.clear()
            }
            _likedTracks.value = mergedLikes
            _history.value = mergedHistory
            _historyLoaded.value = true
            if (needsSaveLikes) prefs.edit().putString("liked_tracks", json.encodeToString(mergedLikes)).apply()
            if (needsSaveHistory) prefs.edit().putString("history_tracks", json.encodeToString(mergedHistory)).apply()
        }
    }

    private fun loadSecret(encKey: String, legacyPlainKey: String): String? {
        val enc = prefs.getString(encKey, null)
        if (!enc.isNullOrBlank()) {
            return SecretBox.decrypt(enc)
        }
        val legacy = prefs.getString(legacyPlainKey, null)?.takeIf { it.isNotBlank() } ?: return null
        val sealed = SecretBox.encrypt(legacy)
        if (sealed != null) {
            prefs.edit().putString(encKey, sealed).remove(legacyPlainKey).apply()
        }
        return legacy
    }

    private fun saveSecret(encKey: String, legacyPlainKey: String, value: String?) {
        val clean = value?.trim()?.takeIf { it.isNotEmpty() }
        if (clean == null) {
            prefs.edit().remove(encKey).remove(legacyPlainKey).apply()
        } else {
            val sealed = SecretBox.encrypt(clean)
            if (sealed != null) {
                prefs.edit().putString(encKey, sealed).remove(legacyPlainKey).apply()
            }
        }
    }

    private val _authCookie = MutableStateFlow(loadSecret("auth_cookie_enc", "auth_cookie"))
    val authCookie: StateFlow<String?> = _authCookie.asStateFlow()

    private val _accountInfo = MutableStateFlow(
        AccountInfo(
            name = loadSecret("account_name_enc", "account_name").orEmpty(),
            email = loadSecret("account_email_enc", "account_email").orEmpty(),
            avatarUrl = loadSecret("account_avatar_enc", "account_avatar").orEmpty(),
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
        language = prefs.getString("language", null)
            ?: com.mmsalww.dev.betamusic.ui.i18n.AppLanguage.systemDefault().code,
        sponsorBlockEnabled = prefs.getBoolean("sponsor_block", true),
        sponsorCategories = prefs.getStringSet(
            "sponsor_categories",
            setOf("sponsor", "selfpromo", "interaction"),
        )?.toSet() ?: setOf("sponsor", "selfpromo", "interaction"),
        syncedLyricsEnabled = prefs.getBoolean("synced_lyrics", true),
        lyricsProvider = prefs.getString("lyrics_provider", "auto") ?: "auto",
        hidePodcasts = prefs.getBoolean("hide_podcasts", false),
        hideMixes = prefs.getBoolean("hide_mixes", false),
        hideVideos = prefs.getBoolean("hide_videos", true),
        newDesign = prefs.getBoolean("new_design", true),
        uncutEnabled = prefs.getBoolean("uncut_enabled", false),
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
            .putBoolean("new_design", next.newDesign)
            .putBoolean("uncut_enabled", next.uncutEnabled)
            .apply()
    }

    fun setAuthCookie(cookie: String?) {
        val clean = cookie?.trim()?.takeIf { it.isNotEmpty() }
        _authCookie.value = clean
        if (clean == null) {
            _accountInfo.value = AccountInfo()
            saveSecret("auth_cookie_enc", "auth_cookie", null)
            saveSecret("account_name_enc", "account_name", null)
            saveSecret("account_email_enc", "account_email", null)
            saveSecret("account_avatar_enc", "account_avatar", null)
        } else {
            saveSecret("auth_cookie_enc", "auth_cookie", clean)
        }
    }

    fun setAccountInfo(info: AccountInfo) {
        _accountInfo.value = info
        saveSecret("account_name_enc", "account_name", info.name)
        saveSecret("account_email_enc", "account_email", info.email)
        saveSecret("account_avatar_enc", "account_avatar", info.avatarUrl)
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
        var shouldSave = false
        var nextSnapshot: List<Track> = emptyList()
        synchronized(pendingLikesAdded) {
            if (!diskLoaded) {
                val wasPendingAdded = pendingLikesAdded.any { it.videoId == track.videoId }
                val wasPendingRemoved = track.videoId in pendingLikesRemoved
                if (wasPendingAdded || (!wasPendingRemoved && _likedTracks.value.any { it.videoId == track.videoId })) {
                    pendingLikesAdded.removeAll { it.videoId == track.videoId }
                    pendingLikesRemoved.add(track.videoId)
                } else {
                    pendingLikesRemoved.remove(track.videoId)
                    pendingLikesAdded.removeAll { it.videoId == track.videoId }
                    pendingLikesAdded.add(0, track)
                }
            } else {
                shouldSave = true
            }
        }
        _likedTracks.update { current ->
            val exists = current.any { it.videoId == track.videoId }
            val next = if (exists) current.filterNot { it.videoId == track.videoId } else listOf(track) + current
            nextSnapshot = next
            next
        }
        if (shouldSave) saveTracks("liked_tracks", nextSnapshot)
    }

    fun recordHistory(track: Track) {
        var shouldSave = false
        var nextSnapshot: List<Track> = emptyList()
        synchronized(pendingLikesAdded) {
            if (!diskLoaded) {
                pendingHistoryAdded.removeAll { it.videoId == track.videoId }
                pendingHistoryAdded.add(0, track)
            } else {
                shouldSave = true
            }
        }
        _history.update { current ->
            val next = (listOf(track) + current.filterNot { it.videoId == track.videoId }).take(50)
            nextSnapshot = next
            next
        }
        if (shouldSave) saveTracks("history_tracks", nextSnapshot)
    }
}
