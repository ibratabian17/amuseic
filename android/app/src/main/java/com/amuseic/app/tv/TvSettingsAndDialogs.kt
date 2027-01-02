package com.amuseic.app.tv

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Switch
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.amuseic.app.R
import com.amuseic.app.bridge.AmuseicUiState
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.bridge.CastStateUi
import com.amuseic.app.bridge.LockupUi
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.bridge.SocialProfileResultUi
import com.amuseic.app.bridge.TrackUi
import com.amuseic.app.bridge.resizedArtworkUrl
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import com.amuseic.app.ui.screens.AppLanguages
import com.amuseic.app.ui.screens.CastTvPresets
import com.amuseic.app.ui.screens.DownloadQualities
import com.amuseic.app.ui.screens.GeminiModels
import com.amuseic.app.ui.screens.GeminiRomanizationModels
import com.amuseic.app.ui.screens.KpoeSources
import com.amuseic.app.ui.screens.LibrarySectionItems
import com.amuseic.app.ui.screens.LyricsProviders
import com.amuseic.app.ui.screens.MoviesRatings
import com.amuseic.app.ui.screens.RomanizationProviders
import com.amuseic.app.ui.screens.SongCacheLimits
import com.amuseic.app.ui.screens.StartupRoutes
import com.amuseic.app.ui.screens.Storefronts
import com.amuseic.app.ui.screens.StreamingLosslessQualities
import com.amuseic.app.ui.screens.TargetLanguages
import com.amuseic.app.ui.screens.TranslationProviders
import com.amuseic.app.ui.screens.TransliterationScripts
import com.amuseic.app.ui.screens.TvRatings
import com.amuseic.app.ui.screens.audioQualityLabel
import com.amuseic.app.ui.screens.lookupLabel
import com.amuseic.app.ui.screens.storefrontLabel
import com.amuseic.app.ui.theme.AmuseicAccentPreset
import kotlin.math.abs
import kotlin.math.roundToInt

private data class TvSettingsCategory(
    val key: String,
    val title: String,
    val icon: ImageVector,
)

private val TV_EQ_BAND_LABELS = listOf("32 Hz", "64 Hz", "125 Hz", "250 Hz", "500 Hz", "1 kHz", "2 kHz", "4 kHz", "8 kHz", "16 kHz")

