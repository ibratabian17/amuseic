import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"

// @slot MobileTabBar currentPath=root.currentPath
Item {
    id: root
    property string currentPath: "/home"
    property Item backdropSource: null
    property bool hasAmbientBg: false
    property bool isDarkAmbient: false
    signal navigateRequested(string path)

    readonly property bool effDark: hasAmbientBg ? isDarkAmbient : Theme.isDark
    readonly property color pillFill: Theme.increasedContrast
        ? (effDark ? "#f01c1c1e" : "#f5f5f7")
        : (effDark ? "#b81c1c20" : "#ccffffff")
    readonly property color pillBorder: effDark ? "#2effffff" : "#22000000"
    readonly property color fgInactive: effDark ? "#e6ffffff" : "#d9141417"

    implicitHeight: Theme.mobileTabBarHeight
    height: Theme.mobileTabBarHeight

    readonly property var tabs: [
        {
            id: "home",
            path: "/home",
            icon: "qrc:/icons/nav/home.svg",
            label: Strings.t("ASE.Web.Music.Home.Pageheader")
        },
        {
            id: "new",
            path: "/new",
            icon: "qrc:/icons/nav/new.svg",
            label: Strings.t("ASE.Web.Music.New.Pageheader")
        },
        {
            id: "radio",
            path: "/radio",
            icon: "qrc:/icons/nav/radio.svg",
            label: Strings.t("ASE.Web.Music.Radio.Pageheader")
        },
        {
            id: "library",
            path: "/library",
            icon: "qrc:/icons/nav/library.svg",
            label: Strings.t("ASE.Web.Music.Your.Library")
        },
        {
            id: "search",
            path: "/search",
            icon: "qrc:/icons/nav/search.svg",
            label: Strings.t("ASE.Web.Music.Search.Pageheader")
        }
    ]

    function isTabActive(tabId) {
        const p = root.currentPath || ""
        if (tabId === "home") return p === "/home" || p === "/" || p.length === 0
        if (tabId === "new") return p === "/new" || p.indexOf("/new/") === 0
        if (tabId === "radio") return p === "/radio" || p.indexOf("/radio/") === 0
        if (tabId === "library") return p === "/library" || p.indexOf("/library/") === 0
        if (tabId === "search") return p === "/search" || p.indexOf("/search?") === 0
        return false
    }

    // @style MobileTabBar kind=shadow
    RectShadow {
        radius: root.height / 2
        offsetY: 8
        blur: 24
        color: root.effDark ? "#66000000" : "#24000000"
        hollow: true
    }

    // @style MobileTabBar kind=backdrop
    GlassBackdrop {
        anchors.fill: parent
        visible: root.visible && root.backdropSource !== null && !Theme.increasedContrast && root.width > 0 && root.height > 0
        sourceItem: root.backdropSource
        live: visible
        blurStrength: Theme.effectiveGlassBlurStrength
        saturation: Theme.effectiveGlassSaturation
        cornerRadius: root.height / 2
        sourceRect: {
            const _deps = root.x + root.y + root.width + root.height
            if (!root.backdropSource || root.backdropSource.width <= 0 || root.backdropSource.height <= 0) {
                return Qt.rect(0, 0, 1, 1)
            }
            const pt = root.mapToItem(root.backdropSource, 0, 0)
            return Qt.rect(pt.x, pt.y, root.width, root.height)
        }
    }

    // @style MobileTabBar gradient
    Rectangle {
        anchors.fill: parent
        radius: root.height / 2
        color: root.pillFill
        border.width: 1
        border.color: root.pillBorder

        MouseArea {
            anchors.fill: parent
            acceptedButtons: Qt.AllButtons
            hoverEnabled: true
            onWheel: (wheel) => { wheel.accepted = false }
        }

        RowLayout {
            anchors.fill: parent
            anchors.leftMargin: 10
            anchors.rightMargin: 10
            spacing: 4

            Repeater {
                model: root.tabs
                delegate: Item {
                    id: tabItem
                    required property var modelData
                    readonly property bool active: root.isTabActive(modelData.id)

                    Layout.fillWidth: true
                    Layout.fillHeight: true

                    // @style "MobileTabBar > .item" hover=tabMouse.containsMouse pressed=tabMouse.pressed selected=tabItem.active morph
                    Rectangle {
                        anchors.fill: parent
                        anchors.topMargin: 6
                        anchors.bottomMargin: 6
                        anchors.leftMargin: 2
                        anchors.rightMargin: 2
                        radius: height / 2
                        color: tabMouse.pressed
                            ? (root.effDark ? "#28ffffff" : "#18000000")
                            : (tabItem.active ? (root.effDark ? "#18ffffff" : "#0e000000") : "transparent")
                        Behavior on color { ColorAnimation { duration: 110 } }
                    }

                    ColumnLayout {
                        anchors.centerIn: parent
                        width: parent.width - 6
                        spacing: 3

                        // @style "MobileTabBar > .item > .icon" kind=icon hover=tabMouse.containsMouse pressed=tabMouse.pressed selected=tabItem.active
                        SvgIcon {
                            Layout.alignment: Qt.AlignHCenter
                            width: 20
                            height: 20
                            iconWidth: 20
                            iconHeight: 20
                            source: tabItem.modelData.icon
                            iconColor: tabItem.active ? Theme.accentColor : root.fgInactive
                        }

                        // @style "MobileTabBar > .item" kind=text hover=tabMouse.containsMouse pressed=tabMouse.pressed selected=tabItem.active
                        Text {
                            Layout.fillWidth: true
                            horizontalAlignment: Text.AlignHCenter
                            text: tabItem.modelData.label
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: tabItem.modelData.label.length > 10 ? 9 : 10
                            font.weight: tabItem.active ? Font.DemiBold : Font.Medium
                            color: tabItem.active ? Theme.accentColor : root.fgInactive
                        }
                    }

                    MouseArea {
                        id: tabMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onWheel: (wheel) => { wheel.accepted = false }
                        onClicked: root.navigateRequested(tabItem.modelData.path)
                    }
                }
            }
        }
    }
}
