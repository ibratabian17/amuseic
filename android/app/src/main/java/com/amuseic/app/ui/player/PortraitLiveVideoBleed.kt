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
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import com.amuseic.app.ui.components.ArtworkVideoThread
import com.amuseic.app.ui.components.createArtworkVideoLoadControl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG = "PortraitLiveVideoBleed"
private const val EGL_OPENGL_ES3_BIT_KHR = 0x0040
private const val MAX_COMPOSITE_WIDTH = 1080
private const val STATIC_FALLBACK_MAX_W = 540
private const val STATIC_FALLBACK_MAX_H = 720
private const val VIDEO_CROSSFADE_DURATION_SEC = 0.26f

/**
 * GPU renderer for 3x4 animated artwork that crossfades static cover fallback to live video
 * inside a Dual Kawase progressive blur pyramid, sleeping with 0 FPS when paused and settled.
 */
@OptIn(UnstableApi::class)
@Composable
fun PortraitLiveVideoBleed(
    videoUrl: String,
    fallbackArtworkUrl: String = "",
    isPlaying: Boolean,
    heroFraction: Float,
    blurStartFraction: Float,
    blurEndFraction: Float,
    ultraBlurStartFraction: Float = 0.70f,
    curveAmount: Float = 0.055f,
    scrimStartFraction: Float = blurStartFraction,
    scrimMaxAlpha: Float = 0.56f,
    modifier: Modifier = Modifier,
    onReadyChanged: ((Boolean) -> Unit)? = null,
    onError: (() -> Unit)? = null,
) {
    if (videoUrl.isBlank() && fallbackArtworkUrl.isBlank()) return

    val context = LocalContext.current.applicationContext
    val currentOnReadyChanged = rememberUpdatedState(onReadyChanged)
    val currentOnError = rememberUpdatedState(onError)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    val controller = remember(videoUrl, active) {
        PortraitVideoBleedController(
            context = context,
            videoUrl = videoUrl,
            onError = {
                currentOnReadyChanged.value?.invoke(false)
                currentOnError.value?.invoke()
            },
        )
    }

    var hasAnyFrame by remember(controller) { mutableStateOf(false) }

    LaunchedEffect(controller, active) {
        controller.setOnFirstFrameUi {
            hasAnyFrame = true
            currentOnReadyChanged.value?.invoke(true)
        }
        if (active && videoUrl.isNotBlank()) {
            controller.preparePlayer()
        }
    }

    LaunchedEffect(controller, fallbackArtworkUrl) {
        val bmp = loadStaticCoverBitmap(context, fallbackArtworkUrl)
        controller.setStaticBitmap(bmp)
    }

    LaunchedEffect(controller, isPlaying, active) {
        controller.setPlaying(active && isPlaying)
    }

    LaunchedEffect(
        controller,
        heroFraction,
        blurStartFraction,
        blurEndFraction,
        ultraBlurStartFraction,
        curveAmount,
        scrimStartFraction,
        scrimMaxAlpha,
    ) {
        controller.updateShaderParams(
            heroFraction = heroFraction.coerceIn(0.42f, 0.86f),
            blurStart = blurStartFraction.coerceIn(0.25f, 0.82f),
            blurEnd = blurEndFraction.coerceIn((blurStartFraction + 0.12f).coerceAtMost(0.95f), 0.98f),
            ultraBlurStart = ultraBlurStartFraction.coerceIn(0.45f, 0.92f),
            curveAmount = curveAmount.coerceIn(0f, 0.14f),
            scrimStart = scrimStartFraction.coerceIn(0.25f, 0.90f),
            scrimMaxAlpha = scrimMaxAlpha.coerceIn(0f, 0.85f),
        )
    }

    DisposableEffect(controller) {
        onDispose {
            hasAnyFrame = false
            currentOnReadyChanged.value?.invoke(false)
            controller.release()
        }
    }

    val viewAlphaState = animateFloatAsState(
        targetValue = if (hasAnyFrame) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "portraitLiveVideoBleedAlpha",
    )

    key(controller) {
        AndroidView(
            modifier = modifier
                .fillMaxSize()
                .graphicsLayer { alpha = viewAlphaState.value },
            factory = { viewContext ->
                TextureView(viewContext).apply {
                    isOpaque = false
                    surfaceTextureListener = controller.surfaceTextureListener
                }
            },
        )
    }
}

