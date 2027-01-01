package com.mmsalww.dev.betamusic.data

import kotlinx.serialization.Serializable

@Serializable
data class Track(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationText: String = "",
    val artworkUrl: String = "",
    val artistBrowseId: String = "",
)

data class HomeShelf(
    val title: String,
    val items: List<Track>,
)

data class ArtistResult(
    val browseId: String,
    val name: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
)

data class ArtistShelfItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val videoId: String? = null,
    val browseId: String? = null,
    val isArtist: Boolean = false,
)

data class ArtistShelf(
    val title: String,
    val items: List<ArtistShelfItem>,
)

data class ArtistPage(
    val browseId: String,
    val name: String,
    val subtitle: String = "",
    val description: String = "",
    val artworkUrl: String = "",
    val topSongs: List<Track> = emptyList(),
    val allSongsBrowseId: String? = null,
    val shelves: List<ArtistShelf> = emptyList(),
)

data class AlbumPage(
    val browseId: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val tracks: List<Track> = emptyList(),
)

data class AlbumSearchResult(
    val browseId: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
)

data class RemotePlaylist(
    val playlistId: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
)

@Serializable
data class LocalPlaylist(
    val id: String,
    val name: String,
    val tracks: List<Track> = emptyList(),
    val createdAtMs: Long = 0L,
)

data class DownloadedTrack(
    val videoId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val fileUri: String,
    val fileName: String,
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val addedAtMs: Long = 0L,
) {
    fun toTrack(): Track = Track(
        videoId = videoId.ifBlank { "local:$fileName" },
        title = title,
        artist = artist,
        album = album,
        durationText = if (durationMs > 0L) {
            val totalSec = durationMs / 1000L
            val m = totalSec / 60L
            val s = totalSec % 60L
            "%d:%02d".format(java.util.Locale.ROOT, m, s)
        } else "",
    )
}

data class SearchResults(
    val artists: List<ArtistResult> = emptyList(),
    val tracks: List<Track> = emptyList(),
    val albums: List<AlbumSearchResult> = emptyList(),
    val playlists: List<RemotePlaylist> = emptyList(),
)

data class AccountInfo(
    val name: String = "",
    val email: String = "",
    val avatarUrl: String = "",
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
)

data class SponsorSegment(
    val startMs: Long,
    val endMs: Long,
    val category: String,
)

data class EqPreset(
    val id: String,
    val name: String,
    val bands: List<Int>,
    val bassBoost: Int = 0,
)

data class AppSettings(
    val themeStyle: String = "md3",
    val palette: String = "lavender",
    val customAccentHex: String = "#EADDFF",
    val gruvboxAccent: String = "yellow",
    val darkMode: Boolean = true,
    val dynamicColor: Boolean = false,
    val language: String = com.mmsalww.dev.betamusic.ui.i18n.AppLanguage.systemDefault().code,
    val sponsorBlockEnabled: Boolean = false,
    val sponsorCategories: Set<String> = setOf("sponsor", "selfpromo", "interaction"),
    val syncedLyricsEnabled: Boolean = true,
    val lyricsProvider: String = "auto",
    val hidePodcasts: Boolean = false,
    val hideMixes: Boolean = false,
    val hideVideos: Boolean = true,
    val newDesign: Boolean = true,
    val uncutEnabled: Boolean = true,
    val eqEnabled: Boolean = false,
    val eqPreset: String = "default",
    val eqBands: List<Int> = listOf(0, 0, 0, 0, 0),
    val savedEqPresets: List<EqPreset> = emptyList(),
    val bassBoostStrength: Int = 0,
    val loudnessNormEnabled: Boolean = false,
)
