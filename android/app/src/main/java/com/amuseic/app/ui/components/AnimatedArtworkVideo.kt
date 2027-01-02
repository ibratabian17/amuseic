package com.amuseic.app.ui.components

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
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
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector

private const val TAG = "AnimatedArtworkVideo"

internal object ArtworkVideoThread {
    private val thread = HandlerThread("ArtworkVideo").apply { start() }
    val handler = Handler(thread.looper)
}

@OptIn(UnstableApi::class)
internal fun createArtworkVideoLoadControl(): DefaultLoadControl =
    DefaultLoadControl.Builder()
        .setBufferDurationsMs(10_000, 30_000, 1_000, 2_000)
        // Artwork shares the heap with the audio player and image cache.
        .setTargetBufferBytes(8 * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(false)
        .build()

/**
 * Loops muted animated artwork on a dedicated ExoPlayer looper thread with audio/text tracks disabled.
 */
@OptIn(UnstableApi::class)
@Composable
fun AnimatedArtworkVideo(
    videoUrl: String,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onReadyChanged: ((Boolean) -> Unit)? = null,
    onError: (() -> Unit)? = null,
) {
    if (videoUrl.isBlank()) return

    val context = LocalContext.current.applicationContext
    val currentOnReadyChanged = rememberUpdatedState(onReadyChanged)
    val currentOnError = rememberUpdatedState(onError)
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    val session = remember(videoUrl, active) { ArtworkVideoSession() }
    var firstFrameRendered by remember(session) { mutableStateOf(false) }
    var videoAspectRatio by remember(session) { mutableFloatStateOf(0f) }

    LaunchedEffect(session) {
        if (!active) return@LaunchedEffect
        session.prepare(
            context = context,
            videoUrl = videoUrl,
            onReady = {
                firstFrameRendered = true
                currentOnReadyChanged.value?.invoke(true)
            },
            onAspectRatio = { ratio ->
                if (ratio > 0f) videoAspectRatio = ratio
            },
            onError = {
                firstFrameRendered = false
                currentOnReadyChanged.value?.invoke(false)
                currentOnError.value?.invoke()
            },
        )
    }

    DisposableEffect(session) {
        onDispose {
            firstFrameRendered = false
            currentOnReadyChanged.value?.invoke(false)
            session.release()
        }
    }

    LaunchedEffect(session, isPlaying, active) {
        session.setPlaying(active && isPlaying)
    }

    val videoAlphaState = animateFloatAsState(
        targetValue = if (firstFrameRendered) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "animatedArtworkAlpha",
    )

    Box(modifier = modifier.clipToBounds()) {
        key(session) {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = videoAlphaState.value },
                factory = { viewContext ->
                    TextureView(viewContext).apply {
                        isOpaque = false
                        surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                            override fun onSurfaceTextureAvailable(
                                texture: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                applyCenterCropTransform(this@apply, videoAspectRatio, width, height)
                                session.attachSurface(Surface(texture))
                            }

                            override fun onSurfaceTextureSizeChanged(
                                texture: SurfaceTexture,
                                width: Int,
                                height: Int,
                            ) {
                                applyCenterCropTransform(this@apply, videoAspectRatio, width, height)
                            }

                            override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit

                            override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                                // Keep the texture alive until the decoder has detached on its own looper.
                                session.detachSurface(texture)
                                return false
                            }
                        }
                    }
                },
                update = { tv ->
                    applyCenterCropTransform(tv, videoAspectRatio, tv.width, tv.height)
                },
            )
        }
    }
}

@OptIn(UnstableApi::class)
private class ArtworkVideoSession {
    private val handler = ArtworkVideoThread.handler
    private val mainHandler = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var surface: Surface? = null
    private var playing = false
    private var released = false

    @Volatile
    private var disposed = false

    fun prepare(
        context: Context,
        videoUrl: String,
        onReady: () -> Unit,
        onAspectRatio: (Float) -> Unit,
        onError: () -> Unit,
    ) {
        fun notify(action: () -> Unit) {
            mainHandler.post { if (!disposed) action() }
        }

        handler.post {
            if (disposed || released) return@post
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
                    .setLooper(handler.looper)
                    .setTrackSelector(selector)
                    .setLoadControl(createArtworkVideoLoadControl())
                    .setHandleAudioBecomingNoisy(false)
                    .build()

                player = videoPlayer

                videoPlayer.addListener(
                    object : Player.Listener {
                        override fun onRenderedFirstFrame() {
                            notify(onReady)
                        }

                        override fun onVideoSizeChanged(videoSize: VideoSize) {
                            if (videoSize.width > 0 && videoSize.height > 0) {
                                val ratio = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                                notify { onAspectRatio(ratio) }
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            Log.w(TAG, "ExoPlayer animated artwork error: ${error.errorCodeName} (${error.message})")
                            releasePlayer()
                            notify(onError)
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
                videoPlayer.setVideoSurface(surface)
                videoPlayer.setMediaSource(mediaSource)
                videoPlayer.prepare()
                videoPlayer.playWhenReady = playing
            } catch (t: Throwable) {
                Log.w(TAG, "Failed to prepare animated artwork URL: ${t.message}")
                releasePlayer()
                notify(onError)
            }
        }
    }

    fun setPlaying(value: Boolean) {
        handler.post {
            playing = value
            if (!disposed && !released) {
                player?.playWhenReady = value
            }
        }
    }

    fun attachSurface(value: Surface) {
        handler.post {
            if (disposed || released) {
                value.release()
            } else {
                player?.setVideoSurface(value)
                surface?.release()
                surface = value
            }
        }
    }

    fun detachSurface(texture: SurfaceTexture) {
        handler.post {
            player?.clearVideoSurface()
            surface?.release()
            surface = null
            texture.release()
        }
    }

    fun release() {
        disposed = true
        handler.post {
            released = true
            releasePlayer()
            surface?.release()
            surface = null
        }
    }

    private fun releasePlayer() {
        player?.release()
        player = null
    }
}

private fun applyCenterCropTransform(
    textureView: TextureView,
    videoAspectRatio: Float,
    viewWidth: Int,
    viewHeight: Int,
) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoAspectRatio <= 0f) return

    val viewRatio = viewWidth.toFloat() / viewHeight.toFloat()
    val scaleX: Float
    val scaleY: Float
    if (videoAspectRatio > viewRatio) {
        scaleX = videoAspectRatio / viewRatio
        scaleY = 1f
    } else {
        scaleX = 1f
        scaleY = viewRatio / videoAspectRatio
    }

    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    textureView.setTransform(matrix)
}
