import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"

// @slot TopMobileHeader
Rectangle {
    id: root
    property bool drawerOpen: false
    property bool canGoBack: false
    property bool hasLeftTrafficLights: Qt.platform.os === "osx"
    property int rightWindowInset: 0
    signal toggleDrawer()
    signal goBackRequested()
    signal accountRequested()

    height: Theme.mobileHeaderHeight
    // @style-prop TopMobileHeader background
    color: Theme.mobileNavigationBg

    MouseArea {
        anchors.fill: parent
        acceptedButtons: Qt.AllButtons
        hoverEnabled: true
    }

    DragHandler {
        target: null
        onActiveChanged: if (active && root.Window.window) root.Window.window.startSystemMove()
    }

    Rectangle {
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.bottom: parent.bottom
        height: 1
        // @style-prop TopMobileHeader borderColor
        color: Theme.navigationBorderColor
    }

    RowLayout {
        anchors.fill: parent
        anchors.leftMargin: root.hasLeftTrafficLights ? 90 : 12
        anchors.rightMargin: 12 + root.rightWindowInset

        Item {
            width: 40
            height: 40

            Column {
                anchors.centerIn: parent
                spacing: 5
                Rectangle {
                    width: 20
                    height: 1.75
                    radius: 1
                    color: Theme.systemRed
                    rotation: root.drawerOpen ? 45 : 0
                    Behavior on rotation { enabled: !Theme.reducedMotion; SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast } }
                    transformOrigin: Item.Center
                }
                Rectangle {
                    width: 20
                    height: 1.75
                    radius: 1
                    color: Theme.systemRed
                    rotation: root.drawerOpen ? -45 : 0
                    Behavior on rotation { enabled: !Theme.reducedMotion; SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast } }
                    transformOrigin: Item.Center
                }
            }

            MouseArea {
                anchors.fill: parent
                onClicked: root.toggleDrawer()
            }
        }

        Item {
            visible: root.canGoBack && !root.drawerOpen
            Layout.preferredWidth: 36
            Layout.preferredHeight: 36

            SvgIcon {
                anchors.centerIn: parent
                width: 15
                height: 15
                iconWidth: 15
                iconHeight: 9
                rotation: 90
                source: "qrc:/icons/chevron.svg"
                iconColor: Theme.systemRed
            }

            MouseArea {
                anchors.fill: parent
                onClicked: root.goBackRequested()
            }
        }

        Item { Layout.fillWidth: true }

        SvgIcon {
            iconWidth: 104
            iconHeight: 20
            width: 104
            height: 20
            source: "qrc:/icons/apple-music-logo.svg"
            iconColor: Theme.systemPrimary
        }

        Item { Layout.fillWidth: true }

        Item {
            Layout.preferredWidth: 40
            Layout.preferredHeight: 40

            SvgIcon {
                anchors.centerIn: parent
                width: 24
                height: 24
                iconWidth: 24
                iconHeight: 24
                source: "qrc:/icons/account.svg"
                iconColor: Theme.systemRed
            }

            MouseArea {
                anchors.fill: parent
                onClicked: root.accountRequested()
            }
        }
    }
}
