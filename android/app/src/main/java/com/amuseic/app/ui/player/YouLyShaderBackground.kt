package com.amuseic.app.ui.player

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.SurfaceTexture
import android.graphics.drawable.BitmapDrawable
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Build
import android.util.Log
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ErrorResult
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.amuseic.app.bridge.AmuseicEngineNative
import com.amuseic.app.ui.theme.LocalIsTv
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.ShortBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * OpenGL ES 3.0 dynamic shader background layered over a static blurred artwork fallback
 * (RenderEffect on API 31+, box-blur bitmap on API 26-30) so blur stays visible on cold start or reduced motion.
 */
@Composable
fun YouLyShaderBackground(
    artworkUrl: String?,
    fallbackColor: Color,
    isPlaying: Boolean,
    pinchEnabled: Boolean,
    reducedMotion: Boolean = false,
    active: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val lifecycleOwner = LocalLifecycleOwner.current
    val isTv = LocalIsTv.current
    // Full-screen 72.dp RenderEffect blur stalls low-end TV GPUs; use the lightweight 128x128 box-blur fallback on TV.
    val useRenderEffectBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isTv
    var glHasFrame by remember { mutableStateOf(false) }
    var softBlurredBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val controller = remember {
        YouLyShaderController(
            density = density,
            onFirstFrameRendered = { glHasFrame = true },
        )
    }

    LaunchedEffect(isPlaying, pinchEnabled, reducedMotion, fallbackColor, active) {
        controller.setActive(active)
        controller.updateParams(
            isPlaying = isPlaying && active,
            pinchEnabled = pinchEnabled,
            reducedMotion = reducedMotion,
            fallbackArgb = fallbackColor.toArgb(),
        )
    }

    LaunchedEffect(artworkUrl, useRenderEffectBlur, isTv, reducedMotion) {
        val bitmap = loadArtworkBitmap128(context, artworkUrl)
        if (bitmap != null && !bitmap.isRecycled) {
            val glCopy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
            controller.setArtworkBitmap(glCopy)
            if (!useRenderEffectBlur && (!isTv || reducedMotion)) {
                val blurred = withContext(Dispatchers.Default) {
                    fastBoxBlurCopy(bitmap, radius = 14)
                }
                val oldSoft = softBlurredBitmap
                softBlurredBitmap = blurred
                oldSoft?.takeIf { !it.isRecycled }?.recycle()
            }
            bitmap.recycle()
        } else {
            controller.setArtworkBitmap(null)
        }
    }

    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> controller.setLifecyclePaused(true)
                Lifecycle.Event.ON_RESUME -> controller.setLifecyclePaused(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.release()
            softBlurredBitmap?.takeIf { !it.isRecycled }?.recycle()
            softBlurredBitmap = null
        }
    }

    val glAlphaState = animateFloatAsState(
        targetValue = if (glHasFrame && !reducedMotion) 1f else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 450),
        label = "youlyGlAlpha",
    )
    val showStaticFallback by remember(reducedMotion, isTv) {
        derivedStateOf {
            if (isTv) reducedMotion else (reducedMotion || glAlphaState.value < 0.999f)
        }
    }

    val satColorFilter = remember {
        ColorFilter.colorMatrix(
            ColorMatrix().apply {
                setToSaturation(1.25f)
            },
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isTv && !reducedMotion) Color.Black else fallbackColor),
    ) {
        // Unmount the static blurred fallback once the opaque GL shader covers it (skipped on TV unless reducedMotion).
        if (showStaticFallback) {
            if (useRenderEffectBlur) {
                val blurImageRequest = remember(context, artworkUrl) {
                    ImageRequest.Builder(context)
                        .data(artworkUrl)
                        .size(ARTWORK_TEX_SIZE, ARTWORK_TEX_SIZE)
                        .build()
                }
                AsyncImage(
                    model = blurImageRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    colorFilter = satColorFilter,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.25f
                            scaleY = 1.25f
                        }
                        .blur(
                            radius = 72.dp,
                            edgeTreatment = BlurredEdgeTreatment.Rectangle,
                        ),
                )
            } else {
                val bmp = softBlurredBitmap
                if (bmp != null && !bmp.isRecycled) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter = satColorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.2f
                                scaleY = 1.2f
                            },
                    )
                } else if (!isTv) {
                    AsyncImage(
                        model = artworkUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color(0x4D14141C),
                            0.5f to Color(0x5C101018),
                            1f to Color(0x800C0C12),
                        ),
                    ),
            )
        }

        if (!reducedMotion) {
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        isOpaque = true
                        surfaceTextureListener = controller.surfaceTextureListener
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = glAlphaState.value },
            )
        }
    }
}

