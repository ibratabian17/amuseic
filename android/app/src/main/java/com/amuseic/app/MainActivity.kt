package com.amuseic.app

import android.Manifest
import android.app.LocaleManager
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amuseic.app.bridge.AmuseicEngineNative
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.crash.CrashReporter
import com.amuseic.app.ui.AmuseicApp
import com.amuseic.app.ui.theme.AmuseicTheme
import com.amuseic.app.ui.theme.rememberArtworkSeedColor
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: AmuseicViewModel by viewModels()

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (CrashReporter.checkAndLaunchPendingNativeCrash(this, isTv = CrashReporter.isTelevision(this))) {
            finish()
            return
        }

        if (intent?.getStringExtra("amuseic_ui_mode")?.equals("tv", ignoreCase = true) == true) {
            startActivity(Intent(this, com.amuseic.app.tv.TvMainActivity::class.java).apply {
                data = intent.data
            })
            finish()
            return
        }

        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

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
                        a.appLanguage == b.appLanguage &&
                            a.colorMode == b.colorMode &&
                            a.accentPreset == b.accentPreset &&
                            a.increasedContrast == b.increasedContrast &&
                            a.dynamicColor == b.dynamicColor &&
                            a.artworkDynamicColor == b.artworkDynamicColor &&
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
            val appLanguage = themeSettings.appLanguage.trim()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                LaunchedEffect(appLanguage) {
                    val localeManager = getSystemService(LocaleManager::class.java)
                    val desired = if (appLanguage.isEmpty() || appLanguage.equals("auto", ignoreCase = true)) {
                        LocaleList.getEmptyLocaleList()
                    } else {
                        LocaleList.forLanguageTags(appLanguage)
                    }
                    if (localeManager != null && localeManager.applicationLocales != desired) {
                        localeManager.applicationLocales = desired
                    }
                }
            }
            val baseConfig = LocalConfiguration.current
            val localizedConfig = remember(appLanguage, baseConfig) {
                if (appLanguage.isEmpty() || appLanguage.equals("auto", ignoreCase = true)) {
                    baseConfig
                } else {
                    Configuration(baseConfig).apply {
                        setLocale(Locale.forLanguageTag(appLanguage))
                    }
                }
            }
            val localizedContext = remember(appLanguage, localizedConfig) {
                if (appLanguage.isEmpty() || appLanguage.equals("auto", ignoreCase = true)) {
                    this@MainActivity
                } else {
                    val localizedResources = this@MainActivity.createConfigurationContext(localizedConfig).resources
                    object : ContextWrapper(this@MainActivity) {
                        override fun getResources(): Resources = localizedResources
                    }
                }
            }
            val darkTheme = when (themeSettings.colorMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            LaunchedEffect(darkTheme) {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }
            CompositionLocalProvider(
                LocalConfiguration provides localizedConfig,
                LocalContext provides localizedContext,
            ) {
                AmuseicTheme(
                    darkTheme = darkTheme,
                    accentPreset = themeSettings.accentPreset,
                    increasedContrast = themeSettings.increasedContrast,
                    dynamicColor = themeSettings.dynamicColor,
                    reducedMotion = themeSettings.reducedMotion,
                    artworkSeedColor = artworkSeedColor,
                ) {
                    AmuseicApp(viewModel = viewModel)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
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
        viewModel.savePlaybackState()
        super.onDestroy()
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
