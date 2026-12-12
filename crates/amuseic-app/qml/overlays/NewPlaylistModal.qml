import QtQuick
import QtQuick.Layouts
import "../singletons"

// @slot NewPlaylistModal
Item {
    id: modal
    property bool isOpen: false
    property var itemData: ({})

    signal closed()
    signal createRequested(string name, string description, string itemId, string itemKind)

    visible: isOpen
    anchors.fill: parent
    z: Theme.zModal + 3

    MouseArea {
        anchors.fill: parent
        acceptedButtons: Qt.AllButtons
        onClicked: modal.closed()
    }

    Rectangle {
        anchors.fill: parent
        color: "#66000000"
    }

    Rectangle {
        anchors.centerIn: parent
        width: Math.min(380, parent.width - 48)
        height: newPlCol.implicitHeight + 40
        radius: 14
        color: Theme.isDark ? "#f2242428" : "#f7ffffff"
        border.width: 1
        border.color: Theme.navigationBorderColor

        MouseArea { anchors.fill: parent }

        ColumnLayout {
            id: newPlCol
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: parent.top
            anchors.margins: 20
            spacing: 12

            Text {
                Layout.fillWidth: true
                text: Strings.t("ASE.Web.Music.ContextualMenu.NewPlaylist")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.title2Size
                font.weight: Font.Bold
                color: Theme.systemPrimary
            }

            Rectangle {
                Layout.fillWidth: true
                height: 36
                radius: 8
                color: Theme.systemQuinary
                border.width: 1
                border.color: newPlNameInput.activeFocus ? Theme.systemRed : Theme.navigationBorderColor

                TextInput {
                    id: newPlNameInput
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 10
                    verticalAlignment: TextInput.AlignVCenter
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemPrimary
                    clip: true
                    onAccepted: {
                        if (text.trim().length > 0) {
                            const it = modal.itemData || ({})
                            modal.createRequested(text.trim(), newPlDescInput.text.trim(), it.id || "", it.kind || "songs")
                            text = ""
                            newPlDescInput.text = ""
                            modal.closed()
                        }
                    }
                }

                Text {
                    visible: newPlNameInput.text.length === 0
                    anchors.verticalCenter: parent.verticalCenter
                    anchors.left: parent.left
                    anchors.leftMargin: 10
                    text: Strings.t("ASE.Web.Music.Library.PlaylistCreation.TitlePlaceholder")
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemTertiary
                }
            }

            Rectangle {
                Layout.fillWidth: true
                height: 36
                radius: 8
                color: Theme.systemQuinary
                border.width: 1
                border.color: newPlDescInput.activeFocus ? Theme.systemRed : Theme.navigationBorderColor

                TextInput {
                    id: newPlDescInput
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 10
                    verticalAlignment: TextInput.AlignVCenter
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemPrimary
                    clip: true
                }

                Text {
                    visible: newPlDescInput.text.length === 0
                    anchors.verticalCenter: parent.verticalCenter
                    anchors.left: parent.left
                    anchors.leftMargin: 10
                    text: Strings.t("ASE.Web.Music.Library.PlaylistCreation.DescriptionPlaceholder")
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemTertiary
                }
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 10
                Item { Layout.fillWidth: true }

                Rectangle {
                    width: 84
                    height: 32
                    radius: 8
                    color: Theme.systemQuinary
                    Text {
                        anchors.centerIn: parent
                        text: Strings.t("ASE.Web.Music.Cancel")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        color: Theme.systemPrimary
                    }
                    MouseArea {
                        anchors.fill: parent
                        cursorShape: Qt.PointingHandCursor
                        onClicked: modal.closed()
                    }
                }

                Rectangle {
                    width: 84
                    height: 32
                    radius: 8
                    color: newPlNameInput.text.trim().length > 0 ? Theme.systemRed : Theme.systemQuaternary
                    Text {
                        anchors.centerIn: parent
                        text: Strings.t("ASE.Web.Music.Library.PlaylistCreation.Create")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        font.weight: Font.DemiBold
                        color: "#ffffff"
                    }
                    MouseArea {
                        anchors.fill: parent
                        cursorShape: Qt.PointingHandCursor
                        enabled: newPlNameInput.text.trim().length > 0
                        onClicked: {
                            const it = modal.itemData || ({})
                            modal.createRequested(newPlNameInput.text.trim(), newPlDescInput.text.trim(), it.id || "", it.kind || "songs")
                            newPlNameInput.text = ""
                            newPlDescInput.text = ""
                            modal.closed()
                        }
                    }
                }
            }
        }
    }
}
