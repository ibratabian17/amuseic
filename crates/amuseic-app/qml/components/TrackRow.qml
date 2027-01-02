import QtQuick
import QtQuick.Layouts
import "../singletons"

// @style TrackRow hover=root.rowHovered selected=root.isCurrentTrack morph
Rectangle {
    id: root
    property var trackData: ({})
    property bool showArtwork: true
    property bool showNumber: true
    property bool isPlaylist: false
    property bool isCollaborative: false
    property string playlistId: ""
    property bool hasAmbientBg: false
    property bool isDarkAmbient: false
    property int rowIndex: 0
    property string activeTrackId: ""
    property string highlightedTrackId: ""
    property bool isPlaying: false
    property var selection: null
    property string localReaction: ""
    property bool reactionPickerOpen: false
    // Rows are reused for other tracks as the page scrolls.
    onTrackIdValChanged: {
        localReaction = ""
        reactionPickerOpen = false
    }
    signal reactionSelected(string trackId, string emoji)
    signal playRequested(var trackData, int rowIndex)
    signal contextMenuRequested(var payload, real gx, real gy)
    signal toggleFavoriteRequested(var payload)
    signal artistClicked(string artistId, string artistName, string catalogId)
    signal albumClicked(string albumId, string albumName, string trackId, string trackKind, string catalogId)

    readonly property string trackIdVal: (trackData && (trackData.id || "")) || ""
    readonly property string trackCatalogIdVal: (trackData && (trackData.catalog_id || "")) || ""
    readonly property bool isCurrentTrack: activeTrackId.length > 0 && (trackIdVal === activeTrackId || (trackCatalogIdVal.length > 0 && trackCatalogIdVal === activeTrackId))
    readonly property bool isHighlightedTrack: highlightedTrackId.length > 0 && (trackIdVal === highlightedTrackId || (trackCatalogIdVal.length > 0 && trackCatalogIdVal === highlightedTrackId))
    readonly property bool showPointerDot: isHighlightedTrack
    readonly property bool isDownloaded: Theme.isTrackDownloaded(trackIdVal, trackCatalogIdVal)
    readonly property bool isDownloading: Theme.isTrackDownloading(trackIdVal, trackCatalogIdVal)
    readonly property bool isVideo: /^((library-)?music|uploaded)-videos$/.test((trackData && trackData.kind) || "")
    readonly property bool isUnavailable: !!(trackData && trackData.is_unavailable)

    readonly property bool rowHovered: rowHoverHandler.hovered
    readonly property bool isSelected: selection !== null && selection.indices.indexOf(rowIndex) >= 0
    readonly property color rowSelected: effDark ? "#2bffffff" : "#17000000"

    function artistCatalogId(artistId) {
        return artistId && artistId === root.trackData.artist_id ? (root.trackData.artist_catalog_id || "") : ""
    }

    readonly property var artistSegments: {
        const raw = (root.trackData && root.trackData.artist_name) ? String(root.trackData.artist_name).trim() : ""
        const rawCredits = root.trackData ? root.trackData.artists : null
        const creditsLen = (rawCredits && typeof rawCredits !== "string" && typeof rawCredits.length === "number") ? rawCredits.length : 0
        const fallbackId = (root.trackData && root.trackData.artist_id) ? String(root.trackData.artist_id) : ""

        const namedCredits = []
        for (let i = 0; i < creditsLen; i++) {
            const cr = rawCredits[i]
            if (!cr) continue
            const nm = cr.name ? String(cr.name).trim() : ""
            const id = cr.id ? String(cr.id).trim() : ""
            if (nm.length > 0) {
                namedCredits.push({ id: id, name: nm })
            }
        }

        if (namedCredits.length >= 1) {
            if (raw.length > 0) {
                const rawLower = raw.toLowerCase()
                const order = []
                for (let i = 0; i < namedCredits.length; i++) {
                    order.push(i)
                }
                order.sort((a, b) => namedCredits[b].name.length - namedCredits[a].name.length)
                const matched = []
                let allMatched = true
                for (let k = 0; k < order.length; k++) {
                    const cr = namedCredits[order[k]]
                    const needle = cr.name.toLowerCase()
                    let searchFrom = 0
                    let foundIdx = -1
                    while (searchFrom <= rawLower.length - needle.length) {
                        const idx = rawLower.indexOf(needle, searchFrom)
                        if (idx < 0) break
                        const end = idx + cr.name.length
                        let overlaps = false
                        for (let m = 0; m < matched.length; m++) {
                            if (idx < matched[m].end && end > matched[m].start) {
                                overlaps = true
                                break
                            }
                        }
                        if (!overlaps) {
                            foundIdx = idx
                            break
                        }
                        searchFrom = idx + 1
                    }
                    if (foundIdx < 0) {
                        allMatched = false
                        break
                    }
                    matched.push({ start: foundIdx, end: foundIdx + cr.name.length, cr: cr })
                }
                if (allMatched && matched.length === namedCredits.length) {
                    matched.sort((a, b) => a.start - b.start)
                    const out = []
                    if (matched[0].start > 0) {
                        out.push({ text: raw.slice(0, matched[0].start), isArtist: false, artistId: "", artistName: "" })
                    }
                    for (let i = 0; i < matched.length; i++) {
                        const m = matched[i]
                        out.push({
                            text: raw.slice(m.start, m.end),
                            isArtist: true,
                            artistId: m.cr.id || (namedCredits.length === 1 ? fallbackId : ""),
                            artistName: m.cr.name
                        })
                        if (i + 1 < matched.length) {
                            const sep = raw.slice(m.end, matched[i + 1].start)
                            out.push({ text: sep.length > 0 ? sep : ", ", isArtist: false, artistId: "", artistName: "" })
                        }
                    }
                    const tail = raw.slice(matched[matched.length - 1].end)
                    if (tail.length > 0) {
                        out.push({ text: tail, isArtist: false, artistId: "", artistName: "" })
                    }
                    return out
                }
            }
            const out = []
            for (let i = 0; i < namedCredits.length; i++) {
                const cr = namedCredits[i]
                out.push({ text: cr.name, isArtist: true, artistId: cr.id || (namedCredits.length === 1 ? fallbackId : ""), artistName: cr.name })
                if (i + 1 < namedCredits.length) {
                    out.push({ text: ", ", isArtist: false, artistId: "", artistName: "" })
                }
            }
            return out
        }

        if (!raw) return []
        const singleId = (creditsLen === 1 && rawCredits[0] && rawCredits[0].id) ? String(rawCredits[0].id) : fallbackId
        return [{ text: raw, isArtist: true, artistId: singleId, artistName: raw }]
    }
    readonly property bool effDark: hasAmbientBg ? isDarkAmbient : Theme.isDark
    readonly property color fgPrimary: hasAmbientBg ? (isDarkAmbient ? "#ebffffff" : "#e0000000") : Theme.systemPrimary
    readonly property color fgSecondary: hasAmbientBg ? (isDarkAmbient ? "#a3ffffff" : "#8f000000") : Theme.systemSecondary
    readonly property color rowHairline: effDark ? "#14ffffff" : "#0f000000"
    readonly property color rowHover: effDark ? "#14ffffff" : "#0f000000"
    readonly property color rowHighlight: effDark ? "#1cffffff" : "#12000000"

    readonly property bool compactMode: width > 0 && width < 520
    // Fixed column metrics so every row (and header) aligns to the exact same pixel columns
    readonly property int rowPaddingLeft: compactMode ? 2 : 8
    readonly property int rowPaddingRight: compactMode ? 4 : 12
    readonly property int colSpacing: compactMode ? 10 : 12
    readonly property int dotColW: compactMode ? 14 : ((showNumber || isPlaylist) ? 12 : 0)
    readonly property int numColW: (showNumber && !compactMode) ? 24 : 0
    readonly property int artColW: showArtwork ? (compactMode ? 44 : 40) : 0
    readonly property int timeColW: compactMode ? 0 : 40
    readonly property int dlColW: compactMode ? 0 : 18
    readonly property int favColW: compactMode ? 0 : 22
    readonly property int moreColW: compactMode ? 28 : 22
    readonly property int actionsGap: compactMode ? 0 : 2
    readonly property int actionsGroupW: dlColW + favColW + moreColW + (2 * actionsGap)

    readonly property bool showCollabCols: root.isPlaylist && root.isCollaborative && !root.compactMode
    readonly property int addedByColW: showCollabCols ? (root.width < 880 ? 116 : 152) : 0
    readonly property int reactionsColW: showCollabCols ? 72 : 0
    readonly property int playlistFixedWidth: {
        let count = 5 // dot, title, artist, album, time, actionsGroup -> 6 items => 5 gaps
        if (showNumber) count += 1
        if (showArtwork) count += 1
        if (showCollabCols) count += 2
        return rowPaddingLeft + rowPaddingRight
            + dotColW + numColW + artColW
            + addedByColW + reactionsColW
            + timeColW + actionsGroupW
            + (count * colSpacing)
    }
    readonly property real playlistFlexWidth: Math.max(120, root.width - playlistFixedWidth)
    readonly property real titleColW: Math.floor(playlistFlexWidth * (showCollabCols ? 0.38 : 0.44))
    readonly property real artistColW: Math.floor(playlistFlexWidth * (showCollabCols ? 0.30 : 0.28))
    readonly property real albumColW: Math.max(0, playlistFlexWidth - titleColW - artistColW)
    readonly property bool hasContributor: root.isPlaylist && Boolean(root.trackData && ((root.trackData.contributor_artwork_url && root.trackData.contributor_artwork_url.length > 0) || (root.trackData.contributor_name && root.trackData.contributor_name.length > 0) || (root.trackData.contributor_handle && root.trackData.contributor_handle.length > 0)))
    readonly property bool hasWorkLine: Boolean(root.trackData && root.trackData.work_name && String(root.trackData.work_name).length > 0)
    readonly property bool hasLyricsSnippet: Boolean(root.trackData && root.trackData.lyrics_snippet && String(root.trackData.lyrics_snippet).length > 0)

    readonly property real baseHeight: isPlaylist ? 56 : (showArtwork ? 54 : 48)
    function extraLinesHeight(track) {
        return track ? (track.work_name ? 14 : 0) + (track.lyrics_snippet ? 14 : 0) : 0
    }

    implicitHeight: baseHeight + extraLinesHeight(trackData)
    height: implicitHeight
    radius: 6
    color: root.isSelected ? rowSelected : ((!root.isUnavailable && root.rowHovered) ? rowHover : (root.isCurrentTrack ? rowHighlight : "transparent"))

    DragHandler {
        target: null
        dragThreshold: 8
        grabPermissions: PointerHandler.CanTakeOverFromAnything | PointerHandler.ApprovesCancellation
        enabled: !Theme.fullScreenModalOpen && root.selection !== null && root.selection.dragEnabled
        onActiveChanged: {
            if (!root.selection) return
            if (active) {
                root.selection.beginDrag(root.rowIndex, centroid.scenePosition.x, centroid.scenePosition.y)
            } else {
                root.selection.endDrag()
            }
        }
        onCentroidChanged: {
            if (active && root.selection) {
                root.selection.moveDrag(centroid.scenePosition.x, centroid.scenePosition.y)
            }
        }
    }

    // @slot TrackRow trackData=root.trackData isCurrentTrack=root.isCurrentTrack isPlaying=root.isPlaying
    Item {
        anchors.fill: parent

        // @style "TrackRow > .divider"
        Rectangle {
        visible: root.rowIndex > 0 && (root.isUnavailable || !root.rowHovered) && !root.isCurrentTrack && !root.isSelected
        anchors.top: parent.top
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.leftMargin: root.rowPaddingLeft + (root.dotColW > 0 ? (root.dotColW + root.colSpacing) : 0) + (root.showNumber ? (root.numColW + root.colSpacing) : 0) + (root.showArtwork ? (root.artColW + root.colSpacing) : 0)
        anchors.rightMargin: root.rowPaddingRight
        height: 1
        color: root.rowHairline
    }

    HoverHandler {
        id: rowHoverHandler
        enabled: !Theme.fullScreenModalOpen
    }

    MouseArea {
        id: rowMouse
        anchors.fill: parent
        hoverEnabled: true
        acceptedButtons: Qt.LeftButton | Qt.RightButton
        onPressed: (mouse) => {
            if (root.selection !== null || root.isUnavailable) return
            if (mouse.button === Qt.LeftButton) {
                root.playRequested(root.trackData, root.rowIndex)
            }
        }
        onClicked: (mouse) => {
            if (root.selection !== null) root.forceActiveFocus()
            if (mouse.button === Qt.RightButton) {
                const pt = rowMouse.mapToGlobal(mouse.x, mouse.y)
                const payload = root.selection ? root.selection.contextPayload(root.rowIndex, root.trackData) : root.trackData
                root.contextMenuRequested(payload, pt.x, pt.y)
                return
            }
            if (mouse.button === Qt.LeftButton && root.selection !== null) {
                root.selection.select(root.rowIndex, mouse.modifiers)
            }
        }
        onDoubleClicked: (mouse) => {
            if (root.selection === null || root.isUnavailable) return
            if (mouse.button !== Qt.LeftButton) return
            root.playRequested(root.trackData, root.rowIndex)
        }
    }

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: root.rowPaddingLeft
        anchors.rightMargin: root.rowPaddingRight
        spacing: root.colSpacing

        Item {
            visible: root.dotColW > 0
            Layout.preferredWidth: root.dotColW
            Layout.minimumWidth: root.dotColW
            Layout.maximumWidth: root.dotColW
            Layout.preferredHeight: 16
            Layout.alignment: Qt.AlignVCenter
            opacity: root.isUnavailable ? 0.42 : 1.0

            Rectangle {
                anchors.centerIn: parent
                visible: root.showPointerDot
                width: 6
                height: 6
                radius: 3
                color: root.effDark ? "#ffffff" : root.fgPrimary
            }

            Rectangle {
                anchors.centerIn: parent
                visible: !root.showPointerDot && !root.compactMode && root.showNumber && !root.isPlaylist && !!root.trackData.is_popular
                width: 5
                height: 5
                radius: 2.5
                color: root.fgSecondary
                opacity: 0.7
            }

            SvgIcon {
                anchors.centerIn: parent
                visible: !root.showPointerDot && root.compactMode && !!root.trackData.is_favorited
                width: 10
                height: 10
                iconWidth: 10
                iconHeight: 10
                source: "qrc:/icons/actions/favorite-filled.svg"
                iconColor: root.fgPrimary
                opacity: 0.85
            }
        }

        Item {
            visible: root.showNumber && !root.compactMode
            Layout.preferredWidth: root.numColW
            Layout.minimumWidth: root.numColW
            Layout.maximumWidth: root.numColW
            Layout.preferredHeight: 24
            Layout.alignment: Qt.AlignVCenter
            opacity: root.isUnavailable ? 0.42 : 1.0

            Text {
                anchors.centerIn: parent
                visible: root.isUnavailable || (!root.rowHovered && !root.isCurrentTrack)
                text: String(root.trackData.track_number || (root.rowIndex + 1))
                font.family: Typography.fontFamily
                font.pixelSize: Typography.calloutSize
                color: root.fgSecondary
            }

            // @style TrackRow kind=icon selected=root.isCurrentTrack selected-only
            SvgIcon {
                anchors.centerIn: parent
                visible: !root.isUnavailable && (root.rowHovered || root.isCurrentTrack)
                width: 14
                height: 14
                iconWidth: 14
                iconHeight: 14
                source: (root.isCurrentTrack && root.isPlaying && !root.rowHovered) ? "qrc:/icons/player/volume.svg" : "qrc:/icons/player/play.svg"
                iconColor: Theme.systemRed
            }

            MouseArea {
                anchors.fill: parent
                enabled: !root.isUnavailable && root.selection !== null && (root.rowHovered || root.isCurrentTrack)
                onClicked: root.playRequested(root.trackData, root.rowIndex)
            }
        }

        Item {
            visible: root.showArtwork
            Layout.preferredWidth: root.artColW
            Layout.minimumWidth: root.artColW
            Layout.maximumWidth: root.artColW
            Layout.preferredHeight: root.artColW
            Layout.alignment: Qt.AlignVCenter
            opacity: root.isUnavailable ? 0.42 : 1.0

            ArtworkImage {
                anchors.fill: parent
                cornerRadius: root.compactMode ? 6 : 4
                lazyLoad: false
                sourceUrl: root.trackData.artwork_url || ""
            }

            Rectangle {
                anchors.fill: parent
                radius: 4
                visible: !root.isUnavailable && (root.rowHovered || (root.isCurrentTrack && !root.showNumber))
                color: "#66000000"

                SvgIcon {
                    anchors.centerIn: parent
                    width: 15
                    height: 15
                    iconWidth: 15
                    iconHeight: 15
                    source: (root.isCurrentTrack && root.isPlaying && !root.rowHovered) ? "qrc:/icons/player/volume.svg" : "qrc:/icons/player/play.svg"
                    iconColor: "#ffffff"
                }
            }

            MouseArea {
                anchors.fill: parent
                enabled: !root.isUnavailable && root.selection !== null && root.rowHovered
                onClicked: root.playRequested(root.trackData, root.rowIndex)
            }
        }

        ColumnLayout {
            Layout.fillWidth: !root.isPlaylist || root.compactMode
            Layout.preferredWidth: (root.isPlaylist && !root.compactMode) ? root.titleColW : 1
            Layout.minimumWidth: 0
            Layout.maximumWidth: (root.isPlaylist && !root.compactMode) ? root.titleColW : 100000
            Layout.alignment: Qt.AlignVCenter
            spacing: 2
            opacity: root.isUnavailable ? 0.42 : 1.0

            Item {
                id: titleRowBox
                Layout.fillWidth: true
                Layout.minimumWidth: 0
                Layout.preferredHeight: Math.max(titleText.implicitHeight, 16)

                // @style TrackRow kind=text selected=root.isCurrentTrack
                Text {
                    id: titleText
                    anchors.left: parent.left
                    anchors.verticalCenter: parent.verticalCenter
                    width: Math.min(implicitWidth, Math.max(0, parent.width - (explicitBadge.visible ? 20 : 0) - (videoIcon.visible ? 22 : 0)))
                    text: root.trackData.title || ""
                    textFormat: Text.PlainText
                    elide: Text.ElideRight
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    font.weight: root.isCurrentTrack ? Font.DemiBold : Font.Medium
                    color: root.isCurrentTrack ? Theme.systemRed : root.fgPrimary
                }

                Rectangle {
                    id: explicitBadge
                    visible: !!root.trackData.is_explicit
                    anchors.left: titleText.right
                    anchors.leftMargin: 6
                    anchors.verticalCenter: parent.verticalCenter
                    width: 14
                    height: 14
                    radius: 3
                    color: root.effDark ? "#40ffffff" : "#26000000"

                    Text {
                        anchors.centerIn: parent
                        text: "E"
                        font.family: Typography.fontFamily
                        font.pixelSize: 9
                        font.weight: Font.Bold
                        color: root.effDark ? "#d9000000" : "#e6ffffff"
                    }
                }

                SvgIcon {
                    id: videoIcon
                    objectName: "videoIcon"
                    visible: root.isVideo
                    anchors.left: explicitBadge.visible ? explicitBadge.right : titleText.right
                    anchors.leftMargin: 6
                    anchors.verticalCenter: parent.verticalCenter
                    width: 16
                    height: 16
                    iconWidth: 16
                    iconHeight: 16
                    source: "qrc:/icons/library/tv-movies.svg"
                    iconColor: root.fgSecondary
                }
            }

            Item {
                visible: (!root.isPlaylist || root.compactMode) && root.artistSegments.length > 0
                Layout.fillWidth: true
                Layout.minimumWidth: 0
                Layout.preferredHeight: Math.max(16, subArtistRow.implicitHeight)
                clip: root.artistSegments.length > 1

                Row {
                    id: subArtistRow
                    anchors.left: parent.left
                    anchors.verticalCenter: parent.verticalCenter
                    spacing: 0

                    Repeater {
                        model: (!root.isPlaylist || root.compactMode) ? root.artistSegments : []
                        delegate: Text {
                            required property var modelData
                            required property int index
                            readonly property bool isLast: index === root.artistSegments.length - 1
                            text: modelData.text
                            textFormat: Text.PlainText
                            elide: Text.ElideRight
                            width: isLast ? Math.min(implicitWidth, Math.max(0, subArtistRow.parent.width - x)) : implicitWidth
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.calloutSize
                            font.underline: modelData.isArtist && segSubMouse.containsMouse
                            color: (modelData.isArtist && segSubMouse.containsMouse) ? root.fgPrimary : root.fgSecondary

                            MouseArea {
                                id: segSubMouse
                                anchors.fill: parent
                                enabled: modelData.isArtist
                                hoverEnabled: enabled
                                onClicked: root.artistClicked(modelData.artistId || "", modelData.artistName || "", root.artistCatalogId(modelData.artistId))
                            }
                        }
                    }
                }
            }

            Text {
                visible: root.hasWorkLine
                Layout.fillWidth: true
                text: {
                    const w = (root.trackData && root.trackData.work_name) ? String(root.trackData.work_name) : ""
                    const c = (root.trackData && root.trackData.composer_name) ? String(root.trackData.composer_name) : ""
                    return c ? (w + " — " + c) : w
                }
                elide: Text.ElideRight
                font.family: Typography.fontFamily
                font.pixelSize: Typography.caption1Size
                color: root.fgSecondary
            }

            Text {
                visible: root.hasLyricsSnippet
                Layout.fillWidth: true
                text: Strings.t("Amuseic.Search.LyricsMatch", { snippet: String((root.trackData && root.trackData.lyrics_snippet) || "") })
                elide: Text.ElideRight
                font.family: Typography.fontFamily
                font.pixelSize: Typography.caption1Size
                font.italic: true
                color: root.fgSecondary
            }
        }

        Item {
            visible: root.isPlaylist && !root.compactMode
            Layout.fillWidth: false
            Layout.preferredWidth: root.artistColW
            Layout.minimumWidth: 0
            Layout.maximumWidth: root.artistColW
            Layout.preferredHeight: Math.max(18, colArtistRow.implicitHeight)
            Layout.alignment: Qt.AlignVCenter
            clip: root.artistSegments.length > 1
            opacity: root.isUnavailable ? 0.42 : 1.0

            Row {
                id: colArtistRow
                anchors.left: parent.left
                anchors.verticalCenter: parent.verticalCenter
                spacing: 0

                Repeater {
                    model: (root.isPlaylist && !root.compactMode) ? root.artistSegments : []
                    delegate: Text {
                        required property var modelData
                        required property int index
                        readonly property bool isLast: index === root.artistSegments.length - 1
                        text: modelData.text
                        textFormat: Text.PlainText
                        elide: Text.ElideRight
                        width: isLast ? Math.min(implicitWidth, Math.max(0, colArtistRow.parent.width - x)) : implicitWidth
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.underline: modelData.isArtist && segColMouse.containsMouse
                        color: (modelData.isArtist && segColMouse.containsMouse) ? root.fgPrimary : root.fgSecondary

                        MouseArea {
                            id: segColMouse
                            anchors.fill: parent
                            enabled: modelData.isArtist
                            hoverEnabled: enabled
                            onClicked: root.artistClicked(modelData.artistId || "", modelData.artistName || "", root.artistCatalogId(modelData.artistId))
                        }
                    }
                }
            }
        }

        Item {
            visible: root.isPlaylist && !root.compactMode
            Layout.fillWidth: false
            Layout.preferredWidth: root.albumColW
            Layout.minimumWidth: 0
            Layout.maximumWidth: root.albumColW
            Layout.fillHeight: true

            Text {
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.verticalCenter: parent.verticalCenter
                text: root.trackData.album_name || ""
                textFormat: Text.PlainText
                elide: Text.ElideRight
                font.family: Typography.fontFamily
                font.pixelSize: Typography.calloutSize
                font.underline: colAlbumMouse.containsMouse
                color: colAlbumMouse.containsMouse ? root.fgPrimary : root.fgSecondary
                opacity: root.isUnavailable ? 0.42 : 1.0

                MouseArea {
                    id: colAlbumMouse
                    anchors.fill: parent
                    enabled: (root.trackData.album_name || "").length > 0
                    hoverEnabled: enabled
                    onClicked: root.albumClicked(
                        root.trackData.album_id || "",
                        root.trackData.album_name || "",
                        root.trackData.id || "",
                        root.trackData.kind || "songs",
                        root.trackData.album_catalog_id || ""
                    )
                }
            }
        }

        Item {
            visible: root.showCollabCols
            Layout.fillWidth: false
            Layout.preferredWidth: root.addedByColW
            Layout.minimumWidth: 0
            Layout.maximumWidth: root.addedByColW
            Layout.fillHeight: true

            RowLayout {
                visible: root.hasContributor
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.verticalCenter: parent.verticalCenter
                spacing: 8

                Item {
                    id: contribAvatarWrap
                    Layout.preferredWidth: 24
                    Layout.preferredHeight: 24
                    Layout.alignment: Qt.AlignVCenter

                    Rectangle {
                        anchors.fill: parent
                        radius: 12
                        color: Theme.systemQuinary
                        visible: !root.trackData.contributor_artwork_url || root.trackData.contributor_artwork_url.length === 0

                        Text {
                            anchors.centerIn: parent
                            text: ((root.trackData.contributor_name || root.trackData.contributor_handle || "?").charAt(0) || "?").toUpperCase()
                            font.family: Typography.fontFamily
                            font.pixelSize: 10
                            font.weight: Font.Bold
                            color: root.fgPrimary
                        }
                    }

                    ArtworkImage {
                        anchors.fill: parent
                        visible: Boolean(root.trackData.contributor_artwork_url && root.trackData.contributor_artwork_url.length > 0)
                        sourceUrl: root.trackData.contributor_artwork_url || ""
                        circular: true
                        lazyLoad: false
                        cornerRadius: 12
                    }
                }

                Text {
                    Layout.fillWidth: true
                    Layout.minimumWidth: 0
                    Layout.alignment: Qt.AlignVCenter
                    text: root.trackData.contributor_name || root.trackData.contributor_handle || ""
                    textFormat: Text.PlainText
                    elide: Text.ElideRight
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.calloutSize
                    color: root.fgSecondary
                    opacity: root.isUnavailable ? 0.42 : 1.0
                }
            }
        }

        Item {
            visible: root.showCollabCols
            Layout.fillWidth: false
            Layout.preferredWidth: root.reactionsColW
            Layout.minimumWidth: 0
            Layout.maximumWidth: root.reactionsColW
            Layout.fillHeight: true

            Rectangle {
                anchors.left: parent.left
                anchors.verticalCenter: parent.verticalCenter
                width: root.localReaction.length > 0 ? 30 : 26
                height: 24
                radius: 12
                visible: root.playlistId.length > 0 && (root.localReaction.length > 0 || root.rowHovered || root.reactionPickerOpen)
                color: reactBtnMouse.containsMouse || root.reactionPickerOpen ? Theme.systemQuaternary : Theme.systemQuinary

                Text {
                    anchors.centerIn: parent
                    text: root.localReaction.length > 0 ? root.localReaction : "+"
                    font.family: Typography.fontFamily
                    font.pixelSize: root.localReaction.length > 0 ? 13 : 14
                    font.weight: Font.DemiBold
                    color: root.fgPrimary
                }

                MouseArea {
                    id: reactBtnMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: root.reactionPickerOpen = !root.reactionPickerOpen
                }
            }

            Loader {
                active: root.reactionPickerOpen
                z: 30
                anchors.bottom: parent.top
                anchors.bottomMargin: 4
                anchors.right: parent.right
                sourceComponent: Rectangle {
                    implicitWidth: reactPickerRow.implicitWidth + 12
                    implicitHeight: 32
                    radius: 16
                    color: Theme.glassMaterialBackground
                    border.width: 1
                    border.color: Theme.navigationBorderColor

                    Row {
                        id: reactPickerRow
                        anchors.centerIn: parent
                        spacing: 4

                        Repeater {
                            model: ["❤️", "🔥", "👍", "😂", "🎉", "😢"]
                            delegate: Rectangle {
                                required property string modelData
                                width: 24
                                height: 24
                                radius: 12
                                color: emoMouse.containsMouse ? Theme.systemQuaternary : "transparent"

                                Text {
                                    anchors.centerIn: parent
                                    text: modelData
                                    font.pixelSize: 13
                                }

                                MouseArea {
                                    id: emoMouse
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    onClicked: {
                                        root.localReaction = modelData
                                        root.reactionPickerOpen = false
                                        root.reactionSelected(root.trackIdVal, modelData)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Text {
            visible: !root.compactMode
            Layout.preferredWidth: root.timeColW
            Layout.minimumWidth: root.timeColW
            Layout.maximumWidth: root.timeColW
            Layout.alignment: Qt.AlignVCenter
            horizontalAlignment: Text.AlignRight
            text: formatDuration(root.trackData.duration_ms || 0)
            textFormat: Text.PlainText
            font.family: Typography.fontFamily
            font.pixelSize: Typography.calloutSize
            color: root.fgSecondary
            opacity: root.isUnavailable ? 0.42 : 1.0
        }

        RowLayout {
            Layout.preferredWidth: root.actionsGroupW
            Layout.minimumWidth: root.actionsGroupW
            Layout.maximumWidth: root.actionsGroupW
            Layout.preferredHeight: 24
            Layout.alignment: Qt.AlignVCenter
            spacing: root.actionsGap

            Item {
                id: trackDlBadge
                visible: !root.compactMode
                Layout.preferredWidth: root.dlColW
                Layout.minimumWidth: root.dlColW
                Layout.maximumWidth: root.dlColW
                Layout.preferredHeight: 22
                Layout.alignment: Qt.AlignVCenter
                opacity: root.isDownloaded ? 1.0 : (root.isDownloading ? 0.55 : 0.0)
                Behavior on opacity { NumberAnimation { duration: 100 } }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 12
                    height: 12
                    iconWidth: 12
                    iconHeight: 12
                    source: root.isDownloaded ? "qrc:/icons/status/downloaded.svg" : "qrc:/icons/actions/download.svg"
                    iconColor: root.isDownloaded ? Theme.systemRed : root.fgSecondary
                }
            }

            Rectangle {
                id: trackFavBtn
                visible: !root.compactMode
                Layout.preferredWidth: root.favColW
                Layout.minimumWidth: root.favColW
                Layout.maximumWidth: root.favColW
                Layout.preferredHeight: 22
                Layout.alignment: Qt.AlignVCenter
                radius: 11
                color: trackFavMouse.containsMouse ? Theme.systemQuaternary : "transparent"
                opacity: ((!root.isUnavailable && root.rowHovered) || !!root.trackData.is_favorited) ? 1.0 : 0.0
                Behavior on opacity { NumberAnimation { duration: 100 } }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 12
                    height: 12
                    iconWidth: 12
                    iconHeight: 12
                    source: root.trackData.is_favorited ? "qrc:/icons/actions/favorite-filled.svg" : "qrc:/icons/actions/favorite.svg"
                    iconColor: root.trackData.is_favorited ? Theme.favoriteColor : root.fgSecondary
                }

                MouseArea {
                    id: trackFavMouse
                    anchors.fill: parent
                    enabled: trackFavBtn.opacity > 0.01
                    hoverEnabled: true
                    onClicked: root.toggleFavoriteRequested(root.trackData)
                }
            }

            Rectangle {
                id: trackMoreBtn
                Layout.preferredWidth: root.moreColW
                Layout.minimumWidth: root.moreColW
                Layout.maximumWidth: root.moreColW
                Layout.preferredHeight: root.compactMode ? 28 : 22
                Layout.alignment: Qt.AlignVCenter
                radius: root.compactMode ? 14 : 11
                color: trackMoreMouse.containsMouse ? Theme.systemQuaternary : "transparent"
                opacity: (root.rowHovered || root.compactMode) ? 1.0 : 0.0
                Behavior on opacity { NumberAnimation { duration: 100 } }

                SvgIcon {
                    anchors.centerIn: parent
                    width: root.compactMode ? 15 : 13
                    height: root.compactMode ? 15 : 13
                    iconWidth: root.compactMode ? 15 : 13
                    iconHeight: root.compactMode ? 15 : 13
                    source: "qrc:/icons/actions/more.svg"
                    iconColor: root.compactMode ? root.fgSecondary : Theme.systemRed
                }

                MouseArea {
                    id: trackMoreMouse
                    anchors.fill: parent
                    enabled: trackMoreBtn.opacity > 0.01
                    hoverEnabled: true
                    onClicked: {
                        const pt = trackMoreBtn.mapToGlobal(trackMoreBtn.width / 2, trackMoreBtn.height)
                        const payload = root.selection ? root.selection.contextPayload(root.rowIndex, root.trackData) : root.trackData
                        root.contextMenuRequested(payload, pt.x, pt.y)
                    }
                }
            }
        }
    }
    }

    function formatDuration(ms) {
        const totalSec = Math.floor(ms / 1000)
        const mins = Math.floor(totalSec / 60)
        const secs = totalSec % 60
        return mins + ":" + (secs < 10 ? "0" : "") + secs
    }
}