private fun fastBoxBlurCopy(source: Bitmap, radius: Int): Bitmap {
    val w = source.width
    val h = source.height
    val srcPixels = IntArray(w * h)
    val tmpPixels = IntArray(w * h)
    val outPixels = IntArray(w * h)
    source.getPixels(srcPixels, 0, w, 0, 0, w, h)

    fun blurHorizontal(input: IntArray, output: IntArray) {
        for (y in 0 until h) {
            val rowOffset = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            val div = radius * 2 + 1
            for (i in -radius..radius) {
                val p = input[rowOffset + i.coerceIn(0, w - 1)]
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (x in 0 until w) {
                output[rowOffset + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val pOut = input[rowOffset + (x - radius).coerceIn(0, w - 1)]
                val pIn = input[rowOffset + (x + radius + 1).coerceIn(0, w - 1)]
                rSum += ((pIn ushr 16) and 0xFF) - ((pOut ushr 16) and 0xFF)
                gSum += ((pIn ushr 8) and 0xFF) - ((pOut ushr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }

    fun blurVertical(input: IntArray, output: IntArray) {
        val div = radius * 2 + 1
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -radius..radius) {
                val p = input[i.coerceIn(0, h - 1) * w + x]
                rSum += (p ushr 16) and 0xFF
                gSum += (p ushr 8) and 0xFF
                bSum += p and 0xFF
            }
            for (y in 0 until h) {
                output[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val pOut = input[(y - radius).coerceIn(0, h - 1) * w + x]
                val pIn = input[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                rSum += ((pIn ushr 16) and 0xFF) - ((pOut ushr 16) and 0xFF)
                gSum += ((pIn ushr 8) and 0xFF) - ((pOut ushr 8) and 0xFF)
                bSum += (pIn and 0xFF) - (pOut and 0xFF)
            }
        }
    }

    // Two iterations approximate a smooth Gaussian blur
    blurHorizontal(srcPixels, tmpPixels)
    blurVertical(tmpPixels, outPixels)
    blurHorizontal(outPixels, tmpPixels)
    blurVertical(tmpPixels, outPixels)

    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    out.setPixels(outPixels, 0, w, 0, 0, w, h)
    return out
}

private suspend fun loadArtworkBitmap128(context: Context, artworkUrl: String?): Bitmap? {
    val url = artworkUrl?.trim().orEmpty()
    if (url.isEmpty()) return null
    return withContext(Dispatchers.IO) {
        try {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(ARTWORK_TEX_SIZE, ARTWORK_TEX_SIZE)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request)
            if (result is ErrorResult) {
                Log.w(TAG, "Coil failed to load shader artwork: $url", result.throwable)
                return@withContext null
            }
            val drawable = (result as? SuccessResult)?.drawable ?: return@withContext null

            // Always render into a fresh software ARGB_8888 128x128 bitmap so pixel upload
            // never depends on hardware bitmaps, Coil cache recycling, or GLUtils format quirks.
            val out = Bitmap.createBitmap(ARTWORK_TEX_SIZE, ARTWORK_TEX_SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val bmp = (drawable as? BitmapDrawable)?.bitmap
            if (bmp != null && !bmp.isRecycled && bmp.config != Bitmap.Config.HARDWARE) {
                val scaled = if (bmp.width == ARTWORK_TEX_SIZE && bmp.height == ARTWORK_TEX_SIZE) {
                    bmp
                } else {
                    Bitmap.createScaledBitmap(bmp, ARTWORK_TEX_SIZE, ARTWORK_TEX_SIZE, true)
                }
                canvas.drawBitmap(scaled, 0f, 0f, null)
                if (scaled !== bmp) scaled.recycle()
            } else {
                drawable.setBounds(0, 0, ARTWORK_TEX_SIZE, ARTWORK_TEX_SIZE)
                drawable.draw(canvas)
            }
            out
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load artwork for shader background", t)
            null
        }
    }
}

private class YouLyShaderController(
    private val density: Float,
    private val onFirstFrameRendered: () -> Unit,
) {
    private val lock = Object()
    @Volatile private var reportedFirstFrame: Boolean = false

    @Volatile private var isPlaying: Boolean = true
    @Volatile private var pinchEnabled: Boolean = false
    @Volatile private var reducedMotion: Boolean = false
    @Volatile private var fallbackArgb: Int = 0xFF1A1A22.toInt()
    @Volatile private var lifecyclePaused: Boolean = false
    @Volatile private var sheetActive: Boolean = true
    @Volatile private var viewportWidth: Int = 0
    @Volatile private var viewportHeight: Int = 0
    @Volatile private var viewportDirty: Boolean = true
    @Volatile private var stateDirty: Boolean = true

    private val pendingArtwork = AtomicReference<PendingArtwork?>(null)
    private var renderThread: RenderThread? = null

    val surfaceTextureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            synchronized(lock) {
                viewportWidth = width
                viewportHeight = height
                viewportDirty = true
                stateDirty = true
                stopThreadLocked()
                renderThread = RenderThread(surface).also { it.start() }
            }
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
            synchronized(lock) {
                viewportWidth = width
                viewportHeight = height
                viewportDirty = true
                stateDirty = true
                lock.notifyAll()
            }
        }

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            synchronized(lock) {
                stopThreadLocked()
            }
            return true
        }

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    }

    fun updateParams(
        isPlaying: Boolean,
        pinchEnabled: Boolean,
        reducedMotion: Boolean,
        fallbackArgb: Int,
    ) {
        synchronized(lock) {
            this.isPlaying = isPlaying
            this.pinchEnabled = pinchEnabled
            this.reducedMotion = reducedMotion
            this.fallbackArgb = fallbackArgb
            this.stateDirty = true
            lock.notifyAll()
        }
    }

    fun setArtworkBitmap(bitmap: Bitmap?) {
        val old = pendingArtwork.getAndSet(PendingArtwork(bitmap))
        old?.bitmap?.takeIf { !it.isRecycled }?.recycle()
        synchronized(lock) {
            stateDirty = true
            lock.notifyAll()
        }
    }

    fun setLifecyclePaused(paused: Boolean) {
        synchronized(lock) {
            lifecyclePaused = paused
            if (!paused) stateDirty = true
            lock.notifyAll()
        }
    }

    fun setActive(active: Boolean) {
        synchronized(lock) {
            sheetActive = active
            if (active) stateDirty = true
            lock.notifyAll()
        }
    }

    fun release() {
        synchronized(lock) {
            stopThreadLocked()
        }
        val leftover = pendingArtwork.getAndSet(null)
        leftover?.bitmap?.takeIf { !it.isRecycled }?.recycle()
    }

    private fun stopThreadLocked() {
        val t = renderThread ?: return
        renderThread = null
        t.requestStop()
        lock.notifyAll()
        try {
            t.join(500L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private class PendingArtwork(val bitmap: Bitmap?)

    private inner class RenderThread(
        private val surfaceTexture: SurfaceTexture,
    ) : Thread("YouLyShaderGL") {
        @Volatile private var running = true

        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        init {
            isDaemon = true
        }

        fun requestStop() {
            running = false
        }

        override fun run() {
            if (!initEgl()) {
                Log.e(TAG, "initEgl failed")
                cleanupEgl()
                return
            }
            val meshRenderer = YouLyMeshRenderer(density)
            if (!meshRenderer.init()) {
                Log.e(TAG, "YouLyMeshRenderer.init failed")
                meshRenderer.release()
                cleanupEgl()
                return
            }

            var lastFrameNs = System.nanoTime()
            try {
                while (running) {
                    var waitForWake = false
                    var w = 0
                    var h = 0
                    var dirtyVp = false
                    var playing = false
                    var pinch = false
                    var reduced = false
                    var fallback = 0
                    var pending: PendingArtwork? = null

                    synchronized(lock) {
                        while (running && (lifecyclePaused || !sheetActive)) {
                            try {
                                lock.wait(250L)
                            } catch (_: InterruptedException) {
                                return
                            }
                            lastFrameNs = System.nanoTime()
                        }
                        if (!running) return

                        w = viewportWidth
                        h = viewportHeight
                        dirtyVp = viewportDirty
                        viewportDirty = false
                        playing = isPlaying
                        pinch = pinchEnabled
                        reduced = reducedMotion
                        fallback = fallbackArgb
                        val wasStateDirty = stateDirty
                        stateDirty = false
                        pending = pendingArtwork.getAndSet(null)

                        if (pending == null && !wasStateDirty && !dirtyVp && !meshRenderer.needsContinuousRender(playing, pinch, reduced)) {
                            waitForWake = true
                        }
                    }

                    if (pending != null) {
                        meshRenderer.uploadArtwork(pending!!.bitmap, fallback)
                    }

                    if (waitForWake) {
                        synchronized(lock) {
                            if (running && !stateDirty && !viewportDirty && pendingArtwork.get() == null) {
                                try {
                                    lock.wait(250L)
                                } catch (_: InterruptedException) {
                                    return
                                }
                            }
                        }
                        lastFrameNs = System.nanoTime()
                        continue
                    }

                    if (w <= 0 || h <= 0) {
                        sleepQuietly(16L)
                        continue
                    }

                    val nowNs = System.nanoTime()
                    val dt = ((nowNs - lastFrameNs) / 1_000_000_000.0).toFloat().coerceIn(0.001f, 0.1f)
                    lastFrameNs = nowNs

                    if (dirtyVp) {
                        meshRenderer.resize(w, h, reduced)
                    }

                    meshRenderer.renderFrame(
                        dt = dt,
                        isPlaying = playing,
                        pinchEnabled = pinch,
                        reducedMotion = reduced,
                    )

                    if (!EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
                        val err = EGL14.eglGetError()
                        if (err == EGL14.EGL_CONTEXT_LOST) {
                            Log.w(TAG, "EGL context lost, stopping shader thread")
                            break
                        }
                    } else if (!reportedFirstFrame && meshRenderer.hasUploadedArtwork) {
                        reportedFirstFrame = true
                        onFirstFrameRendered()
                    }

                    val frameMs = (System.nanoTime() - nowNs) / 1_000_000L
                    val sleepMs = TARGET_FRAME_MS - frameMs
                    if (sleepMs > 1L) {
                        synchronized(lock) {
                            if (running && !stateDirty && !viewportDirty && pendingArtwork.get() == null) {
                                try {
                                    lock.wait(sleepMs)
                                } catch (_: InterruptedException) {
                                    return
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Unhandled error in YouLyShaderGL loop", t)
            } finally {
                meshRenderer.release()
                cleanupEgl()
            }
        }

        private fun sleepQuietly(ms: Long) {
            try {
                sleep(ms)
            } catch (_: InterruptedException) {
                running = false
            }
        }

        private fun initEgl(): Boolean {
            eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (eglDisplay == EGL14.EGL_NO_DISPLAY) return false

            val version = IntArray(2)
            if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) return false

            val configAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfigs = IntArray(1)
            var ok = EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
            if (!ok || numConfigs[0] <= 0) {
                configAttribs[9] = EGL14.EGL_OPENGL_ES2_BIT
                ok = EGL14.eglChooseConfig(eglDisplay, configAttribs, 0, configs, 0, 1, numConfigs, 0)
            }
            if (!ok || numConfigs[0] <= 0 || configs[0] == null) return false

            val contextAttribs = intArrayOf(
                EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
                EGL14.EGL_NONE,
            )
            eglContext = EGL14.eglCreateContext(eglDisplay, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (eglContext == EGL14.EGL_NO_CONTEXT) return false

            val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], surfaceTexture, surfaceAttribs, 0)
            if (eglSurface == EGL14.EGL_NO_SURFACE) return false

            return EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)
        }

        private fun cleanupEgl() {
            if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT,
                )
                if (eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface)
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                }
                EGL14.eglTerminate(eglDisplay)
            }
            eglSurface = EGL14.EGL_NO_SURFACE
            eglContext = EGL14.EGL_NO_CONTEXT
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }
}

private class YouLyMeshRenderer(private val density: Float) {
    private val presetIndex = Random.nextInt(5)

    private var rotateProgram = 0
    private var blurProgram = 0
    private var pinchProgram = 0

    private var quadVao = 0
    private var quadVbo = 0
    private var fsTriVao = 0
    private var fsTriVbo = 0
    private var meshVao = 0
    private var meshVbo = 0
    private var meshIbo = 0
    private var meshIndexCount = 0

    private var renderFbo = 0
    private var blurFbo = 0
    private var renderTex = 0
    private var blurTex = 0

    private var currentArtworkTex = 0
    private var previousArtworkTex = 0
    @Volatile var hasUploadedArtwork: Boolean = false
        private set

    private var uRotateModel = -1
    private var uRotateScrim = -1
    private var uRotatePrevious = -1
    private var uRotateArtwork = -1
    private var uRotateMix = -1
    private var uRotateContrast = -1
    private var uRotateSaturation = -1
    private var renderTargetsReady = false
    private var loggedGlError = false

    private var uBlurTexture = -1
    private var uBlurTexel = -1
    private var uBlurDir = -1
    private var uBlurSigma = -1
    private var uBlurRadius = -1

    private var uPinchBlurred = -1
    private var uPinchMix = -1
    private var uPinchWarpMix = -1
    private var uPinchWhiteScrim = -1
    private var uPinchBrightness = -1
    private var uPinchGrade = -1
    private var uPinchDitherStep = -1
    private var uPinchHueRotate = -1
    private var uPinchOpacity = -1

    private var surfaceW = 0
    private var surfaceH = 0
    private var scaledW = 0
    private var scaledH = 0
    private var blurW = 0
    private var blurH = 0
    private var activeLandscape: Boolean? = null
    private var activeReduced: Boolean? = null

    private var meshTime = 0f
    private var playSpeed = 1f
    private var pinchProgress = 0f
    private var artworkTransition = 1f
    private var blurRadius = 160f
    private var saturation = 2.4f
    private var stateInitialised = false

    private val audioEnergyBuf = FloatArray(4)
    private val spectrumLevels = FloatArray(4)
    private val spectrumSmoothed = FloatArray(4)
    private val spectrumPower = FloatArray(4)

    private val m4ScratchA = FloatArray(16)
    private val m4ScratchB = FloatArray(16)
    private val m4Rot = floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f,
    )
    private val m4Out = FloatArray(16)

    fun init(): Boolean {
        rotateProgram = compileProgram(MESH_ROTATE_VS, MESH_ROTATE_FS)
        blurProgram = compileProgram(MESH_FULLSCREEN_VS, MESH_BLUR_FS)
        pinchProgram = compileProgram(MESH_PINCH_VS, MESH_PINCH_FS)
        if (rotateProgram == 0 || blurProgram == 0 || pinchProgram == 0) {
            return false
        }

        uRotateModel = GLES30.glGetUniformLocation(rotateProgram, "uModel")
        uRotateScrim = GLES30.glGetUniformLocation(rotateProgram, "uScrim")
        uRotatePrevious = GLES30.glGetUniformLocation(rotateProgram, "uPrevious")
        uRotateArtwork = GLES30.glGetUniformLocation(rotateProgram, "uArtwork")
        uRotateMix = GLES30.glGetUniformLocation(rotateProgram, "uMix")
        uRotateContrast = GLES30.glGetUniformLocation(rotateProgram, "uContrast")
        uRotateSaturation = GLES30.glGetUniformLocation(rotateProgram, "uSaturation")

        uBlurTexture = GLES30.glGetUniformLocation(blurProgram, "uTexture")
        uBlurTexel = GLES30.glGetUniformLocation(blurProgram, "uTexel")
        uBlurDir = GLES30.glGetUniformLocation(blurProgram, "uDir")
        uBlurSigma = GLES30.glGetUniformLocation(blurProgram, "uSigma")
        uBlurRadius = GLES30.glGetUniformLocation(blurProgram, "uRadius")

        uPinchBlurred = GLES30.glGetUniformLocation(pinchProgram, "uBlurred")
        uPinchMix = GLES30.glGetUniformLocation(pinchProgram, "uPinchMix")
        uPinchWarpMix = GLES30.glGetUniformLocation(pinchProgram, "uWarpMix")
        uPinchWhiteScrim = GLES30.glGetUniformLocation(pinchProgram, "uWhiteScrim")
        uPinchBrightness = GLES30.glGetUniformLocation(pinchProgram, "uBrightness")
        uPinchGrade = GLES30.glGetUniformLocation(pinchProgram, "uGrade")
        uPinchDitherStep = GLES30.glGetUniformLocation(pinchProgram, "uDitherStep")
        uPinchHueRotate = GLES30.glGetUniformLocation(pinchProgram, "uHueRotate")
        uPinchOpacity = GLES30.glGetUniformLocation(pinchProgram, "uOpacity")

        GLES30.glUseProgram(rotateProgram)
        GLES30.glUniform1i(uRotatePrevious, 1)
        GLES30.glUniform1i(uRotateArtwork, 0)

        GLES30.glUseProgram(blurProgram)
        GLES30.glUniform1i(uBlurTexture, 0)

        GLES30.glUseProgram(pinchProgram)
        GLES30.glUniform1i(uPinchBlurred, 0)
        GLES30.glUniform1f(uPinchWhiteScrim, 0.1f)
        GLES30.glUniform1f(uPinchBrightness, 1.0f)
        GLES30.glUniform1f(uPinchGrade, 1.0f)
        GLES30.glUniform1f(uPinchDitherStep, 1.0f / 255.0f)
        GLES30.glUniform1f(uPinchHueRotate, 0.0f)
        GLES30.glUniform1f(uPinchOpacity, 1.0f)

        // VAOs & VBOs (explicit vertex attributes for every pass — zero empty-VAO driver quirks)
        val vaos = IntArray(3)
        GLES30.glGenVertexArrays(3, vaos, 0)
        quadVao = vaos[0]
        fsTriVao = vaos[1]
        meshVao = vaos[2]

        val bufs = IntArray(4)
        GLES30.glGenBuffers(4, bufs, 0)
        quadVbo = bufs[0]
        fsTriVbo = bufs[1]
        meshVbo = bufs[2]
        meshIbo = bufs[3]

        val quadData = floatArrayOf(
            -1f, -1f, 0f, 1f,
            -1f,  1f, 0f, 0f,
             1f,  1f, 1f, 0f,
            -1f, -1f, 0f, 1f,
             1f,  1f, 1f, 0f,
             1f, -1f, 1f, 1f,
        )
        val quadBuf = toFloatBuffer(quadData)
        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quadData.size * 4, quadBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 16, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 16, 8)
        GLES30.glBindVertexArray(0)

        val fsTriData = floatArrayOf(
            -1f, -1f,
             3f, -1f,
            -1f,  3f,
        )
        val fsTriBuf = toFloatBuffer(fsTriData)
        GLES30.glBindVertexArray(fsTriVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fsTriVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, fsTriData.size * 4, fsTriBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)

        GLES30.glBindVertexArray(meshVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, meshVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 24, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 24, 8)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, 24, 16)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, meshIbo)
        GLES30.glBindVertexArray(0)

        // FBOs & render textures (color attachments are bound in allocateRenderTargets
        // AFTER glTexImage2D allocates storage so drivers never cache an incomplete FBO)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        val fbos = IntArray(2)
        GLES30.glGenFramebuffers(2, fbos, 0)
        renderFbo = fbos[0]
        blurFbo = fbos[1]

        val texs = IntArray(2)
        GLES30.glGenTextures(2, texs, 0)
        renderTex = texs[0]
        blurTex = texs[1]
        configureLinearClampTex(renderTex)
        configureLinearClampTex(blurTex)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

        currentArtworkTex = createSolidTexture(0xFF1E1E28.toInt())
        previousArtworkTex = createSolidTexture(0xFF1E1E28.toInt())

        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        return true
    }

    fun resize(width: Int, height: Int, reducedMotion: Boolean) {
        if (width <= 0 || height <= 0) return
        val scale = if (reducedMotion) MESH_RENDER_SCALE_LIGHTWEIGHT else MESH_RENDER_SCALE
        val cw = max(1, (width * scale).roundToInt())
        val ch = max(1, (height * scale).roundToInt())
        val rw = max(1, cw / MESH_BLUR_DOWNSAMPLE)
        val rh = max(1, ch / MESH_BLUR_DOWNSAMPLE)

        surfaceW = width
        surfaceH = height
        scaledW = cw
        scaledH = ch
        activeReduced = reducedMotion

        if (rw != blurW || rh != blurH) {
            blurW = rw
            blurH = rh
            allocateRenderTargets(rw, rh)
            GLES30.glUseProgram(blurProgram)
            GLES30.glUniform2f(uBlurTexel, 1.0f / rw.toFloat(), 1.0f / rh.toFloat())
        }

        val landscape = width > height
        if (activeLandscape != landscape) {
            rebuildMeshGeometry(landscape)
        }
    }

    fun uploadArtwork(bitmap: Bitmap?, fallbackArgb: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        val hadBitmap = bitmap != null && !bitmap.isRecycled
        val newTex = if (hadBitmap) {
            try {
                createArtworkTexture(bitmap!!)
            } finally {
                bitmap!!.recycle()
            }
        } else {
            createSolidTexture(fallbackArgb)
        }

        if (previousArtworkTex != 0 && previousArtworkTex != currentArtworkTex) {
            GLES30.glDeleteTextures(1, intArrayOf(previousArtworkTex), 0)
        }
        previousArtworkTex = currentArtworkTex
        currentArtworkTex = newTex
        if (hadBitmap) {
            hasUploadedArtwork = true
        }
        artworkTransition = 0.0f
    }

    fun needsContinuousRender(isPlaying: Boolean, pinchEnabled: Boolean, reducedMotion: Boolean): Boolean {
        if (isPlaying && !reducedMotion) return true
        if (playSpeed > 0.002f) return true
        if (spectrumPower[0] > 0.001f || spectrumPower[1] > 0.001f || spectrumPower[2] > 0.001f) return true
        if (artworkTransition < 1.0f) return true
        val targetPinch = if (pinchEnabled && !reducedMotion) 1.0f else 0.0f
        if (abs(pinchProgress - targetPinch) > 0.002f) return true
        val landscape = surfaceW > surfaceH
        val exciting = !reducedMotion && isPlaying && pinchEnabled
        val targetBlur = targetBlurRadius(landscape, exciting)
        val targetSat = targetSaturation(landscape, exciting)
        if (abs(blurRadius - targetBlur) > 0.25f) return true
        if (abs(saturation - targetSat) > 0.005f) return true
        return false
    }

    fun renderFrame(
        dt: Float,
        isPlaying: Boolean,
        pinchEnabled: Boolean,
        reducedMotion: Boolean,
    ) {
        if (surfaceW <= 0 || surfaceH <= 0 || currentArtworkTex == 0) return
        if (activeReduced != reducedMotion) {
            resize(surfaceW, surfaceH, reducedMotion)
        }
        if (blurW <= 0 || blurH <= 0) return

        val landscape = surfaceW > surfaceH
        if (activeLandscape != landscape) {
            rebuildMeshGeometry(landscape)
        }

        val exciting = !reducedMotion && isPlaying && pinchEnabled
        val blurTarget = targetBlurRadius(landscape, exciting)
        val satTarget = targetSaturation(landscape, exciting)
        val rate = dt / (MESH_TRANSITION_DURATION * 0.5f)
        val playRate = dt / MESH_TRANSITION_DURATION
        if (!stateInitialised) {
            blurRadius = blurTarget
            saturation = satTarget
            playSpeed = if (isPlaying) 1.0f else 0.0f
            stateInitialised = true
        } else {
            val step = MESH_BLUR_RADIUS_POINTS_PER_SECOND * dt
            blurRadius += (blurTarget - blurRadius).coerceIn(-step, step)
            saturation += (satTarget - saturation) * min(1.0f, rate)
            playSpeed = if (isPlaying) {
                min(1.0f, playSpeed + playRate)
            } else {
                max(0.0f, playSpeed - playRate)
            }
        }

        val reducedScale = if (reducedMotion) 0.1f else 1.0f
        meshTime += dt * reducedScale * playSpeed

        if (isPlaying && !reducedMotion) {
            if (!AmuseicEngineNative.pollAudioEnergy(audioEnergyBuf)) {
                audioEnergyBuf.fill(0f)
            }
        } else {
            audioEnergyBuf.fill(0f)
        }
        val spectrumIntensity = if (exciting) 1.0f else 0.2f
        updateSpectrumPower(dt, spectrumIntensity)

        if (artworkTransition < 1.0f) {
            artworkTransition = min(1.0f, artworkTransition + dt / MESH_CROSSFADE_DURATION)
        }

        val shouldPinch = pinchEnabled && !reducedMotion
        pinchProgress = if (shouldPinch) {
            min(1.0f, pinchProgress + rate)
        } else {
            max(0.0f, pinchProgress - rate)
        }

        if (!renderTargetsReady) return

        // Explicit draw loop avoids instanced-uniform driver quirks.
        val aspect = surfaceW.toFloat() / surfaceH.toFloat()
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, renderFbo)
        GLES30.glViewport(0, 0, blurW, blurH)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        GLES30.glUseProgram(rotateProgram)
        GLES30.glBindVertexArray(quadVao)
        val mixVal = if (artworkTransition < 1.0f) easeInOut(artworkTransition) else 1.0f
        GLES30.glUniform1f(uRotateMix, mixVal)
        GLES30.glUniform1f(uRotateContrast, 1.0f * (1.0f + spectrumPower[0] * 0.076f))
        GLES30.glUniform1f(uRotateSaturation, saturation + spectrumPower[2] * 0.166f)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, currentArtworkTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        val prevTex = if (artworkTransition < 1.0f && previousArtworkTex != 0) previousArtworkTex else currentArtworkTex
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, prevTex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)

        for (i in 0 until 3) {
            val mat = computeInstanceMatrix(i, meshTime, aspect)
            GLES30.glUniformMatrix4fv(uRotateModel, 1, false, mat, 0)
            GLES30.glUniform1f(uRotateScrim, 0.5f + i * MESH_INSTANCE_SCRIM_STEP)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 6)
        }

        val cssWidth = max(1.0f, surfaceW.toFloat() / max(1.0f, density))
        val pixelScale = scaledW.toFloat() / cssWidth
        val sigmaKey = (blurRadius * pixelScale / MESH_BLUR_DOWNSAMPLE.toFloat() * 2.0f).roundToInt()
        if (sigmaKey >= 1) {
            val sigma = sigmaKey / 2.0f
            val radius = min(MESH_MAX_BLUR_RADIUS, max(1, ceil(3.0 * sigma).toInt()))
            GLES30.glUseProgram(blurProgram)
            GLES30.glBindVertexArray(fsTriVao)
            GLES30.glUniform1f(uBlurSigma, sigma)
            GLES30.glUniform1i(uBlurRadius, radius)

            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, blurFbo)
            GLES30.glUniform2f(uBlurDir, 1.0f, 0.0f)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, renderTex)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)

            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, renderFbo)
            GLES30.glUniform2f(uBlurDir, 0.0f, 1.0f)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, blurTex)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        }

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceW, surfaceH)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glUseProgram(pinchProgram)
        GLES30.glBindVertexArray(meshVao)
        GLES30.glUniform1f(uPinchMix, easeInOut(pinchProgress))
        GLES30.glUniform1f(uPinchWarpMix, ((sin(meshTime / MESH_WARP_PERIOD_DIVISOR) + 1.0) * 0.5).toFloat())
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, renderTex)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, meshIndexCount, GLES30.GL_UNSIGNED_SHORT, 0)
        GLES30.glBindVertexArray(0)

        if (!loggedGlError) {
            val err = GLES30.glGetError()
            if (err != GLES30.GL_NO_ERROR) {
                loggedGlError = true
                Log.e(TAG, "OpenGL error during renderFrame: 0x${Integer.toHexString(err)}")
            }
        }
    }

    fun release() {
        if (rotateProgram != 0) GLES30.glDeleteProgram(rotateProgram)
        if (blurProgram != 0) GLES30.glDeleteProgram(blurProgram)
        if (pinchProgram != 0) GLES30.glDeleteProgram(pinchProgram)
        val vaos = intArrayOf(quadVao, fsTriVao, meshVao).filter { it != 0 }.toIntArray()
        if (vaos.isNotEmpty()) GLES30.glDeleteVertexArrays(vaos.size, vaos, 0)
        val bufs = intArrayOf(quadVbo, fsTriVbo, meshVbo, meshIbo).filter { it != 0 }.toIntArray()
        if (bufs.isNotEmpty()) GLES30.glDeleteBuffers(bufs.size, bufs, 0)
        val fbos = intArrayOf(renderFbo, blurFbo).filter { it != 0 }.toIntArray()
        if (fbos.isNotEmpty()) GLES30.glDeleteFramebuffers(fbos.size, fbos, 0)
        val texs = intArrayOf(renderTex, blurTex, currentArtworkTex, previousArtworkTex)
            .filter { it != 0 }.distinct().toIntArray()
        if (texs.isNotEmpty()) GLES30.glDeleteTextures(texs.size, texs, 0)

        rotateProgram = 0
        blurProgram = 0
        pinchProgram = 0
        quadVao = 0
        fsTriVao = 0
        meshVao = 0
        quadVbo = 0
        fsTriVbo = 0
        meshVbo = 0
        meshIbo = 0
        renderFbo = 0
        blurFbo = 0
        renderTex = 0
        blurTex = 0
        currentArtworkTex = 0
        previousArtworkTex = 0
    }

    private fun allocateRenderTargets(rw: Int, rh: Int) {
        // Always use GL_RGBA8 + GL_UNSIGNED_BYTE and re-attach FBO color targets AFTER
        // glTexImage2D allocates storage, verifying GL_FRAMEBUFFER_COMPLETE on both FBOs.
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, renderTex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, rw, rh, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, blurTex)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, rw, rh, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, renderFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, renderTex, 0)
        val renderStatus = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, blurFbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, blurTex, 0)
        val blurStatus = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        renderTargetsReady = renderStatus == GLES30.GL_FRAMEBUFFER_COMPLETE && blurStatus == GLES30.GL_FRAMEBUFFER_COMPLETE
        if (!renderTargetsReady) {
            Log.e(TAG, "Incomplete FBO (${rw}x${rh}): render=0x${Integer.toHexString(renderStatus)} blur=0x${Integer.toHexString(blurStatus)}")
        }
    }

    private fun rebuildMeshGeometry(landscape: Boolean) {
        val (vertices, indices) = buildPinchMesh(landscape, presetIndex)
        val vb = toFloatBuffer(vertices)
        val ib: ShortBuffer = ByteBuffer.allocateDirect(indices.size * 2)
            .order(ByteOrder.nativeOrder())
            .asShortBuffer()
            .put(indices)
        ib.position(0)

        GLES30.glBindVertexArray(meshVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, meshVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, vb, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, meshIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 2, ib, GLES30.GL_STATIC_DRAW)
        GLES30.glBindVertexArray(0)

        meshIndexCount = indices.size
        activeLandscape = landscape
    }

    private fun toFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }

    private fun updateSpectrumPower(dt: Float, intensity: Float) {
        val frames = if (dt > 0f) dt * 60f else 0f
        val d0 = (1.0 - 1.0 / 50.0).pow(frames.toDouble()).toFloat()
        val d1 = (1.0 - 1.0 / 100.0).pow(frames.toDouble()).toFloat()
        val d2 = (1.0 - 1.0 / 1000.0).pow(frames.toDouble()).toFloat()
        val i0 = unitLane(audioEnergyBuf[0])
        val i1 = unitLane(audioEnergyBuf[1])
        val i2 = unitLane(audioEnergyBuf[3])
        val i3 = unitLane(audioEnergyBuf[2])
        spectrumLevels[0] = max(spectrumLevels[0] * d0, i0)
        spectrumLevels[1] = max(spectrumLevels[1] * d1, i1)
        spectrumLevels[2] = max(spectrumLevels[2] * d2, i2)
        spectrumLevels[3] = i3
        val k = (1.0 - 0.5.pow(frames.toDouble())).toFloat()
        for (i in 0 until 4) {
            spectrumSmoothed[i] += (spectrumLevels[i] - spectrumSmoothed[i]) * k
            val x = unitLane(spectrumSmoothed[i] * intensity)
            spectrumPower[i] = x * x * x * (x * (x * 6f - 15f) + 10f)
        }
    }

    private fun unitLane(value: Float): Float = if (value.isFinite()) value.coerceIn(0f, 1f) else 0f

    private fun computeInstanceMatrix(index: Int, time: Float, aspect: Float): FloatArray {
        val model = MESH_MODELS[index]
        val angle = (2.0 * PI * time).toFloat()
        val mVal = spectrumPower[0] + (spectrumPower[1] - spectrumPower[0]) * 0.1f
        val s = 1.0f + mVal * mVal * 0.33f
        val vx = if (aspect >= 1f) s else s / aspect
        val vy = if (aspect >= 1f) s * aspect else s

        m4ScratchA.fill(0f)
        m4ScratchA[0] = vx
        m4ScratchA[5] = vy
        m4ScratchA[10] = 1f
        m4ScratchA[15] = 1f

        var cur = m4ScratchA
        if (model.parent >= 0) {
            mulMat4(cur, fillRot(angle / MESH_MODELS[model.parent].period), m4ScratchB)
            cur = m4ScratchB
        }
        val next = if (cur === m4ScratchA) m4ScratchB else m4ScratchA
        mulMat4(cur, model.matrix, next)
        mulMat4(next, fillRot(angle / model.period), m4Out)
        return m4Out
    }

    private fun fillRot(angle: Float): FloatArray {
        val c = cos(angle)
        val s = sin(angle)
        m4Rot[0] = c
        m4Rot[1] = -s
        m4Rot[4] = s
        m4Rot[5] = c
        return m4Rot
    }

    private fun mulMat4(a: FloatArray, b: FloatArray, out: FloatArray) {
        for (col in 0 until 4) {
            val i = col * 4
            val b0 = b[i]
            val b1 = b[i + 1]
            val b2 = b[i + 2]
            val b3 = b[i + 3]
            out[i] = a[0] * b0 + a[4] * b1 + a[8] * b2 + a[12] * b3
            out[i + 1] = a[1] * b0 + a[5] * b1 + a[9] * b2 + a[13] * b3
            out[i + 2] = a[2] * b0 + a[6] * b1 + a[10] * b2 + a[14] * b3
            out[i + 3] = a[3] * b0 + a[7] * b1 + a[11] * b2 + a[15] * b3
        }
    }

    private fun configureLinearClampTex(tex: Int) {
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_BASE_LEVEL, 0)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAX_LEVEL, 0)
    }

    private fun createSolidTexture(argb: Int): Int {
        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        configureLinearClampTex(tex[0])
        val pixel = ByteBuffer.allocateDirect(4).put(
            byteArrayOf(
                ((argb shr 16) and 0xFF).toByte(),
                ((argb shr 8) and 0xFF).toByte(),
                (argb and 0xFF).toByte(),
                0xFF.toByte(),
            ),
        )
        pixel.position(0)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixel,
        )
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return tex[0]
    }

    private fun createArtworkTexture(bitmap: Bitmap): Int {
        val w = bitmap.width
        val h = bitmap.height
        val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        bitmap.copyPixelsToBuffer(buf)
        buf.position(0)

        val tex = IntArray(1)
        GLES30.glGenTextures(1, tex, 0)
        configureLinearClampTex(tex[0])
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf,
        )
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return tex[0]
    }

    private fun compileProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSrc)
        if (vs == 0 || fs == 0) {
            if (vs != 0) GLES30.glDeleteShader(vs)
            if (fs != 0) GLES30.glDeleteShader(fs)
            return 0
        }
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)

        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Program link error: ${GLES30.glGetProgramInfoLog(prog)}")
            GLES30.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile error: ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }
}

