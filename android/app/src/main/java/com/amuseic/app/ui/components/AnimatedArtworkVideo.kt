package com.amuseic.app.ui.components

import android.graphics.Matrix
import android.util.Log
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlin.math.roundToInt

private const val TAG = "AnimatedArtworkVideo"

/**
 * Plays looping muted Apple Music animated artwork (fMP4/CMAF HLS `.m3u8` via the
 * local Rust artwork cache proxy, or direct MP4) using Media3 ExoPlayer on a
 * center-cropped [TextureView].
 *
 * Keeps a single [ExoPlayer] instance across URL changes so [AndroidView] never
 * holds a stale closure, disables audio tracks and audio focus so it never
 * interrupts music playback, and crossfades in only once the first video frame
 * has actually rendered.
 */
@OptIn(UnstableApi::class)
@Composable
fun AnimatedArtworkVideo(
    videoUrl: String,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    if (videoUrl.isBlank()) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var firstFrameRendered by remember { mutableStateOf(false) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    val textureViewRef = remember { arrayOfNulls<TextureView>(1) }

    val httpDataSourceFactory = remember {
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
    }

    val hlsSourceFactory = remember(httpDataSourceFactory) {
        HlsMediaSource.Factory(httpDataSourceFactory)
            .setAllowChunklessPreparation(true)
    }

    val defaultSourceFactory = remember(httpDataSourceFactory) {
        DefaultMediaSourceFactory(httpDataSourceFactory)
    }

    val player = remember(context) {
        ExoPlayer.Builder(context.applicationContext)
            .setHandleAudioBecomingNoisy(false)
            .build()
            .apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                trackSelectionParameters = trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                    .build()
            }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameRendered = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val effectiveW = (videoSize.width * videoSize.pixelWidthHeightRatio)
                        .roundToInt()
                        .coerceAtLeast(1)
                    videoWidth = effectiveW
                    videoHeight = videoSize.height
                    textureViewRef[0]?.let { tv ->
                        applyCenterCropTransform(tv, effectiveW, videoSize.height)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TAG, "ExoPlayer animated artwork error: ${error.errorCodeName} (${error.message})")
                firstFrameRendered = false
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            textureViewRef[0]?.let { tv ->
                player.clearVideoTextureView(tv)
            }
            textureViewRef[0] = null
            player.release()
        }
    }

    DisposableEffect(lifecycleOwner, player) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(videoUrl) {
        firstFrameRendered = false
        videoWidth = 0
        videoHeight = 0
        try {
            val isHls = videoUrl.contains(".m3u8", ignoreCase = true)
            val mediaSource = if (isHls) {
                val item = MediaItem.Builder()
                    .setUri(videoUrl)
                    .setMimeType(MimeTypes.APPLICATION_M3U8)
                    .build()
                hlsSourceFactory.createMediaSource(item)
            } else {
                defaultSourceFactory.createMediaSource(MediaItem.fromUri(videoUrl))
            }
            player.setMediaSource(mediaSource)
            player.prepare()
            player.playWhenReady = isPlaying && isResumed
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to load animated artwork URL: ${t.message}")
            firstFrameRendered = false
        }
    }

    LaunchedEffect(isPlaying, isResumed) {
        player.playWhenReady = isPlaying && isResumed
    }

    val videoAlpha by animateFloatAsState(
        targetValue = if (firstFrameRendered) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "animatedArtworkAlpha",
    )

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .alpha(videoAlpha),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = false
                    addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
                        applyCenterCropTransform(view as TextureView, videoWidth, videoHeight)
                    }
                    textureViewRef[0] = this
                    player.setVideoTextureView(this)
                }
            },
            update = { tv ->
                textureViewRef[0] = tv
                applyCenterCropTransform(tv, videoWidth, videoHeight)
            },
        )
    }
}

private fun applyCenterCropTransform(
    textureView: TextureView,
    videoWidth: Int,
    videoHeight: Int,
) {
    val viewW = textureView.width
    val viewH = textureView.height
    if (viewW <= 0 || viewH <= 0 || videoWidth <= 0 || videoHeight <= 0) return

    val viewRatio = viewW.toFloat() / viewH.toFloat()
    val videoRatio = videoWidth.toFloat() / videoHeight.toFloat()

    val scaleX: Float
    val scaleY: Float
    if (videoRatio > viewRatio) {
        scaleX = videoRatio / viewRatio
        scaleY = 1f
    } else {
        scaleX = 1f
        scaleY = viewRatio / videoRatio
    }

    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
    textureView.setTransform(matrix)
}
