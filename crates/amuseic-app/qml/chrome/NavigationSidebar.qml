import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import QtQuick.Effects
import QtQuick.Window
import "../singletons"
import "../components"

Rectangle {
    id: root
    property real currentScrollY: 0
    property bool mobileDrawerMode: false
    property bool isAuthenticated: false
    property string userDisplayName: ""
    property string userAvatarUrl: ""
    property string storefront: "us"
    property var pinsList: []
    property var playlistsList: []

    function isFolderExpanded(folderId) {
        if (!folderId) return true
        return !Theme.collapsedPlaylistFolders.includes(folderId)
    }

    function toggleFolderExpanded(folderId) {
        if (!folderId) return
        const collapsed = Theme.collapsedPlaylistFolders
        Theme.collapsedPlaylistFolders = isFolderExpanded(folderId)
            ? collapsed.concat(folderId)
            : collapsed.filter(id => id !== folderId)
    }

    readonly property var sidebarPlaylistRows: {
        const src = Array.isArray(playlistsList) ? playlistsList : []
        const favs = []
        const folders = []
        const rootPlaylists = []
        for (let i = 0; i < src.length; i++) {
            const it = src[i]
            if (!it || !(it.title || "").trim()) continue
            const isFav = !!it.is_favorite_songs
            if (it.is_folder) folders.push(it)
            else if (isFav) favs.push(it)
            else rootPlaylists.push(it)
        }
        const out = []
        function appendFolderTree(folder, depth) {
            const rawKids = Array.isArray(folder.children) ? folder.children : []
            const kids = []
            for (let j = 0; j < rawKids.length; j++) {
                if (rawKids[j] && (rawKids[j].title || "").trim()) kids.push(rawKids[j])
            }
            const exp = isFolderExpanded(folder.id || "")
            out.push({ item: folder, depth: depth, isFav: false, hasChildren: kids.length > 0, expanded: exp })
            if (exp) {
                for (let j = 0; j < kids.length; j++) {
                    const ch = kids[j]
                    if (ch.is_folder) {
                        appendFolderTree(ch, depth + 1)
                    } else {
                        out.push({ item: ch, depth: depth + 1, isFav: !!ch.is_favorite_songs, hasChildren: false, expanded: false })
                    }
                }
            }
        }
        for (let i = 0; i < favs.length; i++) {
            out.push({ item: favs[i], depth: 0, isFav: true, hasChildren: false, expanded: false })
        }
        for (let i = 0; i < folders.length; i++) {
            appendFolderTree(folders[i], 0)
        }
        for (let i = 0; i < rootPlaylists.length; i++) {
            out.push({ item: rootPlaylists[i], depth: 0, isFav: false, hasChildren: false, expanded: false })
        }
        return out
    }
    property string ambientBgColor: ""
    property bool ambientIsDark: false
    property bool accountMenuOpen: false
    property var activeDownloads: []
    property bool downloadsPopoverOpen: false
    property bool librarySyncActive: false
    property string librarySyncStage: ""
    property real librarySyncProgress: 0
    property int librarySyncCompletedSteps: 0
    property int librarySyncTotalSteps: 0
    property string librarySyncError: ""
    property bool syncPopoverOpen: false
    property bool canGoBack: false
    property bool canGoForward: false
    property bool hasLeftTrafficLights: Qt.platform.os === "osx"
    property int topWindowInset: 0
    property bool allowDoubleClickMaximize: false
    property string dockSide: Theme.layoutSidebarDock
    property bool floatingCard: Theme.layoutSidebarFloating
    property int cardRadius: Theme.layoutSidebarRadius

    signal itemActivated()
    signal searchEdited(string term)
    signal signInRequested()
    signal signOutRequested()
    signal openMyProfileRequested()
    signal syncLibraryRequested()
    signal newFolderRequested()
    signal goBackRequested()
    signal goForwardRequested()
    signal settingsRequested()
    signal contextMenuRequested(var payload, real gx, real gy)
    signal tracksDroppedOnPlaylist(string playlistId, string playlistTitle, var tracks)
    signal dragHoverPlaylistChanged(string playlistTitle)

    function extractDraggedTracks(drop) {
        const src = drop ? drop.source : null
        const raw = src ? src.tracks : null
        const out = []
        if (!raw || typeof raw.length !== "number") return out
        for (let i = 0; i < raw.length; i++) {
            if (raw[i]) out.push(raw[i])
        }
        return out
    }

    function canEditPlaylistById(playlistId) {
        if (!playlistId || playlistId.length === 0) return false
        function findIn(list) {
            if (!list || typeof list.length !== "number") return null
            for (let i = 0; i < list.length; i++) {
                const it = list[i]
                if (!it) continue
                if ((it.id || "") === playlistId) return it
                if (it.is_folder && it.children && typeof it.children.length === "number") {
                    const found = findIn(it.children)
                    if (found) return found
                }
            }
            return null
        }
        const found = findIn(root.playlistsList)
        if (!found) return false
        return !found.is_folder && !found.is_favorite_songs && (!!found.can_edit || !!found.has_collaboration)
    }

    function syncStageLabel(st) {
        switch (st) {
        case "playlists": return Strings.t("Amuseic.LibrarySync.StagePlaylists")
        case "made_for_you": return Strings.t("Amuseic.LibrarySync.StageMadeForYou")
        case "recently_added": return Strings.t("Amuseic.LibrarySync.StageRecentlyAdded")
        case "albums": return Strings.t("Amuseic.LibrarySync.StageAlbums")
        case "artists": return Strings.t("Amuseic.LibrarySync.StageArtists")
        case "songs": return Strings.t("Amuseic.LibrarySync.StageSongs")
        case "music_videos": return Strings.t("Amuseic.LibrarySync.StageMusicVideos")
        case "error": return Strings.t("Amuseic.LibrarySync.Error")
        default: return Strings.t("Amuseic.LibrarySync.StageChecking")
        }
    }

    property Item backdropSource: null
    readonly property bool hasAmbientBg: ambientBgColor.length > 0
    // @style-prop NavigationSidebar color
    readonly property color fg: hasAmbientBg ? (ambientIsDark ? "#f2ffffff" : "#e8141417") : Theme.systemPrimary
    // @style-prop "NavigationSidebar > .section-title" color
    readonly property color fgSecondary: hasAmbientBg ? (ambientIsDark ? "#a8ffffff" : "#99141417") : Theme.systemSecondary

    color: "transparent"
    // @style-prop NavigationSidebar opacity
    opacity: 1.0
    radius: (!root.mobileDrawerMode && root.floatingCard) ? root.cardRadius : 0

    // @style NavigationSidebar kind=backdrop keep-radius
    GlassBackdrop {
        anchors.fill: parent
        visible: !root.mobileDrawerMode && root.backdropSource !== null && !Theme.increasedContrast
        sourceItem: root.backdropSource
        live: !root.mobileDrawerMode && root.visible && root.backdropSource !== null && !Theme.increasedContrast
        blurStrength: Theme.effectiveGlassBlurStrength
        saturation: Theme.effectiveGlassSaturation
        downscale: 2.0
        cornerRadius: (!root.mobileDrawerMode && root.floatingCard) ? root.cardRadius : 0
        sourceRect: {
            if (!root.backdropSource) return Qt.rect(0, 0, 1, 1)
            const bw = root.backdropSource.width
            const bh = root.backdropSource.height
            if (bw <= 0 || bh <= 0) return Qt.rect(0, 0, 1, 1)
            const srcOffsetY = root.backdropSource.parent ? root.backdropSource.parent.y : 0
            return Qt.rect(Math.max(0, root.x), Math.max(0, root.y - srcOffsetY), Math.max(1, root.width), Math.max(1, root.height))
        }
    }

    // @style NavigationSidebar gradient keep-radius gradient-radius="(!root.mobileDrawerMode && root.floatingCard) ? root.cardRadius : 0" gradient-visible="!root.mobileDrawerMode" gradient-fallback=Theme.sidebarSurface
    Rectangle {
        anchors.fill: parent
        radius: (!root.mobileDrawerMode && root.floatingCard) ? root.cardRadius : 0
        color: root.mobileDrawerMode ? Theme.pageBg : Theme.sidebarGlassTint(root.ambientBgColor.length > 0, root.ambientIsDark)
        border.width: (!root.mobileDrawerMode && root.floatingCard) ? 1 : 0
        border.color: Theme.navigationBorderColor
    }

    Rectangle {
        visible: !root.mobileDrawerMode && !root.floatingCard
        x: root.dockSide === "right" ? 0 : (parent.width - 1)
        y: 0
        width: 1
        height: parent.height
        color: Theme.navigationBorderColor
    }

    MouseArea {
        anchors.fill: parent
        acceptedButtons: Qt.AllButtons
        hoverEnabled: true
    }
    WheelHandler {
        acceptedDevices: PointerDevice.AllDevices
        onWheel: (wheel) => { wheel.accepted = true }
    }

    ColumnLayout {
        anchors.fill: parent
        spacing: 0

        Item {
            Layout.fillWidth: true
            Layout.topMargin: root.mobileDrawerMode ? 0 : root.topWindowInset
            Layout.preferredHeight: root.mobileDrawerMode ? 56 : ((root.hasLeftTrafficLights && root.dockSide !== "right") ? 52 : 48)

            DragHandler {
                enabled: !root.mobileDrawerMode
                target: null
                onActiveChanged: if (active && root.Window.window) root.Window.window.startSystemMove()
            }

            TapHandler {
                enabled: !root.mobileDrawerMode && root.allowDoubleClickMaximize
                onDoubleTapped: {
                    if (!root.Window.window) return
                    if (root.Window.window.visibility === Window.Maximized) root.Window.window.showNormal()
                    else root.Window.window.showMaximized()
                }
            }

            RowLayout {
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.leftMargin: root.mobileDrawerMode ? 16 : ((root.hasLeftTrafficLights && root.dockSide !== "right") ? 92 : 16)
                anchors.rightMargin: 12
                anchors.verticalCenter: parent.verticalCenter
                spacing: 6

                Rectangle {
                    visible: !root.mobileDrawerMode
                    width: 30
                    height: 30
                    radius: 15
                    color: root.canGoBack
                        ? (sbBackMouse.pressed ? Theme.systemQuaternary : (sbBackMouse.containsMouse ? Theme.systemQuinary : "transparent"))
                        : "transparent"
                    opacity: root.canGoBack ? 1.0 : 0.3
                    scale: (root.canGoBack && sbBackMouse.pressed) ? 0.9 : 1.0
                    Behavior on scale {
                        enabled: !Theme.reducedMotion
                        SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
                    }

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 14
                        height: 14
                        iconWidth: 14
                        iconHeight: 8
                        rotation: 90
                        source: "qrc:/icons/ui/chevron-down.svg"
                        iconColor: root.fg
                    }

                    MouseArea {
                        id: sbBackMouse
                        anchors.fill: parent
                        enabled: root.canGoBack
                        hoverEnabled: root.canGoBack
                        onClicked: root.goBackRequested()
                    }
                }

                Rectangle {
                    visible: !root.mobileDrawerMode
                    width: 30
                    height: 30
                    radius: 15
                    color: root.canGoForward
                        ? (sbFwdMouse.pressed ? Theme.systemQuaternary : (sbFwdMouse.containsMouse ? Theme.systemQuinary : "transparent"))
                        : "transparent"
                    opacity: root.canGoForward ? 1.0 : 0.3
                    scale: (root.canGoForward && sbFwdMouse.pressed) ? 0.9 : 1.0
                    Behavior on scale {
                        enabled: !Theme.reducedMotion
                        SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
                    }

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 14
                        height: 14
                        iconWidth: 14
                        iconHeight: 8
                        rotation: -90
                        source: "qrc:/icons/ui/chevron-down.svg"
                        iconColor: root.fg
                    }

                    MouseArea {
                        id: sbFwdMouse
                        anchors.fill: parent
                        enabled: root.canGoForward
                        hoverEnabled: root.canGoForward
                        onClicked: root.goForwardRequested()
                    }
                }

                SvgIcon {
                    visible: root.mobileDrawerMode
                    iconWidth: 104
                    iconHeight: 20
                    width: 104
                    height: 20
                    source: "qrc:/icons/brand/apple-music-logo.svg"
                    iconColor: root.fg
                }

                Item { Layout.fillWidth: true }
            }
        }

        Flickable {
            id: navFlick
            Layout.fillWidth: true
            Layout.fillHeight: true
            contentHeight: navColumn.implicitHeight + 20
            clip: true

            ColumnLayout {
                id: navColumn
                width: parent.width
                spacing: 2

                NavRow {
                    label: Strings.t("ASE.Web.Music.Search.Pageheader")
                    iconSource: "qrc:/icons/nav/search.svg"
                    routePath: "/search"
                }

                NavRow {
                    label: Strings.t("ASE.Web.Music.Home.Pageheader")
                    iconSource: "qrc:/icons/nav/home.svg"
                    routePath: "/home"
                }
                NavRow {
                    label: Strings.t("ASE.Web.Music.New.Pageheader")
                    iconSource: "qrc:/icons/nav/new.svg"
                    routePath: "/new"
                }
                NavRow {
                    label: Strings.t("ASE.Web.Music.Radio.Pageheader")
                    iconSource: "qrc:/icons/nav/radio.svg"
                    routePath: "/radio"
                }
                NavRow {
                    label: Strings.t("Amuseic.Routes.Concerts")
                    iconSource: "qrc:/icons/nav/concerts.svg"
                    routePath: "/concerts"
                }

                SectionHeader {
                    visible: root.isAuthenticated
                    label: Strings.t("ASE.Web.Music.Your.Library")
                }
                ColumnLayout {
                    id: librarySectionsCol
                    Layout.fillWidth: true
                    spacing: 2
                    property string dragFromKey: ""
                    property string dragTargetKey: ""
                    property bool dragInsertAfter: false

                    readonly property var librarySectionMeta: ({
                        "recently_added": { label: Strings.t("ASE.Web.Music.SideBar.RecentlyAdded"), icon: "qrc:/icons/library/recently-added.svg", route: "/library/recently-added", requiresAuth: true },
                        "artists": { label: Strings.t("ASE.Web.Music.SideBar.Artists"), icon: "qrc:/icons/library/artists.svg", route: "/library/artist/all", requiresAuth: true },
                        "albums": { label: Strings.t("ASE.Web.Music.SideBar.Album"), icon: "qrc:/icons/library/albums.svg", route: "/library/albums", requiresAuth: true },
                        "songs": { label: Strings.t("ASE.Web.Music.SideBar.Songs"), icon: "qrc:/icons/library/songs.svg", route: "/library/songs", requiresAuth: true },
                        "downloaded": { label: Strings.t("Amuseic.Offline.Downloaded"), icon: "qrc:/icons/library/downloads.svg", route: "/library/downloaded", requiresAuth: false },
                        "music_videos": { label: Strings.t("ASE.Web.Music.SideBar.MusicVideos"), icon: "qrc:/icons/library/music-videos.svg", route: "/library/music-videos", requiresAuth: true },
                        "made_for_you": { label: Strings.t("ASE.Web.Music.MadeForYou"), icon: "qrc:/icons/library/made-for-you.svg", route: "/library/made-for-you", requiresAuth: true },
                        "composers": { label: Strings.t("Amuseic.Library.Composers"), icon: "qrc:/icons/library/composers.svg", route: "/library/composers", requiresAuth: true },
                        "genres": { label: Strings.t("Amuseic.Library.Genres"), icon: "qrc:/icons/library/genres.svg", route: "/library/genres", requiresAuth: true },
                        "compilations": { label: Strings.t("Amuseic.Library.Compilations"), icon: "qrc:/icons/library/compilations.svg", route: "/library/compilations", requiresAuth: true },
                        "tv_and_movies": { label: Strings.t("Amuseic.Library.TvAndMovies"), icon: "qrc:/icons/library/tv-movies.svg", route: "/library/tv-and-movies", requiresAuth: true }
                    })

                    function updateLibraryDrag(fromKey, globalY) {
                        dragFromKey = fromKey
                        const localY = librarySectionsCol.mapFromGlobal(0, globalY).y
                        let bestKey = ""
                        let bestAfter = false
                        for (let i = 0; i < librarySectionsRepeater.count; i++) {
                            const item = librarySectionsRepeater.itemAt(i)
                            if (!item || !item.visible) continue
                            const mid = item.y + item.height * 0.5
                            if (localY < mid) {
                                bestKey = item.reorderKey
                                bestAfter = false
                                break
                            }
                            bestKey = item.reorderKey
                            bestAfter = true
                        }
                        dragTargetKey = bestKey
                        dragInsertAfter = bestAfter
                    }

                    function finishLibraryDrag(commit) {
                        if (commit && dragFromKey.length > 0 && dragTargetKey.length > 0 && dragFromKey !== dragTargetKey) {
                            Theme.moveLibrarySection(dragFromKey, dragTargetKey, dragInsertAfter)
                        }
                        dragFromKey = ""
                        dragTargetKey = ""
                        dragInsertAfter = false
                    }

                    Repeater {
                        id: librarySectionsRepeater
                        model: {
                            const _order = Theme.librarySectionOrder
                            const _vis = Theme.libraryVisibleSections
                            const ordered = Theme.normalizedLibrarySectionOrder()
                            const out = []
                            for (let i = 0; i < ordered.length; i++) {
                                const k = ordered[i]
                                const m = librarySectionsCol.librarySectionMeta[k]
                                if (!m) continue
                                if (m.requiresAuth && !root.isAuthenticated) continue
                                if (!Theme.isLibrarySectionVisible(k)) continue
                                out.push({ key: k, label: m.label, icon: m.icon, route: m.route })
                            }
                            return out
                        }
                        delegate: NavRow {
                            required property var modelData
                            label: modelData.label
                            iconSource: modelData.icon
                            routePath: modelData.route
                            reorderKey: modelData.key
                            isReorderDragging: librarySectionsCol.dragFromKey === modelData.key
                            showDropLineBefore: librarySectionsCol.dragFromKey.length > 0 && librarySectionsCol.dragTargetKey === modelData.key && !librarySectionsCol.dragInsertAfter && librarySectionsCol.dragFromKey !== modelData.key
                            showDropLineAfter: librarySectionsCol.dragFromKey.length > 0 && librarySectionsCol.dragTargetKey === modelData.key && librarySectionsCol.dragInsertAfter && librarySectionsCol.dragFromKey !== modelData.key
                            onReorderDragMoved: (k, gy) => librarySectionsCol.updateLibraryDrag(k, gy)
                            onReorderDragEnded: (k, commit) => librarySectionsCol.finishLibraryDrag(commit)
                        }
                    }
                }

                SectionHeader {
                    visible: root.isAuthenticated && root.pinsList.length > 0
                    label: Strings.t("ASE.Web.Music.SideBar.Pins")
                }
                Repeater {
                    model: root.isAuthenticated ? root.pinsList : []
                    delegate: Item {
                        id: pinSlot
                        required property var modelData
                        readonly property bool isSelected: Router.currentPath === (modelData.route_path || "")
                        readonly property bool canDropTracks: root.canEditPlaylistById(modelData.id || "")
                        Layout.fillWidth: true
                        Layout.preferredHeight: Theme.navItemHeight

                        Rectangle {
                            anchors.fill: parent
                            anchors.leftMargin: 12
                            anchors.rightMargin: 12
                            radius: Theme.radiusSm + 2
                            color: pinDropArea.containsDrag
                                ? Qt.rgba(Theme.accentColor.r, Theme.accentColor.g, Theme.accentColor.b, root.ambientIsDark ? 0.24 : 0.16)
                                : (isSelected
                                    ? (root.ambientIsDark ? "#1affffff" : Theme.navSidebarSelectedState)
                                    : (pinRowMouse.containsMouse || pinMoreMouse.containsMouse ? Theme.systemQuinary : "transparent"))
                            border.width: pinDropArea.containsDrag ? 1.5 : 0
                            border.color: Theme.accentColor
                            scale: pinRowMouse.pressed ? 0.98 : 1.0
                            Behavior on scale {
                                enabled: !Theme.reducedMotion
                                SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
                            }
                            Behavior on color { ColorAnimation { duration: 100 } }

                            RowLayout {
                                anchors.fill: parent
                                anchors.leftMargin: 10
                                anchors.rightMargin: 8
                                spacing: 10

                                ArtworkImage {
                                    Layout.preferredWidth: 22
                                    Layout.preferredHeight: 22
                                    width: 22
                                    height: 22
                                    cornerRadius: 4
                                    sourceUrl: modelData.artwork_url || ""
                                    visible: (modelData.artwork_url || "").length > 0
                                }

                                SvgIcon {
                                    visible: (modelData.artwork_url || "").length === 0
                                    Layout.preferredWidth: 20
                                    Layout.preferredHeight: 20
                                    width: 20
                                    height: 20
                                    iconWidth: 20
                                    iconHeight: 20
                                    source: "qrc:/icons/actions/pin.svg"
                                    iconColor: Theme.accentColor
                                }

                                Text {
                                    Layout.fillWidth: true
                                    text: modelData.title || ""
                                    elide: Text.ElideRight
                                    font.family: Typography.fontFamily
                                    font.pixelSize: Typography.bodySize
                                    font.weight: isSelected ? Font.DemiBold : Font.Normal
                                    color: root.fg
                                }

                                Item {
                                    id: pinMoreBtn
                                    visible: pinRowMouse.containsMouse || pinMoreMouse.containsMouse
                                    Layout.preferredWidth: 22
                                    Layout.preferredHeight: 22

                                    SvgIcon {
                                        anchors.centerIn: parent
                                        width: 16
                                        height: 16
                                        iconWidth: 16
                                        iconHeight: 16
                                        source: "qrc:/icons/actions/more.svg"
                                        iconColor: pinMoreMouse.containsMouse ? root.fg : Theme.systemSecondary
                                    }

                                    MouseArea {
                                        id: pinMoreMouse
                                        anchors.fill: parent
                                        hoverEnabled: true
                                        onClicked: {
                                            const pt = pinMoreBtn.mapToGlobal(pinMoreBtn.width, pinMoreBtn.height)
                                            const payload = Object.assign({}, modelData, { is_pin_context: true })
                                            root.contextMenuRequested(payload, pt.x, pt.y)
                                        }
                                    }
                                }
                            }

                            MouseArea {
                                id: pinRowMouse
                                anchors.fill: parent
                                anchors.rightMargin: 24
                                hoverEnabled: true
                                acceptedButtons: Qt.LeftButton | Qt.RightButton
                                onClicked: (mouse) => {
                                    if (mouse.button === Qt.RightButton) {
                                        const pt = pinRowMouse.mapToGlobal(mouse.x, mouse.y)
                                        const payload = Object.assign({}, modelData, { is_pin_context: true })
                                        root.contextMenuRequested(payload, pt.x, pt.y)
                                        return
                                    }
                                    if (modelData.route_path) {
                                        root.accountMenuOpen = false
                                        Router.switchRoot(modelData.route_path)
                                        root.itemActivated()
                                    }
                                }
                            }

                            DropArea {
                                id: pinDropArea
                                anchors.fill: parent
                                z: 5
                                enabled: pinSlot.canDropTracks && (modelData.id || "").length > 0
                                keys: ["amuseic-tracks"]
                                onEntered: (drag) => {
                                    drag.accepted = true
                                    root.dragHoverPlaylistChanged(modelData.title || "")
                                }
                                onExited: root.dragHoverPlaylistChanged("")
                                onDropped: (drop) => {
                                    root.dragHoverPlaylistChanged("")
                                    const list = root.extractDraggedTracks(drop)
                                    if (list.length > 0) {
                                        drop.accept()
                                        root.tracksDroppedOnPlaylist(modelData.id || "", modelData.title || "", list)
                                    }
                                }
                            }
                        }
                    }
                }

                RowLayout {
                    visible: root.isAuthenticated
                    Layout.fillWidth: true
                    Layout.rightMargin: 12
                    spacing: 4

                    SectionHeader {
                        Layout.fillWidth: true
                        label: Strings.t("ASE.Web.Music.Library.Playlists")
                    }

                    Rectangle {
                        Layout.preferredWidth: 22
                        Layout.preferredHeight: 22
                        Layout.alignment: Qt.AlignBottom
                        Layout.bottomMargin: 1
                        radius: 6
                        color: newFolderBtnM.containsMouse ? Theme.systemQuinary : "transparent"

                        SvgIcon {
                            anchors.centerIn: parent
                            width: 13
                            height: 13
                            iconWidth: 13
                            iconHeight: 13
                            source: "qrc:/icons/library/folder.svg"
                            iconColor: newFolderBtnM.containsMouse ? root.fg : Theme.systemSecondary
                        }

                        MouseArea {
                            id: newFolderBtnM
                            anchors.fill: parent
                            hoverEnabled: true
                            onClicked: root.newFolderRequested()
                        }
                    }
                }
                NavRow {
                    visible: root.isAuthenticated
                    label: Strings.t("ASE.Web.Music.AllPlaylists.Pageheader")
                    iconSource: "qrc:/icons/library/playlists.svg"
                    routePath: "/library/all-playlists/"
                }

                Repeater {
                    model: root.isAuthenticated ? root.sidebarPlaylistRows : []
                    delegate: Item {
                        id: playlistSlot
                        required property var modelData
                        readonly property var itemObj: modelData.item || ({})
                        readonly property bool inWindow: navFlick.height <= 0
                            || (y + height >= navFlick.contentY - height * 2
                                && y <= navFlick.contentY + navFlick.height + height * 2)
                        Layout.fillWidth: true
                        Layout.preferredHeight: root.mobileDrawerMode ? Theme.navItemHeightMobile : Theme.navItemHeight

                        Loader {
                            anchors.fill: parent
                            active: playlistSlot.inWindow
                            sourceComponent: Component {
                                NavRow {
                                    label: playlistSlot.itemObj.title || Strings.t("ASE.Web.Music.IXDisplayableKind.playlist.one")
                                    indentLevel: playlistSlot.modelData.depth || 0
                                    isFolder: !!playlistSlot.itemObj.is_folder
                                    hasChildren: !!playlistSlot.modelData.hasChildren
                                    isExpanded: !!playlistSlot.modelData.expanded
                                    artworkUrl: (!playlistSlot.itemObj.is_folder && !playlistSlot.modelData.isFav) ? (playlistSlot.itemObj.artwork_url || "") : ""
                                    iconSource: playlistSlot.itemObj.is_folder
                                        ? "qrc:/icons/library/folder.svg"
                                        : (playlistSlot.modelData.isFav ? "qrc:/icons/actions/favorite.svg" : "qrc:/icons/library/playlists.svg")
                                    routePath: playlistSlot.itemObj.route_path || "/library/all-playlists/"
                                    hasCollaboration: !playlistSlot.itemObj.is_folder && !!playlistSlot.itemObj.has_collaboration
                                    dropPlaylistId: playlistSlot.itemObj.id || ""
                                    canDropTracks: !playlistSlot.itemObj.is_folder
                                        && !playlistSlot.modelData.isFav
                                        && !playlistSlot.itemObj.is_favorite_songs
                                        && (!!playlistSlot.itemObj.can_edit || !!playlistSlot.itemObj.has_collaboration)
                                    onToggleExpand: root.toggleFolderExpanded(playlistSlot.itemObj.id || "")
                                    contextPayload: playlistSlot.itemObj.is_folder ? null : {
                                        id: playlistSlot.itemObj.id || "",
                                        kind: "library-playlists",
                                        title: playlistSlot.itemObj.title || Strings.t("ASE.Web.Music.IXDisplayableKind.playlist.one"),
                                        description: playlistSlot.itemObj.description || "",
                                        route_path: playlistSlot.itemObj.route_path || "",
                                        in_library: true,
                                        can_edit: !!playlistSlot.itemObj.can_edit,
                                        is_public: !!playlistSlot.itemObj.is_public,
                                        has_collaboration: !!playlistSlot.itemObj.has_collaboration
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Rectangle {
            visible: root.isAuthenticated && root.accountMenuOpen
            Layout.fillWidth: true
            Layout.leftMargin: 12
            Layout.rightMargin: 12
            Layout.bottomMargin: 6
            Layout.preferredHeight: accMenuCol.implicitHeight + 12
            radius: Theme.radiusMd
            color: Theme.isDark ? "#f226262b" : "#ffffff"
            border.width: 1
            border.color: Theme.glassMaterialInnerStroke

            ColumnLayout {
                id: accMenuCol
                anchors.fill: parent
                anchors.margins: 6
                spacing: 2

                Rectangle {
                    Layout.fillWidth: true
                    height: 30
                    radius: Theme.radiusSm
                    color: viewProfileRowMouse.containsMouse ? Theme.systemQuinary : "transparent"

                    Text {
                        anchors.verticalCenter: parent.verticalCenter
                        anchors.left: parent.left
                        anchors.leftMargin: 10
                        text: Strings.t("Amuseic.Routes.Profile")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        font.weight: Font.Medium
                        color: Theme.systemPrimary
                    }

                    MouseArea {
                        id: viewProfileRowMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: {
                            root.accountMenuOpen = false
                            root.openMyProfileRequested()
                        }
                    }
                }

                Rectangle {
                    Layout.fillWidth: true
                    height: 30
                    radius: Theme.radiusSm
                    color: syncLibraryRowMouse.containsMouse ? Theme.systemQuinary : "transparent"

                    Text {
                        anchors.verticalCenter: parent.verticalCenter
                        anchors.left: parent.left
                        anchors.leftMargin: 10
                        text: Strings.t("Amuseic.LibrarySync.SyncNow")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        font.weight: Font.Medium
                        color: Theme.systemPrimary
                    }

                    MouseArea {
                        id: syncLibraryRowMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: {
                            root.accountMenuOpen = false
                            root.syncLibraryRequested()
                        }
                    }
                }

                Rectangle {
                    Layout.fillWidth: true
                    height: 30
                    radius: Theme.radiusSm
                    color: signOutRowMouse.containsMouse ? Theme.systemQuinary : "transparent"

                    Text {
                        anchors.verticalCenter: parent.verticalCenter
                        anchors.left: parent.left
                        anchors.leftMargin: 10
                        text: Strings.t("ASE.Web.Platform.Shared.AccountMenu.SignOut")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        font.weight: Font.Medium
                        color: Theme.destructiveColor
                    }

                    MouseArea {
                        id: signOutRowMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: {
                            root.accountMenuOpen = false
                            root.signOutRequested()
                        }
                    }
                }
            }
        }

        // Expandable Downloading Activity Popover (above Downloading bar & account name)
        Rectangle {
            visible: root.downloadsPopoverOpen && root.activeDownloads.length > 0
            Layout.fillWidth: true
            Layout.leftMargin: 10
            Layout.rightMargin: 10
            Layout.bottomMargin: 6
            Layout.preferredHeight: Math.min(220, dlPopoverCol.implicitHeight + 16)
            radius: Theme.radiusMd
            color: Theme.isDark ? "#f02c2c2e" : "#f7ffffff"
            border.width: 1
            border.color: Theme.navigationBorderColor

            ColumnLayout {
                id: dlPopoverCol
                anchors.fill: parent
                anchors.margins: 8
                spacing: 6

                RowLayout {
                    Layout.fillWidth: true
                    spacing: 6

                    Text {
                        Layout.fillWidth: true
                        text: Strings.t("Amuseic.Offline.DownloadsActivityTitle")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        font.weight: Font.DemiBold
                        color: Theme.systemSecondary
                    }

                    Text {
                        text: String(root.activeDownloads.length)
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        font.weight: Font.DemiBold
                        color: Theme.accentColor
                    }
                }

                Flickable {
                    Layout.fillWidth: true
                    Layout.preferredHeight: Math.min(176, dlItemsCol.implicitHeight)
                    contentHeight: dlItemsCol.implicitHeight
                    clip: true

                    ColumnLayout {
                        id: dlItemsCol
                        width: parent.width
                        spacing: 6

                        Repeater {
                            model: root.activeDownloads
                            delegate: RowLayout {
                                required property var modelData
                                Layout.fillWidth: true
                                spacing: 8

                                ArtworkImage {
                                    Layout.preferredWidth: 30
                                    Layout.preferredHeight: 30
                                    cornerRadius: 4
                                    sourceUrl: modelData.artwork_url || ""
                                }

                                ColumnLayout {
                                    Layout.fillWidth: true
                                    spacing: 2

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.title || ""
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: 12
                                        font.weight: Font.Medium
                                        color: Theme.systemPrimary
                                    }

                                    RowLayout {
                                        Layout.fillWidth: true
                                        spacing: 6

                                        Text {
                                            Layout.fillWidth: true
                                            text: {
                                                const st = modelData.stage || "downloading"
                                                if (st === "resolving") return Strings.t("Amuseic.Offline.StageResolving")
                                                if (st === "encrypting") return Strings.t("Amuseic.Offline.StageEncrypting")
                                                return Strings.t("Amuseic.Offline.StageDownloading")
                                            }
                                            elide: Text.ElideRight
                                            font.family: Typography.fontFamily
                                            font.pixelSize: 10
                                            color: Theme.systemSecondary
                                        }

                                        Text {
                                            text: Math.round((Number(modelData.progress) || 0) * 100) + "%"
                                            font.family: Typography.fontFamily
                                            font.pixelSize: 10
                                            font.weight: Font.Medium
                                            color: Theme.systemSecondary
                                        }
                                    }

                                    Rectangle {
                                        Layout.fillWidth: true
                                        Layout.preferredHeight: 3
                                        radius: 1.5
                                        color: Theme.isDark ? "#24ffffff" : "#18000000"

                                        Rectangle {
                                            anchors.left: parent.left
                                            anchors.top: parent.top
                                            anchors.bottom: parent.bottom
                                            width: Math.max(6, parent.width * Math.max(0, Math.min(1, Number(modelData.progress) || 0)))
                                            radius: 1.5
                                            color: Theme.accentColor
                                            Behavior on width {
                                                NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Apple Music macOS-style Downloading status bar directly above the Account row
        Item {
            id: dlStatusBar
            visible: root.activeDownloads.length > 0
            Layout.fillWidth: true
            Layout.preferredHeight: 46

            readonly property real avgProgress: {
                const list = root.activeDownloads || []
                if (list.length === 0) return 0
                let sum = 0
                for (let i = 0; i < list.length; i++) sum += (Number(list[i].progress) || 0)
                return sum / list.length
            }

            Rectangle {
                anchors.top: parent.top
                anchors.left: parent.left
                anchors.right: parent.right
                height: 1
                color: Theme.navigationBorderColor
            }

            Rectangle {
                anchors.fill: parent
                anchors.leftMargin: 10
                anchors.rightMargin: 10
                anchors.topMargin: 5
                anchors.bottomMargin: 5
                radius: Theme.radiusSm + 2
                color: dlBarMouse.pressed ? Theme.systemQuaternary : (dlBarMouse.containsMouse ? Theme.systemQuinary : "transparent")

                ColumnLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 8
                    anchors.rightMargin: 8
                    anchors.topMargin: 4
                    anchors.bottomMargin: 4
                    spacing: 4

                    RowLayout {
                        Layout.fillWidth: true
                        spacing: 7

                        SvgIcon {
                            width: 14
                            height: 14
                            iconWidth: 14
                            iconHeight: 14
                            source: "qrc:/icons/status/downloading.svg"
                            iconColor: Theme.accentColor
                        }

                        Text {
                            Layout.fillWidth: true
                            text: {
                                const n = root.activeDownloads.length
                                const first = n > 0 ? (root.activeDownloads[0].title || "") : ""
                                return n === 1
                                    ? (Strings.t("Amuseic.Offline.Downloading") + " " + first)
                                    : (Strings.t("Amuseic.Offline.Downloading") + " (" + n + ")")
                            }
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: 12
                            font.weight: Font.Medium
                            color: root.fg
                        }

                        SvgIcon {
                            width: 11
                            height: 11
                            iconWidth: 10
                            iconHeight: 6
                            rotation: root.downloadsPopoverOpen ? 180 : 0
                            Behavior on rotation {
                                enabled: !Theme.reducedMotion
                                SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
                            }
                            source: "qrc:/icons/ui/chevron-down.svg"
                            iconColor: Theme.systemSecondary
                        }
                    }

                    Rectangle {
                        Layout.fillWidth: true
                        Layout.preferredHeight: 3
                        radius: 1.5
                        color: Theme.isDark ? "#24ffffff" : "#18000000"

                        Rectangle {
                            anchors.left: parent.left
                            anchors.top: parent.top
                            anchors.bottom: parent.bottom
                            width: Math.max(8, parent.width * Math.max(0, Math.min(1, dlStatusBar.avgProgress)))
                            radius: 1.5
                            color: Theme.accentColor
                            Behavior on width {
                                NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                            }
                        }
                    }
                }

                MouseArea {
                    id: dlBarMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    onClicked: {
                        root.accountMenuOpen = false
                        root.syncPopoverOpen = false
                        root.downloadsPopoverOpen = !root.downloadsPopoverOpen
                    }
                }
            }
        }

        Rectangle {
            visible: root.syncPopoverOpen && root.librarySyncActive
            Layout.fillWidth: true
            Layout.leftMargin: 10
            Layout.rightMargin: 10
            Layout.bottomMargin: 6
            Layout.preferredHeight: syncPopoverCol.implicitHeight + 16
            radius: Theme.radiusMd
            color: Theme.isDark ? "#f02c2c2e" : "#f7ffffff"
            border.width: 1
            border.color: Theme.navigationBorderColor

            ColumnLayout {
                id: syncPopoverCol
                anchors.fill: parent
                anchors.margins: 8
                spacing: 6

                RowLayout {
                    Layout.fillWidth: true
                    spacing: 6

                    Text {
                        Layout.fillWidth: true
                        text: Strings.t("Amuseic.LibrarySync.ActivityTitle")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        font.weight: Font.DemiBold
                        color: Theme.systemPrimary
                        elide: Text.ElideRight
                    }

                    Text {
                        visible: root.librarySyncTotalSteps > 0
                        text: root.librarySyncCompletedSteps + "/" + root.librarySyncTotalSteps
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption2Size
                        font.weight: Font.Medium
                        color: Theme.systemSecondary
                    }
                }

                RowLayout {
                    Layout.fillWidth: true
                    spacing: 6

                    Text {
                        Layout.fillWidth: true
                        text: root.syncStageLabel(root.librarySyncStage)
                        font.family: Typography.fontFamily
                        font.pixelSize: 12
                        color: Theme.systemSecondary
                        elide: Text.ElideRight
                    }

                    Text {
                        text: Math.round(Math.max(0, Math.min(1, root.librarySyncProgress)) * 100) + "%"
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption2Size
                        font.weight: Font.Medium
                        color: Theme.systemSecondary
                    }
                }

                Rectangle {
                    Layout.fillWidth: true
                    Layout.preferredHeight: 3
                    radius: 1.5
                    color: Theme.isDark ? "#24ffffff" : "#18000000"

                    Rectangle {
                        anchors.left: parent.left
                        anchors.top: parent.top
                        anchors.bottom: parent.bottom
                        width: Math.max(8, parent.width * Math.max(0, Math.min(1, root.librarySyncProgress)))
                        radius: 1.5
                        color: Theme.accentColor
                        Behavior on width {
                            NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                        }
                    }
                }

                Text {
                    visible: root.librarySyncError.length > 0
                    Layout.fillWidth: true
                    text: root.librarySyncError
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.caption2Size
                    color: Theme.destructiveColor
                    wrapMode: Text.Wrap
                    maximumLineCount: 2
                    elide: Text.ElideRight
                }
            }
        }

        Item {
            id: librarySyncStatusBar
            visible: root.librarySyncActive
            Layout.fillWidth: true
            Layout.preferredHeight: 46

            Rectangle {
                anchors.top: parent.top
                anchors.left: parent.left
                anchors.right: parent.right
                height: 1
                color: Theme.navigationBorderColor
            }

            Rectangle {
                anchors.fill: parent
                anchors.leftMargin: 10
                anchors.rightMargin: 10
                anchors.topMargin: 5
                anchors.bottomMargin: 5
                radius: Theme.radiusSm + 2
                color: syncBarMouse.pressed ? Theme.systemQuaternary : (syncBarMouse.containsMouse ? Theme.systemQuinary : "transparent")

                ColumnLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 8
                    anchors.rightMargin: 8
                    anchors.topMargin: 4
                    anchors.bottomMargin: 4
                    spacing: 4

                    RowLayout {
                        Layout.fillWidth: true
                        spacing: 7

                        SvgIcon {
                            width: 14
                            height: 14
                            iconWidth: 14
                            iconHeight: 14
                            source: "qrc:/icons/actions/refresh.svg"
                            iconColor: Theme.accentColor
                        }

                        Text {
                            Layout.fillWidth: true
                            text: Strings.t("Amuseic.LibrarySync.Updating")
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: 12
                            font.weight: Font.Medium
                            color: root.fg
                        }

                        SvgIcon {
                            width: 11
                            height: 11
                            iconWidth: 10
                            iconHeight: 6
                            rotation: root.syncPopoverOpen ? 180 : 0
                            Behavior on rotation {
                                enabled: !Theme.reducedMotion
                                SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
                            }
                            source: "qrc:/icons/ui/chevron-down.svg"
                            iconColor: Theme.systemSecondary
                        }
                    }

                    Rectangle {
                        Layout.fillWidth: true
                        Layout.preferredHeight: 3
                        radius: 1.5
                        color: Theme.isDark ? "#24ffffff" : "#18000000"

                        Rectangle {
                            anchors.left: parent.left
                            anchors.top: parent.top
                            anchors.bottom: parent.bottom
                            width: Math.max(8, parent.width * Math.max(0, Math.min(1, root.librarySyncProgress)))
                            radius: 1.5
                            color: Theme.accentColor
                            Behavior on width {
                                NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                            }
                        }
                    }
                }

                MouseArea {
                    id: syncBarMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    onClicked: {
                        root.accountMenuOpen = false
                        root.downloadsPopoverOpen = false
                        root.syncPopoverOpen = !root.syncPopoverOpen
                    }
                }
            }
        }

        Item {
            Layout.fillWidth: true
            Layout.preferredHeight: 52

            Rectangle {
                anchors.top: parent.top
                anchors.left: parent.left
                anchors.right: parent.right
                height: 1
                color: Theme.navigationBorderColor
            }

            RowLayout {
                anchors.fill: parent
                anchors.leftMargin: 12
                anchors.rightMargin: 12
                anchors.topMargin: 8
                anchors.bottomMargin: 8
                spacing: 6

                Rectangle {
                    Layout.fillWidth: true
                    Layout.preferredHeight: 34
                    radius: Theme.radiusSm + 2
                    color: signInMouse.pressed ? Theme.systemQuaternary : (signInMouse.containsMouse ? Theme.systemQuinary : "transparent")
                    scale: signInMouse.pressed ? 0.98 : 1.0
                    Behavior on scale {
                        enabled: !Theme.reducedMotion
                        SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
                    }

                    RowLayout {
                        anchors.fill: parent
                        anchors.leftMargin: 6
                        anchors.rightMargin: 6
                        spacing: 9

                        ArtworkImage {
                            visible: root.isAuthenticated && root.userAvatarUrl.length > 0
                            Layout.preferredWidth: 24
                            Layout.preferredHeight: 24
                            circular: true
                            sourceUrl: root.userAvatarUrl
                        }

                        SvgIcon {
                            visible: !(root.isAuthenticated && root.userAvatarUrl.length > 0)
                            iconWidth: 20
                            iconHeight: 20
                            Layout.preferredWidth: 20
                            Layout.preferredHeight: 20
                            source: "qrc:/icons/nav/account.svg"
                            iconColor: root.isAuthenticated ? Theme.accentColor : root.fg
                        }

                        Text {
                            Layout.fillWidth: true
                            text: root.isAuthenticated
                                ? (root.userDisplayName.length > 0 ? root.userDisplayName : "Apple Account")
                                : Strings.t("ASE.Web.Platform.Shared.AX.SignIn")
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.bodySize
                            font.weight: root.isAuthenticated ? Font.DemiBold : Font.Normal
                            color: root.fg
                        }

                        Text {
                            visible: root.isAuthenticated
                            text: root.storefront.toUpperCase()
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.caption1Size
                            font.weight: Font.Bold
                            color: root.fgSecondary
                        }

                        SvgIcon {
                            visible: root.isAuthenticated
                            width: 12
                            height: 12
                            iconWidth: 11
                            iconHeight: 7
                            rotation: root.accountMenuOpen ? 180 : 0
                            Behavior on rotation {
                                enabled: !Theme.reducedMotion
                                SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
                            }
                            source: "qrc:/icons/ui/chevron-down.svg"
                            iconColor: root.fgSecondary
                        }
                    }

                    MouseArea {
                        id: signInMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: {
                            if (root.isAuthenticated) {
                                root.syncPopoverOpen = false
                                root.downloadsPopoverOpen = false
                                root.accountMenuOpen = !root.accountMenuOpen
                            } else {
                                root.signInRequested()
                            }
                        }
                    }
                }

                Rectangle {
                    Layout.preferredWidth: 34
                    Layout.preferredHeight: 34
                    radius: Theme.radiusSm + 2
                    color: settingsBtnMouse.pressed ? Theme.systemQuaternary : (settingsBtnMouse.containsMouse ? Theme.systemQuinary : "transparent")
                    scale: settingsBtnMouse.pressed ? 0.9 : 1.0
                    Behavior on scale {
                        enabled: !Theme.reducedMotion
                        SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
                    }

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 18
                        height: 18
                        iconWidth: 18
                        iconHeight: 18
                        source: "qrc:/icons/nav/settings.svg"
                        iconColor: root.fgSecondary
                    }

                    MouseArea {
                        id: settingsBtnMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: {
                            root.accountMenuOpen = false
                            root.settingsRequested()
                        }
                    }
                }

            }
        }
    }

    component SectionHeader: Item {
        property string label: ""
        Layout.fillWidth: true
        Layout.preferredHeight: 30
        Layout.topMargin: 12

        // @style "NavigationSidebar > .section-title" kind=text font-size letter-spacing transform
        Text {
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.leftMargin: 22
            anchors.rightMargin: 16
            anchors.bottom: parent.bottom
            anchors.bottomMargin: 4
            text: label
            font.family: Typography.fontFamily
            font.pixelSize: Typography.subheadSize
            font.weight: Font.DemiBold
            color: root.fgSecondary
            elide: Text.ElideRight
        }
    }

    component NavRow: Item {
        property string label: ""
        property url iconSource: ""
        property string artworkUrl: ""
        property int indentLevel: 0
        property bool isFolder: false
        property bool hasChildren: false
        property bool isExpanded: true
        property bool hasCollaboration: false
        property string routePath: ""
        property var contextPayload: null
        property string dropPlaylistId: ""
        property bool canDropTracks: false
        property string reorderKey: ""
        property bool isReorderDragging: false
        property bool showDropLineBefore: false
        property bool showDropLineAfter: false
        signal toggleExpand()
        signal reorderDragMoved(string key, real globalY)
        signal reorderDragEnded(string key, bool commit)
        readonly property bool isSelected: Router.currentPath === routePath
            || (routePath === "/search" && Router.currentPath.startsWith("/search"))
            || (routePath === "/library/artist/all" && Router.currentPath === "/library/artists")

        Layout.fillWidth: true
        Layout.preferredHeight: root.mobileDrawerMode ? Theme.navItemHeightMobile : Theme.navItemHeight
        opacity: isReorderDragging ? 0.5 : 1.0

        Rectangle {
            visible: showDropLineBefore || showDropLineAfter
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.leftMargin: 14
            anchors.rightMargin: 14
            y: showDropLineBefore ? 0 : (parent.height - 2)
            height: 2
            radius: 1
            color: Theme.accentColor
            z: 20
        }

        // @style "NavigationSidebar > .item" selected=isSelected hover=rowMouse.containsMouse pressed=rowMouse.pressed radius-cap morph
        Rectangle {
            anchors.fill: parent
            anchors.leftMargin: 12
            anchors.rightMargin: 12
            radius: Theme.radiusSm + 2
            color: trackDropArea.containsDrag
                ? Qt.rgba(Theme.accentColor.r, Theme.accentColor.g, Theme.accentColor.b, root.ambientIsDark ? 0.24 : 0.16)
                : (isSelected
                    ? (root.ambientIsDark ? "#1affffff" : Theme.navSidebarSelectedState)
                    : (rowMouse.pressed ? Theme.systemQuaternary : (rowMouse.containsMouse ? Theme.systemQuinary : "transparent")))
            border.width: trackDropArea.containsDrag ? 1.5 : 0
            border.color: Theme.accentColor
            scale: rowMouse.pressed && !isReorderDragging ? 0.98 : 1.0
            Behavior on scale {
                enabled: !Theme.reducedMotion
                SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
            }
            Behavior on color { ColorAnimation { duration: 100 } }

            MouseArea {
                id: rowMouse
                anchors.fill: parent
                hoverEnabled: true
                preventStealing: reorderKey.length > 0
                acceptedButtons: Qt.LeftButton | Qt.RightButton
                property real pressGlobalY: 0
                property bool dragActive: false
                property bool suppressNextClick: false
                onPressed: (mouse) => {
                    dragActive = false
                    suppressNextClick = false
                    if (mouse.button === Qt.LeftButton && reorderKey.length > 0) {
                        pressGlobalY = rowMouse.mapToGlobal(mouse.x, mouse.y).y
                    }
                }
                onPositionChanged: (mouse) => {
                    if (reorderKey.length === 0 || !(mouse.buttons & Qt.LeftButton)) return
                    const gy = rowMouse.mapToGlobal(mouse.x, mouse.y).y
                    if (!dragActive && Math.abs(gy - pressGlobalY) > 6) {
                        dragActive = true
                    }
                    if (dragActive) {
                        reorderDragMoved(reorderKey, gy)
                    }
                }
                onReleased: (mouse) => {
                    if (dragActive) {
                        dragActive = false
                        suppressNextClick = true
                        reorderDragEnded(reorderKey, true)
                    }
                }
                onCanceled: {
                    if (dragActive) {
                        dragActive = false
                        suppressNextClick = false
                        reorderDragEnded(reorderKey, false)
                    }
                }
                onClicked: (mouse) => {
                    if (suppressNextClick) {
                        suppressNextClick = false
                        return
                    }
                    if (mouse.button === Qt.RightButton && contextPayload) {
                        const pt = rowMouse.mapToGlobal(mouse.x, mouse.y)
                        root.contextMenuRequested(contextPayload, pt.x, pt.y)
                        return
                    }
                    root.accountMenuOpen = false
                    Router.switchRoot(routePath)
                    root.itemActivated()
                }
            }

            DropArea {
                id: trackDropArea
                anchors.fill: parent
                z: 5
                enabled: canDropTracks && dropPlaylistId.length > 0
                keys: ["amuseic-tracks"]
                onEntered: (drag) => {
                    drag.accepted = true
                    root.dragHoverPlaylistChanged(label)
                }
                onExited: root.dragHoverPlaylistChanged("")
                onDropped: (drop) => {
                    root.dragHoverPlaylistChanged("")
                    const list = root.extractDraggedTracks(drop)
                    if (list.length > 0) {
                        drop.accept()
                        root.tracksDroppedOnPlaylist(dropPlaylistId, label, list)
                    }
                }
            }

            RowLayout {
                anchors.fill: parent
                anchors.leftMargin: 10 + indentLevel * 16
                anchors.rightMargin: 8
                spacing: 11

                Item {
                    visible: isFolder
                    Layout.preferredWidth: 12
                    Layout.preferredHeight: 16

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 10
                        height: 10
                        iconWidth: 10
                        iconHeight: 6
                        rotation: isExpanded ? 0 : -90
                        source: "qrc:/icons/ui/chevron-down.svg"
                        iconColor: Theme.systemSecondary
                    }

                    MouseArea {
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: toggleExpand()
                    }
                }

                Item {
                    Layout.preferredWidth: 20
                    Layout.preferredHeight: 20

                    ArtworkImage {
                        visible: !isFolder && artworkUrl.length > 0
                        anchors.fill: parent
                        sourceUrl: artworkUrl
                        cornerRadius: 4
                    }

                    // @style "NavigationSidebar > .item" kind=icon selected=isSelected
                    SvgIcon {
                        visible: isFolder || artworkUrl.length === 0
                        anchors.centerIn: parent
                        iconWidth: 20
                        iconHeight: 20
                        width: 20
                        height: 20
                        source: iconSource
                        iconColor: Theme.accentColor
                    }
                }

                // @style "NavigationSidebar > .item" kind=text selected=isSelected
                Text {
                    Layout.fillWidth: true
                    text: label
                    elide: Text.ElideRight
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    font.letterSpacing: Typography.letterSpacing
                    font.weight: isSelected ? Font.DemiBold : Typography.bodyWeight
                    color: root.fg
                }

                SvgIcon {
                    visible: hasCollaboration
                    Layout.preferredWidth: 15
                    Layout.preferredHeight: 15
                    width: 15
                    height: 15
                    iconWidth: 15
                    iconHeight: 15
                    source: "qrc:/icons/social/collaborators.svg"
                    iconColor: root.fgSecondary
                }
            }
        }
    }
}