private suspend fun loadStaticCoverBitmap(context: Context, artworkUrl: String): Bitmap? {
    val url = artworkUrl.trim()
    if (url.isEmpty()) return null
    return withContext(Dispatchers.IO) {
        try {
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(STATIC_FALLBACK_MAX_W, STATIC_FALLBACK_MAX_H)
                .scale(Scale.FILL)
                .allowHardware(false)
                .build()
            val result = context.imageLoader.execute(request)
            val drawable = (result as? SuccessResult)?.drawable ?: return@withContext null
            val srcBmp = (drawable as? BitmapDrawable)?.bitmap
            if (srcBmp != null && !srcBmp.isRecycled && srcBmp.config != Bitmap.Config.HARDWARE) {
                srcBmp.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                val w = drawable.intrinsicWidth.takeIf { it > 0 }?.coerceAtMost(STATIC_FALLBACK_MAX_W) ?: STATIC_FALLBACK_MAX_W
                val h = drawable.intrinsicHeight.takeIf { it > 0 }?.coerceAtMost(STATIC_FALLBACK_MAX_H) ?: STATIC_FALLBACK_MAX_H
                val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(out)
                drawable.setBounds(0, 0, w, h)
                drawable.draw(canvas)
                out
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load static cover fallback: ${t.message}")
            null
        }
    }
}

@OptIn(UnstableApi::class)
private class PortraitVideoBleedController(
    private val context: Context,
    private val videoUrl: String,
    private val onError: () -> Unit,
) {
    private val playerHandler = ArtworkVideoThread.handler
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Object()

    @Volatile private var disposed = false
    @Volatile private var onFirstFrameUi: (() -> Unit)? = null
    @Volatile private var reportedFirstFrame = false

    private val pendingStaticBitmap = AtomicReference<Bitmap?>(null)

    // ExoPlayer state (accessed on playerHandler)
    private var player: ExoPlayer? = null
    private var attachedSurface: Surface? = null
    private var playing = false
    private var playerPrepared = false

    // GL state (synchronized on lock)
    private var renderThread: RenderThread? = null
    private var viewportWidth = 0
    private var viewportHeight = 0
    private var viewportDirty = true
    private var paramsDirty = true
    private var videoAspectRatio = 0.75f
    private var heroFraction = 0.68f
    private var blurStart = 0.50f
    private var blurEnd = 0.76f
    private var ultraBlurStart = 0.70f
    private var curveAmount = 0.055f
    private var scrimStart = 0.50f
    private var scrimMaxAlpha = 0.56f

    fun setOnFirstFrameUi(cb: () -> Unit) {
        onFirstFrameUi = cb
    }

    fun setStaticBitmap(bitmap: Bitmap?) {
        val old = pendingStaticBitmap.getAndSet(bitmap)
        old?.takeIf { !it.isRecycled }?.recycle()
        synchronized(lock) {
            paramsDirty = true
            lock.notifyAll()
        }
    }

    val surfaceTextureListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
            synchronized(lock) {
                viewportWidth = width
                viewportHeight = height
                viewportDirty = true
                paramsDirty = true
                stopRenderThreadLocked()
                if (!disposed) {
                    renderThread = RenderThread(surface).also { it.start() }
                }
            }
        }

        override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
            synchronized(lock) {
                viewportWidth = width
                viewportHeight = height
                viewportDirty = true
                paramsDirty = true
                lock.notifyAll()
            }
        }

        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
            synchronized(lock) {
                stopRenderThreadLocked()
            }
            return true
        }

        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
    }

    fun preparePlayer() {
        playerHandler.post {
            if (disposed || playerPrepared || videoUrl.isBlank()) return@post
            playerPrepared = true
            try {
                val httpDataSourceFactory = DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(10_000)
                    .setReadTimeoutMs(15_000)

                val selector = DefaultTrackSelector(context).apply {
                    parameters = buildUponParameters()
                        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        .setTrackTypeDisabled(C.TRACK_TYPE_METADATA, true)
                        .build()
                }

                val videoPlayer = ExoPlayer.Builder(context)
                    .setRenderersFactory(DefaultRenderersFactory(context).setEnableDecoderFallback(true))
                    .setLooper(playerHandler.looper)
                    .setTrackSelector(selector)
                    .setLoadControl(createArtworkVideoLoadControl())
                    .setHandleAudioBecomingNoisy(false)
                    .build()

                player = videoPlayer

                videoPlayer.addListener(
                    object : Player.Listener {
                        override fun onVideoSizeChanged(videoSize: VideoSize) {
                            if (videoSize.width > 0 && videoSize.height > 0) {
                                val ratio = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                                synchronized(lock) {
                                    videoAspectRatio = ratio
                                    paramsDirty = true
                                    lock.notifyAll()
                                }
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            Log.w(TAG, "ExoPlayer live bleed error: ${error.errorCodeName} (${error.message})")
                            releasePlayerOnHandler()
                            mainHandler.post {
                                if (!disposed) onError()
                            }
                        }
                    },
                )

                val isHls = videoUrl.contains(".m3u8", ignoreCase = true)
                val mediaSource = if (isHls) {
                    val item = MediaItem.Builder()
                        .setUri(videoUrl)
                        .setMimeType(MimeTypes.APPLICATION_M3U8)
                        .build()
                    HlsMediaSource.Factory(httpDataSourceFactory)
                        .setAllowChunklessPreparation(true)
                        .createMediaSource(item)
                } else {
                    DefaultMediaSourceFactory(httpDataSourceFactory)
                        .createMediaSource(MediaItem.fromUri(videoUrl))
                }

                videoPlayer.volume = 0f
                videoPlayer.repeatMode = Player.REPEAT_MODE_ALL
                attachedSurface?.let { videoPlayer.setVideoSurface(it) }
                videoPlayer.setMediaSource(mediaSource)
                videoPlayer.prepare()
                videoPlayer.playWhenReady = playing
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to prepare live bleed video: ${t.message}")
                releasePlayerOnHandler()
                mainHandler.post {
                    if (!disposed) onError()
                }
            }
        }
    }

    fun setPlaying(value: Boolean) {
        playerHandler.post {
            playing = value
            if (!disposed) {
                player?.playWhenReady = value
            }
        }
    }

    fun updateShaderParams(
        heroFraction: Float,
        blurStart: Float,
        blurEnd: Float,
        ultraBlurStart: Float,
        curveAmount: Float,
        scrimStart: Float,
        scrimMaxAlpha: Float,
    ) {
        synchronized(lock) {
            this.heroFraction = heroFraction
            this.blurStart = blurStart
            this.blurEnd = blurEnd
            this.ultraBlurStart = ultraBlurStart
            this.curveAmount = curveAmount
            this.scrimStart = scrimStart
            this.scrimMaxAlpha = scrimMaxAlpha
            this.paramsDirty = true
            lock.notifyAll()
        }
    }

    fun release() {
        disposed = true
        synchronized(lock) {
            stopRenderThreadLocked()
        }
        val leftover = pendingStaticBitmap.getAndSet(null)
        leftover?.takeIf { !it.isRecycled }?.recycle()
        playerHandler.post {
            releasePlayerOnHandler()
        }
    }

    private fun attachDecoderSurface(surface: Surface) {
        playerHandler.post {
            if (disposed) {
                surface.release()
                return@post
            }
            val old = attachedSurface
            attachedSurface = surface
            player?.setVideoSurface(surface)
            if (old != null && old !== surface) {
                old.release()
            }
        }
    }

    private fun detachDecoderSurface(surface: Surface?, videoTexture: SurfaceTexture?) {
        playerHandler.post {
            if (attachedSurface === surface) {
                player?.clearVideoSurface()
                attachedSurface = null
            }
            surface?.release()
            videoTexture?.release()
        }
    }

    private fun releasePlayerOnHandler() {
        player?.clearVideoSurface()
        player?.release()
        player = null
        attachedSurface?.release()
        attachedSurface = null
    }

    private fun stopRenderThreadLocked() {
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

    private inner class RenderThread(
        private val displaySurfaceTexture: SurfaceTexture,
    ) : Thread("PortraitVideoBleedGL") {
        @Volatile private var running = true
        @Volatile private var frameAvailable = false
        private var hasReceivedVideoFrame = false
        private var hasStaticCover = false
        private var videoMix = 0f
        private var lastCrossfadeNs = 0L

        private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
        private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE

        private var videoSurfaceTexture: SurfaceTexture? = null
        private var videoSurface: Surface? = null
        private val texMatrix = FloatArray(16)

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
                mainHandler.post { if (!disposed) onError() }
                return
            }

            val renderer = PortraitVideoBleedRenderer()
            if (!renderer.init()) {
                Log.e(TAG, "PortraitVideoBleedRenderer.init failed")
                renderer.release()
                cleanupEgl()
                mainHandler.post { if (!disposed) onError() }
                return
            }

            val vTex = SurfaceTexture(renderer.oesTextureId).apply {
                setOnFrameAvailableListener {
                    synchronized(lock) {
                        frameAvailable = true
                        lock.notifyAll()
                    }
                }
            }
            val vSurf = Surface(vTex)
            videoSurfaceTexture = vTex
            videoSurface = vSurf
            attachDecoderSurface(vSurf)

            try {
                while (running) {
                    var w = 0
                    var h = 0
                    var dirtyVp = false
                    var shouldRender = false
                    var consumeVideoFrame = false
                    var staticBmpToUpload: Bitmap? = null
                    var aspect = 0.75f
                    var heroF = 0.68f
                    var bStart = 0.50f
                    var bEnd = 0.76f
                    var uStart = 0.70f
                    var curve = 0.055f
                    var sStart = 0.50f
                    var sMax = 0.56f

                    synchronized(lock) {
                        val isCrossfading = hasReceivedVideoFrame && videoMix < 0.999f
                        while (running &&
                            !frameAvailable &&
                            pendingStaticBitmap.get() == null &&
                            !isCrossfading &&
                            !((hasReceivedVideoFrame || hasStaticCover) && (paramsDirty || viewportDirty))
                        ) {
                            try {
                                lock.wait(250L)
                            } catch (_: InterruptedException) {
                                return
                            }
                        }
                        if (!running) return

                        w = viewportWidth
                        h = viewportHeight
                        dirtyVp = viewportDirty
                        viewportDirty = false
                        val hadFrame = frameAvailable
                        frameAvailable = false
                        val hadParams = paramsDirty
                        paramsDirty = false
                        staticBmpToUpload = pendingStaticBitmap.getAndSet(null)
                        aspect = videoAspectRatio
                        heroF = heroFraction
                        bStart = blurStart
                        bEnd = blurEnd
                        uStart = ultraBlurStart
                        curve = curveAmount
                        sStart = scrimStart
                        sMax = scrimMaxAlpha

                        if (hadFrame) {
                            if (!hasReceivedVideoFrame) {
                                hasReceivedVideoFrame = true
                                videoMix = if (hasStaticCover) 0f else 1f
                                lastCrossfadeNs = System.nanoTime()
                            }
                            consumeVideoFrame = true
                            shouldRender = true
                        }
                        if (staticBmpToUpload != null) {
                            shouldRender = true
                        }
                        if ((hasReceivedVideoFrame || hasStaticCover) && (hadParams || dirtyVp || (hasReceivedVideoFrame && videoMix < 0.999f))) {
                            shouldRender = true
                        }
                    }

                    staticBmpToUpload?.let { bmp ->
                        if (renderer.uploadStaticCover(bmp)) {
                            hasStaticCover = true
                        }
                    }

                    if (consumeVideoFrame) {
                        try {
                            vTex.updateTexImage()
                            vTex.getTransformMatrix(texMatrix)
                        } catch (t: Throwable) {
                            Log.w(TAG, "updateTexImage failed: ${t.message}")
                            continue
                        }
                    }

                    if (!shouldRender || w <= 0 || h <= 0 || (!hasReceivedVideoFrame && !hasStaticCover)) {
                        continue
                    }

                    val nowNs = System.nanoTime()
                    if (hasReceivedVideoFrame && videoMix < 1f) {
                        val dtSec = ((nowNs - lastCrossfadeNs) / 1_000_000_000.0).toFloat().coerceIn(0f, 0.1f)
                        lastCrossfadeNs = nowNs
                        videoMix = min(1f, videoMix + dtSec / VIDEO_CROSSFADE_DURATION_SEC)
                    } else if (!hasReceivedVideoFrame) {
                        videoMix = 0f
                    }

                    if (dirtyVp || !renderer.hasTargets) {
                        renderer.resize(w, h)
                    }

                    renderer.render(
                        texMatrix = texMatrix,
                        videoAspect = aspect,
                        videoMix = videoMix,
                        heroFrac = heroF,
                        blurStart = bStart,
                        blurEnd = bEnd,
                        ultraBlurStart = uStart,
                        curveAmount = curve,
                        scrimStart = sStart,
                        scrimMaxAlpha = sMax,
                    )

                    if (!EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
                        val err = EGL14.eglGetError()
                        if (err == EGL14.EGL_CONTEXT_LOST) {
                            Log.w(TAG, "EGL context lost")
                            break
                        }
                    } else if (!reportedFirstFrame) {
                        reportedFirstFrame = true
                        mainHandler.post {
                            if (!disposed) {
                                onFirstFrameUi?.invoke()
                            }
                        }
                    }

                    if (hasReceivedVideoFrame && videoMix < 0.999f) {
                        val elapsedMs = (System.nanoTime() - nowNs) / 1_000_000L
                        val sleepMs = 16L - elapsedMs
                        if (sleepMs > 1L) {
                            synchronized(lock) {
                                if (running && !frameAvailable) {
                                    try {
                                        lock.wait(sleepMs)
                                    } catch (_: InterruptedException) {
                                        return
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Unhandled error in PortraitVideoBleedGL loop", t)
            } finally {
                vTex.setOnFrameAvailableListener(null)
                detachDecoderSurface(videoSurface, videoSurfaceTexture)
                videoSurface = null
                videoSurfaceTexture = null
                renderer.release()
                cleanupEgl()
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
            eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, configs[0], displaySurfaceTexture, surfaceAttribs, 0)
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

private class PortraitVideoBleedRenderer {
    var oesTextureId: Int = 0
        private set
    var hasTargets: Boolean = false
        private set

    private var staticTextureId = 0
    private var staticAspect = 0.75f

    private var compositeProgram = 0
    private var kawaseDownProgram = 0
    private var kawaseUpProgram = 0
    private var progressiveProgram = 0

    private var fsTriVao = 0
    private var fsTriVbo = 0

    private var uCompVideoTex = -1
    private var uCompStaticTex = -1
    private var uCompTexMatrix = -1
    private var uCompHeroFrac = -1
    private var uCompVideoAspect = -1
    private var uCompStaticAspect = -1
    private var uCompViewAspect = -1
    private var uCompVideoMix = -1

    private var uDownTex = -1
    private var uDownHalfPixel = -1
    private var uDownOffset = -1

    private var uUpTex = -1
    private var uUpHalfPixel = -1
    private var uUpOffset = -1
    private var uUpSaturation = -1

    private var uProgSource = -1
    private var uProgLight = -1
    private var uProgMid = -1
    private var uProgDeep = -1
    private var uProgUltra = -1
    private var uProgTexelSize = -1
    private var uProgBlurStart = -1
    private var uProgBlurEnd = -1
    private var uProgUltraStart = -1
    private var uProgCurveAmount = -1
    private var uProgScrimStart = -1
    private var uProgScrimMaxAlpha = -1

    private class RenderTarget(var fbo: Int = 0, var tex: Int = 0, var w: Int = 0, var h: Int = 0)

    private val compositeTarget = RenderTarget()
    private val halfTempTarget = RenderTarget()
    private val lightTarget = RenderTarget()
    private val quarterTempTarget = RenderTarget()
    private val midTarget = RenderTarget()
    private val eighthTempTarget = RenderTarget()
    private val sixteenthTarget = RenderTarget()
    private val thirtySecondTarget = RenderTarget()
    private val sixtyFourthTarget = RenderTarget()
    private val hundredTwentyEighthTarget = RenderTarget()
    private val deepTarget = RenderTarget()
    private val ultraTarget = RenderTarget()

    private val allTargets = arrayOf(
        compositeTarget,
        halfTempTarget,
        lightTarget,
        quarterTempTarget,
        midTarget,
        eighthTempTarget,
        sixteenthTarget,
        thirtySecondTarget,
        sixtyFourthTarget,
        hundredTwentyEighthTarget,
        deepTarget,
        ultraTarget,
    )

    private var surfaceW = 0
    private var surfaceH = 0
    private var loggedGlError = false

    fun init(): Boolean {
        compositeProgram = compileProgram(FS_TRI_VS, COMPOSITE_OES_FS_300)
        if (compositeProgram == 0) {
            compositeProgram = compileProgram(FS_TRI_VS_100, COMPOSITE_OES_FS_100)
        }
        kawaseDownProgram = compileProgram(FS_TRI_VS, KAWASE_DOWN_FS)
        kawaseUpProgram = compileProgram(FS_TRI_VS, KAWASE_UP_FS)
        progressiveProgram = compileProgram(FS_TRI_VS, PROGRESSIVE_BLUR_FS)

        if (compositeProgram == 0 || kawaseDownProgram == 0 || kawaseUpProgram == 0 || progressiveProgram == 0) {
            return false
        }

        uCompVideoTex = GLES30.glGetUniformLocation(compositeProgram, "uVideoTex")
        uCompStaticTex = GLES30.glGetUniformLocation(compositeProgram, "uStaticTex")
        uCompTexMatrix = GLES30.glGetUniformLocation(compositeProgram, "uTexMatrix")
        uCompHeroFrac = GLES30.glGetUniformLocation(compositeProgram, "uHeroFrac")
        uCompVideoAspect = GLES30.glGetUniformLocation(compositeProgram, "uVideoAspect")
        uCompStaticAspect = GLES30.glGetUniformLocation(compositeProgram, "uStaticAspect")
        uCompViewAspect = GLES30.glGetUniformLocation(compositeProgram, "uViewAspect")
        uCompVideoMix = GLES30.glGetUniformLocation(compositeProgram, "uVideoMix")

        uDownTex = GLES30.glGetUniformLocation(kawaseDownProgram, "uTexture")
        uDownHalfPixel = GLES30.glGetUniformLocation(kawaseDownProgram, "uHalfPixel")
        uDownOffset = GLES30.glGetUniformLocation(kawaseDownProgram, "uOffset")

        uUpTex = GLES30.glGetUniformLocation(kawaseUpProgram, "uTexture")
        uUpHalfPixel = GLES30.glGetUniformLocation(kawaseUpProgram, "uHalfPixel")
        uUpOffset = GLES30.glGetUniformLocation(kawaseUpProgram, "uOffset")
        uUpSaturation = GLES30.glGetUniformLocation(kawaseUpProgram, "uSaturation")

        uProgSource = GLES30.glGetUniformLocation(progressiveProgram, "uSource")
        uProgLight = GLES30.glGetUniformLocation(progressiveProgram, "uLightBlur")
        uProgMid = GLES30.glGetUniformLocation(progressiveProgram, "uMidBlur")
        uProgDeep = GLES30.glGetUniformLocation(progressiveProgram, "uDeepBlur")
        uProgUltra = GLES30.glGetUniformLocation(progressiveProgram, "uUltraBlur")
        uProgTexelSize = GLES30.glGetUniformLocation(progressiveProgram, "uTexelSize")
        uProgBlurStart = GLES30.glGetUniformLocation(progressiveProgram, "uBlurStart")
        uProgBlurEnd = GLES30.glGetUniformLocation(progressiveProgram, "uBlurEnd")
        uProgUltraStart = GLES30.glGetUniformLocation(progressiveProgram, "uUltraStart")
        uProgCurveAmount = GLES30.glGetUniformLocation(progressiveProgram, "uCurveAmount")
        uProgScrimStart = GLES30.glGetUniformLocation(progressiveProgram, "uScrimStart")
        uProgScrimMaxAlpha = GLES30.glGetUniformLocation(progressiveProgram, "uScrimMaxAlpha")

        GLES30.glUseProgram(compositeProgram)
        GLES30.glUniform1i(uCompVideoTex, 0)
        GLES30.glUniform1i(uCompStaticTex, 1)

        GLES30.glUseProgram(kawaseDownProgram)
        GLES30.glUniform1i(uDownTex, 0)

        GLES30.glUseProgram(kawaseUpProgram)
        GLES30.glUniform1i(uUpTex, 0)

        GLES30.glUseProgram(progressiveProgram)
        GLES30.glUniform1i(uProgSource, 0)
        GLES30.glUniform1i(uProgLight, 1)
        GLES30.glUniform1i(uProgMid, 2)
        GLES30.glUniform1i(uProgDeep, 3)
        GLES30.glUniform1i(uProgUltra, 4)

        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        fsTriVao = vaos[0]

        val vbos = IntArray(1)
        GLES30.glGenBuffers(1, vbos, 0)
        fsTriVbo = vbos[0]

        val triData = floatArrayOf(
            -1f, -1f,
             3f, -1f,
            -1f,  3f,
        )
        val triBuf: FloatBuffer = ByteBuffer.allocateDirect(triData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(triData)
                position(0)
            }

        GLES30.glBindVertexArray(fsTriVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, fsTriVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, triData.size * 4, triBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glBindVertexArray(0)

        val oesTex = IntArray(1)
        GLES30.glGenTextures(1, oesTex, 0)
        oesTextureId = oesTex[0]
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

        val stTex = IntArray(1)
        GLES30.glGenTextures(1, stTex, 0)
        staticTextureId = stTex[0]
        configureLinearClampTex(staticTextureId)
        val darkPx = ByteBuffer.allocateDirect(4).put(byteArrayOf(0x14, 0x14, 0x1C, 0xFF.toByte()))
        darkPx.position(0)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, 1, 1, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, darkPx,
        )

        val fbos = IntArray(allTargets.size)
        val texs = IntArray(allTargets.size)
        GLES30.glGenFramebuffers(allTargets.size, fbos, 0)
        GLES30.glGenTextures(allTargets.size, texs, 0)
        for (i in allTargets.indices) {
            allTargets[i].fbo = fbos[i]
            allTargets[i].tex = texs[i]
            configureLinearClampTex(texs[i])
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_BLEND)
        return true
    }

    fun uploadStaticCover(bitmap: Bitmap): Boolean {
        if (bitmap.isRecycled || staticTextureId == 0) return false
        return try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return false
            val buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
            bitmap.copyPixelsToBuffer(buf)
            buf.position(0)

            GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
            GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, staticTextureId)
            GLES30.glTexImage2D(
                GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0,
                GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf,
            )
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
            staticAspect = w.toFloat() / h.toFloat()
            true
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to upload static cover texture: ${t.message}")
            false
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun resize(width: Int, height: Int) {
        if (width <= 0 || height <= 0) return
        surfaceW = width
        surfaceH = height

        val compScale = min(1f, MAX_COMPOSITE_WIDTH.toFloat() / width.toFloat())
        val cw = max(2, (width * compScale).roundToInt())
        val ch = max(2, (height * compScale).roundToInt())

        if (compositeTarget.w == cw && compositeTarget.h == ch && hasTargets) return

        val w2 = max(2, cw / 2)
        val h2 = max(2, ch / 2)
        val w4 = max(2, cw / 4)
        val h4 = max(2, ch / 4)
        val w8 = max(2, cw / 8)
        val h8 = max(2, ch / 8)
        val w16 = max(4, cw / 16)
        val h16 = max(4, ch / 16)
        val w32 = max(4, cw / 32)
        val h32 = max(4, ch / 32)
        val w64 = max(4, cw / 64)
        val h64 = max(4, ch / 64)
        val w128 = max(4, cw / 128)
        val h128 = max(4, ch / 128)

        var ok = true
        ok = ok && allocateTarget(compositeTarget, cw, ch)
        ok = ok && allocateTarget(halfTempTarget, w2, h2)
        ok = ok && allocateTarget(lightTarget, w2, h2)
        ok = ok && allocateTarget(quarterTempTarget, w4, h4)
        ok = ok && allocateTarget(midTarget, w4, h4)
        ok = ok && allocateTarget(eighthTempTarget, w8, h8)
        ok = ok && allocateTarget(sixteenthTarget, w16, h16)
        ok = ok && allocateTarget(thirtySecondTarget, w32, h32)
        ok = ok && allocateTarget(sixtyFourthTarget, w64, h64)
        ok = ok && allocateTarget(hundredTwentyEighthTarget, w128, h128)
        ok = ok && allocateTarget(deepTarget, w8, h8)
        ok = ok && allocateTarget(ultraTarget, w32, h32)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        hasTargets = ok
    }

    fun render(
        texMatrix: FloatArray,
        videoAspect: Float,
        videoMix: Float,
        heroFrac: Float,
        blurStart: Float,
        blurEnd: Float,
        ultraBlurStart: Float,
        curveAmount: Float,
        scrimStart: Float,
        scrimMaxAlpha: Float,
    ) {
        if (!hasTargets || surfaceW <= 0 || surfaceH <= 0) return

        GLES30.glBindVertexArray(fsTriVao)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, compositeTarget.fbo)
        GLES30.glViewport(0, 0, compositeTarget.w, compositeTarget.h)
        GLES30.glUseProgram(compositeProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, staticTextureId)
        GLES30.glUniformMatrix4fv(uCompTexMatrix, 1, false, texMatrix, 0)
        GLES30.glUniform1f(uCompHeroFrac, heroFrac)
        GLES30.glUniform1f(uCompVideoAspect, videoAspect.coerceAtLeast(0.1f))
        GLES30.glUniform1f(uCompStaticAspect, staticAspect.coerceAtLeast(0.1f))
        GLES30.glUniform1f(uCompViewAspect, surfaceW.toFloat() / surfaceH.toFloat())
        GLES30.glUniform1f(uCompVideoMix, videoMix.coerceIn(0f, 1f))
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, 0)

        runKawaseDown(src = compositeTarget, dst = halfTempTarget, offset = 0.85f)
        runKawaseUp(src = halfTempTarget, dst = lightTarget, offset = 0.85f, saturation = 1.03f)

        runKawaseDown(src = lightTarget, dst = quarterTempTarget, offset = 1.45f)
        runKawaseUp(src = quarterTempTarget, dst = midTarget, offset = 1.45f, saturation = 1.09f)

        runKawaseDown(src = midTarget, dst = eighthTempTarget, offset = 2.5f)
        runKawaseDown(src = eighthTempTarget, dst = sixteenthTarget, offset = 3.2f)
        runKawaseDown(src = sixteenthTarget, dst = thirtySecondTarget, offset = 3.8f)

        // Ultra-wide wash dissolves the seekbar-to-bottom zone into a ~2-color gradient.
        runKawaseDown(src = thirtySecondTarget, dst = sixtyFourthTarget, offset = 5.0f)
        runKawaseDown(src = sixtyFourthTarget, dst = hundredTwentyEighthTarget, offset = 5.5f)
        runKawaseUp(src = hundredTwentyEighthTarget, dst = sixtyFourthTarget, offset = 5.0f, saturation = 1.0f)
        runKawaseUp(src = sixtyFourthTarget, dst = ultraTarget, offset = 4.4f, saturation = 1.28f)

        runKawaseUp(src = thirtySecondTarget, dst = sixteenthTarget, offset = 3.8f, saturation = 1.0f)
        runKawaseUp(src = sixteenthTarget, dst = eighthTempTarget, offset = 3.2f, saturation = 1.0f)
        runKawaseUp(src = eighthTempTarget, dst = deepTarget, offset = 2.6f, saturation = 1.22f)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, surfaceW, surfaceH)
        GLES30.glUseProgram(progressiveProgram)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, compositeTarget.tex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, lightTarget.tex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, midTarget.tex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, deepTarget.tex)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ultraTarget.tex)

        GLES30.glUniform2f(uProgTexelSize, 1.0f / surfaceW.toFloat(), 1.0f / surfaceH.toFloat())
        GLES30.glUniform1f(uProgBlurStart, blurStart)
        GLES30.glUniform1f(uProgBlurEnd, blurEnd)
        GLES30.glUniform1f(uProgUltraStart, ultraBlurStart)
        GLES30.glUniform1f(uProgCurveAmount, curveAmount)
        GLES30.glUniform1f(uProgScrimStart, scrimStart)
        GLES30.glUniform1f(uProgScrimMaxAlpha, scrimMaxAlpha)

        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE4)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE3)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE2)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glBindVertexArray(0)

        if (!loggedGlError) {
            val err = GLES30.glGetError()
            if (err != GLES30.GL_NO_ERROR) {
                loggedGlError = true
                Log.e(TAG, "OpenGL error during render: 0x${Integer.toHexString(err)}")
            }
        }
    }

    fun release() {
        if (compositeProgram != 0) GLES30.glDeleteProgram(compositeProgram)
        if (kawaseDownProgram != 0) GLES30.glDeleteProgram(kawaseDownProgram)
        if (kawaseUpProgram != 0) GLES30.glDeleteProgram(kawaseUpProgram)
        if (progressiveProgram != 0) GLES30.glDeleteProgram(progressiveProgram)
        if (fsTriVao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(fsTriVao), 0)
        if (fsTriVbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(fsTriVbo), 0)
        if (oesTextureId != 0) GLES30.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
        if (staticTextureId != 0) GLES30.glDeleteTextures(1, intArrayOf(staticTextureId), 0)

        val fbos = allTargets.map { it.fbo }.filter { it != 0 }.toIntArray()
        if (fbos.isNotEmpty()) GLES30.glDeleteFramebuffers(fbos.size, fbos, 0)
        val texs = allTargets.map { it.tex }.filter { it != 0 }.toIntArray()
        if (texs.isNotEmpty()) GLES30.glDeleteTextures(texs.size, texs, 0)

        compositeProgram = 0
        kawaseDownProgram = 0
        kawaseUpProgram = 0
        progressiveProgram = 0
        fsTriVao = 0
        fsTriVbo = 0
        oesTextureId = 0
        staticTextureId = 0
        for (t in allTargets) {
            t.fbo = 0
            t.tex = 0
            t.w = 0
            t.h = 0
        }
        hasTargets = false
    }

    private fun runKawaseDown(src: RenderTarget, dst: RenderTarget, offset: Float) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst.fbo)
        GLES30.glViewport(0, 0, dst.w, dst.h)
        GLES30.glUseProgram(kawaseDownProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.tex)
        GLES30.glUniform2f(uDownHalfPixel, 0.5f / src.w.toFloat(), 0.5f / src.h.toFloat())
        GLES30.glUniform1f(uDownOffset, offset)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    private fun runKawaseUp(src: RenderTarget, dst: RenderTarget, offset: Float, saturation: Float) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, dst.fbo)
        GLES30.glViewport(0, 0, dst.w, dst.h)
        GLES30.glUseProgram(kawaseUpProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, src.tex)
        GLES30.glUniform2f(uUpHalfPixel, 0.5f / src.w.toFloat(), 0.5f / src.h.toFloat())
        GLES30.glUniform1f(uUpOffset, offset)
        GLES30.glUniform1f(uUpSaturation, saturation)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }

    private fun allocateTarget(target: RenderTarget, w: Int, h: Int): Boolean {
        target.w = w
        target.h = h
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, target.tex)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, w, h, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null,
        )
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.fbo)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D, target.tex, 0,
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            Log.e(TAG, "Incomplete FBO (${w}x${h}): 0x${Integer.toHexString(status)}")
            return false
        }
        return true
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

