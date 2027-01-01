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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.lifecycleScope
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.mmsalww.dev.betamusic.data.QrAuthClient
import kotlinx.coroutines.launch
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.playback.PlayerController
import com.mmsalww.dev.betamusic.ui.components.ImmersiveDialogBarsEffect
import com.mmsalww.dev.betamusic.ui.components.LocalOnTrackLongPress
import com.mmsalww.dev.betamusic.ui.components.LocalUncutEnabled
import com.mmsalww.dev.betamusic.ui.components.MiniPlayerBar
import com.mmsalww.dev.betamusic.ui.components.applyImmersiveBars
import com.mmsalww.dev.betamusic.ui.screens.TrackActionSheet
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

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val lang = AppLanguage.fromCode(viewModel.settingsStore.settings.value.language)
        val s = stringsFor(lang)
        if (granted) {
            openQrScannerUi(s.qrScanPrompt)
        } else {
            val isRu = lang == AppLanguage.RU
            android.widget.Toast.makeText(
                this,
                if (isRu) "Нужно разрешение на камеру для сканирования QR" else "Camera permission is required to scan QR codes",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
    }

    private val qrScanLauncher = registerForActivityResult(ScanContract()) { result ->
        val raw = result.contents ?: return@registerForActivityResult
        val cookie = viewModel.settingsStore.authCookie.value
        val isRu = AppLanguage.fromCode(viewModel.settingsStore.settings.value.language) == AppLanguage.RU
        if (cookie.isNullOrBlank()) {
            android.widget.Toast.makeText(
                this,
                if (isRu) "Сначала войдите в аккаунт" else "Sign in first",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return@registerForActivityResult
        }
        lifecycleScope.launch {
            val res = QrAuthClient.sendAuthToPc(raw, cookie)
            if (res.isFailure) {
                val err = res.exceptionOrNull()?.message ?: "error"
                val msg = if (isRu) "Ошибка QR-входа: $err" else "QR login failed: $err"
                android.widget.Toast.makeText(this@MainActivity, msg, android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openQrScannerUi(prompt: String) {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt(prompt)
            setBeepEnabled(false)
            setOrientationLocked(true)
        }
        qrScanLauncher.launch(options)
    }

    internal fun launchQrLoginScanner(cookie: String?, prompt: String, isRu: Boolean) {
        if (cookie.isNullOrBlank()) {
            android.widget.Toast.makeText(
                this,
                if (isRu) "Сначала войдите в аккаунт" else "Sign in first",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return
        }
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) {
            android.widget.Toast.makeText(
                this,
                if (isRu) "На устройстве нет камеры" else "No camera available on this device",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            return
        }
        openQrScannerUi(prompt)
    }

    private fun handleDeepLink(intent: Intent?) {
        val data = intent?.data ?: return
        val host = data.host?.lowercase(java.util.Locale.ROOT).orEmpty()
        val videoId = when {
            host == "youtu.be" -> data.lastPathSegment
            host.endsWith("youtube.com") -> data.getQueryParameter("v")
            else -> null
        }?.takeIf { it.isNotBlank() }
        val playlistId = if (host.endsWith("youtube.com")) {
            data.getQueryParameter("list")?.takeIf { it.isNotBlank() }
        } else {
            null
        }
        if (videoId != null || playlistId != null) {
            val lang = com.mmsalww.dev.betamusic.ui.i18n.AppLanguage.fromCode(viewModel.settingsStore.settings.value.language)
            val hl = lang.code.substringBefore("_")
            val gl = lang.code.substringAfter("_", "RU")
            viewModel.openDeepLink(
                videoId = videoId,
                playlistId = playlistId,
                hl = hl,
                gl = gl,
                cookie = viewModel.settingsStore.authCookie.value,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    private fun applyImmersiveSystemBars(hideStatus: Boolean = false) {
        applyImmersiveBars(window, window.decorView, hideStatus = hideStatus)
    }

    override fun onResume() {
        super.onResume()
        val isTablet = resources.configuration.screenWidthDp >= 840
        val isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && !isTablet
        applyImmersiveSystemBars(hideStatus = isLandscape)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val isTablet = resources.configuration.screenWidthDp >= 840
            val isLandscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && !isTablet
            applyImmersiveSystemBars(hideStatus = isLandscape)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.mmsalww.dev.betamusic.data.AppLog.init(applicationContext)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        @Suppress("DEPRECATION")
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        applyImmersiveSystemBars(
            hideStatus = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE &&
                resources.configuration.screenWidthDp < 840,
        )
        handleDeepLink(intent)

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
    val localPlaylists by settingsStore.localPlaylists.collectAsStateWithLifecycle()
    val searchHistory by settingsStore.searchHistory.collectAsStateWithLifecycle()
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val isTablet = configuration.screenWidthDp >= 840
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE && !isTablet
    val view = androidx.compose.ui.platform.LocalView.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    var longPressedTrack by remember { mutableStateOf<Track?>(null) }

    LaunchedEffect(
        isLandscape,
        imeVisible,
        ui.activeTab,
        ui.showNowPlaying,
        ui.showLogin,
        longPressedTrack != null,
        ui.selectedArtist != null,
        ui.selectedAlbum != null,
        ui.artistPickerChoices.isNotEmpty(),
    ) {
        if (!imeVisible) {
            val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
            applyImmersiveBars(window, view, hideStatus = isLandscape)
            kotlinx.coroutines.delay(250)
            applyImmersiveBars(window, view, hideStatus = isLandscape)
        }
    }

    val appCtx = LocalContext.current
    LaunchedEffect(settings.uncutEnabled) {
        if (settings.uncutEnabled) {
            com.mmsalww.dev.betamusic.data.UncutClient.prewarm(appCtx)
        }
    }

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

    LaunchedEffect(settings.eqEnabled, settings.eqPreset, settings.eqBands, settings.bassBoostStrength, settings.loudnessNormEnabled) {
        com.mmsalww.dev.betamusic.playback.AudioFxBridge.update(
            com.mmsalww.dev.betamusic.playback.AudioFxConfig(
                eqEnabled = settings.eqEnabled,
                preset = settings.eqPreset,
                bandsMb = settings.eqBands,
                bassBoostStrength = settings.bassBoostStrength,
                loudnessNormEnabled = settings.loudnessNormEnabled,
            ),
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
        playerController.updateLikeState(isLiked) { viewModel.toggleLikeSafe(it, hl = hl, gl = gl, cookie = authCookie) }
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
        CompositionLocalProvider(
            LocalUncutEnabled provides settings.uncutEnabled,
            LocalOnTrackLongPress provides { track -> longPressedTrack = track },
        ) {
        val mainContent: @Composable () -> Unit = {
            Box(modifier = Modifier.fillMaxSize()) {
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
                        activeFilter = ui.searchFilter,
                        suggestions = ui.searchSuggestions,
                        searchHistory = searchHistory,
                        results = ui.searchResults,
                        isLoading = ui.searchLoading,
                        currentVideoId = currentVideoId,
                        likedIds = likedIds,
                        onQueryChange = {
                            viewModel.setSearchQuery(it)
                            viewModel.fetchSearchSuggestions(it, hl = hl, gl = gl, cookie = authCookie)
                        },
                        onFilterChange = { viewModel.setSearchFilter(it, hl = hl, gl = gl, cookie = authCookie) },
                        onSuggestionClick = { s ->
                            viewModel.setSearchQuery(s)
                            viewModel.runSearch(s, hl = hl, gl = gl, cookie = authCookie)
                        },
                        onRemoveHistory = { settingsStore.removeSearchQuery(it) },
                        onClearHistory = { settingsStore.clearSearchHistory() },
                        onSearch = { viewModel.runSearch(ui.searchQuery, hl = hl, gl = gl, cookie = authCookie) },
                        onArtistClick = { artist -> viewModel.openArtist(artist, hl = hl, gl = gl, cookie = authCookie) },
                        onAlbumClick = { album ->
                            viewModel.openAlbum(
                                com.mmsalww.dev.betamusic.data.ArtistShelfItem(
                                    id = album.browseId,
                                    title = album.title,
                                    subtitle = album.subtitle,
                                    artworkUrl = album.artworkUrl,
                                    browseId = album.browseId,
                                ),
                                hl = hl,
                                gl = gl,
                                cookie = authCookie,
                            )
                        },
                        onPlaylistClick = { pl -> viewModel.openPlaylist(pl, hl = hl, gl = gl, cookie = authCookie) },
                        onPlayTrack = { track, queue ->
                            viewModel.resetMix()
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { viewModel.toggleLikeSafe(it, hl = hl, gl = gl, cookie = authCookie) },
                    )
                    2 -> LibraryScreen(
                        strings = strings,
                        likedTracks = allLikedTracks,
                        downloadedTracks = ui.downloadedTracks,
                        downloadsLoading = ui.downloadsLoading,
                        localPlaylists = localPlaylists,
                        remotePlaylists = ui.remotePlaylists,
                        isSignedIn = isSignedIn,
                        currentVideoId = currentVideoId,
                        onPlayTrack = { track, queue ->
                            viewModel.resetMix()
                            playerController.playTrack(track, queue) { settingsStore.recordHistory(it) }
                        },
                        onToggleLike = { viewModel.toggleLikeSafe(it, hl = hl, gl = gl, cookie = authCookie) },
                        onRefreshDownloads = { viewModel.refreshDownloads() },
                        onDeleteDownload = { viewModel.deleteDownload(it) },
                        onCreateLocalPlaylist = { settingsStore.createPlaylist(it) },
                        onRenameLocalPlaylist = { id, name -> settingsStore.renamePlaylist(id, name) },
                        onDeleteLocalPlaylist = { settingsStore.deletePlaylist(it) },
                        onRemoveFromLocalPlaylist = { plId, vid -> settingsStore.removeTrackFromLocalPlaylist(plId, vid) },
                        onMoveInLocalPlaylist = { plId, from, to -> settingsStore.moveTrackInLocalPlaylist(plId, from, to) },
                        onExportPlaylistsJson = { settingsStore.exportLocalPlaylistsJson() },
                        onImportPlaylistsJson = { settingsStore.importLocalPlaylistsJson(it) },
                        onCreateRemotePlaylist = { name -> viewModel.createRemotePlaylist(name, hl = hl, gl = gl, cookie = authCookie) },
                        onDeleteRemotePlaylist = { pid -> viewModel.deleteRemotePlaylist(pid, hl = hl, gl = gl, cookie = authCookie) },
                        onOpenRemotePlaylist = { pl -> viewModel.openPlaylist(pl, hl = hl, gl = gl, cookie = authCookie) },
                    )
                    3 -> {
                        val qrCtx = LocalContext.current
                        SettingsScreen(
                        strings = strings,
                        settings = settings,
                        isSignedIn = isSignedIn,
                        accountInfo = accountInfo,
                        onOpenLogin = { viewModel.setShowLogin(true) },
                        onQrLoginPc = {
                            (qrCtx as? MainActivity)?.launchQrLoginScanner(
                                authCookie,
                                strings.qrScanPrompt,
                                language == AppLanguage.RU,
                            )
                        },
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

        Box(modifier = Modifier.fillMaxSize()) {
        if (isTablet) {
            val playback by playerController.state.collectAsStateWithLifecycle()
            com.mmsalww.dev.betamusic.ui.screens.TabletDesktopScaffold(
                strings = strings,
                activeTab = ui.activeTab,
                searchQuery = ui.searchQuery,
                isSignedIn = isSignedIn,
                accountInfo = accountInfo,
                localPlaylists = localPlaylists,
                remotePlaylists = ui.remotePlaylists,
                playback = playback,
                isLiked = currentVideoId != null && currentVideoId in likedIds,
                onSelectTab = { viewModel.setActiveTab(it) },
                onSearchQueryChange = {
                    viewModel.setSearchQuery(it)
                    viewModel.fetchSearchSuggestions(it, hl = hl, gl = gl, cookie = authCookie)
                },
                onSearchSubmit = { viewModel.runSearch(ui.searchQuery, hl = hl, gl = gl, cookie = authCookie) },
                onOpenAccount = { if (isSignedIn) viewModel.setActiveTab(3) else viewModel.setShowLogin(true) },
                onOpenRemotePlaylist = { pl -> viewModel.openPlaylist(pl, hl = hl, gl = gl, cookie = authCookie) },
                onTogglePlay = { playerController.togglePlayPause() },
                onPrev = { playerController.skipPrevious() },
                onNext = { playerController.skipNext() },
                onSeek = { playerController.seekTo(it) },
                onToggleLike = { viewModel.toggleLikeSafe(it, hl = hl, gl = gl, cookie = authCookie) },
                onDislike = { viewModel.dislikeTrack(it, hl = hl, gl = gl, cookie = authCookie) },
                onDownload = { tr -> onRequestDownload(tr, authCookie, strings.storagePermissionNeeded) },
                onExpandNowPlaying = { viewModel.setShowNowPlaying(true) },
                content = mainContent,
            )
        } else {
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
                        if (isLandscape) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .padding(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val navItems = listOf(
                                        Triple(0, Icons.Rounded.Home, strings.tabHome),
                                        Triple(1, Icons.Rounded.Search, strings.tabSearch),
                                        Triple(2, Icons.Rounded.LibraryMusic, strings.tabLibrary),
                                        Triple(3, Icons.Rounded.Settings, strings.tabSettings),
                                    )
                                    navItems.forEach { (idx, icon, label) ->
                                        val selected = ui.activeTab == idx && ui.selectedArtist == null && ui.selectedAlbum == null
                                        Surface(
                                            selected = selected,
                                            onClick = { viewModel.setActiveTab(idx) },
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                Icon(
                                                    imageVector = icon,
                                                    contentDescription = label,
                                                    tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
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
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    mainContent()
                }
            }
        }

        // In-window fullscreen NowPlaying overlay so system bars stay hidden cleanly across all screens
        AnimatedVisibility(
            visible = ui.showNowPlaying && currentVideoId != null,
            enter = slideInVertically(animationSpec = tween(240)) { it },
            exit = slideOutVertically(animationSpec = tween(200)) { it },
        ) {
            NowPlayingSheetHost(
                strings = strings,
                playerController = playerController,
                likedIds = likedIds,
                targetLanguage = hl,
                localPlaylists = localPlaylists,
                remotePlaylists = ui.remotePlaylists,
                onDismiss = { viewModel.setShowNowPlaying(false) },
                onToggleLike = { viewModel.toggleLikeSafe(it, hl = hl, gl = gl, cookie = authCookie) },
                onDislike = { viewModel.dislikeTrack(it, hl = hl, gl = gl, cookie = authCookie) },
                onAddToLocalPlaylist = { plId, tr -> settingsStore.addTrackToLocalPlaylist(plId, tr) },
                onAddToRemotePlaylist = { plId, tr -> viewModel.addTrackToRemotePlaylist(plId, tr.videoId, hl = hl, gl = gl, cookie = authCookie) },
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

        longPressedTrack?.let { target ->
            TrackActionSheet(
                strings = strings,
                track = target,
                isLiked = target.videoId in likedIds,
                isCurrentlyPlaying = target.videoId == currentVideoId,
                localPlaylists = localPlaylists,
                remotePlaylists = ui.remotePlaylists,
                downloadState = ui.downloads[target.videoId],
                onDismiss = { longPressedTrack = null },
                onToggleLike = { viewModel.toggleLikeSafe(target, hl = hl, gl = gl, cookie = authCookie) },
                onDislike = { viewModel.dislikeTrack(target, hl = hl, gl = gl, cookie = authCookie) },
                onPlayNext = { playerController.playNextInQueue(target) },
                onAddToQueue = { playerController.addToQueue(target) },
                onStartMix = { viewModel.startMix(target, listOf(target), hl = hl, gl = gl, cookie = authCookie) },
                onArtistClick = { name -> viewModel.openArtistByName(name, target, hl = hl, gl = gl, cookie = authCookie) },
                onAddToLocalPlaylist = { plId, tr -> settingsStore.addTrackToLocalPlaylist(plId, tr) },
                onAddToRemotePlaylist = { plId, tr -> viewModel.addTrackToRemotePlaylist(plId, tr.videoId, hl = hl, gl = gl, cookie = authCookie) },
                onDownload = { onRequestDownload(target, authCookie, strings.storagePermissionNeeded) },
                onCancelDownload = { viewModel.cancelDownload(target.videoId) },
            )
        }

        if (ui.artistPickerChoices.isNotEmpty()) {
            Dialog(onDismissRequest = { viewModel.clearArtistPicker() }) {
                ImmersiveDialogBarsEffect()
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
            onPrev = { playerController.skipPrevious() },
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
    targetLanguage: String,
    localPlaylists: List<com.mmsalww.dev.betamusic.data.LocalPlaylist>,
    remotePlaylists: List<com.mmsalww.dev.betamusic.data.RemotePlaylist>,
    onDismiss: () -> Unit,
    onToggleLike: (Track) -> Unit,
    onDislike: (Track) -> Unit,
    onAddToLocalPlaylist: (String, Track) -> Unit,
    onAddToRemotePlaylist: (String, Track) -> Unit,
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
        targetLanguage = targetLanguage,
        localPlaylists = localPlaylists,
        remotePlaylists = remotePlaylists,
        onDismiss = onDismiss,
        onTogglePlay = { playerController.togglePlayPause() },
        onPrev = { playerController.skipPrevious() },
        onNext = { playerController.skipNext() },
        onSeek = { playerController.seekTo(it) },
        onToggleLike = onToggleLike,
        onDislike = onDislike,
        onAddToLocalPlaylist = onAddToLocalPlaylist,
        onAddToRemotePlaylist = onAddToRemotePlaylist,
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
