import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"

// @slot MobileMiniPlayer
Item {
    id: root
    property var playerBridge: null
    property Item backdropSource: null
    property bool hasAmbientBg: false
    property bool isDarkAmbient: false
    signal expandRequested()

    readonly property bool effDark: hasAmbientBg ? isDarkAmbient : Theme.isDark
    readonly property color pillFill: Theme.increasedContrast
        ? (effDark ? "#f01c1c1e" : "#f5f5f7")
        : (effDark ? "#ba1c1c20" : "#d0ffffff")
    readonly property color pillBorder: effDark ? "#2effffff" : "#22000000"
    readonly property color fgPrimary: effDark ? "#f2ffffff" : "#e8141417"
    readonly property color fgSecondary: effDark ? "#a8ffffff" : "#8f141417"

    readonly property bool hasTrack: playerBridge ? playerBridge.has_track : false
    readonly property bool isPlaying: playerBridge ? playerBridge.is_playing : false
    readonly property string trackTitle: playerBridge ? (playerBridge.track_title || "") : ""
    readonly property string trackArtist: playerBridge ? (playerBridge.track_artist || "") : ""
    readonly property string artworkUrl: playerBridge ? (playerBridge.track_artwork_url || "") : ""

    property real swipeOffsetX: 0
    property bool isSwipingTrack: false
    property real _wheelAccumX: 0
    property double _lastWheelSkipMs: 0

    implicitHeight: Theme.mobileMiniPlayerHeight
    height: Theme.mobileMiniPlayerHeight

    Behavior on swipeOffsetX {
        enabled: !Theme.reducedMotion && !root.isSwipingTrack
        NumberAnimation {
            duration: 220
            easing.type: Easing.BezierSpline
            easing.bezierCurve: Theme.bezierEmphasizedDecelerate
        }
    }

    // @style MobileMiniPlayer kind=shadow
    RectShadow {
        radius: root.height / 2
        offsetY: 6
        blur: 20
        color: root.effDark ? "#5c000000" : "#20000000"
        hollow: true
    }

    // @style MobileMiniPlayer kind=backdrop
    GlassBackdrop {
        anchors.fill: parent
        visible: root.visible && root.backdropSource !== null && !Theme.increasedContrast && root.width > 0 && root.height > 0
        sourceItem: root.backdropSource
        live: visible
        blurStrength: Theme.effectiveGlassBlurStrength
        saturation: Theme.effectiveGlassSaturation
        cornerRadius: root.height / 2
        sourceRect: {
            const _deps = root.x + root.y + root.width + root.height
            if (!root.backdropSource || root.backdropSource.width <= 0 || root.backdropSource.height <= 0) {
                return Qt.rect(0, 0, 1, 1)
            }
            const pt = root.mapToItem(root.backdropSource, 0, 0)
            return Qt.rect(pt.x, pt.y, root.width, root.height)
        }
    }

    // @style MobileMiniPlayer gradient morph
    Rectangle {
        id: pillSurface
        anchors.fill: parent
        radius: root.height / 2
        color: root.pillFill
        border.width: 1
        border.color: root.pillBorder
        clip: true

        MouseArea {
            id: pillMouse
            anchors.fill: parent
            hoverEnabled: true
            cursorShape: Qt.PointingHandCursor
            property real pressX: 0
            property bool dragged: false

            onPressed: (mouse) => {
                pressX = mouse.x
                dragged = false
                root.isSwipingTrack = true
            }
            onPositionChanged: (mouse) => {
                if (!pressed) return
                const dx = mouse.x - pressX
                if (Math.abs(dx) > 8) dragged = true
                if (dragged) {
                    root.swipeOffsetX = Math.max(-72, Math.min(72, dx * 0.65))
                }
            }
            onReleased: (mouse) => {
                const dx = mouse.x - pressX
                root.isSwipingTrack = false
                if (dragged) {
                    if (dx <= -44 && root.playerBridge) {
                        root.playerBridge.next_track()
                    } else if (dx >= 44 && root.playerBridge) {
                        root.playerBridge.prev_track()
                    }
                    root.swipeOffsetX = 0
                } else {
                    root.swipeOffsetX = 0
                    root.expandRequested()
                }
                dragged = false
            }
            onCanceled: {
                root.isSwipingTrack = false
                root.swipeOffsetX = 0
                dragged = false
            }
            onWheel: (wheel) => {
                const ax = Math.abs(wheel.pixelDelta.x) > 0 ? wheel.pixelDelta.x : wheel.angleDelta.x
                const ay = Math.abs(wheel.pixelDelta.y) > 0 ? wheel.pixelDelta.y : wheel.angleDelta.y
                if (Math.abs(ax) > Math.abs(ay) && Math.abs(ax) > 0) {
                    wheel.accepted = true
                    const now = Date.now()
                    if (now - root._lastWheelSkipMs < 380) return
                    root._wheelAccumX += ax
                    const thresh = Math.abs(wheel.pixelDelta.x) > 0 ? 48 : 90
                    if (root._wheelAccumX <= -thresh && root.playerBridge) {
                        root._lastWheelSkipMs = now
                        root._wheelAccumX = 0
                        root.playerBridge.next_track()
                    } else if (root._wheelAccumX >= thresh && root.playerBridge) {
                        root._lastWheelSkipMs = now
                        root._wheelAccumX = 0
                        root.playerBridge.prev_track()
                    }
                } else {
                    root._wheelAccumX = 0
                    wheel.accepted = false
                }
            }
        }

        RowLayout {
            anchors.fill: parent
            anchors.leftMargin: 8
            anchors.rightMargin: 10
            spacing: 10

            Item {
                Layout.fillWidth: true
                Layout.fillHeight: true
                clip: true

                RowLayout {
                    anchors.fill: parent
                    spacing: 10
                    transform: Translate { x: root.swipeOffsetX }

                    ArtworkImage {
                        Layout.preferredWidth: 38
                        Layout.preferredHeight: 38
                        Layout.alignment: Qt.AlignVCenter
                        // @style-prop "MobileMiniPlayer > .artwork" borderRadius
                        cornerRadius: 8
                        lazyLoad: false
                        sourceUrl: root.artworkUrl
                    }

                    ColumnLayout {
                        Layout.fillWidth: true
                        Layout.minimumWidth: 0
                        Layout.alignment: Qt.AlignVCenter
                        spacing: 1

                        // @style MobileMiniPlayer kind=text
                        Text {
                            Layout.fillWidth: true
                            text: root.trackTitle
                            textFormat: Text.PlainText
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: 14
                            font.weight: Font.DemiBold
                            color: root.fgPrimary
                        }

                        // @style "MobileMiniPlayer > .subtitle" kind=text
                        Text {
                            visible: root.trackArtist.length > 0
                            Layout.fillWidth: true
                            text: root.trackArtist
                            textFormat: Text.PlainText
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: 12
                            color: root.fgSecondary
                        }
                    }
                }
            }

            // @style "MobileMiniPlayer > .controls" hover=playBtnM.containsMouse pressed=playBtnM.pressed morph
            Rectangle {
                Layout.preferredWidth: 36
                Layout.preferredHeight: 36
                Layout.alignment: Qt.AlignVCenter
                radius: 18
                color: playBtnM.pressed ? (root.effDark ? "#28ffffff" : "#18000000") : "transparent"

                // @style "MobileMiniPlayer > .controls" kind=icon hover=playBtnM.containsMouse pressed=playBtnM.pressed
                SvgIcon {
                    anchors.centerIn: parent
                    anchors.horizontalCenterOffset: root.isPlaying ? 0 : 1
                    width: 18
                    height: 18
                    iconWidth: 18
                    iconHeight: 18
                    source: root.isPlaying ? "qrc:/icons/player/pause.svg" : "qrc:/icons/player/play.svg"
                    iconColor: root.fgPrimary
                }

                MouseArea {
                    id: playBtnM
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onWheel: (wheel) => { wheel.accepted = false }
                    onClicked: if (root.playerBridge) root.playerBridge.toggle_play()
                }
            }

            // @style "MobileMiniPlayer > .controls" hover=nextBtnM.containsMouse pressed=nextBtnM.pressed morph
            Rectangle {
                Layout.preferredWidth: 36
                Layout.preferredHeight: 36
                Layout.alignment: Qt.AlignVCenter
                radius: 18
                color: nextBtnM.pressed ? (root.effDark ? "#28ffffff" : "#18000000") : "transparent"

                // @style "MobileMiniPlayer > .controls" kind=icon hover=nextBtnM.containsMouse pressed=nextBtnM.pressed
                SvgIcon {
                    anchors.centerIn: parent
                    width: 19
                    height: 19
                    iconWidth: 19
                    iconHeight: 19
                    source: "qrc:/icons/player/next.svg"
                    iconColor: root.fgPrimary
                }

                MouseArea {
                    id: nextBtnM
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onWheel: (wheel) => { wheel.accepted = false }
                    onClicked: if (root.playerBridge) root.playerBridge.next_track()
                }
            }
        }
    }
}
