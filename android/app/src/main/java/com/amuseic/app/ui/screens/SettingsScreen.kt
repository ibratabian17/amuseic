package com.amuseic.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.amuseic.app.R
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.components.ExpressiveConnectedButtonGroup
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.theme.AmuseicAccentPreset
import com.amuseic.app.ui.theme.LocalAmuseicColors
import kotlin.math.roundToInt

private enum class SettingsCategory {
    Playback,
    Lyrics,
    General,
    Appearance,
    Integrations,
    Storage,
}

private val Storefronts = listOf(
    "us" to "United States",
    "id" to "Indonesia",
    "gb" to "United Kingdom",
    "jp" to "Japan",
    "kr" to "South Korea",
    "au" to "Australia",
    "ca" to "Canada",
    "de" to "Germany",
    "fr" to "France",
    "es" to "Spain",
    "it" to "Italy",
    "nl" to "Netherlands",
    "se" to "Sweden",
    "br" to "Brazil",
    "mx" to "Mexico",
    "in" to "India",
    "sg" to "Singapore",
    "my" to "Malaysia",
    "ph" to "Philippines",
    "th" to "Thailand",
    "tw" to "Taiwan",
    "hk" to "Hong Kong",
    "nz" to "New Zealand",
)

private val LyricsProviders = listOf(
    "auto" to "Auto",
    "apple" to "Apple Music",
    "kpoe" to "KPoe",
    "lrcred" to "LRCRed",
    "unison" to "Unison",
    "lrclib" to "LRCLIB",
)

private val LyricsCacheStrategies = listOf(
    "aggressive" to "Aggressive",
    "moderate" to "Moderate",
    "none" to "Off",
)

private fun storefrontLabel(code: String): String {
    val name = Storefronts.firstOrNull { it.first.equals(code, ignoreCase = true) }?.second
    return if (name != null) "$name (${code.uppercase()})" else code.uppercase()
}

private fun audioQualityLabel(quality: String): String = when (quality) {
    "hires_lossless" -> "Hi-Res Lossless"
    "lossless" -> "Lossless"
    "atmos" -> "Dolby Atmos"
    else -> "High Quality (AAC)"
}

