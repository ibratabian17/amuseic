import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"

// @slot EditPlaylistModal
Item {
    id: modal
    property bool isOpen: false
    property string playlistId: ""
    property string playlistTitle: ""
    property string playlistDescription: ""
    property bool playlistIsPublic: false

    signal closed()
    signal saveRequested(string playlistId, string title, string description, bool isPublic)

    function openItem(it) {
        if (!it || !it.id) return
        playlistId = String(it.id || "")
        playlistTitle = String(it.title || "")
        playlistDescription = String(it.description || "")
        playlistIsPublic = !!it.is_public
        editPlNameInput.text = playlistTitle
        editPlDescInput.text = playlistDescription
        isOpen = true
    }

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
        width: Math.min(400, parent.width - 48)
        height: editPlCol.implicitHeight + 40
        radius: 14
        color: Theme.isDark ? "#f2242428" : "#f7ffffff"
        border.width: 1
        border.color: Theme.navigationBorderColor

        MouseArea { anchors.fill: parent }

        ColumnLayout {
            id: editPlCol
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: parent.top
            anchors.margins: 20
            spacing: 12

            Text {
                Layout.fillWidth: true
                text: Strings.t("ASE.Web.Music.Library.PlaylistEdition.Header")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.title2Size
                font.weight: Font.Bold
                color: Theme.systemPrimary
            }

            Text {
                Layout.fillWidth: true
                text: Strings.t("ASE.Web.Music.Library.PlaylistCreation.TitleLabel")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.caption1Size
                font.weight: Font.DemiBold
                color: Theme.systemSecondary
            }

            Rectangle {
                Layout.fillWidth: true
                height: 36
                radius: 8
                color: Theme.systemQuinary
                border.width: 1
                border.color: editPlNameInput.activeFocus ? Theme.systemRed : Theme.navigationBorderColor

                TextInput {
                    id: editPlNameInput
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 10
                    verticalAlignment: TextInput.AlignVCenter
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemPrimary
                    clip: true
                    onAccepted: {
                        const newTitle = text.trim()
                        if (newTitle.length > 0 && modal.playlistId.length > 0) {
                            modal.saveRequested(modal.playlistId, newTitle, editPlDescInput.text.trim(), modal.playlistIsPublic)
                            modal.closed()
                        }
                    }
                }

                Text {
                    visible: editPlNameInput.text.length === 0
                    anchors.verticalCenter: parent.verticalCenter
                    anchors.left: parent.left
                    anchors.leftMargin: 10
                    text: Strings.t("ASE.Web.Music.Library.PlaylistCreation.TitlePlaceholder")
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemTertiary
                }
            }

            Text {
                Layout.fillWidth: true
                text: Strings.t("ASE.Web.Music.Library.PlaylistCreation.DescriptionLabel")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.caption1Size
                font.weight: Font.DemiBold
                color: Theme.systemSecondary
            }

            Rectangle {
                Layout.fillWidth: true
                height: 68
                radius: 8
                color: Theme.systemQuinary
                border.width: 1
                border.color: editPlDescInput.activeFocus ? Theme.systemRed : Theme.navigationBorderColor

                TextEdit {
                    id: editPlDescInput
                    anchors.fill: parent
                    anchors.margins: 10
                    wrapMode: TextEdit.Wrap
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemPrimary
                    clip: true
                }

                Text {
                    visible: editPlDescInput.text.length === 0
                    anchors.top: parent.top
                    anchors.left: parent.left
                    anchors.margins: 10
                    text: Strings.t("ASE.Web.Music.Library.PlaylistCreation.DescriptionPlaceholder")
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemTertiary
                }
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 10

                Rectangle {
                    width: 18
                    height: 18
                    radius: 5
                    color: modal.playlistIsPublic ? Theme.systemRed : Theme.systemQuinary
                    border.width: 1
                    border.color: modal.playlistIsPublic ? Theme.systemRed : Theme.navigationBorderColor

                    SvgIcon {
                        visible: modal.playlistIsPublic
                        anchors.centerIn: parent
                        width: 11
                        height: 11
                        iconWidth: 11
                        iconHeight: 11
                        source: "qrc:/icons/checkmark.svg"
                        iconColor: "#ffffff"
                    }

                    MouseArea {
                        anchors.fill: parent
                        cursorShape: Qt.PointingHandCursor
                        onClicked: modal.playlistIsPublic = !modal.playlistIsPublic
                    }
                }

                Text {
                    Layout.fillWidth: true
                    text: Strings.t("ASE.Web.Music.Library.PlaylistCreation.MakePublic")
                    wrapMode: Text.WordWrap
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    color: Theme.systemPrimary

                    MouseArea {
                        anchors.fill: parent
                        cursorShape: Qt.PointingHandCursor
                        onClicked: modal.playlistIsPublic = !modal.playlistIsPublic
                    }
                }
            }

            RowLayout {
                Layout.fillWidth: true
                Layout.topMargin: 4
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
                    color: editPlNameInput.text.trim().length > 0 ? Theme.systemRed : Theme.systemQuaternary
                    Text {
                        anchors.centerIn: parent
                        text: Strings.t("ASE.Web.Music.Library.PlaylistEdition.Submit")
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        font.weight: Font.DemiBold
                        color: "#ffffff"
                    }
                    MouseArea {
                        anchors.fill: parent
                        cursorShape: Qt.PointingHandCursor
                        enabled: editPlNameInput.text.trim().length > 0
                        onClicked: {
                            const newTitle = editPlNameInput.text.trim()
                            const newDesc = editPlDescInput.text.trim()
                            if (newTitle.length > 0 && modal.playlistId.length > 0) {
                                modal.saveRequested(modal.playlistId, newTitle, newDesc, modal.playlistIsPublic)
                                modal.closed()
                            }
                        }
                    }
                }
            }
        }
    }
}