private const val TAG = "YouLyShaderBg"
private const val EGL_OPENGL_ES3_BIT_KHR = 0x0040
private const val ARTWORK_TEX_SIZE = 128
private const val TARGET_FRAME_MS = 33L // 30 fps

private const val MESH_RENDER_SCALE = 0.35f
private const val MESH_RENDER_SCALE_LIGHTWEIGHT = 0.2f
private const val MESH_BLUR_DOWNSAMPLE = 4
private const val MESH_MAX_BLUR_RADIUS = 512
private const val MESH_INSTANCE_SCRIM_STEP = 0.0075f
private const val MESH_WARP_PERIOD_DIVISOR = 3.5f
private const val MESH_TRANSITION_DURATION = 0.8f
private const val MESH_CROSSFADE_DURATION = 1.0f
private const val MESH_BLUR_RADIUS_POINTS_PER_SECOND = 60.0f

private data class MeshModel(
    val matrix: FloatArray,
    val parent: Int,
    val period: Float,
)

private val MESH_MODELS = arrayOf(
    MeshModel(
        matrix = floatArrayOf(1.4f, 0f, 0f, 0f, 0f, 1.4f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f),
        parent = -1,
        period = 120f,
    ),
    MeshModel(
        matrix = floatArrayOf(0.7f, 0f, 0f, 0f, 0f, 0.7f, 0f, 0f, 0f, 0f, 1f, 0f, -0.25f, 0.15f, 0f, 1f),
        parent = -1,
        period = 70f,
    ),
    MeshModel(
        matrix = floatArrayOf(0.7f, 0f, 0f, 0f, 0f, 0.7f, 0f, 0f, 0f, 0f, 1f, 0f, 0.7f, 0.7f, 0f, 1f),
        parent = 0,
        period = 90f,
    ),
)

