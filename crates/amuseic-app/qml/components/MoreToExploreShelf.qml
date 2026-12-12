import QtQuick
import QtQuick.Layouts
import "../singletons"

// @slot MoreToExploreShelf title=root.title items=root.items
ColumnLayout {
    id: root
    property string title: ""
    property var items: []
    property int gutter: 40
    signal itemActivated(string routePath)

    spacing: 14

    // @style "MoreToExploreShelf > .title"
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
        Layout.leftMargin: root.gutter
        Layout.rightMargin: root.gutter
        Layout.preferredHeight: moreFlow.implicitHeight

        Flow {
            id: moreFlow
            width: parent.width
            spacing: 16

            Repeater {
                model: root.items
                // @style "MoreToExploreShelf > .item" hover=linkMouse.containsMouse morph
                delegate: Rectangle {
                    required property var modelData
                    readonly property int cols: widthHint()
                    function widthHint() {
                        const avail = moreFlow.width
                        if (avail >= 860) return 3
                        if (avail >= 520) return 2
                        return 1
                    }
                    width: Math.max(200, Math.floor((moreFlow.width - (cols - 1) * 16) / cols))
                height: 58
                radius: 10
                color: linkMouse.containsMouse ? Theme.tracklistHoverColor : Theme.shelfBg

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 18
                    anchors.rightMargin: 16
                    spacing: 8

                    // @style "MoreToExploreShelf > .item > .title"
                    Text {
                        Layout.fillWidth: true
                        text: modelData.title || ""
                        elide: Text.ElideRight
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.title3Size
                        font.weight: Font.Medium
                        color: Theme.systemPrimary
                    }

                    // @style "MoreToExploreShelf > .item > .icon"
                    SvgIcon {
                        width: 10
                        height: 10
                        iconWidth: 12
                        iconHeight: 7
                        rotation: -90
                        source: "qrc:/icons/chevron.svg"
                        iconColor: Theme.systemSecondary
                    }
                }

                    MouseArea {
                        id: linkMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: {
                            if (modelData.route_path && modelData.route_path.startsWith("/")) {
                                root.itemActivated(modelData.route_path)
                            }
                        }
                    }
                }
            }
        }
    }
}
