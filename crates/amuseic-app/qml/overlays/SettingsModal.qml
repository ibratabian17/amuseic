import QtQuick
import QtQuick.Controls
import QtQuick.Controls.Basic as Basic
import QtQuick.Layouts
import QtQuick.Effects
import "../singletons"
import "../components"
import "./settings"

// @slot SettingsModal appBridge=root.appBridge
Item {
    id: root
    anchors.fill: parent
    z: Theme.zModal
    visible: opacity > 0.01
    opacity: isOpen ? 1.0 : 0.0
    focus: isOpen

    property bool isOpen: false
    property var appBridge: null
    property Item backdropSource: null
    property string currentStorefront: "us"
    property string currentLanguage: "en-GB"
    property bool isAuthenticated: false
    property string userDisplayName: ""
    property bool drmLoaded: false
    property string audioQuality: "aac"
    property bool castFfmpegAvailable: false
    property bool singAvailable: false
    property bool singDownloading: false
    property real singDownloadProgress: 0.0
    property string singStatus: Strings.t("Amuseic.Settings.Audio.SingDefaultStatus")
    property string singBackend: "onnx_gpu"
    property string singModel: "htdemucs"
    property string discordRpcStatus: "Disabled"
    property string lastfmStatus: "Disabled"
    property string listenbrainzStatus: "Disabled"
    property string wrapperStatus: "Not configured"
    property bool appleStoreSignedIn: false
    property string appleStoreStatus: "Not signed in"
    property bool appleStoreNeeds2fa: false
    property string appleStoreDeviceInfo: "No local virtual device provisioned"
    property bool appleStoreHasDevice: false
    property bool appleStoreDeviceLimit: false
    property string lastfmPendingToken: ""
    property string currentTrackTitle: ""
    property string currentTrackArtist: ""
    property string currentTrackAlbum: ""
    property string currentTrackArtwork: ""
    property string activeSection: "general"
    property string activeSubPage: ""
    property string activeSubPageTitle: ""
    property bool mobileShowingDetail: false
    property string searchQuery: ""
    property string cacheFeedback: ""
    property var offlineStats: ({})
    property string offlineStatusMessage: ""
    property bool singTechnicalExpanded: false
    property bool discordAdvancedExpanded: false
    property bool lyricsPromptsExpanded: false
    property bool showGeminiKey: false
    property bool showOpenRouterKey: false
    property bool showDeepLKey: false
    property string lyricsCacheFeedback: ""

    property bool scaleRestartRequired: false
    property bool restartDialogOpen: false
    property bool resetDialogOpen: false
    signal closeRequested()
    signal restartRequested()
    signal revertScaleRequested()
    signal openLocaleRequested()
    signal notificationSettingsChanged(bool artistsAndShows, bool friends)
    signal openAccountRequested()
    signal integrationsChanged()
    signal appleStoreSignInRequested(string email, string password)
    signal appleStoreSubmit2faRequested(string code)
    signal appleStoreSignOutRequested()
    signal appleStoreDeauthorizeRequested()
    signal appleStoreManageDevicesRequested()
    signal startLastfmAuthRequested(string apiKey, string apiSecret)
    signal completeLastfmAuthRequested(string apiKey, string apiSecret, string token)
    signal disconnectLastfmRequested()
    signal validateListenbrainzTokenRequested(string token)
    signal disconnectListenbrainzRequested()
    signal audioQualitySelected(string quality)
    signal enableSingRequested()
    signal disableSingRequested(bool deleteCache)
    signal singBackendSelected(string backend)
    signal singModelSelected(string model)
    signal clearLyricsCacheRequested()
    signal clearCacheRequested()
    signal songCacheSettingsChanged(bool enabled, int maxMb)
    signal clearSongCacheRequested()
    signal clearAllOfflineDownloadsRequested()
    signal verifyOfflineLeaseRequested()

    readonly property bool isCompact: sheet.width < 560
    readonly property string normalizedQuery: searchQuery.trim().toLowerCase()
    readonly property bool isSearching: normalizedQuery.length > 0

    function formatBytes(bytes) {
        const n = Number(bytes) || 0
        if (n < 1024) return n + " B"
        if (n < 1024 * 1024) return (n / 1024).toFixed(1) + " KB"
        if (n < 1024 * 1024 * 1024) return (n / (1024 * 1024)).toFixed(1) + " MB"
        return (n / (1024 * 1024 * 1024)).toFixed(2) + " GB"
    }

    function sectionTitle(sectionId) {
        if (sectionId === "audio") return Strings.t("Amuseic.Settings.Nav.Playback")
        if (sectionId === "eq") return Strings.t("Amuseic.Settings.Nav.Equalizer")
        if (sectionId === "lyrics") return Strings.t("ASE.Web.Music.MediaComponents.Lyrics.Header")
        if (sectionId === "appearance") return Strings.t("Amuseic.Settings.Nav.Appearance")
        if (sectionId === "integrations") return Strings.t("Amuseic.Settings.Nav.Integrations")
        if (sectionId === "advanced") return Strings.t("Amuseic.Settings.Nav.Advanced")
        if (sectionId === "updates") return Strings.t("Amuseic.Settings.Updates.Title")
        return Strings.t("Amuseic.Settings.Nav.General")
    }

    function sectionIcon(sectionId) {
        if (sectionId === "audio") return "qrc:/icons/player/play.svg"
        if (sectionId === "eq") return "qrc:/icons/player/volume.svg"
        if (sectionId === "lyrics") return "qrc:/icons/player/lyrics.svg"
        if (sectionId === "appearance") return "qrc:/icons/actions/sparkles.svg"
        if (sectionId === "integrations") return "qrc:/icons/actions/copy-link.svg"
        if (sectionId === "advanced") return "qrc:/icons/library/folder.svg"
        if (sectionId === "updates") return "qrc:/icons/actions/download.svg"
        return "qrc:/icons/nav/settings.svg"
    }

    function selectSection(sectionId, subId, subTitle) {
        activeSection = sectionId
        activeSubPage = subId ? subId : ""
        activeSubPageTitle = subTitle ? subTitle : ""
        searchQuery = ""
        mobileShowingDetail = true
        settingsFlickable.contentY = 0
    }

    function openSubPage(subId, title) {
        activeSubPage = subId
        activeSubPageTitle = title || ""
        settingsFlickable.contentY = 0
    }

    function closeSubPage() {
        activeSubPage = ""
        activeSubPageTitle = ""
        settingsFlickable.contentY = 0
    }

    function requestResetDefaults() {
        resetDialogOpen = true
    }

    readonly property var searchEntries: [
        { sectionId: "general", subId: "", title: Strings.t("Amuseic.Settings.General.AccountAndRegion"), keywords: "account region storefront language locale apple" },
        { sectionId: "general", subId: "", title: Strings.t("Amuseic.Settings.General.Startup"), keywords: "startup launch page" },
        { sectionId: "general", subId: "", title: Strings.t("Amuseic.Settings.General.LibraryAndHistory"), keywords: "library history listening" },
        { sectionId: "general", subId: "sidebar", title: Strings.t("Amuseic.Settings.General.SidebarSections"), keywords: "sidebar navigation sections" },
        { sectionId: "general", subId: "restrictions", title: Strings.t("Amuseic.Settings.General.ContentRestrictions"), keywords: "restrictions explicit pin parental" },
        { sectionId: "general", subId: "", title: Strings.t("Amuseic.Settings.General.WindowAndAccessibility"), keywords: "window accessibility tray" },
        { sectionId: "general", subId: "casting", title: Strings.t("Amuseic.Settings.General.CastingAndTv"), keywords: "cast tv airplay dlna chromecast" },
        { sectionId: "general", subId: "shortcuts", title: Strings.t("Amuseic.Settings.General.KeyboardShortcuts"), keywords: "keyboard shortcuts hotkeys" },
        { sectionId: "audio", subId: "", title: Strings.t("Amuseic.Settings.Audio.SectionTitle"), keywords: "audio quality lossless hi-res aac sound check" },
        { sectionId: "audio", subId: "", title: Strings.t("Amuseic.Settings.Audio.SpatialAudioSection"), keywords: "spatial dolby atmos" },
        { sectionId: "audio", subId: "", title: Strings.t("Amuseic.Settings.Audio.DownloadsSection"), keywords: "downloads offline quality" },
        { sectionId: "audio", subId: "", title: Strings.t("Amuseic.Settings.Audio.TransitionsSection"), keywords: "crossfade automix transitions gapless" },
        { sectionId: "audio", subId: "sing", title: Strings.t("Amuseic.Settings.Audio.SingMode"), keywords: "sing karaoke vocal onnx gpu cpu" },
        { sectionId: "eq", subId: "", title: Strings.t("Amuseic.Settings.Eq.Presets"), keywords: "equalizer eq preset flat bass" },
        { sectionId: "eq", subId: "protection", title: Strings.t("Amuseic.Settings.Eq.ProtectionSection"), keywords: "limiter protection preamp clipping" },
        { sectionId: "eq", subId: "tone", title: Strings.t("Amuseic.Settings.Eq.ToneFilterSection"), keywords: "tone filter treble bass" },
        { sectionId: "eq", subId: "stereo", title: Strings.t("Amuseic.Settings.Eq.StereoStageSection"), keywords: "stereo stage width balance" },
        { sectionId: "lyrics", subId: "", title: Strings.t("Amuseic.Settings.Lyrics.TextSizeSection"), keywords: "lyrics text size font scale" },
        { sectionId: "lyrics", subId: "", title: Strings.t("Amuseic.Settings.Lyrics.ReadingSection"), keywords: "lyrics reading romanization pronunciation" },
        { sectionId: "lyrics", subId: "sources", title: Strings.t("Amuseic.Settings.Lyrics.SourcesSection"), keywords: "lyrics sources providers priority" },
        { sectionId: "lyrics", subId: "translation", title: Strings.t("Amuseic.Settings.Lyrics.TranslationSection"), keywords: "lyrics translation gemini openrouter deepl ai" },
        { sectionId: "appearance", subId: "", title: Strings.t("Amuseic.Settings.Appearance.ThemeSection"), keywords: "theme dark light auto accent scale" },
        { sectionId: "appearance", subId: "custom_themes", title: Strings.t("Amuseic.Settings.Appearance.CustomThemesSection"), keywords: "custom themes installed css qml" },
        { sectionId: "appearance", subId: "community_themes", title: Strings.t("Amuseic.Settings.Appearance.CommunityThemesSection"), keywords: "community themes github discover" },
        { sectionId: "appearance", subId: "", title: Strings.t("Amuseic.Settings.Appearance.VisualEffectsSection"), keywords: "visual effects blur glass ambient tint" },
        { sectionId: "appearance", subId: "", title: Strings.t("Amuseic.Settings.Appearance.AccessibilitySection"), keywords: "accessibility contrast reduced motion" },
        { sectionId: "integrations", subId: "discord", title: Strings.t("Amuseic.Settings.Integrations.DiscordSection"), keywords: "discord rpc rich presence" },
        { sectionId: "integrations", subId: "lastfm", title: Strings.t("Amuseic.Settings.Integrations.LastfmSection"), keywords: "lastfm scrobble" },
        { sectionId: "integrations", subId: "listenbrainz", title: Strings.t("Amuseic.Settings.Integrations.ListenbrainzSection"), keywords: "listenbrainz scrobble" },
        { sectionId: "integrations", subId: "wrapper", title: Strings.t("Amuseic.Settings.Integrations.WrapperSection"), keywords: "wrapper server url" },
        { sectionId: "advanced", subId: "", title: Strings.t("Amuseic.Settings.Advanced.StorageAndCache"), keywords: "storage artwork cache clear" },
        { sectionId: "advanced", subId: "", title: Strings.t("Amuseic.Settings.Advanced.SongCacheSection"), keywords: "song cache limit temporary" },
        { sectionId: "advanced", subId: "", title: Strings.t("Amuseic.Settings.Advanced.OfflineDownloadsSection"), keywords: "offline downloads lease verify" },
        { sectionId: "advanced", subId: "", title: Strings.t("Amuseic.Settings.Advanced.LyricsDebugSection"), keywords: "lyrics debug timing offset" },
        { sectionId: "advanced", subId: "", title: Strings.t("Amuseic.Settings.Advanced.ResetAllPreferences"), keywords: "reset defaults preferences" },
        { sectionId: "updates", subId: "", title: Strings.t("Amuseic.Settings.Updates.Title"), keywords: "update updates updater version release stable nightly github" }
    ]

    readonly property var filteredSearchEntries: {
        if (!isSearching) return []
        const q = normalizedQuery
        const results = []
        for (let i = 0; i < searchEntries.length; i++) {
            const entry = searchEntries[i]
            const secTitle = sectionTitle(entry.sectionId).toLowerCase()
            if (entry.title.toLowerCase().indexOf(q) !== -1
                || secTitle.indexOf(q) !== -1
                || entry.keywords.indexOf(q) !== -1) {
                results.push(entry)
            }
        }
        return results
    }

    // @style-prop SettingsModal background
    readonly property color sheetBg: Theme.increasedContrast
        ? (Theme.isDark ? "#242428" : "#f5f5f7")
        : (Theme.isDark ? "#e6242428" : "#f2f5f5f7")
    // @style-prop "SettingsModal > .sidebar" background
    readonly property color railBg: Theme.increasedContrast
        ? (Theme.isDark ? "#1d1d21" : "#ececf0")
        : (Theme.isDark ? "#eb1d1d21" : "#f2ececf0")
    // @style-prop "SettingsModal > .group" background
    readonly property color groupBg: Theme.isDark ? "#0dffffff" : "#ffffff"
    // @style-prop "SettingsModal > .group" borderColor
    readonly property color groupBorder: Theme.isDark ? "#16ffffff" : "#12000000"
    // @style-prop "SettingsModal > .divider" background
    readonly property color rowDivider: Theme.isDark ? "#12ffffff" : "#0e000000"

    function open(section) {
        searchQuery = ""
        activeSubPage = ""
        activeSubPageTitle = ""
        resetDialogOpen = false
        if (section && section.length > 0) {
            activeSection = section
            mobileShowingDetail = true
        } else {
            mobileShowingDetail = false
        }
        settingsFlickable.contentY = 0
        mobileListFlickable.contentY = 0
        isOpen = true
    }

    function close() {
        if (scaleRestartRequired && !restartDialogOpen) {
            restartDialogOpen = true
            return
        }
        restartDialogOpen = false
        resetDialogOpen = false
        isOpen = false
        closeRequested()
    }

    onActiveSectionChanged: {
        activeSubPage = ""
        activeSubPageTitle = ""
        settingsFlickable.contentY = 0
        if (activeSection === "updates" && appBridge && !appBridge.update_checked && !appBridge.update_checking) {
            appBridge.check_for_updates(Theme.updateChannel)
        }
    }

    Keys.onEscapePressed: (event) => {
        if (!root.isOpen) return
        event.accepted = true
        if (root.resetDialogOpen) {
            root.resetDialogOpen = false
        } else if (root.restartDialogOpen) {
            root.restartDialogOpen = false
        } else if (root.isSearching) {
            root.searchQuery = ""
        } else if (root.activeSubPage.length > 0) {
            root.closeSubPage()
        } else if (root.isCompact && root.mobileShowingDetail) {
            root.mobileShowingDetail = false
        } else {
            root.close()
        }
    }

    Behavior on opacity {
        NumberAnimation { duration: Theme.reducedMotion ? 0 : 150; easing.type: Easing.OutQuad }
    }

    // @style SettingsModal::backdrop
    Rectangle {
        anchors.fill: parent
        color: Theme.isDark ? "#88000000" : "#44000000"

        MouseArea {
            anchors.fill: parent
            acceptedButtons: Qt.AllButtons
            hoverEnabled: true
            onClicked: root.close()
        }
        WheelHandler {
            acceptedDevices: PointerDevice.AllDevices
            onWheel: (wheel) => { wheel.accepted = true }
        }
    }

    Item {
        id: sheet
        anchors.centerIn: parent
        width: Math.min(780, parent.width - 32)
        height: Math.min(600, parent.height - 48)
        scale: root.isOpen ? 1.0 : 0.97

        Behavior on scale {
            enabled: !Theme.reducedMotion
            SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
        }

        // @style-prop SettingsModal borderRadius
        readonly property int modalRadius: 12

        Rectangle {
            id: sheetMask
            anchors.fill: parent
            radius: sheet.modalRadius
            visible: false
            layer.enabled: root.visible
        }

        // @style SettingsModal kind=shadow keep-radius
        RectShadow {
            visible: true
            radius: sheet.modalRadius
            offsetX: 0
            offsetY: 10
            blur: 40
            spread: 0
            color: "#66000000"
            hollow: true
        }

        // @style SettingsModal kind=backdrop blur-default=0.95 keep-radius
        GlassBackdrop {
            anchors.fill: parent
            visible: !Theme.increasedContrast && root.backdropSource !== null
            sourceItem: root.backdropSource
            live: root.visible && !Theme.increasedContrast && root.backdropSource !== null
            blurStrength: 0.95
            saturation: 1.15
            downscale: 2.0
            cornerRadius: sheet.modalRadius
            sourceRect: {
                if (!root.backdropSource) return Qt.rect(0, 0, 1, 1)
                const bw = root.backdropSource.width
                const bh = root.backdropSource.height
                if (bw <= 0 || bh <= 0) return Qt.rect(0, 0, 1, 1)
                const srcOffsetY = root.backdropSource.parent ? root.backdropSource.parent.y : 0
                return Qt.rect(
                    Math.max(0, Math.min(bw - 1, sheet.x)),
                    Math.max(0, Math.min(bh - 1, sheet.y - srcOffsetY)),
                    Math.max(1, sheet.width),
                    Math.max(1, sheet.height)
                )
            }
        }

        Item {
            anchors.fill: parent
            layer.enabled: root.visible
            layer.effect: MultiEffect {
                maskEnabled: true
                maskSource: sheetMask
            }

            MouseArea {
                anchors.fill: parent
                acceptedButtons: Qt.AllButtons
                hoverEnabled: true
            }

            RowLayout {
                anchors.fill: parent
                spacing: 0

                // Left navigation rail (Desktop / 2-pane mode)
                Rectangle {
                    visible: !root.isCompact
                    Layout.preferredWidth: 212
                    Layout.fillHeight: true
                    color: root.railBg

                    ColumnLayout {
                        anchors.fill: parent
                        anchors.leftMargin: 10
                        anchors.rightMargin: 10
                        anchors.topMargin: 14
                        anchors.bottomMargin: 12
                        spacing: 3

                        Text {
                            text: Strings.t("ASE.Web.Platform.Shared.AccountMenu.Settings")
                            font.family: Typography.fontFamily
                            font.pixelSize: 13
                            font.weight: Font.DemiBold
                            color: Theme.systemTertiary
                            Layout.leftMargin: 8
                            Layout.bottomMargin: 6
                        }

                        // @style "SettingsModal Input" focus=sidebarSearchInput.activeFocus
                        Rectangle {
                            Layout.fillWidth: true
                            Layout.preferredHeight: 30
                            Layout.bottomMargin: 8
                            radius: 7
                            color: Theme.isDark ? "#12ffffff" : "#0c000000"
                            border.width: 1
                            border.color: sidebarSearchInput.activeFocus
                                ? Theme.accentColor
                                : (Theme.isDark ? "#16ffffff" : "#12000000")

                            RowLayout {
                                anchors.fill: parent
                                anchors.leftMargin: 9
                                anchors.rightMargin: 7
                                spacing: 6

                                SvgIcon {
                                    Layout.preferredWidth: 12
                                    Layout.preferredHeight: 12
                                    iconWidth: 12
                                    iconHeight: 12
                                    source: "qrc:/icons/nav/search.svg"
                                    iconColor: Theme.systemTertiary
                                }

                                // @style "SettingsModal Input" kind=text focus=sidebarSearchInput.activeFocus
                                TextInput {
                                    id: sidebarSearchInput
                                    Layout.fillWidth: true
                                    verticalAlignment: Text.AlignVCenter
                                    text: root.searchQuery
                                    onTextEdited: root.searchQuery = text
                                    font.family: Typography.fontFamily
                                    font.pixelSize: 12
                                    color: Theme.systemPrimary
                                    selectionColor: Theme.accentColor
                                    selectedTextColor: "#ffffff"
                                    clip: true

                                    Text {
                                        anchors.fill: parent
                                        verticalAlignment: Text.AlignVCenter
                                        visible: sidebarSearchInput.text.length === 0
                                        text: Strings.t("ASE.Web.Music.Search.Pageheader")
                                        font.family: Typography.fontFamily
                                        font.pixelSize: 12
                                        color: Theme.systemTertiary
                                        elide: Text.ElideRight
                                    }
                                }

                                Item {
                                    visible: root.searchQuery.length > 0
                                    Layout.preferredWidth: 16
                                    Layout.preferredHeight: 16

                                    SvgIcon {
                                        anchors.centerIn: parent
                                        width: 12
                                        height: 12
                                        iconWidth: 12
                                        iconHeight: 12
                                        source: "qrc:/icons/ui/xmark-circle.svg"
                                        iconColor: sidebarClearM.containsMouse ? Theme.systemPrimary : Theme.systemTertiary
                                    }

                                    MouseArea {
                                        id: sidebarClearM
                                        anchors.fill: parent
                                        hoverEnabled: true
                                        cursorShape: Qt.PointingHandCursor
                                        onClicked: root.searchQuery = ""
                                    }
                                }
                            }
                        }

                        NavTab { label: Strings.t("Amuseic.Settings.Nav.General"); sectionId: "general"; iconSource: "qrc:/icons/nav/settings.svg" }
                        NavTab { label: Strings.t("Amuseic.Settings.Nav.Playback"); sectionId: "audio"; iconSource: "qrc:/icons/player/play.svg" }
                        NavTab { label: Strings.t("Amuseic.Settings.Nav.Equalizer"); sectionId: "eq"; iconSource: "qrc:/icons/player/volume.svg" }
                        NavTab { label: Strings.t("ASE.Web.Music.MediaComponents.Lyrics.Header"); sectionId: "lyrics"; iconSource: "qrc:/icons/player/lyrics.svg" }

                        Rectangle {
                            Layout.fillWidth: true
                            Layout.leftMargin: 8
                            Layout.rightMargin: 8
                            Layout.topMargin: 5
                            Layout.bottomMargin: 5
                            Layout.preferredHeight: 1
                            color: root.rowDivider
                        }

                        NavTab { label: Strings.t("Amuseic.Settings.Nav.Appearance"); sectionId: "appearance"; iconSource: "qrc:/icons/actions/sparkles.svg" }
                        NavTab { label: Strings.t("Amuseic.Settings.Nav.Integrations"); sectionId: "integrations"; iconSource: "qrc:/icons/actions/copy-link.svg" }

                        Rectangle {
                            Layout.fillWidth: true
                            Layout.leftMargin: 8
                            Layout.rightMargin: 8
                            Layout.topMargin: 5
                            Layout.bottomMargin: 5
                            Layout.preferredHeight: 1
                            color: root.rowDivider
                        }

                        NavTab { label: Strings.t("Amuseic.Settings.Nav.Advanced"); sectionId: "advanced"; iconSource: "qrc:/icons/library/folder.svg" }
                        NavTab { label: Strings.t("Amuseic.Settings.Updates.Title"); sectionId: "updates"; iconSource: "qrc:/icons/actions/download.svg" }

                        Item { Layout.fillHeight: true }

                        Item {
                            Layout.fillWidth: true
                            Layout.preferredHeight: 28

                            Text {
                                anchors.left: parent.left
                                anchors.leftMargin: 8
                                anchors.verticalCenter: parent.verticalCenter
                                text: Strings.t("Amuseic.Settings.ResetToDefaults")
                                font.family: Typography.fontFamily
                                font.pixelSize: 12
                                color: resetMouse.containsMouse ? Theme.systemPrimary : Theme.systemTertiary
                            }

                            MouseArea {
                                id: resetMouse
                                anchors.fill: parent
                                hoverEnabled: true
                                cursorShape: Qt.PointingHandCursor
                                onClicked: root.requestResetDefaults()
                            }
                        }
                    }

                    Rectangle {
                        anchors.top: parent.top
                        anchors.bottom: parent.bottom
                        anchors.right: parent.right
                        width: 1
                        color: root.rowDivider
                    }
                }

                // Mobile / Compact 1-pane category overview (Metrolist-style)
                Rectangle {
                    visible: root.isCompact && !root.mobileShowingDetail
                    Layout.fillWidth: true
                    Layout.fillHeight: true
                    color: root.sheetBg

                    ColumnLayout {
                        anchors.fill: parent
                        spacing: 0

                        Item {
                            Layout.fillWidth: true
                            Layout.preferredHeight: 48

                            Text {
                                anchors.left: parent.left
                                anchors.leftMargin: 18
                                anchors.verticalCenter: parent.verticalCenter
                                text: Strings.t("ASE.Web.Platform.Shared.AccountMenu.Settings")
                                font.family: Typography.fontFamily
                                font.pixelSize: 16
                                font.weight: Font.DemiBold
                                color: Theme.systemPrimary
                            }

                            Rectangle {
                                anchors.right: parent.right
                                anchors.rightMargin: 14
                                anchors.verticalCenter: parent.verticalCenter
                                width: 26
                                height: 26
                                radius: 13
                                color: mobileCloseMouse.containsMouse ? Theme.systemQuaternary : "transparent"

                                SvgIcon {
                                    anchors.centerIn: parent
                                    width: 10
                                    height: 10
                                    iconWidth: 10
                                    iconHeight: 10
                                    source: "qrc:/icons/ui/close.svg"
                                    iconColor: Theme.systemSecondary
                                }

                                MouseArea {
                                    id: mobileCloseMouse
                                    anchors.fill: parent
                                    hoverEnabled: true
                                    cursorShape: Qt.PointingHandCursor
                                    onClicked: root.close()
                                }
                            }

                            Rectangle {
                                anchors.left: parent.left
                                anchors.right: parent.right
                                anchors.bottom: parent.bottom
                                height: 1
                                color: root.rowDivider
                            }
                        }

                        Flickable {
                            id: mobileListFlickable
                            Layout.fillWidth: true
                            Layout.fillHeight: true
                            contentWidth: width
                            contentHeight: mobileListCol.implicitHeight + 32
                            clip: true

                            ColumnLayout {
                                id: mobileListCol
                                x: 16
                                y: 14
                                width: parent.width - 32
                                spacing: 10

                                // @style "SettingsModal Input" focus=mobileSearchInput.activeFocus
                                Rectangle {
                                    Layout.fillWidth: true
                                    Layout.preferredHeight: 36
                                    radius: 10
                                    color: root.groupBg
                                    border.width: 1
                                    border.color: mobileSearchInput.activeFocus ? Theme.accentColor : root.groupBorder

                                    RowLayout {
                                        anchors.fill: parent
                                        anchors.leftMargin: 12
                                        anchors.rightMargin: 10
                                        spacing: 8

                                        SvgIcon {
                                            Layout.preferredWidth: 14
                                            Layout.preferredHeight: 14
                                            iconWidth: 14
                                            iconHeight: 14
                                            source: "qrc:/icons/nav/search.svg"
                                            iconColor: Theme.systemTertiary
                                        }

                                        // @style "SettingsModal Input" kind=text focus=mobileSearchInput.activeFocus
                                        TextInput {
                                            id: mobileSearchInput
                                            Layout.fillWidth: true
                                            verticalAlignment: Text.AlignVCenter
                                            text: root.searchQuery
                                            onTextEdited: root.searchQuery = text
                                            font.family: Typography.fontFamily
                                            font.pixelSize: 13
                                            color: Theme.systemPrimary
                                            selectionColor: Theme.accentColor
                                            selectedTextColor: "#ffffff"
                                            clip: true

                                            Text {
                                                anchors.fill: parent
                                                verticalAlignment: Text.AlignVCenter
                                                visible: mobileSearchInput.text.length === 0
                                                text: Strings.t("ASE.Web.Music.Search.Pageheader")
                                                font.family: Typography.fontFamily
                                                font.pixelSize: 13
                                                color: Theme.systemTertiary
                                                elide: Text.ElideRight
                                            }
                                        }

                                        Item {
                                            visible: root.searchQuery.length > 0
                                            Layout.preferredWidth: 18
                                            Layout.preferredHeight: 18

                                            SvgIcon {
                                                anchors.centerIn: parent
                                                width: 13
                                                height: 13
                                                iconWidth: 13
                                                iconHeight: 13
                                                source: "qrc:/icons/ui/xmark-circle.svg"
                                                iconColor: mobileClearM.containsMouse ? Theme.systemPrimary : Theme.systemTertiary
                                            }

                                            MouseArea {
                                                id: mobileClearM
                                                anchors.fill: parent
                                                hoverEnabled: true
                                                cursorShape: Qt.PointingHandCursor
                                                onClicked: root.searchQuery = ""
                                            }
                                        }
                                    }
                                }

                                // Mobile search results
                                SettingsInsetGroup {
                                    visible: root.isSearching && root.filteredSearchEntries.length > 0
                                    Repeater {
                                        model: root.filteredSearchEntries
                                        delegate: ColumnLayout {
                                            required property var modelData
                                            required property int index
                                            Layout.fillWidth: true
                                            spacing: 0

                                            SettingsRowSep { visible: index > 0 }

                                            SettingsNavRow {
                                                iconSource: root.sectionIcon(modelData.sectionId)
                                                title: modelData.title
                                                subtitle: root.sectionTitle(modelData.sectionId)
                                                onTriggered: root.selectSection(modelData.sectionId, modelData.subId, modelData.subId ? modelData.title : "")
                                            }
                                        }
                                    }
                                }

                                Text {
                                    visible: root.isSearching && root.filteredSearchEntries.length === 0
                                    Layout.fillWidth: true
                                    Layout.topMargin: 16
                                    horizontalAlignment: Text.AlignHCenter
                                    text: Strings.t("FUSE.Search.NoResults.PageHeader")
                                    font.family: Typography.fontFamily
                                    font.pixelSize: 13
                                    color: Theme.systemTertiary
                                }

                                // Mobile category list (Metrolist-style grouped inset cards)
                                SettingsSectionTitle {
                                    visible: !root.isSearching
                                    text: Strings.t("Amuseic.Settings.Nav.Playback")
                                    topGap: 4
                                }

                                SettingsInsetGroup {
                                    visible: !root.isSearching
                                    SettingsNavRow {
                                        iconSource: "qrc:/icons/player/play.svg"
                                        title: Strings.t("Amuseic.Settings.Nav.Playback")
                                        subtitle: Strings.t("Amuseic.Settings.Audio.SectionTitle") + ", " + Strings.t("Amuseic.Settings.Audio.TransitionsSection")
                                        onTriggered: root.selectSection("audio")
                                    }
                                    SettingsRowSep {}
                                    SettingsNavRow {
                                        iconSource: "qrc:/icons/player/volume.svg"
                                        title: Strings.t("Amuseic.Settings.Nav.Equalizer")
                                        subtitle: Strings.t("Amuseic.Settings.Eq.Presets") + ", " + Strings.t("Amuseic.Settings.Eq.ToneFilterSection")
                                        onTriggered: root.selectSection("eq")
                                    }
                                    SettingsRowSep {}
                                    SettingsNavRow {
                                        iconSource: "qrc:/icons/player/lyrics.svg"
                                        title: Strings.t("ASE.Web.Music.MediaComponents.Lyrics.Header")
                                        subtitle: Strings.t("Amuseic.Settings.Lyrics.SourcesSection") + ", " + Strings.t("Amuseic.Settings.Lyrics.TranslationSection")
                                        onTriggered: root.selectSection("lyrics")
                                    }
                                }

                                SettingsSectionTitle {
                                    visible: !root.isSearching
                                    text: Strings.t("Amuseic.Settings.Nav.General")
                                    topGap: 4
                                }

                                SettingsInsetGroup {
                                    visible: !root.isSearching
                                    SettingsNavRow {
                                        iconSource: "qrc:/icons/nav/settings.svg"
                                        title: Strings.t("Amuseic.Settings.Nav.General")
                                        subtitle: Strings.t("Amuseic.Settings.General.AccountAndRegion") + ", " + Strings.t("Amuseic.Settings.General.Startup")
                                        onTriggered: root.selectSection("general")
                                    }
                                    SettingsRowSep {}
                                    SettingsNavRow {
                                        iconSource: "qrc:/icons/actions/sparkles.svg"
                                        title: Strings.t("Amuseic.Settings.Nav.Appearance")
                                        subtitle: Strings.t("Amuseic.Settings.Appearance.ThemeSection") + ", " + Strings.t("Amuseic.Settings.Appearance.AccessibilitySection")
                                        onTriggered: root.selectSection("appearance")
                                    }
                                    SettingsRowSep {}
                                    SettingsNavRow {
                                        iconSource: "qrc:/icons/actions/copy-link.svg"
                                        title: Strings.t("Amuseic.Settings.Nav.Integrations")
                                        subtitle: Strings.t("Amuseic.Settings.Integrations.DiscordSection") + ", " + Strings.t("Amuseic.Settings.Integrations.LastfmSection")
                                        onTriggered: root.selectSection("integrations")
                                    }
                                }

                                SettingsSectionTitle {
                                    visible: !root.isSearching
                                    text: Strings.t("Amuseic.Settings.Nav.Advanced")
                                    topGap: 4
                                }

                                SettingsInsetGroup {
                                    visible: !root.isSearching
                                    SettingsNavRow {
                                        iconSource: "qrc:/icons/library/folder.svg"
                                        title: Strings.t("Amuseic.Settings.Nav.Advanced")
                                        subtitle: Strings.t("Amuseic.Settings.Advanced.StorageAndCache") + ", " + Strings.t("Amuseic.Settings.Advanced.OfflineDownloadsSection")
                                        onTriggered: root.selectSection("advanced")
                                    }
                                    SettingsRowSep {}
                                    SettingsNavRow {
                                        iconSource: "qrc:/icons/actions/download.svg"
                                        accentIcon: Boolean(root.appBridge && root.appBridge.update_available)
                                        title: Strings.t("Amuseic.Settings.Updates.Title")
                                        subtitle: {
                                            const b = root.appBridge
                                            if (!b) return ""
                                            if (b.update_checking)
                                                return Strings.t("Amuseic.Settings.Updates.Checking")
                                            if (b.update_available && b.update_latest_version.length > 0)
                                                return Strings.t("Amuseic.Settings.Updates.AvailableSubtitle", { version: b.update_latest_version })
                                            if (b.update_checked && b.update_error.length === 0)
                                                return Strings.t("Amuseic.Settings.Updates.UpToDateSubtitle", { version: b.current_app_version })
                                            return b.current_app_version
                                        }
                                        valueText: root.appBridge && root.appBridge.update_available
                                            ? Strings.t("Amuseic.Settings.Updates.BadgeNew")
                                            : (Theme.updateChannel === "nightly"
                                                ? Strings.t("Amuseic.Settings.Updates.ChannelNightly")
                                                : Strings.t("Amuseic.Settings.Updates.ChannelStable"))
                                        onTriggered: root.selectSection("updates")
                                    }
                                }
                            }
                        }
                    }
                }

                // Detail pane (Desktop right pane, or Mobile drilled-in pane)
                Rectangle {
                    visible: !root.isCompact || root.mobileShowingDetail
                    Layout.fillWidth: true
                    Layout.fillHeight: true
                    color: root.sheetBg

                    ColumnLayout {
                        anchors.fill: parent
                        spacing: 0

                        Item {
                            Layout.fillWidth: true
                            Layout.preferredHeight: 48

                            RowLayout {
                                anchors.fill: parent
                                anchors.leftMargin: (root.isCompact || root.activeSubPage.length > 0) ? 10 : 20
                                anchors.rightMargin: 14
                                spacing: 8

                                Rectangle {
                                    visible: root.isCompact || (root.activeSubPage.length > 0 && !root.isSearching)
                                    Layout.preferredWidth: 28
                                    Layout.preferredHeight: 28
                                    radius: 14
                                    color: backMouse.containsMouse ? Theme.systemQuaternary : "transparent"

                                    SvgIcon {
                                        anchors.centerIn: parent
                                        width: 12
                                        height: 12
                                        iconWidth: 7
                                        iconHeight: 12
                                        source: "qrc:/icons/ui/chevron-left.svg"
                                        iconColor: Theme.systemPrimary
                                    }

                                    MouseArea {
                                        id: backMouse
                                        anchors.fill: parent
                                        hoverEnabled: true
                                        cursorShape: Qt.PointingHandCursor
                                        onClicked: {
                                            if (root.activeSubPage.length > 0) root.closeSubPage()
                                            else root.mobileShowingDetail = false
                                        }
                                    }
                                }

                                Text {
                                    Layout.fillWidth: true
                                    text: (!root.isCompact && root.isSearching)
                                        ? Strings.t("ASE.Web.Music.Search.Pageheader")
                                        : (root.activeSubPage.length > 0 ? root.activeSubPageTitle : root.sectionTitle(root.activeSection))
                                    font.family: Typography.fontFamily
                                    font.pixelSize: 15
                                    font.weight: Font.DemiBold
                                    color: Theme.systemPrimary
                                    elide: Text.ElideRight
                                }

                                Rectangle {
                                    Layout.preferredWidth: 26
                                    Layout.preferredHeight: 26
                                    radius: 13
                                    color: closeMouse.containsMouse ? Theme.systemQuaternary : "transparent"

                                    SvgIcon {
                                        anchors.centerIn: parent
                                        width: 10
                                        height: 10
                                        iconWidth: 10
                                        iconHeight: 10
                                        source: "qrc:/icons/ui/close.svg"
                                        iconColor: Theme.systemSecondary
                                    }

                                    MouseArea {
                                        id: closeMouse
                                        anchors.fill: parent
                                        hoverEnabled: true
                                        cursorShape: Qt.PointingHandCursor
                                        onClicked: root.close()
                                    }
                                }
                            }

                            Rectangle {
                                anchors.left: parent.left
                                anchors.right: parent.right
                                anchors.bottom: parent.bottom
                                height: 1
                                color: root.rowDivider
                            }
                        }

                        Flickable {
                            id: settingsFlickable
                            Layout.fillWidth: true
                            Layout.fillHeight: true
                            contentWidth: width
                            contentHeight: bodyCol.implicitHeight + 36
                            clip: true

                            ScrollBar.vertical: Basic.ScrollBar {
                                id: settingsVScrollBar
                                policy: Basic.ScrollBar.AsNeeded
                                hoverEnabled: true
                                topPadding: 8
                                bottomPadding: 12
                                rightPadding: 4
                                leftPadding: 2
                                background: Item {}
                                contentItem: Rectangle {
                                    implicitWidth: (settingsVScrollBar.hovered || settingsVScrollBar.pressed) ? 7 : 5
                                    implicitHeight: 36
                                    radius: width * 0.5
                                    color: Theme.isDark
                                        ? (settingsVScrollBar.pressed ? "#a6ffffff" : (settingsVScrollBar.hovered ? "#7affffff" : "#4dffffff"))
                                        : (settingsVScrollBar.pressed ? "#8c000000" : (settingsVScrollBar.hovered ? "#66000000" : "#38000000"))
                                    opacity: (settingsVScrollBar.active || settingsVScrollBar.hovered || settingsVScrollBar.pressed) ? 1.0 : 0.0
                                    Behavior on opacity { NumberAnimation { duration: 180; easing.type: Easing.OutCubic } }
                                    Behavior on implicitWidth { NumberAnimation { duration: 120 } }
                                }
                            }

                            ColumnLayout {
                                id: bodyCol
                                x: root.isCompact ? 16 : 22
                                y: 16
                                width: parent.width - (root.isCompact ? 32 : 44)
                                spacing: 12

                                // Desktop search results view
                                SettingsInsetGroup {
                                    visible: !root.isCompact && root.isSearching && root.filteredSearchEntries.length > 0
                                    Repeater {
                                        model: root.filteredSearchEntries
                                        delegate: ColumnLayout {
                                            required property var modelData
                                            required property int index
                                            Layout.fillWidth: true
                                            spacing: 0

                                            SettingsRowSep { visible: index > 0 }

                                            SettingsNavRow {
                                                iconSource: root.sectionIcon(modelData.sectionId)
                                                title: modelData.title
                                                subtitle: root.sectionTitle(modelData.sectionId)
                                                onTriggered: root.selectSection(modelData.sectionId, modelData.subId, modelData.subId ? modelData.title : "")
                                            }
                                        }
                                    }
                                }

                                Text {
                                    visible: !root.isCompact && root.isSearching && root.filteredSearchEntries.length === 0
                                    Layout.fillWidth: true
                                    Layout.topMargin: 24
                                    horizontalAlignment: Text.AlignHCenter
                                    text: Strings.t("FUSE.Search.NoResults.PageHeader")
                                    font.family: Typography.fontFamily
                                    font.pixelSize: 13
                                    color: Theme.systemTertiary
                                }

                                // Normal section content
                                ColumnLayout {
                                    visible: root.isCompact || !root.isSearching
                                    Layout.fillWidth: true
                                    spacing: 12

                                    SettingsGeneralSection { modal: root }
                                    SettingsAudioSection { modal: root }
                                    SettingsEqSection { modal: root }
                                    SettingsLyricsSection { modal: root }
                                    SettingsAppearanceSection { modal: root }
                                    SettingsIntegrationsSection { modal: root }
                                    SettingsAdvancedSection { modal: root }
                                    SettingsUpdatesSection { modal: root }
                                }
                            }
                        }
                    }
                }
            }
        }

        // @style SettingsModal keep-radius skip-transparent
        Rectangle {
            anchors.fill: parent
            radius: sheet.modalRadius
            color: "transparent"
            border.width: 1
            border.color: Theme.isDark ? "#26ffffff" : "#1f000000"
        }
    }

    // @style "SettingsModal > .sidebar > .item" selected=selected hover=tabM.containsMouse radius-cap
    component NavTab: Rectangle {
        property string label: ""
        property string sectionId: ""
        property string iconSource: ""
        readonly property bool selected: !root.isSearching && root.activeSection === sectionId
        Layout.fillWidth: true
        Layout.preferredHeight: 32
        radius: 7
        color: selected
            ? (Theme.isDark ? "#24ffffff" : "#14000000")
            : (tabM.containsMouse ? (Theme.isDark ? "#10ffffff" : "#08000000") : "transparent")

        RowLayout {
            anchors.fill: parent
            anchors.leftMargin: 10
            anchors.rightMargin: 8
            spacing: 9

            // @style "SettingsModal > .sidebar > .item" kind=icon selected=selected
            SvgIcon {
                visible: iconSource.length > 0
                width: 15
                height: 15
                iconWidth: 15
                iconHeight: 15
                source: iconSource
                iconColor: selected ? Theme.accentColor : Theme.systemSecondary
            }

            // @style "SettingsModal > .sidebar > .item" kind=text selected=selected
            Text {
                Layout.fillWidth: true
                text: label
                font.family: Typography.fontFamily
                font.pixelSize: 13
                font.weight: selected ? Font.DemiBold : Font.Normal
                color: selected ? Theme.systemPrimary : Theme.systemSecondary
                elide: Text.ElideRight
            }
        }

        MouseArea {
            id: tabM
            anchors.fill: parent
            hoverEnabled: true
            cursorShape: Qt.PointingHandCursor
            onClicked: root.selectSection(sectionId)
        }
    }

    // Theme-aware UI scale restart confirmation dialog
    Rectangle {
        visible: root.restartDialogOpen
        anchors.fill: parent
        z: 100
        color: Theme.isDark ? "#aa000000" : "#55000000"

        MouseArea {
            anchors.fill: parent
            onClicked: {}
        }

        Rectangle {
            width: Math.min(380, parent.width - 32)
            height: dialogCol.implicitHeight + 36
            anchors.centerIn: parent
            radius: 14
            color: Theme.isDark ? "#242428" : "#ffffff"
            border.width: 1
            border.color: Theme.glassMaterialInnerStroke

            ColumnLayout {
                id: dialogCol
                anchors.fill: parent
                anchors.margins: 18
                spacing: 12

                Text {
                    Layout.fillWidth: true
                    wrapMode: Text.WordWrap
                    text: Strings.t("Amuseic.Settings.Appearance.UiScaleRestartTitle")
                    font.family: Typography.fontFamily
                    font.pixelSize: 15
                    font.weight: Font.DemiBold
                    color: Theme.systemPrimary
                }

                Text {
                    Layout.fillWidth: true
                    wrapMode: Text.WordWrap
                    text: Strings.t("Amuseic.Settings.Appearance.UiScaleRestartBody").replace("{scale}", Math.round(Theme.uiScale * 100))
                    font.family: Typography.fontFamily
                    font.pixelSize: 12
                    color: Theme.systemSecondary
                }

                RowLayout {
                    Layout.fillWidth: true
                    spacing: 8

                    Item { Layout.fillWidth: true }

                    Rectangle {
                        height: 30
                        width: revertText.implicitWidth + 20
                        radius: 8
                        color: revertMouse.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary
                        Text {
                            id: revertText
                            anchors.centerIn: parent
                            text: Strings.t("Amuseic.Settings.Appearance.UiScaleRevert")
                            font.family: Typography.fontFamily
                            font.pixelSize: 12
                            color: Theme.systemPrimary
                        }
                        MouseArea {
                            id: revertMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                root.revertScaleRequested()
                                root.restartDialogOpen = false
                                root.isOpen = false
                                root.closeRequested()
                            }
                        }
                    }

                    Rectangle {
                        height: 30
                        width: restartText.implicitWidth + 20
                        radius: 8
                        color: Theme.accentColor
                        opacity: restartMouse.containsMouse ? 0.88 : 1.0
                        Text {
                            id: restartText
                            anchors.centerIn: parent
                            text: Strings.t("Amuseic.Settings.Appearance.UiScaleRestartNow")
                            font.family: Typography.fontFamily
                            font.pixelSize: 12
                            font.weight: Font.DemiBold
                            color: "#ffffff"
                        }
                        MouseArea {
                            id: restartMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                Theme.saveSettings()
                                root.restartRequested()
                            }
                        }
                    }
                }
            }
        }
    }

    // Theme-aware Reset to Defaults confirmation dialog
    Rectangle {
        visible: root.resetDialogOpen
        anchors.fill: parent
        z: 100
        color: Theme.isDark ? "#aa000000" : "#55000000"

        MouseArea {
            anchors.fill: parent
            onClicked: root.resetDialogOpen = false
        }

        Rectangle {
            width: Math.min(380, parent.width - 32)
            height: resetDialogCol.implicitHeight + 36
            anchors.centerIn: parent
            radius: 14
            color: Theme.isDark ? "#242428" : "#ffffff"
            border.width: 1
            border.color: Theme.glassMaterialInnerStroke

            MouseArea {
                anchors.fill: parent
                onClicked: {}
            }

            ColumnLayout {
                id: resetDialogCol
                anchors.fill: parent
                anchors.margins: 18
                spacing: 12

                Text {
                    Layout.fillWidth: true
                    wrapMode: Text.WordWrap
                    text: Strings.t("Amuseic.Settings.Advanced.ResetAllPreferences")
                    font.family: Typography.fontFamily
                    font.pixelSize: 15
                    font.weight: Font.DemiBold
                    color: Theme.systemPrimary
                }

                Text {
                    Layout.fillWidth: true
                    wrapMode: Text.WordWrap
                    text: Strings.t("Amuseic.Settings.Advanced.ResetAllPreferencesDesc")
                    font.family: Typography.fontFamily
                    font.pixelSize: 12
                    color: Theme.systemSecondary
                }

                RowLayout {
                    Layout.fillWidth: true
                    spacing: 8

                    Item { Layout.fillWidth: true }

                    Rectangle {
                        height: 30
                        width: cancelResetText.implicitWidth + 20
                        radius: 8
                        color: cancelResetMouse.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary
                        Text {
                            id: cancelResetText
                            anchors.centerIn: parent
                            text: Strings.t("ASE.Web.Music.Cancel")
                            font.family: Typography.fontFamily
                            font.pixelSize: 12
                            color: Theme.systemPrimary
                        }
                        MouseArea {
                            id: cancelResetMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: root.resetDialogOpen = false
                        }
                    }

                    Rectangle {
                        height: 30
                        width: confirmResetText.implicitWidth + 20
                        radius: 8
                        color: Theme.destructiveColor
                        opacity: confirmResetMouse.containsMouse ? 0.88 : 1.0
                        Text {
                            id: confirmResetText
                            anchors.centerIn: parent
                            text: Strings.t("Amuseic.Settings.Advanced.ResetDefaults")
                            font.family: Typography.fontFamily
                            font.pixelSize: 12
                            font.weight: Font.DemiBold
                            color: "#ffffff"
                        }
                        MouseArea {
                            id: confirmResetMouse
                            anchors.fill: parent
                            hoverEnabled: true
                            cursorShape: Qt.PointingHandCursor
                            onClicked: {
                                root.resetDialogOpen = false
                                Theme.resetDefaults()
                            }
                        }
                    }
                }
            }
        }
    }
}
