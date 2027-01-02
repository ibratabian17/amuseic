package com.amuseic.app.ui.player

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.amuseic.app.bridge.NowPlayingUi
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

private const val TAG = "MusicVideoPlayer"

private data class VideoSubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String,
)

private data class VideoSubtitleTrackUi(
    val language: String,
    val name: String,
    val cues: List<VideoSubtitleCue>,
)

private data class VideoAudioTrackUi(
    val index: Int,
    val name: String,
    val language: String,
    val channels: String,
    val isDefault: Boolean,
)

private val videoJson = Json { ignoreUnknownKeys = true; isLenient = true }

private fun parseVideoSubtitles(raw: String): List<VideoSubtitleTrackUi> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = videoJson.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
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
                if (text.isBlank()) null else VideoSubtitleCue(start, end, text)
            }
            VideoSubtitleTrackUi(language = lang, name = name, cues = cues)
        }
    }.getOrDefault(emptyList())
}

private fun parseVideoAudioTracks(raw: String): List<VideoAudioTrackUi> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        val arr = videoJson.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
        arr.mapIndexedNotNull { idx, el ->
            val obj = el as? JsonObject ?: return@mapIndexedNotNull null
            val index = obj["index"]?.jsonPrimitive?.intOrNull ?: idx
            val name = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                .ifBlank { "Audio ${idx + 1}" }
            val language = obj["language"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val channels = obj["channels"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val isDefault = obj["is_default"]?.jsonPrimitive?.booleanOrNull ?: (idx == 0)
            VideoAudioTrackUi(
                index = index,
                name = name,
                language = language,
                channels = channels,
                isDefault = isDefault,
            )
        }
    }.getOrDefault(emptyList())
}

private fun isCcOff(lang: String): Boolean =
    lang.isBlank() || lang.equals("off", ignoreCase = true)

