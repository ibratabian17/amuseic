package com.amuseic.app

import android.app.Application
import android.app.UiModeManager
import android.content.res.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache

import com.amuseic.app.crash.CrashReporter

class AmuseicApplication : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
    }

    override fun newImageLoader(): ImageLoader {
        val uiModeManager = getSystemService(UI_MODE_SERVICE) as? UiModeManager
        val isTv = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    // Keep image cache tighter on memory-constrained Android TV boxes.
                    .maxSizePercent(if (isTv) 0.12 else 0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("coil_image_cache"))
                    .maxSizeBytes(if (isTv) 50L * 1024L * 1024L else 150L * 1024L * 1024L)
                    .build()
            }
            .allowRgb565(isTv)
            .respectCacheHeaders(false)
            .build()
    }
}
