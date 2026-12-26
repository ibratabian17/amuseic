import QtQuick
import QtQuick.Layouts
import "../../singletons"
import "../../components"

Rectangle {
    id: navRow
    property string iconSource: ""
    property string title: ""
    property string subtitle: ""
    property string valueText: ""
    property bool accentIcon: false
    signal triggered()

    Layout.fillWidth: true
    implicitHeight: Math.max(46, rowContent.implicitHeight + 18)
    color: rowMouse.containsMouse ? (Theme.isDark ? "#0affffff" : "#06000000") : "transparent"

    RowLayout {
        id: rowContent
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.verticalCenter: parent.verticalCenter
        anchors.leftMargin: 14
        anchors.rightMargin: 14
        spacing: 12

        SvgIcon {
            visible: navRow.iconSource.length > 0
            Layout.preferredWidth: 16
            Layout.preferredHeight: 16
            iconWidth: 16
            iconHeight: 16
            source: navRow.iconSource
            iconColor: navRow.accentIcon ? Theme.accentColor : Theme.systemSecondary
        }

        ColumnLayout {
            Layout.fillWidth: true
            spacing: 2

            Text {
                Layout.fillWidth: true
                text: navRow.title
                elide: Text.ElideRight
                font.family: Typography.fontFamily
                font.pixelSize: 13
                font.weight: Font.Medium
                color: Theme.systemPrimary
            }

            Text {
                visible: navRow.subtitle.length > 0
                Layout.fillWidth: true
                text: navRow.subtitle
                elide: Text.ElideRight
                font.family: Typography.fontFamily
                font.pixelSize: 11
                color: Theme.systemTertiary
            }
        }

        Text {
            visible: navRow.valueText.length > 0
            text: navRow.valueText
            font.family: Typography.fontFamily
            font.pixelSize: 12
            color: Theme.systemTertiary
        }

        SvgIcon {
            Layout.preferredWidth: 10
            Layout.preferredHeight: 10
            iconWidth: 6
            iconHeight: 10
            source: "qrc:/icons/ui/chevron-right.svg"
            iconColor: Theme.systemTertiary
        }
    }

    MouseArea {
        id: rowMouse
        anchors.fill: parent
        hoverEnabled: true
        cursorShape: Qt.PointingHandCursor
        onClicked: navRow.triggered()
    }
}
