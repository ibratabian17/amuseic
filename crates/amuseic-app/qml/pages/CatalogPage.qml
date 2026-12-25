import QtQuick
import QtQuick.Layouts
import QtQuick.Effects
import "../singletons"
import "../components"

// @slot CatalogPage routeKind=root.routeKind shelves=root.shelves tracks=root.tracks
ColumnLayout {
    id: root
    property var appBridge: null
    property string routeKind: ""
    property string replaySummaryJson: ""
    property string concertGeoHash: ""
    property string concertLocationName: ""
    property string concertDatePreset: "all"
    property string concertGenreId: ""
    property string concertGenresJson: "[]"
    property string chartKind: ""
    property string chartGenreId: ""
    readonly property var parsedReplaySummary: {
        if (!replaySummaryJson || replaySummaryJson.length === 0) return null
        try {
            const parsed = JSON.parse(replaySummaryJson)
            return (parsed && typeof parsed === "object") ? parsed : null
        } catch (e) {
            return null
        }
    }
    readonly property bool hasReplaySummaryMetrics: parsedReplaySummary !== null && (Number(parsedReplaySummary.totalMinutes || 0) > 0 || Number(parsedReplaySummary.songsCount || 0) > 0 || Number(parsedReplaySummary.artistsCount || 0) > 0 || Number(parsedReplaySummary.albumsCount || 0) > 0)
    property string shareUrl: ""
    property string subtitle: ""
    property var shelves: []
    property var tracks: []
    property bool pageActive: true
    property int gutter: 25
    property real scrollY: 0
    property real viewportHeight: 0
    property real yOffset: 0
    signal itemActivated(string routePath)
    signal playRequested(var payload)
    signal playTrackListRequested(var tracks, int startIndex)
    signal contextMenuRequested(var payload, real gx, real gy)
    signal seeAllRequested(var shelfPayload)
    signal concertFilterChanged(string geoHash, string locName, string datePreset, string genreId)
    signal chartFilterChanged(string chartKind, string genreId)

    TrackSelection {
        id: tracksSelection
        tracks: root.tracks
    }

    function tOr(key, fallback) {
        const v = Strings.t(key)
        return (!v || v === key) ? fallback : v
    }

    function formatConcertDate(iso, tz, mode) {
        if (!iso || iso.length === 0) return mode === "badge" ? { month: "", day: "" } : ""
        const d = new Date(iso)
        if (isNaN(d.getTime())) return mode === "badge" ? { month: "", day: "" } : ""
        const loc = (root.appBridge && root.appBridge.active_locale && root.appBridge.active_locale.length > 0)
            ? root.appBridge.active_locale
            : undefined
        function fmt(opts) {
            const o = Object.assign({}, opts)
            if (tz && tz.length > 0) o.timeZone = tz
            try {
                return new Intl.DateTimeFormat(loc, o).format(d)
            } catch (e) {
                delete o.timeZone
                try {
                    return new Intl.DateTimeFormat(loc, o).format(d)
                } catch (e2) {
                    return ""
                }
            }
        }
        if (mode === "badge") {
            return {
                month: fmt({ month: "short" }),
                day: fmt({ day: "numeric" })
            }
        }
        const dayStr = fmt({ weekday: "long", day: "numeric", month: "short" })
        const timeStr = fmt({ hour: "2-digit", minute: "2-digit", hour12: false })
        if (dayStr && timeStr) return dayStr + " · " + timeStr
        return dayStr || timeStr
    }

    function badgePartsFor(item) {
        if (item && item.concert_start_iso && item.concert_start_iso.length > 0) {
            const b = formatConcertDate(item.concert_start_iso, item.concert_timezone || "", "badge")
            if (b.month || b.day) return b
        }
        const raw = (item && item.eyebrow) ? String(item.eyebrow) : ""
        const parts = raw.split("|")
        return {
            month: parts.length > 0 ? parts[0] : "",
            day: parts.length > 1 ? parts[1] : ""
        }
    }


    readonly property var concertDatePresets: [
        { key: "today", label: tOr("ASE.Web.Music.DatePicker.Preset.Today", "Today") },
        { key: "tomorrow", label: tOr("ASE.Web.Music.DatePicker.Preset.Tomorrow", "Tomorrow") },
        { key: "this-weekend", label: tOr("ASE.Web.Music.DatePicker.Preset.ThisWeekend", "This Weekend") },
        { key: "next-weekend", label: tOr("ASE.Web.Music.DatePicker.Preset.NextWeekend", "Next Weekend") },
        { key: "this-month", label: tOr("ASE.Web.Music.DatePicker.Preset.ThisMonth", "This Month") }
    ]

    readonly property var musicGenres: [
        { id: "", label: "All Genres" },
        { id: "14", label: "Pop" },
        { id: "18", label: "Hip-Hop/Rap" },
        { id: "15", label: "R&B/Soul" },
        { id: "21", label: "Rock" },
        { id: "7", label: "Electronic" },
        { id: "20", label: "Alternative" },
        { id: "6", label: "Country" },
        { id: "12", label: "Latin" },
        { id: "51", label: "K-Pop" },
        { id: "27", label: "J-Pop" },
        { id: "11", label: "Jazz" },
        { id: "5", label: "Classical" },
        { id: "17", label: "Dance" },
        { id: "100020", label: "Indie" }
    ]

    readonly property var parsedConcertGenres: {
        const allLabel = tOr("ASE.Web.Music.Filter.All", "All")
        try {
            const arr = JSON.parse(root.concertGenresJson || "[]")
            if (Array.isArray(arr) && arr.length > 0) {
                const out = [{ id: "", label: allLabel }]
                for (let i = 0; i < arr.length; i++) {
                    if (arr[i] && arr[i].id && arr[i].name) {
                        out.push({ id: String(arr[i].id), label: String(arr[i].name) })
                    }
                }
                if (out.length > 1) return out
            }
        } catch (e) {}
        const fallback = [{ id: "", label: allLabel }]
        for (let i = 1; i < musicGenres.length; i++) fallback.push(musicGenres[i])
        return fallback
    }

    readonly property var chartKinds: [
        { key: "", label: "All Charts" },
        { key: "top-songs", label: Strings.t("Amuseic.Detail.TopSongs") },
        { key: "top-albums", label: "Top Albums" },
        { key: "top-playlists", label: "Top Playlists" },
        { key: "top-music-videos", label: Strings.t("ASE.Web.Music.SideBar.MusicVideos") },
        { key: "city-charts", label: "City Charts" },
        { key: "daily-top-100", label: "Daily Top 100" }
    ]

    spacing: 20

    property bool cityMenuOpen: false
    property bool dateMenuOpen: false
    property bool genreMenuOpen: false
    property bool chartGenreMenuOpen: false

    property var recentLocations: []
    readonly property var liveLocationResults: {
        if (!root.appBridge) return []
        try {
            const arr = JSON.parse(root.appBridge.concert_location_results_json || "[]")
            return Array.isArray(arr) ? arr : []
        } catch (e) {
            return []
        }
    }

    // Calendar date picker state
    property int calYear: (new Date()).getFullYear()
    property int calMonth: (new Date()).getMonth() // 0..11
    property string pendingDatePreset: ""
    property string pendingStartIso: ""
    property string pendingEndIso: ""

    Component.onCompleted: {
        loadRecentLocations()
        syncDatePickerFromActive()
    }
    onAppBridgeChanged: loadRecentLocations()
    onConcertDatePresetChanged: syncDatePickerFromActive()

    function loadRecentLocations() {
        if (!root.appBridge) return
        try {
            const arr = JSON.parse(root.appBridge.load_concert_recent_locations_json() || "[]")
            if (Array.isArray(arr)) root.recentLocations = arr
        } catch (e) {
            root.recentLocations = []
        }
    }

    function selectConcertLocation(geohash, name, subtitle) {
        if (geohash && geohash.length > 0 && name && name.length > 0 && root.appBridge) {
            const next = [{ geohash: geohash, name: name, subtitle: subtitle || "" }]
            for (let i = 0; i < root.recentLocations.length && next.length < 5; i++) {
                const it = root.recentLocations[i]
                if (it && it.geohash && it.geohash !== geohash) next.push(it)
            }
            root.recentLocations = next
            root.appBridge.save_concert_recent_locations_json(JSON.stringify(next))
        }
        root.cityMenuOpen = false
        root.concertFilterChanged(geohash || "", name || "", root.concertDatePreset, root.concertGenreId)
    }

    function clearRecentLocations() {
        root.recentLocations = []
        if (root.appBridge) root.appBridge.save_concert_recent_locations_json("[]")
    }

    function syncDatePickerFromActive() {
        const cur = root.concertDatePreset || "all"
        if (cur === "all") {
            root.pendingDatePreset = ""
            root.pendingStartIso = ""
            root.pendingEndIso = ""
        } else if (cur.indexOf("..") !== -1) {
            const parts = cur.split("..")
            root.pendingDatePreset = ""
            root.pendingStartIso = parts[0] || ""
            root.pendingEndIso = parts[1] || ""
        } else if (/^\d{4}-\d{2}-\d{2}$/.test(cur)) {
            root.pendingDatePreset = ""
            root.pendingStartIso = cur
            root.pendingEndIso = ""
        } else {
            root.pendingDatePreset = cur
            root.pendingStartIso = ""
            root.pendingEndIso = ""
        }
    }

    function pad2(n) { return n < 10 ? ("0" + n) : String(n) }
    function isoDateOf(y, m, d) { return y + "-" + pad2(m + 1) + "-" + pad2(d) }
    function todayIso() {
        const now = new Date()
        return isoDateOf(now.getFullYear(), now.getMonth(), now.getDate())
    }

    function calMonthLabel(y, m) {
        const d = new Date(y, m, 1)
        const loc = (root.appBridge && root.appBridge.active_locale && root.appBridge.active_locale.length > 0)
            ? root.appBridge.active_locale : undefined
        try {
            return new Intl.DateTimeFormat(loc, { month: "long", year: "numeric" }).format(d)
        } catch (e) {
            return d.toDateString()
        }
    }

    function calWeekdayLabels() {
        const loc = (root.appBridge && root.appBridge.active_locale && root.appBridge.active_locale.length > 0)
            ? root.appBridge.active_locale : undefined
        const out = []
        // 2026-12-20 is a Sunday
        for (let i = 0; i < 7; i++) {
            const d = new Date(2026, 11, 20 + i)
            try {
                out.push(new Intl.DateTimeFormat(loc, { weekday: "short" }).format(d).toUpperCase())
            } catch (e) {
                out.push(["SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"][i])
            }
        }
        return out
    }

    function calCells(y, m) {
        const firstDow = (new Date(y, m, 1)).getDay() // 0=Sun
        const daysInMonth = (new Date(y, m + 1, 0)).getDate()
        const tIso = todayIso()
        const cells = []
        for (let i = 0; i < firstDow; i++) {
            cells.push({ day: 0, iso: "", disabled: true, isToday: false })
        }
        for (let d = 1; d <= daysInMonth; d++) {
            const iso = isoDateOf(y, m, d)
            cells.push({
                day: d,
                iso: iso,
                disabled: iso < tIso,
                isToday: iso === tIso
            })
        }
        return cells
    }

    function activeCityLabel() {
        if (root.concertLocationName && root.concertLocationName.length > 0) return root.concertLocationName
        const gh = root.concertGeoHash || ""
        if (gh.length > 0) {
            for (let i = 0; i < root.recentLocations.length; i++) {
                if (root.recentLocations[i] && root.recentLocations[i].geohash === gh) return root.recentLocations[i].name
            }
        }
        return tOr("MusicUI.ConcertsHub.FacetItem.Location", "Location")
    }

    function activeDateLabel() {
        const cur = root.concertDatePreset || "all"
        if (cur === "all") return tOr("MusicUI.ConcertsHub.FacetItem.Date", "Dates")
        for (let i = 0; i < concertDatePresets.length; i++) {
            if (concertDatePresets[i].key === cur) return concertDatePresets[i].label
        }
        if (cur === "this-week") return tOr("ASE.Web.Music.DatePicker.Preset.Today", "Today")
        const loc = (root.appBridge && root.appBridge.active_locale && root.appBridge.active_locale.length > 0)
            ? root.appBridge.active_locale : undefined
        function fmtShort(iso) {
            const m = iso.match(/^(\d{4})-(\d{2})-(\d{2})$/)
            if (!m) return iso
            const d = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]))
            try {
                return new Intl.DateTimeFormat(loc, { day: "numeric", month: "short" }).format(d)
            } catch (e) {
                return iso
            }
        }
        if (cur.indexOf("..") !== -1) {
            const p = cur.split("..")
            return fmtShort(p[0]) + " – " + fmtShort(p[1])
        }
        return fmtShort(cur)
    }

    function genreLabelFor(gid, fallback) {
        const list = root.routeKind === "concerts" ? root.parsedConcertGenres : root.musicGenres
        for (let i = 0; i < list.length; i++) {
            if (list[i].id === (gid || "")) {
                return list[i].id === "" ? fallback : list[i].label
            }
        }
        return fallback
    }

    Timer {
        id: locSearchTimer
        interval: 300
        repeat: false
        property string pendingQuery: ""
        onTriggered: {
            if (root.appBridge) root.appBridge.search_concert_locations(pendingQuery)
        }
    }

    Rectangle {
        visible: root.routeKind === "replay"
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        implicitHeight: replayHeroRow.implicitHeight + 40
        radius: 14
        color: Theme.shelfBg
        border.width: 1
        border.color: Theme.navigationBorderColor

        RowLayout {
            id: replayHeroRow
            anchors.fill: parent
            anchors.margins: 20
            spacing: 16

            ColumnLayout {
                Layout.fillWidth: true
                spacing: 4

                Text {
                    Layout.fillWidth: true
                    text: "Apple Music Replay"
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.title2Size
                    font.weight: Font.Bold
                    color: Theme.systemPrimary
                }

                Text {
                    Layout.fillWidth: true
                    text: (root.subtitle && root.subtitle.length > 0) ? root.subtitle : "Your year in music, highlights, and top songs all in one place."
                    wrapMode: Text.WordWrap
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemSecondary
                }
            }

            // @style Button.primary hover=replayBtnM.containsMouse pressed=replayBtnM.pressed morph
            Rectangle {
                Layout.preferredWidth: replayBtnTxt.implicitWidth + 28
                Layout.preferredHeight: 36
                radius: 18
                color: replayBtnM.containsMouse ? Qt.darker(Theme.systemRed, 1.08) : Theme.systemRed

                // @style Button.primary kind=text hover=replayBtnM.containsMouse pressed=replayBtnM.pressed
                Text {
                    id: replayBtnTxt
                    anchors.centerIn: parent
                    text: "Open Apple Music Replay"
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.calloutSize
                    font.weight: Font.DemiBold
                    color: "#ffffff"
                }

                MouseArea {
                    id: replayBtnM
                    anchors.fill: parent
                    hoverEnabled: true
                    onClicked: Qt.openUrlExternally((root.shareUrl && root.shareUrl.length > 0) ? root.shareUrl : "https://replay.music.apple.com")
                }
            }
        }
    }

    GridLayout {
        visible: root.routeKind === "replay" && root.hasReplaySummaryMetrics
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        columns: root.width >= 760 ? 4 : 2
        columnSpacing: 12
        rowSpacing: 12

        Repeater {
            model: {
                const s = root.parsedReplaySummary
                if (!s) return []
                const cards = []
                if (Number(s.totalMinutes || 0) > 0) {
                    cards.push({ label: Strings.t("Amuseic.Replay.MinutesListened"), value: Number(s.totalMinutes).toLocaleString() })
                }
                if (Number(s.songsCount || 0) > 0) {
                    cards.push({ label: Strings.t("Amuseic.Replay.SongsPlayed"), value: Number(s.songsCount).toLocaleString() })
                }
                if (Number(s.artistsCount || 0) > 0) {
                    cards.push({ label: Strings.t("Amuseic.Replay.ArtistsPlayed"), value: Number(s.artistsCount).toLocaleString() })
                }
                if (Number(s.albumsCount || 0) > 0) {
                    cards.push({ label: Strings.t("Amuseic.Replay.AlbumsPlayed"), value: Number(s.albumsCount).toLocaleString() })
                }
                return cards
            }
            delegate: Rectangle {
                required property var modelData
                Layout.fillWidth: true
                implicitHeight: 82
                radius: 12
                color: Theme.shelfBg
                border.width: 1
                border.color: Theme.navigationBorderColor

                ColumnLayout {
                    anchors.fill: parent
                    anchors.margins: 14
                    spacing: 4

                    Text {
                        Layout.fillWidth: true
                        text: modelData.value
                        elide: Text.ElideRight
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.title2Size
                        font.weight: Font.Bold
                        color: Theme.systemPrimary
                    }

                    Text {
                        Layout.fillWidth: true
                        text: modelData.label
                        elide: Text.ElideRight
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        color: Theme.systemSecondary
                    }
                }
            }
        }
    }

    ColumnLayout {
        visible: root.routeKind === "charts"
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        spacing: 8

        Flow {
            Layout.fillWidth: true
            spacing: 8

            Repeater {
                model: root.chartKinds
                // @style "CatalogPage > .pill" hover=ckM.containsMouse selected=active morph
                delegate: Rectangle {
                    required property var modelData
                    readonly property bool active: (root.chartKind || "") === modelData.key
                    width: ckTxt.implicitWidth + 22
                    height: 30
                    radius: 15
                    color: active ? Theme.systemRed : (ckM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary)

                    // @style "CatalogPage > .pill" kind=text hover=ckM.containsMouse selected=active
                    Text {
                        id: ckTxt
                        anchors.centerIn: parent
                        text: modelData.label
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.weight: active ? Font.DemiBold : Font.Medium
                        color: active ? "#ffffff" : Theme.systemPrimary
                    }

                    MouseArea {
                        id: ckM
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: {
                            root.chartGenreMenuOpen = false
                            root.chartFilterChanged(modelData.key, root.chartGenreId)
                        }
                    }
                }
            }

            // @style "CatalogPage > .pill" hover=chartGenreM.containsMouse selected=isFiltered morph
            Rectangle {
                readonly property bool isFiltered: (root.chartGenreId || "").length > 0
                width: chartGenreRow.implicitWidth + 22
                height: 30
                radius: 15
                color: isFiltered ? Theme.systemRed : (chartGenreM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary)

                Row {
                    id: chartGenreRow
                    anchors.centerIn: parent
                    spacing: 6

                    // @style "CatalogPage > .pill" kind=text hover=chartGenreM.containsMouse selected=parent.parent.isFiltered
                    Text {
                        anchors.verticalCenter: parent.verticalCenter
                        text: root.genreLabelFor(root.chartGenreId, "All Genres")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.weight: Font.Medium
                        color: parent.parent.isFiltered ? "#ffffff" : Theme.systemPrimary
                    }

                    // @style "CatalogPage > .pill" kind=icon hover=chartGenreM.containsMouse selected=parent.parent.isFiltered
                    SvgIcon {
                        anchors.verticalCenter: parent.verticalCenter
                        width: 9
                        height: 9
                        iconWidth: 9
                        iconHeight: 9
                        rotation: root.chartGenreMenuOpen ? 180 : 0
                        source: "qrc:/icons/ui/chevron-down.svg"
                        iconColor: parent.parent.isFiltered ? "#ffffff" : Theme.systemSecondary
                    }
                }

                MouseArea {
                    id: chartGenreM
                    anchors.fill: parent
                    hoverEnabled: true
                    onClicked: root.chartGenreMenuOpen = !root.chartGenreMenuOpen
                }
            }
        }

        Rectangle {
            visible: root.chartGenreMenuOpen
            Layout.maximumWidth: 560
            Layout.fillWidth: true
            implicitHeight: chartGenreFlow.implicitHeight + 16
            radius: 12
            color: Theme.isDark ? "#f2242428" : "#f7ffffff"
            border.width: 1
            border.color: Theme.glassMaterialInnerStroke

            Flow {
                id: chartGenreFlow
                anchors.fill: parent
                anchors.margins: 8
                spacing: 6

                Repeater {
                    model: root.musicGenres
                    // @style "CatalogPage > .pill" hover=cgfM.containsMouse selected=active morph
                    delegate: Rectangle {
                        required property var modelData
                        readonly property bool active: (root.chartGenreId || "") === modelData.id
                        width: cgfTxt.implicitWidth + 20
                        height: 28
                        radius: 14
                        color: active ? Theme.systemRed : (cgfM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary)

                        // @style "CatalogPage > .pill" kind=text hover=cgfM.containsMouse selected=active
                        Text {
                            id: cgfTxt
                            anchors.centerIn: parent
                            text: modelData.label
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.subheadSize
                            font.weight: active ? Font.DemiBold : Font.Medium
                            color: active ? "#ffffff" : Theme.systemPrimary
                        }

                        MouseArea {
                            id: cgfM
                            anchors.fill: parent
                            hoverEnabled: true
                            onClicked: {
                                root.chartGenreMenuOpen = false
                                root.chartFilterChanged(root.chartKind, modelData.id)
                            }
                        }
                    }
                }
            }
        }
    }

    // Concerts Filter Bar (Apple Music Web style)
    ColumnLayout {
        visible: root.routeKind === "concerts"
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        spacing: 10

        Row {
            spacing: 8

            // Location pill
            // @style "CatalogPage > .pill" hover=locChipM.containsMouse selected=isFiltered morph
            Rectangle {
                readonly property bool isFiltered: (root.concertGeoHash || "").length > 0
                width: locChipRow.implicitWidth + 28
                height: 34
                radius: 17
                color: isFiltered
                    ? "#007AFF"
                    : (locChipM.containsMouse ? Theme.systemQuinary : Theme.pageBg)
                border.width: isFiltered ? 0 : 1
                border.color: root.cityMenuOpen ? Theme.systemPrimary : Theme.navigationBorderColor

                Row {
                    id: locChipRow
                    anchors.centerIn: parent
                    spacing: 6

                    // @style "CatalogPage > .pill" kind=icon hover=locChipM.containsMouse selected=parent.parent.isFiltered
                    SvgIcon {
                        anchors.verticalCenter: parent.verticalCenter
                        width: 13
                        height: 13
                        iconWidth: 13
                        iconHeight: 13
                        source: "qrc:/icons/actions/pin.svg"
                        iconColor: parent.parent.isFiltered ? "#ffffff" : Theme.systemPrimary
                    }

                    // @style "CatalogPage > .pill" kind=text hover=locChipM.containsMouse selected=parent.parent.isFiltered
                    Text {
                        anchors.verticalCenter: parent.verticalCenter
                        text: root.activeCityLabel()
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.weight: Font.DemiBold
                        color: parent.parent.isFiltered ? "#ffffff" : Theme.systemPrimary
                    }
                }

                MouseArea {
                    id: locChipM
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        root.dateMenuOpen = false
                        root.genreMenuOpen = false
                        root.cityMenuOpen = !root.cityMenuOpen
                        if (root.cityMenuOpen) {
                            root.loadRecentLocations()
                            Qt.callLater(() => locSearchInput.forceActiveFocus())
                        }
                    }
                }
            }

            // Dates pill
            // @style "CatalogPage > .pill" hover=dateChipM.containsMouse selected=isFiltered morph
            Rectangle {
                readonly property bool isFiltered: (root.concertDatePreset || "all") !== "all"
                width: dateChipRow.implicitWidth + 28
                height: 34
                radius: 17
                color: isFiltered
                    ? "#007AFF"
                    : (dateChipM.containsMouse ? Theme.systemQuinary : Theme.pageBg)
                border.width: isFiltered ? 0 : 1
                border.color: root.dateMenuOpen ? Theme.systemPrimary : Theme.navigationBorderColor

                Row {
                    id: dateChipRow
                    anchors.centerIn: parent
                    spacing: 6

                    // @style "CatalogPage > .pill" kind=text hover=dateChipM.containsMouse selected=parent.parent.isFiltered
                    Text {
                        anchors.verticalCenter: parent.verticalCenter
                        text: root.activeDateLabel()
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.weight: Font.DemiBold
                        color: parent.parent.isFiltered ? "#ffffff" : Theme.systemPrimary
                    }
                }

                MouseArea {
                    id: dateChipM
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        root.cityMenuOpen = false
                        root.genreMenuOpen = false
                        root.dateMenuOpen = !root.dateMenuOpen
                        if (root.dateMenuOpen) root.syncDatePickerFromActive()
                    }
                }
            }

            // Genres pill
            // @style "CatalogPage > .pill" hover=genreChipM.containsMouse selected=isFiltered morph
            Rectangle {
                readonly property bool isFiltered: (root.concertGenreId || "").length > 0
                width: genreChipRow.implicitWidth + 28
                height: 34
                radius: 17
                color: isFiltered
                    ? "#007AFF"
                    : (genreChipM.containsMouse ? Theme.systemQuinary : Theme.pageBg)
                border.width: isFiltered ? 0 : 1
                border.color: root.genreMenuOpen ? Theme.systemPrimary : Theme.navigationBorderColor

                Row {
                    id: genreChipRow
                    anchors.centerIn: parent
                    spacing: 6

                    // @style "CatalogPage > .pill" kind=text hover=genreChipM.containsMouse selected=parent.parent.isFiltered
                    Text {
                        anchors.verticalCenter: parent.verticalCenter
                        text: root.genreLabelFor(root.concertGenreId, root.tOr("MusicUI.ConcertsHub.FacetItem.Genre", Strings.t("Amuseic.Library.Genres")))
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.weight: Font.DemiBold
                        color: parent.parent.isFiltered ? "#ffffff" : Theme.systemPrimary
                    }
                }

                MouseArea {
                    id: genreChipM
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        root.cityMenuOpen = false
                        root.dateMenuOpen = false
                        root.genreMenuOpen = !root.genreMenuOpen
                    }
                }
            }
        }

        // Location Search + Recents Popover
        // @style ContextMenu
        Rectangle {
            visible: root.cityMenuOpen
            Layout.maximumWidth: 340
            Layout.fillWidth: true
            implicitHeight: locPopoverCol.implicitHeight + 24
            radius: 14
            color: Theme.isDark ? "#f5242428" : "#fcffffff"
            border.width: 1
            border.color: Theme.navigationBorderColor

            ColumnLayout {
                id: locPopoverCol
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.top: parent.top
                anchors.margins: 12
                spacing: 10

                // Search input
                // @style "Window Input" focus=locSearchInput.activeFocus
                Rectangle {
                    Layout.fillWidth: true
                    height: 34
                    radius: 10
                    color: Theme.systemQuinary
                    border.width: locSearchInput.activeFocus ? 1.5 : 1
                    border.color: locSearchInput.activeFocus ? "#007AFF" : Theme.navigationBorderColor

                    RowLayout {
                        anchors.fill: parent
                        anchors.leftMargin: 10
                        anchors.rightMargin: 8
                        spacing: 6

                        SvgIcon {
                            Layout.preferredWidth: 13
                            Layout.preferredHeight: 13
                            iconWidth: 13
                            iconHeight: 13
                            source: "qrc:/icons/actions/pin.svg"
                            iconColor: Theme.systemSecondary
                        }

                        Item {
                            Layout.fillWidth: true
                            Layout.fillHeight: true

                            Text {
                                visible: locSearchInput.text.length === 0
                                anchors.verticalCenter: parent.verticalCenter
                                text: root.tOr("MusicUI.ConcertsHub.LocationPicker.Placeholder", "Search city...")
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.calloutSize
                                color: Theme.systemTertiary
                            }

                            TextInput {
                                id: locSearchInput
                                anchors.fill: parent
                                verticalAlignment: TextInput.AlignVCenter
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.calloutSize
                                color: Theme.systemPrimary
                                clip: true
                                selectByMouse: true
                                onTextChanged: {
                                    const q = text.trim()
                                    if (q.length >= 2) {
                                        locSearchTimer.pendingQuery = q
                                        locSearchTimer.restart()
                                    } else {
                                        locSearchTimer.stop()
                                    }
                                }
                            }
                        }

                        Spinner {
                            visible: root.appBridge && root.appBridge.concert_location_busy
                            running: visible
                            Layout.preferredWidth: 16
                            Layout.preferredHeight: 16
                        }

                        Rectangle {
                            visible: locSearchInput.text.length > 0 && !(root.appBridge && root.appBridge.concert_location_busy)
                            Layout.preferredWidth: 18
                            Layout.preferredHeight: 18
                            radius: 9
                            color: Theme.systemQuaternary

                            SvgIcon {
                                anchors.centerIn: parent
                                width: 8
                                height: 8
                                iconWidth: 8
                                iconHeight: 8
                                source: "qrc:/icons/ui/close.svg"
                                iconColor: Theme.systemPrimary
                            }

                            MouseArea {
                                anchors.fill: parent
                                cursorShape: Qt.PointingHandCursor
                                onClicked: locSearchInput.text = ""
                            }
                        }
                    }
                }

                // Live geocoding results
                ColumnLayout {
                    visible: locSearchInput.text.trim().length >= 2
                    Layout.fillWidth: true
                    spacing: 2

                    Text {
                        visible: !(root.appBridge && root.appBridge.concert_location_busy) && root.liveLocationResults.length === 0
                        Layout.fillWidth: true
                        Layout.topMargin: 4
                        Layout.bottomMargin: 4
                        text: root.tOr("ASE.Web.Music.Search.NoResults", "No results")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.subheadSize
                        color: Theme.systemSecondary
                    }

                    Repeater {
                        model: root.liveLocationResults
                        delegate: Rectangle {
                            required property var modelData
                            Layout.fillWidth: true
                            implicitHeight: 44
                            radius: 8
                            color: liveLocM.containsMouse ? Theme.systemQuinary : "transparent"

                            RowLayout {
                                anchors.fill: parent
                                anchors.leftMargin: 8
                                anchors.rightMargin: 8
                                spacing: 10

                                SvgIcon {
                                    Layout.preferredWidth: 13
                                    Layout.preferredHeight: 13
                                    iconWidth: 13
                                    iconHeight: 13
                                    source: "qrc:/icons/actions/pin.svg"
                                    iconColor: Theme.systemSecondary
                                }

                                ColumnLayout {
                                    Layout.fillWidth: true
                                    spacing: 1

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.name || ""
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.calloutSize
                                        font.weight: Font.DemiBold
                                        color: Theme.systemPrimary
                                    }

                                    Text {
                                        visible: (modelData.subtitle || "").length > 0
                                        Layout.fillWidth: true
                                        text: modelData.subtitle || ""
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.caption1Size
                                        color: Theme.systemSecondary
                                    }
                                }
                            }

                            MouseArea {
                                id: liveLocM
                                anchors.fill: parent
                                hoverEnabled: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    locSearchInput.text = ""
                                    root.selectConcertLocation(modelData.geohash, modelData.name, modelData.subtitle)
                                }
                            }
                        }
                    }
                }

                // Recents section (when search is empty)
                ColumnLayout {
                    visible: locSearchInput.text.trim().length < 2 && root.recentLocations.length > 0
                    Layout.fillWidth: true
                    spacing: 2

                    RowLayout {
                        Layout.fillWidth: true
                        Layout.leftMargin: 4
                        Layout.rightMargin: 4

                        Text {
                            Layout.fillWidth: true
                            text: root.tOr("ASE.Web.Music.Search.Recents", "Recents")
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.caption1Size
                            font.weight: Font.DemiBold
                            color: Theme.systemSecondary
                        }

                        Text {
                            text: root.tOr("FUSE.Search.Clear", "Clear")
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.caption1Size
                            font.weight: Font.Medium
                            color: clearRecM.containsMouse ? Theme.systemPrimary : Theme.systemSecondary

                            MouseArea {
                                id: clearRecM
                                anchors.fill: parent
                                hoverEnabled: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: root.clearRecentLocations()
                            }
                        }
                    }

                    Repeater {
                        model: root.recentLocations
                        delegate: Rectangle {
                            required property var modelData
                            Layout.fillWidth: true
                            implicitHeight: 42
                            radius: 8
                            color: recLocM.containsMouse ? Theme.systemQuinary : "transparent"

                            RowLayout {
                                anchors.fill: parent
                                anchors.leftMargin: 8
                                anchors.rightMargin: 8
                                spacing: 10

                                SvgIcon {
                                    Layout.preferredWidth: 13
                                    Layout.preferredHeight: 13
                                    iconWidth: 13
                                    iconHeight: 13
                                    source: "qrc:/icons/actions/pin.svg"
                                    iconColor: Theme.systemSecondary
                                }

                                ColumnLayout {
                                    Layout.fillWidth: true
                                    spacing: 1

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.name || ""
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.calloutSize
                                        font.weight: Font.DemiBold
                                        color: Theme.systemPrimary
                                    }

                                    Text {
                                        visible: (modelData.subtitle || "").length > 0
                                        Layout.fillWidth: true
                                        text: modelData.subtitle || ""
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.caption1Size
                                        color: Theme.systemSecondary
                                    }
                                }
                            }

                            MouseArea {
                                id: recLocM
                                anchors.fill: parent
                                hoverEnabled: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: root.selectConcertLocation(modelData.geohash, modelData.name, modelData.subtitle)
                            }
                        }
                    }
                }

                // Clear active location filter option
                Rectangle {
                    visible: locSearchInput.text.trim().length < 2 && (root.concertGeoHash || "").length > 0
                    Layout.fillWidth: true
                    implicitHeight: 34
                    radius: 8
                    color: allCitiesM.containsMouse ? Theme.systemQuinary : "transparent"

                    Text {
                        anchors.verticalCenter: parent.verticalCenter
                        anchors.left: parent.left
                        anchors.leftMargin: 8
                        text: root.tOr("MusicUI.ConcertsHub.GlobalHub.AllCities", "All Cities (Global)")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.subheadSize
                        font.weight: Font.Medium
                        color: "#007AFF"
                    }

                    MouseArea {
                        id: allCitiesM
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            root.cityMenuOpen = false
                            root.concertFilterChanged("global", "", root.concertDatePreset, root.concertGenreId)
                        }
                    }
                }
            }
        }

        // Dates Popover (Presets + Interactive Monthly Calendar)
        // @style ContextMenu
        Rectangle {
            visible: root.dateMenuOpen
            Layout.maximumWidth: 340
            Layout.fillWidth: true
            implicitHeight: datePopoverCol.implicitHeight + 28
            radius: 16
            color: Theme.isDark ? "#f5242428" : "#fcffffff"
            border.width: 1
            border.color: Theme.navigationBorderColor

            ColumnLayout {
                id: datePopoverCol
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.top: parent.top
                anchors.margins: 14
                spacing: 12

                // Preset pills
                Flow {
                    Layout.fillWidth: true
                    spacing: 6

                    Repeater {
                        model: root.concertDatePresets
                        delegate: Rectangle {
                            required property var modelData
                            readonly property bool active: root.pendingDatePreset === modelData.key
                            width: dpPresetTxt.implicitWidth + 22
                            height: 30
                            radius: 15
                            color: active ? "#007AFF" : (dpPresetM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary)

                            Text {
                                id: dpPresetTxt
                                anchors.centerIn: parent
                                text: modelData.label
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.subheadSize
                                font.weight: active ? Font.DemiBold : Font.Medium
                                color: active ? "#ffffff" : Theme.systemPrimary
                            }

                            MouseArea {
                                id: dpPresetM
                                anchors.fill: parent
                                hoverEnabled: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    root.pendingDatePreset = modelData.key
                                    root.pendingStartIso = ""
                                    root.pendingEndIso = ""
                                }
                            }
                        }
                    }
                }

                // Month navigation header
                RowLayout {
                    Layout.fillWidth: true

                    Text {
                        Layout.fillWidth: true
                        text: root.calMonthLabel(root.calYear, root.calMonth)
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.weight: Font.Bold
                        color: Theme.systemPrimary
                    }

                    Rectangle {
                        width: 28
                        height: 28
                        radius: 14
                        color: prevMonM.containsMouse ? Theme.systemQuinary : "transparent"

                        SvgIcon {
                            anchors.centerIn: parent
                            width: 10
                            height: 10
                            iconWidth: 10
                            iconHeight: 10
                            rotation: 90
                            source: "qrc:/icons/ui/chevron-down.svg"
                            iconColor: Theme.systemPrimary
                        }

                        MouseArea {
                            id: prevMonM
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                if (root.calMonth === 0) {
                                    root.calMonth = 11
                                    root.calYear -= 1
                                } else {
                                    root.calMonth -= 1
                                }
                            }
                        }
                    }

                    Rectangle {
                        width: 28
                        height: 28
                        radius: 14
                        color: nextMonM.containsMouse ? Theme.systemQuinary : "transparent"

                        SvgIcon {
                            anchors.centerIn: parent
                            width: 10
                            height: 10
                            iconWidth: 10
                            iconHeight: 10
                            rotation: -90
                            source: "qrc:/icons/ui/chevron-down.svg"
                            iconColor: Theme.systemPrimary
                        }

                        MouseArea {
                            id: nextMonM
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                if (root.calMonth === 11) {
                                    root.calMonth = 0
                                    root.calYear += 1
                                } else {
                                    root.calMonth += 1
                                }
                            }
                        }
                    }
                }

                // Weekday labels
                GridLayout {
                    Layout.fillWidth: true
                    columns: 7
                    columnSpacing: 2

                    Repeater {
                        model: root.calWeekdayLabels()
                        delegate: Text {
                            required property string modelData
                            Layout.fillWidth: true
                            horizontalAlignment: Text.AlignHCenter
                            text: modelData
                            font.family: Typography.fontFamily
                            font.pixelSize: 10
                            font.weight: Font.DemiBold
                            color: Theme.systemTertiary
                        }
                    }
                }

                // Calendar days grid
                GridLayout {
                    Layout.fillWidth: true
                    columns: 7
                    columnSpacing: 2
                    rowSpacing: 4

                    Repeater {
                        model: root.calCells(root.calYear, root.calMonth)
                        delegate: Item {
                            required property var modelData
                            readonly property bool isStart: modelData.iso.length > 0 && modelData.iso === root.pendingStartIso
                            readonly property bool isEnd: modelData.iso.length > 0 && modelData.iso === root.pendingEndIso
                            readonly property bool inRange: modelData.iso.length > 0 && root.pendingStartIso.length > 0 && root.pendingEndIso.length > 0
                                && modelData.iso > root.pendingStartIso && modelData.iso < root.pendingEndIso
                            Layout.fillWidth: true
                            implicitHeight: 32

                            Rectangle {
                                anchors.centerIn: parent
                                width: 30
                                height: 30
                                radius: 15
                                color: (isStart || isEnd)
                                    ? "#007AFF"
                                    : (inRange ? "#33007AFF" : (calDayM.containsMouse && !modelData.disabled ? Theme.systemQuinary : "transparent"))
                                border.width: (modelData.isToday && !isStart && !isEnd) ? 1 : 0
                                border.color: Theme.systemSecondary
                            }

                            Text {
                                anchors.centerIn: parent
                                visible: modelData.day > 0
                                text: modelData.day > 0 ? String(modelData.day) : ""
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.subheadSize
                                font.weight: (isStart || isEnd || modelData.isToday) ? Font.DemiBold : Font.Normal
                                color: (isStart || isEnd)
                                    ? "#ffffff"
                                    : (modelData.disabled ? Theme.systemQuaternary : Theme.systemPrimary)
                            }

                            MouseArea {
                                id: calDayM
                                anchors.fill: parent
                                enabled: modelData.day > 0 && !modelData.disabled
                                hoverEnabled: enabled
                                cursorShape: enabled ? Qt.PointingHandCursor : Qt.ArrowCursor
                                onClicked: {
                                    root.pendingDatePreset = ""
                                    if (!root.pendingStartIso || (root.pendingStartIso && root.pendingEndIso)) {
                                        root.pendingStartIso = modelData.iso
                                        root.pendingEndIso = ""
                                    } else if (modelData.iso < root.pendingStartIso) {
                                        root.pendingStartIso = modelData.iso
                                    } else if (modelData.iso === root.pendingStartIso) {
                                        root.pendingEndIso = ""
                                    } else {
                                        root.pendingEndIso = modelData.iso
                                    }
                                }
                            }
                        }
                    }
                }

                // Action buttons
                RowLayout {
                    Layout.fillWidth: true
                    spacing: 8

                    // @style Button hover=clearDateM.containsMouse pressed=clearDateM.pressed morph
                    Rectangle {
                        visible: root.pendingDatePreset.length > 0 || root.pendingStartIso.length > 0 || (root.concertDatePreset || "all") !== "all"
                        Layout.preferredWidth: clearDateTxt.implicitWidth + 24
                        Layout.preferredHeight: 36
                        radius: 18
                        color: clearDateM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary

                        // @style Button kind=text hover=clearDateM.containsMouse pressed=clearDateM.pressed
                        Text {
                            id: clearDateTxt
                            anchors.centerIn: parent
                            text: root.tOr("FUSE.Search.Clear", "Clear")
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.calloutSize
                            font.weight: Font.Medium
                            color: Theme.systemPrimary
                        }

                        MouseArea {
                            id: clearDateM
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                root.pendingDatePreset = ""
                                root.pendingStartIso = ""
                                root.pendingEndIso = ""
                                root.dateMenuOpen = false
                                root.concertFilterChanged(root.concertGeoHash, root.concertLocationName, "all", root.concertGenreId)
                            }
                        }
                    }

                    // @style Button.primary hover=applyDateM.containsMouse pressed=applyDateM.pressed morph
                    Rectangle {
                        Layout.fillWidth: true
                        Layout.preferredHeight: 36
                        radius: 18
                        readonly property bool hasSelection: root.pendingDatePreset.length > 0 || root.pendingStartIso.length > 0
                        color: hasSelection
                            ? (applyDateM.containsMouse ? "#0066D6" : "#007AFF")
                            : Theme.systemQuaternary

                        // @style Button.primary kind=text hover=applyDateM.containsMouse pressed=applyDateM.pressed
                        Text {
                            anchors.centerIn: parent
                            text: root.tOr("MusicUI.ConcertsHub.Filter.Sheet.Submit", "Show Concerts")
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.calloutSize
                            font.weight: Font.DemiBold
                            color: "#ffffff"
                        }

                        MouseArea {
                            id: applyDateM
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                let target = "all"
                                if (root.pendingDatePreset.length > 0) {
                                    target = root.pendingDatePreset
                                } else if (root.pendingStartIso.length > 0 && root.pendingEndIso.length > 0) {
                                    target = root.pendingStartIso + ".." + root.pendingEndIso
                                } else if (root.pendingStartIso.length > 0) {
                                    target = root.pendingStartIso
                                }
                                root.dateMenuOpen = false
                                root.concertFilterChanged(root.concertGeoHash, root.concertLocationName, target, root.concertGenreId)
                            }
                        }
                    }
                }
            }
        }

        // Genres Scrollable Dropdown Popover
        // @style ContextMenu
        Rectangle {
            visible: root.genreMenuOpen
            Layout.preferredWidth: 220
            implicitHeight: Math.min(360, genreListView.contentHeight + 16)
            radius: 14
            color: Theme.isDark ? "#f5242428" : "#fcffffff"
            border.width: 1
            border.color: Theme.navigationBorderColor
            clip: true

            ListView {
                id: genreListView
                anchors.fill: parent
                anchors.margins: 8
                clip: true
                spacing: 2
                model: root.parsedConcertGenres
                delegate: Rectangle {
                    required property var modelData
                    readonly property bool active: (root.concertGenreId || "") === modelData.id
                    width: genreListView.width
                    height: 32
                    radius: 8
                    color: gfM.containsMouse ? Theme.systemQuinary : "transparent"

                    RowLayout {
                        anchors.fill: parent
                        anchors.leftMargin: 8
                        anchors.rightMargin: 8
                        spacing: 8

                        Item {
                            Layout.preferredWidth: 14
                            Layout.preferredHeight: 14

                            SvgIcon {
                                visible: active
                                anchors.centerIn: parent
                                width: 12
                                height: 12
                                iconWidth: 12
                                iconHeight: 12
                                source: "qrc:/icons/status/checkmark.svg"
                                iconColor: Theme.systemPrimary
                            }
                        }

                        Text {
                            Layout.fillWidth: true
                            text: modelData.label
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.calloutSize
                            font.weight: active ? Font.DemiBold : Font.Normal
                            color: Theme.systemPrimary
                        }
                    }

                    MouseArea {
                        id: gfM
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            root.genreMenuOpen = false
                            root.concertFilterChanged(root.concertGeoHash, root.concertLocationName, root.concertDatePreset, modelData.id)
                        }
                    }
                }
            }
        }
    }

    Text {
        visible: root.routeKind === "concerts" && root.shelves.length === 0
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.topMargin: 24
        text: Strings.t("MusicUI.ConcertsHub.NoConcerts.Description")
        font.family: Typography.fontFamily
        font.pixelSize: Typography.bodySize
        color: Theme.systemSecondary
    }

    Repeater {
        model: root.shelves
        delegate: Item {
            id: shelfSlot
            required property var modelData
            required property int index
            property real measuredHeight: 0
            property bool everLoaded: false
            Layout.fillWidth: true
            Layout.preferredHeight: shelfLoader.item
                ? Math.max(1, shelfLoader.item.implicitHeight)
                : (measuredHeight > 0 ? measuredHeight : 260)
            readonly property bool inRenderWindow: {
                if (root.viewportHeight <= 0 || height <= 0) return true
                const top = root.yOffset + y
                const bot = top + height
                const pad = Math.max(480, root.viewportHeight * 0.75)
                return bot >= (root.scrollY - pad) && top <= (root.scrollY + root.viewportHeight + pad)
            }
            // Shelves above the viewport count as due: loading one there later would shift the page.
            readonly property bool loadDue: root.pageActive && (index < 2 || (height > 0
                && root.yOffset + y <= root.scrollY + root.viewportHeight + Math.max(1200, root.viewportHeight * 1.5)))
            onLoadDueChanged: if (loadDue) everLoaded = true
            Component.onCompleted: if (loadDue) everLoaded = true

            Loader {
                id: shelfLoader
                anchors.left: parent.left
                anchors.right: parent.right
                asynchronous: shelfSlot.index > 1
                active: shelfSlot.everLoaded
                visible: shelfSlot.inRenderWindow
                onItemChanged: {
                    if (!item) return
                    shelfSlot.measuredHeight = Math.max(1, item.implicitHeight)
                }
                sourceComponent: {
                const k = modelData.kind || "lockup"
                if (k === "hero") return heroComp
                if (k === "powerswoosh") return powerswooshComp
                if (k === "circle_lockup") return circleLockupComp
                if (k === "brick") return brickComp
                if (k === "two_row_lockup") return twoRowComp
                if (k === "top_search_lockup") return topSearchComp
                if (k === "song_grid") return songGridComp
                if (k === "link_list") return linkListComp
                if (k === "grid") return gridComp
                if (k === "concert_poster") return concertPosterComp
                if (k === "concert_list") return concertListComp
                return lockupComp
            }

            Component {
                id: powerswooshComp
                PowerSwooshShelf {
                    title: modelData.title || ""
                    items: modelData.items || []
                    gutter: root.gutter
                    showChevron: !(modelData.hide_chevron === true)
                    seeAllRoute: modelData.see_all_route || ""
                    onItemActivated: (path) => root.itemActivated(path)
                    onPlayRequested: (payload) => root.playRequested(payload)
                    onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                    onSeeAllRequested: (shelfPayload) => root.seeAllRequested(shelfPayload)
                }
            }

            Component {
                id: concertPosterComp
                ColumnLayout {
                    id: posterShelfRoot
                    width: shelfLoader.width
                    spacing: 12
                    readonly property var shelfItems: modelData.items || []
                    readonly property bool hasHeaderAction: (modelData.see_all_route || "").length > 0

                    Item {
                        Layout.fillWidth: true
                        Layout.leftMargin: root.gutter
                        Layout.rightMargin: root.gutter
                        implicitHeight: posterHdrRow.implicitHeight

                        Row {
                            id: posterHdrRow
                            spacing: 6

                            Text {
                                anchors.verticalCenter: parent.verticalCenter
                                text: modelData.title || Strings.t("MusicUI.ConcertsHub.Page.Title")
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.title2Size
                                font.weight: Font.Bold
                                font.underline: posterHdrM.containsMouse && posterShelfRoot.hasHeaderAction
                                color: Theme.systemPrimary
                            }

                            SvgIcon {
                                visible: !(modelData.hide_chevron === true) && posterShelfRoot.hasHeaderAction
                                anchors.verticalCenter: parent.verticalCenter
                                width: 11
                                height: 11
                                iconWidth: 11
                                iconHeight: 11
                                rotation: -90
                                source: "qrc:/icons/ui/chevron-down.svg"
                                iconColor: posterHdrM.containsMouse ? Theme.systemPrimary : Theme.systemSecondary
                            }
                        }

                        MouseArea {
                            id: posterHdrM
                            anchors.fill: posterHdrRow
                            enabled: posterShelfRoot.hasHeaderAction && !(modelData.hide_chevron === true)
                            hoverEnabled: enabled
                            cursorShape: enabled ? Qt.PointingHandCursor : Qt.ArrowCursor
                            onClicked: {
                                if (modelData.see_all_route && modelData.see_all_route.length > 0) {
                                    root.itemActivated(modelData.see_all_route)
                                } else {
                                    root.seeAllRequested(modelData)
                                }
                            }
                        }
                    }

                    ListView {
                        id: posterList
                        Layout.fillWidth: true
                        Layout.preferredHeight: 314
                        orientation: ListView.Horizontal
                        spacing: 14
                        leftMargin: root.gutter
                        rightMargin: root.gutter
                        clip: true
                        boundsBehavior: Flickable.StopAtBounds
                        model: posterShelfRoot.shelfItems
                        delegate: Item {
                            required property var modelData
                            readonly property var badge: root.badgePartsFor(modelData)
                            readonly property string dateLine: root.formatConcertDate(modelData.concert_start_iso || "", modelData.concert_timezone || "", "card")
                            width: 230
                            height: 310

                            Rectangle {
                                id: posterCard
                                anchors.fill: parent
                                // @style-prop Card borderRadius
                                radius: 14
                                clip: true
                                color: (modelData.bg_color && modelData.bg_color.length > 0) ? ("#" + modelData.bg_color.replace(/^#/, "")) : "#1c1c1e"
                                scale: posterCardM.pressed ? 0.98 : 1.0
                                Behavior on scale {
                                    enabled: !Theme.reducedMotion
                                    NumberAnimation { duration: 110; easing.type: Easing.OutCubic }
                                }

                                ArtworkImage {
                                    id: posterArt
                                    anchors.fill: parent
                                    cornerRadius: 14
                                    artistPictures: true
                                    sourceUrl: (modelData.hero_artwork_url && modelData.hero_artwork_url.length > 0)
                                        ? modelData.hero_artwork_url
                                        : (modelData.artwork_url || "")
                                    bgColor: modelData.bg_color || ""
                                }

                                // Progressive bottom blur matching Apple Music Web concert posters
                                Item {
                                    anchors.left: parent.left
                                    anchors.right: parent.right
                                    anchors.bottom: parent.bottom
                                    height: Math.round(parent.height * 0.44)
                                    clip: true

                                    MultiEffect {
                                        x: 0
                                        y: -(posterCard.height - parent.height)
                                        width: posterCard.width
                                        height: posterCard.height
                                        source: posterArt
                                        blurEnabled: true
                                        blur: 0.85
                                        blurMax: 32
                                        autoPaddingEnabled: false
                                        opacity: 0.92
                                    }
                                }

                                // Bottom legibility gradient
                                Rectangle {
                                    anchors.left: parent.left
                                    anchors.right: parent.right
                                    anchors.bottom: parent.bottom
                                    height: Math.round(parent.height * 0.56)
                                    radius: 14
                                    gradient: Gradient {
                                        GradientStop { position: 0.0; color: "#00000000" }
                                        GradientStop { position: 0.45; color: Qt.rgba(posterCard.color.r * 0.45, posterCard.color.g * 0.45, posterCard.color.b * 0.45, 0.72) }
                                        GradientStop { position: 1.0; color: Qt.rgba(posterCard.color.r * 0.25, posterCard.color.g * 0.25, posterCard.color.b * 0.25, 0.94) }
                                    }
                                }

                                // Subtle hover brighten
                                Rectangle {
                                    anchors.fill: parent
                                    radius: 14
                                    color: posterCardM.containsMouse ? "#12ffffff" : "transparent"
                                }

                                // Top-left white calendar badge
                                Rectangle {
                                    visible: (badge.month || "").length > 0 || (badge.day || "").length > 0
                                    x: 12
                                    y: 12
                                    width: 38
                                    height: 40
                                    radius: 8
                                    color: "#f5ffffff"

                                    Column {
                                        anchors.centerIn: parent
                                        spacing: -2

                                        Text {
                                            anchors.horizontalCenter: parent.horizontalCenter
                                            text: badge.month || ""
                                            font.family: Typography.fontFamily
                                            font.pixelSize: 10
                                            font.weight: Font.Bold
                                            color: Theme.systemRed
                                        }

                                        Text {
                                            anchors.horizontalCenter: parent.horizontalCenter
                                            text: badge.day || ""
                                            font.family: Typography.fontFamily
                                            font.pixelSize: 18
                                            font.weight: Font.Bold
                                            color: "#1c1c1e"
                                        }
                                    }
                                }

                                // Bottom text overlay
                                ColumnLayout {
                                    anchors.left: parent.left
                                    anchors.right: parent.right
                                    anchors.bottom: parent.bottom
                                    anchors.leftMargin: 14
                                    anchors.rightMargin: 14
                                    anchors.bottomMargin: 14
                                    spacing: 2

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.title || ""
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: 15
                                        font.weight: Font.Bold
                                        color: "#ffffff"
                                    }

                                    Text {
                                        visible: (modelData.subtitle || "").length > 0
                                        Layout.fillWidth: true
                                        text: modelData.subtitle || ""
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: 12
                                        color: "#d9ffffff"
                                    }

                                    Text {
                                        visible: dateLine.length > 0
                                        Layout.fillWidth: true
                                        text: dateLine
                                        elide: Text.ElideRight
                                        font.family: Typography.fontFamily
                                        font.pixelSize: 12
                                        color: "#b8ffffff"
                                    }
                                }

                                MouseArea {
                                    id: posterCardM
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    cursorShape: Qt.PointingHandCursor
                                    onClicked: {
                                        if (modelData.route_path) root.itemActivated(modelData.route_path)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Component {
                id: concertListComp
                ColumnLayout {
                    width: shelfLoader.width
                    spacing: 10

                    Item {
                        Layout.fillWidth: true
                        Layout.leftMargin: root.gutter
                        Layout.rightMargin: root.gutter
                        implicitHeight: clHdrRow.implicitHeight

                        Row {
                            id: clHdrRow
                            spacing: 6

                            Text {
                                anchors.verticalCenter: parent.verticalCenter
                                text: modelData.title || Strings.t("MusicUI.ConcertsHub.Page.Title")
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.title2Size
                                font.weight: Font.Bold
                                font.underline: clHdrM.containsMouse && (modelData.see_all_route || "").length > 0
                                color: Theme.systemPrimary
                            }

                            SvgIcon {
                                visible: (modelData.see_all_route || "").length > 0
                                anchors.verticalCenter: parent.verticalCenter
                                width: 11
                                height: 11
                                iconWidth: 11
                                iconHeight: 11
                                rotation: -90
                                source: "qrc:/icons/ui/chevron-down.svg"
                                iconColor: clHdrM.containsMouse ? Theme.systemPrimary : Theme.systemSecondary
                            }
                        }

                        MouseArea {
                            id: clHdrM
                            anchors.fill: clHdrRow
                            enabled: (modelData.see_all_route || "").length > 0
                            hoverEnabled: enabled
                            cursorShape: enabled ? Qt.PointingHandCursor : Qt.ArrowCursor
                            onClicked: root.itemActivated(modelData.see_all_route)
                        }
                    }

                    Grid {
                        id: concertGrid
                        Layout.fillWidth: true
                        Layout.leftMargin: root.gutter
                        Layout.rightMargin: root.gutter
                        readonly property int colCount: width >= 960 ? 3 : (width >= 600 ? 2 : 1)
                        columns: colCount
                        columnSpacing: 16
                        rowSpacing: 4

                        Repeater {
                            model: modelData.items || []
                            // @style "CatalogPage > .item" hover=concRowM.containsMouse
                            delegate: Rectangle {
                                required property var modelData
                                readonly property var badge: root.badgePartsFor(modelData)
                                readonly property string dateLine: root.formatConcertDate(modelData.concert_start_iso || "", modelData.concert_timezone || "", "card")
                                readonly property bool hasArt: (modelData.artwork_url || "").length > 0
                                width: Math.floor((concertGrid.width - concertGrid.columnSpacing * (concertGrid.colCount - 1)) / concertGrid.colCount)
                                height: 72
                                radius: 10
                                color: concRowM.containsMouse ? Theme.systemQuinary : "transparent"

                                Rectangle {
                                    anchors.left: parent.left
                                    anchors.right: parent.right
                                    anchors.bottom: parent.bottom
                                    height: 1
                                    color: Theme.systemQuinary
                                }

                                RowLayout {
                                    anchors.fill: parent
                                    anchors.leftMargin: 6
                                    anchors.rightMargin: 8
                                    spacing: 12

                                    // Circular artist avatar + bottom-right mini calendar badge
                                    Item {
                                        Layout.preferredWidth: 54
                                        Layout.preferredHeight: 54

                                        ArtworkImage {
                                            visible: hasArt
                                            anchors.fill: parent
                                            circular: true
                                            artistPictures: true
                                            sourceUrl: modelData.artwork_url || ""
                                        }

                                        Rectangle {
                                            visible: !hasArt
                                            anchors.fill: parent
                                            radius: 27
                                            color: Theme.systemQuinary
                                        }

                                        Rectangle {
                                            visible: (badge.month || "").length > 0 || (badge.day || "").length > 0
                                            anchors.right: parent.right
                                            anchors.bottom: parent.bottom
                                            width: 24
                                            height: 24
                                            radius: 5
                                            color: "#ffffff"
                                            border.width: 1
                                            border.color: Theme.isDark ? "#22000000" : "#18000000"

                                            Column {
                                                anchors.centerIn: parent
                                                spacing: -2

                                                Text {
                                                    anchors.horizontalCenter: parent.horizontalCenter
                                                    text: badge.month || ""
                                                    font.family: Typography.fontFamily
                                                    font.pixelSize: 7
                                                    font.weight: Font.Bold
                                                    color: Theme.systemRed
                                                }

                                                Text {
                                                    anchors.horizontalCenter: parent.horizontalCenter
                                                    text: badge.day || ""
                                                    font.family: Typography.fontFamily
                                                    font.pixelSize: 11
                                                    font.weight: Font.Bold
                                                    color: "#1c1c1e"
                                                }
                                            }
                                        }
                                    }

                                    ColumnLayout {
                                        Layout.fillWidth: true
                                        spacing: 1

                                        Text {
                                            Layout.fillWidth: true
                                            text: modelData.title || ""
                                            elide: Text.ElideRight
                                            font.family: Typography.fontFamily
                                            font.pixelSize: Typography.bodySize
                                            font.weight: Font.Medium
                                            color: Theme.systemPrimary
                                        }

                                        Text {
                                            visible: (modelData.subtitle || "").length > 0
                                            Layout.fillWidth: true
                                            text: modelData.subtitle || ""
                                            elide: Text.ElideRight
                                            font.family: Typography.fontFamily
                                            font.pixelSize: Typography.subheadSize
                                            color: Theme.systemSecondary
                                        }

                                        Text {
                                            visible: dateLine.length > 0
                                            Layout.fillWidth: true
                                            text: dateLine
                                            elide: Text.ElideRight
                                            font.family: Typography.fontFamily
                                            font.pixelSize: Typography.caption1Size
                                            color: Theme.systemTertiary
                                        }
                                    }

                                    SvgIcon {
                                        width: 9
                                        height: 9
                                        iconWidth: 9
                                        iconHeight: 9
                                        rotation: -90
                                        source: "qrc:/icons/ui/chevron-down.svg"
                                        iconColor: Theme.systemTertiary
                                    }
                                }

                                MouseArea {
                                    id: concRowM
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    cursorShape: Qt.PointingHandCursor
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

            Component {
                id: circleLockupComp
                CircleLockupShelf {
                    title: modelData.title || ""
                    items: modelData.items || []
                    gutter: root.gutter
                    seeAllRoute: modelData.see_all_route || ""
                    onItemActivated: (path) => root.itemActivated(path)
                    onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                    onSeeAllRequested: (shelfPayload) => root.seeAllRequested(shelfPayload)
                }
            }

            Component {
                id: twoRowComp
                TwoRowLockupShelf {
                    title: modelData.title || ""
                    items: modelData.items || []
                    gutter: root.gutter
                    seeAllRoute: modelData.see_all_route || ""
                    onItemActivated: (path) => root.itemActivated(path)
                    onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                    onSeeAllRequested: (shelfPayload) => root.seeAllRequested(shelfPayload)
                }
            }

            Component {
                id: topSearchComp
                TopSearchLockupShelf {
                    title: modelData.title || ""
                    items: modelData.items || []
                    gutter: root.gutter
                    showChevron: !(modelData.hide_chevron === true)
                    seeAllRoute: modelData.see_all_route || ""
                    onItemActivated: (path) => root.itemActivated(path)
                    onPlayRequested: (payload) => root.playRequested(payload)
                    onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                    onSeeAllRequested: (shelfPayload) => root.seeAllRequested(shelfPayload)
                }
            }

            Component {
                id: heroComp
                HeroShelf {
                    title: modelData.title || ""
                    items: modelData.items || []
                    gutter: root.gutter
                    onItemActivated: (path) => root.itemActivated(path)
                    onPlayRequested: (payload) => root.playRequested(payload)
                    onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                }
            }

            Component {
                id: brickComp
                ShelfGrid {
                    title: modelData.title || ""
                    items: modelData.items || []
                    gutter: root.gutter
                    wideCards: true
                    showChevron: false
                    onItemActivated: (path) => root.itemActivated(path)
                    onPlayRequested: (payload) => root.playRequested(payload)
                    onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                }
            }

            Component {
                id: linkListComp
                MoreToExploreShelf {
                    title: modelData.title || ""
                    items: modelData.items || []
                    gutter: root.gutter
                    onItemActivated: (path) => root.itemActivated(path)
                }
            }

            Component {
                id: songGridComp
                SongGridShelf {
                    title: modelData.title || ""
                    tracks: modelData.tracks || []
                    gutter: root.gutter
                    seeAllRoute: modelData.see_all_route || ""
                    onPlayTrackListRequested: (tracks, startIndex) => root.playTrackListRequested(tracks, startIndex)
                    onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                    onSeeAllRequested: (shelfPayload) => root.seeAllRequested(shelfPayload)
                }
            }

            Component {
                id: lockupComp
                ShelfGrid {
                    title: modelData.title || ""
                    items: modelData.items || []
                    gutter: root.gutter
                    wideCards: (modelData.kind || "") === "category_grid"
                    showChevron: !(modelData.hide_chevron === true)
                    seeAllRoute: modelData.see_all_route || ""
                    headerEyebrow: modelData.header_eyebrow || ""
                    headerArtworkUrl: modelData.header_artwork_url || ""
                    headerArtworkKind: modelData.header_artwork_kind || ""
                    onItemActivated: (path) => root.itemActivated(path)
                    onPlayRequested: (payload) => root.playRequested(payload)
                    onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                    onSeeAllRequested: (shelfPayload) => root.seeAllRequested(shelfPayload)
                }
            }

            Component {
                id: gridComp
                ColumnLayout {
                    readonly property var gridItems: modelData.items || []
                    readonly property bool isWideGrid: gridItems.length > 0 && ((gridItems[0].aspect_ratio || "") === "wide")
                    width: shelfLoader.width
                    spacing: 14

                    Flow {
                        id: shelfFlow
                        Layout.fillWidth: true
                        Layout.leftMargin: root.gutter
                        Layout.rightMargin: root.gutter
                        spacing: 16
                        readonly property int cols: {
                            const w = Math.max(width, 320)
                            if (isWideGrid) return w >= 900 ? 4 : (w >= 560 ? 3 : 2)
                            return w >= 1200 ? 6 : (w >= 960 ? 5 : (w >= 720 ? 4 : (w >= 480 ? 3 : 2)))
                        }
                        readonly property real cardW: Math.max(120, Math.floor((width - spacing * (cols - 1)) / cols))

                        Repeater {
                            model: gridItems
                            delegate: LockupCard {
                                required property var modelData
                                itemData: modelData
                                cardWidth: shelfFlow.cardW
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

    ColumnLayout {
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        visible: root.tracks.length > 0
        spacing: 8

        Text {
            text: Strings.t("ASE.Web.Music.SideBar.Songs")
            font.family: Typography.fontFamily
            font.pixelSize: Typography.title2Size
            font.weight: Font.Bold
            color: Theme.systemPrimary
        }

        Repeater {
            model: root.tracks
            delegate: Item {
                id: catalogTrackSlot
                required property var modelData
                required property int index
                property real measuredHeight: 0
                property bool everLoaded: false
                Layout.fillWidth: true
                Layout.preferredHeight: catalogTrackLoader.item
                    ? Math.max(44, catalogTrackLoader.item.implicitHeight)
                    : (measuredHeight > 0 ? measuredHeight : 44)
                readonly property bool inRenderWindow: {
                    if (root.viewportHeight <= 0 || height <= 0) return true
                    const top = root.yOffset + y
                    const bot = top + height
                    const pad = Math.max(480, root.viewportHeight * 0.75)
                    return bot >= (root.scrollY - pad) && top <= (root.scrollY + root.viewportHeight + pad)
                }
                onInRenderWindowChanged: if (root.pageActive && inRenderWindow && !everLoaded) everLoaded = true
                Component.onCompleted: if (root.pageActive && inRenderWindow) everLoaded = true
                Connections {
                    target: root
                    function onPageActiveChanged() {
                        if (root.pageActive && catalogTrackSlot.inRenderWindow && !catalogTrackSlot.everLoaded) {
                            catalogTrackSlot.everLoaded = true
                        }
                    }
                }

                Loader {
                    id: catalogTrackLoader
                    anchors.left: parent.left
                    anchors.right: parent.right
                    asynchronous: true
                    active: catalogTrackSlot.everLoaded
                    visible: catalogTrackSlot.inRenderWindow
                    onItemChanged: {
                        if (!item) return
                        catalogTrackSlot.measuredHeight = Math.max(44, item.implicitHeight)
                    }
                    sourceComponent: Component {
                        TrackRow {
                            trackData: catalogTrackSlot.modelData
                            rowIndex: catalogTrackSlot.index
                            selection: tracksSelection
                            showArtwork: true
                            onPlayRequested: (trackData, rowIndex) => root.playTrackListRequested(root.tracks, rowIndex)
                            onContextMenuRequested: (payload, gx, gy) => root.contextMenuRequested(payload, gx, gy)
                        }
                    }
                }
            }
        }
    }
}
