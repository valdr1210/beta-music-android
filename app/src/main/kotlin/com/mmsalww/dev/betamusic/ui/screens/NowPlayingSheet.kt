package com.mmsalww.dev.betamusic.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mmsalww.dev.betamusic.data.LocalPlaylist
import com.mmsalww.dev.betamusic.data.LyricLine
import com.mmsalww.dev.betamusic.data.LyricsClient
import com.mmsalww.dev.betamusic.data.RemotePlaylist
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.data.TrackDownloadState
import com.mmsalww.dev.betamusic.playback.PlaybackState
import com.mmsalww.dev.betamusic.ui.components.ArtworkBox
import com.mmsalww.dev.betamusic.ui.components.ImmersiveDialogBarsEffect
import com.mmsalww.dev.betamusic.ui.components.UncutBadge
import com.mmsalww.dev.betamusic.ui.components.applyImmersiveBars
import com.mmsalww.dev.betamusic.ui.components.cleanArtistText
import com.mmsalww.dev.betamusic.ui.components.formatTimeMs
import com.mmsalww.dev.betamusic.ui.components.rememberIsUncutTrack
import com.mmsalww.dev.betamusic.ui.components.upgradeArtworkUrl
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    strings: UiStrings,
    playback: PlaybackState,
    isLiked: Boolean,
    targetLanguage: String = "ru",
    localPlaylists: List<LocalPlaylist> = emptyList(),
    remotePlaylists: List<RemotePlaylist> = emptyList(),
    onDismiss: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
    onDislike: (Track) -> Unit = {},
    onAddToLocalPlaylist: (String, Track) -> Unit = { _, _ -> },
    onAddToRemotePlaylist: (String, Track) -> Unit = { _, _ -> },
    onSetSleepTimer: (Int?) -> Unit,
    onArtistClick: (String) -> Unit = {},
    onPlayNext: () -> Unit = {},
    onAddToQueue: () -> Unit = {},
    onClearQueue: () -> Unit = {},
    onStartMix: () -> Unit = {},
    downloadState: TrackDownloadState? = null,
    onDownload: () -> Unit = {},
    onCancelDownload: () -> Unit = {},
) {
    val track = playback.currentTrack ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val isTablet = configuration.screenWidthDp >= 840
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val view = androidx.compose.ui.platform.LocalView.current
    var showLyrics by remember { mutableStateOf(false) }
    var showTrackMenu by remember { mutableStateOf(false) }
    var coverZoomed by remember { mutableStateOf(false) }
    val hideStatus = (isLandscape && !isTablet) || coverZoomed
    var sheetDragY by remember { mutableFloatStateOf(0f) }
    var sheetDragging by remember { mutableStateOf(false) }
    val animatedSheetDragY by animateFloatAsState(
        targetValue = sheetDragY,
        animationSpec = if (sheetDragging) {
            spring(stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
        },
        label = "sheetDragY",
    )

    // Hide status bar when cover is zoomed (and always keep immersive bars consistent in landscape/portrait)
    LaunchedEffect(hideStatus) {
        val window = (view.context as? android.app.Activity)?.window ?: return@LaunchedEffect
        applyImmersiveBars(window, view, hideStatus = hideStatus)
    }
    DisposableEffect(isLandscape, isTablet) {
        onDispose {
            val window = (view.context as? android.app.Activity)?.window ?: return@onDispose
            applyImmersiveBars(window, view, hideStatus = isLandscape && !isTablet)
        }
    }

    BackHandler(enabled = !coverZoomed) { onDismiss() }
    // 0 = original, 1 = translated, 2 = romanized
    var lyricMode by remember(track.videoId) { mutableIntStateOf(0) }
    var translatedLyrics by remember(track.videoId) { mutableStateOf<List<LyricLine>>(emptyList()) }
    var romanLyrics by remember(track.videoId) { mutableStateOf<List<LyricLine>>(emptyList()) }
    var translating by remember(track.videoId) { mutableStateOf(false) }

    LaunchedEffect(track.videoId) {
        showTrackMenu = false
        coverZoomed = false
    }

    val cycleLyricMode: () -> Unit = {
        if (playback.lyrics.isNotEmpty() && !translating) {
            if (translatedLyrics.isEmpty() && romanLyrics.isEmpty()) {
                translating = true
                scope.launch {
                    val (tr, rm) = LyricsClient.translateAndRomanize(playback.lyrics, targetLanguage)
                    translatedLyrics = tr
                    romanLyrics = rm
                    translating = false
                    lyricMode = when {
                        tr.isNotEmpty() -> 1
                        rm.isNotEmpty() -> 2
                        else -> 0
                    }
                    if (tr.isEmpty() && rm.isEmpty()) {
                        Toast.makeText(context, strings.translationUnavailable, Toast.LENGTH_SHORT).show()
                    }
                }
            } else {
                lyricMode = when (lyricMode) {
                    0 -> if (translatedLyrics.isNotEmpty()) 1 else if (romanLyrics.isNotEmpty()) 2 else 0
                    1 -> if (romanLyrics.isNotEmpty()) 2 else 0
                    else -> 0
                }
            }
        }
    }

    val displayedLyrics = when (lyricMode) {
        1 -> translatedLyrics.ifEmpty { playback.lyrics }
        2 -> romanLyrics.ifEmpty { playback.lyrics }
        else -> playback.lyrics
    }

    val blurDp by animateDpAsState(
        targetValue = if (coverZoomed) 22.dp else 0.dp,
        animationSpec = tween(260),
        label = "coverBlur",
    )
    val zoomProgress by animateFloatAsState(
        targetValue = if (coverZoomed) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "coverZoom",
    )
    val zoomCorners by animateDpAsState(
        targetValue = if (coverZoomed) 0.dp else 28.dp,
        animationSpec = tween(260),
        label = "coverZoomCorners",
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = animatedSheetDragY }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .pointerInput(coverZoomed, showLyrics) {
                if (coverZoomed || showLyrics) return@pointerInput
                detectVerticalDragGestures(
                    onDragStart = { sheetDragging = true },
                    onDragCancel = {
                        sheetDragging = false
                        sheetDragY = 0f
                    },
                    onDragEnd = {
                        sheetDragging = false
                        if (sheetDragY > size.height * 0.2f) {
                            sheetDragY = 0f
                            onDismiss()
                        } else {
                            sheetDragY = 0f
                        }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        val next = (sheetDragY + dragAmount).coerceAtLeast(0f)
                        if (next > 0f || sheetDragY > 0f) {
                            change.consume()
                            sheetDragY = next
                        }
                    },
                )
            },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (isLandscape) {
                // Landscape: cover art raised high near top-left edge, top controls cleanly above right column
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.dp) {
                                Modifier.blur(blurDp)
                            } else {
                                Modifier
                            },
                        )
                        .padding(start = 10.dp, end = 22.dp, top = 8.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Box(
                        modifier = Modifier
                            .weight(0.95f)
                            .fillMaxHeight(),
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .size(40.dp),
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = strings.close,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 42.dp, top = 2.dp, bottom = 14.dp),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            if (showLyrics) {
                                LyricsCard(
                                    strings = strings,
                                    trackId = track.videoId,
                                    lyrics = displayedLyrics,
                                    lyricMode = lyricMode,
                                    positionMs = playback.positionMs,
                                    emptyText = strings.lyricsNotFound,
                                    onSeek = onSeek,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                val artSize = minOf(maxWidth, maxHeight * 0.94f)
                                SwipeableArtwork(
                                    track = track,
                                    cornerRadius = 20,
                                    hdSize = 720,
                                    onTap = { coverZoomed = true },
                                    onSwipeNext = onNext,
                                    onSwipePrev = onPrev,
                                    modifier = Modifier.size(artSize),
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight(),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Surface(
                                selected = showLyrics,
                                onClick = { showLyrics = !showLyrics },
                                shape = RoundedCornerShape(10.dp),
                                color = if (showLyrics) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                                border = if (showLyrics) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .widthIn(min = 108.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Lyrics,
                                        contentDescription = null,
                                        tint = if (showLyrics) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = strings.lyricsTab,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (showLyrics) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.align(Alignment.CenterEnd),
                            ) {
                                if (showLyrics && playback.lyrics.isNotEmpty()) {
                                    IconButton(
                                        onClick = cycleLyricMode,
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        if (translating) {
                                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Translate,
                                                contentDescription = strings.translateLyrics,
                                                tint = if (lyricMode != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { showTrackMenu = true },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = strings.menu,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            TrackTitleAndSlider(
                                track = track,
                                playback = playback,
                                onArtistClick = onArtistClick,
                                onSeek = onSeek,
                                compact = true,
                            )
                            Spacer(Modifier.height(10.dp))
                            TransportControls(
                                strings = strings,
                                playback = playback,
                                isLiked = isLiked,
                                onPrev = onPrev,
                                onNext = onNext,
                                onTogglePlay = onTogglePlay,
                                onToggleLike = { onToggleLike(track) },
                                onSetSleepTimer = onSetSleepTimer,
                                compact = true,
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && blurDp > 0.dp) {
                                Modifier.blur(blurDp)
                            } else {
                                Modifier
                            },
                        )
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Top bar
                    Box(modifier = Modifier.fillMaxWidth()) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .size(48.dp),
                        ) {
                            Icon(
                                Icons.Rounded.KeyboardArrowDown,
                                contentDescription = strings.close,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        Surface(
                            selected = showLyrics,
                            onClick = { showLyrics = !showLyrics },
                            shape = RoundedCornerShape(10.dp),
                            color = if (showLyrics) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                            border = if (showLyrics) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .widthIn(min = 112.dp),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lyrics,
                                    contentDescription = null,
                                    tint = if (showLyrics) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = strings.lyricsTab,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (showLyrics) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        ) {
                            if (showLyrics && playback.lyrics.isNotEmpty()) {
                                IconButton(
                                    onClick = cycleLyricMode,
                                    modifier = Modifier.size(48.dp),
                                ) {
                                    if (translating) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Translate,
                                            contentDescription = strings.translateLyrics,
                                            tint = if (lyricMode != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = { showTrackMenu = true },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = strings.menu,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    // Portrait layout: controls, title & slider ALWAYS stay visible even in lyrics mode
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (showLyrics) {
                            LyricsCard(
                                strings = strings,
                                trackId = track.videoId,
                                lyrics = displayedLyrics,
                                lyricMode = lyricMode,
                                positionMs = playback.positionMs,
                                emptyText = strings.lyricsNotFound,
                                onSeek = onSeek,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            SwipeableArtwork(
                                track = track,
                                cornerRadius = 28,
                                hdSize = 1080,
                                onTap = { coverZoomed = true },
                                onSwipeNext = onNext,
                                onSwipePrev = onPrev,
                                modifier = Modifier
                                    .fillMaxWidth(0.9f)
                                    .aspectRatio(1f),
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    TrackTitleAndSlider(
                        track = track,
                        playback = playback,
                        onArtistClick = onArtistClick,
                        onSeek = onSeek,
                        compact = showLyrics,
                    )
                    Spacer(Modifier.height(if (showLyrics) 10.dp else 16.dp))
                    TransportControls(
                        strings = strings,
                        playback = playback,
                        isLiked = isLiked,
                        onPrev = onPrev,
                        onNext = onNext,
                        onTogglePlay = onTogglePlay,
                        onToggleLike = { onToggleLike(track) },
                        onSetSleepTimer = onSetSleepTimer,
                        compact = showLyrics,
                    )
                }
            }

            // Fullscreen smooth zoomed cover overlay: blurred background, 0dp sharp corners, centered
            if (zoomProgress > 0.01f) {
                BackHandler(enabled = coverZoomed) { coverZoomed = false }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.78f * zoomProgress))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { coverZoomed = false },
                    contentAlignment = Alignment.Center,
                ) {
                    val hdUrl = remember(track.artworkUrl) { upgradeArtworkUrl(track.artworkUrl, 1200) }
                    val scale = 0.84f + 0.16f * zoomProgress
                    Box(
                        modifier = Modifier
                            .then(
                                if (isLandscape) Modifier.fillMaxHeight(0.92f).aspectRatio(1f)
                                else Modifier.fillMaxWidth().aspectRatio(1f),
                            )
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                alpha = zoomProgress
                            }
                            .clip(RoundedCornerShape(zoomCorners))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        if (hdUrl.isNotBlank()) {
                            AsyncImage(
                                model = hdUrl,
                                contentDescription = track.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showTrackMenu) {
        TrackActionSheet(
            strings = strings,
            track = track,
            durationMs = playback.durationMs,
            isLiked = isLiked,
            isCurrentlyPlaying = true,
            localPlaylists = localPlaylists,
            remotePlaylists = remotePlaylists,
            downloadState = downloadState,
            onDismiss = { showTrackMenu = false },
            onToggleLike = { onToggleLike(track) },
            onDislike = { onDislike(track) },
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onStartMix = onStartMix,
            onArtistClick = onArtistClick,
            onAddToLocalPlaylist = onAddToLocalPlaylist,
            onAddToRemotePlaylist = onAddToRemotePlaylist,
            onDownload = onDownload,
            onCancelDownload = onCancelDownload,
            onClearQueue = onClearQueue,
        )
    }
}

@Composable
private fun SwipeableArtwork(
    track: Track,
    cornerRadius: Int,
    hdSize: Int,
    onTap: () -> Unit,
    onSwipeNext: () -> Unit,
    onSwipePrev: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragX by remember(track.videoId) { mutableFloatStateOf(0f) }
    var isDragging by remember(track.videoId) { mutableStateOf(false) }
    val animatedOffset by animateFloatAsState(
        targetValue = dragX,
        animationSpec = if (isDragging) {
            spring(stiffness = Spring.StiffnessHigh)
        } else {
            spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        },
        label = "artworkSwipeX",
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                translationX = animatedOffset
                rotationZ = (animatedOffset / 42f).coerceIn(-8f, 8f)
                alpha = (1f - kotlin.math.abs(animatedOffset) / 600f).coerceIn(0.65f, 1f)
            }
            .pointerInput(track.videoId) {
                detectHorizontalDragGestures(
                    onDragStart = { isDragging = true },
                    onDragCancel = {
                        isDragging = false
                        dragX = 0f
                    },
                    onDragEnd = {
                        isDragging = false
                        val threshold = size.width * 0.24f
                        when {
                            dragX < -threshold -> onSwipeNext()
                            dragX > threshold -> onSwipePrev()
                        }
                        dragX = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragX = (dragX + dragAmount).coerceIn(-size.width * 0.45f, size.width * 0.45f)
                    },
                )
            }
            .clickable(onClick = onTap),
    ) {
        ArtworkBox(
            url = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = cornerRadius,
            hdSize = hdSize,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionSheet(
    strings: UiStrings,
    track: Track,
    durationMs: Long = 0L,
    isLiked: Boolean,
    isCurrentlyPlaying: Boolean,
    localPlaylists: List<LocalPlaylist>,
    remotePlaylists: List<RemotePlaylist>,
    downloadState: TrackDownloadState? = null,
    onDismiss: () -> Unit,
    onToggleLike: () -> Unit,
    onDislike: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onStartMix: () -> Unit,
    onArtistClick: (String) -> Unit,
    onAddToLocalPlaylist: (String, Track) -> Unit,
    onAddToRemotePlaylist: (String, Track) -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onClearQueue: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var showPlaylistPicker by remember { mutableStateOf(false) }
    val trackUrl = "https://music.youtube.com/watch?v=${Uri.encode(track.videoId)}"
    val cleanArtist = remember(track.artist) { cleanArtistText(track.artist) }
    val durationLabel = if (durationMs > 0L) formatTimeMs(durationMs) else track.durationText
    val subtitleLine = listOf(cleanArtist, durationLabel).filter { it.isNotBlank() }.joinToString(" • ")

    if (!showPlaylistPicker) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = null,
        ) {
            ImmersiveDialogBarsEffect()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    ArtworkBox(
                        url = track.artworkUrl,
                        contentDescription = track.title,
                        modifier = Modifier.size(44.dp),
                        cornerRadius = 10,
                        hdSize = 180,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (subtitleLine.isNotBlank()) {
                            Text(
                                text = subtitleLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(onClick = onToggleLike) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isLiked) strings.unlike else strings.like,
                            tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = {
                        onDislike()
                        onDismiss()
                        Toast.makeText(context, strings.dislikeSent, Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.ThumbDown,
                            contentDescription = strings.dislike,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = strings.close,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Spacer(Modifier.height(14.dp))

                // Compact quick tiles: (Add to playlist OR Play next) | Copy link (YT only) | Download
                val isRemoved = com.mmsalww.dev.betamusic.data.UncutClient.isRemovedTrackId(track.videoId)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isCurrentlyPlaying) {
                        TrackMenuTile(
                            icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                            label = strings.addToPlaylist,
                            modifier = Modifier.weight(1f),
                            onClick = { showPlaylistPicker = true },
                        )
                    } else {
                        TrackMenuTile(
                            icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                            label = strings.playNext,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onPlayNext()
                                onDismiss()
                                Toast.makeText(context, strings.playingNextToast, Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                    if (!isRemoved) {
                        TrackMenuTile(
                            icon = Icons.Rounded.ContentCopy,
                            label = strings.copyLink,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText(track.title, trackUrl))
                                onDismiss()
                                Toast.makeText(context, strings.linkCopiedToast, Toast.LENGTH_SHORT).show()
                            },
                        )
                    }
                    TrackMenuTile(
                        icon = when (downloadState) {
                            is TrackDownloadState.Downloading -> Icons.Rounded.Close
                            is TrackDownloadState.Done -> Icons.Rounded.Check
                            is TrackDownloadState.Error -> Icons.Rounded.ErrorOutline
                            null -> Icons.Rounded.Download
                        },
                        label = when (downloadState) {
                            is TrackDownloadState.Downloading -> "${downloadState.percent}%"
                            is TrackDownloadState.Done -> strings.downloadedLabel
                            is TrackDownloadState.Error -> strings.retry
                            null -> strings.download
                        },
                        modifier = Modifier.weight(1f),
                        onClick = {
                            if (downloadState is TrackDownloadState.Downloading) {
                                onCancelDownload()
                            } else {
                                onDownload()
                                Toast.makeText(context, strings.downloadStartedToast, Toast.LENGTH_SHORT).show()
                            }
                            onDismiss()
                        },
                    )
                }

                Spacer(Modifier.height(12.dp))

                if (!isCurrentlyPlaying) {
                    TrackMenuRow(
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        label = strings.addToPlaylist,
                        onClick = { showPlaylistPicker = true },
                    )
                }
                TrackMenuRow(
                    icon = Icons.Rounded.Radio,
                    label = strings.startMix,
                    onClick = {
                        onDismiss()
                        onStartMix()
                    },
                )
                TrackMenuRow(
                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                    label = strings.addToQueue,
                    onClick = {
                        onAddToQueue()
                        onDismiss()
                        Toast.makeText(context, strings.addedToQueueToast, Toast.LENGTH_SHORT).show()
                    },
                )
                if (cleanArtist.isNotBlank()) {
                    TrackMenuRow(
                        icon = Icons.Rounded.Person,
                        label = strings.goToArtist,
                        onClick = {
                            onDismiss()
                            onArtistClick(cleanArtist)
                        },
                    )
                }
                if (!isRemoved) {
                    TrackMenuRow(
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        label = strings.openInYtMusic,
                        onClick = {
                            onDismiss()
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trackUrl)))
                            }
                        },
                    )
                }
                if (onClearQueue != null) {
                    TrackMenuRow(
                        icon = Icons.Rounded.ClearAll,
                        label = strings.clearQueue,
                        onClick = {
                            onClearQueue()
                            onDismiss()
                            Toast.makeText(context, strings.queueClearedToast, Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
        }
    } else {
        AlertDialog(
            onDismissRequest = {
                showPlaylistPicker = false
                onDismiss()
            },
            title = {
                ImmersiveDialogBarsEffect()
                Text(strings.addToPlaylist)
            },
            text = {
                val isRemoved = com.mmsalww.dev.betamusic.data.UncutClient.isRemovedTrackId(track.videoId)
                val visibleRemote = if (isRemoved) emptyList() else remotePlaylists
                if (localPlaylists.isEmpty() && visibleRemote.isEmpty()) {
                    Text(strings.createPlaylistFirst)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        localPlaylists.forEach { pl ->
                            TextButton(
                                onClick = {
                                    onAddToLocalPlaylist(pl.id, track)
                                    showPlaylistPicker = false
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(pl.name, modifier = Modifier.fillMaxWidth())
                            }
                        }
                        visibleRemote.forEach { pl ->
                            TextButton(
                                onClick = {
                                    onAddToRemotePlaylist(pl.playlistId, track)
                                    showPlaylistPicker = false
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("${pl.title} (YT)", modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showPlaylistPicker = false
                    onDismiss()
                }) { Text(strings.close) }
            },
        )
    }
}

@Composable
private fun LyricsCard(
    strings: UiStrings,
    trackId: String,
    lyrics: List<LyricLine>,
    lyricMode: Int,
    positionMs: Long,
    emptyText: String,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSynced = remember(lyrics) { lyrics.any { it.timeMs > 0L } }
    // Slight lookahead compensates for polling + animation latency so lines highlight on the beat
    val activeIndex = if (isSynced) lyrics.indexOfLast { it.timeMs <= positionMs + 100L } else -1
    val listState = rememberLazyListState()
    LaunchedEffect(trackId) {
        listState.scrollToItem(0)
    }
    LaunchedEffect(activeIndex, isSynced, trackId) {
        if (isSynced && lyrics.isNotEmpty() && !listState.isScrollInProgress) {
            listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
        }
    }
    val cardBg = MaterialTheme.colorScheme.surfaceContainerLow
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(cardBg),
        contentAlignment = Alignment.Center,
    ) {
        if (lyrics.isEmpty()) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(16.dp),
            )
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 48.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(
                    items = lyrics,
                    key = { index, line -> "${lyricMode}_${index}_${line.timeMs}" },
                ) { index, line ->
                    val isActive = isSynced && index == activeIndex
                    val distance = kotlin.math.abs(index - activeIndex)
                    val targetAlpha = when {
                        !isSynced -> 0.92f
                        isActive -> 1f
                        distance == 1 -> 0.62f
                        distance == 2 -> 0.42f
                        else -> 0.26f
                    }
                    val activeProgress by animateFloatAsState(
                        targetValue = if (!isSynced || isActive) 1f else 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessHigh,
                        ),
                        label = "lyricProgress",
                    )
                    val animColor by animateColorAsState(
                        targetValue = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
                        label = "lyricColor",
                    )
                    Text(
                        text = line.text,
                        style = if (isSynced) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        fontWeight = if (isSynced) FontWeight.Bold else FontWeight.Medium,
                        color = animColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = if (!isSynced) 0.92f else (targetAlpha + 0.25f * activeProgress).coerceIn(0.26f, 1f)
                                val s = 0.94f + 0.06f * activeProgress
                                scaleX = s
                                scaleY = s
                                transformOrigin = TransformOrigin(0f, 0.5f)
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(enabled = isSynced) { onSeek(line.timeMs.coerceAtLeast(0L)) }
                            .padding(vertical = 2.dp),
                    )
                }
            }
            if (lyricMode != 0) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                ) {
                    Text(
                        text = if (lyricMode == 1) strings.translatedLabel else strings.romanizedLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .align(Alignment.TopCenter)
                    .background(Brush.verticalGradient(colors = listOf(cardBg, Color.Transparent))),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(colors = listOf(Color.Transparent, cardBg))),
            )
        }
    }
}

@Composable
private fun TrackTitleAndSlider(
    track: Track,
    playback: PlaybackState,
    onArtistClick: (String) -> Unit,
    onSeek: (Long) -> Unit,
    compact: Boolean,
) {
    val isUncut = rememberIsUncutTrack(track)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = track.title,
                style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isUncut) {
                UncutBadge(size = if (compact) 18.dp else 20.dp)
            }
        }
        val displayArtist = remember(track.artist) { cleanArtistText(track.artist) }
        Text(
            text = displayArtist,
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable(enabled = displayArtist.isNotBlank()) { onArtistClick(displayArtist) }
                .padding(vertical = 1.dp),
        )
        if (!playback.errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = playback.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(if (compact) 6.dp else 12.dp))
        val duration = playback.durationMs.coerceAtLeast(1L)
        val serverFraction = (playback.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        var scrubbing by remember(track.videoId) { mutableStateOf(false) }
        var scrubFraction by remember(track.videoId) { mutableFloatStateOf(0f) }
        val smoothServerFraction by animateFloatAsState(
            targetValue = serverFraction,
            animationSpec = tween(durationMillis = 140, easing = LinearEasing),
            label = "smoothSeek",
        )
        val displayFraction = if (scrubbing) scrubFraction else smoothServerFraction
        Slider(
            value = displayFraction,
            enabled = playback.durationMs > 0L,
            onValueChange = {
                scrubbing = true
                scrubFraction = it
            },
            onValueChangeFinished = {
                scrubbing = false
                onSeek((scrubFraction * duration).toLong())
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTimeMs((displayFraction * duration).toLong()),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = formatTimeMs(playback.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TransportControls(
    strings: UiStrings,
    playback: PlaybackState,
    isLiked: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onTogglePlay: () -> Unit,
    onToggleLike: () -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    compact: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (compact) 6.dp else 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = {
                val next = when (playback.sleepMinutesLeft) {
                    null -> 15
                    in 1..15 -> 30
                    in 16..30 -> 60
                    else -> null
                }
                onSetSleepTimer(next)
            },
            modifier = Modifier.size(if (compact) 42.dp else 48.dp),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = if (playback.sleepMinutesLeft != null) {
                        "${strings.sleepTimer}: ${playback.sleepMinutesLeft}m"
                    } else {
                        "${strings.sleepTimer}: ${strings.sleepOff}"
                    },
                    tint = if (playback.sleepMinutesLeft != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(if (compact) 22.dp else 26.dp),
                )
                if (playback.sleepMinutesLeft != null) {
                    Text(
                        text = "${playback.sleepMinutesLeft}m",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        IconButton(onClick = onPrev, modifier = Modifier.size(if (compact) 46.dp else 52.dp)) {
            Icon(
                Icons.Rounded.SkipPrevious,
                contentDescription = strings.previousTrack,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(if (compact) 28.dp else 34.dp),
            )
        }
        Box(
            modifier = Modifier
                .size(if (compact) 58.dp else 72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .clickable(onClick = onTogglePlay),
            contentAlignment = Alignment.Center,
        ) {
            if (playback.isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(if (compact) 22.dp else 28.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 3.dp,
                )
            } else {
                Icon(
                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = strings.playPause,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(if (compact) 30.dp else 38.dp),
                )
            }
        }
        IconButton(onClick = onNext, modifier = Modifier.size(if (compact) 46.dp else 52.dp)) {
            Icon(
                Icons.Rounded.SkipNext,
                contentDescription = strings.nextTrack,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(if (compact) 28.dp else 34.dp),
            )
        }
        IconButton(
            onClick = onToggleLike,
            modifier = Modifier.size(if (compact) 42.dp else 48.dp),
        ) {
            Icon(
                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = strings.like,
                tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(if (compact) 22.dp else 26.dp),
            )
        }
    }
}

@Composable
private fun TrackMenuTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TrackMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
