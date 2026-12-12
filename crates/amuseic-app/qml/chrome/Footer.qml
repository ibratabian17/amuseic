import QtQuick
import QtQuick.Layouts
import "../singletons"

// @slot Footer
Rectangle {
    id: root
    property int gutter: 40
    property int leftInset: 0
    property string ambientBgColor: ""
    property bool ambientIsDark: false
    property string currentStorefront: "us"
    signal localeSwitcherRequested()

    readonly property string currentRegionName: {
        const sf = (currentStorefront || "us").toLowerCase()
        if (sf === "id") return "Indonesia (English)"
        if (sf === "gb") return "United Kingdom"
        if (sf === "jp") return "日本"
        if (sf === "de") return "Deutschland"
        if (sf === "fr") return "France (Français)"
        if (sf === "ca") return "Canada (English)"
        if (sf === "au") return "Australia"
        if (sf === "kr") return "대한민국"
        if (sf === "br") return "Brasil"
        return "United States"
    }

    readonly property bool hasAmbientBg: ambientBgColor.length > 0
    // @style-prop Footer color
    readonly property color fgPrimary: hasAmbientBg ? (ambientIsDark ? "#ebffffff" : "#e0000000") : Theme.systemPrimary
    // @style-prop "Footer > .secondary" color
    readonly property color fgSecondary: hasAmbientBg ? (ambientIsDark ? "#a3ffffff" : "#8f000000") : Theme.systemSecondary
    readonly property color fgTertiary: hasAmbientBg ? (ambientIsDark ? "#66ffffff" : "#7a000000") : Theme.systemTertiary

    // @style-prop Footer background
    color: hasAmbientBg
        ? (ambientIsDark ? Qt.darker(ambientBgColor, 1.15) : ambientBgColor)
        : (Theme.isDark ? "#191919" : "#fbfbfb")
    implicitHeight: footerCol.implicitHeight + 14 + 90

    MouseArea {
        anchors.fill: parent
        acceptedButtons: Qt.AllButtons
        hoverEnabled: true
    }

    ColumnLayout {
        id: footerCol
        anchors.left: parent.left
        anchors.right: parent.right
        anchors.top: parent.top
        anchors.leftMargin: root.leftInset + root.gutter
        anchors.rightMargin: root.gutter
        anchors.topMargin: 14
        spacing: 6

        RowLayout {
            Layout.fillWidth: true
            spacing: 8

            Text {
                text: root.currentRegionName
                font.family: Typography.fontFamily
                font.pixelSize: 11
                font.weight: Font.Medium
                font.underline: localeMouse.containsMouse
                color: localeMouse.containsMouse ? root.fgPrimary : root.fgSecondary

                MouseArea {
                    id: localeMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: root.localeSwitcherRequested()
                }
            }

            Text {
                text: "|"
                font.family: Typography.fontFamily
                font.pixelSize: 11
                color: root.fgTertiary
            }

            Text {
                text: Strings.t("Amuseic.Footer.ChangeRegion")
                font.family: Typography.fontFamily
                font.pixelSize: 11
                font.underline: changeLocaleMouse.containsMouse
                color: changeLocaleMouse.containsMouse ? root.fgPrimary : root.fgSecondary

                MouseArea {
                    id: changeLocaleMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: root.localeSwitcherRequested()
                }
            }

            Item { Layout.fillWidth: true }
        }

        // @style "Footer > .copyright"
        Text {
            Layout.fillWidth: true
            text: Strings.t("Amuseic.Footer.Copyright")
            font.family: Typography.fontFamily
            font.pixelSize: 11
            color: root.fgTertiary
        }

        Flow {
            Layout.fillWidth: true
            spacing: 8

            Repeater {
                model: [
                    { label: Strings.t("ASE.Web.Music.Shared.Footer.TermsOfUse.Text"), url: "https://www.apple.com/legal/internet-services/" },
                    { label: Strings.t("ASE.Web.Music.Footer.PrivacyPolicy.Text"), url: "https://www.apple.com/legal/privacy/data/en/apple-music/" },
                    { label: Strings.t("ASE.Web.Music.Shared.Footer.CookiePolicy.Text"), url: "https://www.apple.com/legal/privacy/en-ww/cookies/" },
                    { label: Strings.t("ASE.Web.Music.Footer.GetHelp.Text"), url: "https://support.apple.com/music" },
                    { label: Strings.t("ASE.Web.Music.Footer.Feedback.Text"), url: "https://www.apple.com/feedback/apple-music.html" }
                ]
                delegate: Row {
                    required property var modelData
                    required property int index
                    spacing: 8

                    Text {
                        visible: index > 0
                        text: "|"
                        font.family: Typography.fontFamily
                        font.pixelSize: 11
                        color: root.fgTertiary
                    }

                    // @style "Footer > .link" hover=legalMouse.containsMouse
                    Text {
                        text: modelData.label
                        font.family: Typography.fontFamily
                        font.pixelSize: 11
                        font.underline: legalMouse.containsMouse
                        color: legalMouse.containsMouse ? root.fgPrimary : root.fgSecondary

                        MouseArea {
                            id: legalMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: Qt.openUrlExternally(modelData.url)
                        }
                    }
                }
            }
        }
    }
}
