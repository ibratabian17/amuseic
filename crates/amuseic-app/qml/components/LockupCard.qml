import QtQuick
import "../singletons"

// @slot LockupCard itemData=root.itemData cardWidth=root.cardWidth
Item {
    id: root
    property var itemData: ({})
    property int cardWidth: 168
    property bool hasAmbientBg: false
    property bool isDarkAmbient: false
    // @style-prop LockupCard color
    readonly property color fgPrimary: hasAmbientBg ? (isDarkAmbient ? "#ebffffff" : "#e0000000") : Theme.systemPrimary
    // @style-prop "LockupCard > .subtitle" color
    readonly property color fgSecondary: hasAmbientBg ? (isDarkAmbient ? "#a3ffffff" : "#8f000000") : Theme.systemSecondary
    signal activated(string routePath)
    signal playRequested(var payload)
    signal contextMenuRequested(var payload, real gx, real gy)

    readonly property bool isWide: (itemData.aspect_ratio || "") === "wide"
    readonly property int artHeight: isWide ? Math.round(cardWidth * 9 / 16) : cardWidth
    readonly property bool isArtist: (itemData.kind || "") === "artists" || (itemData.kind || "") === "library-artists" || (itemData.kind || "") === "social-profiles"
    readonly property bool playOnLeftPress: (itemData.kind || "") === "stations" || itemData.kind === "music-videos" || itemData.kind === "songs" || itemData.kind === "uploaded-audios"
    readonly property var socialBadges: isArtist ? [] : Theme.socialBadgesFor(itemData.id || "", itemData.catalog_id || "", 3)

    width: cardWidth
    height: artHeight + 48
    implicitWidth: cardWidth
    implicitHeight: artHeight + 48
    scale: cardMouse.pressed ? 0.98 : 1.0
    Behavior on scale {
        enabled: !Theme.reducedMotion
        SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
    }

    MouseArea {
        id: cardMouse
        anchors.fill: parent
        hoverEnabled: true
        acceptedButtons: Qt.LeftButton | Qt.RightButton
        onPressed: (mouse) => {
            if (mouse.button === Qt.LeftButton && root.playOnLeftPress) {
                root.playRequested(root.itemData)
            }
        }
        onClicked: (mouse) => {
            if (mouse.button === Qt.RightButton) {
                const pt = cardMouse.mapToGlobal(mouse.x, mouse.y)
                root.contextMenuRequested(root.itemData, pt.x, pt.y)
                return
            }
            if (root.playOnLeftPress) return
            if (root.itemData.route_path) {
                root.activated(root.itemData.route_path)
            }
        }
    }

    Column {
        anchors.fill: parent
        spacing: 6

        Item {
            width: root.cardWidth
            height: root.artHeight

            RectShadow {
                radius: root.isArtist ? root.cardWidth * 0.5 : Theme.artworkRadius
                offsetY: 6
                blur: 14
                spread: -2
                color: Theme.isDark ? "#33000000" : "#1a000000"
            }

            ArtworkImage {
                id: cardArt
                anchors.fill: parent
                sourceUrl: root.itemData.artwork_url || root.itemData.hero_artwork_url || ""
                bgColor: root.itemData.bg_color || ""
                circular: root.isArtist
                artistPictures: (root.itemData.kind || "") === "artists" || (root.itemData.kind || "") === "library-artists"
                cornerRadius: Theme.artworkRadius
            }

            readonly property bool artHovered: cardMouse.containsMouse || playBtnMouse.containsMouse || moreBtnMouse.containsMouse

            Row {
                id: socialBadgeOverlay
                visible: root.socialBadges.length > 0 && opacity > 0.01
                anchors.right: parent.right
                anchors.bottom: parent.bottom
                anchors.margins: 8
                spacing: -8
                opacity: parent.artHovered ? 0.0 : 1.0
                Behavior on opacity { NumberAnimation { duration: 130; easing.type: Easing.OutQuad } }

                Repeater {
                    model: root.socialBadges
                    delegate: Item {
                        required property var modelData
                        required property int index
                        width: 32
                        height: 32
                        z: root.socialBadges.length - index

                        Rectangle {
                            anchors.centerIn: parent
                            width: parent.width + 2
                            height: parent.height + 2
                            radius: width / 2
                            color: "#40000000"
                        }

                        Rectangle {
                            anchors.fill: parent
                            radius: 16
                            color: "#3a3a40"
                            border.width: 1.5
                            border.color: "#ffffff"

                            ArtworkImage {
                                visible: (modelData.artwork_url || "").length > 0
                                anchors.fill: parent
                                anchors.margins: 1.5
                                circular: true
                                sourceUrl: modelData.artwork_url || ""
                            }

                            Text {
                                visible: (modelData.artwork_url || "").length === 0
                                anchors.centerIn: parent
                                text: ((modelData.name || modelData.handle || "?").replace(/^@/, "").slice(0, 1)).toUpperCase()
                                font.family: Typography.fontFamily
                                font.pixelSize: 12
                                font.weight: Font.Bold
                                color: "#ffffff"
                            }
                        }
                    }
                }
            }

            // @style "LockupCard > .artwork" keep-color
            Rectangle {
                anchors.fill: parent
                radius: root.isArtist ? width / 2 : Theme.artworkRadius
                color: "#38000000"
                opacity: parent.artHovered ? 1.0 : 0.0
                visible: opacity > 0.01
                Behavior on opacity { NumberAnimation { duration: 130; easing.type: Easing.OutQuad } }
            }

            Item {
                id: playBtn
                anchors.left: parent.left
                anchors.bottom: parent.bottom
                anchors.margins: 8
                width: 32
                height: 32
                opacity: (parent.artHovered && !root.isArtist) ? 1.0 : 0.0
                visible: opacity > 0.01
                Behavior on opacity { NumberAnimation { duration: 130; easing.type: Easing.OutQuad } }
                scale: playBtnMouse.pressed ? 0.88 : (playBtnMouse.containsMouse ? 1.06 : 1.0)
                Behavior on scale {
                    enabled: !Theme.reducedMotion
                    SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
                }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: cardArt
                    radius: 16
                    variant: "darkPlatter"
                    hovered: playBtnMouse.containsMouse
                    active: playBtn.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    anchors.horizontalCenterOffset: 1
                    width: 15
                    height: 15
                    iconWidth: 15
                    iconHeight: 15
                    source: "qrc:/icons/play.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    id: playBtnMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    onPressed: root.playRequested(root.itemData)
                }
            }

            Item {
                id: moreBtn
                anchors.right: parent.right
                anchors.bottom: parent.bottom
                anchors.margins: 8
                width: 32
                height: 32
                opacity: parent.artHovered ? 1.0 : 0.0
                visible: opacity > 0.01
                Behavior on opacity { NumberAnimation { duration: 130; easing.type: Easing.OutQuad } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: cardArt
                    radius: 16
                    variant: "darkPlatter"
                    hovered: moreBtnMouse.containsMouse
                    active: moreBtn.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 16
                    height: 16
                    iconWidth: 16
                    iconHeight: 16
                    source: "qrc:/icons/more.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    id: moreBtnMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    onClicked: {
                        const pt = moreBtn.mapToGlobal(moreBtn.width / 2, moreBtn.height)
                        root.contextMenuRequested(root.itemData, pt.x, pt.y)
                    }
                }
            }
        }

        Column {
            width: root.cardWidth
            spacing: 1

            Item {
                width: root.cardWidth
                height: 16
                clip: true

                // @style "LockupCard > .title"
                Text {
                    id: cardTitleTxt
                    anchors.left: parent.left
                    anchors.verticalCenter: parent.verticalCenter
                    width: Math.min(implicitWidth, Math.max(0, parent.width - (explicitBadge.visible ? 17 : 0)))
                    text: root.itemData.title || ""
                    elide: Text.ElideRight
                    font.family: Typography.fontFamily
                    font.pixelSize: 12
                    font.weight: Font.Medium
                    color: root.fgPrimary
                }

                // @style "LockupCard > .badge"
                Rectangle {
                    id: explicitBadge
                    visible: !!root.itemData.is_explicit
                    anchors.left: cardTitleTxt.right
                    anchors.leftMargin: 4
                    anchors.verticalCenter: parent.verticalCenter
                    width: 13
                    height: 13
                    radius: 2.5
                    color: Theme.systemTertiary

                    Text {
                        anchors.centerIn: parent
                        text: "E"
                        font.family: Typography.fontFamily
                        font.pixelSize: 9
                        font.weight: Font.Bold
                        color: Theme.pageBg
                    }
                }
            }

            // @style "LockupCard > .subtitle"
            Text {
                width: root.cardWidth
                text: root.itemData.subtitle || ""
                elide: Text.ElideRight
                font.family: Typography.fontFamily
                font.pixelSize: 12
                color: root.fgSecondary
            }
        }
    }
}
