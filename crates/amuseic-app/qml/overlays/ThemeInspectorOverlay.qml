import QtQuick
import QtQuick.Controls
import QtQuick.Layouts
import "../singletons"
import "../components"

Item {
    id: inspectorRoot
    required property var appBridge
    signal copyTextRequested(string text)

    visible: Theme.themeDebugEnabled
    anchors.fill: parent
    z: Theme.zModal + 10

    property string activeTab: "elements"
    property string elementsFilter: ""
    property string tokensFilter: ""
    property bool collapsed: false
    property string dockMode: "float"
    property real floatWidth: 500
    property real floatHeight: 560
    property bool copiedFlash: false
    property string statusToast: ""

    property var inspectedElement: null
    property int livePropsRev: 0
    property var _savedOriginals: []
    property var _modifiedKeys: ({})

    property string cssDraft: ""
    property string loadedCssThemeId: ""
    property bool cssDirty: false
    property string quickRuleText: ""
    property string newThemeName: "my-custom-theme"

    property real selX: 0
    property real selY: 0
    property real selW: 0
    property real selH: 0
    property bool selValid: false

    readonly property var diagnosticsList: Theme.activeThemeDiagnostics || []
    readonly property var statsObj: Theme.activeThemeStats || ({})
    readonly property int errorCount: Number(statsObj.errors || 0)
    readonly property int warningCount: Number(statsObj.warnings || 0)
    readonly property string monoFont: Qt.platform.os === "osx" ? "Menlo" : (Qt.platform.os === "windows" ? "Consolas" : "Monospace")

    function showToast(msg) {
        statusToast = msg
        toastTimer.restart()
    }

    function syncSelectionOutline() {
        if (!inspectedElement || !inspectedElement.targetItem) {
            selValid = false
            return
        }
        const it = inspectedElement.targetItem
        try {
            const p = it.mapToItem(inspectorRoot, 0, 0)
            selX = Math.round(p.x)
            selY = Math.round(p.y)
            selW = Math.round(it.width)
            selH = Math.round(it.height)
            selValid = selW > 0 && selH > 0
        } catch (e) {
            selValid = false
        }
    }

    function _findOriginalRecord(it) {
        for (let i = 0; i < _savedOriginals.length; i++) {
            if (_savedOriginals[i].item === it) return _savedOriginals[i]
        }
        return null
    }

    function _snapshotOriginal(it, key, currentVal) {
        let rec = _findOriginalRecord(it)
        if (!rec) {
            rec = { item: it, props: ({}) }
            _savedOriginals.push(rec)
        }
        if (!(key in rec.props)) {
            rec.props[key] = currentVal
        }
    }

    function setLiveProp(key, val) {
        if (!inspectedElement || !inspectedElement.targetItem) return
        const it = inspectedElement.targetItem
        try {
            if (key === "border.width" && it.border !== undefined) {
                _snapshotOriginal(it, key, it.border.width)
                it.border.width = Number(val)
            } else if (key === "border.color" && it.border !== undefined) {
                _snapshotOriginal(it, key, String(it.border.color))
                it.border.color = String(val)
            } else if (key === "font.pixelSize" && it.font !== undefined) {
                _snapshotOriginal(it, key, it.font.pixelSize)
                it.font.pixelSize = Math.max(6, Math.round(Number(val)))
            } else if (key === "font.weight" && it.font !== undefined) {
                _snapshotOriginal(it, key, it.font.weight)
                it.font.weight = Math.max(100, Math.min(900, Math.round(Number(val))))
            } else if (key === "visible") {
                _snapshotOriginal(it, key, Boolean(it.visible))
                it.visible = Boolean(val)
            } else if (key === "color" || key === "text") {
                _snapshotOriginal(it, key, String(it[key]))
                it[key] = String(val)
            } else {
                _snapshotOriginal(it, key, Number(it[key]))
                it[key] = Number(val)
            }
            const nextMod = Object.assign({}, _modifiedKeys)
            nextMod[key] = true
            _modifiedKeys = nextMod
            livePropsRev += 1
            syncSelectionOutline()
        } catch (e) {
            showToast("Cannot set " + key)
        }
    }

    function resetLiveProps() {
        if (!inspectedElement || !inspectedElement.targetItem) return
        const it = inspectedElement.targetItem
        const rec = _findOriginalRecord(it)
        if (!rec) {
            showToast("Nothing to reset")
            return
        }
        const keys = Object.keys(rec.props)
        for (let i = 0; i < keys.length; i++) {
            const k = keys[i]
            const orig = rec.props[k]
            try {
                if (k === "border.width" && it.border !== undefined) it.border.width = orig
                else if (k === "border.color" && it.border !== undefined) it.border.color = orig
                else if (k === "font.pixelSize" && it.font !== undefined) it.font.pixelSize = orig
                else if (k === "font.weight" && it.font !== undefined) it.font.weight = orig
                else it[k] = orig
            } catch (e) {}
        }
        rec.props = ({})
        _modifiedKeys = ({})
        livePropsRev += 1
        syncSelectionOutline()
        showToast("Reset element properties")
    }

    function exportLivePropsToCss() {
        if (!inspectedElement || !inspectedElement.targetItem) return
        const it = inspectedElement.targetItem
        const sel = inspectedElement.selector || "Window"
        const lines = []
        const keys = Object.keys(_modifiedKeys)
        if (keys.length === 0) {
            insertSelectorBlock(sel)
            return
        }
        for (let i = 0; i < keys.length; i++) {
            const k = keys[i]
            try {
                if (k === "visible" && !it.visible) lines.push("  display: none;")
                else if (k === "opacity") lines.push("  opacity: " + Number(it.opacity).toFixed(2) + ";")
                else if (k === "width") lines.push("  width: " + Math.round(it.width) + "px;")
                else if (k === "height") lines.push("  height: " + Math.round(it.height) + "px;")
                else if (k === "radius") lines.push("  border-radius: " + Math.round(it.radius) + "px;")
                else if (k === "cornerRadius") lines.push("  border-radius: " + Math.round(it.cornerRadius) + "px;")
                else if (k === "color") {
                    const propName = (it.font !== undefined || it.text !== undefined) ? "color" : "background"
                    lines.push("  " + propName + ": " + String(it.color) + ";")
                } else if (k === "border.width" && it.border !== undefined) {
                    lines.push("  border-width: " + Math.round(it.border.width) + "px;")
                } else if (k === "border.color" && it.border !== undefined) {
                    lines.push("  border-color: " + String(it.border.color) + ";")
                } else if (k === "font.pixelSize" && it.font !== undefined) {
                    lines.push("  font-size: " + Math.round(it.font.pixelSize) + "px;")
                } else if (k === "font.weight" && it.font !== undefined) {
                    lines.push("  font-weight: " + Math.round(it.font.weight) + ";")
                }
            } catch (e) {}
        }
        if (lines.length === 0) {
            insertSelectorBlock(sel)
            return
        }
        loadCssFromDisk(false)
        cssDraft = (cssDraft || "") + "\n" + sel + " {\n" + lines.join("\n") + "\n}\n"
        cssDirty = true
        activeTab = "css"
        collapsed = false
        showToast("Copied live edits to CSS tab")
    }

    function selectBreadcrumb(crumb) {
        if (!crumb || !crumb.item || !inspectedElement) return
        inspectedElement = {
            targetItem: crumb.item,
            selector: crumb.selector,
            typeName: crumb.typeName,
            x: crumb.x,
            y: crumb.y,
            width: crumb.width,
            height: crumb.height,
            detail: crumb.detail,
            regionLabel: inspectedElement.regionLabel,
            breadcrumbs: inspectedElement.breadcrumbs
        }
        _modifiedKeys = ({})
        livePropsRev += 1
        syncSelectionOutline()
    }

    function loadCssFromDisk(force) {
        if (!appBridge || typeof appBridge.read_theme_css !== "function") return
        if (!force && cssDirty && loadedCssThemeId === Theme.activeThemeId) return
        cssDraft = appBridge.read_theme_css(Theme.activeThemeId)
        loadedCssThemeId = Theme.activeThemeId
        cssDirty = false
    }

    function applyCssDraft() {
        if (!appBridge) return
        if (Theme.activeThemeId === "default") {
            const slug = appBridge.create_theme_from_css(newThemeName.trim() || "my-custom-theme", cssDraft)
            if (slug && slug.length > 0) {
                cssDirty = false
                loadedCssThemeId = slug
                Theme.refreshThemes()
                Theme.selectTheme(slug)
                showToast("Created & applied '" + slug + "'")
            } else {
                showToast("Failed to create theme")
            }
            return
        }
        const ok = appBridge.save_theme_css(Theme.activeThemeId, cssDraft)
        if (ok) {
            cssDirty = false
            showToast("Saved & reloaded " + Theme.activeThemeId)
        } else {
            showToast("Failed to save theme.css")
        }
    }

    function starterSnippetFor(sel) {
        const name = sel || "PlayerBar"
        if (name === "FullscreenPlayer") {
            return "\nFullscreenPlayer {\n  background: #0c0c14;\n  font-size: 28px;\n  color: #ffffff;\n}\n"
        }
        if (name === "FullscreenArtwork") {
            return "\nFullscreenArtwork {\n  border-radius: 20px;\n  box-shadow: 0 24px 56px rgba(0, 0, 0, 0.55);\n}\n"
        }
        if (name === "FullscreenLyrics") {
            return "\nFullscreenLyrics {\n  font-size: 30px;\n}\n"
        }
        if (name === "FullscreenControls") {
            return "\nFullscreenControls {\n  background: rgba(255, 255, 255, 0.14);\n  border-radius: 18px;\n  border: 1px solid rgba(255, 255, 255, 0.22);\n}\n"
        }
        if (name === "PlayerBar") {
            return "\nPlayerBar {\n  background: rgba(24, 24, 32, 0.88);\n  border-radius: 20px;\n  border: 1px solid rgba(255, 255, 255, 0.14);\n}\n"
        }
        if (name === "NavigationSidebar") {
            return "\nNavigationSidebar {\n  width: 248px;\n  floating: true;\n  border-radius: 18px;\n}\n"
        }
        if (name === "NavigationSidebarItem") {
            return "\nNavigationSidebarItem {\n  border-radius: 12px;\n  font-weight: 500;\n}\n"
        }
        if (name === "UpNextDrawer" || name === "LyricsDrawer" || name === "SidePanel") {
            return "\n" + name + " {\n  border-radius: 18px;\n  backdrop-filter: blur(22px) saturate(1.5);\n}\n"
        }
        if (name === "Modal") {
            return "\nModal {\n  border-radius: 20px;\n  border: 1px solid var(--glass-stroke);\n}\n"
        }
        if (name === "MobileMiniPlayer") {
            return "\nMobileMiniPlayer {\n  background: rgba(24, 24, 32, 0.90);\n  border-radius: 24px;\n  border: 1px solid rgba(255, 255, 255, 0.14);\n}\n"
        }
        if (name === "MobileTabBar") {
            return "\nMobileTabBar {\n  background: rgba(20, 20, 28, 0.90);\n  border-radius: 26px;\n  border: 1px solid rgba(255, 255, 255, 0.14);\n}\n"
        }
        if (name === "TopMobileHeader") {
            return "\nTopMobileHeader Button.icon {\n  background: rgba(24, 24, 32, 0.86);\n  border-radius: 999px;\n}\n"
        }
        if (name === "VideoPlayer") {
            return "\nVideoPlayer > .controls {\n  background: rgba(255, 255, 255, 0.16);\n  border-radius: 999px;\n}\n"
        }
        return "\n" + name + " {\n  border-radius: 14px;\n}\n"
    }

    function insertSelectorBlock(sel) {
        loadCssFromDisk(false)
        cssDraft = (cssDraft || "") + starterSnippetFor(sel)
        cssDirty = true
        activeTab = "css"
        collapsed = false
    }

    function applyQuickRule() {
        const decls = quickRuleText.trim()
        if (decls.length === 0) return
        const sel = (inspectedElement && inspectedElement.selector) ? inspectedElement.selector : "PlayerBar"
        loadCssFromDisk(false)
        const formatted = decls.split(";").map(s => s.trim()).filter(s => s.length > 0).map(s => "  " + s + ";").join("\n")
        if (formatted.length === 0) return
        cssDraft = (cssDraft || "") + "\n" + sel + " {\n" + formatted + "\n}\n"
        cssDirty = true
        quickRuleText = ""
        if (Theme.activeThemeId === "default") {
            activeTab = "css"
            showToast("Added rule — click Create & Apply to save as a custom theme")
        } else {
            applyCssDraft()
        }
    }

    function inspectElement(info) {
        inspectedElement = info || null
        _modifiedKeys = ({})
        collapsed = false
        activeTab = "elements"
        elementsFilter = (info && info.selector) ? info.selector : ""
        livePropsRev += 1
        syncSelectionOutline()
    }

    function clampFloatPosition() {
        if (dockMode !== "float") return
        const maxX = Math.max(12, inspectorRoot.width - panel.width - 12)
        const maxY = Math.max(12, inspectorRoot.height - panel.height - 12)
        panel.x = Math.max(12, Math.min(maxX, panel.x))
        panel.y = Math.max(12, Math.min(maxY, panel.y))
    }

    onVisibleChanged: {
        if (visible) {
            loadCssFromDisk(false)
            Qt.callLater(clampFloatPosition)
        } else {
            selValid = false
        }
    }
    onWidthChanged: clampFloatPosition()
    onHeightChanged: clampFloatPosition()
    onCollapsedChanged: Qt.callLater(clampFloatPosition)

    Connections {
        target: Theme
        function onActiveThemeIdChanged() {
            if (inspectorRoot.visible) inspectorRoot.loadCssFromDisk(true)
        }
    }

    readonly property var liveItemProps: {
        const _r = livePropsRev
        if (!inspectedElement || !inspectedElement.targetItem) return null
        const it = inspectedElement.targetItem
        try {
            const hasRadius = it.radius !== undefined && typeof it.radius === "number"
            const hasCornerRadius = !hasRadius && it.cornerRadius !== undefined && typeof it.cornerRadius === "number"
            const hasColor = it.color !== undefined
            const hasBorder = it.border !== undefined && it.border.width !== undefined
            const hasFont = it.font !== undefined && it.font.pixelSize !== undefined
            const hasText = it.text !== undefined && typeof it.text === "string"
            return {
                visible: Boolean(it.visible),
                opacity: Number(it.opacity !== undefined ? it.opacity : 1),
                width: Math.round(Number(it.width || 0)),
                height: Math.round(Number(it.height || 0)),
                x: Math.round(Number(it.x || 0)),
                y: Math.round(Number(it.y || 0)),
                scale: Number(it.scale !== undefined ? it.scale : 1),
                rotation: Math.round(Number(it.rotation || 0)),
                z: Number(it.z || 0),
                hasRadius: hasRadius,
                radius: hasRadius ? Math.round(Number(it.radius)) : 0,
                hasCornerRadius: hasCornerRadius,
                cornerRadius: hasCornerRadius ? Math.round(Number(it.cornerRadius)) : 0,
                hasColor: hasColor,
                color: hasColor ? String(it.color) : "",
                hasBorder: hasBorder,
                borderWidth: hasBorder ? Math.round(Number(it.border.width)) : 0,
                borderColor: hasBorder ? String(it.border.color) : "",
                hasFont: hasFont,
                fontSize: hasFont ? Math.round(Number(it.font.pixelSize)) : 12,
                fontWeight: hasFont ? Math.round(Number(it.font.weight)) : 400,
                hasText: hasText,
                text: hasText ? String(it.text) : ""
            }
        } catch (e) {
            return null
        }
    }

    readonly property var resolvedTokensList: {
        const _rev = Theme.activeThemeRevision
        const _dark = Theme.isDark
        const data = Theme.activeThemeData || ({})
        const merged = Object.assign({}, data.common || ({}), (_dark ? data.dark : data.light) || ({}))
        const q = tokensFilter.trim().toLowerCase()
        const keys = Object.keys(merged).sort()
        const out = []
        for (let i = 0; i < keys.length; i++) {
            const k = keys[i]
            const v = String(merged[k])
            if (q.length > 0 && k.toLowerCase().indexOf(q) < 0 && v.toLowerCase().indexOf(q) < 0) continue
            out.push({ key: k, value: v, isColor: v.indexOf("#") === 0 && (v.length === 7 || v.length === 9) })
        }
        return out
    }

    readonly property var resolvedSelectorsList: {
        const _rev = Theme.activeThemeRevision
        const _dark = Theme.isDark
        const data = Theme.activeThemeData || ({})
        const styles = (data.styles && (_dark ? data.styles.dark : data.styles.light)) || ({})
        const q = elementsFilter.trim().toLowerCase()
        const keys = Object.keys(styles).sort()
        const out = []
        for (let i = 0; i < keys.length; i++) {
            const sel = keys[i]
            const propsObj = styles[sel] || ({})
            const pKeys = Object.keys(propsObj).sort()
            const pairs = []
            for (let j = 0; j < pKeys.length; j++) {
                const pk = pKeys[j]
                const rawV = propsObj[pk]
                const pv = (typeof rawV === "object" && rawV !== null) ? JSON.stringify(rawV) : String(rawV)
                if (q.length > 0 && sel.toLowerCase().indexOf(q) < 0 && pk.toLowerCase().indexOf(q) < 0 && pv.toLowerCase().indexOf(q) < 0) continue
                pairs.push({ prop: pk, val: pv, isColor: pv.indexOf("#") === 0 && (pv.length === 7 || pv.length === 9) })
            }
            if (pairs.length > 0) {
                out.push({ selector: sel, props: pairs })
            }
        }
        return out
    }

    readonly property var configEntriesList: {
        const _rev = Theme.activeThemeRevision
        const data = Theme.activeThemeData || ({})
        const out = []
        const cfg = data.activeConfig || ({})
        const cKeys = Object.keys(cfg).sort()
        for (let i = 0; i < cKeys.length; i++) {
            out.push({ section: "@config", key: cKeys[i], value: String(cfg[cKeys[i]]) })
        }
        const lay = data.layout || ({})
        const lKeys = Object.keys(lay).sort()
        for (let i = 0; i < lKeys.length; i++) {
            out.push({ section: "layout", key: lKeys[i], value: String(lay[lKeys[i]]) })
        }
        const slots = data.slots || ({})
        const sKeys = Object.keys(slots).sort()
        for (let i = 0; i < sKeys.length; i++) {
            out.push({ section: "slot", key: sKeys[i], value: String(slots[sKeys[i]]) })
        }
        const fonts = Array.isArray(data.fonts) ? data.fonts : []
        for (let i = 0; i < fonts.length; i++) {
            out.push({ section: "font", key: "font[" + i + "]", value: String(fonts[i]) })
        }
        return out
    }

    Timer {
        id: outlineSyncTimer
        interval: 250
        repeat: true
        running: inspectorRoot.visible && inspectorRoot.inspectedElement !== null && !Theme.themeDebugPickerActive
        onTriggered: inspectorRoot.syncSelectionOutline()
    }

    Timer {
        id: copyFlashTimer
        interval: 1400
        repeat: false
        onTriggered: inspectorRoot.copiedFlash = false
    }

    Timer {
        id: toastTimer
        interval: 2200
        repeat: false
        onTriggered: inspectorRoot.statusToast = ""
    }

    Shortcut {
        sequences: [StandardKey.Save]
        enabled: inspectorRoot.visible && inspectorRoot.activeTab === "css" && !inspectorRoot.collapsed
        onActivated: inspectorRoot.applyCssDraft()
    }

    Rectangle {
        id: selectionOutline
        visible: inspectorRoot.selValid && inspectorRoot.inspectedElement !== null && !Theme.themeDebugPickerActive
        x: inspectorRoot.selX
        y: inspectorRoot.selY
        width: inspectorRoot.selW
        height: inspectorRoot.selH
        z: -2
        color: "#1838bdf8"
        border.width: 2
        border.color: "#38bdf8"
        radius: 2

        Rectangle {
            anchors.bottom: parent.top
            anchors.bottomMargin: 2
            anchors.left: parent.left
            visible: inspectorRoot.selY > 22
            width: selTagLbl.implicitWidth + 10
            height: 18
            radius: 4
            color: "#f00f172a"
            border.width: 1
            border.color: "#38bdf8"

            Text {
                id: selTagLbl
                anchors.centerIn: parent
                text: inspectorRoot.inspectedElement
                    ? (inspectorRoot.inspectedElement.typeName + " · " + inspectorRoot.selW + "×" + inspectorRoot.selH)
                    : ""
                font.family: inspectorRoot.monoFont
                font.pixelSize: 10
                font.weight: Font.Bold
                color: "#7dd3fc"
            }
        }
    }

    Rectangle {
        id: panel
        width: inspectorRoot.dockMode === "bottom"
            ? Math.max(320, inspectorRoot.width - 24)
            : (inspectorRoot.dockMode === "right"
                ? Math.min(500, Math.max(360, Math.round(inspectorRoot.width * 0.36)))
                : Math.min(inspectorRoot.width - 24, Math.max(360, inspectorRoot.floatWidth)))
        height: inspectorRoot.collapsed
            ? 40
            : (inspectorRoot.dockMode === "right"
                ? Math.max(280, inspectorRoot.height - 24)
                : (inspectorRoot.dockMode === "bottom"
                    ? Math.min(380, Math.max(240, Math.round(inspectorRoot.height * 0.40)))
                    : Math.min(inspectorRoot.height - 24, Math.max(280, inspectorRoot.floatHeight))))

        Component.onCompleted: {
            x = Math.max(12, inspectorRoot.width - width - 16)
            y = 56
        }

        states: [
            State {
                name: "dockRight"
                when: inspectorRoot.dockMode === "right"
                PropertyChanges {
                    target: panel
                    x: Math.max(12, inspectorRoot.width - panel.width - 12)
                    y: 12
                }
            },
            State {
                name: "dockBottom"
                when: inspectorRoot.dockMode === "bottom"
                PropertyChanges {
                    target: panel
                    x: 12
                    y: Math.max(12, inspectorRoot.height - panel.height - 12)
                }
            }
        ]

        radius: 12
        color: Theme.isDark ? "#fa14151a" : "#faf8f9fc"
        border.width: 1
        border.color: Theme.isDark ? "#38ffffff" : "#26000000"
        clip: true

        MouseArea {
            anchors.fill: parent
            z: -1
            hoverEnabled: true
            acceptedButtons: Qt.AllButtons
            onWheel: (wheel) => { wheel.accepted = true }
        }

        ColumnLayout {
            anchors.fill: parent
            spacing: 0

            Rectangle {
                id: headerBar
                Layout.fillWidth: true
                Layout.preferredHeight: 40
                color: Theme.isDark ? "#1affffff" : "#0c000000"

                MouseArea {
                    id: dragArea
                    anchors.fill: parent
                    enabled: inspectorRoot.dockMode === "float"
                    acceptedButtons: Qt.LeftButton
                    preventStealing: true
                    cursorShape: enabled ? (drag.active ? Qt.ClosedHandCursor : Qt.OpenHandCursor) : Qt.ArrowCursor
                    drag.target: enabled ? panel : null
                    drag.axis: Drag.XAndYAxis
                    drag.threshold: 0
                    drag.minimumX: 12
                    drag.maximumX: Math.max(12, inspectorRoot.width - panel.width - 12)
                    drag.minimumY: 12
                    drag.maximumY: Math.max(12, inspectorRoot.height - panel.height - 12)
                    onDoubleClicked: inspectorRoot.collapsed = !inspectorRoot.collapsed
                }

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 8
                    spacing: 5

                    HeaderIconBtn {
                        iconSource: "qrc:/icons/ui/target.svg"
                        label: Theme.themeDebugPickerActive ? "Picking..." : "Pick"
                        active: Theme.themeDebugPickerActive
                        onClicked: Theme.themeDebugPickerActive = !Theme.themeDebugPickerActive
                    }

                    Rectangle {
                        width: 7
                        height: 7
                        radius: 4
                        color: inspectorRoot.errorCount > 0
                            ? Theme.destructiveColor
                            : (inspectorRoot.warningCount > 0 ? "#f59e0b" : "#22c55e")
                    }

                    Text {
                        text: "DevTools"
                        font.family: Typography.fontFamily
                        font.pixelSize: 12
                        font.weight: Font.DemiBold
                        color: Theme.systemPrimary
                    }

                    Rectangle {
                        Layout.preferredHeight: 18
                        Layout.preferredWidth: Math.min(130, metaLbl.implicitWidth + 10)
                        radius: 4
                        color: Theme.isDark ? "#1fffffff" : "#12000000"

                        Text {
                            id: metaLbl
                            anchors.fill: parent
                            anchors.leftMargin: 5
                            anchors.rightMargin: 5
                            verticalAlignment: Text.AlignVCenter
                            text: Theme.activeThemeId + " · " + (Theme.isDark ? "dark" : "light")
                            font.family: Typography.fontFamily
                            font.pixelSize: 10
                            color: Theme.systemSecondary
                            elide: Text.ElideRight
                        }
                    }

                    Item { Layout.fillWidth: true }

                    HeaderIconBtn {
                        label: "Bounds"
                        active: Theme.themeDebugShowBounds
                        onClicked: Theme.themeDebugShowBounds = !Theme.themeDebugShowBounds
                    }

                    HeaderIconBtn {
                        label: inspectorRoot.dockMode === "float" ? "Float" : (inspectorRoot.dockMode === "right" ? "Right" : "Bottom")
                        onClicked: {
                            if (inspectorRoot.dockMode === "float") inspectorRoot.dockMode = "right"
                            else if (inspectorRoot.dockMode === "right") inspectorRoot.dockMode = "bottom"
                            else {
                                inspectorRoot.dockMode = "float"
                                Qt.callLater(inspectorRoot.clampFloatPosition)
                            }
                        }
                    }

                    HeaderIconBtn {
                        iconSource: "qrc:/icons/actions/refresh.svg"
                        onClicked: {
                            if (inspectorRoot.appBridge) inspectorRoot.appBridge.reload_themes()
                            else Theme.refreshThemes()
                            inspectorRoot.loadCssFromDisk(false)
                            inspectorRoot.showToast("Reloaded themes")
                        }
                    }

                    HeaderIconBtn {
                        iconSource: "qrc:/icons/ui/chevron-down.svg"
                        iconSize: 10
                        iconRotation: inspectorRoot.collapsed ? 0 : 180
                        onClicked: inspectorRoot.collapsed = !inspectorRoot.collapsed
                    }

                    HeaderIconBtn {
                        iconSource: "qrc:/icons/ui/close.svg"
                        iconSize: 10
                        onClicked: {
                            Theme.themeDebugPickerActive = false
                            Theme.themeDebugShowBounds = false
                            Theme.themeDebugEnabled = false
                        }
                    }
                }
            }

            Rectangle {
                visible: !inspectorRoot.collapsed
                Layout.fillWidth: true
                Layout.preferredHeight: 1
                color: Theme.isDark ? "#1fffffff" : "#14000000"
            }

            RowLayout {
                visible: !inspectorRoot.collapsed
                Layout.fillWidth: true
                Layout.leftMargin: 10
                Layout.rightMargin: 10
                Layout.topMargin: 7
                Layout.bottomMargin: 6
                spacing: 5

                TabBtn {
                    tabKey: "elements"
                    label: "Elements"
                }
                TabBtn {
                    tabKey: "css"
                    label: "CSS"
                    showDot: inspectorRoot.cssDirty
                }
                TabBtn {
                    tabKey: "tokens"
                    label: "Tokens (" + inspectorRoot.resolvedTokensList.length + ")"
                }
                TabBtn {
                    tabKey: "diagnostics"
                    label: "Issues (" + inspectorRoot.diagnosticsList.length + ")"
                }
                TabBtn {
                    tabKey: "config"
                    label: "Config"
                }
            }

            RowLayout {
                visible: !inspectorRoot.collapsed && (inspectorRoot.activeTab === "tokens" || inspectorRoot.activeTab === "elements")
                Layout.fillWidth: true
                Layout.leftMargin: 10
                Layout.rightMargin: 10
                Layout.bottomMargin: 6
                spacing: 6

                Rectangle {
                    Layout.fillWidth: true
                    Layout.preferredHeight: 26
                    radius: 6
                    color: Theme.isDark ? "#16ffffff" : "#0c000000"
                    border.width: 1
                    border.color: filterField.activeFocus ? Theme.accentColor : (Theme.isDark ? "#20ffffff" : "#14000000")

                    TextInput {
                        id: filterField
                        anchors.fill: parent
                        anchors.leftMargin: 8
                        anchors.rightMargin: 24
                        verticalAlignment: TextInput.AlignVCenter
                        color: Theme.systemPrimary
                        font.family: Typography.fontFamily
                        font.pixelSize: 11
                        selectByMouse: true
                        text: inspectorRoot.activeTab === "elements" ? inspectorRoot.elementsFilter : inspectorRoot.tokensFilter
                        onTextEdited: {
                            if (inspectorRoot.activeTab === "elements") inspectorRoot.elementsFilter = text
                            else inspectorRoot.tokensFilter = text
                        }

                        Text {
                            anchors.fill: parent
                            verticalAlignment: TextInput.AlignVCenter
                            text: inspectorRoot.activeTab === "elements" ? "Filter selectors or computed properties..." : "Filter design tokens or values..."
                            font: filterField.font
                            color: Theme.systemTertiary
                            visible: filterField.text.length === 0
                        }
                    }

                    Item {
                        visible: (inspectorRoot.activeTab === "elements" ? inspectorRoot.elementsFilter : inspectorRoot.tokensFilter).length > 0
                        anchors.right: parent.right
                        anchors.rightMargin: 5
                        anchors.verticalCenter: parent.verticalCenter
                        width: 16
                        height: 16
                        SvgIcon {
                            anchors.centerIn: parent
                            width: 9
                            height: 9
                            iconWidth: 9
                            iconHeight: 9
                            source: "qrc:/icons/ui/close.svg"
                            iconColor: Theme.systemTertiary
                        }
                        MouseArea {
                            anchors.fill: parent
                            cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                if (inspectorRoot.activeTab === "elements") inspectorRoot.elementsFilter = ""
                                else inspectorRoot.tokensFilter = ""
                            }
                        }
                    }
                }
            }

            Item {
                visible: !inspectorRoot.collapsed && inspectorRoot.activeTab === "css"
                Layout.fillWidth: true
                Layout.fillHeight: true

                ColumnLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 10
                    anchors.bottomMargin: 6
                    spacing: 6

                    RowLayout {
                        Layout.fillWidth: true
                        spacing: 6

                        HeaderIconBtn {
                            label: Theme.activeThemeId === "default" ? "Create & Apply" : "Apply (⌘S)"
                            active: inspectorRoot.cssDirty
                            onClicked: inspectorRoot.applyCssDraft()
                        }

                        HeaderIconBtn {
                            label: "Revert"
                            onClicked: {
                                inspectorRoot.loadCssFromDisk(true)
                                inspectorRoot.showToast("Reverted to disk")
                            }
                        }

                        HeaderIconBtn {
                            label: "+ " + ((inspectorRoot.inspectedElement && inspectorRoot.inspectedElement.selector) ? inspectorRoot.inspectedElement.selector : "Rule")
                            onClicked: inspectorRoot.insertSelectorBlock(inspectorRoot.inspectedElement ? inspectorRoot.inspectedElement.selector : "PlayerBar")
                        }

                        Item { Layout.fillWidth: true }

                        Rectangle {
                            visible: Theme.activeThemeId === "default"
                            Layout.preferredWidth: 130
                            Layout.preferredHeight: 22
                            radius: 5
                            color: Theme.isDark ? "#16ffffff" : "#0c000000"
                            border.width: 1
                            border.color: Theme.isDark ? "#24ffffff" : "#18000000"

                            TextInput {
                                anchors.fill: parent
                                anchors.leftMargin: 6
                                anchors.rightMargin: 6
                                verticalAlignment: TextInput.AlignVCenter
                                color: Theme.systemPrimary
                                font.family: inspectorRoot.monoFont
                                font.pixelSize: 10
                                selectByMouse: true
                                text: inspectorRoot.newThemeName
                                onTextChanged: inspectorRoot.newThemeName = text
                            }
                        }
                    }

                    Rectangle {
                        Layout.fillWidth: true
                        Layout.fillHeight: true
                        radius: 8
                        color: Theme.isDark ? "#0d0e12" : "#ffffff"
                        border.width: 1
                        border.color: cssEditor.activeFocus ? Theme.accentColor : (Theme.isDark ? "#24ffffff" : "#1c000000")
                        clip: true

                        ScrollView {
                            anchors.fill: parent
                            clip: true

                            TextArea {
                                id: cssEditor
                                text: inspectorRoot.cssDraft
                                onTextChanged: {
                                    if (text !== inspectorRoot.cssDraft) {
                                        inspectorRoot.cssDraft = text
                                        inspectorRoot.cssDirty = true
                                    }
                                }
                                font.family: inspectorRoot.monoFont
                                font.pixelSize: 11
                                color: Theme.systemPrimary
                                selectionColor: Theme.accentColor
                                selectedTextColor: "#ffffff"
                                wrapMode: TextEdit.NoWrap
                                selectByMouse: true
                                background: null
                                padding: 8
                                placeholderText: "/* Write AMuseic CSS here and press Apply (Ctrl/Cmd+S) */"
                            }
                        }
                    }
                }
            }

            ScrollView {
                visible: !inspectorRoot.collapsed && inspectorRoot.activeTab !== "css"
                Layout.fillWidth: true
                Layout.fillHeight: true
                clip: true
                contentWidth: availableWidth

                ColumnLayout {
                    width: parent.width
                    spacing: 6

                    ColumnLayout {
                        visible: inspectorRoot.activeTab === "elements"
                        Layout.fillWidth: true
                        Layout.leftMargin: 10
                        Layout.rightMargin: 10
                        Layout.bottomMargin: 8
                        spacing: 6

                        Rectangle {
                            visible: inspectorRoot.inspectedElement !== null
                            Layout.fillWidth: true
                            Layout.preferredHeight: pickedCol.implicitHeight + 16
                            radius: 8
                            color: Theme.isDark ? "#1a38bdf8" : "#140284c7"
                            border.width: 1
                            border.color: Theme.isDark ? "#5538bdf8" : "#440284c7"

                            ColumnLayout {
                                id: pickedCol
                                anchors.left: parent.left
                                anchors.right: parent.right
                                anchors.top: parent.top
                                anchors.margins: 8
                                spacing: 6

                                RowLayout {
                                    Layout.fillWidth: true
                                    spacing: 6

                                    Text {
                                        text: inspectorRoot.inspectedElement ? (inspectorRoot.inspectedElement.selector || "Element") : ""
                                        font.family: inspectorRoot.monoFont
                                        font.pixelSize: 12
                                        font.weight: Font.Bold
                                        color: Theme.isDark ? "#7dd3fc" : "#0369a1"
                                    }

                                    Text {
                                        Layout.fillWidth: true
                                        text: inspectorRoot.inspectedElement
                                            ? (inspectorRoot.selW + "×" + inspectorRoot.selH + "  @" + inspectorRoot.selX + "," + inspectorRoot.selY)
                                            : ""
                                        font.family: inspectorRoot.monoFont
                                        font.pixelSize: 10
                                        color: Theme.systemSecondary
                                        elide: Text.ElideRight
                                    }

                                    HeaderIconBtn {
                                        iconSource: "qrc:/icons/ui/arrow-down.svg"
                                        iconRotation: -90
                                        iconSize: 10
                                        label: "CSS"
                                        active: true
                                        onClicked: inspectorRoot.exportLivePropsToCss()
                                    }

                                    HeaderIconBtn {
                                        label: "Reset"
                                        onClicked: inspectorRoot.resetLiveProps()
                                    }

                                    HeaderIconBtn {
                                        iconSource: "qrc:/icons/ui/close.svg"
                                        iconSize: 10
                                        onClicked: {
                                            inspectorRoot.inspectedElement = null
                                            inspectorRoot.selValid = false
                                            inspectorRoot.elementsFilter = ""
                                        }
                                    }
                                }

                                Flow {
                                    visible: inspectorRoot.inspectedElement !== null
                                        && Array.isArray(inspectorRoot.inspectedElement.breadcrumbs)
                                        && inspectorRoot.inspectedElement.breadcrumbs.length > 0
                                    Layout.fillWidth: true
                                    spacing: 4

                                    Repeater {
                                        model: (inspectorRoot.inspectedElement && inspectorRoot.inspectedElement.breadcrumbs) ? inspectorRoot.inspectedElement.breadcrumbs : []

                                        Row {
                                            required property var modelData
                                            required property int index
                                            readonly property bool isCurrent: Boolean(inspectorRoot.inspectedElement && inspectorRoot.inspectedElement.targetItem === modelData.item)
                                            spacing: 4

                                            SvgIcon {
                                                visible: parent.index > 0
                                                width: 8
                                                height: 8
                                                iconWidth: 8
                                                iconHeight: 5
                                                rotation: -90
                                                source: "qrc:/icons/ui/chevron-down.svg"
                                                iconColor: Theme.systemTertiary
                                                anchors.verticalCenter: parent.verticalCenter
                                            }

                                            Rectangle {
                                                width: crumbLbl.implicitWidth + 10
                                                height: 18
                                                radius: 4
                                                color: parent.isCurrent
                                                    ? Theme.accentColor
                                                    : (crumbMa.containsMouse ? (Theme.isDark ? "#2affffff" : "#1c000000") : (Theme.isDark ? "#1a000000" : "#12000000"))

                                                Text {
                                                    id: crumbLbl
                                                    anchors.centerIn: parent
                                                    text: modelData.label
                                                    font.family: inspectorRoot.monoFont
                                                    font.pixelSize: 9
                                                    font.weight: parent.parent.isCurrent ? Font.Bold : Font.Normal
                                                    color: parent.parent.isCurrent ? "#ffffff" : Theme.systemPrimary
                                                }

                                                MouseArea {
                                                    id: crumbMa
                                                    anchors.fill: parent
                                                    hoverEnabled: true
                                                    onClicked: inspectorRoot.selectBreadcrumb(modelData)
                                                }
                                            }
                                        }
                                    }
                                }

                                Rectangle {
                                    visible: inspectorRoot.liveItemProps !== null
                                    Layout.fillWidth: true
                                    Layout.preferredHeight: liveGridCol.implicitHeight + 12
                                    radius: 6
                                    color: Theme.isDark ? "#cc0e1015" : "#eeffffff"
                                    border.width: 1
                                    border.color: Theme.isDark ? "#24ffffff" : "#18000000"

                                    ColumnLayout {
                                        id: liveGridCol
                                        anchors.left: parent.left
                                        anchors.right: parent.right
                                        anchors.top: parent.top
                                        anchors.margins: 6
                                        spacing: 5

                                        RowLayout {
                                            Layout.fillWidth: true
                                            spacing: 6

                                            Text {
                                                text: "element.style"
                                                font.family: inspectorRoot.monoFont
                                                font.pixelSize: 10
                                                font.weight: Font.Bold
                                                color: Theme.accentColor
                                            }

                                            Text {
                                                Layout.fillWidth: true
                                                text: inspectorRoot.inspectedElement ? inspectorRoot.inspectedElement.typeName : ""
                                                font.family: inspectorRoot.monoFont
                                                font.pixelSize: 9
                                                color: Theme.systemTertiary
                                                elide: Text.ElideRight
                                            }

                                            HeaderIconBtn {
                                                label: (inspectorRoot.liveItemProps && inspectorRoot.liveItemProps.visible) ? "visible: true" : "visible: false"
                                                active: Boolean(inspectorRoot.liveItemProps && !inspectorRoot.liveItemProps.visible)
                                                onClicked: {
                                                    if (inspectorRoot.liveItemProps) {
                                                        inspectorRoot.setLiveProp("visible", !inspectorRoot.liveItemProps.visible)
                                                    }
                                                }
                                            }
                                        }

                                        GridLayout {
                                            Layout.fillWidth: true
                                            columns: 2
                                            columnSpacing: 8
                                            rowSpacing: 4

                                            NumPropEditor {
                                                propLabel: "opacity"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.opacity : 1
                                                step: 0.1
                                                decimals: 2
                                                minVal: 0
                                                maxVal: 1
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("opacity", v)
                                            }
                                            NumPropEditor {
                                                propLabel: "scale"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.scale : 1
                                                step: 0.05
                                                decimals: 2
                                                minVal: 0.1
                                                maxVal: 3
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("scale", v)
                                            }
                                            NumPropEditor {
                                                propLabel: "width"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.width : 0
                                                step: 8
                                                decimals: 0
                                                minVal: 0
                                                maxVal: 4000
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("width", v)
                                            }
                                            NumPropEditor {
                                                propLabel: "height"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.height : 0
                                                step: 8
                                                decimals: 0
                                                minVal: 0
                                                maxVal: 4000
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("height", v)
                                            }
                                            NumPropEditor {
                                                propLabel: "x"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.x : 0
                                                step: 4
                                                decimals: 0
                                                minVal: -2000
                                                maxVal: 4000
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("x", v)
                                            }
                                            NumPropEditor {
                                                propLabel: "y"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.y : 0
                                                step: 4
                                                decimals: 0
                                                minVal: -2000
                                                maxVal: 4000
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("y", v)
                                            }
                                            NumPropEditor {
                                                propLabel: "rotation"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.rotation : 0
                                                step: 5
                                                decimals: 0
                                                minVal: -360
                                                maxVal: 360
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("rotation", v)
                                            }
                                            NumPropEditor {
                                                propLabel: "z"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.z : 0
                                                step: 1
                                                decimals: 0
                                                minVal: -100
                                                maxVal: 1000
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("z", v)
                                            }
                                            NumPropEditor {
                                                visible: Boolean(inspectorRoot.liveItemProps && inspectorRoot.liveItemProps.hasRadius)
                                                propLabel: "radius"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.radius : 0
                                                step: 2
                                                decimals: 0
                                                minVal: 0
                                                maxVal: 200
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("radius", v)
                                            }
                                            NumPropEditor {
                                                visible: Boolean(inspectorRoot.liveItemProps && inspectorRoot.liveItemProps.hasCornerRadius)
                                                propLabel: "cornerRadius"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.cornerRadius : 0
                                                step: 2
                                                decimals: 0
                                                minVal: 0
                                                maxVal: 200
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("cornerRadius", v)
                                            }
                                            NumPropEditor {
                                                visible: Boolean(inspectorRoot.liveItemProps && inspectorRoot.liveItemProps.hasBorder)
                                                propLabel: "border.w"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.borderWidth : 0
                                                step: 1
                                                decimals: 0
                                                minVal: 0
                                                maxVal: 24
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("border.width", v)
                                            }
                                            NumPropEditor {
                                                visible: Boolean(inspectorRoot.liveItemProps && inspectorRoot.liveItemProps.hasFont)
                                                propLabel: "font.size"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.fontSize : 12
                                                step: 1
                                                decimals: 0
                                                minVal: 6
                                                maxVal: 96
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("font.pixelSize", v)
                                            }
                                            NumPropEditor {
                                                visible: Boolean(inspectorRoot.liveItemProps && inspectorRoot.liveItemProps.hasFont)
                                                propLabel: "font.wt"
                                                propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.fontWeight : 400
                                                step: 100
                                                decimals: 0
                                                minVal: 100
                                                maxVal: 900
                                                onValueCommitted: (v) => inspectorRoot.setLiveProp("font.weight", v)
                                            }
                                        }

                                        StrPropEditor {
                                            visible: Boolean(inspectorRoot.liveItemProps && inspectorRoot.liveItemProps.hasColor)
                                            propLabel: "color"
                                            propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.color : ""
                                            isColorField: true
                                            onValueCommitted: (v) => inspectorRoot.setLiveProp("color", v)
                                        }

                                        StrPropEditor {
                                            visible: Boolean(inspectorRoot.liveItemProps && inspectorRoot.liveItemProps.hasBorder)
                                            propLabel: "border.color"
                                            propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.borderColor : ""
                                            isColorField: true
                                            onValueCommitted: (v) => inspectorRoot.setLiveProp("border.color", v)
                                        }

                                        StrPropEditor {
                                            visible: Boolean(inspectorRoot.liveItemProps && inspectorRoot.liveItemProps.hasText)
                                            propLabel: "text"
                                            propValue: inspectorRoot.liveItemProps ? inspectorRoot.liveItemProps.text : ""
                                            isColorField: false
                                            onValueCommitted: (v) => inspectorRoot.setLiveProp("text", v)
                                        }
                                    }
                                }

                                RowLayout {
                                    Layout.fillWidth: true
                                    spacing: 6

                                    Rectangle {
                                        Layout.fillWidth: true
                                        Layout.preferredHeight: 24
                                        radius: 5
                                        color: Theme.isDark ? "#cc0e1015" : "#ffffff"
                                        border.width: 1
                                        border.color: quickRuleInput.activeFocus ? Theme.accentColor : (Theme.isDark ? "#28ffffff" : "#20000000")

                                        TextInput {
                                            id: quickRuleInput
                                            anchors.fill: parent
                                            anchors.leftMargin: 7
                                            anchors.rightMargin: 7
                                            verticalAlignment: TextInput.AlignVCenter
                                            color: Theme.systemPrimary
                                            font.family: inspectorRoot.monoFont
                                            font.pixelSize: 10
                                            selectByMouse: true
                                            text: inspectorRoot.quickRuleText
                                            onTextChanged: inspectorRoot.quickRuleText = text
                                            onAccepted: inspectorRoot.applyQuickRule()

                                            Text {
                                                anchors.fill: parent
                                                verticalAlignment: TextInput.AlignVCenter
                                                text: "Quick CSS for " + (inspectorRoot.inspectedElement ? inspectorRoot.inspectedElement.selector : "Selector") + ": border-radius: 20px;"
                                                font: quickRuleInput.font
                                                color: Theme.systemTertiary
                                                visible: quickRuleInput.text.length === 0
                                            }
                                        }
                                    }

                                    HeaderIconBtn {
                                        label: "Apply"
                                        onClicked: inspectorRoot.applyQuickRule()
                                    }
                                }
                            }
                        }

                        Rectangle {
                            visible: inspectorRoot.inspectedElement === null && inspectorRoot.resolvedSelectorsList.length === 0
                            Layout.fillWidth: true
                            Layout.preferredHeight: 46
                            radius: 8
                            color: Theme.isDark ? "#0dffffff" : "#07000000"

                            Text {
                                anchors.centerIn: parent
                                text: "Click Pick (or Ctrl+Shift+C) and hover any item — works in Fullscreen too."
                                font.family: Typography.fontFamily
                                font.pixelSize: 11
                                color: Theme.systemSecondary
                            }
                        }

                        Repeater {
                            model: inspectorRoot.resolvedSelectorsList

                            Rectangle {
                                required property var modelData
                                Layout.fillWidth: true
                                Layout.preferredHeight: selCol.implicitHeight + 12
                                radius: 7
                                color: Theme.isDark ? "#0dffffff" : "#07000000"
                                border.width: 1
                                border.color: Theme.isDark ? "#16ffffff" : "#10000000"

                                ColumnLayout {
                                    id: selCol
                                    anchors.left: parent.left
                                    anchors.right: parent.right
                                    anchors.top: parent.top
                                    anchors.margins: 6
                                    spacing: 3

                                    RowLayout {
                                        Layout.fillWidth: true
                                        Text {
                                            text: modelData.selector
                                            font.family: inspectorRoot.monoFont
                                            font.pixelSize: 11
                                            font.weight: Font.Bold
                                            color: Theme.accentColor
                                        }
                                        Item { Layout.fillWidth: true }
                                        Text {
                                            text: "+ CSS"
                                            font.family: Typography.fontFamily
                                            font.pixelSize: 9
                                            font.weight: Font.DemiBold
                                            color: Theme.systemTertiary
                                            MouseArea {
                                                anchors.fill: parent
                                                onClicked: inspectorRoot.insertSelectorBlock(modelData.selector)
                                            }
                                        }
                                    }

                                    Repeater {
                                        model: modelData.props

                                        RowLayout {
                                            required property var modelData
                                            Layout.fillWidth: true
                                            spacing: 6

                                            Text {
                                                Layout.preferredWidth: 135
                                                text: modelData.prop
                                                font.family: inspectorRoot.monoFont
                                                font.pixelSize: 10
                                                color: Theme.systemSecondary
                                                elide: Text.ElideRight
                                            }

                                            Rectangle {
                                                visible: modelData.isColor
                                                Layout.preferredWidth: 10
                                                Layout.preferredHeight: 10
                                                radius: 2
                                                color: modelData.isColor ? modelData.val : "transparent"
                                                border.width: 1
                                                border.color: Theme.isDark ? "#44ffffff" : "#33000000"
                                            }

                                            Text {
                                                Layout.fillWidth: true
                                                text: modelData.val
                                                font.family: inspectorRoot.monoFont
                                                font.pixelSize: 10
                                                color: Theme.systemPrimary
                                                elide: Text.ElideRight

                                                MouseArea {
                                                    anchors.fill: parent
                                                    onClicked: {
                                                        inspectorRoot.copyTextRequested(modelData.prop + ": " + modelData.val + ";")
                                                        inspectorRoot.showToast("Copied " + modelData.prop)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ColumnLayout {
                        visible: inspectorRoot.activeTab === "diagnostics"
                        Layout.fillWidth: true
                        Layout.leftMargin: 10
                        Layout.rightMargin: 10
                        Layout.topMargin: 2
                        Layout.bottomMargin: 8
                        spacing: 6

                        Rectangle {
                            visible: inspectorRoot.diagnosticsList.length === 0
                            Layout.fillWidth: true
                            Layout.preferredHeight: 46
                            radius: 8
                            color: Theme.isDark ? "#1a22c55e" : "#1622c55e"
                            border.width: 1
                            border.color: "#4422c55e"

                            Text {
                                anchors.centerIn: parent
                                text: "No CSS warnings or errors (" + (inspectorRoot.statsObj.blocks || 0) + " blocks parsed)"
                                font.family: Typography.fontFamily
                                font.pixelSize: 11
                                font.weight: Font.Medium
                                color: Theme.isDark ? "#86efac" : "#15803d"
                            }
                        }

                        Repeater {
                            model: inspectorRoot.diagnosticsList

                            Rectangle {
                                required property var modelData
                                readonly property bool isErr: modelData.level === "error"
                                Layout.fillWidth: true
                                Layout.preferredHeight: diagCol.implicitHeight + 14
                                radius: 7
                                color: isErr
                                    ? (Theme.isDark ? "#26ef4444" : "#1aef4444")
                                    : (Theme.isDark ? "#22f59e0b" : "#18f59e0b")
                                border.width: 1
                                border.color: isErr ? "#66ef4444" : "#55f59e0b"

                                ColumnLayout {
                                    id: diagCol
                                    anchors.left: parent.left
                                    anchors.right: parent.right
                                    anchors.top: parent.top
                                    anchors.margins: 7
                                    spacing: 3

                                    RowLayout {
                                        Layout.fillWidth: true
                                        spacing: 6

                                        Text {
                                            text: parent.parent.parent.isErr ? "ERROR" : "WARN"
                                            font.family: Typography.fontFamily
                                            font.pixelSize: 9
                                            font.weight: Font.Bold
                                            color: parent.parent.parent.isErr ? "#f87171" : "#fbbf24"
                                        }

                                        Text {
                                            text: modelData.code || ""
                                            font.family: inspectorRoot.monoFont
                                            font.pixelSize: 10
                                            font.weight: Font.DemiBold
                                            color: Theme.systemPrimary
                                        }

                                        Text {
                                            Layout.fillWidth: true
                                            text: modelData.selector ? ("[" + modelData.selector + "]") : ""
                                            font.family: inspectorRoot.monoFont
                                            font.pixelSize: 10
                                            color: Theme.systemTertiary
                                            elide: Text.ElideRight
                                        }
                                    }

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.message || ""
                                        font.family: Typography.fontFamily
                                        font.pixelSize: 11
                                        color: Theme.systemSecondary
                                        wrapMode: Text.WordWrap
                                    }
                                }
                            }
                        }
                    }

                    ColumnLayout {
                        visible: inspectorRoot.activeTab === "tokens"
                        Layout.fillWidth: true
                        Layout.leftMargin: 10
                        Layout.rightMargin: 10
                        Layout.bottomMargin: 8
                        spacing: 4

                        Repeater {
                            model: inspectorRoot.resolvedTokensList

                            Rectangle {
                                required property var modelData
                                Layout.fillWidth: true
                                Layout.preferredHeight: 26
                                radius: 5
                                color: tokMouse.containsMouse
                                    ? (Theme.isDark ? "#1affffff" : "#12000000")
                                    : (Theme.isDark ? "#0dffffff" : "#08000000")

                                RowLayout {
                                    anchors.fill: parent
                                    anchors.leftMargin: 8
                                    anchors.rightMargin: 8
                                    spacing: 8

                                    Text {
                                        Layout.preferredWidth: 165
                                        text: modelData.key
                                        font.family: inspectorRoot.monoFont
                                        font.pixelSize: 10
                                        font.weight: Font.Medium
                                        color: Theme.systemPrimary
                                        elide: Text.ElideRight
                                    }

                                    Rectangle {
                                        visible: modelData.isColor
                                        Layout.preferredWidth: 12
                                        Layout.preferredHeight: 12
                                        radius: 3
                                        color: modelData.isColor ? modelData.value : "transparent"
                                        border.width: 1
                                        border.color: Theme.isDark ? "#44ffffff" : "#33000000"
                                    }

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.value
                                        font.family: inspectorRoot.monoFont
                                        font.pixelSize: 10
                                        color: Theme.systemSecondary
                                        elide: Text.ElideRight
                                    }
                                }

                                MouseArea {
                                    id: tokMouse
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    onClicked: {
                                        inspectorRoot.copyTextRequested(modelData.value)
                                        inspectorRoot.showToast("Copied " + modelData.value)
                                    }
                                }
                            }
                        }
                    }

                    ColumnLayout {
                        visible: inspectorRoot.activeTab === "config"
                        Layout.fillWidth: true
                        Layout.leftMargin: 10
                        Layout.rightMargin: 10
                        Layout.bottomMargin: 8
                        spacing: 4

                        Text {
                            visible: Theme.activeThemeDir.length > 0
                            Layout.fillWidth: true
                            text: "Path: " + Theme.activeThemeDir
                            font.family: inspectorRoot.monoFont
                            font.pixelSize: 10
                            color: Theme.systemTertiary
                            wrapMode: Text.WrapAnywhere
                        }

                        Repeater {
                            model: inspectorRoot.configEntriesList

                            Rectangle {
                                required property var modelData
                                Layout.fillWidth: true
                                Layout.preferredHeight: 26
                                radius: 5
                                color: Theme.isDark ? "#0dffffff" : "#08000000"

                                RowLayout {
                                    anchors.fill: parent
                                    anchors.leftMargin: 8
                                    anchors.rightMargin: 8
                                    spacing: 6

                                    Text {
                                        Layout.preferredWidth: 54
                                        text: modelData.section
                                        font.family: inspectorRoot.monoFont
                                        font.pixelSize: 9
                                        font.weight: Font.Bold
                                        color: Theme.accentColor
                                    }

                                    Text {
                                        Layout.preferredWidth: 130
                                        text: modelData.key
                                        font.family: inspectorRoot.monoFont
                                        font.pixelSize: 10
                                        color: Theme.systemPrimary
                                        elide: Text.ElideRight
                                    }

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.value
                                        font.family: inspectorRoot.monoFont
                                        font.pixelSize: 10
                                        color: Theme.systemSecondary
                                        elide: Text.ElideRight
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Rectangle {
                visible: !inspectorRoot.collapsed
                Layout.fillWidth: true
                Layout.preferredHeight: 34
                color: Theme.isDark ? "#12ffffff" : "#08000000"

                RowLayout {
                    anchors.fill: parent
                    anchors.leftMargin: 10
                    anchors.rightMargin: 16
                    spacing: 6

                    Text {
                        Layout.fillWidth: true
                        text: inspectorRoot.statusToast.length > 0
                            ? inspectorRoot.statusToast
                            : ((inspectorRoot.statsObj.blocks || 0) + " blocks · " + (inspectorRoot.statsObj.tokens || 0) + " tokens · " + (inspectorRoot.statsObj.components || 0) + " selectors")
                        font.family: Typography.fontFamily
                        font.pixelSize: 10
                        color: inspectorRoot.statusToast.length > 0 ? Theme.accentColor : Theme.systemTertiary
                        elide: Text.ElideRight
                    }

                    HeaderIconBtn {
                        label: "Open Folder"
                        onClicked: if (inspectorRoot.appBridge) inspectorRoot.appBridge.open_themes_folder()
                    }

                    HeaderIconBtn {
                        label: inspectorRoot.copiedFlash ? "Copied!" : "Copy JSON"
                        onClicked: {
                            inspectorRoot.copyTextRequested(JSON.stringify(Theme.activeThemeData || ({}), null, 2))
                            inspectorRoot.copiedFlash = true
                            copyFlashTimer.restart()
                        }
                    }
                }
            }
        }

        Item {
            visible: inspectorRoot.dockMode === "float" && !inspectorRoot.collapsed
            anchors.right: parent.right
            anchors.bottom: parent.bottom
            width: 16
            height: 16
            z: 20

            Canvas {
                anchors.fill: parent
                onPaint: {
                    const ctx = getContext("2d")
                    ctx.clearRect(0, 0, width, height)
                    ctx.strokeStyle = Theme.isDark ? "rgba(255,255,255,0.35)" : "rgba(0,0,0,0.30)"
                    ctx.lineWidth = 1.2
                    ctx.beginPath()
                    ctx.moveTo(5, 13); ctx.lineTo(13, 5)
                    ctx.moveTo(9, 13); ctx.lineTo(13, 9)
                    ctx.stroke()
                }
            }

            MouseArea {
                anchors.fill: parent
                preventStealing: true
                cursorShape: Qt.SizeFDiagCursor
                property real startX: 0
                property real startY: 0
                property real startW: 0
                property real startH: 0
                onPressed: (mouse) => {
                    const pt = mapToItem(inspectorRoot, mouse.x, mouse.y)
                    startX = pt.x
                    startY = pt.y
                    startW = panel.width
                    startH = panel.height
                }
                onPositionChanged: (mouse) => {
                    if (!pressed) return
                    const pt = mapToItem(inspectorRoot, mouse.x, mouse.y)
                    inspectorRoot.floatWidth = Math.max(360, Math.min(inspectorRoot.width - panel.x - 12, startW + (pt.x - startX)))
                    inspectorRoot.floatHeight = Math.max(280, Math.min(inspectorRoot.height - panel.y - 12, startH + (pt.y - startY)))
                }
            }
        }
    }

    component NumPropEditor: RowLayout {
        property string propLabel: ""
        property real propValue: 0
        property real step: 1
        property int decimals: 0
        property real minVal: -9999
        property real maxVal: 9999
        signal valueCommitted(real val)
        Layout.fillWidth: true
        spacing: 4

        Text {
            Layout.preferredWidth: 66
            text: propLabel
            font.family: inspectorRoot.monoFont
            font.pixelSize: 10
            color: Theme.systemSecondary
            elide: Text.ElideRight
        }

        Rectangle {
            Layout.preferredWidth: 18
            Layout.preferredHeight: 20
            radius: 4
            color: decMa.containsMouse ? (Theme.isDark ? "#28ffffff" : "#1c000000") : (Theme.isDark ? "#14ffffff" : "#0e000000")
            SvgIcon {
                anchors.centerIn: parent
                width: 10
                height: 10
                iconWidth: 10
                iconHeight: 10
                source: "qrc:/icons/ui/minus.svg"
                iconColor: Theme.systemPrimary
            }
            MouseArea {
                id: decMa
                anchors.fill: parent
                hoverEnabled: true
                onClicked: valueCommitted(Math.max(minVal, Math.min(maxVal, Number((propValue - step).toFixed(decimals)))))
            }
        }

        Rectangle {
            Layout.fillWidth: true
            Layout.preferredHeight: 20
            radius: 4
            color: Theme.isDark ? "#14ffffff" : "#0a000000"
            border.width: 1
            border.color: numInput.activeFocus ? Theme.accentColor : (Theme.isDark ? "#22ffffff" : "#16000000")

            TextInput {
                id: numInput
                anchors.fill: parent
                anchors.leftMargin: 5
                anchors.rightMargin: 5
                verticalAlignment: TextInput.AlignVCenter
                horizontalAlignment: TextInput.AlignHCenter
                color: Theme.systemPrimary
                font.family: inspectorRoot.monoFont
                font.pixelSize: 10
                selectByMouse: true
                text: decimals > 0 ? Number(propValue).toFixed(decimals) : String(Math.round(propValue))
                onAccepted: {
                    const parsed = Number(text)
                    if (!isNaN(parsed)) valueCommitted(Math.max(minVal, Math.min(maxVal, parsed)))
                }
                onActiveFocusChanged: {
                    if (!activeFocus) {
                        const parsed = Number(text)
                        if (!isNaN(parsed) && parsed !== propValue) {
                            valueCommitted(Math.max(minVal, Math.min(maxVal, parsed)))
                        }
                    }
                }
            }
        }

        Rectangle {
            Layout.preferredWidth: 18
            Layout.preferredHeight: 20
            radius: 4
            color: incMa.containsMouse ? (Theme.isDark ? "#28ffffff" : "#1c000000") : (Theme.isDark ? "#14ffffff" : "#0e000000")
            SvgIcon {
                anchors.centerIn: parent
                width: 10
                height: 10
                iconWidth: 10
                iconHeight: 10
                source: "qrc:/icons/actions/add.svg"
                iconColor: Theme.systemPrimary
            }
            MouseArea {
                id: incMa
                anchors.fill: parent
                hoverEnabled: true
                onClicked: valueCommitted(Math.max(minVal, Math.min(maxVal, Number((propValue + step).toFixed(decimals)))))
            }
        }
    }

    component StrPropEditor: RowLayout {
        property string propLabel: ""
        property string propValue: ""
        property bool isColorField: false
        signal valueCommitted(string val)
        Layout.fillWidth: true
        spacing: 6

        Text {
            Layout.preferredWidth: 68
            text: propLabel
            font.family: inspectorRoot.monoFont
            font.pixelSize: 10
            color: Theme.systemSecondary
            elide: Text.ElideRight
        }

        Rectangle {
            visible: isColorField
            Layout.preferredWidth: 14
            Layout.preferredHeight: 14
            radius: 3
            color: isColorField && propValue.length > 0 ? propValue : "transparent"
            border.width: 1
            border.color: Theme.isDark ? "#44ffffff" : "#33000000"
        }

        Rectangle {
            Layout.fillWidth: true
            Layout.preferredHeight: 22
            radius: 4
            color: Theme.isDark ? "#14ffffff" : "#0a000000"
            border.width: 1
            border.color: strInput.activeFocus ? Theme.accentColor : (Theme.isDark ? "#22ffffff" : "#16000000")

            TextInput {
                id: strInput
                anchors.fill: parent
                anchors.leftMargin: 6
                anchors.rightMargin: 6
                verticalAlignment: TextInput.AlignVCenter
                color: Theme.systemPrimary
                font.family: inspectorRoot.monoFont
                font.pixelSize: 10
                selectByMouse: true
                text: propValue
                onAccepted: valueCommitted(text)
                onActiveFocusChanged: {
                    if (!activeFocus && text !== propValue) valueCommitted(text)
                }
            }
        }
    }

    component HeaderIconBtn: Rectangle {
        property string label: ""
        property url iconSource: ""
        property real iconRotation: 0
        property int iconSize: 11
        property bool active: false
        signal clicked()
        Layout.preferredHeight: 22
        Layout.preferredWidth: Math.max(22, btnRow.implicitWidth + 10)
        radius: 5
        color: active
            ? Theme.accentColor
            : (btnMouse.containsMouse ? (Theme.isDark ? "#28ffffff" : "#1c000000") : (Theme.isDark ? "#16ffffff" : "#10000000"))

        RowLayout {
            id: btnRow
            anchors.centerIn: parent
            spacing: 4

            SvgIcon {
                visible: iconSource.toString().length > 0
                Layout.preferredWidth: iconSize
                Layout.preferredHeight: iconSize
                iconWidth: iconSize
                iconHeight: iconSize
                rotation: iconRotation
                source: iconSource
                iconColor: active ? "#ffffff" : Theme.systemPrimary
            }

            Text {
                visible: label.length > 0
                text: label
                font.family: Typography.fontFamily
                font.pixelSize: 10
                font.weight: Font.Medium
                color: active ? "#ffffff" : Theme.systemPrimary
            }
        }

        MouseArea {
            id: btnMouse
            anchors.fill: parent
            hoverEnabled: true
            onClicked: parent.clicked()
        }
    }

    component TabBtn: Rectangle {
        property string label: ""
        property string tabKey: ""
        property bool showDot: false
        readonly property bool selected: inspectorRoot.activeTab === tabKey
        Layout.fillWidth: true
        Layout.preferredHeight: 24
        radius: 6
        color: selected ? Theme.accentColor : (tabMouse.containsMouse ? (Theme.isDark ? "#18ffffff" : "#10000000") : (Theme.isDark ? "#0effffff" : "#08000000"))

        RowLayout {
            anchors.centerIn: parent
            spacing: 4

            Text {
                text: label
                font.family: Typography.fontFamily
                font.pixelSize: 10
                font.weight: selected ? Font.DemiBold : Font.Medium
                color: selected ? "#ffffff" : Theme.systemSecondary
            }

            Rectangle {
                visible: showDot
                Layout.preferredWidth: 5
                Layout.preferredHeight: 5
                radius: 2.5
                color: selected ? "#ffffff" : Theme.accentColor
            }
        }

        MouseArea {
            id: tabMouse
            anchors.fill: parent
            hoverEnabled: true
            onClicked: inspectorRoot.activeTab = tabKey
        }
    }
}
