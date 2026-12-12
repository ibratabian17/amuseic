import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import "../../singletons"
import "../../components"

// @slot SettingsSortableListRow title=sortRow.title
ColumnLayout {
    id: sortRow
    property string title: ""
    property string subtitle: ""
    property string addButtonText: "Add"
    property string csvOrder: ""
    property var allItems: []
    signal orderUpdated(string csv)
    Layout.fillWidth: true
    Layout.leftMargin: 14
    Layout.rightMargin: 14
    Layout.topMargin: 9
    Layout.bottomMargin: 9
    spacing: 8

    readonly property var activeList: {
        const raw = (csvOrder || "").split(",").map(x => x.trim()).filter(x => x.length > 0)
        const out = []
        for (let i = 0; i < raw.length; i++) {
            const v = raw[i]
            if (out.indexOf(v) === -1) out.push(v)
        }
        return out
    }

    readonly property var availableToAdd: {
        const act = activeList
        const out = []
        for (let i = 0; i < allItems.length; i++) {
            if (act.indexOf(allItems[i].value) === -1) out.push(allItems[i])
        }
        return out
    }

    function labelFor(val) {
        for (let i = 0; i < allItems.length; i++) {
            if (allItems[i].value === val) return allItems[i].label
        }
        return val
    }

    function moveItem(idx, delta) {
        const arr = activeList.slice()
        const target = idx + delta
        if (target < 0 || target >= arr.length) return
        const tmp = arr[idx]
        arr[idx] = arr[target]
        arr[target] = tmp
        orderUpdated(arr.join(","))
    }

    function removeItem(idx) {
        const arr = activeList.slice()
        if (arr.length <= 1) return
        arr.splice(idx, 1)
        orderUpdated(arr.join(","))
    }

    function addItem(val) {
        const arr = activeList.slice()
        if (arr.indexOf(val) === -1) {
            arr.push(val)
            orderUpdated(arr.join(","))
        }
    }

    RowLayout {
        Layout.fillWidth: true
        spacing: 8

        ColumnLayout {
            Layout.fillWidth: true
            spacing: 2
            Text {
                Layout.fillWidth: true
                text: sortRow.title
                font.family: Typography.fontFamily
                font.pixelSize: 13
                color: Theme.systemPrimary
            }
            Text {
                visible: sortRow.subtitle.length > 0
                Layout.fillWidth: true
                text: sortRow.subtitle
                wrapMode: Text.WordWrap
                font.family: Typography.fontFamily
                font.pixelSize: 11
                color: Theme.systemTertiary
            }
        }

        Rectangle {
            id: addBtn
            visible: sortRow.availableToAdd.length > 0
            Layout.preferredWidth: addLbl.implicitWidth + 18
            Layout.preferredHeight: 24
            radius: 6
            color: addM.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary
            border.width: 1
            border.color: Theme.isDark ? "#16ffffff" : "#12000000"

            Text {
                id: addLbl
                anchors.centerIn: parent
                text: "+ " + sortRow.addButtonText
                font.family: Typography.fontFamily
                font.pixelSize: 11
                font.weight: Font.Medium
                color: Theme.systemPrimary
            }

            MouseArea {
                id: addM
                anchors.fill: parent
                hoverEnabled: true
                cursorShape: Qt.PointingHandCursor
                onClicked: addMenu.open()
            }

            Menu {
                id: addMenu
                y: addBtn.height + 4
                width: Math.max(addBtn.width, 180)
                height: Math.min(implicitHeight, 320)
                padding: 6
                topPadding: 6
                bottomPadding: 6
                leftPadding: 6
                rightPadding: 6

                background: Rectangle {
                    id: addMenuBg
                    // @style-prop ContextMenu borderRadius
                    radius: 10
                    // @style-prop ContextMenu background
                    color: Theme.isDark ? "#eb242428" : "#f2ffffff"
                    // @style-prop ContextMenu borderWidth
                    border.width: 1
                    // @style-prop ContextMenu borderColor
                    border.color: Theme.glassMaterialInnerStroke

                    // @style ContextMenu kind=shadow keep-radius
                    RectShadow {
                        anchors.fill: parent
                        radius: addMenuBg.radius
                        offsetY: 6
                        blur: 20
                        spread: 0
                        color: Theme.isDark ? "#66000000" : "#22000000"
                    }
                }

                Repeater {
                    model: sortRow.availableToAdd
                    MenuItem {
                        id: addMenuItem
                        required property var modelData
                        implicitWidth: Math.max(addMenu.availableWidth, 150)
                        implicitHeight: 32
                        padding: 0
                        leftPadding: 0
                        rightPadding: 0
                        topPadding: 0
                        bottomPadding: 0
                        text: modelData.label
                        onTriggered: sortRow.addItem(modelData.value)

                        background: Rectangle {
                            // @style-prop "ContextMenu > .item" borderRadius
                            radius: 6
                            color: addMenuItem.highlighted
                                ? Theme.styleColor("ContextMenu > .item:hover", "background", Theme.systemQuinary)
                                : "transparent"
                        }

                        contentItem: RowLayout {
                            anchors.fill: parent
                            anchors.leftMargin: 10
                            anchors.rightMargin: 10
                            spacing: 8

                            Text {
                                Layout.fillWidth: true
                                text: addMenuItem.text
                                elide: Text.ElideRight
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.bodySize
                                color: Theme.styleColor("ContextMenu > .item", "color", Theme.systemPrimary)
                            }
                        }
                    }
                }
            }
        }
    }

    ColumnLayout {
        Layout.fillWidth: true
        spacing: 4

        Repeater {
            model: sortRow.activeList
            Rectangle {
                required property string modelData
                required property int index
                Layout.fillWidth: true
                height: 30
                radius: 6
                color: Theme.isDark ? "#12ffffff" : "#0a000000"
                border.width: 1
                border.color: Theme.isDark ? "#16ffffff" : "#12000000"

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 6
                    spacing: 6

                    Text {
                        text: (index + 1) + "."
                        font.family: Typography.fontFamily
                        font.pixelSize: 11
                        font.weight: Font.DemiBold
                        color: Theme.systemTertiary
                    }

                    Text {
                        Layout.fillWidth: true
                        text: sortRow.labelFor(modelData)
                        font.family: Typography.fontFamily
                        font.pixelSize: 12
                        color: Theme.systemPrimary
                        elide: Text.ElideRight
                    }

                    Rectangle {
                        width: 22
                        height: 22
                        radius: 4
                        opacity: index > 0 ? 1.0 : 0.3
                        color: upM.containsMouse && index > 0 ? Theme.systemQuaternary : "transparent"
                        Text {
                            anchors.centerIn: parent
                            text: "↑"
                            font.pixelSize: 12
                            color: Theme.systemPrimary
                        }
                        MouseArea {
                            id: upM
                            anchors.fill: parent
                            enabled: index > 0
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: sortRow.moveItem(index, -1)
                        }
                    }

                    Rectangle {
                        width: 22
                        height: 22
                        radius: 4
                        opacity: index < sortRow.activeList.length - 1 ? 1.0 : 0.3
                        color: dnM.containsMouse && index < sortRow.activeList.length - 1 ? Theme.systemQuaternary : "transparent"
                        Text {
                            anchors.centerIn: parent
                            text: "↓"
                            font.pixelSize: 12
                            color: Theme.systemPrimary
                        }
                        MouseArea {
                            id: dnM
                            anchors.fill: parent
                            enabled: index < sortRow.activeList.length - 1
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: sortRow.moveItem(index, 1)
                        }
                    }

                    Rectangle {
                        width: 22
                        height: 22
                        radius: 4
                        opacity: sortRow.activeList.length > 1 ? 1.0 : 0.3
                        color: rmM.containsMouse && sortRow.activeList.length > 1 ? Theme.systemQuaternary : "transparent"
                        Text {
                            anchors.centerIn: parent
                            text: "×"
                            font.pixelSize: 13
                            color: Theme.systemSecondary
                        }
                        MouseArea {
                            id: rmM
                            anchors.fill: parent
                            enabled: sortRow.activeList.length > 1
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: sortRow.removeItem(index)
                        }
                    }
                }
            }
        }
    }
}
