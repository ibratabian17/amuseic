import QtQuick
import QtQuick.Layouts
import "../../singletons"

// @slot SettingsEqSection modal=eqSection.modal
ColumnLayout {
    id: eqSection
    required property var modal
    visible: modal.activeSection === "eq"
    Layout.fillWidth: true
    spacing: 10

    readonly property var eqPresets: [
        { name: "Flat",           bands: [0, 0, 0, 0, 0, 0, 0, 0, 0, 0] },
        { name: "Acoustic",       bands: [4.5, 4.5, 3.5, 1.0, 2.0, 2.0, 3.5, 4.0, 3.5, 2.0] },
        { name: "Bass Booster",   bands: [6.0, 5.0, 4.0, 2.5, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0] },
        { name: "Bass Reducer",   bands: [-6.0, -5.0, -4.0, -2.5, -1.0, 0.0, 0.0, 0.0, 0.0, 0.0] },
        { name: "Classical",      bands: [4.5, 3.5, 2.5, 2.0, -1.5, -1.5, 0.0, 2.0, 3.5, 4.0] },
        { name: "Dance",          bands: [4.0, 6.5, 5.0, 0.0, 2.0, 3.5, 5.0, 4.5, 3.5, 0.0] },
        { name: "Deep",           bands: [5.0, 4.0, 2.0, 1.0, 2.5, 2.0, 1.5, -2.0, -3.5, -4.5] },
        { name: "Electronic",     bands: [4.5, 4.0, 1.5, 0.0, -2.0, 2.0, 1.0, 1.5, 4.0, 5.0] },
        { name: "Hip-Hop",        bands: [5.0, 4.5, 1.5, 3.0, -1.0, -1.0, 1.5, -1.0, 2.0, 3.0] },
        { name: "Jazz",           bands: [4.0, 3.0, 1.5, 2.0, -1.5, -1.5, 0.0, 1.5, 3.0, 4.0] },
        { name: "Latin",          bands: [4.5, 3.0, 0.0, 0.0, -1.5, -1.5, -1.5, 0.0, 3.0, 4.5] },
        { name: "Loudness",       bands: [6.0, 4.0, 0.0, 0.0, -2.0, 0.0, -1.0, -5.0, 5.0, 1.0] },
        { name: "Lounge",         bands: [-3.0, -1.5, -0.5, 1.5, 4.0, 2.5, 0.0, -1.5, 2.0, 1.0] },
        { name: "Piano",          bands: [3.0, 2.0, 0.0, 2.5, 3.0, 1.5, 3.5, 4.5, 3.0, 3.5] },
        { name: "Pop",            bands: [-1.5, -1.0, 0.0, 2.0, 4.5, 4.5, 2.0, 0.0, -1.0, -1.5] },
        { name: "R&B",            bands: [3.0, 6.5, 5.5, 1.5, -2.0, -1.5, 2.5, 3.0, 2.5, 3.5] },
        { name: "Rock",           bands: [5.0, 4.0, 3.0, 1.5, -0.5, -1.0, 0.5, 2.5, 3.5, 4.5] },
        { name: "Small Speakers", bands: [5.5, 4.5, 3.5, 2.5, 1.5, 0.0, -1.0, -2.0, -3.0, -4.0] },
        { name: "Spoken Word",    bands: [-3.5, -2.5, 0.0, 1.0, 4.0, 5.0, 4.5, 2.0, 0.0, -2.5] },
        { name: "Treble Booster", bands: [0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 2.5, 4.0, 5.0, 6.0] },
        { name: "Vocal Booster",  bands: [-1.5, -2.5, -2.5, 1.0, 4.0, 4.5, 4.0, 2.5, 0.0, -1.5] }
    ]
    readonly property var bandLabels: ["32", "64", "125", "250", "500", "1K", "2K", "4K", "8K", "16K"]

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Eq.Enable")
            subtitle: Strings.t("Amuseic.Settings.Eq.EnableDesc")
            checked: Theme.eqEnabled
            onToggled: (v) => Theme.eqEnabled = v
        }
    }

    SettingsSectionTitle { visible: modal.activeSubPage === ""; text: Strings.t("Amuseic.Settings.Eq.Presets"); topGap: 4 }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        Flow {
            Layout.fillWidth: true
            Layout.margins: 12
            spacing: 6

            Repeater {
                model: eqSection.eqPresets
                delegate: Rectangle {
                    required property var modelData
                    readonly property bool selected: Theme.eqPreset === modelData.name
                    width: presetTxt.implicitWidth + 18
                    height: 26
                    radius: 13
                    color: selected
                        ? Theme.accentColor
                        : (pMouse.containsMouse ? Theme.systemQuinary : (Theme.isDark ? "#1affffff" : "#0c000000"))

                    Text {
                        id: presetTxt
                        anchors.centerIn: parent
                        text: modelData.name
                        font.family: Typography.fontFamily
                        font.pixelSize: 11
                        font.weight: selected ? Font.DemiBold : Font.Normal
                        color: selected ? "#ffffff" : Theme.systemPrimary
                    }

                    MouseArea {
                        id: pMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: {
                            Theme.eqPreset = modelData.name
                            Theme.eqBands = modelData.bands.slice()
                            if (!Theme.eqEnabled) Theme.eqEnabled = true
                        }
                    }
                }
            }
        }
    }

    RowLayout {
        visible: modal.activeSubPage === ""
        Layout.fillWidth: true
        Layout.leftMargin: 4
        Layout.rightMargin: 4
        Layout.topMargin: 4

        Text {
            text: Strings.t("Amuseic.Settings.Eq.GraphicEq")
            font.family: Typography.fontFamily
            font.pixelSize: 12
            font.weight: Font.DemiBold
            color: Theme.systemSecondary
        }

        Item { Layout.fillWidth: true }

        Text {
            readonly property real maxBoost: {
                let m = 0
                const b = Theme.eqBands || []
                for (let i = 0; i < b.length; i++) if (b[i] > m) m = b[i]
                if (Theme.eqBassBoost > 0.01) m = Math.max(m, (b[0] || 0) + Theme.eqBassBoost * 6.0)
                if (Theme.eqClarity > 0.01) m = Math.max(m, (b[7] || 0) + Theme.eqClarity * 4.5)
                return m
            }
            visible: Theme.eqEnabled && Theme.eqAutoPreamp && maxBoost > 0.1
            text: Strings.t("Amuseic.Settings.Eq.AutoHeadroomReadout", { db: maxBoost.toFixed(1) })
            font.family: Typography.fontFamily
            font.pixelSize: 10
            font.weight: Font.Medium
            color: Theme.systemTertiary
        }

        Text {
            text: Theme.eqPreset === "Custom" ? Strings.t("Amuseic.Settings.Eq.Custom") : Theme.eqPreset
            font.family: Typography.fontFamily
            font.pixelSize: 11
            font.weight: Font.DemiBold
            color: Theme.accentColor
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        Canvas {
            id: eqCurveCanvas
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.topMargin: 12
            Layout.preferredHeight: 68
            opacity: Theme.eqEnabled ? 1.0 : 0.45

            readonly property var bandsRef: Theme.eqBands
            readonly property real bassRef: Theme.eqBassBoost
            readonly property real clarityRef: Theme.eqClarity
            readonly property real qRef: Theme.eqBandQ
            readonly property color accentRef: Theme.accentColor
            readonly property bool darkRef: Theme.isDark
            onBandsRefChanged: requestPaint()
            onBassRefChanged: requestPaint()
            onClarityRefChanged: requestPaint()
            onQRefChanged: requestPaint()
            onAccentRefChanged: requestPaint()
            onDarkRefChanged: requestPaint()
            onWidthChanged: requestPaint()

            onPaint: {
                const ctx = getContext("2d")
                ctx.clearRect(0, 0, width, height)
                if (width <= 8 || height <= 8) return
                const padY = 6
                const usableH = height - padY * 2
                const midY = padY + usableH * 0.5

                ctx.strokeStyle = darkRef ? "rgba(255,255,255,0.08)" : "rgba(0,0,0,0.07)"
                ctx.lineWidth = 1
                for (let g = -1; g <= 1; g++) {
                    const gy = Math.round(midY + g * usableH * 0.25) + 0.5
                    ctx.beginPath()
                    ctx.moveTo(0, gy)
                    ctx.lineTo(width, gy)
                    ctx.stroke()
                }

                const b = (bandsRef && bandsRef.length === 10) ? bandsRef : [0,0,0,0,0,0,0,0,0,0]
                const pts = []
                for (let i = 0; i < 10; i++) {
                    let db = b[i]
                    if (i <= 1) db += bassRef * (i === 0 ? 5.5 : 4.0)
                    if (i >= 7) db += clarityRef * (i === 7 ? 3.0 : 4.2)
                    db = Math.max(-12, Math.min(12, db))
                    const px = (i + 0.5) / 10.0 * width
                    const py = midY - (db / 12.0) * (usableH * 0.5)
                    pts.push({ x: px, y: py })
                }

                ctx.beginPath()
                ctx.moveTo(0, pts[0].y)
                ctx.lineTo(pts[0].x, pts[0].y)
                for (let i = 0; i < pts.length - 1; i++) {
                    const cx = (pts[i].x + pts[i + 1].x) * 0.5
                    ctx.bezierCurveTo(cx, pts[i].y, cx, pts[i + 1].y, pts[i + 1].x, pts[i + 1].y)
                }
                ctx.lineTo(width, pts[pts.length - 1].y)

                ctx.save()
                ctx.lineTo(width, midY)
                ctx.lineTo(0, midY)
                ctx.closePath()
                const grad = ctx.createLinearGradient(0, padY, 0, height - padY)
                grad.addColorStop(0.0, Qt.rgba(accentRef.r, accentRef.g, accentRef.b, 0.28))
                grad.addColorStop(0.5, Qt.rgba(accentRef.r, accentRef.g, accentRef.b, 0.06))
                grad.addColorStop(1.0, Qt.rgba(accentRef.r, accentRef.g, accentRef.b, 0.22))
                ctx.fillStyle = grad
                ctx.fill()
                ctx.restore()

                ctx.beginPath()
                ctx.moveTo(0, pts[0].y)
                ctx.lineTo(pts[0].x, pts[0].y)
                for (let i = 0; i < pts.length - 1; i++) {
                    const cx = (pts[i].x + pts[i + 1].x) * 0.5
                    ctx.bezierCurveTo(cx, pts[i].y, cx, pts[i + 1].y, pts[i + 1].x, pts[i + 1].y)
                }
                ctx.lineTo(width, pts[pts.length - 1].y)
                ctx.strokeStyle = accentRef
                ctx.lineWidth = 2.0
                ctx.stroke()
            }
        }

        RowLayout {
            Layout.fillWidth: true
            Layout.margins: 14
            Layout.topMargin: 6
            Layout.preferredHeight: 158
            spacing: 4
            opacity: Theme.eqEnabled ? 1.0 : 0.45

            Repeater {
                model: 10
                delegate: ColumnLayout {
                    required property int index
                    readonly property real bandVal: (Theme.eqBands && Theme.eqBands.length === 10) ? Theme.eqBands[index] : 0
                    Layout.fillWidth: true
                    Layout.fillHeight: true
                    spacing: 4

                    Text {
                        Layout.alignment: Qt.AlignHCenter
                        text: (bandVal > 0 ? "+" : "") + bandVal.toFixed(1)
                        font.family: Typography.fontFamily
                        font.pixelSize: 9
                        font.features: ({ "tnum": 1 })
                        color: Theme.systemSecondary
                    }

                    Item {
                        id: eqTrack
                        Layout.fillWidth: true
                        Layout.fillHeight: true

                        Rectangle {
                            anchors.verticalCenter: parent.verticalCenter
                            anchors.horizontalCenter: parent.horizontalCenter
                            width: 14
                            height: 1
                            color: Theme.navigationBorderColor
                        }

                        Rectangle {
                            anchors.horizontalCenter: parent.horizontalCenter
                            anchors.top: parent.top
                            anchors.bottom: parent.bottom
                            anchors.topMargin: 6
                            anchors.bottomMargin: 6
                            width: 4
                            radius: 2
                            color: Theme.systemQuinary

                            Rectangle {
                                readonly property real norm: (bandVal + 12.0) / 24.0
                                readonly property real midY: parent.height * 0.5
                                readonly property real targetY: parent.height * (1.0 - norm)
                                width: parent.width
                                y: Math.min(midY, targetY)
                                height: Math.abs(targetY - midY)
                                radius: 2
                                color: Theme.accentColor
                            }
                        }

                        Rectangle {
                            readonly property real norm: (bandVal + 12.0) / 24.0
                            width: 14
                            height: 14
                            radius: 7
                            anchors.horizontalCenter: parent.horizontalCenter
                            y: 6 + (parent.height - 12 - height) * (1.0 - norm)
                            color: "#ffffff"
                            border.width: 1
                            border.color: Theme.isDark ? "#44ffffff" : "#33000000"
                        }

                        MouseArea {
                            anchors.fill: parent
                            function updateFromY(my) {
                                const usable = Math.max(1, height - 12)
                                const frac = 1.0 - Math.max(0.0, Math.min(1.0, (my - 6) / usable))
                                const db = Math.round((frac * 24.0 - 12.0) * 2.0) / 2.0
                                const copy = Theme.eqBands.slice()
                                copy[index] = db
                                Theme.eqPreset = "Custom"
                                Theme.eqBands = copy
                                if (!Theme.eqEnabled) Theme.eqEnabled = true
                            }
                            onPressed: (m) => updateFromY(m.y)
                            onPositionChanged: (m) => { if (pressed) updateFromY(m.y) }
                            onDoubleClicked: {
                                const copy = Theme.eqBands.slice()
                                copy[index] = 0.0
                                Theme.eqPreset = "Custom"
                                Theme.eqBands = copy
                            }
                        }
                    }

                    Text {
                        Layout.alignment: Qt.AlignHCenter
                        text: eqSection.bandLabels[index]
                        font.family: Typography.fontFamily
                        font.pixelSize: 10
                        font.weight: Font.Medium
                        color: Theme.systemTertiary
                    }
                }
            }
        }

        SettingsRowSep {}

        SettingsButtonRow {
            title: Strings.t("Amuseic.Settings.Eq.ResetFlat")
            buttonText: Strings.t("Reset")
            onTriggered: {
                Theme.eqPreset = "Flat"
                Theme.eqBands = [0, 0, 0, 0, 0, 0, 0, 0, 0, 0]
                Theme.eqPreampDb = 0.0
                Theme.eqSpatializer = 0.0
                Theme.eqBassBoost = 0.0
                Theme.eqClarity = 0.0
                Theme.eqBandQ = 1.41
                Theme.eqBalance = 0.0
                Theme.eqMonoDownmix = false
                Theme.eqSubsonicHpfHz = 0.0
                Theme.eqCrossfeed = 0.0
                Theme.eqBassFreqHz = 85.0
                Theme.eqClarityFreqHz = 3500.0
                Theme.eqAutoPreamp = true
                Theme.eqLimiterEnabled = true
                Theme.eqLimiterCeilingDb = -0.5
            }
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        Layout.topMargin: 4

        SettingsNavRow {
            title: Strings.t("Amuseic.Settings.Eq.ProtectionSection")
            valueText: (Theme.eqPreampDb > 0 ? "+" : "") + Theme.eqPreampDb.toFixed(1) + " dB"
            onTriggered: modal.openSubPage("protection", Strings.t("Amuseic.Settings.Eq.ProtectionSection"))
        }
        SettingsRowSep {}
        SettingsNavRow {
            title: Strings.t("Amuseic.Settings.Eq.ToneFilterSection")
            onTriggered: modal.openSubPage("tone", Strings.t("Amuseic.Settings.Eq.ToneFilterSection"))
        }
        SettingsRowSep {}
        SettingsNavRow {
            title: Strings.t("Amuseic.Settings.Eq.StereoStageSection")
            onTriggered: modal.openSubPage("stereo", Strings.t("Amuseic.Settings.Eq.StereoStageSection"))
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === "protection"
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Eq.AutoPreamp")
            subtitle: Strings.t("Amuseic.Settings.Eq.AutoPreampDesc")
            checked: Theme.eqAutoPreamp
            onToggled: (v) => Theme.eqAutoPreamp = v
        }

        SettingsRowSep {}

        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Eq.TruePeakLimiter")
            subtitle: Strings.t("Amuseic.Settings.Eq.TruePeakLimiterDesc")
            checked: Theme.eqLimiterEnabled
            onToggled: (v) => Theme.eqLimiterEnabled = v
        }

        SettingsRowSep { visible: Theme.eqLimiterEnabled }

        SettingsInlineSliderRow {
            visible: Theme.eqLimiterEnabled
            title: Strings.t("Amuseic.Settings.Eq.LimiterCeiling")
            value: Theme.eqLimiterCeilingDb
            from: -3.0
            to: -0.1
            stepSize: 0.1
            valueText: Theme.eqLimiterCeilingDb.toFixed(1) + " dBFS"
            onMovedValue: (v) => { Theme.eqLimiterCeilingDb = Math.round(v * 10) / 10 }
        }

        SettingsRowSep {}

        SettingsInlineSliderRow {
            title: Strings.t("Amuseic.Settings.Eq.Preamp")
            value: Theme.eqPreampDb
            from: -12
            to: 6
            stepSize: 0.5
            valueText: (Theme.eqPreampDb > 0 ? "+" : "") + Theme.eqPreampDb.toFixed(1) + " dB"
            onMovedValue: (v) => { Theme.eqPreampDb = Math.round(v * 2) / 2; if (!Theme.eqEnabled) Theme.eqEnabled = true }
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === "tone"
        SettingsInlineSliderRow {
            title: Strings.t("Amuseic.Settings.Eq.BandQ")
            value: Theme.eqBandQ
            from: 0.5
            to: 3.5
            stepSize: 0.05
            valueText: Theme.eqBandQ.toFixed(2) + (Theme.eqBandQ < 1.0 ? (" " + Strings.t("Amuseic.Settings.Eq.BandQWide")) : (Theme.eqBandQ > 2.0 ? (" " + Strings.t("Amuseic.Settings.Eq.BandQNarrow")) : ""))
            onMovedValue: (v) => { Theme.eqBandQ = Math.round(v * 20) / 20; if (!Theme.eqEnabled) Theme.eqEnabled = true }
        }

        SettingsRowSep {}

        SettingsInlineSliderRow {
            title: Strings.t("Amuseic.Settings.Eq.BassBoost")
            value: Theme.eqBassBoost
            from: 0
            to: 1
            stepSize: 0.05
            valueText: Math.round(Theme.eqBassBoost * 100) + "%"
            onMovedValue: (v) => { Theme.eqBassBoost = v; if (!Theme.eqEnabled) Theme.eqEnabled = true }
        }

        SettingsRowSep { visible: Theme.eqBassBoost > 0.01 }

        SettingsInlineSliderRow {
            visible: Theme.eqBassBoost > 0.01
            title: Strings.t("Amuseic.Settings.Eq.BassShelfCutoff")
            value: Theme.eqBassFreqHz
            from: 50
            to: 160
            stepSize: 5
            valueText: Math.round(Theme.eqBassFreqHz) + " Hz"
            onMovedValue: (v) => { Theme.eqBassFreqHz = Math.round(v / 5) * 5 }
        }

        SettingsRowSep {}

        SettingsInlineSliderRow {
            title: Strings.t("Amuseic.Settings.Eq.Clarity")
            value: Theme.eqClarity
            from: 0
            to: 1
            stepSize: 0.05
            valueText: Math.round(Theme.eqClarity * 100) + "%"
            onMovedValue: (v) => { Theme.eqClarity = v; if (!Theme.eqEnabled) Theme.eqEnabled = true }
        }

        SettingsRowSep { visible: Theme.eqClarity > 0.01 }

        SettingsInlineSliderRow {
            visible: Theme.eqClarity > 0.01
            title: Strings.t("Amuseic.Settings.Eq.ClarityShelfCutoff")
            value: Theme.eqClarityFreqHz
            from: 2000
            to: 8000
            stepSize: 250
            valueText: (Theme.eqClarityFreqHz / 1000.0).toFixed(2) + " kHz"
            onMovedValue: (v) => { Theme.eqClarityFreqHz = Math.round(v / 250) * 250 }
        }

        SettingsRowSep {}

        SettingsInlineSliderRow {
            title: Strings.t("Amuseic.Settings.Eq.SubsonicHpf")
            value: Theme.eqSubsonicHpfHz
            from: 0
            to: 60
            stepSize: 5
            valueText: Theme.eqSubsonicHpfHz < 15 ? Strings.t("Amuseic.Settings.Eq.Off") : (Math.round(Theme.eqSubsonicHpfHz) + " Hz")
            onMovedValue: (v) => { Theme.eqSubsonicHpfHz = v < 15 ? 0 : Math.round(v / 5) * 5; if (!Theme.eqEnabled && v >= 15) Theme.eqEnabled = true }
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === "stereo"
        SettingsInlineSliderRow {
            title: Strings.t("Amuseic.Settings.Eq.Spatializer")
            value: Theme.eqSpatializer
            from: 0
            to: 1
            stepSize: 0.05
            valueText: Math.round(Theme.eqSpatializer * 100) + "%"
            onMovedValue: (v) => { Theme.eqSpatializer = v; if (!Theme.eqEnabled) Theme.eqEnabled = true }
        }

        SettingsRowSep {}

        SettingsInlineSliderRow {
            title: Strings.t("Amuseic.Settings.Eq.HeadphoneCrossfeed")
            value: Theme.eqCrossfeed
            from: 0
            to: 1
            stepSize: 0.05
            valueText: Math.round(Theme.eqCrossfeed * 100) + "%"
            onMovedValue: (v) => { Theme.eqCrossfeed = v; if (!Theme.eqEnabled) Theme.eqEnabled = true }
        }

        SettingsRowSep {}

        SettingsInlineSliderRow {
            title: Strings.t("Amuseic.Settings.Eq.StereoBalance")
            value: Theme.eqBalance
            from: -1.0
            to: 1.0
            stepSize: 0.05
            valueText: Math.abs(Theme.eqBalance) < 0.03 ? Strings.t("Amuseic.Settings.Eq.BalanceCenter") : (Theme.eqBalance < 0 ? Strings.t("Amuseic.Settings.Eq.BalanceLeft", { pct: Math.round(-Theme.eqBalance * 100) }) : Strings.t("Amuseic.Settings.Eq.BalanceRight", { pct: Math.round(Theme.eqBalance * 100) }))
            onMovedValue: (v) => { Theme.eqBalance = Math.abs(v) < 0.03 ? 0.0 : Math.round(v * 20) / 20; if (!Theme.eqEnabled) Theme.eqEnabled = true }
        }

        SettingsRowSep {}

        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Eq.MonoDownmix")
            subtitle: Strings.t("Amuseic.Settings.Eq.MonoDownmixDesc")
            checked: Theme.eqMonoDownmix
            onToggled: (v) => { Theme.eqMonoDownmix = v; if (v && !Theme.eqEnabled) Theme.eqEnabled = true }
        }

        SettingsRowSep {}

        SettingsButtonRow {
            title: Strings.t("Amuseic.Settings.Eq.ResetEffects")
            subtitle: Strings.t("Amuseic.Settings.Eq.ResetEffectsDesc")
            buttonText: Strings.t("Reset")
            onTriggered: {
                Theme.eqAutoPreamp = true
                Theme.eqLimiterEnabled = true
                Theme.eqLimiterCeilingDb = -0.5
                Theme.eqPreampDb = 0.0
                Theme.eqBandQ = 1.41
                Theme.eqBassBoost = 0.0
                Theme.eqBassFreqHz = 85.0
                Theme.eqClarity = 0.0
                Theme.eqClarityFreqHz = 3500.0
                Theme.eqSubsonicHpfHz = 0.0
                Theme.eqSpatializer = 0.0
                Theme.eqCrossfeed = 0.0
                Theme.eqBalance = 0.0
                Theme.eqMonoDownmix = false
            }
        }
    }
}
