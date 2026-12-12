import QtQuick
import QtQuick.Layouts
import "../singletons"

// @slot MaxPinsModal
Rectangle {
    id: modal
    property bool isOpen: false

    signal closed()

    visible: isOpen
    anchors.fill: parent
    // @style-prop MaxPinsModal::backdrop background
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
        width: 340
        height: maxPinsCol.implicitHeight + 40
        radius: 14
        color: Theme.pageBg
        border.width: 1
        border.color: Theme.glassMaterialInnerStroke

        MouseArea {
            anchors.fill: parent
            acceptedButtons: Qt.AllButtons
            hoverEnabled: true
        }

        ColumnLayout {
            id: maxPinsCol
            anchors.fill: parent
            anchors.margins: 20
            spacing: 10

            Text {
                Layout.fillWidth: true
                horizontalAlignment: Text.AlignHCenter
                text: Strings.t("ASE.Web.Music.Pins.MaxPinsWarning.Header")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.title3Size
                font.weight: Font.Bold
                color: Theme.systemPrimary
            }

            Text {
                Layout.fillWidth: true
                horizontalAlignment: Text.AlignHCenter
                wrapMode: Text.WordWrap
                text: Strings.t("ASE.Web.Music.Pins.MaxPinsWarning.Body")
                font.family: Typography.fontFamily
                font.pixelSize: Typography.bodySize
                color: Theme.systemSecondary
            }

            Rectangle {
                Layout.fillWidth: true
                Layout.topMargin: 6
                Layout.preferredHeight: 34
                radius: 8
                color: Theme.systemRed

                Text {
                    anchors.centerIn: parent
                    text: Strings.t("ASE.Web.Music.OK")
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.bodySize
                    font.weight: Font.DemiBold
                    color: "#ffffff"
                }

                MouseArea {
                    anchors.fill: parent
                    onClicked: modal.closed()
                }
            }
        }
    }
}
