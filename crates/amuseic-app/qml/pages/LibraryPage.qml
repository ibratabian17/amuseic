import QtQuick
import QtQuick.Dialogs
import QtQuick.Layouts
import "../singletons"
import "../components"

// @slot LibraryPage currentPath=root.currentPath shelves=root.shelves tracks=root.tracks
ColumnLayout {
    id: root
    property bool isPortrait: false
    property var pinsList: []
    property bool isAuthenticated: false
    property string currentPath: ""
    signal newPlaylistRequested()
    property string title: ""
    property string subtitle: ""
    property var shelves: []
    property var tracks: []
    property int gutter: 40
    property real scrollY: 0
    property real viewportHeight: 0

    signal itemActivated(string routePath)
    signal signInRequested()
    signal playRequested(var payload)
    signal playTrackListRequested(var tracks, int startIndex)
    signal contextMenuRequested(var payload, real gx, real gy)
    signal artistClicked(string artistId, string artistName)
    property string activeTrackId: ""
    property string highlightedTrackId: ""
    property bool isPlaying: false
    signal albumClicked(string albumId, string albumName, string trackId, string trackKind)
    signal toggleFavoriteRequested(var payload)
    signal selectLibraryArtistRequested(string artistId)
    signal playShuffledRequested(var payload)
    signal loadMoreSongsRequested()
    signal shuffleSongsRequested()
    signal uploadSongsRequested(var urls)
    signal uploadErrorsDismissed()
    property bool canUploadSongs: false
    property int uploadCurrent: 0
    // Songs in the running upload, 0 when there is none.
    property int uploadTotal: 0
    property var uploadErrors: []

    property bool moreSongsAvailable: false
    property bool moreSongsLoading: false
    signal findSongsRequested(string query)
    // Songs of the whole library that match `query`, for the Songs page.
    property var foundSongs: null
    property int libraryRevision: 0
    readonly property string songQuery: isSongsView ? debouncedSearchQuery.trim().toLowerCase() : ""
    readonly property bool showsFoundSongs: songQuery.length > 0 && foundSongs !== null && foundSongs.query === songQuery
    onSongQueryChanged: findSongs()
    onLibraryRevisionChanged: findSongs()
    function findSongs() {
        if (songQuery.length > 0) findSongsRequested(songQuery)
    }

    property string selectedArtistJson: ""
    property bool selectedArtistLoading: false
    property string selectedArtistId: ""
    property bool artistsSortAsc: true
    readonly property bool isLibraryHub: currentPath === "/library" || currentPath === "/library/"
    readonly property bool isArtistsSplitView: !root.isPortrait && (currentPath === "/library/artist/all" || currentPath === "/library/artists" || currentPath === "/library/artists/")

    readonly property var parsedSelectedArtist: {
        if (!selectedArtistJson || selectedArtistJson.length === 0) return null
        try {
            const p = JSON.parse(selectedArtistJson)
            return (p && typeof p === "object") ? p : null
        } catch (e) {
            return null
        }
    }

    readonly property var rawPrimaryItems: (Array.isArray(shelves) && shelves.length > 0 && Array.isArray(shelves[0].items)) ? shelves[0].items : []

    readonly property bool isRecentlyAddedView: currentPath === "/library/recently-added" || currentPath === "/library/recently-added/"
    readonly property bool isAlbumsView: currentPath === "/library/albums" || currentPath === "/library/albums/"
    readonly property bool isSongsView: currentPath === "/library/songs" || currentPath === "/library/songs/"
    readonly property bool isMusicVideosView: currentPath === "/library/music-videos" || currentPath === "/library/music-videos/"
    readonly property bool canShuffleLibrary: (isAlbumsView && rawPrimaryItems.length > 0) || (isSongsView && tracks.length > 0)
    readonly property string displayTitle: {
        if (isLibraryHub) return Strings.t("ASE.Web.Music.Your.Library")
        if (isArtistsSplitView || currentPath === "/library/artist/all" || currentPath === "/library/artists" || currentPath === "/library/artists/") return Strings.t("ASE.Web.Music.SideBar.Artists")
        if (isRecentlyAddedView) return Strings.t("ASE.Web.Music.SideBar.RecentlyAdded")
        if (isAlbumsView) return Strings.t("ASE.Web.Music.SideBar.Album")
        if (isSongsView) return Strings.t("ASE.Web.Music.SideBar.Songs")
        if (isMusicVideosView) return Strings.t("ASE.Web.Music.SideBar.MusicVideos")
        if (currentPath === "/library/made-for-you" || currentPath === "/library/made-for-you/") return Strings.t("ASE.Web.Music.MadeForYou")
        if (isAllPlaylistsPage) return Strings.t("ASE.Web.Music.AllPlaylists.Pageheader")
        if (currentPath === "/library/downloaded" || currentPath === "/library/downloaded/") return Strings.t("ASE.Web.Music.SideBar.Downloaded")
        if (root.title.length > 0) return root.title
        return ""
    }

    // The QML engine's Array.sort is not stable, so equal keys fall back to list order.
    function sortedBy(items, keyOf, asc) {
        const dir = asc ? 1 : -1
        return items
            .map((item, index) => ({ item: item, index: index, key: keyOf(item) }))
            .sort((a, b) => a.key < b.key ? -dir : (a.key > b.key ? dir : a.index - b.index))
            .map(entry => entry.item)
    }

    readonly property var sortedArtistsList: {
        if (!isArtistsSplitView) return []
        let items = Array.isArray(rawPrimaryItems) ? rawPrimaryItems : []
        const q = debouncedSearchQuery.trim().toLowerCase()
        if (q.length > 0) {
            items = items.filter(a => String(a.title || "").toLowerCase().indexOf(q) !== -1)
        }
        return sortedBy(items, a => String(a.title || "").toLowerCase(), artistsSortAsc)
    }

    readonly property var selectedArtistItem: {
        for (let i = 0; i < sortedArtistsList.length; i++) {
            if ((sortedArtistsList[i].id || "") === selectedArtistId) return sortedArtistsList[i]
        }
        return sortedArtistsList.length > 0 ? sortedArtistsList[0] : null
    }

    readonly property var selectedArtistAlbums: {
        if (!parsedSelectedArtist || !Array.isArray(parsedSelectedArtist.shelves) || parsedSelectedArtist.shelves.length === 0) return []
        return Array.isArray(parsedSelectedArtist.shelves[0].items) ? parsedSelectedArtist.shelves[0].items : []
    }

    function shuffleRandomAlbum() {
        const items = root.primaryItems
        if (!Array.isArray(items) || items.length === 0) return
        const pick = items[Math.floor(Math.random() * items.length)]
        root.playRequested(pick)
    }

    function selectArtist(artistObj) {
        if (!artistObj || !artistObj.id) return
        selectedArtistId = String(artistObj.id)
        selectLibraryArtistRequested(selectedArtistId)
    }

    function ensureInitialArtistSelected() {
        const items = Array.isArray(rawPrimaryItems) ? rawPrimaryItems : []
        if (isArtistsSplitView && items.length > 0) {
            const stillExists = items.some(a => (a.id || "") === selectedArtistId)
            if (!stillExists && sortedArtistsList.length > 0) {
                selectArtist(sortedArtistsList[0])
            }
        }
    }

    // Deferred: reading rawPrimaryItems inside the property-change handler runs
    // before its binding re-evaluates, so it would still see the previous shelves.
    function queueInitialArtistSelection() {
        Qt.callLater(ensureInitialArtistSelected)
    }

    onShelvesChanged: queueInitialArtistSelection()
    function applySavedSort() {
        if (isRecentlyAddedView) {
            sortKey = "dateAdded"
            sortAsc = false
        } else if (isAlbumsView) {
            sortKey = (Theme.albumsSortKey && Theme.albumsSortKey !== "default") ? Theme.albumsSortKey : "title"
            sortAsc = Theme.albumsSortAsc
        } else if (isSongsView) {
            sortKey = (Theme.songsSortKey && Theme.songsSortKey !== "default") ? Theme.songsSortKey : "title"
            sortAsc = Theme.songsSortAsc
        } else {
            sortKey = hasOriginalOrder ? "default" : "title"
            sortAsc = true
        }
    }
    Component.onCompleted: {
        applySavedSort()
        ensureInitialArtistSelected()
    }

    property string sortKey: "title"
    property bool sortAsc: true
    property string playlistTypeFilter: "all"
    property bool favoritesOnly: false
    property string searchQuery: ""
    property string debouncedSearchQuery: ""
    property bool sortMenuOpen: false

    Timer {
        id: searchDebounceTimer
        interval: 120
        onTriggered: root.debouncedSearchQuery = root.searchQuery
    }
    onSearchQueryChanged: {
        if (searchQuery.length === 0) {
            searchDebounceTimer.stop()
            debouncedSearchQuery = ""
        } else {
            searchDebounceTimer.restart()
        }
    }

    readonly property bool isAllPlaylistsPage: currentPath === "/library/all-playlists" || currentPath === "/library/all-playlists/"
    // Sorting can be cleared here because the incoming order carries meaning.
    readonly property bool hasOriginalOrder: /^\/library\/(all-playlists|playlist-folder|made-for-you|downloaded)(\/|\?|$)/.test(currentPath)
    readonly property bool canFilterFavorites: currentPath !== "/library/favorite-songs" && currentPath !== "/library/favorite-songs/"
    readonly property bool hasActiveFilter: favoritesOnly || (isAllPlaylistsPage && playlistTypeFilter !== "all")
    readonly property bool isFilterEmpty: (debouncedSearchQuery.trim().length > 0 || hasActiveFilter) && primaryItems.length === 0 && sortedTracks.length === 0 && (rawPrimaryItems.length > 0 || tracks.length > 0)
    readonly property bool showGroupedRecentlyAdded: isRecentlyAddedView && sortKey === "dateAdded" && recentlyAddedGroups.length > 0
    readonly property bool hasFilterControls: rawPrimaryItems.length > 0 || tracks.length > 0 || isAllPlaylistsPage
    readonly property bool hasSearchControl: rawPrimaryItems.length > 0 || tracks.length > 0

    readonly property var sortOptions: {
        if (isRecentlyAddedView) {
            return [
                { key: "dateAdded", label: Strings.t("ASE.Web.Music.Sorts.RecentlyAdded") },
                { key: "title", label: Strings.t("ASE.Web.Music.Sorts.Title") },
                { key: "artist", label: Strings.t("ASE.Web.Music.SongsListHeaders.artist") }
            ]
        }
        if (!isMusicVideosView && (tracks.length > 0 || isSongsView)) {
            return [
                { key: "title", label: Strings.t("ASE.Web.Music.Sorts.Title") },
                { key: "artist", label: Strings.t("ASE.Web.Music.SongsListHeaders.artist") },
                { key: "album", label: Strings.t("ASE.Web.Music.SongsListHeaders.album") },
                { key: "time", label: Strings.t("ASE.Web.Music.SongsListHeaders.time") },
                { key: "dateAdded", label: Strings.t("ASE.Web.Music.Sorts.RecentlyAdded") }
            ]
        }
        return [
            { key: "title", label: Strings.t("ASE.Web.Music.Sorts.Title") },
            { key: "artist", label: Strings.t("ASE.Web.Music.SongsListHeaders.artist") },
            { key: "dateAdded", label: Strings.t("ASE.Web.Music.Sorts.RecentlyAdded") }
        ]
    }

    onCurrentPathChanged: {
        applySavedSort()
        playlistTypeFilter = "all"
        favoritesOnly = false
        searchQuery = ""
        sortMenuOpen = false
        queueInitialArtistSelection()
    }

    readonly property var primaryItems: {
        if (isArtistsSplitView || !Array.isArray(rawPrimaryItems) || rawPrimaryItems.length === 0) return []
        let base = rawPrimaryItems
        if (isAllPlaylistsPage && playlistTypeFilter === "yours") {
            base = base.filter(it => !!it.can_edit || !!it.is_folder)
        } else if (isAllPlaylistsPage && playlistTypeFilter === "apple") {
            base = base.filter(it => !it.can_edit && !it.is_folder)
        }
        if (favoritesOnly) {
            base = base.filter(it => !!it.is_favorited)
        }
        const q = debouncedSearchQuery.trim().toLowerCase()
        if (q.length > 0) {
            base = base.filter(it => {
                const t = String(it.title || "").toLowerCase()
                const s = String(it.subtitle || "").toLowerCase()
                return t.indexOf(q) !== -1 || s.indexOf(q) !== -1
            })
        }
        if (sortKey === "default" || base.length <= 1) return base
        if (sortKey === "dateAdded") {
            const dir = sortAsc ? 1 : -1
            return base
                .map((item, index) => ({
                    item: item,
                    index: index,
                    date: Number(item.date_added_unix || 0),
                    title: String(item.title || "").toLowerCase()
                }))
                .sort((a, b) => {
                    if (a.date !== b.date) return (a.date - b.date) * dir
                    if (a.date === 0 && isRecentlyAddedView) return sortAsc ? (b.index - a.index) : (a.index - b.index)
                    if (a.title < b.title) return -1
                    if (a.title > b.title) return 1
                    return a.index - b.index
                })
                .map(entry => entry.item)
        }
        const field = sortKey === "artist" ? "subtitle" : "title"
        return sortedBy(base, it => String(it[field] || "").toLowerCase(), sortAsc)
    }

    readonly property var recentlyAddedGroups: {
        if (!isRecentlyAddedView || sortKey !== "dateAdded") return []
        const items = primaryItems
        if (!Array.isArray(items) || items.length === 0) return []
        const now = new Date()
        const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime() / 1000
        const startOfYesterday = startOfToday - 86400
        const startOfWeek = startOfToday - 7 * 86400
        const startOfThisMonth = new Date(now.getFullYear(), now.getMonth(), 1).getTime() / 1000
        const startOfLastMonth = new Date(now.getFullYear(), now.getMonth() - 1, 1).getTime() / 1000
        const startOfLast3Months = new Date(now.getFullYear(), now.getMonth() - 3, 1).getTime() / 1000
        const startOfLast6Months = new Date(now.getFullYear(), now.getMonth() - 6, 1).getTime() / 1000
        const startOfThisYear = new Date(now.getFullYear(), 0, 1).getTime() / 1000
        const labelForKey = (k, yr) => {
            if (k === "earlier") return Strings.t("Amuseic.Library.RecentlyAdded.Earlier")
            if (k === "today") return Strings.t("ASE.Web.Music.DatePicker.Preset.Today")
            if (k === "yesterday") return Strings.t("Amuseic.Library.RecentlyAdded.Yesterday")
            if (k === "this_week") return Strings.t("Amuseic.Library.RecentlyAdded.ThisWeek")
            if (k === "this_month") return Strings.t("ASE.Web.Music.DatePicker.Preset.ThisMonth")
            if (k === "last_month") return Strings.t("Amuseic.Library.RecentlyAdded.LastMonth")
            if (k === "last_3_months") return Strings.t("Amuseic.Library.RecentlyAdded.Last3Months")
            if (k === "last_6_months") return Strings.t("Amuseic.Library.RecentlyAdded.Last6Months")
            if (k === "this_year") return Strings.t("Amuseic.Library.RecentlyAdded.ThisYear")
            return String(yr)
        }
        const buckets = []
        const bucketMap = {}
        for (let i = 0; i < items.length; i++) {
            const it = items[i]
            const ts = Number(it.date_added_unix || 0)
            let key = ""
            let yr = 0
            if (ts <= 0) key = "earlier"
            else if (ts >= startOfToday) key = "today"
            else if (ts >= startOfYesterday) key = "yesterday"
            else if (ts >= startOfWeek) key = "this_week"
            else if (ts >= startOfThisMonth) key = "this_month"
            else if (ts >= startOfLastMonth) key = "last_month"
            else if (ts >= startOfLast3Months) key = "last_3_months"
            else if (ts >= startOfLast6Months) key = "last_6_months"
            else if (ts >= startOfThisYear) key = "this_year"
            else {
                yr = new Date(ts * 1000).getFullYear()
                key = "year_" + yr
            }
            if (!bucketMap[key]) {
                bucketMap[key] = { key: key, label: labelForKey(key, yr), items: [] }
                buckets.push(bucketMap[key])
            }
            bucketMap[key].items.push(it)
        }
        return buckets
    }

    readonly property var sortedTracks: {
        let list = showsFoundSongs ? foundSongs.songs : tracks
        if (isArtistsSplitView || !Array.isArray(list) || list.length === 0) return []
        if (favoritesOnly) {
            list = list.filter(t => !!t.is_favorited)
        }
        const q = debouncedSearchQuery.trim().toLowerCase()
        if (q.length > 0 && !showsFoundSongs) {
            list = list.filter(t => {
                const title = String(t.title || "").toLowerCase()
                const artist = String(t.artist_name || "").toLowerCase()
                const album = String(t.album_name || "").toLowerCase()
                const genre = (t.genre_names || []).join("\n").toLowerCase()
                return title.indexOf(q) !== -1 || artist.indexOf(q) !== -1 || album.indexOf(q) !== -1 || genre.indexOf(q) !== -1
            })
        }
        if (sortKey === "default" || list.length <= 1) return list
        if (sortKey === "dateAdded") {
            const dir = sortAsc ? 1 : -1
            return list
                .map((item, index) => ({
                    item: item,
                    index: index,
                    date: Number(item.date_added_unix || 0),
                    title: String(item.title || "").toLowerCase()
                }))
                .sort((a, b) => {
                    if (a.date !== b.date) return (a.date - b.date) * dir
                    if (a.title < b.title) return -dir
                    if (a.title > b.title) return dir
                    return a.index - b.index
                })
                .map(entry => entry.item)
        }
        if (sortKey === "time") return sortedBy(list, t => Number(t.duration_ms || 0), sortAsc)
        const field = sortKey === "artist" ? "artist_name" : (sortKey === "album" ? "album_name" : "title")
        return sortedBy(list, t => String(t[field] || "").toLowerCase(), sortAsc)
    }

    function toggleSort(key) {
        const firstAsc = key !== "dateAdded"
        if (sortKey !== key) {
            sortKey = key
            sortAsc = firstAsc
        } else if (hasOriginalOrder && sortAsc !== firstAsc) {
            sortKey = "default"
            sortAsc = true
        } else {
            sortAsc = !sortAsc
        }
        if (isAlbumsView) {
            Theme.albumsSortKey = sortKey
            Theme.albumsSortAsc = sortAsc
        } else if (isSongsView) {
            Theme.songsSortKey = sortKey
            Theme.songsSortAsc = sortAsc
        }
    }

    spacing: root.isArtistsSplitView ? 0 : 16

    Item {
        id: libraryHeaderBar
        visible: !root.isArtistsSplitView && !root.isLibraryHub
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.topMargin: root.isPortrait ? (Theme.mobileHeaderHeight + 4) : 14
        Layout.preferredHeight: 42

        RowLayout {
            anchors.fill: parent
            anchors.rightMargin: root.isPortrait ? 0 : (root.hasFilterControls ? (Math.min(240, Math.max(150, root.width * 0.24)) + 64) : 0)
            spacing: 10

            // @style "LibraryPage > .title"
            Text {
                Layout.fillWidth: true
                text: root.displayTitle
                font.family: Typography.fontFamily
                font.pixelSize: Typography.largeTitleSize
                font.weight: Font.Bold
                color: Theme.systemPrimary
                elide: Text.ElideRight
            }

            // @style Button hover=uploadMouse.containsMouse pressed=uploadMouse.pressed morph
            Rectangle {
                visible: root.isSongsView && root.canUploadSongs
                Layout.preferredWidth: uploadLabel.implicitWidth + 28
                Layout.preferredHeight: 38
                radius: height / 2
                color: uploadMouse.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary

                Accessible.role: Accessible.Button
                Accessible.name: uploadLabel.text
                Accessible.onPressAction: uploadDialog.active = root.uploadTotal === 0

                // @style Button kind=text hover=uploadMouse.containsMouse pressed=uploadMouse.pressed
                Text {
                    id: uploadLabel
                    anchors.centerIn: parent
                    text: root.uploadTotal > 0
                        ? Strings.t("Amuseic.SongUpload.Progress", { current: root.uploadCurrent, total: root.uploadTotal })
                        : Strings.t("Amuseic.SongUpload.Button")
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    font.weight: Font.DemiBold
                    color: root.uploadTotal > 0 ? Theme.systemSecondary : Theme.systemPrimary
                }

                MouseArea {
                    id: uploadMouse
                    anchors.fill: parent
                    enabled: root.uploadTotal === 0
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: uploadDialog.active = true
                }
            }
        }
    }

    Loader {
        id: uploadDialog
        visible: false
        active: false
        sourceComponent: FileDialog {
            title: Strings.t("Amuseic.SongUpload.Button")
            fileMode: FileDialog.OpenFiles
            nameFilters: ["MP3, AAC (*.mp3 *.m4a)"]
            onAccepted: {
                root.uploadSongsRequested(selectedFiles)
                uploadDialog.active = false
            }
            onRejected: uploadDialog.active = false
        }
        onLoaded: item.open()
    }

    RowLayout {
        visible: root.isSongsView && root.canUploadSongs && root.uploadErrors.length > 0
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        spacing: 16

        ColumnLayout {
            Layout.fillWidth: true
            spacing: 4

            Repeater {
                model: root.uploadErrors
                delegate: Text {
                    required property var modelData
                    Layout.fillWidth: true
                    text: modelData.file + ": " + Strings.t(modelData.key)
                    textFormat: Text.PlainText
                    wrapMode: Text.Wrap
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.destructiveColor
                }
            }
        }

        Text {
            Layout.alignment: Qt.AlignTop
            text: Strings.t("ASE.Web.Music.OK")
            font.family: Typography.fontFamily
            font.pixelSize: Typography.bodySize
            font.weight: Font.DemiBold
            color: Theme.accentColor
            Accessible.role: Accessible.Button
            Accessible.name: text
            Accessible.onPressAction: root.uploadErrorsDismissed()

            MouseArea {
                anchors.fill: parent
                anchors.margins: -8
                cursorShape: Qt.PointingHandCursor
                onClicked: root.uploadErrorsDismissed()
            }
        }
    }

    ColumnLayout {
        id: libraryHubSection
        visible: root.isLibraryHub
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.topMargin: root.isPortrait ? (Theme.mobileHeaderHeight + 4) : 10
        spacing: 18

        RowLayout {
            Layout.fillWidth: true
            Layout.rightMargin: 0
            spacing: 10

            // @style "LibraryPage > .title"
            Text {
                Layout.fillWidth: true
                text: Strings.t("ASE.Web.Music.Your.Library")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.largeTitleSize
                font.weight: Font.Bold
                color: Theme.systemPrimary
                elide: Text.ElideRight
            }

            // @style Button.icon hover=newPlBtnM.containsMouse pressed=newPlBtnM.pressed morph
            Rectangle {
                Layout.preferredWidth: 38
                Layout.preferredHeight: 38
                radius: 19
                color: newPlBtnM.pressed || newPlBtnM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary
                border.width: 1
                border.color: Theme.navigationBorderColor

                // @style Button.icon kind=icon hover=newPlBtnM.containsMouse pressed=newPlBtnM.pressed
                SvgIcon {
                    anchors.centerIn: parent
                    width: 18
                    height: 18
                    iconWidth: 18
                    iconHeight: 18
                    source: "qrc:/icons/actions/new-playlist.svg"
                    iconColor: Theme.systemPrimary
                }

                MouseArea {
                    id: newPlBtnM
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: root.newPlaylistRequested()
                }
            }
        }

        GridLayout {
            visible: root.pinsList && root.pinsList.length > 0
            Layout.fillWidth: true
            columns: 2
            columnSpacing: 14
            rowSpacing: 14

            Repeater {
                model: (root.pinsList || []).slice(0, 4)
                delegate: ColumnLayout {
                    required property var modelData
                    Layout.fillWidth: true
                    Layout.preferredWidth: 1
                    spacing: 6

                    Item {
                        Layout.fillWidth: true
                        Layout.preferredHeight: width

                        ArtworkImage {
                            anchors.fill: parent
                            // @style-prop Card borderRadius
                            cornerRadius: 12
                            sourceUrl: modelData.artwork_url || ""
                            bgColor: modelData.bg_color || ""
                        }

                        MouseArea {
                            anchors.fill: parent
                            cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                if (modelData.route_path) root.itemActivated(modelData.route_path)
                            }
                        }
                    }

                    Text {
                        Layout.fillWidth: true
                        horizontalAlignment: Text.AlignHCenter
                        text: modelData.title || ""
                        elide: Text.ElideRight
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.weight: Font.Medium
                        color: Theme.systemPrimary
                    }
                }
            }
        }

        ColumnLayout {
            Layout.fillWidth: true
            spacing: 0

            Repeater {
                model: [
                    { path: "/library/all-playlists", icon: "qrc:/icons/library/playlists.svg", label: Strings.t("ASE.Web.Music.Library.Playlists") },
                    { path: "/library/artist/all", icon: "qrc:/icons/library/artists.svg", label: Strings.t("ASE.Web.Music.SideBar.Artists") },
                    { path: "/library/albums", icon: "qrc:/icons/library/albums.svg", label: Strings.t("ASE.Web.Music.SideBar.Album") },
                    { path: "/library/songs", icon: "qrc:/icons/library/songs.svg", label: Strings.t("ASE.Web.Music.SideBar.Songs") },
                    { path: "/library/made-for-you", icon: "qrc:/icons/library/made-for-you.svg", label: Strings.t("ASE.Web.Music.MadeForYou") },
                    { path: "/library/downloaded", icon: "qrc:/icons/library/downloads.svg", label: Strings.t("Amuseic.Offline.Downloaded") },
                    { path: "/library/music-videos", icon: "qrc:/icons/library/music-videos.svg", label: Strings.t("ASE.Web.Music.SideBar.MusicVideos") },
                    { path: "/library/tv-and-movies", icon: "qrc:/icons/library/tv-movies.svg", label: Strings.t("Amuseic.Library.TvAndMovies") }
                ]
                delegate: Item {
                    required property var modelData
                    required property int index
                    Layout.fillWidth: true
                    Layout.preferredHeight: 50

                    // @style "LibraryPage > .item" hover=hubCatM.containsMouse pressed=hubCatM.pressed
                    Rectangle {
                        anchors.fill: parent
                        radius: 10
                        color: hubCatM.pressed ? Theme.systemQuaternary : (hubCatM.containsMouse ? Theme.systemQuinary : "transparent")
                    }

                    RowLayout {
                        anchors.fill: parent
                        anchors.leftMargin: 4
                        anchors.rightMargin: 4
                        spacing: 14

                        // @style "LibraryPage > .item" kind=icon hover=hubCatM.containsMouse pressed=hubCatM.pressed
                        SvgIcon {
                            Layout.preferredWidth: 22
                            Layout.preferredHeight: 22
                            iconWidth: 22
                            iconHeight: 22
                            source: modelData.icon
                            iconColor: Theme.systemPrimary
                        }

                        // @style "LibraryPage > .item" kind=text hover=hubCatM.containsMouse pressed=hubCatM.pressed
                        Text {
                            Layout.fillWidth: true
                            text: modelData.label
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.title3Size
                            font.weight: Font.Normal
                            color: Theme.systemPrimary
                        }
                    }

                    Rectangle {
                        anchors.left: parent.left
                        anchors.leftMargin: 40
                        anchors.right: parent.right
                        anchors.bottom: parent.bottom
                        height: 1
                        color: Theme.navigationBorderColor
                    }

                    MouseArea {
                        id: hubCatM
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: root.itemActivated(modelData.path)
                    }
                }
            }
        }

        Text {
            visible: root.primaryItems.length > 0
            Layout.fillWidth: true
            Layout.topMargin: 6
            text: Strings.t("ASE.Web.Music.SideBar.RecentlyAdded")
            font.family: Typography.fontFamily
            font.pixelSize: Typography.title2Size
            font.weight: Font.Bold
            color: Theme.systemPrimary
        }
    }

    Rectangle {
        visible: !root.isAuthenticated && root.currentPath !== "/library/downloaded" && root.rawPrimaryItems.length === 0 && root.tracks.length === 0
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.preferredHeight: 200
        radius: 12
        color: Theme.shelfBg
        border.width: 1
        border.color: Theme.navigationBorderColor

        ColumnLayout {
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.verticalCenter: parent.verticalCenter
            anchors.margins: 24
            spacing: 10

            // @style "LibraryPage > .title"
            Text {
                Layout.fillWidth: true
                horizontalAlignment: Text.AlignHCenter
                wrapMode: Text.WordWrap
                text: Strings.t("ASE.Web.Music.Error.EmptyLibraryState.Header")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.title2Size
                font.weight: Font.DemiBold
                color: Theme.systemPrimary
            }

            // @style "LibraryPage > .subtitle"
            Text {
                Layout.fillWidth: true
                horizontalAlignment: Text.AlignHCenter
                wrapMode: Text.WordWrap
                text: root.subtitle.length > 0
                    ? root.subtitle
                    : Strings.t("ASE.Web.Music.Error.EmptyLibraryState.Description")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.bodySize
                color: Theme.systemSecondary
            }

            Rectangle {
                Layout.alignment: Qt.AlignHCenter
                Layout.topMargin: 4
                Layout.preferredWidth: 112
                Layout.preferredHeight: 34
                radius: 17
                color: libSignInMouse.containsMouse ? Qt.darker(Theme.systemRed, 1.08) : Theme.systemRed

                Text {
                    anchors.centerIn: parent
                    text: Strings.t("ASE.Web.Platform.Shared.AX.SignIn")
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    font.weight: Font.DemiBold
                    color: "#ffffff"
                }

                MouseArea {
                    id: libSignInMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    onClicked: root.signInRequested()
                }
            }
        }
    }

    Rectangle {
        visible: (root.isAuthenticated || root.currentPath === "/library/downloaded") && root.rawPrimaryItems.length === 0 && root.tracks.length === 0
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.preferredHeight: 170
        radius: 12
        color: Theme.shelfBg
        border.width: 1
        border.color: Theme.navigationBorderColor

        ColumnLayout {
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.verticalCenter: parent.verticalCenter
            anchors.margins: 24
            spacing: 6

            Text {
                Layout.fillWidth: true
                horizontalAlignment: Text.AlignHCenter
                wrapMode: Text.WordWrap
                text: root.currentPath === "/library/downloaded"
                    ? Strings.t("Amuseic.Offline.EmptyTitle")
                    : (root.currentPath.indexOf("made-for-you") !== -1
                        ? Strings.t("ASE.Web.Music.Library.MadeForYou.Empty")
                        : Strings.t("ASE.Web.Music.Error.EmptyLibraryState.Header"))
                font.family: Typography.fontFamily
                font.pixelSize: Typography.title3Size
                font.weight: Font.DemiBold
                color: Theme.systemPrimary
            }

            // @style "LibraryPage > .subtitle"
            Text {
                Layout.fillWidth: true
                horizontalAlignment: Text.AlignHCenter
                wrapMode: Text.WordWrap
                text: (!root.isMusicVideosView && root.subtitle.length > 0)
                    ? root.subtitle
                    : Strings.t("ASE.Web.Music.Error.EmptyLibraryState.Description")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.bodySize
                color: Theme.systemSecondary
            }
        }
    }

    Loader {
        id: artistsSplitLoader
        active: root.isArtistsSplitView && root.rawPrimaryItems.length > 0
        visible: active
        Layout.fillWidth: true
        Layout.preferredHeight: active ? Math.max(400, root.viewportHeight) : 0
        Layout.minimumHeight: active ? Math.max(400, root.viewportHeight) : 0
        Layout.maximumHeight: active ? Math.max(400, root.viewportHeight) : 0
        sourceComponent: Item {
        id: artistsSplitContainer

        ColumnLayout {
            anchors.fill: parent
            spacing: 0

            Item {
                Layout.fillWidth: true
                Layout.preferredHeight: 52
                Layout.minimumHeight: 52
                Layout.maximumHeight: 52
                Layout.fillHeight: false

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 20
                    anchors.rightMargin: 18
                    spacing: 10

                    Text {
                        Layout.fillWidth: true
                        text: root.displayTitle
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.title3Size
                        font.weight: Font.DemiBold
                        color: Theme.systemPrimary
                        elide: Text.ElideRight
                    }

                    // @style Button.icon hover=artistSortM.containsMouse pressed=artistSortM.pressed morph
                    Rectangle {
                        Layout.preferredWidth: 38
                        Layout.preferredHeight: 38
                        radius: 19
                        color: artistSortM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary

                        // @style Button.icon kind=icon
                        SvgIcon {
                            anchors.centerIn: parent
                            width: 15
                            height: 15
                            iconWidth: 15
                            iconHeight: 15
                            source: "qrc:/icons/actions/filter.svg"
                            iconColor: Theme.systemPrimary
                        }

                        MouseArea {
                            id: artistSortM
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: root.artistsSortAsc = !root.artistsSortAsc
                        }
                    }

                    // @style "Window Input" focus=artistSearchInput.activeFocus
                    Rectangle {
                        Layout.preferredWidth: Math.min(240, Math.max(150, root.width * 0.24))
                        Layout.preferredHeight: 38
                        radius: 19
                        color: Theme.isDark ? "#1c1c1e" : "#ffffff"
                        border.width: artistSearchInput.activeFocus ? 2 : 1
                        border.color: artistSearchInput.activeFocus ? Theme.systemBlue : Theme.navigationBorderColor
                        Behavior on border.color {
                            ColorAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                        }

                        MouseArea {
                            anchors.fill: parent
                            cursorShape: Qt.IBeamCursor
                            onClicked: artistSearchInput.forceActiveFocus()
                        }

                        RowLayout {
                            anchors.fill: parent
                            anchors.leftMargin: 12
                            anchors.rightMargin: 10
                            spacing: 8

                            SvgIcon {
                                Layout.preferredWidth: 14
                                Layout.preferredHeight: 14
                                iconWidth: 14
                                iconHeight: 14
                                source: "qrc:/icons/nav/search.svg"
                                iconColor: Theme.systemSecondary
                            }

                            // @style "Window Input" kind=text
                            TextInput {
                                id: artistSearchInput
                                Layout.fillWidth: true
                                verticalAlignment: TextInput.AlignVCenter
                                text: root.searchQuery
                                onTextEdited: root.searchQuery = text
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.bodySize
                                color: Theme.systemPrimary
                                clip: true
                                selectByMouse: true
                                Keys.onEscapePressed: artistSearchInput.focus = false

                                Text {
                                    anchors.fill: parent
                                    verticalAlignment: Text.AlignVCenter
                                    visible: artistSearchInput.text.length === 0
                                    text: Strings.t("Amuseic.Library.FindIn", { section: root.displayTitle })
                                    font: artistSearchInput.font
                                    color: Theme.systemTertiary
                                    elide: Text.ElideRight
                                }
                            }

                            Rectangle {
                                visible: root.searchQuery.length > 0
                                Layout.preferredWidth: 18
                                Layout.preferredHeight: 18
                                radius: 9
                                color: artistClearMouse.containsMouse ? Theme.systemQuinary : "transparent"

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
                                    id: artistClearMouse
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    cursorShape: Qt.PointingHandCursor
                                    onClicked: {
                                        root.searchQuery = ""
                                        artistSearchInput.forceActiveFocus()
                                    }
                                }
                            }
                        }
                    }
                }

                Rectangle {
                    anchors.left: parent.left
                    anchors.right: parent.right
                    anchors.bottom: parent.bottom
                    height: 1
                    color: Theme.navigationBorderColor
                }
            }

            RowLayout {
                Layout.fillWidth: true
                Layout.fillHeight: true
                spacing: 0

                Item {
                    Layout.preferredWidth: 240
                    Layout.minimumWidth: 200
                    Layout.maximumWidth: 260
                    Layout.fillHeight: true

                    ListView {
                        anchors.fill: parent
                        bottomMargin: 96
                        clip: true
                        boundsBehavior: Flickable.StopAtBounds
                        reuseItems: true
                        cacheBuffer: 320
                        model: root.sortedArtistsList.length
                        delegate: Rectangle {
                            id: artistRow
                            required property int index
                            readonly property var artist: root.sortedArtistsList[index] || ({})
                            readonly property bool isSel: root.selectedArtistItem && (root.selectedArtistItem.id || "") === (artist.id || "")
                            width: ListView.view.width
                            height: 54
                            color: isSel
                                ? (Theme.isDark ? "#2c2c2e" : "#dcdce0")
                                : (artistRowM.containsMouse ? Theme.systemQuinary : "transparent")

                            RowLayout {
                                anchors.fill: parent
                                anchors.leftMargin: 12
                                anchors.rightMargin: 12
                                spacing: 10

                                ArtworkImage {
                                    Layout.preferredWidth: 36
                                    Layout.preferredHeight: 36
                                    width: 36
                                    height: 36
                                    cornerRadius: 18
                                    artistPictures: true
                                    lazyLoad: false
                                    sourceUrl: artistRow.artist.artwork_url || ""
                                }

                                Text {
                                    Layout.fillWidth: true
                                    text: artistRow.artist.title || ""
                                    elide: Text.ElideRight
                                    font.family: Typography.fontFamily
                                    font.pixelSize: 13
                                    font.weight: isSel ? Font.DemiBold : Font.Normal
                                    color: Theme.systemPrimary
                                }
                            }

                            Rectangle {
                                anchors.left: parent.left
                                anchors.leftMargin: 14
                                anchors.right: parent.right
                                anchors.bottom: parent.bottom
                                height: 1
                                color: Theme.navigationBorderColor
                                opacity: isSel ? 0.0 : 0.65
                            }

                            MouseArea {
                                id: artistRowM
                                anchors.fill: parent
                                hoverEnabled: true
                                acceptedButtons: Qt.LeftButton | Qt.RightButton
                                onClicked: (mouse) => {
                                    if (mouse.button === Qt.RightButton) {
                                        const pt = artistRowM.mapToGlobal(mouse.x, mouse.y)
                                        root.contextMenuRequested(artistRow.artist, pt.x, pt.y)
                                        return
                                    }
                                    root.selectArtist(artistRow.artist)
                                }
                            }
                        }
                    }

                    Rectangle {
                        anchors.top: parent.top
                        anchors.bottom: parent.bottom
                        anchors.right: parent.right
                        width: 1
                        color: Theme.navigationBorderColor
                    }
                }

                Flickable {
                    Layout.fillWidth: true
                    Layout.fillHeight: true
                    contentHeight: artistDetailCol.implicitHeight + 112
                    clip: true
                    boundsBehavior: Flickable.StopAtBounds

                    ColumnLayout {
                        id: artistDetailCol
                        width: parent.width
                        spacing: 20

                        RowLayout {
                            id: artistDetailHeaderRow
                            Layout.fillWidth: true
                            Layout.leftMargin: 28
                            Layout.rightMargin: 28
                            Layout.topMargin: 20
                            spacing: 12

                            readonly property var curArtist: root.parsedSelectedArtist || root.selectedArtistItem || ({})
                            readonly property string curTitle: curArtist.title || ""
                            readonly property string curCatalogId: (root.parsedSelectedArtist && root.parsedSelectedArtist.catalog_id)
                                ? String(root.parsedSelectedArtist.catalog_id)
                                : ((root.selectedArtistItem && root.selectedArtistItem.catalog_id) ? String(root.selectedArtistItem.catalog_id) : "")
                            readonly property string curLibId: (root.selectedArtistItem && root.selectedArtistItem.id) ? String(root.selectedArtistItem.id) : ""
                            readonly property var curPayload: ({
                                id: curCatalogId.length > 0 ? curCatalogId : curLibId,
                                kind: curCatalogId.length > 0 ? "artists" : "library-artists",
                                title: curTitle,
                                artwork_url: curArtist.artwork_url || "",
                                catalog_id: curCatalogId,
                                in_library: true,
                                is_favorited: !!(root.parsedSelectedArtist && root.parsedSelectedArtist.is_favorited)
                            })

                            Row {
                                spacing: 4
                                Layout.fillWidth: true

                                Text {
                                    text: artistDetailHeaderRow.curTitle
                                    font.family: Typography.fontFamily
                                    font.pixelSize: 22
                                    font.weight: Font.Bold
                                    color: Theme.systemPrimary
                                    font.underline: artistNameLinkM.containsMouse

                                    MouseArea {
                                        id: artistNameLinkM
                                        anchors.fill: parent
                                        hoverEnabled: true
                                        onClicked: {
                                            const cid = artistDetailHeaderRow.curCatalogId
                                            const lid = artistDetailHeaderRow.curLibId
                                            if (cid.length > 0) root.itemActivated("/artist/" + cid)
                                            else if (lid.length > 0) root.itemActivated("/library/artist/" + lid)
                                        }
                                    }
                                }

                                SvgIcon {
                                    anchors.verticalCenter: parent.verticalCenter
                                    width: 12
                                    height: 12
                                    iconWidth: 12
                                    iconHeight: 8
                                    rotation: -90
                                    source: "qrc:/icons/ui/chevron-down.svg"
                                    iconColor: Theme.systemSecondary
                                }
                            }

                            Rectangle {
                                width: 32
                                height: 32
                                radius: 16
                                color: artPlayM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary

                                SvgIcon {
                                    anchors.centerIn: parent
                                    width: 12
                                    height: 12
                                    iconWidth: 12
                                    iconHeight: 12
                                    source: "qrc:/icons/player/play.svg"
                                    iconColor: Theme.systemPrimary
                                }

                                MouseArea {
                                    id: artPlayM
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    onClicked: root.playRequested(artistDetailHeaderRow.curPayload)
                                }
                            }

                            Rectangle {
                                width: 32
                                height: 32
                                radius: 16
                                color: artShufM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary

                                SvgIcon {
                                    anchors.centerIn: parent
                                    width: 14
                                    height: 14
                                    iconWidth: 14
                                    iconHeight: 14
                                    source: "qrc:/icons/player/shuffle.svg"
                                    iconColor: Theme.systemPrimary
                                }

                                MouseArea {
                                    id: artShufM
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    onClicked: root.playShuffledRequested(artistDetailHeaderRow.curPayload)
                                }
                            }

                            Rectangle {
                                width: 32
                                height: 32
                                radius: 16
                                color: artFavM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary

                                SvgIcon {
                                    anchors.centerIn: parent
                                    width: 14
                                    height: 14
                                    iconWidth: 14
                                    iconHeight: 14
                                    source: (artistDetailHeaderRow.curPayload.is_favorited) ? "qrc:/icons/actions/favorite-filled.svg" : "qrc:/icons/actions/favorite.svg"
                                    iconColor: (artistDetailHeaderRow.curPayload.is_favorited) ? Theme.favoriteColor : Theme.systemPrimary
                                }

                                MouseArea {
                                    id: artFavM
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    onClicked: root.toggleFavoriteRequested(artistDetailHeaderRow.curPayload)
                                }
                            }

                            Rectangle {
                                id: artMoreBtn
                                width: 32
                                height: 32
                                radius: 16
                                color: artMoreM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary

                                SvgIcon {
                                    anchors.centerIn: parent
                                    width: 14
                                    height: 14
                                    iconWidth: 14
                                    iconHeight: 14
                                    source: "qrc:/icons/actions/more.svg"
                                    iconColor: Theme.systemPrimary
                                }

                                MouseArea {
                                    id: artMoreM
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    onClicked: {
                                        const pt = artMoreBtn.mapToGlobal(artMoreBtn.width / 2, artMoreBtn.height)
                                        root.contextMenuRequested(artistDetailHeaderRow.curPayload, pt.x, pt.y)
                                    }
                                }
                            }
                        }

                        Item {
                            Layout.fillWidth: true
                            Layout.leftMargin: 28
                            Layout.rightMargin: 28
                            Layout.preferredHeight: artistAlbumsFlow.implicitHeight

                            Flow {
                                id: artistAlbumsFlow
                                width: parent.width
                                spacing: 20

                                readonly property int cols: {
                                    const w = Math.max(200, width)
                                    if (w >= 960) return 5
                                    if (w >= 720) return 4
                                    if (w >= 500) return 3
                                    return 2
                                }
                                readonly property int cardW: Math.min(200, Math.max(140, Math.floor((width - (cols - 1) * spacing) / cols)))

                                Repeater {
                                    model: root.selectedArtistAlbums
                                    delegate: LockupCard {
                                        required property var modelData
                                        itemData: modelData
                                        cardWidth: artistAlbumsFlow.cardW
                                        onActivated: (path) => root.itemActivated(path)
                                        onPlayRequested: (payload) => root.playRequested(payload)
                                        onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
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


    Text {
        visible: !root.isArtistsSplitView && root.isFilterEmpty
        Layout.fillWidth: true
        Layout.topMargin: 48
        horizontalAlignment: Text.AlignHCenter
        text: Strings.t("Amuseic.Library.NoMatchingItems")
        font.family: Typography.fontFamily
        font.pixelSize: Typography.bodySize
        color: Theme.systemSecondary
    }

    Loader {
        id: recentlyAddedGroupsLoader
        active: !root.isArtistsSplitView && root.showGroupedRecentlyAdded
        visible: active
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.preferredHeight: active && item ? item.implicitHeight : 0

        sourceComponent: Item {
            id: recentlyAddedGroupsHost
            readonly property int gridSpacing: 20
            readonly property int headerHeight: 28
            readonly property int headerGap: 12
            readonly property int sectionGap: 24
            readonly property int cols: {
                const w = Math.max(300, width)
                if (w >= 1100) return 6
                if (w >= 860) return 5
                if (w >= 640) return 4
                if (w >= 440) return 3
                return 2
            }
            readonly property int cardWidth: Math.max(136, Math.floor((width - (cols - 1) * gridSpacing) / cols))
            readonly property int cardHeight: cardWidth + 48

            readonly property var layoutData: {
                const groups = root.recentlyAddedGroups
                const c = cols
                const ch = cardHeight
                const gs = gridSpacing
                const rows = []
                let curY = 0
                for (let g = 0; g < groups.length; g++) {
                    if (g > 0) curY += sectionGap
                    const grp = groups[g]
                    rows.push({ kind: "header", label: grp.label, y: curY, height: headerHeight })
                    curY += headerHeight + headerGap
                    const items = grp.items || []
                    for (let i = 0; i < items.length; i += c) {
                        const slice = items.slice(i, i + c)
                        rows.push({ kind: "cards", items: slice, y: curY, height: ch })
                        curY += ch + (i + c < items.length ? gs : 0)
                    }
                }
                return { rows: rows, totalHeight: curY }
            }

            readonly property var flatRows: layoutData.rows
            implicitHeight: layoutData.totalHeight

            readonly property real viewTop: root.scrollY - (root.y + recentlyAddedGroupsLoader.y)
            readonly property real viewHeight: root.viewportHeight > 0 ? root.viewportHeight : 900
            readonly property int overscan: 480

            readonly property var visibleRange: {
                const rows = flatRows
                const n = rows.length
                if (n === 0) return { first: 0, last: -1 }
                const topY = viewTop - overscan
                const botY = viewTop + viewHeight + overscan
                let lo = 0, hi = n - 1, first = n
                while (lo <= hi) {
                    const mid = (lo + hi) >> 1
                    if (rows[mid].y + rows[mid].height >= topY) { first = mid; hi = mid - 1 }
                    else lo = mid + 1
                }
                if (first >= n) return { first: 0, last: -1 }
                let last = first
                while (last + 1 < n && rows[last + 1].y <= botY) last++
                return { first: first, last: last }
            }

            readonly property int firstRow: visibleRange.first
            readonly property int lastRow: visibleRange.last
            readonly property int maxVisibleRows: Math.ceil((viewHeight + overscan * 2) / Math.max(1, cardHeight + gridSpacing)) + Math.min(root.recentlyAddedGroups.length, 6) + 2
            readonly property int slotCount: flatRows.length > 0
                ? Math.min(flatRows.length, maxVisibleRows)
                : 0

            function rowAt(slot) {
                if (slotCount <= 0 || lastRow < firstRow) return -1
                const base = firstRow - (firstRow % slotCount)
                let idx = base + slot
                if (idx < firstRow) idx += slotCount
                return idx <= lastRow ? idx : -1
            }

            Repeater {
                model: recentlyAddedGroupsHost.slotCount
                delegate: Item {
                    id: groupRowSlot
                    required property int index
                    readonly property int rowIndex: recentlyAddedGroupsHost.rowAt(index)
                    readonly property var rowData: rowIndex >= 0 ? recentlyAddedGroupsHost.flatRows[rowIndex] : null
                    visible: rowData !== null
                    x: 0
                    y: rowData ? rowData.y : 0
                    width: recentlyAddedGroupsHost.width
                    height: rowData ? rowData.height : 0

                    Text {
                        visible: groupRowSlot.rowData !== null && groupRowSlot.rowData.kind === "header"
                        anchors.left: parent.left
                        anchors.right: parent.right
                        anchors.verticalCenter: parent.verticalCenter
                        text: (groupRowSlot.rowData && groupRowSlot.rowData.kind === "header") ? groupRowSlot.rowData.label : ""
                        textFormat: Text.PlainText
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.title3Size
                        font.weight: Font.Bold
                        color: Theme.systemPrimary
                    }

                    Row {
                        visible: groupRowSlot.rowData !== null && groupRowSlot.rowData.kind === "cards"
                        spacing: recentlyAddedGroupsHost.gridSpacing

                        Repeater {
                            model: recentlyAddedGroupsHost.cols
                            delegate: LockupCard {
                                required property int index
                                readonly property bool hasItem: groupRowSlot.rowData !== null
                                    && groupRowSlot.rowData.kind === "cards"
                                    && index < groupRowSlot.rowData.items.length
                                visible: hasItem
                                itemData: hasItem ? groupRowSlot.rowData.items[index] : ({})
                                cardWidth: recentlyAddedGroupsHost.cardWidth
                                lazyArtwork: false
                                onActivated: (path) => root.itemActivated(path)
                                onPlayRequested: (payload) => root.playRequested(payload)
                                onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                            }
                        }
                    }
                }
            }
        }
    }

    Loader {
        id: libraryGridLoader
        active: !root.isArtistsSplitView && !root.showGroupedRecentlyAdded && root.primaryItems.length > 0
        visible: active
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.preferredHeight: active && item ? item.implicitHeight : 0

        sourceComponent: Item {
            id: libraryGridHost
            readonly property int spacing: root.isPortrait ? 14 : 20
            readonly property int cols: {
                if (root.isPortrait) return 2
                const w = Math.max(300, width)
                if (w >= 1100) return 6
                if (w >= 860) return 5
                if (w >= 640) return 4
                if (w >= 440) return 3
                return 2
            }
            readonly property int cardWidth: Math.max(136, Math.floor((width - (cols - 1) * spacing) / cols))
            readonly property int cardHeight: {
                const items = root.primaryItems
                const wide = items.length > 0 && (items[0].aspect_ratio || "") === "wide"
                return (wide ? Math.round(cardWidth * 9 / 16) : cardWidth) + 48
            }
            readonly property int rowCount: Math.ceil(root.primaryItems.length / cols)
            implicitHeight: Math.max(0, rowCount * (cardHeight + spacing) - spacing)

            // Non-interactive: the outer page Flickable scrolls, so this window tracks root.scrollY instead.
            GridView {
                id: libraryGrid
                width: parent.width + parent.spacing
                height: Math.min(parent.height, root.viewportHeight > 0 ? root.viewportHeight : parent.height)
                y: Math.max(0, Math.min(root.scrollY - (root.y + libraryGridLoader.y), libraryGridHost.height - height))
                interactive: false
                cellWidth: libraryGridHost.cardWidth + libraryGridHost.spacing
                cellHeight: libraryGridHost.cardHeight + libraryGridHost.spacing
                cacheBuffer: Math.max(400, Math.round(height * 0.5))
                reuseItems: true
                // A count, not the items: handing Qt the array deep-copies the whole library.
                model: root.primaryItems.length
                contentY: y

                onCountChanged: Qt.callLater(() => { libraryGrid.contentY = Qt.binding(() => libraryGrid.y) })

                delegate: LockupCard {
                    required property int index
                    itemData: root.primaryItems[index] || ({})
                    cardWidth: libraryGridHost.cardWidth
                    lazyArtwork: false
                    onActivated: (path) => root.itemActivated(path)
                    onPlayRequested: (payload) => root.playRequested(payload)
                    onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                }
            }
        }
    }

    readonly property bool nearTracksEnd: libraryTracksLoader.active
        && root.viewportHeight > 0
        && (root.scrollY + root.viewportHeight) >= (libraryTracksLoader.y + libraryTracksLoader.height - 1200)

    function maybeLoadMoreSongs() {
        if (root.currentPath !== "/library/songs" || root.showsFoundSongs) return
        if (!root.nearTracksEnd || !root.moreSongsAvailable || root.moreSongsLoading) return
        root.loadMoreSongsRequested()
    }

    onNearTracksEndChanged: if (nearTracksEnd) root.maybeLoadMoreSongs()
    onMoreSongsAvailableChanged: if (moreSongsAvailable) Qt.callLater(root.maybeLoadMoreSongs)
    // Appending a page does not change nearTracksEnd, so re-check when a load finishes.
    onMoreSongsLoadingChanged: if (!moreSongsLoading) Qt.callLater(root.maybeLoadMoreSongs)

    Loader {
        id: libraryTracksLoader
        active: !root.isArtistsSplitView && !root.isMusicVideosView && root.sortedTracks.length > 0
        visible: active
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.preferredHeight: active && item ? item.implicitHeight : 0

        sourceComponent: ColumnLayout {
            id: libraryTracksCol
            spacing: 2

            Item {
                id: libSongsHeader
                visible: !root.isPortrait
                Layout.fillWidth: true
                Layout.preferredHeight: visible ? 24 : 0
                Layout.bottomMargin: visible ? 4 : 0

                readonly property real flexW: Math.max(120, width - (8 + 12 + 12 + 40 + 40 + 66 + 6 * 12))
                readonly property real titleW: Math.floor(flexW * 0.44)
                readonly property real artistW: Math.floor(flexW * 0.28)
                readonly property real albumW: Math.max(0, flexW - titleW - artistW)

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 8
                    anchors.rightMargin: 12
                    spacing: 12

                    Item { Layout.preferredWidth: 12; Layout.preferredHeight: 18 }
                    Item { Layout.preferredWidth: 40; Layout.preferredHeight: 18 }

                    Item {
                        Layout.preferredWidth: libSongsHeader.titleW
                        Layout.minimumWidth: 0
                        Layout.maximumWidth: libSongsHeader.titleW
                        Layout.preferredHeight: 18
                        RowLayout {
                            anchors.left: parent.left
                            anchors.right: parent.right
                            anchors.verticalCenter: parent.verticalCenter
                            spacing: 4
                            Text {
                                Layout.maximumWidth: Math.max(0, parent.width - (root.sortKey === "title" ? 14 : 0))
                                elide: Text.ElideRight
                                text: Strings.t("ASE.Web.Music.SongsListHeaders.song")
                                font.family: Typography.fontFamily
                                font.pixelSize: 12
                                font.weight: root.sortKey === "title" ? Font.DemiBold : Font.Normal
                                color: (root.sortKey === "title" || hdrTitleMouse.containsMouse) ? Theme.systemPrimary : Theme.systemSecondary
                            }
                            SvgIcon {
                                visible: root.sortKey === "title"
                                Layout.preferredWidth: 10
                                Layout.preferredHeight: 10
                                iconWidth: 10
                                iconHeight: 10
                                rotation: root.sortAsc ? 180 : 0
                                source: "qrc:/icons/ui/arrow-down.svg"
                                iconColor: Theme.systemPrimary
                            }
                            Item { Layout.fillWidth: true }
                        }
                        MouseArea {
                            id: hdrTitleMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            onClicked: root.toggleSort("title")
                        }
                    }

                    Item {
                        Layout.preferredWidth: libSongsHeader.artistW
                        Layout.minimumWidth: 0
                        Layout.maximumWidth: libSongsHeader.artistW
                        Layout.preferredHeight: 18
                        RowLayout {
                            anchors.left: parent.left
                            anchors.right: parent.right
                            anchors.verticalCenter: parent.verticalCenter
                            spacing: 4
                            Text {
                                Layout.maximumWidth: Math.max(0, parent.width - (root.sortKey === "artist" ? 14 : 0))
                                elide: Text.ElideRight
                                text: Strings.t("ASE.Web.Music.SongsListHeaders.artist")
                                font.family: Typography.fontFamily
                                font.pixelSize: 12
                                font.weight: root.sortKey === "artist" ? Font.DemiBold : Font.Normal
                                color: (root.sortKey === "artist" || hdrArtistMouse.containsMouse) ? Theme.systemPrimary : Theme.systemSecondary
                            }
                            SvgIcon {
                                visible: root.sortKey === "artist"
                                Layout.preferredWidth: 10
                                Layout.preferredHeight: 10
                                iconWidth: 10
                                iconHeight: 10
                                rotation: root.sortAsc ? 180 : 0
                                source: "qrc:/icons/ui/arrow-down.svg"
                                iconColor: Theme.systemPrimary
                            }
                            Item { Layout.fillWidth: true }
                        }
                        MouseArea {
                            id: hdrArtistMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            onClicked: root.toggleSort("artist")
                        }
                    }

                    Item {
                        Layout.preferredWidth: libSongsHeader.albumW
                        Layout.minimumWidth: 0
                        Layout.maximumWidth: libSongsHeader.albumW
                        Layout.preferredHeight: 18
                        RowLayout {
                            anchors.left: parent.left
                            anchors.right: parent.right
                            anchors.verticalCenter: parent.verticalCenter
                            spacing: 4
                            Text {
                                Layout.maximumWidth: Math.max(0, parent.width - (root.sortKey === "album" ? 14 : 0))
                                elide: Text.ElideRight
                                text: Strings.t("ASE.Web.Music.SongsListHeaders.album")
                                font.family: Typography.fontFamily
                                font.pixelSize: 12
                                font.weight: root.sortKey === "album" ? Font.DemiBold : Font.Normal
                                color: (root.sortKey === "album" || hdrAlbumMouse.containsMouse) ? Theme.systemPrimary : Theme.systemSecondary
                            }
                            SvgIcon {
                                visible: root.sortKey === "album"
                                Layout.preferredWidth: 10
                                Layout.preferredHeight: 10
                                iconWidth: 10
                                iconHeight: 10
                                rotation: root.sortAsc ? 180 : 0
                                source: "qrc:/icons/ui/arrow-down.svg"
                                iconColor: Theme.systemPrimary
                            }
                            Item { Layout.fillWidth: true }
                        }
                        MouseArea {
                            id: hdrAlbumMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            onClicked: root.toggleSort("album")
                        }
                    }

                    Item {
                        Layout.preferredWidth: 40
                        Layout.minimumWidth: 40
                        Layout.maximumWidth: 40
                        Layout.preferredHeight: 18
                        RowLayout {
                            anchors.right: parent.right
                            anchors.verticalCenter: parent.verticalCenter
                            spacing: 3
                            Text {
                                text: Strings.t("ASE.Web.Music.SongsListHeaders.time")
                                font.family: Typography.fontFamily
                                font.pixelSize: 12
                                font.weight: root.sortKey === "time" ? Font.DemiBold : Font.Normal
                                color: (root.sortKey === "time" || hdrTimeMouse.containsMouse) ? Theme.systemPrimary : Theme.systemSecondary
                            }
                            SvgIcon {
                                visible: root.sortKey === "time"
                                Layout.preferredWidth: 10
                                Layout.preferredHeight: 10
                                iconWidth: 10
                                iconHeight: 10
                                rotation: root.sortAsc ? 180 : 0
                                source: "qrc:/icons/ui/arrow-down.svg"
                                iconColor: Theme.systemPrimary
                            }
                        }
                        MouseArea {
                            id: hdrTimeMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            onClicked: root.toggleSort("time")
                        }
                    }

                    Item { Layout.preferredWidth: 66; Layout.preferredHeight: 18 }
                }
            }

            TrackSelection {
                id: songsSelection
                tracks: root.sortedTracks
            }

            RowWindow {
                id: songRows
                Layout.fillWidth: true
                Layout.preferredHeight: implicitHeight
                count: root.sortedTracks.length
                readonly property var firstTrackRow: rowPool.count > 0 ? rowPool.itemAt(0) : null
                rowHeight: firstTrackRow ? firstTrackRow.baseHeight : 56
                extraHeight: row => firstTrackRow ? firstTrackRow.extraLinesHeight(root.sortedTracks[row]) : 0
                spacing: libraryTracksCol.spacing
                active: true
                viewTop: root.scrollY - libraryTracksLoader.y - y
                viewHeight: root.viewportHeight

                Repeater {
                    id: rowPool
                    model: songRows.slotCount
                    delegate: TrackRow {
                        required property int index
                        rowIndex: songRows.rowAt(index)
                        visible: rowIndex >= 0
                        y: songRows.rowTop(rowIndex)
                        width: songRows.width
                        trackData: root.sortedTracks[rowIndex] || ({})
                        selection: songsSelection
                        isPlaylist: true
                        showNumber: false
                        showArtwork: true
                        activeTrackId: root.activeTrackId
                        highlightedTrackId: root.highlightedTrackId
                        isPlaying: root.isPlaying
                        onPlayRequested: (trackData, rowIndex) => root.playTrackListRequested(root.sortedTracks, rowIndex)
                        onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                        onArtistClicked: (aid, aname) => root.artistClicked(aid, aname)
                        onAlbumClicked: (albid, albname, tid, tkind) => root.albumClicked(albid, albname, tid, tkind)
                        onToggleFavoriteRequested: (payload) => root.toggleFavoriteRequested(payload)
                    }
                }
            }
        }
    }
}
