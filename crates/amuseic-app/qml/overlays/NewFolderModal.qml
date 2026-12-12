import QtQuick
import QtQuick.Layouts
import "../singletons"

// @slot NewFolderModal
Item {
    id: modal
    property bool isOpen: false

    signal closed()
    signal createRequested(string name)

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
        width: Math.min(360, parent.width - 48)
        height: newFolderCol.implicitHeight + 40
        radius: 14
        color: Theme.isDark ? "#f2242428" : "#f7ffffff"
        border.width: 1
        border.color: Theme.navigationBorderColor

        MouseArea { anchors.fill: parent }

        ColumnLayout {
            id: newFolderCol
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: parent.top
            anchors.margins: 20
            spacing: 12

            Text {
                Layout.fillWidth: true
                text: Strings.t("Amuseic.Playlist.NewFolder")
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
                border.color: newFolderNameInput.activeFocus ? Theme.systemRed : Theme.navigationBorderColor

                TextInput {
                    id: newFolderNameInput
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 10
                    verticalAlignment: TextInput.AlignVCenter
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemPrimary
                    clip: true
                    onAccepted: {
                        const nm = text.trim()
                        if (nm.length > 0) {
                            modal.createRequested(nm)
                            text = ""
                            modal.closed()
                        }
                    }
                }

                Text {
                    visible: newFolderNameInput.text.length === 0
                    anchors.verticalCenter: parent.verticalCenter
                    anchors.left: parent.left
                    anchors.leftMargin: 10
                    text: Strings.t("Amuseic.Playlist.FolderNamePlaceholder")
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
                    color: newFolderNameInput.text.trim().length > 0 ? Theme.systemRed : Theme.systemQuaternary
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
                        enabled: newFolderNameInput.text.trim().length > 0
                        onClicked: {
                            const nm = newFolderNameInput.text.trim()
                            if (nm.length > 0) {
                                modal.createRequested(nm)
                                newFolderNameInput.text = ""
                                modal.closed()
                            }
                        }
                    }
                }
            }
        }
    }
}
