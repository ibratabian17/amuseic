package com.amuseic.app.bridge

import android.app.Application
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import java.io.File
import java.io.InputStream
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.amuseic.app.service.AmuseicPlaybackService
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
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class NavTab(val route: String, val label: String) {
    Home("/home", "Home"),
    New("/new", "New"),
    Radio("/radio", "Radio"),
    Library("/library", "Library"),
    Search("/search", "Search"),
}

@Immutable
data class SearchSuggestionUi(
    val kind: String,
    val id: String = "",
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val route: String = "",
    val searchTerm: String = "",
    val isExplicit: Boolean = false,
)

@Immutable
data class RecentSearchItemUi(
    val key: String,
    val kind: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val routePath: String = "",
    val playPayload: JsonObject? = null,
    val isExplicit: Boolean = false,
    val fromLibrary: Boolean = false,
)

@Immutable
data class LockupUi(
    val id: String,
    val kind: String,
    val title: String,
    val subtitle: String,
    val artworkUrl: String,
    val routePath: String,
    val bgColor: String = "",
    val textColor: String = "",
    val eyebrow: String = "",
    val heroArtworkUrl: String = "",
    val videoUrl: String = "",
    val videoUrlMobile: String = "",
    val isExplicit: Boolean = false,
    val aspectRatio: String = "",
    val hideTitle: Boolean = false,
    val gradientColor: String = "",
    val showLegibilityGradient: Boolean = false,
    val description: String = "",
    val catalogId: String = "",
    val inLibrary: Boolean = false,
    val isFavorited: Boolean = false,
    val canEdit: Boolean = false,
    val isFolder: Boolean = false,
    val dateAddedUnix: Long = 0L,
    val concertStartIso: String = "",
    val concertTimezone: String = "",
    val lyricsSnippet: String = "",
)

@Immutable
data class ShelfUi(
    val id: String,
    val title: String,
    val kind: String,
    val items: List<LockupUi>,
    val tracks: List<TrackUi> = emptyList(),
    val headerEyebrow: String = "",
    val hideChevron: Boolean = false,
    val seeAllRoute: String = "",
)

@Immutable
data class TrackUi(
    val id: String,
    val kind: String,
    val title: String,
    val artist: String,
    val album: String,
    val artworkUrl: String,
    val durationMs: Long,
    val bgColor: String = "",
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val isExplicit: Boolean = false,
    val isPopular: Boolean = false,
    val isUnavailable: Boolean = false,
    val artworkColors: List<String> = emptyList(),
    val artistId: String = "",
    val albumId: String = "",
    val artistCatalogId: String = "",
    val albumCatalogId: String = "",
    val catalogId: String = "",
    val shareUrl: String = "",
    val inLibrary: Boolean = false,
    val isFavorited: Boolean = false,
    val isAutoplay: Boolean = false,
    val dateAddedUnix: Long = 0L,
    val composerName: String = "",
    val lyricsSnippet: String = "",
    val rawJson: JsonObject? = null,
)

@Immutable
data class RoutePageUi(
    val path: String,
    val title: String = "",
    val subtitle: String = "",
    val editorialNotes: String = "",
    val artworkUrl: String = "",
    val bgColor: String = "",
    val shelves: List<ShelfUi> = emptyList(),
    val tracks: List<TrackUi> = emptyList(),
    val artistId: String = "",
    val heroArtworkUrl: String = "",
    val videoUrl: String = "",
    val videoUrlMobile: String = "",
    val logoArtworkUrl: String = "",
    val keyColor: String = "",
    val isDarkAmbient: Boolean = false,
    val genre: String = "",
    val releaseDate: String = "",
    val audioTraits: List<String> = emptyList(),
    val copyright: String = "",
    val resourceKind: String = "",
    val resourceId: String = "",
    val catalogId: String = "",
    val shareUrl: String = "",
    val inLibrary: Boolean = false,
    val isFavorited: Boolean = false,
    val canEdit: Boolean = false,
    val isPublic: Boolean = false,
    val followState: String = "",
    val isOwnProfile: Boolean = false,
    val isVerifiedProfile: Boolean = false,
    val concertStartIso: String = "",
    val concertTimezone: String = "",
    val concertVenueName: String = "",
    val concertVenueAddress: String = "",
    val concertTicketUrl: String = "",
    val concertTicketProvider: String = "",
    val replaySummaryJson: String = "",
)

@Immutable
data class LyricWordUi(
    val beginMs: Long,
    val endMs: Long,
    val content: String,
    val hasTrailingWhitespace: Boolean = true,
)

@Immutable
data class LyricLineUi(
    val beginMs: Long,
    val endMs: Long,
    val text: String,
    val alignRight: Boolean = false,
    val words: List<LyricWordUi> = emptyList(),
    val translation: String = "",
    val transliteration: String = "",
)

@Immutable
data class PinUi(
    val id: String,
    val kind: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String = "",
    val routePath: String = "",
)

enum class RepeatMode { Off, All, One }

enum class PlayerSheetMode { Artwork, Lyrics, Queue }

