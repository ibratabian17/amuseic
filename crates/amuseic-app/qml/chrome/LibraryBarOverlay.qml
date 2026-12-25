import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"

Item {
    id: root
    implicitHeight: 38
    height: 38

    property var libraryPage: null
    property Item backdropSource: null
    property int gutter: 40
    property real scrollY: 0
    readonly property bool isScrolled: scrollY > 4
    readonly property alias inputActiveFocus: librarySearchInput.activeFocus
    readonly property bool sortMenuOpen: libraryPage ? libraryPage.sortMenuOpen : false
    readonly property bool hasActiveFilter: libraryPage ? libraryPage.hasActiveFilter : false
    readonly property bool hasSearchControl: libraryPage ? libraryPage.hasSearchControl : false

    function clearFocus() {
        librarySearchInput.focus = false
    }

    function closeMenu() {
        if (libraryPage) libraryPage.sortMenuOpen = false
    }

    function containsWindowPoint(px, py) {
        const checks = [sortFilterBtn, searchPill, sortMenuPanel]
        for (let i = 0; i < checks.length; i++) {
            const el = checks[i]
            if (!el || !el.visible || el.opacity <= 0.01) continue
            const pt = el.mapToItem(null, 0, 0)
            if (px >= pt.x && px <= pt.x + el.width && py >= pt.y && py <= pt.y + el.height) {
                return true
            }
        }
        return false
    }

    function _backdropRectFor(el, parentOffsetX, parentOffsetY) {
        if (!root.backdropSource || !el) return Qt.rect(0, 0, 1, 1)
        const bw = root.backdropSource.width
        const bh = root.backdropSource.height
        if (bw <= 0 || bh <= 0 || el.width <= 0 || el.height <= 0) return Qt.rect(0, 0, 1, 1)
        const rx = Math.max(0, Math.min(bw - 1, root.x + parentOffsetX + el.x - root.backdropSource.x))
        const ry = Math.max(0, Math.min(bh - 1, root.y + parentOffsetY + el.y - root.backdropSource.y))
        const rw = Math.max(1, Math.min(bw - rx, el.width))
        const rh = Math.max(1, Math.min(bh - ry, el.height))
        return Qt.rect(rx, ry, rw, rh)
    }

    Row {
        id: controlsRow
        anchors.right: parent.right
        anchors.rightMargin: root.gutter
        anchors.verticalCenter: parent.verticalCenter
        spacing: 10

        Rectangle {
            id: sortFilterBtn
            width: 38
            height: 38
            radius: 19
            color: "transparent"

            RectShadow {
                visible: opacity > 0.01
                opacity: root.isScrolled ? 1.0 : 0.0
                radius: sortFilterBtn.radius
                offsetY: 6
                blur: 20
                color: Theme.isDark ? "#59000000" : "#1e000000"
                hollow: true
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            GlassBackdrop {
                anchors.fill: parent
                visible: opacity > 0.01 && !Theme.increasedContrast && root.backdropSource !== null
                opacity: root.isScrolled ? 1.0 : 0.0
                sourceItem: root.backdropSource
                live: root.visible && visible && !Theme.increasedContrast && root.backdropSource !== null
                blurStrength: Theme.effectiveGlassBlurStrength
                saturation: Theme.effectiveGlassSaturation
                cornerRadius: sortFilterBtn.radius
                sourceRect: {
                    const _deps = root.x + root.y + root.width + controlsRow.x + controlsRow.y + sortFilterBtn.x + sortFilterBtn.y + sortFilterBtn.width + sortFilterBtn.height
                    return root._backdropRectFor(sortFilterBtn, controlsRow.x, controlsRow.y)
                }
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            // @style Button.icon hover=sortFilterMouse.containsMouse pressed=sortFilterMouse.pressed selected="root.sortMenuOpen || root.hasActiveFilter" morph keep-radius keep-color
            Rectangle {
                anchors.fill: parent
                radius: sortFilterBtn.radius
                color: (root.sortMenuOpen || root.hasActiveFilter)
                    ? (sortFilterMouse.containsMouse ? "#38fa233b" : "#24fa233b")
                    : (root.isScrolled
                        ? (Theme.isDark ? "#99242428" : "#b8f2f2f5")
                        : (sortFilterMouse.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary))
                border.width: root.isScrolled ? 1 : 0
                border.color: Theme.isDark ? "#28ffffff" : "#22000000"
                Behavior on color {
                    ColorAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
                Behavior on border.color {
                    ColorAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            // @style Button.icon kind=icon selected="root.sortMenuOpen || root.hasActiveFilter"
            SvgIcon {
                anchors.centerIn: parent
                width: 15
                height: 15
                iconWidth: 15
                iconHeight: 15
                source: "qrc:/icons/actions/filter.svg"
                iconColor: (root.sortMenuOpen || root.hasActiveFilter) ? Theme.systemRed : Theme.systemPrimary
            }

            MouseArea {
                id: sortFilterMouse
                anchors.fill: parent
                hoverEnabled: true
                cursorShape: Qt.PointingHandCursor
                onClicked: {
                    if (root.libraryPage) {
                        root.libraryPage.sortMenuOpen = !root.libraryPage.sortMenuOpen
                    }
                }
            }
        }

        // @style "Window Input" skip-transparent
        Rectangle {
            id: searchPill
            visible: root.hasSearchControl
            width: Math.min(240, Math.max(150, root.width * 0.24))
            height: 38
            radius: 19
            color: "transparent"

            RectShadow {
                visible: opacity > 0.01
                opacity: root.isScrolled ? 1.0 : 0.0
                radius: searchPill.radius
                offsetY: 6
                blur: 22
                color: Theme.isDark ? "#59000000" : "#22000000"
                hollow: true
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            GlassBackdrop {
                anchors.fill: parent
                visible: opacity > 0.01 && !Theme.increasedContrast && root.backdropSource !== null
                opacity: root.isScrolled ? 1.0 : 0.0
                sourceItem: root.backdropSource
                live: root.visible && visible && !Theme.increasedContrast && root.backdropSource !== null
                blurStrength: Theme.effectiveGlassBlurStrength
                saturation: Theme.effectiveGlassSaturation
                cornerRadius: searchPill.radius
                sourceRect: {
                    const _deps = root.x + root.y + root.width + controlsRow.x + controlsRow.y + searchPill.x + searchPill.y + searchPill.width + searchPill.height
                    return root._backdropRectFor(searchPill, controlsRow.x, controlsRow.y)
                }
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            // @style "Window Input" focus=librarySearchInput.activeFocus keep-radius keep-color
            Rectangle {
                anchors.fill: parent
                radius: searchPill.radius
                color: root.isScrolled
                    ? (Theme.isDark ? "#99242428" : "#b8ffffff")
                    : (Theme.isDark ? "#1c1c1e" : "#ffffff")
                border.width: librarySearchInput.activeFocus ? 2 : 1
                border.color: librarySearchInput.activeFocus
                    ? Theme.systemBlue
                    : (root.isScrolled ? (Theme.isDark ? "#33ffffff" : "#24000000") : Theme.navigationBorderColor)
                Behavior on color {
                    ColorAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
                Behavior on border.color {
                    ColorAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            MouseArea {
                anchors.fill: parent
                cursorShape: Qt.IBeamCursor
                onClicked: librarySearchInput.forceActiveFocus()
            }

            RowLayout {
                anchors.fill: parent
                anchors.leftMargin: 12
                anchors.rightMargin: 10
                spacing: 8

                SvgIcon {
                    Layout.preferredWidth: 14
                    Layout.preferredHeight: 14
                    iconWidth: 14
                    iconHeight: 14
                    source: "qrc:/icons/nav/search.svg"
                    iconColor: Theme.systemSecondary
                }

                // @style "Window Input" kind=text
                TextInput {
                    id: librarySearchInput
                    Layout.fillWidth: true
                    verticalAlignment: TextInput.AlignVCenter
                    text: root.libraryPage ? root.libraryPage.searchQuery : ""
                    onTextEdited: if (root.libraryPage) root.libraryPage.searchQuery = text
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemPrimary
                    clip: true
                    selectByMouse: true
                    Keys.onEscapePressed: librarySearchInput.focus = false

                    Text {
                        anchors.fill: parent
                        verticalAlignment: Text.AlignVCenter
                        visible: librarySearchInput.text.length === 0
                        text: (root.libraryPage && root.libraryPage.displayTitle.length > 0)
                            ? Strings.t("Amuseic.Library.FindIn", { section: root.libraryPage.displayTitle })
                            : Strings.t("ASE.Web.Music.Search.Placeholder")
                        font: librarySearchInput.font
                        color: Theme.systemTertiary
                        elide: Text.ElideRight
                    }
                }

                Rectangle {
                    visible: root.libraryPage !== null && root.libraryPage.searchQuery.length > 0
                    Layout.preferredWidth: 18
                    Layout.preferredHeight: 18
                    radius: 9
                    color: libClearMouse.containsMouse ? Theme.systemQuinary : "transparent"

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 10
                        height: 10
                        iconWidth: 10
                        iconHeight: 10
                        source: "qrc:/icons/ui/close.svg"
                        iconColor: Theme.systemSecondary
                    }

                    MouseArea {
                        id: libClearMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            if (root.libraryPage) root.libraryPage.searchQuery = ""
                            librarySearchInput.forceActiveFocus()
                        }
                    }
                }
            }
        }
    }

    Rectangle {
        id: sortMenuPanel
        x: Math.max(root.gutter, Math.min(root.width - root.gutter - width, controlsRow.x + sortFilterBtn.x + sortFilterBtn.width - width))
        y: controlsRow.y + sortFilterBtn.height + 8
        width: 212
        height: sortMenuCol.implicitHeight + 12
        // @style-prop ContextMenu borderRadius
        radius: 10
        color: "transparent"
        visible: opacity > 0.01
        opacity: root.sortMenuOpen ? 1.0 : 0.0
        scale: root.sortMenuOpen ? 1.0 : 0.96
        enabled: root.sortMenuOpen
        transformOrigin: Item.TopRight

        Behavior on opacity {
            NumberAnimation {
                duration: Theme.reducedMotion ? 0 : Theme.animBottomSheetMs
                easing.type: Easing.BezierSpline
                easing.bezierCurve: Theme.bezierStandardDecelerate
            }
        }
        Behavior on scale {
            enabled: !Theme.reducedMotion
            NumberAnimation {
                duration: Theme.animBottomSheetMs
                easing.type: Easing.BezierSpline
                easing.bezierCurve: Theme.bezierEmphasizedDecelerate
            }
        }

        // @style ContextMenu kind=shadow keep-radius
        RectShadow {
            visible: sortMenuPanel.visible
            radius: sortMenuPanel.radius
            offsetY: 8
            blur: 24
            color: "#44000000"
            hollow: true
        }

        // @style ContextMenu kind=backdrop keep-radius
        GlassBackdrop {
            anchors.fill: parent
            visible: sortMenuPanel.visible && !Theme.increasedContrast && root.backdropSource !== null
            sourceItem: root.backdropSource
            live: root.visible && sortMenuPanel.visible && !Theme.increasedContrast && root.backdropSource !== null
            blurStrength: Theme.effectiveGlassBlurStrength
            saturation: Theme.effectiveGlassSaturation
            cornerRadius: sortMenuPanel.radius
            sourceRect: {
                if (!visible) return Qt.rect(0, 0, 1, 1)
                const _deps = root.x + root.y + root.width + sortMenuPanel.x + sortMenuPanel.y + sortMenuPanel.width + sortMenuPanel.height
                return root._backdropRectFor(sortMenuPanel, 0, 0)
            }
        }

        // @style ContextMenu keep-radius
        Rectangle {
            anchors.fill: parent
            radius: sortMenuPanel.radius
            color: Theme.increasedContrast
                ? Theme.glassMaterialBackground
                : (Theme.isDark ? "#c428282a" : "#d8f8f8fa")
            border.width: 1
            border.color: Theme.glassMaterialInnerStroke
        }

        ColumnLayout {
            id: sortMenuCol
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: parent.top
            anchors.margins: 6
            spacing: 2

            Text {
                Layout.fillWidth: true
                Layout.leftMargin: 10
                Layout.rightMargin: 10
                Layout.topMargin: 4
                Layout.bottomMargin: 2
                text: Strings.t("Amuseic.Library.SortBy")
                font.family: Typography.fontFamily
                font.pixelSize: 11
                font.weight: Font.DemiBold
                color: Theme.systemSecondary
            }

            Repeater {
                model: (sortMenuPanel.visible && root.libraryPage) ? root.libraryPage.sortOptions : []
                delegate: Rectangle {
                    required property var modelData
                    readonly property bool isSel: root.libraryPage !== null && root.libraryPage.sortKey === modelData.key
                    // @style "ContextMenu > .item" hover=sortItemMouse.containsMouse
                    Layout.fillWidth: true
                    Layout.preferredHeight: 30
                    radius: 6
                    color: sortItemMouse.containsMouse ? Theme.systemQuinary : "transparent"

                    RowLayout {
                        anchors.fill: parent
                        anchors.leftMargin: 10
                        anchors.rightMargin: 10
                        spacing: 8

                        SvgIcon {
                            width: 12
                            height: 12
                            iconWidth: 12
                            iconHeight: 12
                            opacity: isSel ? 1.0 : 0.0
                            source: "qrc:/icons/status/checkmark.svg"
                            iconColor: Theme.systemRed
                        }

                        Text {
                            Layout.fillWidth: true
                            text: modelData.label
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.bodySize
                            font.weight: isSel ? Font.DemiBold : Font.Normal
                            color: Theme.systemPrimary
                            elide: Text.ElideRight
                        }

                        SvgIcon {
                            visible: isSel
                            Layout.preferredWidth: 11
                            Layout.preferredHeight: 11
                            iconWidth: 11
                            iconHeight: 11
                            rotation: (root.libraryPage && root.libraryPage.sortAsc) ? 180 : 0
                            source: "qrc:/icons/ui/arrow-down.svg"
                            iconColor: Theme.systemSecondary
                        }
                    }

                    MouseArea {
                        id: sortItemMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            if (root.libraryPage) {
                                root.libraryPage.toggleSort(modelData.key)
                                root.libraryPage.sortMenuOpen = false
                            }
                        }
                    }
                }
            }

            Rectangle {
                visible: root.libraryPage !== null && (root.libraryPage.isAllPlaylistsPage || root.libraryPage.canFilterFavorites)
                Layout.fillWidth: true
                Layout.preferredHeight: 1
                Layout.leftMargin: 8
                Layout.rightMargin: 8
                Layout.topMargin: 4
                Layout.bottomMargin: 4
                color: Theme.navigationBorderColor
            }

            Repeater {
                model: (sortMenuPanel.visible && root.libraryPage && root.libraryPage.isAllPlaylistsPage) ? [
                    { key: "all", label: Strings.t("Amuseic.Library.FilterAll") },
                    { key: "yours", label: Strings.t("Amuseic.Library.FilterYourPlaylists") },
                    { key: "apple", label: Strings.t("ASE.Web.Music.AppleMusic") }
                ] : []
                delegate: Rectangle {
                    required property var modelData
                    readonly property bool isSel: root.libraryPage !== null && root.libraryPage.playlistTypeFilter === modelData.key
                    // @style "ContextMenu > .item" hover=plOptMouse.containsMouse
                    Layout.fillWidth: true
                    Layout.preferredHeight: 30
                    radius: 6
                    color: plOptMouse.containsMouse ? Theme.systemQuinary : "transparent"

                    RowLayout {
                        anchors.fill: parent
                        anchors.leftMargin: 10
                        anchors.rightMargin: 10
                        spacing: 8

                        SvgIcon {
                            width: 12
                            height: 12
                            iconWidth: 12
                            iconHeight: 12
                            opacity: isSel ? 1.0 : 0.0
                            source: "qrc:/icons/status/checkmark.svg"
                            iconColor: Theme.systemRed
                        }

                        Text {
                            Layout.fillWidth: true
                            text: modelData.label
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.bodySize
                            font.weight: isSel ? Font.DemiBold : Font.Normal
                            color: Theme.systemPrimary
                            elide: Text.ElideRight
                        }
                    }

                    MouseArea {
                        id: plOptMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            if (root.libraryPage) {
                                root.libraryPage.playlistTypeFilter = modelData.key
                                root.libraryPage.sortMenuOpen = false
                            }
                        }
                    }
                }
            }

            Rectangle {
                visible: root.libraryPage !== null && root.libraryPage.canFilterFavorites && root.hasSearchControl
                // @style "ContextMenu > .item" hover=favOptMouse.containsMouse
                Layout.fillWidth: true
                Layout.preferredHeight: 30
                radius: 6
                color: favOptMouse.containsMouse ? Theme.systemQuinary : "transparent"

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 10
                    spacing: 8

                    SvgIcon {
                        width: 12
                        height: 12
                        iconWidth: 12
                        iconHeight: 12
                        opacity: (root.libraryPage && root.libraryPage.favoritesOnly) ? 1.0 : 0.0
                        source: "qrc:/icons/status/checkmark.svg"
                        iconColor: Theme.systemRed
                    }

                    Text {
                        Layout.fillWidth: true
                        text: Strings.t("Amuseic.Library.FilterFavorites")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        font.weight: (root.libraryPage && root.libraryPage.favoritesOnly) ? Font.DemiBold : Font.Normal
                        color: Theme.systemPrimary
                    }
                }

                MouseArea {
                    id: favOptMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (root.libraryPage) {
                            root.libraryPage.favoritesOnly = !root.libraryPage.favoritesOnly
                            root.libraryPage.sortMenuOpen = false
                        }
                    }
                }
            }

            Rectangle {
                visible: root.libraryPage !== null && root.libraryPage.canShuffleLibrary
                Layout.fillWidth: true
                Layout.preferredHeight: 1
                Layout.leftMargin: 8
                Layout.rightMargin: 8
                Layout.topMargin: 4
                Layout.bottomMargin: 4
                color: Theme.navigationBorderColor
            }

            Rectangle {
                visible: root.libraryPage !== null && root.libraryPage.canShuffleLibrary
                // @style "ContextMenu > .item" hover=shuffleOptMouse.containsMouse
                Layout.fillWidth: true
                Layout.preferredHeight: 30
                radius: 6
                color: shuffleOptMouse.containsMouse ? Theme.systemQuinary : "transparent"

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 10
                    spacing: 8

                    SvgIcon {
                        width: 12
                        height: 12
                        iconWidth: 12
                        iconHeight: 12
                        source: "qrc:/icons/player/shuffle.svg"
                        iconColor: Theme.systemPrimary
                    }

                    Text {
                        Layout.fillWidth: true
                        text: Strings.t("ASE.Web.Music.Shuffle")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        color: Theme.systemPrimary
                    }
                }

                MouseArea {
                    id: shuffleOptMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (!root.libraryPage) return
                        root.libraryPage.sortMenuOpen = false
                        if (root.libraryPage.isAlbumsView) root.libraryPage.shuffleRandomAlbum()
                        else root.libraryPage.shuffleSongsRequested()
                    }
                }
            }
        }
    }
}
