import QtQuick
import "../../qml/components"

// The lyrics drawer in miniature: `drawer` blurs the page, and layered buttons blur `drawer`.
Item {
    id: root
    width: 500
    height: 400
    property real edgeY: 0

    Item {
        id: page
        anchors.fill: parent
        clip: true
        layer.enabled: true
        Rectangle { anchors.fill: parent; color: "white" }
        Rectangle { y: root.edgeY - height; width: 500; height: 400; color: "black" }
    }

    GlassBackdrop {
        width: 80
        height: parent.height
        sourceItem: page
        sourceRect: Qt.rect(0, 0, width, height)
        blurStrength: 0.3
        saturation: 1
    }

    Item {
        id: drawer
        x: 250
        width: 250
        height: parent.height
        GlassBackdrop {
            anchors.fill: parent
            sourceItem: page
            sourceRect: Qt.rect(drawer.x, 0, width, height)
            blurStrength: 0.3
            saturation: 1
        }
    }

    // Qt refreshes layers in hash order. One button shows the bug in about 40% of launches, eight in most.
    Repeater {
        model: 8
        Item {
            x: 460
            y: index * 50
            width: 40
            height: 40
            layer.enabled: true
            GlassBackdrop {
                anchors.fill: parent
                sourceItem: drawer
                sourceRect: Qt.rect(210, parent.y, 40, 40)
                iterations: 3
            }
        }
    }
}
