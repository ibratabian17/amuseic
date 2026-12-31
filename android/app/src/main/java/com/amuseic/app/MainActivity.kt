package com.amuseic.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.amuseic.app.bridge.AmuseicEngineNative
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.ui.AmuseicApp
import com.amuseic.app.ui.theme.AmuseicTheme
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val viewModel: AmuseicViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        AmuseicEngineNative.init(
            dataDir = filesDir.absolutePath,
            cacheDir = cacheDir.absolutePath,
            preferredLang = Locale.getDefault().toLanguageTag(),
        )

        setContent {
            AmuseicTheme {
                AmuseicApp(viewModel = viewModel)
            }
        }
    }
}
