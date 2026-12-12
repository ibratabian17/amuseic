import QtQuick
import QtQuick.Layouts
import "../../singletons"

// @slot SettingsExpandRow title=title expanded=expanded
Rectangle {
    property string title: ""
    property bool expanded: false
    signal toggled()
    Layout.fillWidth: true
    Layout.preferredHeight: 36
    // @style-prop SettingsExpandRow background
    color: expMouse.containsMouse ? (Theme.isDark ? "#0affffff" : "#06000000") : "transparent"

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: 14
        anchors.rightMargin: 14
        spacing: 8

        Text {
            Layout.fillWidth: true
            text: title
            font.family: Typography.fontFamily
            font.pixelSize: 12
            font.weight: Font.Medium
            color: Theme.systemSecondary
        }

        Text {
            text: expanded ? "⌄" : "›"
            font.family: Typography.fontFamily
            font.pixelSize: 14
            font.weight: Font.Medium
            color: Theme.systemTertiary
        }
    }

    MouseArea {
        id: expMouse
        anchors.fill: parent
        hoverEnabled: true
        cursorShape: Qt.PointingHandCursor
        onClicked: toggled()
    }
}
