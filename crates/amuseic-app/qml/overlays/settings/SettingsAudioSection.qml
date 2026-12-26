import QtQuick
import QtQuick.Layouts
import "../../singletons"

// @slot SettingsAudioSection modal=modal
ColumnLayout {
    required property var modal
    visible: modal.activeSection === "audio"
    Layout.fillWidth: true
    spacing: 10

    readonly property bool wrapperActive: modal.wrapperStatus === "Configured" || modal.wrapperStatus === "Using environment configuration"
    readonly property bool losslessAvailable: modal.appleStoreSignedIn || wrapperActive

    SettingsSectionTitle { visible: modal.activeSubPage === ""; text: Strings.t("Amuseic.Settings.Audio.SectionTitle") }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        SettingsSwitchRow {
            enabled: losslessAvailable
            opacity: losslessAvailable ? 1.0 : 0.45
            title: Strings.t("Amuseic.Settings.Audio.EnableLossless")
            subtitle: losslessAvailable
                ? Strings.t("Amuseic.Settings.Audio.EnableLosslessDesc")
                : Strings.t("Amuseic.Settings.Audio.LosslessRequiresAuthDesc")
            checked: losslessAvailable && (modal.audioQuality === "lossless" || modal.audioQuality === "hires_lossless")
            onToggled: (v) => {
                if (!losslessAvailable) return
                modal.audioQualitySelected(v ? "lossless" : "aac")
            }
        }

        SettingsRowSep {
            visible: losslessAvailable && (modal.audioQuality === "lossless" || modal.audioQuality === "hires_lossless")
        }

        SettingsPopupSelectRow {
            visible: losslessAvailable && (modal.audioQuality === "lossless" || modal.audioQuality === "hires_lossless")
            enabled: losslessAvailable
            opacity: losslessAvailable ? 1.0 : 0.45
            title: Strings.t("Amuseic.Settings.Audio.StreamingQuality")
            currentValue: modal.audioQuality
            options: [
                { value: "lossless", label: Strings.t("Amuseic.Settings.Audio.LosslessLabel") },
                { value: "hires_lossless", label: Strings.t("Amuseic.Settings.Audio.HiResLabel") }
            ]
            onOptionSelected: (val) => {
                if (!losslessAvailable) return
                modal.audioQualitySelected(val)
            }
        }

    }

    SettingsSectionTitle { visible: modal.activeSubPage === ""; text: Strings.t("Amuseic.Settings.Audio.SpatialAudioSection"); topGap: 6 }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Audio.DolbyAtmos")
            subtitle: Strings.t("Amuseic.Settings.Audio.DolbyAtmosDesc")
            checked: modal.audioQuality === "atmos"
            onToggled: (v) => modal.audioQualitySelected(v ? "atmos" : "aac")
        }

        SettingsRowSep { visible: modal.audioQuality === "atmos" }

        SettingsSwitchRow {
            visible: modal.audioQuality === "atmos"
            title: Strings.t("Amuseic.Settings.Audio.DolbyPassthrough")
            subtitle: Strings.t("Amuseic.Settings.Audio.DolbyPassthroughDesc")
            checked: Theme.dolbyPassthrough
            onToggled: (v) => Theme.dolbyPassthrough = v
        }

    }

    Text {
        visible: modal.activeSubPage === ""
        text: modal.audioQuality === "aac"
            ? Strings.t("Amuseic.Settings.Audio.FootnoteAac")
            : (modal.audioQuality === "atmos"
                ? Strings.t("Amuseic.Settings.Audio.FootnoteAtmos")
                : Strings.t("Amuseic.Settings.Audio.FootnoteLossless"))
        font.family: Typography.fontFamily
        font.pixelSize: 11
        color: Theme.systemTertiary
        wrapMode: Text.WordWrap
        Layout.fillWidth: true
        Layout.leftMargin: 4
        Layout.rightMargin: 4
    }

    SettingsSectionTitle { visible: modal.activeSubPage === ""; text: Strings.t("Amuseic.Settings.Audio.DownloadsSection"); topGap: 6 }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        SettingsPopupSelectRow {
            title: Strings.t("Amuseic.Settings.Audio.DownloadQuality")
            subtitle: Strings.t("Amuseic.Settings.Audio.DownloadQualityDesc")
            currentValue: Theme.downloadAudioQuality
            options: [
                { value: "aac", label: Strings.t("Amuseic.Settings.Audio.QualityAac") },
                { value: "aac_high", label: Strings.t("Amuseic.Settings.Audio.QualityHigh") },
                { value: "alac_lossless", label: Strings.t("Amuseic.Settings.Audio.QualityLossless") },
                { value: "alac_hires", label: Strings.t("Amuseic.Settings.Audio.QualityHiRes") }
            ]
            onOptionSelected: (v) => Theme.downloadAudioQuality = v
        }

        SettingsRowSep {}

        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Audio.DownloadDolbyAtmos")
            subtitle: Strings.t("Amuseic.Settings.Audio.DownloadDolbyAtmosDesc")
            checked: Theme.downloadDolbyAtmos
            onToggled: (v) => Theme.downloadDolbyAtmos = v
        }
    }

    SettingsSectionTitle { visible: modal.activeSubPage === ""; text: Strings.t("Amuseic.Settings.Audio.TransitionsSection"); topGap: 6 }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Audio.SoundCheck")
            subtitle: Strings.t("Amuseic.Settings.Audio.SoundCheckDesc")
            checked: Theme.soundCheck
            onToggled: (v) => Theme.soundCheck = v
        }

        SettingsRowSep {}

        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Audio.Gapless")
            subtitle: Strings.t("Amuseic.Settings.Audio.GaplessDesc")
            checked: Theme.gaplessPlayback
            onToggled: (v) => Theme.gaplessPlayback = v
        }

        SettingsRowSep {}

        ColumnLayout {
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.topMargin: 10
            Layout.bottomMargin: 10
            spacing: 10

            ColumnLayout {
                Layout.fillWidth: true
                spacing: 2

                Text {
                    text: Strings.t("Amuseic.Settings.Audio.Crossfade")
                    font.family: Typography.fontFamily
                    font.pixelSize: 13
                    color: Theme.systemPrimary
                }

                Text {
                    text: Theme.crossfadeMode === "automatic"
                        ? Strings.t("Amuseic.Settings.Audio.CrossfadeAutoDesc")
                        : (Theme.crossfadeMode === "manual"
                            ? Strings.t("Amuseic.Settings.Audio.CrossfadeManualDesc")
                            : Strings.t("Amuseic.Settings.Audio.CrossfadeOffDesc"))
                    font.family: Typography.fontFamily
                    font.pixelSize: 11
                    color: Theme.systemTertiary
                    wrapMode: Text.WordWrap
                    Layout.fillWidth: true
                }
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                Repeater {
                    model: [
                        { id: "off", label: Strings.t("ASE.Web.IPod.Settings.Value.Off") },
                        { id: "automatic", label: Strings.t("Amuseic.Settings.Audio.CrossfadeAutomatic") },
                        { id: "manual", label: Strings.t("Amuseic.Settings.Audio.CrossfadeManual") }
                    ]
                    delegate: Rectangle {
                        required property var modelData
                        readonly property bool selected: Theme.crossfadeMode === modelData.id
                        Layout.fillWidth: true
                        height: 30
                        radius: 8
                        color: selected
                            ? Qt.rgba(Theme.accentColor.r, Theme.accentColor.g, Theme.accentColor.b, 0.18)
                            : (cfMouse.containsMouse ? Theme.systemQuinary : "transparent")
                        border.width: 1
                        border.color: selected ? Theme.accentColor : Theme.navigationBorderColor

                        Text {
                            anchors.centerIn: parent
                            text: modelData.label
                            font.family: Typography.fontFamily
                            font.pixelSize: 12
                            font.weight: selected ? Font.DemiBold : Font.Normal
                            color: selected ? Theme.accentColor : Theme.systemPrimary
                        }

                        MouseArea {
                            id: cfMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            onClicked: Theme.crossfadeMode = modelData.id
                        }
                    }
                }
            }
        }

        SettingsRowSep { visible: Theme.crossfadeMode === "manual" }

        SettingsInlineSliderRow {
            visible: Theme.crossfadeMode === "manual"
            title: Strings.t("Amuseic.Settings.Audio.CrossfadeDuration")
            value: Theme.crossfadeDurationSec
            from: 1
            to: 12
            stepSize: 1
            valueText: Theme.crossfadeDurationSec + "s"
            onMovedValue: (v) => Theme.crossfadeDurationSec = Math.round(v)
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        Layout.topMargin: 4

        SettingsNavRow {
            iconSource: "qrc:/icons/player/sing.svg"
            title: Strings.t("Amuseic.Settings.Audio.SingMode")
            subtitle: modal.singStatus
            onTriggered: modal.openSubPage("sing", Strings.t("Amuseic.Settings.Audio.SingMode"))
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === "sing"
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Audio.EnableSingMode")
            subtitle: modal.singDownloading
                ? modal.singStatus
                : Strings.t("Amuseic.Settings.Audio.SingModeDesc", { status: modal.singStatus })
            checked: modal.singAvailable || modal.singDownloading
            enabled: !modal.singDownloading
            opacity: modal.singDownloading ? 0.6 : 1.0
            onToggled: (v) => {
                if (v) modal.enableSingRequested()
                else modal.disableSingRequested(false)
            }
        }

        Rectangle {
            visible: modal.singDownloading
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.bottomMargin: 10
            height: 4
            radius: 2
            color: Theme.isDark ? "#22ffffff" : "#18000000"

            Rectangle {
                width: parent.width * Math.max(0.02, Math.min(1.0, modal.singDownloadProgress))
                height: parent.height
                radius: 2
                color: Theme.systemRed
            }
        }

        SettingsRowSep {}

        ColumnLayout {
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.topMargin: 10
            Layout.bottomMargin: 10
            spacing: 8
            enabled: !modal.singDownloading
            opacity: modal.singDownloading ? 0.6 : 1.0

            Text {
                text: Strings.t("Amuseic.Settings.Audio.SingStyle")
                font.family: Typography.fontFamily
                font.pixelSize: 13
                color: Theme.systemPrimary
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 6

                Repeater {
                    model: [
                        { id: "htdemucs", label: Strings.t("Amuseic.Settings.Audio.SingStyleStudio") },
                        { id: "uvr", label: Strings.t("Amuseic.Settings.Audio.SingStyleFast") }
                    ]
                    delegate: Rectangle {
                        required property var modelData
                        readonly property bool selected: modal.singModel === modelData.id
                        Layout.fillWidth: true
                        height: 28
                        radius: 6
                        color: selected
                            ? Theme.accentColor
                            : (Theme.isDark ? "#18ffffff" : "#10000000")
                        border.width: 1
                        border.color: selected ? "transparent" : modal.groupBorder

                        Text {
                            anchors.centerIn: parent
                            text: modelData.label
                            font.family: Typography.fontFamily
                            font.pixelSize: 11
                            font.weight: selected ? Font.DemiBold : Font.Normal
                            color: selected ? "#ffffff" : Theme.systemPrimary
                        }

                        MouseArea {
                            anchors.fill: parent
                            onClicked: modal.singModelSelected(modelData.id)
                        }
                    }
                }
            }

            Text {
                Layout.fillWidth: true
                text: modal.singModel === "uvr"
                    ? Strings.t("Amuseic.Settings.Audio.SingStyleFastHint")
                    : Strings.t("Amuseic.Settings.Audio.SingStyleStudioHint")
                font.family: Typography.fontFamily
                font.pixelSize: 11
                color: Theme.systemTertiary
                wrapMode: Text.WordWrap
            }
        }

        SettingsRowSep {}

        SettingsExpandRow {
            title: Strings.t("Amuseic.Settings.Audio.SingTechnicalOptions")
            expanded: modal.singTechnicalExpanded
            onToggled: modal.singTechnicalExpanded = !modal.singTechnicalExpanded
        }

        SettingsRowSep { visible: modal.singTechnicalExpanded }

        ColumnLayout {
            visible: modal.singTechnicalExpanded
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.topMargin: 10
            Layout.bottomMargin: 10
            spacing: 8
            enabled: !modal.singDownloading
            opacity: modal.singDownloading ? 0.6 : 1.0

            Text {
                text: Strings.t("Amuseic.Settings.Audio.ComputeBackend")
                font.family: Typography.fontFamily
                font.pixelSize: 13
                color: Theme.systemPrimary
            }

            RowLayout {
                Layout.fillWidth: true
                spacing: 6

                Repeater {
                    model: Qt.platform.os === "osx"
                        ? [
                            { id: "onnx_gpu", label: Strings.t("Amuseic.Settings.Audio.BackendOnnxGpu") },
                            { id: "onnx_cpu", label: Strings.t("Amuseic.Settings.Audio.BackendOnnxCpu") },
                            { id: "ane", label: Strings.t("Amuseic.Settings.Audio.BackendAne") }
                        ]
                        : [
                            { id: "onnx_gpu", label: Strings.t("Amuseic.Settings.Audio.BackendOnnxGpu") },
                            { id: "onnx_cpu", label: Strings.t("Amuseic.Settings.Audio.BackendOnnxCpu") }
                        ]
                    delegate: Rectangle {
                        required property var modelData
                        readonly property bool selected: modal.singBackend === modelData.id
                        Layout.fillWidth: true
                        height: 28
                        radius: 6
                        color: selected
                            ? Theme.accentColor
                            : (Theme.isDark ? "#18ffffff" : "#10000000")
                        border.width: 1
                        border.color: selected ? "transparent" : modal.groupBorder

                        Text {
                            anchors.centerIn: parent
                            text: modelData.label
                            font.family: Typography.fontFamily
                            font.pixelSize: 11
                            font.weight: selected ? Font.DemiBold : Font.Normal
                            color: selected ? "#ffffff" : Theme.systemPrimary
                        }

                        MouseArea {
                            anchors.fill: parent
                            onClicked: modal.singBackendSelected(modelData.id)
                        }
                    }
                }
            }

            Text {
                Layout.fillWidth: true
                text: Strings.t("Amuseic.Settings.Audio.ComputeBackendHint")
                font.family: Typography.fontFamily
                font.pixelSize: 11
                color: Theme.systemTertiary
                wrapMode: Text.WordWrap
            }
        }

        Rectangle {
            visible: modal.singTechnicalExpanded && modal.singAvailable && !modal.singDownloading
            Layout.fillWidth: true
            height: 36
            color: "transparent"

            SettingsRowSep { anchors.top: parent.top; anchors.left: parent.left; anchors.right: parent.right }

            Text {
                anchors.left: parent.left
                anchors.leftMargin: 14
                anchors.verticalCenter: parent.verticalCenter
                text: Strings.t("Amuseic.Settings.Audio.RemoveCachedModel")
                font.family: Typography.fontFamily
                font.pixelSize: 12
                color: Theme.systemRed
            }

            MouseArea {
                anchors.fill: parent
                onClicked: modal.disableSingRequested(true)
            }
        }
    }
}
