package com.amuseic.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.amuseic.app.bridge.CastStateUi

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CastPickerSheet(
    cast: CastStateUi,
    onDismiss: () -> Unit,
    onScan: () -> Unit,
    onConnectDevice: (String) -> Unit,
    onConnectManual: (protocol: String, host: String, port: Int, name: String) -> Unit,
    onDisconnect: () -> Unit,
    onSetVolume: (Float) -> Unit,
    castTvVisuals: Boolean = false,
    castTvPreset: String = "low_power",
    castTvBitrateKbps: Int = 2500,
    onUpdateCastTvSettings: (visuals: Boolean?, preset: String?, bitrateKbps: Int?) -> Unit = { _, _, _ -> },
) {
    val scheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        SheetValue.Hidden,
        setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    var showManual by remember { mutableStateOf(false) }
    var manualProtocol by remember { mutableStateOf("chromecast") }
    var manualHost by remember { mutableStateOf("") }
    var manualPort by remember { mutableStateOf("8009") }
    var manualName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (cast.active) AmuseicIcons.CastConnected else AmuseicIcons.Cast,
                        contentDescription = null,
                        tint = if (cast.active) scheme.primary else scheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                    Text(
                        text = "Cast & AirPlay",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = scheme.onSurface,
                    )
                }
                TextButton(
                    onClick = onScan,
                    enabled = !cast.scanning,
                    shapes = ButtonDefaults.shapes(),
                ) {
                    if (cast.scanning) {
                        ExpressiveLoadingIndicator(
                            modifier = Modifier.size(18.dp),
                            color = scheme.primary,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Scanning")
                    } else {
                        Icon(
                            imageVector = AmuseicIcons.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Rescan")
                    }
                }
            }

            if (cast.error.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = cast.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }

            if (cast.active) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = scheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cast.deviceName.ifBlank { "Connected Device" },
                                    style = MaterialTheme.typography.titleMediumEmphasized,
                                    color = scheme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Connected via ${formatCastProtocol(cast.protocol)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f),
                                )
                            }
                            OutlinedButton(
                                onClick = onDisconnect,
                                shapes = ButtonDefaults.shapes(),
                            ) {
                                Text("Disconnect")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (cast.volume <= 0.01f) {
                                    AmuseicIcons.VolumeMute
                                } else if (cast.volume < 0.5f) {
                                    AmuseicIcons.VolumeLow
                                } else {
                                    AmuseicIcons.VolumeHigh
                                },
                                contentDescription = "Cast volume",
                                tint = scheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                            Slider(
                                value = cast.volume,
                                onValueChange = onSetVolume,
                                valueRange = 0f..1f,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (cast.connecting) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ExpressiveLoadingIndicator(
                        modifier = Modifier.size(20.dp),
                        color = scheme.primary,
                    )
                    Text(
                        text = "Connecting to cast device...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            Text(
                text = "Available Devices",
                style = MaterialTheme.typography.labelLarge,
                color = scheme.onSurfaceVariant,
            )

            if (cast.devices.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = scheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (cast.scanning) {
                            "Searching for Chromecast, AirPlay, and DLNA devices on your network..."
                        } else {
                            "No cast devices found on your local network. Tap Rescan or connect manually by IP."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cast.devices.forEach { device ->
                        val isCurrent = cast.active && cast.deviceId == device.id
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isCurrent) scheme.secondaryContainer else scheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable(enabled = !cast.connecting && !isCurrent) {
                                    onConnectDevice(device.id)
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isCurrent) scheme.primary.copy(alpha = 0.16f)
                                            else scheme.surfaceContainerHighest,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (isCurrent) AmuseicIcons.CastConnected else AmuseicIcons.Cast,
                                        contentDescription = null,
                                        tint = if (isCurrent) scheme.primary else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = device.name,
                                        style = MaterialTheme.typography.bodyLargeEmphasized,
                                        color = scheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val detail = buildString {
                                        append(formatCastProtocol(device.protocol))
                                        if (device.model.isNotBlank()) {
                                            append(" · ")
                                            append(device.model)
                                        }
                                        if (device.host.isNotBlank()) {
                                            append(" · ")
                                            append(device.host)
                                            if (device.port > 0) append(":${device.port}")
                                        }
                                    }
                                    Text(
                                        text = detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isCurrent) {
                                    Icon(
                                        imageVector = AmuseicIcons.Check,
                                        contentDescription = "Connected",
                                        tint = scheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showManual = !showManual }
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Connect Manually by IP",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                )
                Icon(
                    imageVector = if (showManual) AmuseicIcons.ChevronUp else AmuseicIcons.ChevronDown,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }

            if (showManual) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = scheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ExpressiveConnectedButtonGroup(
                            options = listOf(
                                "chromecast" to "Chromecast",
                                "airplay" to "AirPlay",
                                "dlna" to "DLNA",
                            ),
                            selected = manualProtocol,
                            onSelect = { proto ->
                                manualProtocol = proto
                                manualPort = when (proto) {
                                    "airplay" -> "7000"
                                    "dlna" -> "1400"
                                    else -> "8009"
                                }
                            },
                            height = 38.dp,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = manualHost,
                                onValueChange = { manualHost = it },
                                label = { Text("Host / IP") },
                                singleLine = true,
                                modifier = Modifier.weight(1.6f),
                            )
                            OutlinedTextField(
                                value = manualPort,
                                onValueChange = { manualPort = it.filter(Char::isDigit) },
                                label = { Text("Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        OutlinedTextField(
                            value = manualName,
                            onValueChange = { manualName = it },
                            label = { Text("Display Name (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Button(
                            onClick = {
                                val portInt = manualPort.toIntOrNull() ?: when (manualProtocol) {
                                    "airplay" -> 7000
                                    "dlna" -> 1400
                                    else -> 8009
                                }
                                onConnectManual(manualProtocol, manualHost, portInt, manualName)
                            },
                            enabled = manualHost.isNotBlank() && !cast.connecting,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Connect")
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "TV Visuals (Chromecast)",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                            )
                            Text(
                                text = "Stream live artwork & lyrics canvas to TV",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        ExpressiveSwitch(
                            checked = castTvVisuals,
                            onCheckedChange = { onUpdateCastTvSettings(it, null, null) },
                        )
                    }
                    if (castTvVisuals) {
                        Text(
                            text = "Quality Preset",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                        ExpressiveConnectedButtonGroup(
                            options = listOf("low_power" to "720p Eco", "balanced" to "1080p", "high" to "1080p60"),
                            selected = castTvPreset,
                            onSelect = { key -> onUpdateCastTvSettings(null, key, null) },
                            height = 38.dp,
                        )
                        Text(
                            text = "Target Bitrate: $castTvBitrateKbps kbps",
                            style = MaterialTheme.typography.labelMedium,
                            color = scheme.onSurfaceVariant,
                        )
                        ExpressiveConnectedButtonGroup(
                            options = listOf(1500 to "1.5M", 2500 to "2.5M", 4500 to "4.5M", 6000 to "6.0M"),
                            selected = castTvBitrateKbps,
                            onSelect = { kbps -> onUpdateCastTvSettings(null, null, kbps) },
                            height = 38.dp,
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

private fun formatCastProtocol(protocol: String): String = when (protocol.lowercase()) {
    "chromecast", "cast" -> "Chromecast"
    "airplay" -> "AirPlay"
    "dlna" -> "DLNA"
    else -> protocol.ifBlank { "Cast" }
}
