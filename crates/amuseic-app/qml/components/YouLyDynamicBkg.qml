import QtQuick
import com.amuseic.rhi 1.0

// @slot YouLyDynamicBkg artworkUrl=root.artworkUrl playing=root.playing
Item {
    id: root

    property url artworkSource: ""
    property url artworkUrl: ""
    property bool active: true
    property bool playing: false
    property bool lightweight: false
    property bool reducedMotion: !active

    property real blackScrim: 0.5
    property real whiteScrim: 0.1
    property real brightness: 1.0
    property real contrast: 1.0
    property real saturate: 1.0
    property real hueRotate: 0.0
    property real blurScale: 1.0
    property bool pinchEnabled: true
    property real pinchStrength: 1.0
    property real meshWarpTimeScale: 1.0
    property int presetIndex: -1

    function setAudioEnergy(e0, e1, e2, e3) {
        rhiBkg.setAudioEnergy(e0, e1, e2, e3);
    }

    YouLyRhiBkg {
        id: rhiBkg
        anchors.fill: parent
        artworkUrl: root.artworkSource.toString().length > 0 ? root.artworkSource : root.artworkUrl
        playing: root.playing
        lightweight: root.lightweight
        reducedMotion: root.reducedMotion
        blackScrim: root.blackScrim
        whiteScrim: root.whiteScrim
        brightness: root.brightness
        contrast: root.contrast
        saturate: root.saturate
        hueRotate: root.hueRotate
        blurScale: root.blurScale
        pinchEnabled: root.pinchEnabled
        pinchStrength: root.pinchStrength
        meshWarpTimeScale: root.meshWarpTimeScale
        presetIndex: root.presetIndex
    }
}
