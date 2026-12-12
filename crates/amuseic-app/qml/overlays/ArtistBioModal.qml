import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"

// @slot ArtistBioModal
Rectangle {
    id: modal
    property bool isOpen: false
    property string bioTitle: ""
    property string bioNotes: ""
    property string bioArtwork: ""

    signal closed()

    visible: isOpen
    anchors.fill: parent
    // @style-prop ArtistBioModal::backdrop background
    color: Theme.modalScrimColor
    z: Theme.zModal

    MouseArea {
        anchors.fill: parent
        acceptedButtons: Qt.AllButtons
        hoverEnabled: true
        onClicked: modal.closed()
    }
    WheelHandler {
        acceptedDevices: PointerDevice.AllDevices
        onWheel: (wheel) => { wheel.accepted = true }
    }

    Rectangle {
        anchors.centerIn: parent
        width: Math.min(540, parent.width - 48)
        height: Math.min(parent.height - 96, bioModalCol.implicitHeight + 48)
        radius: 16
        color: Theme.isDark ? "#f21e1e20" : "#f7ffffff"
        border.width: 1
        border.color: Theme.glassMaterialInnerStroke

        MouseArea {
            anchors.fill: parent
            acceptedButtons: Qt.AllButtons
            hoverEnabled: true
        }

        ColumnLayout {
            id: bioModalCol
            anchors.fill: parent
            anchors.margins: 24
            spacing: 14

            RowLayout {
                Layout.fillWidth: true
                spacing: 12

                ArtworkImage {
                    visible: modal.bioArtwork.length > 0
                    Layout.preferredWidth: 44
                    Layout.preferredHeight: 44
                    circular: true
                    artistPictures: true
                    sourceUrl: modal.bioArtwork
                }

                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 2

                    Text {
                        text: Strings.t("FUSE.Bio.About")
                        font.family: Typography.fontFamily
                        font.pixelSize: 11
                        font.weight: Font.DemiBold
                        color: Theme.systemSecondary
                    }

                    Text {
                        Layout.fillWidth: true
                        text: modal.bioTitle
                        elide: Text.ElideRight
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.title2Size
                        font.weight: Font.Bold
                        color: Theme.systemPrimary
                    }
                }

                Rectangle {
                    width: 28
                    height: 28
                    radius: 14
                    color: bioCloseMouse.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary

                    SvgIcon {
                        anchors.centerIn: parent
                        width: 11
                        height: 11
                        iconWidth: 11
                        iconHeight: 11
                        source: "qrc:/icons/close.svg"
                        iconColor: Theme.systemPrimary
                    }

                    MouseArea {
                        id: bioCloseMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: modal.closed()
                    }
                }
            }

            Flickable {
                Layout.fillWidth: true
                Layout.fillHeight: true
                Layout.preferredHeight: Math.min(360, bioText.implicitHeight + 8)
                contentHeight: bioText.implicitHeight
                clip: true

                Text {
                    id: bioText
                    width: parent.width
                    text: modal.bioNotes
                    wrapMode: Text.WordWrap
                    font.family: Typography.fontFamily
                    font.pixelSize: 14
                    lineHeight: 1.45
                    color: Theme.systemPrimary
                }
            }
        }
    }
}