@Immutable
data class NowPlayingUi(
    val track: TrackUi,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val isPreview: Boolean = false,
    val audioBadge: String = "",
    val audioDetail: String = "",
    val positionMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.Off,
    val autoplayEnabled: Boolean = true,
    val queueContextTitle: String = "",
    val isExpanded: Boolean = false,
    val sheetMode: PlayerSheetMode = PlayerSheetMode.Artwork,
    val lyricsSongId: String = "",
    val lyricsLoading: Boolean = false,
    val lyricsSynced: Boolean = false,
    val hasTranslations: Boolean = false,
    val hasTransliterations: Boolean = false,
    val showTranslation: Boolean = false,
    val showTransliteration: Boolean = false,
    val lyricsProvider: String = "",
    val lyricsSource: String = "",
    val lyricsSourceUrl: String = "",
    val lyricsCurator: String = "",
    val lyricsCuratorUrl: String = "",
    val lyricsSongwriters: List<String> = emptyList(),
    val lyricsLines: List<LyricLineUi> = emptyList(),
    val youlyPayloadJson: String = "",
    val sleepTimerMinutes: Int? = null,
    val squareVideoUrl: String = "",
    val tallVideoUrl: String = "",
    val heroArtworkUrl: String = "",
    val isVideo: Boolean = false,
    val videoUrl: String = "",
    val videoSubtitlesJson: String = "",
    val videoAudioTracksJson: String = "",
    val videoSeekSeq: Long = 0L,
    val videoSeekMs: Long = 0L,
) {
    val progress: Float
        get() = if (track.durationMs > 0L) {
            (positionMs.toFloat() / track.durationMs.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }
}

@Immutable
data class CastDeviceUi(
    val id: String,
    val name: String,
    val protocol: String,
    val host: String,
    val port: Int,
    val model: String = "",
)

@Immutable
data class CastStateUi(
    val devices: List<CastDeviceUi> = emptyList(),
    val scanning: Boolean = false,
    val active: Boolean = false,
    val connecting: Boolean = false,
    val deviceId: String = "",
    val deviceName: String = "",
    val protocol: String = "",
    val volume: Float = 0.8f,
    val error: String = "",
)

@Immutable
data class SingUi(
    val available: Boolean = false,
    val enabled: Boolean = false,
    val downloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val vocalLevel: Float = 0.2f,
    val status: String = "",
)

data class SongUploadErrorUi(val file: String, val key: String)

@Immutable
data class SongTagsUi(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val composer: String = "",
    val comment: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val trackCount: Int = 0,
    val discNumber: Int = 0,
    val discCount: Int = 0,
    val compilation: Boolean = false,
)

@Immutable
data class SettingsUi(
    val audioQuality: String = "aac",
    val soundCheck: Boolean = false,
    val gaplessPlayback: Boolean = true,
    val crossfadeMode: String = "automatic",
    val crossfadeDurationSec: Int = 5,
    val lyricsExternalEnabled: Boolean = true,
    val lyricsOfflineRomanization: Boolean = false,
    val lyricsPreferExternal: Boolean = false,
    val lyricsPreferredProvider: String = "auto",
    val lyricsProviderOrder: List<String> = listOf("kpoe", "lrcred", "unison", "lrclib"),
    val lyricsSourceOrder: List<String> = listOf("lyricsplus", "qq"),
    val lyricsPreferUnisonVideo: Boolean = false,
    val lyricsCacheStrategy: String = "aggressive",
    val colorMode: String = "auto",
    val accentPreset: String = "blue",
    val increasedContrast: Boolean = false,
    val ambientPageTint: Boolean = true,
    val reducedMotion: Boolean = false,
    val dynamicColor: Boolean = false,
    val artworkDynamicColor: Boolean = true,
    val downloadAudioQuality: String = "aac",
    val downloadDolbyAtmos: Boolean = false,
    val appLanguage: String = "auto",
    val storefront: String = "",
    val eqEnabled: Boolean = false,
    val eqPreset: String = "Flat",
    val eqBands: List<Float> = List(10) { 0f },
    val eqPreampDb: Float = 0f,
    val eqAutoPreamp: Boolean = true,
    val eqLimiterEnabled: Boolean = true,
    val eqLimiterCeilingDb: Float = -0.5f,
    val eqBandQ: Float = 1.41f,
    val eqBalance: Float = 0f,
    val eqSubsonicHpfHz: Float = 0f,
    val eqCrossfeed: Float = 0f,
    val eqBassBoost: Float = 0f,
    val eqBassFreqHz: Float = 85f,
    val eqClarity: Float = 0f,
    val eqClarityFreqHz: Float = 3500f,
    val eqSpatializer: Float = 0f,
    val eqMonoDownmix: Boolean = false,
    val useListeningHistory: Boolean = true,
    val animatedArt: Boolean = true,
    val lyricsBlurInactive: Boolean = true,
    val lyricsFontSize: Int = 34,
    val listenbrainzEnabled: Boolean = false,
    val listenbrainzToken: String = "",
    val listenbrainzUsername: String = "",
    val listenbrainzScrobblePercent: Int = 50,
    val lastfmEnabled: Boolean = false,
    val lastfmApiKey: String = "",
    val lastfmApiSecret: String = "",
    val lastfmSessionKey: String = "",
    val lastfmUsername: String = "",
    val lastfmScrobblePercent: Int = 50,
    val songCacheEnabled: Boolean = true,
    val songCacheMaxMb: Long = 512L,
    val lyricsShowTranslation: Boolean = false,
    val lyricsShowTransliteration: Boolean = false,
    val restrictMusicVideos: Boolean = false,
    val startupRoute: String = "/home",
    val notifyArtistsAndShows: Boolean = true,
    val notifyFriends: Boolean = true,
    val lyricsRelaxScroll: Boolean = false,
    val lyricsLargerTextMode: String = "lyrics",
    val lyricsCompactPronunciation: Boolean = true,
    val lyricsPronounceLatinWords: Boolean = true,
    val albumsSortKey: String = "title",
    val albumsSortAsc: Boolean = true,
    val restrictionsPinHash: String = "",
    val restrictionsMoviesRating: String = "allow_all",
    val restrictionsTvRating: String = "allow_all",
    val allowExplicitContent: Boolean = true,
    val singBackend: String = "auto",
    val singModel: String = "",
    val lyricsTranslationProvider: String = "google",
    val lyricsRomanizationProvider: String = "offline",
    val lyricsTransliterationTargetScript: String = "latin",
    val lyricsOverrideTranslateTarget: Boolean = false,
    val lyricsCustomTranslateTarget: String = "",
    val lyricsCustomKpoeUrl: String = "",
    val lyricsGeminiApiKey: String = "",
    val lyricsGeminiModel: String = "gemini-2.5-flash",
    val lyricsGeminiRomanizationModel: String = "gemini-2.5-flash",
    val lyricsOpenRouterApiKey: String = "",
    val lyricsOpenRouterModel: String = "google/gemini-2.0-flash-001",
    val lyricsDeeplApiKey: String = "",
    val lyricsOverrideGeminiPrompt: Boolean = false,
    val lyricsCustomGeminiPrompt: String = "",
    val lyricsOverrideGeminiRomanizePrompt: Boolean = false,
    val lyricsCustomGeminiRomanizePrompt: String = "",
    val libraryVisibleSections: List<String> = listOf(
        "recently_added", "artists", "albums", "songs", "downloaded", "music_videos", "made_for_you",
    ),
    val librarySectionOrder: List<String> = listOf(
        "recently_added", "artists", "albums", "songs", "downloaded", "music_videos", "made_for_you",
        "composers", "genres", "compilations", "tv_and_movies",
    ),
    val castTvVisuals: Boolean = false,
    val castTvPreset: String = "1080p60",
    val castTvBitrateKbps: Int = 8000,
    val castLocalScreen: Boolean = false,
    val dolbyPassthrough: Boolean = false,
    val wrapperEnabled: Boolean = false,
    val wrapperUrl: String = "",
    val videoCcLanguage: String = "",
)

@Immutable
data class LyricsSnippetUi(
    val songId: String = "",
    val shareUrl: String = "",
    val lines: List<String> = emptyList(),
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUrl: String = "",
    val loading: Boolean = false,
    val error: String = "",
)

@Immutable
data class ConcertLocationUi(
    val name: String,
    val displayName: String,
    val lat: Double,
    val lon: Double,
    val geohash: String = "",
)

@Immutable
data class ShareablePlaylistUi(
    val id: String,
    val name: String,
    val artworkUrl: String = "",
    val isPublic: Boolean = false,
    val trackCount: Int = 0,
)

@Immutable
data class SocialProfileEditorUi(
    val id: String = "",
    val name: String = "",
    val handle: String = "",
    val artworkUrl: String = "",
    val isPrivate: Boolean = false,
    val hideListeningTo: Boolean = false,
    val suggestedHandles: List<String> = emptyList(),
    val shareablePlaylists: List<ShareablePlaylistUi> = emptyList(),
)

@Immutable
data class SocialProfileResultUi(
    val id: String,
    val name: String,
    val handle: String = "",
    val artworkUrl: String = "",
    val isFollowing: Boolean = false,
    val isPrivate: Boolean = false,
)

@Immutable
data class AmuseicUiState(
    val currentTab: NavTab = NavTab.Home,
    val currentRoute: String = NavTab.Home.route,
    val backStack: List<String> = emptyList(),
    val tabStacks: Map<NavTab, List<String>> = NavTab.entries.associateWith { listOf(it.route) },
    val searchQuery: String = "",
    val searchScope: String = "apple_music",
    val searchSuggestions: List<SearchSuggestionUi> = emptyList(),
    val isSearchActive: Boolean = false,
    val activeSearchRoute: String? = null,
    val engineConnected: Boolean = false,
    val isAuthenticated: Boolean = false,
    val authBusy: Boolean = false,
    val authNeeds2fa: Boolean = false,
    val authError: String = "",
    val userDisplayName: String = "",
    val userHandle: String = "",
    val userAvatarUrl: String = "",
    val hasSubscription: Boolean = false,
    val showSignInSheet: Boolean = false,
    val syncStage: String = "idle",
    val pages: Map<String, RoutePageUi> = emptyMap(),
    val loadingRoutes: Set<String> = emptySet(),
    val routeErrors: Map<String, String> = emptyMap(),
    val nowPlaying: NowPlayingUi? = null,
    val queue: List<TrackUi> = emptyList(),
    val playbackHistory: List<TrackUi> = emptyList(),
    val recentSearchItems: List<RecentSearchItemUi> = emptyList(),
    val pins: List<PinUi> = emptyList(),
    val downloadedTrackIds: Set<String> = emptySet(),
    val downloadingTrackIds: Set<String> = emptySet(),
    val selectedTrackIds: Set<String> = emptySet(),
    val statusMessage: String? = null,
    val showMoreSheet: Boolean = false,
    val showDetailMenuSheet: Boolean = false,
    val showEditPlaylistDialog: Boolean = false,
    val showEditProfileSheet: Boolean = false,
    val profileEditor: SocialProfileEditorUi? = null,
    val profileEditorLoading: Boolean = false,
    val profileEditorSaving: Boolean = false,
    val profileEditorError: String = "",
    val selectedTrackMenu: TrackUi? = null,
    val selectedTrackMenuPlaylistId: String? = null,
    val playlistPickerTrack: TrackUi? = null,
    val showNewPlaylistDialog: Boolean = false,
    val librarySongsHasMore: Boolean = false,
    val librarySongsLoadingMore: Boolean = false,
    val librarySongsSortKey: String = "title",
    val librarySongsSortAsc: Boolean = true,
    val integrationLastfmStatus: String = "Disconnected",
    val integrationListenbrainzStatus: String = "Disconnected",
    val lastfmPendingToken: String = "",
    val lastfmAuthUrl: String = "",
    val showFindFriendsSheet: Boolean = false,
    val socialSearchQuery: String = "",
    val socialSearchResults: List<SocialProfileResultUi> = emptyList(),
    val socialSearchLoading: Boolean = false,
    val showNewFolderDialog: Boolean = false,
    val showMaxPinsDialog: Boolean = false,
    val artistBioModalTitle: String = "",
    val artistBioModalBody: String = "",
    val collabSheetPlaylistId: String? = null,
    val collabSheetPlaylistName: String = "",
    val collabInviteUrl: String = "",
    val collabBusy: Boolean = false,
    val collabError: String = "",
    val restrictionsUnlocked: Boolean = false,
    val restrictionsPinError: String = "",
    val cast: CastStateUi = CastStateUi(),
    val showCastSheet: Boolean = false,
    val sing: SingUi = SingUi(),
    val editSongTags: SongTagsUi? = null,
    val editSongTagsTrackId: String = "",
    val editSongTagsDaapId: Long = 0L,
    val editSongTagsOriginalJson: String = "",
    val editSongTagsLoading: Boolean = false,
    val editSongTagsSaving: Boolean = false,
    val editSongTagsError: String = "",
    val showEditSongDialog: Boolean = false,
    val editSongCustomLyrics: String = "",
    val editSongCustomLyricsLoading: Boolean = false,
    val editSongCustomLyricsSaving: Boolean = false,
    val editSongArtworkUploading: Boolean = false,
    val songUploadCurrent: Int = 0,
    val songUploadTotal: Int = 0,
    val songUploadErrors: List<SongUploadErrorUi> = emptyList(),
    val showLyricsSnippetDialog: Boolean = false,
    val lyricsSnippet: LyricsSnippetUi = LyricsSnippetUi(),
    val showPlaylistAddSearchSheet: Boolean = false,
    val playlistAddSearchPlaylistId: String = "",
    val playlistAddSearchPlaylistName: String = "",
    val playlistAddSearchQuery: String = "",
    val playlistAddSearchLoading: Boolean = false,
    val playlistAddSearchResults: List<TrackUi> = emptyList(),
    val showMoveToFolderDialog: Boolean = false,
    val moveToFolderPlaylistId: String = "",
    val moveToFolderPlaylistName: String = "",
    val librarySongFilterQuery: String = "",
    val librarySongFilterLoading: Boolean = false,
    val librarySongFilterResults: List<TrackUi> = emptyList(),
    val libraryArtistFilterQuery: String = "",
    val libraryArtistFilterLoading: Boolean = false,
    val libraryArtistFilterIds: Set<String> = emptySet(),
    val concertLocationQuery: String = "",
    val concertLocationLoading: Boolean = false,
    val concertLocations: List<ConcertLocationUi> = emptyList(),
    val settings: SettingsUi = SettingsUi(),
) {
    val canGoBack: Boolean
        get() = backStack.isNotEmpty() && !ROOT_TAB_ROUTES.contains(currentRoute.trimEnd('/'))

    val previousRoute: String?
        get() = if (canGoBack) backStack.lastOrNull() else null

    val effectiveRoute: String
        get() = if (currentRoute.substringBefore("?").trimEnd('/') == "/search" && activeSearchRoute != null) {
            activeSearchRoute
        } else {
            currentRoute
        }

    val activePage: RoutePageUi?
        get() = pages[effectiveRoute]

    val isCurrentRouteLoading: Boolean
        get() = loadingRoutes.contains(effectiveRoute)

    val currentRouteError: String?
        get() = routeErrors[effectiveRoute]
}

private val ROOT_TAB_ROUTES = setOf("/home", "/new", "/radio", "/library", "/search", "")
private const val MAX_CACHED_ROUTE_PAGES = 24

private fun pruneRoutePages(
    pages: Map<String, RoutePageUi>,
    activeRoute: String,
    tabStacks: Map<NavTab, List<String>>,
    maxEntries: Int = MAX_CACHED_ROUTE_PAGES,
): Map<String, RoutePageUi> {
    if (pages.size <= maxEntries) return pages
    val protected = buildSet {
        addAll(ROOT_TAB_ROUTES)
        add(activeRoute)
        tabStacks.values.forEach { addAll(it) }
    }
    var excess = pages.size - maxEntries
    val kept = LinkedHashMap<String, RoutePageUi>(pages.size)
    for ((key, value) in pages) {
        val normalized = key.substringBefore("?").trimEnd('/')
        if (excess > 0 && key !in protected && normalized !in ROOT_TAB_ROUTES) {
            excess--
            continue
        }
        kept[key] = value
    }
    return kept
}

fun isMusicVideoKind(kind: String): Boolean =
    kind.equals("music-videos", ignoreCase = true) ||
        kind.equals("music-video", ignoreCase = true) ||
        kind.equals("library-music-videos", ignoreCase = true) ||
        kind.equals("uploaded-videos", ignoreCase = true)

fun isDetailRoute(path: String): Boolean {
    val clean = path.substringBefore("?").trimEnd('/')
    if (clean == "/library/artist/all" || clean == "/library/albums" || clean == "/radio" || clean == "/concerts") return false
    if (clean.contains("/see-all/")) return false
    return clean.startsWith("/album/") ||
        clean.startsWith("/playlist/") ||
        clean.startsWith("/artist/") ||
        clean.startsWith("/station/") ||
        clean.startsWith("/stations/") ||
        clean.startsWith("/radio/") ||
        clean.startsWith("/radio-episode/") ||
        clean.startsWith("/personal-station/") ||
        clean.startsWith("/genre-stations/") ||
        clean.startsWith("/curator/") ||
        clean.startsWith("/song/") ||
        clean.startsWith("/music-video/") ||
        clean.startsWith("/credits/") ||
        clean.startsWith("/lyrics/") ||
        clean == "/join" ||
        clean.startsWith("/join/") ||
        clean.startsWith("/concert/") ||
        clean.startsWith("/concerts/") ||
        clean.startsWith("/profile/") ||
        clean.startsWith("/library/album/") ||
        clean.startsWith("/library/albums/") ||
        clean.startsWith("/library/downloaded/album/") ||
        clean.startsWith("/library/playlist/") ||
        clean.startsWith("/library/artist/") ||
        clean.startsWith("/library/music-video/")
}

fun resolveArtworkUrl(raw: String, size: Int = 512): String {
    if (raw.isBlank()) return ""
    return raw
        .replace("{w}", size.toString())
        .replace("{h}", size.toString())
        .replace("{f}", "webp")
        .replace("{c}", "bb")
}

private val ARTWORK_SIZE_SEGMENT_REGEX = Regex("""/(\d+)x(\d+)([a-zA-Z]{2})\.(webp|jpe?g|png)(?=$|\?)""")

fun resizedArtworkUrl(url: String, maxSize: Int): String {
    if (url.isBlank() || maxSize <= 0) return url
    val match = ARTWORK_SIZE_SEGMENT_REGEX.find(url) ?: return url
    val w = match.groupValues[1].toIntOrNull() ?: return url
    val h = match.groupValues[2].toIntOrNull() ?: return url
    if (w <= maxSize && h <= maxSize) return url
    val suffix = match.groupValues[3]
    val ext = match.groupValues[4]
    return url.replaceRange(match.range, "/${maxSize}x${maxSize}${suffix}.${ext}")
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

/** Apple's limit for a song. */
private const val MAX_SONG_UPLOAD_BYTES = 200_000_000L

class AmuseicViewModel(application: Application) : AndroidViewModel(application) {
    private val json = Json { ignoreUnknownKeys = true }
    private val uiPrefs = application.getSharedPreferences("amuseic_ui_prefs", Context.MODE_PRIVATE)
    private var searchJob: Job? = null
    private var suggestionsJob: Job? = null
    private var lastStatusNotice: String = ""
    private var startupRouteApplied: Boolean = false

    private val _uiState = MutableStateFlow(
        AmuseicUiState(
            engineConnected = AmuseicEngineNative.isLoaded,
            recentSearchItems = parseRecentSearchHistoryJson(uiPrefs.getString("search_history_json", null).orEmpty()),
            settings = SettingsUi(
                dynamicColor = uiPrefs.getBoolean("dynamic_color", false),
                artworkDynamicColor = uiPrefs.getBoolean("artwork_dynamic_color", true),
                ambientPageTint = uiPrefs.getBoolean("ambient_page_tint", true),
            ),
        ),
    )
    val uiState: StateFlow<AmuseicUiState> = _uiState.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()
    @Volatile private var seekGraceUntilMs: Long = 0L
    private var suppressVideoUntilInactive: Boolean = false
    private var lastSnapshotResyncMs: Long = 0L
    private var lastTickTrackId: String = ""
    private var lastTickPosMs: Long = -1L

    init {
        val cachedSticky = AmuseicEngineNative.cachedStickyEventsJson()
        if (cachedSticky.length > 2) {
            applyEventsJson(cachedSticky)
        }
        startEventPolling()
        observeSleepTimer()
        AmuseicEngineNative.dispatchCommand("""{"type":"syncPlaybackSnapshot"}""")
        loadRoute(NavTab.Home.route)
    }

    override fun onCleared() {
        savePlaybackState()
        super.onCleared()
    }

    private fun observeSleepTimer() {
        viewModelScope.launch {
            AmuseicPlaybackService.sleepTimerMinutes.collect { mins ->
                _uiState.update { state ->
                    val cur = state.nowPlaying ?: return@update state
                    if (cur.sleepTimerMinutes == mins) state
                    else state.copy(nowPlaying = cur.copy(sleepTimerMinutes = mins))
                }
            }
        }
    }

    fun handleDeepLink(rawUrl: String) {
        val uri = runCatching { Uri.parse(rawUrl) }.getOrNull() ?: return
        val segments = uri.pathSegments.orEmpty().filter { it.isNotBlank() }
        if (segments.isEmpty()) return
        // Strip leading 2-letter storefront segment (e.g. /us/album/...)
        val offset = if (segments.first().length == 2 && segments.first().all { it.isLetter() }) 1 else 0
        val kind = segments.getOrNull(offset)?.lowercase().orEmpty()
        val tailId = segments.lastOrNull().orEmpty()
        when (kind) {
            "album" -> {
                if (tailId.isNotBlank()) navigateTo("/album/$tailId")
            }
            "playlist" -> {
                if (tailId.isNotBlank()) navigateTo("/playlist/$tailId")
            }
            "artist" -> {
                if (tailId.isNotBlank()) navigateTo("/artist/$tailId")
            }
            "station" -> {
                if (tailId.isNotBlank()) playStation(tailId)
            }
            "curator" -> {
                if (tailId.isNotBlank()) navigateTo("/curator/$tailId")
            }
            "song" -> {
                if (tailId.isNotBlank()) navigateTo("/song/$tailId")
            }
            "profile" -> {
                if (tailId.isNotBlank()) navigateTo("/profile/$tailId")
            }
            "search" -> {
                val term = uri.getQueryParameter("term").orEmpty()
                selectTab(NavTab.Search)
                if (term.isNotBlank()) submitSearch(term)
            }
        }
    }

    fun savePlaybackState() {
        AmuseicEngineNative.dispatchCommand("""{"type":"savePlaybackState"}""")
    }

    fun selectTab(tab: NavTab) {
        var targetRoute = tab.route
        _uiState.update { state ->
            val existingStack = state.tabStacks[tab].orEmpty().ifEmpty { listOf(tab.route) }
            val nextStack = if (tab == state.currentTab && existingStack.size > 1) {
                // Re-tapping active tab pops to its root.
                listOf(tab.route)
            } else {
                existingStack
            }
            targetRoute = nextStack.last()
            val nextTabStacks = state.tabStacks + (tab to nextStack)
            state.copy(
                currentTab = tab,
                currentRoute = targetRoute,
                backStack = nextStack.dropLast(1),
                tabStacks = nextTabStacks,
                activeSearchRoute = if (tab == NavTab.Search && state.searchQuery.isNotBlank()) {
                    state.activeSearchRoute
                } else {
                    null
                },
            )
        }
        loadRoute(targetRoute)
    }

    fun navigateTo(path: String) {
        val clean = path.trim()
        if (clean.isEmpty()) return
        val normalized = clean.substringBefore("?").trimEnd('/')
        if (ROOT_TAB_ROUTES.contains(normalized)) {
            val rootTab = tabForRoute(normalized)
            if (rootTab != null) {
                selectTab(rootTab)
                return
            }
        }
        _uiState.update { state ->
            if (state.currentRoute == clean) return@update state
            val activeStack = state.tabStacks[state.currentTab].orEmpty().ifEmpty { listOf(state.currentTab.route) }
            val nextStack = (activeStack + clean).takeLast(25)
            state.copy(
                currentRoute = clean,
                backStack = nextStack.dropLast(1),
                tabStacks = state.tabStacks + (state.currentTab to nextStack),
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
        val activeStack = current.tabStacks[current.currentTab].orEmpty()
        if (activeStack.size <= 1) return
        val nextStack = activeStack.dropLast(1)
        val prev = nextStack.last()
        _uiState.update { state ->
            state.copy(
                currentRoute = prev,
                backStack = nextStack.dropLast(1),
                tabStacks = state.tabStacks + (state.currentTab to nextStack),
            )
        }
        if (!_uiState.value.pages.containsKey(prev)) {
            loadRoute(prev)
        }
    }

    fun refreshCurrentRoute() {
        loadRoute(_uiState.value.effectiveRoute, force = true)
    }

    fun prefetchRoute(path: String) {
        loadRoute(path)
    }

    fun setSearchActive(active: Boolean) {
        _uiState.update { state ->
            state.copy(
                isSearchActive = active,
                activeSearchRoute = if (!active) null else state.activeSearchRoute,
            )
        }
    }

    fun exitSearch() {
        searchJob?.cancel()
        suggestionsJob?.cancel()
        _uiState.update {
            it.copy(
                searchQuery = "",
                isSearchActive = false,
                activeSearchRoute = null,
                searchSuggestions = emptyList(),
            )
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update {
            it.copy(
                searchQuery = query,
                isSearchActive = true,
                activeSearchRoute = null,
            )
        }
        searchJob?.cancel()
        suggestionsJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(activeSearchRoute = null, searchSuggestions = emptyList()) }
            return
        }
        fetchSearchSuggestionsDebounced(query.trim(), _uiState.value.searchScope)
    }

    private fun fetchSearchSuggestionsDebounced(trimmed: String, scope: String) {
        suggestionsJob?.cancel()
        suggestionsJob = viewModelScope.launch {
            delay(160L)
            val list = withContext(Dispatchers.IO) {
                val raw = AmuseicEngineNative.searchSuggestionsJson(trimmed, scope)
                runCatching {
                    json.parseToJsonElement(raw).jsonArray.mapNotNull { el ->
                        when (el) {
                            is JsonObject -> {
                                val title = el.str("title")
                                if (title.isBlank()) null
                                else SearchSuggestionUi(
                                    kind = el.str("kind").ifEmpty { "term" },
                                    id = el.str("id"),
                                    title = title,
                                    subtitle = el.str("subtitle"),
                                    artworkUrl = resolveArtworkUrl(el.str("artwork_url"), 160),
                                    route = el.str("route"),
                                    searchTerm = el.str("search_term").ifEmpty { title },
                                    isExplicit = el.bool("is_explicit"),
                                )
                            }
                            else -> el.jsonPrimitive.contentOrNull
                                ?.takeIf { it.isNotBlank() }
                                ?.let { SearchSuggestionUi(kind = "term", title = it, searchTerm = it) }
                        }
                    }.take(15)
                }.getOrDefault(emptyList())
            }
            _uiState.update { state ->
                if (state.activeSearchRoute == null && state.searchQuery.trim() == trimmed) {
                    state.copy(searchSuggestions = list)
                } else {
                    state
                }
            }
        }
    }

    fun selectSearchSuggestion(item: SearchSuggestionUi) {
        if (item.kind == "term" || item.route.isBlank()) {
            val term = item.searchTerm.ifBlank { item.title }
            _uiState.update { it.copy(searchQuery = term, isSearchActive = true) }
            submitSearch(term)
            return
        }
        val fromLib = _uiState.value.searchScope == "library" || item.kind.startsWith("library-")
        val routePath = if (item.kind == "stations" && item.id.isNotBlank()) {
            "/station/${item.id}"
        } else {
            item.route
        }
        addRecentSearchItem(
            RecentSearchItemUi(
                key = if (routePath.isNotBlank()) "route:$routePath" else "item:${item.kind}:${item.title.lowercase()}",
                kind = item.kind,
                title = item.title,
                subtitle = formatRecentSubtitle(item.kind, item.subtitle),
                artworkUrl = item.artworkUrl,
                routePath = routePath,
                isExplicit = item.isExplicit,
                fromLibrary = fromLib,
            ),
            dropMatchingTerm = true,
        )
        if (item.kind == "stations" && item.id.isNotBlank()) {
            playStation(item.id, item.title)
            return
        }
        navigateTo(item.route)
    }

    fun submitSearch(query: String = _uiState.value.searchQuery) {
        searchJob?.cancel()
        suggestionsJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(activeSearchRoute = null, searchSuggestions = emptyList()) }
            return
        }
        val isLib = _uiState.value.searchScope == "library"
        addRecentSearchItem(
            RecentSearchItemUi(
                key = "term:${trimmed.lowercase()}",
                kind = "term",
                title = trimmed,
                subtitle = "",
                fromLibrary = isLib,
            ),
            dropMatchingTerm = false,
        )
        val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
        val route = if (isLib) {
            "/search?term=$encoded&scope=library"
        } else {
            "/search?term=$encoded"
        }
        _uiState.update {
            it.copy(
                searchQuery = trimmed,
                isSearchActive = true,
                activeSearchRoute = route,
                searchSuggestions = emptyList(),
            )
        }
        loadRoute(route, force = true)
    }

    fun recordRecentSearchLockup(item: LockupUi) {
        if (item.title.isBlank()) return
        val fromLib = _uiState.value.searchScope == "library" ||
            item.kind.startsWith("library-") ||
            item.routePath.startsWith("/library/")
        val routePath = when {
            item.routePath.isNotBlank() -> item.routePath
            item.kind == "stations" && item.id.isNotBlank() -> "/station/${item.id}"
            else -> ""
        }
        val key = if (routePath.isNotBlank()) {
            "route:$routePath"
        } else {
            "item:${item.kind}:${item.title.lowercase()}"
        }
        addRecentSearchItem(
            RecentSearchItemUi(
                key = key,
                kind = item.kind.ifEmpty { "albums" },
                title = item.title,
                subtitle = formatRecentSubtitle(item.kind, item.subtitle),
                artworkUrl = item.artworkUrl,
                routePath = routePath,
                isExplicit = item.isExplicit,
                fromLibrary = fromLib,
            ),
            dropMatchingTerm = true,
        )
    }

    fun recordRecentSearchTrack(track: TrackUi) {
        if (track.title.isBlank()) return
        val fromLib = _uiState.value.searchScope == "library" ||
            track.kind.startsWith("library-") ||
            track.inLibrary
        val payload = trackToJson(track)
        val kind = track.kind.ifEmpty { "songs" }
        val idPart = track.id.ifBlank { track.title.lowercase() }
        val routePath = track.albumId.takeIf { it.isNotBlank() }?.let { "/album/$it" }.orEmpty()
        addRecentSearchItem(
            RecentSearchItemUi(
                key = "play:$kind:$idPart",
                kind = kind,
                title = track.title,
                subtitle = formatRecentSubtitle(kind, track.artist),
                artworkUrl = track.artworkUrl,
                routePath = routePath,
                playPayload = payload,
                isExplicit = track.isExplicit,
                fromLibrary = fromLib,
            ),
            dropMatchingTerm = true,
        )
    }

    fun activateRecentSearchItem(item: RecentSearchItemUi) {
        // Bump activated item to the top of recent history.
        addRecentSearchItem(item, dropMatchingTerm = false)
        if (item.playPayload != null) {
            val track = parseTrack(item.playPayload)
            if (track != null) {
                playTrack(track)
                return
            }
        }
        if (item.kind == "stations" && item.routePath.startsWith("/station/")) {
            val stationId = item.routePath.removePrefix("/station/").substringBefore("?")
            if (stationId.isNotBlank()) {
                playStation(stationId, item.title)
                return
            }
        }
        if (item.routePath.isNotBlank()) {
            navigateTo(item.routePath)
            return
        }
        if (item.fromLibrary && _uiState.value.searchScope != "library") {
            _uiState.update { it.copy(searchScope = "library") }
        }
        submitSearch(item.title)
    }

    fun removeRecentSearchItem(key: String) {
        val next = _uiState.value.recentSearchItems.filterNot { it.key == key }
        _uiState.update { it.copy(recentSearchItems = next) }
        persistSearchHistory(next)
    }

    fun clearRecentSearches() {
        _uiState.update { it.copy(recentSearchItems = emptyList()) }
        persistSearchHistory(emptyList())
        val payload = buildJsonObject {
            put("type", "setRecentSearches")
            put("searches", buildJsonArray { })
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    private fun addRecentSearchItem(entry: RecentSearchItemUi, dropMatchingTerm: Boolean) {
        val curQuery = _uiState.value.searchQuery.trim()
        val filtered = _uiState.value.recentSearchItems.filterNot { existing ->
            if (existing.key == entry.key) return@filterNot true
            if (dropMatchingTerm && existing.kind == "term") {
                existing.title.equals(curQuery, ignoreCase = true) ||
                    existing.title.equals(entry.title, ignoreCase = true)
            } else {
                false
            }
        }
        val next = (listOf(entry) + filtered).take(16)
        _uiState.update { it.copy(recentSearchItems = next) }
        persistSearchHistory(next)
    }

    private fun persistSearchHistory(items: List<RecentSearchItemUi>) {
        val historyJson = serializeRecentSearchHistoryJson(items)
        uiPrefs.edit().putString("search_history_json", historyJson).apply()
        val payload = buildJsonObject {
            put("type", "saveSearchHistory")
            put("history_json", historyJson)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    private fun formatRecentSubtitle(kind: String, rawSub: String): String {
        val label = when (kind) {
            "songs", "library-songs" -> "Song"
            "music-videos" -> "Music Video"
            "albums", "library-albums" -> "Album"
            "playlists", "library-playlists" -> "Playlist"
            "artists", "library-artists" -> "Artist"
            "stations" -> "Station"
            "curators" -> "Curator"
            "radio-shows" -> "Radio Show"
            else -> ""
        }
        if (label.isEmpty()) return rawSub
        if (rawSub.isBlank()) return label
        if (rawSub.equals(label, ignoreCase = true) || rawSub.startsWith("$label ·", ignoreCase = true)) {
            return rawSub
        }
        return "$label · $rawSub"
    }

    private fun serializeRecentSearchHistoryJson(items: List<RecentSearchItemUi>): String =
        buildJsonArray {
            for (item in items) {
                add(
                    buildJsonObject {
                        put("key", item.key)
                        put("kind", item.kind)
                        put("title", item.title)
                        put("subtitle", item.subtitle)
                        put("artwork_url", item.artworkUrl)
                        put("route_path", item.routePath)
                        if (item.playPayload != null) {
                            put("play_payload", item.playPayload)
                        }
                        put("is_explicit", item.isExplicit)
                        put("from_library", item.fromLibrary)
                    },
                )
            }
        }.toString()

    private fun parseRecentSearchHistoryJson(raw: String): List<RecentSearchItemUi> {
        if (raw.isBlank() || raw.trim() == "[]") return emptyList()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val title = obj.str("title")
                if (title.isBlank()) return@mapNotNull null
                val kind = obj.str("kind").ifEmpty { "term" }
                val routePath = obj.str("route_path")
                val key = obj.str("key").ifEmpty {
                    if (routePath.isNotBlank()) "route:$routePath" else "$kind:${title.lowercase()}"
                }
                RecentSearchItemUi(
                    key = key,
                    kind = kind,
                    title = title,
                    subtitle = obj.str("subtitle"),
                    artworkUrl = resolveArtworkUrl(obj.str("artwork_url"), 160),
                    routePath = routePath,
                    playPayload = obj["play_payload"] as? JsonObject,
                    isExplicit = obj.bool("is_explicit"),
                    fromLibrary = obj.bool("from_library"),
                )
            }.take(16)
        }.getOrDefault(emptyList())
    }

    fun applyChartFilter(kind: String, genreId: String) {
        val params = buildList {
            if (kind.isNotBlank()) add("kind=${URLEncoder.encode(kind, StandardCharsets.UTF_8.name())}")
            if (genreId.isNotBlank()) add("genreId=${URLEncoder.encode(genreId, StandardCharsets.UTF_8.name())}")
        }
        val route = if (params.isEmpty()) "/charts" else "/charts?${params.joinToString("&")}"
        navigateTo(route)
    }

    fun applyConcertFilter(geoHash: String, locName: String, datePreset: String, genreId: String) {
        val params = buildList {
            if (geoHash.isNotBlank()) add("geo=${URLEncoder.encode(geoHash, StandardCharsets.UTF_8.name())}")
            if (locName.isNotBlank()) add("loc=${URLEncoder.encode(locName, StandardCharsets.UTF_8.name())}")
            if (datePreset.isNotBlank() && datePreset != "all") {
                add("date=${URLEncoder.encode(datePreset, StandardCharsets.UTF_8.name())}")
            }
            if (genreId.isNotBlank()) add("genre=${URLEncoder.encode(genreId, StandardCharsets.UTF_8.name())}")
        }
        val route = if (params.isEmpty()) "/concerts" else "/concerts?${params.joinToString("&")}"
        navigateTo(route)
    }

    fun setSearchScope(scope: String) {
        val normalized = if (scope == "library") "library" else "apple_music"
        val prev = _uiState.value
        _uiState.update { it.copy(searchScope = normalized) }
        if (prev.activeSearchRoute != null && prev.searchQuery.isNotBlank()) {
            submitSearch(prev.searchQuery)
        } else if (prev.searchQuery.isNotBlank()) {
            fetchSearchSuggestionsDebounced(prev.searchQuery.trim(), normalized)
        }
    }

    fun playTrack(track: TrackUi, contextQueue: List<TrackUi> = emptyList()) {
        suppressVideoUntilInactive = false
        seekGraceUntilMs = 0L
        val nextQueue = if (contextQueue.isNotEmpty()) contextQueue else listOf(track)
        val startIdx = nextQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        val trackIsVideo = isMusicVideoKind(track.kind)
        dispatchPlayTracks(nextQueue, startIdx, shuffled = false)
        _uiState.update { state ->
            val existing = state.nowPlaying
            val sameTrack = existing?.track?.id == track.id
            state.copy(
                queue = nextQueue,
                nowPlaying = (existing ?: NowPlayingUi(
                    track = track,
                    showTranslation = state.settings.lyricsShowTranslation,
                    showTransliteration = state.settings.lyricsShowTransliteration,
                )).copy(
                    track = track,
                    isPlaying = false,
                    isLoading = true,
                    positionMs = 0L,
                    isExpanded = if (trackIsVideo) false else (existing?.isExpanded ?: false),
                    lyricsSongId = if (sameTrack) existing.lyricsSongId else "",
                    lyricsLoading = if (sameTrack) existing.lyricsLoading else true,
                    lyricsSynced = if (sameTrack) existing.lyricsSynced else false,
                    hasTranslations = if (sameTrack) existing.hasTranslations else false,
                    hasTransliterations = if (sameTrack) existing.hasTransliterations else false,
                    lyricsProvider = if (sameTrack) existing.lyricsProvider else "",
                    lyricsSource = if (sameTrack) existing.lyricsSource else "",
                    lyricsSourceUrl = if (sameTrack) existing.lyricsSourceUrl else "",
                    lyricsCurator = if (sameTrack) existing.lyricsCurator else "",
                    lyricsCuratorUrl = if (sameTrack) existing.lyricsCuratorUrl else "",
                    lyricsSongwriters = if (sameTrack) existing.lyricsSongwriters else emptyList(),
                    lyricsLines = if (sameTrack) existing.lyricsLines else emptyList(),
                    youlyPayloadJson = if (sameTrack) existing.youlyPayloadJson else "",
                    squareVideoUrl = if (sameTrack) existing.squareVideoUrl else "",
                    tallVideoUrl = if (sameTrack) existing.tallVideoUrl else "",
                    heroArtworkUrl = if (sameTrack) existing.heroArtworkUrl else "",
                    isVideo = trackIsVideo,
                    videoUrl = if (sameTrack && trackIsVideo) existing.videoUrl else "",
                    videoSubtitlesJson = if (sameTrack && trackIsVideo) existing.videoSubtitlesJson else "",
                    videoAudioTracksJson = if (sameTrack && trackIsVideo) existing.videoAudioTracksJson else "",
                ),
            )
        }
    }

    fun playAll(tracks: List<TrackUi>) {
        suppressVideoUntilInactive = false
        seekGraceUntilMs = 0L
        val firstIdx = tracks.indexOfFirst { !it.isUnavailable }
        if (firstIdx < 0) return
        val firstPlayable = tracks[firstIdx]
        val firstIsVideo = isMusicVideoKind(firstPlayable.kind)
        dispatchPlayTracks(tracks, firstIdx, shuffled = false)
        _uiState.update { state ->
            val existing = state.nowPlaying
            val sameTrack = existing?.track?.id == firstPlayable.id
            state.copy(
                queue = tracks,
                nowPlaying = (existing ?: NowPlayingUi(
                    track = firstPlayable,
                    showTranslation = state.settings.lyricsShowTranslation,
                    showTransliteration = state.settings.lyricsShowTransliteration,
                )).copy(
                    track = firstPlayable,
                    isPlaying = false,
                    isLoading = true,
                    positionMs = 0L,
                    shuffleEnabled = false,
                    isExpanded = if (firstIsVideo) false else (existing?.isExpanded ?: false),
                    lyricsSongId = if (sameTrack) existing.lyricsSongId else "",
                    lyricsLoading = if (sameTrack) existing.lyricsLoading else true,
                    lyricsSynced = if (sameTrack) existing.lyricsSynced else false,
                    hasTranslations = if (sameTrack) existing.hasTranslations else false,
                    hasTransliterations = if (sameTrack) existing.hasTransliterations else false,
                    lyricsProvider = if (sameTrack) existing.lyricsProvider else "",
                    lyricsSource = if (sameTrack) existing.lyricsSource else "",
                    lyricsSourceUrl = if (sameTrack) existing.lyricsSourceUrl else "",
                    lyricsCurator = if (sameTrack) existing.lyricsCurator else "",
                    lyricsCuratorUrl = if (sameTrack) existing.lyricsCuratorUrl else "",
                    lyricsSongwriters = if (sameTrack) existing.lyricsSongwriters else emptyList(),
                    lyricsLines = if (sameTrack) existing.lyricsLines else emptyList(),
                    youlyPayloadJson = if (sameTrack) existing.youlyPayloadJson else "",
                    squareVideoUrl = if (sameTrack) existing.squareVideoUrl else "",
                    tallVideoUrl = if (sameTrack) existing.tallVideoUrl else "",
                    heroArtworkUrl = if (sameTrack) existing.heroArtworkUrl else "",
                    isVideo = firstIsVideo,
                    videoUrl = if (sameTrack && firstIsVideo) existing.videoUrl else "",
                    videoSubtitlesJson = if (sameTrack && firstIsVideo) existing.videoSubtitlesJson else "",
                    videoAudioTracksJson = if (sameTrack && firstIsVideo) existing.videoAudioTracksJson else "",
                ),
            )
        }
    }

    fun playShuffled(tracks: List<TrackUi>) {
        seekGraceUntilMs = 0L
        val playable = tracks.filter { !it.isUnavailable }
        if (playable.isEmpty()) return
        val first = playable.first()
        dispatchPlayTracks(playable, startIndex = 0, shuffled = true)
        _uiState.update { state ->
            val existing = state.nowPlaying
            val sameTrack = existing?.track?.id == first.id
            state.copy(
                queue = playable,
                nowPlaying = (existing ?: NowPlayingUi(
                    track = first,
                    showTranslation = state.settings.lyricsShowTranslation,
                    showTransliteration = state.settings.lyricsShowTransliteration,
                )).copy(
                    track = first,
                    isPlaying = false,
                    isLoading = true,
                    positionMs = 0L,
                    shuffleEnabled = true,
                    lyricsSongId = if (sameTrack) existing.lyricsSongId else "",
                    lyricsLoading = if (sameTrack) existing.lyricsLoading else true,
                    lyricsSynced = if (sameTrack) existing.lyricsSynced else false,
                    hasTranslations = if (sameTrack) existing.hasTranslations else false,
                    hasTransliterations = if (sameTrack) existing.hasTransliterations else false,
                    lyricsProvider = if (sameTrack) existing.lyricsProvider else "",
                    lyricsSource = if (sameTrack) existing.lyricsSource else "",
                    lyricsSourceUrl = if (sameTrack) existing.lyricsSourceUrl else "",
                    lyricsCurator = if (sameTrack) existing.lyricsCurator else "",
                    lyricsCuratorUrl = if (sameTrack) existing.lyricsCuratorUrl else "",
                    lyricsSongwriters = if (sameTrack) existing.lyricsSongwriters else emptyList(),
                    lyricsLines = if (sameTrack) existing.lyricsLines else emptyList(),
                    youlyPayloadJson = if (sameTrack) existing.youlyPayloadJson else "",
                    squareVideoUrl = if (sameTrack) existing.squareVideoUrl else "",
                    tallVideoUrl = if (sameTrack) existing.tallVideoUrl else "",
                    heroArtworkUrl = if (sameTrack) existing.heroArtworkUrl else "",
                ),
            )
        }
    }

    fun playQueueIndex(index: Int) {
        if (index < 0) return
        suppressVideoUntilInactive = false
        seekGraceUntilMs = 0L
        val targetTrack = _uiState.value.queue.getOrNull(index)
        _positionMs.value = 0L
        AmuseicEngineNative.dispatchCommand("""{"type":"playQueueIndex","index":$index}""")
        if (targetTrack != null) {
            val trackIsVideo = isMusicVideoKind(targetTrack.kind)
            _uiState.update { state ->
                val existing = state.nowPlaying
                val sameTrack = existing?.track?.id == targetTrack.id
                state.copy(
                    nowPlaying = (existing ?: NowPlayingUi(
                        track = targetTrack,
                        showTranslation = state.settings.lyricsShowTranslation,
                        showTransliteration = state.settings.lyricsShowTransliteration,
                    )).copy(
                        track = targetTrack,
                        isPlaying = false,
                        isLoading = true,
                        positionMs = 0L,
                        isExpanded = if (trackIsVideo) false else (existing?.isExpanded ?: false),
                        lyricsSongId = if (sameTrack) existing.lyricsSongId else "",
                        lyricsLoading = if (sameTrack) existing.lyricsLoading else true,
                        lyricsSynced = if (sameTrack) existing.lyricsSynced else false,
                        hasTranslations = if (sameTrack) existing.hasTranslations else false,
                        hasTransliterations = if (sameTrack) existing.hasTransliterations else false,
                        lyricsProvider = if (sameTrack) existing.lyricsProvider else "",
                        lyricsSource = if (sameTrack) existing.lyricsSource else "",
                        lyricsSourceUrl = if (sameTrack) existing.lyricsSourceUrl else "",
                        lyricsCurator = if (sameTrack) existing.lyricsCurator else "",
                        lyricsCuratorUrl = if (sameTrack) existing.lyricsCuratorUrl else "",
                        lyricsSongwriters = if (sameTrack) existing.lyricsSongwriters else emptyList(),
                        lyricsLines = if (sameTrack) existing.lyricsLines else emptyList(),
                        youlyPayloadJson = if (sameTrack) existing.youlyPayloadJson else "",
                        squareVideoUrl = if (sameTrack) existing.squareVideoUrl else "",
                        tallVideoUrl = if (sameTrack) existing.tallVideoUrl else "",
                        heroArtworkUrl = if (sameTrack) existing.heroArtworkUrl else "",
                        isVideo = trackIsVideo,
                        videoUrl = if (sameTrack && trackIsVideo) existing.videoUrl else "",
                        videoSubtitlesJson = if (sameTrack && trackIsVideo) existing.videoSubtitlesJson else "",
                        videoAudioTracksJson = if (sameTrack && trackIsVideo) existing.videoAudioTracksJson else "",
                    ),
                )
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toSlot: Int) {
        if (fromIndex < 0 || toSlot < 0) return
        val payload = buildJsonObject {
            put("type", "moveQueueItems")
            put("indices", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(fromIndex)) })
            put("slot", toSlot)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun createStation(seedId: String, seedKind: String = "songs") {
        if (seedId.isBlank()) return
        val payload = buildJsonObject {
            put("type", "createStation")
            put("seed_id", seedId)
            put("seed_kind", seedKind.ifBlank { "songs" })
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        notifyMessage(if (ok) "Creating station…" else "Engine not loaded")
    }

    fun followProfile(profileId: String) {
        if (profileId.isBlank()) return
        _uiState.update { state ->
            val updatedPages = state.pages.mapValues { (_, page) ->
                if (page.resourceId == profileId || page.path.endsWith("/$profileId")) {
                    page.copy(followState = "following")
                } else {
                    page
                }
            }
            state.copy(pages = updatedPages)
        }
        val payload = buildJsonObject {
            put("type", "followProfile")
            put("profile_id", profileId)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun unfollowProfile(profileId: String) {
        if (profileId.isBlank()) return
        _uiState.update { state ->
            val updatedPages = state.pages.mapValues { (_, page) ->
                if (page.resourceId == profileId || page.path.endsWith("/$profileId")) {
                    page.copy(followState = "not_following")
                } else {
                    page
                }
            }
            state.copy(pages = updatedPages)
        }
        val payload = buildJsonObject {
            put("type", "unfollowProfile")
            put("profile_id", profileId)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun validateListenbrainzToken(token: String) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) {
            notifyMessage("Please enter a ListenBrainz token")
            return
        }
        val payload = buildJsonObject {
            put("type", "validateListenbrainzToken")
            put("token", trimmed)
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        if (ok) notifyMessage("Validating ListenBrainz token…")
    }

    fun disconnectListenbrainz() {
        AmuseicEngineNative.dispatchCommand("""{"type":"disconnectListenbrainz"}""")
    }

    fun startLastfmAuth(apiKey: String, apiSecret: String) {
        val k = apiKey.trim()
        val s = apiSecret.trim()
        if (k.isEmpty() || s.isEmpty()) {
            notifyMessage("Enter both Last.fm API Key and API Secret")
            return
        }
        val payload = buildJsonObject {
            put("type", "startLastfmAuth")
            put("api_key", k)
            put("api_secret", s)
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        if (ok) notifyMessage("Requesting Last.fm authorization…")
    }

    fun completeLastfmAuth(apiKey: String, apiSecret: String, token: String) {
        val payload = buildJsonObject {
            put("type", "completeLastfmAuth")
            put("api_key", apiKey.trim())
            put("api_secret", apiSecret.trim())
            put("token", token.trim())
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        if (ok) notifyMessage("Completing Last.fm authorization…")
    }

    fun disconnectLastfm() {
        _uiState.update { it.copy(lastfmPendingToken = "", lastfmAuthUrl = "") }
        AmuseicEngineNative.dispatchCommand("""{"type":"disconnectLastfm"}""")
    }

    fun clearLastfmPendingAuth() {
        _uiState.update { it.copy(lastfmPendingToken = "", lastfmAuthUrl = "") }
    }

    fun seekMs(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        seekGraceUntilMs = android.os.SystemClock.elapsedRealtime() + 450L
        _positionMs.value = clamped
        AmuseicEngineNative.dispatchCommand("""{"type":"seekMs","position_ms":$clamped}""")
        _uiState.update { state ->
            val current = state.nowPlaying ?: return@update state
            state.copy(nowPlaying = current.copy(positionMs = clamped))
        }
    }

    private fun dispatchPlayTracks(tracks: List<TrackUi>, startIndex: Int, shuffled: Boolean) {
        val arr = buildJsonArray {
            for (t in tracks) {
                add(trackToJson(t))
            }
        }
        val payload = buildJsonObject {
            put("type", "playTracks")
            put("tracks", arr)
            put("start_index", startIndex)
            put("shuffled", shuffled)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun artistRouteFor(track: TrackUi): String? {
        val catalog = track.artistCatalogId.trim()
        if (catalog.isNotEmpty()) return "/artist/$catalog"
        val id = track.artistId.trim()
        if (id.isEmpty()) return null
        return if (id.startsWith("r.") || id.startsWith("l.")) "/library/artist/$id" else "/artist/$id"
    }

    fun albumRouteFor(track: TrackUi): String? {
        val catalog = track.albumCatalogId.trim()
        if (catalog.isNotEmpty()) return "/album/$catalog"
        val id = track.albumId.trim()
        if (id.isEmpty()) return null
        return if (id.startsWith("l.") || id.startsWith("r.")) "/library/album/$id" else "/album/$id"
    }

    fun canNavigateToArtist(track: TrackUi): Boolean =
        artistRouteFor(track) != null ||
            track.catalogId.isNotBlank() ||
            track.id.isNotBlank() ||
            track.artist.isNotBlank()

    fun canNavigateToAlbum(track: TrackUi): Boolean =
        albumRouteFor(track) != null ||
            track.catalogId.isNotBlank() ||
            track.id.isNotBlank() ||
            track.album.isNotBlank()

    fun navigateToArtist(track: TrackUi) {
        val direct = artistRouteFor(track)
        if (direct != null) {
            setPlayerExpanded(false)
            navigateTo(direct)
            return
        }
        val catalogId = track.catalogId.trim()
        val trackId = track.id.trim()
        val artistName = track.artist.trim()
        when {
            catalogId.isNotEmpty() -> dispatchResolveTrackRoute(catalogId, "songs", "artist", artistName)
            trackId.isNotEmpty() -> dispatchResolveTrackRoute(trackId, track.kind.ifBlank { "songs" }, "artist", artistName)
            artistName.isNotEmpty() -> dispatchResolveArtistRoute(artistName)
        }
    }

    fun navigateToAlbum(track: TrackUi) {
        val direct = albumRouteFor(track)
        if (direct != null) {
            setPlayerExpanded(false)
            navigateTo(direct)
            return
        }
        val catalogId = track.catalogId.trim()
        val trackId = track.id.trim()
        val albumName = track.album.trim()
        when {
            catalogId.isNotEmpty() -> dispatchResolveTrackRoute(catalogId, "songs", "album", albumName)
            trackId.isNotEmpty() -> dispatchResolveTrackRoute(trackId, track.kind.ifBlank { "songs" }, "album", albumName)
            albumName.isNotEmpty() -> {
                setPlayerExpanded(false)
                selectTab(NavTab.Search)
                submitSearch(albumName)
            }
        }
    }

    private fun dispatchResolveTrackRoute(trackId: String, trackKind: String, target: String, fallbackTerm: String) {
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "resolveTrackRoute")
                put("track_id", trackId)
                put("track_kind", trackKind)
                put("target", target)
                put("fallback_term", fallbackTerm)
            }.toString(),
        )
    }

    private fun dispatchResolveArtistRoute(artistName: String) {
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "resolveArtistRoute")
                put("artist_name", artistName)
            }.toString(),
        )
    }

    fun resolveCatalogRoute(kind: String, id: String, name: String = "") {
        val cleanKind = kind.trim().lowercase()
        val cleanId = id.trim()
        if (cleanKind.isEmpty() || (cleanId.isEmpty() && name.isBlank())) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "resolveCatalogRoute")
                put("kind", cleanKind)
                put("id", cleanId)
                put("name", name.trim())
            }.toString(),
        )
    }

    private fun handleResolvedRoute(route: String) {
        val trimmed = route.trim()
        if (trimmed.isEmpty()) return
        setPlayerExpanded(false)
        if (trimmed.startsWith("/search?term=")) {
            val encoded = trimmed.removePrefix("/search?term=")
            val term = runCatching { java.net.URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded)
            selectTab(NavTab.Search)
            if (term.isNotBlank()) submitSearch(term)
            return
        }
        navigateTo(trimmed)
    }

    private fun trackToJson(track: TrackUi): JsonObject =
        track.rawJson ?: buildJsonObject {
            put("id", track.id)
            put("kind", track.kind)
            put("title", track.title)
            put("artist_name", track.artist)
            put("album_name", track.album)
            put("artwork_url", track.artworkUrl)
            put("duration_ms", track.durationMs)
            put("bg_color", track.bgColor)
            put("track_number", track.trackNumber)
            put("disc_number", track.discNumber)
            put("is_explicit", track.isExplicit)
            put("is_popular", track.isPopular)
            put("is_unavailable", track.isUnavailable)
            if (track.artistId.isNotBlank()) put("artist_id", track.artistId)
            if (track.albumId.isNotBlank()) put("album_id", track.albumId)
            if (track.artistCatalogId.isNotBlank()) put("artist_catalog_id", track.artistCatalogId)
            if (track.albumCatalogId.isNotBlank()) put("album_catalog_id", track.albumCatalogId)
            if (track.catalogId.isNotBlank()) put("catalog_id", track.catalogId)
        }

    fun playContainer(kind: String, id: String, shuffled: Boolean = false) {
        if (id.isBlank()) return
        suppressVideoUntilInactive = false
        seekGraceUntilMs = 0L
        val normalizedKind = if (kind.equals("music-video", ignoreCase = true)) "music-videos" else kind
        val payload = buildJsonObject {
            put("type", "playContainer")
            put("kind", normalizedKind.ifBlank { "playlists" })
            put("id", id)
            put("shuffled", shuffled)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun playMusicVideo(item: LockupUi) {
        val targetId = item.id.ifBlank { item.catalogId }
        if (targetId.isBlank()) return
        val normalizedKind = when {
            item.kind.equals("library-music-videos", ignoreCase = true) -> "library-music-videos"
            item.kind.equals("uploaded-videos", ignoreCase = true) -> "uploaded-videos"
            else -> "music-videos"
        }
        val placeholder = TrackUi(
            id = targetId,
            kind = normalizedKind,
            title = item.title,
            artist = item.subtitle,
            album = "",
            artworkUrl = item.artworkUrl,
            durationMs = 0L,
            catalogId = item.catalogId,
            isExplicit = item.isExplicit,
            isFavorited = item.isFavorited,
        )
        suppressVideoUntilInactive = false
        _uiState.update { state ->
            val existing = state.nowPlaying
            state.copy(
                nowPlaying = (existing ?: NowPlayingUi(
                    track = placeholder,
                    showTranslation = state.settings.lyricsShowTranslation,
                    showTransliteration = state.settings.lyricsShowTransliteration,
                )).copy(
                    track = placeholder,
                    isPlaying = false,
                    isLoading = true,
                    isExpanded = false,
                    positionMs = 0L,
                    isVideo = true,
                    videoUrl = "",
                    videoSubtitlesJson = "",
                    videoAudioTracksJson = "",
                ),
            )
        }
        playContainer(normalizedKind, targetId, shuffled = false)
    }

    fun playStation(stationId: String, title: String = "") {
        if (stationId.isBlank()) return
        playContainer("stations", stationId, false)
        notifyMessage(if (title.isNotBlank()) "Tuning in to $title…" else "Tuning in…")
    }

    fun loadLibrarySongsWindow(offset: Int, sortKey: String, ascending: Boolean) {
        val safeOffset = offset.coerceAtLeast(0)
        _uiState.update {
            it.copy(
                librarySongsSortKey = sortKey,
                librarySongsSortAsc = ascending,
                librarySongsLoadingMore = true,
            )
        }
        val payload = buildJsonObject {
            put("type", "loadLibrarySongsWindow")
            put("offset", safeOffset)
            put("sort_key", sortKey)
            put("ascending", ascending)
        }.toString()
        if (!AmuseicEngineNative.dispatchCommand(payload)) {
            _uiState.update { it.copy(librarySongsLoadingMore = false) }
            notifyMessage("Engine not loaded")
        }
    }

    fun setMoreSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showMoreSheet = visible) }
    }

    fun setDetailMenuSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showDetailMenuSheet = visible) }
    }

    fun setEditPlaylistDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showEditPlaylistDialog = visible) }
    }

    fun openTrackMenu(track: TrackUi, editablePlaylistId: String? = null) {
        _uiState.update {
            it.copy(
                selectedTrackMenu = track,
                selectedTrackMenuPlaylistId = editablePlaylistId,
            )
        }
    }

    fun dismissTrackMenu() {
        _uiState.update {
            it.copy(
                selectedTrackMenu = null,
                selectedTrackMenuPlaylistId = null,
            )
        }
    }

    fun setNewPlaylistDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showNewPlaylistDialog = visible) }
    }

    fun openPlaylistPicker(track: TrackUi) {
        _uiState.update { it.copy(playlistPickerTrack = track) }
        loadRoute("/library/all-playlists")
    }

    fun dismissPlaylistPicker() {
        _uiState.update { it.copy(playlistPickerTrack = null) }
    }

    fun addToPlaylist(playlistId: String, track: TrackUi) {
        if (playlistId.isBlank() || track.id.isBlank()) return
        val payload = buildJsonObject {
            put("type", "addToPlaylist")
            put("playlist_id", playlistId)
            put("track_id", track.id)
            put("track_kind", track.kind.ifEmpty { "songs" })
        }.toString()
        _uiState.update { it.copy(playlistPickerTrack = null) }
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun updatePlaylist(playlistId: String, name: String, description: String, isPublic: Boolean) {
        if (playlistId.isBlank() || name.trim().isEmpty()) return
        val payload = buildJsonObject {
            put("type", "updatePlaylist")
            put("playlist_id", playlistId)
            put("name", name.trim())
            put("description", description.trim())
            put("is_public", isPublic)
        }.toString()
        _uiState.update { it.copy(showEditPlaylistDialog = false) }
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun openProfileEditor() {
        _uiState.update {
            it.copy(
                showEditProfileSheet = true,
                profileEditorLoading = true,
                profileEditorError = "",
            )
        }
        val payload = buildJsonObject {
            put("type", "loadSocialProfileEditor")
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun dismissProfileEditor() {
        _uiState.update {
            it.copy(
                showEditProfileSheet = false,
                profileEditorError = "",
            )
        }
    }

    fun saveSocialProfile(
        name: String,
        handle: String,
        isPrivate: Boolean,
        hideListeningTo: Boolean,
        sharedPlaylistIds: List<String>,
        avatarMode: String,
        avatarUri: Uri?,
    ) {
        if (name.trim().isEmpty()) {
            _uiState.update { it.copy(profileEditorError = "Display name is required.") }
            return
        }
        _uiState.update { it.copy(profileEditorSaving = true, profileEditorError = "") }
        viewModelScope.launch {
            val imagePath = if (avatarMode == "upload" && avatarUri != null) {
                copyUriToTempImageFile(avatarUri, "profile_avatar")
            } else {
                ""
            }
            if (avatarMode == "upload" && imagePath.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        profileEditorSaving = false,
                        profileEditorError = "Failed to read the selected profile photo.",
                    )
                }
                return@launch
            }
            val payload = buildJsonObject {
                put("type", "saveSocialProfile")
                put("name", name.trim())
                put("handle", handle.trim().trimStart('@'))
                put("is_private", isPrivate)
                put("hide_listening_to", hideListeningTo)
                put(
                    "shared_playlist_ids",
                    buildJsonArray {
                        sharedPlaylistIds.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) }
                    },
                )
                put("avatar_mode", avatarMode)
                put("avatar_image_path", imagePath.orEmpty())
            }.toString()
            AmuseicEngineNative.dispatchCommand(payload)
        }
    }

    fun uploadPlaylistArtwork(playlistId: String, playlistName: String, imageUri: Uri) {
        if (playlistId.isBlank()) return
        viewModelScope.launch {
            val imagePath = copyUriToTempImageFile(imageUri, "playlist_art")
            if (imagePath.isNullOrBlank()) {
                notifyMessage("Failed to read selected artwork image")
                return@launch
            }
            notifyMessage("Uploading playlist artwork…")
            val payload = buildJsonObject {
                put("type", "uploadPlaylistArtwork")
                put("playlist_id", playlistId)
                put("playlist_name", playlistName.trim())
                put("image_path", imagePath)
            }.toString()
            AmuseicEngineNative.dispatchCommand(payload)
        }
    }

    fun setPlaylistCoverRecipe(playlistId: String, playlistName: String, recipeId: Int, paletteJson: String) {
        if (playlistId.isBlank() || recipeId <= 0) return
        notifyMessage("Applying playlist cover…")
        val payload = buildJsonObject {
            put("type", "setPlaylistCoverRecipe")
            put("playlist_id", playlistId)
            put("playlist_name", playlistName.trim())
            put("recipe_id", recipeId)
            put("palette_json", paletteJson)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    private suspend fun copyUriToTempImageFile(uri: Uri, prefix: String): String? = withContext(Dispatchers.IO) {
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            return@withContext uri.path
        }
        runCatching {
            val app = getApplication<Application>()
            val resolver = app.contentResolver
            val mime = resolver.getType(uri).orEmpty()
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?.lowercase()
                ?.takeIf { it in setOf("jpg", "jpeg", "png", "webp") }
                ?: "jpg"
            val outDir = File(app.cacheDir, "amuseic_uploads").apply { mkdirs() }
            val outFile = File(outDir, "${prefix}_${System.currentTimeMillis()}.$ext")
            resolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            } ?: return@runCatching null
            outFile.absolutePath
        }.getOrNull()
    }

    fun deletePlaylist(playlistId: String) {
        if (playlistId.isBlank()) return
        val payload = buildJsonObject {
            put("type", "deletePlaylist")
            put("playlist_id", playlistId)
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        notifyMessage(if (ok) "Deleting playlist…" else "Engine not loaded")
    }

    fun removeFromPlaylist(playlistId: String, trackIds: List<String>) {
        if (playlistId.isBlank() || trackIds.isEmpty()) return
        val idSet = trackIds.toSet()
        _uiState.update { state ->
            val updatedPages = state.pages.mapValues { (_, page) ->
                if (page.resourceId == playlistId || page.path.endsWith("/$playlistId")) {
                    page.copy(tracks = page.tracks.filterNot { it.id in idSet })
                } else {
                    page
                }
            }
            state.copy(pages = updatedPages)
        }
        val payload = buildJsonObject {
            put("type", "removeFromPlaylist")
            put("playlist_id", playlistId)
            put("track_ids", buildJsonArray { trackIds.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun refreshPlaylistSuggestions(playlistId: String, existingTracks: List<TrackUi>) {
        if (playlistId.isBlank()) return
        val payload = buildJsonObject {
            put("type", "refreshPlaylistSuggestions")
            put("playlist_id", playlistId)
            put("existing_tracks", buildJsonArray { existingTracks.forEach { add(trackToJson(it)) } })
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun removeFromLibrary(kind: String, id: String) {
        if (id.isBlank()) return
        val payload = buildJsonObject {
            put("type", "removeFromLibrary")
            put("kind", kind.ifEmpty { "songs" })
            put("id", id)
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        notifyMessage(if (ok) "Removing from Library…" else "Engine not loaded")
    }

    fun downloadTracks(tracks: List<TrackUi>) {
        if (tracks.isEmpty()) return
        val arr = buildJsonArray {
            for (t in tracks) {
                add(trackToJson(t))
            }
        }
        val payload = buildJsonObject {
            put("type", "downloadTracks")
            put("tracks", arr)
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        notifyMessage(if (ok) "Downloading…" else "Engine not loaded")
    }

    fun removeOfflineDownloads(trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        val payload = buildJsonObject {
            put("type", "removeOfflineDownloads")
            put("track_ids", buildJsonArray { trackIds.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun clearSongCache() {
        val ok = AmuseicEngineNative.dispatchCommand("""{"type":"clearSongCache"}""")
        if (!ok) notifyMessage("Engine not loaded")
    }

    fun clearAllOfflineDownloads() {
        val ok = AmuseicEngineNative.dispatchCommand("""{"type":"clearAllOfflineDownloads"}""")
        if (!ok) notifyMessage("Engine not loaded")
    }

    fun resetSettingsDefaults() {
        val ok = AmuseicEngineNative.dispatchCommand("""{"type":"resetSettingsDefaults"}""")
        if (!ok) notifyMessage("Engine not loaded")
    }

    fun verifyOfflineLease() {
        val ok = AmuseicEngineNative.dispatchCommand("""{"type":"verifyOfflineLease"}""")
        if (!ok) notifyMessage("Engine not loaded")
    }

    fun clearHistory() {
        AmuseicEngineNative.dispatchCommand("""{"type":"clearHistory"}""")
        notifyMessage("Cleared listening history")
    }

    fun isTrackDownloaded(track: TrackUi): Boolean {
        val ids = _uiState.value.downloadedTrackIds
        return (track.id.isNotBlank() && track.id in ids) ||
            (track.catalogId.isNotBlank() && track.catalogId in ids)
    }

    fun setDynamicColor(enabled: Boolean) {
        uiPrefs.edit().putBoolean("dynamic_color", enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(dynamicColor = enabled)) }
    }

    fun setArtworkDynamicColor(enabled: Boolean) {
        uiPrefs.edit().putBoolean("artwork_dynamic_color", enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(artworkDynamicColor = enabled)) }
    }

    fun setAmbientPageTint(enabled: Boolean) {
        uiPrefs.edit().putBoolean("ambient_page_tint", enabled).apply()
        _uiState.update { it.copy(settings = it.settings.copy(ambientPageTint = enabled)) }
    }

    fun playNext(track: TrackUi) {
        val payload = buildJsonObject {
            put("type", "playNext")
            put("tracks", buildJsonArray { add(trackToJson(track)) })
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        notifyMessage(if (ok) "Playing next" else "Engine not loaded")
    }

    fun playLater(track: TrackUi) {
        val payload = buildJsonObject {
            put("type", "playLater")
            put("tracks", buildJsonArray { add(trackToJson(track)) })
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        notifyMessage(if (ok) "Added to queue" else "Engine not loaded")
    }

    fun playNextBatch(tracks: List<TrackUi>) {
        if (tracks.isEmpty()) return
        val payload = buildJsonObject {
            put("type", "playNext")
            put("tracks", buildJsonArray { tracks.forEach { add(trackToJson(it)) } })
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        notifyMessage(if (ok) "Playing ${tracks.size} next" else "Engine not loaded")
    }

    fun playLaterBatch(tracks: List<TrackUi>) {
        if (tracks.isEmpty()) return
        val payload = buildJsonObject {
            put("type", "playLater")
            put("tracks", buildJsonArray { tracks.forEach { add(trackToJson(it)) } })
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        notifyMessage(if (ok) "Added ${tracks.size} to queue" else "Engine not loaded")
    }

    fun removeQueueItem(index: Int) {
        if (index < 0) return
        AmuseicEngineNative.dispatchCommand("""{"type":"removeQueueItem","index":$index}""")
    }

    fun clearQueue() {
        AmuseicEngineNative.dispatchCommand("""{"type":"clearQueue"}""")
        notifyMessage("Cleared upcoming queue")
    }

    fun loadPins() {
        AmuseicEngineNative.dispatchCommand("""{"type":"getPins"}""")
    }

    fun togglePin(id: String) {
        if (id.isBlank()) return
        val isPinned = _uiState.value.pins.any { it.id == id }
        val payload = buildJsonObject {
            put("type", if (isPinned) "removePin" else "addPin")
            put("id", id)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun movePin(id: String, afterId: String = "") {
        if (id.isBlank()) return
        val payload = buildJsonObject {
            put("type", "movePin")
            put("id", id)
            put("after_id", afterId)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun updatePinAction(id: String, action: String) {
        if (id.isBlank() || action.isBlank()) return
        val payload = buildJsonObject {
            put("type", "updatePinAction")
            put("id", id)
            put("action", action)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun dismissMaxPinsDialog() {
        _uiState.update { it.copy(showMaxPinsDialog = false) }
    }

    fun setNewFolderDialogVisible(visible: Boolean) {
        _uiState.update { it.copy(showNewFolderDialog = visible) }
    }

    fun openArtistBio(title: String, bio: String) {
        if (bio.isBlank()) return
        _uiState.update { it.copy(artistBioModalTitle = title, artistBioModalBody = bio) }
    }

    fun dismissArtistBio() {
        _uiState.update { it.copy(artistBioModalTitle = "", artistBioModalBody = "") }
    }

    fun suggestLess(kind: String, id: String, suggestLess: Boolean = true) {
        if (id.isBlank()) return
        val payload = buildJsonObject {
            put("type", "setSuggestLess")
            put("kind", kind.ifEmpty { "songs" })
            put("id", id)
            put("suggest_less", suggestLess)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun createPlaylistFolder(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        _uiState.update { it.copy(showNewFolderDialog = false) }
        val payload = buildJsonObject {
            put("type", "createPlaylistFolder")
            put("name", trimmed)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun movePlaylistToFolder(playlistId: String, folderId: String) {
        if (playlistId.isBlank() || folderId.isBlank()) return
        val payload = buildJsonObject {
            put("type", "movePlaylistToFolder")
            put("playlist_id", playlistId)
            put("folder_id", folderId)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun reorderPlaylistTracks(playlistId: String, tracks: List<TrackUi>) {
        if (playlistId.isBlank() || tracks.isEmpty()) return
        val payload = buildJsonObject {
            put("type", "reorderPlaylistTracks")
            put("playlist_id", playlistId)
            put(
                "tracks",
                buildJsonArray {
                    tracks.forEach { t ->
                        add(
                            buildJsonObject {
                                put("id", t.id)
                                put("kind", t.kind.ifBlank { "songs" })
                            },
                        )
                    }
                },
            )
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun openCollaborationSheet(playlistId: String, playlistName: String, inviteUrl: String = "") {
        _uiState.update {
            it.copy(
                collabSheetPlaylistId = playlistId,
                collabSheetPlaylistName = playlistName,
                collabInviteUrl = inviteUrl,
                collabError = "",
            )
        }
    }

    fun closeCollaborationSheet() {
        _uiState.update { it.copy(collabSheetPlaylistId = null, collabBusy = false, collabError = "") }
    }

    fun startPlaylistCollaboration(playlistId: String, playlistName: String, requireApproval: Boolean) {
        if (playlistId.isBlank()) return
        _uiState.update { it.copy(collabBusy = true, collabError = "") }
        val payload = buildJsonObject {
            put("type", "startPlaylistCollaboration")
            put("playlist_id", playlistId)
            put("playlist_name", playlistName)
            put("require_approval", requireApproval)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun endPlaylistCollaboration(playlistId: String, playlistName: String) {
        if (playlistId.isBlank()) return
        _uiState.update { it.copy(collabBusy = true, collabError = "") }
        val payload = buildJsonObject {
            put("type", "endPlaylistCollaboration")
            put("playlist_id", playlistId)
            put("playlist_name", playlistName)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun joinPlaylistCollaboration(playlistId: String, inviteUrl: String) {
        if (playlistId.isBlank() && inviteUrl.isBlank()) return
        _uiState.update { it.copy(collabBusy = true, collabError = "") }
        val payload = buildJsonObject {
            put("type", "joinPlaylistCollaboration")
            put("playlist_id", playlistId)
            put("invite_url", inviteUrl.trim())
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun leavePlaylistCollaboration(playlistId: String) {
        if (playlistId.isBlank()) return
        _uiState.update { it.copy(collabBusy = true, collabError = "") }
        val payload = buildJsonObject {
            put("type", "leavePlaylistCollaboration")
            put("playlist_id", playlistId)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun removePlaylistCollaborator(playlistId: String, socialProfileId: String) {
        if (playlistId.isBlank() || socialProfileId.isBlank()) return
        _uiState.update { it.copy(collabBusy = true, collabError = "") }
        val payload = buildJsonObject {
            put("type", "removePlaylistCollaborator")
            put("playlist_id", playlistId)
            put("social_profile_id", socialProfileId)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun approvePlaylistCollaborator(playlistId: String, socialProfileId: String, approve: Boolean) {
        if (playlistId.isBlank() || socialProfileId.isBlank()) return
        _uiState.update { it.copy(collabBusy = true, collabError = "") }
        val payload = buildJsonObject {
            put("type", "approvePlaylistCollaborator")
            put("playlist_id", playlistId)
            put("social_profile_id", socialProfileId)
            put("approve", approve)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun changePlaylistInviteType(playlistId: String, playlistName: String, requireApproval: Boolean) {
        if (playlistId.isBlank()) return
        _uiState.update { it.copy(collabBusy = true, collabError = "") }
        val payload = buildJsonObject {
            put("type", "changePlaylistInviteType")
            put("playlist_id", playlistId)
            put("playlist_name", playlistName)
            put("require_approval", requireApproval)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun resetPlaylistInviteLink(playlistId: String) {
        if (playlistId.isBlank()) return
        _uiState.update { it.copy(collabBusy = true, collabError = "") }
        val payload = buildJsonObject {
            put("type", "resetPlaylistInviteLink")
            put("playlist_id", playlistId)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun reactToPlaylistTrack(playlistId: String, trackId: String, emoji: String) {
        if (playlistId.isBlank() || trackId.isBlank() || emoji.isBlank()) return
        val payload = buildJsonObject {
            put("type", "reactToPlaylistTrack")
            put("playlist_id", playlistId)
            put("track_id", trackId)
            put("emoji", emoji)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun setFindFriendsSheetVisible(visible: Boolean) {
        _uiState.update {
            it.copy(
                showFindFriendsSheet = visible,
                socialSearchQuery = if (!visible) "" else it.socialSearchQuery,
                socialSearchResults = if (!visible) emptyList() else it.socialSearchResults,
                socialSearchLoading = false,
            )
        }
    }

    fun searchSocialProfiles(query: String) {
        val q = query.trim()
        _uiState.update { it.copy(socialSearchQuery = query, socialSearchLoading = q.isNotEmpty()) }
        val payload = buildJsonObject {
            put("type", "searchSocialProfiles")
            put("query", q)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun cancelFollowRequest(profileId: String) {
        if (profileId.isBlank()) return
        AmuseicEngineNative.dispatchCommand(buildJsonObject { put("type", "cancelFollowRequest"); put("profile_id", profileId) }.toString())
    }

    fun acceptFollowRequest(profileId: String) {
        if (profileId.isBlank()) return
        AmuseicEngineNative.dispatchCommand(buildJsonObject { put("type", "acceptFollowRequest"); put("profile_id", profileId) }.toString())
    }

    fun rejectFollowRequest(profileId: String) {
        if (profileId.isBlank()) return
        AmuseicEngineNative.dispatchCommand(buildJsonObject { put("type", "rejectFollowRequest"); put("profile_id", profileId) }.toString())
    }

    fun blockSocialProfile(profileId: String, block: Boolean) {
        if (profileId.isBlank()) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "blockSocialProfile")
                put("profile_id", profileId)
                put("block", block)
            }.toString(),
        )
    }

    fun acceptAllFollowRequests() {
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject { put("type", "acceptAllFollowRequests") }.toString(),
        )
    }

    fun removeFollower(profileId: String) {
        if (profileId.isBlank()) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "removeFollower")
                put("profile_id", profileId)
            }.toString(),
        )
    }

    fun removeRecommendedFriend(profileId: String) {
        if (profileId.isBlank()) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "removeRecommendedFriend")
                put("profile_id", profileId)
            }.toString(),
        )
    }

    fun setCastSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showCastSheet = visible) }
        if (visible && !_uiState.value.cast.scanning) {
            scanCastDevices()
        }
    }

    fun scanCastDevices() {
        _uiState.update { it.copy(cast = it.cast.copy(scanning = true, error = "")) }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "scanCastDevices")
            }.toString(),
        )
    }

    fun connectCastDevice(deviceId: String) {
        if (deviceId.isBlank()) return
        _uiState.update { it.copy(cast = it.cast.copy(connecting = true, error = "")) }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "connectCastDevice")
                put("device_id", deviceId)
            }.toString(),
        )
    }

    fun connectCastManual(protocol: String, host: String, port: Int, name: String) {
        val trimmedHost = host.trim()
        if (trimmedHost.isBlank()) return
        _uiState.update { it.copy(cast = it.cast.copy(connecting = true, error = "")) }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "connectCastManual")
                put("protocol", protocol)
                put("host", trimmedHost)
                put("port", port)
                put("name", name.trim())
            }.toString(),
        )
    }

    fun disconnectCast() {
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "disconnectCast")
            }.toString(),
        )
    }

    fun setCastVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _uiState.update { it.copy(cast = it.cast.copy(volume = clamped)) }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "setCastVolume")
                put("volume", clamped.toDouble())
            }.toString(),
        )
    }

    fun enableSing() {
        _uiState.update { it.copy(sing = it.sing.copy(downloading = true, status = "Downloading Sing model...")) }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "enableSing")
            }.toString(),
        )
    }

    fun disableSing(deleteCache: Boolean = false) {
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "disableSing")
                put("delete_cache", deleteCache)
            }.toString(),
        )
    }

    fun toggleSingMode() {
        val sing = _uiState.value.sing
        if (!sing.available) {
            if (!sing.downloading) enableSing()
            return
        }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "toggleSingMode")
            }.toString(),
        )
    }

    fun setSingVocalLevel(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        _uiState.update { it.copy(sing = it.sing.copy(vocalLevel = clamped)) }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "setSingVocalLevel")
                put("level", clamped.toDouble())
            }.toString(),
        )
    }

    fun openEditSongInfo(track: TrackUi) {
        if (track.id.isBlank()) return
        _uiState.update {
            it.copy(
                showEditSongDialog = true,
                editSongTags = null,
                editSongTagsTrackId = track.id,
                editSongTagsDaapId = 0L,
                editSongTagsOriginalJson = "",
                editSongTagsLoading = true,
                editSongTagsSaving = false,
                editSongTagsError = "",
            )
        }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "loadSongTags")
                put("track_id", track.id)
            }.toString(),
        )
    }

    fun dismissEditSongInfo() {
        _uiState.update {
            it.copy(
                showEditSongDialog = false,
                editSongTags = null,
                editSongTagsTrackId = "",
                editSongTagsDaapId = 0L,
                editSongTagsOriginalJson = "",
                editSongTagsLoading = false,
                editSongTagsSaving = false,
                editSongTagsError = "",
            )
        }
    }

    fun saveSongTags(edited: SongTagsUi) {
        val st = _uiState.value
        if (st.editSongTagsTrackId.isBlank() || st.editSongTagsDaapId <= 0L || st.editSongTagsOriginalJson.isBlank()) {
            return
        }
        val editedJson = buildJsonObject {
            put("title", edited.title)
            put("artist", edited.artist)
            put("album", edited.album)
            put("album_artist", edited.albumArtist)
            put("genre", edited.genre)
            put("composer", edited.composer)
            put("comment", edited.comment)
            put("year", edited.year.coerceIn(0, 65535))
            put("track_number", edited.trackNumber.coerceIn(0, 65535))
            put("track_count", edited.trackCount.coerceIn(0, 65535))
            put("disc_number", edited.discNumber.coerceIn(0, 65535))
            put("disc_count", edited.discCount.coerceIn(0, 65535))
            put("compilation", edited.compilation)
        }.toString()
        _uiState.update { it.copy(editSongTagsSaving = true, editSongTagsError = "") }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "saveSongTags")
                put("track_id", st.editSongTagsTrackId)
                put("daap_id", st.editSongTagsDaapId)
                put("original_json", st.editSongTagsOriginalJson)
                put("edited_json", editedJson)
            }.toString(),
        )
    }

    fun loadSongCustomLyrics(trackId: String = _uiState.value.editSongTagsTrackId, daapId: Long = _uiState.value.editSongTagsDaapId) {
        if (trackId.isBlank() || daapId <= 0L) return
        _uiState.update { it.copy(editSongCustomLyricsLoading = true) }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "loadSongLyrics")
                put("track_id", trackId)
                put("daap_id", daapId)
            }.toString(),
        )
    }

    fun saveSongCustomLyrics(lyrics: String) {
        val st = _uiState.value
        if (st.editSongTagsTrackId.isBlank() || st.editSongTagsDaapId <= 0L) return
        _uiState.update { it.copy(editSongCustomLyricsSaving = true, editSongTagsError = "") }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "saveSongLyrics")
                put("track_id", st.editSongTagsTrackId)
                put("daap_id", st.editSongTagsDaapId)
                put("lyrics", lyrics)
            }.toString(),
        )
    }

    fun uploadSongArtwork(imagePath: String) {
        val st = _uiState.value
        if (st.editSongTagsTrackId.isBlank() || st.editSongTagsDaapId <= 0L || imagePath.isBlank()) return
        _uiState.update { it.copy(editSongArtworkUploading = true, editSongTagsError = "") }
        viewModelScope.launch {
            val resolvedPath = if (imagePath.startsWith("content://") || imagePath.startsWith("file://")) {
                copyUriToTempImageFile(Uri.parse(imagePath), "song_art")
            } else {
                imagePath
            }
            if (resolvedPath.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        editSongArtworkUploading = false,
                        editSongTagsError = "Failed to read the selected artwork image.",
                    )
                }
                return@launch
            }
            AmuseicEngineNative.dispatchCommand(
                buildJsonObject {
                    put("type", "uploadSongArtwork")
                    put("track_id", st.editSongTagsTrackId)
                    put("daap_id", st.editSongTagsDaapId)
                    put("image_path", resolvedPath)
                }.toString(),
            )
        }
    }

    /** Opens the sign-in sheet when there is no Apple Account to upload to. */
    fun canUploadSongs(): Boolean {
        if (AmuseicEngineNative.songUploadAccount().isNotEmpty()) return true
        setSignInSheetVisible(true)
        return false
    }

    fun uploadSongs(uris: List<Uri>) {
        if (uris.isEmpty() || _uiState.value.songUploadTotal > 0) return
        val account = AmuseicEngineNative.songUploadAccount()
        if (account.isEmpty()) return
        _uiState.update {
            it.copy(songUploadCurrent = 1, songUploadTotal = uris.size, songUploadErrors = emptyList())
        }
        viewModelScope.launch {
            val errors = mutableListOf<SongUploadErrorUi>()
            var uploaded = false
            for ((index, uri) in uris.withIndex()) {
                // The rest must not end up in the library of the next account.
                if (AmuseicEngineNative.songUploadAccount() != account) break
                _uiState.update { it.copy(songUploadCurrent = index + 1) }
                val error = withContext(Dispatchers.IO) { uploadSong(uri, account) }
                if (error == null || error.key == "Amuseic.SongUpload.CoverFailed") uploaded = true
                if (error != null) errors += error
            }
            val sameAccount = AmuseicEngineNative.songUploadAccount() == account
            if (uploaded && sameAccount) {
                AmuseicEngineNative.dispatchCommand("""{"type":"syncLibraryAfterChange"}""")
            }
            _uiState.update {
                it.copy(
                    songUploadCurrent = 0,
                    songUploadTotal = 0,
                    songUploadErrors = if (sameAccount) errors else emptyList(),
                )
            }
        }
    }

    fun dismissSongUploadErrors() {
        _uiState.update { it.copy(songUploadErrors = emptyList()) }
    }

    private fun uploadSong(uri: Uri, account: String): SongUploadErrorUi? {
        val app = getApplication<Application>()
        val dir = File(app.cacheDir, "song_upload")
        var name = uri.lastPathSegment ?: uri.toString()
        val key = try {
            app.contentResolver.query(uri, null, null, null, null)?.use { row ->
                check(row.moveToFirst()) { "no such file" }
                name = row.getString(row.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME))
            } ?: error("no answer from the file provider")
            dir.mkdirs()
            // An untagged song is named after its file.
            val copy = File(dir, name.replace('/', '_'))
            val input = app.contentResolver.openInputStream(uri) ?: error("cannot open the file")
            if (input.use { copySong(it, copy) }) {
                AmuseicEngineNative.uploadSong(copy.absolutePath, account)
            } else {
                "Amuseic.SongUpload.TooLarge"
            }
        } catch (err: Exception) {
            Log.e("AMuseic", "Upload of $uri", err)
            "Amuseic.SongUpload.Unreadable"
        } finally {
            dir.deleteRecursively()
        }
        return if (key.isEmpty()) null else SongUploadErrorUi(name, key)
    }

    /** False when the song is over the limit, which providers may not report up front. */
    private fun copySong(from: InputStream, copy: File): Boolean {
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0L
        copy.outputStream().use { to ->
            var count = from.read(buffer)
            while (count >= 0) {
                total += count
                if (total > MAX_SONG_UPLOAD_BYTES) return false
                to.write(buffer, 0, count)
                count = from.read(buffer)
            }
        }
        return true
    }

    fun closeVideo() {
        suppressVideoUntilInactive = true
        _uiState.update { state ->
            state.copy(
                nowPlaying = state.nowPlaying?.copy(
                    isVideo = false,
                    isLoading = false,
                    videoUrl = "",
                    videoSubtitlesJson = "",
                    videoAudioTracksJson = "",
                ),
            )
        }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject { put("type", "closeVideo") }.toString(),
        )
    }

    fun reportVideoEnded() {
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject { put("type", "reportVideoEnded") }.toString(),
        )
    }

    fun syncVideoProgress(positionMs: Long, durationMs: Long) {
        _positionMs.value = positionMs.coerceAtLeast(0L)
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "syncVideoProgress")
                put("position_ms", positionMs.coerceAtLeast(0L))
                put("duration_ms", durationMs.coerceAtLeast(0L))
            }.toString(),
        )
    }

    fun syncVideoPlaying(playing: Boolean) {
        _uiState.update { state ->
            state.copy(nowPlaying = state.nowPlaying?.copy(isPlaying = playing))
        }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "syncVideoPlaying")
                put("playing", playing)
            }.toString(),
        )
    }

    fun openLyricsSnippet() {
        val np = _uiState.value.nowPlaying ?: return
        _uiState.update {
            it.copy(
                showLyricsSnippetDialog = true,
                lyricsSnippet = LyricsSnippetUi(
                    songId = np.track.catalogId.ifBlank { np.track.id },
                    title = np.track.title,
                    artist = np.track.artist,
                    album = np.track.album,
                    artworkUrl = np.track.artworkUrl,
                ),
            )
        }
    }

    fun dismissLyricsSnippet() {
        _uiState.update { it.copy(showLyricsSnippetDialog = false) }
    }

    fun fetchLyricsSnippet(
        songId: String,
        tsMs: Long,
        teMs: Long,
        tk: String,
        fallbackLines: List<String>,
        title: String,
        artist: String,
        album: String,
        artworkUrl: String,
    ) {
        if (songId.isBlank() || fallbackLines.isEmpty()) return
        _uiState.update {
            it.copy(
                lyricsSnippet = it.lyricsSnippet.copy(
                    songId = songId,
                    lines = fallbackLines,
                    title = title,
                    artist = artist,
                    album = album,
                    artworkUrl = artworkUrl,
                    loading = true,
                    error = "",
                ),
            )
        }
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "fetchLyricsSnippet")
                put("song_id", songId)
                put("ts_ms", tsMs)
                put("te_ms", teMs)
                put("tk", tk)
                put("fallback_lines", buildJsonArray { fallbackLines.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
                put("title", title)
                put("artist", artist)
                put("album", album)
                put("artwork_url", artworkUrl)
            }.toString(),
        )
    }

    fun openPlaylistAddSearch(playlistId: String, playlistName: String) {
        if (playlistId.isBlank()) return
        _uiState.update {
            it.copy(
                showPlaylistAddSearchSheet = true,
                playlistAddSearchPlaylistId = playlistId,
                playlistAddSearchPlaylistName = playlistName,
                playlistAddSearchQuery = "",
                playlistAddSearchLoading = false,
                playlistAddSearchResults = emptyList(),
            )
        }
    }

    fun dismissPlaylistAddSearch() {
        _uiState.update {
            it.copy(
                showPlaylistAddSearchSheet = false,
                playlistAddSearchLoading = false,
            )
        }
    }

    fun searchPlaylistAddTracks(query: String) {
        val trimmed = query.trim()
        _uiState.update {
            it.copy(
                playlistAddSearchQuery = query,
                playlistAddSearchLoading = trimmed.isNotEmpty(),
                playlistAddSearchResults = if (trimmed.isEmpty()) emptyList() else it.playlistAddSearchResults,
            )
        }
        if (trimmed.isEmpty()) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "searchPlaylistAddTracks")
                put("query", trimmed)
            }.toString(),
        )
    }

    fun openMovePlaylistToFolder(playlistId: String, playlistName: String) {
        if (playlistId.isBlank()) return
        _uiState.update {
            it.copy(
                showMoveToFolderDialog = true,
                moveToFolderPlaylistId = playlistId,
                moveToFolderPlaylistName = playlistName,
            )
        }
        loadRoute("/library/all-playlists")
    }

    fun dismissMovePlaylistToFolder() {
        _uiState.update { it.copy(showMoveToFolderDialog = false) }
    }

    fun playLibrarySongsShuffled(contextTitle: String = "Songs") {
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "playLibrarySongsShuffled")
                put("context_title", contextTitle)
            }.toString(),
        )
    }

    fun findLibrarySongs(query: String) {
        val trimmed = query.trim()
        _uiState.update {
            it.copy(
                librarySongFilterQuery = query,
                librarySongFilterLoading = trimmed.isNotEmpty(),
                librarySongFilterResults = if (trimmed.isEmpty()) emptyList() else it.librarySongFilterResults,
            )
        }
        if (trimmed.isEmpty()) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "findLibrarySongs")
                put("query", trimmed)
            }.toString(),
        )
    }

    fun findLibraryArtists(query: String) {
        val trimmed = query.trim()
        _uiState.update {
            it.copy(
                libraryArtistFilterQuery = query,
                libraryArtistFilterLoading = trimmed.isNotEmpty(),
                libraryArtistFilterIds = if (trimmed.isEmpty()) emptySet() else it.libraryArtistFilterIds,
            )
        }
        if (trimmed.isEmpty()) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "findLibraryArtists")
                put("query", trimmed)
            }.toString(),
        )
    }

    fun searchConcertLocations(query: String) {
        val trimmed = query.trim()
        _uiState.update {
            it.copy(
                concertLocationQuery = query,
                concertLocationLoading = trimmed.length >= 2,
                concertLocations = if (trimmed.length < 2) emptyList() else it.concertLocations,
            )
        }
        if (trimmed.length < 2) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "searchConcertLocations")
                put("query", trimmed)
            }.toString(),
        )
    }

    fun clearConcertLocations() {
        _uiState.update {
            it.copy(
                concertLocationQuery = "",
                concertLocationLoading = false,
                concertLocations = emptyList(),
            )
        }
    }

    fun downloadContainer(kind: String, id: String) {
        val cleanKind = kind.trim().lowercase()
        val cleanId = id.trim()
        if (cleanKind.isEmpty() || cleanId.isEmpty()) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "downloadContainer")
                put("kind", cleanKind)
                put("id", cleanId)
            }.toString(),
        )
    }

    fun removeContainerOfflineDownloads(trackIds: List<String>) {
        val clean = trackIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return
        AmuseicEngineNative.dispatchCommand(
            buildJsonObject {
                put("type", "removeContainerOfflineDownloads")
                put("track_ids", buildJsonArray { clean.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            }.toString(),
        )
    }

    fun setRestrictionsPin(pin: String) {
        _uiState.update { it.copy(restrictionsPinError = "") }
        val payload = buildJsonObject {
            put("type", "setRestrictionsPin")
            put("pin", pin.trim())
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun verifyRestrictionsPin(pin: String) {
        _uiState.update { it.copy(restrictionsPinError = "") }
        val payload = buildJsonObject {
            put("type", "verifyRestrictionsPin")
            put("pin", pin.trim())
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun lockRestrictions() {
        _uiState.update { it.copy(restrictionsUnlocked = false, restrictionsPinError = "") }
    }

    fun toggleTrackSelection(trackId: String) {
        if (trackId.isBlank()) return
        _uiState.update { state ->
            val next = if (state.selectedTrackIds.contains(trackId)) {
                state.selectedTrackIds - trackId
            } else {
                state.selectedTrackIds + trackId
            }
            state.copy(selectedTrackIds = next)
        }
    }

    fun clearTrackSelection() {
        _uiState.update { it.copy(selectedTrackIds = emptySet()) }
    }

    fun toggleFavorite(kind: String, id: String, currentlyFavorited: Boolean) {
        if (id.isBlank()) return
        val targetFav = !currentlyFavorited
        _uiState.update { state ->
            val np = state.nowPlaying?.let { cur ->
                if (cur.track.id == id) cur.copy(track = cur.track.copy(isFavorited = targetFav)) else cur
            }
            val updatedPages = state.pages.mapValues { (_, page) ->
                val updatedPageFav = if (page.resourceId == id) targetFav else page.isFavorited
                val updatedTracks = page.tracks.map { t ->
                    if (t.id == id) t.copy(isFavorited = targetFav) else t
                }
                page.copy(isFavorited = updatedPageFav, tracks = updatedTracks)
            }
            state.copy(nowPlaying = np, pages = updatedPages)
        }
        val payload = buildJsonObject {
            put("type", "setFavorite")
            put("kind", kind.ifEmpty { "songs" })
            put("id", id)
            put("favorited", targetFav)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun addToLibrary(kind: String, id: String) {
        if (id.isBlank()) return
        val payload = buildJsonObject {
            put("type", "addToLibrary")
            put("kind", kind.ifEmpty { "songs" })
            put("id", id)
        }.toString()
        val ok = AmuseicEngineNative.dispatchCommand(payload)
        notifyMessage(if (ok) "Adding to Library…" else "Engine not loaded")
    }

    fun createPlaylist(name: String, description: String, isPublic: Boolean) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val payload = buildJsonObject {
            put("type", "createPlaylist")
            put("name", trimmed)
            put("description", description.trim())
            put("is_public", isPublic)
        }.toString()
        _uiState.update { it.copy(showNewPlaylistDialog = false) }
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun updateSettings(
        audioQuality: String? = null,
        soundCheck: Boolean? = null,
        gaplessPlayback: Boolean? = null,
        crossfadeMode: String? = null,
        crossfadeDurationSec: Int? = null,
        lyricsExternalEnabled: Boolean? = null,
        lyricsOfflineRomanization: Boolean? = null,
        lyricsPreferExternal: Boolean? = null,
        lyricsPreferredProvider: String? = null,
        lyricsProviderOrder: List<String>? = null,
        lyricsCacheStrategy: String? = null,
        colorMode: String? = null,
        accentPreset: String? = null,
        increasedContrast: Boolean? = null,
        reducedMotion: Boolean? = null,
        downloadAudioQuality: String? = null,
        downloadDolbyAtmos: Boolean? = null,
        appLanguage: String? = null,
        storefront: String? = null,
        eqEnabled: Boolean? = null,
        eqPreset: String? = null,
        eqBands: List<Float>? = null,
        eqPreampDb: Float? = null,
        eqAutoPreamp: Boolean? = null,
        eqLimiterEnabled: Boolean? = null,
        eqLimiterCeilingDb: Float? = null,
        eqBandQ: Float? = null,
        eqBalance: Float? = null,
        eqSubsonicHpfHz: Float? = null,
        eqCrossfeed: Float? = null,
        eqBassBoost: Float? = null,
        eqBassFreqHz: Float? = null,
        eqClarity: Float? = null,
        eqClarityFreqHz: Float? = null,
        eqSpatializer: Float? = null,
        eqMonoDownmix: Boolean? = null,
        useListeningHistory: Boolean? = null,
        animatedArt: Boolean? = null,
        lyricsBlurInactive: Boolean? = null,
        lyricsFontSize: Int? = null,
        listenbrainzEnabled: Boolean? = null,
        listenbrainzToken: String? = null,
        listenbrainzUsername: String? = null,
        listenbrainzScrobblePercent: Int? = null,
        lastfmEnabled: Boolean? = null,
        lastfmApiKey: String? = null,
        lastfmApiSecret: String? = null,
        lastfmSessionKey: String? = null,
        lastfmUsername: String? = null,
        lastfmScrobblePercent: Int? = null,
        songCacheEnabled: Boolean? = null,
        songCacheMaxMb: Long? = null,
        lyricsShowTranslation: Boolean? = null,
        lyricsShowTransliteration: Boolean? = null,
        restrictMusicVideos: Boolean? = null,
        startupRoute: String? = null,
        notifyArtistsAndShows: Boolean? = null,
        notifyFriends: Boolean? = null,
        lyricsRelaxScroll: Boolean? = null,
        lyricsLargerTextMode: String? = null,
        lyricsCompactPronunciation: Boolean? = null,
        lyricsPronounceLatinWords: Boolean? = null,
        albumsSortKey: String? = null,
        albumsSortAsc: Boolean? = null,
        restrictionsMoviesRating: String? = null,
        restrictionsTvRating: String? = null,
        allowExplicitContent: Boolean? = null,
        singBackend: String? = null,
        singModel: String? = null,
        lyricsTranslationProvider: String? = null,
        lyricsRomanizationProvider: String? = null,
        lyricsTransliterationTargetScript: String? = null,
        lyricsOverrideTranslateTarget: Boolean? = null,
        lyricsCustomTranslateTarget: String? = null,
        lyricsCustomKpoeUrl: String? = null,
        lyricsGeminiApiKey: String? = null,
        lyricsGeminiModel: String? = null,
        lyricsOpenRouterApiKey: String? = null,
        lyricsOpenRouterModel: String? = null,
        lyricsDeeplApiKey: String? = null,
        libraryVisibleSections: List<String>? = null,
        librarySectionOrder: List<String>? = null,
        castTvVisuals: Boolean? = null,
        castTvPreset: String? = null,
        castTvBitrateKbps: Int? = null,
        castLocalScreen: Boolean? = null,
        dolbyPassthrough: Boolean? = null,
        wrapperEnabled: Boolean? = null,
        wrapperUrl: String? = null,
        lyricsSourceOrder: List<String>? = null,
        lyricsPreferUnisonVideo: Boolean? = null,
        lyricsGeminiRomanizationModel: String? = null,
        lyricsOverrideGeminiPrompt: Boolean? = null,
        lyricsCustomGeminiPrompt: String? = null,
        lyricsOverrideGeminiRomanizePrompt: Boolean? = null,
        lyricsCustomGeminiRomanizePrompt: String? = null,
        videoCcLanguage: String? = null,
    ) {
        _uiState.update { state ->
            val s = state.settings
            state.copy(
                settings = s.copy(
                    audioQuality = audioQuality ?: s.audioQuality,
                    soundCheck = soundCheck ?: s.soundCheck,
                    gaplessPlayback = gaplessPlayback ?: s.gaplessPlayback,
                    crossfadeMode = crossfadeMode ?: s.crossfadeMode,
                    crossfadeDurationSec = crossfadeDurationSec?.coerceIn(1, 12) ?: s.crossfadeDurationSec,
                    lyricsExternalEnabled = lyricsExternalEnabled ?: s.lyricsExternalEnabled,
                    lyricsOfflineRomanization = lyricsOfflineRomanization ?: s.lyricsOfflineRomanization,
                    lyricsPreferExternal = lyricsPreferExternal ?: s.lyricsPreferExternal,
                    lyricsPreferredProvider = lyricsPreferredProvider ?: s.lyricsPreferredProvider,
                    lyricsProviderOrder = lyricsProviderOrder ?: s.lyricsProviderOrder,
                    lyricsCacheStrategy = lyricsCacheStrategy ?: s.lyricsCacheStrategy,
                    colorMode = colorMode ?: s.colorMode,
                    accentPreset = accentPreset ?: s.accentPreset,
                    increasedContrast = increasedContrast ?: s.increasedContrast,
                    reducedMotion = reducedMotion ?: s.reducedMotion,
                    downloadAudioQuality = downloadAudioQuality ?: s.downloadAudioQuality,
                    downloadDolbyAtmos = downloadDolbyAtmos ?: s.downloadDolbyAtmos,
                    appLanguage = appLanguage ?: s.appLanguage,
                    storefront = storefront ?: s.storefront,
                    eqEnabled = eqEnabled ?: s.eqEnabled,
                    eqPreset = eqPreset ?: s.eqPreset,
                    eqBands = eqBands ?: s.eqBands,
                    eqPreampDb = eqPreampDb ?: s.eqPreampDb,
                    eqAutoPreamp = eqAutoPreamp ?: s.eqAutoPreamp,
                    eqLimiterEnabled = eqLimiterEnabled ?: s.eqLimiterEnabled,
                    eqLimiterCeilingDb = eqLimiterCeilingDb ?: s.eqLimiterCeilingDb,
                    eqBandQ = eqBandQ ?: s.eqBandQ,
                    eqBalance = eqBalance ?: s.eqBalance,
                    eqSubsonicHpfHz = eqSubsonicHpfHz ?: s.eqSubsonicHpfHz,
                    eqCrossfeed = eqCrossfeed ?: s.eqCrossfeed,
                    eqBassBoost = eqBassBoost ?: s.eqBassBoost,
                    eqBassFreqHz = eqBassFreqHz ?: s.eqBassFreqHz,
                    eqClarity = eqClarity ?: s.eqClarity,
                    eqClarityFreqHz = eqClarityFreqHz ?: s.eqClarityFreqHz,
                    eqSpatializer = eqSpatializer ?: s.eqSpatializer,
                    eqMonoDownmix = eqMonoDownmix ?: s.eqMonoDownmix,
                    useListeningHistory = useListeningHistory ?: s.useListeningHistory,
                    animatedArt = animatedArt ?: s.animatedArt,
                    lyricsBlurInactive = lyricsBlurInactive ?: s.lyricsBlurInactive,
                    lyricsFontSize = lyricsFontSize ?: s.lyricsFontSize,
                    listenbrainzEnabled = listenbrainzEnabled ?: s.listenbrainzEnabled,
                    listenbrainzToken = listenbrainzToken ?: s.listenbrainzToken,
                    listenbrainzUsername = listenbrainzUsername ?: s.listenbrainzUsername,
                    listenbrainzScrobblePercent = listenbrainzScrobblePercent?.coerceIn(25, 95) ?: s.listenbrainzScrobblePercent,
                    lastfmEnabled = lastfmEnabled ?: s.lastfmEnabled,
                    lastfmApiKey = lastfmApiKey ?: s.lastfmApiKey,
                    lastfmApiSecret = lastfmApiSecret ?: s.lastfmApiSecret,
                    lastfmSessionKey = lastfmSessionKey ?: s.lastfmSessionKey,
                    lastfmUsername = lastfmUsername ?: s.lastfmUsername,
                    lastfmScrobblePercent = lastfmScrobblePercent?.coerceIn(25, 95) ?: s.lastfmScrobblePercent,
                    songCacheEnabled = songCacheEnabled ?: s.songCacheEnabled,
                    songCacheMaxMb = songCacheMaxMb ?: s.songCacheMaxMb,
                    lyricsShowTranslation = lyricsShowTranslation ?: s.lyricsShowTranslation,
                    lyricsShowTransliteration = lyricsShowTransliteration ?: s.lyricsShowTransliteration,
                    restrictMusicVideos = restrictMusicVideos ?: s.restrictMusicVideos,
                    startupRoute = startupRoute ?: s.startupRoute,
                    notifyArtistsAndShows = notifyArtistsAndShows ?: s.notifyArtistsAndShows,
                    notifyFriends = notifyFriends ?: s.notifyFriends,
                    lyricsRelaxScroll = lyricsRelaxScroll ?: s.lyricsRelaxScroll,
                    lyricsLargerTextMode = lyricsLargerTextMode ?: s.lyricsLargerTextMode,
                    lyricsCompactPronunciation = lyricsCompactPronunciation ?: s.lyricsCompactPronunciation,
                    lyricsPronounceLatinWords = lyricsPronounceLatinWords ?: s.lyricsPronounceLatinWords,
                    albumsSortKey = albumsSortKey ?: s.albumsSortKey,
                    albumsSortAsc = albumsSortAsc ?: s.albumsSortAsc,
                    restrictionsMoviesRating = restrictionsMoviesRating ?: s.restrictionsMoviesRating,
                    restrictionsTvRating = restrictionsTvRating ?: s.restrictionsTvRating,
                    allowExplicitContent = allowExplicitContent ?: s.allowExplicitContent,
                    singBackend = singBackend ?: s.singBackend,
                    singModel = singModel ?: s.singModel,
                    lyricsTranslationProvider = lyricsTranslationProvider ?: s.lyricsTranslationProvider,
                    lyricsRomanizationProvider = lyricsRomanizationProvider ?: s.lyricsRomanizationProvider,
                    lyricsTransliterationTargetScript = lyricsTransliterationTargetScript ?: s.lyricsTransliterationTargetScript,
                    lyricsOverrideTranslateTarget = lyricsOverrideTranslateTarget ?: s.lyricsOverrideTranslateTarget,
                    lyricsCustomTranslateTarget = lyricsCustomTranslateTarget ?: s.lyricsCustomTranslateTarget,
                    lyricsCustomKpoeUrl = lyricsCustomKpoeUrl ?: s.lyricsCustomKpoeUrl,
                    lyricsGeminiApiKey = lyricsGeminiApiKey ?: s.lyricsGeminiApiKey,
                    lyricsGeminiModel = lyricsGeminiModel ?: s.lyricsGeminiModel,
                    lyricsOpenRouterApiKey = lyricsOpenRouterApiKey ?: s.lyricsOpenRouterApiKey,
                    lyricsOpenRouterModel = lyricsOpenRouterModel ?: s.lyricsOpenRouterModel,
                    lyricsDeeplApiKey = lyricsDeeplApiKey ?: s.lyricsDeeplApiKey,
                    libraryVisibleSections = libraryVisibleSections ?: s.libraryVisibleSections,
                    librarySectionOrder = librarySectionOrder ?: s.librarySectionOrder,
                    castTvVisuals = castTvVisuals ?: s.castTvVisuals,
                    castTvPreset = castTvPreset ?: s.castTvPreset,
                    castTvBitrateKbps = castTvBitrateKbps ?: s.castTvBitrateKbps,
                    castLocalScreen = castLocalScreen ?: s.castLocalScreen,
                    dolbyPassthrough = dolbyPassthrough ?: s.dolbyPassthrough,
                    wrapperEnabled = wrapperEnabled ?: s.wrapperEnabled,
                    wrapperUrl = wrapperUrl ?: s.wrapperUrl,
                    lyricsSourceOrder = lyricsSourceOrder ?: s.lyricsSourceOrder,
                    lyricsPreferUnisonVideo = lyricsPreferUnisonVideo ?: s.lyricsPreferUnisonVideo,
                    lyricsGeminiRomanizationModel = lyricsGeminiRomanizationModel ?: s.lyricsGeminiRomanizationModel,
                    lyricsOverrideGeminiPrompt = lyricsOverrideGeminiPrompt ?: s.lyricsOverrideGeminiPrompt,
                    lyricsCustomGeminiPrompt = lyricsCustomGeminiPrompt ?: s.lyricsCustomGeminiPrompt,
                    lyricsOverrideGeminiRomanizePrompt = lyricsOverrideGeminiRomanizePrompt ?: s.lyricsOverrideGeminiRomanizePrompt,
                    lyricsCustomGeminiRomanizePrompt = lyricsCustomGeminiRomanizePrompt ?: s.lyricsCustomGeminiRomanizePrompt,
                    videoCcLanguage = videoCcLanguage ?: s.videoCcLanguage,
                ),
            )
        }
        val payload = buildJsonObject {
            put("type", "updateSettings")
            if (audioQuality != null) put("audio_quality", audioQuality)
            if (soundCheck != null) put("sound_check", soundCheck)
            if (gaplessPlayback != null) put("gapless_playback", gaplessPlayback)
            if (crossfadeMode != null) put("crossfade_mode", crossfadeMode)
            if (crossfadeDurationSec != null) put("crossfade_duration_sec", crossfadeDurationSec.coerceIn(1, 12))
            if (lyricsExternalEnabled != null) put("lyrics_external_enabled", lyricsExternalEnabled)
            if (lyricsOfflineRomanization != null) put("lyrics_offline_romanization", lyricsOfflineRomanization)
            if (lyricsPreferExternal != null) put("lyrics_prefer_external", lyricsPreferExternal)
            if (lyricsPreferredProvider != null) put("lyrics_preferred_provider", lyricsPreferredProvider)
            if (lyricsProviderOrder != null) {
                put("lyrics_provider_order", lyricsProviderOrder.joinToString(","))
            }
            if (lyricsCacheStrategy != null) put("lyrics_cache_strategy", lyricsCacheStrategy)
            if (colorMode != null) put("color_mode", colorMode)
            if (accentPreset != null) put("accent_preset", accentPreset)
            if (increasedContrast != null) put("increased_contrast", increasedContrast)
            if (reducedMotion != null) put("reduced_motion", reducedMotion)
            if (downloadAudioQuality != null) put("download_audio_quality", downloadAudioQuality)
            if (downloadDolbyAtmos != null) put("download_dolby_atmos", downloadDolbyAtmos)
            if (appLanguage != null) put("app_language", appLanguage)
            if (storefront != null) put("storefront", storefront.trim().lowercase())
            if (eqEnabled != null) put("eq_enabled", eqEnabled)
            if (eqPreset != null) put("eq_preset", eqPreset)
            if (eqBands != null) {
                put("eq_bands", buildJsonArray { eqBands.forEach { add(kotlinx.serialization.json.JsonPrimitive(it.toDouble())) } })
            }
            if (eqPreampDb != null) put("eq_preamp_db", eqPreampDb.toDouble())
            if (eqAutoPreamp != null) put("eq_auto_preamp", eqAutoPreamp)
            if (eqLimiterEnabled != null) put("eq_limiter_enabled", eqLimiterEnabled)
            if (eqLimiterCeilingDb != null) put("eq_limiter_ceiling_db", eqLimiterCeilingDb.toDouble())
            if (eqBandQ != null) put("eq_band_q", eqBandQ.toDouble())
            if (eqBalance != null) put("eq_balance", eqBalance.toDouble())
            if (eqSubsonicHpfHz != null) put("eq_subsonic_hpf_hz", eqSubsonicHpfHz.toDouble())
            if (eqCrossfeed != null) put("eq_crossfeed", eqCrossfeed.toDouble())
            if (eqBassBoost != null) put("eq_bass_boost", eqBassBoost.toDouble())
            if (eqBassFreqHz != null) put("eq_bass_freq_hz", eqBassFreqHz.toDouble())
            if (eqClarity != null) put("eq_clarity", eqClarity.toDouble())
            if (eqClarityFreqHz != null) put("eq_clarity_freq_hz", eqClarityFreqHz.toDouble())
            if (eqSpatializer != null) put("eq_spatializer", eqSpatializer.toDouble())
            if (eqMonoDownmix != null) put("eq_mono_downmix", eqMonoDownmix)
            if (useListeningHistory != null) put("use_listening_history", useListeningHistory)
            if (animatedArt != null) put("animated_art", animatedArt)
            if (lyricsBlurInactive != null) put("lyrics_blur_inactive", lyricsBlurInactive)
            if (lyricsFontSize != null) put("lyrics_font_size", lyricsFontSize)
            if (listenbrainzEnabled != null) put("listenbrainz_enabled", listenbrainzEnabled)
            if (listenbrainzToken != null) put("listenbrainz_token", listenbrainzToken)
            if (listenbrainzUsername != null) put("listenbrainz_username", listenbrainzUsername)
            if (listenbrainzScrobblePercent != null) put("listenbrainz_scrobble_percent", listenbrainzScrobblePercent.coerceIn(25, 95))
            if (lastfmEnabled != null) put("lastfm_enabled", lastfmEnabled)
            if (lastfmApiKey != null) put("lastfm_api_key", lastfmApiKey)
            if (lastfmApiSecret != null) put("lastfm_api_secret", lastfmApiSecret)
            if (lastfmSessionKey != null) put("lastfm_session_key", lastfmSessionKey)
            if (lastfmUsername != null) put("lastfm_username", lastfmUsername)
            if (lastfmScrobblePercent != null) put("lastfm_scrobble_percent", lastfmScrobblePercent.coerceIn(25, 95))
            if (songCacheEnabled != null) put("song_cache_enabled", songCacheEnabled)
            if (songCacheMaxMb != null) put("song_cache_max_mb", songCacheMaxMb)
            if (lyricsShowTranslation != null) put("lyrics_show_translation", lyricsShowTranslation)
            if (lyricsShowTransliteration != null) put("lyrics_show_transliteration", lyricsShowTransliteration)
            if (restrictMusicVideos != null) put("restrictions_restrict_music_videos", restrictMusicVideos)
            if (startupRoute != null) put("startup_route", startupRoute)
            if (notifyArtistsAndShows != null) put("notify_artists_and_shows", notifyArtistsAndShows)
            if (notifyFriends != null) put("notify_friends", notifyFriends)
            if (lyricsRelaxScroll != null) put("lyrics_relax_scroll", lyricsRelaxScroll)
            if (lyricsLargerTextMode != null) put("lyrics_larger_text_mode", lyricsLargerTextMode)
            if (lyricsCompactPronunciation != null) put("lyrics_compact_pronunciation", lyricsCompactPronunciation)
            if (lyricsPronounceLatinWords != null) put("lyrics_pronounce_latin_words", lyricsPronounceLatinWords)
            if (albumsSortKey != null) put("albums_sort_key", albumsSortKey)
            if (albumsSortAsc != null) put("albums_sort_asc", albumsSortAsc)
            if (restrictionsMoviesRating != null) put("restrictions_movies_rating", restrictionsMoviesRating)
            if (restrictionsTvRating != null) put("restrictions_tv_rating", restrictionsTvRating)
            if (allowExplicitContent != null) put("allow_explicit_content", allowExplicitContent)
            if (singBackend != null) put("sing_backend", singBackend)
            if (singModel != null) put("sing_model", singModel)
            if (lyricsTranslationProvider != null) put("lyrics_translation_provider", lyricsTranslationProvider)
            if (lyricsRomanizationProvider != null) put("lyrics_romanization_provider", lyricsRomanizationProvider)
            if (lyricsTransliterationTargetScript != null) put("lyrics_transliteration_target_script", lyricsTransliterationTargetScript)
            if (lyricsOverrideTranslateTarget != null) put("lyrics_override_translate_target", lyricsOverrideTranslateTarget)
            if (lyricsCustomTranslateTarget != null) put("lyrics_custom_translate_target", lyricsCustomTranslateTarget)
            if (lyricsCustomKpoeUrl != null) put("lyrics_custom_kpoe_url", lyricsCustomKpoeUrl)
            if (lyricsGeminiApiKey != null) put("lyrics_gemini_api_key", lyricsGeminiApiKey)
            if (lyricsGeminiModel != null) put("lyrics_gemini_model", lyricsGeminiModel)
            if (lyricsOpenRouterApiKey != null) put("lyrics_open_router_api_key", lyricsOpenRouterApiKey)
            if (lyricsOpenRouterModel != null) put("lyrics_open_router_model", lyricsOpenRouterModel)
            if (lyricsDeeplApiKey != null) put("lyrics_deepl_api_key", lyricsDeeplApiKey)
            if (libraryVisibleSections != null) {
                put("library_visible_sections", buildJsonArray { libraryVisibleSections.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            }
            if (librarySectionOrder != null) {
                put("library_section_order", buildJsonArray { librarySectionOrder.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
            }
            if (castTvVisuals != null) put("cast_tv_visuals", castTvVisuals)
            if (castTvPreset != null) put("cast_tv_preset", castTvPreset)
            if (castTvBitrateKbps != null) put("cast_tv_bitrate_kbps", castTvBitrateKbps)
            if (castLocalScreen != null) put("cast_local_screen", castLocalScreen)
            if (dolbyPassthrough != null) put("dolby_passthrough", dolbyPassthrough)
            if (wrapperEnabled != null) put("wrapper_enabled", wrapperEnabled)
            if (wrapperUrl != null) put("wrapper_url", wrapperUrl)
            if (lyricsSourceOrder != null) {
                put("lyrics_source_order", lyricsSourceOrder.joinToString(","))
            }
            if (lyricsPreferUnisonVideo != null) put("lyrics_prefer_unison_video", lyricsPreferUnisonVideo)
            if (lyricsGeminiRomanizationModel != null) put("lyrics_gemini_romanization_model", lyricsGeminiRomanizationModel)
            if (lyricsOverrideGeminiPrompt != null) put("lyrics_override_gemini_prompt", lyricsOverrideGeminiPrompt)
            if (lyricsCustomGeminiPrompt != null) put("lyrics_custom_gemini_prompt", lyricsCustomGeminiPrompt)
            if (lyricsOverrideGeminiRomanizePrompt != null) put("lyrics_override_gemini_romanize_prompt", lyricsOverrideGeminiRomanizePrompt)
            if (lyricsCustomGeminiRomanizePrompt != null) put("lyrics_custom_gemini_romanize_prompt", lyricsCustomGeminiRomanizePrompt)
            if (videoCcLanguage != null) put("video_cc_language", videoCcLanguage)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
        if (storefront != null) {
            _uiState.update { it.copy(pages = emptyMap(), routeErrors = emptyMap()) }
        }
    }

    fun setSignInSheetVisible(visible: Boolean) {
        if (!visible && _uiState.value.authNeeds2fa) {
            cancelAppleAccount2fa()
        }
        _uiState.update {
            it.copy(
                showSignInSheet = visible,
                authError = if (visible) "" else it.authError,
            )
        }
    }

    fun signInAppleAccount(email: String, password: String, otp: String = "") {
        val payload = buildJsonObject {
            put("type", "signInAppleAccount")
            put("email", email.trim())
            put("password", password)
            if (otp.trim().isNotEmpty()) put("otp", otp.trim())
        }.toString()
        _uiState.update { it.copy(authBusy = true, authError = "", authNeeds2fa = false) }
        if (!AmuseicEngineNative.dispatchCommand(payload)) {
            _uiState.update { it.copy(authBusy = false, authError = "Engine not loaded") }
        }
    }

    fun submitAppleAccount2fa(code: String) {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) return
        val payload = buildJsonObject {
            put("type", "submitAppleAccount2fa")
            put("code", trimmed)
        }.toString()
        _uiState.update { it.copy(authNeeds2fa = false, authError = "") }
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun cancelAppleAccount2fa() {
        _uiState.update { it.copy(authNeeds2fa = false, authBusy = false) }
        AmuseicEngineNative.dispatchCommand("""{"type":"cancelAppleAccount2fa"}""")
    }

    fun importUserToken(token: String, storefront: String = "") {
        val payload = buildJsonObject {
            put("type", "importUserToken")
            put("token", token.trim())
            if (storefront.trim().isNotEmpty()) put("storefront", storefront.trim().lowercase())
        }.toString()
        _uiState.update { it.copy(authBusy = true, authError = "", authNeeds2fa = false) }
        if (!AmuseicEngineNative.dispatchCommand(payload)) {
            _uiState.update { it.copy(authBusy = false, authError = "Engine not loaded") }
        }
    }

    fun signOut() {
        _uiState.update { it.copy(authBusy = true) }
        AmuseicEngineNative.dispatchCommand("""{"type":"signOut"}""")
    }

    fun clearLyricsCache() {
        val ok = AmuseicEngineNative.dispatchCommand("""{"type":"clearLyricsCache"}""")
        notifyMessage(if (ok) "Lyrics cache cleared" else "Engine not loaded")
    }

    fun clearAnimatedArtworkCache() {
        val ok = AmuseicEngineNative.dispatchCommand("""{"type":"clearAnimatedArtworkCache"}""")
        notifyMessage(if (ok) "Animated artwork cache cleared" else "Engine not loaded")
    }

    fun togglePlay() {
        AmuseicEngineNative.dispatchCommand("""{"type":"togglePlay"}""")
        _uiState.update { state ->
            val current = state.nowPlaying ?: return@update state
            state.copy(nowPlaying = current.copy(isPlaying = !current.isPlaying))
        }
    }

    fun nextTrack() {
        seekGraceUntilMs = 0L
        AmuseicEngineNative.dispatchCommand("""{"type":"nextTrack"}""")
    }

    fun previousTrack() {
        seekGraceUntilMs = 0L
        AmuseicEngineNative.dispatchCommand("""{"type":"previousTrack"}""")
    }

    fun seekToFraction(fraction: Float) {
        val current = _uiState.value.nowPlaying ?: return
        val targetMs = (current.track.durationMs * fraction.coerceIn(0f, 1f)).toLong()
        seekGraceUntilMs = android.os.SystemClock.elapsedRealtime() + 450L
        _positionMs.value = targetMs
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

    fun toggleAutoplay() {
        AmuseicEngineNative.dispatchCommand("""{"type":"toggleAutoplay"}""")
        _uiState.update { state ->
            val cur = state.nowPlaying ?: return@update state
            state.copy(nowPlaying = cur.copy(autoplayEnabled = !cur.autoplayEnabled))
        }
    }

    fun toggleLyricsTranslation() {
        val curPlaying = _uiState.value.nowPlaying
        val next = !(curPlaying?.showTranslation ?: _uiState.value.settings.lyricsShowTranslation)
        _uiState.update { state ->
            val cur = state.nowPlaying
            state.copy(nowPlaying = cur?.copy(showTranslation = next))
        }
        updateSettings(lyricsShowTranslation = next)
        if (next && curPlaying != null && !curPlaying.hasTranslations) {
            requestLyricsTranslation()
        }
    }

    fun toggleLyricsTransliteration() {
        val curPlaying = _uiState.value.nowPlaying
        val next = !(curPlaying?.showTransliteration ?: _uiState.value.settings.lyricsShowTransliteration)
        _uiState.update { state ->
            val cur = state.nowPlaying
            state.copy(nowPlaying = cur?.copy(showTransliteration = next))
        }
        updateSettings(lyricsShowTransliteration = next)
        if (next && curPlaying != null && !curPlaying.hasTransliterations) {
            requestLyricsTransliteration()
        }
    }

    fun requestLyricsTranslation(forceReload: Boolean = false) {
        val payload = buildJsonObject {
            put("type", "requestLyricsTranslation")
            put("force_reload", forceReload)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun requestLyricsTransliteration(forceReload: Boolean = false) {
        val payload = buildJsonObject {
            put("type", "requestLyricsTransliteration")
            put("force_reload", forceReload)
        }.toString()
        AmuseicEngineNative.dispatchCommand(payload)
    }

    fun resetLibrarySync() {
        val ok = AmuseicEngineNative.dispatchCommand("""{"type":"resetLibrarySync"}""")
        if (ok) {
            _uiState.update { state ->
                state.copy(pages = state.pages.filterKeys { !it.startsWith("/library") && !it.startsWith("/playlist/") })
            }
        }
    }

    fun setSleepTimer(minutes: Int?) {
        AmuseicPlaybackService.setSleepTimer(getApplication(), minutes)
        _uiState.update { state ->
            val cur = state.nowPlaying ?: return@update state
            state.copy(nowPlaying = cur.copy(sleepTimerMinutes = minutes))
        }
        if (minutes != null && minutes > 0) {
            notifyMessage("Sleep timer set for $minutes min")
        } else {
            notifyMessage("Sleep timer turned off")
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
        val clean = path.substringBefore("?").trimEnd('/')
        if (clean == "/settings" || clean.startsWith("/settings/")) return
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
                        val isLibSongs = path.substringBefore("?").trimEnd('/') == "/library/songs"
                        val updatedPages = pruneRoutePages(
                            pages = (state.pages - path) + (path to page),
                            activeRoute = state.effectiveRoute,
                            tabStacks = state.tabStacks,
                        )
                        state.copy(
                            pages = updatedPages,
                            loadingRoutes = state.loadingRoutes - path,
                            routeErrors = state.routeErrors - path,
                            librarySongsHasMore = if (isLibSongs) page.tracks.size >= 100 else state.librarySongsHasMore,
                            librarySongsLoadingMore = if (isLibSongs) false else state.librarySongsLoadingMore,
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
            artistId = page.str("artist_id"),
            heroArtworkUrl = resolveArtworkUrl(page.str("hero_artwork_url"), 720),
            videoUrl = page.str("video_url"),
            videoUrlMobile = page.str("video_url_mobile"),
            logoArtworkUrl = resolveArtworkUrl(page.str("logo_artwork_url"), 480),
            keyColor = page.str("key_color"),
            isDarkAmbient = page.bool("is_dark_ambient"),
            genre = page.str("genre"),
            releaseDate = page.str("release_date"),
            audioTraits = page.stringList("audio_traits"),
            copyright = page.str("copyright"),
            resourceKind = page.str("resource_kind"),
            resourceId = page.str("resource_id"),
            catalogId = page.str("catalog_id"),
            shareUrl = page.str("share_url"),
            inLibrary = page.bool("in_library"),
            isFavorited = page.bool("is_favorited"),
            canEdit = page.bool("can_edit"),
            isPublic = page.bool("is_public"),
            followState = page.str("follow_state"),
            isOwnProfile = page.bool("is_own_profile"),
            isVerifiedProfile = page.bool("is_verified_profile"),
            concertStartIso = page.str("concert_start_iso"),
            concertTimezone = page.str("concert_timezone"),
            concertVenueName = page.str("concert_venue_name"),
            concertVenueAddress = page.str("concert_venue_address"),
            concertTicketUrl = page.str("concert_ticket_url"),
            concertTicketProvider = page.str("concert_ticket_provider"),
            replaySummaryJson = page.str("replay_summary_json"),
        )
    }

    private fun parseShelf(el: JsonElement): ShelfUi? {
        val obj = el as? JsonObject ?: return null
        val items = (obj["items"] as? JsonArray).orEmpty().mapNotNull { parseLockup(it) }
        val tracks = (obj["tracks"] as? JsonArray).orEmpty().mapNotNull { parseTrack(it) }
        if (items.isEmpty() && tracks.isEmpty()) return null
        return ShelfUi(
            id = obj.str("id").ifEmpty { obj.str("title") },
            title = obj.str("title"),
            kind = obj.str("kind"),
            items = items,
            tracks = tracks,
            headerEyebrow = obj.str("header_eyebrow"),
            hideChevron = obj.bool("hide_chevron"),
            seeAllRoute = obj.str("see_all_route"),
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
            textColor = obj.str("text_color"),
            eyebrow = obj.str("eyebrow"),
            heroArtworkUrl = resolveArtworkUrl(obj.str("hero_artwork_url"), 720),
            videoUrl = obj.str("video_url"),
            videoUrlMobile = obj.str("video_url_mobile"),
            isExplicit = obj.bool("is_explicit"),
            aspectRatio = obj.str("aspect_ratio"),
            hideTitle = obj.bool("hide_title"),
            gradientColor = obj.str("gradient_color"),
            showLegibilityGradient = obj.bool("show_legibility_gradient"),
            description = obj.str("description"),
            catalogId = obj.str("catalog_id"),
            inLibrary = obj.bool("in_library"),
            isFavorited = obj.bool("is_favorited"),
            canEdit = obj.bool("can_edit"),
            isFolder = obj.bool("is_folder"),
            dateAddedUnix = obj["date_added_unix"]?.jsonPrimitive?.longOrNull ?: 0L,
            concertStartIso = obj.str("concert_start_iso"),
            concertTimezone = obj.str("concert_timezone"),
            lyricsSnippet = obj.str("lyrics_snippet"),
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
            trackNumber = obj.int("track_number"),
            discNumber = obj.int("disc_number"),
            isExplicit = obj.bool("is_explicit"),
            isPopular = obj.bool("is_popular"),
            isUnavailable = obj.bool("is_unavailable"),
            artworkColors = obj.stringList("artwork_colors"),
            artistId = obj.str("artist_id"),
            albumId = obj.str("album_id"),
            artistCatalogId = obj.str("artist_catalog_id"),
            albumCatalogId = obj.str("album_catalog_id"),
            catalogId = obj.str("catalog_id"),
            shareUrl = obj.str("share_url"),
            inLibrary = obj.bool("in_library"),
            isFavorited = obj.bool("is_favorited"),
            isAutoplay = obj.bool("is_autoplay"),
            dateAddedUnix = obj["date_added_unix"]?.jsonPrimitive?.longOrNull ?: 0L,
            composerName = obj.str("composer_name"),
            lyricsSnippet = obj.str("lyrics_snippet"),
            rawJson = obj,
        )
    }

    private fun JsonObject.str(key: String): String =
        this[key]?.jsonPrimitive?.contentOrNull ?: ""

    private fun JsonObject.bool(key: String): Boolean =
        this[key]?.jsonPrimitive?.booleanOrNull ?: false

    private fun JsonObject.int(key: String): Int =
        this[key]?.jsonPrimitive?.intOrNull ?: 0

    private fun JsonObject.stringList(key: String): List<String> =
        (this[key] as? JsonArray).orEmpty()
            .mapNotNull { it.jsonPrimitive.contentOrNull }
            .filter { it.isNotBlank() }

    private fun startEventPolling() {
        viewModelScope.launch {
            AmuseicEngineNative.eventsFlow.collect { raw ->
                if (raw.length > 2) {
                    val array = withContext(Dispatchers.Default) {
                        runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull()
                    }
                    if (array != null) {
                        applyEventsArray(array)
                    }
                }
            }
        }
    }

    private fun applyEventsJson(raw: String) {
        val array = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull() ?: return
        applyEventsArray(array)
    }

    private fun applyEventsArray(array: JsonArray) {
        var shouldReloadCurrentRoute = false
        for (el in array) {
            runCatching {
                val obj = el as? JsonObject ?: return@runCatching
                when (obj["type"]?.jsonPrimitive?.content) {
                    "authChanged" -> {
                        val auth = obj["authenticated"]?.jsonPrimitive?.booleanOrNull ?: false
                        val prev = _uiState.value.isAuthenticated
                        _uiState.update { it.copy(isAuthenticated = auth) }
                        if (prev != auth) {
                            shouldReloadCurrentRoute = true
                        }
                    }
                    "authState" -> {
                        val auth = obj.bool("authenticated")
                        val busy = obj.bool("busy")
                        val needs2fa = obj.bool("needs_2fa")
                        val err = obj.str("error")
                        val displayName = obj.str("display_name")
                        val handle = obj.str("handle")
                        val avatar = obj.str("avatar_url")
                        val hasSub = obj.bool("has_subscription")
                        val prev = _uiState.value.isAuthenticated
                        val becameAuth = !prev && auth
                        _uiState.update { state ->
                            state.copy(
                                isAuthenticated = auth,
                                authBusy = busy,
                                authNeeds2fa = needs2fa,
                                authError = err,
                                userDisplayName = displayName.ifEmpty { if (auth) state.userDisplayName else "" },
                                userHandle = handle.ifEmpty { if (auth) state.userHandle else "" },
                                userAvatarUrl = avatar.ifEmpty { if (auth) state.userAvatarUrl else "" },
                                hasSubscription = if (auth) hasSub || state.hasSubscription else false,
                                showSignInSheet = if (becameAuth) false else state.showSignInSheet,
                                pages = if (prev != auth) emptyMap() else state.pages,
                                routeErrors = if (prev != auth) emptyMap() else state.routeErrors,
                            )
                        }
                        if (prev != auth) {
                            shouldReloadCurrentRoute = true
                        }
                    }
                    "playbackSnapshot" -> {
                        val snap = obj["snapshot"] as? JsonObject ?: return@runCatching
                        val hasTrack = snap.bool("has_track")
                        val title = snap.str("track_title")
                        val notice = snap.str("status_notice")
                        if (notice.isNotBlank() && notice != lastStatusNotice) {
                            lastStatusNotice = notice
                            _uiState.update { it.copy(statusMessage = notice) }
                        }
                        if (!hasTrack || title.isBlank()) return@runCatching
                        val isPlaying = snap.bool("is_playing")
                        val isLoading = snap.bool("is_loading")
                        val isPreview = snap.bool("is_preview")
                        val audioBadge = snap.str("audio_badge")
                        val audioDetail = snap.str("audio_detail")
                        val posMs = snap["position_ms"]?.jsonPrimitive?.longOrNull ?: 0L
                        val durMs = snap["duration_ms"]?.jsonPrimitive?.longOrNull ?: 0L
                        val shuffled = snap.bool("is_shuffled")
                        val repeat = when (snap.int("repeat_mode")) {
                            1 -> RepeatMode.One
                            2 -> RepeatMode.All
                            else -> RepeatMode.Off
                        }
                        val artUrl = resolveArtworkUrl(snap.str("track_artwork_url"), 480)
                        val trackId = snap.str("track_id")
                        val existingTrack = _uiState.value.nowPlaying?.takeIf {
                            it.track.id == trackId ||
                                (it.track.catalogId.isNotEmpty() && it.track.catalogId == trackId)
                        }?.track
                        val trackCatalogId = snap.str("track_catalog_id").ifBlank {
                            existingTrack?.catalogId.orEmpty()
                        }
                        val track = TrackUi(
                            id = trackId,
                            kind = snap.str("track_kind").ifEmpty { "songs" },
                            title = title,
                            artist = snap.str("track_artist"),
                            album = snap.str("track_album"),
                            artworkUrl = artUrl,
                            durationMs = durMs,
                            bgColor = snap.str("track_bg_color"),
                            isExplicit = snap.bool("track_is_explicit"),
                            artistId = snap.str("track_artist_id"),
                            albumId = snap.str("track_album_id"),
                            artistCatalogId = snap.str("track_artist_catalog_id").ifBlank {
                                existingTrack?.artistCatalogId.orEmpty()
                            },
                            albumCatalogId = snap.str("track_album_catalog_id").ifBlank {
                                existingTrack?.albumCatalogId.orEmpty()
                            },
                            catalogId = trackCatalogId,
                            isFavorited = existingTrack?.isFavorited ?: false,
                        )
                        val parsedQueue = (snap["queue"] as? JsonArray)
                            ?.mapNotNull { parseTrack(it) }
                        val parsedHistory = (snap["history"] as? JsonArray)
                            ?.mapNotNull { parseTrack(it) }
                        val autoplay = snap["autoplay_enabled"]?.jsonPrimitive?.booleanOrNull ?: true
                        val queueContextTitle = snap.str("queue_context_title")
                        val volume = snap["volume"]?.jsonPrimitive?.doubleOrNull ?: 1.0
                        val rawIsVideo = snap.bool("is_video")
                        val rawVideoUrl = snap.str("video_url")
                        val rawVideoSubs = snap.str("video_subtitles_json")
                        val rawVideoAudios = snap.str("video_audio_tracks_json")
                        val videoSeekSeq = snap["video_seek_seq"]?.jsonPrimitive?.longOrNull ?: 0L
                        val videoSeekMs = snap["video_seek_ms"]?.jsonPrimitive?.longOrNull ?: 0L
                        if (suppressVideoUntilInactive && !rawIsVideo && rawVideoUrl.isBlank()) {
                            suppressVideoUntilInactive = false
                        }
                        val effectiveIsVideo = if (suppressVideoUntilInactive) {
                            false
                        } else {
                            rawIsVideo || rawVideoUrl.isNotBlank() || (isLoading && isMusicVideoKind(track.kind))
                        }
                        val effectiveVideoUrl = if (suppressVideoUntilInactive) "" else rawVideoUrl
                        val effectiveVideoSubs = if (suppressVideoUntilInactive) "" else rawVideoSubs
                        val effectiveVideoAudios = if (suppressVideoUntilInactive) "" else rawVideoAudios
                        val sameTrackBeforeUpdate = existingTrack != null
                        if (!sameTrackBeforeUpdate) {
                            seekGraceUntilMs = 0L
                            lastTickTrackId = ""
                            lastTickPosMs = -1L
                        }
                        val effectivePosMs = if (sameTrackBeforeUpdate && android.os.SystemClock.elapsedRealtime() < seekGraceUntilMs) {
                            _positionMs.value
                        } else {
                            posMs
                        }
                        _positionMs.value = effectivePosMs
                        _uiState.update { state ->
                            val existing = state.nowPlaying
                            val sameTrack = existing != null && (
                                existing.track.id == track.id ||
                                    (track.catalogId.isNotEmpty() && existing.track.catalogId == track.catalogId) ||
                                    (existing.track.catalogId.isNotEmpty() && existing.track.catalogId == track.id) ||
                                    (track.catalogId.isNotEmpty() && existing.track.id == track.catalogId)
                                )
                            val updated = (existing ?: NowPlayingUi(
                                track = track,
                                showTranslation = state.settings.lyricsShowTranslation,
                                showTransliteration = state.settings.lyricsShowTransliteration,
                            )).copy(
                                track = track,
                                isPlaying = isPlaying,
                                isLoading = isLoading,
                                isPreview = isPreview,
                                audioBadge = audioBadge,
                                audioDetail = audioDetail,
                                positionMs = effectivePosMs,
                                shuffleEnabled = shuffled,
                                repeatMode = repeat,
                                autoplayEnabled = autoplay,
                                queueContextTitle = queueContextTitle,
                                sleepTimerMinutes = AmuseicPlaybackService.sleepTimerMinutes.value,
                                lyricsSongId = if (sameTrack) existing.lyricsSongId else "",
                                lyricsLoading = if (sameTrack) existing.lyricsLoading else true,
                                lyricsSynced = if (sameTrack) existing.lyricsSynced else false,
                                hasTranslations = if (sameTrack) existing.hasTranslations else false,
                                hasTransliterations = if (sameTrack) existing.hasTransliterations else false,
                                lyricsProvider = if (sameTrack) existing.lyricsProvider else "",
                                lyricsSource = if (sameTrack) existing.lyricsSource else "",
                                lyricsSourceUrl = if (sameTrack) existing.lyricsSourceUrl else "",
                                lyricsCurator = if (sameTrack) existing.lyricsCurator else "",
                                lyricsCuratorUrl = if (sameTrack) existing.lyricsCuratorUrl else "",
                                lyricsSongwriters = if (sameTrack) existing.lyricsSongwriters else emptyList(),
                                lyricsLines = if (sameTrack) existing.lyricsLines else emptyList(),
                                youlyPayloadJson = if (sameTrack) existing.youlyPayloadJson else "",
                                squareVideoUrl = if (sameTrack) existing.squareVideoUrl else "",
                                tallVideoUrl = if (sameTrack) existing.tallVideoUrl else "",
                                heroArtworkUrl = if (sameTrack) existing.heroArtworkUrl else "",
                                isVideo = effectiveIsVideo,
                                videoUrl = effectiveVideoUrl,
                                videoSubtitlesJson = effectiveVideoSubs,
                                videoAudioTracksJson = effectiveVideoAudios,
                                videoSeekSeq = videoSeekSeq,
                                videoSeekMs = videoSeekMs,
                            )
                            state.copy(
                                nowPlaying = updated,
                                queue = parsedQueue ?: state.queue,
                                playbackHistory = parsedHistory ?: state.playbackHistory,
                            )
                        }
                        AmuseicPlaybackService.sync(
                            context = getApplication(),
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            artworkUrl = track.artworkUrl,
                            isPlaying = isPlaying,
                            positionMs = effectivePosMs,
                            durationMs = durMs,
                            volume = volume,
                            trackId = track.id,
                            trackKind = track.kind,
                            isFavorited = track.isFavorited,
                            isShuffled = shuffled,
                            repeatMode = when (repeat) {
                                RepeatMode.One -> 1
                                RepeatMode.All -> 2
                                RepeatMode.Off -> 0
                            },
                        )
                    }
                    "positionTick" -> {
                        val posMs = obj["position_ms"]?.jsonPrimitive?.longOrNull ?: return@runCatching
                        val durMs = obj["duration_ms"]?.jsonPrimitive?.longOrNull ?: 0L
                        val tickTrackId = obj.str("track_id")
                        val cur = _uiState.value.nowPlaying
                        val matchesCurTrack = tickTrackId.isBlank() ||
                            cur == null ||
                            cur.track.id.isBlank() ||
                            cur.track.id == tickTrackId ||
                            (cur.track.catalogId.isNotBlank() && cur.track.catalogId == tickTrackId)
                        if (!matchesCurTrack) {
                            val nowElapsed = android.os.SystemClock.elapsedRealtime()
                            if (nowElapsed - lastSnapshotResyncMs >= 1000L) {
                                lastSnapshotResyncMs = nowElapsed
                                AmuseicEngineNative.dispatchCommand("""{"type":"syncPlaybackSnapshot"}""")
                            }
                            return@runCatching
                        }
                        val nowElapsed = android.os.SystemClock.elapsedRealtime()
                        if (nowElapsed >= seekGraceUntilMs) {
                            _positionMs.value = posMs
                        }
                        val effectiveTickId = tickTrackId.ifBlank { cur?.track?.id.orEmpty() }
                        val isAdvancing = posMs > 0L && effectiveTickId == lastTickTrackId && posMs != lastTickPosMs
                        lastTickTrackId = effectiveTickId
                        lastTickPosMs = posMs
                        val needsDurationUpdate = durMs > 0L && (cur?.track?.durationMs ?: 0L) != durMs
                        val needsPlayHeal = cur != null && isAdvancing && (cur.isLoading || !cur.isPlaying)
                        if (needsDurationUpdate || needsPlayHeal) {
                            _uiState.update { state ->
                                val active = state.nowPlaying ?: return@update state
                                val matchesActive = tickTrackId.isBlank() ||
                                    active.track.id.isBlank() ||
                                    active.track.id == tickTrackId ||
                                    (active.track.catalogId.isNotBlank() && active.track.catalogId == tickTrackId)
                                if (!matchesActive) {
                                    return@update state
                                }
                                state.copy(
                                    nowPlaying = active.copy(
                                        track = if (durMs > 0L && active.track.durationMs != durMs) {
                                            active.track.copy(durationMs = durMs)
                                        } else {
                                            active.track
                                        },
                                        isLoading = if (needsPlayHeal) false else active.isLoading,
                                        isPlaying = if (needsPlayHeal) true else active.isPlaying,
                                    ),
                                )
                            }
                        }
                        if (cur != null && isAdvancing && (cur.isLoading || cur.lyricsLoading)) {
                            if (nowElapsed - lastSnapshotResyncMs >= 2000L) {
                                lastSnapshotResyncMs = nowElapsed
                                AmuseicEngineNative.dispatchCommand("""{"type":"syncPlaybackSnapshot"}""")
                            }
                        }
                    }
                    "trackEditorialMedia" -> {
                        val trackId = obj.str("track_id")
                        val squareUrl = obj.str("square_video_url")
                        val tallUrl = obj.str("tall_video_url")
                        val heroUrl = resolveArtworkUrl(obj.str("hero_artwork_url"), 720)
                        _uiState.update { state ->
                            val cur = state.nowPlaying ?: return@update state
                            if (cur.track.id != trackId) return@update state
                            state.copy(
                                nowPlaying = cur.copy(
                                    squareVideoUrl = squareUrl,
                                    tallVideoUrl = tallUrl,
                                    heroArtworkUrl = heroUrl,
                                ),
                            )
                        }
                    }
                    "trackFavoriteState" -> {
                        val trackId = obj.str("track_id")
                        val fav = obj.bool("is_favorited")
                        _uiState.update { state ->
                            val cur = state.nowPlaying ?: return@update state
                            if (cur.track.id != trackId) return@update state
                            state.copy(
                                nowPlaying = cur.copy(track = cur.track.copy(isFavorited = fav)),
                            )
                        }
                    }
                    "integrationStatus" -> {
                        val lfm = obj.str("lastfm")
                        val lb = obj.str("listenbrainz")
                        _uiState.update { state ->
                            state.copy(
                                integrationLastfmStatus = lfm.ifBlank { state.integrationLastfmStatus },
                                integrationListenbrainzStatus = lb.ifBlank { state.integrationListenbrainzStatus },
                            )
                        }
                    }
                    "lastfmAuthPending" -> {
                        val token = obj.str("token")
                        val authUrl = obj.str("auth_url")
                        _uiState.update {
                            it.copy(
                                lastfmPendingToken = token,
                                lastfmAuthUrl = authUrl,
                            )
                        }
                    }
                    "lyricsData" -> {
                        val songId = obj.str("song_id")
                        val provider = obj.str("provider")
                        val lyricsSource = obj.str("lyrics_source")
                        val lyricsSourceUrl = obj.str("lyrics_source_url")
                        val lyricsCurator = obj.str("lyrics_curator")
                        val lyricsCuratorUrl = obj.str("lyrics_curator_url")
                        val synced = obj.bool("is_synced")
                        val hasTrans = obj.bool("has_translations")
                        val hasTranslit = obj.bool("has_transliterations")
                        val songwriters = obj.stringList("songwriters")
                        val youlyPayloadJson = obj.str("youly_payload_json")
                        val lines = (obj["lines"] as? JsonArray).orEmpty().mapNotNull { lineEl ->
                            val lineObj = lineEl as? JsonObject ?: return@mapNotNull null
                            val text = lineObj.str("text")
                            if (text.isBlank()) return@mapNotNull null
                            val words = (lineObj["words"] as? JsonArray).orEmpty().mapNotNull { wEl ->
                                val wObj = wEl as? JsonObject ?: return@mapNotNull null
                                val content = wObj.str("content")
                                if (content.isEmpty()) return@mapNotNull null
                                LyricWordUi(
                                    beginMs = wObj["begin_ms"]?.jsonPrimitive?.longOrNull ?: 0L,
                                    endMs = wObj["end_ms"]?.jsonPrimitive?.longOrNull ?: 0L,
                                    content = content,
                                    hasTrailingWhitespace = wObj["has_trailing_whitespace"]?.jsonPrimitive?.booleanOrNull ?: true,
                                )
                            }
                            LyricLineUi(
                                beginMs = lineObj["begin_ms"]?.jsonPrimitive?.longOrNull ?: 0L,
                                endMs = lineObj["end_ms"]?.jsonPrimitive?.longOrNull ?: 0L,
                                text = text,
                                alignRight = lineObj.bool("align_right"),
                                words = words,
                                translation = lineObj.str("translation"),
                                transliteration = lineObj.str("transliteration"),
                            )
                        }
                        _uiState.update { state ->
                            val cur = state.nowPlaying ?: return@update state
                            val matchesCurrent = cur.track.id.isEmpty() ||
                                cur.track.id == songId ||
                                (cur.track.catalogId.isNotEmpty() && cur.track.catalogId == songId)
                            if (!matchesCurrent) {
                                return@update state
                            }
                            state.copy(
                                nowPlaying = cur.copy(
                                    lyricsSongId = songId,
                                    lyricsLoading = false,
                                    lyricsSynced = synced,
                                    hasTranslations = hasTrans,
                                    hasTransliterations = hasTranslit,
                                    lyricsProvider = provider,
                                    lyricsSource = lyricsSource,
                                    lyricsSourceUrl = lyricsSourceUrl,
                                    lyricsCurator = lyricsCurator,
                                    lyricsCuratorUrl = lyricsCuratorUrl,
                                    lyricsSongwriters = songwriters,
                                    lyricsLines = lines,
                                    youlyPayloadJson = youlyPayloadJson,
                                ),
                            )
                        }
                    }
                    "librarySyncProgress" -> {
                        val progress = obj["progress"] as? JsonObject
                        val active = progress?.get("active")?.jsonPrimitive?.booleanOrNull ?: false
                        val rawStage = progress?.get("stage")?.jsonPrimitive?.content ?: "idle"
                        val normalized = if (active && rawStage.lowercase() !in setOf("", "idle", "ready", "done", "complete", "error")) {
                            rawStage
                        } else {
                            "idle"
                        }
                        _uiState.update { it.copy(syncStage = normalized) }
                    }
                    "librarySongsWindow" -> {
                        val offset = obj.int("offset")
                        val sortKey = obj.str("sort_key").ifEmpty { "title" }
                        val ascending = obj["ascending"]?.jsonPrimitive?.booleanOrNull ?: true
                        val hasMore = obj.bool("has_more")
                        val incoming = (obj["tracks"] as? JsonArray).orEmpty().mapNotNull { parseTrack(it) }
                        _uiState.update { state ->
                            val existingPage = state.pages["/library/songs"]
                            val nextPages = if (existingPage != null) {
                                val nextTracks = if (offset == 0) {
                                    incoming
                                } else {
                                    val seen = existingPage.tracks.mapTo(HashSet()) { it.id }
                                    existingPage.tracks + incoming.filter { it.id !in seen }
                                }
                                state.pages + ("/library/songs" to existingPage.copy(tracks = nextTracks))
                            } else {
                                state.pages
                            }
                            state.copy(
                                pages = nextPages,
                                librarySongsHasMore = hasMore,
                                librarySongsLoadingMore = false,
                                librarySongsSortKey = sortKey,
                                librarySongsSortAsc = ascending,
                            )
                        }
                    }
                    "searchHistoryLoaded" -> {
                        val parsed = parseRecentSearchHistoryJson(obj.str("history_json"))
                        if (parsed.isNotEmpty()) {
                            uiPrefs.edit().putString("search_history_json", serializeRecentSearchHistoryJson(parsed)).apply()
                            _uiState.update { it.copy(recentSearchItems = parsed) }
                        }
                    }
                    "settingsState" -> {
                        val bands = (obj["eq_bands"] as? JsonArray)
                            ?.mapNotNull { it.jsonPrimitive.doubleOrNull?.toFloat() }
                            ?.takeIf { it.size == 10 }
                        val legacyRecent = obj.stringList("recent_searches")
                        val providerOrder = obj["lyrics_provider_order"]?.jsonPrimitive?.contentOrNull
                            ?.split(',')
                            ?.map { it.trim() }
                            ?.filter { it.isNotEmpty() }
                            ?.takeIf { it.isNotEmpty() }
                            ?: obj.stringList("lyrics_provider_order").ifEmpty { listOf("kpoe", "lrcred", "unison", "lrclib") }
                        val sourceOrder = obj["lyrics_source_order"]?.jsonPrimitive?.contentOrNull
                            ?.split(',')
                            ?.map { it.trim() }
                            ?.filter { it.isNotEmpty() }
                            ?.takeIf { it.isNotEmpty() }
                            ?: listOf("lyricsplus", "qq")
                        _uiState.update { state ->
                            val cur = state.settings
                            val migratedRecent = if (state.recentSearchItems.isEmpty() && legacyRecent.isNotEmpty()) {
                                legacyRecent.map { term ->
                                    RecentSearchItemUi(
                                        key = "term:${term.lowercase()}",
                                        kind = "term",
                                        title = term,
                                    )
                                }
                            } else {
                                state.recentSearchItems
                            }
                            state.copy(
                                recentSearchItems = migratedRecent,
                                settings = SettingsUi(
                                    audioQuality = obj.str("audio_quality").ifEmpty { "aac" },
                                    soundCheck = obj.bool("sound_check"),
                                    gaplessPlayback = obj["gapless_playback"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    crossfadeMode = obj.str("crossfade_mode").ifEmpty { "automatic" },
                                    crossfadeDurationSec = obj.int("crossfade_duration_sec").takeIf { it > 0 } ?: 5,
                                    lyricsExternalEnabled = obj["lyrics_external_enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    lyricsOfflineRomanization = obj.bool("lyrics_offline_romanization"),
                                    lyricsPreferExternal = obj.bool("lyrics_prefer_external"),
                                    lyricsPreferredProvider = obj.str("lyrics_preferred_provider").ifEmpty { "auto" },
                                    lyricsProviderOrder = providerOrder,
                                    lyricsSourceOrder = sourceOrder,
                                    lyricsPreferUnisonVideo = obj.bool("lyrics_prefer_unison_video"),
                                    lyricsCacheStrategy = obj.str("lyrics_cache_strategy").ifEmpty { "aggressive" },
                                    colorMode = obj.str("color_mode").ifEmpty { "auto" },
                                    accentPreset = obj.str("accent_preset").ifEmpty { "blue" },
                                    increasedContrast = obj.bool("increased_contrast"),
                                    ambientPageTint = cur.ambientPageTint,
                                    reducedMotion = obj.bool("reduced_motion"),
                                    dynamicColor = cur.dynamicColor,
                                    artworkDynamicColor = cur.artworkDynamicColor,
                                    downloadAudioQuality = obj.str("download_audio_quality").ifEmpty { "aac" },
                                    downloadDolbyAtmos = obj.bool("download_dolby_atmos"),
                                    appLanguage = obj.str("app_language").ifEmpty { "auto" },
                                    storefront = obj.str("storefront"),
                                    eqEnabled = obj.bool("eq_enabled"),
                                    eqPreset = obj.str("eq_preset").ifEmpty { "Flat" },
                                    eqBands = bands ?: cur.eqBands,
                                    eqPreampDb = obj["eq_preamp_db"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f,
                                    eqAutoPreamp = obj["eq_auto_preamp"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    eqLimiterEnabled = obj["eq_limiter_enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    eqLimiterCeilingDb = obj["eq_limiter_ceiling_db"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: -0.5f,
                                    eqBandQ = obj["eq_band_q"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 1.41f,
                                    eqBalance = obj["eq_balance"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f,
                                    eqSubsonicHpfHz = obj["eq_subsonic_hpf_hz"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f,
                                    eqCrossfeed = obj["eq_crossfeed"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f,
                                    eqBassBoost = obj["eq_bass_boost"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f,
                                    eqBassFreqHz = obj["eq_bass_freq_hz"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 85f,
                                    eqClarity = obj["eq_clarity"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f,
                                    eqClarityFreqHz = obj["eq_clarity_freq_hz"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 3500f,
                                    eqSpatializer = obj["eq_spatializer"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f,
                                    eqMonoDownmix = obj.bool("eq_mono_downmix"),
                                    useListeningHistory = obj["use_listening_history"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    animatedArt = obj["animated_art"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    lyricsBlurInactive = obj["lyrics_blur_inactive"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    lyricsFontSize = obj.int("lyrics_font_size").takeIf { it > 0 } ?: 34,
                                    listenbrainzEnabled = obj.bool("listenbrainz_enabled"),
                                    listenbrainzToken = obj.str("listenbrainz_token"),
                                    listenbrainzUsername = obj.str("listenbrainz_username"),
                                    listenbrainzScrobblePercent = obj.int("listenbrainz_scrobble_percent").takeIf { it in 25..95 } ?: 50,
                                    lastfmEnabled = obj.bool("lastfm_enabled"),
                                    lastfmApiKey = obj.str("lastfm_api_key"),
                                    lastfmApiSecret = obj.str("lastfm_api_secret"),
                                    lastfmSessionKey = obj.str("lastfm_session_key"),
                                    lastfmUsername = obj.str("lastfm_username"),
                                    lastfmScrobblePercent = obj.int("lastfm_scrobble_percent").takeIf { it in 25..95 } ?: 50,
                                    songCacheEnabled = obj["song_cache_enabled"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    songCacheMaxMb = obj["song_cache_max_mb"]?.jsonPrimitive?.longOrNull ?: 512L,
                                    lyricsShowTranslation = obj.bool("lyrics_show_translation"),
                                    lyricsShowTransliteration = obj.bool("lyrics_show_transliteration"),
                                    restrictMusicVideos = obj.bool("restrictions_restrict_music_videos"),
                                    startupRoute = obj.str("startup_route").ifEmpty { "/home" },
                                    notifyArtistsAndShows = obj["notify_artists_and_shows"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    notifyFriends = obj["notify_friends"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    lyricsRelaxScroll = obj.bool("lyrics_relax_scroll"),
                                    lyricsLargerTextMode = obj.str("lyrics_larger_text_mode").ifEmpty { "lyrics" },
                                    lyricsCompactPronunciation = obj["lyrics_compact_pronunciation"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    lyricsPronounceLatinWords = obj["lyrics_pronounce_latin_words"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    albumsSortKey = obj.str("albums_sort_key").ifEmpty { "title" },
                                    albumsSortAsc = obj["albums_sort_asc"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    restrictionsPinHash = obj.str("restrictions_pin_hash"),
                                    restrictionsMoviesRating = obj.str("restrictions_movies_rating").ifEmpty { "allow_all" },
                                    restrictionsTvRating = obj.str("restrictions_tv_rating").ifEmpty { "allow_all" },
                                    allowExplicitContent = obj["allow_explicit_content"]?.jsonPrimitive?.booleanOrNull ?: true,
                                    singBackend = obj.str("sing_backend").ifEmpty { "auto" },
                                    singModel = obj.str("sing_model"),
                                    lyricsTranslationProvider = obj.str("lyrics_translation_provider").ifEmpty { "google" },
                                    lyricsRomanizationProvider = obj.str("lyrics_romanization_provider").ifEmpty { "offline" },
                                    lyricsTransliterationTargetScript = obj.str("lyrics_transliteration_target_script").ifEmpty { "latin" },
                                    lyricsOverrideTranslateTarget = obj.bool("lyrics_override_translate_target"),
                                    lyricsCustomTranslateTarget = obj.str("lyrics_custom_translate_target"),
                                    lyricsCustomKpoeUrl = obj.str("lyrics_custom_kpoe_url"),
                                    lyricsGeminiApiKey = obj.str("lyrics_gemini_api_key"),
                                    lyricsGeminiModel = obj.str("lyrics_gemini_model").ifEmpty { "gemini-2.5-flash" },
                                    lyricsGeminiRomanizationModel = obj.str("lyrics_gemini_romanization_model").ifEmpty { "gemini-2.5-flash" },
                                    lyricsOpenRouterApiKey = obj.str("lyrics_open_router_api_key"),
                                    lyricsOpenRouterModel = obj.str("lyrics_open_router_model").ifEmpty { "google/gemini-2.0-flash-001" },
                                    lyricsDeeplApiKey = obj.str("lyrics_deepl_api_key"),
                                    lyricsOverrideGeminiPrompt = obj.bool("lyrics_override_gemini_prompt"),
                                    lyricsCustomGeminiPrompt = obj.str("lyrics_custom_gemini_prompt"),
                                    lyricsOverrideGeminiRomanizePrompt = obj.bool("lyrics_override_gemini_romanize_prompt"),
                                    lyricsCustomGeminiRomanizePrompt = obj.str("lyrics_custom_gemini_romanize_prompt"),
                                    libraryVisibleSections = obj.stringList("library_visible_sections"),
                                    librarySectionOrder = obj.stringList("library_section_order"),
                                    castTvVisuals = obj.bool("cast_tv_visuals"),
                                    castTvPreset = obj.str("cast_tv_preset").ifEmpty { "1080p60" },
                                    castTvBitrateKbps = obj.int("cast_tv_bitrate_kbps").takeIf { it > 0 } ?: 8000,
                                    castLocalScreen = obj.bool("cast_local_screen"),
                                    dolbyPassthrough = obj.bool("dolby_passthrough"),
                                    wrapperEnabled = obj.bool("wrapper_enabled"),
                                    wrapperUrl = obj.str("wrapper_url"),
                                    videoCcLanguage = obj.str("video_cc_language"),
                                ),
                                nowPlaying = state.nowPlaying?.copy(
                                    showTranslation = obj.bool("lyrics_show_translation"),
                                    showTransliteration = obj.bool("lyrics_show_transliteration"),
                                ),
                            )
                        }
                        if (!startupRouteApplied) {
                            startupRouteApplied = true
                            val bootRoute = obj.str("startup_route").trim()
                            val current = _uiState.value.currentRoute
                            if (bootRoute.isNotEmpty() && bootRoute != "/home" && (current == "/home" || current == "/")) {
                                when (bootRoute) {
                                    "/new" -> selectTab(NavTab.New)
                                    "/radio" -> selectTab(NavTab.Radio)
                                    "/search" -> selectTab(NavTab.Search)
                                    "/library", "/library/recently-added" -> selectTab(NavTab.Library)
                                    else -> navigateTo(bootRoute)
                                }
                            }
                        }
                    }
                    "offlineStatusUpdated" -> {
                        val downloaded = obj.stringList("downloaded_ids").toSet()
                        val downloading = obj.stringList("downloading_ids").toSet()
                        _uiState.update {
                            it.copy(
                                downloadedTrackIds = downloaded,
                                downloadingTrackIds = downloading,
                            )
                        }
                    }
                    "playlistSuggestionsUpdated" -> {
                        val playlistId = obj.str("playlist_id")
                        val shelfEl = obj["shelf"]
                        val parsedShelf = shelfEl?.let { parseShelf(it) }
                        if (playlistId.isNotBlank() && parsedShelf != null) {
                            _uiState.update { state ->
                                val updatedPages = state.pages.mapValues { (_, page) ->
                                    if (page.resourceId == playlistId || page.path.endsWith("/$playlistId")) {
                                        val rest = page.shelves.filterNot { it.kind == "suggested_songs" }
                                        page.copy(shelves = rest + parsedShelf)
                                    } else {
                                        page
                                    }
                                }
                                state.copy(pages = updatedPages)
                            }
                        }
                    }
                    "pinsUpdated" -> {
                        val parsedPins = (obj["pins"] as? JsonArray).orEmpty().mapNotNull { el ->
                            val p = el as? JsonObject ?: return@mapNotNull null
                            val id = p.str("id")
                            val title = p.str("title")
                            if (id.isBlank() || title.isBlank()) return@mapNotNull null
                            PinUi(
                                id = id,
                                kind = p.str("kind"),
                                title = title,
                                subtitle = p.str("subtitle"),
                                artworkUrl = resolveArtworkUrl(p.str("artwork_url"), 320),
                                routePath = p.str("route_path"),
                            )
                        }
                        _uiState.update { it.copy(pins = parsedPins) }
                    }
                    "localeChanged" -> {
                        _uiState.update { state ->
                            state.copy(
                                pages = emptyMap(),
                                routeErrors = emptyMap(),
                            )
                        }
                        shouldReloadCurrentRoute = true
                    }
                    "libraryRefreshed" -> {
                        _uiState.update { state ->
                            state.copy(
                                pages = state.pages.filterKeys { key ->
                                    !key.startsWith("/library") && !key.startsWith("/playlist/")
                                },
                            )
                        }
                        val cur = _uiState.value.currentRoute
                        if (cur.startsWith("/library") || cur.startsWith("/playlist/")) {
                            shouldReloadCurrentRoute = true
                        }
                    }
                    "log" -> {
                        if (obj.str("level") == "error") {
                            val msg = obj.str("message")
                            if (msg.isNotBlank()) {
                                _uiState.update { it.copy(statusMessage = msg) }
                            }
                        }
                    }
                    "socialProfileEditorData" -> {
                        val rawData = obj.str("data_json")
                        runCatching {
                            val dataObj = json.parseToJsonElement(rawData).jsonObject
                            val playlists = (dataObj["shareable_playlists"] as? JsonArray)?.mapNotNull { el ->
                                val p = el as? JsonObject ?: return@mapNotNull null
                                val pid = p.str("id")
                                if (pid.isBlank()) return@mapNotNull null
                                ShareablePlaylistUi(
                                    id = pid,
                                    name = p.str("name"),
                                    artworkUrl = resolveArtworkUrl(p.str("artwork_url"), 160),
                                    isPublic = p.bool("is_public"),
                                    trackCount = p.int("track_count"),
                                )
                            }.orEmpty()
                            val editor = SocialProfileEditorUi(
                                id = dataObj.str("id"),
                                name = dataObj.str("name"),
                                handle = dataObj.str("handle"),
                                artworkUrl = resolveArtworkUrl(dataObj.str("artwork_url"), 320),
                                isPrivate = dataObj.bool("is_private"),
                                hideListeningTo = dataObj.bool("hide_listening_to"),
                                suggestedHandles = dataObj.stringList("suggested_handles"),
                                shareablePlaylists = playlists,
                            )
                            _uiState.update {
                                it.copy(
                                    profileEditor = editor,
                                    profileEditorLoading = false,
                                    profileEditorError = "",
                                )
                            }
                        }.onFailure {
                            _uiState.update {
                                it.copy(
                                    profileEditorLoading = false,
                                    profileEditorError = "Failed to parse profile details.",
                                )
                            }
                        }
                    }
                    "socialSearchResults" -> {
                        val rawProfiles = obj.str("profiles_json")
                        val parsed = runCatching {
                            val root = json.parseToJsonElement(rawProfiles)
                            val arr = when (root) {
                                is JsonArray -> root
                                is JsonObject -> (root["data"] as? JsonArray)
                                    ?: ((root["results"] as? JsonObject)?.get("social-profiles") as? JsonObject)
                                        ?.get("data") as? JsonArray
                                    ?: emptyList()
                                else -> emptyList()
                            }
                            arr.mapNotNull { el ->
                                val item = el as? JsonObject ?: return@mapNotNull null
                                val attrs = (item["attributes"] as? JsonObject) ?: item
                                val id = item.str("id").ifBlank { attrs.str("id") }
                                val name = attrs.str("name").ifBlank { attrs.str("displayName") }
                                if (id.isBlank() || name.isBlank()) return@mapNotNull null
                                val artObj = attrs["artwork"] as? JsonObject
                                val rawArt = artObj?.str("url") ?: attrs.str("artwork_url")
                                SocialProfileResultUi(
                                    id = id,
                                    name = name,
                                    handle = attrs.str("handle"),
                                    artworkUrl = if (rawArt.isNotBlank()) resolveArtworkUrl(rawArt, 160) else "",
                                    isFollowing = attrs.bool("isFollowing") || attrs.bool("is_following"),
                                    isPrivate = attrs.bool("isPrivate") || attrs.bool("is_private"),
                                )
                            }
                        }.getOrElse { emptyList() }
                        _uiState.update { state ->
                            state.copy(
                                socialSearchResults = parsed,
                                socialSearchLoading = false,
                            )
                        }
                    }
                    "profileUpdated" -> {
                        val displayName = obj.str("display_name")
                        val handle = obj.str("handle")
                        val rawAvatar = obj.str("avatar_url")
                        val resolvedAvatar = if (rawAvatar.isNotBlank()) resolveArtworkUrl(rawAvatar, 240) else ""
                        _uiState.update { state ->
                            state.copy(
                                userDisplayName = displayName.ifBlank { state.userDisplayName },
                                userHandle = handle.ifBlank { state.userHandle },
                                userAvatarUrl = resolvedAvatar,
                                pages = state.pages.filterKeys { !it.startsWith("/profile/") },
                            )
                        }
                        if (_uiState.value.currentRoute.startsWith("/profile/")) {
                            shouldReloadCurrentRoute = true
                        }
                    }
                    "castDevices" -> {
                        val rawDevices = obj.str("devices_json")
                        val scanning = obj.bool("scanning")
                        val parsed = runCatching {
                            val arr = json.parseToJsonElement(rawDevices) as? JsonArray ?: return@runCatching emptyList()
                            arr.mapNotNull { el ->
                                val d = el as? JsonObject ?: return@mapNotNull null
                                val id = d.str("id")
                                val name = d.str("name")
                                if (id.isBlank() || name.isBlank()) return@mapNotNull null
                                CastDeviceUi(
                                    id = id,
                                    name = name,
                                    protocol = d.str("protocol"),
                                    host = d.str("host"),
                                    port = d.int("port"),
                                    model = d.str("model"),
                                )
                            }
                        }.getOrElse { emptyList() }
                        _uiState.update { state ->
                            state.copy(
                                cast = state.cast.copy(
                                    devices = if (parsed.isNotEmpty() || !scanning) parsed else state.cast.devices,
                                    scanning = scanning,
                                ),
                            )
                        }
                    }
                    "castStatus" -> {
                        val active = obj.bool("active")
                        val connecting = obj.bool("connecting")
                        val deviceId = obj.str("device_id")
                        val deviceName = obj.str("device_name")
                        val protocol = obj.str("protocol")
                        val err = obj.str("error")
                        _uiState.update { state ->
                            state.copy(
                                cast = state.cast.copy(
                                    active = active,
                                    connecting = connecting,
                                    deviceId = deviceId,
                                    deviceName = deviceName,
                                    protocol = protocol,
                                    error = err,
                                ),
                                statusMessage = if (err.isNotBlank()) err else state.statusMessage,
                            )
                        }
                    }
                    "singState" -> {
                        val available = obj.bool("available")
                        val enabled = obj.bool("enabled")
                        val downloading = obj.bool("downloading")
                        val progress = obj["download_progress"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f
                        val vocalLevel = obj["vocal_level"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0.2f
                        val status = obj.str("status")
                        _uiState.update { state ->
                            state.copy(
                                sing = SingUi(
                                    available = available,
                                    enabled = enabled,
                                    downloading = downloading,
                                    downloadProgress = progress.coerceIn(0f, 1f),
                                    vocalLevel = vocalLevel.coerceIn(0f, 1f),
                                    status = status,
                                ),
                            )
                        }
                    }
                    "resolvedRoute" -> {
                        val route = obj.str("route")
                        if (route.isNotBlank()) {
                            handleResolvedRoute(route)
                        }
                    }
                    "lyricsSnippetLoaded" -> {
                        val songId = obj.str("song_id")
                        val rawPayload = obj.str("payload_json")
                        val parsedObj = runCatching { json.parseToJsonElement(rawPayload).jsonObject }.getOrNull()
                        val shareUrl = parsedObj?.str("share_url").orEmpty()
                        val lines = parsedObj?.stringList("lines").orEmpty()
                        val err = parsedObj?.str("error").orEmpty()
                        _uiState.update { state ->
                            state.copy(
                                lyricsSnippet = state.lyricsSnippet.copy(
                                    songId = songId.ifBlank { state.lyricsSnippet.songId },
                                    shareUrl = shareUrl,
                                    lines = if (lines.isNotEmpty()) lines else state.lyricsSnippet.lines,
                                    loading = false,
                                    error = err,
                                ),
                            )
                        }
                    }
                    "playlistAddSearchResults" -> {
                        val query = obj.str("query")
                        val rawTracks = obj.str("tracks_json")
                        val tracks = runCatching {
                            json.parseToJsonElement(rawTracks).jsonArray.mapNotNull { parseTrack(it) }
                        }.getOrDefault(emptyList())
                        _uiState.update { state ->
                            if (state.playlistAddSearchQuery.trim() != query.trim() && query.isNotBlank()) return@update state
                            state.copy(
                                playlistAddSearchLoading = false,
                                playlistAddSearchResults = tracks,
                            )
                        }
                    }
                    "librarySongsFound" -> {
                        val query = obj.str("query")
                        val rawTracks = obj.str("tracks_json")
                        val tracks = runCatching {
                            json.parseToJsonElement(rawTracks).jsonArray.mapNotNull { parseTrack(it) }
                        }.getOrDefault(emptyList())
                        _uiState.update { state ->
                            if (state.librarySongFilterQuery.trim() != query.trim() && query.isNotBlank()) return@update state
                            state.copy(
                                librarySongFilterLoading = false,
                                librarySongFilterResults = tracks,
                            )
                        }
                    }
                    "libraryArtistsFound" -> {
                        val query = obj.str("query")
                        val ids = obj.stringList("artist_ids").toSet()
                        _uiState.update { state ->
                            if (state.libraryArtistFilterQuery.trim() != query.trim() && query.isNotBlank()) return@update state
                            state.copy(
                                libraryArtistFilterLoading = false,
                                libraryArtistFilterIds = ids,
                            )
                        }
                    }
                    "concertLocationsFound" -> {
                        val query = obj.str("query")
                        val rawLocs = obj.str("locations_json")
                        val locs = runCatching {
                            json.parseToJsonElement(rawLocs).jsonArray.mapNotNull { el ->
                                val o = el as? JsonObject ?: return@mapNotNull null
                                val lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                                val lon = o["lon"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
                                val display = o.str("display_name").ifBlank { o.str("name") }
                                val name = o.str("name").ifBlank { display.substringBefore(",") }
                                val geohash = o.str("geohash")
                                ConcertLocationUi(name = name, displayName = display, lat = lat, lon = lon, geohash = geohash)
                            }
                        }.getOrDefault(emptyList())
                        _uiState.update { state ->
                            if (state.concertLocationQuery.trim() != query.trim() && query.isNotBlank()) return@update state
                            state.copy(
                                concertLocationLoading = false,
                                concertLocations = locs,
                            )
                        }
                    }
                    "songCustomLyricsLoaded" -> {
                        val trackId = obj.str("track_id")
                        val lyrics = obj.str("lyrics")
                        val err = obj.str("error")
                        _uiState.update { state ->
                            if (state.editSongTagsTrackId != trackId && trackId.isNotBlank()) return@update state
                            state.copy(
                                editSongCustomLyrics = lyrics,
                                editSongCustomLyricsLoading = false,
                                editSongTagsError = if (err.isNotBlank()) err else state.editSongTagsError,
                            )
                        }
                    }
                    "songTagsLoaded" -> {
                        val trackId = obj.str("track_id")
                        val daapId = obj["daap_id"]?.jsonPrimitive?.longOrNull ?: 0L
                        val rawTags = obj.str("tags_json")
                        val loading = obj.bool("loading")
                        val err = obj.str("error")
                        val parsedTags = if (rawTags.isNotBlank()) {
                            runCatching {
                                val t = json.parseToJsonElement(rawTags).jsonObject
                                SongTagsUi(
                                    title = t.str("title"),
                                    artist = t.str("artist"),
                                    album = t.str("album"),
                                    albumArtist = t.str("album_artist"),
                                    genre = t.str("genre"),
                                    composer = t.str("composer"),
                                    comment = t.str("comment"),
                                    year = t.int("year"),
                                    trackNumber = t.int("track_number"),
                                    trackCount = t.int("track_count"),
                                    discNumber = t.int("disc_number"),
                                    discCount = t.int("disc_count"),
                                    compilation = t.bool("compilation"),
                                )
                            }.getOrNull()
                        } else {
                            null
                        }
                        _uiState.update { state ->
                            if (state.editSongTagsTrackId != trackId && trackId.isNotBlank()) return@update state
                            state.copy(
                                editSongTags = parsedTags ?: state.editSongTags,
                                editSongTagsDaapId = if (daapId > 0L) daapId else state.editSongTagsDaapId,
                                editSongTagsOriginalJson = if (rawTags.isNotBlank()) rawTags else state.editSongTagsOriginalJson,
                                editSongTagsLoading = loading,
                                editSongTagsError = err,
                            )
                        }
                    }
                    "actionResult" -> {
                        val action = obj.str("action")
                        val actionId = obj.str("id")
                        val ok = obj.bool("ok")
                        val msg = obj.str("message")
                        val isCollabAction = action.contains("Collaboration") || action.contains("Collaborator") || action == "changePlaylistInviteType" || action == "resetPlaylistInviteLink"
                        if (!ok) {
                            _uiState.update { state ->
                                state.copy(
                                    statusMessage = msg.ifBlank { state.statusMessage },
                                    librarySongsLoadingMore = if (action == "loadLibrarySongsWindow") false else state.librarySongsLoadingMore,
                                    profileEditorLoading = if (action == "loadSocialProfileEditor") false else state.profileEditorLoading,
                                    profileEditorSaving = if (action == "saveSocialProfile") false else state.profileEditorSaving,
                                    profileEditorError = if (action == "loadSocialProfileEditor" || action == "saveSocialProfile") {
                                        msg.ifBlank { "Profile update failed." }
                                    } else {
                                        state.profileEditorError
                                    },
                                    showMaxPinsDialog = if (action == "pin" && msg.contains("Maximum", ignoreCase = true)) true else state.showMaxPinsDialog,
                                    collabBusy = if (isCollabAction) false else state.collabBusy,
                                    collabError = if (isCollabAction) msg.ifBlank { "Collaboration action failed." } else state.collabError,
                                    restrictionsPinError = if (action == "verifyRestrictionsPin") msg.ifBlank { "Incorrect PIN" } else state.restrictionsPinError,
                                    editSongTagsSaving = if (action == "saveSongTags") false else state.editSongTagsSaving,
                                    editSongCustomLyricsSaving = if (action == "saveSongLyrics") false else state.editSongCustomLyricsSaving,
                                    editSongArtworkUploading = if (action == "uploadSongArtwork") false else state.editSongArtworkUploading,
                                    editSongTagsError = if (action == "saveSongTags" || action == "saveSongLyrics" || action == "uploadSongArtwork") msg.ifBlank { "Failed to save song info." } else state.editSongTagsError,
                                )
                            }
                            if (action == "followProfile" || action == "unfollowProfile") {
                                shouldReloadCurrentRoute = true
                            }
                        } else {
                            if (msg.isNotBlank() && !msg.startsWith("http")) {
                                _uiState.update { it.copy(statusMessage = msg) }
                            }
                            when (action) {
                                "saveSongTags" -> {
                                    _uiState.update {
                                        it.copy(
                                            showEditSongDialog = false,
                                            editSongTags = null,
                                            editSongTagsSaving = false,
                                            editSongTagsError = "",
                                        )
                                    }
                                    shouldReloadCurrentRoute = true
                                }
                                "saveSongLyrics" -> {
                                    _uiState.update {
                                        it.copy(
                                            editSongCustomLyricsSaving = false,
                                            editSongTagsError = "",
                                        )
                                    }
                                }
                                "uploadSongArtwork" -> {
                                    _uiState.update {
                                        it.copy(
                                            editSongArtworkUploading = false,
                                            editSongTagsError = "",
                                        )
                                    }
                                    shouldReloadCurrentRoute = true
                                }
                                "completeLastfmAuth" -> {
                                    _uiState.update { it.copy(lastfmPendingToken = "", lastfmAuthUrl = "") }
                                }
                                "verifyRestrictionsPin", "setRestrictionsPin" -> {
                                    _uiState.update { it.copy(restrictionsUnlocked = true, restrictionsPinError = "") }
                                }
                                "startPlaylistCollaboration", "resetPlaylistInviteLink" -> {
                                    _uiState.update { state ->
                                        state.copy(
                                            collabBusy = false,
                                            collabError = "",
                                            collabInviteUrl = if (msg.startsWith("http")) msg else state.collabInviteUrl,
                                            statusMessage = if (msg.startsWith("http")) "Invite link ready" else msg,
                                        )
                                    }
                                    shouldReloadCurrentRoute = true
                                }
                                "endPlaylistCollaboration", "joinPlaylistCollaboration", "leavePlaylistCollaboration",
                                "removePlaylistCollaborator", "approvePlaylistCollaborator", "changePlaylistInviteType" -> {
                                    _uiState.update { it.copy(collabBusy = false, collabError = "") }
                                    shouldReloadCurrentRoute = true
                                }
                                "createPlaylistFolder", "movePlaylistToFolder", "reorderPlaylistTracks" -> {
                                    _uiState.update { state ->
                                        state.copy(pages = state.pages.filterKeys { !it.startsWith("/library") && !it.startsWith("/playlist/") })
                                    }
                                    shouldReloadCurrentRoute = true
                                }
                                "acceptFollowRequest", "acceptAllFollowRequests", "rejectFollowRequest", "cancelFollowRequest", "blockSocialProfile", "removeFollower", "removeRecommendedFriend" -> {
                                    _uiState.update { state ->
                                        state.copy(pages = state.pages.filterKeys { !it.startsWith("/profile/") })
                                    }
                                    if (_uiState.value.currentRoute.startsWith("/profile/")) {
                                        shouldReloadCurrentRoute = true
                                    }
                                }
                                "saveSocialProfile" -> {
                                    _uiState.update { state ->
                                        state.copy(
                                            profileEditorSaving = false,
                                            showEditProfileSheet = false,
                                            profileEditorError = "",
                                            pages = state.pages.filterKeys { !it.startsWith("/profile/") },
                                        )
                                    }
                                    if (_uiState.value.currentRoute.startsWith("/profile/")) {
                                        shouldReloadCurrentRoute = true
                                    }
                                }
                                "uploadPlaylistArtwork", "setPlaylistCoverRecipe" -> {
                                    _uiState.update { state ->
                                        state.copy(
                                            pages = state.pages
                                                .filterKeys { actionId.isBlank() || !it.endsWith("/$actionId") } - "/library" - "/library/all-playlists",
                                        )
                                    }
                                    val cur = _uiState.value.currentRoute
                                    if (cur.startsWith("/library") || (actionId.isNotBlank() && cur.endsWith("/$actionId"))) {
                                        shouldReloadCurrentRoute = true
                                    }
                                }
                                "createPlaylist", "removeFromLibrary", "addToPlaylist", "updatePlaylist", "removeFromPlaylist" -> {
                                    _uiState.update { state ->
                                        state.copy(pages = state.pages - "/library" - "/library/all-playlists")
                                    }
                                    if (_uiState.value.currentRoute.startsWith("/library")) {
                                        shouldReloadCurrentRoute = true
                                    }
                                }
                                "deletePlaylist" -> {
                                    _uiState.update { state ->
                                        state.copy(
                                            pages = state.pages
                                                .filterKeys { !it.endsWith("/$actionId") } - "/library" - "/library/all-playlists",
                                        )
                                    }
                                    if (actionId.isNotBlank() && _uiState.value.currentRoute.endsWith("/$actionId")) {
                                        goBack()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (shouldReloadCurrentRoute) {
            refreshCurrentRoute()
        }
    }
}
