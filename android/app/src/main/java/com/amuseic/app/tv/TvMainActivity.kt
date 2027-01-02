package com.amuseic.app.tv

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amuseic.app.bridge.AmuseicEngineNative
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.crash.CrashReporter
import com.amuseic.app.ui.AmuseicApp
import com.amuseic.app.ui.theme.rememberArtworkSeedColor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

class TvMainActivity : ComponentActivity() {
    private val viewModel: AmuseicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (CrashReporter.checkAndLaunchPendingNativeCrash(this, isTv = true)) {
            finish()
            return
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )
        hideSystemBars()

        AmuseicEngineNative.init(
            context = applicationContext,
            dataDir = filesDir.absolutePath,
            cacheDir = cacheDir.absolutePath,
            preferredLang = Locale.getDefault().toLanguageTag(),
        )

        handleIntent(intent)

        setContent {
            val themeSettings by remember(viewModel) {
                viewModel.uiState
                    .map { it.settings }
                    .distinctUntilChanged { a, b ->
                        a.accentPreset == b.accentPreset &&
                            a.colorMode == b.colorMode &&
                            a.dynamicColor == b.dynamicColor &&
                            a.artworkDynamicColor == b.artworkDynamicColor &&
                            a.increasedContrast == b.increasedContrast &&
                            a.reducedMotion == b.reducedMotion
                    }
            }.collectAsStateWithLifecycle(initialValue = viewModel.uiState.value.settings)
            val nowPlayingArt by remember(viewModel) {
                viewModel.uiState
                    .map { it.nowPlaying?.track?.let { t -> t.artworkUrl to t.bgColor } }
                    .distinctUntilChanged()
            }.collectAsStateWithLifecycle(
                initialValue = viewModel.uiState.value.nowPlaying?.track?.let { it.artworkUrl to it.bgColor },
            )
            val artworkSeedColor = rememberArtworkSeedColor(
                artworkUrl = nowPlayingArt?.first,
                fallbackBgHex = nowPlayingArt?.second,
                enabled = themeSettings.artworkDynamicColor,
            )
            TvAmuseicTheme(
                accentPreset = themeSettings.accentPreset,
                colorMode = themeSettings.colorMode,
                dynamicColor = themeSettings.dynamicColor,
                increasedContrast = themeSettings.increasedContrast,
                reducedMotion = themeSettings.reducedMotion,
                artworkSeedColor = artworkSeedColor,
            ) {
                AmuseicApp(viewModel = viewModel)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val np = viewModel.uiState.value.nowPlaying
            val isVideoActive = np != null &&
                (np.videoUrl.isNotBlank() || (np.isVideo && np.isLoading))
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (!isVideoActive) {
                        viewModel.togglePlay()
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    if (!isVideoActive) {
                        if (np?.isPlaying == false) {
                            viewModel.togglePlay()
                        }
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (!isVideoActive) {
                        if (np?.isPlaying == true) {
                            viewModel.togglePlay()
                        }
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    viewModel.nextTrack()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    viewModel.previousTrack()
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    if (!isVideoActive && np != null && np.track.durationMs > 0L) {
                        val nextPos = (viewModel.positionMs.value + 15_000L).coerceAtMost(np.track.durationMs)
                        viewModel.seekMs(nextPos)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    if (!isVideoActive && np != null) {
                        val nextPos = (viewModel.positionMs.value - 15_000L).coerceAtLeast(0L)
                        viewModel.seekMs(nextPos)
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onPause() {
        super.onPause()
        viewModel.savePlaybackState()
    }

    override fun onStop() {
        super.onStop()
        viewModel.savePlaybackState()
    }

    override fun onDestroy() {
        super.onDestroy()
        viewModel.savePlaybackState()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            val url = intent.data?.toString()
            if (!url.isNullOrBlank()) {
                viewModel.handleDeepLink(url)
            }
        }
    }
}