private const val FS_TRI_VS = """#version 300 es
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

private const val FS_TRI_VS_100 = """#version 100
attribute vec2 aPos;
varying vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

private const val COMPOSITE_OES_FS_300 = """#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
precision highp float;

in vec2 vUv;
out vec4 outColor;

uniform samplerExternalOES uVideoTex;
uniform sampler2D uStaticTex;
uniform mat4 uTexMatrix;
uniform float uHeroFrac;
uniform float uVideoAspect;
uniform float uStaticAspect;
uniform float uViewAspect;
uniform float uVideoMix;

vec2 centerCropUv(float x, float y, float srcAspect, float dstAspect) {
    float u = x;
    float v = y;
    if (srcAspect > dstAspect) {
        u = (u - 0.5) * (dstAspect / max(0.001, srcAspect)) + 0.5;
    } else {
        v = (v - 0.5) * (srcAspect / max(0.001, dstAspect)) + 0.5;
    }
    return clamp(vec2(u, v), vec2(0.0), vec2(1.0));
}

void main() {
    float screenY = 1.0 - vUv.y;
    float heroNormY;
    if (screenY <= uHeroFrac) {
        heroNormY = screenY / max(0.001, uHeroFrac);
    } else {
        float reflectH = max(0.001, 1.0 - uHeroFrac);
        float sampleH = min(uHeroFrac, reflectH * 0.62);
        float r = clamp((screenY - uHeroFrac) / reflectH, 0.0, 1.0);
        heroNormY = 1.0 - r * (sampleH / max(0.001, uHeroFrac));
    }

    float clampedHeroY = clamp(heroNormY, 0.0, 1.0);
    float heroAspect = uViewAspect / max(0.001, uHeroFrac);

    vec3 staticRgb = vec3(0.0);
    if (uVideoMix < 0.999) {
        vec2 stUv = centerCropUv(vUv.x, clampedHeroY, uStaticAspect, heroAspect);
        staticRgb = texture(uStaticTex, stUv).rgb;
    }

    vec3 videoRgb = staticRgb;
    if (uVideoMix > 0.001) {
        float glY = 1.0 - clampedHeroY;
        vec2 vidBase = centerCropUv(vUv.x, glY, uVideoAspect, heroAspect);
        vec2 videoUv = (uTexMatrix * vec4(vidBase.x, vidBase.y, 0.0, 1.0)).xy;
        videoRgb = texture(uVideoTex, videoUv).rgb;
    }

    outColor = vec4(mix(staticRgb, videoRgb, clamp(uVideoMix, 0.0, 1.0)), 1.0);
}
"""

