import QtQuick
import "../singletons"

// @slot FrostedPillBackdrop variant=root.variant hovered=root.hovered pressed=root.pressed
Item {
    id: root
    property Item sourceItem: null
    property real radius: Math.min(width, height) * 0.5
    // "darkPlatter" = Apple .play-button--platter-dark / .more-button--platter-dark
    // "thinMaterial" = Apple .shelf-grid-nav__arrow (light/dark theme thin material)
    property string variant: "darkPlatter"
    property bool hovered: false
    property bool pressed: false
    property real blurRadius: 60.0
    property real saturation: {
        if (root.variant === "thinMaterial") {
            if (root.pressed) return 2.0
            return Theme.isDark ? 1.8 : 1.9
        }
        if (Theme.isDark) return 1.8
        return root.hovered ? 1.9 : 1.6
    }
    property color tintColor: {
        if (root.variant === "thinMaterial") {
            if (Theme.increasedContrast) {
                if (Theme.isDark) return root.pressed ? "#ff141414" : "#ff0a0a0a"
                return root.pressed ? "#ffe6e6e6" : "#ffdcdcdc"
            }
            if (root.blurDisabled) {
                return root.pressed ? Theme.systemQuaternary : Theme.glassMaterialBackground
            }
            if (Theme.isDark) return root.pressed ? "#99282828" : "#80282828"
            return root.pressed ? "#99f6f6f6" : "#7af6f6f6"
        }
        if (Theme.increasedContrast) {
            return root.hovered ? "#ff0a0a0a" : "#ff000000"
        }
        if (root.blurDisabled) {
            return root.hovered ? Theme.systemQuaternary : Theme.glassMaterialBackground
        }
        return root.hovered ? "#80282828" : "#66282828"
    }
    property color pageBgColor: Theme.pageBg
    property color borderColor: "transparent"
    property int borderWidth: 0
    property bool active: root.visible

    readonly property bool blurDisabled: Theme.effectiveGlassBlurStrength <= 0.001
    readonly property bool windowActive: Window.window !== null && Window.window.visible && Window.window.visibility !== Window.Minimized
    readonly property bool liveCapture: root.active
        && root.visible
        && !root.blurDisabled
        && root.windowActive
        && root.sourceItem !== null
        && !Theme.increasedContrast
        && root.width > 0
        && root.height > 0

    // Reading position/size of root, its immediate ancestors, and sourceItem
    // ensures captureGeom re-evaluates once Loader/anchor layout settles
    // (mapToItem alone does not create reactive QML property dependencies).
    readonly property var captureGeom: {
        if (!root.liveCapture) {
            return { rect: Qt.rect(0, 0, 1, 1), cx: 0.5, cy: 0.5 }
        }
        const _rx = root.x + root.y + root.width + root.height
        const p1 = root.parent
        const _p1 = p1 ? (p1.x + p1.y + p1.width + p1.height) : 0
        const p2 = p1 ? p1.parent : null
        const _p2 = p2 ? (p2.x + p2.y + p2.width + p2.height) : 0
        const sw = root.sourceItem.width
        const sh = root.sourceItem.height
        const _s = root.sourceItem.x + root.sourceItem.y + _rx + _p1 + _p2
        if (sw <= 0 || sh <= 0 || isNaN(_s)) {
            return { rect: Qt.rect(0, 0, 1, 1), cx: 0.5, cy: 0.5 }
        }
        const pt = root.mapToItem(root.sourceItem, 0, 0)
        const pad = Math.max(0, root.blurRadius)
        const x0 = Math.max(0, pt.x - pad)
        const y0 = Math.max(0, pt.y - pad)
        const x1 = Math.min(sw, pt.x + root.width + pad)
        const y1 = Math.min(sh, pt.y + root.height + pad)
        const rw = Math.max(1, x1 - x0)
        const rh = Math.max(1, y1 - y0)
        const btnCx = pt.x + root.width * 0.5
        const btnCy = pt.y + root.height * 0.5
        const uCx = Math.max(0.0, Math.min(1.0, (btnCx - x0) / rw))
        const uCy = Math.max(0.0, Math.min(1.0, (btnCy - y0) / rh))
        return { rect: Qt.rect(x0, y0, rw, rh), cx: uCx, cy: uCy }
    }

    Loader {
        id: frostedEffectLoader
        anchors.fill: parent
        active: root.liveCapture
        visible: active
        sourceComponent: frostedEffectComp
    }

    Component {
        id: frostedEffectComp
        Item {
            anchors.fill: parent

            ShaderEffectSource {
                id: pillSource
                anchors.fill: parent
                visible: false
                smooth: true
                mipmap: false
                sourceItem: root.liveCapture ? root.sourceItem : null
                sourceRect: root.captureGeom.rect
                live: root.liveCapture
                textureSize: Qt.size(16, 16)
            }

            ShaderEffect {
                anchors.fill: parent
                visible: root.liveCapture
                property variant source: pillSource
                property size uSize: Qt.size(width, height)
                property point uCenter: Qt.point(root.captureGeom.cx, root.captureGeom.cy)
                property color uPageBg: root.pageBgColor
                property real uRadius: root.radius
                property real uSaturation: root.saturation
                fragmentShader: "qrc:/shaders/frosted_pill.frag.qsb"
            }
        }
    }

    Rectangle {
        anchors.fill: parent
        radius: root.radius
        color: root.tintColor
        border.width: root.borderWidth
        border.color: root.borderColor
        Behavior on color { ColorAnimation { duration: 100 } }
    }
}
