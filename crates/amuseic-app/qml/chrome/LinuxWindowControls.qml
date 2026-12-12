import QtQuick
import QtQuick.Window
import "../singletons"

// @slot LinuxWindowControls
Item {
    id: linuxCsd
    property bool isLinuxCsdChrome: false
    property bool effectiveDarkAmbient: Theme.isDark
    property int windowVisibility: Window.Windowed

    signal minimizeRequested()
    signal toggleMaximizeRequested()
    signal closeRequested()
    signal systemResizeRequested(int edges)

    anchors.fill: parent
    visible: isLinuxCsdChrome
    z: Theme.zWebChrome + 20

    Row {
        id: linuxWindowControls
        visible: linuxCsd.isLinuxCsdChrome && linuxCsd.windowVisibility !== Window.FullScreen
        anchors.top: parent.top
        anchors.right: parent.right
        anchors.topMargin: 8
        anchors.rightMargin: 10
        spacing: 6

        // @style-prop LinuxWindowControls color
        readonly property color iconColor: (linuxCsd.effectiveDarkAmbient || Theme.isDark) ? "#e6ffffff" : "#d9141417"
        // @style-prop "LinuxWindowControls > .item:hover" background
        readonly property color hoverBg: (linuxCsd.effectiveDarkAmbient || Theme.isDark) ? "#26ffffff" : "#1a000000"

        Rectangle {
            width: 28
            height: 28
            radius: 14
            color: minArea.containsMouse ? linuxWindowControls.hoverBg : "transparent"

            Rectangle {
                anchors.centerIn: parent
                width: 10
                height: 1.5
                radius: 1
                color: linuxWindowControls.iconColor
            }

            MouseArea {
                id: minArea
                anchors.fill: parent
                hoverEnabled: true
                cursorShape: Qt.PointingHandCursor
                onClicked: linuxCsd.minimizeRequested()
            }
        }

        Rectangle {
            width: 28
            height: 28
            radius: 14
            color: maxArea.containsMouse ? linuxWindowControls.hoverBg : "transparent"

            Rectangle {
                anchors.centerIn: parent
                width: 9
                height: 9
                radius: 1.5
                color: "transparent"
                border.width: 1.5
                border.color: linuxWindowControls.iconColor
            }

            MouseArea {
                id: maxArea
                anchors.fill: parent
                hoverEnabled: true
                cursorShape: Qt.PointingHandCursor
                onClicked: linuxCsd.toggleMaximizeRequested()
            }
        }

        Rectangle {
            width: 28
            height: 28
            radius: 14
            color: closeArea.containsMouse ? "#e8fa233b" : "transparent"

            Item {
                anchors.centerIn: parent
                width: 10
                height: 10
                Rectangle {
                    anchors.centerIn: parent
                    width: 11
                    height: 1.5
                    radius: 1
                    rotation: 45
                    color: closeArea.containsMouse ? "#ffffff" : linuxWindowControls.iconColor
                }
                Rectangle {
                    anchors.centerIn: parent
                    width: 11
                    height: 1.5
                    radius: 1
                    rotation: -45
                    color: closeArea.containsMouse ? "#ffffff" : linuxWindowControls.iconColor
                }
            }

            MouseArea {
                id: closeArea
                anchors.fill: parent
                hoverEnabled: true
                cursorShape: Qt.PointingHandCursor
                onClicked: linuxCsd.closeRequested()
            }
        }
    }

    Item {
        visible: linuxCsd.isLinuxCsdChrome && linuxCsd.windowVisibility === Window.Windowed
        anchors.fill: parent
        readonly property int edgeSize: 5
        readonly property int cornerSize: 10

        MouseArea { anchors.top: parent.top; anchors.left: parent.left; anchors.right: parent.right; anchors.leftMargin: parent.cornerSize; anchors.rightMargin: parent.cornerSize; height: parent.edgeSize; cursorShape: Qt.SizeVerCursor; onPressed: linuxCsd.systemResizeRequested(Qt.TopEdge) }
        MouseArea { anchors.bottom: parent.bottom; anchors.left: parent.left; anchors.right: parent.right; anchors.leftMargin: parent.cornerSize; anchors.rightMargin: parent.cornerSize; height: parent.edgeSize; cursorShape: Qt.SizeVerCursor; onPressed: linuxCsd.systemResizeRequested(Qt.BottomEdge) }
        MouseArea { anchors.left: parent.left; anchors.top: parent.top; anchors.bottom: parent.bottom; anchors.topMargin: parent.cornerSize; anchors.bottomMargin: parent.cornerSize; width: parent.edgeSize; cursorShape: Qt.SizeHorCursor; onPressed: linuxCsd.systemResizeRequested(Qt.LeftEdge) }
        MouseArea { anchors.right: parent.right; anchors.top: parent.top; anchors.bottom: parent.bottom; anchors.topMargin: parent.cornerSize; anchors.bottomMargin: parent.cornerSize; width: parent.edgeSize; cursorShape: Qt.SizeHorCursor; onPressed: linuxCsd.systemResizeRequested(Qt.RightEdge) }
        MouseArea { anchors.top: parent.top; anchors.left: parent.left; width: parent.cornerSize; height: parent.cornerSize; cursorShape: Qt.SizeFDiagCursor; onPressed: linuxCsd.systemResizeRequested(Qt.TopEdge | Qt.LeftEdge) }
        MouseArea { anchors.top: parent.top; anchors.right: parent.right; width: parent.cornerSize; height: parent.cornerSize; cursorShape: Qt.SizeBDiagCursor; onPressed: linuxCsd.systemResizeRequested(Qt.TopEdge | Qt.RightEdge) }
        MouseArea { anchors.bottom: parent.bottom; anchors.left: parent.left; width: parent.cornerSize; height: parent.cornerSize; cursorShape: Qt.SizeBDiagCursor; onPressed: linuxCsd.systemResizeRequested(Qt.BottomEdge | Qt.LeftEdge) }
        MouseArea { anchors.bottom: parent.bottom; anchors.right: parent.right; width: parent.cornerSize; height: parent.cornerSize; cursorShape: Qt.SizeFDiagCursor; onPressed: linuxCsd.systemResizeRequested(Qt.BottomEdge | Qt.RightEdge) }
    }
}