private const val COMPOSITE_OES_FS_100 = """#version 100
#extension GL_OES_EGL_image_external : require
precision highp float;

varying vec2 vUv;

uniform samplerExternalOES uVideoTex;
uniform sampler2D uStaticTex;
uniform mat4 uTexMatrix;
uniform float uHeroFrac;
uniform float uVideoAspect;
uniform float uStaticAspect;
uniform float uViewAspect;
uniform float uVideoMix;

vec2 centerCropUv(float x, float y, float srcAspect, float dstAspect) {
    float u = x;
    float v = y;
    if (srcAspect > dstAspect) {
        u = (u - 0.5) * (dstAspect / max(0.001, srcAspect)) + 0.5;
    } else {
        v = (v - 0.5) * (srcAspect / max(0.001, dstAspect)) + 0.5;
    }
    return clamp(vec2(u, v), vec2(0.0), vec2(1.0));
}

void main() {
    float screenY = 1.0 - vUv.y;
    float heroNormY;
    if (screenY <= uHeroFrac) {
        heroNormY = screenY / max(0.001, uHeroFrac);
    } else {
        float reflectH = max(0.001, 1.0 - uHeroFrac);
        float sampleH = min(uHeroFrac, reflectH * 0.62);
        float r = clamp((screenY - uHeroFrac) / reflectH, 0.0, 1.0);
        heroNormY = 1.0 - r * (sampleH / max(0.001, uHeroFrac));
    }

    float clampedHeroY = clamp(heroNormY, 0.0, 1.0);
    float heroAspect = uViewAspect / max(0.001, uHeroFrac);

    vec3 staticRgb = vec3(0.0);
    if (uVideoMix < 0.999) {
        vec2 stUv = centerCropUv(vUv.x, clampedHeroY, uStaticAspect, heroAspect);
        staticRgb = texture2D(uStaticTex, stUv).rgb;
    }

    vec3 videoRgb = staticRgb;
    if (uVideoMix > 0.001) {
        float glY = 1.0 - clampedHeroY;
        vec2 vidBase = centerCropUv(vUv.x, glY, uVideoAspect, heroAspect);
        vec2 videoUv = (uTexMatrix * vec4(vidBase.x, vidBase.y, 0.0, 1.0)).xy;
        videoRgb = texture2D(uVideoTex, videoUv).rgb;
    }

    gl_FragColor = vec4(mix(staticRgb, videoRgb, clamp(uVideoMix, 0.0, 1.0)), 1.0);
}
"""

