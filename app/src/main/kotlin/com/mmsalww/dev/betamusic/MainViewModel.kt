package com.mmsalww.dev.betamusic

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mmsalww.dev.betamusic.data.AlbumPage
import com.mmsalww.dev.betamusic.data.ArtistPage
import com.mmsalww.dev.betamusic.data.ArtistResult
import com.mmsalww.dev.betamusic.data.ArtistShelfItem
import com.mmsalww.dev.betamusic.data.HomeFeed
import com.mmsalww.dev.betamusic.data.InnerTubeClient
import com.mmsalww.dev.betamusic.data.SearchResults
import com.mmsalww.dev.betamusic.data.SettingsStore
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.data.TrackDownloadState
import com.mmsalww.dev.betamusic.data.UpdateInstallResult
import com.mmsalww.dev.betamusic.data.UpdateInstaller
import com.mmsalww.dev.betamusic.playback.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.util.Locale

private val vmSplitArtistRegex = Regex("""\s+(?:и|&|x|feat\.?|ft\.?)\s+|,\s*""", RegexOption.IGNORE_CASE)

data class AppUiState(
    val activeTab: Int = 0,
    val showNowPlaying: Boolean = false,
    val showLogin: Boolean = false,
    val homeFeed: HomeFeed = HomeFeed(),
    val homeLoading: Boolean = true,
    val remoteLiked: List<Track> = emptyList(),
    val hiddenRemoteLikeIds: Set<String> = emptySet(),
    val searchQuery: String = "",
    val searchResults: SearchResults = SearchResults(),
    val searchLoading: Boolean = false,
    val selectedArtist: ArtistResult? = null,
    val artistPage: ArtistPage? = null,
    val artistLoading: Boolean = false,
    val selectedAlbum: ArtistShelfItem? = null,
    val albumPage: AlbumPage? = null,
    val albumLoading: Boolean = false,
    val artistPickerChoices: List<String> = emptyList(),
    val artistPickerArtists: Map<String, ArtistResult> = emptyMap(),
    val mixActiveIds: Set<String> = emptySet(),
    val mixUsedSeeds: Set<String> = emptySet(),
    val mixRefilling: Boolean = false,
    val didRestoreLastTrack: Boolean = false,
    val updateTag: String? = null,
    val updateApkUrl: String? = null,
    val updateApkSha256: String? = null,
    val updateProgress: Int? = null,
    val updateError: Boolean = false,
    val updateNeedsPermission: Boolean = false,
    val downloads: Map<String, TrackDownloadState> = emptyMap(),
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val settingsStore = SettingsStore(application)
    val playerController = PlayerController(application)

    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private var homeJob: Job? = null
    private var mixJob: Job? = null
    private var mixRefillJob: Job? = null
    private var mixGeneration: Long = 0L
    private var searchJob: Job? = null
    private var artistJob: Job? = null
    private var artistPickerJob: Job? = null
    private var artistByNameJob: Job? = null
    private var albumJob: Job? = null
    private var authJob: Job? = null
    private var updateChecked = false
    private var updateDownloadJob: Job? = null
    private val downloadJobs = mutableMapOf<String, Job>()
    private var emptyMixRefillAttempts = 0
    private var nextMixRefillAllowedMs = 0L

    private fun putDownloadState(videoId: String, state: TrackDownloadState) {
        _uiState.update { st ->
            val updated = LinkedHashMap<String, TrackDownloadState>(st.downloads.size + 1)
            updated.putAll(st.downloads)
            updated.remove(videoId)
            updated[videoId] = state
            while (updated.size > 50) {
                val evictKey = updated.entries.firstOrNull { it.value !is TrackDownloadState.Downloading }?.key
                    ?: break
                updated.remove(evictKey)
            }
            st.copy(downloads = updated)
        }
    }

    fun checkForUpdate() {
        if (updateChecked) return
        updateChecked = true
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                runCatching {
                    val localVer = BuildConfig.VERSION_NAME
                    val req = Request.Builder()
                        .url("https://api.github.com/repos/valdr1210/beta-music-android/releases/latest")
                        .header("Accept", "application/vnd.github+json")
                        .header("User-Agent", "BetaMusicAndroid/$localVer")
                        .build()
                    com.mmsalww.dev.betamusic.data.HttpClient.client.newCall(req).execute().use { res ->
                        if (!res.isSuccessful) return@use null
                        val bodyStream = res.body?.byteStream() ?: return@use null
                        val buf = ByteArray(4096)
                        val out = java.io.ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val n = bodyStream.read(buf)
                            if (n <= 0) break
                            total += n
                            if (total > 128_000) return@use null
                            out.write(buf, 0, n)
                        }
                        val body = out.toString(Charsets.UTF_8.name())
                        val root = Json.parseToJsonElement(body).jsonObject
                        val remoteTag = root["tag_name"]?.jsonPrimitive?.contentOrNull
                            ?: return@use null
                        if (!isNewerSemver(remoteTag, localVer)) return@use null
                        val assets = root["assets"] as? kotlinx.serialization.json.JsonArray
                        val apkAsset = assets?.firstOrNull { elem ->
                            val obj = elem as? kotlinx.serialization.json.JsonObject ?: return@firstOrNull false
                            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                            name.endsWith(".apk", ignoreCase = true)
                        } as? kotlinx.serialization.json.JsonObject
                        val apkUrl = apkAsset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
                        val digest = apkAsset?.get("digest")?.jsonPrimitive?.contentOrNull
                        Triple(remoteTag, apkUrl, digest)
                    }
                }.getOrNull()
            }
            if (info != null) {
                _uiState.update {
                    it.copy(
                        updateTag = info.first,
                        updateApkUrl = info.second,
                        updateApkSha256 = info.third,
                        updateProgress = null,
                        updateError = false,
                    )
                }
            }
        }
    }

    fun startInAppUpdate() {
        val state = _uiState.value
        val apkUrl = state.updateApkUrl ?: return
        if (state.updateProgress != null) return
        updateDownloadJob?.cancel()
        _uiState.update { it.copy(updateProgress = 0, updateError = false, updateNeedsPermission = false) }
        updateDownloadJob = viewModelScope.launch {
            val result = UpdateInstaller.downloadAndInstall(
                context = getApplication(),
                apkUrl = apkUrl,
                expectedSha256 = state.updateApkSha256,
                onProgress = { pct ->
                    _uiState.update { it.copy(updateProgress = pct) }
                },
            )
            _uiState.update {
                it.copy(
                    updateProgress = null,
                    updateError = result.isFailure,
                    updateNeedsPermission = result.getOrNull() == UpdateInstallResult.NEEDS_PERMISSION,
                )
            }
        }
    }

    fun dismissUpdate() {
        updateDownloadJob?.cancel()
        _uiState.update {
            it.copy(
                updateTag = null,
                updateApkUrl = null,
                updateApkSha256 = null,
                updateProgress = null,
                updateError = false,
                updateNeedsPermission = false,
            )
        }
    }

    internal fun isNewerSemver(remote: String, local: String): Boolean {
        val parseCore = { v: String ->
            v.trimStart('v', 'V').substringBefore('-').substringBefore('+')
                .split('.').map { it.toIntOrNull() ?: 0 }
        }
        val rParts = parseCore(remote)
        val lParts = parseCore(local)
        for (i in 0 until 3) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }

    fun setActiveTab(tab: Int, clearOverlays: Boolean = true) {
        if (clearOverlays) {
            artistByNameJob?.cancel()
        }
        _uiState.update {
            if (clearOverlays) {
                it.copy(activeTab = tab, selectedArtist = null, selectedAlbum = null)
            } else {
                it.copy(activeTab = tab)
            }
        }
    }

    fun setShowNowPlaying(show: Boolean) {
        _uiState.update { it.copy(showNowPlaying = show) }
    }

    fun setShowLogin(show: Boolean) {
        _uiState.update { it.copy(showLogin = show) }
    }

    fun setSearchQuery(query: String) {
        if (query.isBlank()) {
            searchJob?.cancel()
        }
        _uiState.update {
            it.copy(
                searchQuery = query,
                searchLoading = if (query.isBlank()) false else it.searchLoading,
                searchResults = if (query.isBlank()) SearchResults() else it.searchResults,
            )
        }
    }

    fun clearSelectedAlbum() {
        albumJob?.cancel()
        _uiState.update { it.copy(selectedAlbum = null) }
    }

    fun clearSelectedArtist() {
        artistJob?.cancel()
        artistByNameJob?.cancel()
        _uiState.update { it.copy(selectedArtist = null) }
    }

    fun clearArtistPicker() {
        artistPickerJob?.cancel()
        _uiState.update {
            it.copy(
                artistPickerChoices = emptyList(),
                artistPickerArtists = emptyMap(),
            )
        }
    }

    fun markLastTrackRestored() {
        _uiState.update { it.copy(didRestoreLastTrack = true) }
    }

    fun resetMix() {
        mixGeneration += 1L
        mixJob?.cancel()
        mixRefillJob?.cancel()
        emptyMixRefillAttempts = 0
        nextMixRefillAllowedMs = 0L
        _uiState.update { it.copy(mixActiveIds = emptySet(), mixUsedSeeds = emptySet(), mixRefilling = false) }
    }

    fun loadHome(hl: String, gl: String, cookie: String?) {
        homeJob?.cancel()
        homeJob = viewModelScope.launch {
            _uiState.update { it.copy(homeLoading = true) }
            val feed = InnerTubeClient.fetchHomeFeed(hl = hl, gl = gl, cookie = cookie)
            _uiState.update { cur ->
                val keepOld = feed.shelves.isEmpty() && feed.speedDial.isEmpty() &&
                    (cur.homeFeed.shelves.isNotEmpty() || cur.homeFeed.speedDial.isNotEmpty())
                cur.copy(
                    homeFeed = if (keepOld) cur.homeFeed else feed,
                    homeLoading = false,
                )
            }
        }
    }

    fun syncAuthState(hl: String, gl: String, cookie: String?) {
        authJob?.cancel()
        if (cookie.isNullOrBlank()) {
            _uiState.update { it.copy(remoteLiked = emptyList(), hiddenRemoteLikeIds = emptySet()) }
            return
        }
        authJob = viewModelScope.launch {
            val liked = InnerTubeClient.fetchLikedSongs(cookie = cookie, hl = hl, gl = gl)
            _uiState.update { it.copy(remoteLiked = liked) }
            InnerTubeClient.fetchAccountInfo(cookie = cookie, hl = hl, gl = gl)?.let {
                settingsStore.setAccountInfo(it)
            }
        }
    }

    fun runSearch(query: String, hl: String, gl: String, cookie: String?) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(searchLoading = true) }
            val results = InnerTubeClient.searchAll(query, hl = hl, gl = gl, cookie = cookie)
            // [DISABLED] Removed tracks restoration in search results:
            // val merged = if (settingsStore.settings.value.uncutEnabled) {
            //     val restored = com.mmsalww.dev.betamusic.data.UncutClient.searchRemoved(getApplication(), query)
            //     if (restored.isNotEmpty()) {
            //         val existingIds = results.tracks.mapTo(HashSet()) { it.videoId }
            //         results.copy(tracks = restored.filter { it.videoId !in existingIds } + results.tracks)
            //     } else {
            //         results
            //     }
            // } else {
            //     results
            // }
            // _uiState.update { it.copy(searchResults = merged, searchLoading = false) }
            _uiState.update { it.copy(searchResults = results, searchLoading = false) }
        }
    }

    fun openArtist(artist: ArtistResult, hl: String, gl: String, cookie: String?) {
        artistByNameJob?.cancel()
        albumJob?.cancel()
        artistJob?.cancel()
        _uiState.update {
            it.copy(
                selectedAlbum = null,
                selectedArtist = artist,
                artistPage = null,
                artistLoading = true,
            )
        }
        artistJob = viewModelScope.launch {
            val page = InnerTubeClient.fetchArtistPage(
                browseId = artist.browseId,
                fallbackName = artist.name,
                fallbackSubtitle = artist.subtitle,
                fallbackArtwork = artist.artworkUrl,
                hl = hl,
                gl = gl,
                cookie = cookie,
            )
            _uiState.update { it.copy(artistPage = page, artistLoading = false) }
        }
    }

    fun openAlbum(item: ArtistShelfItem, hl: String, gl: String, cookie: String?) {
        val bid = item.browseId ?: return
        if (bid.isBlank()) return
        artistByNameJob?.cancel()
        albumJob?.cancel()
        _uiState.update {
            it.copy(
                selectedAlbum = item,
                albumPage = null,
                albumLoading = true,
            )
        }
        albumJob = viewModelScope.launch {
            val page = InnerTubeClient.fetchAlbumPage(
                browseId = bid,
                fallbackTitle = item.title,
                fallbackSubtitle = item.subtitle,
                fallbackArtwork = item.artworkUrl,
                hl = hl,
                gl = gl,
                cookie = cookie,
            )
            _uiState.update { it.copy(albumPage = page, albumLoading = false) }
        }
    }

    fun openArtistByName(rawName: String, sourceTrack: Track?, hl: String, gl: String, cookie: String?) {
        val split = rawName
            .split(vmSplitArtistRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (split.size > 1) {
            artistPickerJob?.cancel()
            _uiState.update {
                it.copy(
                    artistPickerChoices = split,
                    artistPickerArtists = emptyMap(),
                )
            }
            artistPickerJob = viewModelScope.launch {
                split.forEach { name ->
                    launch {
                        val found = try {
                            val res = InnerTubeClient.searchAll(name, hl = hl, gl = gl, cookie = cookie)
                            res.artists.firstOrNull { it.name.equals(name, ignoreCase = true) }
                                ?: res.artists.firstOrNull()
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            null
                        }
                        if (found != null) {
                            _uiState.update { cur ->
                                if (cur.artistPickerChoices != split) cur
                                else cur.copy(artistPickerArtists = cur.artistPickerArtists + (name to found))
                            }
                        }
                    }
                }
            }
            return
        }
        val targetName = split.firstOrNull() ?: rawName.trim()
        if (targetName.isBlank()) return
        _uiState.update { it.copy(showNowPlaying = false) }
        val directId = sourceTrack?.artistBrowseId?.takeIf { it.startsWith("UC") }
        if (directId != null) {
            openArtist(ArtistResult(browseId = directId, name = targetName), hl, gl, cookie)
            return
        }
        artistByNameJob?.cancel()
        artistByNameJob = viewModelScope.launch {
            val exactId = if (sourceTrack != null) {
                InnerTubeClient.fetchTrackArtistBrowseId(
                    videoId = sourceTrack.videoId,
                    hl = hl,
                    gl = gl,
                    cookie = cookie,
                )
            } else {
                null
            }
            if (exactId != null) {
                openArtist(ArtistResult(browseId = exactId, name = targetName), hl, gl, cookie)
            } else {
                val res = InnerTubeClient.searchAll(targetName, hl = hl, gl = gl, cookie = cookie)
                val found = res.artists.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
                    ?: res.artists.firstOrNull()
                if (found != null) {
                    openArtist(found, hl, gl, cookie)
                } else {
                    _uiState.update {
                        it.copy(
                            searchQuery = targetName,
                            activeTab = 1,
                            selectedArtist = null,
                            selectedAlbum = null,
                            searchResults = res,
                        )
                    }
                }
            }
        }
    }

    fun toggleLikeSafe(track: Track) {
        val state = _uiState.value
        val isRemote = state.remoteLiked.any { it.videoId == track.videoId }
        val isLocal = settingsStore.likedTracks.value.any { it.videoId == track.videoId }
        val isHidden = track.videoId in state.hiddenRemoteLikeIds
        val currentlyLiked = isLocal || (isRemote && !isHidden)
        if (currentlyLiked) {
            if (isLocal) settingsStore.toggleLike(track)
            if (isRemote && !isHidden) {
                _uiState.update { it.copy(hiddenRemoteLikeIds = it.hiddenRemoteLikeIds + track.videoId) }
            }
        } else {
            if (isRemote && isHidden) {
                _uiState.update { it.copy(hiddenRemoteLikeIds = it.hiddenRemoteLikeIds - track.videoId) }
            } else {
                settingsStore.toggleLike(track)
            }
        }
    }

    fun startMix(starter: Track, queue: List<Track>, hl: String, gl: String, cookie: String?) {
        mixGeneration += 1L
        val myGen = mixGeneration
        mixJob?.cancel()
        mixRefillJob?.cancel()
        val history = settingsStore.history.value
        val likedTracks = settingsStore.likedTracks.value
        val initialIds = (queue.map { it.videoId } + starter.videoId).toSet()
        _uiState.update { it.copy(mixActiveIds = initialIds, mixRefilling = false) }
        playerController.playTrack(starter, queue) { settingsStore.recordHistory(it) }

        val recentIds = history.take(30).mapTo(mutableSetOf()) { it.videoId }
        val derRe = Regex("""\b(sped\s*up|speed\s*up|slowed|reverb|nightcore|8d|bass\s*boost(?:ed)?|tik\s*tok|remix|rmx|mash\s*up|bootleg|pitch(?:ed)?|hardstyle|karaoke|instrumental|flip|rework)\b|(?:ремикс|спид\s*ап|замедл|мэшап|бутлег|караоке|инструментал|эдит)""", RegexOption.IGNORE_CASE)
        val seedCandidates = (listOf(starter) + likedTracks.shuffled() + history.drop(3).shuffled() + queue)
            .distinctBy { it.videoId }
            .filter { it.videoId == starter.videoId || !derRe.containsMatchIn(it.title) }
            .ifEmpty { (listOf(starter) + queue).distinctBy { it.videoId } }
        val seeds = mutableListOf<String>()
        val usedArtists = mutableSetOf<String>()
        for (tr in seedCandidates) {
            if (seeds.size >= 4) break
            val a = tr.artist.trim().lowercase(Locale.ROOT)
            if (a.isNotEmpty() && a in usedArtists) continue
            seeds.add(tr.videoId)
            if (a.isNotEmpty()) usedArtists.add(a)
        }
        _uiState.update { it.copy(mixUsedSeeds = seeds.toSet()) }
        mixJob = viewModelScope.launch {
            val related = InnerTubeClient.fetchMultiSeedMix(
                seedVideoIds = seeds,
                excludeIds = recentIds + starter.videoId,
                cookie = cookie,
                hl = hl,
                gl = gl,
            )
            if (myGen != mixGeneration) return@launch
            if (related.isNotEmpty()) {
                _uiState.update { it.copy(mixActiveIds = it.mixActiveIds + related.map { t -> t.videoId }) }
            }
            playerController.appendMixTracks(related, recentIds = recentIds)
        }
    }

    fun refillMixIfNeeded(hl: String, gl: String, cookie: String?) {
        val state = _uiState.value
        val now = System.currentTimeMillis()
        if (state.mixRefilling || state.mixActiveIds.isEmpty() || now < nextMixRefillAllowedMs) return
        val myGen = mixGeneration
        _uiState.update { it.copy(mixRefilling = true) }
        mixRefillJob = viewModelScope.launch {
            try {
                val history = settingsStore.history.value
                val likedTracks = settingsStore.likedTracks.value
                val recentIds = history.take(30).mapTo(mutableSetOf()) { it.videoId }
                val homePool = state.homeFeed.shelves.flatMap { it.items } +
                    state.homeFeed.speedDial +
                    likedTracks.shuffled()
                val freshCandidates = homePool
                    .distinctBy { it.videoId }
                    .filter { it.videoId !in state.mixUsedSeeds && it.videoId !in state.mixActiveIds }
                    .shuffled()
                val freshSeeds = mutableListOf<String>()
                val usedArtists = mutableSetOf<String>()
                for (tr in freshCandidates) {
                    if (freshSeeds.size >= 2) break
                    val a = tr.artist.trim().lowercase(Locale.ROOT)
                    if (a.isNotEmpty() && a in usedArtists) continue
                    freshSeeds.add(tr.videoId)
                    if (a.isNotEmpty()) usedArtists.add(a)
                }
                if (freshSeeds.isNotEmpty()) {
                    _uiState.update { it.copy(mixUsedSeeds = it.mixUsedSeeds + freshSeeds) }
                    val extra = InnerTubeClient.fetchMultiSeedMix(
                        seedVideoIds = freshSeeds,
                        excludeIds = recentIds + _uiState.value.mixActiveIds,
                        cookie = cookie,
                        hl = hl,
                        gl = gl,
                    )
                    if (myGen != mixGeneration) return@launch
                    if (extra.isNotEmpty()) {
                        emptyMixRefillAttempts = 0
                        nextMixRefillAllowedMs = 0L
                        _uiState.update { it.copy(mixActiveIds = it.mixActiveIds + extra.map { t -> t.videoId }) }
                        playerController.appendMixTracks(extra, recentIds = recentIds)
                    } else {
                        emptyMixRefillAttempts = (emptyMixRefillAttempts + 1).coerceAtMost(4)
                        nextMixRefillAllowedMs = System.currentTimeMillis() + (30_000L shl (emptyMixRefillAttempts - 1))
                    }
                } else {
                    emptyMixRefillAttempts = (emptyMixRefillAttempts + 1).coerceAtMost(4)
                    nextMixRefillAllowedMs = System.currentTimeMillis() + (30_000L shl (emptyMixRefillAttempts - 1))
                }
            } finally {
                if (myGen == mixGeneration) {
                    _uiState.update { it.copy(mixRefilling = false) }
                }
            }
        }
    }

    fun downloadTrack(track: Track, cookie: String?) {
        val currentState = _uiState.value.downloads[track.videoId]
        if (currentState is TrackDownloadState.Downloading) return
        val uncutEnabled = settingsStore.settings.value.uncutEnabled
        val job = viewModelScope.launch {
            try {
                com.mmsalww.dev.betamusic.data.TrackDownloader.downloadTrack(
                    context = getApplication(),
                    track = track,
                    uncutEnabled = uncutEnabled,
                    cookie = cookie,
                ) { dlState ->
                    putDownloadState(track.videoId, dlState)
                }
            } finally {
                downloadJobs.remove(track.videoId)
            }
        }
        downloadJobs[track.videoId] = job
    }

    fun cancelDownload(videoId: String) {
        downloadJobs.remove(videoId)?.cancel()
        _uiState.update { st ->
            if (videoId !in st.downloads) st
            else st.copy(downloads = st.downloads - videoId)
        }
    }

    override fun onCleared() {
        downloadJobs.values.forEach { it.cancel() }
        downloadJobs.clear()
        settingsStore.close()
        playerController.release()
        super.onCleared()
    }
}
