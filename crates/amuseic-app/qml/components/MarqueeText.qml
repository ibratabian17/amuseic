import QtQuick
import "../singletons"

// @slot MarqueeText text=root.text
Item {
    id: root
    property string text: ""
    // @style-prop MarqueeText color
    property color textColor: Theme.systemPrimary
    property int fontSize: Typography.bodySize
    property int fontWeight: Font.Normal
    property int horizontalAlignment: Text.AlignHCenter
    property real gapPx: 36
    property real fadePx: 24
    property bool showExplicitBadge: false
    property int badgeSize: Math.max(12, Math.round(fontSize * 0.92))
    property color badgeBgColor: Theme.systemTertiary
    property color badgeFgColor: Theme.isDark ? "#d9000000" : "#f2ffffff"
    property bool showLosslessBadge: false
    property int losslessWidth: 15
    property int losslessHeight: 9
    property color losslessColor: Theme.systemSecondary
    property bool showSingBadge: false
    property color singBgColor: Theme.isDark ? "#26ffffff" : "#1a000000"
    property color singFgColor: Theme.systemSecondary

    implicitWidth: contentCopy1.implicitWidth
    implicitHeight: Math.max(label.implicitHeight, (showExplicitBadge || showSingBadge) ? badgeSize : 0, showLosslessBadge ? losslessHeight : 0)

    readonly property real dpr: (Window.window && Window.window.devicePixelRatio > 0) ? Window.window.devicePixelRatio : Screen.devicePixelRatio
    readonly property bool overflows: contentCopy1.implicitWidth > root.width + 2
    readonly property real loopSpan: contentCopy1.implicitWidth + root.gapPx
    readonly property real fadeStop: Math.min(0.22, root.fadePx / Math.max(1, root.width))
    readonly property real leftFadeStrength: !overflows ? 0.0 : Math.min(
        Math.min(1.0, Math.max(0.0, -marqueeTrack.x / root.fadePx)),
        Math.min(1.0, Math.max(0.0, (loopSpan + marqueeTrack.x) / root.fadePx))
    )

    Item {
        id: marqueeViewport
        anchors.fill: parent
        clip: true
        layer.enabled: root.visible && root.overflows
        layer.smooth: true
        layer.textureSize: Qt.size(Math.max(1, Math.round(width * root.dpr)), Math.max(1, Math.round(height * root.dpr)))
        layer.effect: ShaderEffect {
            property real uFadeStop: root.fadeStop
            property real uLeftStrength: root.leftFadeStrength
            property real uRightStrength: 1.0
            fragmentShader: "qrc:/shaders/marquee_fade.frag.qsb"
        }

        Row {
            id: marqueeTrack
            x: root.overflows ? 0 : (root.horizontalAlignment === Text.AlignHCenter ? Math.max(0, (marqueeViewport.width - contentCopy1.implicitWidth) / 2) : 0)
            y: (marqueeViewport.height - contentCopy1.implicitHeight) / 2
            spacing: root.gapPx

            Row {
                id: contentCopy1
                spacing: 5

                Text {
                    id: label
                    anchors.verticalCenter: parent.verticalCenter
                    text: root.text
                    color: root.textColor
                    font.family: Typography.fontFamily
                    font.pixelSize: root.fontSize
                    font.weight: root.fontWeight
                }

                Rectangle {
                    visible: root.showExplicitBadge && root.text.length > 0
                    anchors.verticalCenter: parent.verticalCenter
                    width: root.badgeSize
                    height: root.badgeSize
                    radius: Math.max(2, Math.round(root.badgeSize * 0.22))
                    color: root.badgeBgColor

                    Text {
                        anchors.centerIn: parent
                        text: "E"
                        font.family: Typography.fontFamily
                        font.pixelSize: Math.max(8, Math.round(root.badgeSize * 0.68))
                        font.weight: Font.Bold
                        color: root.badgeFgColor
                    }
                }

                SvgIcon {
                    visible: root.showLosslessBadge && root.text.length > 0
                    anchors.verticalCenter: parent.verticalCenter
                    width: root.losslessWidth
                    height: root.losslessHeight
                    iconWidth: root.losslessWidth
                    iconHeight: root.losslessHeight
                    source: "qrc:/icons/lossless.svg"
                    iconColor: root.losslessColor
                }

                Rectangle {
                    visible: root.showSingBadge && root.text.length > 0
                    anchors.verticalCenter: parent.verticalCenter
                    width: singLbl1.implicitWidth + 8
                    height: root.badgeSize
                    radius: 3
                    color: root.singBgColor

                    Text {
                        id: singLbl1
                        anchors.centerIn: parent
                        text: "Sing"
                        font.family: Typography.fontFamily
                        font.pixelSize: 8
                        font.weight: Font.Bold
                        color: root.singFgColor
                    }
                }
            }

            Row {
                visible: root.overflows
                spacing: 5

                Text {
                    anchors.verticalCenter: parent.verticalCenter
                    text: root.text
                    color: root.textColor
                    font.family: Typography.fontFamily
                    font.pixelSize: root.fontSize
                    font.weight: root.fontWeight
                }

                Rectangle {
                    visible: root.showExplicitBadge && root.text.length > 0
                    anchors.verticalCenter: parent.verticalCenter
                    width: root.badgeSize
                    height: root.badgeSize
                    radius: Math.max(2, Math.round(root.badgeSize * 0.22))
                    color: root.badgeBgColor

                    Text {
                        anchors.centerIn: parent
                        text: "E"
                        font.family: Typography.fontFamily
                        font.pixelSize: Math.max(8, Math.round(root.badgeSize * 0.68))
                        font.weight: Font.Bold
                        color: root.badgeFgColor
                    }
                }

                SvgIcon {
                    visible: root.showLosslessBadge && root.text.length > 0
                    anchors.verticalCenter: parent.verticalCenter
                    width: root.losslessWidth
                    height: root.losslessHeight
                    iconWidth: root.losslessWidth
                    iconHeight: root.losslessHeight
                    source: "qrc:/icons/lossless.svg"
                    iconColor: root.losslessColor
                }

                Rectangle {
                    visible: root.showSingBadge && root.text.length > 0
                    anchors.verticalCenter: parent.verticalCenter
                    width: singLbl2.implicitWidth + 8
                    height: root.badgeSize
                    radius: 3
                    color: root.singBgColor

                    Text {
                        id: singLbl2
                        anchors.centerIn: parent
                        text: "Sing"
                        font.family: Typography.fontFamily
                        font.pixelSize: 8
                        font.weight: Font.Bold
                        color: root.singFgColor
                    }
                }
            }

            SequentialAnimation on x {
                running: root.visible && root.overflows && !Theme.reducedMotion && !hoverArea.containsMouse
                    && root.Window.window !== null && root.Window.window.visibility !== Window.Minimized
                loops: Animation.Infinite
                PauseAnimation { duration: 1500 }
                NumberAnimation {
                    from: 0
                    to: -root.loopSpan
                    duration: Math.max(2500, Math.round(root.loopSpan * 28))
                    easing.type: Easing.Linear
                }
                PropertyAction { value: 0 }
            }
        }
    }

    function _resetTrackX() {
        marqueeTrack.x = Qt.binding(function() {
            return root.overflows ? 0 : (root.horizontalAlignment === Text.AlignHCenter ? Math.max(0, (marqueeViewport.width - contentCopy1.implicitWidth) / 2) : 0)
        })
    }
    onTextChanged: _resetTrackX()
    onShowExplicitBadgeChanged: _resetTrackX()
    onShowLosslessBadgeChanged: _resetTrackX()
    onShowSingBadgeChanged: _resetTrackX()
    onOverflowsChanged: if (!overflows) _resetTrackX()

    MouseArea {
        id: hoverArea
        anchors.fill: parent
        hoverEnabled: true
        acceptedButtons: Qt.NoButton
    }
}