private fun targetBlurRadius(landscape: Boolean, exciting: Boolean): Float =
    if (landscape) {
        if (exciting) 120f else 200f
    } else {
        if (exciting) 85f else 160f
    }

private fun targetSaturation(landscape: Boolean, exciting: Boolean): Float =
    if (landscape) {
        if (exciting) 2.4f else 2.9f
    } else {
        if (exciting) 2.0f else 2.4f
    }

private fun bezier1D(t: Float, a: Float, b: Float): Float {
    val u = 1f - t
    return 3f * u * u * t * a + 3f * u * t * t * b + t * t * t
}

private fun easeInOut(xInput: Float): Float {
    val x = xInput.coerceIn(0f, 1f)
    if (x <= 0f) return 0f
    if (x >= 1f) return 1f
    val p1x = 0.42f
    val p2x = 0.58f
    var t = x
    for (i in 0 until 8) {
        val cx = bezier1D(t, p1x, p2x) - x
        val u = 1f - t
        val dx = 3f * u * u * p1x + 6f * u * t * (p2x - p1x) + 3f * t * t * (1f - p2x)
        if (abs(cx) < 1e-5f || dx == 0f) break
        t = (t - cx / dx).coerceIn(0f, 1f)
    }
    return bezier1D(t, 0f, 1f)
}

