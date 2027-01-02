package com.amuseic.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.amuseic.app.bridge.AmuseicUiState
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.bridge.SingUi
import com.amuseic.app.tv.TvSettingsScreen
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.theme.LocalAmuseicColors
import com.amuseic.app.ui.theme.LocalIsTv

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    settings: SettingsUi,
    syncStage: String,
    isAuthenticated: Boolean = false,
    userDisplayName: String = "",
    downloadedCount: Int = 0,
    category: String? = null,
    sing: SingUi = SingUi(),
    integrationLastfmStatus: String = "Disconnected",
    integrationListenbrainzStatus: String = "Disconnected",
    lastfmPendingToken: String = "",
    lastfmAuthUrl: String = "",
    restrictionsUnlocked: Boolean = false,
    restrictionsPinError: String = "",
    onOpenCategory: (String) -> Unit = {},
    onOpenAccountClick: () -> Unit = {},
    onOpenEqualizerClick: () -> Unit = {},
    onStorefrontChange: (String) -> Unit = {},
    onAppLanguageChange: (String) -> Unit = {},
    onStartupRouteChange: (String) -> Unit = {},
    onUseListeningHistoryChange: (Boolean) -> Unit = {},
    onNotifyArtistsAndShowsChange: (Boolean) -> Unit = {},
    onNotifyFriendsChange: (Boolean) -> Unit = {},
    onLibrarySectionsChange: (visible: List<String>?, order: List<String>?) -> Unit = { _, _ -> },
    onAllowExplicitContentChange: (Boolean) -> Unit = {},
    onRestrictMusicVideosChange: (Boolean) -> Unit = {},
    onMoviesRatingChange: (String) -> Unit = {},
    onTvRatingChange: (String) -> Unit = {},
    onSetRestrictionsPin: (String) -> Unit = {},
    onVerifyRestrictionsPin: (String) -> Unit = {},
    onLockRestrictions: () -> Unit = {},
    onCastTvVisualsChange: (Boolean) -> Unit = {},
    onCastTvPresetChange: (String) -> Unit = {},
    onCastTvBitrateChange: (Int) -> Unit = {},
    onCastLocalScreenChange: (Boolean) -> Unit = {},
    onAudioQualityChange: (String) -> Unit = {},
    onDolbyPassthroughChange: (Boolean) -> Unit = {},
    onDownloadQualityChange: (String) -> Unit = {},
    onDownloadDolbyAtmosChange: (Boolean) -> Unit = {},
    onSoundCheckChange: (Boolean) -> Unit = {},
    onGaplessPlaybackChange: (Boolean) -> Unit = {},
    onCrossfadeModeChange: (String) -> Unit = {},
    onCrossfadeDurationChange: (Int) -> Unit = {},
    onEnableSing: () -> Unit = {},
    onDisableSing: (Boolean) -> Unit = {},
    onSingModelChange: (String) -> Unit = {},
    onSingBackendChange: (String) -> Unit = {},
    onLyricsFontSizeChange: (Int) -> Unit = {},
    onLyricsBlurInactiveChange: (Boolean) -> Unit = {},
    onLyricsRelaxScrollChange: (Boolean) -> Unit = {},
    onLyricsLargerTextModeChange: (String) -> Unit = {},
    onLyricsOfflineRomanizationChange: (Boolean) -> Unit = {},
    onLyricsExternalEnabledChange: (Boolean) -> Unit = {},
    onLyricsPreferExternalChange: (Boolean) -> Unit = {},
    onLyricsProviderOrderChange: (List<String>) -> Unit = {},
    onLyricsCustomKpoeUrlChange: (String) -> Unit = {},
    onLyricsPreferUnisonVideoChange: (Boolean) -> Unit = {},
    onLyricsSourceOrderChange: (List<String>) -> Unit = {},
    onLyricsCacheStrategyChange: (String) -> Unit = {},
    onClearLyricsCacheClick: () -> Unit = {},
    onLyricsTranslationProviderChange: (String) -> Unit = {},
    onLyricsOverrideTranslateTargetChange: (Boolean) -> Unit = {},
    onLyricsCustomTranslateTargetChange: (String) -> Unit = {},
    onLyricsRomanizationProviderChange: (String) -> Unit = {},
    onLyricsTransliterationTargetScriptChange: (String) -> Unit = {},
    onLyricsGeminiApiKeyChange: (String) -> Unit = {},
    onLyricsGeminiModelChange: (String) -> Unit = {},
    onLyricsGeminiRomanizationModelChange: (String) -> Unit = {},
    onLyricsOpenRouterApiKeyChange: (String) -> Unit = {},
    onLyricsOpenRouterModelChange: (String) -> Unit = {},
    onLyricsDeeplApiKeyChange: (String) -> Unit = {},
    onLyricsOverrideGeminiPromptChange: (Boolean) -> Unit = {},
    onLyricsCustomGeminiPromptChange: (String) -> Unit = {},
    onLyricsOverrideGeminiRomanizePromptChange: (Boolean) -> Unit = {},
    onLyricsCustomGeminiRomanizePromptChange: (String) -> Unit = {},
    onColorModeChange: (String) -> Unit = {},
    onAccentPresetChange: (String) -> Unit = {},
    onDynamicColorChange: (Boolean) -> Unit = {},
    onArtworkDynamicColorChange: (Boolean) -> Unit = {},
    onAmbientPageTintChange: (Boolean) -> Unit = {},
    onAnimatedArtChange: (Boolean) -> Unit = {},
    onIncreasedContrastChange: (Boolean) -> Unit = {},
    onReducedMotionChange: (Boolean) -> Unit = {},
    onLastfmEnabledChange: (Boolean) -> Unit = {},
    onStartLastfmAuth: (apiKey: String, apiSecret: String) -> Unit = { _, _ -> },
    onCompleteLastfmAuth: (apiKey: String, apiSecret: String, token: String) -> Unit = { _, _, _ -> },
    onDisconnectLastfm: () -> Unit = {},
    onLastfmScrobblePercentChange: (Int) -> Unit = {},
    onListenBrainzEnabledChange: (Boolean) -> Unit = {},
    onValidateListenBrainzToken: (String) -> Unit = {},
    onDisconnectListenBrainz: () -> Unit = {},
    onListenBrainzScrobblePercentChange: (Int) -> Unit = {},
    onWrapperEnabledChange: (Boolean) -> Unit = {},
    onWrapperUrlChange: (String) -> Unit = {},
    onClearArtworkCacheClick: () -> Unit = {},
    onSyncLibraryClick: () -> Unit = {},
    onResetLibrarySyncClick: () -> Unit = {},
    onSongCacheEnabledChange: (Boolean) -> Unit = {},
    onSongCacheMaxMbChange: (Long) -> Unit = {},
    onClearSongCacheClick: () -> Unit = {},
    onVerifyOfflineLeaseClick: () -> Unit = {},
    onClearAllDownloadsClick: () -> Unit = {},
    onResetSettingsDefaultsClick: () -> Unit = {},
    onCollapseFractionChange: (Float) -> Unit = {},
    tvState: AmuseicUiState? = null,
    tvViewModel: AmuseicViewModel? = null,
    modifier: Modifier = Modifier,
) {
    if (LocalIsTv.current && tvState != null && tvViewModel != null) {
        TvSettingsScreen(
            state = tvState,
            viewModel = tvViewModel,
            initialCategory = category,
        )
        return
    }
    val colors = LocalAmuseicColors.current
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val collapseFraction by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / 96f).coerceIn(0f, 1f)
            }
        }
    }
    LaunchedEffect(collapseFraction) {
        onCollapseFractionChange(collapseFraction)
    }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 72.dp
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val normalizedCategory = when (category?.lowercase()) {
        "playback" -> "audio"
        "storage" -> "advanced"
        else -> category?.lowercase()
    }

    var pickerTitle by remember { mutableStateOf<String?>(null) }
    var pickerOptions by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var pickerSelected by remember { mutableStateOf("") }
    var pickerOnSelect by remember { mutableStateOf<(String) -> Unit>({}) }

    fun openPicker(
        title: String,
        options: List<Pair<String, String>>,
        selected: String,
        onSelect: (String) -> Unit,
    ) {
        pickerTitle = title
        pickerOptions = options
        pickerSelected = selected
        pickerOnSelect = onSelect
    }

    var confirmTitle by remember { mutableStateOf<String?>(null) }
    var confirmBody by remember { mutableStateOf("") }
    var confirmButton by remember { mutableStateOf("Confirm") }
    var confirmAction by remember { mutableStateOf<() -> Unit>({}) }

    fun openConfirm(title: String, body: String, button: String, action: () -> Unit) {
        confirmTitle = title
        confirmBody = body
        confirmButton = button
        confirmAction = action
    }

    fun openExternalUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    val actions = SettingsSectionActions(
        onOpenPicker = ::openPicker,
        onOpenConfirm = ::openConfirm,
        onOpenExternalUrl = ::openExternalUrl,
    )

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(colors.pageBg),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topInset,
            bottom = navBarBottom + 184.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        when (normalizedCategory) {
            null -> {
                item {
                    SettingsPageHeader(
                        title = "Settings",
                        subtitle = "Configure playback, lyrics, appearance, and account preferences.",
                    )
                }
                item {
                    val categories = listOf(
                        Triple("general", "General", "Account, region, startup, library sections, restrictions, casting") to AmuseicIcons.Tune,
                        Triple("audio", "Audio", "${audioQualityLabel(settings.audioQuality)} · Downloads · Sing") to AmuseicIcons.Play,
                        Triple("equalizer", "Equalizer", if (settings.eqEnabled) "On · ${settings.eqPreset}" else "Off") to AmuseicIcons.Equalizer,
                        Triple("lyrics", "Lyrics", "Text size, reading, sources, translation") to AmuseicIcons.LyricsOutlined,
                        Triple("appearance", "Appearance", "Theme, accent color, visual effects, accessibility") to AmuseicIcons.Appearance,
                        Triple("integrations", "Integrations", "Last.fm, ListenBrainz, Wrapper") to AmuseicIcons.Share,
                        Triple("advanced", "Advanced", "Caches, song cache, offline downloads, reset") to AmuseicIcons.Storage,
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        categories.forEachIndexed { idx, (meta, icon) ->
                            val (routeKey, title, subtitle) = meta
                            ExpressiveSegmentedCard(
                                index = idx,
                                count = categories.size,
                                onClick = {
                                    if (routeKey == "equalizer") {
                                        onOpenEqualizerClick()
                                    } else {
                                        onOpenCategory(routeKey)
                                    }
                                },
                            ) {
                                SettingsNavRowContent(
                                    icon = icon,
                                    title = title,
                                    subtitle = subtitle,
                                )
                            }
                        }
                    }
                }
            }

            "general" -> settingsGeneralSection(
                settings = settings,
                isAuthenticated = isAuthenticated,
                userDisplayName = userDisplayName,
                actions = actions,
                onOpenCategory = onOpenCategory,
                onOpenAccountClick = onOpenAccountClick,
                onStorefrontChange = onStorefrontChange,
                onAppLanguageChange = onAppLanguageChange,
                onStartupRouteChange = onStartupRouteChange,
                onUseListeningHistoryChange = onUseListeningHistoryChange,
                onNotifyArtistsAndShowsChange = onNotifyArtistsAndShowsChange,
                onNotifyFriendsChange = onNotifyFriendsChange,
            )

            "general/library-sections" -> settingsLibrarySectionsSection(
                settings = settings,
                colors = colors,
                onLibrarySectionsChange = onLibrarySectionsChange,
            )

            "general/restrictions" -> settingsRestrictionsSection(
                settings = settings,
                restrictionsUnlocked = restrictionsUnlocked,
                restrictionsPinError = restrictionsPinError,
                actions = actions,
                onAllowExplicitContentChange = onAllowExplicitContentChange,
                onRestrictMusicVideosChange = onRestrictMusicVideosChange,
                onMoviesRatingChange = onMoviesRatingChange,
                onTvRatingChange = onTvRatingChange,
                onSetRestrictionsPin = onSetRestrictionsPin,
                onVerifyRestrictionsPin = onVerifyRestrictionsPin,
                onLockRestrictions = onLockRestrictions,
            )

            "general/casting" -> settingsCastingSection(
                settings = settings,
                actions = actions,
                onCastTvVisualsChange = onCastTvVisualsChange,
                onCastTvPresetChange = onCastTvPresetChange,
                onCastTvBitrateChange = onCastTvBitrateChange,
                onCastLocalScreenChange = onCastLocalScreenChange,
            )

            "audio" -> settingsAudioSection(
                settings = settings,
                sing = sing,
                colors = colors,
                actions = actions,
                onOpenCategory = onOpenCategory,
                onAudioQualityChange = onAudioQualityChange,
                onDolbyPassthroughChange = onDolbyPassthroughChange,
                onDownloadQualityChange = onDownloadQualityChange,
                onDownloadDolbyAtmosChange = onDownloadDolbyAtmosChange,
                onSoundCheckChange = onSoundCheckChange,
                onGaplessPlaybackChange = onGaplessPlaybackChange,
                onCrossfadeModeChange = onCrossfadeModeChange,
                onCrossfadeDurationChange = onCrossfadeDurationChange,
            )

            "audio/sing" -> settingsAudioSingSection(
                settings = settings,
                sing = sing,
                colors = colors,
                actions = actions,
                onEnableSing = onEnableSing,
                onDisableSing = onDisableSing,
                onSingModelChange = onSingModelChange,
                onSingBackendChange = onSingBackendChange,
            )

            "lyrics" -> settingsLyricsSection(
                settings = settings,
                colors = colors,
                onOpenCategory = onOpenCategory,
                onLyricsFontSizeChange = onLyricsFontSizeChange,
                onLyricsBlurInactiveChange = onLyricsBlurInactiveChange,
                onLyricsRelaxScrollChange = onLyricsRelaxScrollChange,
                onLyricsLargerTextModeChange = onLyricsLargerTextModeChange,
                onLyricsOfflineRomanizationChange = onLyricsOfflineRomanizationChange,
            )

            "lyrics/sources" -> settingsLyricsSourcesSection(
                settings = settings,
                colors = colors,
                onLyricsExternalEnabledChange = onLyricsExternalEnabledChange,
                onLyricsPreferExternalChange = onLyricsPreferExternalChange,
                onLyricsProviderOrderChange = onLyricsProviderOrderChange,
                onLyricsCustomKpoeUrlChange = onLyricsCustomKpoeUrlChange,
                onLyricsPreferUnisonVideoChange = onLyricsPreferUnisonVideoChange,
                onLyricsSourceOrderChange = onLyricsSourceOrderChange,
                onLyricsCacheStrategyChange = onLyricsCacheStrategyChange,
                onClearLyricsCacheClick = onClearLyricsCacheClick,
            )

            "lyrics/translation" -> settingsLyricsTranslationSection(
                settings = settings,
                actions = actions,
                onLyricsTranslationProviderChange = onLyricsTranslationProviderChange,
                onLyricsOverrideTranslateTargetChange = onLyricsOverrideTranslateTargetChange,
                onLyricsCustomTranslateTargetChange = onLyricsCustomTranslateTargetChange,
                onLyricsRomanizationProviderChange = onLyricsRomanizationProviderChange,
                onLyricsTransliterationTargetScriptChange = onLyricsTransliterationTargetScriptChange,
                onLyricsGeminiApiKeyChange = onLyricsGeminiApiKeyChange,
                onLyricsGeminiModelChange = onLyricsGeminiModelChange,
                onLyricsGeminiRomanizationModelChange = onLyricsGeminiRomanizationModelChange,
                onLyricsOpenRouterApiKeyChange = onLyricsOpenRouterApiKeyChange,
                onLyricsOpenRouterModelChange = onLyricsOpenRouterModelChange,
                onLyricsDeeplApiKeyChange = onLyricsDeeplApiKeyChange,
                onLyricsOverrideGeminiPromptChange = onLyricsOverrideGeminiPromptChange,
                onLyricsCustomGeminiPromptChange = onLyricsCustomGeminiPromptChange,
                onLyricsOverrideGeminiRomanizePromptChange = onLyricsOverrideGeminiRomanizePromptChange,
                onLyricsCustomGeminiRomanizePromptChange = onLyricsCustomGeminiRomanizePromptChange,
            )

            "appearance" -> settingsAppearanceSection(
                settings = settings,
                colors = colors,
                onColorModeChange = onColorModeChange,
                onAccentPresetChange = onAccentPresetChange,
                onDynamicColorChange = onDynamicColorChange,
                onArtworkDynamicColorChange = onArtworkDynamicColorChange,
                onAmbientPageTintChange = onAmbientPageTintChange,
                onAnimatedArtChange = onAnimatedArtChange,
                onIncreasedContrastChange = onIncreasedContrastChange,
                onReducedMotionChange = onReducedMotionChange,
            )

            "integrations" -> settingsIntegrationsSection(
                settings = settings,
                colors = colors,
                integrationLastfmStatus = integrationLastfmStatus,
                integrationListenbrainzStatus = integrationListenbrainzStatus,
                lastfmPendingToken = lastfmPendingToken,
                lastfmAuthUrl = lastfmAuthUrl,
                actions = actions,
                onLastfmEnabledChange = onLastfmEnabledChange,
                onStartLastfmAuth = onStartLastfmAuth,
                onCompleteLastfmAuth = onCompleteLastfmAuth,
                onDisconnectLastfm = onDisconnectLastfm,
                onLastfmScrobblePercentChange = onLastfmScrobblePercentChange,
                onListenBrainzEnabledChange = onListenBrainzEnabledChange,
                onValidateListenBrainzToken = onValidateListenBrainzToken,
                onDisconnectListenBrainz = onDisconnectListenBrainz,
                onListenBrainzScrobblePercentChange = onListenBrainzScrobblePercentChange,
                onWrapperEnabledChange = onWrapperEnabledChange,
                onWrapperUrlChange = onWrapperUrlChange,
            )

            "advanced" -> settingsAdvancedSection(
                settings = settings,
                syncStage = syncStage,
                downloadedCount = downloadedCount,
                sing = sing,
                actions = actions,
                onDisableSing = onDisableSing,
                onClearArtworkCacheClick = onClearArtworkCacheClick,
                onSyncLibraryClick = onSyncLibraryClick,
                onResetLibrarySyncClick = onResetLibrarySyncClick,
                onSongCacheEnabledChange = onSongCacheEnabledChange,
                onSongCacheMaxMbChange = onSongCacheMaxMbChange,
                onClearSongCacheClick = onClearSongCacheClick,
                onVerifyOfflineLeaseClick = onVerifyOfflineLeaseClick,
                onClearAllDownloadsClick = onClearAllDownloadsClick,
                onResetSettingsDefaultsClick = onResetSettingsDefaultsClick,
            )
        }
    }

    if (pickerTitle != null) {
        ModalBottomSheet(
            onDismissRequest = { pickerTitle = null },
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            ) {
                Text(
                    text = pickerTitle.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                )
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    itemsIndexed(
                        items = pickerOptions,
                        key = { _, (key, _) -> key },
                        contentType = { _, _ -> "picker_option" },
                    ) { _, (key, label) ->
                        val selected = key == pickerSelected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    pickerOnSelect(key)
                                    pickerTitle = null
                                }
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.systemPrimary,
                            )
                        }
                    }
                }
            }
        }
    }

    if (confirmTitle != null) {
        AlertDialog(
            onDismissRequest = { confirmTitle = null },
            title = { Text(confirmTitle.orEmpty()) },
            text = { Text(confirmBody) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmAction()
                        confirmTitle = null
                    },
                ) {
                    Text(confirmButton, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmTitle = null }) {
                    Text("Cancel")
                }
            },
        )
    }
}
