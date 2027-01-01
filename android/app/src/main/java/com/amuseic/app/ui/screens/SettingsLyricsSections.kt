package com.amuseic.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.ui.components.ExpressiveConnectedButtonGroup
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import com.amuseic.app.ui.theme.AmuseicColors
import kotlin.math.roundToInt

internal fun LazyListScope.settingsLyricsSection(
    settings: SettingsUi,
    colors: AmuseicColors,
    onOpenCategory: (String) -> Unit,
    onLyricsFontSizeChange: (Int) -> Unit,
    onLyricsBlurInactiveChange: (Boolean) -> Unit,
    onLyricsRelaxScrollChange: (Boolean) -> Unit,
    onLyricsLargerTextModeChange: (String) -> Unit,
    onLyricsOfflineRomanizationChange: (Boolean) -> Unit,
) {
    item {
        SettingsPageHeader(title = "Lyrics")
    }
    item {
        SettingsSectionTitle("Text Size")
        SettingsSegmentedGroup(
            listOf {
                var fontDraft by remember(settings.lyricsFontSize) {
                    mutableStateOf(settings.lyricsFontSize.coerceIn(18, 36).toFloat())
                }
                SettingsSliderRowContent(
                    title = "Font Size",
                    valueLabel = "${fontDraft.roundToInt()} px",
                    value = fontDraft,
                    valueRange = 18f..36f,
                    steps = 17,
                    onValueChange = { fontDraft = it },
                    onValueChangeFinished = {
                        onLyricsFontSizeChange(fontDraft.roundToInt().coerceIn(18, 36))
                    },
                )
            },
        )
    }
    item {
        SettingsSectionTitle("Reading")
        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsSwitchRowContent(
                        title = "Blur Inactive Lines",
                        subtitle = "Softly blur lyrics lines that aren't currently active",
                        checked = settings.lyricsBlurInactive,
                        onCheckedChange = onLyricsBlurInactiveChange,
                    )
                },
                {
                    SettingsSwitchRowContent(
                        title = "Relaxed Scroll",
                        subtitle = "Smoother, gentler auto-scrolling between lines",
                        checked = settings.lyricsRelaxScroll,
                        onCheckedChange = onLyricsRelaxScrollChange,
                    )
                },
                {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Larger Text",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                        )
                        ExpressiveConnectedButtonGroup(
                            options = listOf("lyrics" to "Original", "romanization" to "Romanization"),
                            selected = if (settings.lyricsLargerTextMode == "romanization") "romanization" else "lyrics",
                            onSelect = onLyricsLargerTextModeChange,
                        )
                    }
                },
                {
                    SettingsSwitchRowContent(
                        title = "Offline Romanization",
                        subtitle = "Generate pronunciation locally without network requests",
                        checked = settings.lyricsOfflineRomanization,
                        onCheckedChange = onLyricsOfflineRomanizationChange,
                    )
                },
            ),
        )
    }
    item {
        SettingsSectionTitle("More")
        SettingsSegmentedGroup(
            listOf(
                {
                    SettingsNavRowContent(
                        title = "Sources",
                        subtitle = "External lyrics providers, order, and cache",
                        onClick = { onOpenCategory("lyrics/sources") },
                    )
                },
                {
                    SettingsNavRowContent(
                        title = "Translation",
                        subtitle = "Translation, romanization, scripts, and AI providers",
                        onClick = { onOpenCategory("lyrics/translation") },
                    )
                },
            ),
        )
    }
}

