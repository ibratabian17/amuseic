package com.amuseic.app.crash

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.amuseic.app.MainActivity
import com.amuseic.app.tv.TvMainActivity
import com.amuseic.app.ui.theme.AmuseicTheme
import kotlinx.coroutines.delay
import java.io.File
import kotlin.system.exitProcess

class CrashActivity : ComponentActivity() {
    private var webServer: CrashWebServer? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val isTv = intent.getBooleanExtra(EXTRA_IS_TV, false) || CrashReporter.isTelevision(this)
        if (isTv) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            )
        }

        val reportPath = intent.getStringExtra(EXTRA_REPORT_PATH)
        val reportFile = reportPath?.let(::File)?.takeIf { it.exists() }
            ?: CrashReporter.latestCrashFile(this)
        val fullReport = runCatching { reportFile.readText(Charsets.UTF_8) }
            .getOrElse { "Crash log unavailable." }
        val summary = intent.getStringExtra(EXTRA_SUMMARY)?.takeIf { it.isNotBlank() }
            ?: fullReport.lineSequence().drop(1).firstOrNull()?.trim().orEmpty().ifBlank { "Unexpected error" }

        val serverUrl = if (isTv) {
            CrashWebServer(summary = summary, fullReport = fullReport).also { webServer = it }.start()
        } else {
            null
        }

        setContent {
            val useDark = if (isTv) true else isSystemInDarkTheme()
            AmuseicTheme(
                darkTheme = useDark,
                dynamicColor = !isTv,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    if (isTv) {
                        TvCrashScreen(
                            summary = summary,
                            fullReport = fullReport,
                            serverUrl = serverUrl,
                            onRestart = { restartApp(isTv = true) },
                            onClose = { closeCrashViewer() },
                        )
                    } else {
                        MobileCrashScreen(
                            summary = summary,
                            fullReport = fullReport,
                            onCopy = { copyToClipboard(fullReport) },
                            onShare = { shareReport(summary, fullReport) },
                            onRestart = { restartApp(isTv = false) },
                        )
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        webServer?.stop()
        webServer = null
        super.onDestroy()
    }

    private fun copyToClipboard(text: String) {
        val cm = getSystemService(CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("AMuseic Crash Log", text))
    }

    private fun shareReport(summary: String, report: String) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "AMuseic Crash: $summary")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        startActivity(Intent.createChooser(sendIntent, "Share crash log"))
    }

    private fun restartApp(isTv: Boolean) {
        webServer?.stop()
        webServer = null
        val target = if (isTv) TvMainActivity::class.java else MainActivity::class.java
        val launch = Intent(this, target).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        }
        startActivity(launch)
        finishAffinity()
        exitProcess(0)
    }

    private fun closeCrashViewer() {
        webServer?.stop()
        webServer = null
        finishAffinity()
        exitProcess(0)
    }

    companion object {
        const val EXTRA_REPORT_PATH = "amuseic_crash_report_path"
        const val EXTRA_SUMMARY = "amuseic_crash_summary"
        const val EXTRA_IS_TV = "amuseic_crash_is_tv"
    }
}

private data class CrashMetaPill(val label: String, val value: String)