private fun subdivideControlMesh(points: Array<FloatArray>, n: Int): Array<FloatArray> {
    val stride = 2 * n + 1
    fun at(x: Int, y: Int): FloatArray = points[y * (n + 1) + x]
    fun face(x: Int, y: Int): FloatArray {
        val a = at(x, y)
        val b = at(x + 1, y)
        val c = at(x, y + 1)
        val d = at(x + 1, y + 1)
        return floatArrayOf(
            (a[0] + b[0] + c[0] + d[0]) * 0.25f,
            (a[1] + b[1] + c[1] + d[1]) * 0.25f,
        )
    }

    val out = Array(stride * stride) { FloatArray(2) }

    for (y in 0 until n) {
        for (x in 0 until n) {
            out[(2 * y + 1) * stride + 2 * x + 1] = face(x, y)
        }
    }

    for (y in 0..n) {
        for (x in 0 until n) {
            val a = at(x, y)
            val b = at(x + 1, y)
            val sx = a[0] + b[0]
            val sy = a[1] + b[1]
            out[2 * y * stride + 2 * x + 1] = if (y == 0 || y == n) {
                floatArrayOf(sx * 0.5f, sy * 0.5f)
            } else {
                val f0 = face(x, y - 1)
                val f1 = face(x, y)
                floatArrayOf((sx + f0[0] + f1[0]) * 0.25f, (sy + f0[1] + f1[1]) * 0.25f)
            }
        }
    }

    for (y in 0 until n) {
        for (x in 0..n) {
            val a = at(x, y)
            val b = at(x, y + 1)
            val sx = a[0] + b[0]
            val sy = a[1] + b[1]
            out[(2 * y + 1) * stride + 2 * x] = if (x == 0 || x == n) {
                floatArrayOf(sx * 0.5f, sy * 0.5f)
            } else {
                val f0 = face(x - 1, y)
                val f1 = face(x, y)
                floatArrayOf((sx + f0[0] + f1[0]) * 0.25f, (sy + f0[1] + f1[1]) * 0.25f)
            }
        }
    }

    for (y in 0..n) {
        for (x in 0..n) {
            val p = at(x, y)
            val borderY = y == 0 || y == n
            val borderX = x == 0 || x == n
            out[2 * y * stride + 2 * x] = when {
                borderY && borderX -> floatArrayOf(p[0], p[1])
                borderY -> {
                    val prev = at(x - 1, y)
                    val next = at(x + 1, y)
                    floatArrayOf(
                        (prev[0] + 6.0f * p[0] + next[0]) * 0.125f,
                        (prev[1] + 6.0f * p[1] + next[1]) * 0.125f,
                    )
                }
                borderX -> {
                    val prev = at(x, y - 1)
                    val next = at(x, y + 1)
                    floatArrayOf(
                        (prev[0] + 6.0f * p[0] + next[0]) * 0.125f,
                        (prev[1] + 6.0f * p[1] + next[1]) * 0.125f,
                    )
                }
                else -> {
                    val f00 = face(x - 1, y - 1)
                    val f10 = face(x, y - 1)
                    val f01 = face(x - 1, y)
                    val f11 = face(x, y)
                    val fx = (f00[0] + f10[0] + f01[0] + f11[0]) * 0.25f
                    val fy = (f00[1] + f10[1] + f01[1] + f11[1]) * 0.25f
                    val eL = at(x - 1, y)
                    val eR = at(x + 1, y)
                    val eT = at(x, y - 1)
                    val eB = at(x, y + 1)
                    val ex = (eL[0] + eR[0] + eT[0] + eB[0]) * 0.25f
                    val ey = (eL[1] + eR[1] + eT[1] + eB[1]) * 0.25f
                    floatArrayOf(
                        (fx + ex + 2.0f * p[0]) * 0.25f,
                        (fy + ey + 2.0f * p[1]) * 0.25f,
                    )
                }
            }
        }
    }

    return out
}

private fun buildPinchMesh(landscape: Boolean, presetIdx: Int): Pair<FloatArray, ShortArray> {
    val pair = if (landscape) MESH_LANDSCAPE_PRESETS[presetIdx % 5] else MESH_PORTRAIT_PRESETS[presetIdx % 5]
    val cells = if (landscape) 8 else 5

    fun buildControlPoints(data: FloatArray): Array<FloatArray> {
        val count = (cells + 1) * (cells + 1)
        return Array(count) { k ->
            floatArrayOf(data[2 * k] * 2f - 1f, data[2 * k + 1] * 2f - 1f)
        }
    }

    var from = buildControlPoints(pair.first)
    var to = buildControlPoints(pair.second)
    var n = cells
    repeat(2) {
        from = subdivideControlMesh(from, n)
        to = subdivideControlMesh(to, n)
        n *= 2
    }

    val width = n + 1
    val count = width * width
    val vertices = FloatArray(count * 6)
    for (k in 0 until count) {
        val o = k * 6
        vertices[o] = (k % width).toFloat() / n.toFloat()
        vertices[o + 1] = floor(k.toDouble() / width.toDouble()).toFloat() / n.toFloat()
        vertices[o + 2] = from[k][0]
        vertices[o + 3] = from[k][1]
        vertices[o + 4] = to[k][0]
        vertices[o + 5] = to[k][1]
    }

    val indices = ShortArray(n * n * 6)
    var offset = 0
    for (j in 0 until n) {
        for (i in 0 until n) {
            val a = j * width + i
            val b = a + 1
            val d = a + width
            val c = d + 1
            indices[offset++] = a.toShort()
            indices[offset++] = c.toShort()
            indices[offset++] = d.toShort()
            indices[offset++] = a.toShort()
            indices[offset++] = b.toShort()
            indices[offset++] = c.toShort()
        }
    }
    return vertices to indices
}

private const val MESH_FULLSCREEN_VS = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

private const val MESH_ROTATE_VS = """#version 300 es
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
uniform mat4 uModel;
uniform float uScrim;
out vec2 vUv;
out float vScrim;
void main() {
    gl_Position = uModel * vec4(aPos, 0.0, 1.0);
    vUv = aUv;
    vScrim = uScrim;
}
"""

private const val MESH_ROTATE_FS = """#version 300 es
precision highp float;
in vec2 vUv;
in float vScrim;
uniform sampler2D uPrevious;
uniform sampler2D uArtwork;
uniform float uMix;
uniform float uContrast;
uniform float uSaturation;
out vec4 outColor;
void main() {
    vec3 c = texture(uArtwork, vUv).rgb;
    if (uMix < 0.999) {
        c = mix(texture(uPrevious, vUv).rgb, c, uMix);
    }
    c = mix(c, vec3(0.0), vScrim);
    c = (c - 0.5) * uContrast + 0.5;
    float l = dot(c, vec3(0.2126, 0.7152, 0.0722));
    c = mix(vec3(l), c, uSaturation);
    outColor = vec4(c, 1.0);
}
"""

private const val MESH_BLUR_FS = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uTexture;
uniform vec2 uTexel;
uniform vec2 uDir;
uniform float uSigma;
uniform int uRadius;
out vec4 outColor;
void main() {
    float sigma2 = uSigma * uSigma;
    vec4 sum = texture(uTexture, vUv);
    float total = 1.0;
    for (int i = 1; i <= uRadius; i += 2) {
        float fi = float(i);
        float w1 = exp(-0.5 * fi * fi / sigma2);
        float w = w1;
        float offset = fi;
        if (i < uRadius) {
            float fi2 = fi + 1.0;
            float w2 = exp(-0.5 * fi2 * fi2 / sigma2);
            w += w2;
            offset += w2 / w;
        }
        vec2 delta = uDir * uTexel * offset;
        vec2 uvA = vUv + delta;
        vec2 uvB = vUv - delta;
        vec4 s = vec4(0.0);
        if (all(greaterThanEqual(uvA, vec2(0.0))) && all(lessThanEqual(uvA, vec2(1.0)))) s += texture(uTexture, uvA);
        if (all(greaterThanEqual(uvB, vec2(0.0))) && all(lessThanEqual(uvB, vec2(1.0)))) s += texture(uTexture, uvB);
        sum += s * w;
        total += 2.0 * w;
    }
    outColor = sum / total;
}
"""

private const val MESH_PINCH_VS = """#version 300 es
layout(location = 0) in vec2 aUv;
layout(location = 1) in vec2 aFrom;
layout(location = 2) in vec2 aTo;
uniform float uPinchMix;
uniform float uWarpMix;
out vec2 vUv;
void main() {
    vec2 base = (aUv - 0.5) * (2.0 + 0.5 * (1.0 - uPinchMix));
    vec2 warped = mix(aFrom, aTo, uWarpMix);
    vec2 position = mix(base, warped, uPinchMix);
    vUv = aUv;
    gl_Position = vec4(position, 0.0, 1.0);
}
"""

private const val MESH_PINCH_FS = """#version 300 es
precision highp float;
in vec2 vUv;
uniform sampler2D uBlurred;
uniform float uWhiteScrim;
uniform float uBrightness;
uniform float uGrade;
uniform float uDitherStep;
uniform float uHueRotate;
uniform float uOpacity;
out vec4 outColor;

