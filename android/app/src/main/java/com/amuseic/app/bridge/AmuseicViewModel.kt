package com.amuseic.app.bridge

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class NavTab(val route: String, val label: String) {
    Home("/home", "Home"),
    New("/new", "New"),
    Radio("/radio", "Radio"),
    Library("/library", "Library"),
    Search("/search", "Search"),
}

data class LockupUi(
    val id: String,
    val kind: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String,
    val routePath: String,
    val bgColor: String = "",
)

data class ShelfUi(
    val id: String,
    val title: String,
    val kind: String,
    val items: List<LockupUi>,
)

data class TrackUi(
    val id: String,
    val kind: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val durationMs: Long,
    val bgColor: String = "",
)

data class RoutePageUi(
    val path: String,
    val title: String = "",
    val subtitle: String = "",
    val editorialNotes: String = "",
    val artworkUrl: String = "",
    val bgColor: String = "",
    val shelves: List<ShelfUi> = emptyList(),
    val tracks: List<TrackUi> = emptyList(),
)

enum class RepeatMode { Off, All, One }

enum class PlayerSheetMode { Artwork, Lyrics, Queue }

data class NowPlayingUi(
    val track: TrackUi,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.Off,
    val isExpanded: Boolean = false,
    val sheetMode: PlayerSheetMode = PlayerSheetMode.Artwork,
) {
    val progress: Float
        get() = if (track.durationMs > 0L) {
            (positionMs.toFloat() / track.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class AmuseicUiState(
    val currentTab: NavTab = NavTab.Home,
    val currentRoute: String = NavTab.Home.route,
    val backStack: List<String> = emptyList(),
    val searchQuery: String = "",
    val searchScope: String = "apple_music",
    val activeSearchRoute: String? = null,
    val engineConnected: Boolean = false,
    val isAuthenticated: Boolean = false,
    val syncStage: String = "idle",
    val pages: Map<String, RoutePageUi> = emptyMap(),
    val loadingRoutes: Set<String> = emptySet(),
    val routeErrors: Map<String, String> = emptyMap(),
    val nowPlaying: NowPlayingUi? = null,
    val queue: List<TrackUi> = emptyList(),
    val statusMessage: String? = null,
) {
    val canGoBack: Boolean
        get() = backStack.isNotEmpty() && !ROOT_TAB_ROUTES.contains(currentRoute.trimEnd('/'))

    val activePage: RoutePageUi?
        get() {
            val route = if (currentTab == NavTab.Search && activeSearchRoute != null) {
                activeSearchRoute
            } else {
                currentRoute
            }
            return pages[route]
        }

    val isCurrentRouteLoading: Boolean
        get() {
            val route = if (currentTab == NavTab.Search && activeSearchRoute != null) {
                activeSearchRoute
            } else {
                currentRoute
            }
            return loadingRoutes.contains(route)
        }

    val currentRouteError: String?
        get() {
            val route = if (currentTab == NavTab.Search && activeSearchRoute != null) {
                activeSearchRoute
            } else {
                currentRoute
            }
            return routeErrors[route]
        }
}

private val ROOT_TAB_ROUTES = setOf("/home", "/new", "/radio", "/library", "/search", "")

fun resolveArtworkUrl(raw: String, size: Int = 512): String {
    if (raw.isBlank()) return ""
    return raw
        .replace("{w}", size.toString())
        .replace("{h}", size.toString())
        .replace("{f}", "webp")
        .replace("{c}", "bb")
}

fun parseHexColor(hex: String, fallback: Color): Color {
    val cleaned = hex.trim().removePrefix("#")
    if (cleaned.length != 6 && cleaned.length != 8) return fallback
    val value = cleaned.toLongOrNull(16) ?: return fallback
    return if (cleaned.length == 6) {
        Color(0xFF000000L or value)
    } else {
        Color(value)
    }
}

class AmuseicViewModel : ViewModel() {
    private val json = Json { ignoreUnknownKeys = true }
    private var searchJob: Job? = null

    private val _uiState = MutableStateFlow(
        AmuseicUiState(
            engineConnected = AmuseicEngineNative.isLoaded,
        ),
    )
    val uiState: StateFlow<AmuseicUiState> = _uiState.asStateFlow()

    init {
        startEventPolling()
        loadRoute(NavTab.Home.route)
    }

    fun selectTab(tab: NavTab) {
        _uiState.update { state ->
            state.copy(
                currentTab = tab,
                currentRoute = tab.route,
                backStack = emptyList(),
                activeSearchRoute = if (tab == NavTab.Search && state.searchQuery.isNotBlank()) {
                    state.activeSearchRoute
                } else {
                    null
                },
            )
        }
        loadRoute(tab.route)
    }

    fun navigateTo(path: String) {
        val clean = path.trim()
        if (clean.isEmpty()) return
        val tab = tabForRoute(clean)
        _uiState.update { state ->
            if (state.currentRoute == clean) return@update state
            state.copy(
                currentTab = tab ?: state.currentTab,
                backStack = (state.backStack + state.currentRoute).takeLast(24),
                currentRoute = clean,
            )
        }
        loadRoute(clean)
    }

    fun goBack() {
        val current = _uiState.value
        if (current.nowPlaying?.isExpanded == true) {
            setPlayerExpanded(false)
            return
        }
        val prev = current.backStack.lastOrNull() ?: return
        val tab = tabForRoute(prev)
        _uiState.update { state ->
            state.copy(
                currentTab = tab ?: state.currentTab,
                currentRoute = prev,
                backStack = state.backStack.dropLast(1),
            )
        }
        if (!_uiState.value.pages.containsKey(prev)) {
            loadRoute(prev)
        }
    }

    fun refreshCurrentRoute() {
        val state = _uiState.value
        val route = if (state.currentTab == NavTab.Search && state.activeSearchRoute != null) {
            state.activeSearchRoute
        } else {
            state.currentRoute
        }
        loadRoute(route, force = true)
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(activeSearchRoute = null) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(320L)
            submitSearch(query)
        }
    }

    fun submitSearch(query: String = _uiState.value.searchQuery) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(activeSearchRoute = null) }
            return
        }
        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        val route = if (_uiState.value.searchScope == "library") {
            "/library/search?term=$encoded"
        } else {
            "/search?term=$encoded"
        }
        _uiState.update { it.copy(activeSearchRoute = route) }
        loadRoute(route, force = true)
    }

    fun setSearchScope(scope: String) {
        val normalized = if (scope == "library") "library" else "apple_music"
        _uiState.update { it.copy(searchScope = normalized) }
        if (_uiState.value.searchQuery.isNotBlank()) {
            submitSearch(_uiState.value.searchQuery)
        }
    }

    fun playTrack(track: TrackUi, contextQueue: List<TrackUi> = emptyList()) {
        val nextQueue = if (contextQueue.isNotEmpty()) contextQueue else listOf(track)
        _uiState.update { state ->
            state.copy(
                queue = nextQueue,
                nowPlaying = (state.nowPlaying ?: NowPlayingUi(track = track)).copy(
                    track = track,
                    isPlaying = true,
                    positionMs = 0L,
                ),
            )
        }
    }

    fun togglePlay() {
        AmuseicEngineNative.dispatchCommand("""{"type":"togglePlay"}""")
        _uiState.update { state ->
            val current = state.nowPlaying ?: return@update state
            state.copy(nowPlaying = current.copy(isPlaying = !current.isPlaying))
        }
    }

    fun nextTrack() {
        AmuseicEngineNative.dispatchCommand("""{"type":"nextTrack"}""")
        skipTrack(delta = 1)
    }

    fun previousTrack() {
        AmuseicEngineNative.dispatchCommand("""{"type":"previousTrack"}""")
        skipTrack(delta = -1)
    }

    fun seekToFraction(fraction: Float) {
        val current = _uiState.value.nowPlaying ?: return
        val targetMs = (current.track.durationMs * fraction.coerceIn(0f, 1f)).toLong()
        AmuseicEngineNative.dispatchCommand("""{"type":"seekMs","position_ms":$targetMs}""")
        _uiState.update { state ->
            state.copy(nowPlaying = current.copy(positionMs = targetMs))
        }
    }

    fun toggleShuffle() {
        AmuseicEngineNative.dispatchCommand("""{"type":"toggleShuffle"}""")
        _uiState.update { state ->
            val current = state.nowPlaying ?: return@update state
            state.copy(nowPlaying = current.copy(shuffleEnabled = !current.shuffleEnabled))
        }
    }

    fun cycleRepeat() {
        AmuseicEngineNative.dispatchCommand("""{"type":"cycleRepeat"}""")
        _uiState.update { state ->
            val current = state.nowPlaying ?: return@update state
            val next = when (current.repeatMode) {
                RepeatMode.Off -> RepeatMode.All
                RepeatMode.All -> RepeatMode.One
                RepeatMode.One -> RepeatMode.Off
            }
            state.copy(nowPlaying = current.copy(repeatMode = next))
        }
    }

    fun setPlayerExpanded(expanded: Boolean) {
        _uiState.update { state ->
            val current = state.nowPlaying ?: return@update state
            state.copy(nowPlaying = current.copy(isExpanded = expanded))
        }
    }

    fun setPlayerSheetMode(mode: PlayerSheetMode) {
        _uiState.update { state ->
            val current = state.nowPlaying ?: return@update state
            state.copy(nowPlaying = current.copy(sheetMode = mode))
        }
    }

    fun requestLibrarySync() {
        val dispatched = AmuseicEngineNative.dispatchCommand("""{"type":"syncLibrary","force_full":false}""")
        _uiState.update {
            it.copy(
                statusMessage = if (dispatched) "Syncing library…" else "Engine not loaded",
            )
        }
    }

    fun notifyMessage(msg: String) {
        _uiState.update { it.copy(statusMessage = msg) }
    }

    fun dismissStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    private fun skipTrack(delta: Int) {
        _uiState.update { state ->
            val current = state.nowPlaying ?: return@update state
            val list = state.queue
            if (list.isEmpty()) return@update state
            val idx = list.indexOfFirst { it.id == current.track.id }.coerceAtLeast(0)
            val nextIdx = (idx + delta + list.size) % list.size
            state.copy(nowPlaying = current.copy(track = list[nextIdx], positionMs = 0L))
        }
    }

    private fun tabForRoute(path: String): NavTab? {
        val p = path.substringBefore("?").trimEnd('/')
        return when {
            p == "/home" || p.isEmpty() -> NavTab.Home
            p == "/new" || p.startsWith("/new/") -> NavTab.New
            p == "/radio" || p.startsWith("/radio/") -> NavTab.Radio
            p == "/library" || p.startsWith("/library/") -> NavTab.Library
            p == "/search" || p.startsWith("/search/") -> NavTab.Search
            else -> null
        }
    }

    private fun loadRoute(path: String, force: Boolean = false) {
        if (!AmuseicEngineNative.isLoaded) return
        val existing = _uiState.value
        if (!force && (existing.pages.containsKey(path) || existing.loadingRoutes.contains(path))) {
            return
        }
        _uiState.update { state ->
            state.copy(
                loadingRoutes = state.loadingRoutes + path,
                routeErrors = state.routeErrors - path,
            )
        }
        viewModelScope.launch {
            val raw = withContext(Dispatchers.IO) {
                AmuseicEngineNative.loadRouteJson(path)
            }
            val parsedResult = withContext(Dispatchers.Default) {
                parseRouteEnvelope(path, raw)
            }
            _uiState.update { state ->
                parsedResult.fold(
                    onSuccess = { page ->
                        state.copy(
                            pages = state.pages + (path to page),
                            loadingRoutes = state.loadingRoutes - path,
                            routeErrors = state.routeErrors - path,
                        )
                    },
                    onFailure = { err ->
                        state.copy(
                            loadingRoutes = state.loadingRoutes - path,
                            routeErrors = state.routeErrors + (path to (err.message ?: "Unable to load")),
                        )
                    },
                )
            }
        }
    }

    private fun parseRouteEnvelope(path: String, raw: String): Result<RoutePageUi> = runCatching {
        val root = json.parseToJsonElement(raw).jsonObject
        val ok = root["ok"]?.jsonPrimitive?.booleanOrNull ?: false
        if (!ok) {
            val msg = root["error"]?.jsonPrimitive?.contentOrNull ?: "Unable to load page"
            throw IllegalStateException(msg)
        }
        val page = root["page"]?.jsonObject ?: throw IllegalStateException("Missing page data")
        val shelves = (page["shelves"] as? JsonArray).orEmpty().mapNotNull { parseShelf(it) }
        val tracks = (page["tracks"] as? JsonArray).orEmpty().mapNotNull { parseTrack(it) }
        RoutePageUi(
            path = path,
            title = page.str("title"),
            subtitle = page.str("subtitle"),
            editorialNotes = page.str("editorial_notes"),
            artworkUrl = resolveArtworkUrl(page.str("artwork_url"), 600),
            bgColor = page.str("bg_color"),
            shelves = shelves,
            tracks = tracks,
        )
    }

    private fun parseShelf(el: JsonElement): ShelfUi? {
        val obj = el as? JsonObject ?: return null
        val items = (obj["items"] as? JsonArray).orEmpty().mapNotNull { parseLockup(it) }
        if (items.isEmpty()) return null
        return ShelfUi(
            id = obj.str("id").ifEmpty { obj.str("title") },
            title = obj.str("title"),
            kind = obj.str("kind"),
            items = items,
        )
    }

    private fun parseLockup(el: JsonElement): LockupUi? {
        val obj = el as? JsonObject ?: return null
        val title = obj.str("title")
        if (title.isBlank()) return null
        return LockupUi(
            id = obj.str("id"),
            kind = obj.str("kind"),
            title = title,
            subtitle = obj.str("subtitle"),
            artworkUrl = resolveArtworkUrl(obj.str("artwork_url"), 480),
            routePath = obj.str("route_path"),
            bgColor = obj.str("bg_color"),
        )
    }

    private fun parseTrack(el: JsonElement): TrackUi? {
        val obj = el as? JsonObject ?: return null
        val title = obj.str("title")
        if (title.isBlank()) return null
        return TrackUi(
            id = obj.str("id"),
            kind = obj.str("kind").ifEmpty { "songs" },
            title = title,
            artist = obj.str("artist_name"),
            album = obj.str("album_name"),
            artworkUrl = resolveArtworkUrl(obj.str("artwork_url"), 480),
            durationMs = obj["duration_ms"]?.jsonPrimitive?.longOrNull ?: 0L,
            bgColor = obj.str("bg_color"),
        )
    }

    private fun JsonObject.str(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull ?: ""

    private fun startEventPolling() {
        viewModelScope.launch {
            while (isActive) {
                val raw = AmuseicEngineNative.pollEventsJson()
                if (raw.length > 2) {
                    applyEventsJson(raw)
                }
                delay(250L)
            }
        }
    }

    private fun applyEventsJson(raw: String) {
        runCatching {
            val array = json.parseToJsonElement(raw).jsonArray
            for (el in array) {
                val obj = el.jsonObject
                when (obj["type"]?.jsonPrimitive?.content) {
                    "authChanged" -> {
                        val auth = obj["authenticated"]?.jsonPrimitive?.booleanOrNull ?: false
                        _uiState.update { it.copy(isAuthenticated = auth) }
                    }
                    "librarySyncProgress" -> {
                        val progress = obj["progress"] as? JsonObject
                        val stage = progress?.get("stage")?.jsonPrimitive?.content ?: "idle"
                        _uiState.update { it.copy(syncStage = stage) }
                    }
                }
            }
        }
    }
}
