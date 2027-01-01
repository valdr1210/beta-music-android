package com.mmsalww.dev.betamusic.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mmsalww.dev.betamusic.data.DownloadedTrack
import com.mmsalww.dev.betamusic.data.LocalPlaylist
import com.mmsalww.dev.betamusic.data.RemotePlaylist
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.ui.components.ArtworkBox
import com.mmsalww.dev.betamusic.ui.components.TrackRow
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LibraryScreen(
    strings: UiStrings,
    likedTracks: List<Track>,
    downloadedTracks: List<DownloadedTrack> = emptyList(),
    downloadsLoading: Boolean = false,
    localPlaylists: List<LocalPlaylist> = emptyList(),
    remotePlaylists: List<RemotePlaylist> = emptyList(),
    isSignedIn: Boolean = false,
    currentVideoId: String?,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onRefreshDownloads: () -> Unit = {},
    onDeleteDownload: (DownloadedTrack) -> Unit = {},
    onCreateLocalPlaylist: (String) -> Unit = {},
    onRenameLocalPlaylist: (String, String) -> Unit = { _, _ -> },
    onDeleteLocalPlaylist: (String) -> Unit = {},
    onRemoveFromLocalPlaylist: (String, String) -> Unit = { _, _ -> },
    onMoveInLocalPlaylist: (String, Int, Int) -> Unit = { _, _, _ -> },
    onExportPlaylistsJson: () -> String = { "[]" },
    onImportPlaylistsJson: (String) -> Int = { 0 },
    onCreateRemotePlaylist: (String) -> Unit = {},
    onDeleteRemotePlaylist: (String) -> Unit = {},
    onOpenRemotePlaylist: (RemotePlaylist) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var selectedSection by remember { mutableIntStateOf(0) } // 0=Liked, 1=Downloads, 2=Playlists
    var openedLocalPlaylistId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<LocalPlaylist?>(null) }

    LaunchedEffect(selectedSection) {
        if (selectedSection == 1) onRefreshDownloads()
    }

    val openedLocalPlaylist = remember(localPlaylists, openedLocalPlaylistId) {
        localPlaylists.firstOrNull { it.id == openedLocalPlaylistId }
    }

    if (openedLocalPlaylist != null) {
        LocalPlaylistDetail(
            playlist = openedLocalPlaylist,
            currentVideoId = currentVideoId,
            likedIds = remember(likedTracks) { likedTracks.mapTo(mutableSetOf()) { it.videoId } },
            onBack = { openedLocalPlaylistId = null },
            onPlayTrack = onPlayTrack,
            onToggleLike = onToggleLike,
            onRename = { renameTarget = openedLocalPlaylist },
            onDelete = {
                onDeleteLocalPlaylist(openedLocalPlaylist.id)
                openedLocalPlaylistId = null
            },
            onRemoveTrack = { vid -> onRemoveFromLocalPlaylist(openedLocalPlaylist.id, vid) },
            onMoveTrack = { from, to -> onMoveInLocalPlaylist(openedLocalPlaylist.id, from, to) },
            strings = strings,
            modifier = modifier,
        )
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            val isLandscape = androidx.compose.ui.platform.LocalConfiguration.current.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
            if (isLandscape) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = strings.tabLibrary,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                    )
                    FilterChip(
                        selected = selectedSection == 0,
                        onClick = { selectedSection = 0 },
                        label = { Text(strings.likedSongs, maxLines = 1) },
                    )
                    FilterChip(
                        selected = selectedSection == 1,
                        onClick = { selectedSection = 1 },
                        label = { Text(strings.downloadsTab, maxLines = 1) },
                    )
                    FilterChip(
                        selected = selectedSection == 2,
                        onClick = { selectedSection = 2 },
                        label = { Text(strings.playlistsTab, maxLines = 1) },
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = strings.tabLibrary,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    // Single horizontal row of tabs — never wraps onto 2+ messy rows
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FilterChip(
                                selected = selectedSection == 0,
                                onClick = { selectedSection = 0 },
                                label = { Text(strings.likedSongs, maxLines = 1) },
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedSection == 1,
                                onClick = { selectedSection = 1 },
                                leadingIcon = {
                                    Icon(Icons.Rounded.OfflinePin, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(strings.downloadsTab, maxLines = 1) },
                            )
                        }
                        item {
                            FilterChip(
                                selected = selectedSection == 2,
                                onClick = { selectedSection = 2 },
                                leadingIcon = {
                                    Icon(Icons.Rounded.PlaylistPlay, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(strings.playlistsTab, maxLines = 1) },
                            )
                        }
                    }
                }
            }

            when (selectedSection) {
                0 -> {
                    if (likedTracks.isNotEmpty()) {
                        // Single compact action row: Play All + Export side by side
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FilledTonalButton(
                                onClick = { onPlayTrack(likedTracks.first(), likedTracks) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.playAll, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(
                                onClick = {
                                    val text = likedTracks.mapIndexed { i, t ->
                                        "${i + 1}. ${t.artist} — ${t.title} (https://music.youtube.com/watch?v=${t.videoId})"
                                    }.joinToString("\n")
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, text)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(share, strings.exportPlaylist))
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            ) {
                                Icon(Icons.Rounded.FileUpload, contentDescription = strings.exportPlaylist, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.exportPlaylist, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    if (likedTracks.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = strings.emptyLibrary,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(likedTracks, key = { it.videoId }) { track ->
                                TrackRow(
                                    track = track,
                                    isCurrent = track.videoId == currentVideoId,
                                    isLiked = true,
                                    onClick = { onPlayTrack(track, likedTracks) },
                                    onToggleLike = { onToggleLike(track) },
                                )
                            }
                        }
                    }
                }

                1 -> {
                    val dlAsTracks = remember(downloadedTracks) { downloadedTracks.map { it.toTrack() } }
                    FlowRow(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (dlAsTracks.isNotEmpty()) {
                            FilledTonalButton(onClick = { onPlayTrack(dlAsTracks.first(), dlAsTracks) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text(strings.playAll, maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(onClick = onRefreshDownloads) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(strings.retry, maxLines = 1, softWrap = false)
                        }
                    }
                    when {
                        downloadsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                        downloadedTracks.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = strings.noDownloads,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        else -> LazyColumn(
                            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            itemsIndexed(downloadedTracks, key = { _, dt -> dt.fileUri }) { idx, dt ->
                                val tr = dlAsTracks[idx]
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (tr.videoId == currentVideoId) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerLow
                                    },
                                    onClick = { onPlayTrack(tr, dlAsTracks) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.OfflinePin,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(28.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = dt.title,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val sizeMb = if (dt.sizeBytes > 0L) {
                                                "%.1f MB".format(java.util.Locale.ROOT, dt.sizeBytes / (1024f * 1024f))
                                            } else ""
                                            val sub = listOf(dt.artist, sizeMb).filter { it.isNotBlank() }.joinToString(" • ")
                                            if (sub.isNotBlank()) {
                                                Text(
                                                    text = sub,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeleteDownload(dt) }) {
                                            Icon(
                                                Icons.Rounded.Delete,
                                                contentDescription = strings.delete,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        item {
                            FilledTonalButton(onClick = { showCreateDialog = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.create, maxLines = 1, softWrap = false)
                            }
                        }
                        item {
                            OutlinedButton(onClick = {
                                val jsonStr = onExportPlaylistsJson()
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("playlists.json", jsonStr))
                                Toast.makeText(context, strings.exportedToast, Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.exportJson, maxLines = 1, softWrap = false)
                            }
                        }
                        item {
                            OutlinedButton(onClick = { showImportDialog = true }) {
                                Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(strings.importJson, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (localPlaylists.isNotEmpty()) {
                            item {
                                Text(
                                    text = strings.localPlaylists,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            items(localPlaylists, key = { it.id }) { pl ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    onClick = { openedLocalPlaylistId = pl.id },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Rounded.PlaylistPlay,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(30.dp),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                "${pl.tracks.size} треков",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        IconButton(onClick = { renameTarget = pl }) {
                                            Icon(Icons.Rounded.Edit, contentDescription = strings.rename)
                                        }
                                        IconButton(onClick = { onDeleteLocalPlaylist(pl.id) }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = strings.delete)
                                        }
                                    }
                                }
                            }
                        }

                        if (remotePlaylists.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "YouTube Music",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            items(remotePlaylists, key = { "yt_${it.playlistId}" }) { pl ->
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    onClick = { onOpenRemotePlaylist(pl) },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ArtworkBox(
                                            url = pl.artworkUrl,
                                            contentDescription = pl.title,
                                            modifier = Modifier.size(48.dp),
                                            cornerRadius = 10,
                                            hdSize = 180,
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pl.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            if (pl.subtitle.isNotBlank()) {
                                                Text(
                                                    pl.subtitle,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeleteRemotePlaylist(pl.playlistId) }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Удалить")
                                        }
                                    }
                                }
                            }
                        }

                        if (localPlaylists.isEmpty() && remotePlaylists.isEmpty()) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = strings.noPlaylists,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var createOnYt by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = {
                com.mmsalww.dev.betamusic.ui.components.ImmersiveDialogBarsEffect()
                Text(strings.newPlaylist)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(strings.playlistNameHint) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (isSignedIn) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !createOnYt,
                                onClick = { createOnYt = false },
                                label = { Text("Локальный") },
                            )
                            FilterChip(
                                selected = createOnYt,
                                onClick = { createOnYt = true },
                                label = { Text("YouTube Music") },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        if (createOnYt && isSignedIn) onCreateRemotePlaylist(name.trim())
                        else onCreateLocalPlaylist(name.trim())
                        showCreateDialog = false
                    },
                ) { Text("Создать") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text(strings.cancel) }
            },
        )
    }

    renameTarget?.let { pl ->
        var name by remember(pl.id) { mutableStateOf(pl.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = {
                com.mmsalww.dev.betamusic.ui.components.ImmersiveDialogBarsEffect()
                Text("Переименовать плейлист")
            },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onRenameLocalPlaylist(pl.id, name.trim())
                        renameTarget = null
                    },
                ) { Text(strings.apply) }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text(strings.cancel) }
            },
        )
    }

    if (showImportDialog) {
        var rawJson by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = {
                com.mmsalww.dev.betamusic.ui.components.ImmersiveDialogBarsEffect()
                Text("Импорт плейлистов JSON")
            },
            text = {
                OutlinedTextField(
                    value = rawJson,
                    onValueChange = { rawJson = it },
                    label = { Text("Вставьте JSON") },
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = rawJson.isNotBlank(),
                    onClick = {
                        val count = onImportPlaylistsJson(rawJson.trim())
                        Toast.makeText(
                            context,
                            if (count > 0) "Импортировано: $count" else "Ошибка формата JSON",
                            Toast.LENGTH_SHORT,
                        ).show()
                        showImportDialog = false
                    },
                ) { Text(strings.apply) }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text(strings.cancel) }
            },
        )
    }
}

@Composable
private fun LocalPlaylistDetail(
    playlist: LocalPlaylist,
    currentVideoId: String?,
    likedIds: Set<String>,
    strings: UiStrings,
    onBack: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleLike: (Track) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onRemoveTrack: (String) -> Unit,
    onMoveTrack: (Int, Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = strings.back)
            }
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onRename) {
                Icon(Icons.Rounded.Edit, contentDescription = "Переименовать")
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.Delete, contentDescription = "Удалить")
            }
        }
        if (playlist.tracks.isNotEmpty()) {
            FilledTonalButton(
                onClick = { onPlayTrack(playlist.tracks.first(), playlist.tracks) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(strings.playAll)
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            itemsIndexed(playlist.tracks, key = { idx, tr -> "${tr.videoId}_$idx" }) { idx, track ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        TrackRow(
                            track = track,
                            isCurrent = track.videoId == currentVideoId,
                            isLiked = track.videoId in likedIds,
                            onClick = { onPlayTrack(track, playlist.tracks) },
                            onToggleLike = { onToggleLike(track) },
                        )
                    }
                    Column {
                        IconButton(
                            onClick = { onMoveTrack(idx, idx - 1) },
                            enabled = idx > 0,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Вверх", modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = { onMoveTrack(idx, idx + 1) },
                            enabled = idx < playlist.tracks.lastIndex,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Вниз", modifier = Modifier.size(16.dp))
                        }
                    }
                    IconButton(onClick = { onRemoveTrack(track.videoId) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Убрать", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
