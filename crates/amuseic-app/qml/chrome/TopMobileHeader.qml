import QtQuick
import QtQuick.Layouts
import QtQuick.Window
import "../singletons"
import "../components"

// @slot TopMobileHeader
Rectangle {
    id: root
    property bool drawerOpen: false
    property bool canGoBack: false
    property bool hasLeftTrafficLights: Qt.platform.os === "osx"
    property int rightWindowInset: 0
    property bool allowDoubleClickMaximize: false
    property Item backdropSource: null
    property bool hasAmbientBg: false
    property bool isDarkAmbient: false
    signal toggleDrawer()
    signal goBackRequested()
    signal accountRequested()

    readonly property bool effDark: hasAmbientBg ? isDarkAmbient : Theme.isDark
    readonly property color btnFill: Theme.increasedContrast
        ? (effDark ? "#e6242428" : "#f2f2f5")
        : (effDark ? "#8c1c1c20" : "#b8ffffff")
    readonly property color btnHoverFill: effDark ? "#b82a2a30" : "#e0ffffff"
    readonly property color btnBorder: effDark ? "#30ffffff" : "#1f000000"
    readonly property color btnIconColor: effDark ? "#f2ffffff" : "#e8141417"

    height: Theme.mobileHeaderHeight
    // @style-prop TopMobileHeader background
    color: "transparent"

    DragHandler {
        target: null
        onActiveChanged: if (active && root.Window.window) root.Window.window.startSystemMove()
    }

    TapHandler {
        enabled: root.allowDoubleClickMaximize
        onDoubleTapped: {
            if (!root.Window.window) return
            if (root.Window.window.visibility === Window.Maximized) root.Window.window.showNormal()
            else root.Window.window.showMaximized()
        }
    }

    Rectangle {
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.bottom: parent.bottom
        height: 1
        visible: false
        // @style-prop TopMobileHeader borderColor
        color: Theme.navigationBorderColor
    }

    RowLayout {
        anchors.fill: parent
        anchors.topMargin: 6
        anchors.leftMargin: root.hasLeftTrafficLights ? 104 : 16
        anchors.rightMargin: 16 + root.rightWindowInset
        spacing: 12

        Item {
            id: backBtnWrap
            visible: root.canGoBack
            Layout.preferredWidth: 34
            Layout.preferredHeight: 34
            Layout.alignment: Qt.AlignVCenter

            // @style "TopMobileHeader Button.icon" kind=shadow
            RectShadow {
                radius: 17
                offsetY: 4
                blur: 14
                color: root.effDark ? "#4d000000" : "#1c000000"
                hollow: true
            }

            // @style "TopMobileHeader Button.icon" kind=backdrop
            GlassBackdrop {
                anchors.fill: parent
                visible: backBtnWrap.visible && root.backdropSource !== null && !Theme.increasedContrast && width > 0 && height > 0
                sourceItem: root.backdropSource
                live: visible
                blurStrength: Theme.effectiveGlassBlurStrength
                saturation: Theme.effectiveGlassSaturation
                cornerRadius: 17
                sourceRect: {
                    const _deps = backBtnWrap.x + backBtnWrap.y + root.width + root.height
                    if (!root.backdropSource || root.backdropSource.width <= 0 || root.backdropSource.height <= 0) {
                        return Qt.rect(0, 0, 1, 1)
                    }
                    const pt = backBtnWrap.mapToItem(root.backdropSource, 0, 0)
                    return Qt.rect(pt.x, pt.y, backBtnWrap.width, backBtnWrap.height)
                }
            }

            // @style "TopMobileHeader Button.icon" hover=backMouse.containsMouse pressed=backMouse.pressed morph
            Rectangle {
                anchors.fill: parent
                radius: 17
                color: backMouse.pressed || backMouse.containsMouse ? root.btnHoverFill : root.btnFill
                border.width: 1
                border.color: root.btnBorder
                Behavior on color { ColorAnimation { duration: 110 } }

                // @style "TopMobileHeader Button.icon" kind=icon hover=backMouse.containsMouse pressed=backMouse.pressed
                SvgIcon {
                    anchors.centerIn: parent
                    width: 17
                    height: 17
                    iconWidth: 17
                    iconHeight: 17
                    source: "qrc:/icons/ui/chevron-left.svg"
                    iconColor: root.btnIconColor
                }

                MouseArea {
                    id: backMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: root.goBackRequested()
                }
            }
        }

        Item { Layout.fillWidth: true }

        Item {
            id: accountBtnWrap
            Layout.preferredWidth: 34
            Layout.preferredHeight: 34
            Layout.alignment: Qt.AlignVCenter

            // @style "TopMobileHeader Button.icon" kind=shadow
            RectShadow {
                radius: 17
                offsetY: 4
                blur: 14
                color: root.effDark ? "#4d000000" : "#1c000000"
                hollow: true
            }

            // @style "TopMobileHeader Button.icon" kind=backdrop
            GlassBackdrop {
                anchors.fill: parent
                visible: accountBtnWrap.visible && root.backdropSource !== null && !Theme.increasedContrast && width > 0 && height > 0
                sourceItem: root.backdropSource
                live: visible
                blurStrength: Theme.effectiveGlassBlurStrength
                saturation: Theme.effectiveGlassSaturation
                cornerRadius: 17
                sourceRect: {
                    const _deps = accountBtnWrap.x + accountBtnWrap.y + root.width + root.height
                    if (!root.backdropSource || root.backdropSource.width <= 0 || root.backdropSource.height <= 0) {
                        return Qt.rect(0, 0, 1, 1)
                    }
                    const pt = accountBtnWrap.mapToItem(root.backdropSource, 0, 0)
                    return Qt.rect(pt.x, pt.y, accountBtnWrap.width, accountBtnWrap.height)
                }
            }

            // @style "TopMobileHeader Button.icon" hover=acctMouse.containsMouse pressed=acctMouse.pressed morph
            Rectangle {
                anchors.fill: parent
                radius: 17
                color: acctMouse.pressed || acctMouse.containsMouse ? root.btnHoverFill : root.btnFill
                border.width: 1
                border.color: root.btnBorder
                Behavior on color { ColorAnimation { duration: 110 } }

                // @style "TopMobileHeader Button.icon" kind=icon hover=acctMouse.containsMouse pressed=acctMouse.pressed
                SvgIcon {
                    anchors.centerIn: parent
                    width: 18
                    height: 18
                    iconWidth: 18
                    iconHeight: 18
                    source: "qrc:/icons/actions/more.svg"
                    iconColor: root.btnIconColor
                }

                MouseArea {
                    id: acctMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: root.accountRequested()
                }
            }
        }
    }
}