@OptIn(UnstableApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MusicVideoPlayerOverlay(
    nowPlaying: NowPlayingUi,
    ccLanguage: String,
    onSelectCcLanguage: (String) -> Unit,
    onSyncProgress: (Long, Long) -> Unit,
    onSyncPlaying: (Boolean) -> Unit,
    onVideoEnded: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit = {},
    onClose: () -> Unit,
) {
    val videoUrl = nowPlaying.videoUrl.trim()
    val isPreparingSource = videoUrl.isEmpty()

    BackHandler(onBack = onClose)

    val context = LocalContext.current
    var controlsVisible by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }
    val positionMsState = remember { mutableLongStateOf(0L) }
    val durationMsState = remember { mutableLongStateOf(nowPlaying.track.durationMs.coerceAtLeast(0L)) }
    var isSeeking by remember { mutableStateOf(false) }
    var sliderMs by remember { mutableLongStateOf(0L) }
    var showCcMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }
    var availableTextLangs by remember { mutableStateOf<List<String>>(emptyList()) }
    var audioTrackGroups by remember { mutableStateOf<List<Tracks.Group>>(emptyList()) }
    var selectedAudioIdx by remember { mutableIntStateOf(0) }
    var videoWidth by remember { mutableIntStateOf(0) }
    var videoHeight by remember { mutableIntStateOf(0) }
    var pixelAspectRatio by remember { mutableFloatStateOf(1f) }
    var lastHandledSeekSeq by remember { mutableLongStateOf(nowPlaying.videoSeekSeq) }

    val parsedSubtitleTracks = remember(nowPlaying.videoSubtitlesJson) {
        parseVideoSubtitles(nowPlaying.videoSubtitlesJson)
    }
    val parsedAudioTracks = remember(nowPlaying.videoAudioTracksJson) {
        parseVideoAudioTracks(nowPlaying.videoAudioTracksJson)
    }

    val selectedSubtitleTrack = remember(parsedSubtitleTracks, ccLanguage) {
        if (isCcOff(ccLanguage) || parsedSubtitleTracks.isEmpty()) {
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
            .setUserAgent("AMuseic/1.0 (Android)")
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
            // Disable chunkless preparation so ExoPlayer probes fMP4 init.mp4 + segments directly.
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
        if (isCcOff(ccLanguage) || parsedSubtitleTracks.isNotEmpty()) {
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
                if (videoUrl.isNotEmpty()) {
                    onSyncPlaying(playing)
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                isBuffering = state == Player.STATE_BUFFERING || (state == Player.STATE_IDLE && videoUrl.isEmpty())
                if (state == Player.STATE_READY) {
                    playbackError = null
                    val d = exoPlayer.duration
                    if (d > 0L && d != C.TIME_UNSET) {
                        durationMsState.longValue = d
                    }
                } else if (state == Player.STATE_ENDED) {
                    onVideoEnded()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "ExoPlayer error (${error.errorCodeName}): ${error.message}", error)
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
            if (!isSeeking && playbackError == null) {
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val dur = exoPlayer.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: durationMsState.longValue
                positionMsState.longValue = pos
                if (dur != durationMsState.longValue) {
                    durationMsState.longValue = dur
                }
                if (tick % 3 == 0) {
                    onSyncProgress(pos, dur)
                }
                tick++
            }
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, showCcMenu, showAudioMenu, playbackError) {
        if (controlsVisible && isPlaying && !showCcMenu && !showAudioMenu && playbackError == null) {
            delay(4000L)
            controlsVisible = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { controlsVisible = !controlsVisible },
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
                            updateFitTransform(this@apply, w, h, videoWidth, videoHeight, pixelAspectRatio)
                        }

                        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                            updateFitTransform(this@apply, w, h, videoWidth, videoHeight, pixelAspectRatio)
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
                    updateFitTransform(tv, tv.width, tv.height, videoWidth, videoHeight, pixelAspectRatio)
                }
            },
        )

        if (selectedSubtitleTrack != null) {
            MusicVideoSubtitleOverlay(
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
                    .size(44.dp),
                color = Color.White,
            )
        }

        val errMsg = playbackError
        if (errMsg != null) {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xE6141418))
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Unable to play video",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = Color.White,
                )
                Text(
                    text = errMsg,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = {
                            playbackError = null
                            if (videoUrl.isNotEmpty()) {
                                retryCounter++
                            } else {
                                onRetry()
                            }
                        },
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White,
                            contentColor = Color.Black,
                        ),
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Retry")
                    }
                    Button(
                        onClick = onClose,
                        shapes = ButtonDefaults.shapes(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Close")
                    }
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
                                Color.Black.copy(alpha = 0.72f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.80f),
                            ),
                        ),
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f)),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close video", tint = Color.White)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp),
                    ) {
                        Text(
                            text = nowPlaying.track.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = nowPlaying.track.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (parsedAudioTracks.size > 1 || audioTrackGroups.size > 1) {
                        Box {
                            IconButton(
                                onClick = {
                                    showCcMenu = false
                                    showAudioMenu = true
                                },
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        if (showAudioMenu) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                        else Color.White.copy(alpha = 0.14f),
                                    ),
                            ) {
                                Icon(Icons.Rounded.Audiotrack, contentDescription = "Audio track", tint = Color.White)
                            }
                            DropdownMenu(
                                expanded = showAudioMenu,
                                onDismissRequest = { showAudioMenu = false },
                            ) {
                                val count = maxOf(parsedAudioTracks.size, audioTrackGroups.size)
                                for (idx in 0 until count) {
                                    val meta = parsedAudioTracks.getOrNull(idx)
                                    val label = meta?.name?.ifBlank { null }
                                        ?: audioTrackGroups.getOrNull(idx)?.let { g ->
                                            if (g.length > 0) {
                                                g.getTrackFormat(0).label
                                                    ?: g.getTrackFormat(0).language?.uppercase()
                                            } else null
                                        }
                                        ?: "Audio ${idx + 1}"
                                    val active = selectedAudioIdx == idx
                                    DropdownMenuItem(
                                        text = { Text(if (active) "$label (Active)" else label) },
                                        onClick = {
                                            showAudioMenu = false
                                            selectedAudioIdx = idx
                                            val group = audioTrackGroups.getOrNull(idx)
                                            if (group != null) {
                                                val params = exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setOverrideForType(
                                                        TrackSelectionOverride(group.mediaTrackGroup, 0),
                                                    )
                                                    .build()
                                                exoPlayer.trackSelectionParameters = params
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.size(8.dp))
                    }

                    val ccActive = !isCcOff(ccLanguage) &&
                        (selectedSubtitleTrack != null || (parsedSubtitleTracks.isEmpty() && availableTextLangs.isNotEmpty()))
                    Box {
                        IconButton(
                            onClick = {
                                showAudioMenu = false
                                showCcMenu = true
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (ccActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    else Color.White.copy(alpha = 0.14f),
                                ),
                        ) {
                            Icon(Icons.Rounded.ClosedCaption, contentDescription = "Subtitles", tint = Color.White)
                        }
                        DropdownMenu(
                            expanded = showCcMenu,
                            onDismissRequest = { showCcMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (isCcOff(ccLanguage)) "Off (Active)" else "Off") },
                                onClick = {
                                    showCcMenu = false
                                    onSelectCcLanguage("off")
                                },
                            )
                            if (parsedSubtitleTracks.isNotEmpty()) {
                                parsedSubtitleTracks.forEach { track ->
                                    val key = track.language.ifBlank { track.name }
                                    val isSelected = selectedSubtitleTrack == track
                                    DropdownMenuItem(
                                        text = {
                                            Text(if (isSelected) "${track.name} (Active)" else track.name)
                                        },
                                        onClick = {
                                            showCcMenu = false
                                            onSelectCcLanguage(key)
                                        },
                                    )
                                }
                            } else if (availableTextLangs.isNotEmpty()) {
                                availableTextLangs.forEach { lang ->
                                    val isSelected = !isCcOff(ccLanguage) && ccLanguage.equals(lang, ignoreCase = true)
                                    DropdownMenuItem(
                                        text = {
                                            Text(if (isSelected) "${lang.uppercase()} (Active)" else lang.uppercase())
                                        },
                                        onClick = {
                                            showCcMenu = false
                                            onSelectCcLanguage(lang)
                                        },
                                    )
                                }
                            } else {
                                DropdownMenuItem(
                                    text = { Text("No subtitles available") },
                                    enabled = false,
                                    onClick = {},
                                )
                            }
                        }
                    }
                }

                if (!isPreparingSource && playbackError == null) {
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = onPrevious,
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f)),
                        ) {
                            Icon(
                                Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                positionMsState.longValue = target
                                exoPlayer.seekTo(target)
                                onSyncProgress(target, durationMsState.longValue)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f)),
                        ) {
                            Icon(
                                Icons.Rounded.Replay10,
                                contentDescription = "Rewind 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    exoPlayer.play()
                                }
                            },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.92f)),
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.Black,
                                modifier = Modifier.size(36.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                val dur = durationMsState.longValue
                                val maxDur = dur.coerceAtLeast(exoPlayer.currentPosition + 10_000L)
                                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                positionMsState.longValue = target
                                exoPlayer.seekTo(target)
                                onSyncProgress(target, dur)
                            },
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f)),
                        ) {
                            Icon(
                                Icons.Rounded.Forward10,
                                contentDescription = "Forward 10 seconds",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        IconButton(
                            onClick = onNext,
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.45f)),
                        ) {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }

                    MusicVideoSeekBar(
                        positionMsProvider = { positionMsState.longValue },
                        durationMsProvider = { durationMsState.longValue },
                        isSeeking = isSeeking,
                        sliderMs = sliderMs,
                        onSeekChange = { nextMs ->
                            isSeeking = true
                            sliderMs = nextMs
                        },
                        onSeekFinished = {
                            isSeeking = false
                            positionMsState.longValue = sliderMs
                            exoPlayer.seekTo(sliderMs)
                            onSyncProgress(sliderMs, durationMsState.longValue)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            }
        }
    }
}

