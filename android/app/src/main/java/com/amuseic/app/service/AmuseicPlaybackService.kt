package com.amuseic.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import coil.ImageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.amuseic.app.MainActivity
import com.amuseic.app.R
import com.amuseic.app.bridge.AmuseicEngineNative
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AmuseicPlaybackService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var mediaSession: MediaSession
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus: Boolean = false
    private var pausedByTransientFocusLoss: Boolean = false
    private var isDucked: Boolean = false
    private var noisyReceiverRegistered: Boolean = false

    private var artworkJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var lastArtworkUrl: String = ""
    private var lastArtworkBitmap: Bitmap? = null
    private var inForeground: Boolean = false

    private var currentTitle: String = ""
    private var currentArtist: String = ""
    private var currentAlbum: String = ""
    private var currentIsPlaying: Boolean = false
    private var currentPositionMs: Long = 0L
    private var currentDurationMs: Long = 0L

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && currentIsPlaying) {
                pausedByTransientFocusLoss = false
                AmuseicEngineNative.dispatchCommand("""{"type":"pause"}""")
                AmuseicEngineNative.dispatchCommand("""{"type":"savePlaybackState"}""")
            }
        }
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                pausedByTransientFocusLoss = false
                if (isDucked) {
                    isDucked = false
                    AmuseicEngineNative.dispatchCommand("""{"type":"setVolume","volume":1.0}""")
                }
                if (currentIsPlaying) {
                    AmuseicEngineNative.dispatchCommand("""{"type":"pause"}""")
                    AmuseicEngineNative.dispatchCommand("""{"type":"savePlaybackState"}""")
                }
                abandonAudioFocus()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                if (currentIsPlaying) {
                    pausedByTransientFocusLoss = true
                    AmuseicEngineNative.dispatchCommand("""{"type":"pause"}""")
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (currentIsPlaying) {
                    isDucked = true
                    AmuseicEngineNative.dispatchCommand("""{"type":"setVolume","volume":0.2}""")
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                if (isDucked) {
                    isDucked = false
                    AmuseicEngineNative.dispatchCommand("""{"type":"setVolume","volume":1.0}""")
                }
                if (pausedByTransientFocusLoss) {
                    pausedByTransientFocusLoss = false
                    AmuseicEngineNative.dispatchCommand("""{"type":"play"}""")
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NotificationManager::class.java)
        audioManager = getSystemService(AudioManager::class.java)
        ensureChannel()

        mediaSession = MediaSession(this, "AMuseic").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    if (requestAudioFocus()) {
                        pausedByTransientFocusLoss = false
                        AmuseicEngineNative.dispatchCommand("""{"type":"play"}""")
                    }
                }

                override fun onPause() {
                    pausedByTransientFocusLoss = false
                    AmuseicEngineNative.dispatchCommand("""{"type":"pause"}""")
                    AmuseicEngineNative.dispatchCommand("""{"type":"savePlaybackState"}""")
                }

                override fun onSkipToNext() {
                    AmuseicEngineNative.dispatchCommand("""{"type":"nextTrack"}""")
                }

                override fun onSkipToPrevious() {
                    AmuseicEngineNative.dispatchCommand("""{"type":"previousTrack"}""")
                }

                override fun onSeekTo(pos: Long) {
                    AmuseicEngineNative.dispatchCommand("""{"type":"seekMs","position_ms":${pos.coerceAtLeast(0L)}}""")
                }

                override fun onStop() {
                    pausedByTransientFocusLoss = false
                    AmuseicEngineNative.dispatchCommand("""{"type":"pause"}""")
                    AmuseicEngineNative.dispatchCommand("""{"type":"savePlaybackState"}""")
                    stopForegroundAndClear()
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                if (!currentIsPlaying) {
                    if (requestAudioFocus()) {
                        pausedByTransientFocusLoss = false
                        AmuseicEngineNative.dispatchCommand("""{"type":"play"}""")
                    }
                } else {
                    pausedByTransientFocusLoss = false
                    AmuseicEngineNative.dispatchCommand("""{"type":"pause"}""")
                }
            }
            ACTION_NEXT -> AmuseicEngineNative.dispatchCommand("""{"type":"nextTrack"}""")
            ACTION_PREVIOUS -> AmuseicEngineNative.dispatchCommand("""{"type":"previousTrack"}""")
            ACTION_SET_SLEEP_TIMER -> {
                val mins = intent.getIntExtra(EXTRA_SLEEP_MINUTES, -1)
                configureSleepTimer(if (mins > 0) mins else null)
            }
            ACTION_STOP -> {
                pausedByTransientFocusLoss = false
                AmuseicEngineNative.dispatchCommand("""{"type":"pause"}""")
                AmuseicEngineNative.dispatchCommand("""{"type":"savePlaybackState"}""")
                stopForegroundAndClear()
                return START_NOT_STICKY
            }
            ACTION_UPDATE -> {
                currentTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
                currentArtist = intent.getStringExtra(EXTRA_ARTIST).orEmpty()
                currentAlbum = intent.getStringExtra(EXTRA_ALBUM).orEmpty()
                val artworkUrl = intent.getStringExtra(EXTRA_ARTWORK_URL).orEmpty()
                val wasPlaying = currentIsPlaying
                currentIsPlaying = intent.getBooleanExtra(EXTRA_IS_PLAYING, false)
                currentPositionMs = intent.getLongExtra(EXTRA_POSITION_MS, 0L)
                currentDurationMs = intent.getLongExtra(EXTRA_DURATION_MS, 0L)

                if (currentTitle.isBlank()) {
                    stopForegroundAndClear()
                    return START_NOT_STICKY
                }

                if (currentIsPlaying && !wasPlaying) {
                    requestAudioFocus()
                    registerNoisyReceiver()
                } else if (!currentIsPlaying && wasPlaying) {
                    unregisterNoisyReceiver()
                    if (!pausedByTransientFocusLoss) {
                        abandonAudioFocus()
                    }
                }

                updateSession()
                val notification = buildNotification()
                if (currentIsPlaying || !inForeground) {
                    startMediaForeground(notification)
                    inForeground = true
                } else {
                    notificationManager.notify(NOTIFICATION_ID, notification)
                }

                if (artworkUrl != lastArtworkUrl) {
                    lastArtworkUrl = artworkUrl
                    artworkJob?.cancel()
                    if (artworkUrl.isBlank()) {
                        lastArtworkBitmap = null
                        updateSession()
                        notificationManager.notify(NOTIFICATION_ID, buildNotification())
                    } else {
                        artworkJob = serviceScope.launch(Dispatchers.IO) {
                            val bmp = loadArtworkBitmap(artworkUrl)
                            if (artworkUrl == lastArtworkUrl) {
                                lastArtworkBitmap = bmp
                                updateSession()
                                notificationManager.notify(NOTIFICATION_ID, buildNotification())
                            }
                        }
                    }
                }
            }
        }
        return if (currentIsPlaying) START_STICKY else START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        AmuseicEngineNative.dispatchCommand("""{"type":"savePlaybackState"}""")
        if (!currentIsPlaying) {
            stopForegroundAndClear()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        sleepTimerJob?.cancel()
        _sleepTimerMinutes.value = null
        artworkJob?.cancel()
        unregisterNoisyReceiver()
        abandonAudioFocus()
        AmuseicEngineNative.dispatchCommand("""{"type":"savePlaybackState"}""")
        serviceScope.cancel()
        mediaSession.isActive = false
        mediaSession.release()
        super.onDestroy()
    }

    private fun startMediaForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAcceptsDelayedFocusGain(false)
            .setWillPauseWhenDucked(false)
            .setOnAudioFocusChangeListener(audioFocusChangeListener)
            .build()
            .also { audioFocusRequest = it }
        val result = audioManager.requestAudioFocus(req)
        hasAudioFocus = (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        hasAudioFocus = false
    }

    private fun registerNoisyReceiver() {
        if (noisyReceiverRegistered) return
        val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(becomingNoisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(becomingNoisyReceiver, filter)
            }
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyReceiverRegistered) return
        runCatching { unregisterReceiver(becomingNoisyReceiver) }
        noisyReceiverRegistered = false
    }

    private fun configureSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepTimerMinutes.value = minutes
        if (minutes != null && minutes > 0) {
            sleepTimerJob = serviceScope.launch {
                delay(minutes * 60_000L)
                _sleepTimerMinutes.value = null
                pausedByTransientFocusLoss = false
                AmuseicEngineNative.dispatchCommand("""{"type":"pause"}""")
                AmuseicEngineNative.dispatchCommand("""{"type":"savePlaybackState"}""")
            }
        }
    }

    private fun stopForegroundAndClear() {
        unregisterNoisyReceiver()
        abandonAudioFocus()
        if (inForeground) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            inForeground = false
        }
        notificationManager.cancel(NOTIFICATION_ID)
        stopSelf()
    }

    private fun ensureChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Playback",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Media playback controls"
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun updateSession() {
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP

        val stateCode = if (currentIsPlaying) {
            PlaybackState.STATE_PLAYING
        } else {
            PlaybackState.STATE_PAUSED
        }
        mediaSession.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(stateCode, currentPositionMs, if (currentIsPlaying) 1f else 0f)
                .build(),
        )

        val meta = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, currentArtist)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, currentAlbum)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, currentDurationMs)
        lastArtworkBitmap?.let { bmp ->
            meta.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp)
        }
        mediaSession.setMetadata(meta.build())
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val prevAction = Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_player_previous),
            "Previous",
            servicePendingIntent(ACTION_PREVIOUS, 1),
        ).build()
        val playPauseAction = Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(
                this,
                if (currentIsPlaying) R.drawable.ic_player_pause else R.drawable.ic_player_play,
            ),
            if (currentIsPlaying) "Pause" else "Play",
            servicePendingIntent(ACTION_PLAY_PAUSE, 2),
        ).build()
        val nextAction = Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_player_next),
            "Next",
            servicePendingIntent(ACTION_NEXT, 3),
        ).build()

        val style = Notification.MediaStyle()
            .setMediaSession(mediaSession.sessionToken)
            .setShowActionsInCompactView(0, 1, 2)

        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_brand_music_note)
            .setContentTitle(currentTitle)
            .setContentText(currentArtist)
            .setSubText(currentAlbum)
            .setContentIntent(openIntent)
            .setLargeIcon(lastArtworkBitmap)
            .setOngoing(currentIsPlaying)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(prevAction)
            .addAction(playPauseAction)
            .addAction(nextAction)
            .setStyle(style)
            .build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, AmuseicPlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private suspend fun loadArtworkBitmap(url: String): Bitmap? = runCatching {
        val loader = ImageLoader(this)
        val request = ImageRequest.Builder(this)
            .data(url)
            .size(256)
            .allowHardware(false)
            .build()
        val result = loader.execute(request) as? SuccessResult ?: return null
        (result.drawable as? BitmapDrawable)?.bitmap
    }.getOrNull()

    companion object {
        private const val CHANNEL_ID = "amuseic_playback"
        private const val NOTIFICATION_ID = 1001

        private const val ACTION_UPDATE = "com.amuseic.app.action.UPDATE"
        private const val ACTION_PLAY_PAUSE = "com.amuseic.app.action.PLAY_PAUSE"
        private const val ACTION_NEXT = "com.amuseic.app.action.NEXT"
        private const val ACTION_PREVIOUS = "com.amuseic.app.action.PREVIOUS"
        private const val ACTION_STOP = "com.amuseic.app.action.STOP"
        private const val ACTION_SET_SLEEP_TIMER = "com.amuseic.app.action.SET_SLEEP_TIMER"

        private const val EXTRA_TITLE = "title"
        private const val EXTRA_ARTIST = "artist"
        private const val EXTRA_ALBUM = "album"
        private const val EXTRA_ARTWORK_URL = "artwork_url"
        private const val EXTRA_IS_PLAYING = "is_playing"
        private const val EXTRA_POSITION_MS = "position_ms"
        private const val EXTRA_DURATION_MS = "duration_ms"
        private const val EXTRA_SLEEP_MINUTES = "sleep_minutes"

        private val _sleepTimerMinutes = MutableStateFlow<Int?>(null)
        val sleepTimerMinutes: StateFlow<Int?> = _sleepTimerMinutes.asStateFlow()

        fun setSleepTimer(context: Context, minutes: Int?) {
            _sleepTimerMinutes.value = minutes
            val intent = Intent(context, AmuseicPlaybackService::class.java).apply {
                action = ACTION_SET_SLEEP_TIMER
                putExtra(EXTRA_SLEEP_MINUTES, minutes ?: -1)
            }
            runCatching { context.startService(intent) }
        }

        fun sync(
            context: Context,
            title: String,
            artist: String,
            album: String,
            artworkUrl: String,
            isPlaying: Boolean,
            positionMs: Long,
            durationMs: Long,
        ) {
            if (title.isBlank()) return
            val intent = Intent(context, AmuseicPlaybackService::class.java).apply {
                action = ACTION_UPDATE
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_ARTIST, artist)
                putExtra(EXTRA_ALBUM, album)
                putExtra(EXTRA_ARTWORK_URL, artworkUrl)
                putExtra(EXTRA_IS_PLAYING, isPlaying)
                putExtra(EXTRA_POSITION_MS, positionMs)
                putExtra(EXTRA_DURATION_MS, durationMs)
            }
            runCatching {
                if (isPlaying) {
                    ContextCompat.startForegroundService(context, intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }
}
