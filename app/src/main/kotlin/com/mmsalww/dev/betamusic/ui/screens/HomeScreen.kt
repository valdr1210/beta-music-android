package com.mmsalww.dev.betamusic.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.ShaderBrush
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mmsalww.dev.betamusic.R
import com.mmsalww.dev.betamusic.data.AccountInfo
import com.mmsalww.dev.betamusic.data.HomeShelf
import com.mmsalww.dev.betamusic.data.Track
import com.mmsalww.dev.betamusic.ui.components.ArtworkBox
import com.mmsalww.dev.betamusic.ui.components.TrackRow
import com.mmsalww.dev.betamusic.ui.i18n.AppLanguage
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings
import com.mmsalww.dev.betamusic.ui.i18n.stringsFor
import com.mmsalww.dev.betamusic.ui.theme.AccentPalette
import com.mmsalww.dev.betamusic.ui.theme.AppThemeStyle
import com.mmsalww.dev.betamusic.ui.theme.BetterMusicTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    strings: UiStrings,
    chips: List<String>,
    speedDial: List<Track>,
    shelves: List<HomeShelf>,
    recentTracks: List<Track>,
    likedIds: Set<String>,
    currentVideoId: String?,
    isPlaying: Boolean = false,
    onTogglePlayPause: () -> Unit = {},
    isSignedIn: Boolean,
    accountInfo: AccountInfo = AccountInfo(),
    isLoading: Boolean,
    hidePodcasts: Boolean,
    hideMixes: Boolean,
    hideVideos: Boolean,
    newDesign: Boolean = true,
    isMixActive: Boolean = false,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onStartMix: ((Track, List<Track>) -> Unit)? = null,
    onToggleLike: (Track) -> Unit,
    onChipClick: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenAccount: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val filteredShelves = remember(shelves, hidePodcasts, hideMixes, hideVideos) {
        shelves.mapNotNull { shelf ->
            val t = shelf.title.lowercase(java.util.Locale.ROOT)
            val skipPodcast = hidePodcasts && (t.contains("подкаст") || t.contains("podcast"))
            val skipMix = hideMixes && (t.contains("микс") || t.contains("mix"))
            val skipVideo = hideVideos && (t.contains("клип") || t.contains("видео") || t.contains("video"))
            if (skipPodcast || skipMix || skipVideo) {
                null
            } else if (hideVideos) {
                val cleanItems = shelf.items.filterNot { tr ->
                    val a = tr.artist.lowercase(java.util.Locale.ROOT)
                    val al = tr.album.lowercase(java.util.Locale.ROOT)
                    a.contains("просмотр") || a.contains("views") ||
                        al.contains("просмотр") || al.contains("views")
                }
                if (cleanItems.isEmpty()) null else shelf.copy(items = cleanItems)
            } else {
                shelf
            }
        }
    }

    var expandAllShelves by remember { mutableStateOf(false) }
    val coreKeys = remember {
        setOf(
            "послушать ещё раз", "послушать еще раз", "listen again",
            "миксы из треков", "быстрый выбор", "quick picks",
            "альбомы для вас", "albums for you",
            "миксы для вас", "mixed for you",
        )
    }
    val (coreShelves, extraShelves) = remember(filteredShelves) {
        val seen = mutableSetOf<String>()
        val core = mutableListOf<HomeShelf>()
        val extra = mutableListOf<HomeShelf>()
        for (shelf in filteredShelves) {
            val key = shelf.title.trim().lowercase(java.util.Locale.ROOT)
            if (key in coreKeys && seen.add(key)) {
                core.add(shelf)
            } else {
                extra.add(shelf)
            }
        }
        if (core.isEmpty()) {
            filteredShelves.take(4) to filteredShelves.drop(4)
        } else {
            core to extra
        }
    }
    val visibleShelves = when {
        !newDesign -> filteredShelves
        expandAllShelves -> coreShelves + extraShelves
        else -> coreShelves
    }

    val displayChips = remember(chips) {
        chips.ifEmpty {
            listOf("Заряд энергии", "Вечеринка", "В дороге", "Тренировка", "Релакс", "Фокус")
        }
    }

    val quickItems = remember(recentTracks, speedDial) {
        (recentTracks + speedDial)
            .distinctBy { it.videoId }
            .take(18)
    }

    val mixPool = remember(quickItems, filteredShelves) {
        (quickItems + filteredShelves.flatMap { it.items }).distinctBy { it.videoId }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Compact header matching official YT Music layout
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BetterMusicLogoMark(modifier = Modifier.size(34.dp))
                    Text(
                        text = "βeta Music",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onOpenSearch) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = strings.tabSearch,
                            tint = MaterialTheme.colorScheme.onBackground,
                        )
                    }
                    IconButton(onClick = onOpenAccount) {
                        if (isSignedIn && accountInfo.avatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = accountInfo.avatarUrl,
                                contentDescription = accountInfo.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape),
                            )
                        } else {
                            Icon(
                                imageVector = if (isSignedIn) Icons.Rounded.VerifiedUser else Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                tint = if (isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground,
                            )
                        }
                    }
                }
            }
        }

        // Mood / genre chips
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(displayChips) { chip ->
                    FilterChip(
                        selected = false,
                        onClick = { onChipClick(chip) },
                        label = { Text(chip, maxLines = 1) },
                        shape = RoundedCornerShape(10.dp),
                    )
                }
            }
        }

        // Sign-in prompt pill when not logged in
        if (!isSignedIn) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    onClick = onOpenAccount,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Войдите в аккаунт Google",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "Подтянутся ваши плейлисты, лайки и рекомендации",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(onClick = onOpenAccount) {
                            Text("Войти")
                        }
                    }
                }
            }
        }

        if (isLoading && quickItems.isEmpty() && visibleShelves.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        // Animated "Ваш микс" wave hero card when New Design is enabled; classic 3x3 Speed Dial otherwise
        if (mixPool.isNotEmpty() && newDesign) {
            item(key = "your_mix_wave", contentType = "hero") {
                YourMixWaveCard(
                    title = strings.yourMixTitle,
                    isPlaying = isMixActive && isPlaying,
                    onClick = {
                        if (isMixActive) {
                            onTogglePlayPause()
                        } else {
                            val queue = buildSmartMixQueue(
                                pool = mixPool,
                                likedIds = likedIds,
                                recentTracks = recentTracks,
                                currentVideoId = currentVideoId,
                            )
                            if (queue.isNotEmpty()) {
                                val starter = queue.first()
                                if (onStartMix != null) {
                                    onStartMix(starter, queue)
                                } else {
                                    onPlayTrack(starter, queue)
                                }
                            }
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }
        } else if (mixPool.isNotEmpty() && !newDesign) {
            val classicDial = mixPool.take(9)
            item(key = "speed_dial_grid", contentType = "hero") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    classicDial.chunked(3).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowItems.forEach { track ->
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onPlayTrack(track, mixPool) },
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        AsyncImage(
                                            model = track.artworkUrl,
                                            contentDescription = track.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .align(Alignment.BottomStart)
                                                .background(
                                                    Brush.verticalGradient(
                                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                                                    ),
                                                )
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                        ) {
                                            Text(
                                                text = track.title,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color.White,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // Shelves rendered as compact vertical track lists matching reference
        if (visibleShelves.isEmpty() && !isLoading) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FilledTonalButton(onClick = onRetry) {
                        Text(strings.retry)
                    }
                }
            }
        }

        visibleShelves.forEach { shelf ->
            item(key = "hdr_${shelf.title}", contentType = "shelf_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = shelf.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            items(
                items = shelf.items.take(4),
                key = { "${shelf.title}_${it.videoId}" },
                contentType = { "track" },
            ) { track ->
                Box(modifier = Modifier.padding(horizontal = 8.dp)) {
                    TrackRow(
                        track = track,
                        isCurrent = track.videoId == currentVideoId,
                        isLiked = track.videoId in likedIds,
                        onClick = { onPlayTrack(track, shelf.items) },
                        onToggleLike = { onToggleLike(track) },
                    )
                }
            }
        }
        if (newDesign && extraShelves.isNotEmpty()) {
            item(key = "toggle_extra_shelves", contentType = "footer") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    FilledTonalButton(
                        onClick = { expandAllShelves = !expandAllShelves },
                        shape = RoundedCornerShape(999.dp),
                    ) {
                        Text(
                            text = if (expandAllShelves) {
                                strings.hideExtraShelves
                            } else {
                                "${strings.showMoreShelves} (${extraShelves.size})"
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun buildSmartMixQueue(
    pool: List<Track>,
    likedIds: Set<String>,
    recentTracks: List<Track>,
    currentVideoId: String?,
): List<Track> {
    if (pool.isEmpty()) return emptyList()
    val recentIds = recentTracks.take(15).mapTo(mutableSetOf()) { it.videoId }
    val veryRecentIds = recentTracks.take(3).mapTo(mutableSetOf()) { it.videoId }
    val rng = kotlin.random.Random(System.nanoTime())

    fun interleaveArtists(items: MutableList<Track>): List<Track> {
        val out = mutableListOf<Track>()
        var lastArtist = ""
        while (items.isNotEmpty()) {
            val nextIdx = items.indexOfFirst { tr ->
                val artistKey = tr.artist.trim().lowercase(java.util.Locale.ROOT)
                artistKey.isEmpty() || artistKey != lastArtist
            }.takeIf { it >= 0 } ?: 0
            val picked = items.removeAt(nextIdx)
            out.add(picked)
            lastArtist = picked.artist.trim().lowercase(java.util.Locale.ROOT)
        }
        return out
    }

    // Split into discovery (unheard/not liked recently) vs familiar (liked/recent)
    val discovery = mutableListOf<Track>()
    val familiar = mutableListOf<Track>()
    for (track in pool) {
        if (track.videoId == currentVideoId) continue
        if (track.videoId in recentIds || track.videoId in likedIds) {
            familiar.add(track)
        } else {
            discovery.add(track)
        }
    }

    val scoredDiscovery = discovery.map { track ->
        track to (2.4f + rng.nextFloat() * 3.0f)
    }.sortedByDescending { it.second }.map { it.first }.toMutableList()

    val scoredFamiliar = familiar.map { track ->
        var score = rng.nextFloat() * 2.5f
        if (track.videoId in likedIds) score += 0.9f
        if (track.videoId in veryRecentIds) score -= 4.0f
        else if (track.videoId in recentIds) score -= 1.8f
        track to score
    }.sortedByDescending { it.second }.map { it.first }.toMutableList()

    val discList = interleaveArtists(scoredDiscovery).toMutableList()
    val famList = interleaveArtists(scoredFamiliar).toMutableList()

    // 2:1 cadence — 2 fresh/unheard tracks for every 1 familiar track
    val result = mutableListOf<Track>()
    while (discList.isNotEmpty() || famList.isNotEmpty()) {
        repeat(2) {
            if (discList.isNotEmpty()) result.add(discList.removeAt(0))
        }
        if (famList.isNotEmpty()) result.add(famList.removeAt(0))
    }

    return result.ifEmpty { pool.shuffled(rng) }
}

private const val YOUR_MIX_AGSL = """
uniform float u_time;
uniform float2 u_resolution;
uniform float3 u_col1;
uniform float3 u_col2;
uniform float3 u_col3;
uniform float3 u_col4;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(u_resolution, float2(1.0, 1.0));
    float aspect = u_resolution.x / max(u_resolution.y, 1.0);
    float2 p = (uv - 0.5) * float2(aspect, 1.0);

    float t = u_time;
    for (float i = 1.0; i < 5.0; i += 1.0) {
        p.x += 0.35 / i * sin(i * 2.4 * p.y + t + cos(t * 0.5 + i));
        p.y += 0.35 / i * cos(i * 2.4 * p.x + t + sin(t * 0.5 + i));
    }

    float m1 = 0.5 + 0.5 * sin(p.x * 2.2 + t * 0.8);
    float m2 = 0.5 + 0.5 * cos(p.y * 2.2 - t * 0.6);
    float m3 = 0.5 + 0.5 * sin((p.x + p.y) * 1.8 + t);

    float3 color = mix(u_col1, u_col2, m1);
    color = mix(color, u_col3, m2 * 0.65);
    color = mix(color, u_col4, pow(m3, 3.0) * 0.45);

    float vignette = 1.0 - smoothstep(0.35, 1.25, length(uv - 0.5));
    color *= mix(0.68, 1.02, vignette);

    return half4(color, 1.0);
}
"""

@Composable
private fun YourMixWaveCard(
    title: String,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val baseColor = MaterialTheme.colorScheme.surfaceContainerLow

    // Exact same HSV palette derivation as Desktop your-mix.js
    val shaderColors = remember(accent) {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(accent.toArgb(), hsv)
        val h = hsv[0]
        val sat = hsv[1].coerceAtLeast(0.56f)
        fun hsvColor(hue: Float, s: Float, v: Float): Color =
            Color(android.graphics.Color.HSVToColor(floatArrayOf(hue % 360f, s.coerceAtMost(1f), v)))
        listOf(
            hsvColor(h, sat * 0.9f, 0.14f),
            hsvColor(h, sat * 1.05f, 0.54f),
            hsvColor(h + 14.4f, sat * 0.92f, 0.72f),
            accent,
        )
    }

    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(280.dp)
            .clip(shape)
            .background(baseColor)
            .border(1.dp, accent.copy(alpha = 0.16f), shape)
            .clickable(onClick = onClick),
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val runtimeShader = remember { RuntimeShader(YOUR_MIX_AGSL) }
            val shaderBrush = remember(runtimeShader) { ShaderBrush(runtimeShader) }
            var timeSec by remember { mutableFloatStateOf(0f) }

            LaunchedEffect(Unit) {
                val startNanos = withFrameNanos { it }
                while (true) {
                    withFrameNanos { now ->
                        timeSec = ((now - startNanos) / 1_000_000_000.0).toFloat() * 0.45f
                    }
                }
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val (c1, c2, c3, c4) = shaderColors
                runtimeShader.setFloatUniform("u_time", timeSec)
                runtimeShader.setFloatUniform("u_resolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                runtimeShader.setFloatUniform("u_col1", c1.red, c1.green, c1.blue)
                runtimeShader.setFloatUniform("u_col2", c2.red, c2.green, c2.blue)
                runtimeShader.setFloatUniform("u_col3", c3.red, c3.green, c3.blue)
                runtimeShader.setFloatUniform("u_col4", c4.red, c4.green, c4.blue)
                drawRect(brush = shaderBrush)
            }
        } else {
            val transition = rememberInfiniteTransition(label = "mixWave")
            val phase by transition.animateFloat(
                initialValue = 0f,
                targetValue = (Math.PI * 2.0).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 12_000, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "mixPhase",
            )
            val c1 = shaderColors[1]
            val c2 = shaderColors[2]
            val c3 = shaderColors[3]
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val x1 = w * (0.28f + 0.16f * kotlin.math.cos(phase))
                val y1 = h * (0.38f + 0.22f * kotlin.math.sin(phase))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c1.copy(alpha = 0.62f), Color.Transparent),
                        center = Offset(x1, y1),
                        radius = w * 0.58f,
                    ),
                    center = Offset(x1, y1),
                    radius = w * 0.58f,
                )
                val x2 = w * (0.72f + 0.18f * kotlin.math.sin(phase * 1.15f))
                val y2 = h * (0.62f + 0.24f * kotlin.math.cos(phase * 0.9f))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c2.copy(alpha = 0.55f), Color.Transparent),
                        center = Offset(x2, y2),
                        radius = w * 0.54f,
                    ),
                    center = Offset(x2, y2),
                    radius = w * 0.54f,
                )
                val x3 = w * (0.50f + 0.22f * kotlin.math.cos(phase * 0.8f + 2.1f))
                val y3 = h * (0.22f + 0.20f * kotlin.math.sin(phase * 1.3f + 1.0f))
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(c3.copy(alpha = 0.45f), Color.Transparent),
                        center = Offset(x3, y3),
                        radius = w * 0.48f,
                    ),
                    center = Offset(x3, y3),
                    radius = w * 0.48f,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF4F0FA),
            )
            Spacer(Modifier.height(16.dp))
            Surface(
                shape = CircleShape,
                color = accent,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = title,
                        tint = Color(0xFF141218),
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }
    }
}