private const val KAWASE_DOWN_FS = """#version 300 es
precision highp float;

in vec2 vUv;
out vec4 outColor;

uniform sampler2D uTexture;
uniform vec2 uHalfPixel;
uniform float uOffset;

void main() {
    vec2 hp = uHalfPixel * uOffset;
    vec4 sum = texture(uTexture, vUv) * 4.0;
    sum += texture(uTexture, clamp(vUv - hp, vec2(0.0), vec2(1.0)));
    sum += texture(uTexture, clamp(vUv + hp, vec2(0.0), vec2(1.0)));
    sum += texture(uTexture, clamp(vUv + vec2(hp.x, -hp.y), vec2(0.0), vec2(1.0)));
    sum += texture(uTexture, clamp(vUv - vec2(hp.x, -hp.y), vec2(0.0), vec2(1.0)));
    outColor = sum * 0.125;
}
"""

private const val KAWASE_UP_FS = """#version 300 es
precision highp float;

in vec2 vUv;
out vec4 outColor;

uniform sampler2D uTexture;
uniform vec2 uHalfPixel;
uniform float uOffset;
uniform float uSaturation;

void main() {
    vec2 hp = uHalfPixel * uOffset;
    vec4 sum = texture(uTexture, clamp(vUv + vec2(-hp.x * 2.0, 0.0), vec2(0.0), vec2(1.0)));
    sum += texture(uTexture, clamp(vUv + vec2(-hp.x,  hp.y), vec2(0.0), vec2(1.0))) * 2.0;
    sum += texture(uTexture, clamp(vUv + vec2(0.0,    hp.y * 2.0), vec2(0.0), vec2(1.0)));
    sum += texture(uTexture, clamp(vUv + vec2( hp.x,  hp.y), vec2(0.0), vec2(1.0))) * 2.0;
    sum += texture(uTexture, clamp(vUv + vec2( hp.x * 2.0, 0.0), vec2(0.0), vec2(1.0)));
    sum += texture(uTexture, clamp(vUv + vec2( hp.x, -hp.y), vec2(0.0), vec2(1.0))) * 2.0;
    sum += texture(uTexture, clamp(vUv + vec2(0.0,   -hp.y * 2.0), vec2(0.0), vec2(1.0)));
    sum += texture(uTexture, clamp(vUv + vec2(-hp.x, -hp.y), vec2(0.0), vec2(1.0))) * 2.0;
    vec3 rgb = (sum / 12.0).rgb;

    if (abs(uSaturation - 1.0) > 0.001) {
        float luma = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
        rgb = clamp(mix(vec3(luma), rgb, uSaturation), 0.0, 1.0);
    }

    outColor = vec4(rgb, 1.0);
}
"""