private val TV_EQ_PRESETS: List<Pair<String, List<Float>>> = listOf(
    "Flat" to listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    "Acoustic" to listOf(4f, 4f, 3f, 1f, 2f, 2f, 3f, 3.5f, 3f, 1.5f),
    "Bass Booster" to listOf(5f, 4f, 3f, 1.5f, 0f, 0f, 0f, 0f, 0f, 0f),
    "Bass Reducer" to listOf(-5f, -4f, -3f, -1.5f, 0f, 0f, 0f, 0f, 0f, 0f),
    "Classical" to listOf(4f, 3f, 2.5f, 2f, -1f, -1f, 0f, 2f, 3f, 3.5f),
    "Dance" to listOf(3.5f, 5.5f, 4f, 0f, 1.5f, 3f, 4f, 3.5f, 3f, 0f),
    "Electronic" to listOf(4f, 3.5f, 1f, 0f, -1.5f, 1.5f, 0.5f, 1f, 3.5f, 4f),
    "Hip-Hop" to listOf(4.5f, 4f, 1.5f, 2.5f, -1f, -1f, 1.5f, -0.5f, 2f, 3f),
    "Jazz" to listOf(3.5f, 2.5f, 1f, 1.5f, -1.5f, -1.5f, 0f, 1.5f, 2.5f, 3.5f),
    "Pop" to listOf(-1.5f, -1f, 0f, 2f, 4f, 4f, 2f, 0f, -1f, -1.5f),
    "R&B" to listOf(2.5f, 5.5f, 4.5f, 1f, -2f, -1.5f, 2f, 2.5f, 3f, 3.5f),
    "Rock" to listOf(4.5f, 3.5f, 2.5f, 1f, -0.5f, -1f, 0.5f, 2f, 3.5f, 4f),
    "Vocal Booster" to listOf(-1.5f, -2.5f, -2f, 1f, 3.5f, 4f, 3f, 1.5f, 0f, -1f),
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvSettingsScreen(
    state: AmuseicUiState,
    viewModel: AmuseicViewModel,
    initialCategory: String? = null,
) {
    val palette = LocalTvPalette.current
    val settings = state.settings
    val categories = remember {
        listOf(
            TvSettingsCategory("general", "General", AmuseicIcons.Tune),
            TvSettingsCategory("audio", "Audio", AmuseicIcons.Play),
            TvSettingsCategory("equalizer", "Equalizer", AmuseicIcons.Equalizer),
            TvSettingsCategory("lyrics", "Lyrics", AmuseicIcons.LyricsOutlined),
            TvSettingsCategory("appearance", "Appearance", AmuseicIcons.Appearance),
            TvSettingsCategory("integrations", "Integrations", AmuseicIcons.Share),
            TvSettingsCategory("advanced", "Advanced", AmuseicIcons.Storage),
        )
    }

    var selectedIdx by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(initialCategory) {
        val cat = initialCategory?.substringBefore("/")?.lowercase().orEmpty()
        if (cat.isNotBlank()) {
            val mapped = when (cat) {
                "playback" -> "audio"
                "storage" -> "advanced"
                else -> cat
            }
            val found = categories.indexOfFirst { it.key == mapped }
            if (found >= 0) selectedIdx = found
        }
    }
    val activeCategory = categories[selectedIdx.coerceIn(0, categories.lastIndex)]

    var pickerTitle by remember { mutableStateOf<String?>(null) }
    var pickerOptions by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var pickerSelected by remember { mutableStateOf("") }
    var pickerOnSelect by remember { mutableStateOf<(String) -> Unit>({}) }

    fun openPicker(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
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

    var textDialogTitle by remember { mutableStateOf<String?>(null) }
    var textDialogPlaceholder by remember { mutableStateOf("") }
    var textDialogInitial by remember { mutableStateOf("") }
    var textDialogSecret by remember { mutableStateOf(false) }
    var textDialogSubmit by remember { mutableStateOf<(String) -> Unit>({}) }

    fun openTextInput(
        title: String,
        placeholder: String,
        initial: String,
        secret: Boolean = false,
        onSubmit: (String) -> Unit,
    ) {
        textDialogTitle = title
        textDialogPlaceholder = placeholder
        textDialogInitial = initial
        textDialogSecret = secret
        textDialogSubmit = onSubmit
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .padding(
                start = TvMetrics.ScreenHorizontalPadding,
                end = TvMetrics.ScreenHorizontalPadding,
                top = TvMetrics.ScreenVerticalPadding,
            ),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        Column(
            modifier = Modifier
                .width(TvMetrics.LeftPaneWidth)
                .fillMaxHeight()
                .focusRestorer(),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = palette.onSurface,
                modifier = Modifier.padding(start = 12.dp, bottom = 10.dp),
            )
            categories.forEachIndexed { idx, cat ->
                val isSelected = selectedIdx == idx
                Surface(
                    onClick = { selectedIdx = idx },
                    modifier = Modifier.fillMaxWidth(),
                    shape = ClickableSurfaceDefaults.shape(
                        shape = if (isSelected) TvShapes.Pill else TvShapes.ListItem,
                        focusedShape = TvShapes.ButtonFocused,
                    ),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (isSelected) palette.primaryContainer else Color.Transparent,
                        contentColor = if (isSelected) palette.onPrimaryContainer else palette.onSurfaceVariant,
                        focusedContainerColor = palette.focusContainer,
                        focusedContentColor = palette.onFocusContainer,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(cat.icon, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(
                            text = cat.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            contentPadding = PaddingValues(top = 4.dp, bottom = 44.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "pane_header_${activeCategory.key}") {
                Text(
                    text = activeCategory.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = palette.onSurface,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }

            when (activeCategory.key) {
                "general" -> tvSettingsGeneralItems(state, viewModel, ::openPicker, ::openTextInput)
                "audio" -> tvSettingsAudioItems(state, viewModel, ::openPicker, ::openConfirm)
                "equalizer" -> tvSettingsEqualizerItems(settings, viewModel, ::openPicker)
                "lyrics" -> tvSettingsLyricsItems(settings, viewModel, ::openPicker, ::openTextInput)
                "appearance" -> tvSettingsAppearanceItems(settings, viewModel)
                "integrations" -> tvSettingsIntegrationsItems(state, viewModel, ::openTextInput)
                "advanced" -> tvSettingsAdvancedItems(state, viewModel, ::openPicker, ::openConfirm)
            }
        }
    }

    pickerTitle?.let { title ->
        TvPickerDialog(
            title = title,
            options = pickerOptions,
            selectedKey = pickerSelected,
            onSelect = { key ->
                pickerOnSelect(key)
                pickerTitle = null
            },
            onDismiss = { pickerTitle = null },
        )
    }

    confirmTitle?.let { title ->
        TvConfirmDialog(
            title = title,
            body = confirmBody,
            confirmLabel = confirmButton,
            onConfirm = {
                confirmAction()
                confirmTitle = null
            },
            onDismiss = { confirmTitle = null },
        )
    }

    textDialogTitle?.let { title ->
        TvTextInputDialog(
            title = title,
            placeholder = textDialogPlaceholder,
            initialValue = textDialogInitial,
            isSecret = textDialogSecret,
            onSubmit = { value ->
                textDialogSubmit(value)
                textDialogTitle = null
            },
            onDismiss = { textDialogTitle = null },
        )
    }
}

private fun LazyListScope.tvSettingsGeneralItems(
    state: AmuseicUiState,
    viewModel: AmuseicViewModel,
    openPicker: (String, List<Pair<String, String>>, String, (String) -> Unit) -> Unit,
    openTextInput: (String, String, String, Boolean, (String) -> Unit) -> Unit,
) {
    val s = state.settings
    item(key = "gen_sec_acc") { TvSettingsSectionHeader("Account & Region") }
    item(key = "gen_acc") {
        TvSettingsActionRow(
            title = if (state.isAuthenticated) state.userDisplayName.ifBlank { "Apple Music Account" } else "Sign In to Apple Music",
            subtitle = if (state.isAuthenticated) "Signed in • Press to sign out" else "Sign in with Apple Account or Media User Token",
            trailing = if (state.isAuthenticated) "Sign Out" else "Sign In",
            onClick = { if (state.isAuthenticated) viewModel.signOut() else viewModel.setSignInSheetVisible(true) },
        )
    }
    item(key = "gen_sf") {
        TvSettingsValueRow(
            title = "Storefront & Region",
            value = storefrontLabel(s.storefront),
            onClick = {
                openPicker("Storefront & Region", Storefronts, s.storefront.lowercase()) {
                    viewModel.updateSettings(storefront = it)
                }
            },
        )
    }
    item(key = "gen_lang") {
        TvSettingsValueRow(
            title = "App Language",
            value = lookupLabel(AppLanguages, s.appLanguage, "System Default"),
            onClick = {
                openPicker("App Language", AppLanguages, s.appLanguage) {
                    viewModel.updateSettings(appLanguage = it)
                }
            },
        )
    }
    item(key = "gen_startup") {
        TvSettingsValueRow(
            title = "Start Tab",
            value = lookupLabel(StartupRoutes, s.startupRoute, "Home"),
            onClick = {
                openPicker("Start Tab", StartupRoutes, s.startupRoute) {
                    viewModel.updateSettings(startupRoute = it)
                }
            },
        )
    }

    item(key = "gen_sec_hist") { TvSettingsSectionHeader("History & Notifications") }
    item(key = "gen_hist") {
        TvSettingsToggleRow(
            title = "Use Listening History",
            subtitle = "Influence recommendations and Recently Played",
            checked = s.useListeningHistory,
            onToggle = { viewModel.updateSettings(useListeningHistory = !s.useListeningHistory) },
        )
    }
    if (state.isAuthenticated) {
        item(key = "gen_notif_art") {
            TvSettingsToggleRow(
                title = "Notify Artists & Shows",
                subtitle = "New music and releases from artists you follow",
                checked = s.notifyArtistsAndShows,
                onToggle = { viewModel.updateSettings(notifyArtistsAndShows = !s.notifyArtistsAndShows) },
            )
        }
        item(key = "gen_notif_fr") {
            TvSettingsToggleRow(
                title = "Notify Friends",
                subtitle = "Friend requests and shared activity",
                checked = s.notifyFriends,
                onToggle = { viewModel.updateSettings(notifyFriends = !s.notifyFriends) },
            )
        }
    }

    item(key = "gen_sec_lib") { TvSettingsSectionHeader("Library Sections") }
    val validKeys = LibrarySectionItems.map { it.first }
    val orderedKeys = s.librarySectionOrder.filter { it in validKeys } + validKeys.filter { it !in s.librarySectionOrder }
    val visibleSet = s.libraryVisibleSections.ifEmpty {
        listOf("recently_added", "artists", "albums", "songs", "downloaded", "music_videos", "made_for_you")
    }.toSet()
    items(orderedKeys, key = { "lib_sec_$it" }, contentType = { "settings_toggle" }) { key ->
        val enabled = key in visibleSet
        TvSettingsToggleRow(
            title = lookupLabel(LibrarySectionItems, key),
            subtitle = if (enabled) "Shown in Library" else "Hidden from Library",
            checked = enabled,
            onToggle = {
                val nextSet = if (enabled) visibleSet - key else visibleSet + key
                viewModel.updateSettings(
                    libraryVisibleSections = orderedKeys.filter { it in nextSet },
                    librarySectionOrder = orderedKeys,
                )
            },
        )
    }

    item(key = "gen_sec_rest") { TvSettingsSectionHeader("Content Restrictions") }
    val hasPin = s.restrictionsPinHash.isNotEmpty()
    val canEditRest = !hasPin || state.restrictionsUnlocked
    item(key = "gen_rest_pin") {
        TvSettingsActionRow(
            title = when {
                !hasPin -> "Set Restrictions Passcode"
                state.restrictionsUnlocked -> "Lock Restrictions"
                else -> "Unlock Restrictions"
            },
            subtitle = when {
                !hasPin -> "Protect content restrictions with a PIN"
                state.restrictionsUnlocked -> "Restrictions currently unlocked"
                else -> state.restrictionsPinError.ifBlank { "Enter PIN to change restrictions" }
            },
            trailing = when {
                !hasPin -> "Set"
                state.restrictionsUnlocked -> "Lock"
                else -> "Unlock"
            },
            onClick = {
                when {
                    !hasPin -> openTextInput("Set Restrictions PIN", "Enter 4-digit PIN", "", true) {
                        viewModel.setRestrictionsPin(it)
                    }
                    state.restrictionsUnlocked -> viewModel.lockRestrictions()
                    else -> openTextInput("Unlock Restrictions", "Enter PIN", "", true) {
                        viewModel.verifyRestrictionsPin(it)
                    }
                }
            },
        )
    }
    item(key = "gen_rest_exp") {
        TvSettingsToggleRow(
            title = "Allow Explicit Content",
            subtitle = if (canEditRest) "Play tracks marked Explicit" else "Unlock restrictions to edit",
            checked = s.allowExplicitContent,
            onToggle = { if (canEditRest) viewModel.updateSettings(allowExplicitContent = !s.allowExplicitContent) },
        )
    }
    item(key = "gen_rest_mv") {
        TvSettingsToggleRow(
            title = "Restrict Music Videos",
            subtitle = if (canEditRest) "Hide restricted music videos" else "Unlock restrictions to edit",
            checked = s.restrictMusicVideos,
            onToggle = { if (canEditRest) viewModel.updateSettings(restrictMusicVideos = !s.restrictMusicVideos) },
        )
    }
    item(key = "gen_rest_mov") {
        TvSettingsValueRow(
            title = "Movies Rating",
            value = lookupLabel(MoviesRatings, s.restrictionsMoviesRating, "Allow All"),
            onClick = {
                if (canEditRest) {
                    openPicker("Movies Rating", MoviesRatings, s.restrictionsMoviesRating) {
                        viewModel.updateSettings(restrictionsMoviesRating = it)
                    }
                }
            },
        )
    }
    item(key = "gen_rest_tv") {
        TvSettingsValueRow(
            title = "TV Rating",
            value = lookupLabel(TvRatings, s.restrictionsTvRating, "Allow All"),
            onClick = {
                if (canEditRest) {
                    openPicker("TV Rating", TvRatings, s.restrictionsTvRating) {
                        viewModel.updateSettings(restrictionsTvRating = it)
                    }
                }
            },
        )
    }

    item(key = "gen_sec_cast") { TvSettingsSectionHeader("Casting & TV") }
    item(key = "gen_cast_vis") {
        TvSettingsToggleRow(
            title = "Cast TV Visuals",
            subtitle = "Render animated artwork and lyrics on cast devices",
            checked = s.castTvVisuals,
            onToggle = { viewModel.updateSettings(castTvVisuals = !s.castTvVisuals) },
        )
    }
    if (s.castTvVisuals) {
        item(key = "gen_cast_preset") {
            TvSettingsValueRow(
                title = "Cast TV Quality",
                value = lookupLabel(CastTvPresets, s.castTvPreset, "1080p · 60 fps"),
                onClick = {
                    openPicker("Cast TV Quality", CastTvPresets, s.castTvPreset) {
                        viewModel.updateSettings(castTvPreset = it)
                    }
                },
            )
        }
        item(key = "gen_cast_bitrate") {
            TvSettingsStepperRow(
                title = "Cast TV Bitrate",
                valueLabel = String.format("%.1f Mbps", s.castTvBitrateKbps / 1000f),
                onDecrement = { viewModel.updateSettings(castTvBitrateKbps = (s.castTvBitrateKbps - 1000).coerceAtLeast(2500)) },
                onIncrement = { viewModel.updateSettings(castTvBitrateKbps = (s.castTvBitrateKbps + 1000).coerceAtMost(16000)) },
            )
        }
    }
    item(key = "gen_cast_local") {
        TvSettingsToggleRow(
            title = "Cast Local Screen",
            subtitle = "Allow mirroring local player visuals to external displays",
            checked = s.castLocalScreen,
            onToggle = { viewModel.updateSettings(castLocalScreen = !s.castLocalScreen) },
        )
    }
}

private fun LazyListScope.tvSettingsAudioItems(
    state: AmuseicUiState,
    viewModel: AmuseicViewModel,
    openPicker: (String, List<Pair<String, String>>, String, (String) -> Unit) -> Unit,
    openConfirm: (String, String, String, () -> Unit) -> Unit,
) {
    val s = state.settings
    val sing = state.sing
    val losslessOn = s.audioQuality == "lossless" || s.audioQuality == "hires_lossless"
    val atmosOn = s.audioQuality == "atmos"

    item(key = "aud_sec_q") { TvSettingsSectionHeader("Audio Quality & Spatial Audio") }
    item(key = "aud_lossless") {
        TvSettingsToggleRow(
            title = "Enable Lossless (ALAC)",
            subtitle = "Current: ${audioQualityLabel(s.audioQuality)}",
            checked = losslessOn,
            onToggle = { viewModel.updateSettings(audioQuality = if (losslessOn) "aac" else "lossless") },
        )
    }
    if (losslessOn) {
        item(key = "aud_lossless_tier") {
            TvSettingsValueRow(
                title = "Lossless Streaming Tier",
                value = lookupLabel(StreamingLosslessQualities, s.audioQuality, "Lossless (24-bit/48 kHz)"),
                onClick = {
                    openPicker("Streaming Quality", StreamingLosslessQualities, s.audioQuality) {
                        viewModel.updateSettings(audioQuality = it)
                    }
                },
            )
        }
    }
    item(key = "aud_atmos") {
        TvSettingsToggleRow(
            title = "Dolby Atmos",
            subtitle = "Play tracks in Dolby Atmos when available",
            checked = atmosOn,
            onToggle = { viewModel.updateSettings(audioQuality = if (atmosOn) "aac" else "atmos") },
        )
    }
    if (atmosOn) {
        item(key = "aud_passthrough") {
            TvSettingsToggleRow(
                title = "Dolby Passthrough",
                subtitle = "Pass bitstream directly to compatible HDMI / AVR devices",
                checked = s.dolbyPassthrough,
                onToggle = { viewModel.updateSettings(dolbyPassthrough = !s.dolbyPassthrough) },
            )
        }
    }

    item(key = "aud_sec_dl") { TvSettingsSectionHeader("Downloads") }
    item(key = "aud_dl_q") {
        TvSettingsValueRow(
            title = "Download Quality",
            value = lookupLabel(DownloadQualities, s.downloadAudioQuality, "Standard (AAC)"),
            onClick = {
                openPicker("Download Quality", DownloadQualities, s.downloadAudioQuality) {
                    viewModel.updateSettings(downloadAudioQuality = it)
                }
            },
        )
    }
    item(key = "aud_dl_atmos") {
        TvSettingsToggleRow(
            title = "Download Dolby Atmos",
            subtitle = "Download Dolby Atmos versions when available",
            checked = s.downloadDolbyAtmos,
            onToggle = { viewModel.updateSettings(downloadDolbyAtmos = !s.downloadDolbyAtmos) },
        )
    }

    item(key = "aud_sec_tr") { TvSettingsSectionHeader("Playback & Transitions") }
    item(key = "aud_sc") {
        TvSettingsToggleRow(
            title = "Sound Check",
            subtitle = "Normalize playback loudness across tracks",
            checked = s.soundCheck,
            onToggle = { viewModel.updateSettings(soundCheck = !s.soundCheck) },
        )
    }
    item(key = "aud_gap") {
        TvSettingsToggleRow(
            title = "Gapless Playback",
            subtitle = "Eliminate silence between consecutive album tracks",
            checked = s.gaplessPlayback,
            onToggle = { viewModel.updateSettings(gaplessPlayback = !s.gaplessPlayback) },
        )
    }
    item(key = "aud_xfade") {
        TvSettingsSegmentedRow(
            title = "Crossfade",
            options = listOf("off" to "Off", "automatic" to "Automatic", "manual" to "Manual"),
            selected = s.crossfadeMode,
            onSelect = { viewModel.updateSettings(crossfadeMode = it) },
        )
    }
    if (s.crossfadeMode == "manual") {
        item(key = "aud_xfade_dur") {
            TvSettingsStepperRow(
                title = "Crossfade Duration",
                valueLabel = "${s.crossfadeDurationSec} s",
                onDecrement = { viewModel.updateSettings(crossfadeDurationSec = (s.crossfadeDurationSec - 1).coerceAtLeast(1)) },
                onIncrement = { viewModel.updateSettings(crossfadeDurationSec = (s.crossfadeDurationSec + 1).coerceAtMost(12)) },
            )
        }
    }

    item(key = "aud_sec_sing") { TvSettingsSectionHeader("Apple Music Sing") }
    item(key = "aud_sing_en") {
        TvSettingsToggleRow(
            title = "Enable Sing Mode",
            subtitle = when {
                sing.downloading -> "Downloading vocal model (${(sing.downloadProgress * 100).roundToInt()}%)…"
                sing.available -> "Model cached and ready"
                sing.status.isNotBlank() -> sing.status
                else -> "Real-time on-device vocal isolation"
            },
            checked = sing.available || sing.downloading,
            onToggle = {
                if (sing.available || sing.downloading) viewModel.disableSing(false) else viewModel.enableSing()
            },
        )
    }
    item(key = "aud_sing_model") {
        TvSettingsSegmentedRow(
            title = "Sing Style",
            options = listOf("htdemucs" to "Studio", "uvr" to "Fast"),
            selected = if (s.singModel == "uvr") "uvr" else "htdemucs",
            onSelect = { viewModel.updateSettings(singModel = it) },
        )
    }
    item(key = "aud_sing_backend") {
        TvSettingsSegmentedRow(
            title = "Sing Compute Backend",
            options = listOf("onnx_gpu" to "GPU", "onnx_cpu" to "CPU"),
            selected = if (s.singBackend == "onnx_cpu") "onnx_cpu" else "onnx_gpu",
            onSelect = { viewModel.updateSettings(singBackend = it) },
        )
    }
    if (sing.available) {
        item(key = "aud_sing_rm") {
            TvSettingsActionRow(
                title = "Remove Cached Sing Model",
                subtitle = "Free storage used by the downloaded vocal separation model",
                trailing = "Remove",
                onClick = {
                    openConfirm(
                        "Remove Sing Model?",
                        "This deletes the downloaded vocal separation model from device storage.",
                        "Remove",
                    ) { viewModel.disableSing(true) }
                },
            )
        }
    }
}

private fun LazyListScope.tvSettingsEqualizerItems(
    settings: SettingsUi,
    viewModel: AmuseicViewModel,
    openPicker: (String, List<Pair<String, String>>, String, (String) -> Unit) -> Unit,
) {
    val bands = if (settings.eqBands.size == 10) settings.eqBands else List(10) { 0f }

    item(key = "eq_master") {
        TvSettingsToggleRow(
            title = "Enable Equalizer",
            subtitle = if (settings.eqEnabled) "Active • ${settings.eqPreset}" else "Off",
            checked = settings.eqEnabled,
            onToggle = { viewModel.updateSettings(eqEnabled = !settings.eqEnabled) },
        )
    }
    item(key = "eq_preset") {
        TvSettingsValueRow(
            title = "Equalizer Preset",
            value = settings.eqPreset,
            onClick = {
                openPicker(
                    "Equalizer Preset",
                    TV_EQ_PRESETS.map { it.first to it.first },
                    settings.eqPreset,
                ) { chosen ->
                    val presetBands = TV_EQ_PRESETS.firstOrNull { it.first == chosen }?.second ?: List(10) { 0f }
                    viewModel.updateSettings(eqEnabled = true, eqPreset = chosen, eqBands = presetBands)
                }
            },
        )
    }
    item(key = "eq_curve") {
        val palette = LocalTvPalette.current
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(116.dp)
                .clip(TvShapes.Card)
                .background(palette.surface)
                .border(1.dp, palette.outline, TvShapes.Card)
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            val accent = palette.primary
            val grid = palette.onSurfaceVariant.copy(alpha = 0.24f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val midY = h / 2f
                listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
                    drawLine(
                        color = if (frac == 0.5f) grid.copy(alpha = 0.8f) else grid,
                        start = Offset(0f, h * frac),
                        end = Offset(w, h * frac),
                        strokeWidth = if (frac == 0.5f) 1.5f else 1f,
                    )
                }
                val stepX = w / (bands.size - 1).toFloat()
                val pts = bands.mapIndexed { i, db ->
                    Offset(i * stepX, midY - (db.coerceIn(-12f, 12f) / 12f) * (h * 0.44f))
                }
                val path = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 0 until pts.lastIndex) {
                        val cx = (pts[i].x + pts[i + 1].x) / 2f
                        cubicTo(cx, pts[i].y, cx, pts[i + 1].y, pts[i + 1].x, pts[i + 1].y)
                    }
                }
                val fill = Path().apply {
                    addPath(path)
                    lineTo(pts.last().x, h)
                    lineTo(pts.first().x, h)
                    close()
                }
                val lineColor = if (settings.eqEnabled) accent else accent.copy(alpha = 0.35f)
                drawPath(fill, Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent)))
                drawPath(path, lineColor, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                pts.forEach { drawCircle(lineColor, radius = 3.5.dp.toPx(), center = it) }
            }
        }
    }

    item(key = "eq_sec_bands") { TvSettingsSectionHeader("10-Band Equalizer (±12 dB)") }
    itemsIndexed(bands, key = { idx, _ -> "eq_band_$idx" }, contentType = { _, _ -> "eq_band" }) { idx, db ->
        val rounded = (db * 2f).roundToInt() / 2f
        TvSettingsStepperRow(
            title = TV_EQ_BAND_LABELS[idx],
            valueLabel = if (rounded > 0f) "+%.1f dB".format(rounded) else "%.1f dB".format(rounded),
            onDecrement = {
                val updated = bands.toMutableList().apply { this[idx] = (this[idx] - 1f).coerceIn(-12f, 12f) }
                viewModel.updateSettings(eqEnabled = true, eqPreset = "Custom", eqBands = updated)
            },
            onIncrement = {
                val updated = bands.toMutableList().apply { this[idx] = (this[idx] + 1f).coerceIn(-12f, 12f) }
                viewModel.updateSettings(eqEnabled = true, eqPreset = "Custom", eqBands = updated)
            },
        )
    }

    item(key = "eq_sec_preamp") { TvSettingsSectionHeader("Preamp & Protection") }
    item(key = "eq_preamp") {
        TvSettingsStepperRow(
            title = "Preamp",
            valueLabel = "%.1f dB".format(settings.eqPreampDb),
            onDecrement = { viewModel.updateSettings(eqPreampDb = (settings.eqPreampDb - 1f).coerceIn(-12f, 6f)) },
            onIncrement = { viewModel.updateSettings(eqPreampDb = (settings.eqPreampDb + 1f).coerceIn(-12f, 6f)) },
        )
    }
    item(key = "eq_auto_preamp") {
        TvSettingsToggleRow(
            title = "Auto Preamp Headroom",
            subtitle = "Reduce gain automatically when boosting bands to prevent clipping",
            checked = settings.eqAutoPreamp,
            onToggle = { viewModel.updateSettings(eqAutoPreamp = !settings.eqAutoPreamp) },
        )
    }
    item(key = "eq_limiter") {
        TvSettingsToggleRow(
            title = "Soft Limiter",
            subtitle = "Transparent peak limiter at output stage",
            checked = settings.eqLimiterEnabled,
            onToggle = { viewModel.updateSettings(eqLimiterEnabled = !settings.eqLimiterEnabled) },
        )
    }
    if (settings.eqLimiterEnabled) {
        item(key = "eq_lim_ceil") {
            TvSettingsStepperRow(
                title = "Limiter Ceiling",
                valueLabel = "%.1f dB".format(settings.eqLimiterCeilingDb),
                onDecrement = { viewModel.updateSettings(eqLimiterCeilingDb = (settings.eqLimiterCeilingDb - 0.5f).coerceIn(-6f, -0.1f)) },
                onIncrement = { viewModel.updateSettings(eqLimiterCeilingDb = (settings.eqLimiterCeilingDb + 0.5f).coerceIn(-6f, -0.1f)) },
            )
        }
    }
    item(key = "eq_q") {
        TvSettingsStepperRow(
            title = "Band Q Factor",
            valueLabel = "%.2f".format(settings.eqBandQ),
            onDecrement = { viewModel.updateSettings(eqBandQ = (settings.eqBandQ - 0.2f).coerceIn(0.4f, 4.0f)) },
            onIncrement = { viewModel.updateSettings(eqBandQ = (settings.eqBandQ + 0.2f).coerceIn(0.4f, 4.0f)) },
        )
    }
    item(key = "eq_hpf") {
        TvSettingsStepperRow(
            title = "Subsonic High-Pass Filter",
            valueLabel = if (settings.eqSubsonicHpfHz < 1f) "Off" else "${settings.eqSubsonicHpfHz.roundToInt()} Hz",
            onDecrement = { viewModel.updateSettings(eqSubsonicHpfHz = (settings.eqSubsonicHpfHz - 10f).coerceIn(0f, 80f)) },
            onIncrement = { viewModel.updateSettings(eqSubsonicHpfHz = (settings.eqSubsonicHpfHz + 10f).coerceIn(0f, 80f)) },
        )
    }

    item(key = "eq_sec_dsp") { TvSettingsSectionHeader("Tone & Spatial DSP") }
    item(key = "eq_bass") {
        TvSettingsStepperRow(
            title = "Bass Boost",
            valueLabel = "${(settings.eqBassBoost * 100f).roundToInt()}%",
            onDecrement = { viewModel.updateSettings(eqBassBoost = (settings.eqBassBoost - 0.1f).coerceIn(0f, 1f)) },
            onIncrement = { viewModel.updateSettings(eqBassBoost = (settings.eqBassBoost + 0.1f).coerceIn(0f, 1f)) },
        )
    }
    item(key = "eq_clarity") {
        TvSettingsStepperRow(
            title = "Clarity",
            valueLabel = "${(settings.eqClarity * 100f).roundToInt()}%",
            onDecrement = { viewModel.updateSettings(eqClarity = (settings.eqClarity - 0.1f).coerceIn(0f, 1f)) },
            onIncrement = { viewModel.updateSettings(eqClarity = (settings.eqClarity + 0.1f).coerceIn(0f, 1f)) },
        )
    }
    item(key = "eq_spatial") {
        TvSettingsStepperRow(
            title = "Spatializer",
            valueLabel = "${(settings.eqSpatializer * 100f).roundToInt()}%",
            onDecrement = { viewModel.updateSettings(eqSpatializer = (settings.eqSpatializer - 0.1f).coerceIn(0f, 1f)) },
            onIncrement = { viewModel.updateSettings(eqSpatializer = (settings.eqSpatializer + 0.1f).coerceIn(0f, 1f)) },
        )
    }
    item(key = "eq_crossfeed") {
        TvSettingsStepperRow(
            title = "Headphone Crossfeed",
            valueLabel = "${(settings.eqCrossfeed * 100f).roundToInt()}%",
            onDecrement = { viewModel.updateSettings(eqCrossfeed = (settings.eqCrossfeed - 0.1f).coerceIn(0f, 1f)) },
            onIncrement = { viewModel.updateSettings(eqCrossfeed = (settings.eqCrossfeed + 0.1f).coerceIn(0f, 1f)) },
        )
    }
    item(key = "eq_balance") {
        val balLabel = when {
            abs(settings.eqBalance) < 0.02f -> "Center"
            settings.eqBalance < 0f -> "L ${(abs(settings.eqBalance) * 100f).roundToInt()}%"
            else -> "R ${(settings.eqBalance * 100f).roundToInt()}%"
        }
        TvSettingsStepperRow(
            title = "Stereo Balance",
            valueLabel = balLabel,
            onDecrement = { viewModel.updateSettings(eqBalance = (settings.eqBalance - 0.1f).coerceIn(-1f, 1f)) },
            onIncrement = { viewModel.updateSettings(eqBalance = (settings.eqBalance + 0.1f).coerceIn(-1f, 1f)) },
        )
    }
    item(key = "eq_mono") {
        TvSettingsToggleRow(
            title = "Mono Downmix",
            subtitle = "Combine left and right stereo channels into mono",
            checked = settings.eqMonoDownmix,
            onToggle = { viewModel.updateSettings(eqMonoDownmix = !settings.eqMonoDownmix) },
        )
    }
    item(key = "eq_reset") {
        TvSettingsActionRow(
            title = "Reset Equalizer to Flat",
            subtitle = "Restore all bands, preamp, and DSP sliders to default",
            trailing = "Reset",
            onClick = {
                viewModel.updateSettings(
                    eqPreset = "Flat",
                    eqBands = List(10) { 0f },
                    eqPreampDb = 0f,
                    eqAutoPreamp = true,
                    eqLimiterEnabled = true,
                    eqLimiterCeilingDb = -0.5f,
                    eqBandQ = 1.41f,
                    eqBalance = 0f,
                    eqSubsonicHpfHz = 0f,
                    eqCrossfeed = 0f,
                    eqBassBoost = 0f,
                    eqBassFreqHz = 85f,
                    eqClarity = 0f,
                    eqClarityFreqHz = 3500f,
                    eqSpatializer = 0f,
                    eqMonoDownmix = false,
                )
            },
        )
    }
}

private fun LazyListScope.tvSettingsLyricsItems(
    settings: SettingsUi,
    viewModel: AmuseicViewModel,
    openPicker: (String, List<Pair<String, String>>, String, (String) -> Unit) -> Unit,
    openTextInput: (String, String, String, Boolean, (String) -> Unit) -> Unit,
) {
    item(key = "lyr_sec_read") { TvSettingsSectionHeader("Display & Reading") }
    item(key = "lyr_size") {
        TvSettingsStepperRow(
            title = "Lyrics Font Size",
            valueLabel = "${settings.lyricsFontSize} px",
            onDecrement = { viewModel.updateSettings(lyricsFontSize = (settings.lyricsFontSize - 2).coerceAtLeast(18)) },
            onIncrement = { viewModel.updateSettings(lyricsFontSize = (settings.lyricsFontSize + 2).coerceAtMost(46)) },
        )
    }
    item(key = "lyr_blur") {
        TvSettingsToggleRow(
            title = "Blur Inactive Lines",
            subtitle = "Softly blur lyrics lines that aren't currently active",
            checked = settings.lyricsBlurInactive,
            onToggle = { viewModel.updateSettings(lyricsBlurInactive = !settings.lyricsBlurInactive) },
        )
    }
    item(key = "lyr_relax") {
        TvSettingsToggleRow(
            title = "Relaxed Scroll",
            subtitle = "Smoother, gentler auto-scrolling between lines",
            checked = settings.lyricsRelaxScroll,
            onToggle = { viewModel.updateSettings(lyricsRelaxScroll = !settings.lyricsRelaxScroll) },
        )
    }
    item(key = "lyr_larger") {
        TvSettingsSegmentedRow(
            title = "Larger Text Mode",
            options = listOf("lyrics" to "Original", "romanization" to "Romanization"),
            selected = if (settings.lyricsLargerTextMode == "romanization") "romanization" else "lyrics",
            onSelect = { viewModel.updateSettings(lyricsLargerTextMode = it) },
        )
    }
    item(key = "lyr_off_rom") {
        TvSettingsToggleRow(
            title = "Offline Romanization",
            subtitle = "Generate pronunciation locally without network requests",
            checked = settings.lyricsOfflineRomanization,
            onToggle = { viewModel.updateSettings(lyricsOfflineRomanization = !settings.lyricsOfflineRomanization) },
        )
    }

    item(key = "lyr_sec_src") { TvSettingsSectionHeader("Sources & Cache") }
    item(key = "lyr_ext") {
        TvSettingsToggleRow(
            title = "External Lyrics",
            subtitle = "Fall back to external synced lyrics providers",
            checked = settings.lyricsExternalEnabled,
            onToggle = { viewModel.updateSettings(lyricsExternalEnabled = !settings.lyricsExternalEnabled) },
        )
    }
    if (settings.lyricsExternalEnabled) {
        item(key = "lyr_pref_ext") {
            TvSettingsToggleRow(
                title = "Prefer External Providers",
                subtitle = "Check external providers before Apple Music lyrics",
                checked = settings.lyricsPreferExternal,
                onToggle = { viewModel.updateSettings(lyricsPreferExternal = !settings.lyricsPreferExternal) },
            )
        }
        item(key = "lyr_unison") {
            TvSettingsToggleRow(
                title = "Prefer Unison Video Timing",
                subtitle = "Use Unison video timing when available",
                checked = settings.lyricsPreferUnisonVideo,
                onToggle = { viewModel.updateSettings(lyricsPreferUnisonVideo = !settings.lyricsPreferUnisonVideo) },
            )
        }
        val activeProviders = settings.lyricsProviderOrder
        items(LyricsProviders, key = { "lyr_prov_${it.first}" }, contentType = { "settings_toggle" }) { (key, label) ->
            val on = key in activeProviders
            TvSettingsToggleRow(
                title = "Provider: $label",
                subtitle = if (on) "Enabled" else "Disabled",
                checked = on,
                onToggle = {
                    val next = if (on) activeProviders.filter { it != key } else activeProviders + key
                    if (next.isNotEmpty()) viewModel.updateSettings(lyricsProviderOrder = next)
                },
            )
        }
        if ("customKpoe" in activeProviders || settings.lyricsCustomKpoeUrl.isNotBlank()) {
            item(key = "lyr_kpoe_url") {
                TvSettingsValueRow(
                    title = "Custom KPoe URL",
                    value = settings.lyricsCustomKpoeUrl.ifBlank { "Not set" },
                    onClick = {
                        openTextInput("Custom KPoe URL", "https://...", settings.lyricsCustomKpoeUrl, false) {
                            viewModel.updateSettings(lyricsCustomKpoeUrl = it.trim())
                        }
                    },
                )
            }
        }
        val activeSources = settings.lyricsSourceOrder.ifEmpty { listOf("lyricsplus", "qq") }
        items(KpoeSources, key = { "lyr_ksrc_${it.first}" }, contentType = { "settings_toggle" }) { (key, label) ->
            val on = key in activeSources
            TvSettingsToggleRow(
                title = "KPoe Source: $label",
                subtitle = if (on) "Enabled" else "Disabled",
                checked = on,
                onToggle = {
                    val next = if (on) activeSources.filter { it != key } else activeSources + key
                    if (next.isNotEmpty()) viewModel.updateSettings(lyricsSourceOrder = next)
                },
            )
        }
    }
    item(key = "lyr_cache") {
        TvSettingsSegmentedRow(
            title = "Lyrics Cache Strategy",
            options = listOf("aggressive" to "Aggressive", "moderate" to "Moderate", "none" to "None"),
            selected = settings.lyricsCacheStrategy,
            onSelect = { viewModel.updateSettings(lyricsCacheStrategy = it) },
        )
    }
    item(key = "lyr_clear") {
        TvSettingsActionRow(
            title = "Clear Lyrics Cache",
            subtitle = "Remove cached lyrics, translations, and romanizations",
            trailing = "Clear",
            onClick = { viewModel.clearLyricsCache() },
        )
    }

    item(key = "lyr_sec_tr") { TvSettingsSectionHeader("Translation & Romanization") }
    item(key = "lyr_tr_prov") {
        TvSettingsValueRow(
            title = "Translation Provider",
            value = lookupLabel(TranslationProviders, settings.lyricsTranslationProvider, "Google Translate"),
            onClick = {
                openPicker("Translation Provider", TranslationProviders, settings.lyricsTranslationProvider) {
                    viewModel.updateSettings(lyricsTranslationProvider = it)
                }
            },
        )
    }
    item(key = "lyr_ov_target") {
        TvSettingsToggleRow(
            title = "Override Translate Target",
            subtitle = "Translate lyrics to a specific language instead of app language",
            checked = settings.lyricsOverrideTranslateTarget,
            onToggle = { viewModel.updateSettings(lyricsOverrideTranslateTarget = !settings.lyricsOverrideTranslateTarget) },
        )
    }
    if (settings.lyricsOverrideTranslateTarget) {
        item(key = "lyr_target_lang") {
            TvSettingsValueRow(
                title = "Target Language",
                value = lookupLabel(TargetLanguages, settings.lyricsCustomTranslateTarget, "Auto"),
                onClick = {
                    openPicker("Target Language", TargetLanguages, settings.lyricsCustomTranslateTarget) {
                        viewModel.updateSettings(lyricsCustomTranslateTarget = it)
                    }
                },
            )
        }
    }
    item(key = "lyr_rom_prov") {
        TvSettingsValueRow(
            title = "Romanization Provider",
            value = lookupLabel(RomanizationProviders, settings.lyricsRomanizationProvider, "Offline"),
            onClick = {
                openPicker("Romanization Provider", RomanizationProviders, settings.lyricsRomanizationProvider) {
                    viewModel.updateSettings(lyricsRomanizationProvider = it)
                }
            },
        )
    }
    item(key = "lyr_script") {
        TvSettingsValueRow(
            title = "Transliteration Target Script",
            value = lookupLabel(TransliterationScripts, settings.lyricsTransliterationTargetScript, "Latin"),
            onClick = {
                openPicker("Transliteration Target Script", TransliterationScripts, settings.lyricsTransliterationTargetScript) {
                    viewModel.updateSettings(lyricsTransliterationTargetScript = it)
                }
            },
        )
    }
    if (settings.lyricsTranslationProvider == "gemini" || settings.lyricsRomanizationProvider == "gemini") {
        item(key = "lyr_gem_key") {
            TvSettingsValueRow(
                title = "Gemini API Key",
                value = if (settings.lyricsGeminiApiKey.isNotBlank()) "Configured" else "Not set",
                onClick = {
                    openTextInput("Gemini API Key", "AIza...", settings.lyricsGeminiApiKey, true) {
                        viewModel.updateSettings(lyricsGeminiApiKey = it.trim())
                    }
                },
            )
        }
        item(key = "lyr_gem_mod") {
            TvSettingsValueRow(
                title = "Gemini Model",
                value = settings.lyricsGeminiModel.ifBlank { "gemini-2.5-flash" },
                onClick = {
                    openPicker("Gemini Model", GeminiModels, settings.lyricsGeminiModel.ifBlank { "gemini-2.5-flash" }) {
                        viewModel.updateSettings(lyricsGeminiModel = it)
                    }
                },
            )
        }
        item(key = "lyr_gem_rmod") {
            TvSettingsValueRow(
                title = "Gemini Romanization Model",
                value = settings.lyricsGeminiRomanizationModel.ifBlank { "gemini-2.5-flash" },
                onClick = {
                    openPicker("Gemini Romanization Model", GeminiRomanizationModels, settings.lyricsGeminiRomanizationModel.ifBlank { "gemini-2.5-flash" }) {
                        viewModel.updateSettings(lyricsGeminiRomanizationModel = it)
                    }
                },
            )
        }
    }
    if (settings.lyricsTranslationProvider == "openrouter" || settings.lyricsRomanizationProvider == "openrouter") {
        item(key = "lyr_or_key") {
            TvSettingsValueRow(
                title = "OpenRouter API Key",
                value = if (settings.lyricsOpenRouterApiKey.isNotBlank()) "Configured" else "Not set",
                onClick = {
                    openTextInput("OpenRouter API Key", "sk-or-...", settings.lyricsOpenRouterApiKey, true) {
                        viewModel.updateSettings(lyricsOpenRouterApiKey = it.trim())
                    }
                },
            )
        }
        item(key = "lyr_or_mod") {
            TvSettingsValueRow(
                title = "OpenRouter Model",
                value = settings.lyricsOpenRouterModel.ifBlank { "google/gemini-2.0-flash-001" },
                onClick = {
                    openTextInput("OpenRouter Model", "google/gemini-2.0-flash-001", settings.lyricsOpenRouterModel, false) {
                        viewModel.updateSettings(lyricsOpenRouterModel = it.trim())
                    }
                },
            )
        }
    }
    if (settings.lyricsTranslationProvider == "deepl") {
        item(key = "lyr_dl_key") {
            TvSettingsValueRow(
                title = "DeepL API Key",
                value = if (settings.lyricsDeeplApiKey.isNotBlank()) "Configured" else "Not set",
                onClick = {
                    openTextInput("DeepL API Key", "Enter DeepL API key", settings.lyricsDeeplApiKey, true) {
                        viewModel.updateSettings(lyricsDeeplApiKey = it.trim())
                    }
                },
            )
        }
    }
}

private fun LazyListScope.tvSettingsAppearanceItems(
    settings: SettingsUi,
    viewModel: AmuseicViewModel,
) {
    item(key = "app_sec_theme") { TvSettingsSectionHeader("Theme") }
    item(key = "app_mode") {
        TvSettingsSegmentedRow(
            title = "Theme Mode",
            options = listOf("auto" to "System", "dark" to "Dark", "light" to "Light"),
            selected = settings.colorMode,
            onSelect = { viewModel.updateSettings(colorMode = it) },
        )
    }
    item(key = "app_accent") {
        val palette = LocalTvPalette.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(TvShapes.ListItem)
                .background(palette.surface)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Accent Color",
                style = MaterialTheme.typography.titleMedium,
                color = palette.onSurface,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AmuseicAccentPreset.entries.forEach { preset ->
                    val selected = settings.accentPreset.equals(preset.key, ignoreCase = true)
                    Surface(
                        onClick = { viewModel.updateSettings(accentPreset = preset.key) },
                        modifier = Modifier.size(36.dp),
                        shape = ClickableSurfaceDefaults.shape(CircleShape),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = preset.dark,
                            focusedContainerColor = preset.dark,
                            contentColor = Color.White,
                            focusedContentColor = Color.White,
                        ),
                        border = ClickableSurfaceDefaults.border(
                            border = if (selected) Border(BorderStroke(2.dp, palette.onSurface), shape = CircleShape) else Border.None,
                            focusedBorder = Border(BorderStroke(3.dp, palette.focusBorder), shape = CircleShape),
                        ),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.15f),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (selected) {
                                Icon(AmuseicIcons.Check, contentDescription = preset.label, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
    item(key = "app_art_dyn") {
        TvSettingsToggleRow(
            title = "Dynamic Color from Now Playing",
            subtitle = "Generate Material 3 accent and palette from the playing song's artwork",
            checked = settings.artworkDynamicColor,
            onToggle = { viewModel.setArtworkDynamicColor(!settings.artworkDynamicColor) },
        )
    }
    item(key = "app_dyn") {
        TvSettingsToggleRow(
            title = "Material You Dynamic Color",
            subtitle = "Match app colors to Android system wallpaper",
            checked = settings.dynamicColor,
            onToggle = { viewModel.setDynamicColor(!settings.dynamicColor) },
        )
    }

    item(key = "app_sec_fx") { TvSettingsSectionHeader("Visual Effects & Accessibility") }
    item(key = "app_tint") {
        TvSettingsToggleRow(
            title = "Ambient Page Tint",
            subtitle = "Tint album and playlist headers with artwork colors",
            checked = settings.ambientPageTint,
            onToggle = { viewModel.setAmbientPageTint(!settings.ambientPageTint) },
        )
    }
    item(key = "app_anim") {
        TvSettingsToggleRow(
            title = "Animated Artwork",
            subtitle = "Play animated album covers in Now Playing, Hero, and Details",
            checked = settings.animatedArt,
            onToggle = { viewModel.updateSettings(animatedArt = !settings.animatedArt) },
        )
    }
    item(key = "app_contrast") {
        TvSettingsToggleRow(
            title = "Increased Contrast",
            subtitle = "Stronger text and border contrast for living-room legibility",
            checked = settings.increasedContrast,
            onToggle = { viewModel.updateSettings(increasedContrast = !settings.increasedContrast) },
        )
    }
    item(key = "app_motion") {
        TvSettingsToggleRow(
            title = "Reduced Motion",
            subtitle = "Use static shader background and simpler transitions",
            checked = settings.reducedMotion,
            onToggle = { viewModel.updateSettings(reducedMotion = !settings.reducedMotion) },
        )
    }
}

private fun LazyListScope.tvSettingsIntegrationsItems(
    state: AmuseicUiState,
    viewModel: AmuseicViewModel,
    openTextInput: (String, String, String, Boolean, (String) -> Unit) -> Unit,
) {
    val s = state.settings
    item(key = "int_sec_lfm") { TvSettingsSectionHeader("Last.fm") }
    item(key = "int_lfm_en") {
        val status = buildString {
            append(state.integrationLastfmStatus)
            if (s.lastfmUsername.isNotBlank()) append(" • ${s.lastfmUsername}")
        }
        TvSettingsToggleRow(
            title = "Enable Last.fm",
            subtitle = status,
            checked = s.lastfmEnabled,
            onToggle = { viewModel.updateSettings(lastfmEnabled = !s.lastfmEnabled) },
        )
    }
    item(key = "int_lfm_key") {
        TvSettingsValueRow(
            title = "Last.fm API Key",
            value = if (s.lastfmApiKey.isNotBlank()) "Configured" else "Not set",
            onClick = {
                openTextInput("Last.fm API Key", "API Key", s.lastfmApiKey, true) {
                    viewModel.updateSettings(lastfmApiKey = it.trim())
                }
            },
        )
    }
    item(key = "int_lfm_sec") {
        TvSettingsValueRow(
            title = "Last.fm API Secret",
            value = if (s.lastfmApiSecret.isNotBlank()) "Configured" else "Not set",
            onClick = {
                openTextInput("Last.fm API Secret", "API Secret", s.lastfmApiSecret, true) {
                    viewModel.updateSettings(lastfmApiSecret = it.trim())
                }
            },
        )
    }
    if (s.lastfmApiKey.isNotBlank() && s.lastfmApiSecret.isNotBlank() && s.lastfmSessionKey.isBlank()) {
        if (state.lastfmPendingToken.isBlank()) {
            item(key = "int_lfm_start") {
                TvSettingsActionRow(
                    title = "Start Last.fm Authorization",
                    subtitle = "Request authorization token from Last.fm",
                    trailing = "Authorize",
                    onClick = { viewModel.startLastfmAuth(s.lastfmApiKey, s.lastfmApiSecret) },
                )
            }
        } else {
            item(key = "int_lfm_complete") {
                TvSettingsActionRow(
                    title = "Complete Last.fm Authorization",
                    subtitle = state.lastfmAuthUrl.ifBlank { "Approve in browser then press Complete" },
                    trailing = "Complete",
                    onClick = { viewModel.completeLastfmAuth(s.lastfmApiKey, s.lastfmApiSecret, state.lastfmPendingToken) },
                )
            }
        }
    }
    item(key = "int_lfm_pct") {
        TvSettingsSegmentedRow(
            title = "Last.fm Scrobble Threshold",
            options = listOf("50" to "50%", "75" to "75%", "90" to "90%"),
            selected = s.lastfmScrobblePercent.toString(),
            onSelect = { it.toIntOrNull()?.let { p -> viewModel.updateSettings(lastfmScrobblePercent = p) } },
        )
    }
    if (s.lastfmSessionKey.isNotBlank()) {
        item(key = "int_lfm_disc") {
            TvSettingsActionRow(
                title = "Disconnect Last.fm",
                subtitle = "Remove saved Last.fm session",
                trailing = "Disconnect",
                onClick = { viewModel.disconnectLastfm() },
            )
        }
    }

    item(key = "int_sec_lb") { TvSettingsSectionHeader("ListenBrainz") }
    item(key = "int_lb_en") {
        val status = buildString {
            append(state.integrationListenbrainzStatus)
            if (s.listenbrainzUsername.isNotBlank()) append(" • ${s.listenbrainzUsername}")
        }
        TvSettingsToggleRow(
            title = "Enable ListenBrainz",
            subtitle = status,
            checked = s.listenbrainzEnabled,
            onToggle = { viewModel.updateSettings(listenbrainzEnabled = !s.listenbrainzEnabled) },
        )
    }
    item(key = "int_lb_tok") {
        TvSettingsValueRow(
            title = "ListenBrainz User Token",
            value = if (s.listenbrainzUsername.isNotBlank()) s.listenbrainzUsername else "Set Token",
            onClick = {
                openTextInput("ListenBrainz Token", "Paste user token", s.listenbrainzToken, true) {
                    viewModel.validateListenbrainzToken(it)
                }
            },
        )
    }
    item(key = "int_lb_pct") {
        TvSettingsSegmentedRow(
            title = "ListenBrainz Scrobble Threshold",
            options = listOf("50" to "50%", "75" to "75%", "90" to "90%"),
            selected = s.listenbrainzScrobblePercent.toString(),
            onSelect = { it.toIntOrNull()?.let { p -> viewModel.updateSettings(listenbrainzScrobblePercent = p) } },
        )
    }
    if (s.listenbrainzUsername.isNotBlank()) {
        item(key = "int_lb_disc") {
            TvSettingsActionRow(
                title = "Disconnect ListenBrainz",
                subtitle = "Remove saved ListenBrainz token",
                trailing = "Disconnect",
                onClick = { viewModel.disconnectListenbrainz() },
            )
        }
    }

    item(key = "int_sec_wrap") { TvSettingsSectionHeader("Wrapper") }
    item(key = "int_wrap_en") {
        TvSettingsToggleRow(
            title = "Enable Wrapper",
            subtitle = "Use a custom AMuseic wrapper endpoint",
            checked = s.wrapperEnabled,
            onToggle = { viewModel.updateSettings(wrapperEnabled = !s.wrapperEnabled) },
        )
    }
    if (s.wrapperEnabled) {
        item(key = "int_wrap_url") {
            TvSettingsValueRow(
                title = "Wrapper URL",
                value = s.wrapperUrl.ifBlank { "Not set" },
                onClick = {
                    openTextInput("Wrapper URL", "https://...", s.wrapperUrl, false) {
                        viewModel.updateSettings(wrapperUrl = it.trim())
                    }
                },
            )
        }
    }
}

private fun LazyListScope.tvSettingsAdvancedItems(
    state: AmuseicUiState,
    viewModel: AmuseicViewModel,
    openPicker: (String, List<Pair<String, String>>, String, (String) -> Unit) -> Unit,
    openConfirm: (String, String, String, () -> Unit) -> Unit,
) {
    val s = state.settings
    item(key = "adv_sec_cache") { TvSettingsSectionHeader("Song Cache & Storage") }
    item(key = "adv_sc_en") {
        TvSettingsToggleRow(
            title = "Enable Song Cache",
            subtitle = "Cache recently played songs to reduce streaming data",
            checked = s.songCacheEnabled,
            onToggle = { viewModel.updateSettings(songCacheEnabled = !s.songCacheEnabled) },
        )
    }
    if (s.songCacheEnabled) {
        item(key = "adv_sc_max") {
            val limitOptions = SongCacheLimits.map { it.first.toString() to it.second }
            val currentLabel = SongCacheLimits.firstOrNull { it.first == s.songCacheMaxMb }?.second ?: "${s.songCacheMaxMb} MB"
            TvSettingsValueRow(
                title = "Song Cache Limit",
                value = currentLabel,
                onClick = {
                    openPicker("Song Cache Limit", limitOptions, s.songCacheMaxMb.toString()) {
                        it.toLongOrNull()?.let { mb -> viewModel.updateSettings(songCacheMaxMb = mb) }
                    }
                },
            )
        }
    }
    item(key = "adv_clr_song") {
        TvSettingsActionRow(
            title = "Clear Song Cache",
            subtitle = "Delete cached streaming audio segments",
            trailing = "Clear",
            onClick = { viewModel.clearSongCache() },
        )
    }
    item(key = "adv_clr_art") {
        TvSettingsActionRow(
            title = "Clear Artwork Cache",
            subtitle = "Clear cached animated and static artwork",
            trailing = "Clear",
            onClick = { viewModel.clearAnimatedArtworkCache() },
        )
    }
    item(key = "adv_clr_hist") {
        TvSettingsActionRow(
            title = "Clear Listening History",
            subtitle = "Clear local recently played queue history",
            trailing = "Clear",
            onClick = { viewModel.clearHistory() },
        )
    }

    item(key = "adv_sec_lib") { TvSettingsSectionHeader("Library & Offline") }
    item(key = "adv_sync") {
        TvSettingsActionRow(
            title = "Sync Library",
            subtitle = "Status: ${state.syncStage}",
            trailing = "Sync",
            onClick = { viewModel.requestLibrarySync() },
        )
    }
    item(key = "adv_resync") {
        TvSettingsActionRow(
            title = "Reset & Re-sync Library",
            subtitle = "Clear local library database and sync fresh from Apple Music",
            trailing = "Reset",
            onClick = {
                openConfirm(
                    "Reset & Re-sync Library?",
                    "This clears the local library cache and re-downloads your library metadata.",
                    "Reset & Re-sync",
                ) { viewModel.resetLibrarySync() }
            },
        )
    }
    item(key = "adv_lease") {
        TvSettingsActionRow(
            title = "Verify Offline Downloads",
            subtitle = if (state.downloadedTrackIds.isNotEmpty()) "${state.downloadedTrackIds.size} downloaded tracks" else "No offline downloads",
            trailing = "Verify",
            onClick = { viewModel.verifyOfflineLease() },
        )
    }
    item(key = "adv_rm_dl") {
        TvSettingsActionRow(
            title = "Remove All Downloads",
            subtitle = "Delete all offline tracks from this device",
            trailing = "Remove",
            onClick = {
                openConfirm(
                    "Remove All Downloads?",
                    "All downloaded tracks will be removed from device storage.",
                    "Remove All",
                ) { viewModel.clearAllOfflineDownloads() }
            },
        )
    }

    item(key = "adv_sec_reset") { TvSettingsSectionHeader("Reset") }
    item(key = "adv_reset_all") {
        TvSettingsActionRow(
            title = "Reset All Preferences",
            subtitle = "Restore all playback, lyrics, appearance, and integration settings",
            trailing = "Reset",
            onClick = {
                openConfirm(
                    "Reset All Preferences?",
                    "All settings will be restored to their default values.",
                    "Reset",
                ) { viewModel.resetSettingsDefaults() }
            },
        )
    }
}

@Composable
private fun TvSettingsSectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = LocalTvPalette.current.primary,
        modifier = Modifier.padding(top = 12.dp, bottom = 2.dp, start = 4.dp),
    )
}

@Composable
private fun TvSettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    ListItem(
        selected = checked,
        onClick = onToggle,
        headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null) },
        shape = ListItemDefaults.shape(TvShapes.ListItem),
        colors = tvListItemColors(selectedHighlight = false),
    )
}

