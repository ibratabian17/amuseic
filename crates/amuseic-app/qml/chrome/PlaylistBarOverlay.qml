import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"

Item {
    id: root
    implicitHeight: 38
    height: 38

    property var detailPage: null
    property Item backdropSource: null
    property int gutter: 40
    property real scrollY: 0
    property bool darkAmbient: Theme.isDark

    readonly property bool isScrolled: scrollY > 4
    readonly property bool isPlaylist: detailPage ? detailPage.isPlaylist : false
    readonly property bool isAlbum: detailPage ? detailPage.isAlbum : false
    readonly property alias inputActiveFocus: playlistSearchInput.activeFocus
    readonly property bool sortMenuOpen: (isPlaylist && detailPage) ? detailPage.playlistSortMenuOpen : false
    readonly property bool hasActiveSort: (isPlaylist && detailPage) ? (detailPage.playlistSortKey !== "default") : false
    readonly property bool showCollabBtn: (isPlaylist && detailPage) ? (detailPage.canEdit || detailPage.hasCollaboration) : false
    readonly property bool showEditBtn: (isPlaylist && detailPage) ? detailPage.canEdit : false
    readonly property bool showCollabEditPill: showCollabBtn || showEditBtn

    readonly property color pillBg: root.darkAmbient
        ? (root.isScrolled ? "#a6242428" : "#59242428")
        : (root.isScrolled ? "#d0f4f4f7" : "#b8ffffff")
    readonly property color pillBorder: root.darkAmbient
        ? (root.isScrolled ? "#33ffffff" : "#24ffffff")
        : (root.isScrolled ? "#26000000" : "#1c000000")
    readonly property color pillIconFg: root.darkAmbient ? "#ebffffff" : "#e0000000"
    readonly property color pillIconSecondary: root.darkAmbient ? "#a3ffffff" : "#8f000000"
    readonly property color pillBtnHover: root.darkAmbient ? "#26ffffff" : "#14000000"
    readonly property color pillDivider: root.darkAmbient ? "#24ffffff" : "#18000000"

    signal collaborateRequested()
    signal editRequested()
    signal shareRequested()
    signal moreRequested(real gx, real gy)

    function clearFocus() {
        playlistSearchInput.focus = false
    }

    function closeMenu() {
        if (detailPage) detailPage.playlistSortMenuOpen = false
    }

    function containsWindowPoint(px, py) {
        const checks = [collabEditPill, actionsPill, searchPill, sortMenuPanel]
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
            id: collabEditPill
            visible: root.showCollabEditPill
            width: collabEditRow.implicitWidth + 8
            height: 38
            radius: 19
            color: "transparent"

            RectShadow {
                visible: opacity > 0.01
                opacity: root.isScrolled ? 1.0 : 0.35
                radius: collabEditPill.radius
                offsetY: root.isScrolled ? 6 : 3
                blur: root.isScrolled ? 20 : 12
                color: root.darkAmbient ? "#59000000" : "#1e000000"
                hollow: true
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            GlassBackdrop {
                anchors.fill: parent
                visible: opacity > 0.01 && !Theme.increasedContrast && root.backdropSource !== null
                opacity: root.isScrolled ? 1.0 : 0.7
                sourceItem: root.backdropSource
                live: root.visible && visible && !Theme.increasedContrast && root.backdropSource !== null
                blurStrength: Theme.effectiveGlassBlurStrength
                saturation: Theme.effectiveGlassSaturation
                cornerRadius: collabEditPill.radius
                sourceRect: {
                    const _deps = root.x + root.y + root.width + controlsRow.x + controlsRow.y + collabEditPill.x + collabEditPill.y + collabEditPill.width + collabEditPill.height
                    return root._backdropRectFor(collabEditPill, controlsRow.x, controlsRow.y)
                }
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            Rectangle {
                anchors.fill: parent
                radius: collabEditPill.radius
                color: root.pillBg
                border.width: 1
                border.color: root.pillBorder
                Behavior on color {
                    ColorAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
                Behavior on border.color {
                    ColorAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            Row {
                id: collabEditRow
                anchors.centerIn: parent
                spacing: 2

                Rectangle {
                    id: collabBtn
                    visible: root.showCollabBtn
                    width: 34
                    height: 32
                    radius: 16
                    color: collabMouse.containsMouse ? root.pillBtnHover : "transparent"

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 16
                        height: 16
                        iconWidth: 16
                        iconHeight: 16
                        source: "qrc:/icons/actions/collaborate.svg"
                        iconColor: (root.detailPage && root.detailPage.hasCollaboration) ? Theme.systemRed : root.pillIconFg
                    }

                    MouseArea {
                        id: collabMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: root.collaborateRequested()
                    }
                }

                Rectangle {
                    visible: root.showCollabBtn && root.showEditBtn
                    anchors.verticalCenter: parent.verticalCenter
                    width: 1
                    height: 16
                    color: root.pillDivider
                }

                Rectangle {
                    id: editBtn
                    visible: root.showEditBtn
                    width: 34
                    height: 32
                    radius: 16
                    color: editMouse.containsMouse ? root.pillBtnHover : "transparent"

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 15
                        height: 15
                        iconWidth: 15
                        iconHeight: 15
                        source: "qrc:/icons/actions/edit.svg"
                        iconColor: root.pillIconFg
                    }

                    MouseArea {
                        id: editMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: root.editRequested()
                    }
                }
            }
        }

        Rectangle {
            id: actionsPill
            width: actionsRow.implicitWidth + 8
            height: 38
            radius: 19
            color: "transparent"

            RectShadow {
                visible: opacity > 0.01
                opacity: root.isScrolled ? 1.0 : 0.35
                radius: actionsPill.radius
                offsetY: root.isScrolled ? 6 : 3
                blur: root.isScrolled ? 20 : 12
                color: root.darkAmbient ? "#59000000" : "#1e000000"
                hollow: true
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            GlassBackdrop {
                anchors.fill: parent
                visible: opacity > 0.01 && !Theme.increasedContrast && root.backdropSource !== null
                opacity: root.isScrolled ? 1.0 : 0.7
                sourceItem: root.backdropSource
                live: root.visible && visible && !Theme.increasedContrast && root.backdropSource !== null
                blurStrength: Theme.effectiveGlassBlurStrength
                saturation: Theme.effectiveGlassSaturation
                cornerRadius: actionsPill.radius
                sourceRect: {
                    const _deps = root.x + root.y + root.width + controlsRow.x + controlsRow.y + actionsPill.x + actionsPill.y + actionsPill.width + actionsPill.height
                    return root._backdropRectFor(actionsPill, controlsRow.x, controlsRow.y)
                }
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            Rectangle {
                anchors.fill: parent
                radius: actionsPill.radius
                color: root.pillBg
                border.width: 1
                border.color: root.pillBorder
                Behavior on color {
                    ColorAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
                Behavior on border.color {
                    ColorAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            Row {
                id: actionsRow
                anchors.centerIn: parent
                spacing: 2

                Rectangle {
                    id: shareBtn
                    width: 34
                    height: 32
                    radius: 16
                    color: shareMouse.containsMouse ? root.pillBtnHover : "transparent"

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 15
                        height: 15
                        iconWidth: 15
                        iconHeight: 15
                        source: "qrc:/icons/actions/share.svg"
                        iconColor: root.pillIconFg
                    }

                    MouseArea {
                        id: shareMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: root.shareRequested()
                    }
                }

                Rectangle {
                    id: moreBtn
                    width: 34
                    height: 32
                    radius: 16
                    color: moreMouse.containsMouse ? root.pillBtnHover : "transparent"

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 15
                        height: 15
                        iconWidth: 15
                        iconHeight: 15
                        source: "qrc:/icons/actions/more.svg"
                        iconColor: root.pillIconFg
                    }

                    MouseArea {
                        id: moreMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            const pt = moreBtn.mapToGlobal(moreBtn.width / 2, moreBtn.height + 4)
                            root.moreRequested(pt.x, pt.y)
                        }
                    }
                }

                Rectangle {
                    id: sortBtn
                    visible: root.isPlaylist
                    width: 34
                    height: 32
                    radius: 16
                    color: (root.sortMenuOpen || root.hasActiveSort)
                        ? (sortMouse.containsMouse ? "#38fa233b" : "#24fa233b")
                        : (sortMouse.containsMouse ? root.pillBtnHover : "transparent")

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 15
                        height: 15
                        iconWidth: 15
                        iconHeight: 15
                        source: "qrc:/icons/actions/filter.svg"
                        iconColor: (root.sortMenuOpen || root.hasActiveSort) ? Theme.systemRed : root.pillIconFg
                    }

                    MouseArea {
                        id: sortMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            if (root.detailPage) {
                                root.detailPage.playlistSortMenuOpen = !root.detailPage.playlistSortMenuOpen
                            }
                        }
                    }
                }
            }
        }

        // @style "Window Input" skip-transparent
        Rectangle {
            id: searchPill
            width: Math.min(220, Math.max(150, root.width * 0.22))
            height: 38
            radius: 19
            color: "transparent"

            RectShadow {
                visible: opacity > 0.01
                opacity: root.isScrolled ? 1.0 : 0.35
                radius: searchPill.radius
                offsetY: root.isScrolled ? 6 : 3
                blur: root.isScrolled ? 22 : 12
                color: root.darkAmbient ? "#59000000" : "#22000000"
                hollow: true
                Behavior on opacity {
                    NumberAnimation { duration: Theme.reducedMotion ? 0 : 180; easing.type: Easing.OutCubic }
                }
            }

            GlassBackdrop {
                anchors.fill: parent
                visible: opacity > 0.01 && !Theme.increasedContrast && root.backdropSource !== null
                opacity: root.isScrolled ? 1.0 : 0.7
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

            // @style "Window Input" focus=playlistSearchInput.activeFocus keep-radius keep-color
            Rectangle {
                anchors.fill: parent
                radius: searchPill.radius
                color: root.pillBg
                border.width: playlistSearchInput.activeFocus ? 2 : 1
                border.color: playlistSearchInput.activeFocus
                    ? Theme.systemBlue
                    : root.pillBorder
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
                onClicked: playlistSearchInput.forceActiveFocus()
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
                    iconColor: root.pillIconSecondary
                }

                // @style "Window Input" kind=text
                TextInput {
                    id: playlistSearchInput
                    Layout.fillWidth: true
                    verticalAlignment: TextInput.AlignVCenter
                    text: root.detailPage ? root.detailPage.playlistSearchQuery : ""
                    onTextEdited: if (root.detailPage) root.detailPage.playlistSearchQuery = text
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: root.pillIconFg
                    clip: true
                    selectByMouse: true
                    Keys.onEscapePressed: playlistSearchInput.focus = false

                    Text {
                        anchors.fill: parent
                        verticalAlignment: Text.AlignVCenter
                        visible: playlistSearchInput.text.length === 0
                        text: Strings.t("Amuseic.Library.FindIn", { section: root.isAlbum ? "Album" : "Playlist" })
                        font: playlistSearchInput.font
                        color: root.pillIconSecondary
                        elide: Text.ElideRight
                    }
                }

                Rectangle {
                    visible: root.detailPage !== null && root.detailPage.playlistSearchQuery.length > 0
                    Layout.preferredWidth: 18
                    Layout.preferredHeight: 18
                    radius: 9
                    color: plClearMouse.containsMouse ? root.pillBtnHover : "transparent"

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 10
                        height: 10
                        iconWidth: 10
                        iconHeight: 10
                        source: "qrc:/icons/ui/close.svg"
                        iconColor: root.pillIconSecondary
                    }

                    MouseArea {
                        id: plClearMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            if (root.detailPage) root.detailPage.playlistSearchQuery = ""
                            playlistSearchInput.forceActiveFocus()
                        }
                    }
                }
            }
        }
    }

    Rectangle {
        id: sortMenuPanel
        x: Math.max(root.gutter, Math.min(root.width - root.gutter - width, controlsRow.x + actionsPill.x + actionsPill.width - width))
        y: controlsRow.y + actionsPill.height + 8
        width: 204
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
                model: (sortMenuPanel.visible && root.detailPage) ? root.detailPage.playlistSortOptions : []
                delegate: Rectangle {
                    required property var modelData
                    readonly property bool isSel: root.detailPage !== null && root.detailPage.playlistSortKey === modelData.key
                    // @style "ContextMenu > .item" hover=plSortItemMouse.containsMouse
                    Layout.fillWidth: true
                    Layout.preferredHeight: 30
                    radius: 6
                    color: plSortItemMouse.containsMouse ? Theme.systemQuinary : "transparent"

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
                            visible: isSel && modelData.key !== "default"
                            Layout.preferredWidth: 11
                            Layout.preferredHeight: 11
                            iconWidth: 11
                            iconHeight: 11
                            rotation: (root.detailPage && root.detailPage.playlistSortAsc) ? 180 : 0
                            source: "qrc:/icons/ui/arrow-down.svg"
                            iconColor: Theme.systemSecondary
                        }
                    }

                    MouseArea {
                        id: plSortItemMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            if (root.detailPage) {
                                root.detailPage.togglePlaylistSort(modelData.key)
                                root.detailPage.playlistSortMenuOpen = false
                            }
                        }
                    }
                }
            }
        }
    }
}