internal fun LazyListScope.settingsLyricsSourcesSection(
    settings: SettingsUi,
    colors: AmuseicColors,
    onLyricsExternalEnabledChange: (Boolean) -> Unit,
    onLyricsPreferExternalChange: (Boolean) -> Unit,
    onLyricsProviderOrderChange: (List<String>) -> Unit,
    onLyricsCustomKpoeUrlChange: (String) -> Unit,
    onLyricsPreferUnisonVideoChange: (Boolean) -> Unit,
    onLyricsSourceOrderChange: (List<String>) -> Unit,
    onLyricsCacheStrategyChange: (String) -> Unit,
    onClearLyricsCacheClick: () -> Unit,
) {
    item {
        SettingsPageHeader(
            title = "Lyrics Sources",
            subtitle = "Configure external lyrics providers, priority order, and caching.",
        )
    }
    item {
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsSwitchRowContent(
                        title = "External Lyrics",
                        subtitle = "Fall back to external synced lyrics providers",
                        checked = settings.lyricsExternalEnabled,
                        onCheckedChange = onLyricsExternalEnabledChange,
                    )
                }
                if (settings.lyricsExternalEnabled) {
                    add {
                        SettingsSwitchRowContent(
                            title = "Prefer External",
                            subtitle = "Check external providers before Apple Music lyrics",
                            checked = settings.lyricsPreferExternal,
                            onCheckedChange = onLyricsPreferExternalChange,
                        )
                    }
                    add {
                        SettingsSwitchRowContent(
                            title = "Prefer Unison Video",
                            subtitle = "Use Unison video timing when available",
                            checked = settings.lyricsPreferUnisonVideo,
                            onCheckedChange = onLyricsPreferUnisonVideoChange,
                        )
                    }
                }
            },
        )
    }
    if (settings.lyricsExternalEnabled) {
        item {
            SettingsSectionTitle("Provider Order")
            val activeOrder = settings.lyricsProviderOrder
            val allKeys = LyricsProviders.map { it.first }
            val orderedKeys = activeOrder.filter { it in allKeys } + allKeys.filter { it !in activeOrder }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                orderedKeys.forEachIndexed { idx, key ->
                    val enabled = key in activeOrder
                    ExpressiveSegmentedCard(index = idx, count = orderedKeys.size) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = enabled,
                                onCheckedChange = { checked ->
                                    val next = if (checked) {
                                        orderedKeys.filter { it in activeOrder || it == key }
                                    } else {
                                        activeOrder.filter { it != key }
                                    }
                                    if (next.isNotEmpty()) {
                                        onLyricsProviderOrderChange(next)
                                    }
                                },
                            )
                            Text(
                                text = lookupLabel(LyricsProviders, key),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (enabled) colors.systemPrimary else colors.systemSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                enabled = enabled && activeOrder.indexOf(key) > 0,
                                onClick = {
                                    val pos = activeOrder.indexOf(key)
                                    if (pos > 0) {
                                        val next = activeOrder.toMutableList()
                                        next.removeAt(pos)
                                        next.add(pos - 1, key)
                                        onLyricsProviderOrderChange(next)
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                            }
                            IconButton(
                                enabled = enabled && activeOrder.indexOf(key) in 0 until activeOrder.lastIndex,
                                onClick = {
                                    val pos = activeOrder.indexOf(key)
                                    if (pos in 0 until activeOrder.lastIndex) {
                                        val next = activeOrder.toMutableList()
                                        next.removeAt(pos)
                                        next.add(pos + 1, key)
                                        onLyricsProviderOrderChange(next)
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                            }
                        }
                    }
                }
            }
        }

        if ("customKpoe" in settings.lyricsProviderOrder || settings.lyricsCustomKpoeUrl.isNotBlank()) {
            item {
                SettingsSectionTitle("Custom KPoe")
                var customUrl by remember(settings.lyricsCustomKpoeUrl) {
                    mutableStateOf(settings.lyricsCustomKpoeUrl)
                }
                SettingsSegmentedGroup(
                    listOf {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = customUrl,
                                onValueChange = { customUrl = it },
                                label = { Text("Custom KPoe URL") },
                                placeholder = { Text("Enter custom KPoe endpoint URL") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                Button(onClick = { onLyricsCustomKpoeUrlChange(customUrl.trim()) }) {
                                    Text("Save")
                                }
                            }
                        }
                    },
                )
            }
        }

        item {
            SettingsSectionTitle("KPoe Source Order")
            val activeSources = settings.lyricsSourceOrder.ifEmpty { listOf("lyricsplus", "qq") }
            val allSources = KpoeSources.map { it.first }
            val orderedSources = activeSources.filter { it in allSources } + allSources.filter { it !in activeSources }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                orderedSources.forEachIndexed { idx, key ->
                    val enabled = key in activeSources
                    ExpressiveSegmentedCard(index = idx, count = orderedSources.size) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = enabled,
                                onCheckedChange = { checked ->
                                    val next = if (checked) {
                                        orderedSources.filter { it in activeSources || it == key }
                                    } else {
                                        activeSources.filter { it != key }
                                    }
                                    if (next.isNotEmpty()) {
                                        onLyricsSourceOrderChange(next)
                                    }
                                },
                            )
                            Text(
                                text = lookupLabel(KpoeSources, key),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (enabled) colors.systemPrimary else colors.systemSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                enabled = enabled && activeSources.indexOf(key) > 0,
                                onClick = {
                                    val pos = activeSources.indexOf(key)
                                    if (pos > 0) {
                                        val next = activeSources.toMutableList()
                                        next.removeAt(pos)
                                        next.add(pos - 1, key)
                                        onLyricsSourceOrderChange(next)
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up")
                            }
                            IconButton(
                                enabled = enabled && activeSources.indexOf(key) in 0 until activeSources.lastIndex,
                                onClick = {
                                    val pos = activeSources.indexOf(key)
                                    if (pos in 0 until activeSources.lastIndex) {
                                        val next = activeSources.toMutableList()
                                        next.removeAt(pos)
                                        next.add(pos + 1, key)
                                        onLyricsSourceOrderChange(next)
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down")
                            }
                        }
                    }
                }
            }
        }
    }
    item {
        SettingsSectionTitle("Cache")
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
                            text = "Cache Strategy",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.systemPrimary,
                        )
                        ExpressiveConnectedButtonGroup(
                            options = listOf("aggressive" to "Aggressive", "moderate" to "Moderate", "none" to "None"),
                            selected = settings.lyricsCacheStrategy,
                            onSelect = onLyricsCacheStrategyChange,
                        )
                    }
                },
                {
                    SettingsActionRowContent(
                        title = "Clear Lyrics Cache",
                        subtitle = "Remove cached lyrics, translations, and romanizations",
                        onClick = onClearLyricsCacheClick,
                    )
                },
            ),
        )
    }
}