@Composable
private fun TvSettingsValueRow(
    title: String,
    value: String,
    onClick: () -> Unit,
) {
    ListItem(
        selected = false,
        onClick = onClick,
        headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
        trailingContent = {
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        shape = ListItemDefaults.shape(TvShapes.ListItem),
        colors = tvListItemColors(),
    )
}

@Composable
private fun TvSettingsActionRow(
    title: String,
    subtitle: String,
    trailing: String,
    onClick: () -> Unit,
) {
    ListItem(
        selected = false,
        onClick = onClick,
        headlineContent = { Text(title, style = MaterialTheme.typography.titleMedium) },
        supportingContent = { Text(subtitle, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = { Text(trailing, style = MaterialTheme.typography.labelLarge) },
        shape = ListItemDefaults.shape(TvShapes.ListItem),
        colors = tvListItemColors(),
    )
}

@Composable
private fun TvSettingsStepperRow(
    title: String,
    valueLabel: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    val palette = LocalTvPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TvShapes.ListItem)
            .background(palette.surface)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onSurface,
            modifier = Modifier.weight(1f),
        )
        TvTonalButton(text = "−", onClick = onDecrement)
        Text(
            text = valueLabel,
            style = MaterialTheme.typography.labelLarge,
            color = palette.primary,
            modifier = Modifier.width(76.dp),
            maxLines = 1,
        )
        TvTonalButton(text = "+", onClick = onIncrement)
    }
}

