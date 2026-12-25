import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import QtQuick.Window
import QtMultimedia
import "../singletons"
import "../components"

Window {
    id: root
    objectName: "amuseicVideoPlayerWindow"
    property var playerBridge: null
    property var appBridge: null
    readonly property alias mediaPosMs: videoMedia.position
    readonly property alias mediaHasVideo: videoMedia.hasVideo
    readonly property alias mediaErrorStr: videoMedia.errorString

    readonly property bool activeVideo: playerBridge ? (playerBridge.is_video && (playerBridge.video_url.length > 0 || playerBridge.is_loading) && !playerBridge.cast_connected) : false
    readonly property string windowChromeMode: appBridge ? appBridge.window_chrome_mode() : (Qt.platform.os === "osx" ? "macos" : "native")
    readonly property bool isMac: Qt.platform.os === "osx"
    readonly property bool isMacChrome: windowChromeMode === "macos"
    readonly property bool isWindowsExpandedChrome: windowChromeMode === "windows-expanded"
    readonly property bool isLinuxCsdChrome: windowChromeMode === "linux-csd"
    readonly property bool isNativeChrome: windowChromeMode === "native"
    readonly property bool hasNativeTrafficLights: isMacChrome && !miniMode && !isWindowFullscreen
    readonly property bool hasRightWindowControls: (isWindowsExpandedChrome || isLinuxCsdChrome) && !miniMode && !isWindowFullscreen
    readonly property bool hasSystemCloseControl: (isMacChrome || isWindowsExpandedChrome || isLinuxCsdChrome || isNativeChrome) && !miniMode && !isWindowFullscreen
    readonly property int topRightWindowInset: isWindowsExpandedChrome ? 142 : (isLinuxCsdChrome ? 116 : 0)
    readonly property bool amuseicForceDarkChrome: true

    property bool hudVisible: true
    property bool ccMenuOpen: false
    property bool audioMenuOpen: false
    property int selectedSubtitleIndex: -1
    property int selectedAudioTrackIndex: 0
    property bool isWindowFullscreen: false
    property bool miniMode: false
    property int pendingSeekMs: -1
    property bool isScrubbing: false
    property real scrubFraction: 0.0
    property real hoverScrubFraction: -1.0
    property real _lastSeekEpochMs: 0
    property real _lastProgressSyncMs: 0
    property real _lastPointerX: -1
    property real _lastPointerY: -1

    property bool _hasNormalGeom: false
    property bool _savedNormalMaximized: false
    property int _savedNormalW: 960
    property int _savedNormalH: 540
    property int _savedNormalX: -1
    property int _savedNormalY: -1

    property bool _hasMiniGeom: false
    property int _savedMiniW: 400
    property int _savedMiniH: 225
    property int _savedMiniX: -1
    property int _savedMiniY: -1
    property real _appliedAspectRatio: 0.0
    property bool _preferFullscreen: false
    property bool _restoringWindowState: false
    property bool _stateLoadedFromTheme: false

    readonly property real videoAspectRatio: {
        if (videoSurface.sourceRect.width > 0 && videoSurface.sourceRect.height > 0) {
            return videoSurface.sourceRect.width / videoSurface.sourceRect.height
        }
        const res = videoMedia.metaData ? videoMedia.metaData.value(MediaMetaData.Resolution) : null
        if (res && res.width > 0 && res.height > 0) {
            return res.width / res.height
        }
        return 16.0 / 9.0
    }
    readonly property bool pointerOverTrafficLights: root.hasNativeTrafficLights && pointerTracker.hovered && pointerTracker.point.position.x <= 96 && pointerTracker.point.position.y <= 44
    readonly property bool anyMenuOpen: ccMenuOpen || audioMenuOpen

    readonly property real displayFraction: {
        if (root.isScrubbing) return Math.max(0, Math.min(1, root.scrubFraction))
        if (videoMedia.duration > 0) return Math.max(0, Math.min(1, videoMedia.position / videoMedia.duration))
        return 0
    }
    readonly property real displayPosMs: {
        if (root.isScrubbing && videoMedia.duration > 0) {
            return Math.round(root.displayFraction * videoMedia.duration)
        }
        return videoMedia.position
    }

    visible: root.activeVideo
    color: root.miniMode ? "transparent" : "#000000"
    width: 960
    height: 540
    minimumWidth: miniMode ? 300 : 480
    minimumHeight: Math.max(miniMode ? 120 : 200, Math.round(minimumWidth / Math.max(0.5, Math.min(3.5, videoAspectRatio))))
    flags: miniMode
        ? (Qt.Window | Qt.FramelessWindowHint | Qt.WindowStaysOnTopHint)
        : (isWindowsExpandedChrome
            ? (Qt.Window | Qt.ExpandedClientAreaHint | Qt.NoTitleBarBackgroundHint
               | Qt.CustomizeWindowHint | Qt.WindowMinimizeButtonHint
               | Qt.WindowMaximizeButtonHint | Qt.WindowCloseButtonHint)
            : (isLinuxCsdChrome ? (Qt.Window | Qt.FramelessWindowHint) : Qt.Window))
    title: {
        if (!playerBridge) return "AMuseic Video"
        const t = playerBridge.track_title || ""
        const a = playerBridge.track_artist || ""
        if (t.length > 0 && a.length > 0) return t + " \u2014 " + a
        return t.length > 0 ? t : "AMuseic Video"
    }

    function syncVideoWindowState() {
        if (!root.appBridge || !root.activeVideo) return
        const fs = root.isWindowFullscreen || root.visibility === Window.FullScreen
        root.appBridge.configure_video_window(fs ? 0 : root.videoAspectRatio, root.hudVisible)
    }

    function syncWindowChrome() {
        if (!root.appBridge) return
        Qt.callLater(function() {
            if (root.appBridge && root.activeVideo) {
                root.appBridge.configure_window()
                root.syncVideoWindowState()
            }
        })
        macosChromeTimer.restart()
    }

    function fittedSizeForRatio(baseW, ratio, maxW, maxH, minW) {
        const r = Math.max(0.5, Math.min(3.5, ratio > 0.1 ? ratio : (16.0 / 9.0)))
        let w = Math.max(minW, Math.round(baseW))
        let h = Math.max(120, Math.round(w / r))
        if (maxW > 0 && w > maxW) {
            w = Math.max(minW, Math.round(maxW))
            h = Math.max(120, Math.round(w / r))
        }
        if (maxH > 0 && h > maxH) {
            h = Math.max(120, Math.round(maxH))
            w = Math.max(minW, Math.round(h * r))
        }
        return { w: w, h: h }
    }

    function fitWindowToAspectRatio(ratio) {
        if (!root.activeVideo || root.isWindowFullscreen || root.visibility === Window.FullScreen) return
        if (root.visibility === Window.Maximized) return
        const availW = Screen.desktopAvailableWidth > 0 ? Screen.desktopAvailableWidth : 1440
        const availH = Screen.desktopAvailableHeight > 0 ? Screen.desktopAvailableHeight : 900
        const minW = root.miniMode ? 300 : 480
        const maxW = root.miniMode ? Math.min(640, availW * 0.5) : (availW - 48)
        const maxH = root.miniMode ? Math.min(480, availH * 0.5) : (availH - 64)
        const curW = root.width >= minW ? root.width : (root.miniMode ? 400 : Math.min(1080, availW * 0.78))
        const prevCx = root.x + root.width * 0.5
        const prevCy = root.y + root.height * 0.5
        const sz = root.fittedSizeForRatio(curW, ratio, maxW, maxH, minW)
        root._appliedAspectRatio = ratio
        root.width = sz.w
        root.height = sz.h
        if (root.x >= 0 && root.y >= 0) {
            root.x = Math.max(12, Math.min(availW - sz.w - 12, Math.round(prevCx - sz.w * 0.5)))
            root.y = Math.max(28, Math.min(availH - sz.h - 12, Math.round(prevCy - sz.h * 0.5)))
        }
    }

    onHudVisibleChanged: root.syncVideoWindowState()
    onIsWindowFullscreenChanged: root.syncVideoWindowState()
    onMiniModeChanged: root.syncVideoWindowState()
    onXChanged: root.scheduleGeometrySave()
    onYChanged: root.scheduleGeometrySave()
    onWidthChanged: root.scheduleGeometrySave()
    onHeightChanged: root.scheduleGeometrySave()
    onVideoAspectRatioChanged: {
        if (!root.activeVideo) return
        if (Math.abs(root.videoAspectRatio - root._appliedAspectRatio) > 0.01) {
            root.fitWindowToAspectRatio(root.videoAspectRatio)
        }
        root.syncVideoWindowState()
    }

    function scheduleGeometrySave() {
        if (!root.visible || !root.activeVideo || root._restoringWindowState) return
        geomSaveTimer.restart()
    }

    function loadSavedWindowState() {
        const raw = String(Theme.videoWindowStateJson || "").trim()
        if (raw.length === 0) return
        try {
            const st = JSON.parse(raw)
            if (!st || typeof st !== "object") return
            if (st.normal && typeof st.normal === "object" && st.normal.has) {
                if (typeof st.normal.w === "number" && st.normal.w >= 480) root._savedNormalW = Math.round(st.normal.w)
                if (typeof st.normal.h === "number" && st.normal.h >= 200) root._savedNormalH = Math.round(st.normal.h)
                if (typeof st.normal.x === "number") root._savedNormalX = Math.round(st.normal.x)
                if (typeof st.normal.y === "number") root._savedNormalY = Math.round(st.normal.y)
                root._savedNormalMaximized = !!st.normal.max
                root._hasNormalGeom = true
            }
            if (st.mini && typeof st.mini === "object" && st.mini.has) {
                if (typeof st.mini.w === "number" && st.mini.w >= 300) root._savedMiniW = Math.round(st.mini.w)
                if (typeof st.mini.h === "number" && st.mini.h >= 120) root._savedMiniH = Math.round(st.mini.h)
                if (typeof st.mini.x === "number") root._savedMiniX = Math.round(st.mini.x)
                if (typeof st.mini.y === "number") root._savedMiniY = Math.round(st.mini.y)
                root._hasMiniGeom = true
            }
            if (st.mode === "mini") {
                root.miniMode = true
                root._preferFullscreen = false
            } else if (st.mode === "fullscreen") {
                root.miniMode = false
                root._preferFullscreen = true
            } else if (st.mode === "normal") {
                root.miniMode = false
                root._preferFullscreen = false
            }
            root._stateLoadedFromTheme = true
        } catch (e) {
        }
    }

    function persistWindowState() {
        const mode = root.miniMode ? "mini" : (root._preferFullscreen ? "fullscreen" : "normal")
        const payload = {
            mode: mode,
            normal: {
                has: root._hasNormalGeom,
                w: root._savedNormalW,
                h: root._savedNormalH,
                x: root._savedNormalX,
                y: root._savedNormalY,
                max: root._savedNormalMaximized
            },
            mini: {
                has: root._hasMiniGeom,
                w: root._savedMiniW,
                h: root._savedMiniH,
                x: root._savedMiniX,
                y: root._savedMiniY
            }
        }
        const encoded = JSON.stringify(payload)
        if (Theme.videoWindowStateJson !== encoded) {
            Theme.videoWindowStateJson = encoded
        }
        root._stateLoadedFromTheme = true
    }

    function saveCurrentGeometry() {
        if (!root.visible && !root.activeVideo) return
        if (root.miniMode) {
            if (root.width >= 300 && root.height >= 120) {
                root._savedMiniW = root.width
                root._savedMiniH = root.height
                root._savedMiniX = root.x
                root._savedMiniY = root.y
                root._hasMiniGeom = true
            }
        } else if (!root.isWindowFullscreen && root.visibility !== Window.FullScreen) {
            const isMax = (root.visibility === Window.Maximized)
            root._savedNormalMaximized = isMax
            if (!isMax && root.width >= 480 && root.height >= 200) {
                root._savedNormalW = root.width
                root._savedNormalH = root.height
                root._savedNormalX = root.x
                root._savedNormalY = root.y
            }
            root._hasNormalGeom = true
        }
    }

    function applyMiniGeometry() {
        const availW = Screen.desktopAvailableWidth > 0 ? Screen.desktopAvailableWidth : 1440
        const availH = Screen.desktopAvailableHeight > 0 ? Screen.desktopAvailableHeight : 900
        const baseW = root._hasMiniGeom ? Math.max(300, root._savedMiniW) : 400
        const sz = root.fittedSizeForRatio(baseW, root.videoAspectRatio, Math.min(640, availW * 0.5), Math.min(480, availH * 0.5), 300)
        const targetW = sz.w
        const targetH = sz.h
        let targetX = -1
        let targetY = -1
        if (root._hasMiniGeom) {
            targetX = root._savedMiniX
            targetY = root._savedMiniY
        } else if (Screen.desktopAvailableWidth > 0 && Screen.desktopAvailableHeight > 0) {
            targetX = Math.max(20, Screen.desktopAvailableWidth - targetW - 24)
            targetY = Math.max(40, Screen.desktopAvailableHeight - targetH - 24)
        }
        root._appliedAspectRatio = root.videoAspectRatio
        root.width = targetW
        root.height = targetH
        if (targetX >= 0 && targetY >= 0) {
            root.x = targetX
            root.y = targetY
        }
        Qt.callLater(function() {
            if (root.activeVideo && root.miniMode) {
                root.width = targetW
                root.height = targetH
                if (targetX >= 0 && targetY >= 0) {
                    root.x = targetX
                    root.y = targetY
                }
                root.syncVideoWindowState()
            }
        })
    }

    function applyNormalGeometry() {
        if (root._hasNormalGeom && root._savedNormalMaximized) {
            Qt.callLater(function() {
                if (root.activeVideo && !root.miniMode && !root.isWindowFullscreen) {
                    root.showMaximized()
                    root.syncWindowChrome()
                }
            })
            return
        }
        const availW = Screen.desktopAvailableWidth > 0 ? Screen.desktopAvailableWidth : 1440
        const availH = Screen.desktopAvailableHeight > 0 ? Screen.desktopAvailableHeight : 900
        const baseW = root._hasNormalGeom ? Math.max(480, root._savedNormalW) : Math.min(1080, Math.round(availW * 0.78))
        const sz = root.fittedSizeForRatio(baseW, root.videoAspectRatio, availW - 48, availH - 64, 480)
        const targetW = sz.w
        const targetH = sz.h
        const targetX = (root._hasNormalGeom && root._savedNormalX >= 0) ? root._savedNormalX : Math.max(24, Math.round((availW - targetW) * 0.5))
        const targetY = (root._hasNormalGeom && root._savedNormalY >= 0) ? root._savedNormalY : Math.max(36, Math.round((availH - targetH) * 0.5))
        root._appliedAspectRatio = root.videoAspectRatio
        root.showNormal()
        root.width = targetW
        root.height = targetH
        root.x = targetX
        root.y = targetY
        Qt.callLater(function() {
            if (root.activeVideo && !root.miniMode && !root.isWindowFullscreen) {
                root.width = targetW
                root.height = targetH
                root.x = targetX
                root.y = targetY
                root.syncWindowChrome()
            }
        })
    }

    function toggleFullscreen() {
        if (root.miniMode) {
            root.setMiniMode(false)
        }
        if (root.isWindowFullscreen || root.visibility === Window.FullScreen) {
            root._preferFullscreen = false
            root.isWindowFullscreen = false
            if (root.isMac) {
                root.showNormal()
                fsExitSnapTimer.restart()
            } else {
                root.applyNormalGeometry()
            }
        } else {
            root.saveCurrentGeometry()
            root._preferFullscreen = true
            root.showFullScreen()
            root.isWindowFullscreen = true
        }
        root.persistWindowState()
        root.syncWindowChrome()
        root.revealHud()
    }

    function setMiniMode(enable) {
        if (root.miniMode === enable) return
        root.saveCurrentGeometry()
        if (enable) {
            root._preferFullscreen = false
            if (root.isWindowFullscreen || root.visibility === Window.FullScreen || root.visibility === Window.Maximized) {
                root._restoringWindowState = true
                root.showNormal()
                root.isWindowFullscreen = false
                root._restoringWindowState = false
            }
            root.ccMenuOpen = false
            root.audioMenuOpen = false
            root.miniMode = true
            root.applyMiniGeometry()
        } else {
            root.miniMode = false
            root.applyNormalGeometry()
        }
        root.persistWindowState()
        root.syncWindowChrome()
        root.raise()
        root.requestActivate()
        root.revealHud()
    }

    function applySeek(frac, forceNow) {
        if (!videoMedia.seekable || videoMedia.duration <= 0) return
        const clamped = Math.max(0, Math.min(1, frac))
        const now = Date.now()
        if (forceNow || (now - root._lastSeekEpochMs) >= 70) {
            root._lastSeekEpochMs = now
            const targetMs = Math.round(clamped * videoMedia.duration)
            videoMedia.position = targetMs
            if (playerBridge) {
                playerBridge.sync_video_progress(targetMs, videoMedia.duration)
            }
        }
    }

    Connections {
        target: Theme
        function onVideoWindowStateJsonChanged() {
            if (!root._stateLoadedFromTheme && !root.activeVideo) {
                root.loadSavedWindowState()
            }
        }
    }

    Connections {
        target: root.playerBridge
        function onIs_playingChanged() {
            if (!root.activeVideo || !root.playerBridge) return
            if (root.playerBridge.is_playing) {
                if (videoMedia.playbackState !== MediaPlayer.PlayingState) {
                    videoMedia.play()
                }
            } else {
                if (videoMedia.playbackState === MediaPlayer.PlayingState) {
                    videoMedia.pause()
                }
            }
            root.revealHud()
        }
        function onVideo_urlChanged() {
            if (!root.activeVideo) return
            root.ccMenuOpen = false
            root.audioMenuOpen = false
            root.selectedAudioTrackIndex = 0
            root.applySubtitleSelection(root.resolvePreferredSubtitleIndex())
            root.revealHud()
        }
        function onVideo_seek_requested(positionMs) {
            if (!root.activeVideo) {
                root.pendingSeekMs = Math.max(0, positionMs)
                return
            }
            if (videoMedia.mediaStatus !== MediaPlayer.LoadedMedia && videoMedia.mediaStatus !== MediaPlayer.BufferedMedia) {
                root.pendingSeekMs = Math.max(0, positionMs)
                return
            }
            const clamped = Math.max(0, videoMedia.duration > 0 ? Math.min(videoMedia.duration, positionMs) : positionMs)
            root.pendingSeekMs = -1
            videoMedia.position = clamped
            root.revealHud()
        }
    }

    onVisibleChanged: {
        if (visible && root.activeVideo) {
            root.syncWindowChrome()
        }
    }

    onVisibilityChanged: {
        const wasFs = root.isWindowFullscreen
        const fs = (root.visibility === Window.FullScreen)
        if (root.isWindowFullscreen !== fs) {
            root.isWindowFullscreen = fs
        }
        if (root.activeVideo && !root._restoringWindowState) {
            if (!root.miniMode) {
                root._preferFullscreen = fs
                if (!fs) {
                    root.saveCurrentGeometry()
                }
                root.persistWindowState()
            }
            root.syncWindowChrome()
            if (wasFs && !fs && !root.miniMode) {
                fsExitSnapTimer.restart()
            }
        }
    }

    onClosing: (close) => {
        root.saveCurrentGeometry()
        root.persistWindowState()
        videoMedia.stop()
        if (root.isWindowFullscreen || root.visibility === Window.FullScreen) {
            root._restoringWindowState = true
            root.showNormal()
            root.isWindowFullscreen = false
            root._restoringWindowState = false
        }
        if (playerBridge) playerBridge.close_video()
    }

    readonly property var parsedSubtitleTracks: {
        if (!playerBridge || !playerBridge.video_subtitles_json) return []
        try {
            const parsed = JSON.parse(playerBridge.video_subtitles_json)
            return Array.isArray(parsed) ? parsed : []
        } catch (e) {
            return []
        }
    }

    readonly property bool usingNativeSubtitles: parsedSubtitleTracks.length === 0 && (videoMedia.subtitleTracks || []).length > 0

    readonly property var subtitleTracks: {
        if (parsedSubtitleTracks.length > 0) return parsedSubtitleTracks
        const nativeTracks = videoMedia.subtitleTracks || []
        const out = []
        for (let i = 0; i < nativeTracks.length; i++) {
            const t = nativeTracks[i]
            const titleVal = (t && t.stringValue) ? t.stringValue(MediaMetaData.Title) : ""
            const langVal = (t && t.stringValue) ? t.stringValue(MediaMetaData.Language) : ""
            out.push({
                name: titleVal || langVal || Strings.t("Amuseic.Video.TrackNumber", { index: i + 1 }),
                language: langVal || "",
                cues: []
            })
        }
        return out
    }

    readonly property var parsedAudioTracks: {
        if (!playerBridge || !playerBridge.video_audio_tracks_json) return []
        try {
            const parsed = JSON.parse(playerBridge.video_audio_tracks_json)
            return Array.isArray(parsed) ? parsed : []
        } catch (e) {
            return []
        }
    }

    readonly property var availableAudioTracks: {
        const result = []
        const hlsTracks = root.parsedAudioTracks
        const mediaTracks = videoMedia.audioTracks || []
        const count = Math.max(hlsTracks.length, mediaTracks.length)
        for (let i = 0; i < count; i++) {
            const h = i < hlsTracks.length ? hlsTracks[i] : null
            const m = i < mediaTracks.length ? mediaTracks[i] : null
            let name = h && h.name ? String(h.name) : ""
            let language = h && h.language ? String(h.language) : ""
            const channels = h && h.channels ? String(h.channels) : ""
            if (!name && m) {
                const titleVal = m.stringValue ? m.stringValue(MediaMetaData.Title) : ""
                const langVal = m.stringValue ? m.stringValue(MediaMetaData.Language) : ""
                if (titleVal && titleVal.length > 0) name = titleVal
                else if (langVal && langVal.length > 0) name = langVal
                if (!language && langVal && langVal.length > 0) language = langVal
            }
            if (!name) {
                name = (count <= 1)
                    ? Strings.t("Amuseic.Video.DefaultAudio")
                    : Strings.t("Amuseic.Video.TrackNumber", { index: i + 1 })
            }
            result.push({
                index: i,
                name: name,
                language: language,
                channels: channels,
                badge: root.formatAudioChannels(channels),
                isDefault: h ? !!h.is_default : (i === 0)
            })
        }
        if (result.length === 0) {
            result.push({
                index: 0,
                name: Strings.t("Amuseic.Video.DefaultAudio"),
                language: "",
                channels: "",
                badge: "",
                isDefault: true
            })
        }
        return result
    }

    function formatAudioChannels(ch) {
        const raw = String(ch || "").trim().toUpperCase()
        if (!raw) return ""
        if (raw.indexOf("JOC") >= 0 || raw.indexOf("16") === 0) {
            return Strings.t("Amuseic.Settings.Audio.DolbyAtmos")
        }
        if (raw.indexOf("8") === 0) return "7.1"
        if (raw.indexOf("6") === 0) return "5.1"
        if (raw === "2" || raw.indexOf("2/") === 0) {
            return Strings.t("Amuseic.Video.Stereo")
        }
        return ""
    }

    function resolvePreferredSubtitleIndex() {
        const tracks = root.subtitleTracks
        if (!Array.isArray(tracks) || tracks.length === 0) return -1
        const pref = String(Theme.videoCcLanguage || "").trim().toLowerCase()
        if (pref.length === 0 || pref === "off") return -1
        for (let i = 0; i < tracks.length; i++) {
            const lang = String(tracks[i].language || "").trim().toLowerCase()
            const name = String(tracks[i].name || "").trim().toLowerCase()
            if (lang === pref || name === pref || (lang.length >= 2 && pref.length >= 2 && lang.slice(0, 2) === pref.slice(0, 2))) {
                return i
            }
        }
        return -1
    }

    function applySubtitleSelection(idx) {
        if (idx < 0 || idx >= root.subtitleTracks.length) {
            root.selectedSubtitleIndex = -1
            videoMedia.activeSubtitleTrack = -1
        } else {
            root.selectedSubtitleIndex = idx
            videoMedia.activeSubtitleTrack = root.usingNativeSubtitles ? idx : -1
        }
    }

    function selectSubtitleTrack(idx) {
        applySubtitleSelection(idx)
        if (idx < 0 || idx >= root.subtitleTracks.length) {
            Theme.videoCcLanguage = "off"
        } else {
            const t = root.subtitleTracks[idx]
            Theme.videoCcLanguage = (t.language && t.language.length > 0) ? t.language : (t.name || "en")
        }
        Theme.saveSettings()
        root.ccMenuOpen = false
        root.revealHud()
    }

    function selectAudioTrack(idx) {
        const tracks = root.availableAudioTracks
        if (idx < 0 || idx >= tracks.length) return
        root.selectedAudioTrackIndex = idx
        if (videoMedia.audioTracks && idx < videoMedia.audioTracks.length) {
            videoMedia.activeAudioTrack = idx
        }
        root.audioMenuOpen = false
        root.revealHud()
    }

    onSubtitleTracksChanged: {
        if (root.activeVideo) {
            applySubtitleSelection(resolvePreferredSubtitleIndex())
        } else {
            applySubtitleSelection(-1)
        }
    }

    onParsedAudioTracksChanged: {
        if (root.activeVideo) {
            selectedAudioTrackIndex = (videoMedia.activeAudioTrack >= 0) ? videoMedia.activeAudioTrack : 0
        } else {
            selectedAudioTrackIndex = 0
        }
    }

    readonly property string activeCueText: {
        if (root.usingNativeSubtitles) return ""
        if (selectedSubtitleIndex < 0 || selectedSubtitleIndex >= subtitleTracks.length) return ""
        const cues = subtitleTracks[selectedSubtitleIndex].cues || []
        const pos = videoMedia.position
        for (let i = 0; i < cues.length; i++) {
            if (pos >= cues[i].start_ms && pos <= cues[i].end_ms) {
                return cues[i].text || ""
            }
        }
        return ""
    }

    function formatClock(ms) {
        const s = Math.max(0, Math.floor((ms || 0) / 1000))
        const h = Math.floor(s / 3600)
        const m = Math.floor((s % 3600) / 60)
        const sec = s % 60
        if (h > 0) {
            return h + ":" + (m < 10 ? "0" : "") + m + ":" + (sec < 10 ? "0" : "") + sec
        }
        return m + ":" + (sec < 10 ? "0" : "") + sec
    }

    function revealHud() {
        hudVisible = true
        if (videoMedia.playbackState === MediaPlayer.PlayingState
            && !root.anyMenuOpen
            && !root.isScrubbing
            && !root.pointerOverTrafficLights
            && !scrubMouse.containsMouse
            && !volSliderMouse.pressed) {
            hudHideTimer.restart()
        } else {
            hudHideTimer.stop()
        }
    }

    property bool _lastActiveVideo: false

    Component.onCompleted: {
        root.loadSavedWindowState()
        if (root.activeVideo) root.handleActiveVideoChanged()
    }

    onActiveVideoChanged: root.handleActiveVideoChanged()

    function handleActiveVideoChanged() {
        if (root._lastActiveVideo === root.activeVideo) return
        root._lastActiveVideo = root.activeVideo
        if (root.activeVideo) {
            if (!root._stateLoadedFromTheme) {
                root.loadSavedWindowState()
            }
            if (playerBridge && root.pendingSeekMs < 0 && playerBridge.position_ms > 500) {
                root.pendingSeekMs = playerBridge.position_ms
            }
            applySubtitleSelection(resolvePreferredSubtitleIndex())
            selectedAudioTrackIndex = 0
            ccMenuOpen = false
            audioMenuOpen = false
            isScrubbing = false
            _lastPointerX = -1
            _lastPointerY = -1
            hudVisible = true
            hudHideTimer.restart()
            root._restoringWindowState = true
            if (root.miniMode) {
                root.applyMiniGeometry()
            } else if (root._preferFullscreen) {
                root.applyNormalGeometry()
                root.isWindowFullscreen = true
                Qt.callLater(function() {
                    if (root.activeVideo && !root.miniMode && root._preferFullscreen) {
                        root.showFullScreen()
                        root.syncWindowChrome()
                    }
                })
            } else {
                root.applyNormalGeometry()
            }
            restoreGuardTimer.restart()
            syncWindowChrome()
            Qt.callLater(function() {
                if (root.activeVideo) {
                    root.raise()
                    root.requestActivate()
                }
            })
        } else {
            geomSaveTimer.stop()
            root.saveCurrentGeometry()
            root.persistWindowState()
            hudHideTimer.stop()
            macosChromeTimer.stop()
            fsExitSnapTimer.stop()
            restoreGuardTimer.stop()
            ccMenuOpen = false
            audioMenuOpen = false
            applySubtitleSelection(-1)
            selectedAudioTrackIndex = 0
            isScrubbing = false
            videoMedia.stop()
            if (isWindowFullscreen || root.visibility === Window.FullScreen) {
                root._restoringWindowState = true
                root.showNormal()
                isWindowFullscreen = false
                root._restoringWindowState = false
            }
        }
    }

    Timer {
        id: geomSaveTimer
        interval: 250
        repeat: false
        onTriggered: {
            if (root.visible && root.activeVideo && !root._restoringWindowState) {
                root.saveCurrentGeometry()
                root.persistWindowState()
            }
        }
    }

    Timer {
        id: restoreGuardTimer
        interval: 350
        repeat: false
        onTriggered: {
            root._restoringWindowState = false
        }
    }

    Timer {
        id: macosChromeTimer
        interval: 80
        repeat: false
        onTriggered: {
            if (root.appBridge && root.activeVideo) {
                root.appBridge.configure_window()
                root.syncVideoWindowState()
            }
        }
    }

    Timer {
        id: fsExitSnapTimer
        interval: 140
        repeat: false
        onTriggered: {
            if (!root.activeVideo || root.miniMode) return
            if (root.isWindowFullscreen || root.visibility === Window.FullScreen) return
            root.fitWindowToAspectRatio(root.videoAspectRatio)
            root.syncVideoWindowState()
        }
    }

    Shortcut {
        sequence: "Space"
        enabled: root.activeVideo
        onActivated: {
            if (videoMedia.playbackState === MediaPlayer.PlayingState) videoMedia.pause()
            else videoMedia.play()
            root.revealHud()
        }
    }
    Shortcut {
        sequence: "Left"
        enabled: root.activeVideo
        onActivated: {
            videoMedia.position = Math.max(0, videoMedia.position - 10000)
            root.revealHud()
        }
    }
    Shortcut {
        sequence: "Right"
        enabled: root.activeVideo
        onActivated: {
            const dur = videoMedia.duration > 0 ? videoMedia.duration : (videoMedia.position + 10000)
            videoMedia.position = Math.min(dur, videoMedia.position + 10000)
            root.revealHud()
        }
    }
    Shortcut {
        sequence: "F"
        enabled: root.activeVideo
        onActivated: root.toggleFullscreen()
    }
    Shortcut {
        sequence: "P"
        enabled: root.activeVideo
        onActivated: root.setMiniMode(!root.miniMode)
    }
    Shortcut {
        sequence: "M"
        enabled: root.activeVideo
        onActivated: {
            if (playerBridge) playerBridge.toggle_mute()
            root.revealHud()
        }
    }
    Shortcut {
        sequence: "C"
        enabled: root.activeVideo
        onActivated: {
            if (root.subtitleTracks.length === 0) return
            if (root.selectedSubtitleIndex >= 0) {
                root.selectSubtitleTrack(-1)
            } else {
                root.selectSubtitleTrack(0)
            }
        }
    }
    Shortcut {
        sequence: "Escape"
        enabled: root.activeVideo
        onActivated: {
            if (root.anyMenuOpen) {
                root.ccMenuOpen = false
                root.audioMenuOpen = false
                root.revealHud()
            } else if (root.isWindowFullscreen || root.visibility === Window.FullScreen) {
                root._preferFullscreen = false
                root.isWindowFullscreen = false
                if (root.isMac) {
                    root.showNormal()
                    fsExitSnapTimer.restart()
                } else {
                    root.applyNormalGeometry()
                }
                root.persistWindowState()
                root.syncWindowChrome()
                root.revealHud()
            } else if (root.miniMode) {
                root.setMiniMode(false)
            } else {
                root.saveCurrentGeometry()
                root.persistWindowState()
                videoMedia.stop()
                if (playerBridge) playerBridge.close_video()
            }
        }
    }

    Timer {
        id: hudHideTimer
        interval: 2800
        repeat: false
        onTriggered: {
            if (root.activeVideo
                && videoMedia.playbackState === MediaPlayer.PlayingState
                && !root.anyMenuOpen
                && !root.isScrubbing
                && !root.pointerOverTrafficLights
                && !scrubMouse.containsMouse
                && !volSliderMouse.pressed) {
                root.hudVisible = false
            }
        }
    }

    // @slot VideoPlayer playerBridge=root.playerBridge
    Rectangle {
        id: viewport
        anchors.fill: parent
        // @style-prop VideoPlayer borderRadius
        radius: root.miniMode ? 16 : 0
        color: "#000000"
        clip: true

        MediaDevices {
            id: mediaDevices
        }

        MediaPlayer {
            id: videoMedia
            source: (root.activeVideo && playerBridge && playerBridge.video_url.length > 0) ? playerBridge.video_url : ""
            autoPlay: true
            audioOutput: AudioOutput {
                device: mediaDevices.defaultAudioOutput
                volume: playerBridge ? ((playerBridge.is_muted || playerBridge.cast_connected) ? 0.0 : playerBridge.volume) : 0.8
            }
            videoOutput: videoSurface
            onErrorOccurred: (err, errStr) => console.warn("[amuseic-video] MediaPlayer error:", err, errStr, "src=", source)
            onActiveAudioTrackChanged: {
                if (activeAudioTrack >= 0) {
                    root.selectedAudioTrackIndex = activeAudioTrack
                }
            }
            onMediaStatusChanged: {
                if (mediaStatus === MediaPlayer.EndOfMedia && playerBridge) {
                    playerBridge.report_video_ended()
                } else if (mediaStatus === MediaPlayer.LoadedMedia || mediaStatus === MediaPlayer.BufferedMedia) {
                    if (activeAudioTrack >= 0) {
                        root.selectedAudioTrackIndex = activeAudioTrack
                    }
                    const desiredSub = root.selectedSubtitleIndex >= 0
                        ? root.selectedSubtitleIndex
                        : root.resolvePreferredSubtitleIndex()
                    root.applySubtitleSelection(desiredSub)
                    if (root.pendingSeekMs >= 0) {
                        const target = videoMedia.duration > 0
                            ? Math.min(videoMedia.duration, root.pendingSeekMs)
                            : root.pendingSeekMs
                        root.pendingSeekMs = -1
                        videoMedia.position = Math.max(0, target)
                    }
                    if (playbackState === MediaPlayer.PlayingState) {
                        hudHideTimer.restart()
                    }
                }
            }
            onPositionChanged: {
                if (!root.activeVideo || !playerBridge || root.isScrubbing) return
                const now = Date.now()
                if ((now - root._lastProgressSyncMs) >= 200) {
                    root._lastProgressSyncMs = now
                    playerBridge.sync_video_progress(position, duration)
                }
            }
            onDurationChanged: {
                if (root.activeVideo && playerBridge && duration > 0) {
                    playerBridge.sync_video_progress(position, duration)
                }
            }
            onPlaybackStateChanged: {
                if (root.activeVideo && playerBridge && playbackState !== MediaPlayer.StoppedState) {
                    playerBridge.sync_video_playing(playbackState === MediaPlayer.PlayingState)
                }
                if (playbackState !== MediaPlayer.PlayingState) {
                    root.hudVisible = true
                    hudHideTimer.stop()
                } else if (!root.anyMenuOpen && !root.isScrubbing && !volSliderMouse.pressed) {
                    hudHideTimer.restart()
                }
            }
            Component.onDestruction: {
                stop()
                source = ""
            }
        }

        Item {
            id: videoBackdropSource
            anchors.fill: parent

            Rectangle {
                anchors.fill: parent
                color: "#000000"
            }

            VideoOutput {
                id: videoSurface
                anchors.fill: parent
                fillMode: VideoOutput.PreserveAspectFit
            }
        }

        HoverHandler {
            id: pointerTracker
            enabled: root.activeVideo
            cursorShape: root.hudVisible ? Qt.ArrowCursor : Qt.BlankCursor
            onPointChanged: {
                const p = pointerTracker.point.position
                if (root._lastPointerX < 0 || Math.abs(p.x - root._lastPointerX) > 2 || Math.abs(p.y - root._lastPointerY) > 2) {
                    root._lastPointerX = p.x
                    root._lastPointerY = p.y
                    root.revealHud()
                }
            }
        }

        Item {
            id: surfaceArea
            anchors.fill: parent

            DragHandler {
                enabled: root.miniMode && !root.isScrubbing && !scrubMouse.containsMouse && !volSliderMouse.containsMouse
                target: null
                onActiveChanged: if (active) root.startSystemMove()
            }

            MouseArea {
                anchors.fill: parent
                acceptedButtons: Qt.LeftButton
                cursorShape: root.hudVisible ? Qt.ArrowCursor : Qt.BlankCursor
                onClicked: {
                    if (root.anyMenuOpen) {
                        root.ccMenuOpen = false
                        root.audioMenuOpen = false
                        root.revealHud()
                        return
                    }
                    if (videoMedia.playbackState === MediaPlayer.PlayingState) {
                        videoMedia.pause()
                    } else {
                        videoMedia.play()
                    }
                    root.revealHud()
                }
                onDoubleClicked: {
                    if (root.miniMode) {
                        root.setMiniMode(false)
                    } else {
                        root.toggleFullscreen()
                    }
                }
            }
        }

        Item {
            id: topDragStrip
            visible: !root.miniMode && !root.isWindowFullscreen
            anchors.top: parent.top
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.rightMargin: root.hasRightWindowControls ? root.topRightWindowInset : 0
            height: 44

            DragHandler {
                enabled: topDragStrip.visible
                target: null
                onActiveChanged: if (active) root.startSystemMove()
            }

            TapHandler {
                enabled: topDragStrip.visible && root.isLinuxCsdChrome
                onDoubleTapped: {
                    if (root.visibility === Window.Maximized) root.showNormal()
                    else root.showMaximized()
                }
            }
        }

        // Cinematic subtitles overlay
        Rectangle {
            id: subtitleOverlay
            readonly property int padH: root.miniMode ? 18 : 34
            readonly property int padV: root.miniMode ? 10 : 16
            visible: root.activeCueText.length > 0
            z: 30
            anchors.horizontalCenter: parent.horizontalCenter
            anchors.bottom: parent.bottom
            anchors.bottomMargin: root.miniMode
                ? (root.hudVisible ? 52 : 12)
                : (root.hudVisible ? 140 : 38)
            Behavior on anchors.bottomMargin { NumberAnimation { duration: 220; easing.type: Easing.OutCubic } }
            width: Math.min(viewport.width * 0.84, subtitleMeasure.implicitWidth + padH)
            height: subtitleLabel.implicitHeight + padV
            radius: root.miniMode ? 8 : 10
            color: "#d608080a"

            Text {
                id: subtitleMeasure
                visible: false
                text: root.activeCueText
                textFormat: Text.PlainText
                font.family: Typography.fontFamily
                font.pixelSize: root.miniMode ? 12 : 22
                font.weight: Font.Medium
            }

            Text {
                id: subtitleLabel
                anchors.centerIn: parent
                width: Math.max(0, subtitleOverlay.width - subtitleOverlay.padH)
                text: root.activeCueText
                textFormat: Text.PlainText
                horizontalAlignment: Text.AlignHCenter
                wrapMode: Text.WordWrap
                font.family: Typography.fontFamily
                font.pixelSize: root.miniMode ? 12 : 22
                font.weight: Font.Medium
                color: "#ffffff"
            }
        }

        // Subtle top vignette + minimal corner buttons
        Rectangle {
            id: topHud
            z: 20
            anchors.top: parent.top
            anchors.left: parent.left
            anchors.right: parent.right
            height: root.miniMode ? 48 : 84
            opacity: root.hudVisible ? 1.0 : 0.0
            visible: opacity > 0.01
            enabled: root.hudVisible
            Behavior on opacity { NumberAnimation { duration: 200; easing.type: Easing.OutCubic } }
            gradient: Gradient {
                GradientStop { position: 0.0; color: "#a6000000" }
                GradientStop { position: 1.0; color: "#00000000" }
            }

            RowLayout {
                anchors.top: parent.top
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.topMargin: root.miniMode ? 10 : ((root.hasNativeTrafficLights || root.hasRightWindowControls) ? 10 : 18)
                anchors.leftMargin: root.miniMode ? 10 : (root.hasNativeTrafficLights ? 80 : 24)
                anchors.rightMargin: root.miniMode ? 10 : (root.hasRightWindowControls ? (root.topRightWindowInset + 10) : 24)
                spacing: 10

                Item {
                    visible: !root.hasSystemCloseControl
                    Layout.preferredWidth: root.miniMode ? 28 : 34
                    Layout.preferredHeight: root.miniMode ? 28 : 34

                    FrostedPillBackdrop {
                        anchors.fill: parent
                        sourceItem: videoBackdropSource
                        pageBgColor: "#000000"
                        variant: "darkPlatter"
                        radius: width * 0.5
                        hovered: exitBtnMouse.containsMouse
                        pressed: exitBtnMouse.pressed
                        borderWidth: 1
                        borderColor: "#26ffffff"
                        active: root.hudVisible && parent.visible
                    }

                    SvgIcon {
                        anchors.centerIn: parent
                        width: root.miniMode ? 10 : 12
                        height: root.miniMode ? 10 : 12
                        iconWidth: width
                        iconHeight: height
                        source: "qrc:/icons/ui/close.svg"
                        iconColor: "#ffffff"
                    }

                    MouseArea {
                        id: exitBtnMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        preventStealing: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: {
                            root.saveCurrentGeometry()
                            root.persistWindowState()
                            videoMedia.stop()
                            if (root.isWindowFullscreen || root.visibility === Window.FullScreen) {
                                root._restoringWindowState = true
                                root.showNormal()
                                root.isWindowFullscreen = false
                                root._restoringWindowState = false
                            }
                            if (playerBridge) playerBridge.close_video()
                        }
                    }
                }

                Item { Layout.fillWidth: true }

                // PiP / Mini-player toggle
                Item {
                    Layout.preferredWidth: root.miniMode ? 28 : 34
                    Layout.preferredHeight: root.miniMode ? 28 : 34

                    FrostedPillBackdrop {
                        anchors.fill: parent
                        sourceItem: videoBackdropSource
                        pageBgColor: "#000000"
                        variant: "darkPlatter"
                        radius: width * 0.5
                        hovered: miniBtnMouse.containsMouse
                        pressed: miniBtnMouse.pressed
                        borderWidth: 1
                        borderColor: "#26ffffff"
                        active: root.hudVisible
                    }

                    SvgIcon {
                        anchors.centerIn: parent
                        width: root.miniMode ? 12 : 14
                        height: root.miniMode ? 12 : 14
                        iconWidth: width
                        iconHeight: height
                        source: root.miniMode ? "qrc:/icons/player/expand.svg" : "qrc:/icons/player/miniplayer.svg"
                        iconColor: "#ffffff"
                    }

                    MouseArea {
                        id: miniBtnMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        preventStealing: true
                        cursorShape: Qt.PointingHandCursor
                        onClicked: root.setMiniMode(!root.miniMode)
                    }
                }
            }
        }

        // Apple TV+ / Infuse Center Stage Transport Controls (full mode)
        Row {
            id: centerStageControls
            z: 20
            anchors.centerIn: parent
            spacing: 22
            visible: !root.miniMode && opacity > 0.01
            opacity: (!root.miniMode && root.hudVisible) ? 1.0 : 0.0
            enabled: !root.miniMode && root.hudVisible
            Behavior on opacity { NumberAnimation { duration: 190; easing.type: Easing.OutCubic } }

            // Previous track
            Item {
                width: 40
                height: 40
                anchors.verticalCenter: parent.verticalCenter
                scale: prevBtnMouse.pressed ? 0.90 : 1.0
                Behavior on scale { NumberAnimation { duration: 100 } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: videoBackdropSource
                    pageBgColor: "#000000"
                    variant: "darkPlatter"
                    radius: 20
                    hovered: prevBtnMouse.containsMouse
                    pressed: prevBtnMouse.pressed
                    borderWidth: 1
                    borderColor: "#24ffffff"
                    tintColor: "#80121215"
                    active: centerStageControls.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 15
                    height: 15
                    iconWidth: 15
                    iconHeight: 15
                    source: "qrc:/icons/player/previous.svg"
                    iconColor: "#e6ffffff"
                }

                MouseArea {
                    id: prevBtnMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (playerBridge) playerBridge.previous_track()
                        root.revealHud()
                    }
                }
            }

            // Seek -10s
            Item {
                width: 48
                height: 48
                anchors.verticalCenter: parent.verticalCenter
                scale: back10Mouse.pressed ? 0.90 : 1.0
                Behavior on scale { NumberAnimation { duration: 100 } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: videoBackdropSource
                    pageBgColor: "#000000"
                    variant: "darkPlatter"
                    radius: 24
                    hovered: back10Mouse.containsMouse
                    pressed: back10Mouse.pressed
                    borderWidth: 1
                    borderColor: "#29ffffff"
                    tintColor: "#8c121215"
                    active: centerStageControls.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 22
                    height: 22
                    iconWidth: 22
                    iconHeight: 22
                    source: "qrc:/icons/player/seek-back-10.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    id: back10Mouse
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        videoMedia.position = Math.max(0, videoMedia.position - 10000)
                        root.revealHud()
                    }
                }
            }

            // Hero Play / Pause
            Item {
                width: 68
                height: 68
                anchors.verticalCenter: parent.verticalCenter
                scale: playBtnMouse.pressed ? 0.92 : (playBtnMouse.containsMouse ? 1.04 : 1.0)
                Behavior on scale { NumberAnimation { duration: 110; easing.type: Easing.OutCubic } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: videoBackdropSource
                    pageBgColor: "#000000"
                    variant: "darkPlatter"
                    radius: 34
                    hovered: playBtnMouse.containsMouse
                    pressed: playBtnMouse.pressed
                    borderWidth: 1
                    borderColor: "#38ffffff"
                    tintColor: "#a6141418"
                    active: centerStageControls.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    anchors.horizontalCenterOffset: videoMedia.playbackState === MediaPlayer.PlayingState ? 0 : 2
                    width: 28
                    height: 28
                    iconWidth: 28
                    iconHeight: 28
                    source: videoMedia.playbackState === MediaPlayer.PlayingState ? "qrc:/icons/player/pause.svg" : "qrc:/icons/player/play.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    id: playBtnMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (videoMedia.playbackState === MediaPlayer.PlayingState) videoMedia.pause()
                        else videoMedia.play()
                        root.revealHud()
                    }
                }
            }

            // Seek +10s
            Item {
                width: 48
                height: 48
                anchors.verticalCenter: parent.verticalCenter
                scale: fwd10Mouse.pressed ? 0.90 : 1.0
                Behavior on scale { NumberAnimation { duration: 100 } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: videoBackdropSource
                    pageBgColor: "#000000"
                    variant: "darkPlatter"
                    radius: 24
                    hovered: fwd10Mouse.containsMouse
                    pressed: fwd10Mouse.pressed
                    borderWidth: 1
                    borderColor: "#29ffffff"
                    tintColor: "#8c121215"
                    active: centerStageControls.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 22
                    height: 22
                    iconWidth: 22
                    iconHeight: 22
                    source: "qrc:/icons/player/seek-forward-10.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    id: fwd10Mouse
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        const dur = videoMedia.duration > 0 ? videoMedia.duration : (videoMedia.position + 10000)
                        videoMedia.position = Math.min(dur, videoMedia.position + 10000)
                        root.revealHud()
                    }
                }
            }

            // Next track
            Item {
                width: 40
                height: 40
                anchors.verticalCenter: parent.verticalCenter
                scale: nextBtnMouse.pressed ? 0.90 : 1.0
                Behavior on scale { NumberAnimation { duration: 100 } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: videoBackdropSource
                    pageBgColor: "#000000"
                    variant: "darkPlatter"
                    radius: 20
                    hovered: nextBtnMouse.containsMouse
                    pressed: nextBtnMouse.pressed
                    borderWidth: 1
                    borderColor: "#24ffffff"
                    tintColor: "#80121215"
                    active: centerStageControls.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 15
                    height: 15
                    iconWidth: 15
                    iconHeight: 15
                    source: "qrc:/icons/player/next.svg"
                    iconColor: "#e6ffffff"
                }

                MouseArea {
                    id: nextBtnMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (playerBridge) playerBridge.next_track()
                        root.revealHud()
                    }
                }
            }
        }

        // Mini-mode center transport controls
        Row {
            id: miniCenterControls
            z: 20
            anchors.centerIn: parent
            spacing: 16
            opacity: (root.miniMode && root.hudVisible) ? 1.0 : 0.0
            visible: root.miniMode && opacity > 0.01
            enabled: root.miniMode && root.hudVisible
            Behavior on opacity { NumberAnimation { duration: 180; easing.type: Easing.OutCubic } }

            Item {
                width: 32
                height: 32
                anchors.verticalCenter: parent.verticalCenter
                scale: miniPrevMouse.pressed ? 0.92 : 1.0
                Behavior on scale { NumberAnimation { duration: 100 } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: videoBackdropSource
                    pageBgColor: "#000000"
                    variant: "darkPlatter"
                    radius: 16
                    hovered: miniPrevMouse.containsMouse
                    pressed: miniPrevMouse.pressed
                    borderWidth: 1
                    borderColor: "#2effffff"
                    active: miniCenterControls.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 14
                    height: 14
                    iconWidth: 14
                    iconHeight: 14
                    source: "qrc:/icons/player/previous.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    id: miniPrevMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (playerBridge) playerBridge.previous_track()
                        root.revealHud()
                    }
                }
            }

            Item {
                width: 44
                height: 44
                anchors.verticalCenter: parent.verticalCenter
                scale: miniPlayMouse.pressed ? 0.92 : 1.0
                Behavior on scale { NumberAnimation { duration: 100 } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: videoBackdropSource
                    pageBgColor: "#000000"
                    variant: "darkPlatter"
                    radius: 22
                    hovered: miniPlayMouse.containsMouse
                    pressed: miniPlayMouse.pressed
                    borderWidth: 1
                    borderColor: "#38ffffff"
                    active: miniCenterControls.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 18
                    height: 18
                    iconWidth: 18
                    iconHeight: 18
                    source: videoMedia.playbackState === MediaPlayer.PlayingState ? "qrc:/icons/player/pause.svg" : "qrc:/icons/player/play.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    id: miniPlayMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (videoMedia.playbackState === MediaPlayer.PlayingState) videoMedia.pause()
                        else videoMedia.play()
                        root.revealHud()
                    }
                }
            }

            Item {
                width: 32
                height: 32
                anchors.verticalCenter: parent.verticalCenter
                scale: miniNextMouse.pressed ? 0.92 : 1.0
                Behavior on scale { NumberAnimation { duration: 100 } }

                FrostedPillBackdrop {
                    anchors.fill: parent
                    sourceItem: videoBackdropSource
                    pageBgColor: "#000000"
                    variant: "darkPlatter"
                    radius: 16
                    hovered: miniNextMouse.containsMouse
                    pressed: miniNextMouse.pressed
                    borderWidth: 1
                    borderColor: "#2effffff"
                    active: miniCenterControls.visible
                }

                SvgIcon {
                    anchors.centerIn: parent
                    width: 14
                    height: 14
                    iconWidth: 14
                    iconHeight: 14
                    source: "qrc:/icons/player/next.svg"
                    iconColor: "#ffffff"
                }

                MouseArea {
                    id: miniNextMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    cursorShape: Qt.PointingHandCursor
                    onClicked: {
                        if (playerBridge) playerBridge.next_track()
                        root.revealHud()
                    }
                }
            }
        }

        // Mini-mode bottom slim scrubber
        Rectangle {
            id: miniBottomBar
            z: 20
            visible: root.miniMode && opacity > 0.01
            opacity: (root.miniMode && root.hudVisible) ? 1.0 : 0.0
            enabled: root.miniMode && root.hudVisible
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.bottom: parent.bottom
            height: 34
            Behavior on opacity { NumberAnimation { duration: 180; easing.type: Easing.OutCubic } }
            gradient: Gradient {
                GradientStop { position: 0.0; color: "#00000000" }
                GradientStop { position: 1.0; color: "#b8000000" }
            }

            Item {
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.bottom: parent.bottom
                anchors.leftMargin: 12
                anchors.rightMargin: 12
                anchors.bottomMargin: 8
                height: 16

                Rectangle {
                    anchors.verticalCenter: parent.verticalCenter
                    anchors.left: parent.left
                    anchors.right: parent.right
                    height: miniScrubMouse.containsMouse || root.isScrubbing ? 5 : 3
                    radius: height * 0.5
                    color: "#4dffffff"
                    Behavior on height { NumberAnimation { duration: 120 } }

                    Rectangle {
                        width: parent.width * root.displayFraction
                        height: parent.height
                        radius: parent.radius
                        color: "#ffffff"
                    }
                }

                MouseArea {
                    id: miniScrubMouse
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    cursorShape: Qt.PointingHandCursor
                    onPressed: (mouse) => {
                        root.isScrubbing = true
                        root.scrubFraction = Math.max(0, Math.min(1, mouse.x / Math.max(1, width)))
                        root.applySeek(root.scrubFraction, true)
                        root.revealHud()
                    }
                    onPositionChanged: (mouse) => {
                        if (!pressed) return
                        root.scrubFraction = Math.max(0, Math.min(1, mouse.x / Math.max(1, width)))
                        root.applySeek(root.scrubFraction, false)
                    }
                    onReleased: (mouse) => {
                        root.scrubFraction = Math.max(0, Math.min(1, mouse.x / Math.max(1, width)))
                        root.applySeek(root.scrubFraction, true)
                        root.isScrubbing = false
                        root.revealHud()
                    }
                }
            }
        }

        // Click-outside dismiss catcher for Audio & CC popovers
        MouseArea {
            id: menuDismissCatcher
            z: 40
            anchors.fill: parent
            visible: root.anyMenuOpen && !root.miniMode
            onClicked: {
                root.ccMenuOpen = false
                root.audioMenuOpen = false
                root.revealHud()
            }
        }

        // Audio Track Switcher Popover
        Item {
            id: audioMenuContainer
            z: 45
            visible: root.audioMenuOpen && root.hudVisible && !root.miniMode
            width: 248
            height: Math.min(268, audioMenuHeader.implicitHeight + audioMenuCol.implicitHeight + 28)
            x: Math.max(16, viewport.width - width - 68)
            y: Math.max(16, bottomHud.y + bottomHud.height - 118 - height)

            FrostedPillBackdrop {
                anchors.fill: parent
                sourceItem: videoBackdropSource
                pageBgColor: "#000000"
                variant: "darkPlatter"
                radius: 14
                borderWidth: 1
                borderColor: "#33ffffff"
                tintColor: "#e6141418"
                active: audioMenuContainer.visible
            }

            ColumnLayout {
                anchors.fill: parent
                anchors.margins: 8
                spacing: 4

                Text {
                    id: audioMenuHeader
                    Layout.leftMargin: 10
                    Layout.rightMargin: 10
                    Layout.topMargin: 4
                    Layout.bottomMargin: 2
                    text: Strings.t("Amuseic.Video.Audio")
                    font.family: Typography.fontFamily
                    font.pixelSize: 11
                    font.weight: Font.Bold
                    font.letterSpacing: 0.4
                    color: "#99ffffff"
                }

                Flickable {
                    Layout.fillWidth: true
                    Layout.fillHeight: true
                    clip: true
                    contentWidth: width
                    contentHeight: audioMenuCol.implicitHeight
                    boundsBehavior: Flickable.StopAtBounds

                    ColumnLayout {
                        id: audioMenuCol
                        width: parent.width
                        spacing: 2

                        Repeater {
                            model: root.availableAudioTracks
                            delegate: Rectangle {
                                required property var modelData
                                required property int index
                                readonly property bool isSelected: root.selectedAudioTrackIndex === modelData.index

                                Layout.fillWidth: true
                                implicitHeight: 34
                                radius: 8
                                color: audioRowMouse.containsMouse
                                    ? "#28ffffff"
                                    : (isSelected ? "#18ffffff" : "transparent")

                                RowLayout {
                                    anchors.fill: parent
                                    anchors.leftMargin: 10
                                    anchors.rightMargin: 10
                                    spacing: 8

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.name || Strings.t("Amuseic.Video.DefaultAudio")
                                        font.family: Typography.fontFamily
                                        font.pixelSize: 13
                                        font.weight: isSelected ? Font.DemiBold : Font.Normal
                                        color: "#ffffff"
                                        elide: Text.ElideRight
                                    }

                                    Rectangle {
                                        visible: (modelData.badge || "").length > 0
                                        implicitWidth: audioBadgeText.implicitWidth + 10
                                        implicitHeight: 18
                                        radius: 5
                                        color: "#22ffffff"

                                        Text {
                                            id: audioBadgeText
                                            anchors.centerIn: parent
                                            text: modelData.badge || ""
                                            font.family: Typography.fontFamily
                                            font.pixelSize: 10
                                            font.weight: Font.Medium
                                            color: "#d9ffffff"
                                        }
                                    }

                                    SvgIcon {
                                        visible: isSelected
                                        width: 13
                                        height: 13
                                        iconWidth: 13
                                        iconHeight: 13
                                        source: "qrc:/icons/status/checkmark.svg"
                                        iconColor: "#ffffff"
                                    }
                                }

                                MouseArea {
                                    id: audioRowMouse
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    preventStealing: true
                                    cursorShape: Qt.PointingHandCursor
                                    onClicked: root.selectAudioTrack(modelData.index)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Subtitles / CC Popover
        Item {
            id: ccMenuContainer
            z: 45
            visible: root.ccMenuOpen && root.hudVisible && !root.miniMode
            width: 240
            height: Math.min(268, ccMenuHeader.implicitHeight + ccMenuCol.implicitHeight + 28)
            x: Math.max(16, viewport.width - width - 28)
            y: Math.max(16, bottomHud.y + bottomHud.height - 118 - height)

            FrostedPillBackdrop {
                anchors.fill: parent
                sourceItem: videoBackdropSource
                pageBgColor: "#000000"
                variant: "darkPlatter"
                radius: 14
                borderWidth: 1
                borderColor: "#33ffffff"
                tintColor: "#e6141418"
                active: ccMenuContainer.visible
            }

            ColumnLayout {
                anchors.fill: parent
                anchors.margins: 8
                spacing: 4

                Text {
                    id: ccMenuHeader
                    Layout.leftMargin: 10
                    Layout.rightMargin: 10
                    Layout.topMargin: 4
                    Layout.bottomMargin: 2
                    text: Strings.t("FUSE.OC.Languages.hasSubtitles")
                    font.family: Typography.fontFamily
                    font.pixelSize: 11
                    font.weight: Font.Bold
                    font.letterSpacing: 0.4
                    color: "#99ffffff"
                }

                Flickable {
                    Layout.fillWidth: true
                    Layout.fillHeight: true
                    clip: true
                    contentWidth: width
                    contentHeight: ccMenuCol.implicitHeight
                    boundsBehavior: Flickable.StopAtBounds

                    ColumnLayout {
                        id: ccMenuCol
                        width: parent.width
                        spacing: 2

                        Rectangle {
                            Layout.fillWidth: true
                            implicitHeight: 34
                            radius: 8
                            color: offRowMouse.containsMouse
                                ? "#28ffffff"
                                : (root.selectedSubtitleIndex < 0 ? "#18ffffff" : "transparent")

                            RowLayout {
                                anchors.fill: parent
                                anchors.leftMargin: 10
                                anchors.rightMargin: 10
                                spacing: 8

                                Text {
                                    Layout.fillWidth: true
                                    text: Strings.t("ASE.Web.IPod.Settings.Value.Off")
                                    font.family: Typography.fontFamily
                                    font.pixelSize: 13
                                    font.weight: root.selectedSubtitleIndex < 0 ? Font.DemiBold : Font.Normal
                                    color: "#ffffff"
                                    elide: Text.ElideRight
                                }

                                SvgIcon {
                                    visible: root.selectedSubtitleIndex < 0
                                    width: 13
                                    height: 13
                                    iconWidth: 13
                                    iconHeight: 13
                                    source: "qrc:/icons/status/checkmark.svg"
                                    iconColor: "#ffffff"
                                }
                            }

                            MouseArea {
                                id: offRowMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                preventStealing: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: root.selectSubtitleTrack(-1)
                            }
                        }

                        Text {
                            visible: root.subtitleTracks.length === 0
                            Layout.fillWidth: true
                            Layout.leftMargin: 10
                            Layout.rightMargin: 10
                            Layout.topMargin: 4
                            Layout.bottomMargin: 4
                            text: Strings.t("Amuseic.Video.NoSubtitles")
                            font.family: Typography.fontFamily
                            font.pixelSize: 12
                            color: "#73ffffff"
                        }

                        Repeater {
                            model: root.subtitleTracks
                            delegate: Rectangle {
                                required property var modelData
                                required property int index
                                readonly property bool isSelected: root.selectedSubtitleIndex === index

                                Layout.fillWidth: true
                                implicitHeight: 34
                                radius: 8
                                color: subRowMouse.containsMouse
                                    ? "#28ffffff"
                                    : (isSelected ? "#18ffffff" : "transparent")

                                RowLayout {
                                    anchors.fill: parent
                                    anchors.leftMargin: 10
                                    anchors.rightMargin: 10
                                    spacing: 8

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.name || modelData.language || Strings.t("FUSE.OC.Languages.hasSubtitles")
                                        font.family: Typography.fontFamily
                                        font.pixelSize: 13
                                        font.weight: isSelected ? Font.DemiBold : Font.Normal
                                        color: "#ffffff"
                                        elide: Text.ElideRight
                                    }

                                    Text {
                                        visible: (modelData.language || "").length > 0 && String(modelData.language).toLowerCase() !== String(modelData.name || "").toLowerCase()
                                        text: String(modelData.language || "").toUpperCase()
                                        font.family: Typography.fontFamily
                                        font.pixelSize: 10
                                        font.weight: Font.Medium
                                        color: "#88ffffff"
                                    }

                                    SvgIcon {
                                        visible: isSelected
                                        width: 13
                                        height: 13
                                        iconWidth: 13
                                        iconHeight: 13
                                        source: "qrc:/icons/status/checkmark.svg"
                                        iconColor: "#ffffff"
                                    }
                                }

                                MouseArea {
                                    id: subRowMouse
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    preventStealing: true
                                    cursorShape: Qt.PointingHandCursor
                                    onClicked: root.selectSubtitleTrack(index)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Apple TV+ / Infuse Full-Bleed Cinematic Bottom HUD (no QuickTime pill box!)
        Rectangle {
            id: bottomHud
            z: 20
            visible: !root.miniMode && opacity > 0.01
            opacity: (!root.miniMode && root.hudVisible) ? 1.0 : 0.0
            enabled: !root.miniMode && root.hudVisible
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.bottom: parent.bottom
            height: 168
            Behavior on opacity { NumberAnimation { duration: 200; easing.type: Easing.OutCubic } }
            gradient: Gradient {
                GradientStop { position: 0.0; color: "#00000000" }
                GradientStop { position: 0.42; color: "#66000000" }
                GradientStop { position: 1.0; color: "#e0000000" }
            }

            ColumnLayout {
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.bottom: parent.bottom
                anchors.leftMargin: 28
                anchors.rightMargin: 28
                anchors.bottomMargin: 20
                spacing: 12

                // Row 1: Title & Artist (left) | Volume, Audio Track, CC, Fullscreen (right)
                RowLayout {
                    Layout.fillWidth: true
                    spacing: 16

                    ColumnLayout {
                        Layout.fillWidth: true
                        Layout.alignment: Qt.AlignBottom
                        spacing: 3

                        RowLayout {
                            Layout.fillWidth: true
                            spacing: 10

                            // @style VideoPlayer kind=text
                            Text {
                                Layout.fillWidth: true
                                Layout.minimumWidth: 0
                                Layout.maximumWidth: implicitWidth
                                visible: text.length > 0
                                text: playerBridge ? (playerBridge.track_title || "") : ""
                                color: "#ffffff"
                                font.family: Typography.fontFamily
                                font.pixelSize: 22
                                font.weight: Font.Bold
                                elide: Text.ElideRight
                            }

                            Rectangle {
                                id: previewBadge
                                Layout.alignment: Qt.AlignVCenter
                                visible: playerBridge ? playerBridge.is_preview : false
                                implicitWidth: previewText.implicitWidth + 12
                                implicitHeight: 20
                                radius: 5
                                color: "#33ffffff"

                                Text {
                                    id: previewText
                                    anchors.centerIn: parent
                                    text: Strings.t("ASE.Web.Music.Preview.AllCaps")
                                    font.family: Typography.fontFamily
                                    font.pixelSize: 9
                                    font.weight: Font.Bold
                                    font.letterSpacing: 0.6
                                    color: "#f2ffffff"
                                }
                            }

                            Item { Layout.fillWidth: true }
                        }

                        // @style "VideoPlayer > .subtitle" kind=text
                        Text {
                            Layout.fillWidth: true
                            visible: text.length > 0
                            text: playerBridge ? (playerBridge.track_artist || "") : ""
                            color: "#c4ffffff"
                            font.family: Typography.fontFamily
                            font.pixelSize: 14
                            font.weight: Font.Medium
                            elide: Text.ElideRight
                        }
                    }

                    // Right utility cluster: Volume + Audio Switch + CC + Fullscreen
                    RowLayout {
                        Layout.alignment: Qt.AlignBottom
                        spacing: 8

                        // Volume mute + inline slider
                        // @style "VideoPlayer > .controls" hover=muteBtnMouse.containsMouse pressed=muteBtnMouse.pressed morph
                        Rectangle {
                            width: 34
                            height: 34
                            radius: 17
                            color: muteBtnMouse.pressed ? "#38ffffff" : (muteBtnMouse.containsMouse ? "#22ffffff" : "transparent")
                            Behavior on color { ColorAnimation { duration: 120 } }

                            // @style "VideoPlayer > .controls" kind=icon hover=muteBtnMouse.containsMouse pressed=muteBtnMouse.pressed
                            SvgIcon {
                                anchors.centerIn: parent
                                width: 17
                                height: 17
                                iconWidth: 17
                                iconHeight: 17
                                source: {
                                    if (!playerBridge || playerBridge.is_muted || playerBridge.volume <= 0.001) return "qrc:/icons/player/volume-mute.svg"
                                    if (playerBridge.volume < 0.35) return "qrc:/icons/player/volume-low.svg"
                                    if (playerBridge.volume < 0.72) return "qrc:/icons/player/volume-medium.svg"
                                    return "qrc:/icons/player/volume.svg"
                                }
                                iconColor: "#f2ffffff"
                            }

                            MouseArea {
                                id: muteBtnMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                preventStealing: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    if (playerBridge) playerBridge.toggle_mute()
                                    root.revealHud()
                                }
                            }
                        }

                        Item {
                            id: volSliderTrack
                            visible: viewport.width >= 580
                            Layout.preferredWidth: 82
                            Layout.preferredHeight: 28
                            Layout.rightMargin: 6

                            Rectangle {
                                anchors.verticalCenter: parent.verticalCenter
                                anchors.left: parent.left
                                anchors.right: parent.right
                                height: volSliderMouse.containsMouse || volSliderMouse.pressed ? 5 : 3.5
                                radius: height * 0.5
                                color: "#40ffffff"
                                Behavior on height { NumberAnimation { duration: 120 } }

                                Rectangle {
                                    readonly property real volFrac: playerBridge ? (playerBridge.is_muted ? 0 : Math.max(0, Math.min(1, playerBridge.volume))) : 0.8
                                    width: parent.width * volFrac
                                    height: parent.height
                                    radius: parent.radius
                                    // @style-prop "Slider::track:active" background
                                    color: "#f2ffffff"
                                }
                            }

                            Rectangle {
                                readonly property real volFrac: playerBridge ? (playerBridge.is_muted ? 0 : Math.max(0, Math.min(1, playerBridge.volume))) : 0.8
                                visible: volSliderMouse.containsMouse || volSliderMouse.pressed
                                width: 12
                                height: 12
                                radius: 6
                                color: "#ffffff"
                                anchors.verticalCenter: parent.verticalCenter
                                x: Math.max(0, Math.min(parent.width - width, parent.width * volFrac - width * 0.5))
                            }

                            MouseArea {
                                id: volSliderMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                preventStealing: true
                                cursorShape: Qt.PointingHandCursor
                                function applyVol(mx) {
                                    if (!playerBridge) return
                                    const v = Math.max(0, Math.min(1, mx / Math.max(1, width)))
                                    if (playerBridge.is_muted && v > 0) playerBridge.toggle_mute()
                                    playerBridge.set_volume_level(v)
                                }
                                onPressed: (mouse) => { applyVol(mouse.x); root.revealHud() }
                                onPositionChanged: (mouse) => { if (pressed) applyVol(mouse.x) }
                                onReleased: root.revealHud()
                            }
                        }

                        // Audio track switcher button
                        // @style "VideoPlayer > .controls" hover=audioBtnMouse.containsMouse pressed=audioBtnMouse.pressed selected=isHighlighted morph
                        Rectangle {
                            id: audioTrackBtn
                            readonly property bool isHighlighted: root.audioMenuOpen
                            width: 34
                            height: 34
                            radius: 17
                            color: isHighlighted
                                ? "#f2ffffff"
                                : (audioBtnMouse.pressed ? "#38ffffff" : (audioBtnMouse.containsMouse ? "#24ffffff" : "transparent"))
                            Behavior on color { ColorAnimation { duration: 120 } }

                            // @style "VideoPlayer > .controls" kind=icon hover=audioBtnMouse.containsMouse pressed=audioBtnMouse.pressed selected=audioTrackBtn.isHighlighted
                            SvgIcon {
                                anchors.centerIn: parent
                                width: 17
                                height: 17
                                iconWidth: 17
                                iconHeight: 17
                                source: "qrc:/icons/player/waveform.svg"
                                iconColor: audioTrackBtn.isHighlighted ? "#111114" : "#f2ffffff"
                            }

                            MouseArea {
                                id: audioBtnMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                preventStealing: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    root.ccMenuOpen = false
                                    root.audioMenuOpen = !root.audioMenuOpen
                                    root.revealHud()
                                }
                            }
                        }

                        // Subtitles / CC button
                        // @style "VideoPlayer > .controls" hover=ccBtnMouse.containsMouse pressed=ccBtnMouse.pressed selected=isHighlighted morph
                        Rectangle {
                            id: ccTrackBtn
                            readonly property bool ccActive: root.selectedSubtitleIndex >= 0 && root.subtitleTracks.length > 0
                            readonly property bool isHighlighted: ccActive || root.ccMenuOpen
                            width: 34
                            height: 34
                            radius: 17
                            color: isHighlighted
                                ? "#f2ffffff"
                                : (ccBtnMouse.pressed ? "#38ffffff" : (ccBtnMouse.containsMouse ? "#24ffffff" : "transparent"))
                            Behavior on color { ColorAnimation { duration: 120 } }

                            // @style "VideoPlayer > .controls" kind=icon hover=ccBtnMouse.containsMouse pressed=ccBtnMouse.pressed selected=ccTrackBtn.isHighlighted
                            SvgIcon {
                                anchors.centerIn: parent
                                width: 17
                                height: 17
                                iconWidth: 17
                                iconHeight: 17
                                source: "qrc:/icons/player/subtitles.svg"
                                iconColor: ccTrackBtn.isHighlighted
                                    ? "#111114"
                                    : (root.subtitleTracks.length > 0 ? "#f2ffffff" : "#78ffffff")
                            }

                            MouseArea {
                                id: ccBtnMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                preventStealing: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: {
                                    root.audioMenuOpen = false
                                    root.ccMenuOpen = !root.ccMenuOpen
                                    root.revealHud()
                                }
                            }
                        }

                        // Fullscreen toggle button
                        // @style "VideoPlayer > .controls" hover=fsBtnMouse.containsMouse pressed=fsBtnMouse.pressed morph
                        Rectangle {
                            width: 34
                            height: 34
                            radius: 17
                            color: fsBtnMouse.pressed ? "#38ffffff" : (fsBtnMouse.containsMouse ? "#24ffffff" : "transparent")
                            Behavior on color { ColorAnimation { duration: 120 } }

                            // @style "VideoPlayer > .controls" kind=icon hover=fsBtnMouse.containsMouse pressed=fsBtnMouse.pressed
                            SvgIcon {
                                anchors.centerIn: parent
                                width: 16
                                height: 16
                                iconWidth: 16
                                iconHeight: 16
                                source: root.isWindowFullscreen ? "qrc:/icons/player/exit.svg" : "qrc:/icons/player/expand.svg"
                                iconColor: "#f2ffffff"
                            }

                            MouseArea {
                                id: fsBtnMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                preventStealing: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: root.toggleFullscreen()
                            }
                        }
                    }
                }

                // Row 2: Full-width cinematic scrubber + elapsed / remaining below
                ColumnLayout {
                    Layout.fillWidth: true
                    spacing: 4

                    Item {
                        id: scrubberContainer
                        Layout.fillWidth: true
                        Layout.preferredHeight: 20

                        // Hover timestamp pill
                        Rectangle {
                            visible: (scrubMouse.containsMouse || root.isScrubbing) && videoMedia.duration > 0 && root.hoverScrubFraction >= 0
                            width: hoverTimeLabel.implicitWidth + 14
                            height: 22
                            radius: 7
                            color: "#e6141418"
                            border.width: 1
                            border.color: "#2effffff"
                            y: -26
                            x: Math.max(0, Math.min(scrubberContainer.width - width, scrubberContainer.width * Math.max(0, Math.min(1, root.hoverScrubFraction)) - width * 0.5))

                            Text {
                                id: hoverTimeLabel
                                anchors.centerIn: parent
                                text: root.formatClock(Math.round(Math.max(0, Math.min(1, root.hoverScrubFraction)) * videoMedia.duration))
                                font.family: Typography.fontFamily
                                font.pixelSize: 11
                                font.weight: Font.DemiBold
                                color: "#ffffff"
                            }
                        }

                        Rectangle {
                            id: scrubTrack
                            anchors.verticalCenter: parent.verticalCenter
                            anchors.left: parent.left
                            anchors.right: parent.right
                            height: (scrubMouse.containsMouse || root.isScrubbing) ? 6 : 4
                            radius: height * 0.5
                            color: "#45ffffff"
                            Behavior on height { NumberAnimation { duration: 120; easing.type: Easing.OutCubic } }

                            Rectangle {
                                width: parent.width * root.displayFraction
                                height: parent.height
                                radius: parent.radius
                                // @style-prop "Slider::track:active" background
                                color: "#ffffff"
                            }
                        }

                        Rectangle {
                            id: scrubThumb
                            visible: scrubMouse.containsMouse || root.isScrubbing
                            width: root.isScrubbing ? 15 : 13
                            height: width
                            radius: width * 0.5
                            color: "#ffffff"
                            anchors.verticalCenter: parent.verticalCenter
                            x: Math.max(0, Math.min(parent.width - width, parent.width * root.displayFraction - width * 0.5))
                            Behavior on width { NumberAnimation { duration: 100 } }
                        }

                        MouseArea {
                            id: scrubMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            preventStealing: true
                            cursorShape: Qt.PointingHandCursor
                            onEntered: root.revealHud()
                            onExited: {
                                if (!root.isScrubbing) root.hoverScrubFraction = -1.0
                                root.revealHud()
                            }
                            onPressed: (mouse) => {
                                root.isScrubbing = true
                                const f = Math.max(0, Math.min(1, mouse.x / Math.max(1, width)))
                                root.scrubFraction = f
                                root.hoverScrubFraction = f
                                root.applySeek(f, true)
                                root.revealHud()
                            }
                            onPositionChanged: (mouse) => {
                                const f = Math.max(0, Math.min(1, mouse.x / Math.max(1, width)))
                                root.hoverScrubFraction = f
                                if (pressed) {
                                    root.scrubFraction = f
                                    root.applySeek(f, false)
                                }
                            }
                            onReleased: (mouse) => {
                                const f = Math.max(0, Math.min(1, mouse.x / Math.max(1, width)))
                                root.scrubFraction = f
                                root.applySeek(f, true)
                                root.isScrubbing = false
                                root.revealHud()
                            }
                        }
                    }

                    RowLayout {
                        Layout.fillWidth: true

                        Text {
                            text: root.formatClock(root.displayPosMs)
                            font.family: Typography.fontFamily
                            font.pixelSize: 11
                            font.weight: Font.Medium
                            color: "#ccffffff"
                        }

                        Item { Layout.fillWidth: true }

                        Text {
                            text: videoMedia.duration > 0 ? ("-" + root.formatClock(Math.max(0, videoMedia.duration - root.displayPosMs))) : "0:00"
                            font.family: Typography.fontFamily
                            font.pixelSize: 11
                            font.weight: Font.Medium
                            color: "#99ffffff"
                        }
                    }
                }
            }
        }

        // Mini-mode bottom-right resize corner
        MouseArea {
            visible: root.miniMode
            anchors.right: parent.right
            anchors.bottom: parent.bottom
            width: 16
            height: 16
            z: 25
            preventStealing: true
            cursorShape: Qt.SizeFDiagCursor
            onPressed: root.startSystemResize(Qt.RightEdge | Qt.BottomEdge)
        }

        // Linux CSD window controls
        Row {
            id: linuxVideoWindowControls
            visible: root.isLinuxCsdChrome && !root.miniMode && !root.isWindowFullscreen && opacity > 0.01
            opacity: root.hudVisible ? 1.0 : 0.0
            enabled: root.hudVisible
            anchors.top: parent.top
            anchors.right: parent.right
            anchors.topMargin: 10
            anchors.rightMargin: 10
            spacing: 6
            z: 30
            Behavior on opacity { NumberAnimation { duration: 200; easing.type: Easing.OutCubic } }

            Rectangle {
                width: 28
                height: 28
                radius: 14
                color: vidMinArea.containsMouse ? "#33ffffff" : "#4d000000"
                border.width: 1
                border.color: "#26ffffff"

                Rectangle {
                    anchors.centerIn: parent
                    width: 10
                    height: 1.5
                    radius: 1
                    color: "#f2ffffff"
                }

                MouseArea {
                    id: vidMinArea
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    onClicked: root.showMinimized()
                }
            }

            Rectangle {
                width: 28
                height: 28
                radius: 14
                color: vidMaxArea.containsMouse ? "#33ffffff" : "#4d000000"
                border.width: 1
                border.color: "#26ffffff"

                Rectangle {
                    anchors.centerIn: parent
                    width: 9
                    height: 9
                    radius: 1.5
                    color: "transparent"
                    border.width: 1.5
                    border.color: "#f2ffffff"
                }

                MouseArea {
                    id: vidMaxArea
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    onClicked: {
                        if (root.visibility === Window.Maximized) root.showNormal()
                        else root.showMaximized()
                    }
                }
            }

            Rectangle {
                width: 28
                height: 28
                radius: 14
                color: vidCloseArea.containsMouse ? "#e8fa233b" : "#4d000000"
                border.width: 1
                border.color: vidCloseArea.containsMouse ? "#e8fa233b" : "#26ffffff"

                Item {
                    anchors.centerIn: parent
                    width: 10
                    height: 10
                    Rectangle {
                        anchors.centerIn: parent
                        width: 11
                        height: 1.5
                        radius: 1
                        rotation: 45
                        color: "#ffffff"
                    }
                    Rectangle {
                        anchors.centerIn: parent
                        width: 11
                        height: 1.5
                        radius: 1
                        rotation: -45
                        color: "#ffffff"
                    }
                }

                MouseArea {
                    id: vidCloseArea
                    anchors.fill: parent
                    hoverEnabled: true
                    preventStealing: true
                    onClicked: root.close()
                }
            }
        }

        // Linux CSD window resize edges
        Item {
            visible: root.isLinuxCsdChrome && !root.miniMode && root.visibility === Window.Windowed
            anchors.fill: parent
            z: 35
            readonly property int edgeSize: 5
            readonly property int cornerSize: 10

            MouseArea { anchors.top: parent.top; anchors.left: parent.left; anchors.right: parent.right; anchors.leftMargin: parent.cornerSize; anchors.rightMargin: parent.cornerSize; height: parent.edgeSize; cursorShape: Qt.SizeVerCursor; onPressed: root.startSystemResize(Qt.TopEdge) }
            MouseArea { anchors.bottom: parent.bottom; anchors.left: parent.left; anchors.right: parent.right; anchors.leftMargin: parent.cornerSize; anchors.rightMargin: parent.cornerSize; height: parent.edgeSize; cursorShape: Qt.SizeVerCursor; onPressed: root.startSystemResize(Qt.BottomEdge) }
            MouseArea { anchors.left: parent.left; anchors.top: parent.top; anchors.bottom: parent.bottom; anchors.topMargin: parent.cornerSize; anchors.bottomMargin: parent.cornerSize; width: parent.edgeSize; cursorShape: Qt.SizeHorCursor; onPressed: root.startSystemResize(Qt.LeftEdge) }
            MouseArea { anchors.right: parent.right; anchors.top: parent.top; anchors.bottom: parent.bottom; anchors.topMargin: parent.cornerSize; anchors.bottomMargin: parent.cornerSize; width: parent.edgeSize; cursorShape: Qt.SizeHorCursor; onPressed: root.startSystemResize(Qt.RightEdge) }
            MouseArea { anchors.top: parent.top; anchors.left: parent.left; width: parent.cornerSize; height: parent.cornerSize; cursorShape: Qt.SizeFDiagCursor; onPressed: root.startSystemResize(Qt.TopEdge | Qt.LeftEdge) }
            MouseArea { anchors.top: parent.top; anchors.right: parent.right; width: parent.cornerSize; height: parent.cornerSize; cursorShape: Qt.SizeBDiagCursor; onPressed: root.startSystemResize(Qt.TopEdge | Qt.RightEdge) }
            MouseArea { anchors.bottom: parent.bottom; anchors.left: parent.left; width: parent.cornerSize; height: parent.cornerSize; cursorShape: Qt.SizeBDiagCursor; onPressed: root.startSystemResize(Qt.BottomEdge | Qt.LeftEdge) }
            MouseArea { anchors.bottom: parent.bottom; anchors.right: parent.right; width: parent.cornerSize; height: parent.cornerSize; cursorShape: Qt.SizeFDiagCursor; onPressed: root.startSystemResize(Qt.BottomEdge | Qt.RightEdge) }
        }
    }
}
