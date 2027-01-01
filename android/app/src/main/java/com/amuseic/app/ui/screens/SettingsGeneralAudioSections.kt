package com.amuseic.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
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
import androidx.compose.ui.unit.dp
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.bridge.SingUi
import com.amuseic.app.ui.components.ExpressiveConnectedButtonGroup
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.components.ExpressiveSwitch
import com.amuseic.app.ui.theme.AmuseicColors
import kotlin.math.roundToInt

internal fun LazyListScope.settingsGeneralSection(
    settings: SettingsUi,
    isAuthenticated: Boolean,
    userDisplayName: String,
    actions: SettingsSectionActions,
    onOpenCategory: (String) -> Unit,
    onOpenAccountClick: () -> Unit,
    onStorefrontChange: (String) -> Unit,
    onAppLanguageChange: (String) -> Unit,
    onStartupRouteChange: (String) -> Unit,
    onUseListeningHistoryChange: (Boolean) -> Unit,
    onNotifyArtistsAndShowsChange: (Boolean) -> Unit,
    onNotifyFriendsChange: (Boolean) -> Unit,
) {
    item {
        SettingsPageHeader(title = "General")
    }
    item {
        SettingsSectionTitle("Account & Region")
        val rows = buildList<@Composable () -> Unit> {
            add {
                SettingsActionRowContent(
                    title = "Apple Account & DRM",
                    subtitle = if (isAuthenticated) {
                        userDisplayName.ifBlank { "Signed in" }
                    } else {
                        "Not signed in"
                    },
                    trailingText = "Manage",
                    onClick = onOpenAccountClick,
                )
            }
            if (isAuthenticated) {
                add {
                    SettingsActionRowContent(
                        title = "Manage Subscription",
                        subtitle = "Apple Music plan and billing",
                        onClick = { actions.openExternalUrl("https://apps.apple.com/account/subscriptions") },
                    )
                }
                add {
                    SettingsActionRowContent(
                        title = "Manage Apple Account",
                        subtitle = "account.apple.com",
                        onClick = { actions.openExternalUrl("https://account.apple.com") },
                    )
                }
            }
            add {
                SettingsValueRowContent(
                    title = "Storefront & Region",
                    value = storefrontLabel(settings.storefront),
                    onClick = {
                        actions.openPicker(
                            title = "Storefront & Region",
                            options = Storefronts,
                            selected = settings.storefront.lowercase(),
                            onSelect = onStorefrontChange,
                        )
                    },
                )
            }
            add {
                SettingsValueRowContent(
                    title = "App Language",
                    value = lookupLabel(AppLanguages, settings.appLanguage, "System Default"),
                    onClick = {
                        actions.openPicker(
                            title = "App Language",
                            options = AppLanguages,
                            selected = settings.appLanguage,
                            onSelect = onAppLanguageChange,
                        )
                    },
                )
            }
        }
        SettingsSegmentedGroup(rows)
    }
    item {
        SettingsSectionTitle("Startup")
        SettingsSegmentedGroup(
            listOf {
                SettingsValueRowContent(
                    title = "Start Tab",
                    value = lookupLabel(StartupRoutes, settings.startupRoute, "Home"),
                    onClick = {
                        actions.openPicker(
                            title = "Start Tab",
                            options = StartupRoutes,
                            selected = settings.startupRoute,
                            onSelect = onStartupRouteChange,
                        )
                    },
                )
            },
        )
    }
    item {
        SettingsSectionTitle("Library & History")
        SettingsSegmentedGroup(
            listOf {
                SettingsSwitchRowContent(
                    title = "Use Listening History",
                    subtitle = "Influence recommendations and Recently Played",
                    checked = settings.useListeningHistory,
                    onCheckedChange = onUseListeningHistoryChange,
                )
            },
        )
    }
    if (isAuthenticated) {
        item {
            SettingsSectionTitle("Notifications")
            SettingsSegmentedGroup(
                listOf(
                    {
                        SettingsSwitchRowContent(
                            title = "Artists & Shows",
                            subtitle = "New music and releases from artists you follow",
                            checked = settings.notifyArtistsAndShows,
                            onCheckedChange = onNotifyArtistsAndShowsChange,
                        )
                    },
                    {
                        SettingsSwitchRowContent(
                            title = "Friends",
                            subtitle = "Friend requests and shared activity",
                            checked = settings.notifyFriends,
                            onCheckedChange = onNotifyFriendsChange,
                        )
                    },
                ),
            )
        }
    }
    item {
        SettingsSectionTitle("More")
        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsNavRowContent(
                        title = "Library Sections",
                        subtitle = "Choose which sections appear in Library and their order",
                        onClick = { onOpenCategory("general/library-sections") },
                    )
                },
                {
                    SettingsNavRowContent(
                        title = "Content Restrictions",
                        subtitle = if (settings.restrictionsPinHash.isNotEmpty()) "Passcode lock enabled" else "Explicit content and ratings",
                        onClick = { onOpenCategory("general/restrictions") },
                    )
                },
                {
                    SettingsNavRowContent(
                        title = "Casting & TV",
                        subtitle = if (settings.castTvVisuals) "TV Visuals · ${settings.castTvPreset}" else "Audio-only casting",
                        onClick = { onOpenCategory("general/casting") },
                    )
                },
            ),
        )
    }
}

