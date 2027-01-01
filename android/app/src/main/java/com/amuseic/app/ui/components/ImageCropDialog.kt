package com.amuseic.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ImageCropDialog(
    sourceUri: Uri,
    title: String,
    isCircular: Boolean,
    onDismiss: () -> Unit,
    onCropped: (Uri) -> Unit,
) {
    val context = LocalContext.current
    val colorScheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var bitmap by remember(sourceUri) { mutableStateOf<Bitmap?>(null) }
    var loadError by remember(sourceUri) { mutableStateOf("") }
    var cropping by remember { mutableStateOf(false) }

    var zoom by remember(sourceUri) { mutableFloatStateOf(1f) }
    var offsetX by remember(sourceUri) { mutableFloatStateOf(0f) }
    var offsetY by remember(sourceUri) { mutableFloatStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(sourceUri) {
        loadError = ""
        val decoded = withContext(Dispatchers.IO) {
            decodeSourceBitmap(context, sourceUri)
        }
        if (decoded == null) {
            loadError = "Unable to open selected image."
        } else {
            bitmap = decoded
        }
    }

    fun clampOffsets(nextZoom: Float, nextX: Float, nextY: Float): Pair<Float, Float> {
        val bmp = bitmap ?: return 0f to 0f
        val side = min(viewportSize.width, viewportSize.height).toFloat()
        if (side <= 0f || bmp.width <= 0 || bmp.height <= 0) return 0f to 0f
        val baseScale = max(side / bmp.width.toFloat(), side / bmp.height.toFloat())
        val effScale = baseScale * nextZoom
        val maxX = max(0f, (bmp.width * effScale - side) * 0.5f)
        val maxY = max(0f, (bmp.height * effScale - side) * 0.5f)
        return nextX.coerceIn(-maxX, maxX) to nextY.coerceIn(-maxY, maxY)
    }

    Dialog(
        onDismissRequest = { if (!cropping) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colorScheme.onSurface,
                    )
                    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                    TextButton(
                        onClick = {
                            zoom = 1f
                            offsetX = 0f
                            offsetY = 0f
                        },
                        shapes = ButtonDefaults.shapes(),
                        enabled = !cropping && bitmap != null && (zoom > 1.01f || offsetX != 0f || offsetY != 0f),
                    ) {
                        Text("Reset")
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(MaterialTheme.shapes.largeIncreased)
                        .background(Color(0xFF0E0E12))
                        .onSizeChanged { viewportSize = it }
                        .pointerInput(bitmap, viewportSize) {
                            detectTransformGestures { _, pan, gestureZoom, _ ->
                                val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                                val ratio = if (zoom > 0f) nextZoom / zoom else 1f
                                val rawX = offsetX * ratio + pan.x
                                val rawY = offsetY * ratio + pan.y
                                val (cx, cy) = clampOffsets(nextZoom, rawX, rawY)
                                zoom = nextZoom
                                offsetX = cx
                                offsetY = cy
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = bitmap
                    when {
                        loadError.isNotBlank() -> {
                            Text(
                                text = loadError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colorScheme.error,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                        bmp == null -> {
                            ExpressiveLoadingIndicator(
                                modifier = Modifier.size(44.dp),
                                contained = true,
                            )
                        }
                        else -> {
                            val side = min(viewportSize.width, viewportSize.height).toFloat()
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Crop preview",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = zoom
                                        scaleY = zoom
                                        translationX = offsetX
                                        translationY = offsetY
                                    },
                            )

                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
                            ) {
                                drawRect(color = Color.Black.copy(alpha = 0.56f))
                                if (isCircular) {
                                    val radius = size.minDimension * 0.48f
                                    drawCircle(
                                        color = Color.Transparent,
                                        radius = radius,
                                        center = center,
                                        blendMode = BlendMode.Clear,
                                    )
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.90f),
                                        radius = radius,
                                        center = center,
                                        style = Stroke(width = 2.dp.toPx()),
                                    )
                                } else {
                                    val inset = 2.dp.toPx()
                                    val frameSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                                    val corner = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                                    drawRoundRect(
                                        color = Color.Transparent,
                                        topLeft = Offset(inset, inset),
                                        size = frameSize,
                                        cornerRadius = corner,
                                        blendMode = BlendMode.Clear,
                                    )
                                    val thirdW = size.width / 3f
                                    val thirdH = size.height / 3f
                                    val gridColor = Color.White.copy(alpha = 0.24f)
                                    val strokePx = 1.dp.toPx()
                                    drawLine(gridColor, Offset(thirdW, 0f), Offset(thirdW, size.height), strokePx)
                                    drawLine(gridColor, Offset(thirdW * 2f, 0f), Offset(thirdW * 2f, size.height), strokePx)
                                    drawLine(gridColor, Offset(0f, thirdH), Offset(size.width, thirdH), strokePx)
                                    drawLine(gridColor, Offset(0f, thirdH * 2f), Offset(size.width, thirdH * 2f), strokePx)
                                    drawRoundRect(
                                        color = Color.White.copy(alpha = 0.85f),
                                        topLeft = Offset(inset, inset),
                                        size = frameSize,
                                        cornerRadius = corner,
                                        style = Stroke(width = 2.dp.toPx()),
                                    )
                                }
                            }
                            if (side <= 0f) {
                                Spacer(Modifier.height(1.dp))
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Zoom",
                            style = MaterialTheme.typography.labelMedium,
                            color = colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${(zoom * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = colorScheme.onSurface,
                        )
                    }
                    val zoomSliderState = rememberSliderState(
                        value = ((zoom - 1f) / 3f).coerceIn(0f, 1f),
                    )
                    LaunchedEffect(zoom) {
                        val target = ((zoom - 1f) / 3f).coerceIn(0f, 1f)
                        if (zoomSliderState.value != target) {
                            zoomSliderState.value = target
                        }
                    }
                    Slider(
                        state = zoomSliderState,
                        onValueChange = { frac ->
                            val nextZoom = 1f + frac.coerceIn(0f, 1f) * 3f
                            val ratio = if (zoom > 0f) nextZoom / zoom else 1f
                            val (cx, cy) = clampOffsets(nextZoom, offsetX * ratio, offsetY * ratio)
                            zoom = nextZoom
                            offsetX = cx
                            offsetY = cy
                        },
                        enabled = !cropping && bitmap != null,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !cropping,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Cancel")
                    }
                    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
                    Button(
                        onClick = {
                            val bmp = bitmap ?: return@Button
                            val side = min(viewportSize.width, viewportSize.height).toFloat()
                            if (side <= 0f) return@Button
                            cropping = true
                            scope.launch {
                                val outUri = withContext(Dispatchers.IO) {
                                    cropAndSaveBitmap(
                                        context = context,
                                        source = bmp,
                                        viewportSidePx = side,
                                        zoom = zoom,
                                        offsetX = offsetX,
                                        offsetY = offsetY,
                                        prefix = if (isCircular) "profile_crop" else "playlist_crop",
                                    )
                                }
                                cropping = false
                                if (outUri != null) {
                                    onCropped(outUri)
                                } else {
                                    loadError = "Failed to save cropped image."
                                }
                            }
                        },
                        enabled = !cropping && bitmap != null,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (cropping) {
                            ExpressiveLoadingIndicator(
                                color = colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        } else {
                            Text("Use Photo", style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }
                }
            }
        }
    }
}

private fun decodeSourceBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val maxDim = max(info.size.width, info.size.height)
            if (maxDim > 2048) {
                val scale = 2048f / maxDim.toFloat()
                decoder.setTargetSize(
                    max(1, (info.size.width * scale).roundToInt()),
                    max(1, (info.size.height * scale).roundToInt()),
                )
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val maxDim = max(bounds.outWidth, bounds.outHeight)
        var sample = 1
        while (maxDim / sample > 2048) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        }
    }
}.getOrNull()

private fun cropAndSaveBitmap(
    context: Context,
    source: Bitmap,
    viewportSidePx: Float,
    zoom: Float,
    offsetX: Float,
    offsetY: Float,
    prefix: String,
): Uri? = runCatching {
    val bw = source.width.toFloat()
    val bh = source.height.toFloat()
    val baseScale = max(viewportSidePx / bw, viewportSidePx / bh)
    val effScale = baseScale * zoom

    val centerX = bw * 0.5f - offsetX / effScale
    val centerY = bh * 0.5f - offsetY / effScale
    val cropSide = viewportSidePx / effScale

    val left = (centerX - cropSide * 0.5f).roundToInt().coerceIn(0, source.width - 1)
    val top = (centerY - cropSide * 0.5f).roundToInt().coerceIn(0, source.height - 1)
    val maxAvail = min(source.width - left, source.height - top)
    val side = cropSide.roundToInt().coerceIn(1, maxAvail)

    val cropped = Bitmap.createBitmap(source, left, top, side, side)
    val finalBmp = if (side > 1024) {
        Bitmap.createScaledBitmap(cropped, 1024, 1024, true).also {
            if (it !== cropped) cropped.recycle()
        }
    } else {
        cropped
    }

    val outDir = File(context.cacheDir, "amuseic_uploads").apply { mkdirs() }
    val outFile = File(outDir, "${prefix}_${System.currentTimeMillis()}.jpg")
    outFile.outputStream().use { os ->
        finalBmp.compress(Bitmap.CompressFormat.JPEG, 92, os)
    }
    if (finalBmp !== source) finalBmp.recycle()
    Uri.fromFile(outFile)
}.getOrNull()
