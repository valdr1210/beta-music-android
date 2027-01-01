package com.mmsalww.dev.betamusic.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.mmsalww.dev.betamusic.R
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.data.UncutClient
import com.mmsalww.dev.betamusic.playback.PlaybackState
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings

val LocalUncutEnabled = compositionLocalOf { true }
val LocalOnTrackLongPress = compositionLocalOf<((Track) -> Unit)?> { null }

@Composable
fun rememberIsUncutTrack(track: Track): Boolean {
    if (UncutClient.isRemovedTrackId(track.videoId)) return true
    val enabled = LocalUncutEnabled.current
    if (!enabled) return false
    val indexVer by UncutClient.indexVersion.collectAsStateWithLifecycle()
    return remember(track.videoId, track.artist, track.title, indexVer) {
        UncutClient.hasMatchSync(track)
    }
}

@Composable
fun UncutBadge(
    modifier: Modifier = Modifier,
    size: Dp = 15.dp,
) {
    Image(
        painter = painterResource(id = R.drawable.ic_uncut_badge),
        contentDescription = "Uncut",
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size),
    )
}

private val artistNoiseWords = setOf(
    "композиция", "песня", "видео", "клип", "сингл", "альбом", "эпизод",
    "song", "video", "single", "album", "episode", "track",
    "曲", "動画", "シングル", "アルバム",
    "歌曲", "视频", "单曲", "专辑",
    "titel", "lied", "titre", "canción", "música",
)

private val googleWhRegex = Regex("""=w\d+-h\d+""")
private val googleSRegex = Regex("""=s\d+""")

fun upgradeArtworkUrl(url: String, size: Int = 544): String {
    if (url.isBlank()) return ""
    if (!url.contains("googleusercontent.com") && !url.contains("ggpht.com")) return url
    var out = url
    if (googleWhRegex.containsMatchIn(out)) {
        out = googleWhRegex.replace(out, "=w$size-h$size")
    } else if (googleSRegex.containsMatchIn(out)) {
        out = googleSRegex.replace(out, "=s$size")
    }
    return out
}

fun cleanArtistText(raw: String): String {
    if (raw.isBlank()) return ""
    val parts = raw.split("•", "·").map { it.trim() }.filter { it.isNotEmpty() }
    val filtered = parts.filterNot { it.lowercase(java.util.Locale.ROOT) in artistNoiseWords }
    return if (filtered.isNotEmpty()) filtered.first() else ""
}

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val min = (totalSec % 3600L) / 60L
    val sec = totalSec % 60L
    return if (hrs > 0L) {
        "%d:%02d:%02d".format(java.util.Locale.ROOT, hrs, min, sec)
    } else {
        "%d:%02d".format(java.util.Locale.ROOT, min, sec)
    }
}

@Composable
fun ArtworkBox(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Int = 12,
    hdSize: Int = 544,
) {
    val shape = RoundedCornerShape(cornerRadius.dp)
    val resolvedUrl = remember(url, hdSize) { upgradeArtworkUrl(url, hdSize) }
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
            modifier = Modifier.size(24.dp),
        )
        if (resolvedUrl.isNotBlank()) {
            AsyncImage(
                model = resolvedUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    isLiked: Boolean,
    onClick: () -> Unit,
    onToggleLike: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val globalLongPress = LocalOnTrackLongPress.current
    val isUncut = rememberIsUncutTrack(track)
    val bg = if (isCurrent) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    if (onLongClick != null) onLongClick() else globalLongPress?.invoke(track)
                },
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkBox(
            url = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier.size(50.dp),
            cornerRadius = 10,
            hdSize = 240,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isUncut) {
                    UncutBadge(size = 15.dp)
                }
            }
            val cleanArtist = remember(track.artist) { cleanArtistText(track.artist) }
            if (cleanArtist.isNotBlank() || track.durationText.isNotBlank()) {
                val meta = listOf(cleanArtist, track.durationText)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(onClick = onToggleLike, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = if (isLiked) "Unlike" else "Like",
                tint = if (isLiked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfCard(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val globalLongPress = LocalOnTrackLongPress.current
    val isUncut = rememberIsUncutTrack(track)
    Column(
        modifier = modifier
            .width(148.dp)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = { globalLongPress?.invoke(track) },
            )
            .padding(4.dp),
    ) {
        ArtworkBox(
            url = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            cornerRadius = 14,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isUncut) {
                UncutBadge(size = 13.dp)
            }
        }
        val cleanArtist = remember(track.artist) { cleanArtistText(track.artist) }
        if (cleanArtist.isNotBlank()) {
            Text(
                text = cleanArtist,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun MiniPlayerBar(
    playback: PlaybackState,
    onExpand: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onPrev: () -> Unit = {},
    strings: UiStrings? = null,
) {
    val track = playback.currentTrack ?: return
    val isUncut = rememberIsUncutTrack(track)
    val rawProgress = if (playback.durationMs > 0L) {
        (playback.positionMs.toFloat() / playback.durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val smoothProgress by animateFloatAsState(
        targetValue = rawProgress,
        animationSpec = tween(durationMillis = 140, easing = LinearEasing),
        label = "miniProgress",
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        tonalElevation = 2.dp,
        onClick = onExpand,
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                ArtworkBox(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    modifier = Modifier.size(42.dp),
                    cornerRadius = 10,
                    hdSize = 240,
                )
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (isUncut) {
                            UncutBadge(size = 13.dp)
                        }
                    }
                    Text(
                        text = remember(track.artist) { cleanArtistText(track.artist) },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = onPrev,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = strings?.previousTrack ?: "Previous",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    if (playback.isBuffering) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = strings?.playPause ?: if (playback.isPlaying) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                IconButton(
                    onClick = onNext,
                    modifier = Modifier.size(38.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = strings?.nextTrack ?: "Next",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            LinearProgressIndicator(
                progress = { smoothProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            )
        }
    }
}