private const val PROGRESSIVE_BLUR_FS = """#version 300 es
precision highp float;

in vec2 vUv;
out vec4 outColor;

uniform sampler2D uSource;
uniform sampler2D uLightBlur;
uniform sampler2D uMidBlur;
uniform sampler2D uDeepBlur;
uniform sampler2D uUltraBlur;
uniform vec2 uTexelSize;
uniform float uBlurStart;
uniform float uBlurEnd;
uniform float uUltraStart;
uniform float uCurveAmount;
uniform float uScrimStart;
uniform float uScrimMaxAlpha;

const float TWO_PI = 6.28318531;

float smootherstep(float x) {
    float c = clamp(x, 0.0, 1.0);
    return c * c * c * (c * (c * 6.0 - 15.0) + 10.0);
}

float interleavedGradientNoise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

vec3 sampleFineGaussian(sampler2D tex, vec2 uv, float radiusPx) {
    if (radiusPx <= 0.15) {
        return texture(tex, uv).rgb;
    }
    vec2 stepUv = uTexelSize * radiusPx;
    vec3 sum = texture(tex, uv).rgb * 4.0;
    sum += texture(tex, clamp(uv + vec2( stepUv.x, 0.0), vec2(0.0), vec2(1.0))).rgb * 2.0;
    sum += texture(tex, clamp(uv + vec2(-stepUv.x, 0.0), vec2(0.0), vec2(1.0))).rgb * 2.0;
    sum += texture(tex, clamp(uv + vec2(0.0,  stepUv.y), vec2(0.0), vec2(1.0))).rgb * 2.0;
    sum += texture(tex, clamp(uv + vec2(0.0, -stepUv.y), vec2(0.0), vec2(1.0))).rgb * 2.0;
    sum += texture(tex, clamp(uv + vec2( stepUv.x,  stepUv.y), vec2(0.0), vec2(1.0))).rgb;
    sum += texture(tex, clamp(uv + vec2(-stepUv.x,  stepUv.y), vec2(0.0), vec2(1.0))).rgb;
    sum += texture(tex, clamp(uv + vec2( stepUv.x, -stepUv.y), vec2(0.0), vec2(1.0))).rgb;
    sum += texture(tex, clamp(uv + vec2(-stepUv.x, -stepUv.y), vec2(0.0), vec2(1.0))).rgb;
    return sum * (1.0 / 16.0);
}

vec3 sampleDeepSpread(sampler2D tex, vec2 uv, float radiusPx) {
    vec3 sum = texture(tex, uv).rgb * 2.0;
    float total = 2.0;
    if (radiusPx > 0.25) {
        const int RING = 8;
        for (int i = 0; i < RING; ++i) {
            float theta = (float(i) / float(RING)) * TWO_PI;
            vec2 dir = vec2(cos(theta), sin(theta)) * uTexelSize;
            sum += texture(tex, clamp(uv + dir * (radiusPx * 0.5), vec2(0.0), vec2(1.0))).rgb * 1.25;
            sum += texture(tex, clamp(uv + dir * radiusPx, vec2(0.0), vec2(1.0))).rgb;
            total += 2.25;
        }
    }
    return sum / total;
}

void main() {
    float screenY = 1.0 - vUv.y;
    float dx = (vUv.x - 0.5) * 2.0;
    float yCurved = screenY + uCurveAmount * (dx * dx);

    float topScrim = (1.0 - smootherstep(screenY / 0.14)) * 0.22;
    float scrimRaw = clamp((yCurved - uScrimStart) / max(0.001, 1.0 - uScrimStart), 0.0, 1.0);
    float scrimSmooth = smootherstep(scrimRaw);
    float bottomScrim = pow(scrimSmooth, 1.45) * uScrimMaxAlpha;
    float scrimAlpha = clamp(topScrim + bottomScrim, 0.0, 1.0);

    vec3 sharpRgb = texture(uSource, vUv).rgb;
    float rawT = clamp((yCurved - uBlurStart) / max(0.001, uBlurEnd - uBlurStart), 0.0, 1.0);
    vec3 baseRgb = sharpRgb;

    if (rawT > 0.0005) {
        // Front-loaded smooth ramp so visible blur starts immediately at the title text
        // instead of stalling in a flat toe.
        float p = smoothstep(0.0, 1.0, pow(rawT, 0.78));
        float stage = p * 3.0;

        vec3 blurredRgb;
        if (stage < 1.0) {
            float w = smoothstep(0.0, 1.0, stage);
            vec3 nearRgb = sampleFineGaussian(uSource, vUv, w * 2.8);
            vec3 lightRgb = texture(uLightBlur, vUv).rgb;
            blurredRgb = mix(nearRgb, lightRgb, w);
        } else if (stage < 2.0) {
            float w = smoothstep(0.0, 1.0, stage - 1.0);
            vec3 lightRgb = texture(uLightBlur, vUv).rgb;
            vec3 midRgb = texture(uMidBlur, vUv).rgb;
            blurredRgb = mix(lightRgb, midRgb, w);
        } else {
            float w = smoothstep(0.0, 1.0, stage - 2.0);
            vec3 midRgb = texture(uMidBlur, vUv).rgb;
            vec3 deepRgb = sampleDeepSpread(uDeepBlur, vUv, w * 42.0);
            blurredRgb = mix(midRgb, deepRgb, w);
        }

        float blurAlpha = smoothstep(0.0, 1.0, rawT / 0.04);
        baseRgb = mix(sharpRgb, blurredRgb, blurAlpha);
    }

    float ultraEnd = min(0.95, uUltraStart + 0.14);
    float ultraRaw = clamp((yCurved - uUltraStart) / max(0.001, ultraEnd - uUltraStart), 0.0, 1.0);
    float ultraMix = smootherstep(pow(ultraRaw, 0.78));
    if (ultraMix > 0.001) {
        vec3 ultraRgb = sampleDeepSpread(uUltraBlur, vUv, 120.0 * ultraMix);
        baseRgb = mix(baseRgb, ultraRgb, ultraMix);
    }

    vec3 outRgb = baseRgb * (1.0 - scrimAlpha);
    float ign = interleavedGradientNoise(gl_FragCoord.xy);
    float dither = (ign - 0.5) / 255.0;
    outRgb = clamp(outRgb + vec3(dither), vec3(0.0), vec3(1.0));

    outColor = vec4(outRgb, 1.0);
}
"""