internal fun LazyListScope.settingsLyricsTranslationSection(
    settings: SettingsUi,
    actions: SettingsSectionActions,
    onLyricsTranslationProviderChange: (String) -> Unit,
    onLyricsOverrideTranslateTargetChange: (Boolean) -> Unit,
    onLyricsCustomTranslateTargetChange: (String) -> Unit,
    onLyricsRomanizationProviderChange: (String) -> Unit,
    onLyricsTransliterationTargetScriptChange: (String) -> Unit,
    onLyricsGeminiApiKeyChange: (String) -> Unit,
    onLyricsGeminiModelChange: (String) -> Unit,
    onLyricsGeminiRomanizationModelChange: (String) -> Unit,
    onLyricsOpenRouterApiKeyChange: (String) -> Unit,
    onLyricsOpenRouterModelChange: (String) -> Unit,
    onLyricsDeeplApiKeyChange: (String) -> Unit,
    onLyricsOverrideGeminiPromptChange: (Boolean) -> Unit,
    onLyricsCustomGeminiPromptChange: (String) -> Unit,
    onLyricsOverrideGeminiRomanizePromptChange: (Boolean) -> Unit,
    onLyricsCustomGeminiRomanizePromptChange: (String) -> Unit,
) {
    val showGemini = settings.lyricsTranslationProvider == "gemini" ||
        settings.lyricsRomanizationProvider == "gemini" ||
        settings.lyricsTransliterationTargetScript != "latin"
    val showOpenRouter = settings.lyricsTranslationProvider == "openrouter" ||
        settings.lyricsRomanizationProvider == "openrouter" ||
        settings.lyricsTransliterationTargetScript != "latin"
    val showDeepL = settings.lyricsTranslationProvider == "deepl"
    val showAdvancedPrompts = settings.lyricsTranslationProvider in setOf("gemini", "openrouter") ||
        settings.lyricsRomanizationProvider in setOf("gemini", "openrouter")

    item {
        SettingsPageHeader(
            title = "Translation & Romanization",
            subtitle = "Configure translation providers, target language, and script.",
        )
    }
    item {
        SettingsSectionTitle("Providers & Language")
        SettingsSegmentedGroup(
            buildList {
                add {
                    SettingsValueRowContent(
                        title = "Translation Provider",
                        value = lookupLabel(TranslationProviders, settings.lyricsTranslationProvider, "Google Translate"),
                        onClick = {
                            actions.openPicker(
                                title = "Translation Provider",
                                options = TranslationProviders,
                                selected = settings.lyricsTranslationProvider,
                                onSelect = onLyricsTranslationProviderChange,
                            )
                        },
                    )
                }
                add {
                    SettingsSwitchRowContent(
                        title = "Override Translate Target",
                        subtitle = "Translate lyrics to a specific language instead of app language",
                        checked = settings.lyricsOverrideTranslateTarget,
                        onCheckedChange = onLyricsOverrideTranslateTargetChange,
                    )
                }
                if (settings.lyricsOverrideTranslateTarget) {
                    add {
                        SettingsValueRowContent(
                            title = "Target Language",
                            value = lookupLabel(TargetLanguages, settings.lyricsCustomTranslateTarget, "Auto"),
                            onClick = {
                                actions.openPicker(
                                    title = "Target Language",
                                    options = TargetLanguages,
                                    selected = settings.lyricsCustomTranslateTarget,
                                    onSelect = onLyricsCustomTranslateTargetChange,
                                )
                            },
                        )
                    }
                }
                add {
                    SettingsValueRowContent(
                        title = "Romanization Provider",
                        value = lookupLabel(RomanizationProviders, settings.lyricsRomanizationProvider, "Offline"),
                        onClick = {
                            actions.openPicker(
                                title = "Romanization Provider",
                                options = RomanizationProviders,
                                selected = settings.lyricsRomanizationProvider,
                                onSelect = onLyricsRomanizationProviderChange,
                            )
                        },
                    )
                }
                add {
                    SettingsValueRowContent(
                        title = "Transliteration Target Script",
                        value = lookupLabel(TransliterationScripts, settings.lyricsTransliterationTargetScript, "Latin"),
                        onClick = {
                            actions.openPicker(
                                title = "Transliteration Target Script",
                                options = TransliterationScripts,
                                selected = settings.lyricsTransliterationTargetScript,
                                onSelect = onLyricsTransliterationTargetScriptChange,
                            )
                        },
                    )
                }
            },
        )
    }

    if (showGemini) {
        item {
            SettingsSectionTitle("Gemini")
            var apiKey by remember(settings.lyricsGeminiApiKey) { mutableStateOf(settings.lyricsGeminiApiKey) }
            var showKey by remember { mutableStateOf(false) }
            SettingsSegmentedGroup(
                listOf(
                    {
                        SecretTextFieldRow(
                            label = "Gemini API Key",
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            visible = showKey,
                            onToggleVisible = { showKey = !showKey },
                            onSave = { onLyricsGeminiApiKeyChange(apiKey.trim()) },
                        )
                    },
                    {
                        SettingsValueRowContent(
                            title = "Gemini Model",
                            value = settings.lyricsGeminiModel.ifBlank { "gemini-2.5-flash" },
                            onClick = {
                                actions.openPicker(
                                    title = "Gemini Model",
                                    options = GeminiModels,
                                    selected = settings.lyricsGeminiModel.ifBlank { "gemini-2.5-flash" },
                                    onSelect = onLyricsGeminiModelChange,
                                )
                            },
                        )
                    },
                    {
                        SettingsValueRowContent(
                            title = "Gemini Romanization Model",
                            value = settings.lyricsGeminiRomanizationModel.ifBlank { "gemini-2.5-flash" },
                            onClick = {
                                actions.openPicker(
                                    title = "Gemini Romanization Model",
                                    options = GeminiRomanizationModels,
                                    selected = settings.lyricsGeminiRomanizationModel.ifBlank { "gemini-2.5-flash" },
                                    onSelect = onLyricsGeminiRomanizationModelChange,
                                )
                            },
                        )
                    },
                ),
            )
        }
    }

    if (showOpenRouter) {
        item {
            SettingsSectionTitle("OpenRouter")
            var apiKey by remember(settings.lyricsOpenRouterApiKey) { mutableStateOf(settings.lyricsOpenRouterApiKey) }
            var model by remember(settings.lyricsOpenRouterModel) { mutableStateOf(settings.lyricsOpenRouterModel) }
            var showKey by remember { mutableStateOf(false) }
            SettingsSegmentedGroup(
                listOf(
                    {
                        SecretTextFieldRow(
                            label = "OpenRouter API Key",
                            value = apiKey,
                            onValueChange = { apiKey = it },
                            visible = showKey,
                            onToggleVisible = { showKey = !showKey },
                            onSave = { onLyricsOpenRouterApiKeyChange(apiKey.trim()) },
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
                                value = model,
                                onValueChange = { model = it },
                                label = { Text("OpenRouter Model") },
                                placeholder = { Text("google/gemini-2.0-flash-001") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                Button(onClick = { onLyricsOpenRouterModelChange(model.trim()) }) {
                                    Text("Save")
                                }
                            }
                        }
                    },
                ),
            )
        }
    }

    if (showDeepL) {
        item {
            SettingsSectionTitle("DeepL")
            var apiKey by remember(settings.lyricsDeeplApiKey) { mutableStateOf(settings.lyricsDeeplApiKey) }
            var showKey by remember { mutableStateOf(false) }
            SettingsSegmentedGroup(
                listOf {
                    SecretTextFieldRow(
                        label = "DeepL API Key",
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        visible = showKey,
                        onToggleVisible = { showKey = !showKey },
                        onSave = { onLyricsDeeplApiKeyChange(apiKey.trim()) },
                    )
                },
            )
        }
    }

    if (showAdvancedPrompts) {
        item {
            var expanded by remember { mutableStateOf(false) }
            var customPrompt by remember(settings.lyricsCustomGeminiPrompt) {
                mutableStateOf(settings.lyricsCustomGeminiPrompt)
            }
            var customRomPrompt by remember(settings.lyricsCustomGeminiRomanizePrompt) {
                mutableStateOf(settings.lyricsCustomGeminiRomanizePrompt)
            }
            SettingsSectionTitle("Advanced Prompts")
            SettingsSegmentedGroup(
                listOf {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SettingsActionRowContent(
                            title = "Custom AI Prompts",
                            trailingText = if (expanded) "Hide" else "Show",
                            onClick = { expanded = !expanded },
                        )
                        AnimatedVisibility(visible = expanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                SettingsSwitchRowContent(
                                    title = "Override AI Prompt",
                                    checked = settings.lyricsOverrideGeminiPrompt,
                                    onCheckedChange = onLyricsOverrideGeminiPromptChange,
                                    horizontalPadding = 0.dp,
                                )
                                if (settings.lyricsOverrideGeminiPrompt) {
                                    OutlinedTextField(
                                        value = customPrompt,
                                        onValueChange = { customPrompt = it },
                                        label = { Text("Custom Translation Prompt") },
                                        minLines = 3,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        Button(onClick = { onLyricsCustomGeminiPromptChange(customPrompt) }) {
                                            Text("Save Prompt")
                                        }
                                    }
                                }
                                SettingsSwitchRowContent(
                                    title = "Override AI Romanize Prompt",
                                    checked = settings.lyricsOverrideGeminiRomanizePrompt,
                                    onCheckedChange = onLyricsOverrideGeminiRomanizePromptChange,
                                    horizontalPadding = 0.dp,
                                )
                                if (settings.lyricsOverrideGeminiRomanizePrompt) {
                                    OutlinedTextField(
                                        value = customRomPrompt,
                                        onValueChange = { customRomPrompt = it },
                                        label = { Text("Custom Romanization Prompt") },
                                        minLines = 3,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        Button(onClick = { onLyricsCustomGeminiRomanizePromptChange(customRomPrompt) }) {
                                            Text("Save Prompt")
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
}
