package com.amuseic.app.tv

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.util.Log
import android.view.KeyEvent as AndroidKeyEvent
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.tv.material3.Icon
import androidx.tv.material3.IconButton
import androidx.tv.material3.IconButtonDefaults
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.amuseic.app.bridge.NowPlayingUi
import com.amuseic.app.ui.components.AmuseicIcons
import com.amuseic.app.ui.components.ExpressiveLoadingIndicator
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

private const val TV_VIDEO_TAG = "TvMusicVideoPlayer"

private data class TvVideoSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

private data class TvVideoSubtitleTrack(
    val language: String,
    val name: String,
    val cues: List<TvVideoSubtitleCue>,
)

private data class TvVideoAudioTrack(
    val index: Int,
    val name: String,
    val language: String,
    val channels: String,
    val isDefault: Boolean,
)

private val tvVideoJson = Json { ignoreUnknownKeys = true; isLenient = true }

private fun parseTvVideoSubtitles(raw: String): List<TvVideoSubtitleTrack> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = tvVideoJson.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val lang = obj["language"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { lang.ifBlank { "Subtitles" } }
            val cues = (obj["cues"] as? JsonArray).orEmpty().mapNotNull { cel ->
                val co = cel as? JsonObject ?: return@mapNotNull null
                val start = co["start_ms"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val end = co["end_ms"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val text = co["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (text.isBlank()) null else TvVideoSubtitleCue(start, end, text)
            }
            TvVideoSubtitleTrack(language = lang, name = name, cues = cues)
        }
    }.getOrDefault(emptyList())
}

private fun parseTvVideoAudioTracks(raw: String): List<TvVideoAudioTrack> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = tvVideoJson.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        arr.mapIndexedNotNull { idx, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val index = obj["index"]?.jsonPrimitive?.intOrNull ?: idx
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { "Audio ${idx + 1}" }
            val language = obj["language"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val channels = obj["channels"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val isDefault = obj["is_default"]?.jsonPrimitive?.booleanOrNull ?: (idx == 0)
            TvVideoAudioTrack(index, name, language, channels, isDefault)
        }
    }.getOrDefault(emptyList())
}

private fun isTvCcOff(lang: String): Boolean =
    lang.isBlank() || lang.equals("off", ignoreCase = true)

@OptIn(UnstableApi::class)
@Composable
fun TvMusicVideoPlayerOverlay(
    nowPlaying: NowPlayingUi,
    ccLanguage: String,
    onSelectCcLanguage: (String) -> Unit,
    onSyncProgress: (Long, Long) -> Unit,
    onSyncPlaying: (Boolean) -> Unit,
    onVideoEnded: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val videoUrl = nowPlaying.videoUrl.trim()
    val isPreparingSource = videoUrl.isEmpty()
    val context = LocalContext.current

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }
    val positionMsState = remember { mutableLongStateOf(0L) }
    val durationMsState = remember { mutableLongStateOf(nowPlaying.track.durationMs.coerceAtLeast(0L)) }
    var showCcDialog by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var availableTextLangs by remember { mutableStateOf<List<String>>(emptyList()) }
    var audioTrackGroups by remember { mutableStateOf<List<Tracks.Group>>(emptyList()) }
    var selectedAudioIdx by remember { mutableIntStateOf(0) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var pixelAspectRatio by remember { mutableFloatStateOf(1f) }
    var lastHandledSeekSeq by remember { mutableLongStateOf(nowPlaying.videoSeekSeq) }

    val playFocus = remember { FocusRequester() }
    val rootFocus = remember { FocusRequester() }

    val parsedSubtitleTracks = remember(nowPlaying.videoSubtitlesJson) {
        parseTvVideoSubtitles(nowPlaying.videoSubtitlesJson)
    }
    val parsedAudioTracks = remember(nowPlaying.videoAudioTracksJson) {
        parseTvVideoAudioTracks(nowPlaying.videoAudioTracksJson)
    }
    val selectedSubtitleTrack = remember(parsedSubtitleTracks, ccLanguage) {
        if (isTvCcOff(ccLanguage) || parsedSubtitleTracks.isEmpty()) {
            null
        } else {
            val pref = ccLanguage.trim().lowercase()
            parsedSubtitleTracks.firstOrNull { t ->
                val lang = t.language.trim().lowercase()
                val name = t.name.trim().lowercase()
                lang == pref || name == pref ||
                    (lang.length >= 2 && pref.length >= 2 && lang.take(2) == pref.take(2))
            }
        }
    }


    val httpFactory = remember {
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setUserAgent("AMuseic/1.0 (Android TV)")
    }

    val exoPlayer = remember(context) {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.CONTENT_TYPE_MOVIE)
            .build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
    }

    fun bumpControls() {
        controlsVisible = true
        interactionTick++
    }

    fun seekRelative(deltaMs: Long) {
        val dur = durationMsState.longValue
        val maxDur = dur.coerceAtLeast(exoPlayer.currentPosition + deltaMs.coerceAtLeast(0L))
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, maxDur)
        positionMsState.longValue = target
        exoPlayer.seekTo(target)
        onSyncProgress(target, dur)
        bumpControls()
    }

    BackHandler {
        when {
            showCcDialog -> showCcDialog = false
            showAudioDialog -> showAudioDialog = false
            controlsVisible && isPlaying && playbackError == null -> controlsVisible = false
            else -> onClose()
        }
    }

    LaunchedEffect(videoUrl, retryCounter) {
        playbackError = null
        if (videoUrl.isEmpty()) {
            isBuffering = true
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            return@LaunchedEffect
        }
        isBuffering = true
        selectedAudioIdx = 0
        positionMsState.longValue = 0L
        durationMsState.longValue = nowPlaying.track.durationMs.coerceAtLeast(0L)
        val itemBuilder = MediaItem.Builder().setUri(videoUrl)
        val source = if (videoUrl.contains(".m3u8", ignoreCase = true)) {
            itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            HlsMediaSource.Factory(httpFactory)
                .setAllowChunklessPreparation(false)
                .createMediaSource(itemBuilder.build())
        } else {
            DefaultMediaSourceFactory(httpFactory).createMediaSource(itemBuilder.build())
        }
        exoPlayer.setMediaSource(source)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    LaunchedEffect(ccLanguage, parsedSubtitleTracks.isEmpty()) {
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (isTvCcOff(ccLanguage) || parsedSubtitleTracks.isNotEmpty()) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.setPreferredTextLanguage(ccLanguage)
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    LaunchedEffect(nowPlaying.videoSeekSeq) {
        if (nowPlaying.videoSeekSeq > 0L && nowPlaying.videoSeekSeq != lastHandledSeekSeq) {
            lastHandledSeekSeq = nowPlaying.videoSeekSeq
            if (videoUrl.isNotEmpty()) {
                val target = nowPlaying.videoSeekMs.coerceAtLeast(0L)
                positionMsState.longValue = target
                exoPlayer.seekTo(target)
            }
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (videoUrl.isNotEmpty()) onSyncPlaying(playing)
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING || (state == Player.STATE_IDLE && videoUrl.isEmpty())
                if (state == Player.STATE_READY) {
                    playbackError = null
                    val d = exoPlayer.duration
                    if (d > 0L && d != C.TIME_UNSET) durationMsState.longValue = d
                } else if (state == Player.STATE_ENDED) {
                    onVideoEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TV_VIDEO_TAG, "ExoPlayer error (${error.errorCodeName}): ${error.message}", error)
                isBuffering = false
                isPlaying = false
                playbackError = error.cause?.localizedMessage
                    ?: error.localizedMessage
                    ?: "Playback error (${error.errorCodeName})"
                controlsVisible = true
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    videoWidth = size.width
                    videoHeight = size.height
                    pixelAspectRatio = if (size.pixelWidthHeightRatio > 0f) size.pixelWidthHeightRatio else 1f
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val langs = buildSet {
                    for (group in tracks.groups) {
                        if (group.type == C.TRACK_TYPE_TEXT) {
                            for (i in 0 until group.length) {
                                val lang = group.getTrackFormat(i).language?.trim().orEmpty()
                                if (lang.isNotEmpty()) add(lang)
                            }
                        }
                    }
                }.sorted()
                availableTextLangs = langs
                audioTrackGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer, videoUrl) {
        if (videoUrl.isEmpty()) return@LaunchedEffect
        var tick = 0
        while (true) {
            delay(200L)
            if (playbackError == null) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: durationMsState.longValue
                positionMsState.longValue = pos
                if (dur != durationMsState.longValue) durationMsState.longValue = dur
                if (tick % 3 == 0) onSyncProgress(pos, dur)
                tick++
            }
        }
    }

    LaunchedEffect(controlsVisible, interactionTick, isPlaying, showCcDialog, showAudioDialog, playbackError) {
        if (controlsVisible && isPlaying && !showCcDialog && !showAudioDialog && playbackError == null) {
            delay(4500L)
            controlsVisible = false
        }
    }

    LaunchedEffect(controlsVisible, isPreparingSource, playbackError) {
        if (controlsVisible && !isPreparingSource && playbackError == null) {
            runCatching { playFocus.requestFocus() }
        } else if (!controlsVisible) {
            runCatching { rootFocus.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (keyEvent.nativeKeyEvent.keyCode) {
                    AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                    AndroidKeyEvent.KEYCODE_ENTER -> {
                        if (!controlsVisible) {
                            bumpControls()
                            true
                        } else {
                            interactionTick++
                            false
                        }
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (!controlsVisible) {
                            seekRelative(-10_000L)
                            true
                        } else {
                            interactionTick++
                            false
                        }
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (!controlsVisible) {
                            seekRelative(10_000L)
                            true
                        } else {
                            interactionTick++
                            false
                        }
                    }
                    AndroidKeyEvent.KEYCODE_DPAD_UP,
                    AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                        if (!controlsVisible) {
                            bumpControls()
                            true
                        } else {
                            interactionTick++
                            false
                        }
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        bumpControls()
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        seekRelative(15_000L)
                        true
                    }
                    AndroidKeyEvent.KEYCODE_MEDIA_REWIND -> {
                        seekRelative(-15_000L)
                        true
                    }
                    else -> false
                }
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        private var surface: Surface? = null
                        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                            surface?.release()
                            val s = Surface(st)
                            surface = s
                            exoPlayer.setVideoSurface(s)
                            updateTvFitTransform(this@apply, w, h, videoWidth, videoHeight, pixelAspectRatio)
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            updateTvFitTransform(this@apply, w, h, videoWidth, videoHeight, pixelAspectRatio)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            exoPlayer.clearVideoSurface()
                            surface?.release()
                            surface = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
                }
            },
            update = { tv ->
                if (tv.width > 0 && tv.height > 0 && videoWidth > 0 && videoHeight > 0) {
                    updateTvFitTransform(tv, tv.width, tv.height, videoWidth, videoHeight, pixelAspectRatio)
                }
            },
        )

        if (selectedSubtitleTrack != null) {
            TvMusicVideoSubtitleOverlay(
                cues = selectedSubtitleTrack.cues,
                positionMsProvider = { positionMsState.longValue },
                controlsVisible = controlsVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        if ((isPreparingSource || isBuffering) && playbackError == null) {
            ExpressiveLoadingIndicator(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(52.dp),
                color = Color.White,
            )
        }

        val errMsg = playbackError
        if (errMsg != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 420.dp)
                    .clip(TvShapes.Dialog)
                    .background(Color(0xEB14141A))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Unable to play video",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                )
                Text(
                    text = errMsg,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvPrimaryButton(
                        text = "Retry",
                        icon = AmuseicIcons.Refresh,
                        onClick = {
                            playbackError = null
                            if (videoUrl.isNotEmpty()) retryCounter++ else onRetry()
                        },
                    )
                    TvTonalButton(text = "Close", onClick = onClose)
                }
            }
        }

        AnimatedVisibility(
            visible = controlsVisible || isPreparingSource || playbackError != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.78f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.84f),
                            ),
                        ),
                    )
                    .padding(horizontal = TvMetrics.ScreenHorizontalPadding, vertical = 22.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    TvExpressiveIconButton(
                        icon = AmuseicIcons.Back,
                        contentDescription = "Close video",
                        onClick = onClose,
                        onDarkBackdrop = true,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = nowPlaying.track.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (nowPlaying.track.artist.isNotBlank()) {
                            Text(
                                text = nowPlaying.track.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    if (parsedAudioTracks.size > 1 || audioTrackGroups.size > 1) {
                        TvExpressiveIconButton(
                            icon = Icons.Rounded.Audiotrack,
                            contentDescription = "Audio track",
                            onClick = { showAudioDialog = true },
                            active = showAudioDialog,
                            onDarkBackdrop = true,
                        )
                    }

                    val ccActive = !isTvCcOff(ccLanguage) &&
                        (selectedSubtitleTrack != null || (parsedSubtitleTracks.isEmpty() && availableTextLangs.isNotEmpty()))
                    TvExpressiveIconButton(
                        icon = Icons.Rounded.ClosedCaption,
                        contentDescription = "Subtitles",
                        onClick = { showCcDialog = true },
                        active = ccActive,
                        onDarkBackdrop = true,
                    )
                }

                if (!isPreparingSource && playbackError == null) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvExpressiveIconButton(
                            icon = AmuseicIcons.Previous,
                            contentDescription = "Previous",
                            onClick = {
                                bumpControls()
                                onPrevious()
                            },
                            onDarkBackdrop = true,
                            size = 48.dp,
                            iconSize = 24.dp,
                        )
                        TvExpressiveIconButton(
                            icon = Icons.Rounded.Replay10,
                            contentDescription = "Rewind 10s",
                            onClick = { seekRelative(-10_000L) },
                            onDarkBackdrop = true,
                            size = 48.dp,
                            iconSize = 24.dp,
                        )
                        IconButton(
                            onClick = {
                                if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                bumpControls()
                            },
                            modifier = Modifier
                                .size(64.dp)
                                .focusRequester(playFocus),
                            shape = IconButtonDefaults.shape(
                                shape = if (isPlaying) RoundedCornerShape(18.dp) else CircleShape,
                                focusedShape = CircleShape,
                            ),
                            colors = IconButtonDefaults.colors(
                                containerColor = Color.White,
                                contentColor = Color(0xFF101117),
                                focusedContainerColor = Color.White,
                                focusedContentColor = Color(0xFF101117),
                            ),
                            scale = IconButtonDefaults.scale(focusedScale = 1.12f),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) AmuseicIcons.Pause else AmuseicIcons.Play,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(34.dp),
                            )
                        }
                        TvExpressiveIconButton(
                            icon = Icons.Rounded.Forward10,
                            contentDescription = "Forward 10s",
                            onClick = { seekRelative(10_000L) },
                            onDarkBackdrop = true,
                            size = 48.dp,
                            iconSize = 24.dp,
                        )
                        TvExpressiveIconButton(
                            icon = AmuseicIcons.Next,
                            contentDescription = "Next",
                            onClick = {
                                bumpControls()
                                onNext()
                            },
                            onDarkBackdrop = true,
                            size = 48.dp,
                            iconSize = 24.dp,
                        )
                    }

                    TvMusicVideoSeekBar(
                        positionMsProvider = { positionMsState.longValue },
                        durationMsProvider = { durationMsState.longValue },
                        isPlaying = isPlaying,
                        onSeekMs = { target ->
                            positionMsState.longValue = target
                            exoPlayer.seekTo(target)
                            onSyncProgress(target, durationMsState.longValue)
                            bumpControls()
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }

    if (showCcDialog) {
        val ccOptions = buildList {
            add("off" to "Off")
            if (parsedSubtitleTracks.isNotEmpty()) {
                parsedSubtitleTracks.forEach { t ->
                    add(t.language.ifBlank { t.name } to t.name)
                }
            } else {
                availableTextLangs.forEach { lang ->
                    add(lang to lang.uppercase())
                }
            }
        }
        TvDialogContainer(onDismiss = { showCcDialog = false }, width = 440.dp) {
            Text("Subtitles & Captions", style = MaterialTheme.typography.headlineSmall, color = LocalTvPalette.current.onSurface)
            LazyColumn(
                modifier = Modifier.heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(ccOptions, key = { it.first }) { (key, label) ->
                    val selected = (key == "off" && isTvCcOff(ccLanguage)) ||
                        (!isTvCcOff(ccLanguage) && key.equals(ccLanguage, ignoreCase = true))
                    ListItem(
                        selected = selected,
                        onClick = {
                            onSelectCcLanguage(key)
                            showCcDialog = false
                            bumpControls()
                        },
                        headlineContent = { Text(label, style = MaterialTheme.typography.titleMedium) },
                        trailingContent = if (selected) {
                            { Icon(AmuseicIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                        shape = ListItemDefaults.shape(TvShapes.ListItem),
                        colors = tvListItemColors(selectedHighlight = true),
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TvOutlinedActionButton(text = "Close", onClick = { showCcDialog = false })
            }
        }
    }

    if (showAudioDialog) {
        val count = maxOf(parsedAudioTracks.size, audioTrackGroups.size)
        val audioOptions = (0 until count).map { idx ->
            val meta = parsedAudioTracks.getOrNull(idx)
            val label = meta?.name?.ifBlank { null }
                ?: audioTrackGroups.getOrNull(idx)?.let { g ->
                    if (g.length > 0) g.getTrackFormat(0).label ?: g.getTrackFormat(0).language?.uppercase()
                    else null
                }
                ?: "Audio ${idx + 1}"
            idx to label
        }
        TvDialogContainer(onDismiss = { showAudioDialog = false }, width = 440.dp) {
            Text("Audio Track", style = MaterialTheme.typography.headlineSmall, color = LocalTvPalette.current.onSurface)
            LazyColumn(
                modifier = Modifier.heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(audioOptions, key = { it.first }) { (idx, label) ->
                    val selected = selectedAudioIdx == idx
                    ListItem(
                        selected = selected,
                        onClick = {
                            selectedAudioIdx = idx
                            val group = audioTrackGroups.getOrNull(idx)
                            if (group != null) {
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                                    .build()
                            }
                            showAudioDialog = false
                            bumpControls()
                        },
                        headlineContent = { Text(label, style = MaterialTheme.typography.titleMedium) },
                        trailingContent = if (selected) {
                            { Icon(AmuseicIcons.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                        } else {
                            null
                        },
                        shape = ListItemDefaults.shape(TvShapes.ListItem),
                        colors = tvListItemColors(selectedHighlight = true),
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TvOutlinedActionButton(text = "Close", onClick = { showAudioDialog = false })
            }
        }
    }
}

private fun updateTvFitTransform(
    view: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    videoWidth: Int,
    videoHeight: Int,
    pixelAspectRatio: Float = 1f,
) {
    if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) return
    val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
    val videoAspect = (videoWidth.toFloat() * pixelAspectRatio) / videoHeight.toFloat()
    val scaleX: Float
    val scaleY: Float
    if (videoAspect > viewAspect) {
        scaleX = 1f
        scaleY = viewAspect / videoAspect
    } else {
        scaleX = videoAspect / viewAspect
        scaleY = 1f
    }
    val matrix = Matrix()
    matrix.setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    view.setTransform(matrix)
}

@Composable
private fun TvMusicVideoSubtitleOverlay(
    cues: List<TvVideoSubtitleCue>,
    positionMsProvider: () -> Long,
    controlsVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val activeCueText = findActiveTvSubtitleCue(cues, positionMsProvider())
    if (activeCueText.isEmpty()) return
    Box(
        modifier = modifier
            .padding(
                start = 48.dp,
                end = 48.dp,
                bottom = if (controlsVisible) 116.dp else 38.dp,
            )
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black.copy(alpha = 0.80f))
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) {
        Text(
            text = activeCueText,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun TvMusicVideoSeekBar(
    positionMsProvider: () -> Long,
    durationMsProvider: () -> Long,
    isPlaying: Boolean,
    onSeekMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    TvExpressiveWavySeekBar(
        positionMs = positionMsProvider(),
        durationMs = durationMsProvider(),
        isPlaying = isPlaying,
        onSeekMs = onSeekMs,
        modifier = modifier,
    )
}

private fun findActiveTvSubtitleCue(cues: List<TvVideoSubtitleCue>, posMs: Long): String {
    if (cues.isEmpty()) return ""
    var lo = 0
    var hi = cues.lastIndex
    var candidate = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (cues[mid].startMs <= posMs) {
            candidate = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    if (candidate < 0) return ""
    var idx = candidate
    while (idx >= 0 && candidate - idx <= 6) {
        val cue = cues[idx]
        if (posMs in cue.startMs..cue.endMs) return cue.text
        if (cue.endMs < posMs - 10_000L) break
        idx--
    }
    return ""
}
