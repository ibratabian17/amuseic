import QtQuick
import "../singletons"

// @slot Spinner running=root.running
Item {
    id: root
    property bool running: true
    // @style-prop Spinner color
    property color color: Theme.systemSecondary
    property int spokeCount: 12
    property int duration: 800
    property real phase: 0

    implicitWidth: 24
    implicitHeight: 24
    opacity: running ? 1 : 0

    NumberAnimation on phase {
        from: 0
        to: root.spokeCount
        duration: root.duration
        loops: Animation.Infinite
        running: root.running && root.visible && !Theme.reducedMotion
    }

    Item {
        id: wheel
        readonly property real side: Math.min(root.width, root.height)
        readonly property real spokeWidth: Math.max(1.8, side * 0.115)
        readonly property real spokeLength: Math.max(4.0, side * 0.28)
        anchors.centerIn: parent
        width: side
        height: side

        Repeater {
            model: root.spokeCount

            Item {
                required property int index
                anchors.fill: parent
                rotation: index * (360 / root.spokeCount)

                Rectangle {
                    anchors.horizontalCenter: parent.horizontalCenter
                    anchors.top: parent.top
                    width: wheel.spokeWidth
                    height: wheel.spokeLength
                    radius: width / 2
                    antialiasing: true
                    color: root.color
                    opacity: {
                        const dist = ((root.phase - parent.index) % root.spokeCount + root.spokeCount) % root.spokeCount
                        const t = 1.0 - dist / root.spokeCount
                        return 0.16 + 0.84 * t * t
                    }
                }
            }
        }
    }
}
