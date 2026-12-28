package com.mmsalww.dev.betamusic.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.data.TrackDownloadState
import com.mmsalww.dev.betamusic.playback.PlaybackState
import com.mmsalww.dev.betamusic.ui.components.ArtworkBox
import com.mmsalww.dev.betamusic.ui.components.cleanArtistText
import com.mmsalww.dev.betamusic.ui.components.formatTimeMs
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    strings: UiStrings,
    playback: PlaybackState,
    isLiked: Boolean,
    onDismiss: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleLike: (Track) -> Unit,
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showLyrics by remember { mutableStateOf(false) }
    var showTrackMenu by remember { mutableStateOf(false) }
    LaunchedEffect(track.videoId) {
        showTrackMenu = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.CenterStart),
                ) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = strings.close, modifier = Modifier.size(30.dp))
                }
                Surface(
                    selected = showLyrics,
                    onClick = { showLyrics = !showLyrics },
                    shape = RoundedCornerShape(10.dp),
                    color = if (showLyrics) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        Color.Transparent
                    },
                    border = if (showLyrics) {
                        null
                    } else {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    },
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(min = 118.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (showLyrics) 14.dp else 22.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lyrics,
                            contentDescription = null,
                            tint = if (showLyrics) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.lyricsTab,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (showLyrics) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.CenterEnd),
                ) {
                    if (showLyrics) {
                        IconButton(onClick = { onToggleLike(track) }) {
                            Icon(
                                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = strings.like,
                                tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            if (downloadState is TrackDownloadState.Downloading) {
                                onCancelDownload()
                            } else {
                                onDownload()
                            }
                        },
                    ) {
                        when (downloadState) {
                            is TrackDownloadState.Downloading -> {
                                CircularProgressIndicator(
                                    progress = { (downloadState.percent / 100f).coerceIn(0.05f, 1f) },
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            is TrackDownloadState.Done -> {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = strings.downloadedLabel,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            is TrackDownloadState.Error -> {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = strings.downloadErrorLabel,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                            null -> {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = strings.download,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                    IconButton(onClick = { showTrackMenu = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = strings.menu,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (showLyrics) {
                val isSynced = remember(playback.lyrics) { playback.lyrics.any { it.timeMs > 0L } }
                val activeIndex = if (isSynced) {
                    playback.lyrics.indexOfLast { it.timeMs <= playback.positionMs }
                } else {
                    -1
                }
                val listState = rememberLazyListState()
                LaunchedEffect(track.videoId) {
                    listState.scrollToItem(0)
                }
                LaunchedEffect(activeIndex, isSynced, track.videoId) {
                    if (isSynced && playback.lyrics.isNotEmpty() && !listState.isScrollInProgress) {
                        listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0))
                    }
                }
                val cardBg = MaterialTheme.colorScheme.surfaceContainerLow
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(cardBg),
                    contentAlignment = Alignment.Center,
                ) {
                    if (playback.lyrics.isEmpty()) {
                        Text(
                            text = strings.lyricsNotFound,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(16.dp),
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 72.dp),
                            verticalArrangement = Arrangement.spacedBy(18.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(
                                items = playback.lyrics,
                                key = { index, line -> "${index}_${line.timeMs}" },
                                contentType = { _, _ -> "lyric_line" },
                            ) { index, line ->
                                val isActive = isSynced && index == activeIndex && line.timeMs > 0L
                                val distance = kotlin.math.abs(index - activeIndex)
                                val targetAlpha = when {
                                    !isSynced -> 0.92f
                                    isActive -> 1f
                                    distance == 1 -> 0.58f
                                    distance == 2 -> 0.38f
                                    else -> 0.24f
                                }
                                val activeProgress by animateFloatAsState(
                                    targetValue = if (!isSynced || isActive) 1f else 0f,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioNoBouncy,
                                        stiffness = Spring.StiffnessMediumLow,
                                    ),
                                    label = "lyricProgress",
                                )
                                val restOffset = if (index < activeIndex) -6f else 6f
                                val animColor by animateColorAsState(
                                    targetValue = if (isActive) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                                    label = "lyricColor",
                                )
                                Text(
                                    text = line.text,
                                    style = if (isSynced) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
                                    fontWeight = if (isSynced) FontWeight.Bold else FontWeight.Medium,
                                    color = animColor,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer {
                                            alpha = if (!isSynced) 0.92f else (targetAlpha + 0.25f * activeProgress).coerceIn(0.24f, 1f)
                                            val s = 0.9f + 0.1f * activeProgress
                                            scaleX = s
                                            scaleY = s
                                            translationY = restOffset * (1f - activeProgress)
                                            transformOrigin = TransformOrigin(0f, 0.5f)
                                        }
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = line.timeMs > 0L) { onSeek(line.timeMs) }
                                        .padding(vertical = 2.dp),
                                )
                            }
                        }

                        // Top & bottom gradient fade masks for smooth dissolve
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(cardBg, Color.Transparent),
                                    ),
                                ),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(Color.Transparent, cardBg),
                                    ),
                                ),
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    ArtworkBox(
                        url = track.artworkUrl,
                        contentDescription = track.title,
                        modifier = Modifier
                            .fillMaxWidth(0.92f)
                            .aspectRatio(1f),
                        cornerRadius = 28,
                        hdSize = 1080,
                    )
                }
            }

            if (!showLyrics) {
                Spacer(Modifier.height(20.dp))

                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val displayArtist = remember(track.artist) { cleanArtistText(track.artist) }
                    Text(
                        text = displayArtist,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = displayArtist.isNotBlank()) {
                                onArtistClick(displayArtist)
                            }
                            .padding(vertical = 2.dp),
                    )
                    if (!playback.errorMessage.isNullOrBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = playback.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                val duration = playback.durationMs.coerceAtLeast(1L)
                val serverFraction = (playback.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                var scrubbing by remember(track.videoId) { mutableStateOf(false) }
                var scrubFraction by remember(track.videoId) { mutableStateOf(0f) }
                val displayFraction = if (scrubbing) scrubFraction else serverFraction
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

                Spacer(Modifier.height(18.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp),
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
                        modifier = Modifier.size(48.dp),
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Icons.Rounded.Bedtime,
                                contentDescription = if (playback.sleepMinutesLeft != null) {
                                    "${strings.sleepTimer}: ${playback.sleepMinutesLeft}m"
                                } else {
                                    "${strings.sleepTimer}: ${strings.sleepOff}"
                                },
                                tint = if (playback.sleepMinutesLeft != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(26.dp),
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

                    IconButton(onClick = onPrev, modifier = Modifier.size(52.dp)) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = strings.previousTrack,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(34.dp),
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable(onClick = onTogglePlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (playback.isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 3.dp,
                            )
                        } else {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = strings.playPause,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(38.dp),
                            )
                        }
                    }

                    IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = strings.nextTrack,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(34.dp),
                        )
                    }

                    IconButton(
                        onClick = { onToggleLike(track) },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = strings.like,
                            tint = if (isLiked) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(26.dp),
                        )
                    }
                }
            } else {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.SkipPrevious,
                            contentDescription = strings.previousTrack,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable(onClick = onTogglePlay),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (playback.isBuffering) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.5.dp,
                            )
                        } else {
                            Icon(
                                imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = strings.playPause,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(30.dp),
                            )
                        }
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Rounded.SkipNext,
                            contentDescription = strings.nextTrack,
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
            }
        }
    }

    if (showTrackMenu) {
        val trackUrl = "https://music.youtube.com/watch?v=${Uri.encode(track.videoId)}"
        val cleanArtist = cleanArtistText(track.artist)
        val durationLabel = if (playback.durationMs > 0L) formatTimeMs(playback.durationMs) else ""
        val subtitleLine = listOf(cleanArtist, durationLabel).filter { it.isNotBlank() }.joinToString(" • ")

        ModalBottomSheet(
            onDismissRequest = { showTrackMenu = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            dragHandle = null,
        ) {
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
                    IconButton(onClick = { onToggleLike(track) }) {
                        Icon(
                            imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = if (isLiked) strings.unlike else strings.like,
                            tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { showTrackMenu = false }) {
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

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    TrackMenuTile(
                        icon = Icons.Rounded.PlaylistPlay,
                        label = strings.playNext,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            onPlayNext()
                            showTrackMenu = false
                            Toast.makeText(context, strings.playingNextToast, Toast.LENGTH_SHORT).show()
                        },
                    )
                    TrackMenuTile(
                        icon = Icons.Rounded.ContentCopy,
                        label = strings.copyLink,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText(track.title, trackUrl))
                            showTrackMenu = false
                            Toast.makeText(context, strings.linkCopiedToast, Toast.LENGTH_SHORT).show()
                        },
                    )
                    TrackMenuTile(
                        icon = Icons.Rounded.Share,
                        label = strings.share,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            showTrackMenu = false
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, track.title)
                                putExtra(Intent.EXTRA_TEXT, "${track.title} — $cleanArtist\n$trackUrl")
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(shareIntent, strings.share))
                            }
                        },
                    )
                }

                Spacer(Modifier.height(14.dp))

                TrackMenuRow(
                    icon = Icons.Rounded.Radio,
                    label = strings.startMix,
                    onClick = {
                        showTrackMenu = false
                        onStartMix()
                    },
                )
                TrackMenuRow(
                    icon = Icons.Rounded.QueueMusic,
                    label = strings.addToQueue,
                    onClick = {
                        onAddToQueue()
                        showTrackMenu = false
                        Toast.makeText(context, strings.addedToQueueToast, Toast.LENGTH_SHORT).show()
                    },
                )
                if (cleanArtist.isNotBlank()) {
                    TrackMenuRow(
                        icon = Icons.Rounded.Person,
                        label = strings.goToArtist,
                        onClick = {
                            showTrackMenu = false
                            onArtistClick(cleanArtist)
                        },
                    )
                }
                TrackMenuRow(
                    icon = when (downloadState) {
                        is TrackDownloadState.Downloading -> Icons.Rounded.Close
                        is TrackDownloadState.Done -> Icons.Rounded.Check
                        is TrackDownloadState.Error -> Icons.Rounded.ErrorOutline
                        null -> Icons.Rounded.Download
                    },
                    label = when (downloadState) {
                        is TrackDownloadState.Downloading ->
                            "${strings.downloadingPct.format(downloadState.percent)} (${strings.cancelDownload})"
                        is TrackDownloadState.Done -> strings.downloadDone
                        is TrackDownloadState.Error -> strings.downloadErrorRetry
                        null -> strings.downloadTrack
                    },
                    onClick = {
                        if (downloadState is TrackDownloadState.Downloading) {
                            onCancelDownload()
                        } else {
                            onDownload()
                            Toast.makeText(context, strings.downloadStartedToast, Toast.LENGTH_SHORT).show()
                        }
                        showTrackMenu = false
                    },
                )
                TrackMenuRow(
                    icon = Icons.Rounded.OpenInNew,
                    label = strings.openInYtMusic,
                    onClick = {
                        showTrackMenu = false
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(trackUrl)))
                        }
                    },
                )
                TrackMenuRow(
                    icon = Icons.Rounded.ClearAll,
                    label = strings.clearQueue,
                    onClick = {
                        onClearQueue()
                        showTrackMenu = false
                        Toast.makeText(context, strings.queueClearedToast, Toast.LENGTH_SHORT).show()
                    },
                )
            }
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
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier,
    ) {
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
            .padding(horizontal = 12.dp, vertical = 14.dp),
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