float gradeWindow(float h, float centre, float halfWidth) {
    float d = abs(h - centre);
    d = mod(d, 360.0);
    d = min(d, 360.0 - d);
    return d < halfWidth ? 0.5 * (1.0 + cos(3.141592653589793 * d / halfWidth)) : 0.0;
}

vec3 grade(vec3 c) {
    float mx = max(c.r, max(c.g, c.b));
    float mn = min(c.r, min(c.g, c.b));
    float chroma = mx - mn;
    if (chroma < 1e-4 || mx < 1e-4) return c;
    float s = chroma / mx;
    float h;
    if (mx == c.r) h = mod((c.g - c.b) / chroma + 6.0, 6.0);
    else if (mx == c.g) h = (c.b - c.r) / chroma + 2.0;
    else h = (c.r - c.g) / chroma + 4.0;
    h *= 60.0;
    float wr = gradeWindow(h, 0.0, 56.0);
    float wb = gradeWindow(h, 241.0, 57.0);
    float value = mx * (1.0 - s * (0.336 * wr + 0.312 * wb));
    float sat = s * (1.0 - (1.0 - 0.828 * s) * (0.473 * wr + 0.397 * wb));
    vec3 t = (c - mn) / chroma;
    return value * (1.0 - sat * (1.0 - t));
}

vec3 rgb2hsl(vec3 c) {
    float maxC = max(c.r, max(c.g, c.b));
    float minC = min(c.r, min(c.g, c.b));
    float l = (maxC + minC) * 0.5;
    float d = maxC - minC;
    if (d < 0.0001) return vec3(0.0, 0.0, l);
    float s = d / (1.0 - abs(2.0 * l - 1.0));
    float h;
    if (maxC == c.r)      h = mod((c.g - c.b) / d, 6.0);
    else if (maxC == c.g) h = (c.b - c.r) / d + 2.0;
    else                  h = (c.r - c.g) / d + 4.0;
    h *= 0.16666667;
    return vec3(h, s, l);
}

vec3 hsl2rgb(vec3 hsl) {
    float h = hsl.x, s = hsl.y, l = hsl.z;
    if (s < 0.0001) return vec3(l);
    float q = l < 0.5 ? l * (1.0 + s) : l + s - l * s;
    float p = 2.0 * l - q;
    vec3 t = fract(vec3(h + 0.33333333, h, h - 0.33333333));
    vec3 rgb = clamp(abs(t * 6.0 - 3.0) - 1.0, 0.0, 1.0);
    return p + (q - p) * rgb;
}

float dither(vec2 position, float ditherStep) {
    uvec2 p = uvec2(position);
    uint h = p.x * 0x8da6b343u ^ p.y * 0xd8163841u;
    h ^= h >> 16;
    h *= 0x7feb352du;
    h ^= h >> 15;
    h *= 0x846ca68bu;
    h ^= h >> 16;
    float a = float(h & 0xffffu) / 65535.0;
    float b = float(h >> 16) / 65535.0;
    return (a + b - 1.0) * ditherStep;
}

