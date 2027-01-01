package com.amuseic.app.bridge

import android.content.Context

object AmuseicEngineNative {
    val isLoaded: Boolean = runCatching {
        runCatching { System.loadLibrary("c++_shared") }
        System.loadLibrary("amuseic_android")
    }.isSuccess

    fun init(context: Context, dataDir: String, cacheDir: String, preferredLang: String): Boolean {
        if (!isLoaded) return false
        return nativeInit(context.applicationContext, dataDir, cacheDir, preferredLang)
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

    fun searchSuggestionsJson(query: String, scope: String): String {
        if (!isLoaded) return "[]"
        return nativeSearchSuggestionsJson(query, scope)
    }

    /** Empty without an Apple Account, which uploads need. */
    fun songUploadAccount(): String {
        if (!isLoaded) return ""
        return nativeSongUploadAccount()
    }

    /** Blocks during the upload. Returns "" or the locale key of what went wrong. */
    fun uploadSong(path: String, account: String): String = nativeUploadSong(path, account)

    fun pollAudioEnergy(out: FloatArray): Boolean {
        if (!isLoaded || out.size < 4) return false
        return try {
            nativePollAudioEnergy(out)
        } catch (_: UnsatisfiedLinkError) {
            out.fill(0f)
            false
        }
    }

    fun version(): String {
        if (!isLoaded) return "preview"
        return nativeVersion()
    }

    private external fun nativeInit(
        context: Context,
        dataDir: String,
        cacheDir: String,
        preferredLang: String,
    ): Boolean

    private external fun nativeDispatchCommand(commandJson: String): Boolean

    private external fun nativePollEventsJson(): String

    private external fun nativeLoadRouteJson(path: String): String

    private external fun nativeSearchSuggestionsJson(query: String, scope: String): String

    private external fun nativeSongUploadAccount(): String

    private external fun nativeUploadSong(path: String, account: String): String

    private external fun nativePollAudioEnergy(out: FloatArray): Boolean

    private external fun nativeVersion(): String
}
