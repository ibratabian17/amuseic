import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"

// Shown once to introduce "Continue on iPhone". The same switch stays in CastPickerModal.
Item {
    id: root
    anchors.fill: parent
    z: Theme.zModal
    visible: opacity > 0.01
    opacity: isOpen ? 1.0 : 0.0
    enabled: isOpen

    Behavior on opacity {
        NumberAnimation { duration: Theme.reducedMotion ? 0 : 150; easing.type: Easing.OutQuad }
    }

    property bool isOpen: false
    property var playerBridge: null
    property Item backdropSource: null
    signal copyTextRequested(string text)

    function open() { isOpen = true }
    function close() { isOpen = false }

    // @style SettingsModal::backdrop
    Rectangle {
        anchors.fill: parent
        color: Theme.isDark ? "#88000000" : "#52000000"
        MouseArea {
            anchors.fill: parent
            onClicked: root.close()
        }
    }

    Item {
        id: dialogCard
        anchors.centerIn: parent
        width: Math.min(400, parent.width - 32)
        height: Math.min(contentCol.implicitHeight + 36, parent.height - 80)
        scale: root.isOpen ? 1.0 : 0.96

        Behavior on scale {
            enabled: !Theme.reducedMotion
            SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
        }

        // @style SettingsModal kind=shadow
        RectShadow {
            radius: Theme.radiusLg
            offsetY: 16
            blur: 44
            color: "#66000000"
            hollow: true
        }

        // @style SettingsModal kind=backdrop
        GlassBackdrop {
            anchors.fill: parent
            visible: root.visible && !Theme.increasedContrast && root.backdropSource !== null
            sourceItem: root.backdropSource
            live: root.visible && !Theme.increasedContrast && root.backdropSource !== null
            blurStrength: Theme.effectiveGlassBlurStrength
            saturation: Theme.effectiveGlassSaturation
            cornerRadius: Theme.radiusLg
            sourceRect: {
                const _deps = dialogCard.x + dialogCard.y + dialogCard.width + dialogCard.height + root.width + root.height
                if (!root.backdropSource || root.backdropSource.width <= 0 || root.backdropSource.height <= 0) return Qt.rect(0, 0, 1, 1)
                const pt = dialogCard.mapToItem(root.backdropSource, 0, 0)
                return Qt.rect(pt.x, pt.y, Math.max(1, dialogCard.width), Math.max(1, dialogCard.height))
            }
        }

        // @style SettingsModal
        Rectangle {
            anchors.fill: parent
            radius: Theme.radiusLg
            color: Theme.increasedContrast
                ? Theme.glassMaterialBackground
                : (Theme.isDark ? "#c41e1e23" : "#d8f8f8fa")
            border.width: 1
            border.color: Theme.isDark ? "#26ffffff" : "#1a000000"
        }

        MouseArea {
            anchors.fill: parent
            acceptedButtons: Qt.AllButtons
        }

        Flickable {
            anchors.fill: parent
            anchors.margins: 18
            contentWidth: width
            contentHeight: contentCol.implicitHeight
            clip: true
            boundsBehavior: Flickable.StopAtBounds

            ColumnLayout {
                id: contentCol
                width: parent.width
                spacing: 14

                RowLayout {
                    Layout.fillWidth: true
                    spacing: 8

                    Text {
                        Layout.fillWidth: true
                        text: Strings.t("Amuseic.Handoff.IntroTitle")
                        wrapMode: Text.WordWrap
                        font.pixelSize: 16
                        font.weight: Font.DemiBold
                        color: Theme.systemPrimary
                    }

                    Item {
                        Layout.preferredWidth: 26
                        Layout.preferredHeight: 26
                        // @style Button.icon hover=closeMouse.containsMouse pressed=closeMouse.pressed morph
                        Rectangle {
                            anchors.fill: parent
                            radius: 13
                            color: closeMouse.containsMouse ? (Theme.isDark ? "#22ffffff" : "#14000000") : "transparent"
                        }
                        // @style Button.icon kind=icon
                        SvgIcon {
                            anchors.centerIn: parent
                            width: 13
                            height: 13
                            iconWidth: 13
                            iconHeight: 13
                            source: "qrc:/icons/ui/close.svg"
                            iconColor: Theme.systemSecondary
                        }
                        MouseArea {
                            id: closeMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            onClicked: root.close()
                        }
                    }
                }

                Repeater {
                    model: ["Amuseic.Handoff.IntroStepTurnOn", "Amuseic.Handoff.IntroStepAdd", "Amuseic.Handoff.IntroStepRun"]

                    RowLayout {
                        id: step
                        required property int index
                        required property string modelData
                        Layout.fillWidth: true
                        spacing: 12

                        Rectangle {
                            Layout.alignment: Qt.AlignTop
                            Layout.preferredWidth: 22
                            Layout.preferredHeight: 22
                            radius: 11
                            color: Theme.accentColor

                            Text {
                                anchors.centerIn: parent
                                text: step.index + 1
                                font.pixelSize: 12
                                font.weight: Font.DemiBold
                                color: "#ffffff"
                            }
                        }

                        Text {
                            Layout.fillWidth: true
                            Layout.topMargin: 3
                            text: Strings.t(step.modelData)
                            wrapMode: Text.WordWrap
                            font.pixelSize: 13
                            color: Theme.systemPrimary
                        }
                    }
                }

                Rectangle {
                    Layout.fillWidth: true
                    Layout.preferredHeight: 1
                    color: Theme.isDark ? "#1affffff" : "#14000000"
                }

                HandoffSetup {
                    playerBridge: root.playerBridge
                    onCopyTextRequested: (text) => root.copyTextRequested(text)
                }

                Text {
                    Layout.fillWidth: true
                    text: Strings.t("Amuseic.Handoff.IntroLater", { menu: Strings.t("Amuseic.Player.CastToDevice") })
                    wrapMode: Text.WordWrap
                    font.pixelSize: 11
                    color: Theme.systemSecondary
                }

                Rectangle {
                    Layout.fillWidth: true
                    Layout.preferredHeight: 36
                    radius: Theme.radiusMd
                    color: doneMouse.containsMouse
                        ? (Theme.isDark ? "#24ffffff" : "#18000000")
                        : (Theme.isDark ? "#18ffffff" : "#0e000000")

                    Accessible.role: Accessible.Button
                    Accessible.name: doneText.text

                    Text {
                        id: doneText
                        anchors.centerIn: parent
                        text: Strings.t("ASE.Web.Music.Done")
                        font.pixelSize: 13
                        font.weight: Font.DemiBold
                        color: Theme.systemPrimary
                    }

                    MouseArea {
                        id: doneMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: root.close()
                    }
                }
            }
        }
    }
}