void main() {
    vec4 s = texture(uBlurred, vUv);
    vec3 c = s.rgb / max(s.a, 1e-3);
    c = mix(c, vec3(1.0), uWhiteScrim);
    if (uGrade > 0.5) c = grade(c);
    c *= uBrightness;
    if (abs(uHueRotate) > 0.0001) {
        vec3 hsl = rgb2hsl(clamp(c, 0.0, 1.0));
        hsl.x = fract(hsl.x + uHueRotate * 0.15915494);
        c = hsl2rgb(hsl);
    }
    c += dither(gl_FragCoord.xy, uDitherStep);
    outColor = vec4(clamp(c, 0.0, 1.0), uOpacity);
}
"""

private val MESH_LANDSCAPE_BASE_FROM = floatArrayOf(
    0f, 0f, 0.13f, 0f, 0.25f, 0f, 0.38f, 0f, 0.5f, 0f, 0.63f, 0f, 0.75f, 0f, 0.88f, 0f, 1f, 0f,
    0f, 0.13f, 0.13f, 0.13f, 0.25f, 0.13f, 0.38f, 0.13f, 0.5f, 0.13f, 0.63f, 0.13f, 0.75f, 0.13f, 0.88f, 0.13f, 1f, 0.13f,
    0f, 0.25f, 0.13f, 0.25f, 0.25f, 0.25f, 0.38f, 0.25f, 0.5f, 0.25f, 0.63f, 0.25f, 0.75f, 0.25f, 0.88f, 0.25f, 1f, 0.25f,
    0f, 0.38f, 0.13f, 0.38f, 0.25f, 0.38f, 0.38f, 0.38f, 0.5f, 0.38f, 0.63f, 0.38f, 0.75f, 0.38f, 0.88f, 0.38f, 1f, 0.38f,
    0f, 0.5f, 0.13f, 0.5f, 0.25f, 0.5f, 0.38f, 0.5f, 0.5f, 0.5f, 0.63f, 0.5f, 0.75f, 0.5f, 0.88f, 0.5f, 1f, 0.5f,
    0f, 0.63f, 0.13f, 0.63f, 0.25f, 0.63f, 0.38f, 0.63f, 0.5f, 0.63f, 0.63f, 0.63f, 0.75f, 0.63f, 0.88f, 0.63f, 1f, 0.63f,
    0f, 0.75f, 0.13f, 0.75f, 0.25f, 0.75f, 0.38f, 0.75f, 0.5f, 0.75f, 0.63f, 0.75f, 0.75f, 0.75f, 0.88f, 0.75f, 1f, 0.75f,
    0f, 0.88f, 0.13f, 0.88f, 0.25f, 0.88f, 0.38f, 0.88f, 0.5f, 0.88f, 0.63f, 0.88f, 0.75f, 0.88f, 0.88f, 0.88f, 1f, 0.88f,
    0f, 1f, 0.13f, 1f, 0.25f, 1f, 0.38f, 1f, 0.5f, 1f, 0.63f, 1f, 0.75f, 1f, 0.88f, 1f, 1f, 1f,
)

private val MESH_LANDSCAPE_PRESETS: Array<Pair<FloatArray, FloatArray>> = arrayOf(
    MESH_LANDSCAPE_BASE_FROM to floatArrayOf(
        -0.2292f, -0.0529f, -0.0402f, -0.127f, 0.1116f, -0.3122f, 0.0923f, -0.336f, 1.1205f, -0.164f, 1.0089f, -0.0635f, 1.1205f, -0.0529f, 1.1116f, -0.0899f, 1.1979f, -0.0741f,
        -0.2202f, 0.2685f, 0.0238f, 0.1435f, 0.0997f, 0.0933f, 0.0774f, 0.1091f, 0.75f, 0.0933f, 0.7738f, 0.1091f, 0.7991f, 0.1435f, 1.2798f, 0.088f, 1.1801f, 0.1435f,
        -0.1667f, 0.3611f, 0.0432f, 0.25f, 0.1116f, 0.25f, 0.0923f, 0.2791f, 0.5387f, 0.2791f, 0.5908f, 0.3161f, 0.625f, 0.3161f, 0.9896f, 0.2791f, 1.0893f, 0.2341f,
        -0.1176f, 0.4544f, 0.0625f, 0.3909f, 0.1503f, 0.4418f, 0.1637f, 0.4306f, 0.4836f, 0.3909f, 0.6161f, 0.4544f, 0.6458f, 0.4544f, 0.7411f, 0.3909f, 1.064f, 0.338f,
        -0.0625f, 0.5344f, 0.0997f, 0.5159f, 0.2664f, 0.5721f, 0.2589f, 0.5721f, 0.4836f, 0.5344f, 0.7113f, 0.5344f, 0.7411f, 0.5344f, 0.7991f, 0.5159f, 1.0461f, 0.5f,
        -0.0402f, 0.6574f, 0.375f, 0.713f, 0.3929f, 0.6574f, 0.375f, 0.625f, 0.5f, 0.6038f, 0.7991f, 0.5721f, 0.808f, 0.625f, 0.875f, 0.625f, 1.0461f, 0.6435f,
        -0.0298f, 0.7685f, 0.3586f, 0.9041f, 0.4063f, 0.8003f, 0.4568f, 0.75f, 0.625f, 0.6574f, 0.8616f, 0.67f, 0.8408f, 0.713f, 0.8943f, 0.7288f, 1.1265f, 0.8214f,
        -0.0402f, 0.9041f, 0.2589f, 1.0152f, 0.4747f, 0.9676f, 0.4568f, 0.8882f, 0.7411f, 0.8538f, 0.8616f, 0.8538f, 0.8408f, 0.875f, 0.9211f, 0.9438f, 1.1116f, 0.9676f,
        -0.0625f, 1.0979f, 0.0238f, 1.2196f, 0.3304f, 1.0688f, 0.375f, 1f, 0.7887f, 1.0556f, 0.8408f, 1.0556f, 0.875f, 1.0688f, 0.9435f, 1.0688f, 1.0893f, 1.2196f,
    ),
    MESH_LANDSCAPE_BASE_FROM to floatArrayOf(
        -0.1726f, -0.1984f, 0.0551f, -0.2593f, 0.2158f, -0.2593f, 0.3839f, -0.1984f, 0.5119f, -0.1984f, 0.6473f, -0.1243f, 0.744f, -0.2698f, 1.0179f, -0.4259f, 1.2515f, -0.2698f,
        0f, 0.0562f, 0.125f, 0.1971f, 0.2381f, 0.2679f, 0.375f, 0.2917f, 0.5f, 0.2202f, 0.625f, 0.125f, 0.8467f, -0.1111f, 1f, -0.1528f, 1.1042f, 0.0146f,
        -0.0193f, 0.0357f, 0.125f, 0.1766f, 0.25f, 0.25f, 0.375f, 0.3082f, 0.5f, 0.25f, 0.625f, 0.1766f, 0.7887f, 0.0146f, 0.9598f, -0.0648f, 1.0551f, -0.0172f,
        0f, 0.3353f, 0.125f, 0.3896f, 0.2167f, 0.3444f, 0.375f, 0.3231f, 0.5119f, 0.3772f, 0.625f, 0.3353f, 0.7768f, 0.1025f, 0.9464f, 0.0562f, 1.0685f, 0.1647f,
        -0.0521f, 0.5192f, 0.125f, 0.4471f, 0.2229f, 0.3824f, 0.375f, 0.3444f, 0.5119f, 0.3933f, 0.6577f, 0.4353f, 0.75f, 0.4677f, 0.8601f, 0.4353f, 1.1473f, 0.2345f,
        -0.0402f, 0.6442f, 0.125f, 0.5192f, 0.2277f, 0.4f, 0.375f, 0.3664f, 0.5119f, 0.4074f, 0.6577f, 0.4677f, 0.75f, 0.5f, 0.8527f, 0.4471f, 1.128f, 0.2345f,
        -0.0253f, 0.7718f, 0.1116f, 0.5675f, 0.2339f, 0.4353f, 0.3708f, 0.4219f, 0.5148f, 0.4353f, 0.6726f, 0.5f, 0.7649f, 0.578f, 0.8601f, 0.5357f, 1.1622f, 0.3082f,
        -0.0253f, 0.9041f, 0.0982f, 0.7718f, 0.2381f, 0.6872f, 0.375f, 0.6442f, 0.5119f, 0.6442f, 0.6577f, 0.6872f, 0.8229f, 0.7348f, 0.875f, 0.875f, 1.2411f, 1.1343f,
        -0.0521f, 1.1005f, 0.0982f, 1.0556f, 0.2277f, 1.0556f, 0.3557f, 1.0556f, 0.5f, 1.1587f, 0.625f, 1.1799f, 0.7649f, 1.3677f, 0.8958f, 1.4841f, 1.0685f, 1.3519f,
    ),
    MESH_LANDSCAPE_BASE_FROM to floatArrayOf(
        -0.064f, -0.1323f, 0.0893f, -0.1614f, 0.25f, -0.0608f, 0.5729f, -0.1614f, 0.6771f, -0.1614f, 0.7292f, -0.1614f, 0.7634f, -0.1217f, 0.875f, -0.0608f, 1.0164f, -0.0423f,
        -0.0714f, 0.1091f, 0.2054f, 0.0985f, 0.2292f, 0.1091f, 0.375f, 0.125f, 0.5357f, 0.2077f, 0.6131f, 0.25f, 0.6458f, 0.125f, 0.75f, -0.0284f, 1.0164f, 0.1091f,
        -0.0565f, 0.25f, 0.1696f, 0.2077f, 0.1771f, 0.2262f, 0.2143f, 0.2262f, 0.375f, 0.1759f, 0.625f, 0.2937f, 0.6369f, 0.3161f, 0.6652f, 0.2262f, 1.0104f, 0.2262f,
        -0.0565f, 0.375f, 0.0997f, 0.375f, 0.125f, 0.375f, 0.1771f, 0.3882f, 0.3616f, 0.2077f, 0.6131f, 0.3406f, 0.6548f, 0.3406f, 0.7068f, 0.375f, 1.0313f, 0.3538f,
        -0.1429f, 0.6058f, 0.1414f, 0.5f, 0.1563f, 0.5f, 0.1949f, 0.5f, 0.5193f, 0.2937f, 0.6964f, 0.4517f, 0.7158f, 0.4517f, 0.7902f, 0.4841f, 1.0461f, 0.4841f,
        -0.0714f, 0.6753f, 0.2054f, 0.625f, 0.2054f, 0.625f, 0.2292f, 0.625f, 0.6131f, 0.375f, 0.7158f, 0.5298f, 0.7634f, 0.5456f, 0.8557f, 0.625f, 1.0789f, 0.625f,
        -0.0565f, 0.8108f, 0.2143f, 0.75f, 0.2292f, 0.75f, 0.25f, 0.7315f, 0.6652f, 0.6865f, 0.7634f, 0.6462f, 0.8095f, 0.7077f, 0.8914f, 0.75f, 1.0923f, 0.75f,
        -0.0565f, 0.9306f, 0.2054f, 0.9067f, 0.2054f, 0.9306f, 0.2292f, 0.9411f, 0.625f, 0.875f, 0.7634f, 0.7718f, 0.8557f, 0.8108f, 0.939f, 0.8538f, 1.0789f, 0.9306f,
        0f, 1f, -0.0714f, 1.2169f, 0.125f, 1.4021f, 0.25f, 1.0794f, 0.625f, 1.0794f, 0.7902f, 1.0794f, 0.875f, 1.0794f, 0.9509f, 1.0582f, 1.0104f, 1.0794f,
    ),
    MESH_LANDSCAPE_BASE_FROM to floatArrayOf(
        -0.2292f, -0.3968f, 0.0699f, -0.3439f, 0.2217f, -0.1799f, 0.3512f, -0.1376f, 0.6533f, -0.2407f, 0.6845f, -0.164f, 0.7753f, -0.3148f, 0.9494f, -0.3677f, 1.381f, -0.5476f,
        -0.1711f, 0.0827f, -0.0387f, -0.1263f, 0.25f, 0.125f, 0.2887f, 0.125f, 0.5f, 0.125f, 0.5565f, 0.125f, 0.7827f, -0.0787f, 0.9182f, -0.1799f, 1.2039f, -0.0628f,
        -0.1057f, 0.2209f, 0.0268f, 0.1918f, 0.25f, 0.25f, 0.2679f, 0.2844f, 0.2887f, 0.2685f, 0.3958f, 0.2844f, 0.6771f, 0.125f, 0.9702f, 0.0542f, 1.2113f, 0.1091f,
        -0.1176f, 0.2983f, 0.1101f, 0.33f, 0.25f, 0.42f, 0.317f, 0.42f, 0.3571f, 0.42f, 0.3958f, 0.42f, 0.6369f, 0.2983f, 0.9107f, 0.2844f, 1.2113f, 0.33f,
        -0.1533f, 0.375f, 0.1533f, 0.375f, 0.2292f, 0.42f, 0.375f, 0.5f, 0.4301f, 0.5377f, 0.4583f, 0.5377f, 0.6845f, 0.4735f, 0.811f, 0.4735f, 1.1369f, 0.463f,
        -0.0938f, 0.5728f, 0.1533f, 0.4054f, 0.3363f, 0.5f, 0.4167f, 0.5377f, 0.5f, 0.625f, 0.5476f, 0.6991f, 0.7887f, 0.6118f, 0.8378f, 0.588f, 1.1563f, 0.5608f,
        -0.0789f, 0.75f, 0.25f, 0.5608f, 0.3958f, 0.5608f, 0.4732f, 0.625f, 0.5402f, 0.75f, 0.5967f, 0.7976f, 0.8839f, 0.7361f, 0.8839f, 0.7811f, 1.1563f, 0.6389f,
        -0.1057f, 0.9226f, 0.125f, 0.875f, 0.2976f, 0.875f, 0.4464f, 0.8882f, 0.5908f, 0.9041f, 0.625f, 0.875f, 0.9702f, 0.9041f, 1.0268f, 1f, 1.1726f, 1.0443f,
        -0.0387f, 1.1138f, 0.0878f, 1.1349f, 0.2292f, 1.1138f, 0.4301f, 1.1852f, 0.625f, 1.2804f, 0.625f, 1.3254f, 1.0372f, 1.2328f, 0.9568f, 1.2328f, 1.0938f, 1.2328f,
    ),
    MESH_LANDSCAPE_BASE_FROM to floatArrayOf(
        -0.0952f, -0.1561f, 0.0997f, -0.1561f, 0.2396f, -0.0847f, 0.3586f, -0.0608f, 0.4926f, -0.0608f, 0.6086f, -0.1561f, 0.7426f, -0.1772f, 0.8616f, -0.1561f, 1.064f, -0.2275f,
        -0.0521f, 0.0933f, -0.0521f, 0.3062f, 0.2708f, 0.375f, 0.375f, 0.3485f, 0.4926f, 0.3062f, 0.625f, 0.2335f, 0.75f, 0.125f, 0.875f, -0.0337f, 1.064f, -0.1772f,
        -0.125f, 0.3611f, 0.0789f, 0.5f, 0.2827f, 0.4147f, 0.3824f, 0.375f, 0.4926f, 0.33f, 0.625f, 0.25f, 0.75f, 0.1812f, 0.8988f, 0.0146f, 1.0804f, -0.123f,
        -0.0952f, 0.5119f, 0.1518f, 0.5344f, 0.2827f, 0.4683f, 0.3824f, 0.4147f, 0.4926f, 0.375f, 0.625f, 0.2851f, 0.7589f, 0.2163f, 0.8988f, 0.2335f, 1.119f, 0.4147f,
        -0.0521f, 0.625f, 0.2827f, 0.5344f, 0.2961f, 0.5985f, 0.3646f, 0.5119f, 0.4926f, 0.3995f, 0.6324f, 0.3062f, 0.7589f, 0.2619f, 0.9286f, 0.3062f, 1.1071f, 0.4683f,
        -0.1399f, 0.6938f, 0.2902f, 0.5721f, 0.2604f, 0.6759f, 0.3586f, 0.5344f, 0.5f, 0.4286f, 0.6414f, 0.33f, 0.8006f, 0.3062f, 0.9673f, 0.375f, 1.119f, 0.5985f,
        -0.0521f, 0.7897f, 0.192f, 0.8294f, 0.25f, 0.75f, 0.2708f, 0.6759f, 0.5f, 0.5119f, 0.7738f, 0.5589f, 0.8988f, 0.7315f, 0.9286f, 0.713f, 1.119f, 0.75f,
        -0.0685f, 0.9438f, 0.1518f, 0.9438f, 0.1979f, 0.875f, 0.25f, 0.957f, 0.5f, 0.7718f, 0.7738f, 0.7315f, 0.936f, 0.9755f, 1f, 1.0205f, 1.1726f, 0.957f,
        -0.0283f, 1.0873f, 0.0997f, 1.1561f, 0.125f, 1.1799f, 0.2604f, 1.1243f, 0.4926f, 1.0688f, 0.8006f, 1.0873f, 0.9167f, 1.1376f, 1.0313f, 1.2698f, 1.1548f, 1.3228f,
    ),
)

private val MESH_PORTRAIT_PRESETS: Array<Pair<FloatArray, FloatArray>> = arrayOf(
    floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.6f, 0f, 0.8f, 0f, 1f, 0f,
        0f, 0.2f, -0.0933f, 0.4f, 0.4f, 0.2f, 0.6f, 0.2f, 0.3653f, 0.1335f, 1f, 0.2f,
        0f, 0.4f, 0.4232f, 0.359f, 0.3429f, 0.5349f, 0.6f, 0.4f, 0.832f, 0.4148f, 1f, 0.4f,
        0f, 0.6f, 0.2f, 0.6f, 0.2293f, 0.7775f, 0.7829f, 0.5595f, 0.6514f, 0.7302f, 1f, 0.6f,
        0f, 0.8f, 0.2f, 0.8f, 0.28f, 0.9195f, 0.4773f, 0.8f, 0.8f, 0.8f, 1f, 0.8f,
        0f, 1f, 0.6514f, 1.1073f, 0.4f, 1f, 1f, 1.0317f, 1f, 1.1302f, 1f, 1f,
    ) to floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.6f, 0f, 0.8f, 0f, 1f, 0f,
        0f, 0.2f, -0.0933f, 0.4f, 0.4f, 0.2f, 0.6f, 0.2f, 0.8587f, 0.2234f, 1f, 0.2f,
        0f, 0.4f, 0.4526f, 0.6053f, 0.3429f, 0.5349f, 0.6f, 0.4f, 0.832f, 0.4148f, 1f, 0.4f,
        0f, 0.6f, 0.2f, 0.6f, 0.2293f, 0.7775f, 0.7829f, 0.5595f, 0.6514f, 0.7302f, 1f, 0.6f,
        0f, 0.8f, 0.2f, 0.8f, 0.28f, 0.9195f, 0.4773f, 0.8f, 0.8f, 0.8f, 1f, 0.8f,
        0f, 1f, 0.6514f, 1.1073f, 0.4f, 1f, 1f, 1.0317f, 1f, 1.1302f, 1f, 1f,
    ),
    floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.6f, 0f, 0.8f, 0f, 1f, 0f,
        0f, 0.2f, 0.3265f, 0.3839f, 0.4f, 0.2f, 0.462f, 0.3424f, 0.683f, 0.2797f, 1f, 0.2f,
        0f, 0.4f, 0.2f, 0.4f, 0.4f, 0.4f, 0.6f, 0.4903f, 0.6574f, 0.4903f, 1.1357f, 0.4f,
        -0.1173f, 0.4597f, 0.3771f, 0.4384f, 0.6415f, 0.5947f, 0.8254f, 0.6935f, 0.9334f, 0.5862f, 1f, 0.6f,
        -0.0437f, 0.6533f, 0.2f, 0.6618f, 0.683f, 0.7362f, 0.8139f, 0.833f, 0.9104f, 0.8085f, 1f, 0.8f,
        0f, 1f, 0.2f, 1f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1f, 1f,
    ) to floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.6f, 0f, 0.8f, 0f, 1f, 0f,
        0f, 0.2f, 0.2437f, 0.4392f, 0.4f, 0.2f, 0.462f, 0.3424f, 0.683f, 0.2797f, 1f, 0.2f,
        0f, 0.4f, 0.1494f, 0.4787f, 0.4f, 0.5063f, 0.6966f, 0.516f, 0.8139f, 0.4478f, 1.1357f, 0.4f,
        -0.1173f, 0.4597f, 0.2437f, 0.6085f, 0.6414f, 0.5756f, 0.8254f, 0.6935f, 0.9334f, 0.5862f, 1f, 0.6f,
        -0.0437f, 0.6533f, 0.2f, 0.6618f, 0.683f, 0.7362f, 0.8139f, 0.833f, 0.9104f, 0.8085f, 1f, 0.8f,
        0f, 1f, 0.2f, 1f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1f, 1f,
    ),
    floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.7465f, -0.0935f, 0.9702f, -0.0872f, 1.5935f, -0.0308f,
        -0.1675f, 0.2878f, 0.7185f, 0.3087f, 0.5952f, 0.0728f, 0.7823f, 0.0815f, 0.9318f, 0.301f, 1.1369f, 0.3756f,
        0f, 0.4f, 0.3295f, 0.4607f, 0.7823f, 0.3087f, 0.7465f, 0.365f, 0.9514f, 0.4305f, 1.1514f, 0.4424f,
        0f, 0.6f, 0.2f, 0.6f, 0.3295f, 0.4424f, 0.5703f, 0.5f, 0.7887f, 0.4847f, 1f, 0.6f,
        0f, 0.8f, 0.2414f, 0.7926f, 0.0418f, 0.7303f, 0.5952f, 0.4688f, 0.9433f, 0.6929f, 1f, 0.8f,
        0f, 1f, 0.2f, 1f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1f, 1f,
    ) to floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.7465f, -0.0935f, 0.9702f, -0.0872f, 1.5935f, -0.0308f,
        -0.1675f, 0.2878f, 0.5414f, 0.2825f, 0.5952f, 0.0728f, 0.7823f, 0.0815f, 0.9318f, 0.301f, 1.1369f, 0.3756f,
        0f, 0.4f, 0.2881f, 0.4479f, 0.7823f, 0.3087f, 0.8363f, 0.3661f, 0.9514f, 0.4305f, 1.1514f, 0.4424f,
        0f, 0.6f, 0.177f, 0.6f, 0.4f, 0.4775f, 0.5703f, 0.5f, 0.7887f, 0.4847f, 1f, 0.6f,
        0f, 0.8f, 0.2414f, 0.7926f, 0.1499f, 0.7324f, 0.5952f, 0.5623f, 0.9433f, 0.6929f, 1f, 0.8f,
        0f, 1f, 0.2f, 1f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1f, 1f,
    ),
    floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.7465f, -0.0935f, 0.9702f, -0.0872f, 1.5935f, -0.0308f,
        -0.1675f, 0.2878f, 0.7185f, 0.3087f, 0.5952f, 0.0728f, 0.7823f, 0.0815f, 0.9318f, 0.301f, 1.1369f, 0.3756f,
        0f, 0.4f, 0.3295f, 0.4607f, 0.7823f, 0.3087f, 0.7465f, 0.365f, 0.9514f, 0.4305f, 1.1514f, 0.4424f,
        0f, 0.6f, 0.2f, 0.6f, 0.3295f, 0.4424f, 0.5703f, 0.5f, 0.7887f, 0.4847f, 1f, 0.6f,
        0f, 0.8f, 0.2414f, 0.7926f, 0.0418f, 0.7303f, 0.5952f, 0.4688f, 0.9433f, 0.6929f, 1f, 0.8f,
        0f, 1f, 0.2f, 1f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1f, 1f,
    ) to floatArrayOf(
        0f, 0f, 0.2f, 0f, 0.4f, 0f, 0.7465f, -0.0935f, 0.9702f, -0.0872f, 1.5935f, -0.0308f,
        -0.1675f, 0.2878f, 0.5414f, 0.2825f, 0.5952f, 0.0728f, 0.7823f, 0.0815f, 0.9318f, 0.301f, 1.1369f, 0.3756f,
        0f, 0.4f, 0.2881f, 0.4479f, 0.7823f, 0.3087f, 0.8363f, 0.3661f, 0.9514f, 0.4305f, 1.1514f, 0.4424f,
        0f, 0.6f, 0.177f, 0.6f, 0.4f, 0.4775f, 0.5703f, 0.5f, 0.7887f, 0.4847f, 1f, 0.6f,
        0f, 0.8f, 0.2414f, 0.7926f, 0.1499f, 0.7324f, 0.5952f, 0.5623f, 0.9433f, 0.6929f, 1f, 0.8f,
        0f, 1f, 0.2f, 1f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1f, 1f,
    ),
    floatArrayOf(
        -0.2351f, -0.0967f, 0.2135f, -0.1414f, 0.9221f, -0.0908f, 0.9221f, -0.0685f, 1.3027f, 0.0253f, 1.2351f, 0.1786f,
        -0.3768f, 0.1851f, 0.2f, 0.2f, 0.6615f, 0.3146f, 0.9543f, 0f, 0.6969f, 0.1911f, 1f, 0.2f,
        0f, 0.4f, 0.2f, 0.4f, 0.0776f, 0.2318f, 0.6f, 0.4f, 0.6615f, 0.3851f, 1f, 0.4f,
        0f, 0.6f, 0.1291f, 0.6f, 0.4f, 0.6f, 0.4f, 0.4304f, 0.4264f, 0.5792f, 1.2029f, 0.8188f,
        -0.1192f, 1f, 0.6f, 0.8f, 0.4264f, 0.8104f, 0.6f, 0.8f, 0.8f, 0.8f, 1f, 0.8f,
        0f, 1f, 0.0776f, 1.0283f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1.1868f, 1.0283f,
    ) to floatArrayOf(
        -0.2351f, -0.0967f, 0.2135f, -0.1414f, 0.9221f, -0.0908f, 0.9221f, -0.0685f, 1.3027f, 0.0253f, 1.2351f, 0.1786f,
        -0.3768f, 0.1851f, 0.1839f, 0.2f, 0.7034f, 0.2952f, 0.9543f, 0f, 0.7775f, 0.3339f, 1f, 0.2f,
        0f, 0.4f, 0.0357f, 0.5369f, 0.0776f, 0.2318f, 0.6f, 0.4f, 0.6615f, 0.3851f, 1f, 0.4f,
        0f, 0.6f, 0.2f, 0.6878f, 0.4f, 0.6f, 0.5f, 0.5896f, 0.6454f, 0.6878f, 1.2029f, 0.8188f,
        -0.1192f, 1f, 0.6193f, 0.9027f, 0.4264f, 0.8104f, 0.6f, 0.8f, 0.8f, 0.8f, 1f, 0.8f,
        0f, 1f, 0.0776f, 1.0283f, 0.4f, 1f, 0.6f, 1f, 0.8f, 1f, 1.1868f, 1.0283f,
    ),
)
