import QtQuick
import QtQuick.Layouts
import "../../singletons"
import "../../components"

// @slot SettingsUpdatesSection modal=modal
ColumnLayout {
    id: root
    required property var modal
    visible: modal.activeSection === "updates"
    Layout.fillWidth: true
    spacing: 10

    readonly property var bridge: modal.appBridge
    readonly property bool isChecking: Boolean(bridge && bridge.update_checking)
    readonly property bool isChecked: Boolean(bridge && bridge.update_checked)
    readonly property bool hasUpdate: Boolean(bridge && bridge.update_available)
    readonly property bool canSelfUpdate: Boolean(bridge && bridge.update_can_self_update)
    readonly property bool isInstalling: Boolean(bridge && bridge.update_installing)
    readonly property real installProgress: bridge ? bridge.update_install_progress : 0.0
    readonly property string installStage: bridge ? bridge.update_install_stage : ""
    readonly property string errorText: bridge ? bridge.update_error : ""
    readonly property string latestVer: bridge ? bridge.update_latest_version : ""
    readonly property string currentVer: bridge ? bridge.current_app_version : ""
    readonly property string builtChannel: bridge ? bridge.current_build_channel : "stable"
    readonly property string publishedAt: bridge ? bridge.update_published_at : ""
    readonly property string releaseUrl: bridge ? bridge.update_release_url : ""
    readonly property string downloadUrl: bridge ? bridge.update_download_url : ""
    readonly property string releaseNotes: bridge ? bridge.update_release_notes : ""
    readonly property bool canInPlaceInstall: canSelfUpdate && downloadUrl.length > 0
    readonly property bool isBusy: isChecking || isInstalling

    function openExternal(url) {
        if (!url || url.length === 0) return
        if (bridge) bridge.open_external_url(url)
        else Qt.openUrlExternally(url)
    }

    function allReleasesUrl() {
        return ["https:", "", "github.com", "ibratabian17", "amuseic", "releases"].join("/")
    }

    SettingsSectionTitle {
        text: Strings.t("Amuseic.Settings.Updates.Title")
    }

    SettingsInsetGroup {
        RowLayout {
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.topMargin: 10
            Layout.bottomMargin: 10
            spacing: 12

            ColumnLayout {
                Layout.fillWidth: true
                spacing: 2

                Text {
                    Layout.fillWidth: true
                    elide: Text.ElideRight
                    font.family: Typography.fontFamily
                    font.pixelSize: 13
                    color: Theme.systemPrimary
                    text: {
                        if (root.isInstalling) {
                            if (root.installStage === "extracting")
                                return Strings.t("Amuseic.Settings.Updates.ExtractingStage")
                            if (root.installStage === "installing")
                                return Strings.t("Amuseic.Settings.Updates.InstallingStage")
                            const pct = root.installProgress >= 0
                                ? Math.round(root.installProgress * 100) + "%"
                                : "..."
                            return Strings.t("Amuseic.Settings.Updates.DownloadingStage", { percent: pct })
                        }
                        if (root.isChecking)
                            return Strings.t("Amuseic.Settings.Updates.Checking")
                        if (root.errorText.length > 0)
                            return Strings.t("Amuseic.Settings.Updates.CheckFailed")
                        if (root.hasUpdate)
                            return Strings.t("Amuseic.Settings.Updates.UpdateAvailableTitle", { version: root.latestVer })
                        if (root.isChecked)
                            return Strings.t("Amuseic.Settings.Updates.UpToDateTitle")
                        return Strings.t("Amuseic.Settings.Updates.CurrentVersionTitle", { version: root.currentVer })
                    }
                }

                Text {
                    Layout.fillWidth: true
                    wrapMode: Text.WordWrap
                    font.family: Typography.fontFamily
                    font.pixelSize: 11
                    color: root.errorText.length > 0 ? Theme.destructiveColor : Theme.systemTertiary
                    text: {
                        if (root.errorText.length > 0)
                            return root.errorText
                        const chLabel = root.builtChannel === "nightly"
                            ? Strings.t("Amuseic.Settings.Updates.ChannelNightly")
                            : Strings.t("Amuseic.Settings.Updates.ChannelStable")
                        let line = Strings.t("Amuseic.Settings.Updates.InstalledVersionInfo", {
                            version: root.currentVer,
                            channel: chLabel
                        })
                        if (root.publishedAt.length > 0 && root.isChecked) {
                            line += " · " + root.publishedAt
                        }
                        return line
                    }
                }
            }

            Spinner {
                Layout.preferredWidth: 16
                Layout.preferredHeight: 16
                running: root.isBusy
                visible: root.isBusy
                color: Theme.accentColor
            }

            // @style "SettingsModal Button" hover=checkBtnMouse.containsMouse pressed=checkBtnMouse.pressed radius-cap height=min:26,max:36 morph morph-ms=160
            Rectangle {
                visible: !root.isBusy && !root.hasUpdate
                Layout.preferredWidth: checkBtnLbl.implicitWidth + 20
                Layout.preferredHeight: 26
                radius: 6
                color: checkBtnMouse.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary
                border.width: 1
                border.color: Theme.isDark ? "#16ffffff" : "#12000000"

                // @style "SettingsModal Button" kind=text hover=checkBtnMouse.containsMouse hover-fallback-base
                Text {
                    id: checkBtnLbl
                    anchors.centerIn: parent
                    text: Strings.t("Amuseic.Settings.Updates.CheckNowBtn")
                    font.family: Typography.fontFamily
                    font.pixelSize: 12
                    font.weight: Font.Medium
                    color: Theme.systemPrimary
                }

                MouseArea {
                    id: checkBtnMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (root.bridge) root.bridge.check_for_updates(Theme.updateChannel)
                    }
                }
            }

            // @style Button.primary hover=installBtnMouse.containsMouse pressed=installBtnMouse.pressed radius-cap height=min:26,max:36 morph morph-ms=160
            Rectangle {
                visible: !root.isBusy && root.hasUpdate
                Layout.preferredWidth: installBtnLbl.implicitWidth + 20
                Layout.preferredHeight: 26
                radius: 6
                color: installBtnMouse.containsMouse ? Qt.darker(Theme.accentColor, 1.08) : Theme.accentColor
                border.width: 0
                border.color: "transparent"

                // @style Button.primary kind=text hover=installBtnMouse.containsMouse hover-fallback-base
                Text {
                    id: installBtnLbl
                    anchors.centerIn: parent
                    text: root.canInPlaceInstall
                        ? Strings.t("Amuseic.Settings.Updates.InstallAndRestartBtn")
                        : Strings.t("Amuseic.Settings.Updates.DownloadBtn")
                    font.family: Typography.fontFamily
                    font.pixelSize: 12
                    font.weight: Font.DemiBold
                    color: "#ffffff"
                }

                MouseArea {
                    id: installBtnMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (root.canInPlaceInstall && root.bridge) {
                            root.bridge.install_available_update()
                        } else {
                            const targetUrl = root.downloadUrl.length > 0
                                ? root.downloadUrl
                                : root.releaseUrl
                            root.openExternal(targetUrl)
                        }
                    }
                }
            }
        }

        Rectangle {
            id: progressTrack
            visible: root.isInstalling
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.bottomMargin: 10
            Layout.preferredHeight: 4
            radius: 2
            color: Theme.isDark ? "#22ffffff" : "#18000000"
            clip: true

            Rectangle {
                height: progressTrack.height
                radius: 2
                color: Theme.accentColor
                width: root.installProgress >= 0
                    ? Math.max(8, progressTrack.width * Math.min(1.0, root.installProgress))
                    : progressTrack.width * 0.35
                x: root.installProgress >= 0 ? 0 : indeterminateX

                property real indeterminateX: 0

                SequentialAnimation on indeterminateX {
                    running: root.isInstalling && root.installProgress < 0
                    loops: Animation.Infinite
                    NumberAnimation {
                        from: -progressTrack.width * 0.35
                        to: progressTrack.width
                        duration: 1200
                        easing.type: Easing.InOutQuad
                    }
                }

                Behavior on width {
                    enabled: root.installProgress >= 0
                    NumberAnimation { duration: 150; easing.type: Easing.OutCubic }
                }
            }
        }
    }

    Text {
        visible: !root.canSelfUpdate
        Layout.fillWidth: true
        Layout.leftMargin: 4
        Layout.rightMargin: 4
        wrapMode: Text.WordWrap
        font.family: Typography.fontFamily
        font.pixelSize: 11
        color: Theme.systemTertiary
        text: Strings.t("Amuseic.Settings.Updates.AppBundleRequiredNote")
    }

    SettingsSectionTitle {
        text: Strings.t("ASE.Web.Platform.Shared.AccountMenu.Settings")
        topGap: 6
    }

    SettingsInsetGroup {
        enabled: !root.isInstalling
        opacity: enabled ? 1.0 : 0.6

        SettingsPopupSelectRow {
            title: Strings.t("Amuseic.Settings.Updates.ChannelTitle")
            subtitle: Theme.updateChannel === "nightly"
                ? Strings.t("Amuseic.Settings.Updates.ChannelNightlyDesc")
                : Strings.t("Amuseic.Settings.Updates.ChannelStableDesc")
            currentValue: Theme.updateChannel
            options: [
                { value: "stable", label: Strings.t("Amuseic.Settings.Updates.ChannelStable") },
                { value: "nightly", label: Strings.t("Amuseic.Settings.Updates.ChannelNightly") }
            ]
            onOptionSelected: (val) => {
                Theme.updateChannel = val
                if (root.bridge) {
                    root.bridge.check_for_updates(val)
                }
            }
        }
        SettingsRowSep {}
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Updates.AutoCheckTitle")
            subtitle: Strings.t("Amuseic.Settings.Updates.AutoCheckDesc")
            checked: Theme.autoCheckUpdates
            onToggled: (v) => Theme.autoCheckUpdates = v
        }
        SettingsRowSep {}
        SettingsButtonRow {
            title: Strings.t("Amuseic.Settings.Updates.AllReleasesBtn")
            subtitle: root.latestVer.length > 0
                ? (root.publishedAt.length > 0 ? root.latestVer + " · " + root.publishedAt : root.latestVer)
                : "github.com/ibratabian17/amuseic"
            buttonText: Strings.t("Amuseic.Settings.Button.Open")
            onTriggered: root.openExternal(root.releaseUrl.length > 0 ? root.releaseUrl : root.allReleasesUrl())
        }
    }

    SettingsSectionTitle {
        visible: root.releaseNotes.length > 0
        text: Strings.t("Amuseic.Settings.Updates.ReleaseNotes")
        topGap: 6
    }

    SettingsInsetGroup {
        visible: root.releaseNotes.length > 0

        ColumnLayout {
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.topMargin: 10
            Layout.bottomMargin: 10

            Text {
                Layout.fillWidth: true
                text: root.releaseNotes
                wrapMode: Text.WordWrap
                font.family: Typography.fontFamily
                font.pixelSize: 12
                lineHeight: 1.35
                color: Theme.systemSecondary
            }
        }
    }
}