private fun downloadQualityLabel(quality: String): String = when (quality) {
    "alac_hires" -> "Hi-Res Lossless"
    "alac_lossless" -> "Lossless"
    else -> "AAC"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: SettingsUi,
    syncStage: String,
    category: String? = null,
    onOpenCategory: (String) -> Unit = {},
    integrationLastfmStatus: String = "Disconnected",
    integrationListenbrainzStatus: String = "Disconnected",
    lastfmPendingToken: String = "",
    lastfmAuthUrl: String = "",
    onUpdateSettings: (
        audioQuality: String?,
        soundCheck: Boolean?,
        gaplessPlayback: Boolean?,
        crossfadeMode: String?,
        crossfadeDurationSec: Int?,
        lyricsExternalEnabled: Boolean?,
        lyricsOfflineRomanization: Boolean?,
    ) -> Unit,
    onLyricsPreferExternalChange: (Boolean) -> Unit = {},
    onLyricsPreferredProviderChange: (String) -> Unit = {},
    onLyricsCacheStrategyChange: (String) -> Unit = {},
    onRestrictMusicVideosChange: (Boolean) -> Unit = {},
    onSyncLibraryClick: () -> Unit,
    onClearLyricsCacheClick: () -> Unit,
    onClearArtworkCacheClick: () -> Unit,
    onClearSongCacheClick: () -> Unit = {},
    onClearAllDownloadsClick: () -> Unit = {},
    onColorModeChange: (String) -> Unit,
    onAccentPresetChange: (String) -> Unit = {},
    onIncreasedContrastChange: (Boolean) -> Unit = {},
    onAmbientPageTintChange: (Boolean) -> Unit = {},
    onReducedMotionChange: (Boolean) -> Unit = {},
    onDynamicColorChange: (Boolean) -> Unit,
    onAnimatedArtChange: (Boolean) -> Unit = {},
    onUseListeningHistoryChange: (Boolean) -> Unit = {},
    onLyricsBlurInactiveChange: (Boolean) -> Unit = {},
    onLyricsFontSizeChange: (Int) -> Unit = {},
    onListenBrainzEnabledChange: (Boolean) -> Unit = {},
    onValidateListenBrainzToken: (String) -> Unit = {},
    onDisconnectListenBrainz: () -> Unit = {},
    onListenBrainzScrobblePercentChange: (Int) -> Unit = {},
    onLastfmEnabledChange: (Boolean) -> Unit = {},
    onStartLastfmAuth: (apiKey: String, apiSecret: String) -> Unit = { _, _ -> },
    onCompleteLastfmAuth: (apiKey: String, apiSecret: String, token: String) -> Unit = { _, _, _ -> },
    onDisconnectLastfm: () -> Unit = {},
    onLastfmScrobblePercentChange: (Int) -> Unit = {},
    onSongCacheEnabledChange: (Boolean) -> Unit = {},
    onOpenEqualizerClick: () -> Unit,
    onDownloadQualityChange: (String) -> Unit,
    onDownloadDolbyAtmosChange: (Boolean) -> Unit,
    onStorefrontChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalAmuseicColors.current
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val selectedCategory = when (category?.lowercase()) {
        "playback" -> SettingsCategory.Playback
        "lyrics" -> SettingsCategory.Lyrics
        "general" -> SettingsCategory.General
        "appearance" -> SettingsCategory.Appearance
        "integrations" -> SettingsCategory.Integrations
        "storage" -> SettingsCategory.Storage
        else -> null
    }
    var showStorefrontPicker by remember { mutableStateOf(false) }
    var showLyricsProviderPicker by remember { mutableStateOf(false) }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background),
        contentPadding = PaddingValues(top = statusBarTop + 72.dp, bottom = 164.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        if (selectedCategory == null) {
            item(key = "settings_root_title") {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            item(key = "group_playback") {
                val lyricsSubtitle = if (settings.lyricsExternalEnabled) {
                    val prov = LyricsProviders.firstOrNull {
                        it.first.equals(settings.lyricsPreferredProvider, ignoreCase = true)
                    }?.second ?: settings.lyricsPreferredProvider
                    "External · $prov"
                } else {
                    "Apple Music"
                }
                SettingsSegmentedSection(title = "Playback") {
                    ExpressiveSegmentedCard(index = 0, count = 3, onClick = { onOpenCategory("playback") }) {
                        SettingsActionRowContent(
                            iconRes = R.drawable.ic_player_play,
                            title = amuseicString(R.string.amuseic_settings_audio_sectiontitle),
                            subtitle = audioQualityLabel(settings.audioQuality),
                        )
                    }
                    ExpressiveSegmentedCard(index = 1, count = 3, onClick = onOpenEqualizerClick) {
                        SettingsActionRowContent(
                            iconRes = R.drawable.ic_player_waveform,
                            title = amuseicString(R.string.amuseic_settings_nav_equalizer),
                            subtitle = if (settings.eqEnabled) {
                                "On · ${settings.eqPreset}"
                            } else {
                                amuseicString(R.string.ase_web_ipod_settings_value_off)
                            },
                        )
                    }
                    ExpressiveSegmentedCard(index = 2, count = 3, onClick = { onOpenCategory("lyrics") }) {
                        SettingsActionRowContent(
                            iconRes = R.drawable.ic_player_lyrics,
                            title = amuseicString(R.string.ase_web_music_mediacomponents_lyrics_header),
                            subtitle = lyricsSubtitle,
                        )
                    }
                }
            }

            item(key = "group_general") {
                val themeLabel = when (settings.colorMode) {
                    "light" -> "Light"
                    "dark" -> "Dark"
                    else -> "Auto"
                }
                val accentLabel = if (settings.dynamicColor) {
                    "Dynamic"
                } else {
                    AmuseicAccentPreset.fromKey(settings.accentPreset).label
                }
                val connectedIntegrations = buildList {
                    if (settings.lastfmUsername.isNotBlank() && settings.lastfmEnabled) add("Last.fm")
                    if (settings.listenbrainzUsername.isNotBlank() && settings.listenbrainzEnabled) add("ListenBrainz")
                }
                val integrationsSubtitle = if (connectedIntegrations.isEmpty()) {
                    "Not connected"
                } else {
                    connectedIntegrations.joinToString(" · ")
                }

                SettingsSegmentedSection(title = "General") {
                    ExpressiveSegmentedCard(index = 0, count = 3, onClick = { onOpenCategory("general") }) {
                        SettingsActionRowContent(
                            iconRes = R.drawable.ic_actions_info,
                            title = "General",
                            subtitle = storefrontLabel(settings.storefront),
                        )
                    }
                    ExpressiveSegmentedCard(index = 1, count = 3, onClick = { onOpenCategory("appearance") }) {
                        SettingsActionRowContent(
                            iconRes = R.drawable.ic_actions_sparkles,
                            title = amuseicString(R.string.amuseic_settings_nav_appearance),
                            subtitle = "$themeLabel · $accentLabel",
                        )
                    }
                    ExpressiveSegmentedCard(index = 2, count = 3, onClick = { onOpenCategory("integrations") }) {
                        SettingsActionRowContent(
                            iconRes = R.drawable.ic_actions_share,
                            title = "Integrations",
                            subtitle = integrationsSubtitle,
                        )
                    }
                }
            }

            item(key = "group_advanced") {
                val storageSubtitle = buildString {
                    append(downloadQualityLabel(settings.downloadAudioQuality))
                    append(" · ")
                    append(if (settings.songCacheEnabled) "Cache On" else "Cache Off")
                }
                SettingsSegmentedSection(title = "Advanced") {
                    ExpressiveSegmentedCard(index = 0, count = 1, onClick = { onOpenCategory("storage") }) {
                        SettingsActionRowContent(
                            iconRes = R.drawable.ic_library_downloads,
                            title = "Downloads & Storage",
                            subtitle = storageSubtitle,
                        )
                    }
                }
            }
        } else {
            val activeCategory = selectedCategory

            item(key = "subpage_header") {
                val categoryTitle = when (activeCategory) {
                    SettingsCategory.Playback -> amuseicString(R.string.amuseic_settings_audio_sectiontitle)
                    SettingsCategory.Lyrics -> amuseicString(R.string.ase_web_music_mediacomponents_lyrics_header)
                    SettingsCategory.General -> "General"
                    SettingsCategory.Appearance -> amuseicString(R.string.amuseic_settings_nav_appearance)
                    SettingsCategory.Integrations -> "Integrations"
                    SettingsCategory.Storage -> "Downloads & Storage"
                }
                Text(
                    text = categoryTitle,
                    style = MaterialTheme.typography.headlineLarge,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            when (activeCategory) {
                SettingsCategory.Playback -> {
                    val isLossless = settings.audioQuality == "lossless" || settings.audioQuality == "hires_lossless"
                    val isAtmos = settings.audioQuality == "atmos"

                    item(key = "playback_quality") {
                        val rowCount = if (isLossless) 5 else 3
                        SettingsSegmentedSection(title = "Audio Quality") {
                            ExpressiveSegmentedCard(
                                index = 0,
                                count = rowCount,
                                onClick = {
                                    val next = if (!isLossless) "lossless" else "aac"
                                    onUpdateSettings(next, null, null, null, null, null, null)
                                },
                            ) {
                                SettingsSwitchRowContent(
                                    title = amuseicString(R.string.amuseic_settings_audio_enablelossless),
                                    subtitle = amuseicString(R.string.amuseic_settings_audio_enablelosslessdesc),
                                    checked = isLossless,
                                    onCheckedChange = { enabled ->
                                        val next = if (enabled) "lossless" else "aac"
                                        onUpdateSettings(next, null, null, null, null, null, null)
                                    },
                                )
                            }
                            if (isLossless) {
                                ExpressiveSegmentedCard(
                                    index = 1,
                                    count = rowCount,
                                    containerColor = if (settings.audioQuality == "lossless") {
                                        scheme.primaryContainer
                                    } else {
                                        scheme.surfaceContainer
                                    },
                                    onClick = {
                                        onUpdateSettings("lossless", null, null, null, null, null, null)
                                    },
                                ) {
                                    QualityRadioRowContent(
                                        iconRes = R.drawable.ic_badges_lossless,
                                        title = amuseicString(R.string.amuseic_settings_audio_qualitylossless),
                                        selected = settings.audioQuality == "lossless",
                                        onClick = {
                                            onUpdateSettings("lossless", null, null, null, null, null, null)
                                        },
                                    )
                                }
                                ExpressiveSegmentedCard(
                                    index = 2,
                                    count = rowCount,
                                    containerColor = if (settings.audioQuality == "hires_lossless") {
                                        scheme.primaryContainer
                                    } else {
                                        scheme.surfaceContainer
                                    },
                                    onClick = {
                                        onUpdateSettings("hires_lossless", null, null, null, null, null, null)
                                    },
                                ) {
                                    QualityRadioRowContent(
                                        iconRes = R.drawable.ic_badges_lossless,
                                        title = amuseicString(R.string.amuseic_settings_audio_qualityhires),
                                        selected = settings.audioQuality == "hires_lossless",
                                        onClick = {
                                            onUpdateSettings("hires_lossless", null, null, null, null, null, null)
                                        },
                                    )
                                }
                            }
                            val atmosIdx = if (isLossless) 3 else 1
                            ExpressiveSegmentedCard(
                                index = atmosIdx,
                                count = rowCount,
                                onClick = {
                                    val next = if (!isAtmos) "atmos" else "aac"
                                    onUpdateSettings(next, null, null, null, null, null, null)
                                },
                            ) {
                                SettingsSwitchRowContent(
                                    iconRes = R.drawable.ic_badges_dolby_atmos,
                                    title = amuseicString(R.string.amuseic_settings_audio_dolbyatmos),
                                    subtitle = amuseicString(R.string.amuseic_settings_audio_dolbyatmosdesc),
                                    checked = isAtmos,
                                    onCheckedChange = { enabled ->
                                        val next = if (enabled) "atmos" else "aac"
                                        onUpdateSettings(next, null, null, null, null, null, null)
                                    },
                                )
                            }
                            ExpressiveSegmentedCard(
                                index = rowCount - 1,
                                count = rowCount,
                                onClick = {
                                    onUpdateSettings(null, !settings.soundCheck, null, null, null, null, null)
                                },
                            ) {
                                SettingsSwitchRowContent(
                                    title = amuseicString(R.string.amuseic_settings_audio_soundcheck),
                                    subtitle = amuseicString(R.string.amuseic_settings_audio_soundcheckdesc),
                                    checked = settings.soundCheck,
                                    onCheckedChange = { v ->
                                        onUpdateSettings(null, v, null, null, null, null, null)
                                    },
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        val footnote = when {
                            isAtmos -> amuseicString(R.string.amuseic_settings_audio_footnoteatmos)
                            isLossless -> amuseicString(R.string.amuseic_settings_audio_footnotelossless)
                            else -> amuseicString(R.string.amuseic_settings_audio_footnoteaac)
                        }
                        Text(
                            text = footnote,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }

                    item(key = "playback_transitions") {
                        SettingsSegmentedSection(title = amuseicString(R.string.amuseic_settings_audio_transitionssection)) {
                            ExpressiveSegmentedCard(
                                index = 0,
                                count = 2,
                                onClick = {
                                    onUpdateSettings(null, null, !settings.gaplessPlayback, null, null, null, null)
                                },
                            ) {
                                SettingsSwitchRowContent(
                                    title = amuseicString(R.string.amuseic_settings_audio_gapless),
                                    subtitle = amuseicString(R.string.amuseic_settings_audio_gaplessdesc),
                                    checked = settings.gaplessPlayback,
                                    onCheckedChange = { v ->
                                        onUpdateSettings(null, null, v, null, null, null, null)
                                    },
                                )
                            }
                            ExpressiveSegmentedCard(index = 1, count = 2) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = amuseicString(R.string.amuseic_settings_audio_crossfade),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                    )
                                    SettingsSegmentedControl(
                                        options = listOf(
                                            "off" to amuseicString(R.string.ase_web_ipod_settings_value_off),
                                            "automatic" to amuseicString(R.string.amuseic_settings_audio_crossfadeautomatic),
                                            "manual" to amuseicString(R.string.amuseic_settings_audio_crossfademanual),
                                        ),
                                        selectedKey = settings.crossfadeMode,
                                        onSelect = { mode -> onUpdateSettings(null, null, null, mode, null, null, null) },
                                    )
                                    val cfDesc = when (settings.crossfadeMode) {
                                        "off" -> amuseicString(R.string.amuseic_settings_audio_crossfadeoffdesc)
                                        "manual" -> amuseicString(R.string.amuseic_settings_audio_crossfademanualdesc)
                                        else -> amuseicString(R.string.amuseic_settings_audio_crossfadeautodesc)
                                    }
                                    Text(
                                        text = cfDesc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                    AnimatedVisibility(visible = settings.crossfadeMode == "manual") {
                                        Column {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                            ) {
                                                Text(
                                                    text = amuseicString(R.string.amuseic_settings_audio_crossfadeduration),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = scheme.onSurface,
                                                )
                                                Text(
                                                    text = "${settings.crossfadeDurationSec}s",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = scheme.primary,
                                                )
                                            }
                                            val cfSliderState = rememberSliderState(
                                                value = ((settings.crossfadeDurationSec - 1) / 11f).coerceIn(0f, 1f),
                                                steps = 10,
                                            )
                                            LaunchedEffect(settings.crossfadeDurationSec) {
                                                cfSliderState.value = ((settings.crossfadeDurationSec - 1) / 11f).coerceIn(0f, 1f)
                                            }
                                            Slider(
                                                state = cfSliderState,
                                                onValueChange = {
                                                    val sec = (1f + cfSliderState.value * 11f).roundToInt().coerceIn(1, 12)
                                                    onUpdateSettings(null, null, null, null, sec, null, null)
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsCategory.Lyrics -> {
                    item(key = "lyrics_sources") {
                        val rowCount = if (settings.lyricsExternalEnabled) 4 else 2
                        SettingsSegmentedSection(title = "Providers & Cache") {
                            ExpressiveSegmentedCard(
                                index = 0,
                                count = rowCount,
                                onClick = {
                                    onUpdateSettings(null, null, null, null, null, !settings.lyricsExternalEnabled, null)
                                },
                            ) {
                                SettingsSwitchRowContent(
                                    title = amuseicString(R.string.amuseic_settings_lyrics_externallyrics),
                                    subtitle = amuseicString(R.string.amuseic_settings_lyrics_externallyricsdesc),
                                    checked = settings.lyricsExternalEnabled,
                                    onCheckedChange = { v ->
                                        onUpdateSettings(null, null, null, null, null, v, null)
                                    },
                                )
                            }
                            if (settings.lyricsExternalEnabled) {
                                ExpressiveSegmentedCard(
                                    index = 1,
                                    count = rowCount,
                                    onClick = { onLyricsPreferExternalChange(!settings.lyricsPreferExternal) },
                                ) {
                                    SettingsSwitchRowContent(
                                        title = "Prefer External Lyrics",
                                        subtitle = "Try external synced providers before Apple Music lyrics",
                                        checked = settings.lyricsPreferExternal,
                                        onCheckedChange = onLyricsPreferExternalChange,
                                    )
                                }
                                val providerLabel = LyricsProviders.firstOrNull {
                                    it.first.equals(settings.lyricsPreferredProvider, ignoreCase = true)
                                }?.second ?: settings.lyricsPreferredProvider
                                ExpressiveSegmentedCard(
                                    index = 2,
                                    count = rowCount,
                                    onClick = { showLyricsProviderPicker = true },
                                ) {
                                    SettingsActionRowContent(
                                        iconRes = R.drawable.ic_player_lyrics,
                                        title = "Preferred Provider",
                                        subtitle = providerLabel,
                                    )
                                }
                            }
                            ExpressiveSegmentedCard(index = rowCount - 1, count = rowCount) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "Cache Strategy",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                    )
                                    SettingsSegmentedControl(
                                        options = LyricsCacheStrategies,
                                        selectedKey = settings.lyricsCacheStrategy.lowercase(),
                                        onSelect = onLyricsCacheStrategyChange,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "lyrics_display") {
                        SettingsSegmentedSection(title = "Display") {
                            ExpressiveSegmentedCard(
                                index = 0,
                                count = 3,
                                onClick = {
                                    onUpdateSettings(null, null, null, null, null, null, !settings.lyricsOfflineRomanization)
                                },
                            ) {
                                SettingsSwitchRowContent(
                                    title = amuseicString(R.string.amuseic_settings_lyrics_romanization),
                                    subtitle = "Generate offline romanization when provider has none",
                                    checked = settings.lyricsOfflineRomanization,
                                    onCheckedChange = { v ->
                                        onUpdateSettings(null, null, null, null, null, null, v)
                                    },
                                )
                            }
                            ExpressiveSegmentedCard(
                                index = 1,
                                count = 3,
                                onClick = { onLyricsBlurInactiveChange(!settings.lyricsBlurInactive) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Blur Inactive Lines",
                                    subtitle = "Soften non-active synced lyrics lines in player",
                                    checked = settings.lyricsBlurInactive,
                                    onCheckedChange = onLyricsBlurInactiveChange,
                                )
                            }
                            ExpressiveSegmentedCard(index = 2, count = 3) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "Font Size",
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onSurface,
                                        )
                                        Text(
                                            text = "${settings.lyricsFontSize} sp",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = scheme.primary,
                                        )
                                    }
                                    val fontSliderState = rememberSliderState(
                                        value = ((settings.lyricsFontSize - 18) / 18f).coerceIn(0f, 1f),
                                        steps = 17,
                                    )
                                    LaunchedEffect(settings.lyricsFontSize) {
                                        fontSliderState.value = ((settings.lyricsFontSize - 18) / 18f).coerceIn(0f, 1f)
                                    }
                                    Slider(
                                        state = fontSliderState,
                                        onValueChange = { v ->
                                            val sz = (18 + (v * 18f).roundToInt()).coerceIn(18, 36)
                                            if (sz != settings.lyricsFontSize) {
                                                onLyricsFontSizeChange(sz)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsCategory.General -> {
                    item(key = "general_region") {
                        SettingsSegmentedSection(title = "Region & Language") {
                            ExpressiveSegmentedCard(
                                index = 0,
                                count = 1,
                                onClick = { showStorefrontPicker = true },
                            ) {
                                SettingsActionRowContent(
                                    iconRes = R.drawable.ic_actions_info,
                                    title = "Country / Region",
                                    subtitle = storefrontLabel(settings.storefront),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "App language follows your Android system locale.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                    }

                    item(key = "general_privacy") {
                        SettingsSegmentedSection(title = "Privacy & Restrictions") {
                            ExpressiveSegmentedCard(
                                index = 0,
                                count = 2,
                                onClick = { onUseListeningHistoryChange(!settings.useListeningHistory) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Use Listening History",
                                    subtitle = "Influence Apple Music recommendations and Replay",
                                    checked = settings.useListeningHistory,
                                    onCheckedChange = onUseListeningHistoryChange,
                                )
                            }
                            ExpressiveSegmentedCard(
                                index = 1,
                                count = 2,
                                onClick = { onRestrictMusicVideosChange(!settings.restrictMusicVideos) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Restrict Music Videos",
                                    subtitle = "Block music videos from starting playback",
                                    checked = settings.restrictMusicVideos,
                                    onCheckedChange = onRestrictMusicVideosChange,
                                )
                            }
                        }
                    }
                }

                SettingsCategory.Appearance -> {
                    item(key = "appearance_theme") {
                        SettingsSegmentedSection(title = "Theme & Accent") {
                            ExpressiveSegmentedCard(index = 0, count = 3) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "Theme",
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                    )
                                    SettingsSegmentedControl(
                                        options = listOf(
                                            "auto" to "Auto",
                                            "light" to "Light",
                                            "dark" to "Dark",
                                        ),
                                        selectedKey = settings.colorMode,
                                        onSelect = onColorModeChange,
                                    )
                                }
                            }
                            ExpressiveSegmentedCard(index = 1, count = 3) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "Accent Color",
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = scheme.onSurface,
                                        )
                                        Text(
                                            text = AmuseicAccentPreset.fromKey(settings.accentPreset).label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = scheme.primary,
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AmuseicAccentPreset.entries.forEach { preset ->
                                            val selected = !settings.dynamicColor &&
                                                settings.accentPreset.equals(preset.key, ignoreCase = true)
                                            val swatchColor = preset.resolve(colors.isDark, colors.increasedContrast)
                                            Box(
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .clip(CircleShape)
                                                    .then(
                                                        if (selected) {
                                                            Modifier.border(2.5.dp, scheme.onSurface, CircleShape)
                                                        } else {
                                                            Modifier
                                                        },
                                                    )
                                                    .clickable {
                                                        if (settings.dynamicColor) onDynamicColorChange(false)
                                                        onAccentPresetChange(preset.key)
                                                    }
                                                    .padding(4.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .clip(CircleShape)
                                                        .background(swatchColor),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            ExpressiveSegmentedCard(
                                index = 2,
                                count = 3,
                                onClick = { onDynamicColorChange(!settings.dynamicColor) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Material You Dynamic Color",
                                    subtitle = "Use your Android wallpaper palette across the entire app",
                                    checked = settings.dynamicColor,
                                    onCheckedChange = onDynamicColorChange,
                                )
                            }
                        }
                    }

                    item(key = "appearance_effects") {
                        SettingsSegmentedSection(title = "Display & Motion") {
                            ExpressiveSegmentedCard(
                                index = 0,
                                count = 4,
                                onClick = { onAnimatedArtChange(!settings.animatedArt) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Animated Artwork",
                                    subtitle = "Show motion cover art on album, shelf, and player screens",
                                    checked = settings.animatedArt,
                                    onCheckedChange = onAnimatedArtChange,
                                )
                            }
                            ExpressiveSegmentedCard(
                                index = 1,
                                count = 4,
                                onClick = { onAmbientPageTintChange(!settings.ambientPageTint) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Ambient Page Tint",
                                    subtitle = "Tint album, playlist, and artist screens from artwork",
                                    checked = settings.ambientPageTint,
                                    onCheckedChange = onAmbientPageTintChange,
                                )
                            }
                            ExpressiveSegmentedCard(
                                index = 2,
                                count = 4,
                                onClick = { onIncreasedContrastChange(!settings.increasedContrast) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Increased Contrast",
                                    subtitle = "Stronger text and accent contrast",
                                    checked = settings.increasedContrast,
                                    onCheckedChange = onIncreasedContrastChange,
                                )
                            }
                            ExpressiveSegmentedCard(
                                index = 3,
                                count = 4,
                                onClick = { onReducedMotionChange(!settings.reducedMotion) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Reduced Motion",
                                    subtitle = "Minimize transitions and ambient motion effects",
                                    checked = settings.reducedMotion,
                                    onCheckedChange = onReducedMotionChange,
                                )
                            }
                        }
                    }
                }

                SettingsCategory.Integrations -> {
                    item(key = "integrations_scrobbling") {
                        var lbTokenDraft by remember(settings.listenbrainzToken) {
                            mutableStateOf(settings.listenbrainzToken)
                        }
                        var lfmApiKeyDraft by remember(settings.lastfmApiKey) {
                            mutableStateOf(settings.lastfmApiKey)
                        }
                        var lfmApiSecretDraft by remember(settings.lastfmApiSecret) {
                            mutableStateOf(settings.lastfmApiSecret)
                        }

                        SettingsSegmentedSection(title = "Scrobbling") {
                            ExpressiveSegmentedCard(index = 0, count = 2) {
                                Column {
                                    SettingsSwitchRowContent(
                                        title = "ListenBrainz",
                                        subtitle = if (settings.listenbrainzUsername.isNotBlank()) {
                                            "Connected as ${settings.listenbrainzUsername} · $integrationListenbrainzStatus"
                                        } else {
                                            integrationListenbrainzStatus
                                        },
                                        checked = settings.listenbrainzEnabled,
                                        onCheckedChange = onListenBrainzEnabledChange,
                                    )
                                    AnimatedVisibility(visible = settings.listenbrainzEnabled || settings.listenbrainzUsername.isNotBlank()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            OutlinedTextField(
                                                value = lbTokenDraft,
                                                onValueChange = { lbTokenDraft = it },
                                                label = { Text("ListenBrainz User Token") },
                                                singleLine = true,
                                                shape = RoundedCornerShape(16.dp),
                                                visualTransformation = PasswordVisualTransformation(),
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                            ) {
                                                if (settings.listenbrainzUsername.isNotBlank() || settings.listenbrainzToken.isNotBlank()) {
                                                    TextButton(onClick = onDisconnectListenBrainz) {
                                                        Text("Disconnect", color = colors.destructiveColor)
                                                    }
                                                }
                                                Button(
                                                    onClick = { onValidateListenBrainzToken(lbTokenDraft.trim()) },
                                                    shape = CircleShape,
                                                    colors = ButtonDefaults.buttonColors(
                                                        containerColor = scheme.primary,
                                                        contentColor = scheme.onPrimary,
                                                    ),
                                                ) {
                                                    Text("Validate & Connect", fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            ScrobblePercentSlider(
                                                label = "Scrobble At",
                                                percent = settings.listenbrainzScrobblePercent,
                                                onPercentChange = onListenBrainzScrobblePercentChange,
                                            )
                                        }
                                    }
                                }
                            }

                            ExpressiveSegmentedCard(index = 1, count = 2) {
                                Column {
                                    SettingsSwitchRowContent(
                                        title = "Last.fm",
                                        subtitle = if (settings.lastfmUsername.isNotBlank()) {
                                            "Connected as ${settings.lastfmUsername} · $integrationLastfmStatus"
                                        } else {
                                            integrationLastfmStatus
                                        },
                                        checked = settings.lastfmEnabled,
                                        onCheckedChange = onLastfmEnabledChange,
                                    )
                                    AnimatedVisibility(visible = settings.lastfmEnabled || settings.lastfmUsername.isNotBlank()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            if (settings.lastfmUsername.isBlank()) {
                                                OutlinedTextField(
                                                    value = lfmApiKeyDraft,
                                                    onValueChange = { lfmApiKeyDraft = it },
                                                    label = { Text("Last.fm API Key") },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(16.dp),
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                OutlinedTextField(
                                                    value = lfmApiSecretDraft,
                                                    onValueChange = { lfmApiSecretDraft = it },
                                                    label = { Text("Last.fm API Secret") },
                                                    singleLine = true,
                                                    shape = RoundedCornerShape(16.dp),
                                                    visualTransformation = PasswordVisualTransformation(),
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                                if (lastfmPendingToken.isNotBlank() && lastfmAuthUrl.isNotBlank()) {
                                                    Text(
                                                        text = "1. Tap Open Browser and approve AMuseic on Last.fm.\n2. Return here and tap Complete Auth.",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = scheme.onSurfaceVariant,
                                                    )
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                                    ) {
                                                        TextButton(
                                                            onClick = {
                                                                runCatching {
                                                                    context.startActivity(
                                                                        Intent(Intent.ACTION_VIEW, Uri.parse(lastfmAuthUrl)),
                                                                    )
                                                                }
                                                            },
                                                        ) {
                                                            Text("Open Browser", color = scheme.primary)
                                                        }
                                                        Button(
                                                            onClick = {
                                                                onCompleteLastfmAuth(
                                                                    lfmApiKeyDraft.trim(),
                                                                    lfmApiSecretDraft.trim(),
                                                                    lastfmPendingToken,
                                                                )
                                                            },
                                                            shape = CircleShape,
                                                        ) {
                                                            Text("Complete Auth", fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                } else {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.End,
                                                    ) {
                                                        Button(
                                                            onClick = {
                                                                onStartLastfmAuth(
                                                                    lfmApiKeyDraft.trim(),
                                                                    lfmApiSecretDraft.trim(),
                                                                )
                                                            },
                                                            shape = CircleShape,
                                                        ) {
                                                            Text("Start Authorization", fontWeight = FontWeight.Bold)
                                                        }
                                                    }
                                                }
                                            } else {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.End,
                                                ) {
                                                    TextButton(onClick = onDisconnectLastfm) {
                                                        Text("Disconnect Last.fm", color = colors.destructiveColor)
                                                    }
                                                }
                                            }
                                            ScrobblePercentSlider(
                                                label = "Scrobble At",
                                                percent = settings.lastfmScrobblePercent,
                                                onPercentChange = onLastfmScrobblePercentChange,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsCategory.Storage -> {
                    item(key = "storage_downloads") {
                        SettingsSegmentedSection(title = amuseicString(R.string.amuseic_settings_audio_downloadssection)) {
                            ExpressiveSegmentedCard(index = 0, count = 2) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = amuseicString(R.string.amuseic_settings_audio_downloadquality),
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurface,
                                    )
                                    SettingsSegmentedControl(
                                        options = listOf(
                                            "aac" to "AAC",
                                            "alac_lossless" to "Lossless",
                                            "alac_hires" to "Hi-Res",
                                        ),
                                        selectedKey = settings.downloadAudioQuality,
                                        onSelect = onDownloadQualityChange,
                                    )
                                }
                            }
                            ExpressiveSegmentedCard(
                                index = 1,
                                count = 2,
                                onClick = { onDownloadDolbyAtmosChange(!settings.downloadDolbyAtmos) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = amuseicString(R.string.amuseic_settings_audio_downloaddolbyatmos),
                                    subtitle = amuseicString(R.string.amuseic_settings_audio_downloaddolbyatmosdesc),
                                    checked = settings.downloadDolbyAtmos,
                                    onCheckedChange = onDownloadDolbyAtmosChange,
                                )
                            }
                        }
                    }

                    item(key = "storage_cache") {
                        SettingsSegmentedSection(title = "Cache & Sync") {
                            ExpressiveSegmentedCard(
                                index = 0,
                                count = 6,
                                onClick = { onSongCacheEnabledChange(!settings.songCacheEnabled) },
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Playback Song Cache",
                                    subtitle = "Cache recently streamed audio up to ${settings.songCacheMaxMb} MB",
                                    checked = settings.songCacheEnabled,
                                    onCheckedChange = onSongCacheEnabledChange,
                                )
                            }
                            val activelySyncing = syncStage.isNotBlank() &&
                                syncStage.lowercase() !in setOf("idle", "ready", "done", "complete", "error")
                            ExpressiveSegmentedCard(index = 1, count = 6, onClick = onSyncLibraryClick) {
                                SettingsActionRowContent(
                                    iconRes = R.drawable.ic_actions_refresh,
                                    title = amuseicString(R.string.amuseic_librarysync_syncnow),
                                    subtitle = if (activelySyncing) "Syncing: $syncStage" else null,
                                )
                            }
                            ExpressiveSegmentedCard(index = 2, count = 6, onClick = onClearLyricsCacheClick) {
                                SettingsActionRowContent(
                                    iconRes = R.drawable.ic_player_lyrics,
                                    title = amuseicString(R.string.amuseic_settings_lyrics_clear),
                                )
                            }
                            ExpressiveSegmentedCard(index = 3, count = 6, onClick = onClearArtworkCacheClick) {
                                SettingsActionRowContent(
                                    iconRes = R.drawable.ic_actions_sparkles,
                                    title = "Clear Animated Artwork Cache",
                                )
                            }
                            ExpressiveSegmentedCard(index = 4, count = 6, onClick = onClearSongCacheClick) {
                                SettingsActionRowContent(
                                    iconRes = R.drawable.ic_actions_trash,
                                    title = "Clear Song Cache",
                                )
                            }
                            ExpressiveSegmentedCard(index = 5, count = 6, onClick = onClearAllDownloadsClick) {
                                SettingsActionRowContent(
                                    iconRes = R.drawable.ic_actions_trash,
                                    title = "Clear All Offline Downloads",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showStorefrontPicker) {
        val pickerSheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            confirmValueChange = { it in setOf(SheetValue.Hidden, SheetValue.Expanded) },
        )
        ModalBottomSheet(
            onDismissRequest = { showStorefrontPicker = false },
            sheetState = pickerSheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
            dragHandle = {
                BottomSheetDefaults.DragHandle(
                    color = scheme.onSurfaceVariant.copy(alpha = 0.35f),
                )
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = "Country / Region",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                )
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(Storefronts, key = { _, item -> item.first }) { idx, (code, name) ->
                        val selected = settings.storefront.equals(code, ignoreCase = true)
                        ExpressiveSegmentedCard(
                            index = idx,
                            count = Storefronts.size,
                            containerColor = if (selected) scheme.primaryContainer else scheme.surfaceContainer,
                            onClick = {
                                onStorefrontChange(code)
                                showStorefrontPicker = false
                            },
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
                                        text = name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                    )
                                    Text(
                                        text = code.uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) {
                                            scheme.onPrimaryContainer.copy(alpha = 0.8f)
                                        } else {
                                            scheme.onSurfaceVariant
                                        },
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_status_checkmark_circle),
                                        contentDescription = "Selected",
                                        tint = scheme.primary,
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

    if (showLyricsProviderPicker) {
        val pickerSheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            confirmValueChange = { it in setOf(SheetValue.Hidden, SheetValue.Expanded) },
        )
        ModalBottomSheet(
            onDismissRequest = { showLyricsProviderPicker = false },
            sheetState = pickerSheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = scheme.surfaceContainerLow,
            contentColor = scheme.onSurface,
            dragHandle = {
                BottomSheetDefaults.DragHandle(
                    color = scheme.onSurfaceVariant.copy(alpha = 0.35f),
                )
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = "Preferred Provider",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                )
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(LyricsProviders, key = { _, item -> item.first }) { idx, (key, label) ->
                        val selected = settings.lyricsPreferredProvider.equals(key, ignoreCase = true)
                        ExpressiveSegmentedCard(
                            index = idx,
                            count = LyricsProviders.size,
                            containerColor = if (selected) scheme.primaryContainer else scheme.surfaceContainer,
                            onClick = {
                                onLyricsPreferredProviderChange(key)
                                showLyricsProviderPicker = false
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selected) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_status_checkmark_circle),
                                        contentDescription = "Selected",
                                        tint = scheme.primary,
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScrobblePercentSlider(
    label: String,
    percent: Int,
    onPercentChange: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sliderState = rememberSliderState(
        value = ((percent - 25) / 70f).coerceIn(0f, 1f),
    )
    LaunchedEffect(percent) {
        sliderState.value = ((percent - 25) / 70f).coerceIn(0f, 1f)
    }
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurface,
            )
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.primary,
            )
        }
        Slider(
            state = sliderState,
            onValueChange = { v ->
                val p = (25 + (v * 70f).roundToInt()).coerceIn(25, 95)
                if (p != percent) onPercentChange(p)
            },
        )
    }
}

@Composable
internal fun SettingsSegmentedSection(
    title: String,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = scheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            content()
        }
    }
}

@Composable
internal fun SettingsSwitchRowContent(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
    iconRes: Int? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.height(14.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun QualityRadioRowContent(
    iconRes: Int,
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
            modifier = Modifier.height(13.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        RadioButton(
            selected = selected,
            onClick = onClick,
        )
    }
}

@Composable
internal fun SettingsActionRowContent(
    iconRes: Int,
    title: String,
    subtitle: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(scheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.size(19.dp),
            )
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
        Icon(
            painter = painterResource(R.drawable.ic_am_chevron_right),
            contentDescription = null,
            tint = scheme.onSurfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
internal fun SettingsSegmentedControl(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    ExpressiveConnectedButtonGroup(
        options = options,
        selected = selectedKey,
        onSelect = onSelect,
        modifier = modifier,
        height = 42.dp,
    )
}
