package com.mmsalww.dev.betamusic.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Check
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

        // Appearance
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel(strings.settingsAppearance)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(strings.themeStyle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            AppThemeStyle.entries.forEachIndexed { idx, style ->
                                SegmentedButton(
                                    selected = settings.themeStyle == style.id,
                                    onClick = { onUpdate { it.copy(themeStyle = style.id) } },
                                    shape = SegmentedButtonDefaults.itemShape(idx, AppThemeStyle.entries.size),
                                ) {
                                    Text(style.label, maxLines = 1)
                                }
                            }
                        }

                        if (settings.themeStyle == AppThemeStyle.GRUVBOX.id) {
                            Text(strings.gruvboxAccent, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                items(GruvboxAccent.entries, key = { it.id }) { g ->
                                    ColorSwatch(
                                        color = g.color,
                                        selected = settings.gruvboxAccent == g.id,
                                        onClick = { onUpdate { it.copy(gruvboxAccent = g.id) } },
                                    )
                                }
                                item(key = "gruvbox_custom") {
                                    CustomColorButton(
                                        color = customColor,
                                        selected = settings.gruvboxAccent == "custom",
                                        contentDescription = strings.customColor,
                                        onClick = { showCustomColorDialog = true },
                                    )
                                }
                            }
                        } else {
                            val dynamicActive =
                                settings.themeStyle == AppThemeStyle.MD3.id &&
                                    settings.dynamicColor &&
                                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                            Text(strings.accentColor, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.alpha(if (dynamicActive) 0.55f else 1f),
                            ) {
                                items(AccentPalette.entries, key = { it.id }) { p ->
                                    ColorSwatch(
                                        color = p.primaryDark,
                                        selected = !dynamicActive && settings.palette == p.id,
                                        onClick = { onUpdate { it.copy(palette = p.id, dynamicColor = false) } },
                                    )
                                }
                                item(key = "md3_custom") {
                                    CustomColorButton(
                                        color = customColor,
                                        selected = !dynamicActive && settings.palette == "custom",
                                        contentDescription = strings.customColor,
                                        onClick = { showCustomColorDialog = true },
                                    )
                                }
                            }
                        }

                        if (settings.themeStyle == AppThemeStyle.MD3.id) {
                            ToggleRow(
                                title = strings.dynamicColor,
                                desc = null,
                                checked = settings.dynamicColor,
                                enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                                onToggle = { onUpdate { it.copy(dynamicColor = !it.dynamicColor) } },
                            )
                            ToggleRow(
                                title = strings.darkMode,
                                desc = null,
                                checked = settings.darkMode,
                                onToggle = { onUpdate { it.copy(darkMode = !it.darkMode) } },
                            )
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
            title = { Text(strings.signOutConfirmTitle) },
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
        title = { Text(strings.customColor) },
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
