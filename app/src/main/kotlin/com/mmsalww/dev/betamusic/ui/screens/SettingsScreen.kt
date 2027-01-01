package com.mmsalww.dev.betamusic.ui.screens

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.mmsalww.dev.betamusic.data.AccountInfo
import com.mmsalww.dev.betamusic.data.AppSettings
import com.mmsalww.dev.betamusic.ui.i18n.AppLanguage
import com.mmsalww.dev.betamusic.ui.i18n.FlagIcon
import com.mmsalww.dev.betamusic.ui.i18n.UiStrings
import com.mmsalww.dev.betamusic.ui.i18n.stringsFor
import com.mmsalww.dev.betamusic.ui.theme.AccentPalette
import com.mmsalww.dev.betamusic.ui.theme.AppThemeStyle
import com.mmsalww.dev.betamusic.ui.theme.BetterMusicTheme
import com.mmsalww.dev.betamusic.ui.theme.GruvboxAccent
import com.mmsalww.dev.betamusic.ui.theme.parseHexColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    strings: UiStrings,
    settings: AppSettings,
    isSignedIn: Boolean,
    accountInfo: AccountInfo,
    onOpenLogin: () -> Unit,
    onSignOut: () -> Unit,
    onQrLoginPc: (() -> Unit)? = null,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCustomColorDialog by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    val customColor = remember(settings.customAccentHex) { parseHexColor(settings.customAccentHex) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Text(
                text = strings.tabSettings,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // Account
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { if (isSignedIn) showSignOutConfirm = true else onOpenLogin() }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = if (isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp),
                        )
                        if (isSignedIn && accountInfo.avatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = accountInfo.avatarUrl,
                                contentDescription = accountInfo.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                isSignedIn && accountInfo.name.isNotBlank() -> accountInfo.name
                                isSignedIn -> strings.googleAccount
                                else -> strings.signInWithGoogle
                            },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isSignedIn && accountInfo.email.isNotBlank()) {
                            Text(
                                text = accountInfo.email,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = if (isSignedIn) strings.signOut else strings.signIn,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        if (isSignedIn && onQrLoginPc != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    onClick = onQrLoginPc,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.qrSignInTitle,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = strings.qrSignInDesc,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = strings.qrScanBtn,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // Appearance
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(strings.settingsAppearance)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(strings.accentColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            items(AccentPalette.entries, key = { it.id }) { p ->
                                ColorSwatch(
                                    color = p.primaryDark,
                                    selected = settings.palette == p.id,
                                    onClick = { onUpdate { it.copy(palette = p.id, dynamicColor = false) } },
                                )
                            }
                            item(key = "accent_custom") {
                                CustomColorButton(
                                    color = customColor,
                                    selected = settings.palette == "custom",
                                    contentDescription = strings.customColor,
                                    onClick = { showCustomColorDialog = true },
                                )
                            }
                        }
                        ToggleRow(
                            title = strings.newDesign,
                            desc = null,
                            checked = settings.newDesign,
                            onToggle = { onUpdate { it.copy(newDesign = !it.newDesign) } },
                        )
                    }
                }
            }
        }

        // Extensions
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(strings.settingsExtensions)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        ToggleRow(
                            title = strings.sponsorBlock,
                            desc = strings.sponsorBlockDesc,
                            checked = settings.sponsorBlockEnabled,
                            onToggle = { onUpdate { it.copy(sponsorBlockEnabled = !it.sponsorBlockEnabled) } },
                        )
                        if (settings.sponsorBlockEnabled) {
                            val categories = listOf(
                                "sponsor" to strings.sponsorCatSponsor,
                                "selfpromo" to strings.sponsorCatSelfPromo,
                                "interaction" to strings.sponsorCatInteraction,
                                "music_offtopic" to strings.sponsorCatOfftopic,
                                "intro" to strings.sponsorCatIntro,
                                "outro" to strings.sponsorCatOutro,
                            )
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                categories.forEach { (id, label) ->
                                    val selected = id in settings.sponsorCategories
                                    FilterChip(
                                        selected = selected,
                                        onClick = {
                                            onUpdate { cur ->
                                                val next = if (id in cur.sponsorCategories) {
                                                    cur.sponsorCategories - id
                                                } else {
                                                    cur.sponsorCategories + id
                                                }
                                                cur.copy(sponsorCategories = next)
                                            }
                                        },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                        ToggleRow(
                            title = strings.syncedLyrics,
                            desc = strings.syncedLyricsDesc,
                            checked = settings.syncedLyricsEnabled,
                            onToggle = { onUpdate { it.copy(syncedLyricsEnabled = !it.syncedLyricsEnabled) } },
                        )
                        if (settings.syncedLyricsEnabled) {
                            val providers = listOf(
                                "auto" to strings.autoLabel,
                                "lrclib" to "LRCLIB",
                                "ytmusic" to "YouTube Music",
                                "lyricsovh" to "Lyrics.ovh",
                            )
                            FlowRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                providers.forEach { (id, label) ->
                                    FilterChip(
                                        selected = settings.lyricsProvider == id,
                                        onClick = { onUpdate { it.copy(lyricsProvider = id) } },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                        ToggleRow(
                            title = strings.hidePodcasts,
                            desc = null,
                            checked = settings.hidePodcasts,
                            onToggle = { onUpdate { it.copy(hidePodcasts = !it.hidePodcasts) } },
                        )
                        ToggleRow(
                            title = strings.hideMixes,
                            desc = null,
                            checked = settings.hideMixes,
                            onToggle = { onUpdate { it.copy(hideMixes = !it.hideMixes) } },
                        )
                        ToggleRow(
                            title = strings.hideVideos,
                            desc = null,
                            checked = settings.hideVideos,
                            onToggle = { onUpdate { it.copy(hideVideos = !it.hideVideos) } },
                        )
                        ToggleRow(
                            title = strings.uncutTracks,
                            desc = strings.uncutTracksDesc,
                            checked = settings.uncutEnabled,
                            onToggle = { onUpdate { it.copy(uncutEnabled = !it.uncutEnabled) } },
                        )
                        val uncutCtx = androidx.compose.ui.platform.LocalContext.current
                        androidx.compose.material3.TextButton(
                            onClick = {
                                runCatching {
                                    uncutCtx.startActivity(
                                        android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse("https://valdr1210.github.io/beta-bd/"),
                                        ),
                                    )
                                }
                            },
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = strings.uncutReportCensored,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }
            }
        }

        // Equalizer & Audio FX
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(strings.settingsAudioEq)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ToggleRow(
                            title = strings.eqTitle,
                            desc = strings.eqDesc,
                            checked = settings.eqEnabled,
                            onToggle = { onUpdate { it.copy(eqEnabled = !it.eqEnabled) } },
                        )
                        if (settings.eqEnabled) {
                            val builtInPresets = listOf(
                                "default" to "Default",
                                "bass" to "Bass Boost",
                                "vocal" to "Vocal",
                                "rock" to "Rock",
                                "electronic" to "Electronic",
                            )
                            val activePresetId = if (settings.eqPreset == "flat") "default" else settings.eqPreset
                            val activeCustom = settings.savedEqPresets.firstOrNull { it.id == activePresetId }
                            val activeLabel = builtInPresets.firstOrNull { it.first == activePresetId }?.second
                                ?: activeCustom?.name
                                ?: if (activePresetId == "custom") "Custom" else "Default"

                            var presetMenuOpen by remember { mutableStateOf(false) }
                            var showSavePresetDialog by remember { mutableStateOf(false) }
                            val curBands = if (activePresetId == "custom" || activeCustom != null) {
                                settings.eqBands
                            } else {
                                presetCurveMb(activePresetId)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    Surface(
                                        onClick = { presetMenuOpen = true },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = activeLabel,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.ArrowDropDown,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    androidx.compose.material3.DropdownMenu(
                                        expanded = presetMenuOpen,
                                        onDismissRequest = { presetMenuOpen = false },
                                    ) {
                                        builtInPresets.forEach { (id, label) ->
                                            androidx.compose.material3.DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        label,
                                                        color = if (activePresetId == id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                    )
                                                },
                                                onClick = {
                                                    presetMenuOpen = false
                                                    val curve = presetCurveMb(id)
                                                    onUpdate { it.copy(eqPreset = id, eqBands = curve) }
                                                },
                                            )
                                        }
                                        if (settings.savedEqPresets.isNotEmpty()) {
                                            androidx.compose.material3.HorizontalDivider()
                                            settings.savedEqPresets.forEach { saved ->
                                                androidx.compose.material3.DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            saved.name,
                                                            color = if (activePresetId == saved.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                        )
                                                    },
                                                    onClick = {
                                                        presetMenuOpen = false
                                                        onUpdate {
                                                            it.copy(
                                                                eqPreset = saved.id,
                                                                eqBands = saved.bands,
                                                                bassBoostStrength = saved.bassBoost,
                                                            )
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                                Surface(
                                    onClick = { showSavePresetDialog = true },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Box(
                                        modifier = Modifier.size(44.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = "Save preset",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                if (activeCustom != null) {
                                    Surface(
                                        onClick = {
                                            onUpdate { cur ->
                                                cur.copy(
                                                    savedEqPresets = cur.savedEqPresets.filterNot { p -> p.id == activeCustom.id },
                                                    eqPreset = "default",
                                                    eqBands = listOf(0, 0, 0, 0, 0),
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        Box(
                                            modifier = Modifier.size(44.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Delete,
                                                contentDescription = "Delete preset",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            if (showSavePresetDialog) {
                                var presetName by remember { mutableStateOf("") }
                                AlertDialog(
                                    onDismissRequest = { showSavePresetDialog = false },
                                    title = {
                                        com.mmsalww.dev.betamusic.ui.components.ImmersiveDialogBarsEffect()
                                        Text(if (settings.language.startsWith("ru")) "Сохранить пресет" else "Save preset")
                                    },
                                    text = {
                                        OutlinedTextField(
                                            value = presetName,
                                            onValueChange = { presetName = it.take(32) },
                                            singleLine = true,
                                            placeholder = {
                                                Text(if (settings.language.startsWith("ru")) "Название пресета" else "Preset name")
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    },
                                    confirmButton = {
                                        TextButton(
                                            enabled = presetName.isNotBlank(),
                                            onClick = {
                                                val id = "user:${System.currentTimeMillis()}"
                                                val clean = presetName.trim()
                                                onUpdate { cur ->
                                                    val newPreset = com.mmsalww.dev.betamusic.data.EqPreset(
                                                        id = id,
                                                        name = clean,
                                                        bands = curBands.take(5).let { if (it.size == 5) it else listOf(0, 0, 0, 0, 0) },
                                                        bassBoost = cur.bassBoostStrength,
                                                    )
                                                    cur.copy(
                                                        savedEqPresets = cur.savedEqPresets + newPreset,
                                                        eqPreset = id,
                                                        eqBands = newPreset.bands,
                                                    )
                                                }
                                                showSavePresetDialog = false
                                            },
                                        ) {
                                            Text(strings.apply)
                                        }
                                    },
                                    dismissButton = {
                                        TextButton(onClick = { showSavePresetDialog = false }) {
                                            Text(strings.cancel)
                                        }
                                    },
                                )
                            }

                            EqualizerGraph(
                                bandsMb = curBands,
                                onBandsChange = { nextBands ->
                                    onUpdate { it.copy(eqPreset = "custom", eqBands = nextBands) }
                                },
                            )
                            Column {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(strings.bassBoost, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${settings.bassBoostStrength / 10}%",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Slider(
                                    value = settings.bassBoostStrength.toFloat(),
                                    valueRange = 0f..1000f,
                                    onValueChange = { v ->
                                        onUpdate { it.copy(bassBoostStrength = v.toInt()) }
                                    },
                                )
                            }
                        }
                        ToggleRow(
                            title = strings.loudnessNorm,
                            desc = strings.loudnessNormDesc,
                            checked = settings.loudnessNormEnabled,
                            onToggle = { onUpdate { it.copy(loudnessNormEnabled = !it.loudnessNormEnabled) } },
                        )
                    }
                }
            }
        }

        // Language
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(strings.settingsLanguage)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            val selected = settings.language == lang.code
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onUpdate { it.copy(language = lang.code) } }
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        else Color.Transparent,
                                    )
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                FlagIcon(language = lang)
                                Spacer(Modifier.width(14.dp))
                                Text(
                                    text = lang.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSignOutConfirm) {
        AlertDialog(
            onDismissRequest = { showSignOutConfirm = false },
            title = {
                com.mmsalww.dev.betamusic.ui.components.ImmersiveDialogBarsEffect()
                Text(strings.signOutConfirmTitle)
            },
            text = { Text(strings.signOutConfirmDesc) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSignOutConfirm = false
                        onSignOut()
                    },
                ) {
                    Text(strings.signOut)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSignOutConfirm = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    if (showCustomColorDialog) {
        CustomColorDialog(
            strings = strings,
            initialHex = settings.customAccentHex,
            onDismiss = { showCustomColorDialog = false },
            onApply = { hex ->
                onUpdate {
                    if (it.themeStyle == AppThemeStyle.GRUVBOX.id) {
                        it.copy(gruvboxAccent = "custom", customAccentHex = hex)
                    } else {
                        it.copy(palette = "custom", customAccentHex = hex, dynamicColor = false)
                    }
                }
                showCustomColorDialog = false
            },
        )
    }
}

@Composable
private fun CustomColorButton(
    color: Color,
    selected: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val bg = if (selected) color else MaterialTheme.colorScheme.surfaceContainerHigh
    val iconTint = if (selected) {
        if (color.luminance() > 0.45f) Color(0xFF1D1B20) else Color.White
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(bg)
                .border(
                    width = if (selected) 2.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun CustomColorDialog(
    strings: UiStrings,
    initialHex: String,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit,
) {
    val initialColor = remember(initialHex) { parseHexColor(initialHex) }
    val initHsv = remember(initialColor) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor.toArgb(), it) }
    }
    var hue by remember(initialHex) { mutableFloatStateOf(initHsv[0]) }
    var sat by remember(initialHex) { mutableFloatStateOf(initHsv[1]) }
    var value by remember(initialHex) { mutableFloatStateOf(initHsv[2].coerceIn(0.3f, 1f)) }
    val previewColor = remember(hue, sat, value) {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
    }
    val hexFromHsv = remember(previewColor) {
        String.format(java.util.Locale.ROOT, "#%06X", 0xFFFFFF and previewColor.toArgb())
    }
    var hexInput by remember(initialHex) { mutableStateOf(hexFromHsv) }
    val isHexValid = remember(hexInput) {
        val clean = hexInput.trim().removePrefix("#")
        clean.length == 6 && clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
    }
    val syncHexFromHsv = {
        val c = Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, sat, value)))
        hexInput = String.format(java.util.Locale.ROOT, "#%06X", 0xFFFFFF and c.toArgb())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            com.mmsalww.dev.betamusic.ui.components.ImmersiveDialogBarsEffect()
            Text(strings.customColor)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(previewColor)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = hexFromHsv,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (previewColor.luminance() > 0.45f) Color(0xFF141218) else Color.White,
                    )
                }

                Column {
                    Text(strings.hue, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(value = hue, onValueChange = { hue = it; syncHexFromHsv() }, valueRange = 0f..360f)
                }
                Column {
                    Text(strings.saturation, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(value = sat, onValueChange = { sat = it; syncHexFromHsv() }, valueRange = 0f..1f)
                }
                Column {
                    Text(strings.brightness, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(value = value, onValueChange = { value = it; syncHexFromHsv() }, valueRange = 0.3f..1f)
                }

                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        hexInput = raw
                        val clean = raw.trim().removePrefix("#")
                        if (clean.length == 6 && clean.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
                            val parsed = parseHexColor("#$clean")
                            val hsv = FloatArray(3)
                            android.graphics.Color.colorToHSV(parsed.toArgb(), hsv)
                            hue = hsv[0]
                            sat = hsv[1]
                            value = hsv[2].coerceIn(0.3f, 1f)
                        }
                    },
                    label = { Text("HEX") },
                    isError = !isHexValid,
                    supportingText = if (!isHexValid) {
                        { Text(strings.hexInvalidHint) }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = isHexValid,
                onClick = { onApply(hexFromHsv) },
            ) {
                Text(strings.apply)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(strings.cancel)
            }
        },
    )
}

private fun presetCurveMb(preset: String): List<Int> = when (preset) {
    "bass" -> listOf(850, 350, -200, 50, 200)
    "vocal" -> listOf(-200, -100, 450, 400, 100)
    "rock" -> listOf(450, 200, -150, 300, 500)
    "electronic" -> listOf(650, 250, -180, 250, 600)
    else -> listOf(0, 0, 0, 0, 0)
}

@Composable
private fun EqualizerGraph(
    bandsMb: List<Int>,
    onBandsChange: (List<Int>) -> Unit,
) {
    val freqLabels = remember { listOf("60Hz", "230Hz", "910Hz", "3.6kHz", "14kHz") }
    val normalized = remember(bandsMb) {
        if (bandsMb.size == 5) bandsMb else List(5) { bandsMb.getOrElse(it) { 0 } }
    }
    var draftBands by remember { mutableStateOf(normalized) }
    var isDragging by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(normalized, isDragging) {
        if (!isDragging) draftBands = normalized
    }
    val latestOnChange by androidx.compose.runtime.rememberUpdatedState(onBandsChange)
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val bgColor = MaterialTheme.colorScheme.surfaceContainerLowest
    val minMb = -1500f
    val maxMb = 1500f
    var activeBand by remember { mutableStateOf(-1) }

    fun updateAt(pos: Offset, width: Float, height: Float, commit: Boolean) {
        if (width <= 0f || height <= 0f) return
        val padX = width * 0.08f
        val spanX = (width - padX * 2f).coerceAtLeast(1f)
        val padY = 18f
        val spanY = (height - padY * 2f).coerceAtLeast(1f)
        val idx = if (activeBand in 0..4) {
            activeBand
        } else {
            ((pos.x - padX) / spanX * 4f).let { kotlin.math.round(it).toInt().coerceIn(0, 4) }
        }
        val frac = (1f - ((pos.y - padY) / spanY)).coerceIn(0f, 1f)
        val mb = (minMb + frac * (maxMb - minMb)).toInt().coerceIn(-1500, 1500)
        val next = draftBands.toMutableList()
        next[idx] = mb
        draftBands = next
        val curCfg = com.mmsalww.dev.betamusic.playback.AudioFxBridge.config
        com.mmsalww.dev.betamusic.playback.AudioFxBridge.update(
            curCfg.copy(preset = "custom", bandsMb = next),
        )
        if (commit) {
            latestOnChange(next)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(bgColor)
                .border(1.dp, gridColor, RoundedCornerShape(14.dp)),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            down.consume()
                            isDragging = true
                            val padX = size.width * 0.08f
                            val spanX = (size.width - padX * 2f).coerceAtLeast(1f)
                            activeBand = kotlin.math.round((down.position.x - padX) / spanX * 4f).toInt().coerceIn(0, 4)
                            updateAt(down.position, size.width.toFloat(), size.height.toFloat(), commit = false)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                        ?: break
                                    if (!change.pressed) {
                                        change.consume()
                                        break
                                    }
                                    change.consume()
                                    updateAt(change.position, size.width.toFloat(), size.height.toFloat(), commit = false)
                                }
                            } finally {
                                isDragging = false
                                activeBand = -1
                                latestOnChange(draftBands)
                            }
                        }
                    },
            ) {
                val padX = size.width * 0.08f
                val spanX = (size.width - padX * 2f).coerceAtLeast(1f)
                val padY = 18f
                val spanY = (size.height - padY * 2f).coerceAtLeast(1f)

                // Horizontal grid lines (+15, 0, -15 dB)
                for (step in listOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                    val y = padY + step * spanY
                    drawLine(
                        color = if (step == 0.5f) gridColor.copy(alpha = 0.85f) else gridColor.copy(alpha = 0.35f),
                        start = Offset(padX, y),
                        end = Offset(size.width - padX, y),
                        strokeWidth = if (step == 0.5f) 2f else 1f,
                    )
                }

                val pts = draftBands.mapIndexed { i, mb ->
                    val x = padX + (i / 4f) * spanX
                    val frac = ((mb - minMb) / (maxMb - minMb)).coerceIn(0f, 1f)
                    val y = padY + (1f - frac) * spanY
                    Offset(x, y)
                }

                val linePath = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 0 until pts.lastIndex) {
                        val p0 = pts[i]
                        val p1 = pts[i + 1]
                        val cx = (p0.x + p1.x) / 2f
                        cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                    }
                }
                val fillPath = Path().apply {
                    addPath(linePath)
                    lineTo(pts.last().x, size.height)
                    lineTo(pts.first().x, size.height)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(lineColor.copy(alpha = 0.26f), Color.Transparent),
                    ),
                )
                drawPath(
                    path = linePath,
                    color = lineColor,
                    style = Stroke(width = 4.5f, cap = StrokeCap.Round),
                )
                pts.forEach { p ->
                    drawCircle(color = bgColor, radius = 11f, center = p)
                    drawCircle(color = lineColor, radius = 7.5f, center = p)
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            draftBands.forEachIndexed { idx, mb ->
                val db = kotlin.math.round(mb / 100f).toInt()
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (db > 0) "+${db}dB" else "${db}dB",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (db != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = freqLabels[idx],
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp),
    )
}

@Composable
private fun ColorSwatch(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val checkTint = if (color.luminance() > 0.45f) Color(0xFF1D1B20) else Color.White
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(color)
                .then(
                    if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = checkTint,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    desc: String?,
    checked: Boolean,
    enabled: Boolean = true,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = { onToggle() },
            )
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f),
            )
            if (!desc.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = null,
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun SettingsScreenPreview() {
    BetterMusicTheme(style = AppThemeStyle.MD3, palette = AccentPalette.LAVENDER, darkTheme = true) {
        SettingsScreen(
            strings = stringsFor(AppLanguage.RU),
            settings = AppSettings(),
            isSignedIn = false,
            accountInfo = AccountInfo(),
            onOpenLogin = {},
            onSignOut = {},
            onUpdate = {},
        )
    }
}
