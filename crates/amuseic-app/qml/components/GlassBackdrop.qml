import QtQuick
import com.amuseic.rhi 1.0
import "../singletons"

Item {
    id: root
    clip: true

    property Item sourceItem: null
    property rect sourceRect: Qt.rect(0, 0, 1, 1)
    property bool live: true
    property real blurStrength: Theme.effectiveGlassBlurStrength
    property real saturation: Theme.effectiveGlassSaturation
    property real downscale: 1.0
    property int iterations: 4
    property real cornerRadius: 0.0

    readonly property bool blurActive: root.blurStrength > 0.001
    readonly property bool windowActive: Window.window !== null && Window.window.visible && Window.window.visibility !== Window.Minimized
    readonly property bool activeCapture: root.visible && root.blurActive && root.live && root.windowActive && root.sourceItem !== null && root.width > 0 && root.height > 0
    readonly property bool directLayerSource: root.sourceItem !== null && root.sourceItem.layer.enabled
    readonly property bool needsFallbackCapture: root.activeCapture && !root.directLayerSource
    readonly property real captureDpr: (Window.window && Window.window.devicePixelRatio > 0) ? Math.min(2.0, Window.window.devicePixelRatio) : 1.0
    readonly property int captureWidth: Math.max(16, (Math.round(root.width * captureDpr) + 15) & ~15)
    readonly property int captureHeight: Math.max(16, (Math.round(root.height * captureDpr) + 15) & ~15)

    ShaderEffectSource {
        id: captureSource
        width: 1
        height: 1
        visible: root.needsFallbackCapture
        opacity: 0.001
        smooth: true
        mipmap: false
        sourceItem: root.needsFallbackCapture ? root.sourceItem : null
        sourceRect: root.sourceRect
        live: root.needsFallbackCapture
        textureSize: Qt.size(root.captureWidth, root.captureHeight)
    }

    DualKawaseRhiBackdrop {
        id: kawaseRhi
        anchors.fill: parent
        visible: root.visible && root.blurActive && root.sourceItem !== null
        textureSource: root.directLayerSource ? root.sourceItem : captureSource
        sourceRect: root.directLayerSource ? root.sourceRect : Qt.rect(0, 0, 0, 0)
        blurStrength: root.blurStrength
        saturation: root.saturation
        iterations: root.iterations
        cornerRadius: root.cornerRadius
    }
}
