package com.mmsalww.dev.betamusic

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil.compose.AsyncImage
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.playback.PlayerController
import com.mmsalww.dev.betamusic.ui.components.MiniPlayerBar
import com.mmsalww.dev.betamusic.ui.i18n.AppLanguage
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings
import com.mmsalww.dev.betamusic.ui.i18n.stringsFor
import com.mmsalww.dev.betamusic.ui.screens.AlbumScreen
import com.mmsalww.dev.betamusic.ui.screens.ArtistScreen
import com.mmsalww.dev.betamusic.ui.screens.HomeScreen
import com.mmsalww.dev.betamusic.ui.screens.LibraryScreen
import com.mmsalww.dev.betamusic.ui.screens.LoginDialog
import com.mmsalww.dev.betamusic.ui.screens.NowPlayingSheet
import com.mmsalww.dev.betamusic.ui.screens.SearchScreen
import com.mmsalww.dev.betamusic.ui.screens.SettingsScreen
import com.mmsalww.dev.betamusic.ui.theme.AccentPalette
import com.mmsalww.dev.betamusic.ui.theme.AppThemeStyle
import com.mmsalww.dev.betamusic.ui.theme.BetterMusicTheme
import com.mmsalww.dev.betamusic.ui.theme.GruvboxAccent
import com.mmsalww.dev.betamusic.ui.theme.parseHexColor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var pendingDownload: Pair<Track, String?>? = null
    private var storagePermissionDeniedMessage: String = "Storage permission is required to save downloads"
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.playerController.refreshNotification()
        }
    }
    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val pending = pendingDownload
        pendingDownload = null
        if (granted && pending != null) {
            viewModel.downloadTrack(pending.first, pending.second)
        } else if (!granted) {
            android.widget.Toast.makeText(this, storagePermissionDeniedMessage, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    internal fun requestDownloadWithPermission(track: Track, cookie: String?, deniedMessage: String) {
        storagePermissionDeniedMessage = deniedMessage
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingDownload = track to cookie
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        viewModel.downloadTrack(track, cookie)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        setContent {
            BetterMusicApp(
                viewModel = viewModel,
                onRequestDownload = { track, cookie, deniedMsg ->
                    requestDownloadWithPermission(track, cookie, deniedMsg)
                },
            )
        }
    }
}

@Composable
private fun BetterMusicApp(
    viewModel: MainViewModel,
    onRequestDownload: (Track, String?, String) -> Unit,
) {
    val settingsStore = viewModel.settingsStore
    val playerController = viewModel.playerController
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val settings by settingsStore.settings.collectAsStateWithLifecycle()
    val likedTracks by settingsStore.likedTracks.collectAsStateWithLifecycle()
    val history by settingsStore.history.collectAsStateWithLifecycle()
    val historyLoaded by settingsStore.historyLoaded.collectAsStateWithLifecycle()
    val authCookie by settingsStore.authCookie.collectAsStateWithLifecycle()
    val authLoaded by settingsStore.authLoaded.collectAsStateWithLifecycle()
    val accountInfo by settingsStore.accountInfo.collectAsStateWithLifecycle()

    val currentVideoId by remember(playerController) {
        playerController.state.map { it.currentTrack?.videoId }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    val isPlaying by remember(playerController) {
        playerController.state.map { it.isPlaying }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val queueIndex by remember(playerController) {
        playerController.state.map { it.queueIndex }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = -1)
    val queueSize by remember(playerController) {
        playerController.state.map { it.queue.size }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = 0)

    val language = remember(settings.language) { AppLanguage.fromCode(settings.language) }
    val hl = remember(language) { language.code.substringBefore("_") }
    val gl = remember(language) { language.code.substringAfter("_", "RU") }
    val strings = remember(language) { stringsFor(language) }
    val style = remember(settings.themeStyle) {
        AppThemeStyle.entries.firstOrNull { it.id == settings.themeStyle } ?: AppThemeStyle.MD3
    }
    val palette = remember(settings.palette) {
        AccentPalette.entries.firstOrNull { it.id == settings.palette } ?: AccentPalette.LAVENDER
    }
    val gruvbox = remember(settings.gruvboxAccent) {
        GruvboxAccent.entries.firstOrNull { it.id == settings.gruvboxAccent } ?: GruvboxAccent.YELLOW
    }

    LaunchedEffect(
        settings.sponsorBlockEnabled,
        settings.sponsorCategories,
        settings.syncedLyricsEnabled,
        settings.lyricsProvider,
        settings.uncutEnabled,
        authCookie,
    ) {
        playerController.updateFlags(
            sponsorBlock = settings.sponsorBlockEnabled,
            syncedLyrics = settings.syncedLyricsEnabled,
            cookie = authCookie,
            categories = settings.sponsorCategories,
            provider = settings.lyricsProvider,
            uncut = settings.uncutEnabled,
        )
    }

    BackHandler(enabled = ui.selectedAlbum != null || ui.selectedArtist != null) {
        keyboardController?.hide()
        focusManager.clearFocus()
        if (ui.selectedAlbum != null) {
            viewModel.clearSelectedAlbum()
        } else {
            viewModel.clearSelectedArtist()
        }
    }

    LaunchedEffect(ui.activeTab, ui.selectedArtist?.browseId, ui.selectedAlbum?.browseId, ui.showNowPlaying) {
        if (ui.activeTab != 1 || ui.selectedArtist != null || ui.selectedAlbum != null || ui.showNowPlaying) {
            keyboardController?.hide()
            focusManager.clearFocus()
        }
    }

    LaunchedEffect(language.code, authCookie, authLoaded) {
        if (!authLoaded) return@LaunchedEffect
        viewModel.loadHome(hl = hl, gl = gl, cookie = authCookie)
        viewModel.syncAuthState(hl = hl, gl = gl, cookie = authCookie)
    }

    LaunchedEffect(Unit) {
        viewModel.checkForUpdate()
    }

    val allLikedTracks = remember(likedTracks, ui.remoteLiked, ui.hiddenRemoteLikeIds) {
        (likedTracks + ui.remoteLiked.filterNot { it.videoId in ui.hiddenRemoteLikeIds })
            .distinctBy { it.videoId }
    }
    val likedIds = remember(allLikedTracks) { allLikedTracks.map { it.videoId }.toSet() }
    val isSignedIn = !authCookie.isNullOrBlank()

    LaunchedEffect(currentVideoId, likedIds) {
        val isLiked = currentVideoId != null && currentVideoId in likedIds
        playerController.updateLikeState(isLiked) { viewModel.toggleLikeSafe(it) }
    }

    // Auto-reset mix state if the user plays a track outside the current mix queue
    val isMixActive = currentVideoId != null && currentVideoId in ui.mixActiveIds
    LaunchedEffect(currentVideoId) {
        if (currentVideoId != null && ui.mixActiveIds.isNotEmpty() && currentVideoId !in ui.mixActiveIds) {
            viewModel.resetMix()
        }
    }

    // Auto-refill Android multi-seed mix queue when fewer than 4 tracks remain
    LaunchedEffect(currentVideoId, queueIndex, queueSize) {
        if (!isMixActive || ui.mixRefilling || queueSize <= 0) return@LaunchedEffect
        val remaining = queueSize - 1 - queueIndex
        if (remaining >= 4) return@LaunchedEffect
        viewModel.refillMixIfNeeded(hl = hl, gl = gl, cookie = authCookie)
    }

    LaunchedEffect(historyLoaded) {
        if (!ui.didRestoreLastTrack && historyLoaded && playerController.state.value.currentTrack == null) {
            val latestHistory = settingsStore.history.value
            viewModel.markLastTrackRestored()
            val last = latestHistory.firstOrNull()
            if (last != null) {
                playerController.restoreLastTrack(last, latestHistory)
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
                        strings = strings,
                        playerController = playerController,
                        onExpand = { viewModel.setShowNowPlaying(true) },
                    )
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        NavigationBarItem(
                            selected = ui.activeTab == 0 && ui.selectedArtist == null && ui.selectedAlbum == null,
                            onClick = { viewModel.setActiveTab(0) },
                            icon = { Icon(Icons.Rounded.Home, contentDescription = null) },
                            label = { Text(strings.tabHome, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                        NavigationBarItem(
                            selected = ui.activeTab == 1 && ui.selectedArtist == null && ui.selectedAlbum == null,
                            onClick = { viewModel.setActiveTab(1) },
                            icon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            label = { Text(strings.tabSearch, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                        NavigationBarItem(
                            selected = ui.activeTab == 2 && ui.selectedArtist == null && ui.selectedAlbum == null,
                            onClick = { viewModel.setActiveTab(2) },
                            icon = { Icon(Icons.Rounded.LibraryMusic, contentDescription = null) },
                            label = { Text(strings.tabLibrary, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                        NavigationBarItem(
                            selected = ui.activeTab == 3 && ui.selectedArtist == null && ui.selectedAlbum == null,
                            onClick = { viewModel.setActiveTab(3) },
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            label = { Text(strings.tabSettings, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                when (ui.activeTab) {
                    0 -> HomeScreen(
                        strings = strings,
                        chips = ui.homeFeed.chips,
                        speedDial = ui.homeFeed.speedDial,
                        shelves = ui.homeFeed.shelves,
                        recentTracks = history,
                        likedIds = likedIds,
                        currentVideoId = currentVideoId,
                        isPlaying = isPlaying,
                        isMixActive = isMixActive,
                        onTogglePlayPause = { playerController.togglePlayPause() },
                        isSignedIn = isSignedIn,
                        accountInfo = accountInfo,
                        isLoading = ui.homeLoading,
                        hidePodcasts = settings.hidePodcasts,
                        hideMixes = settings.hideMixes,
                        hideVideos = settings.hideVideos,
                        newDesign = settings.newDesign,
                        onPlayTrack = { track, queue ->
                            viewModel.resetMix()
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onStartMix = { starter, queue ->
                            viewModel.startMix(starter, queue, hl = hl, gl = gl, cookie = authCookie)
                        },
                        onToggleLike = { viewModel.toggleLikeSafe(it) },
                        onChipClick = { chip ->
                            viewModel.setSearchQuery(chip)
                            viewModel.setActiveTab(1, clearOverlays = false)
                            viewModel.runSearch(chip, hl = hl, gl = gl, cookie = authCookie)
                        },
                        onOpenSearch = { viewModel.setActiveTab(1, clearOverlays = false) },
                        onOpenAccount = { if (isSignedIn) viewModel.setActiveTab(3, clearOverlays = false) else viewModel.setShowLogin(true) },
                        onRetry = { viewModel.loadHome(hl = hl, gl = gl, cookie = authCookie) },
                    )
                    1 -> SearchScreen(
                        strings = strings,
                        query = ui.searchQuery,
                        results = ui.searchResults,
                        isLoading = ui.searchLoading,
                        currentVideoId = currentVideoId,
                        likedIds = likedIds,
                        onQueryChange = { viewModel.setSearchQuery(it) },
                        onSearch = { viewModel.runSearch(ui.searchQuery, hl = hl, gl = gl, cookie = authCookie) },
                        onArtistClick = { artist -> viewModel.openArtist(artist, hl = hl, gl = gl, cookie = authCookie) },
                        onPlayTrack = { track, queue ->
                            viewModel.resetMix()
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { viewModel.toggleLikeSafe(it) },
                    )
                    2 -> LibraryScreen(
                        strings = strings,
                        likedTracks = allLikedTracks,
                        currentVideoId = currentVideoId,
                        onPlayTrack = { track, queue ->
                            viewModel.resetMix()
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { viewModel.toggleLikeSafe(it) },
                    )
                    3 -> SettingsScreen(
                        strings = strings,
                        settings = settings,
                        isSignedIn = isSignedIn,
                        accountInfo = accountInfo,
                        onOpenLogin = { viewModel.setShowLogin(true) },
                        onSignOut = {
                            viewModel.resetMix()
                            playerController.onSignOut()
                            com.mmsalww.dev.betamusic.data.InnerTubeClient.clearCaches()
                            settingsStore.setAuthCookie(null)
                            val cm = CookieManager.getInstance()
                            cm.removeAllCookies { cm.flush() }
                            android.webkit.WebStorage.getInstance().deleteAllData()
                        },
                        onUpdate = { settingsStore.update(it) },
                    )
                }

                ui.selectedArtist?.let { artist ->
                    ArtistScreen(
                        strings = strings,
                        artist = artist,
                        page = ui.artistPage,
                        isLoading = ui.artistLoading,
                        currentVideoId = currentVideoId,
                        likedIds = likedIds,
                        onBack = { viewModel.clearSelectedArtist() },
                        onPlayTrack = { track, queue ->
                            viewModel.resetMix()
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { viewModel.toggleLikeSafe(it) },
                        onOpenAlbum = { viewModel.openAlbum(it, hl = hl, gl = gl, cookie = authCookie) },
                        onOpenArtist = { viewModel.openArtist(it, hl = hl, gl = gl, cookie = authCookie) },
                    )
                }

                ui.selectedAlbum?.let { album ->
                    AlbumScreen(
                        strings = strings,
                        albumItem = album,
                        page = ui.albumPage,
                        isLoading = ui.albumLoading,
                        currentVideoId = currentVideoId,
                        likedIds = likedIds,
                        onBack = { viewModel.clearSelectedAlbum() },
                        onPlayTrack = { track, queue ->
                            viewModel.resetMix()
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { viewModel.toggleLikeSafe(it) },
                    )
                }

                ui.updateTag?.let { tag ->
                    val ctx = LocalContext.current
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp, start = 16.dp, end = 16.dp),
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        tonalElevation = 3.dp,
                        shadowElevation = 4.dp,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                        ),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Text(
                                text = if (ui.updateNeedsPermission) {
                                    strings.updateAllowInstall
                                } else {
                                    strings.updateAvailable.replace("%s", tag)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            val downloadingPct = ui.updateProgress
                            val canInApp = !ui.updateApkUrl.isNullOrBlank() && !ui.updateError
                            Button(
                                enabled = downloadingPct == null,
                                onClick = {
                                    if (canInApp) {
                                        viewModel.startInAppUpdate()
                                    } else {
                                        runCatching {
                                            val intent = Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://github.com/valdr1210/beta-music-android/releases/latest"),
                                            )
                                            ctx.startActivity(intent)
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = if (downloadingPct != null) "$downloadingPct%" else strings.download,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            IconButton(
                                onClick = { viewModel.dismissUpdate() },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = strings.close,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (ui.showLogin) {
            LoginDialog(
                strings = strings,
                onDismiss = { viewModel.setShowLogin(false) },
                onSignedIn = { cookie ->
                    settingsStore.setAuthCookie(cookie)
                    viewModel.setShowLogin(false)
                },
            )
        }

        if (ui.showNowPlaying && currentVideoId != null) {
            NowPlayingSheetHost(
                strings = strings,
                playerController = playerController,
                likedIds = likedIds,
                onDismiss = { viewModel.setShowNowPlaying(false) },
                onToggleLike = { viewModel.toggleLikeSafe(it) },
                onArtistClick = { name, track -> viewModel.openArtistByName(name, track, hl = hl, gl = gl, cookie = authCookie) },
                onStartMix = { track -> viewModel.startMix(track, listOf(track), hl = hl, gl = gl, cookie = authCookie) },
                onClearQueue = { viewModel.resetMix() },
                downloads = ui.downloads,
                onDownload = { track ->
                    onRequestDownload(track, authCookie, strings.storagePermissionNeeded)
                },
                onCancelDownload = { videoId -> viewModel.cancelDownload(videoId) },
            )
        }

        if (ui.artistPickerChoices.isNotEmpty()) {
            Dialog(onDismissRequest = { viewModel.clearArtistPicker() }) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 22.dp),
                    ) {
                        Text(
                            text = strings.chooseArtist,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            ui.artistPickerChoices.forEach { artistName ->
                                val resolvedArtist = ui.artistPickerArtists[artistName]
                                val avatarUrl = resolvedArtist?.artworkUrl.orEmpty()
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                                    border = BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable {
                                            viewModel.clearArtistPicker()
                                            if (resolvedArtist != null) {
                                                viewModel.setShowNowPlaying(false)
                                                viewModel.openArtist(resolvedArtist, hl = hl, gl = gl, cookie = authCookie)
                                            } else {
                                                viewModel.openArtistByName(artistName, null, hl = hl, gl = gl, cookie = authCookie)
                                            }
                                        },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primaryContainer),
                                        ) {
                                            Text(
                                                text = artistName.firstOrNull()?.uppercase() ?: "?",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            )
                                            if (avatarUrl.isNotBlank()) {
                                                AsyncImage(
                                                    model = avatarUrl,
                                                    contentDescription = artistName,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(CircleShape),
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Text(
                                            text = artistName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        TextButton(
                            onClick = { viewModel.clearArtistPicker() },
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = strings.cancel,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerBarHost(
    strings: UiStrings,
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
            strings = strings,
        )
    }
}

@Composable
private fun NowPlayingSheetHost(
    strings: UiStrings,
    playerController: PlayerController,
    likedIds: Set<String>,
    onDismiss: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onArtistClick: (String, Track?) -> Unit,
    onStartMix: (Track) -> Unit,
    onClearQueue: () -> Unit,
    downloads: Map<String, com.mmsalww.dev.betamusic.data.TrackDownloadState>,
    onDownload: (Track) -> Unit,
    onCancelDownload: (String) -> Unit,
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
        onPlayNext = { playerController.playNextInQueue(current) },
        onAddToQueue = { playerController.addToQueue(current) },
        onClearQueue = {
            onClearQueue()
            playerController.clearQueue()
        },
        onStartMix = { onStartMix(current) },
        downloadState = downloads[current.videoId],
        onDownload = { onDownload(current) },
        onCancelDownload = { onCancelDownload(current.videoId) },
    )
}
