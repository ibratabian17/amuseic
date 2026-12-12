import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../js/ShelfScroll.js" as ShelfScroll

// @slot CircleLockupShelf title=root.title items=root.items
ColumnLayout {
    id: root
    property string title: ""
    property var items: []
    property int gutter: 40
    property string seeAllRoute: ""
    signal itemActivated(string routePath)
    signal contextMenuRequested(var payload, real gx, real gy)
    signal seeAllRequested(var shelfPayload)

    spacing: 12

    Item {
        visible: root.title.length > 0
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.preferredHeight: circleHdrRow.implicitHeight

        RowLayout {
            id: circleHdrRow
            spacing: 6

            // @style "CircleLockupShelf > .title"
            Text {
                text: root.title
                font.family: Typography.fontFamily
                font.pixelSize: Typography.title2Size
                font.weight: Font.Bold
                font.underline: circleHeaderMouse.containsMouse
                color: Theme.systemPrimary
                elide: Text.ElideRight
            }

            // @style "CircleLockupShelf > .icon"
            SvgIcon {
                Layout.preferredWidth: 10
                Layout.preferredHeight: 10
                iconWidth: 12
                iconHeight: 7
                rotation: -90
                source: "qrc:/icons/chevron.svg"
                iconColor: circleHeaderMouse.containsMouse ? Theme.systemPrimary : Theme.systemSecondary
            }
        }

        MouseArea {
            id: circleHeaderMouse
            anchors.left: parent.left
            anchors.top: parent.top
            anchors.bottom: parent.bottom
            width: circleHdrRow.implicitWidth
            enabled: root.items.length > 0 || root.seeAllRoute.length > 0
            hoverEnabled: true
            onClicked: root.seeAllRequested({
                title: root.title,
                kind: "circle_lockup",
                items: root.items,
                tracks: [],
                see_all_route: root.seeAllRoute
            })
        }
    }

    readonly property int cardWidth: Math.max(144, Math.min(200, Math.floor((Math.max(400, root.width) - root.gutter * 2 - 80) / 5)))

    Item {
        Layout.fillWidth: true
        Layout.preferredHeight: root.cardWidth + 52

        NumberAnimation {
            id: circleScrollAnim
            target: circleList
            property: "contentX"
            duration: 260
            easing.type: Easing.OutCubic
        }

        function smoothScrollBy(delta) {
            ShelfScroll.smoothScrollBy(circleList, circleScrollAnim, delta)
        }

        ListView {
            id: circleList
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
                id: cell
                required property var modelData
                readonly property int cardW: root.cardWidth
                width: cardW
                height: cardW + 48

                MouseArea {
                    id: cellMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    acceptedButtons: Qt.LeftButton | Qt.RightButton
                    onClicked: (mouse) => {
                        if (mouse.button === Qt.RightButton) {
                            const pt = cellMouse.mapToGlobal(mouse.x, mouse.y)
                            root.contextMenuRequested(cell.modelData, pt.x, pt.y)
                            return
                        }
                        if (cell.modelData.route_path) {
                            root.itemActivated(cell.modelData.route_path)
                        }
                    }
                }

                Column {
                    anchors.fill: parent
                    spacing: 8

                    Item {
                        width: cell.cardW
                        height: cell.cardW

                        ArtworkImage {
                            id: circleArt
                            anchors.fill: parent
                            circular: true
                            artistPictures: (cell.modelData.kind || "") === "artists"
                            sourceUrl: cell.modelData.artwork_url || ""
                            bgColor: cell.modelData.bg_color || ""
                        }

                        Rectangle {
                            anchors.fill: parent
                            radius: width / 2
                            color: "#33000000"
                            visible: cellMouse.containsMouse || moreMouse.containsMouse
                        }

                        Item {
                            id: moreBtn
                            anchors.right: parent.right
                            anchors.bottom: parent.bottom
                            anchors.margins: 8
                            width: 28
                            height: 28
                            visible: cellMouse.containsMouse || moreMouse.containsMouse

                            FrostedPillBackdrop {
                                anchors.fill: parent
                                sourceItem: circleArt
                                radius: 14
                                variant: "darkPlatter"
                                hovered: moreMouse.containsMouse
                                active: moreBtn.visible
                            }

                            SvgIcon {
                                anchors.centerIn: parent
                                width: 14
                                height: 14
                                iconWidth: 14
                                iconHeight: 14
                                source: "qrc:/icons/more.svg"
                                iconColor: "#ffffff"
                            }

                            MouseArea {
                                id: moreMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                onClicked: {
                                    const pt = moreBtn.mapToGlobal(moreBtn.width / 2, moreBtn.height)
                                    root.contextMenuRequested(cell.modelData, pt.x, pt.y)
                                }
                            }
                        }
                    }

                    Text {
                        width: cell.cardW
                        horizontalAlignment: Text.AlignHCenter
                        text: cell.modelData.title || ""
                        elide: Text.ElideRight
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.calloutSize
                        font.weight: Font.Medium
                        color: Theme.systemPrimary
                    }

                    Text {
                        width: cell.cardW
                        horizontalAlignment: Text.AlignHCenter
                        text: cell.modelData.subtitle || ""
                        elide: Text.ElideRight
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        color: Theme.systemSecondary
                        visible: text.length > 0
                    }
                }
            }
        }

        Item {
            id: circleLeftPaddle
            anchors.left: parent.left
            anchors.leftMargin: 6
            anchors.verticalCenter: parent.verticalCenter
            anchors.verticalCenterOffset: -20
            width: 28
            height: 52
            opacity: (circleHover.hovered && !circleList.atXBeginning) ? 1.0 : 0.0
            visible: opacity > 0.01
            Behavior on opacity { NumberAnimation { duration: 160; easing.type: Easing.OutCubic } }

            FrostedPillBackdrop {
                anchors.fill: parent
                sourceItem: circleList
                radius: 14
                variant: "thinMaterial"
                pressed: circleLeftPaddleMouse.pressed
                active: circleLeftPaddle.visible
            }

            SvgIcon {
                anchors.centerIn: parent
                width: 12
                height: 12
                iconWidth: 14
                iconHeight: 8
                rotation: 90
                source: "qrc:/icons/chevron.svg"
                iconColor: Theme.systemSecondary
            }

            MouseArea {
                id: circleLeftPaddleMouse
                anchors.fill: parent
                onClicked: parent.parent.smoothScrollBy(-Math.max(360, circleList.width * 0.72))
            }
        }

        Item {
            id: circleRightPaddle
            anchors.right: parent.right
            anchors.rightMargin: 6
            anchors.verticalCenter: parent.verticalCenter
            anchors.verticalCenterOffset: -20
            width: 28
            height: 52
            opacity: (circleHover.hovered && !circleList.atXEnd) ? 1.0 : 0.0
            visible: opacity > 0.01
            Behavior on opacity { NumberAnimation { duration: 160; easing.type: Easing.OutCubic } }

            FrostedPillBackdrop {
                anchors.fill: parent
                sourceItem: circleList
                radius: 14
                variant: "thinMaterial"
                pressed: circleRightPaddleMouse.pressed
                active: circleRightPaddle.visible
            }

            SvgIcon {
                anchors.centerIn: parent
                width: 12
                height: 12
                iconWidth: 14
                iconHeight: 8
                rotation: -90
                source: "qrc:/icons/chevron.svg"
                iconColor: Theme.systemSecondary
            }

            MouseArea {
                id: circleRightPaddleMouse
                anchors.fill: parent
                onClicked: parent.parent.smoothScrollBy(Math.max(360, circleList.width * 0.72))
            }
        }

        HoverHandler {
            id: circleHover
            acceptedDevices: PointerDevice.AllDevices
        }
    }
}
