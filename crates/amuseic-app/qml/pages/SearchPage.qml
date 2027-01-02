import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import "../singletons"
import "../components"
import "../js/ShelfScroll.js" as ShelfScroll

// @slot SearchPage queryText=root.queryText shelves=root.shelves tracks=root.tracks
ColumnLayout {
    id: root
    property var shelves: []
    property var tracks: []
    property var suggestions: []
    property string queryText: ""
    property int gutter: 40
    property bool loading: false
    property bool isAuthenticated: false
    property string searchScope: Theme.searchScope
    property var appBridge: null
    property bool isActiveEntry: false
    property bool isPortrait: false
    property bool pageActive: true
    property bool hasActiveQuery: false
    property real scrollY: 0
    readonly property bool isScrolled: scrollY > 4
    property var recentSearches: []
    property bool sugHovered: false
    readonly property alias portraitInputFocused: portraitSearchInput.activeFocus
    signal itemActivated(string routePath)
    signal suggestionClicked(string term)
    signal searchEdited(string term)
    signal searchSubmitted(string term)
    signal searchCleared()
    signal scopeChanged(string scope, string term)
    signal signInRequested()
    signal focusRequested()
    signal playRequested(var payload)
    signal playTrackListRequested(var tracks, int startIndex)
    signal contextMenuRequested(var payload, real gx, real gy)
    signal seeAllRequested(var shelfPayload)

    function setQuery(term) {
        queryText = term || ""
    }

    function setScope(scope) {
        searchScope = scope === "library" ? "library" : "apple_music"
    }

    function selectScope(scope) {
        setScope(scope)
        scopeChanged(searchScope, queryText.trim())
    }

    function toggleScope() {
        const next = searchScope === "library" ? "apple_music" : "library"
        if (next === "library" && !isAuthenticated) return
        selectScope(next)
    }

    function focusInput() {
        if (root.isPortrait) {
            portraitSearchInput.forceActiveFocus()
            return
        }
        focusRequested()
    }

    function _kindLabel(kind) {
        const k = String(kind || "").toLowerCase()
        if (k === "artists" || k === "artist" || k === "library-artists") return Strings.t("Amuseic.Search.Kind.Artist")
        if (k === "songs" || k === "song" || k === "library-songs") return Strings.t("Amuseic.Search.Kind.Song")
        if (k === "music-videos" || k === "music-video" || k === "library-music-videos") return Strings.t("Amuseic.Search.Kind.MusicVideo")
        if (k === "albums" || k === "album" || k === "library-albums") return Strings.t("Amuseic.Search.Kind.Album")
        if (k === "playlists" || k === "playlist" || k === "library-playlists") return Strings.t("ASE.Web.Music.IXDisplayableKind.playlist.one")
        if (k === "stations" || k === "station") return Strings.t("Amuseic.Search.Kind.Station")
        if (k === "curators" || k === "curator") return Strings.t("ASE.Web.Music.IXDisplayableKind.brand.one")
        return ""
    }

    function _inferKindFromRoute(path) {
        const p = String(path || "")
        if (p.indexOf("/artist/") === 0) return "artists"
        if (p.indexOf("/album/") === 0 || p.indexOf("/library/album/") === 0) return "albums"
        if (p.indexOf("/playlist/") === 0 || p.indexOf("/library/playlist/") === 0) return "playlists"
        if (p.indexOf("/music-video/") === 0) return "music-videos"
        if (p.indexOf("/station/") === 0) return "stations"
        if (p.indexOf("/curator/") === 0) return "curators"
        return ""
    }

    function _formatSubtitle(kind, rawSub) {
        const label = _kindLabel(kind)
        const sub = String(rawSub || "").trim()
        if (String(kind || "").toLowerCase().indexOf("artist") !== -1) return label
        if (label.length > 0 && sub.length > 0) {
            if (sub.toLowerCase().indexOf(label.toLowerCase()) === 0) return sub
            return label + " · " + sub
        }
        return sub.length > 0 ? sub : label
    }

    function _loadRecent() {
        if (!appBridge || typeof appBridge.load_search_history_json !== "function") return
        try {
            const parsed = JSON.parse(appBridge.load_search_history_json() || "[]")
            if (Array.isArray(parsed)) {
                recentSearches = parsed.filter(v => typeof v === "object" && v !== null && typeof v.title === "string" && v.title.trim().length > 0).slice(0, 16)
            }
        } catch (e) {}
    }

    function _saveRecent() {
        if (!appBridge || typeof appBridge.save_search_history_json !== "function") return
        appBridge.save_search_history_json(JSON.stringify(recentSearches))
    }

    function addRecentItem(entry) {
        if (!entry || typeof entry !== "object") return
        const title = String(entry.title || "").trim()
        if (title.length === 0) return
        _loadRecent()
        const kind = String(entry.kind || "").trim()
        const routePath = String(entry.route_path || "").trim()
        const playPayload = entry.play_payload || null
        const payloadId = (playPayload && playPayload.id) ? String(playPayload.id) : ""
        const key = routePath.length > 0
            ? ("route:" + routePath)
            : (payloadId.length > 0 ? ("play:" + kind + ":" + payloadId) : ("item:" + kind + ":" + title.toLowerCase()))
        const normalized = {
            key: key,
            kind: kind,
            title: title,
            subtitle: _formatSubtitle(kind, entry.subtitle || ""),
            artwork_url: String(entry.artwork_url || ""),
            route_path: routePath,
            play_payload: playPayload,
            is_explicit: !!entry.is_explicit,
            from_library: !!entry.from_library
        }
        const next = [normalized]
        for (let i = 0; i < recentSearches.length; i++) {
            const cur = recentSearches[i]
            if (!cur || typeof cur !== "object") continue
            const curKey = cur.key || (cur.route_path ? ("route:" + cur.route_path) : ("item:" + (cur.kind || "") + ":" + String(cur.title || "").toLowerCase()))
            if (curKey !== key) {
                next.push(cur)
            }
        }
        recentSearches = next.slice(0, 16)
        _saveRecent()
    }

    function recordRecentByRoute(routePath) {
        const path = String(routePath || "")
        if (path.length === 0) return
        for (let i = 0; i < regularShelves.length; i++) {
            const items = regularShelves[i].items || []
            for (let j = 0; j < items.length; j++) {
                const it = items[j]
                if (it && it.route_path === path) {
                    const k = it.kind || _inferKindFromRoute(path)
                    addRecentItem({
                        kind: k,
                        title: it.title || "",
                        subtitle: it.subtitle || "",
                        artwork_url: it.artwork_url || "",
                        route_path: path,
                        play_payload: null,
                        is_explicit: !!it.is_explicit,
                        from_library: root.searchScope === "library" || !!it.in_library || path.indexOf("/library/") === 0
                    })
                    return
                }
            }
        }
    }

    function recordRecentTrack(payload) {
        if (!payload || typeof payload !== "object") return
        const title = String(payload.title || payload.name || "").trim()
        if (title.length === 0) return
        const k = String(payload.kind || "songs")
        const isVideo = k === "music-videos" || k === "music-video" || k === "library-music-videos"
        addRecentItem({
            kind: isVideo ? "music-videos" : k,
            title: title,
            subtitle: payload.artist_name || payload.subtitle || "",
            artwork_url: payload.artwork_url || "",
            route_path: payload.route_path || "",
            play_payload: payload,
            is_explicit: !!payload.is_explicit,
            from_library: root.searchScope === "library" || !!payload.in_library || k.indexOf("library-") === 0
        })
    }

    function clearRecent() {
        recentSearches = []
        _saveRecent()
    }

    Component.onCompleted: _loadRecent()
    onAppBridgeChanged: _loadRecent()
    onVisibleChanged: if (visible) _loadRecent()
    onHasActiveQueryChanged: if (!hasActiveQuery) _loadRecent()
    onIsActiveEntryChanged: {
        if (isActiveEntry) {
            _loadRecent()
            if (!hasActiveQuery) setQuery("")
        }
    }

    property var _cachedCategoryShelf: null
    readonly property var categoryShelf: {
        for (let i = 0; i < shelves.length; i++) {
            if ((shelves[i].kind || "") === "category_grid") return shelves[i]
        }
        return null
    }
    readonly property var effectiveCategoryShelf: categoryShelf !== null ? categoryShelf : _cachedCategoryShelf
    onCategoryShelfChanged: {
        if (categoryShelf !== null) _cachedCategoryShelf = categoryShelf
    }
    readonly property var regularShelves: {
        const out = []
        for (let i = 0; i < shelves.length; i++) {
            if ((shelves[i].kind || "") !== "category_grid") out.push(shelves[i])
        }
        return out
    }

    spacing: 24

    Item {
        id: searchBarSpacer
        visible: !root.isPortrait
        readonly property bool inlineMode: width >= 660
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.topMargin: 14
        Layout.preferredHeight: inlineMode ? 42 : 84
    }

    ColumnLayout {
        id: portraitSearchHeader
        visible: root.isPortrait
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.topMargin: Theme.mobileHeaderHeight + 4
        spacing: 14

        // @style "SearchPage > .title"
        Text {
            Layout.fillWidth: true
            text: Strings.t("ASE.Web.Music.Search.Pageheader")
            font.family: Typography.fontFamily
            font.pixelSize: Typography.largeTitleSize
            font.weight: Font.Bold
            color: Theme.systemPrimary
            elide: Text.ElideRight
        }

        // @style "Window Input" focus=portraitSearchInput.activeFocus
        Rectangle {
            Layout.fillWidth: true
            Layout.preferredHeight: 44
            radius: 22
            color: Theme.isDark ? "#1affffff" : "#0f000000"
            border.width: portraitSearchInput.activeFocus ? 1.5 : 1
            border.color: portraitSearchInput.activeFocus ? Theme.accentColor : Theme.navigationBorderColor

            MouseArea {
                anchors.fill: parent
                cursorShape: Qt.IBeamCursor
                onClicked: portraitSearchInput.forceActiveFocus()
            }

            RowLayout {
                anchors.fill: parent
                anchors.leftMargin: 14
                anchors.rightMargin: 12
                spacing: 10

                SvgIcon {
                    Layout.preferredWidth: 16
                    Layout.preferredHeight: 16
                    iconWidth: 16
                    iconHeight: 16
                    source: "qrc:/icons/nav/search.svg"
                    iconColor: Theme.systemSecondary
                }

                // @style "Window Input" kind=text
                TextInput {
                    id: portraitSearchInput
                    Layout.fillWidth: true
                    verticalAlignment: TextInput.AlignVCenter
                    text: root.queryText
                    onTextEdited: {
                        root.queryText = text
                        root.searchEdited(text)
                    }
                    onAccepted: root.searchSubmitted(text)
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemPrimary
                    clip: true
                    selectByMouse: true
                    Keys.onEscapePressed: portraitSearchInput.focus = false
                    Keys.onTabPressed: if (scopePills.visible) root.toggleScope()
                    Keys.onBacktabPressed: if (scopePills.visible) root.toggleScope()

                    Text {
                        anchors.fill: parent
                        verticalAlignment: Text.AlignVCenter
                        visible: portraitSearchInput.text.length === 0
                        text: Strings.t("ASE.Web.Music.Search.Pageheader")
                        font: portraitSearchInput.font
                        color: Theme.systemTertiary
                        elide: Text.ElideRight
                    }
                }

                Rectangle {
                    visible: root.queryText.length > 0
                    Layout.preferredWidth: 22
                    Layout.preferredHeight: 22
                    radius: 11
                    color: portraitClearM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 10
                        height: 10
                        iconWidth: 10
                        iconHeight: 10
                        source: "qrc:/icons/ui/close.svg"
                        iconColor: Theme.systemSecondary
                    }

                    MouseArea {
                        id: portraitClearM
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            root.queryText = ""
                            root.searchCleared()
                            portraitSearchInput.forceActiveFocus()
                        }
                    }
                }
            }
        }

        RowLayout {
            id: scopePills
            visible: root.isAuthenticated && (root.queryText.length > 0 || root.hasActiveQuery)
            Layout.fillWidth: true
            spacing: 8

            Repeater {
                model: [
                    { key: "apple_music", label: Strings.t("ASE.Web.Music.AppleMusic") },
                    { key: "library", label: Strings.t("ASE.Web.Music.Your.Library") }
                ]
                // @style "SearchPage > .pill" selected=selected morph
                delegate: Rectangle {
                    required property var modelData
                    readonly property bool selected: root.searchScope === modelData.key
                    Layout.fillWidth: true
                    Layout.preferredHeight: 32
                    radius: 16
                    color: selected ? Theme.accentColor : (Theme.isDark ? "#1affffff" : "#0f000000")

                    // @style "SearchPage > .pill" kind=text selected=selected
                    Text {
                        anchors.centerIn: parent
                        text: modelData.label
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.weight: selected ? Font.DemiBold : Font.Medium
                        color: selected ? "#ffffff" : Theme.systemPrimary
                    }

                    MouseArea {
                        anchors.fill: parent
                        cursorShape: Qt.PointingHandCursor
                        onClicked: root.selectScope(modelData.key)
                    }
                }
            }
        }
    }

    Spinner {
        Layout.alignment: Qt.AlignHCenter
        Layout.topMargin: 24
        running: root.loading
        visible: root.loading
    }

    ColumnLayout {
        id: recentSection
        Layout.fillWidth: true
        visible: !root.loading && root.recentSearches.length > 0 && !root.hasActiveQuery && root.regularShelves.length === 0 && root.tracks.length === 0
        spacing: 10

        readonly property int rowsPerCol: root.recentSearches.length > 4 ? 2 : 1
        readonly property var recentColumns: {
            const cols = []
            const step = recentSection.rowsPerCol
            for (let i = 0; i < root.recentSearches.length; i += step) {
                cols.push(root.recentSearches.slice(i, i + step))
            }
            return cols
        }

        RowLayout {
            Layout.fillWidth: true
            Layout.leftMargin: root.gutter
            Layout.rightMargin: root.gutter

            // @style "SearchPage > .title"
            Text {
                Layout.fillWidth: true
                text: Strings.t("FUSE.Search.RecentlySearched")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.title2Size
                font.weight: Font.Bold
                color: Theme.systemPrimary
            }

            // @style "SearchPage > .button"
            Text {
                text: Strings.t("FUSE.Search.Clear")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.calloutSize
                font.weight: Font.Medium
                color: Theme.systemRed

                MouseArea {
                    anchors.fill: parent
                    onClicked: root.clearRecent()
                }
            }
        }

        Item {
            id: recentShelfWrap
            Layout.fillWidth: true
            Layout.preferredHeight: recentSection.rowsPerCol === 2 ? (68 * 2 + 12) : 68

            NumberAnimation {
                id: recentScrollAnim
                target: recentList
                property: "contentX"
                duration: 260
                easing.type: Easing.OutCubic
            }

            function smoothScrollBy(delta) {
                ShelfScroll.smoothScrollBy(recentList, recentScrollAnim, delta)
            }

            ListView {
                id: recentList
                anchors.top: parent.top
                anchors.bottom: parent.bottom
                anchors.left: parent.left
                anchors.leftMargin: Theme.sidebarBlurBleed ? -Theme.dockedLeftInset : 0
                anchors.right: parent.right
                anchors.rightMargin: Theme.sidebarBlurBleed ? -Theme.dockedRightInset : 0
                orientation: ListView.Horizontal
                spacing: 14
                leftMargin: root.gutter + (Theme.sidebarBlurBleed ? Theme.dockedLeftInset : 0)
                rightMargin: root.gutter + (Theme.sidebarBlurBleed ? Theme.dockedRightInset : 0)
                clip: true
                boundsBehavior: Flickable.StopAtBounds
                model: recentSection.recentColumns

                delegate: ColumnLayout {
                    required property var modelData
                    readonly property real usableW: Math.max(220, recentShelfWrap.width - root.gutter * 2)
                    width: Math.max(210, Math.floor((usableW - 42) / 4))
                    spacing: 12

                    Repeater {
                        model: modelData
                        delegate: Rectangle {
                            required property var modelData
                            readonly property string itemKind: String(modelData.kind || "").toLowerCase()
                            readonly property bool isArtist: itemKind === "artists" || itemKind === "artist" || itemKind === "library-artists"
                            readonly property bool isVideo: itemKind === "music-videos" || itemKind === "music-video" || itemKind === "library-music-videos"
                            Layout.fillWidth: true
                            Layout.preferredHeight: 68
                            radius: 10
                            color: recMouse.containsMouse ? Theme.tracklistHoverColor : Theme.shelfBg
                            border.width: 1
                            border.color: Theme.isDark ? "#18ffffff" : "#12000000"

                            RowLayout {
                                anchors.fill: parent
                                anchors.leftMargin: 12
                                anchors.rightMargin: 12
                                spacing: 12

                                ArtworkImage {
                                    Layout.alignment: Qt.AlignVCenter
                                    Layout.preferredWidth: isVideo ? 52 : 44
                                    Layout.preferredHeight: isVideo ? 30 : 44
                                    sourceUrl: modelData.artwork_url || ""
                                    circular: isArtist
                                    artistPictures: isArtist
                                    cornerRadius: isVideo ? 5 : 6
                                }

                                ColumnLayout {
                                    Layout.fillWidth: true
                                    Layout.alignment: Qt.AlignVCenter
                                    spacing: 2

                                    Item {
                                        Layout.fillWidth: true
                                        Layout.preferredHeight: Math.max(recentTitleTxt.implicitHeight, 15)
                                        clip: true

                                        Text {
                                            id: recentTitleTxt
                                            anchors.left: parent.left
                                            anchors.verticalCenter: parent.verticalCenter
                                            width: Math.min(implicitWidth, Math.max(0, parent.width - (recentExplicitBadge.visible ? 19 : 0)))
                                            text: modelData.title || ""
                                            elide: Text.ElideRight
                                            font.family: Typography.fontFamily
                                            font.pixelSize: Typography.bodySize
                                            font.weight: Font.Medium
                                            color: Theme.systemPrimary
                                        }

                                        Rectangle {
                                            id: recentExplicitBadge
                                            visible: !!modelData.is_explicit
                                            anchors.left: recentTitleTxt.right
                                            anchors.leftMargin: 5
                                            anchors.verticalCenter: parent.verticalCenter
                                            width: 14
                                            height: 14
                                            radius: 3
                                            color: Theme.systemTertiary

                                            Text {
                                                anchors.centerIn: parent
                                                text: "E"
                                                font.family: Typography.fontFamily
                                                font.pixelSize: 9
                                                font.weight: Font.Bold
                                                color: Theme.isDark ? "#1c1c1e" : "#ffffff"
                                            }
                                        }
                                    }

                                    Text {
                                        visible: (modelData.subtitle || "").length > 0
                                        Layout.fillWidth: true
                                        text: modelData.subtitle || ""
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.calloutSize
                                        color: Theme.systemSecondary
                                    }

                                    Text {
                                        visible: !!modelData.from_library
                                        Layout.fillWidth: true
                                        text: Strings.t("Amuseic.Search.FromYourLibrary")
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.caption1Size
                                        color: Theme.systemTertiary
                                    }
                                }
                            }

                            MouseArea {
                                id: recMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                onClicked: {
                                    const entry = modelData
                                    if (!entry) return
                                    const payload = (entry.play_payload && typeof entry.play_payload === "object")
                                        ? JSON.parse(JSON.stringify(entry.play_payload))
                                        : null
                                    const routePath = entry.route_path ? String(entry.route_path) : ""
                                    const title = entry.title ? String(entry.title) : ""
                                    const kind = String(entry.kind || "").toLowerCase()
                                    const isSong = kind === "songs" || kind === "song" || kind === "library-songs"
                                    let resolvedPayload = payload
                                    if (!resolvedPayload && isSong && routePath.length > 0) {
                                        const m = routePath.match(/^\/(?:library\/)?songs?\/([^/?#]+)/)
                                        if (m && m[1]) {
                                            resolvedPayload = {
                                                id: m[1],
                                                kind: kind === "library-songs" ? "library-songs" : "songs",
                                                title: title,
                                                subtitle: String(entry.subtitle || ""),
                                                artwork_url: String(entry.artwork_url || ""),
                                                route_path: routePath,
                                                is_explicit: !!entry.is_explicit
                                            }
                                        }
                                    }
                                    const entryCopy = JSON.parse(JSON.stringify(entry))
                                    if (resolvedPayload) {
                                        entryCopy.play_payload = resolvedPayload
                                        root.playRequested(resolvedPayload)
                                    } else if (routePath.length > 0) {
                                        root.itemActivated(routePath)
                                    } else if (title.length > 0) {
                                        root.setQuery(title)
                                        root.suggestionClicked(title)
                                    }
                                    root.addRecentItem(entryCopy)
                                }
                            }
                        }
                    }
                }
            }

            Item {
                id: recentLeftPaddle
                anchors.left: parent.left
                anchors.leftMargin: 6
                anchors.verticalCenter: parent.verticalCenter
                width: 28
                height: 52
                opacity: (recentShelfHover.hovered && !recentList.atXBeginning) ? 1.0 : 0.0
                visible: opacity > 0.01
                Behavior on opacity { NumberAnimation { duration: 160; easing.type: Easing.OutCubic } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: recentList
                    radius: 14
                    variant: "thinMaterial"
                    pressed: recentLeftPaddleMouse.pressed
                    active: recentLeftPaddle.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 12
                    height: 12
                    iconWidth: 14
                    iconHeight: 8
                    rotation: 90
                    source: "qrc:/icons/ui/chevron-down.svg"
                    iconColor: Theme.systemSecondary
                }

                MouseArea {
                    id: recentLeftPaddleMouse
                    anchors.fill: parent
                    onClicked: recentShelfWrap.smoothScrollBy(-Math.max(260, recentShelfWrap.width * 0.72))
                }
            }

            Item {
                id: recentRightPaddle
                anchors.right: parent.right
                anchors.rightMargin: 6
                anchors.verticalCenter: parent.verticalCenter
                width: 28
                height: 52
                opacity: (recentShelfHover.hovered && !recentList.atXEnd) ? 1.0 : 0.0
                visible: opacity > 0.01
                Behavior on opacity { NumberAnimation { duration: 160; easing.type: Easing.OutCubic } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: recentList
                    radius: 14
                    variant: "thinMaterial"
                    pressed: recentRightPaddleMouse.pressed
                    active: recentRightPaddle.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 12
                    height: 12
                    iconWidth: 14
                    iconHeight: 8
                    rotation: -90
                    source: "qrc:/icons/ui/chevron-down.svg"
                    iconColor: Theme.systemSecondary
                }

                MouseArea {
                    id: recentRightPaddleMouse
                    anchors.fill: parent
                    onClicked: recentShelfWrap.smoothScrollBy(Math.max(260, recentShelfWrap.width * 0.72))
                }
            }

            HoverHandler {
                id: recentShelfHover
                acceptedDevices: PointerDevice.AllDevices
            }
        }
    }

    ColumnLayout {
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        visible: !root.loading && !root.hasActiveQuery && root.effectiveCategoryShelf !== null && root.regularShelves.length === 0 && root.tracks.length === 0
        spacing: 14

        Text {
            text: root.effectiveCategoryShelf ? (root.effectiveCategoryShelf.title || Strings.t("Amuseic.Search.BrowseCategories")) : ""
            font.family: Typography.fontFamily
            font.pixelSize: Typography.title2Size
            font.weight: Font.Bold
            color: Theme.systemPrimary
        }

        Item {
            Layout.fillWidth: true
            Layout.preferredHeight: categoryFlow.implicitHeight

            Flow {
                id: categoryFlow
                width: parent.width
                spacing: root.isPortrait ? 12 : 16

                Repeater {
                    model: root.effectiveCategoryShelf ? (root.effectiveCategoryShelf.items || []) : []
                    delegate: Item {
                        required property var modelData
                        width: root.isPortrait
                            ? Math.max(120, Math.floor((categoryFlow.width - 12) / 2))
                            : Math.max(170, Math.floor((categoryFlow.width - 48) / 4))
                        height: Math.round(width * (root.isPortrait ? 0.62 : 0.56))

                        ArtworkImage {
                            anchors.fill: parent
                            cornerRadius: root.isPortrait ? 12 : 10
                            sourceUrl: modelData.artwork_url || ""
                            bgColor: modelData.bg_color || ""
                        }

                        Text {
                            anchors.left: parent.left
                            anchors.right: parent.right
                            anchors.bottom: parent.bottom
                            anchors.leftMargin: 12
                            anchors.rightMargin: 12
                            anchors.bottomMargin: 9
                            text: modelData.title || ""
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.bodySize
                            font.weight: Font.DemiBold
                            color: "#ffffff"
                        }

                        MouseArea {
                            anchors.fill: parent
                            onClicked: {
                                if (modelData.route_path) {
                                    root.itemActivated(modelData.route_path)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    Rectangle {
        visible: !root.loading && root.hasActiveQuery && root.regularShelves.length === 0 && root.tracks.length === 0
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.preferredHeight: 160
        radius: 12
        color: Theme.shelfBg
        border.width: 1
        border.color: Theme.navigationBorderColor

        ColumnLayout {
            anchors.centerIn: parent
            spacing: 6

            Text {
                Layout.alignment: Qt.AlignHCenter
                text: Strings.t("FUSE.Search.NoResults.PageHeader")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.title2Size
                font.weight: Font.DemiBold
                color: Theme.systemPrimary
            }

            Text {
                Layout.alignment: Qt.AlignHCenter
                text: Strings.t("Amuseic.Search.NoResultsDescription")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.bodySize
                color: Theme.systemSecondary
            }
        }
    }

    CatalogPage {
        Layout.fillWidth: true
        visible: !root.loading && (root.regularShelves.length > 0 || root.tracks.length > 0)
        shelves: root.regularShelves
        tracks: root.tracks
        pageActive: root.pageActive
        gutter: root.gutter
        onItemActivated: (path) => {
            root.recordRecentByRoute(path)
            root.itemActivated(path)
        }
        onPlayRequested: (payload) => {
            root.recordRecentTrack(payload)
            root.playRequested(payload)
        }
        onPlayTrackListRequested: (tracks, startIndex) => {
            if (tracks && startIndex >= 0 && startIndex < tracks.length) {
                root.recordRecentTrack(tracks[startIndex])
            }
            root.playTrackListRequested(tracks, startIndex)
        }
        onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
        onSeeAllRequested: (shelfPayload) => root.seeAllRequested(shelfPayload)
    }
}
