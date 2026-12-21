package com.bettermusic.app

import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.bettermusic.app.data.AlbumPage
import com.bettermusic.app.data.ArtistPage
import com.bettermusic.app.data.ArtistResult
import com.bettermusic.app.data.ArtistShelfItem
import com.bettermusic.app.data.HomeFeed
import com.bettermusic.app.data.InnerTubeClient
import com.bettermusic.app.data.SearchResults
import com.bettermusic.app.data.SettingsStore
import com.bettermusic.app.data.Track
import com.bettermusic.app.playback.PlayerController
import com.bettermusic.app.ui.components.MiniPlayerBar
import com.bettermusic.app.ui.i18n.AppLanguage
import com.bettermusic.app.ui.i18n.stringsFor
import com.bettermusic.app.ui.screens.AlbumScreen
import com.bettermusic.app.ui.screens.ArtistScreen
import com.bettermusic.app.ui.screens.HomeScreen
import com.bettermusic.app.ui.screens.LibraryScreen
import com.bettermusic.app.ui.screens.LoginDialog
import com.bettermusic.app.ui.screens.NowPlayingSheet
import com.bettermusic.app.ui.screens.SearchScreen
import com.bettermusic.app.ui.screens.SettingsScreen
import com.bettermusic.app.ui.theme.AccentPalette
import com.bettermusic.app.ui.theme.AppThemeStyle
import com.bettermusic.app.ui.theme.BetterMusicTheme
import com.bettermusic.app.ui.theme.GruvboxAccent
import com.bettermusic.app.ui.theme.parseHexColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val splitArtistRegex = Regex("""\s+(?:и|&|x|feat\.?|ft\.?)\s+|,\s*""", RegexOption.IGNORE_CASE)

class MainActivity : ComponentActivity() {
    private lateinit var settingsStore: SettingsStore
    private lateinit var playerController: PlayerController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settingsStore = SettingsStore(this)
        playerController = PlayerController(this)

        setContent {
            BetterMusicApp(
                settingsStore = settingsStore,
                playerController = playerController,
            )
        }
    }

    override fun onDestroy() {
        playerController.release()
        super.onDestroy()
    }
}

