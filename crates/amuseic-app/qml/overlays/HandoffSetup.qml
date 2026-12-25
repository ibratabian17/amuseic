import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"
import "settings"

// The "Continue on iPhone" switch and, once it is on, the way to add the shortcut.
ColumnLayout {
    id: root
    Layout.fillWidth: true
    spacing: 10

    property var playerBridge: null
    signal copyTextRequested(string text)

    readonly property string handoffAddress: playerBridge ? (playerBridge.ios_handoff_address || "") : ""
    readonly property bool handoffAdding: playerBridge ? playerBridge.ios_handoff_adding : false
    // Only macOS can sign a shortcut with the address already inside.
    readonly property bool canAddShortcut: Qt.platform.os === "osx"
    // Published with scripts/build-handoff-shortcut.py; asks for the address when added.
    readonly property string shortcutLink: "https://www.icloud.com/shortcuts/c78c73093f3f4a5cab7ece519632c1b2"
    readonly property string handoffError: playerBridge ? (playerBridge.ios_handoff_error || "") : ""

    SettingsSwitchRow {
        Layout.leftMargin: 0
        Layout.rightMargin: 0
        Layout.topMargin: 2
        Layout.bottomMargin: 2
        title: Strings.t("Amuseic.Handoff.Title")
        subtitle: Strings.t("Amuseic.Handoff.Subtitle")
        checked: root.handoffAddress.length > 0
        onToggled: (value) => {
            if (root.playerBridge) root.playerBridge.set_ios_handoff_enabled(value)
        }
    }

    Text {
        visible: root.handoffError.length > 0
        Layout.fillWidth: true
        text: Strings.t("Amuseic.Handoff.Failed", { error: root.handoffError })
        wrapMode: Text.WordWrap
        font.pixelSize: 11
        color: Theme.isDark ? "#ff6961" : "#d70015"
    }

    ColumnLayout {
        visible: root.handoffAddress.length > 0
        Layout.fillWidth: true
        spacing: 6

        Text {
            Layout.fillWidth: true
            visible: root.canAddShortcut
            text: Strings.t("Amuseic.Handoff.AddShortcutHint")
            wrapMode: Text.WordWrap
            font.pixelSize: 11
            color: Theme.systemSecondary
        }

        // @style Button hover=addMouse.containsMouse pressed=addMouse.pressed morph
        Rectangle {
            visible: root.canAddShortcut
            Layout.fillWidth: true
            Layout.preferredHeight: 36
            radius: Theme.radiusMd
            opacity: root.handoffAdding ? 0.5 : 1.0
            color: addMouse.containsMouse
                ? (Theme.isDark ? "#24ffffff" : "#18000000")
                : (Theme.isDark ? "#18ffffff" : "#0e000000")

            Accessible.role: Accessible.Button
            Accessible.name: addText.text

            // @style Button kind=text hover=addMouse.containsMouse pressed=addMouse.pressed
            Text {
                id: addText
                anchors.centerIn: parent
                text: Strings.t("Amuseic.Handoff.AddShortcut")
                font.pixelSize: 13
                font.weight: Font.DemiBold
                color: Theme.systemPrimary
            }

            MouseArea {
                id: addMouse
                anchors.fill: parent
                hoverEnabled: true
                enabled: !root.handoffAdding
                onClicked: if (root.playerBridge) root.playerBridge.add_ios_handoff_shortcut()
            }
        }

        Repeater {
            model: root.canAddShortcut ? [] : [
                { hint: Strings.t("Amuseic.Handoff.ShortcutLinkHint"), value: root.shortcutLink },
                { hint: Strings.t("Amuseic.Handoff.AddressHint"), value: root.handoffAddress }
            ]

            ColumnLayout {
                id: copyRow
                required property var modelData
                Layout.fillWidth: true
                spacing: 6

                Text {
                    Layout.fillWidth: true
                    text: copyRow.modelData.hint
                    wrapMode: Text.WordWrap
                    font.pixelSize: 11
                    color: Theme.systemSecondary
                }

                // @style Button hover=copyMouse.containsMouse pressed=copyMouse.pressed morph
                Rectangle {
                    Layout.fillWidth: true
                    Layout.preferredHeight: addressText.implicitHeight + 18
                    radius: Theme.radiusMd
                    color: copyMouse.containsMouse
                        ? (Theme.isDark ? "#18ffffff" : "#0f000000")
                        : (Theme.isDark ? "#0cffffff" : "#07000000")

                    Accessible.role: Accessible.Button
                    Accessible.name: Strings.t("ASE.Web.Music.Shared.ContextualSharing.CopyLink.Label")

                    Text {
                        id: addressText
                        anchors.left: parent.left
                        anchors.right: copyIcon.left
                        anchors.verticalCenter: parent.verticalCenter
                        anchors.leftMargin: 12
                        anchors.rightMargin: 10
                        text: copyRow.modelData.value
                        wrapMode: Text.WrapAnywhere
                        font.pixelSize: 12
                        color: Theme.systemPrimary
                    }

                    SvgIcon {
                        id: copyIcon
                        anchors.right: parent.right
                        anchors.rightMargin: 12
                        anchors.verticalCenter: parent.verticalCenter
                        width: 15
                        height: 15
                        iconWidth: 15
                        iconHeight: 15
                        source: copiedTimer.running ? "qrc:/icons/status/checkmark.svg" : "qrc:/icons/actions/copy-link.svg"
                        iconColor: copiedTimer.running ? Theme.accentColor : Theme.systemSecondary
                    }

                    Timer {
                        id: copiedTimer
                        interval: 1500
                    }

                    MouseArea {
                        id: copyMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: {
                            root.copyTextRequested(copyRow.modelData.value)
                            copiedTimer.restart()
                        }
                    }
                }
            }
        }
    }
}
