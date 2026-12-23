import QtQuick

// Builds its overlay closed on first use, so the opening animation still runs in full.
// Keeps it afterwards: drafts and scroll positions must survive a close.
Loader {
    readonly property bool isOpen: item !== null && item.isOpen === true
    readonly property bool shown: item !== null && item.visible
    // For overlays opened by a flag instead of open().
    property bool openWhen: false

    anchors.fill: parent
    z: item ? item.z : 0
    active: false

    onOpenWhenChanged: if (openWhen) build().isOpen = Qt.binding(() => openWhen)

    function build() {
        active = true
        return item
    }

    function open(section) { build().open(section) }

    function close() { if (item) item.close() }
}
