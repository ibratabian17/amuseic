package com.amuseic.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.bridge.SingUi
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveConnectedButtonGroup
import com.amuseic.app.ui.theme.AmuseicAccentPreset
import com.amuseic.app.ui.theme.AmuseicColors

internal fun LazyListScope.settingsAppearanceSection(
    settings: SettingsUi,
    colors: AmuseicColors,
    onColorModeChange: (String) -> Unit,
    onAccentPresetChange: (String) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onArtworkDynamicColorChange: (Boolean) -> Unit,
    onAmbientPageTintChange: (Boolean) -> Unit,
    onAnimatedArtChange: (Boolean) -> Unit,
    onIncreasedContrastChange: (Boolean) -> Unit,
    onReducedMotionChange: (Boolean) -> Unit,
) {
    item {
        SettingsPageHeader(title = "Appearance")
    }
    item {
        SettingsSectionTitle("Theme")
        SettingsSegmentedGroup(
            listOf(
                {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Theme Mode",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                        )
                        ExpressiveConnectedButtonGroup(
                            options = listOf("auto" to "System", "light" to "Light", "dark" to "Dark"),
                            selected = settings.colorMode,
                            onSelect = onColorModeChange,
                        )
                    }
                },
                {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Accent Color",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                        )
                        val swatches = listOf(
                            AmuseicAccentPreset.Blue,
                            AmuseicAccentPreset.Pink,
                            AmuseicAccentPreset.Purple,
                            AmuseicAccentPreset.Orange,
                            AmuseicAccentPreset.Green,
                            AmuseicAccentPreset.Teal,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            swatches.forEach { preset ->
                                val selected = settings.accentPreset.equals(preset.key, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(if (colors.isDark) preset.dark else preset.light)
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) colors.systemPrimary else Color.Transparent,
                                            shape = CircleShape,
                                        )
                                        .clickable { onAccentPresetChange(preset.key) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = AmuseicIcons.CheckCircle,
                                            contentDescription = preset.label,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                {
                    SettingsSwitchRowContent(
                        title = "Dynamic Color from Now Playing",
                        subtitle = "Generate Material 3 accent and palette from the playing song's artwork",
                        checked = settings.artworkDynamicColor,
                        onCheckedChange = onArtworkDynamicColorChange,
                    )
                },
                {
                    SettingsSwitchRowContent(
                        title = "Material You Dynamic Color",
                        subtitle = "Match app colors to your Android wallpaper",
                        checked = settings.dynamicColor,
                        onCheckedChange = onDynamicColorChange,
                    )
                },
            ),
        )
    }
    item {
        SettingsSectionTitle("Visual Effects")
        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsSwitchRowContent(
                        title = "Ambient Page Tint",
                        subtitle = "Tint album and playlist headers with artwork colors",
                        checked = settings.ambientPageTint,
                        onCheckedChange = onAmbientPageTintChange,
                    )
                },
                {
                    SettingsSwitchRowContent(
                        title = "Animated Artwork",
                        subtitle = "Play animated album covers where available",
                        checked = settings.animatedArt,
                        onCheckedChange = onAnimatedArtChange,
                    )
                },
            ),
        )
    }
    item {
        SettingsSectionTitle("Accessibility")
        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsSwitchRowContent(
                        title = "Increase Contrast",
                        subtitle = "Use stronger surface borders and text contrast",
                        checked = settings.increasedContrast,
                        onCheckedChange = onIncreasedContrastChange,
                    )
                },
                {
                    SettingsSwitchRowContent(
                        title = "Reduce Motion",
                        subtitle = "Minimize animations and transitions",
                        checked = settings.reducedMotion,
                        onCheckedChange = onReducedMotionChange,
                    )
                },
            ),
        )
    }
}