internal fun LazyListScope.settingsLibrarySectionsSection(
    settings: SettingsUi,
    colors: AmuseicColors,
    onLibrarySectionsChange: (visible: List<String>?, order: List<String>?) -> Unit,
) {
    item {
        SettingsPageHeader(
            title = "Library Sections",
            subtitle = "Toggle visibility and reorder sections in your Library.",
        )
    }
    item {
        val orderedKeys = remember(settings.librarySectionOrder) {
            val valid = LibrarySectionItems.map { it.first }
            val existing = settings.librarySectionOrder.filter { it in valid }
            existing + valid.filter { it !in existing }
        }
        val visibleSet = remember(settings.libraryVisibleSections) {
            settings.libraryVisibleSections.ifEmpty {
                listOf("recently_added", "artists", "albums", "songs", "downloaded", "music_videos", "made_for_you")
            }.toSet()
        }
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            orderedKeys.forEachIndexed { idx, key ->
                val label = lookupLabel(LibrarySectionItems, key)
                val checked = key in visibleSet
                ExpressiveSegmentedCard(index = idx, count = orderedKeys.size) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            enabled = idx > 0,
                            onClick = {
                                val updated = orderedKeys.toMutableList()
                                val item = updated.removeAt(idx)
                                updated.add(idx - 1, item)
                                onLibrarySectionsChange(null, updated)
                            },
                        ) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                        }
                        IconButton(
                            enabled = idx < orderedKeys.lastIndex,
                            onClick = {
                                val updated = orderedKeys.toMutableList()
                                val item = updated.removeAt(idx)
                                updated.add(idx + 1, item)
                                onLibrarySectionsChange(null, updated)
                            },
                        ) {
                            Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                        }
                        ExpressiveSwitch(
                            checked = checked,
                            onCheckedChange = { on ->
                                val next = if (on) visibleSet + key else visibleSet - key
                                onLibrarySectionsChange(orderedKeys.filter { it in next }, null)
                            },
                        )
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.settingsRestrictionsSection(
    settings: SettingsUi,
    restrictionsUnlocked: Boolean,
    restrictionsPinError: String,
    actions: SettingsSectionActions,
    onAllowExplicitContentChange: (Boolean) -> Unit,
    onRestrictMusicVideosChange: (Boolean) -> Unit,
    onMoviesRatingChange: (String) -> Unit,
    onTvRatingChange: (String) -> Unit,
    onSetRestrictionsPin: (String) -> Unit,
    onVerifyRestrictionsPin: (String) -> Unit,
    onLockRestrictions: () -> Unit,
) {
    item {
        SettingsPageHeader(
            title = "Content Restrictions",
            subtitle = "Restrict explicit tracks, music videos, and mature ratings.",
        )
    }
    item {
        var showPinDialog by remember { mutableStateOf(false) }
        var pinDialogMode by remember { mutableStateOf("verify") }
        val hasPin = settings.restrictionsPinHash.isNotEmpty()
        val canEdit = !hasPin || restrictionsUnlocked

        SettingsSectionTitle("Passcode Lock")
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsActionRowContent(
                        title = when {
                            !hasPin -> "Set Passcode"
                            restrictionsUnlocked -> "Lock Restrictions"
                            else -> "Unlock Restrictions"
                        },
                        subtitle = when {
                            !hasPin -> "Protect content restrictions with a PIN"
                            restrictionsUnlocked -> "Restrictions are currently unlocked"
                            else -> "Enter passcode to change restrictions"
                        },
                        trailingText = when {
                            !hasPin -> "Set"
                            restrictionsUnlocked -> "Lock"
                            else -> "Unlock"
                        },
                        onClick = {
                            when {
                                !hasPin -> {
                                    pinDialogMode = "set"
                                    showPinDialog = true
                                }
                                restrictionsUnlocked -> onLockRestrictions()
                                else -> {
                                    pinDialogMode = "verify"
                                    showPinDialog = true
                                }
                            }
                        },
                    )
                }
                if (hasPin && restrictionsUnlocked) {
                    add {
                        SettingsActionRowContent(
                            title = "Change Passcode",
                            onClick = {
                                pinDialogMode = "set"
                                showPinDialog = true
                            },
                        )
                    }
                    add {
                        SettingsActionRowContent(
                            title = "Remove Passcode",
                            destructive = true,
                            onClick = { onSetRestrictionsPin("") },
                        )
                    }
                }
            },
        )

        Spacer(modifier = Modifier.height(16.dp))
        SettingsSectionTitle("Allowed Content")
        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsSwitchRowContent(
                        title = "Allow Explicit Content",
                        checked = settings.allowExplicitContent,
                        enabled = canEdit,
                        onCheckedChange = onAllowExplicitContentChange,
                    )
                },
                {
                    SettingsSwitchRowContent(
                        title = "Restrict Music Videos",
                        checked = settings.restrictMusicVideos,
                        enabled = canEdit,
                        onCheckedChange = onRestrictMusicVideosChange,
                    )
                },
                {
                    SettingsValueRowContent(
                        title = "Movies Rating",
                        value = lookupLabel(MoviesRatings, settings.restrictionsMoviesRating, "Allow All"),
                        enabled = canEdit,
                        onClick = {
                            actions.openPicker(
                                title = "Movies Rating",
                                options = MoviesRatings,
                                selected = settings.restrictionsMoviesRating,
                                onSelect = onMoviesRatingChange,
                            )
                        },
                    )
                },
                {
                    SettingsValueRowContent(
                        title = "TV Rating",
                        value = lookupLabel(TvRatings, settings.restrictionsTvRating, "Allow All"),
                        enabled = canEdit,
                        onClick = {
                            actions.openPicker(
                                title = "TV Rating",
                                options = TvRatings,
                                selected = settings.restrictionsTvRating,
                                onSelect = onTvRatingChange,
                            )
                        },
                    )
                },
            ),
        )

        if (showPinDialog) {
            RestrictionsPinDialog(
                title = if (pinDialogMode == "set") "Set Restrictions Passcode" else "Enter Restrictions Passcode",
                error = restrictionsPinError,
                onDismiss = { showPinDialog = false },
                onSubmit = { pin ->
                    if (pinDialogMode == "set") {
                        onSetRestrictionsPin(pin)
                    } else {
                        onVerifyRestrictionsPin(pin)
                    }
                    showPinDialog = false
                },
            )
        }
    }
}