@Composable
private fun TvSettingsSegmentedRow(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    val palette = LocalTvPalette.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(TvShapes.ListItem)
            .background(palette.surface)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = palette.onSurface,
        )
        Row(
            modifier = Modifier
                .clip(TvShapes.Pill)
                .background(palette.surfaceLow)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            options.forEach { (key, label) ->
                val isSel = key.equals(selected, ignoreCase = true)
                Surface(
                    onClick = { onSelect(key) },
                    shape = ClickableSurfaceDefaults.shape(
                        shape = TvShapes.Pill,
                        focusedShape = TvShapes.ButtonFocused,
                    ),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (isSel) palette.primary else Color.Transparent,
                        contentColor = if (isSel) palette.onPrimary else palette.onSurfaceVariant,
                        focusedContainerColor = palette.focusContainer,
                        focusedContentColor = palette.onFocusContainer,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun TvAccountMoreDialog(
    isAuthenticated: Boolean,
    userDisplayName: String,
    userHandle: String,
    userAvatarUrl: String,
    syncStage: String,
    onDismiss: () -> Unit,
    onOpenProfile: () -> Unit,
    onFindFriends: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit,
    onSyncLibrary: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    val palette = LocalTvPalette.current
    TvDialogContainer(onDismiss = onDismiss, width = 460.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (userAvatarUrl.isNotBlank()) {
                AsyncImage(
                    model = resizedArtworkUrl(userAvatarUrl, 192),
                    contentDescription = "Account",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(46.dp).clip(CircleShape),
                )
            } else {
                Icon(AmuseicIcons.Account, contentDescription = null, tint = palette.primary, modifier = Modifier.size(38.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isAuthenticated) userDisplayName.ifBlank { "Apple Music Account" } else "Not Signed In",
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (userHandle.isNotBlank()) {
                    Text(
                        text = "@${userHandle.trimStart('@')}",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.onSurfaceVariant,
                    )
                }
            }
        }

        val items = buildList {
            if (isAuthenticated) {
                add(Triple("View Profile", AmuseicIcons.Account, onOpenProfile))
                add(Triple("Find Friends", AmuseicIcons.FindFriends, onFindFriends))
                add(Triple(if (syncStage != "idle") "Syncing Library…" else "Sync Library", AmuseicIcons.Sync, onSyncLibrary))
                add(Triple("Sign Out", AmuseicIcons.SignOut, onSignOut))
            } else {
                add(Triple("Sign In to Apple Music", AmuseicIcons.Account, onSignIn))
            }
        }

        LazyColumn(
            modifier = Modifier.heightIn(max = 310.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(items, key = { it.first }, contentType = { "dialog_action" }) { (label, icon, action) ->
                ListItem(
                    selected = false,
                    onClick = {
                        onDismiss()
                        action()
                    },
                    headlineContent = { Text(label, style = MaterialTheme.typography.titleMedium) },
                    leadingContent = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    shape = ListItemDefaults.shape(TvShapes.ListItem),
                    colors = tvListItemColors(),
                )
            }
        }
    }
}

@Composable
fun TvTrackOptionsDialog(
    track: TrackUi,
    isDownloaded: Boolean,
    onDismiss: () -> Unit,
    onPlayNow: () -> Unit,
    onPlayNext: () -> Unit,
    onPlayLater: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleLibrary: () -> Unit,
    onToggleDownload: () -> Unit,
    onGoToAlbum: (() -> Unit)?,
    onGoToArtist: (() -> Unit)?,
    onViewCredits: (() -> Unit)?,
    onCreateStation: () -> Unit,
    onSuggestLess: () -> Unit,
) {
    val palette = LocalTvPalette.current
    TvDialogContainer(onDismiss = onDismiss, width = 480.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (track.artworkUrl.isNotBlank()) {
                AsyncImage(
                    model = resizedArtworkUrl(track.artworkUrl, 192),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(50.dp).clip(RoundedCornerShape(10.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val options = buildList {
            add(Triple("Play Now", AmuseicIcons.Play, onPlayNow))
            add(Triple("Play Next", AmuseicIcons.PlayNext, onPlayNext))
            add(Triple("Play Later", AmuseicIcons.PlayLater, onPlayLater))
            add(Triple("Add to Playlist", AmuseicIcons.AddToPlaylist, onAddToPlaylist))
            add(
                Triple(
                    if (track.isFavorited) "Remove Favorite" else "Favorite",
                    if (track.isFavorited) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
                    onToggleFavorite,
                ),
            )
            add(
                Triple(
                    if (track.inLibrary) "Remove from Library" else "Add to Library",
                    if (track.inLibrary) AmuseicIcons.Check else AmuseicIcons.AddToLibrary,
                    onToggleLibrary,
                ),
            )
            add(
                Triple(
                    if (isDownloaded) "Remove Download" else "Download for Offline",
                    if (isDownloaded) AmuseicIcons.Downloaded else AmuseicIcons.Download,
                    onToggleDownload,
                ),
            )
            if (onGoToAlbum != null) add(Triple("Go to Album", AmuseicIcons.Albums, onGoToAlbum))
            if (onGoToArtist != null) add(Triple("Go to Artist", AmuseicIcons.Artists, onGoToArtist))
            if (onViewCredits != null) add(Triple("View Credits", AmuseicIcons.Info, onViewCredits))
            add(Triple("Create Station", AmuseicIcons.RadioOutlined, onCreateStation))
            add(Triple("Suggest Less", AmuseicIcons.SuggestLess, onSuggestLess))
        }

        LazyColumn(
            modifier = Modifier.heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(options, key = { it.first }, contentType = { "dialog_action" }) { (label, icon, action) ->
                ListItem(
                    selected = false,
                    onClick = {
                        onDismiss()
                        action()
                    },
                    headlineContent = { Text(label, style = MaterialTheme.typography.titleMedium) },
                    leadingContent = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    shape = ListItemDefaults.shape(TvShapes.ListItem),
                    colors = tvListItemColors(),
                )
            }
        }
    }
}

@Composable
fun TvLockupOptionsDialog(
    item: LockupUi,
    isPinned: Boolean,
    onDismiss: () -> Unit,
    onOpen: (() -> Unit)?,
    onPlayNow: (() -> Unit)?,
    onShuffle: (() -> Unit)?,
    onPlayNext: (() -> Unit)?,
    onPlayLater: (() -> Unit)?,
    onAddToPlaylist: (() -> Unit)?,
    onToggleFavorite: (() -> Unit)?,
    onToggleLibrary: (() -> Unit)?,
    onTogglePin: (() -> Unit)?,
    onDownload: (() -> Unit)?,
    onCreateStation: (() -> Unit)?,
    onSuggestLess: (() -> Unit)?,
) {
    val palette = LocalTvPalette.current
    val isArtist = item.kind.equals("artists", ignoreCase = true) ||
        item.kind.equals("library-artists", ignoreCase = true)
    val artUrl = item.artworkUrl.ifBlank { item.heroArtworkUrl }

    TvDialogContainer(onDismiss = onDismiss, width = 480.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (artUrl.isNotBlank()) {
                AsyncImage(
                    model = resizedArtworkUrl(artUrl, 192),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(if (isArtist) CircleShape else RoundedCornerShape(10.dp)),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.subtitle.isNotBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        val options = buildList {
            if (onPlayNow != null) add(Triple("Play", AmuseicIcons.Play, onPlayNow))
            if (onShuffle != null) add(Triple("Shuffle", AmuseicIcons.Shuffle, onShuffle))
            if (onPlayNext != null) add(Triple("Play Next", AmuseicIcons.PlayNext, onPlayNext))
            if (onPlayLater != null) add(Triple("Play Later", AmuseicIcons.PlayLater, onPlayLater))
            if (onOpen != null) add(Triple("Open", AmuseicIcons.ChevronRight, onOpen))
            if (onAddToPlaylist != null) add(Triple("Add to Playlist", AmuseicIcons.AddToPlaylist, onAddToPlaylist))
            if (onToggleFavorite != null) {
                add(
                    Triple(
                        if (item.isFavorited) "Remove Favorite" else "Favorite",
                        if (item.isFavorited) AmuseicIcons.FavoriteFilled else AmuseicIcons.FavoriteOutlined,
                        onToggleFavorite,
                    ),
                )
            }
            if (onToggleLibrary != null) {
                add(
                    Triple(
                        if (item.inLibrary) "Remove from Library" else "Add to Library",
                        if (item.inLibrary) AmuseicIcons.Check else AmuseicIcons.AddToLibrary,
                        onToggleLibrary,
                    ),
                )
            }
            if (onTogglePin != null) {
                add(
                    Triple(
                        if (isPinned) "Unpin" else "Pin to Library",
                        if (isPinned) AmuseicIcons.PinFilled else AmuseicIcons.PinOutlined,
                        onTogglePin,
                    ),
                )
            }
            if (onDownload != null) add(Triple("Download for Offline", AmuseicIcons.Download, onDownload))
            if (onCreateStation != null) add(Triple("Create Station", AmuseicIcons.RadioOutlined, onCreateStation))
            if (onSuggestLess != null) add(Triple("Suggest Less", AmuseicIcons.SuggestLess, onSuggestLess))
        }

        LazyColumn(
            modifier = Modifier.heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(options, key = { it.first }, contentType = { "dialog_action" }) { (label, icon, action) ->
                ListItem(
                    selected = false,
                    onClick = {
                        onDismiss()
                        action()
                    },
                    headlineContent = { Text(label, style = MaterialTheme.typography.titleMedium) },
                    leadingContent = { Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    shape = ListItemDefaults.shape(TvShapes.ListItem),
                    colors = tvListItemColors(),
                )
            }
        }
    }
}

@Composable
fun TvPlaylistPickerDialog(
    playlists: List<LockupUi>,
    loading: Boolean,
    onSelectPlaylist: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalTvPalette.current
    TvDialogContainer(onDismiss = onDismiss, width = 480.dp) {
        Text("Add to Playlist", style = MaterialTheme.typography.headlineSmall, color = palette.onSurface)
        if (loading && playlists.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveLoadingIndicator(color = palette.primary, modifier = Modifier.size(24.dp))
                Text("Loading playlists…", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
            }
        } else if (playlists.isEmpty()) {
            Text("No playlists found in your library.", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(playlists, key = { "${it.id}_${it.title}" }, contentType = { "playlist_item" }) { pl ->
                    ListItem(
                        selected = false,
                        onClick = { onSelectPlaylist(pl.id) },
                        headlineContent = { Text(pl.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = if (pl.artworkUrl.isNotBlank()) {
                            {
                                AsyncImage(
                                    model = resizedArtworkUrl(pl.artworkUrl, 192),
                                    contentDescription = pl.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(7.dp)),
                                )
                            }
                        } else {
                            null
                        },
                        shape = ListItemDefaults.shape(TvShapes.ListItem),
                        colors = tvListItemColors(),
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TvOutlinedActionButton(text = "Cancel", onClick = onDismiss)
        }
    }
}

@Composable
fun TvFindFriendsDialog(
    query: String,
    results: List<SocialProfileResultUi>,
    loading: Boolean,
    onQueryChange: (String) -> Unit,
    onOpenProfile: (SocialProfileResultUi) -> Unit,
    onToggleFollow: (SocialProfileResultUi) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalTvPalette.current
    TvDialogContainer(onDismiss = onDismiss, width = 540.dp) {
        Text("Find Friends", style = MaterialTheme.typography.headlineSmall, color = palette.onSurface)
        TvDpadTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = "Search by name or @handle…",
            leadingIcon = AmuseicIcons.SearchOutlined,
        )
        if (loading) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ExpressiveLoadingIndicator(color = palette.primary, modifier = Modifier.size(24.dp))
                Text("Searching…", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
            }
        } else if (results.isEmpty() && query.isNotBlank()) {
            Text("No profiles found.", style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(results, key = { it.id }, contentType = { "profile_row" }) { profile ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ListItem(
                            selected = false,
                            onClick = { onOpenProfile(profile) },
                            modifier = Modifier.weight(1f),
                            headlineContent = { Text(profile.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = profile.handle.takeIf { it.isNotBlank() }?.let { h ->
                                { Text("@${h.trimStart('@')}", maxLines = 1) }
                            },
                            leadingContent = if (profile.artworkUrl.isNotBlank()) {
                                {
                                    AsyncImage(
                                        model = resizedArtworkUrl(profile.artworkUrl, 192),
                                        contentDescription = profile.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(36.dp).clip(CircleShape),
                                    )
                                }
                            } else {
                                null
                            },
                            shape = ListItemDefaults.shape(TvShapes.ListItem),
                            colors = tvListItemColors(),
                        )
                        TvTonalButton(
                            text = if (profile.isFollowing) "Following" else "Follow",
                            active = profile.isFollowing,
                            onClick = { onToggleFollow(profile) },
                        )
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TvOutlinedActionButton(text = "Close", onClick = onDismiss)
        }
    }
}

@Composable
fun TvMaxPinsDialog(onDismiss: () -> Unit) {
    val palette = LocalTvPalette.current
    TvDialogContainer(onDismiss = onDismiss, width = 460.dp) {
        Text("Maximum Pins Reached", style = MaterialTheme.typography.headlineSmall, color = palette.onSurface)
        Text(
            "You can pin up to 6 items in your library. Unpin an existing item before pinning a new one.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSurfaceVariant,
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TvPrimaryButton(text = "OK", onClick = onDismiss)
        }
    }
}

@Composable
fun TvArtistBioDialog(
    title: String,
    body: String,
    onDismiss: () -> Unit,
) {
    val palette = LocalTvPalette.current
    TvDialogContainer(onDismiss = onDismiss, width = 560.dp) {
        Text(text = title, style = MaterialTheme.typography.headlineSmall, color = palette.onSurface)
        LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
            item {
                Text(text = body, style = MaterialTheme.typography.bodyLarge, color = palette.onSurfaceVariant)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TvPrimaryButton(text = "Close", onClick = onDismiss)
        }
    }
}

@Composable
fun TvSleepTimerDialog(
    currentMinutes: Int?,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    val presets = listOf(
        null to "Off",
        15 to "15 Minutes",
        30 to "30 Minutes",
        45 to "45 Minutes",
        60 to "1 Hour",
        90 to "1 Hour 30 Min",
    )
    TvPickerDialog(
        title = "Sleep Timer",
        options = presets.map { (m, label) -> (m?.toString() ?: "off") to label },
        selectedKey = currentMinutes?.toString() ?: "off",
        onSelect = { key ->
            onSelect(key.toIntOrNull())
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
fun TvCastDialog(
    cast: CastStateUi,
    onScan: () -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onSetVolume: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalTvPalette.current
    TvDialogContainer(onDismiss = onDismiss, width = 520.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Cast & Speakers", style = MaterialTheme.typography.headlineSmall, color = palette.onSurface)
            TvTonalButton(text = if (cast.scanning) "Scanning…" else "Rescan", icon = AmuseicIcons.Refresh, onClick = onScan)
        }

        if (cast.active) {
            ListItem(
                selected = true,
                onClick = onDisconnect,
                headlineContent = { Text("Connected: ${cast.deviceName.ifBlank { cast.protocol }}") },
                supportingContent = { Text("Press to disconnect") },
                trailingContent = { Text("Disconnect") },
                shape = ListItemDefaults.shape(TvShapes.ListItem),
                colors = tvListItemColors(selectedHighlight = true),
            )
            TvSettingsStepperRow(
                title = "Cast Volume",
                valueLabel = "${(cast.volume * 100f).roundToInt()}%",
                onDecrement = { onSetVolume((cast.volume - 0.1f).coerceIn(0f, 1f)) },
                onIncrement = { onSetVolume((cast.volume + 0.1f).coerceIn(0f, 1f)) },
            )
        }

        if (cast.devices.isEmpty()) {
            Text(
                text = if (cast.scanning) "Searching for AirPlay / Chromecast / DLNA devices…" else "No devices found on your network.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.onSurfaceVariant,
            )
        } else {
            LazyColumn(
                modifier = Modifier.heightIn(max = 220.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(cast.devices, key = { it.id }, contentType = { "cast_device" }) { dev ->
                    ListItem(
                        selected = cast.active && cast.deviceId == dev.id,
                        onClick = { onConnect(dev.id) },
                        headlineContent = { Text(dev.name, style = MaterialTheme.typography.titleMedium) },
                        supportingContent = { Text("${dev.protocol.uppercase()} • ${dev.host}") },
                        shape = ListItemDefaults.shape(TvShapes.ListItem),
                        colors = tvListItemColors(selectedHighlight = true),
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TvPrimaryButton(text = "Close", onClick = onDismiss)
        }
    }
}

@Composable
private fun TvPickerDialog(
    title: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalTvPalette.current
    TvDialogContainer(onDismiss = onDismiss, width = 480.dp) {
        Text(text = title, style = MaterialTheme.typography.headlineSmall, color = palette.onSurface)
        LazyColumn(
            modifier = Modifier.heightIn(max = 320.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(options, key = { "${it.first}_${it.second}" }, contentType = { "picker_option" }) { (key, label) ->
                val isSel = key.equals(selectedKey, ignoreCase = true)
                ListItem(
                    selected = isSel,
                    onClick = { onSelect(key) },
                    headlineContent = { Text(label, style = MaterialTheme.typography.titleMedium) },
                    trailingContent = if (isSel) {
                        { Icon(AmuseicIcons.Check, contentDescription = "Selected", modifier = Modifier.size(18.dp)) }
                    } else {
                        null
                    },
                    shape = ListItemDefaults.shape(TvShapes.ListItem),
                    colors = tvListItemColors(selectedHighlight = true),
                )
            }
        }
    }
}

@Composable
private fun TvConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalTvPalette.current
    TvDialogContainer(onDismiss = onDismiss, width = 460.dp) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = palette.onSurface)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = palette.onSurfaceVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TvOutlinedActionButton(text = "Cancel", onClick = onDismiss)
            TvPrimaryButton(text = confirmLabel, onClick = onConfirm)
        }
    }
}

@Composable
private fun TvTextInputDialog(
    title: String,
    placeholder: String,
    initialValue: String,
    isSecret: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = LocalTvPalette.current
    var draft by remember(initialValue) { mutableStateOf(initialValue) }
    TvDialogContainer(onDismiss = onDismiss, width = 520.dp) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = palette.onSurface)
        TvDpadTextField(
            value = draft,
            onValueChange = { draft = it },
            placeholder = placeholder,
            isPassword = isSecret,
            onAction = { onSubmit(draft) },
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TvOutlinedActionButton(text = "Cancel", onClick = onDismiss)
            TvPrimaryButton(text = "Save", onClick = { onSubmit(draft) })
        }
    }
}

private enum class TvSignInMode { AppleAccount, UserToken }

@Composable
fun TvSignInDialog(
    state: AmuseicUiState,
    onDismiss: () -> Unit,
    onSignInAppleAccount: (String, String, String) -> Unit,
    onSubmit2fa: (String) -> Unit,
    onCancel2fa: () -> Unit,
    onImportToken: (String, String) -> Unit,
) {
    val palette = LocalTvPalette.current
    val busy = state.authBusy
    val needs2fa = state.authNeeds2fa
    val error = state.authError

    var mode by remember { mutableStateOf(TvSignInMode.AppleAccount) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var otpCode by remember { mutableStateOf("") }
    var userToken by remember { mutableStateOf("") }
    var storefront by remember { mutableStateOf("") }

    val emailFocusRequester = remember { FocusRequester() }
    val otpFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { emailFocusRequester.requestFocus() }
    }
    LaunchedEffect(needs2fa) {
        if (needs2fa) {
            runCatching { otpFocusRequester.requestFocus() }
        }
    }

    TvDialogContainer(
        onDismiss = {
            if (needs2fa) {
                otpCode = ""
                onCancel2fa()
            } else {
                onDismiss()
            }
        },
        width = 560.dp,
        scrollable = true,
    ) {
        Text(
            text = amuseicString(R.string.ase_web_platform_shared_ax_signin),
            style = MaterialTheme.typography.headlineSmall,
            color = palette.onSurface,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(TvShapes.Pill)
                .background(palette.surfaceHigh)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                TvSignInMode.AppleAccount to "Apple Account",
                TvSignInMode.UserToken to "Media User Token",
            ).forEach { (option, label) ->
                val selected = mode == option
                Surface(
                    onClick = {
                        if (!busy && !needs2fa) {
                            mode = option
                        }
                    },
                    enabled = !busy && !needs2fa,
                    modifier = Modifier.weight(1f),
                    shape = ClickableSurfaceDefaults.shape(
                        shape = TvShapes.Pill,
                        focusedShape = TvShapes.ButtonFocused,
                    ),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = if (selected) palette.primary else Color.Transparent,
                        contentColor = if (selected) palette.onPrimary else palette.onSurfaceVariant,
                        focusedContainerColor = palette.focusContainer,
                        focusedContentColor = palette.onFocusContainer,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
                    border = ClickableSurfaceDefaults.border(
                        focusedBorder = Border(
                            border = BorderStroke(2.dp, palette.focusBorder),
                            shape = TvShapes.ButtonFocused,
                        ),
                    ),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        if (mode == TvSignInMode.AppleAccount) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Email",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant,
                )
                TvDpadTextField(
                    value = email,
                    onValueChange = { email = it },
                    placeholder = "Email",
                    enabled = !busy && !needs2fa,
                    keyboardType = KeyboardType.Email,
                    imeAction = ImeAction.Next,
                    focusRequester = emailFocusRequester,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Password",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TvDpadTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "Password",
                        isPassword = !showPassword,
                        enabled = !busy && !needs2fa,
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                        onAction = {
                            if (!busy && email.isNotBlank() && password.isNotEmpty()) {
                                onSignInAppleAccount(email, password, otpCode)
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    TvExpressiveIconButton(
                        icon = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (showPassword) "Hide password" else "Show password",
                        onClick = { if (!busy && !needs2fa) showPassword = !showPassword },
                        size = 48.dp,
                        iconSize = 20.dp,
                    )
                }
            }

            AnimatedVisibility(visible = needs2fa) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter the 6-digit verification code sent to your Apple device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.onSurfaceVariant,
                    )
                    TvDpadTextField(
                        value = otpCode,
                        onValueChange = { value ->
                            otpCode = value.filter(Char::isDigit).take(6)
                        },
                        placeholder = "Verification Code",
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done,
                        focusRequester = otpFocusRequester,
                        onAction = {
                            if (otpCode.isNotBlank()) onSubmit2fa(otpCode)
                        },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvOutlinedActionButton(
                            text = amuseicString(R.string.ase_web_music_cancel),
                            onClick = {
                                otpCode = ""
                                onCancel2fa()
                            },
                        )
                        TvPrimaryButton(
                            text = "Verify",
                            enabled = otpCode.isNotBlank(),
                            onClick = { onSubmit2fa(otpCode) },
                        )
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Media User Token",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant,
                )
                TvDpadTextField(
                    value = userToken,
                    onValueChange = { userToken = it.replace("\n", "").replace("\r", "") },
                    placeholder = "Media User Token",
                    enabled = !busy,
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    imeAction = ImeAction.Next,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Storefront (optional, e.g. us, id)",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.onSurfaceVariant,
                )
                TvDpadTextField(
                    value = storefront,
                    onValueChange = { storefront = it.lowercase().take(4) },
                    placeholder = "Storefront (optional, e.g. us, id)",
                    enabled = !busy,
                    imeAction = ImeAction.Done,
                    onAction = {
                        if (!busy && userToken.isNotBlank()) {
                            onImportToken(userToken, storefront)
                        }
                    },
                )
            }
        }

        if (error.isNotBlank()) {
            Text(
                text = error,
                style = MaterialTheme.typography.bodySmall,
                color = palette.error,
            )
        }

        if (!needs2fa) {
            if (busy) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ExpressiveLoadingIndicator(
                        color = palette.primary,
                        modifier = Modifier.size(30.dp),
                    )
                    Text(
                        text = "Signing in…",
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.onSurfaceVariant,
                    )
                }
            } else {
                val canSubmit = when (mode) {
                    TvSignInMode.AppleAccount -> email.isNotBlank() && password.isNotEmpty()
                    TvSignInMode.UserToken -> userToken.isNotBlank()
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvOutlinedActionButton(
                        text = amuseicString(R.string.ase_web_music_cancel),
                        onClick = onDismiss,
                    )
                    TvPrimaryButton(
                        text = amuseicString(R.string.ase_web_platform_shared_ax_signin),
                        enabled = canSubmit,
                        onClick = {
                            if (mode == TvSignInMode.AppleAccount) {
                                onSignInAppleAccount(email, password, otpCode)
                            } else {
                                onImportToken(userToken, storefront)
                            }
                        },
                    )
                }
            }
        }
    }
}
