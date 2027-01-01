package com.mmsalww.dev.betamusic.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mmsalww.dev.betamusic.data.AccountInfo
import com.mmsalww.dev.betamusic.data.LocalPlaylist
import com.mmsalww.dev.betamusic.data.RemotePlaylist
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.playback.PlaybackState
import com.mmsalww.dev.betamusic.ui.components.ArtworkBox
import com.mmsalww.dev.betamusic.ui.components.UncutBadge
import com.mmsalww.dev.betamusic.ui.components.cleanArtistText
import com.mmsalww.dev.betamusic.ui.components.formatTimeMs
import com.mmsalww.dev.betamusic.ui.components.rememberIsUncutTrack
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings

@Composable
fun TabletDesktopScaffold(
    strings: UiStrings,
    activeTab: Int,
    searchQuery: String,
    isSignedIn: Boolean,
    accountInfo: AccountInfo,
    localPlaylists: List<LocalPlaylist>,
    remotePlaylists: List<RemotePlaylist>,
    playback: PlaybackState,
    isLiked: Boolean,
    onSelectTab: (Int) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenRemotePlaylist: (RemotePlaylist) -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
    onDislike: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onExpandNowPlaying: () -> Unit,
    content: @Composable () -> Unit,
) {
    val screenWidthDp = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
    var showSidebar by remember { mutableStateOf(true) }
    var showLyricsPane by remember { mutableStateOf(screenWidthDp >= 1080) }
    val isRu = strings.tabHome == "Главная"
    val shellBg = Color(0xFF0B0B0E)
    val panelBg = Color(0xFF000000)
    val panelBorder = BorderStroke(1.dp, Color(0xFF1E1E24))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(shellBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // Top desktop bar: menu + brand | centered search | lyrics toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.width(204.dp),
            ) {
                IconButton(
                    onClick = { showSidebar = !showSidebar },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Rounded.Menu,
                        contentDescription = strings.menu,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                BetterMusicLogoMark(modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = strings.appName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                )
            }
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .widthIn(max = 460.dp)
                        .height(38.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(17.dp),
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = strings.searchHint,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = {
                                    onSearchQueryChange(it)
                                    if (activeTab != 1) onSelectTab(1)
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    onSelectTab(1)
                                    onSearchSubmit()
                                }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier.size(26.dp),
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = strings.close, modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.width(36.dp))
        }

        // Main 3-pane desktop area
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Left sidebar column + separate account pill card at bottom
            if (showSidebar) {
                Column(
                    modifier = Modifier
                        .width(204.dp)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 2.dp),
                    ) {
                        SidebarNavItem(
                            icon = Icons.Rounded.Home,
                            label = strings.tabHome,
                            selected = activeTab == 0,
                            onClick = { onSelectTab(0) },
                        )
                        SidebarNavItem(
                            icon = Icons.Rounded.FavoriteBorder,
                            label = strings.likedSongs,
                            selected = activeTab == 2,
                            onClick = { onSelectTab(2) },
                        )
                        SidebarNavItem(
                            icon = Icons.Rounded.OfflinePin,
                            label = if (isRu) "Загрузки" else "Downloads",
                            selected = false,
                            onClick = { onSelectTab(2) },
                        )
                        SidebarNavItem(
                            icon = Icons.Rounded.Settings,
                            label = strings.tabSettings,
                            selected = activeTab == 3,
                            onClick = { onSelectTab(3) },
                        )

                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                        Spacer(Modifier.height(8.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 10.dp, end = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (isRu) "Плейлисты" else "Playlists",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            IconButton(
                                onClick = { onSelectTab(2) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.Add,
                                    contentDescription = if (isRu) "Создать плейлист" else "Create playlist",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            items(localPlaylists, key = { "sl_${it.id}" }) { pl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onSelectTab(2) }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (isRu) "${pl.tracks.size} треков" else "${pl.tracks.size} tracks",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            items(remotePlaylists, key = { "sr_${it.playlistId}" }) { pl ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onOpenRemotePlaylist(pl) }
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ArtworkBox(
                                        url = pl.artworkUrl,
                                        contentDescription = pl.title,
                                        modifier = Modifier.size(28.dp),
                                        cornerRadius = 6,
                                        hdSize = 120,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(pl.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (pl.subtitle.isNotBlank()) {
                                            Text(
                                                pl.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Separate rounded account card at bottom-left, matching PC
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = panelBorder,
                        onClick = onOpenAccount,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (isSignedIn && accountInfo.avatarUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = accountInfo.avatarUrl,
                                        contentDescription = accountInfo.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(24.dp))
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        isSignedIn && accountInfo.name.isNotBlank() -> accountInfo.name
                                        isSignedIn -> strings.googleAccount
                                        else -> strings.signIn
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isSignedIn && accountInfo.email.isNotBlank()) {
                                    Text(
                                        text = accountInfo.email,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Center main content surface + docked rounded player bar INSIDE it (like PC!)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = panelBg,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = panelBorder,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 96.dp),
                    ) {
                        content()
                    }
                    DesktopPlayerBar(
                        strings = strings,
                        isRu = isRu,
                        playback = playback,
                        isLiked = isLiked,
                        showLyricsPane = showLyricsPane,
                        onToggleLyrics = { showLyricsPane = !showLyricsPane },
                        onTogglePlay = onTogglePlay,
                        onPrev = onPrev,
                        onNext = onNext,
                        onSeek = onSeek,
                        onToggleLike = onToggleLike,
                        onDislike = onDislike,
                        onDownload = onDownload,
                        onExpand = onExpandNowPlaying,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }

            // Right lyrics pane — ALWAYS visible by default (even before track is picked, just like PC!)
            if (showLyricsPane) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = panelBg,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = panelBorder,
                    modifier = Modifier
                        .width(268.dp)
                        .fillMaxHeight(),
                ) {
                    TabletLyricsPane(
                        strings = strings,
                        playback = playback,
                        onSeek = onSeek,
                        onClose = { showLyricsPane = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun SidebarNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f) else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TabletLyricsPane(
    strings: UiStrings,
    playback: PlaybackState,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val trackId = playback.currentTrack?.videoId.orEmpty()
    val isSynced = remember(playback.lyrics) { playback.lyrics.any { it.timeMs > 0L } }
    val activeIdx = if (isSynced) playback.lyrics.indexOfLast { it.timeMs <= playback.positionMs } else -1
    val listState = rememberLazyListState()
    LaunchedEffect(trackId) { listState.scrollToItem(0) }
    LaunchedEffect(activeIdx, isSynced, trackId) {
        if (isSynced && playback.lyrics.isNotEmpty() && !listState.isScrollInProgress) {
            listState.animateScrollToItem((activeIdx - 2).coerceAtLeast(0))
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = strings.lyricsTab,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = strings.close,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
        if (playback.currentTrack == null || playback.lyrics.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize())
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(playback.lyrics, key = { i, l -> "tl_${i}_${l.timeMs}" }) { idx, line ->
                    val active = isSynced && idx == activeIdx
                    val color by animateColorAsState(
                        targetValue = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
                        animationSpec = tween(220),
                        label = "tabletLyricColor",
                    )
                    Text(
                        text = line.text,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = color,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = isSynced) { onSeek(line.timeMs.coerceAtLeast(0L)) }
                            .padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopPlayerBar(
    strings: UiStrings,
    isRu: Boolean,
    playback: PlaybackState,
    isLiked: Boolean,
    showLyricsPane: Boolean,
    onToggleLyrics: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
    onDislike: (Track) -> Unit,
    onDownload: (Track) -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val track = playback.currentTrack
    val duration = playback.durationMs.coerceAtLeast(1L)
    val serverFraction = if (track != null) (playback.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
    var scrubbing by remember(track?.videoId) { mutableStateOf(false) }
    var scrubFraction by remember(track?.videoId) { mutableStateOf(0f) }
    val displayFraction = if (scrubbing) scrubFraction else serverFraction

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF0A0A0D),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, Color(0xFF1E1E24)),
        modifier = modifier
            .fillMaxWidth()
            .height(76.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Left: track info (responsive weight matching right actions so center controls stay dead-center)
            Row(
                modifier = Modifier
                    .weight(0.85f)
                    .widthIn(max = 210.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = track != null, onClick = onExpand)
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (track != null) {
                    ArtworkBox(
                        url = track.artworkUrl,
                        contentDescription = track.title,
                        modifier = Modifier.size(44.dp),
                        cornerRadius = 10,
                        hdSize = 160,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val isUncut = if (track != null) rememberIsUncutTrack(track) else false
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = track?.title ?: strings.pickTrack,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isUncut) {
                            UncutBadge(size = 13.dp)
                        }
                    }
                    Text(
                        text = if (track != null) remember(track.artist) { cleanArtistText(track.artist) } else strings.appName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Center: symmetric controls + seekbar
            Column(
                modifier = Modifier.weight(1.3f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                ) {
                    IconButton(enabled = track != null, onClick = onPrev, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = strings.previousTrack, modifier = Modifier.size(22.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable(onClick = onTogglePlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (playback.isBuffering) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = strings.playPause,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    IconButton(enabled = track != null, onClick = onNext, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = strings.nextTrack, modifier = Modifier.size(22.dp))
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 460.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = formatTimeMs(if (track != null) (displayFraction * duration).toLong() else 0L),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = displayFraction,
                        enabled = track != null && playback.durationMs > 0L,
                        onValueChange = {
                            scrubbing = true
                            scrubFraction = it
                        },
                        onValueChangeFinished = {
                            scrubbing = false
                            onSeek((scrubFraction * duration).toLong())
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(20.dp),
                    )
                    Text(
                        text = formatTimeMs(if (track != null) playback.durationMs else 0L),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Right: quick actions (responsive weight matching left track info)
            Row(
                modifier = Modifier
                    .weight(0.85f)
                    .widthIn(max = 210.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.End),
            ) {
                IconButton(
                    enabled = track != null,
                    onClick = { track?.let(onToggleLike) },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = strings.like,
                        tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(enabled = track != null, onClick = { track?.let(onDislike) }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.ThumbDown, contentDescription = strings.dislike, modifier = Modifier.size(18.dp))
                }
                IconButton(enabled = track != null, onClick = { track?.let(onDownload) }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.Download, contentDescription = strings.downloadTrack, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = onToggleLyrics, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Lyrics,
                        contentDescription = strings.lyricsTab,
                        tint = if (showLyricsPane) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}