@Composable
private fun BetterMusicApp(
    settingsStore: SettingsStore,
    playerController: PlayerController,
) {
    val settings by settingsStore.settings.collectAsStateWithLifecycle()
    val likedTracks by settingsStore.likedTracks.collectAsStateWithLifecycle()
    val history by settingsStore.history.collectAsStateWithLifecycle()
    val historyLoaded by settingsStore.historyLoaded.collectAsStateWithLifecycle()
    val authCookie by settingsStore.authCookie.collectAsStateWithLifecycle()
    val accountInfo by settingsStore.accountInfo.collectAsStateWithLifecycle()
    val currentVideoId by remember(playerController) {
        playerController.state.map { it.currentTrack?.videoId }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    val isPlaying by remember(playerController) {
        playerController.state.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)

    val language = AppLanguage.fromCode(settings.language)
    val hl = language.code.substringBefore("_")
    val gl = language.code.substringAfter("_", "RU")
    val strings = stringsFor(language)
    val style = AppThemeStyle.entries.firstOrNull { it.id == settings.themeStyle } ?: AppThemeStyle.MD3
    val palette = AccentPalette.entries.firstOrNull { it.id == settings.palette } ?: AccentPalette.LAVENDER
    val gruvbox = GruvboxAccent.entries.firstOrNull { it.id == settings.gruvboxAccent } ?: GruvboxAccent.YELLOW

    LaunchedEffect(
        settings.sponsorBlockEnabled,
        settings.sponsorCategories,
        settings.syncedLyricsEnabled,
        settings.lyricsProvider,
        authCookie,
    ) {
        playerController.updateFlags(
            sponsorBlock = settings.sponsorBlockEnabled,
            syncedLyrics = settings.syncedLyricsEnabled,
            cookie = authCookie,
            categories = settings.sponsorCategories,
            provider = settings.lyricsProvider,
        )
    }

    val scope = rememberCoroutineScope()
    var activeTab by remember { mutableIntStateOf(0) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showLogin by remember { mutableStateOf(false) }
    var homeFeed by remember { mutableStateOf(HomeFeed()) }
    var homeLoading by remember { mutableStateOf(true) }
    var remoteLiked by remember { mutableStateOf<List<Track>>(emptyList()) }
    var hiddenRemoteLikeIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf(SearchResults()) }
    var searchLoading by remember { mutableStateOf(false) }
    var selectedArtist by remember { mutableStateOf<ArtistResult?>(null) }
    var artistPage by remember { mutableStateOf<ArtistPage?>(null) }
    var artistLoading by remember { mutableStateOf(false) }
    var selectedAlbum by remember { mutableStateOf<ArtistShelfItem?>(null) }
    var albumPage by remember { mutableStateOf<AlbumPage?>(null) }
    var albumLoading by remember { mutableStateOf(false) }
    var artistPickerChoices by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var artistJob by remember { mutableStateOf<Job?>(null) }
    var albumJob by remember { mutableStateOf<Job?>(null) }

    val openArtist: (ArtistResult) -> Unit = { artist ->
        artistJob?.cancel()
        selectedAlbum = null
        selectedArtist = artist
        artistPage = null
        artistLoading = true
        artistJob = scope.launch {
            artistPage = InnerTubeClient.fetchArtistPage(
                browseId = artist.browseId,
                fallbackName = artist.name,
                fallbackSubtitle = artist.subtitle,
                fallbackArtwork = artist.artworkUrl,
                hl = hl,
                gl = gl,
                cookie = authCookie,
            )
            artistLoading = false
        }
    }

    val openAlbum: (ArtistShelfItem) -> Unit = { item ->
        val bid = item.browseId
        if (!bid.isNullOrBlank()) {
            albumJob?.cancel()
            selectedAlbum = item
            albumPage = null
            albumLoading = true
            albumJob = scope.launch {
                albumPage = InnerTubeClient.fetchAlbumPage(
                    browseId = bid,
                    fallbackTitle = item.title,
                    fallbackSubtitle = item.subtitle,
                    fallbackArtwork = item.artworkUrl,
                    hl = hl,
                    gl = gl,
                    cookie = authCookie,
                )
                albumLoading = false
            }
        }
    }

    val openArtistByName: (String, Track?) -> Unit = { rawName, sourceTrack ->
        val split = rawName
            .split(splitArtistRegex)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        if (split.size > 1) {
            artistPickerChoices = split
        } else {
            val targetName = split.firstOrNull() ?: rawName.trim()
            if (targetName.isNotBlank()) {
                showNowPlaying = false
                val directId = sourceTrack?.artistBrowseId?.takeIf { it.startsWith("UC") }
                if (directId != null && split.size <= 1) {
                    openArtist(ArtistResult(browseId = directId, name = targetName))
                } else {
                    scope.launch {
                        val exactId = if (sourceTrack != null && split.size <= 1) {
                            InnerTubeClient.fetchTrackArtistBrowseId(
                                videoId = sourceTrack.videoId,
                                hl = hl,
                                gl = gl,
                                cookie = authCookie,
                            )
                        } else null
                        if (exactId != null) {
                            openArtist(ArtistResult(browseId = exactId, name = targetName))
                        } else {
                            val res = InnerTubeClient.searchAll(targetName, hl = hl, gl = gl, cookie = authCookie)
                            val found = res.artists.firstOrNull { it.name.equals(targetName, ignoreCase = true) }
                                ?: res.artists.firstOrNull()
                            if (found != null) {
                                openArtist(found)
                            } else {
                                searchQuery = targetName
                                activeTab = 1
                                selectedArtist = null
                                selectedAlbum = null
                                searchResults = res
                            }
                        }
                    }
                }
            }
        }
    }

    BackHandler(enabled = selectedAlbum != null || selectedArtist != null) {
        if (selectedAlbum != null) {
            selectedAlbum = null
        } else {
            selectedArtist = null
        }
    }

    val loadHome: () -> Unit = {
        scope.launch {
            homeLoading = true
            homeFeed = InnerTubeClient.fetchHomeFeed(hl = hl, gl = gl, cookie = authCookie)
            homeLoading = false
        }
    }

    val runSearch: (String) -> Unit = { q ->
        searchJob?.cancel()
        searchJob = scope.launch {
            searchLoading = true
            searchResults = InnerTubeClient.searchAll(q, hl = hl, gl = gl, cookie = authCookie)
            searchLoading = false
        }
    }

    LaunchedEffect(language.code, authCookie) {
        loadHome()
        val c = authCookie
        if (!c.isNullOrBlank()) {
            remoteLiked = InnerTubeClient.fetchLikedSongs(cookie = c, hl = hl, gl = gl)
            InnerTubeClient.fetchAccountInfo(cookie = c, hl = hl, gl = gl)?.let {
                settingsStore.setAccountInfo(it)
            }
        } else {
            remoteLiked = emptyList()
        }
    }

    val allLikedTracks = remember(likedTracks, remoteLiked, hiddenRemoteLikeIds) {
        (likedTracks + remoteLiked.filterNot { it.videoId in hiddenRemoteLikeIds })
            .distinctBy { it.videoId }
    }
    val likedIds = remember(allLikedTracks) { allLikedTracks.map { it.videoId }.toSet() }
    val toggleLikeSafe: (Track) -> Unit = { track ->
        val isRemote = remoteLiked.any { it.videoId == track.videoId }
        val isLocal = likedTracks.any { it.videoId == track.videoId }
        if (isRemote && track.videoId !in hiddenRemoteLikeIds && !isLocal) {
            hiddenRemoteLikeIds = hiddenRemoteLikeIds + track.videoId
        } else if (isRemote && track.videoId in hiddenRemoteLikeIds) {
            hiddenRemoteLikeIds = hiddenRemoteLikeIds - track.videoId
        } else {
            settingsStore.toggleLike(track)
        }
    }
    val isSignedIn = !authCookie.isNullOrBlank()

    LaunchedEffect(currentVideoId, likedIds) {
        val isLiked = currentVideoId != null && currentVideoId in likedIds
        playerController.updateLikeState(isLiked) { toggleLikeSafe(it) }
    }

    var didRestoreLastTrack by remember { mutableStateOf(false) }
    LaunchedEffect(historyLoaded) {
        if (!didRestoreLastTrack && historyLoaded && currentVideoId == null) {
            didRestoreLastTrack = true
            val last = history.firstOrNull()
            if (last != null) {
                playerController.restoreLastTrack(last, history)
            }
        }
    }

    val customAccentColor = remember(settings.palette, settings.gruvboxAccent, settings.themeStyle, settings.customAccentHex) {
        val isCustom = if (settings.themeStyle == AppThemeStyle.GRUVBOX.id) {
            settings.gruvboxAccent == "custom"
        } else {
            settings.palette == "custom"
        }
        if (isCustom) parseHexColor(settings.customAccentHex) else null
    }

    BetterMusicTheme(
        style = style,
        palette = palette,
        gruvboxAccent = gruvbox,
        customAccent = customAccentColor,
        darkTheme = settings.darkMode,
        dynamicColor = settings.dynamicColor,
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Column {
                    MiniPlayerBarHost(
                        playerController = playerController,
                        onExpand = { showNowPlaying = true },
                    )
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        NavigationBarItem(
                            selected = activeTab == 0 && selectedArtist == null && selectedAlbum == null,
                            onClick = { activeTab = 0; selectedArtist = null; selectedAlbum = null },
                            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                            label = { Text(strings.tabHome) },
                        )
                        NavigationBarItem(
                            selected = activeTab == 1 && selectedArtist == null && selectedAlbum == null,
                            onClick = { activeTab = 1; selectedArtist = null; selectedAlbum = null },
                            icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            label = { Text(strings.tabSearch) },
                        )
                        NavigationBarItem(
                            selected = activeTab == 2 && selectedArtist == null && selectedAlbum == null,
                            onClick = { activeTab = 2; selectedArtist = null; selectedAlbum = null },
                            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                            label = { Text(strings.tabLibrary) },
                        )
                        NavigationBarItem(
                            selected = activeTab == 3 && selectedArtist == null && selectedAlbum == null,
                            onClick = { activeTab = 3; selectedArtist = null; selectedAlbum = null },
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            label = { Text(strings.tabSettings) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (activeTab) {
                    0 -> HomeScreen(
                        strings = strings,
                        chips = homeFeed.chips,
                        speedDial = homeFeed.speedDial,
                        shelves = homeFeed.shelves,
                        recentTracks = history,
                        likedIds = likedIds,
                        currentVideoId = currentVideoId,
                        isPlaying = isPlaying,
                        onTogglePlayPause = { playerController.togglePlayPause() },
                        isSignedIn = isSignedIn,
                        accountInfo = accountInfo,
                        isLoading = homeLoading,
                        hidePodcasts = settings.hidePodcasts,
                        hideMixes = settings.hideMixes,
                        hideVideos = settings.hideVideos,
                        onPlayTrack = { track, queue ->
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onStartMix = { starter, queue ->
                            playerController.playTrack(starter, queue) { settingsStore.recordHistory(it) }
                            val recentIds = history.take(30).mapTo(mutableSetOf()) { it.videoId }
                            val seedCandidates = (listOf(starter) + queue + likedTracks.shuffled() + history.drop(3).shuffled())
                                .distinctBy { it.videoId }
                            val seeds = mutableListOf<String>()
                            val usedArtists = mutableSetOf<String>()
                            for (tr in seedCandidates) {
                                if (seeds.size >= 4) break
                                val a = tr.artist.trim().lowercase(java.util.Locale.ROOT)
                                if (a.isNotEmpty() && a in usedArtists) continue
                                seeds.add(tr.videoId)
                                if (a.isNotEmpty()) usedArtists.add(a)
                            }
                            scope.launch {
                                val related = InnerTubeClient.fetchMultiSeedMix(
                                    seedVideoIds = seeds,
                                    excludeIds = recentIds + starter.videoId,
                                    cookie = authCookie,
                                    hl = hl,
                                    gl = gl,
                                )
                                playerController.appendMixTracks(related, recentIds = recentIds)
                            }
                        },
                        onToggleLike = { toggleLikeSafe(it) },
                        onChipClick = { chip ->
                            searchQuery = chip
                            activeTab = 1
                            runSearch(chip)
                        },
                        onOpenSearch = { activeTab = 1 },
                        onOpenAccount = { if (isSignedIn) activeTab = 3 else showLogin = true },
                        onRetry = loadHome,
                    )
                    1 -> SearchScreen(
                        strings = strings,
                        query = searchQuery,
                        results = searchResults,
                        isLoading = searchLoading,
                        currentVideoId = currentVideoId,
                        likedIds = likedIds,
                        onQueryChange = {
                            searchQuery = it
                            if (it.isBlank()) searchResults = SearchResults()
                        },
                        onSearch = { runSearch(searchQuery) },
                        onArtistClick = { artist -> openArtist(artist) },
                        onPlayTrack = { track, queue ->
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { toggleLikeSafe(it) },
                    )
                    2 -> LibraryScreen(
                        strings = strings,
                        likedTracks = allLikedTracks,
                        currentVideoId = currentVideoId,
                        onPlayTrack = { track, queue ->
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { toggleLikeSafe(it) },
                    )
                    3 -> SettingsScreen(
                        strings = strings,
                        settings = settings,
                        isSignedIn = isSignedIn,
                        accountInfo = accountInfo,
                        onOpenLogin = { showLogin = true },
                        onSignOut = {
                            settingsStore.setAuthCookie(null)
                            CookieManager.getInstance().removeAllCookies(null)
                        },
                        onUpdate = { settingsStore.update(it) },
                    )
                }

                selectedArtist?.let { artist ->
                    ArtistScreen(
                        strings = strings,
                        artist = artist,
                        page = artistPage,
                        isLoading = artistLoading,
                        currentVideoId = currentVideoId,
                        likedIds = likedIds,
                        onBack = { selectedArtist = null },
                        onPlayTrack = { track, queue ->
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { toggleLikeSafe(it) },
                        onOpenAlbum = { openAlbum(it) },
                        onOpenArtist = { openArtist(it) },
                    )
                }

                selectedAlbum?.let { album ->
                    AlbumScreen(
                        strings = strings,
                        albumItem = album,
                        page = albumPage,
                        isLoading = albumLoading,
                        currentVideoId = currentVideoId,
                        likedIds = likedIds,
                        onBack = { selectedAlbum = null },
                        onPlayTrack = { track, queue ->
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { toggleLikeSafe(it) },
                    )
                }
            }
        }

        if (showLogin) {
            LoginDialog(
                onDismiss = { showLogin = false },
                onSignedIn = { cookie ->
                    settingsStore.setAuthCookie(cookie)
                    showLogin = false
                },
            )
        }

        if (showNowPlaying && currentVideoId != null) {
            NowPlayingSheetHost(
                strings = strings,
                playerController = playerController,
                likedIds = likedIds,
                onDismiss = { showNowPlaying = false },
                onToggleLike = { toggleLikeSafe(it) },
                onArtistClick = { name, track -> openArtistByName(name, track) },
            )
        }

        if (artistPickerChoices.isNotEmpty()) {
            AlertDialog(
                onDismissRequest = { artistPickerChoices = emptyList() },
                title = { Text(text = "Выберите исполнителя") },
                text = {
                    Column {
                        artistPickerChoices.forEach { artistName ->
                            Text(
                                text = artistName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        artistPickerChoices = emptyList()
                                        openArtistByName(artistName, null)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                            )
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { artistPickerChoices = emptyList() }) {
                        Text(text = "Отмена")
                    }
                },
            )
        }
    }
}

@Composable
private fun MiniPlayerBarHost(
    playerController: PlayerController,
    onExpand: () -> Unit,
) {
    val playback by playerController.state.collectAsStateWithLifecycle()
    if (playback.currentTrack != null) {
        MiniPlayerBar(
            playback = playback,
            onExpand = onExpand,
            onTogglePlay = { playerController.togglePlayPause() },
            onNext = { playerController.skipNext() },
        )
    }
}

@Composable
private fun NowPlayingSheetHost(
    strings: com.bettermusic.app.ui.i18n.UiStrings,
    playerController: PlayerController,
    likedIds: Set<String>,
    onDismiss: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onArtistClick: (String, Track?) -> Unit,
) {
    val playback by playerController.state.collectAsStateWithLifecycle()
    val current = playback.currentTrack ?: return
    NowPlayingSheet(
        strings = strings,
        playback = playback,
        isLiked = current.videoId in likedIds,
        onDismiss = onDismiss,
        onTogglePlay = { playerController.togglePlayPause() },
        onPrev = { playerController.skipPrevious() },
        onNext = { playerController.skipNext() },
        onSeek = { playerController.seekTo(it) },
        onToggleLike = onToggleLike,
        onSetSleepTimer = { playerController.setSleepTimer(it) },
        onArtistClick = { name -> onArtistClick(name, current) },
    )
}