private fun parseCrashMetadata(fullReport: String): List<CrashMetaPill> {
    val wanted = listOf("Type", "App", "Android", "Device")
    val found = LinkedHashMap<String, String>()
    for (line in fullReport.lineSequence().take(16)) {
        val colon = line.indexOf(':')
        if (colon <= 0) continue
        val key = line.substring(0, colon).trim()
        val value = line.substring(colon + 1).trim()
        if (key in wanted && value.isNotEmpty() && !found.containsKey(key)) {
            found[key] = value
        }
    }
    return wanted.mapNotNull { key -> found[key]?.let { CrashMetaPill(key, it) } }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun MobileCrashScreen(
    summary: String,
    fullReport: String,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onRestart: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val metadata = remember(fullReport) { parseCrashMetadata(fullReport) }
    val lineCount = remember(fullReport) { fullReport.lineSequence().count() }
    val heroShape = MaterialShapes.Cookie9Sided.toShape()

    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_200L)
            copied = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Expressive header: semantic error badge + emphasized headline + summary
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(heroShape)
                    .background(scheme.errorContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.BugReport,
                    contentDescription = null,
                    tint = scheme.onErrorContainer,
                    modifier = Modifier.size(28.dp),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "AMuseic stopped",
                    style = typography.headlineSmallEmphasized,
                    color = scheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = summary,
                    style = typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (metadata.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                metadata.take(3).forEach { pill ->
                    MetadataBadge(label = pill.label, value = pill.value)
                }
            }
        }

        // Diagnostic log surface — restrained, high-contrast reading container
        Surface(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge,
            color = scheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(scheme.surfaceContainerLow)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Diagnostic log",
                        style = typography.labelLargeEmphasized,
                        color = scheme.onSurface,
                    )
                    Text(
                        text = "$lineCount lines",
                        style = typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                    )
                }
                HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                val vScroll = rememberScrollState()
                val hScroll = rememberScrollState()
                SelectionContainer {
                    Text(
                        text = fullReport,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSurface,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(vScroll)
                            .horizontalScroll(hScroll)
                            .padding(16.dp),
                    )
                }
            }
        }

        // Clear action hierarchy: prominent primary recovery + secondary diagnostic actions
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onRestart,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Restart AMuseic",
                    style = typography.titleSmallEmphasized,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val copyBg by animateColorAsState(
                    targetValue = if (copied) scheme.primaryContainer else scheme.secondaryContainer,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "copyContainer",
                )
                val copyFg by animateColorAsState(
                    targetValue = if (copied) scheme.onPrimaryContainer else scheme.onSecondaryContainer,
                    animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "copyContent",
                )
                FilledTonalButton(
                    onClick = {
                        onCopy()
                        copied = true
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = copyBg,
                        contentColor = copyFg,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    AnimatedContent(
                        targetState = copied,
                        transitionSpec = {
                            (fadeIn() + scaleIn(initialScale = 0.88f)) togetherWith fadeOut()
                        },
                        label = "copyLabel",
                    ) { isCopied ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (isCopied) "Copied" else "Copy log",
                                style = typography.labelLargeEmphasized,
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onShare,
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Share",
                        style = typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun TvCrashScreen(
    summary: String,
    fullReport: String,
    serverUrl: String?,
    onRestart: () -> Unit,
    onClose: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val metadata = remember(fullReport) { parseCrashMetadata(fullReport) }
    val heroShape = MaterialShapes.Cookie9Sided.toShape()
    val restartFocus = remember { FocusRequester() }
    val qrMatrix = remember(serverUrl) {
        serverUrl?.let { QrCodeEncoder.encode(it) }
    }

    LaunchedEffect(Unit) {
        restartFocus.requestFocus()
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 52.dp, vertical = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left pane: Elevated tonal QR card for scanning from a phone
        Surface(
            modifier = Modifier.width(328.dp),
            shape = MaterialTheme.shapes.extraLargeIncreased,
            color = scheme.surfaceContainer,
            border = BorderStroke(1.dp, scheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (qrMatrix != null && serverUrl != null) {
                    Surface(
                        modifier = Modifier.size(224.dp),
                        shape = RoundedCornerShape(22.dp),
                        color = Color.White,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            QrCodeCanvas(
                                matrix = qrMatrix,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .aspectRatio(1f),
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.QrCode2,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Scan to open log",
                            style = typography.titleMediumEmphasized,
                            color = scheme.onSurface,
                        )
                    }

                    Surface(
                        shape = CircleShape,
                        color = scheme.primaryContainer,
                    ) {
                        Text(
                            text = serverUrl,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.5.sp,
                            color = scheme.onPrimaryContainer,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }

                    Text(
                        text = "Connect your phone to the same Wi-Fi network, then scan the QR code or open the address above.",
                        style = typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(heroShape)
                            .background(scheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WifiOff,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Text(
                        text = "Local server unavailable",
                        style = typography.titleMediumEmphasized,
                        color = scheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "No active Wi-Fi or Ethernet LAN IP was detected on this TV.",
                        style = typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        // Right pane: Error hero, metadata pills, log preview, and D-pad actions
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(heroShape)
                        .background(scheme.errorContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BugReport,
                        contentDescription = null,
                        tint = scheme.onErrorContainer,
                        modifier = Modifier.size(30.dp),
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "AMuseic stopped",
                        style = typography.headlineMediumEmphasized,
                        color = scheme.onBackground,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = summary,
                        style = typography.bodyLarge,
                        color = scheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (metadata.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    metadata.forEach { pill ->
                        MetadataBadge(label = pill.label, value = pill.value)
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                color = scheme.surfaceContainerLowest,
                border = BorderStroke(1.dp, scheme.outlineVariant),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.surfaceContainerLow)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Crash preview",
                            style = typography.labelLargeEmphasized,
                            color = scheme.onSurface,
                        )
                        if (serverUrl != null) {
                            Text(
                                text = "Full log available via QR",
                                style = typography.labelMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                    }
                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.6f))
                    Text(
                        text = fullReport.lineSequence().take(30).joinToString("\n"),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = scheme.onSurface,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvExpressiveActionButton(
                    label = "Restart AMuseic",
                    icon = Icons.Rounded.Refresh,
                    isPrimary = true,
                    onClick = onRestart,
                    modifier = Modifier.focusRequester(restartFocus),
                )
                TvExpressiveActionButton(
                    label = "Close",
                    icon = Icons.Rounded.Close,
                    isPrimary = false,
                    onClick = onClose,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TvExpressiveActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.05f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "tvButtonScale",
    )
    val focusBorder = if (focused) BorderStroke(2.5.dp, scheme.onBackground) else null

    val buttonModifier = modifier
        .height(54.dp)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .onFocusChanged { focused = it.isFocused }

    if (isPrimary) {
        Button(
            onClick = onClick,
            shapes = ButtonDefaults.shapes(),
            border = focusBorder,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
            modifier = buttonModifier,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
        }
    } else {
        FilledTonalButton(
            onClick = onClick,
            shapes = ButtonDefaults.shapes(),
            border = focusBorder,
            contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
            modifier = buttonModifier,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MetadataBadge(
    label: String,
    value: String,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = scheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmallEmphasized,
                color = scheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QrCodeCanvas(
    matrix: QrCodeEncoder.Matrix,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val count = matrix.size
        val cell = minOf(size.width, size.height) / count.toFloat()
        val offsetX = (size.width - cell * count) / 2f
        val offsetY = (size.height - cell * count) / 2f
        for (y in 0 until count) {
            for (x in 0 until count) {
                if (matrix[x, y]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(offsetX + x * cell, offsetY + y * cell),
                        size = Size(cell + 0.35f, cell + 0.35f),
                    )
                }
            }
        }
    }
}