private fun updateFitTransform(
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
private fun MusicVideoSubtitleOverlay(
    cues: List<VideoSubtitleCue>,
    positionMsProvider: () -> Long,
    controlsVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    val activeCueText = findActiveSubtitleCue(cues, positionMsProvider())
    if (activeCueText.isEmpty()) return
    Box(
        modifier = modifier
            .navigationBarsPadding()
            .padding(
                start = 24.dp,
                end = 24.dp,
                bottom = if (controlsVisible) 118.dp else 32.dp,
            )
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.78f))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            text = activeCueText,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun MusicVideoSeekBar(
    positionMsProvider: () -> Long,
    durationMsProvider: () -> Long,
    isSeeking: Boolean,
    sliderMs: Long,
    onSeekChange: (Long) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val durationMs = durationMsProvider()
    val effectiveDur = durationMs.coerceAtLeast(1L)
    val displayPos = if (isSeeking) sliderMs else positionMsProvider()
    Column(modifier = modifier) {
        Slider(
            value = (displayPos.toFloat() / effectiveDur.toFloat()).coerceIn(0f, 1f),
            onValueChange = { frac -> onSeekChange((frac * effectiveDur).toLong()) },
            onValueChangeFinished = onSeekFinished,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.30f),
            ),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatVideoTime(displayPos),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
            )
            Text(
                text = if (durationMs > 0L) "-${formatVideoTime((durationMs - displayPos).coerceAtLeast(0L))}" else "0:00",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
            )
        }
    }
}

private fun findActiveSubtitleCue(cues: List<VideoSubtitleCue>, posMs: Long): String {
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

private fun formatVideoTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        "%d:%02d:%02d".format(hrs, mins, secs)
    } else {
        "%d:%02d".format(mins, secs)
    }
}
