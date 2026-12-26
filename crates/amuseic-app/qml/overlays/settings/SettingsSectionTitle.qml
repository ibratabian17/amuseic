import QtQuick
import QtQuick.Layouts
import "../../singletons"

// @style "SettingsModal > .section-title" kind=text
Text {
    property real topGap: 0
    font.family: Typography.fontFamily
    font.pixelSize: 11
    font.weight: Font.DemiBold
    font.letterSpacing: 0.4
    font.capitalization: Font.AllUppercase
    color: Theme.systemTertiary
    Layout.leftMargin: 4
    Layout.topMargin: topGap
    Layout.bottomMargin: 2
}
