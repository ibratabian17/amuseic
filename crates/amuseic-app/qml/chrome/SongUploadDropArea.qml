import QtQuick
import "../singletons"

// Takes song files dropped on the Songs page.
DropArea {
    id: root
    signal songsDropped(var urls)

    function holdsFiles(urls) {
        return urls.length > 0 && urls.every(url => String(url).startsWith("file:"))
    }

    onEntered: (drag) => { drag.accepted = holdsFiles(drag.urls) }
    onDropped: (drop) => {
        if (!holdsFiles(drop.urls)) return
        drop.accept(Qt.CopyAction)
        root.songsDropped(drop.urls)
    }

    Rectangle {
        anchors.fill: parent
        anchors.margins: 12
        visible: root.containsDrag
        radius: Theme.radiusLg
        color: Theme.isDark ? "#d9242428" : "#e8f2f2f5"
        border.width: 2
        border.color: Theme.accentColor

        Text {
            anchors.centerIn: parent
            width: parent.width - 48
            horizontalAlignment: Text.AlignHCenter
            wrapMode: Text.WordWrap
            text: Strings.t("Amuseic.SongUpload.Drop")
            font.family: Typography.fontFamily
            font.pixelSize: Typography.title3Size
            font.weight: Font.DemiBold
            color: Theme.systemPrimary
        }
    }
}
