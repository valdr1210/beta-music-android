package com.mmsalww.dev.betamusic.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mmsalww.dev.betamusic.data.ArtistPage
import com.mmsalww.dev.betamusic.data.ArtistResult
import com.mmsalww.dev.betamusic.data.ArtistShelfItem
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.ui.components.ArtworkBox
import com.mmsalww.dev.betamusic.ui.components.TrackRow
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings

@Composable
fun ArtistScreen(
    strings: UiStrings,
    artist: ArtistResult,
    page: ArtistPage?,
    isLoading: Boolean,
    currentVideoId: String?,
    likedIds: Set<String>,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onOpenAlbum: (ArtistShelfItem) -> Unit,
    onOpenArtist: (ArtistResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val displayName = page?.name?.ifBlank { artist.name } ?: artist.name
    val displaySubtitle = page?.subtitle?.ifBlank { artist.subtitle } ?: artist.subtitle
    val displayArtwork = artist.artworkUrl.ifBlank { page?.artworkUrl.orEmpty() }
    val tracks = page?.topSongs.orEmpty()
    val shelves = page?.shelves.orEmpty()
    val description = page?.description.orEmpty()
    var expandDescription by remember(artist.browseId) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = strings.back,
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item(key = "artist_header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(132.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(56.dp),
                        )
                        if (displayArtwork.isNotBlank()) {
                            val headerArt = remember(displayArtwork) {
                                com.mmsalww.dev.betamusic.ui.components.upgradeArtworkUrl(displayArtwork, 420)
                            }
                            AsyncImage(
                                model = headerArt,
                                contentDescription = displayName,
                                contentScale = ContentScale.Crop,
                                alignment = Alignment.TopCenter,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )

                    if (displaySubtitle.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = displaySubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (tracks.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = { onPlayTrack(tracks.first(), tracks) },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = strings.playAll,
                                maxLines = 1,
                                softWrap = false,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    if (description.isNotBlank()) {
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (expandDescription) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { expandDescription = !expandDescription }
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                }
            }

            if (isLoading) {
                item(key = "artist_loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
            } else if (tracks.isEmpty() && shelves.isEmpty()) {
                item(key = "artist_empty") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = strings.noTracksFound,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                val allSongsId = page?.allSongsBrowseId
                if (tracks.isNotEmpty() && !allSongsId.isNullOrBlank()) {
                    item(key = "artist_tracks_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.popular,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            OutlinedButton(
                                onClick = {
                                    onOpenAlbum(
                                        ArtistShelfItem(
                                            id = allSongsId,
                                            title = displayName,
                                            subtitle = displaySubtitle,
                                            artworkUrl = displayArtwork,
                                            browseId = allSongsId,
                                        ),
                                    )
                                },
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = strings.seeAll,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }
                }

                items(tracks, key = { "track_${it.videoId}" }) { track ->
                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                        TrackRow(
                            track = track,
                            isCurrent = track.videoId == currentVideoId,
                            isLiked = track.videoId in likedIds,
                            onClick = { onPlayTrack(track, tracks) },
                            onToggleLike = { onToggleLike(track) },
                        )
                    }
                }

                itemsIndexed(shelves, key = { idx, shelf -> "shelf_${idx}_${shelf.title}" }) { shelfIdx, shelf ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp),
                    ) {
                        Text(
                            text = shelf.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(shelf.items, key = { "${shelfIdx}_${shelf.title}_${it.id}" }) { item ->
                                if (item.isArtist) {
                                    ArtistShelfAvatarCard(
                                        item = item,
                                        onClick = {
                                            onOpenArtist(
                                                ArtistResult(
                                                    browseId = item.browseId.orEmpty(),
                                                    name = item.title,
                                                    subtitle = item.subtitle,
                                                    artworkUrl = item.artworkUrl,
                                                ),
                                            )
                                        },
                                    )
                                } else {
                                    ArtistShelfMediaCard(
                                        item = item,
                                        onClick = {
                                            if (!item.videoId.isNullOrBlank()) {
                                                val t = Track(
                                                    videoId = item.videoId,
                                                    title = item.title,
                                                    artist = displayName,
                                                    artworkUrl = item.artworkUrl,
                                                )
                                                val shelfQueue = shelf.items
                                                    .mapNotNull { shelfItem ->
                                                        val vid = shelfItem.videoId?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                                                        Track(
                                                            videoId = vid,
                                                            title = shelfItem.title,
                                                            artist = displayName,
                                                            artworkUrl = shelfItem.artworkUrl,
                                                        )
                                                    }
                                                onPlayTrack(t, shelfQueue.ifEmpty { listOf(t) })
                                            } else if (!item.browseId.isNullOrBlank()) {
                                                onOpenAlbum(item)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistShelfMediaCard(
    item: ArtistShelfItem,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(140.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
    ) {
        ArtworkBox(
            url = item.artworkUrl,
            contentDescription = item.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f),
            cornerRadius = 12,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ArtistShelfAvatarCard(
    item: ArtistShelfItem,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(108.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(92.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(36.dp),
            )
            if (item.artworkUrl.isNotBlank()) {
                val thumbUrl = remember(item.artworkUrl) {
                    com.mmsalww.dev.betamusic.ui.components.upgradeArtworkUrl(item.artworkUrl, 240)
                }
                AsyncImage(
                    model = thumbUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}