internal fun LazyListScope.settingsCastingSection(
    settings: SettingsUi,
    actions: SettingsSectionActions,
    onCastTvVisualsChange: (Boolean) -> Unit,
    onCastTvPresetChange: (String) -> Unit,
    onCastTvBitrateChange: (Int) -> Unit,
    onCastLocalScreenChange: (Boolean) -> Unit,
) {
    item {
        SettingsPageHeader(
            title = "Casting & TV",
            subtitle = "Configure Chromecast TV visuals and local screen casting.",
        )
    }
    item {
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsSwitchRowContent(
                        title = "Cast TV Visuals",
                        subtitle = "Render animated artwork and lyrics on cast devices",
                        checked = settings.castTvVisuals,
                        onCheckedChange = onCastTvVisualsChange,
                    )
                }
                if (settings.castTvVisuals) {
                    add {
                        SettingsValueRowContent(
                            title = "Cast TV Quality",
                            value = lookupLabel(CastTvPresets, settings.castTvPreset, "1080p · 60 fps"),
                            onClick = {
                                actions.openPicker(
                                    title = "Cast TV Quality",
                                    options = CastTvPresets,
                                    selected = settings.castTvPreset,
                                    onSelect = onCastTvPresetChange,
                                )
                            },
                        )
                    }
                    add {
                        var bitrateDraft by remember(settings.castTvBitrateKbps) {
                            mutableStateOf(settings.castTvBitrateKbps.coerceIn(2500, 16000).toFloat())
                        }
                        SettingsSliderRowContent(
                            title = "Cast TV Bitrate",
                            valueLabel = String.format("%.1f Mbps", bitrateDraft / 1000f),
                            value = bitrateDraft,
                            valueRange = 2500f..16000f,
                            steps = 26,
                            onValueChange = { bitrateDraft = (it / 500f).roundToInt() * 500f },
                            onValueChangeFinished = {
                                onCastTvBitrateChange(bitrateDraft.roundToInt().coerceIn(2500, 16000))
                            },
                        )
                    }
                }
                add {
                    SettingsSwitchRowContent(
                        title = "Cast Local Screen",
                        subtitle = "Allow mirroring local player visuals to external displays",
                        checked = settings.castLocalScreen,
                        onCheckedChange = onCastLocalScreenChange,
                    )
                }
            },
        )
    }
}

