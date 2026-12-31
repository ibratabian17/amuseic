package com.amuseic.app.bridge

object AmuseicEngineNative {
    val isLoaded: Boolean = runCatching {
        runCatching { System.loadLibrary("c++_shared") }
        System.loadLibrary("amuseic_android")
    }.isSuccess

    fun init(dataDir: String, cacheDir: String, preferredLang: String): Boolean {
        if (!isLoaded) return false
        return nativeInit(dataDir, cacheDir, preferredLang)
    }

    fun dispatchCommand(commandJson: String): Boolean {
        if (!isLoaded) return false
        return nativeDispatchCommand(commandJson)
    }

    fun pollEventsJson(): String {
        if (!isLoaded) return "[]"
        return nativePollEventsJson()
    }

    fun loadRouteJson(path: String): String {
        if (!isLoaded) return """{"ok":false,"error":"Engine not loaded"}"""
        return nativeLoadRouteJson(path)
    }

    fun version(): String {
        if (!isLoaded) return "preview"
        return nativeVersion()
    }

    private external fun nativeInit(
        dataDir: String,
        cacheDir: String,
        preferredLang: String,
    ): Boolean

    private external fun nativeDispatchCommand(commandJson: String): Boolean

    private external fun nativePollEventsJson(): String

    private external fun nativeLoadRouteJson(path: String): String

    private external fun nativeVersion(): String
}
