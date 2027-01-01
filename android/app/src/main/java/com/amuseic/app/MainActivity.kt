package com.amuseic.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.amuseic.app.bridge.AmuseicEngineNative
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.ui.AmuseicApp
import com.amuseic.app.ui.theme.AmuseicTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: AmuseicViewModel by viewModels()

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val darkTheme = when (state.settings.colorMode) {
                "dark" -> true
                "light" -> false
                else -> isSystemInDarkTheme()
            }
            SideEffect {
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
            AmuseicTheme(
                darkTheme = darkTheme,
                accentPreset = state.settings.accentPreset,
                increasedContrast = state.settings.increasedContrast,
                dynamicColor = state.settings.dynamicColor,
                reducedMotion = state.settings.reducedMotion,
            ) {
                AmuseicApp(viewModel = viewModel)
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
