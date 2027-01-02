package com.amuseic.app.ui

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import com.amuseic.app.bridge.AmuseicUiState
import com.amuseic.app.bridge.AmuseicViewModel
import com.amuseic.app.bridge.NavTab
import com.amuseic.app.bridge.isDetailRoute
import com.amuseic.app.ui.screens.CatalogTabScreen
import com.amuseic.app.ui.screens.DetailScreen
import com.amuseic.app.ui.screens.EqPatch
import com.amuseic.app.ui.screens.EqualizerScreen
import com.amuseic.app.ui.screens.LibraryScreen
import com.amuseic.app.ui.screens.SearchScreen
import com.amuseic.app.ui.screens.SettingsScreen

@Composable
internal fun RouteScreenContent(
    route: String,
    state: AmuseicUiState,
    viewModel: AmuseicViewModel,
    context: Context,
    onCollapseFractionChange: (Float) -> Unit,
) {
    val cleanRoute = route.substringBefore("?").trimEnd('/')
    when {
        isDetailRoute(route) -> {
            val detailPage = state.pages[route]
            val pinned = detailPage?.resourceId?.isNotBlank() == true &&
                state.pins.any { it.id == detailPage.resourceId }
            val editablePlaylistId = detailPage?.takeIf {
                it.canEdit && it.resourceId.isNotBlank() &&
                    (cleanRoute.startsWith("/playlist/") || cleanRoute.startsWith("/library/playlist/"))
            }?.resourceId
            DetailScreen(
                route = route,
                page = detailPage,
                loading = state.loadingRoutes.contains(route),
                error = state.routeErrors[route],
                currentTrackId = state.nowPlaying?.track?.id,
                ambientPageTint = state.settings.ambientPageTint,
                animatedArt = state.settings.animatedArt,
                reducedMotion = state.settings.reducedMotion,
                isPinned = pinned,
                downloadedTrackIds = state.downloadedTrackIds,
                selectedTrackIds = state.selectedTrackIds,
                showDetailMenu = state.showDetailMenuSheet && state.currentRoute == route,
                showEditPlaylistDialog = state.showEditPlaylistDialog && state.currentRoute == route,
                showEditProfileSheet = state.showEditProfileSheet && state.currentRoute == route,
                profileEditor = state.profileEditor,
                profileEditorLoading = state.profileEditorLoading,
                profileEditorSaving = state.profileEditorSaving,
                profileEditorError = state.profileEditorError,
                onRetry = viewModel::refreshCurrentRoute,
                onCollapseFractionChange = onCollapseFractionChange,
                onDismissDetailMenu = { viewModel.setDetailMenuSheetVisible(false) },
                onOpenAppMore = { viewModel.setMoreSheetVisible(true) },
                onOpenEditPlaylist = { viewModel.setEditPlaylistDialogVisible(true) },
                onDismissEditPlaylist = { viewModel.setEditPlaylistDialogVisible(false) },
                onOpenEditProfile = viewModel::openProfileEditor,
                onDismissEditProfile = viewModel::dismissProfileEditor,
                onSaveProfile = viewModel::saveSocialProfile,
                onPlayAll = viewModel::playAll,
                onPlayShuffled = viewModel::playShuffled,
                onPlayContainer = viewModel::playContainer,
                onArtistClick = viewModel::navigateTo,
                onItemClick = { item ->
                    if (com.amuseic.app.bridge.isMusicVideoKind(item.kind) && (item.id.isNotBlank() || item.catalogId.isNotBlank())) {
                        viewModel.playMusicVideo(item)
                    } else if ((item.kind == "stations" || item.kind == "radio-stations") && item.id.isNotBlank()) {
                        viewModel.playStation(item.id, item.title)
                    } else if (item.routePath.isNotBlank()) {
                        viewModel.navigateTo(item.routePath)
                    }
                },
                onSeeAllClick = viewModel::navigateTo,
                onTrackClick = viewModel::playTrack,
                onTrackMoreClick = { track -> viewModel.openTrackMenu(track, editablePlaylistId) },
                onToggleFavorite = viewModel::toggleFavorite,
                onAddToLibrary = viewModel::addToLibrary,
                onRemoveFromLibrary = viewModel::removeFromLibrary,
                onTogglePin = viewModel::togglePin,
                onToggleTrackSelection = viewModel::toggleTrackSelection,
                onClearTrackSelection = viewModel::clearTrackSelection,
                onPlayNextBatch = viewModel::playNextBatch,
                onPlayLaterBatch = viewModel::playLaterBatch,
                onDownloadAll = viewModel::downloadTracks,
                onRemoveDownloads = viewModel::removeOfflineDownloads,
                onUpdatePlaylist = viewModel::updatePlaylist,
                onUploadPlaylistArtwork = viewModel::uploadPlaylistArtwork,
                onSetPlaylistCoverRecipe = viewModel::setPlaylistCoverRecipe,
                onDeletePlaylist = viewModel::deletePlaylist,
                onRemoveFromPlaylist = viewModel::removeFromPlaylist,
                onReorderPlaylistTracks = viewModel::reorderPlaylistTracks,
                onOpenCollaboration = { pid, name -> viewModel.openCollaborationSheet(pid, name) },
                onRefreshSuggestions = viewModel::refreshPlaylistSuggestions,
                onAddSuggestedTrack = viewModel::addToPlaylist,
                onFollowProfile = viewModel::followProfile,
                onUnfollowProfile = viewModel::unfollowProfile,
                onCancelFollowRequest = viewModel::cancelFollowRequest,
                onAcceptFollowRequest = viewModel::acceptFollowRequest,
                onRejectFollowRequest = viewModel::rejectFollowRequest,
                onAcceptAllFollowRequests = viewModel::acceptAllFollowRequests,
                onRemoveFollower = viewModel::removeFollower,
                onRemoveRecommendedFriend = viewModel::removeRecommendedFriend,
                onBlockProfile = viewModel::blockSocialProfile,
                concertLocations = state.concertLocations,
                concertLocationsLoading = state.concertLocationLoading,
                onSearchConcertLocations = viewModel::searchConcertLocations,
                onClearConcertLocations = viewModel::clearConcertLocations,
                onOpenPlaylistAddSearch = viewModel::openPlaylistAddSearch,
                onMoveToFolder = viewModel::openMovePlaylistToFolder,
                onReactToPlaylistTrack = viewModel::reactToPlaylistTrack,
                onResolveCatalogRoute = viewModel::resolveCatalogRoute,
                onDownloadContainer = viewModel::downloadContainer,
                onRemoveContainerDownloads = viewModel::removeContainerOfflineDownloads,
                onShare = { title, url -> shareUrl(context, title, url) },
                onBack = viewModel::goBack,
                onOpenBio = viewModel::openArtistBio,
            )
        }

        cleanRoute == "/settings/equalizer" -> EqualizerScreen(
            settings = state.settings,
            onCollapseFractionChange = onCollapseFractionChange,
            onUpdateEq = { patch: EqPatch ->
                viewModel.updateSettings(
                    eqEnabled = patch.enabled,
                    eqPreset = patch.preset,
                    eqBands = patch.bands,
                    eqPreampDb = patch.preampDb,
                    eqAutoPreamp = patch.autoPreamp,
                    eqLimiterEnabled = patch.limiterEnabled,
                    eqLimiterCeilingDb = patch.limiterCeilingDb,
                    eqBandQ = patch.bandQ,
                    eqBalance = patch.balance,
                    eqSubsonicHpfHz = patch.subsonicHpfHz,
                    eqCrossfeed = patch.crossfeed,
                    eqBassBoost = patch.bassBoost,
                    eqBassFreqHz = patch.bassFreqHz,
                    eqClarity = patch.clarity,
                    eqClarityFreqHz = patch.clarityFreqHz,
                    eqSpatializer = patch.spatializer,
                    eqMonoDownmix = patch.monoDownmix,
                )
            },
            tvState = state,
            tvViewModel = viewModel,
        )

        cleanRoute == "/settings" || cleanRoute.startsWith("/settings/") -> {
            val settingsCategory = cleanRoute.removePrefix("/settings").removePrefix("/").takeIf { it.isNotBlank() }
            SettingsScreen(
                settings = state.settings,
                syncStage = state.syncStage,
                isAuthenticated = state.isAuthenticated,
                userDisplayName = state.userDisplayName,
                downloadedCount = state.downloadedTrackIds.size,
                category = settingsCategory,
                sing = state.sing,
                integrationLastfmStatus = state.integrationLastfmStatus,
                integrationListenbrainzStatus = state.integrationListenbrainzStatus,
                lastfmPendingToken = state.lastfmPendingToken,
                lastfmAuthUrl = state.lastfmAuthUrl,
                restrictionsUnlocked = state.restrictionsUnlocked,
                restrictionsPinError = state.restrictionsPinError,
                onOpenCategory = { cat -> viewModel.navigateTo("/settings/$cat") },
                onOpenAccountClick = { viewModel.setSignInSheetVisible(true) },
                onOpenEqualizerClick = { viewModel.navigateTo("/settings/equalizer") },
                onStorefrontChange = { sf -> viewModel.updateSettings(storefront = sf) },
                onAppLanguageChange = { lang -> viewModel.updateSettings(appLanguage = lang) },
                onStartupRouteChange = { r -> viewModel.updateSettings(startupRoute = r) },
                onUseListeningHistoryChange = { v -> viewModel.updateSettings(useListeningHistory = v) },
                onNotifyArtistsAndShowsChange = { v -> viewModel.updateSettings(notifyArtistsAndShows = v) },
                onNotifyFriendsChange = { v -> viewModel.updateSettings(notifyFriends = v) },
                onLibrarySectionsChange = { visible, order ->
                    viewModel.updateSettings(
                        libraryVisibleSections = visible,
                        librarySectionOrder = order,
                    )
                },
                onAllowExplicitContentChange = { v -> viewModel.updateSettings(allowExplicitContent = v) },
                onRestrictMusicVideosChange = { v -> viewModel.updateSettings(restrictMusicVideos = v) },
                onMoviesRatingChange = { r -> viewModel.updateSettings(restrictionsMoviesRating = r) },
                onTvRatingChange = { r -> viewModel.updateSettings(restrictionsTvRating = r) },
                onSetRestrictionsPin = viewModel::setRestrictionsPin,
                onVerifyRestrictionsPin = viewModel::verifyRestrictionsPin,
                onLockRestrictions = viewModel::lockRestrictions,
                onCastTvVisualsChange = { v -> viewModel.updateSettings(castTvVisuals = v) },
                onCastTvPresetChange = { p -> viewModel.updateSettings(castTvPreset = p) },
                onCastTvBitrateChange = { b -> viewModel.updateSettings(castTvBitrateKbps = b) },
                onCastLocalScreenChange = { v -> viewModel.updateSettings(castLocalScreen = v) },
                onAudioQualityChange = { q -> viewModel.updateSettings(audioQuality = q) },
                onDolbyPassthroughChange = { v -> viewModel.updateSettings(dolbyPassthrough = v) },
                onDownloadQualityChange = { q -> viewModel.updateSettings(downloadAudioQuality = q) },
                onDownloadDolbyAtmosChange = { v -> viewModel.updateSettings(downloadDolbyAtmos = v) },
                onSoundCheckChange = { v -> viewModel.updateSettings(soundCheck = v) },
                onGaplessPlaybackChange = { v -> viewModel.updateSettings(gaplessPlayback = v) },
                onCrossfadeModeChange = { m -> viewModel.updateSettings(crossfadeMode = m) },
                onCrossfadeDurationChange = { d -> viewModel.updateSettings(crossfadeDurationSec = d) },
                onEnableSing = viewModel::enableSing,
                onDisableSing = viewModel::disableSing,
                onSingModelChange = { m -> viewModel.updateSettings(singModel = m) },
                onSingBackendChange = { b -> viewModel.updateSettings(singBackend = b) },
                onLyricsFontSizeChange = { sz -> viewModel.updateSettings(lyricsFontSize = sz) },
                onLyricsBlurInactiveChange = { v -> viewModel.updateSettings(lyricsBlurInactive = v) },
                onLyricsRelaxScrollChange = { v -> viewModel.updateSettings(lyricsRelaxScroll = v) },
                onLyricsLargerTextModeChange = { m -> viewModel.updateSettings(lyricsLargerTextMode = m) },
                onLyricsOfflineRomanizationChange = { v -> viewModel.updateSettings(lyricsOfflineRomanization = v) },
                onLyricsExternalEnabledChange = { v -> viewModel.updateSettings(lyricsExternalEnabled = v) },
                onLyricsPreferExternalChange = { v -> viewModel.updateSettings(lyricsPreferExternal = v) },
                onLyricsProviderOrderChange = { order -> viewModel.updateSettings(lyricsProviderOrder = order) },
                onLyricsCustomKpoeUrlChange = { url -> viewModel.updateSettings(lyricsCustomKpoeUrl = url) },
                onLyricsPreferUnisonVideoChange = { v -> viewModel.updateSettings(lyricsPreferUnisonVideo = v) },
                onLyricsSourceOrderChange = { order -> viewModel.updateSettings(lyricsSourceOrder = order) },
                onLyricsCacheStrategyChange = { s -> viewModel.updateSettings(lyricsCacheStrategy = s) },
                onClearLyricsCacheClick = viewModel::clearLyricsCache,
                onLyricsTranslationProviderChange = { p -> viewModel.updateSettings(lyricsTranslationProvider = p) },
                onLyricsOverrideTranslateTargetChange = { v -> viewModel.updateSettings(lyricsOverrideTranslateTarget = v) },
                onLyricsCustomTranslateTargetChange = { lang -> viewModel.updateSettings(lyricsCustomTranslateTarget = lang) },
                onLyricsRomanizationProviderChange = { p -> viewModel.updateSettings(lyricsRomanizationProvider = p) },
                onLyricsTransliterationTargetScriptChange = { s -> viewModel.updateSettings(lyricsTransliterationTargetScript = s) },
                onLyricsGeminiApiKeyChange = { k -> viewModel.updateSettings(lyricsGeminiApiKey = k) },
                onLyricsGeminiModelChange = { m -> viewModel.updateSettings(lyricsGeminiModel = m) },
                onLyricsGeminiRomanizationModelChange = { m -> viewModel.updateSettings(lyricsGeminiRomanizationModel = m) },
                onLyricsOpenRouterApiKeyChange = { k -> viewModel.updateSettings(lyricsOpenRouterApiKey = k) },
                onLyricsOpenRouterModelChange = { m -> viewModel.updateSettings(lyricsOpenRouterModel = m) },
                onLyricsDeeplApiKeyChange = { k -> viewModel.updateSettings(lyricsDeeplApiKey = k) },
                onLyricsOverrideGeminiPromptChange = { v -> viewModel.updateSettings(lyricsOverrideGeminiPrompt = v) },
                onLyricsCustomGeminiPromptChange = { p -> viewModel.updateSettings(lyricsCustomGeminiPrompt = p) },
                onLyricsOverrideGeminiRomanizePromptChange = { v -> viewModel.updateSettings(lyricsOverrideGeminiRomanizePrompt = v) },
                onLyricsCustomGeminiRomanizePromptChange = { p -> viewModel.updateSettings(lyricsCustomGeminiRomanizePrompt = p) },
                onColorModeChange = { mode -> viewModel.updateSettings(colorMode = mode) },
                onAccentPresetChange = { preset -> viewModel.updateSettings(accentPreset = preset) },
                onDynamicColorChange = viewModel::setDynamicColor,
                onArtworkDynamicColorChange = viewModel::setArtworkDynamicColor,
                onAmbientPageTintChange = viewModel::setAmbientPageTint,
                onAnimatedArtChange = { v -> viewModel.updateSettings(animatedArt = v) },
                onIncreasedContrastChange = { hc -> viewModel.updateSettings(increasedContrast = hc) },
                onReducedMotionChange = { rm -> viewModel.updateSettings(reducedMotion = rm) },
                onLastfmEnabledChange = { v -> viewModel.updateSettings(lastfmEnabled = v) },
                onStartLastfmAuth = viewModel::startLastfmAuth,
                onCompleteLastfmAuth = viewModel::completeLastfmAuth,
                onDisconnectLastfm = viewModel::disconnectLastfm,
                onLastfmScrobblePercentChange = { p -> viewModel.updateSettings(lastfmScrobblePercent = p) },
                onListenBrainzEnabledChange = { v -> viewModel.updateSettings(listenbrainzEnabled = v) },
                onValidateListenBrainzToken = viewModel::validateListenbrainzToken,
                onDisconnectListenBrainz = viewModel::disconnectListenbrainz,
                onListenBrainzScrobblePercentChange = { p -> viewModel.updateSettings(listenbrainzScrobblePercent = p) },
                onWrapperEnabledChange = { v -> viewModel.updateSettings(wrapperEnabled = v) },
                onWrapperUrlChange = { url -> viewModel.updateSettings(wrapperUrl = url) },
                onClearArtworkCacheClick = viewModel::clearAnimatedArtworkCache,
                onSyncLibraryClick = viewModel::requestLibrarySync,
                onResetLibrarySyncClick = viewModel::resetLibrarySync,
                onSongCacheEnabledChange = { v -> viewModel.updateSettings(songCacheEnabled = v) },
                onSongCacheMaxMbChange = { mb -> viewModel.updateSettings(songCacheMaxMb = mb) },
                onClearSongCacheClick = viewModel::clearSongCache,
                onVerifyOfflineLeaseClick = viewModel::verifyOfflineLease,
                onClearAllDownloadsClick = viewModel::clearAllOfflineDownloads,
                onResetSettingsDefaultsClick = viewModel::resetSettingsDefaults,
                onCollapseFractionChange = onCollapseFractionChange,
                tvState = state,
                tvViewModel = viewModel,
            )
        }

        cleanRoute == "/library" -> LibraryScreen(
            page = state.pages["/library"],
            isAuthenticated = state.isAuthenticated,
            loading = state.loadingRoutes.contains("/library"),
            syncStage = state.syncStage,
            pins = state.pins,
            libraryVisibleSections = state.settings.libraryVisibleSections,
            librarySectionOrder = state.settings.librarySectionOrder,
            onCollapseFractionChange = onCollapseFractionChange,
            onRefresh = viewModel::refreshCurrentRoute,
            onSignInClick = { viewModel.setSignInSheetVisible(true) },
            onCategoryClick = viewModel::navigateTo,
            onNewPlaylistClick = {
                if (state.isAuthenticated) {
                    viewModel.setNewPlaylistDialogVisible(true)
                } else {
                    viewModel.setSignInSheetVisible(true)
                }
            },
            onItemClick = { item ->
                if (com.amuseic.app.bridge.isMusicVideoKind(item.kind) && (item.id.isNotBlank() || item.catalogId.isNotBlank())) {
                    viewModel.playMusicVideo(item)
                } else if ((item.kind == "stations" || item.kind == "radio-stations") && item.id.isNotBlank()) {
                    viewModel.playStation(item.id, item.title)
                } else if (item.routePath.isNotBlank()) {
                    viewModel.navigateTo(item.routePath)
                }
            },
            onPinClick = { pin ->
                if (pin.routePath.isNotBlank()) viewModel.navigateTo(pin.routePath)
            },
            onMovePin = { id, toIndex ->
                val remaining = state.pins.filterNot { it.id == id }
                val afterId = if (toIndex <= 0) "" else remaining.getOrNull(toIndex - 1)?.id.orEmpty()
                viewModel.movePin(id, afterId)
            },
            onUpdatePinAction = viewModel::updatePinAction,
            onUnpin = viewModel::togglePin,
            tvState = state,
            tvViewModel = viewModel,
        )

        cleanRoute == "/search" -> SearchScreen(
            query = state.searchQuery,
            scope = state.searchScope,
            isSearchActive = state.isSearchActive,
            hasActiveResults = state.activeSearchRoute != null,
            suggestions = state.searchSuggestions,
            recentSearchItems = state.recentSearchItems,
            landingPage = state.pages["/search"],
            resultsPage = state.activeSearchRoute?.let { state.pages[it] },
            loading = state.loadingRoutes.contains(state.activeSearchRoute ?: "/search"),
            error = state.routeErrors[state.activeSearchRoute ?: "/search"],
            isAuthenticated = state.isAuthenticated,
            userAvatarUrl = state.userAvatarUrl,
            onAccountClick = { viewModel.setMoreSheetVisible(true) },
            currentTrackId = state.nowPlaying?.track?.id,
            onCollapseFractionChange = onCollapseFractionChange,
            onSearchActiveChange = viewModel::setSearchActive,
            onExitSearch = viewModel::exitSearch,
            onQueryChange = viewModel::updateSearchQuery,
            onSubmit = { viewModel.submitSearch() },
            onSuggestionClick = viewModel::selectSearchSuggestion,
            onRecentItemClick = viewModel::activateRecentSearchItem,
            onRemoveRecentItem = viewModel::removeRecentSearchItem,
            onClearRecentSearches = viewModel::clearRecentSearches,
            onScopeChange = viewModel::setSearchScope,
            onRetry = viewModel::refreshCurrentRoute,
            onSignInClick = { viewModel.setSignInSheetVisible(true) },
            onItemClick = { item ->
                viewModel.recordRecentSearchLockup(item)
                if (com.amuseic.app.bridge.isMusicVideoKind(item.kind) && (item.id.isNotBlank() || item.catalogId.isNotBlank())) {
                    viewModel.playMusicVideo(item)
                } else if ((item.kind == "stations" || item.kind == "radio-stations") && item.id.isNotBlank()) {
                    viewModel.playStation(item.id, item.title)
                } else if (item.routePath.isNotBlank()) {
                    viewModel.navigateTo(item.routePath)
                }
            },
            onSeeAllClick = viewModel::navigateTo,
            onTrackClick = { track, queue ->
                viewModel.recordRecentSearchTrack(track)
                viewModel.playTrack(track, queue)
            },
            onTrackMoreClick = viewModel::openTrackMenu,
            onPlayStation = { item ->
                viewModel.recordRecentSearchLockup(item)
                viewModel.playStation(item.id, item.title)
            },
            animatedArt = state.settings.animatedArt,
            reducedMotion = state.settings.reducedMotion,
            downloadedTrackIds = state.downloadedTrackIds,
        )

        else -> CatalogTabScreen(
            route = route,
            fallbackTitle = state.currentTab.label,
            page = state.pages[route],
            loading = state.loadingRoutes.contains(route),
            error = state.routeErrors[route],
            showSignInCard = cleanRoute == "/home" && !state.isAuthenticated,
            currentTrackId = state.nowPlaying?.track?.id,
            syncStage = state.syncStage,
            librarySongsHasMore = state.librarySongsHasMore,
            librarySongsLoadingMore = state.librarySongsLoadingMore,
            librarySongsSortKey = state.librarySongsSortKey,
            librarySongsSortAsc = state.librarySongsSortAsc,
            albumsSortKey = state.settings.albumsSortKey,
            albumsSortAsc = state.settings.albumsSortAsc,
            onCollapseFractionChange = onCollapseFractionChange,
            onRetry = viewModel::refreshCurrentRoute,
            onSignInClick = { viewModel.setSignInSheetVisible(true) },
            onBrowseNewClick = { viewModel.selectTab(NavTab.New) },
            onChartFilterChange = viewModel::applyChartFilter,
            onItemClick = { item ->
                if (com.amuseic.app.bridge.isMusicVideoKind(item.kind) && (item.id.isNotBlank() || item.catalogId.isNotBlank())) {
                    viewModel.playMusicVideo(item)
                } else if ((item.kind == "stations" || item.kind == "radio-stations") && item.id.isNotBlank()) {
                    viewModel.playStation(item.id, item.title)
                } else if (item.routePath.isNotBlank()) {
                    viewModel.navigateTo(item.routePath)
                }
            },
            onSeeAllClick = viewModel::navigateTo,
            onTrackClick = viewModel::playTrack,
            onTrackMoreClick = viewModel::openTrackMenu,
            onPlayAll = viewModel::playAll,
            onPlayShuffled = viewModel::playShuffled,
            onLibrarySongsSortChange = { key, asc ->
                viewModel.loadLibrarySongsWindow(0, key, asc)
            },
            onAlbumsSortChange = { key, asc ->
                viewModel.updateSettings(albumsSortKey = key, albumsSortAsc = asc)
            },
            onLoadMoreLibrarySongs = {
                viewModel.loadLibrarySongsWindow(
                    offset = state.pages[route]?.tracks?.size ?: 0,
                    sortKey = state.librarySongsSortKey,
                    ascending = state.librarySongsSortAsc,
                )
            },
            onNewPlaylistClick = {
                if (state.isAuthenticated) {
                    viewModel.setNewPlaylistDialogVisible(true)
                } else {
                    viewModel.setSignInSheetVisible(true)
                }
            },
            onNewFolderClick = {
                if (state.isAuthenticated) {
                    viewModel.setNewFolderDialogVisible(true)
                } else {
                    viewModel.setSignInSheetVisible(true)
                }
            },
            onPlayStation = { item ->
                viewModel.playStation(item.id, item.title)
            },
            onPlayLibrarySongsShuffled = if (cleanRoute == "/library/songs") {
                { viewModel.playLibrarySongsShuffled("Songs") }
            } else {
                null
            },
            songUploadCurrent = state.songUploadCurrent,
            songUploadTotal = state.songUploadTotal,
            librarySongFilterResults = state.librarySongFilterResults,
            libraryArtistFilterIds = state.libraryArtistFilterIds,
            onFindLibrarySongs = viewModel::findLibrarySongs,
            onFindLibraryArtists = viewModel::findLibraryArtists,
            concertLocations = state.concertLocations,
            concertLocationsLoading = state.concertLocationLoading,
            onSearchConcertLocations = viewModel::searchConcertLocations,
            onClearConcertLocations = viewModel::clearConcertLocations,
            onConcertFilterChange = viewModel::applyConcertFilter,
            animatedArt = state.settings.animatedArt,
            reducedMotion = state.settings.reducedMotion,
            downloadedTrackIds = state.downloadedTrackIds,
        )
    }
}

internal fun shareUrl(context: Context, title: String, url: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TEXT, url)
    }
    context.startActivity(Intent.createChooser(send, title))
}
