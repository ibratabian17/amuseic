import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../js/ShelfScroll.js" as ShelfScroll

// @slot TwoRowLockupShelf title=root.title items=root.items
ColumnLayout {
    id: root
    property string title: ""
    property var items: []
    property int gutter: 40
    property bool showChevron: true
    property string seeAllRoute: ""
    signal itemActivated(string routePath)
    signal contextMenuRequested(var payload, real gx, real gy)
    signal seeAllRequested(var shelfPayload)

    readonly property var columns: {
        const cols = []
        for (let i = 0; i < items.length; i += 2) {
            cols.push(items.slice(i, i + 2))
        }
        return cols
    }

    spacing: 12

    Item {
        visible: root.title.length > 0
        Layout.fillWidth: true
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.preferredHeight: twoRowHdrInner.implicitHeight

        RowLayout {
            id: twoRowHdrInner
            spacing: 6

            // @style "TwoRowLockupShelf > .title"
            Text {
                text: root.title
                font.family: Typography.fontFamily
                font.pixelSize: Typography.title2Size
                font.weight: Font.Bold
                font.underline: root.showChevron && twoRowHeaderMouse.containsMouse
                color: Theme.systemPrimary
                elide: Text.ElideRight
            }

            // @style "TwoRowLockupShelf > .icon"
            SvgIcon {
                visible: root.showChevron
                width: 10
                height: 10
                iconWidth: 12
                iconHeight: 7
                rotation: -90
                source: "qrc:/icons/chevron.svg"
                iconColor: twoRowHeaderMouse.containsMouse ? Theme.systemPrimary : Theme.systemSecondary
            }
        }

        MouseArea {
            id: twoRowHeaderMouse
            anchors.left: parent.left
            anchors.top: parent.top
            anchors.bottom: parent.bottom
            width: twoRowHdrInner.implicitWidth
            enabled: root.showChevron && (root.items.length > 0 || root.seeAllRoute.length > 0)
            hoverEnabled: true
            onClicked: root.seeAllRequested({
                title: root.title,
                kind: "lockup",
                items: root.items,
                tracks: [],
                see_all_route: root.seeAllRoute
            })
        }
    }

    Item {
        Layout.fillWidth: true
        Layout.preferredHeight: 218

        NumberAnimation {
            id: twoRowScrollAnim
            target: twoRowList
            property: "contentX"
            duration: 260
            easing.type: Easing.OutCubic
        }

        function smoothScrollBy(delta) {
            ShelfScroll.smoothScrollBy(twoRowList, twoRowScrollAnim, delta)
        }

        ListView {
            id: twoRowList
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
            model: root.columns

            delegate: ColumnLayout {
                visible: !ListView.view || ((x + width) >= (ListView.view.contentX - 240) && x <= (ListView.view.contentX + ListView.view.width + 240))
                required property var modelData
                width: Math.max(260, Math.floor((root.width - root.gutter * 2 - 40) / 3))
                spacing: 24

                Repeater {
                    model: modelData
                    delegate: Rectangle {
                        required property var modelData
                        Layout.fillWidth: true
                        height: 97
                        radius: 8
                        color: cellMouse.containsMouse ? Theme.tracklistHoverColor : "transparent"

                        RowLayout {
                            anchors.fill: parent
                            spacing: 12

                            Item {
                                width: 97
                                height: 97

                                ArtworkImage {
                                    anchors.fill: parent
                                    cornerRadius: 8
                                    sourceUrl: modelData.artwork_url || ""
                                    bgColor: modelData.bg_color || ""
                                }

                                Rectangle {
                                    anchors.fill: parent
                                    radius: 8
                                    color: "#55000000"
                                    visible: cellMouse.containsMouse

                                    SvgIcon {
                                        anchors.centerIn: parent
                                        width: 22
                                        height: 22
                                        iconWidth: 22
                                        iconHeight: 22
                                        source: "qrc:/icons/play.svg"
                                        iconColor: "#ffffff"
                                    }
                                }
                            }

                            ColumnLayout {
                                Layout.fillWidth: true
                                Layout.alignment: Qt.AlignVCenter
                                spacing: 3

                                Text {
                                    Layout.fillWidth: true
                                    text: (modelData.eyebrow || "").toUpperCase()
                                    elide: Text.ElideRight
                                    font.family: Typography.fontFamily
                                    font.pixelSize: 11
                                    font.weight: Font.DemiBold
                                    color: Theme.systemSecondary
                                    visible: text.length > 0
                                }

                                Text {
                                    Layout.fillWidth: true
                                    text: modelData.title || ""
                                    elide: Text.ElideRight
                                    maximumLineCount: 2
                                    wrapMode: Text.WordWrap
                                    font.family: Typography.fontFamily
                                    font.pixelSize: Typography.bodySize
                                    font.weight: Font.Medium
                                    color: Theme.systemPrimary
                                }

                                Text {
                                    Layout.fillWidth: true
                                    text: modelData.subtitle || ""
                                    elide: Text.ElideRight
                                    font.family: Typography.fontFamily
                                    font.pixelSize: Typography.calloutSize
                                    color: Theme.systemSecondary
                                    visible: text.length > 0
                                }
                            }
                        }

                        MouseArea {
                            id: cellMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            acceptedButtons: Qt.LeftButton | Qt.RightButton
                            onClicked: (mouse) => {
                                if (mouse.button === Qt.RightButton) {
                                    const pt = cellMouse.mapToGlobal(mouse.x, mouse.y)
                                    root.contextMenuRequested(modelData, pt.x, pt.y)
                                    return
                                }
                                if (modelData.route_path) {
                                    root.itemActivated(modelData.route_path)
                                }
                            }
                        }
                    }
                }
            }
        }

        Item {
            id: twoRowLeftPaddle
            anchors.left: parent.left
            anchors.leftMargin: 6
            anchors.verticalCenter: parent.verticalCenter
            width: 28
            height: 52
            opacity: (twoRowHover.hovered && !twoRowList.atXBeginning) ? 1.0 : 0.0
            visible: opacity > 0.01
            Behavior on opacity { NumberAnimation { duration: 160; easing.type: Easing.OutCubic } }

            FrostedPillBackdrop {
                anchors.fill: parent
                sourceItem: twoRowList
                radius: 14
                variant: "thinMaterial"
                pressed: twoRowLeftPaddleMouse.pressed
                active: twoRowLeftPaddle.visible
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
                id: twoRowLeftPaddleMouse
                anchors.fill: parent
                onClicked: parent.parent.smoothScrollBy(-Math.max(330, twoRowList.width * 0.72))
            }
        }

        Item {
            id: twoRowRightPaddle
            anchors.right: parent.right
            anchors.rightMargin: 6
            anchors.verticalCenter: parent.verticalCenter
            width: 28
            height: 52
            opacity: (twoRowHover.hovered && !twoRowList.atXEnd) ? 1.0 : 0.0
            visible: opacity > 0.01
            Behavior on opacity { NumberAnimation { duration: 160; easing.type: Easing.OutCubic } }

            FrostedPillBackdrop {
                anchors.fill: parent
                sourceItem: twoRowList
                radius: 14
                variant: "thinMaterial"
                pressed: twoRowRightPaddleMouse.pressed
                active: twoRowRightPaddle.visible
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
                id: twoRowRightPaddleMouse
                anchors.fill: parent
                onClicked: parent.parent.smoothScrollBy(Math.max(330, twoRowList.width * 0.72))
            }
        }

        HoverHandler {
            id: twoRowHover
            acceptedDevices: PointerDevice.AllDevices
        }
    }
}
