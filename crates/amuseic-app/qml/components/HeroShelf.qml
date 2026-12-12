import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"
import "../js/ShelfScroll.js" as ShelfScroll

// @slot HeroShelf title=root.title items=root.items
ColumnLayout {
    id: root
    property string title: ""
    property var items: []
    property int gutter: 25
    signal itemActivated(string routePath)
    signal playRequested(var payload)
    signal contextMenuRequested(var payload, real gx, real gy)

    readonly property int cardWidth: Math.max(320, Math.floor((Math.max(root.width, 640) - root.gutter * 2 - 20) / 2))
    readonly property real cardAspect: (root.items.length > 0 && (root.items[0].aspect_ratio || "") === "super_hero_wide")
        ? (22.0 / 9.0)
        : (68.0 / 39.0)
    readonly property int cardArtworkHeight: Math.round(cardWidth / cardAspect)
    readonly property bool hasAnyEyebrow: {
        for (let i = 0; i < root.items.length; i++) {
            if ((root.items[i].eyebrow || "").length > 0) return true
        }
        return false
    }
    readonly property bool hasAnySubtitle: {
        for (let i = 0; i < root.items.length; i++) {
            if ((root.items[i].subtitle || "").length > 0) return true
        }
        return false
    }
    readonly property int maxHeaderHeight: (hasAnyEyebrow ? 18 : 0) + 25 + (hasAnySubtitle ? 25 : 0) + 6

    spacing: 12

    // @style "HeroShelf > .title"
    Text {
        visible: root.title.length > 0
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        text: root.title
        font.family: Typography.fontFamily
        font.pixelSize: Typography.title2Size
        font.weight: Font.Bold
        color: Theme.systemPrimary
        elide: Text.ElideRight
    }

    Item {
        Layout.fillWidth: true
        Layout.preferredHeight: root.cardArtworkHeight + root.maxHeaderHeight

        NumberAnimation {
            id: heroScrollAnim
            target: heroList
            property: "contentX"
            duration: 260
            easing.type: Easing.OutCubic
        }

        function smoothScrollBy(delta) {
            ShelfScroll.smoothScrollBy(heroList, heroScrollAnim, delta)
        }

        ListView {
            id: heroList
            anchors.top: parent.top
            anchors.bottom: parent.bottom
            anchors.left: parent.left
            anchors.leftMargin: Theme.sidebarBlurBleed ? -Theme.dockedLeftInset : 0
            anchors.right: parent.right
            anchors.rightMargin: Theme.sidebarBlurBleed ? -Theme.dockedRightInset : 0
            orientation: ListView.Horizontal
            spacing: 20
            leftMargin: root.gutter + (Theme.sidebarBlurBleed ? Theme.dockedLeftInset : 0)
            rightMargin: root.gutter + (Theme.sidebarBlurBleed ? Theme.dockedRightInset : 0)
            clip: true
            reuseItems: false
            cacheBuffer: Math.max(600, Math.round(width * 0.75))
            model: root.items

            delegate: Item {
                visible: !ListView.view || ((x + width) >= (ListView.view.contentX - 240) && x <= (ListView.view.contentX + ListView.view.width + 240))
                required property var modelData
                width: root.cardWidth
                height: heroCardCol.implicitHeight

                ColumnLayout {
                    id: heroCardCol
                    width: parent.width
                    spacing: 4

                    Text {
                        Layout.fillWidth: true
                        text: (modelData.eyebrow || "").toUpperCase()
                        font.family: Typography.fontFamily
                        font.pixelSize: 11
                        font.weight: Font.DemiBold
                        color: Theme.systemSecondary
                        elide: Text.ElideRight
                        visible: text.length > 0
                    }

                    Text {
                        Layout.fillWidth: true
                        text: modelData.title || ""
                        font.family: Typography.fontFamily
                        font.pixelSize: 17
                        font.weight: Font.Normal
                        color: Theme.systemPrimary
                        elide: Text.ElideRight
                    }

                    Text {
                        Layout.fillWidth: true
                        text: modelData.subtitle || ""
                        font.family: Typography.fontFamily
                        font.pixelSize: 17
                        font.weight: Font.Normal
                        color: Theme.systemSecondary
                        elide: Text.ElideRight
                        visible: text.length > 0
                    }

                    Item {
                        Layout.fillWidth: true
                        Layout.preferredHeight: root.cardArtworkHeight

                        MouseArea {
                            id: heroCardMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            acceptedButtons: Qt.LeftButton | Qt.RightButton
                            onClicked: (mouse) => {
                                if (mouse.button === Qt.RightButton) {
                                    const pt = mapToGlobal(mouse.x, mouse.y)
                                    root.contextMenuRequested(modelData, pt.x, pt.y)
                                    return
                                }
                                if (modelData.route_path) {
                                    root.itemActivated(modelData.route_path)
                                }
                            }
                        }

                        ArtworkImage {
                            anchors.fill: parent
                            cornerRadius: 10
                            sourceUrl: modelData.hero_artwork_url || modelData.artwork_url || ""
                            bgColor: modelData.bg_color || ""
                            videoUrl: modelData.video_url || ""
                            videoUrlMobile: modelData.video_url_mobile || ""
                        }

                        Rectangle {
                            anchors.left: parent.left
                            anchors.right: parent.right
                            anchors.bottom: parent.bottom
                            height: 92
                            radius: 10
                            gradient: Gradient {
                                GradientStop { position: 0.0; color: "#00000000" }
                                GradientStop { position: 1.0; color: "#bf000000" }
                            }
                        }

                        Text {
                            anchors.left: parent.left
                            anchors.right: thumbBox.left
                            anchors.bottom: parent.bottom
                            anchors.margins: 14
                            text: modelData.description || ""
                            wrapMode: Text.WordWrap
                            maximumLineCount: 2
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.calloutSize
                            color: "#ebffffff"
                            visible: text.length > 0
                        }

                        ArtworkImage {
                            id: thumbBox
                            anchors.right: parent.right
                            anchors.bottom: parent.bottom
                            anchors.margins: 12
                            width: 48
                            height: 48
                            cornerRadius: 6
                            sourceUrl: modelData.artwork_url || ""
                            visible: (modelData.artwork_url || "").length > 0
                        }

                        Rectangle {
                            anchors.left: parent.left
                            anchors.top: parent.top
                            anchors.margins: 12
                            width: 32
                            height: 32
                            radius: 16
                            color: heroPlayMouse.containsMouse ? Theme.systemRed : "#cc000000"
                            visible: heroCardMouse.containsMouse || heroPlayMouse.containsMouse || heroMoreMouse.containsMouse

                            SvgIcon {
                                anchors.centerIn: parent
                                width: 13
                                height: 13
                                iconWidth: 13
                                iconHeight: 13
                                source: "qrc:/icons/play.svg"
                                iconColor: "#ffffff"
                            }

                            MouseArea {
                                id: heroPlayMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                onPressed: root.playRequested(modelData)
                            }
                        }

                        Rectangle {
                            id: heroMoreBtn
                            anchors.right: parent.right
                            anchors.top: parent.top
                            anchors.margins: 12
                            width: 32
                            height: 32
                            radius: 16
                            color: heroMoreMouse.containsMouse ? Theme.systemRed : "#cc000000"
                            visible: heroCardMouse.containsMouse || heroPlayMouse.containsMouse || heroMoreMouse.containsMouse

                            SvgIcon {
                                anchors.centerIn: parent
                                width: 15
                                height: 15
                                iconWidth: 15
                                iconHeight: 15
                                source: "qrc:/icons/more.svg"
                                iconColor: "#ffffff"
                            }

                            MouseArea {
                                id: heroMoreMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                onClicked: {
                                    const pt = heroMoreBtn.mapToGlobal(heroMoreBtn.width / 2, heroMoreBtn.height)
                                    root.contextMenuRequested(modelData, pt.x, pt.y)
                                }
                            }
                        }
                    }
                }
            }
        }

        CarouselPaddle {
            anchors.left: parent.left
            anchors.leftMargin: 6
            anchors.verticalCenter: parent.verticalCenter
            anchors.verticalCenterOffset: Math.round(root.maxHeaderHeight / 2)
            pointingRight: false
            opacity: (listHover.hovered && !heroList.atXBeginning) ? 1.0 : 0.0
            visible: opacity > 0.01
            Behavior on opacity { NumberAnimation { duration: 160; easing.type: Easing.OutCubic } }
            onClicked: parent.smoothScrollBy(-Math.max(460, heroList.width * 0.75))
        }
        CarouselPaddle {
            anchors.right: parent.right
            anchors.rightMargin: 6
            anchors.verticalCenter: parent.verticalCenter
            anchors.verticalCenterOffset: Math.round(root.maxHeaderHeight / 2)
            pointingRight: true
            opacity: (listHover.hovered && !heroList.atXEnd) ? 1.0 : 0.0
            visible: opacity > 0.01
            Behavior on opacity { NumberAnimation { duration: 160; easing.type: Easing.OutCubic } }
            onClicked: parent.smoothScrollBy(Math.max(460, heroList.width * 0.75))
        }

        HoverHandler {
            id: listHover
            acceptedDevices: PointerDevice.AllDevices
        }
    }

    component CarouselPaddle: Item {
        id: paddleRoot
        property bool pointingRight: true
        signal clicked()
        width: 28
        height: 52

        FrostedPillBackdrop {
            anchors.fill: parent
            sourceItem: heroList
            radius: 14
            variant: "thinMaterial"
            pressed: paddleMouse.pressed
            active: paddleRoot.visible
        }

        SvgIcon {
            anchors.centerIn: parent
            width: 12
            height: 12
            iconWidth: 14
            iconHeight: 8
            rotation: parent.pointingRight ? -90 : 90
            source: "qrc:/icons/chevron.svg"
            iconColor: Theme.systemSecondary
        }

        MouseArea {
            id: paddleMouse
            anchors.fill: parent
            onClicked: parent.clicked()
        }
    }
}