internal fun LazyListScope.settingsAudioSection(
    settings: SettingsUi,
    sing: SingUi,
    colors: AmuseicColors,
    actions: SettingsSectionActions,
    onOpenCategory: (String) -> Unit,
    onAudioQualityChange: (String) -> Unit,
    onDolbyPassthroughChange: (Boolean) -> Unit,
    onDownloadQualityChange: (String) -> Unit,
    onDownloadDolbyAtmosChange: (Boolean) -> Unit,
    onSoundCheckChange: (Boolean) -> Unit,
    onGaplessPlaybackChange: (Boolean) -> Unit,
    onCrossfadeModeChange: (String) -> Unit,
    onCrossfadeDurationChange: (Int) -> Unit,
) {
    val losslessEnabled = settings.audioQuality == "lossless" || settings.audioQuality == "hires_lossless"
    val atmosEnabled = settings.audioQuality == "atmos"
    item {
        SettingsPageHeader(title = "Audio")
    }
    item {
        SettingsSectionTitle("Audio Quality")
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsSwitchRowContent(
                        title = "Enable Lossless",
                        subtitle = "Stream Apple Lossless Audio Codec (ALAC)",
                        checked = losslessEnabled,
                        onCheckedChange = { enabled ->
                            onAudioQualityChange(if (enabled) "lossless" else "aac")
                        },
                    )
                }
                if (losslessEnabled) {
                    add {
                        SettingsValueRowContent(
                            title = "Streaming Quality",
                            value = lookupLabel(StreamingLosslessQualities, settings.audioQuality, "Lossless (up to 24-bit/48 kHz)"),
                            onClick = {
                                actions.openPicker(
                                    title = "Streaming Quality",
                                    options = StreamingLosslessQualities,
                                    selected = settings.audioQuality,
                                    onSelect = onAudioQualityChange,
                                )
                            },
                        )
                    }
                }
            },
        )
    }
    item {
        SettingsSectionTitle("Spatial Audio")
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsSwitchRowContent(
                        title = "Dolby Atmos",
                        subtitle = "Play tracks in Dolby Atmos when available",
                        checked = atmosEnabled,
                        onCheckedChange = { enabled ->
                            onAudioQualityChange(if (enabled) "atmos" else "aac")
                        },
                    )
                }
                if (atmosEnabled) {
                    add {
                        SettingsSwitchRowContent(
                            title = "Dolby Passthrough",
                            subtitle = "Pass bitstream directly to compatible HDMI/AVR devices",
                            checked = settings.dolbyPassthrough,
                            onCheckedChange = onDolbyPassthroughChange,
                        )
                    }
                }
            },
        )
    }
    item {
        SettingsSectionTitle("Downloads")
        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsValueRowContent(
                        title = "Download Quality",
                        value = lookupLabel(DownloadQualities, settings.downloadAudioQuality, "Standard (AAC)"),
                        onClick = {
                            actions.openPicker(
                                title = "Download Quality",
                                options = DownloadQualities,
                                selected = settings.downloadAudioQuality,
                                onSelect = onDownloadQualityChange,
                            )
                        },
                    )
                },
                {
                    SettingsSwitchRowContent(
                        title = "Download Dolby Atmos",
                        subtitle = "Download Dolby Atmos versions when available",
                        checked = settings.downloadDolbyAtmos,
                        onCheckedChange = onDownloadDolbyAtmosChange,
                    )
                },
            ),
        )
    }
    item {
        SettingsSectionTitle("Transitions")
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsSwitchRowContent(
                        title = "Sound Check",
                        subtitle = "Normalize playback volume across tracks",
                        checked = settings.soundCheck,
                        onCheckedChange = onSoundCheckChange,
                    )
                }
                add {
                    SettingsSwitchRowContent(
                        title = "Gapless Playback",
                        subtitle = "Eliminate silence between consecutive album tracks",
                        checked = settings.gaplessPlayback,
                        onCheckedChange = onGaplessPlaybackChange,
                    )
                }
                add {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Crossfade",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                        )
                        ExpressiveConnectedButtonGroup(
                            options = listOf("off" to "Off", "automatic" to "Automatic", "manual" to "Manual"),
                            selected = settings.crossfadeMode,
                            onSelect = onCrossfadeModeChange,
                        )
                    }
                }
                if (settings.crossfadeMode == "manual") {
                    add {
                        var durDraft by remember(settings.crossfadeDurationSec) {
                            mutableStateOf(settings.crossfadeDurationSec.coerceIn(1, 12).toFloat())
                        }
                        SettingsSliderRowContent(
                            title = "Crossfade Duration",
                            valueLabel = "${durDraft.roundToInt()} s",
                            value = durDraft,
                            valueRange = 1f..12f,
                            steps = 10,
                            onValueChange = { durDraft = it },
                            onValueChangeFinished = {
                                onCrossfadeDurationChange(durDraft.roundToInt().coerceIn(1, 12))
                            },
                        )
                    }
                }
            },
        )
    }
    item {
        SettingsSectionTitle("Apple Music Sing")
        SettingsSegmentedGroup(
            listOf {
                SettingsNavRowContent(
                    title = "Apple Music Sing",
                    subtitle = when {
                        sing.downloading -> "Downloading vocal model (${(sing.downloadProgress * 100).roundToInt()}%)…"
                        sing.available -> "Ready · ${if (settings.singModel == "uvr") "Fast" else "Studio"}"
                        else -> "Real-time vocal isolation"
                    },
                    onClick = { onOpenCategory("audio/sing") },
                )
            },
        )
    }
}

