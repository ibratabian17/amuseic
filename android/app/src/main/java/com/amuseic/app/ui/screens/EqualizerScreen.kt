package com.amuseic.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.amuseic.app.R
import com.amuseic.app.bridge.AmuseicUiState
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.bridge.SettingsUi
import com.amuseic.app.tv.TvSettingsScreen
import com.amuseic.app.ui.amuseicString
import com.amuseic.app.ui.theme.LocalIsTv
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveSegmentedCard
import kotlin.math.abs
import kotlin.math.roundToInt

private val EqBandLabels = listOf("32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")

private val EqPresets: List<Pair<String, List<Float>>> = listOf(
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

data class EqPatch(
    val enabled: Boolean? = null,
    val preset: String? = null,
    val bands: List<Float>? = null,
    val preampDb: Float? = null,
    val autoPreamp: Boolean? = null,
    val limiterEnabled: Boolean? = null,
    val limiterCeilingDb: Float? = null,
    val bandQ: Float? = null,
    val balance: Float? = null,
    val subsonicHpfHz: Float? = null,
    val crossfeed: Float? = null,
    val bassBoost: Float? = null,
    val bassFreqHz: Float? = null,
    val clarity: Float? = null,
    val clarityFreqHz: Float? = null,
    val spatializer: Float? = null,
    val monoDownmix: Boolean? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerScreen(
    settings: SettingsUi,
    onUpdateEq: (EqPatch) -> Unit,
    onCollapseFractionChange: (Float) -> Unit = {},
    tvState: AmuseicUiState? = null,
    tvViewModel: AmuseicViewModel? = null,
    modifier: Modifier = Modifier,
) {
    if (LocalIsTv.current && tvState != null && tvViewModel != null) {
        TvSettingsScreen(
            state = tvState,
            viewModel = tvViewModel,
            initialCategory = "equalizer",
        )
        return
    }
    val scheme = MaterialTheme.colorScheme
    val bands = if (settings.eqBands.size == 10) settings.eqBands else List(10) { 0f }
    var showPresetPicker by remember { mutableStateOf(false) }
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

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background),
        contentPadding = PaddingValues(top = statusBarTop + 72.dp, bottom = navBarBottom + 184.dp, start = 16.dp, end = 16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                Text(
                    text = amuseicString(R.string.amuseic_settings_nav_equalizer),
                    style = MaterialTheme.typography.headlineLargeEmphasized,
                    color = scheme.onSurface,
                )
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                FilledTonalButton(
                    onClick = {
                        onUpdateEq(
                            EqPatch(
                                preset = "Flat",
                                bands = List(10) { 0f },
                                preampDb = 0f,
                                autoPreamp = true,
                                limiterEnabled = true,
                                limiterCeilingDb = -0.5f,
                                bandQ = 1.41f,
                                balance = 0f,
                                subsonicHpfHz = 0f,
                                crossfeed = 0f,
                                bassBoost = 0f,
                                bassFreqHz = 85f,
                                clarity = 0f,
                                clarityFreqHz = 3500f,
                                spatializer = 0f,
                                monoDownmix = false,
                            ),
                        )
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text("Reset", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }

        item {
            SettingsSegmentedSection(title = "Master") {
                ExpressiveSegmentedCard(
                    index = 0,
                    count = 2,
                    onClick = { onUpdateEq(EqPatch(enabled = !settings.eqEnabled)) },
                ) {
                    SettingsSwitchRowContent(
                        title = amuseicString(R.string.amuseic_settings_nav_equalizer),
                        subtitle = if (settings.eqEnabled) {
                            "Active · ${settings.eqPreset}"
                        } else {
                            amuseicString(R.string.ase_web_ipod_settings_value_off)
                        },
                        checked = settings.eqEnabled,
                        onCheckedChange = { enabled -> onUpdateEq(EqPatch(enabled = enabled)) },
                    )
                }
                ExpressiveSegmentedCard(
                    index = 1,
                    count = 2,
                    onClick = { showPresetPicker = true },
                ) {
                    SettingsNavRowContent(
                        icon = AmuseicIcons.Equalizer,
                        title = "Preset",
                        subtitle = settings.eqPreset,
                    )
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = scheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp),
            ) {
                EqFrequencyCurve(
                    bands = bands,
                    enabled = settings.eqEnabled,
                    accent = scheme.primary,
                    gridColor = scheme.onSurfaceVariant.copy(alpha = 0.22f),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 18.dp),
                )
            }
        }

        item {
            SettingsSegmentedSection(title = "10-Band Equalizer (±12 dB)") {
                bands.forEachIndexed { idx, db ->
                    val label = EqBandLabels[idx]
                    val sliderState = rememberSliderState(
                        value = ((db + 12f) / 24f).coerceIn(0f, 1f),
                    )
                    LaunchedEffect(db) {
                        sliderState.value = ((db + 12f) / 24f).coerceIn(0f, 1f)
                    }
                    ExpressiveSegmentedCard(index = idx, count = bands.size) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.width(34.dp),
                            )
                            Slider(
                                state = sliderState,
                                enabled = settings.eqEnabled,
                                onValueChange = { v ->
                                    val nextDb = ((v * 24f) - 12f).coerceIn(-12f, 12f)
                                    val updated = bands.toMutableList().apply { this[idx] = nextDb }
                                    onUpdateEq(EqPatch(preset = "Custom", bands = updated))
                                },
                                modifier = Modifier.weight(1f),
                            )
                            val rounded = (db * 2f).roundToInt() / 2f
                            Text(
                                text = if (rounded > 0f) "+%.1f".format(rounded) else "%.1f".format(rounded),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (settings.eqEnabled) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.5f),
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(40.dp),
                            )
                        }
                    }
                }
            }
        }

        item {
            val rowCount = if (settings.eqLimiterEnabled) 6 else 5
            SettingsSegmentedSection(title = "Preamp & Protection") {
                ExpressiveSegmentedCard(index = 0, count = rowCount) {
                    EqParamSliderRow(
                        title = "Preamp",
                        valueText = "%.1f dB".format(settings.eqPreampDb),
                        fraction = ((settings.eqPreampDb + 12f) / 18f).coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f ->
                            val db = (-12f + f * 18f).coerceIn(-12f, 6f)
                            onUpdateEq(EqPatch(preampDb = db))
                        },
                    )
                }
                ExpressiveSegmentedCard(
                    index = 1,
                    count = rowCount,
                    onClick = { onUpdateEq(EqPatch(autoPreamp = !settings.eqAutoPreamp)) },
                ) {
                    SettingsSwitchRowContent(
                        title = "Auto Preamp Headroom",
                        subtitle = "Automatically reduce gain when boosting bands to prevent clipping",
                        checked = settings.eqAutoPreamp,
                        onCheckedChange = { v -> onUpdateEq(EqPatch(autoPreamp = v)) },
                    )
                }
                ExpressiveSegmentedCard(
                    index = 2,
                    count = rowCount,
                    onClick = { onUpdateEq(EqPatch(limiterEnabled = !settings.eqLimiterEnabled)) },
                ) {
                    SettingsSwitchRowContent(
                        title = "Soft Limiter",
                        subtitle = "Transparent peak limiter at the output stage",
                        checked = settings.eqLimiterEnabled,
                        onCheckedChange = { v -> onUpdateEq(EqPatch(limiterEnabled = v)) },
                    )
                }
                if (settings.eqLimiterEnabled) {
                    ExpressiveSegmentedCard(index = 3, count = rowCount) {
                        EqParamSliderRow(
                            title = "Limiter Ceiling",
                            valueText = "%.1f dB".format(settings.eqLimiterCeilingDb),
                            fraction = ((settings.eqLimiterCeilingDb + 6f) / 5.9f).coerceIn(0f, 1f),
                            enabled = settings.eqEnabled,
                            onFractionChange = { f ->
                                val db = (-6.0f + f * 5.9f).coerceIn(-6.0f, -0.1f)
                                onUpdateEq(EqPatch(limiterCeilingDb = db))
                            },
                        )
                    }
                }
                ExpressiveSegmentedCard(index = rowCount - 2, count = rowCount) {
                    EqParamSliderRow(
                        title = "Band Q Factor",
                        valueText = "%.2f".format(settings.eqBandQ),
                        fraction = ((settings.eqBandQ - 0.4f) / 3.6f).coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f ->
                            val q = (0.4f + f * 3.6f).coerceIn(0.4f, 4.0f)
                            onUpdateEq(EqPatch(bandQ = q))
                        },
                    )
                }
                ExpressiveSegmentedCard(index = rowCount - 1, count = rowCount) {
                    EqParamSliderRow(
                        title = "Subsonic High-Pass Filter",
                        valueText = if (settings.eqSubsonicHpfHz < 1f) "Off" else "${settings.eqSubsonicHpfHz.roundToInt()} Hz",
                        fraction = (settings.eqSubsonicHpfHz / 80f).coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f ->
                            val hz = (f * 80f).coerceIn(0f, 80f)
                            onUpdateEq(EqPatch(subsonicHpfHz = if (hz < 1f) 0f else hz))
                        },
                    )
                }
            }
        }

        item {
            val balLabel = when {
                abs(settings.eqBalance) < 0.02f -> "Center"
                settings.eqBalance < 0f -> "L ${(abs(settings.eqBalance) * 100f).roundToInt()}%"
                else -> "R ${(settings.eqBalance * 100f).roundToInt()}%"
            }
            SettingsSegmentedSection(title = "Tone & Spatial DSP") {
                ExpressiveSegmentedCard(index = 0, count = 8) {
                    EqParamSliderRow(
                        title = "Bass Boost",
                        valueText = "${(settings.eqBassBoost * 100f).roundToInt()}%",
                        fraction = settings.eqBassBoost.coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f -> onUpdateEq(EqPatch(bassBoost = f.coerceIn(0f, 1f))) },
                    )
                }
                ExpressiveSegmentedCard(index = 1, count = 8) {
                    EqParamSliderRow(
                        title = "Bass Shelf Frequency",
                        valueText = "${settings.eqBassFreqHz.roundToInt()} Hz",
                        fraction = ((settings.eqBassFreqHz - 45f) / 135f).coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f ->
                            onUpdateEq(EqPatch(bassFreqHz = (45f + f * 135f).coerceIn(45f, 180f)))
                        },
                    )
                }
                ExpressiveSegmentedCard(index = 2, count = 8) {
                    EqParamSliderRow(
                        title = "Clarity",
                        valueText = "${(settings.eqClarity * 100f).roundToInt()}%",
                        fraction = settings.eqClarity.coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f -> onUpdateEq(EqPatch(clarity = f.coerceIn(0f, 1f))) },
                    )
                }
                ExpressiveSegmentedCard(index = 3, count = 8) {
                    EqParamSliderRow(
                        title = "Clarity Frequency",
                        valueText = "${settings.eqClarityFreqHz.roundToInt()} Hz",
                        fraction = ((settings.eqClarityFreqHz - 2000f) / 6000f).coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f ->
                            onUpdateEq(EqPatch(clarityFreqHz = (2000f + f * 6000f).coerceIn(2000f, 8000f)))
                        },
                    )
                }
                ExpressiveSegmentedCard(index = 4, count = 8) {
                    EqParamSliderRow(
                        title = "Spatializer",
                        valueText = "${(settings.eqSpatializer * 100f).roundToInt()}%",
                        fraction = settings.eqSpatializer.coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f -> onUpdateEq(EqPatch(spatializer = f.coerceIn(0f, 1f))) },
                    )
                }
                ExpressiveSegmentedCard(index = 5, count = 8) {
                    EqParamSliderRow(
                        title = "Headphone Crossfeed",
                        valueText = "${(settings.eqCrossfeed * 100f).roundToInt()}%",
                        fraction = settings.eqCrossfeed.coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f -> onUpdateEq(EqPatch(crossfeed = f.coerceIn(0f, 1f))) },
                    )
                }
                ExpressiveSegmentedCard(index = 6, count = 8) {
                    EqParamSliderRow(
                        title = "Stereo Balance",
                        valueText = balLabel,
                        fraction = ((settings.eqBalance + 1f) / 2f).coerceIn(0f, 1f),
                        enabled = settings.eqEnabled,
                        onFractionChange = { f ->
                            val raw = (f * 2f - 1f).coerceIn(-1f, 1f)
                            onUpdateEq(EqPatch(balance = if (abs(raw) < 0.03f) 0f else raw))
                        },
                    )
                }
                ExpressiveSegmentedCard(
                    index = 7,
                    count = 8,
                    onClick = { onUpdateEq(EqPatch(monoDownmix = !settings.eqMonoDownmix)) },
                ) {
                    SettingsSwitchRowContent(
                        title = "Mono Downmix",
                        subtitle = "Combine left and right stereo channels into mono",
                        checked = settings.eqMonoDownmix,
                        onCheckedChange = { mono -> onUpdateEq(EqPatch(monoDownmix = mono)) },
                    )
                }
            }
        }
    }

    if (showPresetPicker) {
        val pickerSheetState = rememberBottomSheetState(
            initialValue = SheetValue.Expanded,
            confirmValueChange = { it in setOf(SheetValue.Hidden, SheetValue.Expanded) },
        )
        ModalBottomSheet(
            onDismissRequest = { showPresetPicker = false },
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
                @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                Text(
                    text = "Equalizer preset",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = scheme.onSurface,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                )
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(EqPresets, key = { _, item -> item.first }) { idx, (name, presetBands) ->
                        val selected = settings.eqPreset.equals(name, ignoreCase = true)
                        ExpressiveSegmentedCard(
                            index = idx,
                            count = EqPresets.size,
                            containerColor = if (selected) scheme.primaryContainer else scheme.surfaceContainer,
                            onClick = {
                                onUpdateEq(EqPatch(enabled = true, preset = name, bands = presetBands))
                                showPresetPicker = false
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
                                    text = name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selected) {
                                    Icon(
                                        imageVector = AmuseicIcons.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = scheme.primary,
                                        modifier = Modifier.size(22.dp),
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

@Composable
private fun EqFrequencyCurve(
    bands: List<Float>,
    enabled: Boolean,
    accent: Color,
    gridColor: Color,
    modifier: Modifier = Modifier,
) {
    val lineColor = if (enabled) accent else accent.copy(alpha = 0.35f)
    val curvePath = remember { Path() }
    val fillPath = remember { Path() }
    val fillBrush = remember(lineColor) {
        Brush.verticalGradient(
            listOf(lineColor.copy(alpha = 0.30f), Color.Transparent),
        )
    }
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val midY = h / 2f

        listOf(0.25f, 0.5f, 0.75f).forEach { frac ->
            val y = h * frac
            drawLine(
                color = if (frac == 0.5f) gridColor.copy(alpha = 0.9f) else gridColor.copy(alpha = 0.45f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = if (frac == 0.5f) 1.5f else 1f,
            )
        }

        if (bands.size < 2) return@Canvas
        val stepX = w / (bands.size - 1).toFloat()
        val points = bands.mapIndexed { i, db ->
            val norm = (db.coerceIn(-12f, 12f) / 12f)
            Offset(i * stepX, midY - norm * (h * 0.44f))
        }

        curvePath.reset()
        curvePath.moveTo(points.first().x, points.first().y)
        for (i in 0 until points.lastIndex) {
            val p0 = points[i]
            val p1 = points[i + 1]
            val cx = (p0.x + p1.x) / 2f
            curvePath.cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
        }

        fillPath.reset()
        fillPath.addPath(curvePath)
        fillPath.lineTo(points.last().x, h)
        fillPath.lineTo(points.first().x, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = fillBrush,
        )
        drawPath(
            path = curvePath,
            color = lineColor,
            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round),
        )

        points.forEach { pt ->
            drawCircle(
                color = lineColor,
                radius = 4.dp.toPx(),
                center = pt,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EqParamSliderRow(
    title: String,
    valueText: String,
    fraction: Float,
    enabled: Boolean,
    onFractionChange: (Float) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val sliderState = rememberSliderState(value = fraction)
    LaunchedEffect(fraction) {
        sliderState.value = fraction
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) scheme.primary else scheme.onSurfaceVariant.copy(alpha = 0.5f),
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Slider(
            state = sliderState,
            enabled = enabled,
            onValueChange = onFractionChange,
        )
    }
}