private val speedDialScrim = Brush.verticalGradient(
    listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
)

@Composable
private fun SpeedDialTile(
    track: Track,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        ArtworkBox(
            url = track.artworkUrl,
            contentDescription = track.title,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 12,
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .align(Alignment.BottomCenter)
                .background(speedDialScrim),
        )
        Text(
            text = track.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun BetterMusicLogoMark(modifier: Modifier = Modifier) {
    val bgColor = Color(0xFF1D1B20)
    val ringColor = Color(0xFF938F99)
    val playColor = MaterialTheme.colorScheme.primary
    val triPath = remember { Path() }
    Canvas(modifier = modifier) {
        val d = size.minDimension
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerStroke = d * 0.032f
        val innerStroke = d * 0.028f

        drawCircle(color = bgColor, radius = d / 2f, center = Offset(cx, cy))
        drawCircle(
            color = ringColor,
            radius = d / 2f - outerStroke / 2f,
            center = Offset(cx, cy),
            style = Stroke(width = outerStroke),
        )

        val dashRadius = d * 0.39f
        val arcTopLeft = Offset(cx - dashRadius, cy - dashRadius)
        val arcSize = Size(dashRadius * 2f, dashRadius * 2f)
        val segments = 12
        val step = 360f / segments
        val sweep = step * 0.56f
        for (i in 0 until segments) {
            drawArc(
                color = ringColor,
                startAngle = i * step - 90f,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = innerStroke, cap = StrokeCap.Round),
            )
        }

        val triW = d * 0.28f
        val triH = d * 0.32f
        val leftX = cx - triW * 0.4f
        triPath.reset()
        triPath.moveTo(leftX, cy - triH / 2f)
        triPath.lineTo(leftX + triW, cy)
        triPath.lineTo(leftX, cy + triH / 2f)
        triPath.close()
        drawPath(path = triPath, color = playColor)
        drawPath(
            path = triPath,
            color = playColor,
            style = Stroke(width = d * 0.04f, join = StrokeJoin.Round, cap = StrokeCap.Round),
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun HomeScreenPreview() {
    val sample = (1..9).map { Track("$it", "Track $it", "Artist $it") }
    BetterMusicTheme(style = AppThemeStyle.MD3, palette = AccentPalette.LAVENDER, darkTheme = true) {
        HomeScreen(
            strings = stringsFor(AppLanguage.RU),
            chips = listOf("Заряд энергии", "Вечеринка", "В дороге", "Тренировка"),
            speedDial = sample,
            shelves = listOf(HomeShelf("Миксы из треков", sample)),
            recentTracks = emptyList(),
            likedIds = emptySet(),
            currentVideoId = null,
            isSignedIn = false,
            isLoading = false,
            hidePodcasts = false,
            hideMixes = false,
            hideVideos = false,
            onPlayTrack = { _, _ -> },
            onToggleLike = {},
            onChipClick = {},
            onOpenSearch = {},
            onOpenAccount = {},
            onRetry = {},
        )
    }
}
