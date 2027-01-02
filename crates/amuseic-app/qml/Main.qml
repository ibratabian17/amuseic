import QtCore
import QtQuick
import QtQuick.Controls
import QtQuick.Controls.Basic as Basic
import QtQuick.Dialogs
import QtQuick.Layouts
import QtQuick.Effects
import QtQuick.Window
import com.amuseic.app 1.0
import com.amuseic.rhi 1.0
import "singletons"
import "chrome"
import "components"
import "pages"
import "overlays"
import "js/MediaFormat.js" as MediaFormat
import "js/LibraryItem.js" as LibraryItem

ApplicationWindow {
    id: root
    objectName: "amuseicMainWindow"
    font.family: Typography.fontFamily
    font.contextFontMerging: true
    property real _baseUiScale: -1.0
    readonly property real _previewUiScale: {
        if (_baseUiScale <= 0) return 1.0
        const ratio = Theme.uiScale / _baseUiScale
        return Math.abs(ratio - 1.0) < 0.001 ? 1.0 : ratio
    }
    Connections {
        target: Theme
        function onSettingsLoadedChanged() {
            if (Theme.settingsLoaded && root._baseUiScale <= 0) {
                root._baseUiScale = Theme.uiScale
            }
        }
    }
    // UI scaling is applied natively via QT_SCALE_FACTOR on restart.
    Component.onCompleted: {
        if (Theme.settingsLoaded && root._baseUiScale <= 0) {
            root._baseUiScale = Theme.uiScale
        }
    }
    width: 1280
    height: 800
    minimumWidth: 320
    minimumHeight: 480
    visible: true
    readonly property string windowChromeMode: bridge.window_chrome_mode()
    readonly property bool amuseicDarkAppearance: Theme.isDark
    onAmuseicDarkAppearanceChanged: if (isWindowsExpandedChrome && visible) bridge.configure_window()
    readonly property bool isMacChrome: windowChromeMode === "macos"
    property bool nativeMacFullScreen: false
    readonly property bool showMacTrafficLights: isMacChrome && !nativeMacFullScreen
    readonly property bool isWindowsExpandedChrome: windowChromeMode === "windows-expanded"
    readonly property bool isLinuxCsdChrome: windowChromeMode === "linux-csd"
    readonly property bool hasTopRightWindowControls: (isWindowsExpandedChrome || isLinuxCsdChrome) && root.visibility !== Window.FullScreen
    readonly property int topRightWindowInset: hasTopRightWindowControls ? (isWindowsExpandedChrome ? 142 : 116) : 0
    readonly property int topWindowControlsHeight: hasTopRightWindowControls ? 38 : 0
    readonly property int topChromeClearance: (!isMobileLayout && !topPlayerBarDocked && hasTopRightWindowControls) ? topWindowControlsHeight : 0
    flags: isWindowsExpandedChrome
        ? (Qt.Window | Qt.ExpandedClientAreaHint | Qt.NoTitleBarBackgroundHint
           | Qt.CustomizeWindowHint | Qt.WindowSystemMenuHint
           | Qt.WindowMinimizeButtonHint
           | Qt.WindowMaximizeButtonHint | Qt.WindowCloseButtonHint)
        : (isMacChrome
            ? (Qt.Window | Qt.ExpandedClientAreaHint | Qt.NoTitleBarBackgroundHint)
            : (isLinuxCsdChrome ? (Qt.Window | Qt.FramelessWindowHint) : Qt.Window))
    topPadding: 0
    bottomPadding: 0
    leftPadding: 0
    rightPadding: 0
    readonly property var activeEntry: scrollViewportContainer.activeEntry
    readonly property var pageModel: activeEntry ? activeEntry.model : fallbackPageModel
    readonly property var pageFlickable: activeEntry ? activeEntry.flickable : fallbackFlickable
    readonly property var searchPage: activeEntry ? activeEntry.searchPageItem : null
    readonly property var libraryPage: activeEntry ? activeEntry.libraryPageItem : null
    readonly property bool songUploadPageOpen: activeSeeAllShelf === null
        && !pageModel.loading
        && pageModel.error_message.length === 0
        && pageModel.route_kind === "library"
        && libraryPage !== null
        && libraryPage.takesSongUploads
    readonly property var parsedSongUploadErrors: authBridge.song_upload_errors.length > 0 ? JSON.parse(authBridge.song_upload_errors) : []
    readonly property var detailPage: activeEntry ? activeEntry.detailPageItem : null
    readonly property string effectiveBgHex: activeEntry ? activeEntry.effectiveBgHex : ""
    readonly property bool effectiveDarkAmbient: activeEntry ? activeEntry.effectiveDarkAmbient : Theme.isDark
    property var activeSeeAllShelf: null
    property real _savedSeeAllScrollY: 0
    property bool artistBioOpen: false
    property bool socialEditorOpen: false
    property bool findFriendsOpen: false
    property string socialEditName: ""
    property string socialEditHandle: ""
    property bool socialEditPrivate: false
    property bool socialEditHideListening: false
    property var socialEditPlaylists: []
    property string socialEditAvatarUrl: ""
    property var socialEditSuggestedHandles: []
    property bool newPlaylistModalOpen: false
    property var newPlaylistItem: ({})
    property bool newFolderModalOpen: false
    property bool explicitDialogOpen: false
    property string explicitDialogMode: "play"
    property bool updateDialogOpen: false
    property var _pendingExplicitAction: null
    property var _lastPlayRetry: null
    property var miniPlayerWindow: null
    property var videoPlayer: null
    property var castTvView: null
    property var castLocalWindow: null
    property bool localCastActive: false
    readonly property bool castTvActive: playerBridge.cast_ffmpeg_available && Theme.castTvVisuals && (playerBridge.cast_connecting || (playerBridge.cast_connected && playerBridge.cast_tv_visuals_active))

    Connections {
        target: bridge
        function onDebug_navigate(path) {
            Router.navigate(path, pageFlickable.contentY)
        }
    }


    onLocalCastActiveChanged: {
        if (localCastActive && playerBridge.cast_local_screen_enabled) {
            if (!root.castLocalWindow) {
                root.castLocalWindow = castLocalWindowComponent.createObject(null, {
                    playerBridge: playerBridge,
                    lyricsBridge: lyricsBridge
                })
                if (root.castLocalWindow) {
                    root.castLocalWindow.closedByUser.connect(function() {
                        root.localCastActive = false
                    })
                }
            }
            if (root.castLocalWindow) {
                root.castLocalWindow.show()
                root.castLocalWindow.raise()
            }
        } else if (root.castLocalWindow) {
            const w = root.castLocalWindow
            root.castLocalWindow = null
            w.visible = false
            w.destroy()
        }
    }

    onCastTvActiveChanged: {
        if (castTvActive) {
            if (!root.castTvView) {
                root.castTvView = castTvViewComponent.createObject(root.contentItem, {
                    playerBridge: playerBridge,
                    lyricsBridge: lyricsBridge
                })
            }
        } else if (root.castTvView) {
            const w = root.castTvView
            root.castTvView = null
            w.visible = false
            w.destroy()
        }
    }
    readonly property bool videoPlayerActive: playerBridge.is_video && playerBridge.video_url.length > 0 && !playerBridge.cast_connected

    onVideoPlayerActiveChanged: {
        if (videoPlayerActive) {
            if (!root.videoPlayer) {
                root.videoPlayer = videoPlayerComponent.createObject(null, {
                    appBridge: bridge,
                    playerBridge: playerBridge
                })
            }
        } else if (root.videoPlayer) {
            Qt.callLater(root.destroyVideoPlayer)
        }
    }

    function openMiniPlayer() {
        if (!root.miniPlayerWindow) {
            root.miniPlayerWindow = miniPlayerWindowComponent.createObject(null, {
                appBridge: bridge,
                playerBridge: playerBridge,
                lyricsBridge: lyricsBridge
            })
        }
        if (root.miniPlayerWindow) {
            root.miniPlayerWindow.visible = true
            root.miniPlayerWindow.raise()
        }
    }

    function closeMiniPlayer() {
        if (root.miniPlayerWindow) {
            const w = root.miniPlayerWindow
            root.miniPlayerWindow = null
            w.visible = false
            w.destroy()
            root.syncMacMenuState()
        }
    }

    function toggleMiniPlayer() {
        if (root.miniPlayerWindow && root.miniPlayerWindow.visible) {
            root.closeMiniPlayer()
        } else {
            root.openMiniPlayer()
        }
    }

    function destroyVideoPlayer() {
        if (!root.videoPlayerActive && root.videoPlayer) {
            const w = root.videoPlayer
            root.videoPlayer = null
            w.visible = false
            w.destroy()
        }
    }

    function openEditPlaylistModal(it) {
        if (!it || !it.id) return
        const payload = Object.assign({}, it)
        if (pageModel && pageModel.resource_id === payload.id) {
            if (!payload.artwork_url) payload.artwork_url = pageModel.artwork_url || ""
            if (payload.description === undefined) payload.description = pageModel.editorial_notes || ""
            if (payload.is_public === undefined) payload.is_public = pageModel.is_public
            if (!payload.bg_color) payload.bg_color = pageModel.bg_color || ""
            if (!payload.key_color) payload.key_color = pageModel.key_color || ""
            if (!Array.isArray(payload.first_track_colors) || payload.first_track_colors.length === 0) {
                const tracks = root.parsedTracks
                if (tracks && tracks.length > 0 && Array.isArray(tracks[0].artwork_colors) && tracks[0].artwork_colors.length > 0) {
                    payload.first_track_colors = tracks[0].artwork_colors
                }
            }
        }
        editPlaylistModal.build().openItem(payload)
    }
    function openCollaborationModal() {
        if (!pageModel || !pageModel.resource_id) return
        collaborationModal.build().openForPlaylist({
            id: pageModel.resource_id,
            title: pageModel.title,
            artwork_url: pageModel.artwork_url,
            can_edit: pageModel.can_edit,
            has_collaboration: pageModel.has_collaboration,
            is_host: pageModel.is_collaborative_host,
            invite_link: pageModel.collaboration_invite_url,
            invite_type: pageModel.collaboration_invite_type,
            collaborators_json: pageModel.collaborators_json
        })
    }
    property string artistBioTitle: ""
    property string artistBioNotes: ""
    property string artistBioArtwork: ""
    readonly property bool artistHeroFlush: activeEntry ? activeEntry.artistHeroFlush : false
    readonly property int artistHeroHeight: {
        const contentW = Math.max(320, width - sidebarWidth - dockedRightInset)
        const hasVideo = pageModel && pageModel.video_url && pageModel.video_url.length > 0
        const aspect = contentW >= 1260 ? 2.5714285714 : (hasVideo ? 2.11921 : 2.2857142857)
        return Math.min(654, Math.max(324, Math.round(contentW / aspect)))
    }
    color: root.effectiveBgHex.length > 0 ? root.effectiveBgHex : Theme.pageBg

    function openSeeAllShelf(shelfPayload) {
        if (!shelfPayload) return
        if (shelfPayload.see_all_route && shelfPayload.see_all_route.length > 0) {
            Router.navigate(shelfPayload.see_all_route, pageFlickable.contentY)
            return
        }
        root._savedSeeAllScrollY = pageFlickable.contentY
        root.activeSeeAllShelf = shelfPayload
        pageFlickable.contentY = 0
    }
    function closeSeeAllShelf() {
        root.activeSeeAllShelf = null
        pageFlickable.contentY = root._savedSeeAllScrollY
    }
    function closeLyricsDrawer() {
        playerBridge.lyrics_open = false
    }
    function catalogIdOf(track) {
        return track.catalog_id || (track.play_params && track.play_params.catalog_id)
            || (track.id && libraryState(track.id).catalog_id) || ""
    }
    function navigateToArtist(artistId, artistName, trackId, trackKind, trackCatalogId, artistCatalogId) {
        const artRoute = pageModel.artist_route(artistId || "", artistCatalogId || "")
        const catalogId = trackCatalogId || catalogIdOf({ id: trackId })
        if (artRoute) {
            Router.navigate(artRoute, pageFlickable.contentY)
        } else if (catalogId) {
            pageModel.resolve_track_route(catalogId, "songs", "artist", artistName || "")
        } else if (trackId && trackId.length > 0) {
            pageModel.resolve_track_route(trackId, trackKind || "songs", "artist", artistName || "")
        } else if (playerBridge && playerBridge.track_id && playerBridge.track_id.length > 0 && artistName === playerBridge.track_artist) {
            pageModel.resolve_track_route(playerBridge.track_id, playerBridge.track_kind || "songs", "artist", artistName || "")
        } else if (artistName && artistName.length > 0) {
            pageModel.resolve_artist_route(artistName)
        }
    }
    property string highlightedTrackId: ""

    function navigateToAlbum(albumId, albumName, trackId, trackKind, trackCatalogId, albumCatalogId) {
        const albRoute = pageModel.album_route(albumId || "", albumCatalogId || "")
        const catalogId = trackCatalogId || catalogIdOf({ id: trackId })
        if (trackId && trackId.length > 0) {
            root.highlightedTrackId = trackId
        } else if (playerBridge && playerBridge.track_id && playerBridge.track_id.length > 0 && albumName === playerBridge.track_album) {
            root.highlightedTrackId = playerBridge.track_id
        } else {
            root.highlightedTrackId = ""
        }
        if (albRoute) {
            if (catalogId && albRoute.startsWith("/album/")) root.highlightedTrackId = catalogId
            Router.navigate(albRoute, pageFlickable.contentY)
        } else if (catalogId) {
            root.highlightedTrackId = catalogId
            pageModel.resolve_track_route(catalogId, "songs", "album", albumName || "")
        } else if (trackId && trackId.length > 0) {
            pageModel.resolve_track_route(trackId, trackKind || "songs", "album", albumName || "")
        } else if (playerBridge && playerBridge.track_id && playerBridge.track_id.length > 0 && albumName === playerBridge.track_album) {
            pageModel.resolve_track_route(playerBridge.track_id, playerBridge.track_kind || "songs", "album", albumName || "")
        } else if (albumName && albumName.length > 0) {
            Router.navigate("/search?term=" + encodeURIComponent(albumName), pageFlickable.contentY)
        }
    }
    title: bridge.app_title
    property bool _windowStateReady: false
    readonly property bool _isOverlayLaunch: Qt.application.arguments.some(a => a.startsWith("--overlay="))

    function captureWindowState() {
        if (!_windowStateReady || _isOverlayLaunch) return
        if (root.visibility === Window.Maximized) {
            Theme.windowMaximized = true
        } else if (root.visibility === Window.Windowed) {
            Theme.windowMaximized = false
            if (root.width >= root.minimumWidth && root.height >= root.minimumHeight) {
                Theme.windowWidth = Math.round(root.width)
                Theme.windowHeight = Math.round(root.height)
                Theme.windowX = Math.round(root.x)
                Theme.windowY = Math.round(root.y)
                Theme.windowHasPosition = true
            }
        }
    }

    function restoreWindowState() {
        if (_isOverlayLaunch) return
        const maxW = Screen.desktopAvailableWidth > 0 ? Screen.desktopAvailableWidth : 3840
        const maxH = Screen.desktopAvailableHeight > 0 ? Screen.desktopAvailableHeight : 2160
        const w = Math.max(root.minimumWidth, Math.min(Theme.windowWidth, maxW))
        const h = Math.max(root.minimumHeight, Math.min(Theme.windowHeight, maxH))
        root.width = w
        root.height = h
        if (Theme.windowHasPosition) {
            const minX = Screen.virtualX - w + 80
            const maxX = Screen.virtualX + Screen.desktopAvailableWidth - 80
            const minY = Screen.virtualY
            const maxY = Screen.virtualY + Screen.desktopAvailableHeight - 80
            if (Theme.windowX >= minX && Theme.windowX <= maxX && Theme.windowY >= minY && Theme.windowY <= maxY) {
                root.x = Theme.windowX
                root.y = Theme.windowY
            }
        }
        if (Theme.windowMaximized) {
            root.showMaximized()
        }
    }

    Timer {
        id: windowSaveTimer
        interval: 250
        repeat: false
        onTriggered: root.captureWindowState()
    }

    onWidthChanged: if (_windowStateReady) windowSaveTimer.restart()
    onHeightChanged: if (_windowStateReady) windowSaveTimer.restart()
    onXChanged: if (_windowStateReady) windowSaveTimer.restart()
    onYChanged: if (_windowStateReady) windowSaveTimer.restart()
    onVisibilityChanged: if (_windowStateReady) windowSaveTimer.restart()
    onClosing: {
        windowSaveTimer.stop()
        root.captureWindowState()
        root.closeMiniPlayer()
        if (root.videoPlayer) {
            const vw = root.videoPlayer
            root.videoPlayer = null
            vw.visible = false
            vw.destroy()
        }
        if (root.castLocalWindow) {
            const lw = root.castLocalWindow
            root.castLocalWindow = null
            root.localCastActive = false
            lw.visible = false
            lw.destroy()
        }
        if (root.castTvView) {
            const tv = root.castTvView
            root.castTvView = null
            tv.visible = false
            tv.destroy()
        }
        if (playerBridge && (playerBridge.cast_connected || playerBridge.cast_connecting)) {
            playerBridge.disconnect_cast()
        }
        if (!_isOverlayLaunch) {
            if (fullscreenPlayer.item) Theme.fullscreenRightPaneMode = fullscreenPlayer.item.rightPaneMode
            Theme.lyricsDrawerOpen = playerBridge.lyrics_open
            Theme.queueDrawerOpen = playerBridge.queue_open
            Theme.flushSaveNow()
            playerBridge.save_playback_state()
        }
        bridge.set_keep_awake(false)
    }
    onVisibleChanged: if (visible) bridge.configure_window()

    readonly property bool amuseicSwipeBackEnabled: scrollViewportContainer.canSwipeBack()
    readonly property real amuseicSwipeMinX: scrollViewportContainer.swipeContentLeft

    function handleNativeSwipeBack(phase, offset) {
        if (phase === 0) {
            if (scrollViewportContainer.swipeAnimating) return
            scrollViewportContainer.prepareSwipePreview()
            scrollViewportContainer.swipeActive = true
            scrollViewportContainer.swipeOffset = Math.max(0, Math.min(scrollViewportContainer.swipeContentWidth, offset))
        } else if (phase === 1) {
            if (!scrollViewportContainer.swipeActive || scrollViewportContainer.swipeAnimating) return
            scrollViewportContainer.swipeOffset = Math.max(0, Math.min(scrollViewportContainer.swipeContentWidth, offset))
        } else if (phase === 2) {
            scrollViewportContainer.finishSwipeGesture()
        }
    }

    // Inside a LazyOverlay, `playerBridge: playerBridge` would bind the overlay's property to itself.
    property alias playerBridgeRef: playerBridge
    property alias lyricsBridgeRef: lyricsBridge
    property alias authBridgeRef: authBridge
    readonly property bool fullscreenCoversMain: fullscreenPlayer.isOpen
        && fullscreenPlayer.item.opacity >= 0.999
        && fullscreenPlayer.item.slideOffsetY <= 0.5
        && fullscreenPlayer.item.dragOffsetY <= 0.5
    readonly property bool appHidden: Qt.application.state === Qt.ApplicationHidden
        || Qt.application.state === Qt.ApplicationSuspended
    readonly property bool mainWindowVisibleOnScreen: root.visible
        && root.visibility !== Window.Minimized
        && root.visibility !== Window.Hidden
        && !root.appHidden
    readonly property bool mainLyricsVisible: mainWindowVisibleOnScreen && (
        fullscreenPlayer.isOpen
            ? (fullscreenPlayer.item.rightPaneMode === "lyrics")
            : (!isMobileLayout && playerBridge.lyrics_open)
    )
    readonly property bool miniLyricsVisible: !root.appHidden
        && Boolean(root.miniPlayerWindow
            && root.miniPlayerWindow.visible
            && root.miniPlayerWindow.visibility !== Window.Minimized
            && root.miniPlayerWindow.visibility !== Window.Hidden
            && root.miniPlayerWindow.paneMode === "lyrics")
    readonly property bool lyricsUiOpen: mainLyricsVisible || miniLyricsVisible
    readonly property bool keepAwakeForLyrics: lyricsUiOpen
        && playerBridge.has_track
        && playerBridge.is_playing
        && lyricsBridge.has_lyrics
    onKeepAwakeForLyricsChanged: bridge.set_keep_awake(keepAwakeForLyrics)

    readonly property bool isMobileLayout: Theme.isPortraitLayout(width, height)
    readonly property int sidebarWidth: Theme.sidebarWidthFor(width, height)
    readonly property bool dockedSidePanel: !isMobileLayout && width >= 760
    readonly property int rightPanelWidth: Theme.layoutSidePanelWidth
    readonly property bool anySidePanelOpen: playerBridge.queue_open || playerBridge.lyrics_open
    readonly property int dockedRightInsetTarget: (dockedSidePanel && anySidePanelOpen) ? rightPanelWidth : 0
    property real dockedRightInset: dockedRightInsetTarget
    Behavior on dockedRightInset {
        enabled: !Theme.reducedMotion
        SpringAnimation { spring: Theme.springSnappy; damping: Theme.dampingSnappy }
    }
    readonly property string sidebarDock: isMobileLayout ? "hidden" : Theme.layoutSidebarDock
    readonly property string playerBarDock: isMobileLayout ? "bottom-floating" : Theme.layoutPlayerBarDock
    readonly property string sidePanelDock: isMobileLayout ? "right" : Theme.layoutSidePanelDock
    readonly property bool topPlayerBarDocked: !isMobileLayout && playerBarDock === "top-docked"
    readonly property bool bottomPlayerBarDocked: !isMobileLayout && playerBarDock === "bottom-docked"
    readonly property bool playerBarDocked: topPlayerBarDocked || bottomPlayerBarDocked
    readonly property int contentTopInset: topPlayerBarDocked ? Theme.chromePlayerHeight : 0
    readonly property int contentBottomInset: bottomPlayerBarDocked ? Theme.chromePlayerHeight : 0
    readonly property real contentLeftInset: (isMobileLayout ? 0 : (sidebarDock === "left" ? sidebarWidth : 0)) + ((dockedSidePanel && sidePanelDock === "left") ? dockedRightInset : 0)
    readonly property real contentRightInset: (isMobileLayout ? 0 : (sidebarDock === "right" ? sidebarWidth : 0)) + ((dockedSidePanel && sidePanelDock !== "left") ? dockedRightInset : 0)
    readonly property bool useCustomPlayerBarSlot: Theme.slotsEnabled && Boolean(Theme.activeThemeSlots && Theme.activeThemeSlots.PlayerBar) && customPlayerBarLoader.status === Loader.Ready
    readonly property bool useCustomSidebarSlot: Theme.slotsEnabled && Boolean(Theme.activeThemeSlots && Theme.activeThemeSlots.NavigationSidebar) && customSidebarLoader.status === Loader.Ready
    readonly property bool useCustomUpNextSlot: Theme.slotsEnabled && Boolean(Theme.activeThemeSlots && Theme.activeThemeSlots.UpNextDrawer) && customUpNextLoader.status === Loader.Ready
    readonly property bool useCustomLyricsSlot: Theme.slotsEnabled && Boolean(Theme.activeThemeSlots && Theme.activeThemeSlots.LyricsDrawer) && customLyricsLoader.status === Loader.Ready
    property bool mobileDrawerOpen: false

    readonly property var parsedShelves: activeEntry ? activeEntry.parsedShelves : []
    readonly property var parsedTracks: activeEntry ? activeEntry.parsedTracks : []
    readonly property var parsedSuggestions: activeEntry ? activeEntry.parsedSuggestions : []
    readonly property var parsedOfflineStats: {
        try {
            const o = JSON.parse(playerBridge.offline_stats_json)
            return (o && typeof o === "object") ? o : ({})
        } catch (e) {
            return ({})
        }
    }

    // 1 favourite, 0 none, -1 suggest less; by item id, for this session.
    property var itemRatings: ({})
    readonly property var parsedPins: safeJsonArray(authBridge.pins_json)
    readonly property var parsedPlaylists: safeJsonArray(authBridge.playlists_json)

    TextEdit {
        id: clipboardHelper
        visible: false
        function copyText(txt) {
            text = txt
            selectAll()
            copy()
        }
    }

    function deviceLocaleCode() {
        const loc = Qt.locale()
        if (loc && loc.uiLanguages && loc.uiLanguages.length > 0) return loc.uiLanguages[0]
        return (loc && loc.name) ? loc.name : "en-GB"
    }

    function storefrontForLocale(lang) {
        const map = {
            "id": "id", "ja": "jp", "ko": "kr",
            "zh-Hans-CN": "cn", "zh-Hant-HK": "hk", "zh-Hant-TW": "tw",
            "en-GB": "gb", "en-AU": "au", "fr": "fr", "fr-CA": "ca",
            "de": "de", "es-ES": "es", "es": "mx", "it": "it",
            "nl": "nl", "pt-BR": "br", "pt-PT": "pt", "ru": "ru",
            "th": "th", "vi": "vn", "tr": "tr", "uk": "ua",
            "pl": "pl", "sv": "se", "da": "dk", "fi": "fi",
            "nb": "no", "el": "gr", "hu": "hu", "cs": "cz",
            "ar": "sa", "he": "il", "hi": "in", "ms": "my"
        }
        return map[lang] || "us"
    }

    function applyAppLanguage(reloadRoute) {
        const prevLocale = bridge.active_locale
        const target = Theme.appLanguage === "auto"
            ? (Qt.platform.os === "osx" ? "auto" : root.deviceLocaleCode())
            : Theme.appLanguage
        bridge.set_app_language(target)
        const resolved = bridge.active_locale
        const targetSf = Theme.authStorefront.length > 0
            ? Theme.authStorefront
            : (authBridge.is_authenticated ? authBridge.storefront : root.storefrontForLocale(resolved))
        if (resolved && resolved.length > 0 && (authBridge.language !== resolved || authBridge.storefront !== targetSf)) {
            authBridge.set_locale(targetSf, resolved)
        }
        if (reloadRoute && resolved !== prevLocale && Router.currentPath && Router.currentPath.length > 0) {
            if (scrollViewportContainer.activeEntry) {
                scrollViewportContainer.resetStack(Router.currentPath)
            } else {
                pageModel.load_route(Router.currentPath)
            }
        }
    }

    AppBridge {
        id: bridge
        Component.onCompleted: {
            Strings.bridge = bridge
            Router.bridge = bridge
            Theme.loadFromBridge(bridge)
            root.restoreWindowState()
            if (!root._isOverlayLaunch) {
                if (Theme.lyricsDrawerOpen) {
                    playerBridge.queue_open = false
                    playerBridge.lyrics_open = true
                } else if (Theme.queueDrawerOpen) {
                    playerBridge.lyrics_open = false
                    playerBridge.queue_open = true
                }
            }
            Qt.callLater(() => { root._windowStateReady = true })
            root.applyAppLanguage(false)
            if (Theme.audioQuality && Theme.audioQuality !== "aac") {
                playerBridge.select_audio_quality(Theme.audioQuality)
            }
            if (Theme.singModel) {
                playerBridge.select_sing_model(Theme.singModel)
            }
            if (Theme.singBackend) {
                playerBridge.select_sing_backend(Theme.singBackend)
            }
            if (Theme.singFeatureEnabled) {
                playerBridge.enable_sing_on_the_fly()
            }
            bridge.configure_window()
            Qt.callLater(root.syncMacMenuState)
        }
        onMenu_action: (actionId) => root.handleMacMenuAction(actionId)
        onThemes_revisionChanged: Theme.refreshThemes()
        onLast_installed_theme_idChanged: {
            if (last_installed_theme_id && last_installed_theme_id.length > 0) {
                Theme.refreshThemes()
                Theme.selectTheme(last_installed_theme_id)
            }
        }
    }

    // Read by handleClose: in macos_window.mm.
    readonly property bool settingsOpen: settingsModal.isOpen
    property bool _macMenuSyncPending: false
    property bool _eqSyncPending: false

    function syncMacMenuState() {
        if (!_macMenuSyncPending) {
            _macMenuSyncPending = true
            Qt.callLater(_flushMacMenuState)
        }
    }

    function _flushMacMenuState() {
        _macMenuSyncPending = false
        bridge.update_macos_menu_state(JSON.stringify({
            has_track: playerBridge.has_track,
            is_playing: playerBridge.is_playing,
            is_shuffled: playerBridge.is_shuffled,
            repeat_mode: playerBridge.repeat_mode,
            autoplay_enabled: playerBridge.autoplay_enabled,
            is_muted: playerBridge.is_muted,
            lyrics_open: playerBridge.lyrics_open,
            queue_open: playerBridge.queue_open,
            miniplayer_open: Boolean(root.miniPlayerWindow && root.miniPlayerWindow.visible),
            track_is_favorited: playerBridge.track_is_favorited,
            has_album: (playerBridge.track_album_id || "").length > 0,
            has_artist: (playerBridge.track_artist_id || "").length > 0,
            can_go_back: Router.canGoBack,
            can_go_forward: Router.canGoForward,
            is_authenticated: authBridge.is_authenticated,
            user_display_name: authBridge.user_display_name || ""
        }))
    }

    function handleMacMenuAction(actionId) {
        if (actionId === "open_settings") {
            settingsModal.isOpen ? settingsModal.close() : settingsModal.open("")
        } else if (actionId === "close_settings") {
            settingsModal.close()
        } else if (actionId === "open_shortcuts") {
            settingsModal.open("general")
        } else if (actionId === "open_locale") {
            localeModal.open()
        } else if (actionId === "new_playlist") {
            if (!authBridge.is_authenticated) {
                authModal.open()
            } else {
                root.newPlaylistItem = ({})
                root.newPlaylistModalOpen = true
            }
        } else if (actionId === "export_library") {
            if (!playerBridge.apple_store_signed_in) {
                authModal.open()
            } else {
                exportLibraryDialog.active = true
            }
        } else if (actionId === "upload_songs") {
            root.pickSongsToUpload(uploadSongsDialog)
        } else if (actionId === "upload_folder") {
            root.pickSongsToUpload(uploadFolderDialog)
        } else if (actionId === "focus_search" || actionId === "nav_search") {
            if (!Router.currentPath.startsWith("/search")) {
                Router.navigate("/search", pageFlickable.contentY)
            }
            Qt.callLater(() => { if (root.searchPage) root.searchPage.focusInput() })
        } else if (actionId === "toggle_favorite") {
            if (!authBridge.is_authenticated) {
                authModal.open()
            } else if (playerBridge.track_id) {
                const nextFav = !playerBridge.track_is_favorited
                root.setItemRating(playerBridge.track_id, nextFav ? 1 : 0)
                authBridge.toggle_favorite(playerBridge.track_kind || "songs", playerBridge.track_id, nextFav)
                if (nextFav && Theme.libraryAddFavoriteSongs) {
                    root.maybeAddToLibrary(playerBridge.track_kind || "songs", playerBridge.track_id)
                }
            }
        } else if (actionId === "add_to_library") {
            if (!authBridge.is_authenticated) {
                authModal.open()
            } else if (playerBridge.track_id) {
                authBridge.add_to_library(playerBridge.track_kind || "songs", playerBridge.track_id)
            }
        } else if (actionId === "go_to_album") {
            root.navigateToAlbum(playerBridge.track_album_id, playerBridge.track_album, playerBridge.track_id, playerBridge.track_kind)
        } else if (actionId === "go_to_artist") {
            root.navigateToArtist(playerBridge.track_artist_id, playerBridge.track_artist)
        } else if (actionId === "nav_home") {
            Router.navigate("/home", pageFlickable.contentY)
        } else if (actionId === "nav_new") {
            Router.navigate("/new", pageFlickable.contentY)
        } else if (actionId === "nav_radio") {
            Router.navigate("/radio", pageFlickable.contentY)
        } else if (actionId === "nav_library") {
            Router.navigate("/library", pageFlickable.contentY)
        } else if (actionId === "nav_back") {
            if (Router.canGoBack) Router.goBack(pageFlickable.contentY)
        } else if (actionId === "nav_forward") {
            if (Router.canGoForward) Router.goForward(pageFlickable.contentY)
        } else if (actionId === "toggle_lyrics") {
            if (!playerBridge.lyrics_open) playerBridge.queue_open = false
            playerBridge.lyrics_open = !playerBridge.lyrics_open
        } else if (actionId === "toggle_queue") {
            if (!playerBridge.queue_open) playerBridge.lyrics_open = false
            playerBridge.queue_open = !playerBridge.queue_open
        } else if (actionId === "toggle_miniplayer") {
            root.toggleMiniPlayer()
        } else if (actionId === "open_fullscreen") {
            if (playerBridge.has_track) {
                fullscreenPlayer.open(playerBridge.queue_open ? "queue" : (lyricsBridge.has_lyrics ? "lyrics" : "clean"))
            }
        } else if (actionId === "toggle_appearance") {
            Theme.colorMode = Theme.isDark ? "light" : "dark"
        } else if (actionId === "toggle_play") {
            if (playerBridge.has_track) playerBridge.toggle_play()
        } else if (actionId === "next_track") {
            if (playerBridge.has_track) playerBridge.next_track()
        } else if (actionId === "prev_track") {
            if (playerBridge.has_track) playerBridge.previous_track()
        } else if (actionId === "volume_up") {
            playerBridge.set_volume_level(Math.min(1.0, playerBridge.volume + 0.05))
        } else if (actionId === "volume_down") {
            playerBridge.set_volume_level(Math.max(0.0, playerBridge.volume - 0.05))
        } else if (actionId === "toggle_mute") {
            playerBridge.toggle_mute()
        } else if (actionId === "toggle_shuffle") {
            playerBridge.toggle_shuffle()
        } else if (actionId === "cycle_repeat") {
            playerBridge.cycle_repeat()
        } else if (actionId === "toggle_autoplay") {
            playerBridge.toggle_autoplay()
        } else if (actionId === "toggle_auth") {
            if (authBridge.is_authenticated) authBridge.sign_out()
            else authModal.open()
        } else if (actionId === "open_account_settings") {
            settingsModal.open("general")
        } else if (actionId === "open_manage_devices") {
            playerBridge.open_apple_manage_devices()
        }
    }

    Connections {
        target: playerBridge
        function onHas_trackChanged() { root.syncMacMenuState() }
        function onIs_playingChanged() { root.syncMacMenuState() }
        function onIs_shuffledChanged() { root.syncMacMenuState() }
        function onRepeat_modeChanged() { root.syncMacMenuState() }
        function onAutoplay_enabledChanged() { root.syncMacMenuState() }
        function onIs_mutedChanged() { root.syncMacMenuState() }
        function onLyrics_openChanged() { root.syncMacMenuState() }
        function onQueue_openChanged() { root.syncMacMenuState() }
        function onTrack_is_favoritedChanged() { root.syncMacMenuState() }
        function onTrack_album_idChanged() { root.syncMacMenuState() }
        function onTrack_artist_idChanged() { root.syncMacMenuState() }
        function onLastfm_auth_urlChanged() {
            if (playerBridge.lastfm_auth_url && playerBridge.lastfm_auth_url.length > 0) {
                Qt.openUrlExternally(playerBridge.lastfm_auth_url)
            }
        }
        function onLastfm_session_keyChanged() {
            if (playerBridge.lastfm_session_key && playerBridge.lastfm_session_key.length > 0) {
                Theme.lastfmSessionKey = playerBridge.lastfm_session_key
                Theme.lastfmUsername = playerBridge.lastfm_username
                playerBridge.update_integrations_config(Theme.integrationsConfigJson())
            }
        }
        function onListenbrainz_usernameChanged() {
            if (playerBridge.listenbrainz_username && playerBridge.listenbrainz_username.length > 0) {
                Theme.listenbrainzUsername = playerBridge.listenbrainz_username
                playerBridge.update_integrations_config(Theme.integrationsConfigJson())
            }
        }
    }
    Connections {
        target: Router
        function onCanGoBackChanged() { root.syncMacMenuState() }
        function onCanGoForwardChanged() { root.syncMacMenuState() }
    }
    Connections {
        target: authBridge
        function onIs_authenticatedChanged() { root.syncMacMenuState() }
        function onSong_upload_errorsChanged() {
            if (!root.isMobileLayout || root.parsedSongUploadErrors.length === 0) return
            const errors = root.parsedSongUploadErrors
            const more = errors.length > 1 ? " (+" + (errors.length - 1) + ")" : ""
            libraryToast.show(errors[0].file + ": " + Strings.t(errors[0].key) + more)
        }
        function onUser_display_nameChanged() { root.syncMacMenuState() }
        function onSocial_badging_jsonChanged() {
            Theme.setSocialBadgingJson(authBridge.social_badging_json)
        }
        function onSocial_revisionChanged() {
            if (root.socialEditorOpen && !authBridge.social_busy && authBridge.social_status_message === "Profile updated") {
                root.socialEditorOpen = false
            }
            if (authBridge.is_authenticated) {
                authBridge.refresh_social_badging(true)
            }
            if (root.activeEntry && root.activeEntry.model && root.activeEntry.model.route_kind === "profile") {
                root.activeEntry.model.load_route(root.activeEntry.routePath)
            }
        }
        function onSong_tags_revisionChanged() {
            root._tagEditAwaitingSync = true
            if (!pageModel.loading && /^\/library(\/(?!songs)|$)/.test(Router.currentPath)) pageModel.load_route(Router.currentPath)
            scrollViewportContainer.reloadLibraryLists()
        }
        function onSong_list_updated() {
            if (!pageModel.loading && Router.currentPath.startsWith("/library/songs")) pageModel.load_route(Router.currentPath)
        }
        function onSong_lyrics_saved(daapId) {
            lyricsBridge.reload_saved_lyrics(daapId)
        }
        // A failed save opens the form again with everything still in it.
        function onSong_tags_errorChanged() {
            if (authBridge.song_tags_error.length > 0) editSongInfoModal.open()
        }
        function onPlaylist_edit_revisionChanged() {
            if (editPlaylistModal.isOpen && !authBridge.playlist_edit_busy && authBridge.playlist_edit_error.length === 0) {
                const pending = editPlaylistModal._pendingHeaderUpdate
                if (pending && pageModel.resource_id === pending.playlistId) {
                    pageModel.apply_playlist_header_update(pending.title, pending.description, pending.isPublic)
                }
                editPlaylistModal._pendingHeaderUpdate = null
                editPlaylistModal.item.finishSavedClose()
            }
        }
        function onCollab_revisionChanged() {
            if (pageModel && pageModel.route_kind === "playlist") {
                pageModel.load_route(Router.currentPath)
            }
        }
        function onSocial_profile_editor_jsonChanged() {
            try {
                const d = JSON.parse(authBridge.social_profile_editor_json || "{}")
                if (d && d.loaded) {
                    root.socialEditName = d.name || ""
                    root.socialEditHandle = d.handle || ""
                    root.socialEditPrivate = !!d.is_private
                    root.socialEditHideListening = !!d.hide_listening_to
                    root.socialEditPlaylists = Array.isArray(d.shareable_playlists) ? d.shareable_playlists : []
                    root.socialEditAvatarUrl = d.artwork_url || ""
                    root.socialEditSuggestedHandles = Array.isArray(d.suggested_handles) ? d.suggested_handles : []
                }
            } catch (e) {}
        }
    }

    Connections {
        target: Theme
        function onGaplessPlaybackChanged() {
            playerBridge.set_playback_transitions(Theme.gaplessPlayback, Theme.crossfadeMode, Theme.crossfadeDurationSec)
        }
        function onCrossfadeModeChanged() {
            playerBridge.set_playback_transitions(Theme.gaplessPlayback, Theme.crossfadeMode, Theme.crossfadeDurationSec)
        }
        function onCrossfadeDurationSecChanged() {
            playerBridge.set_playback_transitions(Theme.gaplessPlayback, Theme.crossfadeMode, Theme.crossfadeDurationSec)
        }
        function _scheduleEqSync() {
            if (!root._eqSyncPending) {
                root._eqSyncPending = true
                Qt.callLater(function() {
                    root._eqSyncPending = false
                    playerBridge.set_museic_eq(Theme.eqConfigJson())
                })
            }
        }
        function onEqEnabledChanged() { _scheduleEqSync() }
        function onEqPresetChanged() { _scheduleEqSync() }
        function onEqBandsChanged() { _scheduleEqSync() }
        function onEqPreampDbChanged() { _scheduleEqSync() }
        function onEqSpatializerChanged() { _scheduleEqSync() }
        function onEqBassBoostChanged() { _scheduleEqSync() }
        function onEqClarityChanged() { _scheduleEqSync() }
        function onEqAutoPreampChanged() { _scheduleEqSync() }
        function onEqLimiterEnabledChanged() { _scheduleEqSync() }
        function onEqLimiterCeilingDbChanged() { _scheduleEqSync() }
        function onEqBandQChanged() { _scheduleEqSync() }
        function onEqBalanceChanged() { _scheduleEqSync() }
        function onEqMonoDownmixChanged() { _scheduleEqSync() }
        function onEqSubsonicHpfHzChanged() { _scheduleEqSync() }
        function onEqCrossfeedChanged() { _scheduleEqSync() }
        function onEqBassFreqHzChanged() { _scheduleEqSync() }
        function onEqClarityFreqHzChanged() { _scheduleEqSync() }
        function onUseListeningHistoryChanged() { playerBridge.set_listening_history(Theme.useListeningHistory) }
        function onAllowExplicitContentChanged() { playerBridge.set_allow_explicit_content(Theme.allowExplicitContent) }
        function onDownloadAudioQualityChanged() { playerBridge.select_download_quality(Theme.downloadAudioQuality) }
        function onDownloadDolbyAtmosChanged() { playerBridge.set_download_dolby_atmos(Theme.downloadDolbyAtmos) }
        function onRestrictionsRestrictMusicVideosChanged() { playerBridge.set_restrict_music_videos(Theme.restrictionsRestrictMusicVideos) }
        function onSoundCheckChanged() { playerBridge.set_sound_check(Theme.soundCheck) }
        function onCaptureMediaKeysChanged() { playerBridge.set_capture_media_keys(Theme.captureMediaKeys) }
        function onNotifySongChangesChanged() { playerBridge.set_track_notifications(Theme.notifySongChanges) }
        function onDolbyPassthroughChanged() { playerBridge.set_dolby_passthrough(Theme.dolbyPassthrough) }
        function onCastTvVisualsChanged() { playerBridge.set_cast_tv_visuals(Theme.castTvVisuals) }
        function onCastTvPresetChanged() { playerBridge.set_cast_tv_video_config(Theme.castTvWidth, Theme.castTvHeight, Theme.castTvFps, Theme.castTvBitrateKbps) }
        function onCastTvBitrateKbpsChanged() { playerBridge.set_cast_tv_video_config(Theme.castTvWidth, Theme.castTvHeight, Theme.castTvFps, Theme.castTvBitrateKbps) }
        function onAppLanguageChanged() {
            root.applyAppLanguage(true)
        }
    }

    Connections {
        target: Qt.application
        function onStateChanged() {
            if (Qt.application.state === Qt.ApplicationActive && Theme.appLanguage === "auto") {
                root.applyAppLanguage(true)
            }
        }
    }

    RouterBridge {
        id: routerBridge
    }

    PlayerBridge {
        id: playerBridge
        Component.onCompleted: {
            Theme.loadFromBridge(bridge)
            init_player()
            set_playback_transitions(Theme.gaplessPlayback, Theme.crossfadeMode, Theme.crossfadeDurationSec)
            set_museic_eq(Theme.eqConfigJson())
            update_integrations_config(Theme.integrationsConfigJson())
            set_listening_history(Theme.useListeningHistory)
            set_allow_explicit_content(Theme.allowExplicitContent)
            select_download_quality(Theme.downloadAudioQuality)
            set_download_dolby_atmos(Theme.downloadDolbyAtmos)
            set_restrict_music_videos(Theme.restrictionsRestrictMusicVideos)
            set_sound_check(Theme.soundCheck)
            set_capture_media_keys(Theme.captureMediaKeys)
            set_track_notifications(Theme.notifySongChanges)
            set_dolby_passthrough(Theme.dolbyPassthrough)
            set_cast_tv_visuals(Theme.castTvVisuals)
            set_cast_tv_video_config(Theme.castTvWidth, Theme.castTvHeight, Theme.castTvFps, Theme.castTvBitrateKbps)
            set_song_cache_settings(Theme.songCacheEnabled, Theme.songCacheMaxMb)
            Theme.downloadedIds = root.parsedOfflineStats.downloaded_ids || []
            Theme.downloadingIds = root.parsedOfflineStats.downloading_ids || []
        }
        onIos_handoff_addressChanged: if (ios_handoff_address.length > 0) Theme.handoffIntroSeen = true
        onOffline_stats_jsonChanged: {
            const st = root.parsedOfflineStats
            Theme.downloadedIds = st.downloaded_ids || []
            Theme.downloadingIds = st.downloading_ids || []
        }
        onOffline_revisionChanged: {
            if (Router.currentPath === "/library/downloaded" || Router.currentPath.indexOf("/library/downloaded/") === 0) {
                pageModel.load_route(Router.currentPath)
            }
        }
        onTrack_idChanged: {
            if (Qt.application.arguments.indexOf("--overlay=lyrics") < 0) {
                lyricsBridge.load_for_track(track_id)
            }
        }
        onPosition_msChanged: lyricsBridge.update_playback_position(position_ms)
        onLyrics_openChanged: {
            lyricsBridge.set_drawer_open(lyrics_open)
            if (root._windowStateReady && !root._isOverlayLaunch) Theme.lyricsDrawerOpen = lyrics_open
        }
        onQueue_openChanged: {
            if (root._windowStateReady && !root._isOverlayLaunch) Theme.queueDrawerOpen = queue_open
        }
        onPlayback_errorChanged: {
            if (playback_error.length > 0) {
                if (playback_error.indexOf("EXPLICIT_CONTENT_RESTRICTED") !== -1) {
                    root.promptExplicitRestriction("play", root._lastPlayRetry)
                    return
                }
                console.error("[amuseic][playback]", playback_error)
                libraryToast.show(playback_error)
            }
        }
    }

    LyricsBridge {
        id: lyricsBridge
        Component.onCompleted: {
            set_offline_romanizer_enabled(Theme.lyricsOfflineRomanization)
            set_translation_enabled(Theme.lyricsShowTranslation)
            set_transliteration_enabled(Theme.lyricsShowTransliteration)
            external_lyrics_enabled = Theme.lyricsExternalEnabled
            prefer_external_lyrics = Theme.lyricsPreferExternal
            preferred_provider = Theme.lyricsPreferredProvider
            custom_kpoe_url = Theme.lyricsCustomKpoeUrl
            update_lyrics_config(Theme.lyricsConfigJson())
        }
        onShow_translationChanged: {
            if (root._windowStateReady && !root._isOverlayLaunch) Theme.lyricsShowTranslation = show_translation
        }
        onShow_transliterationChanged: {
            if (root._windowStateReady && !root._isOverlayLaunch) Theme.lyricsShowTransliteration = show_transliteration
        }
    }

    Connections {
        target: Theme
        function onLyricsOfflineRomanizationChanged() {
            lyricsBridge.set_offline_romanizer_enabled(Theme.lyricsOfflineRomanization)
        }
        function onLyricsExternalEnabledChanged() {
            lyricsBridge.external_lyrics_enabled = Theme.lyricsExternalEnabled
        }
        function onLyricsPreferExternalChanged() {
            lyricsBridge.prefer_external_lyrics = Theme.lyricsPreferExternal
        }
        function onLyricsPreferredProviderChanged() {
            lyricsBridge.preferred_provider = Theme.lyricsPreferredProvider
        }
        function onLyricsCustomKpoeUrlChanged() {
            lyricsBridge.custom_kpoe_url = Theme.lyricsCustomKpoeUrl
            lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson())
        }
        function onLyricsProviderOrderChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsSourceOrderChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsPreferUnisonVideoChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsCacheStrategyChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsTranslationProviderChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsRomanizationProviderChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsTransliterationTargetScriptChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsOverrideTranslateTargetChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsCustomTranslateTargetChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsGeminiApiKeyChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsGeminiModelChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsGeminiRomanizationModelChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsOpenRouterApiKeyChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsOpenRouterModelChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsDeepLApiKeyChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsOverrideGeminiPromptChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsCustomGeminiPromptChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsOverrideGeminiRomanizePromptChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
        function onLyricsCustomGeminiRomanizePromptChanged() { lyricsBridge.update_lyrics_config(Theme.lyricsConfigJson()) }
    }

    readonly property bool textInputFocused: root.activeFocusItem !== null
        && root.activeFocusItem.visible
        && (root.activeFocusItem.cursorPosition !== undefined || root.activeFocusItem.selectByMouse !== undefined)
    readonly property bool playbackShortcutsEnabled: !textInputFocused
        && !authModal.shown
        && !localeModal.shown
        && !settingsModal.shown
        && !editPlaylistModal.shown
        && !editSongInfoModal.shown
        && !collaborationModal.shown
        && !contextMenu.shown
        && !fullscreenPlayer.shown
        && !root.artistBioOpen
        && !root.socialEditorOpen
        && !root.findFriendsOpen

    Shortcut {
        sequence: "Space"
        enabled: root.playbackShortcutsEnabled && playerBridge.has_track
        onActivated: playerBridge.toggle_play()
    }
    Shortcut {
        sequence: "Left"
        enabled: root.playbackShortcutsEnabled && playerBridge.has_track
        onActivated: playerBridge.seek_ms(Math.max(0, playerBridge.position_ms - 10000))
    }
    Shortcut {
        sequence: "Right"
        enabled: root.playbackShortcutsEnabled && playerBridge.has_track
        onActivated: playerBridge.seek_ms(playerBridge.position_ms + 10000)
    }
    Shortcut {
        sequence: "Up"
        enabled: root.playbackShortcutsEnabled
        onActivated: playerBridge.set_volume_level(Math.min(1.0, playerBridge.volume + 0.05))
    }
    Shortcut {
        sequence: "Down"
        enabled: root.playbackShortcutsEnabled
        onActivated: playerBridge.set_volume_level(Math.max(0.0, playerBridge.volume - 0.05))
    }
    Shortcut {
        sequence: "M"
        enabled: root.playbackShortcutsEnabled
        onActivated: playerBridge.toggle_mute()
    }
    Shortcut {
        sequence: "L"
        enabled: root.playbackShortcutsEnabled && playerBridge.has_track
        onActivated: {
            if (root.isMobileLayout) {
                fullscreenPlayer.open("lyrics")
                return
            }
            if (!playerBridge.lyrics_open) playerBridge.queue_open = false
            playerBridge.lyrics_open = !playerBridge.lyrics_open
        }
    }
    Shortcut {
        sequence: "Q"
        enabled: root.playbackShortcutsEnabled
        onActivated: {
            if (root.isMobileLayout) {
                if (playerBridge.has_track) fullscreenPlayer.open("queue")
                return
            }
            if (!playerBridge.queue_open) playerBridge.lyrics_open = false
            playerBridge.queue_open = !playerBridge.queue_open
        }
    }
    Shortcut {
        sequence: "F"
        enabled: root.playbackShortcutsEnabled && playerBridge.has_track
        onActivated: fullscreenPlayer.open(playerBridge.queue_open ? "queue" : (lyricsBridge.has_lyrics ? "lyrics" : "clean"))
    }
    Shortcut {
        sequence: "Ctrl+I"
        enabled: root.playbackShortcutsEnabled && playerBridge.apple_store_signed_in
        onActivated: root.editSelectedSongs()
    }
    Shortcut {
        sequences: [StandardKey.SelectAll]
        enabled: root.playbackShortcutsEnabled
        onActivated: Router.selectAllTracks()
    }
    Shortcut {
        sequences: [StandardKey.Find]
        onActivated: {
            if (!Router.currentPath.startsWith("/search")) {
                Router.navigate("/search", pageFlickable.contentY)
            }
            Qt.callLater(() => { if (root.searchPage) root.searchPage.focusInput() })
        }
    }
    Shortcut {
        sequence: "Alt+Left"
        enabled: Router.canGoBack && !fullscreenPlayer.shown
        onActivated: Router.goBack(pageFlickable.contentY)
    }
    Shortcut {
        sequence: "Alt+Right"
        enabled: Router.canGoForward && !fullscreenPlayer.shown
        onActivated: Router.goForward(pageFlickable.contentY)
    }
    Shortcut {
        sequence: "Ctrl+["
        enabled: Router.canGoBack && !fullscreenPlayer.shown
        onActivated: Router.goBack(pageFlickable.contentY)
    }
    Shortcut {
        sequence: "Ctrl+]"
        enabled: Router.canGoForward && !fullscreenPlayer.shown
        onActivated: Router.goForward(pageFlickable.contentY)
    }
    Shortcut {
        sequences: ["Ctrl+=", "Ctrl++"]
        context: Qt.ApplicationShortcut
        onActivated: Theme.uiScale = Math.min(1.50, Math.round((Theme.uiScale + 0.05) * 20) / 20)
    }
    Shortcut {
        sequence: "Ctrl+-"
        context: Qt.ApplicationShortcut
        onActivated: Theme.uiScale = Math.max(0.75, Math.round((Theme.uiScale - 0.05) * 20) / 20)
    }
    Shortcut {
        sequence: "Ctrl+0"
        context: Qt.ApplicationShortcut
        onActivated: Theme.uiScale = 1.0
    }

    property bool _hasExplicitLaunchRoute: Qt.application.arguments.length > 1 && Qt.application.arguments[1].startsWith("/")
    property bool _initialHomeRedirected: false

    function applyStartupRoute() {
        if (root._initialHomeRedirected || root._hasExplicitLaunchRoute || !Theme.settingsLoaded) return
        if (!authBridge.is_authenticated) return
        if (Router.currentPath !== "/new" || Router.backStack.length > 0) return
        root._initialHomeRedirected = true
        Router.replaceInitial(Theme.startupRoute.length > 0 ? Theme.startupRoute : "/home")
    }

    AuthBridge {
        id: authBridge
        Component.onCompleted: init_session()
        onItem_rating_loaded: (id, rating) => {
            if (root.itemRatings[id] === undefined) root.rememberItemRating(id, rating)
        }
        onSuggest_less_failed: (id) => root.rememberItemRating(id, undefined)
        onIs_authenticatedChanged: {
            root.itemRatings = ({})
            if (is_authenticated) {
                authModal.close()
                if (!root._hasExplicitLaunchRoute && !root._initialHomeRedirected && Router.currentPath === "/new" && Router.backStack.length === 0) {
                    if (!Theme.settingsLoaded) {
                        Qt.callLater(root.applyStartupRoute)
                        return
                    }
                    root._initialHomeRedirected = true
                    Router.replaceInitial(Theme.startupRoute.length > 0 ? Theme.startupRoute : "/home")
                    return
                }
            }
            if (!pageModel.loading && (pageModel.route_kind === "home" || pageModel.route_kind === "library" || pageModel.route_kind === "search")) {
                pageModel.load_route(Router.currentPath)
            }
        }
        onLibrary_toast: (message_key) => libraryToast.show(Strings.t(message_key))
        onLibrary_share_url_resolved: (action_id, kind, url) => copyShareUrl(action_id, kind, url)
        onLibrary_revisionChanged: {
            if (root._pendingPlaylistAddTitle.length > 0) {
                const title = root._pendingPlaylistAddTitle
                root._pendingPlaylistAddTitle = ""
                playlistDropBanner.showStatus("Added to " + title, 2200)
            }
            const tagsEdited = root._tagEditAwaitingSync
            root._tagEditAwaitingSync = false
            if (tagsEdited) scrollViewportContainer.reloadLibraryLists()
            if (!pageModel.loading && (
                pageModel.route_kind === "library"
                || (pageModel.route_kind === "playlist" && pageModel.resource_id.startsWith("p."))
                || /^\/library\/artists?\//.test(Router.currentPath)
                || (tagsEdited && /^\/library\/albums?\//.test(Router.currentPath))
            )) {
                pageModel.load_route(Router.currentPath)
            }
        }
    }

    PageModel {
        id: fallbackPageModel
    }

    Flickable {
        id: fallbackFlickable
        visible: false
    }

    Timer {
        interval: 5000
        running: Qt.application.arguments.length > 2 && !Qt.application.arguments[2].startsWith("--")
        repeat: false
        onTriggered: pageFlickable.contentY = Math.min(
            parseInt(Qt.application.arguments[2]),
            Math.max(0, pageFlickable.contentHeight - pageFlickable.height))
    }

    property string _pendingGrabPath: ""
    property int _grabPollTicks: 0
    Timer {
        id: grabStartupTimer
        interval: 250
        running: {
            for (let i = 0; i < Qt.application.arguments.length; i++) {
                if (Qt.application.arguments[i].startsWith("--grab=")) return true
            }
            return false
        }
        repeat: true
        onTriggered: {
            root._grabPollTicks += 1
            if (root._grabPollTicks < 4) return
            if (pageModel.loading && root._grabPollTicks < 24) return
            stop()
            let overlay = ""
            for (let i = 0; i < Qt.application.arguments.length; i++) {
                const a = Qt.application.arguments[i]
                if (a.startsWith("--grab=")) root._pendingGrabPath = a.slice(7)
                if (a.startsWith("--overlay=")) overlay = a.slice(10)
            }
            if (Qt.application.arguments.length > 2 && !Qt.application.arguments[2].startsWith("--")) {
                pageFlickable.contentY = Math.min(
                    parseInt(Qt.application.arguments[2]),
                    Math.max(0, pageFlickable.contentHeight - pageFlickable.height))
            }
            if (overlay === "locale") localeModal.open()
            else if (overlay === "auth") authModal.open()
            else if (overlay === "player") {
                playerBridge.load_preview_mock()
            }
            else if (overlay === "upnext") {
                playerBridge.load_preview_mock()
                playerBridge.queue_open = true
            }
            else if (overlay === "lyrics") {
                playerBridge.load_preview_mock()
                lyricsBridge.load_mock_ttml_sample()
                lyricsBridge.update_playback_position(playerBridge.position_ms)
                playerBridge.queue_open = false
                playerBridge.lyrics_open = true
            }
            else if (overlay === "fullscreen" || overlay === "fullscreen-lyrics") {
                playerBridge.load_preview_mock()
                lyricsBridge.load_mock_ttml_sample()
                lyricsBridge.update_playback_position(playerBridge.position_ms)
                fullscreenPlayer.open("lyrics")
            }
            else if (overlay === "fullscreen-queue") {
                playerBridge.load_preview_mock()
                lyricsBridge.load_mock_ttml_sample()
                fullscreenPlayer.open("queue")
            }
            else if (overlay === "fullscreen-clean") {
                playerBridge.load_preview_mock()
                fullscreenPlayer.open("clean")
            }
            else if (overlay === "play") {
                playerBridge.play_tracks_json(pageModel.tracks_json, 0, false, pageModel.resource_id, pageModel.title)
                playerBridge.set_volume_level(0.45)
                playerBridge.queue_open = true
                grabCaptureTimer.playWaitTicks = 0
                grabCaptureTimer.interval = 400
            }
            else if (overlay === "context") {
                contextMenu.build().openAt({
                    id: "l.pin1",
                    kind: "library-albums",
                    title: "Random Access Memories",
                    subtitle: "Daft Punk",
                    route_path: "/library/albums/l.pin1",
                    in_library: true,
                    is_favorited: false,
                    album_id: "1440857781",
                    artist_id: "5468295"
                }, root.x + 560, root.y + 260)
            }
            grabCaptureTimer.start()
        }
    }

    Timer {
        id: grabCaptureTimer
        interval: 2200
        repeat: false
        property int playWaitTicks: 0
        onTriggered: {
            if (Qt.application.arguments.indexOf("--overlay=play") >= 0) {
                playWaitTicks += 1
                if ((playWaitTicks < 8 || playerBridge.is_loading || (playerBridge.is_playing && playerBridge.is_video && !playerBridge.video_url) || (playerBridge.is_playing && !playerBridge.is_video && playerBridge.position_ms < 1500)) && playWaitTicks < 60) {
                    grabCaptureTimer.restart()
                    return
                }
                if (playerBridge.is_video && (!root.videoPlayer || root.videoPlayer.opacity < 0.99 || (root.videoPlayer.mediaPosMs < 1200 && !root.videoPlayer.mediaErrorStr)) && playWaitTicks < 65) {
                    grabCaptureTimer.restart()
                    return
                }
                console.log("PLAY_TELEM",
                    "playing=" + playerBridge.is_playing,
                    "loading=" + playerBridge.is_loading,
                    "is_video=" + playerBridge.is_video,
                    "video_url=" + playerBridge.video_url,
                    "vpos=" + (root.videoPlayer ? root.videoPlayer.mediaPosMs : 0),
                    "vhas=" + (root.videoPlayer ? root.videoPlayer.mediaHasVideo : false),
                    "verr=" + (root.videoPlayer ? root.videoPlayer.mediaErrorStr : ""),
                    "subs=" + (playerBridge.video_subtitles_json ? playerBridge.video_subtitles_json.length : 0),
                    "preview=" + playerBridge.is_preview,
                    "badge=" + playerBridge.audio_badge,
                    "cdm=" + playerBridge.drm_cdm_loaded,
                    "pos=" + playerBridge.position_ms,
                    "dur=" + playerBridge.duration_ms,
                    "err=" + playerBridge.playback_error)
            }
            if (Qt.application.arguments.length > 2 && !Qt.application.arguments[2].startsWith("--")) {
                const targetY = parseInt(Qt.application.arguments[2])
                if (!isNaN(targetY)) {
                    pageFlickable.contentY = Math.min(
                        targetY,
                        Math.max(0, pageFlickable.contentHeight - pageFlickable.height))
                }
            }
            const ok = mainRoot.grabToImage(function(res) {
                if (root._pendingGrabPath.length > 0) {
                    res.saveToFile(root._pendingGrabPath)
                }
                Qt.exit(0)
            })
            if (!ok) {
                console.warn("grabToImage returned false")
                Qt.exit(1)
            }
        }
    }

    Timer {
        id: suggestionTimer
        interval: 250
        repeat: false
        property string pendingTerm: ""
        onTriggered: pageModel.load_suggestions(pendingTerm)
    }

    Connections {
        target: Theme
        function onSettingsLoadedChanged() {
            root.applyStartupRoute()
        }
    }

    Connections {
        target: Router
        function onStackReset(newPath) {
            if (fullscreenPlayer && fullscreenPlayer.isOpen) fullscreenPlayer.close()
            root.activeSeeAllShelf = null
            suggestionTimer.stop()
            scrollTopAnim.stop()
            scrollViewportContainer.resetStack(newPath)
        }
        function onStackPushed(newPath) {
            if (fullscreenPlayer && fullscreenPlayer.isOpen) fullscreenPlayer.close()
            root.activeSeeAllShelf = null
            suggestionTimer.stop()
            scrollTopAnim.stop()
            scrollViewportContainer.pushRoute(newPath)
        }
        function onStackPopped(targetPath) {
            if (fullscreenPlayer && fullscreenPlayer.isOpen) fullscreenPlayer.close()
            root.activeSeeAllShelf = null
            suggestionTimer.stop()
            scrollTopAnim.stop()
            scrollViewportContainer.popRoute(targetPath)
        }
        function onStackForwarded(targetPath) {
            if (fullscreenPlayer && fullscreenPlayer.isOpen) fullscreenPlayer.close()
            root.activeSeeAllShelf = null
            suggestionTimer.stop()
            scrollTopAnim.stop()
            scrollViewportContainer.forwardRoute(targetPath)
        }
        function onSameRouteClicked(path) {
            scrollTopAnim.to = 0
            scrollTopAnim.restart()
        }
    }

    NumberAnimation {
        id: scrollTopAnim
        target: pageFlickable
        property: "contentY"
        duration: 280
        easing.type: Easing.OutCubic
    }

    Shortcut {
        sequence: "Escape"
        onActivated: {
            if (Theme.themeDebugPickerActive) Theme.themeDebugPickerActive = false
            else if (contextMenu.isOpen) contextMenu.close()
            else if (libraryBarOverlay.sortMenuOpen) libraryBarOverlay.closeMenu()
            else if (playlistBarOverlay.sortMenuOpen) playlistBarOverlay.closeMenu()
            else if (playerBar.sleepTimerMenuOpen) playerBar.closeSleepTimerMenu()
            else if (editPlaylistModal.isOpen) editPlaylistModal.item.requestClose()
            else if (editSongInfoModal.isOpen) editSongInfoModal.item.requestClose()
            else if (collaborationModal.isOpen) collaborationModal.item.requestClose()
            else if (root.findFriendsOpen) { root.findFriendsOpen = false; authBridge.clear_social_search() }
            else if (root.socialEditorOpen && !authBridge.social_busy) root.socialEditorOpen = false
            else if (root.explicitDialogOpen) { root.explicitDialogOpen = false; root._pendingExplicitAction = null }
            else if (root.updateDialogOpen && !bridge.update_installing) { root.updateDialogOpen = false }
            else if (root.artistBioOpen) root.artistBioOpen = false
            else if (settingsModal.isOpen) settingsModal.close()
            else if (authModal.isOpen && !authBridge.auth_busy) authModal.close()
            else if (castPickerModal.isOpen) castPickerModal.close()
            else if (handoffIntroModal.isOpen) handoffIntroModal.close()
            else if (localeModal.isOpen) localeModal.close()
            else if (fullscreenPlayer.isOpen) fullscreenPlayer.close()
            else if (playerBridge.lyrics_open) playerBridge.lyrics_open = false
            else if (root.activeSeeAllShelf !== null) root.closeSeeAllShelf()
            else root.mobileDrawerOpen = false
        }
    }
    Shortcut {
        sequence: "Ctrl+Shift+D"
        onActivated: Theme.colorMode = Theme.isDark ? "light" : "dark"
    }
    Shortcut {
        sequences: [StandardKey.Preferences, "Ctrl+,"]
        onActivated: settingsModal.isOpen ? settingsModal.close() : settingsModal.open("")
    }
    Shortcut {
        sequence: "Ctrl+Shift+C"
        enabled: Theme.themeDebugEnabled
        onActivated: Theme.themeDebugPickerActive = !Theme.themeDebugPickerActive
    }

    Binding {
        target: Theme
        property: "dockedLeftInset"
        value: root.contentLeftInset
    }
    Binding {
        target: Theme
        property: "dockedRightInset"
        value: root.contentRightInset
    }

    Item {
        id: mainRoot
        anchors.fill: parent

        PointHandler {
            enabled: searchBarOverlay.visible && searchBarOverlay.inputActiveFocus
            acceptedButtons: Qt.LeftButton | Qt.RightButton
            onActiveChanged: {
                if (active && !searchBarOverlay.containsWindowPoint(point.position.x, point.position.y)) {
                    searchBarOverlay.clearFocus()
                }
            }
        }

        PointHandler {
            enabled: libraryBarOverlay.visible && (libraryBarOverlay.inputActiveFocus || libraryBarOverlay.sortMenuOpen)
            acceptedButtons: Qt.LeftButton | Qt.RightButton
            onActiveChanged: {
                if (active && !libraryBarOverlay.containsWindowPoint(point.position.x, point.position.y)) {
                    libraryBarOverlay.clearFocus()
                    libraryBarOverlay.closeMenu()
                }
            }
        }

        PointHandler {
            enabled: playlistBarOverlay.visible && (playlistBarOverlay.inputActiveFocus || playlistBarOverlay.sortMenuOpen)
            acceptedButtons: Qt.LeftButton | Qt.RightButton
            onActiveChanged: {
                if (active && !playlistBarOverlay.containsWindowPoint(point.position.x, point.position.y)) {
                    playlistBarOverlay.clearFocus()
                    playlistBarOverlay.closeMenu()
                }
            }
        }

        TopMobileHeader {
            id: mobileHeader
            visible: root.isMobileLayout && !root.fullscreenCoversMain
            anchors.top: parent.top
            anchors.left: parent.left
            anchors.right: parent.right
            z: Theme.zWebChrome
            drawerOpen: root.mobileDrawerOpen
            canGoBack: Router.canGoBack && !(/^\/(home|new|radio|library|search)\/?$/.test(Router.currentPath || ""))
            hasLeftTrafficLights: root.showMacTrafficLights
            rightWindowInset: root.topRightWindowInset
            allowDoubleClickMaximize: root.hasTopRightWindowControls
            backdropSource: scrollViewportContainer
            hasAmbientBg: root.effectiveBgHex.length > 0
            isDarkAmbient: root.effectiveDarkAmbient
            onToggleDrawer: root.mobileDrawerOpen = !root.mobileDrawerOpen
            onGoBackRequested: Router.goBack(pageFlickable.contentY)
            onAccountRequested: authBridge.is_authenticated ? settingsModal.open("") : authModal.open()
        }

        Item {
            id: scrollViewportContainer
            visible: !root.fullscreenCoversMain
            anchors.top: parent.top
            anchors.bottom: parent.bottom
            anchors.left: parent.left
            anchors.right: parent.right
            clip: true
            z: Theme.zDefault
            layer.enabled: !Theme.increasedContrast && !root.fullscreenCoversMain && width > 0 && height > 0
            layer.smooth: false

            property var _backEntries: []
            property var _forwardEntries: []
            property var activeEntry: null
            property var peekEntry: null

            property real swipeOffset: 0
            property bool swipeActive: false
            property bool swipeAnimating: false

            readonly property real swipeContentLeft: root.contentLeftInset
            readonly property real swipeContentWidth: Math.max(240, width - root.contentLeftInset - root.contentRightInset)
            readonly property real swipeProgress: Math.max(0, Math.min(1, swipeOffset / Math.max(1, swipeContentWidth)))
            readonly property real swipeThreshold: Math.min(160, Math.max(96, swipeContentWidth * 0.16))

            Timer {
                id: deferredGcTimer
                interval: 1500
                repeat: false
                onTriggered: gc()
            }

            function _clearEntries(list) {
                if (list.length === 0) return
                for (let i = 0; i < list.length; i++) {
                    if (list[i]) list[i].destroy()
                }
                deferredGcTimer.restart()
            }

            function _createEntry(path, active) {
                const startActive = (active === undefined) ? true : Boolean(active)
                const obj = pageStackEntryComp.createObject(scrollViewportContainer, {
                    routePath: path,
                    isActive: startActive,
                    isPeeking: !startActive
                })
                if (obj) obj.initForPath(path)
                return obj
            }

            // Library searches, and the library pages that going back or forward shows again.
            function reloadLibraryLists() {
                for (const entry of _backEntries.concat(_forwardEntries)) {
                    const path = entry.routePath
                    if (/^\/search\?.*\bscope=library\b/.test(path) || (!entry.isActive && /^\/library(\/|$)/.test(path))) {
                        entry.model.load_route(path)
                    }
                }
            }

            function resetStack(path) {
                swipeCancelAnim.stop()
                swipeCommitAnim.stop()
                swipeActive = false
                swipeAnimating = false
                swipeOffset = 0
                peekEntry = null
                _clearEntries(_backEntries)
                _clearEntries(_forwardEntries)
                const entry = _createEntry(path)
                _backEntries = entry ? [entry] : []
                _forwardEntries = []
                activeEntry = entry
            }

            function pushRoute(path) {
                _clearEntries(_forwardEntries)
                _forwardEntries = []
                const b = _backEntries.slice()
                if (b.length > 0 && b[b.length - 1]) {
                    b[b.length - 1].isActive = false
                    b[b.length - 1].isPeeking = false
                }
                const entry = _createEntry(path)
                if (entry) {
                    b.push(entry)
                    let evicted = false
                    while (b.length > 4) {
                        const oldest = b.shift()
                        if (oldest) {
                            oldest.destroy()
                            evicted = true
                        }
                    }
                    if (evicted) deferredGcTimer.restart()
                    entry.playEnterAnim()
                }
                _backEntries = b
                activeEntry = entry
            }

            function popRoute(targetPath) {
                const fromSwipe = swipeAnimating || swipeOffset > 0.5
                const b = _backEntries.slice()
                if (b.length <= 1) {
                    resetStack(targetPath)
                    if (activeEntry) {
                        if (Router.scrollMemory && Router.scrollMemory[targetPath] > 0) {
                            activeEntry.pendingRestoreScrollY = Router.scrollMemory[targetPath]
                        }
                        if (!fromSwipe) activeEntry.playFadeAnim()
                    }
                    return
                }
                const popped = b.pop()
                if (popped) {
                    popped.isActive = false
                    popped.isPeeking = false
                }
                if (fromSwipe) {
                    swipeOffset = 0
                    swipeAnimating = false
                }
                const f = _forwardEntries.slice()
                if (popped) {
                    f.push(popped)
                    let evicted = false
                    while (f.length > 2) {
                        const oldestFwd = f.shift()
                        if (oldestFwd) {
                            oldestFwd.destroy()
                            evicted = true
                        }
                    }
                    if (evicted) deferredGcTimer.restart()
                }
                const prev = b[b.length - 1]
                if (prev) {
                    prev.isActive = true
                    prev.isPeeking = false
                }
                _backEntries = b
                _forwardEntries = f
                peekEntry = null
                activeEntry = prev || null
            }

            function forwardRoute(targetPath) {
                const f = _forwardEntries.slice()
                if (f.length === 0) {
                    pushRoute(targetPath)
                    return
                }
                const next = f.pop()
                const b = _backEntries.slice()
                if (b.length > 0 && b[b.length - 1]) {
                    b[b.length - 1].isActive = false
                    b[b.length - 1].isPeeking = false
                }
                if (next) {
                    next.isActive = true
                    next.isPeeking = false
                    b.push(next)
                }
                _backEntries = b
                _forwardEntries = f
                activeEntry = next || null
            }

            function canSwipeBack() {
                if (root.fullscreenCoversMain || settingsModal.isOpen || authModal.isOpen || localeModal.isOpen || root.artistBioOpen || root.socialEditorOpen || root.findFriendsOpen || root.newPlaylistModalOpen || editPlaylistModal.isOpen || editSongInfoModal.isOpen || collaborationModal.isOpen || root.newFolderModalOpen) {
                    return false
                }
                return root.activeSeeAllShelf !== null || Router.canGoBack
            }

            function prepareSwipePreview() {
                if (root.activeSeeAllShelf !== null) {
                    peekEntry = null
                    return
                }
                let prev = _backEntries.length >= 2 ? _backEntries[_backEntries.length - 2] : null
                if (!prev && Router.backStack && Router.backStack.length > 0) {
                    const prevPath = Router.backStack[Router.backStack.length - 1]
                    if (prevPath && prevPath.length > 0) {
                        prev = _createEntry(prevPath, false)
                        if (prev) {
                            if (Router.scrollMemory && Router.scrollMemory[prevPath] > 0) {
                                prev.pendingRestoreScrollY = Router.scrollMemory[prevPath]
                            }
                            const b = _backEntries.slice()
                            b.unshift(prev)
                            _backEntries = b
                        }
                    }
                }
                peekEntry = prev
                if (prev) prev.isPeeking = true
            }

            function finishSwipeGesture() {
                if (!swipeActive && swipeOffset <= 0.5) {
                    return
                }
                swipeActive = false
                if (swipeOffset >= swipeThreshold && canSwipeBack()) {
                    swipeAnimating = true
                    swipeCommitAnim.to = swipeContentWidth
                    swipeCommitAnim.restart()
                } else {
                    swipeAnimating = true
                    swipeCancelAnim.restart()
                }
            }

            NumberAnimation {
                id: swipeCancelAnim
                target: scrollViewportContainer
                property: "swipeOffset"
                to: 0
                duration: Theme.reducedMotion ? 0 : 200
                easing.type: Easing.OutCubic
                onFinished: {
                    if (scrollViewportContainer.peekEntry) {
                        scrollViewportContainer.peekEntry.isPeeking = false
                        scrollViewportContainer.peekEntry = null
                    }
                    scrollViewportContainer.swipeAnimating = false
                }
            }

            NumberAnimation {
                id: swipeCommitAnim
                target: scrollViewportContainer
                property: "swipeOffset"
                duration: Theme.reducedMotion ? 0 : 180
                easing.type: Easing.OutCubic
                onFinished: {
                    if (root.activeSeeAllShelf !== null) {
                        root.closeSeeAllShelf()
                    } else if (Router.canGoBack) {
                        Router.goBack(pageFlickable.contentY)
                    }
                    scrollViewportContainer.swipeOffset = 0
                    scrollViewportContainer.swipeAnimating = false
                    scrollViewportContainer.peekEntry = null
                }
            }

            Rectangle {
                visible: scrollViewportContainer.swipeOffset > 0.5
                x: scrollViewportContainer.swipeContentLeft + scrollViewportContainer.swipeOffset - 24
                y: 0
                width: 24
                height: parent.height
                z: 10
                gradient: Gradient {
                    orientation: Gradient.Horizontal
                    GradientStop { position: 0.0; color: "#00000000" }
                    GradientStop { position: 1.0; color: Qt.rgba(0, 0, 0, 0.28 * (1.0 - scrollViewportContainer.swipeProgress * 0.5)) }
                }
            }

            Component {
                id: pageStackEntryComp

                Item {
                    id: entryHost
                    property string routePath: ""
                    property bool isActive: false
                    property bool isPeeking: false
                    property real pendingRestoreScrollY: -1
                    readonly property bool isHomeRoute: pageModel.route_kind === "home"
                    readonly property bool isCatalogRoute: pageModel.route_kind === "new" || pageModel.route_kind === "radio" || pageModel.route_kind === "concerts" || pageModel.route_kind === "charts" || pageModel.route_kind === "replay"
                    readonly property bool isSearchRoute: pageModel.route_kind === "search"
                    readonly property bool isDetailRoute: pageModel.route_kind === "album" || pageModel.route_kind === "playlist" || pageModel.route_kind === "station" || pageModel.route_kind === "artist" || pageModel.route_kind === "music-video" || pageModel.route_kind === "curator" || pageModel.route_kind === "profile" || pageModel.route_kind === "lyrics-snippet" || pageModel.route_kind === "credits" || pageModel.route_kind === "concert" || pageModel.route_kind === "artist-concerts" || pageModel.route_kind === "shareplay"
                    readonly property bool isLibraryRoute: pageModel.route_kind === "library"
                    readonly property alias model: pageModel
                    readonly property alias flickable: pageFlickable
                    readonly property var searchPageItem: searchPageLoader.item
                    readonly property var libraryPageItem: libraryPageLoader.item
                    readonly property var detailPageItem: detailPageLoader.item
                    readonly property bool shown: isActive || isPeeking
                    onShownChanged: shown ? pageModel.unpark() : parkLibraryPage()

                    // Call later: a songs window is appended only after `loading_more` turns off.
                    function parkIfHidden() {
                        if (!shown) parkLibraryPage()
                    }

                    // Other pages lay out shelves of unknown height, so emptying them would lose the scroll position.
                    // The artists split view scrolls two lists of its own, which are not saved.
                    function parkLibraryPage() {
                        if (!isLibraryRoute || pageContent.isArtistsSplitRoute) return
                        if (pendingRestoreScrollY < 0) pendingRestoreScrollY = pageFlickable.contentY
                        pageModel.park()
                        deferredGcTimer.restart()
                    }
                    property string _pendingSearchQuery: ""
                    property string _pendingSearchScope: ""
                    property bool _pendingSearchFocus: false
                    readonly property var parsedShelves: root.safeJsonArray(pageModel.shelves_json)
                    property var parsedTracks: []
                    property var foundSongs: null
                    property var foundArtists: null
                    readonly property var parsedSuggestions: root.safeJsonArray(pageModel.suggestions_json)
                    readonly property string effectiveBgHex: (Theme.effectiveAmbientPageTint && pageModel.bg_color.length > 0) ? Theme.adaptedPageBg(pageModel.bg_color).toString() : ""
                    readonly property bool effectiveDarkAmbient: Theme.effectiveAmbientPageTint ? Theme.adaptedIsDark(pageModel.bg_color, pageModel.is_dark_ambient) : Theme.isDark
                    readonly property bool artistHeroFlush: root.activeSeeAllShelf === null && !pageModel.loading && pageModel.error_message.length === 0 && pageModel.route_kind === "artist"
                    readonly property bool portraitDetailFlush: root.isMobileLayout && root.activeSeeAllShelf === null && !pageModel.loading && pageModel.error_message.length === 0 && (pageModel.route_kind === "playlist" || pageModel.route_kind === "album" || pageModel.route_kind === "artist")

                    visible: isActive || isPeeking
                    enabled: isActive && !scrollViewportContainer.swipeActive && !scrollViewportContainer.swipeAnimating
                    z: isActive ? 2 : (isPeeking ? 0 : -1)
                    x: (isActive && scrollViewportContainer.swipeOffset > 0.5)
                        ? (scrollViewportContainer.swipeContentLeft + scrollViewportContainer.swipeOffset)
                        : (isPeeking ? -Math.round((1.0 - scrollViewportContainer.swipeProgress) * Math.min(84, scrollViewportContainer.swipeContentWidth * 0.12)) : 0)
                    y: 0
                    width: (isActive && scrollViewportContainer.swipeOffset > 0.5)
                        ? Math.max(0, scrollViewportContainer.width - scrollViewportContainer.swipeContentLeft)
                        : scrollViewportContainer.width
                    height: scrollViewportContainer.height
                    clip: (isActive && scrollViewportContainer.swipeOffset > 0.5) || isPeeking

                    function initForPath(path) {
                        routePath = path
                        pageModel.sort_library_songs(Theme.songsSortKey, Theme.songsSortAsc)
                        pageModel.load_route(path)
                        if (path.startsWith("/search?term=")) {
                            const raw = path.slice(13)
                            const ampIdx = raw.indexOf("&")
                            const termPart = ampIdx >= 0 ? raw.slice(0, ampIdx) : raw
                            let decoded = termPart.replace(/\+/g, " ")
                            try { decoded = decodeURIComponent(decoded) } catch (e) {}
                            const scope = path.indexOf("scope=library") !== -1 ? "library" : "apple_music"
                            _pendingSearchQuery = decoded
                            _pendingSearchScope = scope
                            _pendingSearchFocus = false
                            if (searchPageLoader.item) {
                                searchPageLoader.item.setQuery(decoded)
                                searchPageLoader.item.setScope(scope)
                            }
                        } else if (path === "/search") {
                            _pendingSearchQuery = ""
                            _pendingSearchScope = ""
                            _pendingSearchFocus = true
                            if (searchPageLoader.item) {
                                searchPageLoader.item.setQuery("")
                                Qt.callLater(() => { if (searchPageLoader.item) searchPageLoader.item.focusInput() })
                            }
                        }
                    }

                    function playEnterAnim() {
                        routeFadeAnim.stop()
                        routeTransitionAnim.restart()
                    }

                    function playFadeAnim() {
                        routeTransitionAnim.stop()
                        pageContent.routeSlideOffset = 0
                        routeFadeAnim.restart()
                    }

                    PageModel {
                        id: pageModel
                        onLoadingChanged: Qt.callLater(entryHost.parkIfHidden)
                        onLoading_moreChanged: Qt.callLater(entryHost.parkIfHidden)
                        onShelves_jsonChanged: Qt.callLater(entryHost.parkIfHidden)
                        onTracks_jsonChanged: {
                            entryHost.parsedTracks = root.safeJsonArray(pageModel.tracks_json)
                            Qt.callLater(entryHost.parkIfHidden)
                        }
                        onLibrary_songs_found: (query, songs) => entryHost.foundSongs = { query: query, songs: root.withItemRatings(root.safeJsonArray(songs)) }
                        onLibrary_artists_found: (query, ids) => entryHost.foundArtists = { query: query, ids: root.safeJsonArray(ids) }
                        onLibrary_songs_appended: (songs) => entryHost.parsedTracks = entryHost.parsedTracks.concat(root.safeJsonArray(songs))
                        onResolved_route: (route) => {
                            if (entryHost.isActive && route && route.length > 0) {
                                if (fullscreenPlayer && fullscreenPlayer.isOpen) fullscreenPlayer.close()
                                Router.navigate(route, pageFlickable.contentY)
                            }
                        }
                    }

                    Rectangle {
                        id: entryViewport
                        x: (entryHost.isActive && scrollViewportContainer.swipeOffset > 0.5) ? -scrollViewportContainer.swipeContentLeft : 0
                        y: 0
                        width: scrollViewportContainer.width
                        height: scrollViewportContainer.height
                        color: entryHost.effectiveBgHex.length > 0 ? entryHost.effectiveBgHex : Theme.pageBg

            Image {
                anchors.fill: parent
                visible: Theme.layoutWindowBgImage.length > 0
                source: Theme.layoutWindowBgImage
                fillMode: Image.PreserveAspectCrop
                opacity: Theme.layoutWindowBgOpacity
                asynchronous: true
                cache: true
            }

            Loader {
                id: artistViewportBackdropLoader
                anchors.fill: parent
                active: entryHost.artistHeroFlush
                visible: active
                sourceComponent: Component {
                    ArtistViewportBackdrop {
                        id: artistViewportBackdrop
                        anchors.fill: parent
                        artistHeroFlush: entryHost.artistHeroFlush
                        heroArtworkUrl: pageModel.hero_artwork_url
                        videoUrl: pageModel.video_url
                        videoUrlMobile: pageModel.video_url_mobile
                        artworkUrl: pageModel.artwork_url
                        effectiveBgHex: entryHost.effectiveBgHex
                        effectiveDarkAmbient: entryHost.effectiveDarkAmbient
                        heroH: root.artistHeroHeight
                        contentY: pageFlickable.contentY
                        fullscreenCoversMain: root.fullscreenCoversMain
                        sidebarWidth: root.contentLeftInset
                        dockedRightInset: root.contentRightInset
                        entryVisible: entryHost.isActive || entryHost.isPeeking
                    }
                }
            }

            Loader {
                id: concertBackdropLoader
                anchors.fill: parent
                active: pageModel.route_kind === "concert" && !pageModel.loading && pageModel.error_message.length === 0 && pageModel.artwork_url.length > 0 && root.activeSeeAllShelf === null
                visible: active
                sourceComponent: Component {
                    Item {
                        anchors.fill: parent
                        clip: true

                        Image {
                            id: concertBgSrc
                            anchors.fill: parent
                            visible: false
                            source: pageModel.artwork_url
                            sourceSize: Qt.size(256, 256)
                            fillMode: Image.PreserveAspectCrop
                            asynchronous: true
                        }

                        MultiEffect {
                            anchors.fill: parent
                            source: concertBgSrc
                            blurEnabled: true
                            blur: 1.0
                            blurMax: 64
                            saturation: 0.25
                            autoPaddingEnabled: false
                            opacity: concertBgSrc.status === Image.Ready ? (entryHost.effectiveDarkAmbient ? 0.72 : 0.58) : 0.0
                            Behavior on opacity {
                                enabled: !Theme.reducedMotion
                                NumberAnimation { duration: 320; easing.type: Easing.OutCubic }
                            }
                        }

                        Rectangle {
                            anchors.fill: parent
                            gradient: Gradient {
                                GradientStop { position: 0.0; color: entryHost.effectiveDarkAmbient ? "#45000000" : "#26ffffff" }
                                GradientStop { position: 0.55; color: entryHost.effectiveDarkAmbient ? "#66000000" : "#42ffffff" }
                                GradientStop { position: 1.0; color: entryHost.effectiveDarkAmbient ? "#b8000000" : "#68ffffff" }
                            }
                        }
                    }
                }
            }

            Flickable {
                id: pageFlickable
                readonly property real quantizedScrollY: Math.floor(contentY / 160) * 160
                anchors.fill: parent
                anchors.topMargin: root.contentTopInset
                anchors.bottomMargin: root.contentBottomInset
                contentWidth: width
                contentHeight: pageContent.isArtistsSplitRoute ? height : Math.max(pageContent.implicitHeight + (root.isMobileLayout ? (playerBridge.has_track ? 184 : 112) : (root.bottomPlayerBarDocked ? 32 : 112)), height)
                onContentHeightChanged: {
                    if (entryHost.pendingRestoreScrollY >= 0 && !pageModel.loading && contentHeight > height) {
                        const maxY = Math.max(0, contentHeight - height)
                        contentY = Math.min(entryHost.pendingRestoreScrollY, maxY)
                        entryHost.pendingRestoreScrollY = -1
                    }
                }
                interactive: !pageContent.isArtistsSplitRoute
                boundsBehavior: pageContent.isArtistsSplitRoute ? Flickable.StopAtBounds : Flickable.DragAndOvershootBounds
                clip: true


                ScrollBar.vertical: Basic.ScrollBar {
                    id: mainVScrollBar
                    policy: pageContent.isArtistsSplitRoute ? Basic.ScrollBar.AlwaysOff : Basic.ScrollBar.AsNeeded
                    topPadding: 6 + root.topChromeClearance
                    bottomPadding: root.bottomPlayerBarDocked ? 12 : 88
                    rightPadding: root.contentRightInset + 3
                    readonly property bool sbDark: entryHost.effectiveBgHex.length > 0 ? entryHost.effectiveDarkAmbient : Theme.isDark
                    hoverEnabled: true
                    padding: 2
                    background: Item {}
                    contentItem: Rectangle {
                        readonly property int baseW: 6
                        implicitWidth: (mainVScrollBar.hovered || mainVScrollBar.pressed) ? (baseW + 2) : baseW
                        implicitHeight: 40
                        radius: Math.round(width * 0.5)
                        color: mainVScrollBar.sbDark
                            ? (mainVScrollBar.pressed ? "#a6ffffff" : (mainVScrollBar.hovered ? "#7affffff" : "#52ffffff"))
                            : (mainVScrollBar.pressed ? "#8c000000" : (mainVScrollBar.hovered ? "#66000000" : "#40000000"))
                        opacity: (mainVScrollBar.active || mainVScrollBar.hovered || mainVScrollBar.pressed) ? 1.0 : 0.0
                        Behavior on opacity { NumberAnimation { duration: 180; easing.type: Easing.OutCubic } }
                        Behavior on implicitWidth { NumberAnimation { duration: 120 } }
                    }
                }

                ColumnLayout {
                    id: pageContent
                    readonly property bool isArtistsSplitRoute: !root.isMobileLayout && (entryHost.routePath === "/library/artist/all" || entryHost.routePath === "/library/artists" || entryHost.routePath === "/library/artists/")
                    onIsArtistsSplitRouteChanged: if (isArtistsSplitRoute) pageFlickable.contentY = 0
                    x: root.contentLeftInset
                    y: 0
                    width: Math.max(240, pageFlickable.width - root.contentLeftInset - root.contentRightInset)
                    spacing: isArtistsSplitRoute ? 0 : 20

                    property real routeSlideOffset: 0
                    transform: Translate { x: pageContent.routeSlideOffset }

                    ParallelAnimation {
                        id: routeTransitionAnim
                        NumberAnimation {
                            target: pageContent
                            property: "opacity"
                            from: Theme.reducedMotion ? 1.0 : 0.0
                            to: 1.0
                            duration: Theme.reducedMotion ? 0 : Theme.animFadeMs
                            easing.type: Easing.BezierSpline
                            easing.bezierCurve: Theme.bezierStandardDecelerate
                        }
                        NumberAnimation {
                            target: pageContent
                            property: "routeSlideOffset"
                            from: Theme.reducedMotion ? 0 : 28
                            to: 0
                            duration: Theme.reducedMotion ? 0 : Theme.animSlideMs
                            easing.type: Easing.BezierSpline
                            easing.bezierCurve: Theme.bezierEmphasizedDecelerate
                        }
                    }

                    NumberAnimation {
                        id: routeFadeAnim
                        target: pageContent
                        property: "opacity"
                        from: Theme.reducedMotion ? 1.0 : 0.0
                        to: 1.0
                        duration: Theme.reducedMotion ? 0 : Theme.animFadeMs
                        easing.type: Easing.BezierSpline
                        easing.bezierCurve: Theme.bezierStandardDecelerate
                    }



                    Item {
                        Layout.fillWidth: true
                        Layout.preferredHeight: (entryHost.artistHeroFlush || entryHost.portraitDetailFlush) ? 0 : ((pageModel.route_kind === "search" || entryHost.isLibraryRoute) ? root.topChromeClearance : 44)
                        Layout.leftMargin: Theme.bodyGutterFor(root.width)
                        Layout.rightMargin: Theme.bodyGutterFor(root.width)
                        Layout.topMargin: (entryHost.artistHeroFlush || entryHost.portraitDetailFlush || pageModel.route_kind === "search" || entryHost.isLibraryRoute) ? 0 : (root.isMobileLayout ? (Theme.mobileHeaderHeight + 2) : (16 + root.topChromeClearance))
                        visible: !entryHost.artistHeroFlush && !entryHost.portraitDetailFlush && Layout.preferredHeight > 0

                        RowLayout {
                            anchors.fill: parent
                            spacing: 0

                            RowLayout {
                                visible: false
                                Layout.rightMargin: 12
                                spacing: 6

                                Rectangle {
                                    width: 28
                                    height: 28
                                    radius: 14
                                    color: Router.canGoBack ? Theme.systemQuinary : "transparent"
                                    opacity: Router.canGoBack ? 1.0 : 0.35

                                    SvgIcon {
                                        anchors.centerIn: parent
                                        width: 12
                                        height: 12
                                        iconWidth: 11
                                        iconHeight: 7
                                        rotation: 90
                                        source: "qrc:/icons/ui/chevron-down.svg"
                                        iconColor: Theme.systemPrimary
                                    }

                                    MouseArea {
                                        anchors.fill: parent
                                        enabled: Router.canGoBack
                                        onClicked: Router.goBack(pageFlickable.contentY)
                                    }
                                }

                                Rectangle {
                                    width: 28
                                    height: 28
                                    radius: 14
                                    color: Router.canGoForward ? Theme.systemQuinary : "transparent"
                                    opacity: Router.canGoForward ? 1.0 : 0.35

                                    SvgIcon {
                                        anchors.centerIn: parent
                                        width: 12
                                        height: 12
                                        iconWidth: 11
                                        iconHeight: 7
                                        rotation: -90
                                        source: "qrc:/icons/ui/chevron-down.svg"
                                        iconColor: Theme.systemPrimary
                                    }

                                    MouseArea {
                                        anchors.fill: parent
                                        enabled: Router.canGoForward
                                        onClicked: Router.goForward(pageFlickable.contentY)
                                    }
                                }
                            }

                            Text {
                                Layout.fillWidth: true
                                visible: pageModel.route_kind !== "album" && pageModel.route_kind !== "playlist" && pageModel.route_kind !== "artist" && pageModel.route_kind !== "search" && pageModel.route_kind !== "music-video" && pageModel.route_kind !== "concert" && !entryHost.isLibraryRoute
                                text: pageModel.title.length > 0 ? pageModel.title : routeTitleFor(entryHost.routePath)
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.largeTitleSize
                                font.weight: Font.Bold
                                color: Theme.systemPrimary
                                elide: Text.ElideRight

                                DragHandler {
                                    target: null
                                    onActiveChanged: if (active) root.startSystemMove()
                                }
                            }
                        }
                    }

                    Spinner {
                        Layout.alignment: Qt.AlignHCenter
                        Layout.topMargin: 40
                        running: pageModel.loading && pageModel.route_kind !== "search"
                        visible: running
                    }

                    Rectangle {
                        visible: !pageModel.loading && pageModel.error_message.length > 0
                        Layout.fillWidth: true
                        Layout.leftMargin: Theme.bodyGutterFor(root.width)
                        Layout.rightMargin: Theme.bodyGutterFor(root.width)
                        Layout.preferredHeight: 140
                        radius: 10
                        color: Theme.shelfBg
                        border.width: 1
                        border.color: Theme.navigationBorderColor

                        ColumnLayout {
                            anchors.centerIn: parent
                            spacing: 8

                            Text {
                                Layout.alignment: Qt.AlignHCenter
                                text: Strings.t("FUSE.Error.GenericDataError")
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.title3Size
                                font.weight: Font.DemiBold
                                color: Theme.systemPrimary
                            }

                            Rectangle {
                                Layout.alignment: Qt.AlignHCenter
                                width: 96
                                height: 28
                                radius: 6
                                color: Theme.systemRed

                                Text {
                                    anchors.centerIn: parent
                                    text: Strings.t("ASE.Web.Music.Error.TryAgain")
                                    font.family: Typography.fontFamily
                                    font.pixelSize: Typography.calloutSize
                                    font.weight: Font.DemiBold
                                    color: "#ffffff"
                                }

                                MouseArea {
                                    anchors.fill: parent
                                    onClicked: pageModel.load_route(entryHost.routePath)
                                }
                            }
                        }
                    }

                    Rectangle {
                        visible: !pageModel.loading && pageModel.error_message.length === 0 && pageModel.refresh_error.length > 0
                        Layout.fillWidth: true
                        Layout.leftMargin: Theme.bodyGutterFor(root.width)
                        Layout.rightMargin: Theme.bodyGutterFor(root.width)
                        Layout.preferredHeight: 44
                        radius: 10
                        color: Theme.shelfBg
                        border.width: 1
                        border.color: Theme.navigationBorderColor

                        RowLayout {
                            anchors.fill: parent
                            anchors.leftMargin: 14
                            anchors.rightMargin: 8
                            spacing: 10

                            Text {
                                Layout.fillWidth: true
                                text: Strings.t("Amuseic.Home.RefreshFailed")
                                elide: Text.ElideRight
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.calloutSize
                                color: Theme.systemSecondary
                            }

                            Rectangle {
                                Layout.preferredWidth: 88
                                Layout.preferredHeight: 28
                                radius: 6
                                color: Theme.systemRed

                                Text {
                                    anchors.centerIn: parent
                                    text: Strings.t("ASE.Web.Music.Error.TryAgain")
                                    font.family: Typography.fontFamily
                                    font.pixelSize: Typography.calloutSize
                                    font.weight: Font.DemiBold
                                    color: "#ffffff"
                                }

                                MouseArea {
                                    anchors.fill: parent
                                    onClicked: pageModel.load_route(entryHost.routePath)
                                }
                            }
                        }
                    }

                    Loader {
                        id: homePageLoader
                        Layout.fillWidth: true
                        active: entryHost.isHomeRoute
                        visible: active && root.activeSeeAllShelf === null && !pageModel.loading && pageModel.error_message.length === 0
                        sourceComponent: Component {
                            HomePage {
                                id: homePage
                                pageActive: entryHost.isActive || entryHost.isPeeking
                                isAuthenticated: authBridge.is_authenticated
                                subtitle: pageModel.subtitle
                                editorialNotes: pageModel.editorial_notes
                                heroArtworkUrl: pageModel.hero_artwork_url
                                shelves: entryHost.isHomeRoute ? entryHost.parsedShelves : []
                                tracks: entryHost.isHomeRoute ? entryHost.parsedTracks : []
                                gutter: Theme.bodyGutterFor(root.width)
                                scrollY: pageFlickable.quantizedScrollY
                                viewportHeight: pageFlickable.height
                                onItemActivated: (path) => Router.navigate(path, pageFlickable.contentY)
                                onSignInRequested: authModal.open()
                                onPlayRequested: (payload) => root.playPayloadGuarded(payload, false)
                                onPlayTrackListRequested: (tracks, startIndex) => root.playTracksGuarded(tracks, startIndex, false, "", "")
                                onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy)
                                onSeeAllRequested: (shelfPayload) => root.openSeeAllShelf(shelfPayload)
                            }
                        }
                    }

                    Loader {
                        id: catalogPageLoader
                        Layout.fillWidth: true
                        active: entryHost.isCatalogRoute
                        visible: active && root.activeSeeAllShelf === null && !pageModel.loading && pageModel.error_message.length === 0
                        sourceComponent: Component {
                            CatalogPage {
                                id: catalogPage
                                pageActive: entryHost.isActive || entryHost.isPeeking
                                routeKind: pageModel.route_kind
                                replaySummaryJson: pageModel.replay_summary_json
                                shareUrl: pageModel.share_url
                                subtitle: pageModel.subtitle
                                appBridge: bridge
                                concertGeoHash: pageModel.concert_geo_hash
                                concertLocationName: pageModel.concert_location_name
                                concertDatePreset: pageModel.concert_date_preset
                                concertGenresJson: pageModel.concert_genres_json
                                concertGenreId: {
                                    const m = (entryHost.routePath || "").match(/[?&]genre=([^&]+)/)
                                    return m ? decodeURIComponent(m[1]) : ""
                                }
                                chartKind: {
                                    const clean = (entryHost.routePath || "").split("?")[0]
                                    const segs = clean.split("/").filter(s => s.length > 0)
                                    if (segs.length >= 2 && (segs[0] === "charts" || segs[0] === "top-charts")) return segs[1]
                                    return ""
                                }
                                chartGenreId: {
                                    const raw = entryHost.routePath || ""
                                    const clean = raw.split("?")[0]
                                    const segs = clean.split("/").filter(s => s.length > 0)
                                    if (segs.length >= 3 && (segs[0] === "charts" || segs[0] === "top-charts")) return segs[2]
                                    const m = raw.match(/[?&]genre=([^&]+)/)
                                    return m ? decodeURIComponent(m[1]) : ""
                                }
                                onConcertFilterChanged: (geoHash, locName, datePreset, genreId) => {
                                    const parts = []
                                    if (geoHash && geoHash.length > 0) parts.push("geo=" + encodeURIComponent(geoHash))
                                    if (locName && locName.length > 0) parts.push("loc=" + encodeURIComponent(locName))
                                    if (datePreset && datePreset.length > 0 && datePreset !== "all") parts.push("date=" + encodeURIComponent(datePreset))
                                    if (genreId && genreId.length > 0) parts.push("genre=" + encodeURIComponent(genreId))
                                    const target = parts.length > 0 ? ("/concerts?" + parts.join("&")) : "/concerts"
                                    Router.navigate(target, 0)
                                }
                                onChartFilterChanged: (kind, genreId) => {
                                    let target = "/charts"
                                    if (kind && kind.length > 0 && genreId && genreId.length > 0) {
                                        target = "/charts/" + encodeURIComponent(kind) + "/" + encodeURIComponent(genreId)
                                    } else if (kind && kind.length > 0) {
                                        target = "/charts/" + encodeURIComponent(kind)
                                    } else if (genreId && genreId.length > 0) {
                                        target = "/charts?genre=" + encodeURIComponent(genreId)
                                    }
                                    Router.navigate(target, 0)
                                }
                                shelves: entryHost.isCatalogRoute ? entryHost.parsedShelves : []
                                tracks: entryHost.isCatalogRoute ? entryHost.parsedTracks : []
                                gutter: Theme.bodyGutterFor(root.width)
                                scrollY: pageFlickable.quantizedScrollY
                                viewportHeight: pageFlickable.height
                                onItemActivated: (path) => Router.navigate(path, pageFlickable.contentY)
                                onPlayRequested: (payload) => root.playPayloadGuarded(payload, false)
                                onPlayTrackListRequested: (tracks, startIndex) => root.playTracksGuarded(tracks, startIndex, false, "", "")
                                onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy)
                                onSeeAllRequested: (shelfPayload) => root.openSeeAllShelf(shelfPayload)
                            }
                        }
                    }

                    Loader {
                        id: searchPageLoader
                        Layout.fillWidth: true
                        active: entryHost.isSearchRoute || entryHost.routePath.startsWith("/search")
                        visible: active && root.activeSeeAllShelf === null && pageModel.error_message.length === 0 && pageModel.route_kind === "search"
                        sourceComponent: Component {
                            SearchPage {
                                id: searchPage
                                isPortrait: root.isMobileLayout
                                pageActive: entryHost.isActive || entryHost.isPeeking
                                Component.onCompleted: {
                                    if (entryHost._pendingSearchQuery.length > 0) {
                                        setQuery(entryHost._pendingSearchQuery)
                                    }
                                    if (entryHost._pendingSearchScope.length > 0) {
                                        setScope(entryHost._pendingSearchScope)
                                    }
                                    if (entryHost._pendingSearchFocus) {
                                        entryHost._pendingSearchFocus = false
                                        Qt.callLater(() => focusInput())
                                    }
                                }
                                loading: pageModel.loading
                                isAuthenticated: authBridge.is_authenticated
                                appBridge: bridge
                                isActiveEntry: entryHost.isActive
                                hasActiveQuery: entryHost.routePath.startsWith("/search?term=")
                                shelves: entryHost.isSearchRoute ? entryHost.parsedShelves : []
                                tracks: entryHost.isSearchRoute ? entryHost.parsedTracks : []
                                suggestions: searchPageLoader.visible ? entryHost.parsedSuggestions : []
                                gutter: Theme.bodyGutterFor(root.width)
                                scrollY: pageFlickable.contentY
                                onItemActivated: (path) => Router.navigate(path, pageFlickable.contentY)
                                onSuggestionClicked: (term) => {
                                    suggestionTimer.stop()
                                    pageModel.clear_suggestions()
                                    const suffix = searchPage.searchScope === "library" ? "&scope=library" : ""
                                    Router.navigate("/search?term=" + encodeURIComponent(term) + suffix, pageFlickable.contentY)
                                }
                                onSearchEdited: (term) => {
                                    const clean = term.trim()
                                    if (clean.length === 0) {
                                        suggestionTimer.stop()
                                        pageModel.clear_suggestions()
                                        return
                                    }
                                    suggestionTimer.pendingTerm = clean
                                    suggestionTimer.restart()
                                }
                                onSearchSubmitted: (term) => {
                                    suggestionTimer.stop()
                                    pageModel.clear_suggestions()
                                    if (term.length > 0) {
                                        const suffix = searchPage.searchScope === "library" ? "&scope=library" : ""
                                        Router.navigate("/search?term=" + encodeURIComponent(term) + suffix, pageFlickable.contentY)
                                    }
                                }
                                onSearchCleared: {
                                    suggestionTimer.stop()
                                    pageModel.clear_suggestions()
                                    if (entryHost.routePath !== "/search") {
                                        Router.navigate("/search", 0)
                                    }
                                }
                                onScopeChanged: (scope, term) => {
                                    // Each search route has its own portrait input.
                                    if (portraitInputFocused) Qt.callLater(() => { if (root.searchPage) root.searchPage.focusInput() })
                                    Theme.searchScope = scope
                                    suggestionTimer.stop()
                                    pageModel.clear_suggestions()
                                    if (term.length > 0) {
                                        const suffix = scope === "library" ? "&scope=library" : ""
                                        Router.navigate("/search?term=" + encodeURIComponent(term) + suffix, pageFlickable.contentY)
                                    } else if (entryHost.routePath !== "/search") {
                                        Router.navigate("/search", 0)
                                    }
                                }
                                onSignInRequested: authModal.open()
                                onPlayRequested: (payload) => root.playPayloadGuarded(payload, false)
                                onPlayTrackListRequested: (tracks, startIndex) => root.playTracksGuarded(tracks, startIndex, false, "", "")
                                onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy)
                                onSeeAllRequested: (shelfPayload) => root.openSeeAllShelf(shelfPayload)
                            }
                        }
                    }

                    Loader {
                        id: detailPageLoader
                        Layout.fillWidth: true
                        active: entryHost.isDetailRoute
                        visible: active && root.activeSeeAllShelf === null && !pageModel.loading && pageModel.error_message.length === 0
                        sourceComponent: Component {
                            DetailPage {
                                isPortrait: root.isMobileLayout
                                externalHeroBackdrop: entryHost.artistHeroFlush
                                heroBackdropSource: artistViewportBackdropLoader.item ? artistViewportBackdropLoader.item.heroBackdropSource : null
                        heroHeight: root.artistHeroHeight
                        pageActive: entryHost.isActive || entryHost.isPeeking
                        routeKind: pageModel.route_kind
                        title: pageModel.title
                        subtitle: pageModel.subtitle
                        artistId: pageModel.artist_id
                        artistsJson: pageModel.artists_json
                        artworkUrl: pageModel.artwork_url
                        heroArtworkUrl: pageModel.hero_artwork_url
                        logoArtworkUrl: pageModel.logo_artwork_url
                        videoUrl: pageModel.video_url
                        videoUrlMobile: pageModel.video_url_mobile
                        bgColor: entryHost.effectiveBgHex
                        keyColor: pageModel.key_color
                        isDarkAmbient: entryHost.effectiveDarkAmbient
                        editorialNotes: pageModel.editorial_notes
                        genre: pageModel.genre
                        releaseDate: pageModel.release_date
                        audioTraitsJson: pageModel.audio_traits_json
                        copyright: pageModel.copyright
                        resourceId: pageModel.resource_id
                        resourceKind: pageModel.resource_kind
                        catalogId: pageModel.catalog_id
                        shareUrl: pageModel.share_url
                        classicalUrl: pageModel.classical_url
                        inLibrary: pageModel.in_library
                        isFavorited: pageModel.is_favorited
                        canEdit: pageModel.can_edit
                        isPublic: pageModel.is_public
                        hasCollaboration: pageModel.has_collaboration
                        isCollaborativeHost: pageModel.is_collaborative_host
                        collaboratorsJson: pageModel.collaborators_json
                        followState: pageModel.follow_state
                        isOwnProfile: pageModel.is_own_profile
                        isPrivateProfile: pageModel.is_private_profile
                        isVerifiedProfile: pageModel.is_verified_profile
                        pendingFollowersCount: pageModel.pending_followers_count
                        concertStartIso: pageModel.concert_start_iso
                        concertTimezone: pageModel.concert_timezone
                        concertVenueName: pageModel.concert_venue_name
                        concertVenueAddress: pageModel.concert_venue_address
                        concertTicketUrl: pageModel.concert_ticket_url
                        concertTicketProvider: pageModel.concert_ticket_provider
                        concertTicketsJson: pageModel.concert_tickets_json
                        shelves: entryHost.isDetailRoute ? entryHost.parsedShelves : []
                        tracks: entryHost.isDetailRoute ? entryHost.parsedTracks : []
                        activeTrackId: playerBridge.track_id
                        highlightedTrackId: root.highlightedTrackId
                        isPlaying: playerBridge.is_playing
                        isArtist: pageModel.route_kind === "artist"
                        gutter: Theme.bodyGutterFor(root.width)
                        scrollY: pageFlickable.quantizedScrollY
                        viewportHeight: pageFlickable.height
                        onItemActivated: (path) => Router.navigate(path, pageFlickable.contentY)
                        appBridge: bridge
                        onAddConcertToCalendarRequested: (title, venue, address, startIso, shareUrl) => {
                            bridge.add_concert_to_calendar(title, venue, address, startIso, shareUrl)
                        }
                        onArtistStationRequested: (aid) => {
                            if (aid && aid.length > 0) playerBridge.create_station(aid, "artists")
                        }
                        onReactionSelected: (pid, tid, emo) => {
                            if (authBridge.is_authenticated) authBridge.react_to_playlist_track(pid, tid, emo)
                        }
                        onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy)
                        onPlayRequested: (payload, shuffled) => {
                            if (payload && payload.id && payload.id === pageModel.resource_id && entryHost.parsedTracks.length > 0) {
                                root.playTracksGuarded(entryHost.parsedTracks, 0, shuffled, pageModel.resource_id, pageModel.title)
                            } else {
                                root.playPayloadGuarded(payload, shuffled)
                            }
                        }
                        onPlayTrackListRequested: (tracks, startIndex) => root.playTracksGuarded(tracks, startIndex, false, pageModel.resource_id, pageModel.title)
                        onToggleFavoriteRequested: (payload) => handleContextAction(payload && payload.is_favorited ? "unfavorite" : "favorite", payload, null)
                        onAddToLibraryRequested: (payload) => handleContextAction("add_library", payload, null)
                        onRemoveFromLibraryRequested: (payload) => handleContextAction("delete_library", payload, null)
                        onDownloadTracksRequested: (tracks) => {
                            if (!Theme.allowExplicitContent && Array.isArray(tracks) && tracks.some(t => t && t.is_explicit)) {
                                root.promptExplicitRestriction("download", () => playerBridge.download_tracks_json(JSON.stringify(tracks)))
                                return
                            }
                            playerBridge.download_tracks_json(JSON.stringify(tracks))
                        }
                        onRemoveTracksDownloadRequested: (ids) => playerBridge.remove_tracks_offline_json(JSON.stringify(ids))
                        onSeeAllRequested: (shelfPayload) => root.openSeeAllShelf(shelfPayload)
                        onArtistClicked: (aid, aname, catalogId) => root.navigateToArtist(aid, aname, "", "", "", catalogId)
                        onAlbumClicked: (albid, albname, tid, tkind, catalogId) => root.navigateToAlbum(albid, albname, tid, tkind, "", catalogId)
                        onFollowProfileRequested: (pid, follow) => {
                            if (!authBridge.is_authenticated) {
                                authModal.open()
                                return
                            }
                            pageModel.set_header_follow_state(follow ? (pageModel.is_private_profile ? "requested" : "following") : "notFollowing")
                            authBridge.follow_social_profile(pid, follow)
                        }
                        onCancelFollowRequestRequested: (pid) => {
                            if (!authBridge.is_authenticated) {
                                authModal.open()
                                return
                            }
                            pageModel.set_header_follow_state("notFollowing")
                            authBridge.cancel_follow_request(pid)
                        }
                        onBlockProfileRequested: (pid, block) => {
                            if (!authBridge.is_authenticated) {
                                authModal.open()
                                return
                            }
                            pageModel.set_header_follow_state(block ? "blocked" : "notFollowing")
                            authBridge.block_social_profile(pid, block)
                        }
                        onAcceptFollowRequestRequested: (pid) => {
                            if (authBridge.is_authenticated) authBridge.accept_follow_request(pid)
                        }
                        onRejectFollowRequestRequested: (pid) => {
                            if (authBridge.is_authenticated) authBridge.reject_follow_request(pid)
                        }
                        onRemoveFollowerRequested: (pid) => {
                            if (authBridge.is_authenticated) authBridge.remove_follower(pid)
                        }
                        onAddSuggestedTrackRequested: (pid, td) => {
                            if (!authBridge.is_authenticated) {
                                authModal.open()
                                return
                            }
                            const tid = (td && (td.catalog_id || td.id)) ? String(td.catalog_id || td.id) : ""
                            const tkind = (td && td.kind) ? String(td.kind) : "songs"
                            if (pid && tid) {
                                authBridge.add_to_playlist(pid, tid, tkind)
                                pageModel.refresh_playlist_suggestions(pid)
                            }
                        }
                        onReorderPlaylistTrackRequested: (pid, fromIdx, toIdx) => {
                            if (!authBridge.is_authenticated || !pid || fromIdx < 0 || toIdx < 0 || fromIdx === toIdx) return
                            if (pageModel.resource_id === pid) {
                                const list = safeJsonArray(pageModel.tracks_json).slice()
                                if (fromIdx < list.length && toIdx < list.length) {
                                    const moved = list.splice(fromIdx, 1)[0]
                                    list.splice(toIdx, 0, moved)
                                    pageModel.apply_playlist_tracks_json(JSON.stringify(list))
                                }
                            }
                            authBridge.reorder_playlist_tracks(pid, fromIdx, toIdx)
                        }
                        onRefreshSuggestionsRequested: (pid) => {
                            if (pid) pageModel.refresh_playlist_suggestions(pid)
                        }
                        onEditPlaylistRequested: () => {
                            if (!authBridge.is_authenticated) {
                                authModal.open()
                                return
                            }
                            root.openEditPlaylistModal({
                                id: pageModel.resource_id,
                                title: pageModel.title,
                                description: pageModel.editorial_notes,
                                is_public: pageModel.is_public,
                                artwork_url: pageModel.artwork_url,
                                bg_color: pageModel.bg_color,
                                key_color: pageModel.key_color
                            })
                        }
                        onManageCollaborationRequested: () => {
                            if (!authBridge.is_authenticated) {
                                authModal.open()
                                return
                            }
                            root.openCollaborationModal()
                        }
                        onEditProfileRequested: () => {
                            if (!authBridge.is_authenticated) {
                                authModal.open()
                                return
                            }
                            root.socialEditorOpen = true
                            authBridge.load_social_profile_editor()
                        }
                        onFindFriendsRequested: () => {
                            if (!authBridge.is_authenticated) {
                                authModal.open()
                                return
                            }
                            authBridge.clear_social_search()
                            root.findFriendsOpen = true
                        }
                        onAcceptAllFollowRequestsRequested: (ids) => {
                            if (!authBridge.is_authenticated) {
                                authModal.open()
                                return
                            }
                            authBridge.accept_all_follow_requests(JSON.stringify(ids || []))
                        }
                        onArtistBioRequested: (bioTitle, bioNotes, bioArt) => {
                            root.artistBioTitle = bioTitle
                            root.artistBioNotes = bioNotes
                            root.artistBioArtwork = bioArt
                            root.artistBioOpen = true
                        }
                            }
                        }
                    }

                    Loader {
                        id: libraryPageLoader
                        Layout.fillWidth: true
                        active: entryHost.isLibraryRoute
                        visible: active && root.activeSeeAllShelf === null && !pageModel.loading && pageModel.error_message.length === 0
                        sourceComponent: Component {
                            LibraryPage {
                                id: libraryPage
                                isPortrait: root.isMobileLayout
                                pinsList: root.parsedPins
                                onNewPlaylistRequested: root.newPlaylistModalOpen = true
                                isAuthenticated: authBridge.is_authenticated
                                currentPath: entryHost.routePath
                                title: pageModel.title.length > 0 ? pageModel.title : root.routeTitleFor(entryHost.routePath)
                                subtitle: pageModel.subtitle
                                shelves: entryHost.isLibraryRoute ? entryHost.parsedShelves : []
                                tracks: entryHost.isLibraryRoute ? entryHost.parsedTracks : []
                                gutter: Theme.bodyGutterFor(root.width)
                                scrollY: pageFlickable.quantizedScrollY
                                viewportHeight: pageFlickable.height
                                activeTrackId: playerBridge.track_id
                                highlightedTrackId: root.highlightedTrackId
                                isPlaying: playerBridge.is_playing
                                selectedArtistJson: pageModel.selected_artist_json
                                selectedArtistLoading: pageModel.selected_artist_loading
                                moreSongsAvailable: pageModel.library_more_available
                                moreSongsLoading: pageModel.loading_more
                                foundSongs: entryHost.foundSongs
                                libraryRevision: authBridge.library_revision + authBridge.song_tags_revision
                                onFindSongsRequested: (query) => pageModel.find_library_songs(query)
                                onSongQueryChanged: entryHost.foundSongs = null
                                foundArtists: entryHost.foundArtists
                                onFindArtistsRequested: (query) => pageModel.find_library_artists(query)
                                onArtistQueryChanged: entryHost.foundArtists = null
                                onSelectLibraryArtistRequested: (aid) => pageModel.load_library_artist_detail(aid)
                                onSortSongsRequested: (key, asc) => pageModel.sort_library_songs(key, asc)
                                onLoadMoreSongsRequested: pageModel.load_more_library_songs()
                                onItemActivated: (path) => Router.navigate(path, pageFlickable.contentY)
                                onSignInRequested: authModal.open()
                                onPlayRequested: (payload) => root.playPayloadGuarded(payload, false)
                                onPlayShuffledRequested: (payload) => root.playPayloadGuarded(payload, true)
                                onPlayTrackListRequested: (tracks, startIndex) => root.playTracksGuarded(tracks, startIndex, false, "", pageModel.title.length > 0 ? pageModel.title : root.routeTitleFor(entryHost.routePath))
                                canUploadSongs: playerBridge.apple_store_signed_in
                                uploadTotal: authBridge.song_upload_total
                                onUploadSongsRequested: root.pickSongsToUpload(uploadSongsDialog)
                                onUploadFolderRequested: root.pickSongsToUpload(uploadFolderDialog)
                                onShuffleSongsRequested: root.playLibrarySongsShuffled(pageModel.title.length > 0 ? pageModel.title : root.routeTitleFor(entryHost.routePath))
                                onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy)
                                onArtistClicked: (aid, aname, catalogId) => root.navigateToArtist(aid, aname, "", "", "", catalogId)
                                onAlbumClicked: (albid, albname, tid, tkind, catalogId) => root.navigateToAlbum(albid, albname, tid, tkind, "", catalogId)
                                onToggleFavoriteRequested: (payload) => handleContextAction(payload && payload.is_favorited ? "unfavorite" : "favorite", payload, null)
                            }
                        }
                    }

                    Loader {
                        id: seeAllLoader
                        Layout.fillWidth: true
                        Layout.leftMargin: Theme.bodyGutterFor(root.width)
                        Layout.rightMargin: Theme.bodyGutterFor(root.width)
                        active: entryHost.isActive && root.activeSeeAllShelf !== null
                        visible: active
                        sourceComponent: Component {
                            SeeAllShelfView {
                                id: seeAllCol
                                activeSeeAllShelf: root.activeSeeAllShelf
                                effectiveBgHex: entryHost.effectiveBgHex
                                effectiveDarkAmbient: entryHost.effectiveDarkAmbient
                                activeTrackId: playerBridge.track_id
                                isPlaying: playerBridge.is_playing
                                onCloseRequested: root.closeSeeAllShelf()
                                onItemActivated: (path) => {
                                    root.activeSeeAllShelf = null
                                    Router.navigate(path, root._savedSeeAllScrollY)
                                }
                                onPlayPayloadRequested: (payload) => root.playPayloadGuarded(payload, false)
                                onPlayTrackListRequested: (tracks, index) => root.playTracksGuarded(tracks, index, false, pageModel.resource_id, (root.activeSeeAllShelf && root.activeSeeAllShelf.title) ? root.activeSeeAllShelf.title : pageModel.title)
                                onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy)
                                onToggleFavoriteRequested: (payload) => handleContextAction(payload && payload.is_favorited ? "unfavorite" : "favorite", payload, null)
                                onArtistClicked: (aid, aname, catalogId) => root.navigateToArtist(aid, aname, "", "", "", catalogId)
                                onAlbumClicked: (albid, albname, tid, tkind, catalogId) => root.navigateToAlbum(albid, albname, tid, tkind, "", catalogId)
                            }
                        }
                    }
                }

            }

                    }

                    Rectangle {
                        visible: entryHost.isPeeking
                        anchors.fill: parent
                        color: "#000000"
                        opacity: 0.24 * (1.0 - scrollViewportContainer.swipeProgress)
                        z: 50
                    }
                }
            }

            Component.onCompleted: {
                const args = Qt.application.arguments
                if (args.indexOf("--fullscreen") !== -1) {
                    Qt.callLater(() => fullscreenPlayer.open("lyrics"))
                }
                if (args.length > 1 && args[1].startsWith("/")) {
                    Qt.callLater(() => Router.replaceInitial(args[1]))
                } else if (authBridge.is_authenticated && !root._initialHomeRedirected && Router.currentPath === "/new" && Router.backStack.length === 0) {
                    if (!Theme.settingsLoaded) {
                        Qt.callLater(root.applyStartupRoute)
                        return
                    }
                    root._initialHomeRedirected = true
                    Router.replaceInitial(Theme.startupRoute.length > 0 ? Theme.startupRoute : "/home")
                } else {
                    resetStack(Router.currentPath)
                }
            }

        RowLayout {
            visible: false
            x: root.sidebarWidth + Theme.bodyGutterFor(root.width)
            y: 14
            spacing: 6
            z: Theme.zWebChrome

            Rectangle {
                width: 28
                height: 28
                radius: 14
                color: Router.canGoBack ? "#33000000" : "transparent"
                opacity: Router.canGoBack ? 1.0 : 0.35

                SvgIcon {
                    anchors.centerIn: parent
                    width: 12
                    height: 12
                    iconWidth: 11
                    iconHeight: 7
                    rotation: 90
                    source: "qrc:/icons/ui/chevron-down.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    anchors.fill: parent
                    enabled: Router.canGoBack
                    onClicked: Router.goBack(pageFlickable.contentY)
                }
            }

            Rectangle {
                width: 28
                height: 28
                radius: 14
                color: Router.canGoForward ? "#33000000" : "transparent"
                opacity: Router.canGoForward ? 1.0 : 0.35

                SvgIcon {
                    anchors.centerIn: parent
                    width: 12
                    height: 12
                    iconWidth: 11
                    iconHeight: 7
                    rotation: -90
                    source: "qrc:/icons/ui/chevron-down.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    anchors.fill: parent
                    enabled: Router.canGoForward
                    onClicked: Router.goForward(pageFlickable.contentY)
                }
            }
        }
        }

        Item {
            visible: !root.isMobileLayout && !root.topPlayerBarDocked
            anchors.top: parent.top
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.rightMargin: root.topRightWindowInset
            height: root.hasTopRightWindowControls ? root.topWindowControlsHeight : 16
            z: Theme.zDefault + 1

            DragHandler {
                target: null
                onActiveChanged: if (active) root.startSystemMove()
            }

            TapHandler {
                enabled: root.hasTopRightWindowControls
                onDoubleTapped: {
                    if (root.visibility === Window.Maximized) root.showNormal()
                    else root.showMaximized()
                }
            }
        }

        Rectangle {
            id: topChromeScrollScrim
            readonly property bool activeChrome: root.hasTopRightWindowControls
                && !root.isMobileLayout
                && !root.topPlayerBarDocked
                && !root.fullscreenCoversMain
            readonly property real scrollY: root.pageFlickable ? root.pageFlickable.contentY : 0
            readonly property real scrollProgress: activeChrome ? Math.max(0, Math.min(1, (scrollY - 2) / 24.0)) : 0
            readonly property color tintBase: root.effectiveBgHex.length > 0 ? root.effectiveBgHex : Theme.pageBg

            visible: activeChrome && opacity > 0.005
            enabled: false
            opacity: scrollProgress
            anchors.top: parent.top
            anchors.left: parent.left
            anchors.leftMargin: (root.sidebarDock === "left" && !Theme.layoutSidebarFloating) || (root.dockedSidePanel && root.sidePanelDock === "left")
                ? root.contentLeftInset : 0
            anchors.right: parent.right
            anchors.rightMargin: (root.sidebarDock === "right" && !Theme.layoutSidebarFloating) || (root.dockedSidePanel && root.sidePanelDock !== "left")
                ? root.contentRightInset : 0
            height: Math.max(56, root.topWindowControlsHeight + 18)
            z: Theme.zDefault + 2

            gradient: Gradient {
                GradientStop { position: 0.0; color: Qt.rgba(topChromeScrollScrim.tintBase.r, topChromeScrollScrim.tintBase.g, topChromeScrollScrim.tintBase.b, 1.0) }
                GradientStop { position: 1.0; color: Qt.rgba(topChromeScrollScrim.tintBase.r, topChromeScrollScrim.tintBase.g, topChromeScrollScrim.tintBase.b, 0.0) }
            }
        }

        LinuxWindowControls {
            id: linuxWindowControls
            anchors.fill: parent
            z: Theme.zModal - 2
            isLinuxCsdChrome: root.isLinuxCsdChrome
            effectiveDarkAmbient: root.effectiveDarkAmbient
            windowVisibility: root.visibility
            onMinimizeRequested: root.showMinimized()
            onToggleMaximizeRequested: root.visibility === Window.Maximized ? root.showNormal() : root.showMaximized()
            onCloseRequested: root.close()
            onSystemResizeRequested: (edges) => root.startSystemResize(edges)
        }

        Rectangle {
            visible: root.isMobileLayout && root.mobileDrawerOpen
            anchors.top: mobileHeader.bottom
            anchors.bottom: parent.bottom
            anchors.left: parent.left
            anchors.right: parent.right
            color: Theme.modalScrimColor
            z: Theme.zContextualMenus

            MouseArea {
                anchors.fill: parent
                onClicked: root.mobileDrawerOpen = false
            }

            Loader {
                width: Math.min(280, parent.width * 0.82)
                anchors.top: parent.top
                anchors.bottom: parent.bottom
                anchors.left: parent.left
                active: (root.isMobileLayout && root.mobileDrawerOpen) || item !== null
                sourceComponent: NavigationSidebar {
                    mobileDrawerMode: true
                    isAuthenticated: authBridge.is_authenticated
                    userDisplayName: authBridge.user_display_name
                    userAvatarUrl: authBridge.user_avatar_url
                    storefront: authBridge.storefront
                    pinsList: root.parsedPins
                    playlistsList: root.parsedPlaylists
                    activeDownloads: root.parsedOfflineStats.active_downloads || []
                    librarySyncActive: authBridge.library_sync_active
                    librarySyncStage: authBridge.library_sync_stage
                    librarySyncProgress: authBridge.library_sync_progress
                    librarySyncCompletedSteps: authBridge.library_sync_completed_steps
                    librarySyncTotalSteps: authBridge.library_sync_total_steps
                    librarySyncError: authBridge.library_sync_error
                    songUploadCurrent: authBridge.song_upload_current
                    songUploadTotal: authBridge.song_upload_total
                    songUploadErrors: root.parsedSongUploadErrors
                    currentScrollY: pageFlickable.contentY
                    onItemActivated: root.mobileDrawerOpen = false
                    onSearchEdited: (term) => {
                        suggestionTimer.pendingTerm = term
                        suggestionTimer.restart()
                    }
                    onSignInRequested: {
                        root.mobileDrawerOpen = false
                        authModal.open()
                    }
                    onSignOutRequested: {
                        root.mobileDrawerOpen = false
                        authBridge.sign_out()
                    }
                    onSyncLibraryRequested: {
                        root.mobileDrawerOpen = false
                        authBridge.sync_library_now()
                    }
                    onDismissUploadErrorsRequested: authBridge.song_upload_errors = ""
                    onSettingsRequested: {
                        root.mobileDrawerOpen = false
                        settingsModal.open("")
                    }
                    onNewFolderRequested: {
                        root.mobileDrawerOpen = false
                        if (!authBridge.is_authenticated) authModal.open()
                        else root.newFolderModalOpen = true
                    }
                    onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy)
                    onTracksDroppedOnPlaylist: (playlistId, playlistTitle, tracks) => root.handleTracksDroppedOnPlaylist(playlistId, playlistTitle, tracks)
                    onDragHoverPlaylistChanged: (playlistTitle) => root.dragHoverPlaylistTitle = playlistTitle
                }
            }
        }

        SearchBarOverlay {
            id: searchBarOverlay
            visible: !root.isMobileLayout
                     && !root.fullscreenCoversMain
                     && root.activeSeeAllShelf === null
                     && root.pageModel.error_message.length === 0
                     && root.pageModel.route_kind === "search"
                     && root.searchPage !== null
                     && scrollViewportContainer.swipeOffset <= 0.5
            anchors.top: root.isMobileLayout ? mobileHeader.bottom : parent.top
            anchors.topMargin: (root.isMobileLayout && (Router.canGoBack || Router.canGoForward) ? 62 : 14) + root.contentTopInset + root.topChromeClearance
            anchors.left: parent.left
            anchors.leftMargin: root.contentLeftInset
            anchors.right: parent.right
            anchors.rightMargin: root.contentRightInset
            z: Theme.zPlayerBar
            gutter: Theme.bodyGutterFor(root.width)
            backdropSource: scrollViewportContainer
            searchPage: root.searchPage
            isAuthenticated: authBridge.is_authenticated
            loading: root.pageModel.loading
            suggestions: root.searchPage ? root.searchPage.suggestions : []
            scrollY: root.pageFlickable ? root.pageFlickable.contentY : 0
            onSignInRequested: authModal.open()
        }

        SongUploadDropArea {
            anchors.fill: scrollViewportContainer
            z: Theme.zPlayerBar
            enabled: scrollViewportContainer.visible
                     && root.songUploadPageOpen
                     && !editSongInfoModal.isOpen
                     && authBridge.song_upload_total === 0
            onSongsDropped: (urls) => root.uploadSongs(urls)
        }

        LibraryBarOverlay {
            id: libraryBarOverlay
            visible: !root.isMobileLayout
                     && !root.fullscreenCoversMain
                     && root.activeSeeAllShelf === null
                     && !root.pageModel.loading
                     && root.pageModel.error_message.length === 0
                     && root.pageModel.route_kind === "library"
                     && root.libraryPage !== null
                     && !root.libraryPage.isArtistsSplitView
                     && root.libraryPage.hasFilterControls
                     && scrollViewportContainer.swipeOffset <= 0.5
            anchors.top: root.isMobileLayout ? mobileHeader.bottom : parent.top
            anchors.topMargin: (root.isMobileLayout && (Router.canGoBack || Router.canGoForward) ? 62 : 16) + root.contentTopInset + root.topChromeClearance
            anchors.left: parent.left
            anchors.leftMargin: root.contentLeftInset
            anchors.right: parent.right
            anchors.rightMargin: root.contentRightInset
            z: libraryBarOverlay.sortMenuOpen ? Theme.zContextualMenus : Theme.zPlayerBar
            gutter: Theme.bodyGutterFor(root.width)
            backdropSource: scrollViewportContainer
            libraryPage: root.libraryPage
            scrollY: root.pageFlickable ? root.pageFlickable.contentY : 0
        }

        PlaylistBarOverlay {
            id: playlistBarOverlay
            visible: !root.isMobileLayout
                     && !root.fullscreenCoversMain
                     && root.activeSeeAllShelf === null
                     && !root.pageModel.loading
                     && root.pageModel.error_message.length === 0
                     && (root.pageModel.route_kind === "playlist" || root.pageModel.route_kind === "album")
                     && root.detailPage !== null
                     && scrollViewportContainer.swipeOffset <= 0.5
            anchors.top: root.isMobileLayout ? mobileHeader.bottom : parent.top
            anchors.topMargin: (root.isMobileLayout && (Router.canGoBack || Router.canGoForward) ? 62 : 16) + root.contentTopInset + root.topChromeClearance
            anchors.left: parent.left
            anchors.leftMargin: root.contentLeftInset
            anchors.right: parent.right
            anchors.rightMargin: root.contentRightInset
            z: playlistBarOverlay.sortMenuOpen ? Theme.zContextualMenus : Theme.zPlayerBar
            gutter: Theme.bodyGutterFor(root.width)
            backdropSource: scrollViewportContainer
            detailPage: root.detailPage
            scrollY: root.pageFlickable ? root.pageFlickable.contentY : 0
            darkAmbient: root.effectiveBgHex.length > 0 ? root.effectiveDarkAmbient : Theme.isDark
            onCollaborateRequested: {
                if (!authBridge.is_authenticated) { authModal.open(); return }
                root.openCollaborationModal()
            }
            onEditRequested: {
                if (!authBridge.is_authenticated) { authModal.open(); return }
                root.openEditPlaylistModal({
                    id: pageModel.resource_id,
                    title: pageModel.title,
                    description: pageModel.editorial_notes,
                    is_public: pageModel.is_public,
                    artwork_url: pageModel.artwork_url,
                    bg_color: pageModel.bg_color,
                    key_color: pageModel.key_color
                })
            }
            onShareRequested: {
                if (!root.detailPage) return
                root.handleContextAction("copy_link", root.detailPage.headerPayload(), null)
            }
            onMoreRequested: (gx, gy) => {
                if (root.detailPage) contextMenu.build().openAt(root.detailPage.headerPayload(), gx, gy)
            }
        }

        PlayerBar {
            id: playerBar
            visible: !root.isMobileLayout && (!root.fullscreenCoversMain || playerBar.sleepTimerMenuOpen) && !root.useCustomPlayerBarSlot
            fullscreen: root.fullscreenCoversMain
            dockMode: root.playerBarDock
            hasLeftTrafficLights: root.showMacTrafficLights
            rightWindowInset: root.topRightWindowInset
            allowDoubleClickMaximize: root.hasTopRightWindowControls
            playerBridge: playerBridge
            lyricsAvailable: lyricsBridge.has_lyrics
            darkAmbient: root.effectiveBgHex.length > 0 && root.effectiveDarkAmbient
            backdropSource: scrollViewportContainer
            x: root.playerBarDocked ? 0 : root.contentLeftInset
            y: root.topPlayerBarDocked
                ? 0
                : (parent.height - height - (root.bottomPlayerBarDocked ? 0 : (root.isMobileLayout ? 8 : Theme.layoutPlayerBarMargin)))
            width: Math.max(0, parent.width - (root.playerBarDocked ? 0 : (root.contentLeftInset + root.contentRightInset)))
            height: Theme.chromePlayerHeight
            z: root.fullscreenCoversMain && playerBar.sleepTimerMenuOpen
                ? Theme.zContextualMenus + 1
                : (root.playerBarDocked ? Theme.zWebChrome + 2 : Theme.zPlayerBar)
            onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy, true)
            onExpandRequested: if (playerBridge.has_track) fullscreenPlayer.open(playerBridge.queue_open ? "queue" : Theme.fullscreenRightPaneMode)
            onArtistClicked: (aid, aname) => root.navigateToArtist(aid, aname)
            onAlbumClicked: (albid, albname) => root.navigateToAlbum(albid, albname, playerBridge.track_id, playerBridge.track_kind)
            onFavoriteRequested: {
                if (!authBridge.is_authenticated) {
                    authModal.open()
                } else if (playerBridge.track_id) {
                    const nextFav = !playerBridge.track_is_favorited
                    root.setItemRating(playerBridge.track_id, nextFav ? 1 : 0)
                    authBridge.toggle_favorite(playerBridge.track_kind || "songs", playerBridge.track_id, nextFav)
                    if (nextFav && Theme.libraryAddFavoriteSongs) {
                        root.maybeAddToLibrary(playerBridge.track_kind || "songs", playerBridge.track_id)
                    }
                }
            }
        }

        MobileMiniPlayer {
            id: mobileMiniPlayer
            visible: root.isMobileLayout && playerBridge.has_track && !root.fullscreenCoversMain
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.leftMargin: 16
            anchors.rightMargin: 16
            anchors.bottom: mobileTabBar.top
            anchors.bottomMargin: 10
            z: Theme.zPlayerBar
            playerBridge: playerBridge
            backdropSource: scrollViewportContainer
            hasAmbientBg: root.effectiveBgHex.length > 0
            isDarkAmbient: root.effectiveDarkAmbient
            onExpandRequested: if (playerBridge.has_track) fullscreenPlayer.open("clean")
        }

        MobileTabBar {
            id: mobileTabBar
            visible: root.isMobileLayout && !root.fullscreenCoversMain
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.leftMargin: 16
            anchors.rightMargin: 16
            anchors.bottom: parent.bottom
            anchors.bottomMargin: 14
            z: Theme.zPlayerBar
            currentPath: Router.currentPath
            backdropSource: scrollViewportContainer
            hasAmbientBg: root.effectiveBgHex.length > 0
            isDarkAmbient: root.effectiveDarkAmbient
            onNavigateRequested: (path) => Router.navigate(path, pageFlickable ? pageFlickable.contentY : 0)
        }

        Loader {
            id: customDynamicPaletteLoader
            width: 0
            height: 0
            readonly property string slotUrl: (Theme.slotsEnabled && Theme.activeThemeSlots && Theme.activeThemeSlots.DynamicPalette) ? String(Theme.activeThemeSlots.DynamicPalette) : ""
            active: slotUrl.length > 0
            source: active ? slotUrl : ""
            onActiveChanged: {
                if (!active) Theme.clearDynamicPalette()
            }
            onLoaded: {
                if (!item) return
                if (item.hasOwnProperty("artworkUrl")) item.artworkUrl = Qt.binding(() => playerBridge.track_artwork_url || "")
                if (item.hasOwnProperty("serverBgColor")) item.serverBgColor = Qt.binding(() => playerBridge.track_bg_color || "")
                if (item.hasOwnProperty("isDark")) item.isDark = Qt.binding(() => Theme.isDark)
                if (item.hasOwnProperty("themeConfig")) item.themeConfig = Qt.binding(() => Theme.themeConfigFor(Theme.activeThemeId))
                if (item.hasOwnProperty("baseThemeRevision")) item.baseThemeRevision = Qt.binding(() => Theme.baseThemeRevision)
                if (item.paletteReady) item.paletteReady.connect((tokens, styles) => Theme.setDynamicPalette(tokens, styles))
                if (item.paletteCleared) item.paletteCleared.connect(() => Theme.clearDynamicPalette())
            }
            onStatusChanged: {
                if (status === Loader.Error) Theme.customSlotError = "DynamicPalette.qml failed to load"
            }
        }

        Loader {
            id: customPlayerBarLoader
            active: Theme.slotsEnabled && Boolean(Theme.activeThemeSlots && Theme.activeThemeSlots.PlayerBar)
            source: active ? Theme.activeThemeSlots.PlayerBar : ""
            Connections {
                target: Theme
                function onActiveThemeRevisionChanged() {
                    if (customPlayerBarLoader.active && Theme.activeThemeSlots && Theme.activeThemeSlots.PlayerBar) {
                        customPlayerBarLoader.source = ""
                        customPlayerBarLoader.source = Qt.binding(() => customPlayerBarLoader.active ? Theme.activeThemeSlots.PlayerBar : "")
                    }
                }
            }
            visible: !root.isMobileLayout && status === Loader.Ready && !root.fullscreenCoversMain
            x: root.playerBarDocked ? 0 : root.contentLeftInset
            y: root.topPlayerBarDocked
                ? 0
                : (parent.height - height - (root.bottomPlayerBarDocked ? 0 : (root.isMobileLayout ? 8 : Theme.layoutPlayerBarMargin)))
            width: Math.max(0, parent.width - (root.playerBarDocked ? 0 : (root.contentLeftInset + root.contentRightInset)))
            height: Theme.chromePlayerHeight
            z: root.playerBarDocked ? Theme.zWebChrome + 2 : Theme.zPlayerBar
            onLoaded: {
                if (!item) return
                if (item.hasOwnProperty("playerBridge")) item.playerBridge = playerBridge
                if (item.hasOwnProperty("backdropSource")) item.backdropSource = scrollViewportContainer
                if (item.hasOwnProperty("darkAmbient")) item.darkAmbient = Qt.binding(() => root.effectiveBgHex.length > 0 && root.effectiveDarkAmbient)
                if (item.hasOwnProperty("dockMode")) item.dockMode = Qt.binding(() => root.playerBarDock)
                if (item.hasOwnProperty("hasLeftTrafficLights")) item.hasLeftTrafficLights = Qt.binding(() => root.showMacTrafficLights)
                if (item.hasOwnProperty("rightWindowInset")) item.rightWindowInset = Qt.binding(() => root.topRightWindowInset)
                if (item.hasOwnProperty("allowDoubleClickMaximize")) item.allowDoubleClickMaximize = Qt.binding(() => root.hasTopRightWindowControls)
            }
            onStatusChanged: {
                if (status === Loader.Error) Theme.customSlotError = "PlayerBar.qml failed to load"
            }
        }

        UpNextDrawer {
            id: upNextDrawer
            readonly property bool isOpen: !root.isMobileLayout && playerBridge.queue_open
            opacity: isOpen ? 1.0 : 0.0
            visible: !root.isMobileLayout && opacity > 0.01 && !root.fullscreenCoversMain && !root.useCustomUpNextSlot
            enabled: isOpen
            transform: Translate {
                x: (root.dockedSidePanel && root.sidePanelDock === "left") ? (upNextDrawer.isOpen ? 0 : -40) : (upNextDrawer.isOpen ? 0 : 40)
                Behavior on x {
                    enabled: !Theme.reducedMotion
                    NumberAnimation {
                        duration: Theme.animSideSheetMs
                        easing.type: Easing.BezierSpline
                        easing.bezierCurve: Theme.bezierEmphasized
                    }
                }
            }
            Behavior on opacity {
                NumberAnimation {
                    duration: Theme.reducedMotion ? 0 : Theme.animFadeMs
                    easing.type: Easing.BezierSpline
                    easing.bezierCurve: Theme.bezierStandardDecelerate
                }
            }
            docked: root.dockedSidePanel
            topWindowInset: (root.dockedSidePanel && root.sidePanelDock !== "left") ? root.topChromeClearance : 0
            playerBridge: playerBridge
            backdropSource: scrollViewportContainer
            ambientBgColor: root.effectiveBgHex
            ambientIsDark: root.effectiveDarkAmbient
            width: root.dockedSidePanel ? root.rightPanelWidth : Math.min(340, parent.width - 24)
            x: (root.dockedSidePanel && root.sidePanelDock === "left")
                ? 0
                : (parent.width - width - (root.dockedSidePanel ? 0 : (root.isMobileLayout ? 12 : 24)))
            y: root.dockedSidePanel ? root.contentTopInset : (root.isMobileLayout ? 60 : (20 + root.contentTopInset + root.topChromeClearance))
            height: Math.max(0, (root.dockedSidePanel
                ? (parent.height - root.contentBottomInset)
                : (root.topPlayerBarDocked ? (parent.height - 12) : (playerBar.y - 12))) - y)
            z: root.dockedSidePanel ? Theme.zWebChrome : Theme.zWebChrome + 1
            onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy)
        }

        Loader {
            id: customUpNextLoader
            active: Theme.slotsEnabled && Boolean(Theme.activeThemeSlots && Theme.activeThemeSlots.UpNextDrawer)
            source: active ? Theme.activeThemeSlots.UpNextDrawer : ""
            Connections {
                target: Theme
                function onActiveThemeRevisionChanged() {
                    if (customUpNextLoader.active && Theme.activeThemeSlots && Theme.activeThemeSlots.UpNextDrawer) {
                        customUpNextLoader.source = ""
                        customUpNextLoader.source = Qt.binding(() => customUpNextLoader.active ? Theme.activeThemeSlots.UpNextDrawer : "")
                    }
                }
            }
            visible: !root.isMobileLayout && status === Loader.Ready && playerBridge.queue_open && !root.fullscreenCoversMain
            width: root.dockedSidePanel ? root.rightPanelWidth : Math.min(340, parent.width - 24)
            x: (root.dockedSidePanel && root.sidePanelDock === "left")
                ? 0
                : (parent.width - width - (root.dockedSidePanel ? 0 : (root.isMobileLayout ? 12 : 24)))
            y: root.contentTopInset
            height: Math.max(0, parent.height - root.contentTopInset - root.contentBottomInset)
            z: root.dockedSidePanel ? Theme.zWebChrome : Theme.zWebChrome + 1
            onLoaded: {
                if (item && item.hasOwnProperty("playerBridge")) item.playerBridge = playerBridge
            }
            onStatusChanged: {
                if (status === Loader.Error) Theme.customSlotError = "UpNextDrawer.qml failed to load"
            }
        }

        NavigationSidebar {
            id: sidebar
            visible: !root.isMobileLayout && !root.fullscreenCoversMain && root.sidebarDock !== "hidden" && !root.useCustomSidebarSlot
            dockSide: root.sidebarDock
            floatingCard: Theme.layoutSidebarFloating
            cardRadius: Theme.layoutSidebarRadius
            width: Math.max(0, root.sidebarWidth - (Theme.layoutSidebarFloating ? 16 : 0))
            x: root.sidebarDock === "right"
                ? (parent.width - width - (Theme.layoutSidebarFloating ? 10 : 0))
                : (Theme.layoutSidebarFloating ? 10 : 0)
            readonly property int _floatingRightTopClearance: (root.sidebarDock === "right" && Theme.layoutSidebarFloating) ? root.topChromeClearance : 0
            y: root.contentTopInset + _floatingRightTopClearance + (Theme.layoutSidebarFloating ? 10 : 0)
            height: Math.max(0, parent.height - root.contentTopInset - _floatingRightTopClearance - root.contentBottomInset - (Theme.layoutSidebarFloating ? 20 : 0))
            z: Theme.zWebChrome
            currentScrollY: pageFlickable.contentY
            isAuthenticated: authBridge.is_authenticated
            userDisplayName: authBridge.user_display_name
            userAvatarUrl: authBridge.user_avatar_url
            storefront: authBridge.storefront
            pinsList: root.parsedPins
            playlistsList: root.parsedPlaylists
            activeDownloads: root.parsedOfflineStats.active_downloads || []
            librarySyncActive: authBridge.library_sync_active
            librarySyncStage: authBridge.library_sync_stage
            librarySyncProgress: authBridge.library_sync_progress
            librarySyncCompletedSteps: authBridge.library_sync_completed_steps
            librarySyncTotalSteps: authBridge.library_sync_total_steps
            librarySyncError: authBridge.library_sync_error
            songUploadCurrent: authBridge.song_upload_current
            songUploadTotal: authBridge.song_upload_total
            songUploadErrors: root.parsedSongUploadErrors
            ambientBgColor: root.effectiveBgHex
            ambientIsDark: root.effectiveDarkAmbient
            canGoBack: Router.canGoBack
            canGoForward: Router.canGoForward
            hasLeftTrafficLights: root.showMacTrafficLights && !root.topPlayerBarDocked
            topWindowInset: (root.sidebarDock === "right" && !Theme.layoutSidebarFloating) ? root.topChromeClearance : 0
            allowDoubleClickMaximize: root.hasTopRightWindowControls
            backdropSource: scrollViewportContainer
            onGoBackRequested: Router.goBack(pageFlickable.contentY)
            onGoForwardRequested: Router.goForward(pageFlickable.contentY)
            onSearchEdited: (term) => {
                suggestionTimer.pendingTerm = term
                suggestionTimer.restart()
            }
            onSignInRequested: authModal.open()
            onSignOutRequested: authBridge.sign_out()
            onOpenMyProfileRequested: Router.navigate("/profile/me", pageFlickable.contentY)
            onSyncLibraryRequested: authBridge.sync_library_now()
            onDismissUploadErrorsRequested: authBridge.song_upload_errors = ""
            onSettingsRequested: settingsModal.open("")
            onNewFolderRequested: {
                if (!authBridge.is_authenticated) authModal.open()
                else root.newFolderModalOpen = true
            }
            onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy)
            onTracksDroppedOnPlaylist: (playlistId, playlistTitle, tracks) => root.handleTracksDroppedOnPlaylist(playlistId, playlistTitle, tracks)
            onDragHoverPlaylistChanged: (playlistTitle) => root.dragHoverPlaylistTitle = playlistTitle
        }

        Loader {
            id: customSidebarLoader
            active: Theme.slotsEnabled && Boolean(Theme.activeThemeSlots && Theme.activeThemeSlots.NavigationSidebar)
            source: active ? Theme.activeThemeSlots.NavigationSidebar : ""
            Connections {
                target: Theme
                function onActiveThemeRevisionChanged() {
                    if (customSidebarLoader.active && Theme.activeThemeSlots && Theme.activeThemeSlots.NavigationSidebar) {
                        customSidebarLoader.source = ""
                        customSidebarLoader.source = Qt.binding(() => customSidebarLoader.active ? Theme.activeThemeSlots.NavigationSidebar : "")
                    }
                }
            }
            visible: status === Loader.Ready && !root.isMobileLayout && !root.fullscreenCoversMain && root.sidebarDock !== "hidden"
            width: root.sidebarWidth
            x: root.sidebarDock === "right" ? (parent.width - width) : 0
            y: root.contentTopInset
            height: Math.max(0, parent.height - root.contentTopInset - root.contentBottomInset)
            z: Theme.zWebChrome
            onLoaded: {
                if (!item) return
                if (item.hasOwnProperty("isAuthenticated")) item.isAuthenticated = Qt.binding(() => authBridge.is_authenticated)
                if (item.hasOwnProperty("playlistsList")) item.playlistsList = Qt.binding(() => root.parsedPlaylists)
                if (item.hasOwnProperty("pinsList")) item.pinsList = Qt.binding(() => root.parsedPins)
            }
            onStatusChanged: {
                if (status === Loader.Error) Theme.customSlotError = "NavigationSidebar.qml failed to load"
            }
        }

        LyricsDrawer {
            id: lyricsDrawer
            readonly property bool isOpen: !root.isMobileLayout && playerBridge.lyrics_open
            opacity: isOpen ? 1.0 : 0.0
            visible: !root.isMobileLayout && opacity > 0.01 && !root.fullscreenCoversMain && !root.useCustomLyricsSlot
            enabled: isOpen
            transform: Translate {
                x: (root.dockedSidePanel && root.sidePanelDock === "left") ? (lyricsDrawer.isOpen ? 0 : -40) : (lyricsDrawer.isOpen ? 0 : 40)
                Behavior on x {
                    enabled: !Theme.reducedMotion
                    NumberAnimation {
                        duration: Theme.animSideSheetMs
                        easing.type: Easing.BezierSpline
                        easing.bezierCurve: Theme.bezierEmphasized
                    }
                }
            }
            Behavior on opacity {
                NumberAnimation {
                    duration: Theme.reducedMotion ? 0 : Theme.animFadeMs
                    easing.type: Easing.BezierSpline
                    easing.bezierCurve: Theme.bezierStandardDecelerate
                }
            }
            docked: root.dockedSidePanel
            topWindowInset: (root.dockedSidePanel && root.sidePanelDock !== "left") ? root.topChromeClearance : 0
            playerBridge: playerBridge
            lyricsBridge: lyricsBridge
            backdropSource: scrollViewportContainer
            ambientBgColor: root.effectiveBgHex
            ambientIsDark: root.effectiveDarkAmbient
            width: root.dockedSidePanel ? root.rightPanelWidth : Math.min(390, parent.width - 24)
            x: (root.dockedSidePanel && root.sidePanelDock === "left")
                ? 0
                : (parent.width - width - (root.dockedSidePanel ? 0 : (root.isMobileLayout ? 12 : 24)))
            y: root.dockedSidePanel ? root.contentTopInset : (root.isMobileLayout ? 60 : (20 + root.contentTopInset + root.topChromeClearance))
            height: Math.max(0, (root.dockedSidePanel
                ? (parent.height - root.contentBottomInset)
                : (root.topPlayerBarDocked ? (parent.height - 12) : (playerBar.y - 12))) - y)
            z: root.dockedSidePanel ? Theme.zWebChrome : Theme.zWebChrome + 1
            onCloseRequested: root.closeLyricsDrawer()
        }

        Loader {
            id: customLyricsLoader
            active: Theme.slotsEnabled && Boolean(Theme.activeThemeSlots && Theme.activeThemeSlots.LyricsDrawer)
            source: active ? Theme.activeThemeSlots.LyricsDrawer : ""
            Connections {
                target: Theme
                function onActiveThemeRevisionChanged() {
                    if (customLyricsLoader.active && Theme.activeThemeSlots && Theme.activeThemeSlots.LyricsDrawer) {
                        customLyricsLoader.source = ""
                        customLyricsLoader.source = Qt.binding(() => customLyricsLoader.active ? Theme.activeThemeSlots.LyricsDrawer : "")
                    }
                }
            }
            visible: !root.isMobileLayout && status === Loader.Ready && playerBridge.lyrics_open && !root.fullscreenCoversMain
            width: root.dockedSidePanel ? root.rightPanelWidth : Math.min(390, parent.width - 24)
            x: (root.dockedSidePanel && root.sidePanelDock === "left")
                ? 0
                : (parent.width - width - (root.dockedSidePanel ? 0 : (root.isMobileLayout ? 12 : 24)))
            y: root.contentTopInset
            height: Math.max(0, parent.height - root.contentTopInset - root.contentBottomInset)
            z: root.dockedSidePanel ? Theme.zWebChrome : Theme.zWebChrome + 1
            onLoaded: {
                if (!item) return
                if (item.hasOwnProperty("playerBridge")) item.playerBridge = playerBridge
                if (item.hasOwnProperty("lyricsBridge")) item.lyricsBridge = lyricsBridge
            }
            onStatusChanged: {
                if (status === Loader.Error) Theme.customSlotError = "LyricsDrawer.qml failed to load"
            }
        }

        Rectangle {
            visible: Theme.customSlotError.length > 0 && !root.fullscreenCoversMain
            anchors.top: parent.top
            anchors.topMargin: root.contentTopInset + root.topChromeClearance + 12
            anchors.horizontalCenter: parent.horizontalCenter
            z: Theme.zModal - 1
            radius: 8
            color: Theme.isDark ? "#ee3a1d1f" : "#f5fde8e8"
            border.width: 1
            border.color: Theme.destructiveColor
            width: Math.min(parent.width - 32, slotErrRow.implicitWidth + 24)
            height: 34

            RowLayout {
                id: slotErrRow
                anchors.centerIn: parent
                spacing: 10

                Text {
                    text: Theme.customSlotError
                    font.family: Typography.fontFamily
                    font.pixelSize: 12
                    color: Theme.isDark ? "#ffd6d6" : "#8c1d18"
                }

                Item {
                    Layout.preferredWidth: 16
                    Layout.preferredHeight: 16
                    SvgIcon {
                        anchors.centerIn: parent
                        width: 10
                        height: 10
                        iconWidth: 10
                        iconHeight: 10
                        source: "qrc:/icons/ui/close.svg"
                        iconColor: Theme.destructiveColor
                    }
                    MouseArea {
                        anchors.fill: parent
                        cursorShape: Qt.PointingHandCursor
                        onClicked: Theme.customSlotError = ""
                    }
                }
            }
        }

        Component {
            id: miniPlayerWindowComponent
            MiniPlayerWindow {
                id: miniPlayerInstance
                visible: false
                isAuthenticated: authBridge.is_authenticated
                userPlaylists: root.parsedPlaylists
                pinsList: root.parsedPins
                downloadedIds: root.parsedOfflineStats.downloaded_ids || []
                downloadingIds: root.parsedOfflineStats.downloading_ids || []
                itemRatings: root.itemRatings
                libraryState: root.libraryState
                onRatingLookupRequested: (kind, id) => authBridge.load_item_rating(kind, id)
                onVisibleChanged: {
                    root.syncMacMenuState()
                    if (!visible && root.miniPlayerWindow === miniPlayerInstance) {
                        Qt.callLater(root.closeMiniPlayer)
                    }
                }
                onContextActionTriggered: (actionId, item, extra) => handleContextAction(actionId, item, extra)
                onRestoreMainRequested: {
                    if (root.visibility === Window.Minimized) {
                        if (Theme.windowMaximized) root.showMaximized()
                        else root.showNormal()
                    } else if (!root.visible) {
                        if (Theme.windowMaximized) root.showMaximized()
                        else root.show()
                    }
                    root.raise()
                    root.requestActivate()
                }
            }
        }

        Shortcut {
            sequence: "Ctrl+Shift+M"
            onActivated: root.toggleMiniPlayer()
        }

        // Fetches the large cover ahead of the first fullscreen open, so it doesn't pop in late.
        Loader {
            active: !fullscreenPlayer.item && playerBridge.track_artwork_url.length > 0
            visible: false
            sourceComponent: ArtworkImage {
                width: 420
                height: 420
                lazyLoad: false
                sourceUrl: MediaFormat.highResArt(playerBridge.track_artwork_url)
            }
        }

        LazyOverlay {
            id: fullscreenPlayer
            sourceComponent: FullscreenPlayer {
                hasLeftTrafficLights: root.showMacTrafficLights
                topWindowInset: root.topWindowControlsHeight
                allowDoubleClickMaximize: root.hasTopRightWindowControls
                backdropCaptureActive: root.fullscreenCoversMain && (contextMenu.shown || castPickerModal.shown || handoffIntroModal.shown || settingsModal.shown || authModal.shown || localeModal.shown || socialEditorModal.shown || findFriendsModal.shown || artistBioModal.shown || maxPinsModal.shown || explicitContentModal.shown || updateAvailableModal.shown || newPlaylistModal.shown || editPlaylistModal.shown || editSongInfoModal.shown || collaborationModal.shown || newFolderModal.shown || playerBar.sleepTimerMenuOpen)
                playerBridge: root.playerBridgeRef
                lyricsBridge: root.lyricsBridgeRef
                onRightPaneModeChanged: {
                    if (root._windowStateReady && !root._isOverlayLaunch) Theme.fullscreenRightPaneMode = rightPaneMode
                }
                onMiniPlayerRequested: root.openMiniPlayer()
                onOpenAudioSettingsRequested: settingsModal.open("audio")
                onCastRequested: castPickerModal.open()
                onFavoriteRequested: {
                    if (!authBridge.is_authenticated) {
                        authModal.open()
                    } else if (playerBridge.track_id) {
                        const nextFav = !playerBridge.track_is_favorited
                        root.setItemRating(playerBridge.track_id, nextFav ? 1 : 0)
                        authBridge.toggle_favorite(playerBridge.track_kind || "songs", playerBridge.track_id, nextFav)
                        if (nextFav && Theme.libraryAddFavoriteSongs) {
                            root.maybeAddToLibrary(playerBridge.track_kind || "songs", playerBridge.track_id)
                        }
                    }
                }
                onContextMenuRequested: (payload, gx, gy) => contextMenu.build().openAt(payload, gx, gy, true)
                onArtistClicked: (aid, aname) => root.navigateToArtist(aid, aname)
                onAlbumClicked: (albid, albname) => root.navigateToAlbum(albid, albname, playerBridge.track_id, playerBridge.track_kind)
            }
        }

        Component {
            id: castTvViewComponent
            CastTvView {}
        }

        Component {
            id: castLocalWindowComponent
            CastLocalWindow {}
        }

        Component {
            id: videoPlayerComponent
            VideoPlayer {}
        }

        Binding {
            target: Theme
            property: "fullScreenModalOpen"
            value: fullscreenPlayer.isOpen || authModal.isOpen || localeModal.isOpen || settingsModal.isOpen || root.artistBioOpen || root.socialEditorOpen || root.findFriendsOpen || editPlaylistModal.isOpen || editSongInfoModal.isOpen || collaborationModal.isOpen
        }

        LazyOverlay {
            id: contextMenu
            sourceComponent: ContextMenu {
                canEditSongInfo: playerBridge.apple_store_signed_in
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                isAuthenticated: authBridge.is_authenticated
                userPlaylists: root.parsedPlaylists
                pinsList: root.parsedPins
                downloadedIds: root.parsedOfflineStats.downloaded_ids || []
                downloadingIds: root.parsedOfflineStats.downloading_ids || []
                itemRatings: root.itemRatings
                libraryState: root.libraryState
                onRatingLookupRequested: (kind, id) => authBridge.load_item_rating(kind, id)
                onActionTriggered: (actionId, item, extra) => handleContextAction(actionId, item, extra)
            }
        }

        Loader {
            id: uploadSongsDialog
            active: false
            sourceComponent: FileDialog {
                title: Strings.t("Amuseic.SongUpload.Button")
                fileMode: FileDialog.OpenFiles
                nameFilters: ["Audio files (*.mp3 *.m4a *.flac *.wav *.aiff *.aif *.ogg *.opus *.wma *.aac *.alac *.caf)", "All files (*)"]
                onAccepted: {
                    root.uploadSongs(selectedFiles)
                    uploadSongsDialog.active = false
                }
                onRejected: uploadSongsDialog.active = false
            }
            onLoaded: item.open()
        }

        Loader {
            id: uploadFolderDialog
            active: false
            sourceComponent: FolderDialog {
                title: Strings.t("Amuseic.SongUpload.Folder")
                onAccepted: {
                    root.uploadSongs([selectedFolder])
                    uploadFolderDialog.active = false
                }
                onRejected: uploadFolderDialog.active = false
            }
            onLoaded: item.open()
        }

        Loader {
            id: exportLibraryDialog
            active: false
            sourceComponent: FileDialog {
                fileMode: FileDialog.SaveFile
                defaultSuffix: "xml"
                nameFilters: ["XML (*.xml)"]
                currentFolder: StandardPaths.writableLocation(StandardPaths.DocumentsLocation)
                selectedFile: StandardPaths.writableLocation(StandardPaths.DocumentsLocation) + "/Library " + Qt.formatDate(new Date(), "yyyy-MM-dd") + ".xml"
                onAccepted: {
                    authBridge.export_library(String(selectedFile))
                    exportLibraryDialog.active = false
                }
                onRejected: exportLibraryDialog.active = false
            }
            onLoaded: item.open()
        }

        Rectangle {
            id: libraryToast
            property string message: ""
            function show(text) {
                message = text
                libraryToastTimer.restart()
            }
            anchors.bottom: parent.bottom
            anchors.bottomMargin: root.isMobileLayout ? (playerBridge.has_track ? 142 : 84) : (16 + (playerBar.visible && !root.topPlayerBarDocked ? parent.height - playerBar.y : 0))
            anchors.horizontalCenter: root.isMobileLayout ? parent.horizontalCenter : playerBar.horizontalCenter
            width: libraryToastLabel.width + 32
            height: 36
            radius: height / 2
            z: Theme.zContextualMenus
            color: Theme.increasedContrast
                ? Theme.glassMaterialBackground
                : (Theme.isDark ? "#c428282a" : "#d8f8f8fa")
            border.width: 1
            border.color: Theme.glassMaterialInnerStroke
            opacity: libraryToastTimer.running ? 1.0 : 0.0
            visible: opacity > 0
            Behavior on opacity { NumberAnimation { duration: 180 } }

            Text {
                id: libraryToastLabel
                anchors.centerIn: parent
                width: Math.min(implicitWidth, (root.isMobileLayout ? root.width : playerBar.width) - 64)
                elide: Text.ElideLeft
                textFormat: Text.PlainText
                text: libraryToast.message
                font.family: Typography.fontFamily
                font.pixelSize: Typography.subheadSize
                font.weight: Font.Medium
                color: Theme.systemPrimary
            }

            Timer {
                id: libraryToastTimer
                interval: 2200
            }
        }

        Rectangle {
            id: playlistDropBanner
            property string statusMessage: ""
            function showStatus(text, durationMs) {
                statusMessage = text
                playlistDropBannerTimer.interval = durationMs || 2600
                playlistDropBannerTimer.restart()
            }
            readonly property string displayText: root.dragHoverPlaylistTitle.length > 0
                ? ("Adding to " + root.dragHoverPlaylistTitle)
                : (playlistDropBannerTimer.running ? statusMessage : "")
            anchors.top: parent.top
            anchors.topMargin: root.contentTopInset + root.topChromeClearance + 14
            anchors.horizontalCenter: parent.horizontalCenter
            width: Math.min(parent.width - 48, playlistDropBannerRow.implicitWidth + 28)
            height: 36
            radius: height / 2
            z: Theme.zContextualMenus + 2
            color: Theme.increasedContrast
                ? Theme.glassMaterialBackground
                : (Theme.isDark ? "#d926262a" : "#e8f8f8fa")
            border.width: 1
            border.color: root.dragHoverPlaylistTitle.length > 0 ? Theme.accentColor : Theme.glassMaterialInnerStroke
            opacity: displayText.length > 0 ? 1.0 : 0.0
            visible: opacity > 0.01
            Behavior on opacity { NumberAnimation { duration: 150 } }

            RowLayout {
                id: playlistDropBannerRow
                anchors.centerIn: parent
                width: Math.min(implicitWidth, parent.width - 28)
                spacing: 8

                Rectangle {
                    Layout.preferredWidth: 8
                    Layout.preferredHeight: 8
                    radius: 4
                    color: Theme.accentColor
                }

                Text {
                    Layout.fillWidth: true
                    text: playlistDropBanner.displayText
                    elide: Text.ElideRight
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.subheadSize
                    font.weight: Font.Medium
                    color: Theme.systemPrimary
                }
            }

            Timer {
                id: playlistDropBannerTimer
                interval: 2600
                onTriggered: {
                    playlistDropBanner.statusMessage = ""
                    root._pendingPlaylistAddTitle = ""
                }
            }
        }

        LazyOverlay {
            id: authModal
            sourceComponent: AuthOAuthModal {
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                busy: authBridge.auth_busy
                needs2fa: authBridge.apple_store_needs_2fa
                errorText: authBridge.auth_error
                currentStorefront: authBridge.storefront
                wvdLoaded: playerBridge.drm_cdm_loaded
                wvdInfo: playerBridge.drm_device_info
                onAppleAccountSignInRequested: (email, pass, otp) => authBridge.sign_in_apple_account(email, pass, otp)
                onAppleAccount2faSubmitted: (code) => authBridge.submit_apple_account_2fa(code)
                onAppleAccount2faCancelled: authBridge.cancel_apple_account_2fa()
                onOauthRequested: authBridge.launch_oauth_sign_in()
                onManualImportRequested: (tok, sf) => authBridge.import_user_token(tok, sf)
                onImportWvdRequested: (p) => playerBridge.import_wvd_path(p)
                onClearWvdRequested: playerBridge.clear_wvd()
            }
        }

        Timer {
            id: appRestartTimer
            interval: 150
            repeat: false
            onTriggered: bridge.restart_app()
        }

        LazyOverlay {
            id: settingsModal
            sourceComponent: SettingsModal {
                appBridge: bridge
                scaleRestartRequired: root._baseUiScale > 0 && Math.abs(Theme.uiScale - root._baseUiScale) > 0.001
                onRestartRequested: {
                    Theme.saveSettings()
                    appRestartTimer.start()
                }
                onRevertScaleRequested: Theme.uiScale = root._baseUiScale
                onNotificationSettingsChanged: (artistsAndShows, friends) => authBridge.update_notification_settings(artistsAndShows, friends)
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                currentStorefront: authBridge.storefront
                currentLanguage: authBridge.language
                isAuthenticated: authBridge.is_authenticated
                userDisplayName: authBridge.user_display_name
                drmLoaded: playerBridge.drm_cdm_loaded
                audioQuality: playerBridge.audio_quality
                castFfmpegAvailable: playerBridge.cast_ffmpeg_available
                singAvailable: playerBridge.sing_available
                singDownloading: playerBridge.sing_downloading
                singDownloadProgress: playerBridge.sing_download_progress
                singStatus: playerBridge.sing_status
                singBackend: playerBridge.sing_backend
                singModel: playerBridge.sing_model
                discordRpcStatus: playerBridge.discord_rpc_status
                lastfmStatus: playerBridge.lastfm_status
                listenbrainzStatus: playerBridge.listenbrainz_status
                wrapperStatus: playerBridge.wrapper_status
                appleStoreSignedIn: playerBridge.apple_store_signed_in
                appleStoreStatus: playerBridge.apple_store_status
                appleStoreNeeds2fa: playerBridge.apple_store_needs_2fa
                appleStoreDeviceInfo: playerBridge.apple_store_device_info
                appleStoreHasDevice: playerBridge.apple_store_has_device
                appleStoreDeviceLimit: playerBridge.apple_store_device_limit
                lastfmPendingToken: playerBridge.lastfm_pending_token
                currentTrackTitle: playerBridge.track_title
                currentTrackArtist: playerBridge.track_artist
                currentTrackAlbum: playerBridge.track_album
                currentTrackArtwork: playerBridge.track_artwork_url
                onIntegrationsChanged: playerBridge.update_integrations_config(Theme.integrationsConfigJson())
                onAppleStoreSignInRequested: (email, pass) => playerBridge.sign_in_apple_store(email, pass)
                onAppleStoreSubmit2faRequested: (code) => playerBridge.submit_apple_store_2fa(code)
                onAppleStoreSignOutRequested: playerBridge.sign_out_apple_store()
                onAppleStoreDeauthorizeRequested: playerBridge.deauthorize_apple_store_device()
                onAppleStoreManageDevicesRequested: playerBridge.open_apple_manage_devices()
                onStartLastfmAuthRequested: (k, s) => playerBridge.start_lastfm_auth(k, s)
                onCompleteLastfmAuthRequested: (k, s, tok) => playerBridge.complete_lastfm_auth(k, s, tok)
                onDisconnectLastfmRequested: {
                    Theme.lastfmSessionKey = ""
                    Theme.lastfmUsername = ""
                    playerBridge.disconnect_lastfm()
                    playerBridge.update_integrations_config(Theme.integrationsConfigJson())
                }
                onValidateListenbrainzTokenRequested: (tok) => playerBridge.validate_listenbrainz_token(tok)
                onDisconnectListenbrainzRequested: {
                    Theme.listenbrainzToken = ""
                    Theme.listenbrainzUsername = ""
                    playerBridge.disconnect_listenbrainz()
                    playerBridge.update_integrations_config(Theme.integrationsConfigJson())
                }
                onOpenLocaleRequested: localeModal.open()
                onOpenAccountRequested: authModal.open()
                offlineStats: root.parsedOfflineStats
                offlineStatusMessage: playerBridge.offline_status_message
                onIsOpenChanged: if (isOpen) {
                    playerBridge.refresh_offline_stats()
                    playerBridge.refresh_apple_store_status()
                }
                onClearLyricsCacheRequested: lyricsBridge.clear_lyrics_cache()
                onClearCacheRequested: bridge.clear_cache()
                onSongCacheSettingsChanged: function(en, mb) {
                    Theme.songCacheEnabled = en
                    Theme.songCacheMaxMb = mb
                    playerBridge.set_song_cache_settings(en, mb)
                }
                onClearSongCacheRequested: playerBridge.clear_song_cache()
                onClearAllOfflineDownloadsRequested: playerBridge.clear_all_offline_downloads()
                onVerifyOfflineLeaseRequested: playerBridge.verify_offline_lease()
                onAudioQualitySelected: function(q) {
                    Theme.audioQuality = q
                    playerBridge.select_audio_quality(q)
                }
                onEnableSingRequested: {
                    Theme.singFeatureEnabled = true
                    playerBridge.enable_sing_on_the_fly()
                }
                onDisableSingRequested: function(del) {
                    Theme.singFeatureEnabled = false
                    playerBridge.disable_sing_on_the_fly(del)
                }
                onSingBackendSelected: function(b) {
                    Theme.singBackend = b
                    playerBridge.select_sing_backend(b)
                }
                onSingModelSelected: function(m) {
                    Theme.singModel = m
                    playerBridge.select_sing_model(m)
                }
            }
        }

        LazyOverlay {
            id: castPickerModal
            sourceComponent: CastPickerModal {
                playerBridge: root.playerBridgeRef
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                localCastActive: root.localCastActive
                onToggleLocalCastRequested: root.localCastActive = !root.localCastActive
                onCopyTextRequested: (text) => clipboardHelper.copyText(text)
            }
        }

        LazyOverlay {
            id: handoffIntroModal
            sourceComponent: HandoffIntroModal {
                playerBridge: root.playerBridgeRef
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                onCopyTextRequested: (text) => clipboardHelper.copyText(text)
            }
        }

        Timer {
            interval: 2000
            running: Theme.settingsLoaded && !Theme.handoffIntroSeen && authBridge.is_authenticated
                && !authModal.isOpen && !settingsModal.isOpen && !localeModal.isOpen && !castPickerModal.isOpen
            onTriggered: {
                Theme.handoffIntroSeen = true
                handoffIntroModal.open()
            }
        }

        Timer {
            id: startupUpdateCheckTimer
            property bool _didRun: false
            property bool _pendingStartupPrompt: false
            interval: 4000
            repeat: false
            running: Theme.settingsLoaded && Theme.autoCheckUpdates && !root._isOverlayLaunch && !_didRun
            onTriggered: {
                _didRun = true
                _pendingStartupPrompt = true
                bridge.check_for_updates(Theme.updateChannel)
            }
        }

        Connections {
            target: bridge
            function onUpdate_checkingChanged() {
                if (bridge.update_checking || !startupUpdateCheckTimer._pendingStartupPrompt) return
                startupUpdateCheckTimer._pendingStartupPrompt = false
                if (bridge.update_available
                        && bridge.update_can_self_update
                        && bridge.update_download_url.length > 0
                        && !settingsModal.isOpen
                        && !authModal.isOpen
                        && !handoffIntroModal.isOpen) {
                    root.updateDialogOpen = true
                }
            }
        }

        LazyOverlay {
            id: localeModal
            sourceComponent: LocaleSwitcherModal {
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                currentStorefront: authBridge.storefront
                currentLanguage: authBridge.language
                onLocaleSelected: (sf, lang) => {
                    Theme.authStorefront = sf
                    authBridge.set_locale(sf, lang)
                    if (lang && lang.length > 0 && Theme.appLanguage !== lang) {
                        Theme.appLanguage = lang
                    } else if (scrollViewportContainer.activeEntry) {
                        scrollViewportContainer.resetStack(Router.currentPath)
                    } else {
                        pageModel.load_route(Router.currentPath)
                    }
                }
            }
        }

        LazyOverlay {
            id: socialEditorModal
            openWhen: root.socialEditorOpen
            sourceComponent: SocialProfileEditorModal {
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                authBridge: root.authBridgeRef
                editName: root.socialEditName
                editHandle: root.socialEditHandle
                editPrivate: root.socialEditPrivate
                editHideListening: root.socialEditHideListening
                editPlaylists: root.socialEditPlaylists
                avatarUrl: root.socialEditAvatarUrl
                suggestedHandles: root.socialEditSuggestedHandles
                appleStoreSignedIn: playerBridge.apple_store_signed_in
                prepareCropOutputPath: function() { return authBridge.prepare_cropped_artwork_path() }
                onClosed: root.socialEditorOpen = false
                onNameEdited: (value) => root.socialEditName = value
                onHandleEdited: (value) => root.socialEditHandle = value
                onPrivateChanged: (value) => root.socialEditPrivate = value
                onHideListeningChanged: (value) => root.socialEditHideListening = value
                onPlaylistToggled: (index) => {
                    const copy = root.socialEditPlaylists.slice()
                    copy[index] = Object.assign({}, copy[index], { is_public: !copy[index].is_public })
                    root.socialEditPlaylists = copy
                }
            }
        }

        LazyOverlay {
            id: findFriendsModal
            openWhen: root.findFriendsOpen
            sourceComponent: FindFriendsModal {
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                authBridge: root.authBridgeRef
                onClosed: root.findFriendsOpen = false
                onProfileActivated: (routePath) => Router.navigate(routePath, pageFlickable.contentY)
            }
        }

        LazyOverlay {
            id: artistBioModal
            openWhen: root.artistBioOpen
            sourceComponent: ArtistBioModal {
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                bioTitle: root.artistBioTitle
                bioNotes: root.artistBioNotes
                bioArtwork: root.artistBioArtwork
                onClosed: root.artistBioOpen = false
            }
        }

        LazyOverlay {
            id: maxPinsModal
            openWhen: authBridge.max_pins_reached
            sourceComponent: MaxPinsModal {
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                onClosed: authBridge.clear_max_pins_warning()
            }
        }

        LazyOverlay {
            id: explicitContentModal
            openWhen: root.explicitDialogOpen
            sourceComponent: ExplicitContentModal {
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                mode: root.explicitDialogMode
                onDismissed: {
                    root.explicitDialogOpen = false
                    root._pendingExplicitAction = null
                }
                onAllowed: {
                    Theme.allowExplicitContent = true
                    playerBridge.set_allow_explicit_content(true)
                    const fn = root._pendingExplicitAction
                    root._pendingExplicitAction = null
                    root.explicitDialogOpen = false
                    if (typeof fn === "function") fn()
                }
            }
        }

        LazyOverlay {
            id: updateAvailableModal
            openWhen: root.updateDialogOpen
            sourceComponent: UpdateAvailableModal {
                backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
                appBridge: bridge
                onDismissed: root.updateDialogOpen = false
            }
        }

        Item {
            visible: Theme.themeDebugEnabled && Theme.themeDebugShowBounds
            anchors.fill: parent
            z: Theme.zModal + 5

            Repeater {
                model: [
                    { name: "FullscreenPlayer", target: fullscreenPlayer.item, accent: "#f472b6" },
                    { name: "PlayerBar", target: playerBar, accent: "#38bdf8" },
                    { name: "MobileMiniPlayer", target: mobileMiniPlayer, accent: "#fb7185" },
                    { name: "MobileTabBar", target: mobileTabBar, accent: "#60a5fa" },
                    { name: "TopMobileHeader", target: mobileHeader, accent: "#c084fc" },
                    { name: "NavigationSidebar", target: sidebar, accent: "#a78bfa" },
                    { name: "UpNextDrawer", target: upNextDrawer, accent: "#34d399" },
                    { name: "LyricsDrawer", target: lyricsDrawer, accent: "#fbbf24" }
                ]

                Rectangle {
                    required property var modelData
                    readonly property var t: modelData.target
                    visible: Boolean(t && t.visible && t.opacity > 0.01 && t.width > 0 && t.height > 0)
                    x: t ? t.x : 0
                    y: t ? t.y : 0
                    width: t ? t.width : 0
                    height: t ? t.height : 0
                    color: "transparent"
                    border.width: 2
                    border.color: modelData.accent

                    Rectangle {
                        anchors.top: parent.top
                        anchors.left: parent.left
                        width: boundLbl.implicitWidth + 10
                        height: 18
                        color: modelData.accent

                        Text {
                            id: boundLbl
                            anchors.centerIn: parent
                            text: modelData.name + " (" + Math.round(parent.parent.width) + "×" + Math.round(parent.parent.height) + ")"
                            font.family: Typography.fontFamily
                            font.pixelSize: 10
                            font.weight: Font.Bold
                            color: "#0b0d12"
                        }
                    }
                }
            }
        }

        Item {
            id: themeDebugPickerOverlay
            visible: Theme.themeDebugEnabled && Theme.themeDebugPickerActive
            anchors.fill: parent
            z: Theme.zModal + 8

            property var hoveredInfo: null
            onVisibleChanged: if (!visible) hoveredInfo = null

            function itemRect(it) {
                if (!it) return null
                const p = it.mapToItem(mainRoot, 0, 0)
                return {
                    x: Math.round(p.x),
                    y: Math.round(p.y),
                    width: Math.round(it.width),
                    height: Math.round(it.height)
                }
            }

            function containsPt(it, mx, my) {
                if (!it || !it.visible || it.opacity <= 0.01 || it.width <= 0 || it.height <= 0) return false
                const r = itemRect(it)
                return mx >= r.x && mx <= r.x + r.width && my >= r.y && my <= r.y + r.height
            }

            function shortTypeName(it) {
                const raw = String(it || "")
                const idx = raw.indexOf("(")
                const head = idx > 0 ? raw.slice(0, idx) : raw
                const qIdx = head.indexOf("_QMLTYPE_")
                if (qIdx > 0) return head.slice(0, qIdx)
                const qmlIdx = head.indexOf("_QML_")
                if (qmlIdx > 0) return head.slice(0, qmlIdx)
                return head
            }

            function isIgnoredHelper(tName) {
                return tName === "QQuickMouseArea"
                    || tName === "QQuickMultiPointTouchArea"
                    || tName === "QQuickDropArea"
                    || tName === "QQuickPinchArea"
                    || tName === "QQuickRepeater"
                    || tName === "QQuickShaderEffectSource"
                    || tName === "QQuickHoverHandler"
                    || tName === "QQuickTapHandler"
                    || tName === "QQuickDragHandler"
                    || tName === "QQuickPointHandler"
                    || tName === "QQuickWheelHandler"
            }

            function isVisualCandidate(it, tName) {
                if (!it || it.width <= 0 || it.height <= 0) return false
                if (tName === "QQuickText" || tName === "QQuickTextInput" || tName === "QQuickTextEdit"
                    || tName === "QQuickImage" || tName === "QQuickBorderImage" || tName === "QQuickAnimatedImage"
                    || tName === "QQuickCanvasItem" || tName === "QQuickShape" || tName === "SvgIcon") {
                    return true
                }
                if (tName === "QQuickRectangle") {
                    const hasFill = it.color !== undefined && it.color.a > 0.01
                    const hasBorder = it.border !== undefined && it.border.width > 0
                    return hasFill || hasBorder
                }
                if (tName.indexOf("QQuick") !== 0 && tName !== "Item") {
                    return true
                }
                if (tName.indexOf("Slider") !== -1 || tName.indexOf("Button") !== -1
                    || tName.indexOf("ScrollBar") !== -1 || tName.indexOf("TextField") !== -1
                    || tName.indexOf("Switch") !== -1 || tName.indexOf("ComboBox") !== -1) {
                    return true
                }
                return false
            }

            function classifyType(name, it, regionLabel) {
                if (!name) return ""
                if (regionLabel === "FullscreenPlayer") {
                    if (name.indexOf("Slider") !== -1 || name.indexOf("SeekBar") !== -1) return "Slider"
                    if (name.indexOf("Lyrics") !== -1) return "FullscreenLyrics"
                    if (name.indexOf("Artwork") !== -1 || (name === "QQuickImage" && it && it.width >= 120 && it.height >= 120)) return "FullscreenArtwork"
                    if (name.indexOf("Button") !== -1 || name.indexOf("Control") !== -1) return "FullscreenControls"
                    if (name === "QQuickText" || name.indexOf("Label") !== -1) return "Typography"
                    return ""
                }
                if (name.indexOf("Slider") !== -1 || name.indexOf("SeekBar") !== -1) return "Slider"
                if (name.indexOf("TextField") !== -1 || name.indexOf("TextInput") !== -1 || name.indexOf("TextEdit") !== -1 || name.indexOf("SearchBar") !== -1) return "Input"
                if (name.indexOf("ScrollBar") !== -1) return "ScrollBar"
                if (name.indexOf("TrackRow") !== -1 || name.indexOf("SongRow") !== -1 || name.indexOf("QueueRow") !== -1) return "TrackRow"
                if (name.indexOf("Card") !== -1 || name.indexOf("Lockup") !== -1 || name.indexOf("Artwork") !== -1) return "Card"
                if (name.indexOf("Button") !== -1 || name.indexOf("Switch") !== -1 || name.indexOf("Dropdown") !== -1) return "Button"
                if (name === "QQuickText" || name.indexOf("Label") !== -1) return "Typography"
                return ""
            }

            function hitTestDeepest(node, mx, my, depth) {
                if (!node || depth > 28) return null
                if (!node.visible || node.opacity <= 0.01) return null
                const tName = shortTypeName(node)
                if (isIgnoredHelper(tName)) return null
                const inNode = containsPt(node, mx, my)
                if (node.clip && !inNode) return null

                const candidates = []
                if (node.children && node.children.length > 0) {
                    for (let i = 0; i < node.children.length; i++) {
                        const ch = node.children[i]
                        if (ch && ch.visible && ch.opacity > 0.01) {
                            candidates.push({ item: ch, z: Number(ch.z || 0), idx: i })
                        }
                    }
                }
                if (node.contentItem && node.contentItem !== node && node.contentItem.visible && node.contentItem.opacity > 0.01) {
                    let already = false
                    for (let i = 0; i < candidates.length; i++) {
                        if (candidates[i].item === node.contentItem) { already = true; break }
                    }
                    if (!already) {
                        candidates.push({ item: node.contentItem, z: Number(node.contentItem.z || 0), idx: candidates.length })
                    }
                }

                if (candidates.length > 1) {
                    candidates.sort(function(a, b) {
                        if (b.z !== a.z) return b.z - a.z
                        return b.idx - a.idx
                    })
                }

                for (let i = 0; i < candidates.length; i++) {
                    const hit = hitTestDeepest(candidates[i].item, mx, my, depth + 1)
                    if (hit && hit.length > 0) {
                        hit.push(node)
                        return hit
                    }
                }

                if (inNode && (isVisualCandidate(node, tName) || depth === 0)) {
                    return [node]
                }
                return null
            }

            function inferSelectorForChain(chain, fallbackSelector, regionLabel, container) {
                for (let i = 0; i < chain.length; i++) {
                    const it = chain[i]
                    const tName = shortTypeName(it)
                    const cls = classifyType(tName, it, regionLabel)
                    if (cls.length > 0) return cls
                    if (regionLabel === "NavigationSidebar" && container && it !== container
                        && it.height >= 24 && it.height <= 46 && it.width >= 90 && it.width <= container.width + 2) {
                        if (tName.indexOf("Rectangle") !== -1 || tName.indexOf("Sidebar") !== -1 || tName.indexOf("Item") !== -1) {
                            return "NavigationSidebarItem"
                        }
                    }
                }
                return fallbackSelector
            }

            function buildBreadcrumbs(chain, fallbackSelector, regionLabel, container) {
                const crumbs = []
                for (let i = chain.length - 1; i >= 0; i--) {
                    const it = chain[i]
                    const tName = shortTypeName(it)
                    if (i > 0 && i < chain.length - 1 && (tName === "QQuickItem" || tName === "QQuickLoader")) {
                        continue
                    }
                    const r = itemRect(it)
                    const cls = classifyType(tName, it, regionLabel)
                    const sel = cls.length > 0 ? cls : (i === chain.length - 1 ? fallbackSelector : inferSelectorForChain(chain.slice(i), fallbackSelector, regionLabel, container))
                    const label = (i === chain.length - 1) ? regionLabel : tName
                    crumbs.push({
                        label: label,
                        typeName: tName,
                        selector: sel,
                        item: it,
                        x: r.x,
                        y: r.y,
                        width: r.width,
                        height: r.height,
                        detail: tName + " · " + regionLabel
                    })
                }
                if (crumbs.length > 8) {
                    return [crumbs[0]].concat(crumbs.slice(crumbs.length - 7))
                }
                return crumbs
            }

            function pickFromContainer(container, fallbackSelector, regionLabel, mx, my) {
                const chain = hitTestDeepest(container, mx, my, 0) || [container]
                const target = chain[0]
                const tName = shortTypeName(target)
                const sel = inferSelectorForChain(chain, fallbackSelector, regionLabel, container)
                const r = itemRect(target)
                const crumbs = buildBreadcrumbs(chain, fallbackSelector, regionLabel, container)
                return {
                    targetItem: target,
                    selector: sel,
                    typeName: tName,
                    x: r.x,
                    y: r.y,
                    width: r.width,
                    height: r.height,
                    detail: tName + " · " + regionLabel,
                    regionLabel: regionLabel,
                    breadcrumbs: crumbs
                }
            }

            function resolveTargetAt(mx, my) {
                if (settingsModal.isOpen && containsPt(settingsModal.item, mx, my)) {
                    return pickFromContainer(settingsModal.item, "Modal", "SettingsModal", mx, my)
                }
                if (authModal.isOpen && containsPt(authModal.item, mx, my)) {
                    return pickFromContainer(authModal.item, "Modal", "AuthModal", mx, my)
                }
                if (localeModal.isOpen && containsPt(localeModal.item, mx, my)) {
                    return pickFromContainer(localeModal.item, "Modal", "LocaleModal", mx, my)
                }
                if (handoffIntroModal.isOpen && containsPt(handoffIntroModal.item, mx, my)) {
                    return pickFromContainer(handoffIntroModal.item, "Modal", "HandoffIntroModal", mx, my)
                }
                if (castPickerModal.isOpen && containsPt(castPickerModal.item, mx, my)) {
                    return pickFromContainer(castPickerModal.item, "Modal", "CastPickerModal", mx, my)
                }
                if (collaborationModal.isOpen && containsPt(collaborationModal.item, mx, my)) {
                    return pickFromContainer(collaborationModal.item, "Modal", "CollaborationModal", mx, my)
                }
                if (findFriendsModal.isOpen && containsPt(findFriendsModal.item, mx, my)) {
                    return pickFromContainer(findFriendsModal.item, "Modal", "FindFriendsModal", mx, my)
                }
                if (explicitContentModal.isOpen && containsPt(explicitContentModal.item, mx, my)) {
                    return pickFromContainer(explicitContentModal.item, "Modal", "ExplicitContentModal", mx, my)
                }
                if (editPlaylistModal.isOpen && containsPt(editPlaylistModal.item, mx, my)) {
                    return pickFromContainer(editPlaylistModal.item, "Modal", "EditPlaylistModal", mx, my)
                }
                if (newPlaylistModal.isOpen && containsPt(newPlaylistModal.item, mx, my)) {
                    return pickFromContainer(newPlaylistModal.item, "Modal", "NewPlaylistModal", mx, my)
                }
                if (newFolderModal.isOpen && containsPt(newFolderModal.item, mx, my)) {
                    return pickFromContainer(newFolderModal.item, "Modal", "NewFolderModal", mx, my)
                }
                if (artistBioModal.isOpen && containsPt(artistBioModal.item, mx, my)) {
                    return pickFromContainer(artistBioModal.item, "Modal", "ArtistBioModal", mx, my)
                }
                if (socialEditorModal.isOpen && containsPt(socialEditorModal.item, mx, my)) {
                    return pickFromContainer(socialEditorModal.item, "Modal", "SocialEditorModal", mx, my)
                }
                if (fullscreenPlayer.isOpen && containsPt(fullscreenPlayer.item, mx, my)) {
                    return pickFromContainer(fullscreenPlayer.item, "FullscreenPlayer", "FullscreenPlayer", mx, my)
                }
                const activePlayer = root.useCustomPlayerBarSlot ? customPlayerBarLoader : playerBar
                if (containsPt(activePlayer, mx, my)) {
                    return pickFromContainer(activePlayer, "PlayerBar", "PlayerBar", mx, my)
                }
                if (containsPt(mobileMiniPlayer, mx, my)) {
                    return pickFromContainer(mobileMiniPlayer, "MobileMiniPlayer", "MobileMiniPlayer", mx, my)
                }
                if (containsPt(mobileTabBar, mx, my)) {
                    return pickFromContainer(mobileTabBar, "MobileTabBar", "MobileTabBar", mx, my)
                }
                const activeUpNext = root.useCustomUpNextSlot ? customUpNextLoader : upNextDrawer
                if (containsPt(activeUpNext, mx, my)) {
                    return pickFromContainer(activeUpNext, "UpNextDrawer", "UpNextDrawer", mx, my)
                }
                const activeLyrics = root.useCustomLyricsSlot ? customLyricsLoader : lyricsDrawer
                if (containsPt(activeLyrics, mx, my)) {
                    return pickFromContainer(activeLyrics, "LyricsDrawer", "LyricsDrawer", mx, my)
                }
                const activeSidebar = root.useCustomSidebarSlot ? customSidebarLoader : sidebar
                if (containsPt(activeSidebar, mx, my)) {
                    return pickFromContainer(activeSidebar, "NavigationSidebar", "NavigationSidebar", mx, my)
                }
                if (containsPt(searchBarOverlay, mx, my)) {
                    return pickFromContainer(searchBarOverlay, "Input", "SearchBarOverlay", mx, my)
                }
                if (containsPt(libraryBarOverlay, mx, my)) {
                    return pickFromContainer(libraryBarOverlay, "Input", "LibraryBarOverlay", mx, my)
                }
                if (containsPt(playlistBarOverlay, mx, my)) {
                    return pickFromContainer(playlistBarOverlay, "Input", "PlaylistBarOverlay", mx, my)
                }
                if (containsPt(mobileHeader, mx, my)) {
                    return pickFromContainer(mobileHeader, "TopMobileHeader", "TopMobileHeader", mx, my)
                }
                if (containsPt(scrollViewportContainer, mx, my)) {
                    return pickFromContainer(scrollViewportContainer, "Window", "MainViewport", mx, my)
                }
                return {
                    targetItem: mainRoot,
                    selector: "Window",
                    typeName: "ApplicationWindow",
                    x: 0,
                    y: 0,
                    width: Math.round(mainRoot.width),
                    height: Math.round(mainRoot.height),
                    detail: "ApplicationWindow",
                    regionLabel: "Window",
                    breadcrumbs: [{
                        label: "Window",
                        typeName: "ApplicationWindow",
                        selector: "Window",
                        item: mainRoot,
                        x: 0,
                        y: 0,
                        width: Math.round(mainRoot.width),
                        height: Math.round(mainRoot.height),
                        detail: "ApplicationWindow"
                    }]
                }
            }

            MouseArea {
                anchors.fill: parent
                hoverEnabled: true
                cursorShape: Qt.CrossCursor
                acceptedButtons: Qt.LeftButton | Qt.RightButton
                onPositionChanged: (mouse) => {
                    themeDebugPickerOverlay.hoveredInfo = themeDebugPickerOverlay.resolveTargetAt(mouse.x, mouse.y)
                }
                onExited: themeDebugPickerOverlay.hoveredInfo = null
                onClicked: (mouse) => {
                    if (mouse.button === Qt.RightButton) {
                        Theme.themeDebugPickerActive = false
                        return
                    }
                    const info = themeDebugPickerOverlay.resolveTargetAt(mouse.x, mouse.y)
                    if (info && themeInspectorLoader.item) themeInspectorLoader.item.inspectElement(info)
                    Theme.themeDebugPickerActive = false
                }
            }

            Rectangle {
                visible: themeDebugPickerOverlay.hoveredInfo !== null
                x: 0
                y: themeDebugPickerOverlay.hoveredInfo ? themeDebugPickerOverlay.hoveredInfo.y : 0
                width: parent.width
                height: 1
                color: "#5538bdf8"
            }
            Rectangle {
                visible: themeDebugPickerOverlay.hoveredInfo !== null
                x: 0
                y: themeDebugPickerOverlay.hoveredInfo ? (themeDebugPickerOverlay.hoveredInfo.y + themeDebugPickerOverlay.hoveredInfo.height) : 0
                width: parent.width
                height: 1
                color: "#5538bdf8"
            }
            Rectangle {
                visible: themeDebugPickerOverlay.hoveredInfo !== null
                x: themeDebugPickerOverlay.hoveredInfo ? themeDebugPickerOverlay.hoveredInfo.x : 0
                y: 0
                width: 1
                height: parent.height
                color: "#5538bdf8"
            }
            Rectangle {
                visible: themeDebugPickerOverlay.hoveredInfo !== null
                x: themeDebugPickerOverlay.hoveredInfo ? (themeDebugPickerOverlay.hoveredInfo.x + themeDebugPickerOverlay.hoveredInfo.width) : 0
                y: 0
                width: 1
                height: parent.height
                color: "#5538bdf8"
            }

            Rectangle {
                id: pickerHighlightBox
                visible: themeDebugPickerOverlay.hoveredInfo !== null
                x: themeDebugPickerOverlay.hoveredInfo ? themeDebugPickerOverlay.hoveredInfo.x : 0
                y: themeDebugPickerOverlay.hoveredInfo ? themeDebugPickerOverlay.hoveredInfo.y : 0
                width: themeDebugPickerOverlay.hoveredInfo ? themeDebugPickerOverlay.hoveredInfo.width : 0
                height: themeDebugPickerOverlay.hoveredInfo ? themeDebugPickerOverlay.hoveredInfo.height : 0
                color: "#2b38bdf8"
                border.width: 2
                border.color: "#38bdf8"
                radius: 2
            }

            Rectangle {
                id: pickerTooltip
                visible: themeDebugPickerOverlay.hoveredInfo !== null
                readonly property var info: themeDebugPickerOverlay.hoveredInfo
                width: pickerTooltipCol.implicitWidth + 16
                height: pickerTooltipCol.implicitHeight + 10
                radius: 6
                color: "#f50f172a"
                border.width: 1
                border.color: "#38bdf8"
                x: info ? Math.max(8, Math.min(themeDebugPickerOverlay.width - width - 8, info.x)) : 8
                y: info
                    ? (info.y - height - 8 >= 8 ? (info.y - height - 8) : Math.min(themeDebugPickerOverlay.height - height - 8, info.y + info.height + 8))
                    : 8

                Column {
                    id: pickerTooltipCol
                    anchors.centerIn: parent
                    spacing: 2

                    Row {
                        spacing: 8
                        Text {
                            text: pickerTooltip.info ? pickerTooltip.info.selector : ""
                            font.family: Qt.platform.os === "osx" ? "Menlo" : (Qt.platform.os === "windows" ? "Consolas" : "Monospace")
                            font.pixelSize: 11
                            font.weight: Font.Bold
                            color: "#38bdf8"
                        }
                        Text {
                            text: pickerTooltip.info ? (pickerTooltip.info.width + " × " + pickerTooltip.info.height) : ""
                            font.family: Qt.platform.os === "osx" ? "Menlo" : (Qt.platform.os === "windows" ? "Consolas" : "Monospace")
                            font.pixelSize: 11
                            color: "#cbd5e1"
                        }
                    }
                    Text {
                        visible: Boolean(pickerTooltip.info && pickerTooltip.info.detail)
                        text: pickerTooltip.info ? (pickerTooltip.info.detail || "") : ""
                        font.family: Typography.fontFamily
                        font.pixelSize: 10
                        color: "#94a3b8"
                    }
                }
            }

            Rectangle {
                anchors.top: parent.top
                anchors.topMargin: 12
                anchors.horizontalCenter: parent.horizontalCenter
                width: pickerBannerLbl.implicitWidth + 24
                height: 28
                radius: 14
                color: "#f50f172a"
                border.width: 1
                border.color: "#38bdf8"

                Text {
                    id: pickerBannerLbl
                    anchors.centerIn: parent
                    text: "Inspect Element · Hover any item · Click to edit · Esc to cancel"
                    font.family: Typography.fontFamily
                    font.pixelSize: 11
                    font.weight: Font.Medium
                    color: "#e2e8f0"
                }
            }
        }

        LazyOverlay {
            id: themeInspectorLoader
            active: Theme.themeDebugEnabled || item !== null
            sourceComponent: ThemeInspectorOverlay {
                appBridge: bridge
                onCopyTextRequested: (txt) => clipboardHelper.copyText(txt)
            }
        }

    }

    LazyOverlay {
        id: newPlaylistModal
        openWhen: root.newPlaylistModalOpen
        sourceComponent: NewPlaylistModal {
            backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
            itemData: root.newPlaylistItem
            onClosed: root.newPlaylistModalOpen = false
            onCreateRequested: (name, description, itemId, itemKind) => {
                authBridge.create_playlist_with_item(name, description, itemId, itemKind)
                root.newPlaylistModalOpen = false
            }
        }
    }

    LazyOverlay {
        id: editPlaylistModal
        property var _pendingHeaderUpdate: null
        sourceComponent: EditPlaylistModal {
            backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
            appleStoreSignedIn: playerBridge.apple_store_signed_in
            saving: authBridge.playlist_edit_busy
            saveError: authBridge.playlist_edit_error
            prepareCropOutputPath: function() { return authBridge.prepare_cropped_artwork_path() }
            onClosed: {
                editPlaylistModal._pendingHeaderUpdate = null
                editPlaylistModal.item.isOpen = false
            }
            onClearErrorRequested: authBridge.clear_playlist_edit_error()
            onSaveEditsRequested: (playlistId, title, description, isPublic, metadataChanged, coverMode, imagePath, recipeId, paletteJson) => {
                editPlaylistModal._pendingHeaderUpdate = metadataChanged
                    ? { playlistId: playlistId, title: title, description: description, isPublic: isPublic }
                    : null
                authBridge.save_playlist_edits(playlistId, title, description, isPublic, metadataChanged, coverMode, imagePath, recipeId, paletteJson)
            }
        }
    }

    LazyOverlay {
        id: editSongInfoModal
        sourceComponent: EditSongInfoModal {
            backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
            busy: authBridge.song_tags_busy
            loading: authBridge.song_tags_loading
            tagsJson: authBridge.song_tags_json
            currentCover: authBridge.song_tags_cover
            catalogCover: authBridge.song_tags_catalog_cover
            coverFileJson: authBridge.song_tags_cover_file
            lyricsJson: authBridge.song_tags_lyrics
            errorKey: authBridge.song_tags_error
            progressDone: authBridge.song_tags_done
            progressTotal: authBridge.song_tags_total
            suggest: (field, typed) => root.safeJsonArray(bridge.tag_suggestions(field, typed))
            titleTool: (tool, songs) => bridge.apply_title_tool(tool, songs)
            clipboardCover: () => bridge.clipboard_cover()
            onSaveRequested: (editedJson, cover, lyrics) => authBridge.save_song_tags(editedJson, cover, lyrics)
            onLyricsRequested: authBridge.load_song_lyrics()
            onCoverFileRequested: cover => authBridge.prepare_cover_file(cover)
            onClosed: authBridge.cancel_song_tags_load()
        }
    }

    LazyOverlay {
        id: collaborationModal
        sourceComponent: CollaborationModal {
            backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
            appleStoreSignedIn: playerBridge.apple_store_signed_in
            busy: authBridge.collab_busy
            errorText: authBridge.collab_error
            onClearErrorRequested: authBridge.clear_collab_error()
            onStartCollaborationRequested: (pid, title, requireApproval) => authBridge.start_playlist_collaboration(pid, title, requireApproval)
            onEndCollaborationRequested: (pid, title) => authBridge.end_playlist_collaboration(pid, title)
            onJoinCollaborationRequested: (pid, inviteUrl) => authBridge.join_playlist_collaboration(pid, inviteUrl)
            onLeaveCollaborationRequested: (pid) => authBridge.leave_playlist_collaboration(pid)
            onRemoveCollaboratorRequested: (pid, profileId) => authBridge.remove_playlist_collaborator(pid, profileId)
            onApproveCollaboratorRequested: (pid, profileId, approve) => authBridge.approve_playlist_collaborator(pid, profileId, approve)
            onChangeInviteTypeRequested: (pid, title, requireApproval) => authBridge.change_playlist_invite_type(pid, title, requireApproval)
            onResetInviteLinkRequested: (pid) => authBridge.reset_playlist_invite_link(pid)
            onCopyLinkRequested: (url) => clipboardHelper.copyText(url)
        }
    }

    Connections {
        target: authBridge
        function onCollab_revisionChanged() {
            if (!collaborationModal.isOpen) return
            if (authBridge.collab_invite_link && authBridge.collab_invite_link.length > 0) {
                collaborationModal.item.inviteLink = authBridge.collab_invite_link
            } else if (!pageModel.has_collaboration) {
                collaborationModal.item.inviteLink = ""
            }
            if (authBridge.collab_invite_type > 0) {
                collaborationModal.item.inviteType = authBridge.collab_invite_type
            }
        }
    }

    Connections {
        target: pageModel
        function onLoadingChanged() {
            if (!pageModel.loading && collaborationModal.isOpen && pageModel.route_kind === "playlist") {
                collaborationModal.item.syncFromPage({
                    id: pageModel.resource_id,
                    title: pageModel.title,
                    artwork_url: pageModel.artwork_url,
                    can_edit: pageModel.can_edit,
                    has_collaboration: pageModel.has_collaboration,
                    is_host: pageModel.is_collaborative_host,
                    invite_link: pageModel.collaboration_invite_url,
                    invite_type: pageModel.collaboration_invite_type,
                    collaborators_json: pageModel.collaborators_json
                })
            }
        }
    }

    LazyOverlay {
        id: newFolderModal
        openWhen: root.newFolderModalOpen
        sourceComponent: NewFolderModal {
            backdropSource: root.fullscreenCoversMain ? fullscreenPlayer.item : scrollViewportContainer
            onClosed: root.newFolderModalOpen = false
            onCreateRequested: (name) => {
                authBridge.create_playlist_folder(name)
                root.newFolderModalOpen = false
            }
        }
    }


    function removeTracksFromLibraryPages(trackIds) {
        const ids = new Set(trackIds)
        const entries = scrollViewportContainer._backEntries.concat(scrollViewportContainer._forwardEntries)
        for (let i = 0; i < entries.length; i++) {
            const entry = entries[i]
            if (!entry || !entry.model || !/^(album|playlist)$/.test(entry.model.route_kind)) continue
            if (!entry.routePath.startsWith("/library/")) continue
            const list = safeJsonArray(entry.model.tracks_json)
            const next = list.filter(t => !ids.has(t.id) && !ids.has(t.catalog_id))
            if (next.length === list.length) continue
            entry.model.apply_playlist_tracks_json(JSON.stringify(next))
        }
    }

    function copyShareUrl(actionId, kind, url) {
        if (!url) {
            libraryToast.show(Strings.t("Amuseic.Share.NoLink"))
            return
        }
        let text = url
        if (actionId === "copy_embed") {
            const embedUrl = url.replace("https://music.apple.com/", "https://embed.music.apple.com/")
            const embedHeight = (kind === "songs" || kind === "library-songs") ? "175" : "450"
            text = '<iframe allow="autoplay *; encrypted-media *; fullscreen *; clipboard-write" frameborder="0" height="' + embedHeight + '" style="width:100%;max-width:660px;overflow:hidden;border-radius:10px;" sandbox="allow-forms allow-popups allow-same-origin allow-scripts allow-storage-access-by-user-activation allow-top-navigation-by-user-activation" src="' + embedUrl + '"></iframe>'
        }
        clipboardHelper.copyText(text)
        libraryToast.show(Strings.t("Amuseic.Share.Copied"))
    }

    function editSelectedSongs() {
        if (editSongInfoModal.isOpen) return
        const tracks = Router.selectionOwner ? Router.selectionOwner.selectedTracks() : []
        if (tracks.length > 0 && tracks.every(LibraryItem.canEditInfo)) handleSelectionAction("edit_song_info", tracks)
    }

    function handleContextAction(actionId, item, extra) {
        const it = item || ({})
        const id = it.id || ""
        const kind = it.kind || "songs"

        const selectedTracks = it.selected_tracks ? Array.from(it.selected_tracks) : []
        if (selectedTracks.length > 1) {
            handleSelectionAction(actionId, selectedTracks, extra, it)
            return
        }

        if (actionId === "cast_to_device") {
            castPickerModal.open()
            return
        }
        if (actionId === "sleep_timer") {
            playerBar.openSleepTimerMenu()
            return
        }
        if (actionId === "play_item") {
            root.playPayloadGuarded(it, false)
            return
        }
        if (actionId === "shuffle_item") {
            root.playPayloadGuarded(it, true)
            return
        }
        if (actionId === "create_station" && id) {
            playerBridge.create_station(id, kind)
            return
        }
        if (actionId === "download_offline" && id) {
            if (!Theme.allowExplicitContent && it.is_explicit) {
                root.promptExplicitRestriction("download", () => playerBridge.download_track_json(JSON.stringify(it)))
                return
            }
            playerBridge.download_track_json(JSON.stringify(it))
            return
        }
        if (actionId === "remove_download" && id) {
            playerBridge.remove_offline_download(it.catalog_id || id)
            return
        }
        if (actionId === "download_container" && id) {
            if (!Theme.allowExplicitContent && it.is_explicit) {
                root.promptExplicitRestriction("download", () => playerBridge.download_container_json(JSON.stringify(it)))
                return
            }
            playerBridge.download_container_json(JSON.stringify(it))
            return
        }
        if (actionId === "remove_album_download" && id) {
            playerBridge.remove_album_offline_downloads(id)
            return
        }
        if (actionId === "downloading_offline_noop") {
            return
        }
        if (actionId === "view_credits" && id) {
            Router.navigate("/credits/" + id, pageFlickable.contentY)
            return
        }
        if (actionId === "show_in_apple_music") {
            if (it.catalog_id) {
                const page = kind === "library-playlists" ? "/playlist/" : (kind === "library-albums" ? "/album/" : "/artist/")
                Router.navigate(page + it.catalog_id, pageFlickable.contentY)
            } else {
                pageModel.resolve_catalog_route(kind, id, it.title || "")
            }
            return
        }
        if (actionId === "view_profile") {
            if (it.route_path && it.route_path.length > 0) {
                Router.navigate(it.route_path, pageFlickable.contentY)
            } else if (id) {
                Router.navigate("/profile/" + id, pageFlickable.contentY)
            }
            return
        }
        if (actionId === "follow_profile" && id) {
            if (!authBridge.is_authenticated) { authModal.open(); return }
            authBridge.follow_social_profile(id, true)
            return
        }
        if (actionId === "unfollow_profile" && id) {
            if (!authBridge.is_authenticated) { authModal.open(); return }
            authBridge.follow_social_profile(id, false)
            return
        }
        if (actionId === "cancel_follow_request" && id) {
            if (!authBridge.is_authenticated) { authModal.open(); return }
            authBridge.cancel_follow_request(id)
            return
        }
        if (actionId === "unblock_profile" && id) {
            if (!authBridge.is_authenticated) { authModal.open(); return }
            authBridge.block_social_profile(id, false)
            return
        }
        if (actionId === "edit_profile") {
            if (!authBridge.is_authenticated) { authModal.open(); return }
            root.socialEditorOpen = true
            authBridge.load_social_profile_editor()
            return
        }
        if (actionId === "remove_follower" && id) {
            if (!authBridge.is_authenticated) { authModal.open(); return }
            authBridge.remove_follower(id)
            return
        }
        if (actionId === "block_profile" && id) {
            if (!authBridge.is_authenticated) { authModal.open(); return }
            authBridge.block_social_profile(id, true)
            return
        }
        if (actionId === "copy_link" || actionId === "copy_embed") {
            const route = it.route_path || ""
            if (it.share_url) {
                copyShareUrl(actionId, kind, it.share_url)
            } else if (route && !route.startsWith("/library/") && !/^[ilrp]\./.test(id)) {
                copyShareUrl(actionId, kind, "https://music.apple.com/" + authBridge.storefront + route)
            } else {
                authBridge.resolve_library_share_url(actionId, kind, id, it.catalog_id || (it.play_params && it.play_params.catalog_id) || "")
            }
            return
        }
        if (actionId === "go_album" && (it.album_id || it.album_catalog_id)) {
            root.navigateToAlbum(it.album_id, it.album_name, it.id, kind, root.catalogIdOf(it), it.album_catalog_id)
            return
        }
        if (actionId === "go_artist" && (it.artist_id || it.artist_catalog_id)) {
            root.navigateToArtist(it.artist_id, it.artist_name, it.id, kind, root.catalogIdOf(it), it.artist_catalog_id)
            return
        }
        if (actionId === "play_next") {
            playerBridge.play_next_json(JSON.stringify(it))
            console.log("[amuseic][queue] Queued to Play Next:", id)
            return
        }
        if (actionId === "play_later") {
            playerBridge.play_later_json(JSON.stringify(it))
            console.log("[amuseic][queue] Queued to Play Last:", id)
            return
        }

        if (!authBridge.is_authenticated) {
            authModal.open()
            return
        }

        if (actionId === "add_library" && id) {
            if (!Theme.allowExplicitContent && it.is_explicit) {
                root.promptExplicitRestriction("add", () => {
                    if (id === pageModel.resource_id) pageModel.set_header_in_library(true)
                    authBridge.add_to_library(kind, LibraryItem.addId(it))
                })
                return
            }
            if (id === pageModel.resource_id) pageModel.set_header_in_library(true)
            authBridge.add_to_library(kind, LibraryItem.addId(it))
        }
        else if (actionId === "delete_library" && id) {
            if (id === pageModel.resource_id) pageModel.set_header_in_library(false)
            if (kind.indexOf("song") >= 0) removeTracksFromLibraryPages([id])
            authBridge.delete_from_library(kind, id)
            if (kind === "library-playlists" && pageModel.resource_id === id && Router.canGoBack) {
                Router.goBack(0)
            }
        }
        else if (actionId === "favorite" && id) {
            setItemRating(id, 1)
            authBridge.toggle_favorite(kind, id, true)
            if (Theme.libraryAddFavoriteSongs) {
                root.maybeAddToLibrary(kind, id, Boolean(it.in_library))
            }
        }
        else if (actionId === "unfavorite" && id) {
            setItemRating(id, 0)
            authBridge.toggle_favorite(kind, id, false)
        }
        else if ((actionId === "suggest_less" || actionId === "undo_suggest_less") && id) {
            const suggestLess = actionId === "suggest_less"
            setItemRating(id, suggestLess ? -1 : 0)
            authBridge.set_suggest_less(kind, id, suggestLess)
        }
        else if (actionId === "pin" && id) {
            authBridge.pin_item(id)
            if (Theme.downloadPinsEnabled) {
                if (kind === "songs" || kind === "library-songs") {
                    playerBridge.download_track_json(JSON.stringify(it))
                } else if (kind === "albums" || kind === "library-albums" || kind === "playlists" || kind === "library-playlists") {
                    playerBridge.download_container_json(JSON.stringify(it))
                }
            }
        }
        else if (actionId === "unpin" && id) authBridge.unpin_item(id)
        else if (actionId === "move_pin_top" && id) authBridge.move_pin(id, "top")
        else if (actionId === "pin_action_play" && id) authBridge.update_pin_action(id, "play")
        else if (actionId === "pin_action_shuffle" && id) authBridge.update_pin_action(id, "shuffle")
        else if (actionId === "move_to_folder" && id && extra && extra.id) authBridge.move_playlist_to_folder(id, extra.id)
        else if (actionId === "new_playlist") {
            root.newPlaylistItem = it
            root.newPlaylistModalOpen = true
        }
        else if (actionId === "edit_song_info" && id) {
            authBridge.load_song_tags(JSON.stringify([id]))
            editSongInfoModal.open()
        }
        else if (actionId === "edit_playlist" && id) {
            root.openEditPlaylistModal(it)
        }
        else if ((actionId === "move_track_up" || actionId === "move_track_down") && it.playlist_id && typeof it.track_index === "number") {
            const fromIdx = it.track_index
            const toIdx = actionId === "move_track_up" ? fromIdx - 1 : fromIdx + 1
            if (toIdx >= 0 && pageModel.resource_id === it.playlist_id) {
                const list = safeJsonArray(pageModel.tracks_json).slice()
                if (fromIdx >= 0 && fromIdx < list.length && toIdx < list.length) {
                    const moved = list.splice(fromIdx, 1)[0]
                    list.splice(toIdx, 0, moved)
                    pageModel.apply_playlist_tracks_json(JSON.stringify(list))
                }
            }
            authBridge.reorder_playlist_tracks(it.playlist_id, fromIdx, toIdx)
        }
        else if (actionId === "remove_from_playlist" && id && it.playlist_id) {
            if (pageModel.resource_id === it.playlist_id) {
                const list = safeJsonArray(pageModel.tracks_json).filter(t => (t.id || "") !== id)
                pageModel.apply_playlist_tracks_json(JSON.stringify(list))
            }
            authBridge.remove_from_playlist(it.playlist_id, id)
        }
        else if (actionId === "remove_from_queue" && typeof it.queue_index === "number" && it.queue_index >= 0) {
            playerBridge.remove_queue_item(it.queue_index)
        }
        else if (actionId === "add_to_playlist" && id && extra && extra.id) {
            authBridge.add_to_playlist(extra.id, id, kind)
        }
    }

    function handleSelectionAction(actionId, tracks, extra, contextItem) {
        if (actionId === "play_next") {
            playerBridge.play_next_json(JSON.stringify(tracks))
            return
        }
        if (actionId === "play_later") {
            playerBridge.play_later_json(JSON.stringify(tracks))
            return
        }
        if (actionId === "download_offline") {
            playerBridge.download_tracks_json(JSON.stringify(tracks))
            return
        }
        if (!authBridge.is_authenticated) {
            authModal.open()
            return
        }
        if (actionId === "remove_from_playlist" && contextItem && contextItem.playlist_id) {
            const pid = String(contextItem.playlist_id)
            const removable = tracks.filter(t => t && t.id)
            if (removable.length === 0) return
            if (pageModel.resource_id === pid) {
                const ids = new Set(removable.map(t => String(t.id)))
                const list = safeJsonArray(pageModel.tracks_json).filter(t => !ids.has(String((t && t.id) || "")))
                pageModel.apply_playlist_tracks_json(JSON.stringify(list))
            }
            forEachIdBatch(removable, (kind, ids) => authBridge.remove_from_playlist(pid, ids))
            return
        }
        if (actionId === "add_library") {
            const addable = tracks.filter(LibraryItem.canAdd).map(t => ({ id: LibraryItem.addId(t), kind: t.kind }))
            const add = () => forEachIdBatch(addable, (kind, ids) => authBridge.add_to_library(kind, ids))
            if (!Theme.allowExplicitContent && tracks.some(t => LibraryItem.canAdd(t) && t.is_explicit)) {
                root.promptExplicitRestriction("add", add)
            } else {
                add()
            }
            return
        }
        if (actionId === "edit_song_info") {
            authBridge.load_song_tags(JSON.stringify(tracks.map(t => String(t.id))))
            editSongInfoModal.open()
            return
        }
        if (actionId === "delete_library") {
            const removable = tracks.filter(LibraryItem.isInLibrary)
            if (removable.some(t => t.id && t.id === pageModel.resource_id)) pageModel.set_header_in_library(false)
            removeTracksFromLibraryPages(removable.filter(t => t.id && (t.kind || "songs").indexOf("song") >= 0).map(t => t.id))
            forEachIdBatch(removable, (kind, ids) => authBridge.delete_from_library(kind, ids))
            return
        }
        if (actionId === "add_to_playlist" && extra && extra.id) {
            forEachIdBatch(tracks, (kind, ids) => authBridge.add_to_playlist(extra.id, ids, kind))
            return
        }
        if (actionId === "favorite" || actionId === "unfavorite") {
            const fav = actionId === "favorite"
            for (let i = 0; i < tracks.length; i++) {
                const id = tracks[i].id || ""
                if (!id) continue
                setItemRating(id, fav ? 1 : 0)
                authBridge.toggle_favorite(tracks[i].kind || "songs", id, fav)
            }
            if (fav && Theme.libraryAddFavoriteSongs) {
                forEachIdBatch(tracks.filter(t => canAddToLibrary(t.id, t.in_library)), (kind, ids) => authBridge.add_to_library(kind, ids))
            }
        }
    }

    function libraryState(id) {
        return JSON.parse(authBridge.library_state_json(id))
    }

    function rememberItemRating(id, rating) {
        root.itemRatings = Object.assign({}, root.itemRatings, { [id]: rating })
    }

    // The stored library learns about a new rating only at the next sync.
    function withItemRatings(songs) {
        return songs.map(s => {
            const rating = root.itemRatings[s.id] ?? root.itemRatings[s.catalog_id]
            return rating === undefined ? s : Object.assign({}, s, { is_favorited: rating === 1 })
        })
    }

    function setItemRating(id, rating) {
        const favorited = rating === 1
        if (id === pageModel.resource_id) pageModel.set_header_favorited(favorited)
        if (id === playerBridge.track_id) playerBridge.set_track_favorited(favorited)
        pageModel.set_track_item_favorited(id, favorited)
        rememberItemRating(id, rating)
        const found = root.activeEntry ? root.activeEntry.foundSongs : null
        if (found) root.activeEntry.foundSongs = { query: found.query, songs: withItemRatings(found.songs) }
    }

    function promptExplicitRestriction(mode, retryFn) {
        root.explicitDialogMode = mode || "play"
        root._pendingExplicitAction = retryFn || null
        root.explicitDialogOpen = true
    }

    function pickSongsToUpload(dialog) {
        if (!playerBridge.apple_store_signed_in) {
            authModal.open()
        } else if (authBridge.song_upload_total > 0) {
            if (!root.isMobileLayout) {
                sidebar.accountMenuOpen = false
                sidebar.downloadsPopoverOpen = false
                sidebar.syncPopoverOpen = false
                sidebar.uploadPopoverOpen = true
            }
        } else {
            dialog.active = true
        }
    }

    function uploadSongs(urls) {
        authBridge.upload_songs(JSON.stringify(Array.from(urls, String)))
    }

    function playLibrarySongsShuffled(contextTitle) {
        const retry = () => playerBridge.play_library_songs_shuffled(contextTitle || "")
        root._lastPlayRetry = retry
        retry()
    }

    function playPayloadGuarded(payload, shuffled) {
        const retry = () => playerBridge.play_payload_json(JSON.stringify(payload), shuffled)
        if (!Theme.allowExplicitContent && payload && payload.is_explicit) {
            root.promptExplicitRestriction("play", retry)
            return
        }
        root._lastPlayRetry = retry
        retry()
    }

    function playTracksGuarded(tracks, startIndex, shuffled, containerId, contextTitle) {
        const retry = () => playerBridge.play_tracks_json(JSON.stringify(tracks), startIndex, shuffled, containerId, contextTitle || "")
        if (!Theme.allowExplicitContent && Array.isArray(tracks) && tracks.length > 0) {
            const target = (startIndex >= 0 && startIndex < tracks.length) ? tracks[startIndex] : tracks[0]
            const blocked = shuffled ? tracks.every(t => t && t.is_explicit) : Boolean(target && target.is_explicit)
            if (blocked) {
                root.promptExplicitRestriction("play", retry)
                return
            }
        }
        root._lastPlayRetry = retry
        retry()
    }

    // `inLibrary` can be stale. libraryState reports unknown non-numeric ids, such as catalog playlists, as in the library.
    function canAddToLibrary(id, inLibrary) {
        const sid = String(id || "")
        if (!sid || inLibrary || /^[ilp]\./.test(sid)) return false
        return !/^\d+$/.test(sid) || !libraryState(sid).in_library
    }

    function maybeAddToLibrary(kind, id, inLibrary) {
        if (canAddToLibrary(id, inLibrary)) authBridge.add_to_library(kind || "songs", String(id))
    }

    // Apple's per-request id limit is 50.
    function forEachIdBatch(tracks, fn) {
        const kinds = []
        const groups = {}
        for (let i = 0; i < tracks.length; i++) {
            const id = tracks[i].id || ""
            if (!id) continue
            const kind = tracks[i].kind || "songs"
            if (!groups[kind]) {
                groups[kind] = []
                kinds.push(kind)
            }
            groups[kind].push(id)
        }
        for (let k = 0; k < kinds.length; k++) {
            const ids = groups[kinds[k]]
            for (let i = 0; i < ids.length; i += 50) fn(kinds[k], ids.slice(i, i + 50).join(","))
        }
    }

    property string dragHoverPlaylistTitle: ""
    property string _pendingPlaylistAddTitle: ""
    property bool _tagEditAwaitingSync: false

    function handleTracksDroppedOnPlaylist(playlistId, playlistTitle, tracks) {
        root.dragHoverPlaylistTitle = ""
        if (!playlistId || !tracks || typeof tracks.length !== "number" || tracks.length === 0) return
        if (!authBridge.is_authenticated) {
            authModal.open()
            return
        }
        const valid = []
        for (let i = 0; i < tracks.length; i++) {
            const t = tracks[i]
            if (t && t.id && !t.is_unavailable) valid.push(t)
        }
        if (valid.length === 0) return
        const targetName = (playlistTitle && playlistTitle.length > 0) ? playlistTitle : "Playlist"
        root._pendingPlaylistAddTitle = targetName
        const prefix = valid.length > 1 ? ("Adding " + valid.length + " songs to ") : "Adding to "
        playlistDropBanner.showStatus(prefix + targetName + "…", 6000)
        forEachIdBatch(valid, (kind, ids) => authBridge.add_to_playlist(playlistId, ids, kind))
    }

    function safeJsonArray(str) {
        if (!str || str.length === 0) return []
        try {
            const parsed = JSON.parse(str)
            return Array.isArray(parsed) ? parsed : []
        } catch (e) {
            return []
        }
    }

    function routeTitleFor(path) {
        if (path === "/home") return Strings.t("ASE.Web.Music.Home.Pageheader")
        if (path === "/new") return Strings.t("ASE.Web.Music.New.Pageheader")
        if (path === "/radio") return Strings.t("ASE.Web.Music.Radio.Pageheader")
        if (path.startsWith("/search")) return Strings.t("ASE.Web.Music.Search.Pageheader")
        if (path === "/library" || path === "/library/") return Strings.t("ASE.Web.Music.Your.Library")
        if (path === "/library/recently-added") return Strings.t("ASE.Web.Music.SideBar.RecentlyAdded")
        if (path.startsWith("/library/artist")) return Strings.t("ASE.Web.Music.SideBar.Artists")
        if (path.startsWith("/library/albums")) return Strings.t("ASE.Web.Music.SideBar.Album")
        if (path === "/library/songs") return Strings.t("ASE.Web.Music.SideBar.Songs")
        if (path === "/library/music-videos") return Strings.t("ASE.Web.Music.SideBar.MusicVideos")
        if (path.startsWith("/library/made-for-you")) return Strings.t("ASE.Web.Music.MadeForYou")
        if (path.startsWith("/library/all-playlists")) return Strings.t("ASE.Web.Music.AllPlaylists.Pageheader")
        if (path.startsWith("/charts") || path.startsWith("/top-charts")) return Strings.t("FUSE.TopCharts.SectionTitle")
        if (path.startsWith("/replay")) return "Replay"
        if (path.startsWith("/concerts")) return Strings.t("Amuseic.Routes.Concerts")
        if (path.startsWith("/profile")) return Strings.t("Amuseic.Routes.Profile")
        if (path.startsWith("/curator")) return Strings.t("ASE.Web.Music.IXDisplayableKind.brand.one")
        if (path.startsWith("/lyrics")) return Strings.t("ASE.Web.Music.MediaComponents.Lyrics.Header")
        if (path.startsWith("/credits")) return Strings.t("Amuseic.Routes.Credits")
        return "AMuseic"
    }
}