internal fun LazyListScope.settingsAudioSingSection(
    settings: SettingsUi,
    sing: SingUi,
    colors: AmuseicColors,
    actions: SettingsSectionActions,
    onEnableSing: () -> Unit,
    onDisableSing: (Boolean) -> Unit,
    onSingModelChange: (String) -> Unit,
    onSingBackendChange: (String) -> Unit,
) {
    item {
        SettingsPageHeader(
            title = "Apple Music Sing",
            subtitle = "Real-time on-device vocal separation for Sing mode.",
        )
    }
    item {
        var showTechnical by remember { mutableStateOf(false) }
        SettingsSegmentedGroup(
            buildList {
                add {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Enable Sing Mode",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = colors.systemPrimary,
                                )
                                Text(
                                    text = when {
                                        sing.downloading -> "Downloading vocal separation model… ${(sing.downloadProgress * 100).roundToInt()}%"
                                        sing.available -> "Model cached and ready"
                                        sing.status.isNotBlank() -> sing.status
                                        else -> "Download vocal separation model to enable Sing"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (sing.status.isNotBlank()) MaterialTheme.colorScheme.error else colors.systemSecondary,
                                )
                            }
                            ExpressiveSwitch(
                                checked = sing.available || sing.downloading,
                                onCheckedChange = { enable ->
                                    if (enable) onEnableSing() else onDisableSing(false)
                                },
                            )
                        }
                        if (sing.downloading) {
                            @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                            LinearWavyProgressIndicator(
                                progress = { sing.downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                add {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Sing Style",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                        )
                        ExpressiveConnectedButtonGroup(
                            options = listOf("htdemucs" to "Studio", "uvr" to "Fast"),
                            selected = if (settings.singModel == "uvr") "uvr" else "htdemucs",
                            onSelect = onSingModelChange,
                        )
                    }
                }
                add {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsActionRowContent(
                            title = "Technical Options",
                            trailingText = if (showTechnical) "Hide" else "Show",
                            onClick = { showTechnical = !showTechnical },
                        )
                        AnimatedVisibility(visible = showTechnical) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "Compute Backend",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.systemSecondary,
                                )
                                ExpressiveConnectedButtonGroup(
                                    options = listOf("onnx_gpu" to "GPU", "onnx_cpu" to "CPU"),
                                    selected = if (settings.singBackend == "onnx_cpu") "onnx_cpu" else "onnx_gpu",
                                    onSelect = onSingBackendChange,
                                )
                                if (sing.available) {
                                    OutlinedButton(
                                        onClick = {
                                            actions.openConfirm(
                                                title = "Remove Cached Sing Model?",
                                                body = "This deletes the downloaded vocal separation model from device storage.",
                                                button = "Remove",
                                            ) { onDisableSing(true) }
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error,
                                        ),
                                    ) {
                                        Text("Remove Cached Model")
                                    }
                                }
                            }
                        }
                    }
                }
            },
        )
    }
}