internal fun LazyListScope.settingsIntegrationsSection(
    settings: SettingsUi,
    colors: AmuseicColors,
    integrationLastfmStatus: String,
    integrationListenbrainzStatus: String,
    lastfmPendingToken: String,
    lastfmAuthUrl: String,
    actions: SettingsSectionActions,
    onLastfmEnabledChange: (Boolean) -> Unit,
    onStartLastfmAuth: (apiKey: String, apiSecret: String) -> Unit,
    onCompleteLastfmAuth: (apiKey: String, apiSecret: String, token: String) -> Unit,
    onDisconnectLastfm: () -> Unit,
    onLastfmScrobblePercentChange: (Int) -> Unit,
    onListenBrainzEnabledChange: (Boolean) -> Unit,
    onValidateListenBrainzToken: (String) -> Unit,
    onDisconnectListenBrainz: () -> Unit,
    onListenBrainzScrobblePercentChange: (Int) -> Unit,
    onWrapperEnabledChange: (Boolean) -> Unit,
    onWrapperUrlChange: (String) -> Unit,
) {
    item {
        SettingsPageHeader(title = "Integrations")
    }
    item {
        SettingsSectionTitle("Last.fm")
        var apiKey by remember(settings.lastfmApiKey) { mutableStateOf(settings.lastfmApiKey) }
        var apiSecret by remember(settings.lastfmApiSecret) { mutableStateOf(settings.lastfmApiSecret) }
        var showSecret by remember { mutableStateOf(false) }
        val connected = settings.lastfmSessionKey.isNotBlank()

        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsSwitchRowContent(
                        title = "Enable Last.fm",
                        subtitle = buildString {
                            append(integrationLastfmStatus)
                            if (settings.lastfmUsername.isNotBlank()) {
                                append(" · ")
                                append(settings.lastfmUsername)
                            }
                        },
                        checked = settings.lastfmEnabled,
                        onCheckedChange = onLastfmEnabledChange,
                    )
                },
                {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            label = { Text("API Key") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = apiSecret,
                            onValueChange = { apiSecret = it },
                            label = { Text("Shared Secret") },
                            singleLine = true,
                            visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { showSecret = !showSecret }) {
                                    Text(if (showSecret) "Hide" else "Show")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!connected) {
                                Button(
                                    enabled = apiKey.isNotBlank() && apiSecret.isNotBlank(),
                                    onClick = { onStartLastfmAuth(apiKey.trim(), apiSecret.trim()) },
                                ) {
                                    Text("Connect")
                                }
                                if (lastfmPendingToken.isNotBlank()) {
                                    if (lastfmAuthUrl.isNotBlank()) {
                                        OutlinedButton(onClick = { actions.openExternalUrl(lastfmAuthUrl) }) {
                                            Text("Approve")
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            onCompleteLastfmAuth(apiKey.trim(), apiSecret.trim(), lastfmPendingToken)
                                        },
                                    ) {
                                        Text("Complete Auth")
                                    }
                                }
                            } else {
                                OutlinedButton(onClick = onDisconnectLastfm) {
                                    Text("Disconnect")
                                }
                            }
                        }
                    }
                },
                {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Scrobble Threshold",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                        )
                        ExpressiveConnectedButtonGroup(
                            options = listOf("50" to "50%", "75" to "75%", "90" to "90%"),
                            selected = settings.lastfmScrobblePercent.toString(),
                            onSelect = { it.toIntOrNull()?.let(onLastfmScrobblePercentChange) },
                        )
                    }
                },
            ),
        )
    }
    item {
        SettingsSectionTitle("ListenBrainz")
        var token by remember(settings.listenbrainzToken) { mutableStateOf(settings.listenbrainzToken) }
        var showToken by remember { mutableStateOf(false) }
        val connected = settings.listenbrainzUsername.isNotBlank()

        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsSwitchRowContent(
                        title = "Enable ListenBrainz",
                        subtitle = buildString {
                            append(integrationListenbrainzStatus)
                            if (settings.listenbrainzUsername.isNotBlank()) {
                                append(" · ")
                                append(settings.listenbrainzUsername)
                            }
                        },
                        checked = settings.listenbrainzEnabled,
                        onCheckedChange = onListenBrainzEnabledChange,
                    )
                },
                {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it },
                            label = { Text("User Token") },
                            singleLine = true,
                            visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { showToken = !showToken }) {
                                    Text(if (showToken) "Hide" else "Show")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                enabled = token.isNotBlank(),
                                onClick = { onValidateListenBrainzToken(token.trim()) },
                            ) {
                                Text("Verify")
                            }
                            if (connected) {
                                OutlinedButton(onClick = onDisconnectListenBrainz) {
                                    Text("Disconnect")
                                }
                            }
                        }
                    }
                },
                {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Scrobble Threshold",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                        )
                        ExpressiveConnectedButtonGroup(
                            options = listOf("50" to "50%", "75" to "75%", "90" to "90%"),
                            selected = settings.listenbrainzScrobblePercent.toString(),
                            onSelect = { it.toIntOrNull()?.let(onListenBrainzScrobblePercentChange) },
                        )
                    }
                },
            ),
        )
    }
    item {
        SettingsSectionTitle("Wrapper")
        var wrapperUrl by remember(settings.wrapperUrl) { mutableStateOf(settings.wrapperUrl) }
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsSwitchRowContent(
                        title = "Enable Wrapper",
                        subtitle = "Use a custom AMuseic wrapper endpoint",
                        checked = settings.wrapperEnabled,
                        onCheckedChange = onWrapperEnabledChange,
                    )
                }
                if (settings.wrapperEnabled) {
                    add {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = wrapperUrl,
                                onValueChange = { wrapperUrl = it },
                                label = { Text("Wrapper URL") },
                                placeholder = { Text("Enter wrapper endpoint URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                Button(onClick = { onWrapperUrlChange(wrapperUrl.trim()) }) {
                                    Text("Save")
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}

internal fun LazyListScope.settingsAdvancedSection(
    settings: SettingsUi,
    syncStage: String,
    downloadedCount: Int,
    sing: SingUi,
    actions: SettingsSectionActions,
    onDisableSing: (Boolean) -> Unit,
    onClearArtworkCacheClick: () -> Unit,
    onSyncLibraryClick: () -> Unit,
    onResetLibrarySyncClick: () -> Unit,
    onSongCacheEnabledChange: (Boolean) -> Unit,
    onSongCacheMaxMbChange: (Long) -> Unit,
    onClearSongCacheClick: () -> Unit,
    onVerifyOfflineLeaseClick: () -> Unit,
    onClearAllDownloadsClick: () -> Unit,
    onResetSettingsDefaultsClick: () -> Unit,
) {
    item {
        SettingsPageHeader(title = "Advanced")
    }
    item {
        SettingsSectionTitle("Storage & Cache")
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsActionRowContent(
                        title = "Reset Artwork Cache",
                        subtitle = "Clear cached animated and static artwork",
                        onClick = onClearArtworkCacheClick,
                    )
                }
                if (sing.available) {
                    add {
                        SettingsActionRowContent(
                            title = "Sing Model Cache",
                            subtitle = "Remove downloaded vocal separation model",
                            trailingText = "Remove",
                            destructive = true,
                            onClick = {
                                actions.openConfirm(
                                    title = "Remove Sing Model Cache?",
                                    body = "This removes the cached vocal separation model. You can download it again later.",
                                    button = "Remove",
                                ) { onDisableSing(true) }
                            },
                        )
                    }
                }
                add {
                    SettingsActionRowContent(
                        title = "Sync Library",
                        subtitle = "Status: $syncStage",
                        onClick = onSyncLibraryClick,
                    )
                }
                add {
                    SettingsActionRowContent(
                        title = "Reset & Re-sync Library",
                        subtitle = "Clear local library database and sync fresh from Apple Music",
                        destructive = true,
                        onClick = {
                            actions.openConfirm(
                                title = "Reset & Re-sync Library?",
                                body = "This clears the local library cache and re-downloads your library metadata.",
                                button = "Reset & Re-sync",
                                action = onResetLibrarySyncClick,
                            )
                        },
                    )
                }
            },
        )
    }
    item {
        SettingsSectionTitle("Song Cache")
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsSwitchRowContent(
                        title = "Enable Song Cache",
                        subtitle = "Cache recently played songs to reduce data usage",
                        checked = settings.songCacheEnabled,
                        onCheckedChange = onSongCacheEnabledChange,
                    )
                }
                if (settings.songCacheEnabled) {
                    add {
                        val limitOptions = SongCacheLimits.map { it.first.toString() to it.second }
                        SettingsValueRowContent(
                            title = "Song Cache Limit",
                            value = SongCacheLimits.firstOrNull { it.first == settings.songCacheMaxMb }?.second
                                ?: "${settings.songCacheMaxMb} MB",
                            onClick = {
                                actions.openPicker(
                                    title = "Song Cache Limit",
                                    options = limitOptions,
                                    selected = settings.songCacheMaxMb.toString(),
                                    onSelect = { it.toLongOrNull()?.let(onSongCacheMaxMbChange) },
                                )
                            },
                        )
                    }
                }
                add {
                    SettingsActionRowContent(
                        title = "Clear Song Cache",
                        subtitle = "Delete cached streaming audio segments",
                        onClick = onClearSongCacheClick,
                    )
                }
            },
        )
    }
    item {
        SettingsSectionTitle("Offline Downloads")
        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsActionRowContent(
                        title = "Verify Online",
                        subtitle = if (downloadedCount > 0) "$downloadedCount downloaded tracks" else "No offline downloads",
                        trailingText = "Verify",
                        onClick = onVerifyOfflineLeaseClick,
                    )
                },
                {
                    SettingsActionRowContent(
                        title = "Remove All Downloads",
                        subtitle = "Delete all offline tracks from this device",
                        destructive = true,
                        onClick = {
                            actions.openConfirm(
                                title = "Remove All Downloads?",
                                body = "All downloaded tracks will be removed from device storage.",
                                button = "Remove All",
                                action = onClearAllDownloadsClick,
                            )
                        },
                    )
                },
            ),
        )
    }
    item {
        SettingsSectionTitle("Reset")
        SettingsSegmentedGroup(
            listOf {
                SettingsActionRowContent(
                    title = "Reset All Preferences",
                    subtitle = "Restore all settings to their default values",
                    destructive = true,
                    onClick = {
                        actions.openConfirm(
                            title = "Reset All Preferences?",
                            body = "All playback, lyrics, appearance, and integration preferences will be restored to defaults.",
                            button = "Reset",
                            action = onResetSettingsDefaultsClick,
                        )
                    },
                )
            },
        )
    }
}
