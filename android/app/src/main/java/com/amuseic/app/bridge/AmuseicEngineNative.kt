package com.amuseic.app.bridge

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap

object AmuseicEngineNative {
    val isLoaded: Boolean = runCatching {
        runCatching { System.loadLibrary("c++_shared") }
        System.loadLibrary("amuseic_android")
    }.isSuccess

    private val eventScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val eventJson = Json { ignoreUnknownKeys = true }
    private val stickyEventTypes = listOf(
        "authChanged",
        "authState",
        "settingsState",
        "pinsUpdated",
        "offlineStatusUpdated",
        "integrationStatus",
        "singState",
        "castStatus",
        "playbackSnapshot",
        "lyricsData",
    )
    private val stickyEventTypeSet = stickyEventTypes.toSet()
    private val stickyEvents = ConcurrentHashMap<String, String>()

    /**
     * Shared poller for `nativePollEventsJson()`, which destructively drains one global queue.
     */
    val eventsFlow: SharedFlow<String> = flow {
        while (currentCoroutineContext().isActive) {
            val raw = pollEventsJson()
            if (raw.length > 2) {
                cacheStickyEvents(raw)
                emit(raw)
            }
            delay(100L)
        }
    }.shareIn(
        scope = eventScope,
        started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
        replay = 0,
    )

    private fun cacheStickyEvents(raw: String) {
        runCatching {
            val arr = eventJson.parseToJsonElement(raw).jsonArray
            for (el in arr) {
                val obj = el as? JsonObject ?: continue
                val type = obj["type"]?.jsonPrimitive?.contentOrNull ?: continue
                if (type in stickyEventTypeSet) {
                    stickyEvents[type] = obj.toString()
                }
            }
        }
    }

    fun cachedStickyEventsJson(): String {
        if (stickyEvents.isEmpty()) return "[]"
        val ordered = stickyEventTypes.mapNotNull { stickyEvents[it] }
        if (ordered.isEmpty()) return "[]"
        return ordered.joinToString(separator = ",", prefix = "[", postfix = "]")
    }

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
