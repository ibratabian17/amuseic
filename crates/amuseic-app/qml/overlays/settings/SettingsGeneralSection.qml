import QtQuick
import QtQuick.Layouts
import "../../singletons"

// @slot SettingsGeneralSection modal=modal
ColumnLayout {
    required property var modal
    visible: modal.activeSection === "general"
    Layout.fillWidth: true
    spacing: 10

    SettingsSectionTitle { visible: modal.activeSubPage === ""; text: Strings.t("Amuseic.Settings.General.AccountAndRegion") }

    SettingsInsetGroup {
        id: accountGroup
        visible: modal.activeSubPage === ""
        property string pendingAction: ""

        Connections {
            target: modal
            function onIsOpenChanged() {
                if (!modal.isOpen) accountGroup.pendingAction = ""
            }
        }

        SettingsButtonRow {
            title: Strings.t("Amuseic.Settings.General.AppleAccountAndDrm")
            subtitle: {
                if (!modal.isAuthenticated) return Strings.t("Amuseic.Settings.General.NotSignedIn")
                const mode = modal.appleStoreSignedIn
                    ? Strings.t("Amuseic.Settings.General.LoggedInAndroid")
                    : Strings.t("Amuseic.Settings.General.LoggedInWeb")
                return modal.userDisplayName.length > 0 ? (modal.userDisplayName + " · " + mode) : mode
            }
            buttonText: Strings.t("Amuseic.Settings.General.Manage")
            onTriggered: {
                accountGroup.pendingAction = ""
                modal.close()
                modal.openAccountRequested()
            }
        }
        SettingsRowSep {}
        SettingsButtonRow {
            visible: modal.isAuthenticated
            title: Strings.t("Amuseic.Settings.General.ManageSubscription")
            subtitle: Strings.t("Amuseic.Settings.General.ManageSubscriptionDesc")
            buttonText: Strings.t("Amuseic.Settings.General.Open")
            onTriggered: {
                const u = ["https:", "", "apps.apple.com", "account", "subscriptions"].join("/")
                if (typeof appBridge !== "undefined" && appBridge) appBridge.open_external_url(u)
                else Qt.openUrlExternally(u)
            }
        }
        SettingsRowSep { visible: modal.isAuthenticated }
        SettingsButtonRow {
            visible: modal.isAuthenticated
            title: Strings.t("Amuseic.Settings.General.ManageAppleAccount")
            subtitle: Strings.t("Amuseic.Settings.General.ManageAppleAccountDesc")
            buttonText: Strings.t("Amuseic.Settings.General.Open")
            onTriggered: {
                const u = ["https:", "", "account.apple.com"].join("/")
                if (typeof appBridge !== "undefined" && appBridge) appBridge.open_external_url(u)
                else Qt.openUrlExternally(u)
            }
        }
        SettingsRowSep {}
        ColumnLayout {
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.topMargin: 10
            Layout.bottomMargin: 10
            spacing: 8

            ColumnLayout {
                Layout.fillWidth: true
                spacing: 2

                Text {
                    Layout.fillWidth: true
                    text: Strings.t("Amuseic.Settings.General.DeviceAuthorization")
                    font.family: Typography.fontFamily
                    font.pixelSize: 13
                    color: Theme.systemPrimary
                }

                Text {
                    Layout.fillWidth: true
                    text: {
                        if (modal.appleStoreSignedIn)
                            return Strings.t("Amuseic.Settings.General.DeviceAuthorizedDesc")
                        if (modal.appleStoreStatus.length > 0
                                && modal.appleStoreStatus !== "Not signed in"
                                && !modal.appleStoreStatus.startsWith("Signed in"))
                            return modal.appleStoreStatus
                        if (modal.appleStoreHasDevice)
                            return Strings.t("Amuseic.Settings.General.DeviceSignedOutSavedDesc")
                        return Strings.t("Amuseic.Settings.General.DeviceWebOnlyDesc")
                    }
                    wrapMode: Text.Wrap
                    font.family: Typography.fontFamily
                    font.pixelSize: 11
                    color: Theme.systemTertiary
                }
            }

            Rectangle {
                visible: modal.appleStoreDeviceLimit
                Layout.fillWidth: true
                implicitHeight: limitTxt.implicitHeight + 14
                radius: 7
                color: Theme.isDark ? "#28ff453a" : "#1aff3b30"
                border.width: 1
                border.color: Theme.destructiveColor

                Text {
                    id: limitTxt
                    anchors.fill: parent
                    anchors.margins: 7
                    text: Strings.t("Amuseic.Settings.General.DeviceLimitBanner")
                    wrapMode: Text.Wrap
                    font.family: Typography.fontFamily
                    font.pixelSize: 11
                    color: Theme.destructiveColor
                }
            }

            Flow {
                visible: accountGroup.pendingAction === ""
                Layout.fillWidth: true
                spacing: 8

                AccountActionPill {
                    visible: modal.appleStoreSignedIn
                    label: Strings.t("Amuseic.Settings.General.SignOutDevice")
                    onClicked: accountGroup.pendingAction = "sign_out"
                }

                AccountActionPill {
                    visible: modal.appleStoreSignedIn || modal.appleStoreHasDevice
                    label: Strings.t("Amuseic.Settings.General.DeauthorizeResetDevice")
                    destructive: true
                    onClicked: accountGroup.pendingAction = "deauthorize"
                }

                AccountActionPill {
                    label: Strings.t("Amuseic.Settings.General.ManageDevices")
                    onClicked: accountGroup.pendingAction = "manage_devices"
                }
            }

            Rectangle {
                visible: accountGroup.pendingAction !== ""
                Layout.fillWidth: true
                implicitHeight: confirmCol.implicitHeight + 16
                radius: 8
                color: accountGroup.pendingAction === "manage_devices"
                    ? (Theme.isDark ? "#14ffffff" : "#0a000000")
                    : (Theme.isDark ? "#20ff453a" : "#12ff3b30")
                border.width: 1
                border.color: accountGroup.pendingAction === "manage_devices"
                    ? (Theme.isDark ? "#22ffffff" : "#18000000")
                    : (Theme.isDark ? "#44ff453a" : "#33ff3b30")

                ColumnLayout {
                    id: confirmCol
                    anchors.left: parent.left
                    anchors.right: parent.right
                    anchors.top: parent.top
                    anchors.margins: 8
                    spacing: 8

                    Text {
                        Layout.fillWidth: true
                        wrapMode: Text.Wrap
                        font.family: Typography.fontFamily
                        font.pixelSize: 11
                        color: accountGroup.pendingAction === "manage_devices"
                            ? Theme.systemSecondary
                            : Theme.destructiveColor
                        text: {
                            if (accountGroup.pendingAction === "sign_out")
                                return Strings.t("Amuseic.Settings.General.ConfirmSignOutDevicePrompt")
                            if (accountGroup.pendingAction === "deauthorize")
                                return Strings.t("Amuseic.Settings.General.ConfirmDeauthorizePrompt")
                            if (accountGroup.pendingAction === "manage_devices")
                                return Strings.t("Amuseic.Settings.General.ConfirmManageDevicesPrompt")
                            return ""
                        }
                    }

                    RowLayout {
                        spacing: 8

                        AccountActionPill {
                            label: {
                                if (accountGroup.pendingAction === "sign_out")
                                    return Strings.t("Amuseic.Settings.General.ConfirmSignOutDeviceBtn")
                                if (accountGroup.pendingAction === "deauthorize")
                                    return Strings.t("Amuseic.Settings.General.ConfirmDeauthorizeBtn")
                                return Strings.t("Amuseic.Settings.General.ConfirmManageDevicesBtn")
                            }
                            destructive: accountGroup.pendingAction !== "manage_devices"
                            onClicked: {
                                const act = accountGroup.pendingAction
                                accountGroup.pendingAction = ""
                                if (act === "sign_out") modal.appleStoreSignOutRequested()
                                else if (act === "deauthorize") modal.appleStoreDeauthorizeRequested()
                                else if (act === "manage_devices") modal.appleStoreManageDevicesRequested()
                            }
                        }

                        AccountActionPill {
                            label: Strings.t("ASE.Web.Music.Cancel")
                            onClicked: accountGroup.pendingAction = ""
                        }
                    }
                }
            }
        }
        SettingsRowSep {}
        SettingsButtonRow {
            title: Strings.t("Amuseic.Settings.General.StorefrontAndRegion")
            subtitle: modal.currentStorefront.toUpperCase() + " · " + modal.currentLanguage
            buttonText: Strings.t("Amuseic.Settings.General.Change")
            onTriggered: {
                modal.close()
                modal.openLocaleRequested()
            }
        }
        SettingsRowSep {}
        SettingsPopupSelectRow {
            title: Strings.t("Amuseic.Settings.General.Language")
            currentValue: Theme.appLanguage
            options: Strings.availableLanguages()
            onOptionSelected: (val) => Theme.appLanguage = val
        }
    }

    SettingsSectionTitle { visible: modal.activeSubPage === ""; text: Strings.t("Amuseic.Settings.General.Startup"); topGap: 6 }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        SettingsPopupSelectRow {
            title: Strings.t("Amuseic.Settings.General.StartTab")
            subtitle: Strings.t("Amuseic.Settings.General.StartTabDesc")
            currentValue: Theme.startupRoute
            options: [
                { value: "/home", label: Strings.t("ASE.Web.Music.Home.Pageheader") },
                { value: "/library/recently-added", label: Strings.t("ASE.Web.Music.SideBar.RecentlyAdded") },
                { value: "/library/songs", label: Strings.t("ASE.Web.Music.SideBar.Songs") },
                { value: "/library/albums", label: Strings.t("ASE.Web.Music.SideBar.Album") },
                { value: "/library/artist/all", label: Strings.t("ASE.Web.Music.SideBar.Artists") },
                { value: "/new", label: Strings.t("ASE.Web.Music.New.Pageheader") },
                { value: "/radio", label: Strings.t("ASE.Web.Music.Radio.Pageheader") },
                { value: "/search", label: Strings.t("ASE.Web.Music.Search.Pageheader") }
            ]
            onOptionSelected: (v) => Theme.startupRoute = v
        }
    }

    SettingsSectionTitle { visible: modal.activeSubPage === ""; text: Strings.t("Amuseic.Settings.General.LibraryAndHistory"); topGap: 6 }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.General.UseListeningHistory")
            subtitle: Strings.t("Amuseic.Settings.General.UseListeningHistoryDesc")
            checked: Theme.useListeningHistory
            onToggled: (v) => Theme.useListeningHistory = v
        }
        SettingsRowSep {}
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.General.AddPlaylistSongs")
            subtitle: Strings.t("Amuseic.Settings.General.AddPlaylistSongsDesc")
            checked: Theme.libraryAddPlaylistSongs
            onToggled: (v) => Theme.libraryAddPlaylistSongs = v
        }
        SettingsRowSep {}
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.General.AddFavoriteSongs")
            subtitle: Strings.t("Amuseic.Settings.General.AddFavoriteSongsDesc")
            checked: Theme.libraryAddFavoriteSongs
            onToggled: (v) => Theme.libraryAddFavoriteSongs = v
        }
        SettingsRowSep {}
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.General.DownloadPins")
            subtitle: Strings.t("Amuseic.Settings.General.DownloadPinsDesc")
            checked: Theme.downloadPinsEnabled
            onToggled: (v) => Theme.downloadPinsEnabled = v
        }
    }

    SettingsInsetGroup {
        id: sidebarSectionsGroup
        visible: modal.activeSubPage === "sidebar"
        readonly property var sectionLabels: ({
            "recently_added": Strings.t("ASE.Web.Music.SideBar.RecentlyAdded"),
            "artists": Strings.t("ASE.Web.Music.SideBar.Artists"),
            "albums": Strings.t("ASE.Web.Music.SideBar.Album"),
            "songs": Strings.t("ASE.Web.Music.SideBar.Songs"),
            "downloaded": Strings.t("Amuseic.Offline.Downloaded"),
            "music_videos": Strings.t("ASE.Web.Music.SideBar.MusicVideos"),
            "made_for_you": Strings.t("ASE.Web.Music.MadeForYou"),
            "composers": Strings.t("Amuseic.Library.Composers"),
            "genres": Strings.t("Amuseic.Library.Genres"),
            "compilations": Strings.t("Amuseic.Library.Compilations"),
            "tv_and_movies": Strings.t("Amuseic.Library.TvAndMovies")
        })
        Repeater {
            model: {
                const _order = Theme.librarySectionOrder
                const ordered = Theme.normalizedLibrarySectionOrder()
                const out = []
                for (let i = 0; i < ordered.length; i++) {
                    const k = ordered[i]
                    out.push({ key: k, label: sidebarSectionsGroup.sectionLabels[k] || k })
                }
                return out
            }
            delegate: ColumnLayout {
                required property var modelData
                required property int index
                Layout.fillWidth: true
                spacing: 0

                SettingsRowSep { visible: index > 0 }

                SettingsSwitchRow {
                    title: modelData.label
                    checked: Theme.isLibrarySectionVisible(modelData.key)
                    onToggled: (v) => Theme.setLibrarySectionVisible(modelData.key, v)
                }
            }
        }
    }

    SettingsInsetGroup {
        id: restrictionsGroup
        visible: modal.activeSubPage === "restrictions"
        property bool unlocked: Theme.restrictionsPinHash.length === 0
        property string pinMode: ""
        property string pinError: ""

        Connections {
            target: modal
            function onIsOpenChanged() {
                if (!modal.isOpen) {
                    restrictionsGroup.pinMode = ""
                    restrictionsGroup.pinError = ""
                    restrictionsGroup.unlocked = Theme.restrictionsPinHash.length === 0
                }
            }
        }

        SettingsButtonRow {
            title: Strings.t("Amuseic.Settings.Restrictions.PasscodeLock")
            subtitle: Theme.restrictionsPinHash.length === 0
                ? Strings.t("Amuseic.Settings.Restrictions.PasscodeOffDesc")
                : (restrictionsGroup.unlocked
                    ? Strings.t("Amuseic.Settings.Restrictions.PasscodeUnlockedDesc")
                    : Strings.t("Amuseic.Settings.Restrictions.PasscodeLockedDesc"))
            buttonText: Theme.restrictionsPinHash.length === 0
                ? Strings.t("Amuseic.Settings.Restrictions.SetPasscode")
                : (restrictionsGroup.unlocked
                    ? Strings.t("Amuseic.Settings.Restrictions.RemovePasscode")
                    : Strings.t("Amuseic.Settings.Restrictions.Unlock"))
            onTriggered: {
                restrictionsGroup.pinError = ""
                pinField.text = ""
                if (Theme.restrictionsPinHash.length === 0) {
                    restrictionsGroup.pinMode = restrictionsGroup.pinMode === "set" ? "" : "set"
                } else if (restrictionsGroup.unlocked) {
                    restrictionsGroup.pinMode = restrictionsGroup.pinMode === "remove" ? "" : "remove"
                } else {
                    restrictionsGroup.pinMode = restrictionsGroup.pinMode === "unlock" ? "" : "unlock"
                }
                if (restrictionsGroup.pinMode.length > 0) pinField.forceActiveFocus()
            }
        }

        ColumnLayout {
            visible: restrictionsGroup.pinMode.length > 0
            Layout.fillWidth: true
            Layout.leftMargin: 14
            Layout.rightMargin: 14
            Layout.bottomMargin: 10
            spacing: 8

            RowLayout {
                Layout.fillWidth: true
                spacing: 8

                Rectangle {
                    Layout.fillWidth: true
                    height: 30
                    radius: 7
                    color: Theme.pageBg
                    border.width: 1
                    border.color: pinField.activeFocus ? Theme.accentColor : Theme.navigationBorderColor

                    TextInput {
                        id: pinField
                        anchors.fill: parent
                        anchors.leftMargin: 10
                        anchors.rightMargin: 10
                        verticalAlignment: Text.AlignVCenter
                        echoMode: TextInput.Password
                        maximumLength: 8
                        font.family: Typography.fontFamily
                        font.pixelSize: 13
                        color: Theme.systemPrimary
                        onAccepted: confirmPinBtn.trigger()
                    }
                }

                Rectangle {
                    id: confirmPinBtn
                    width: confirmPinTxt.implicitWidth + 22
                    height: 30
                    radius: 7
                    color: confirmPinMouse.containsMouse ? Qt.darker(Theme.accentColor, 1.08) : Theme.accentColor

                    function trigger() {
                        const p = String(pinField.text || "").trim()
                        if (p.length < 4) {
                            restrictionsGroup.pinError = Strings.t("Amuseic.Settings.Restrictions.PinTooShort")
                            return
                        }
                        if (restrictionsGroup.pinMode === "set") {
                            Theme.restrictionsPinHash = appBridge.hash_restrictions_pin(p)
                            restrictionsGroup.unlocked = false
                            restrictionsGroup.pinMode = ""
                            restrictionsGroup.pinError = ""
                        } else if (restrictionsGroup.pinMode === "unlock") {
                            if (appBridge.verify_restrictions_pin(p, Theme.restrictionsPinHash)) {
                                restrictionsGroup.unlocked = true
                                restrictionsGroup.pinMode = ""
                                restrictionsGroup.pinError = ""
                            } else {
                                restrictionsGroup.pinError = Strings.t("Amuseic.Settings.Restrictions.PinIncorrect")
                            }
                        } else if (restrictionsGroup.pinMode === "remove") {
                            if (appBridge.verify_restrictions_pin(p, Theme.restrictionsPinHash)) {
                                Theme.restrictionsPinHash = ""
                                restrictionsGroup.unlocked = true
                                restrictionsGroup.pinMode = ""
                                restrictionsGroup.pinError = ""
                            } else {
                                restrictionsGroup.pinError = Strings.t("Amuseic.Settings.Restrictions.PinIncorrect")
                            }
                        }
                        pinField.text = ""
                    }

                    Text {
                        id: confirmPinTxt
                        anchors.centerIn: parent
                        text: Strings.t("Amuseic.Settings.Restrictions.Confirm")
                        font.family: Typography.fontFamily
                        font.pixelSize: 12
                        font.weight: Font.DemiBold
                        color: "#ffffff"
                    }

                    MouseArea {
                        id: confirmPinMouse
                        anchors.fill: parent
                        hoverEnabled: true
                        onClicked: confirmPinBtn.trigger()
                    }
                }
            }

            Text {
                visible: restrictionsGroup.pinError.length > 0
                text: restrictionsGroup.pinError
                font.family: Typography.fontFamily
                font.pixelSize: 11
                color: Theme.systemRed
            }
        }

        SettingsRowSep {}

        SettingsSwitchRow {
            enabled: restrictionsGroup.unlocked
            opacity: enabled ? 1.0 : 0.45
            title: Strings.t("Amuseic.Settings.General.AllowExplicitContent")
            subtitle: Strings.t("Amuseic.Settings.General.AllowExplicitContentDesc")
            checked: Theme.allowExplicitContent
            onToggled: (v) => Theme.allowExplicitContent = v
        }

        SettingsRowSep {}

        SettingsSwitchRow {
            enabled: restrictionsGroup.unlocked
            opacity: enabled ? 1.0 : 0.45
            title: Strings.t("Amuseic.Settings.Restrictions.RestrictMusicVideos")
            subtitle: Strings.t("Amuseic.Settings.Restrictions.RestrictMusicVideosDesc")
            checked: Theme.restrictionsRestrictMusicVideos
            onToggled: (v) => Theme.restrictionsRestrictMusicVideos = v
        }

        SettingsRowSep {}

        SettingsPopupSelectRow {
            enabled: restrictionsGroup.unlocked
            opacity: enabled ? 1.0 : 0.45
            title: Strings.t("Amuseic.Settings.Restrictions.MoviesRating")
            currentValue: Theme.restrictionsMoviesRating
            options: [
                { value: "allow_all", label: Strings.t("Amuseic.Settings.Restrictions.AllowAll") },
                { value: "pg13", label: "PG-13" },
                { value: "pg", label: "PG" },
                { value: "g", label: "G" },
                { value: "dont_allow", label: Strings.t("Amuseic.Settings.Restrictions.DontAllow") }
            ]
            onOptionSelected: (v) => Theme.restrictionsMoviesRating = v
        }

        SettingsRowSep {}

        SettingsPopupSelectRow {
            enabled: restrictionsGroup.unlocked
            opacity: enabled ? 1.0 : 0.45
            title: Strings.t("Amuseic.Settings.Restrictions.TvRating")
            currentValue: Theme.restrictionsTvRating
            options: [
                { value: "allow_all", label: Strings.t("Amuseic.Settings.Restrictions.AllowAll") },
                { value: "tv14", label: "TV-14" },
                { value: "tvpg", label: "TV-PG" },
                { value: "tvg", label: "TV-G" },
                { value: "dont_allow", label: Strings.t("Amuseic.Settings.Restrictions.DontAllow") }
            ]
            onOptionSelected: (v) => Theme.restrictionsTvRating = v
        }
    }

    SettingsSectionTitle {
        visible: modal.activeSubPage === ""
        text: Strings.t("Amuseic.Settings.Notifications.SectionTitle")
        topGap: 6
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.Notifications.SongChanges")
            subtitle: Strings.t("Amuseic.Settings.Notifications.SongChangesDesc")
            checked: Theme.notifySongChanges
            onToggled: (v) => Theme.notifySongChanges = v
        }
        SettingsRowSep { visible: modal.isAuthenticated }
        SettingsSwitchRow {
            visible: modal.isAuthenticated
            title: Strings.t("Amuseic.Settings.Notifications.ArtistsAndShows")
            subtitle: Strings.t("Amuseic.Settings.Notifications.ArtistsAndShowsDesc")
            checked: Theme.notifyArtistsAndShows
            onToggled: (v) => {
                Theme.notifyArtistsAndShows = v
                modal.notificationSettingsChanged(Theme.notifyArtistsAndShows, Theme.notifyFriends)
            }
        }
        SettingsRowSep { visible: modal.isAuthenticated }
        SettingsSwitchRow {
            visible: modal.isAuthenticated
            title: Strings.t("Amuseic.Settings.Notifications.Friends")
            subtitle: Strings.t("Amuseic.Settings.Notifications.FriendsDesc")
            checked: Theme.notifyFriends
            onToggled: (v) => {
                Theme.notifyFriends = v
                modal.notificationSettingsChanged(Theme.notifyArtistsAndShows, Theme.notifyFriends)
            }
        }
    }

    SettingsSectionTitle { visible: modal.activeSubPage === ""; text: Strings.t("Amuseic.Settings.General.WindowAndAccessibility"); topGap: 6 }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.General.MiniPlayerOnTop")
            checked: Theme.miniPlayerOnTop
            onToggled: (v) => Theme.miniPlayerOnTop = v
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === ""
        Layout.topMargin: 4

        SettingsNavRow {
            title: Strings.t("Amuseic.Settings.General.SidebarSections")
            onTriggered: modal.openSubPage("sidebar", Strings.t("Amuseic.Settings.General.SidebarSections"))
        }
        SettingsRowSep {}
        SettingsNavRow {
            title: Strings.t("Amuseic.Settings.General.ContentRestrictions")
            valueText: Theme.restrictionsPinHash.length === 0 ? Strings.t("ASE.Web.IPod.Settings.Value.Off") : ""
            onTriggered: modal.openSubPage("restrictions", Strings.t("Amuseic.Settings.General.ContentRestrictions"))
        }
        SettingsRowSep {}
        SettingsNavRow {
            title: Strings.t("Amuseic.Settings.General.CastingAndTv")
            onTriggered: modal.openSubPage("casting", Strings.t("Amuseic.Settings.General.CastingAndTv"))
        }
        SettingsRowSep {}
        SettingsNavRow {
            title: Strings.t("Amuseic.Settings.General.KeyboardShortcuts")
            onTriggered: modal.openSubPage("shortcuts", Strings.t("Amuseic.Settings.General.KeyboardShortcuts"))
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === "casting"
        SettingsSwitchRow {
            enabled: modal.castFfmpegAvailable
            opacity: modal.castFfmpegAvailable ? 1.0 : 0.52
            title: Strings.t("Amuseic.Settings.General.CastTvVisuals")
            subtitle: Strings.t(modal.castFfmpegAvailable
                ? "Amuseic.Settings.General.CastTvVisualsDesc"
                : "Amuseic.Settings.General.CastTvVisualsRequiresFfmpeg")
            checked: modal.castFfmpegAvailable && Theme.castTvVisuals
            onToggled: (v) => { if (modal.castFfmpegAvailable) Theme.castTvVisuals = v }
        }
        SettingsRowSep { visible: modal.castFfmpegAvailable && Theme.castTvVisuals }
        SettingsPopupSelectRow {
            visible: modal.castFfmpegAvailable && Theme.castTvVisuals
            title: Strings.t("Amuseic.Settings.General.CastTvQuality")
            subtitle: Strings.t("Amuseic.Settings.General.CastTvQualityDesc")
            currentValue: Theme.castTvPreset
            options: [
                { value: "1080p60", label: Strings.t("Amuseic.Settings.General.CastTvQuality1080p60") },
                { value: "1080p30", label: Strings.t("Amuseic.Settings.General.CastTvQuality1080p30") },
                { value: "720p60", label: Strings.t("Amuseic.Settings.General.CastTvQuality720p60") },
                { value: "720p30", label: Strings.t("Amuseic.Settings.General.CastTvQuality720p30") }
            ]
            onOptionSelected: (val) => Theme.castTvPreset = val
        }
        SettingsRowSep { visible: modal.castFfmpegAvailable && Theme.castTvVisuals }
        SettingsInlineSliderRow {
            visible: modal.castFfmpegAvailable && Theme.castTvVisuals
            title: Strings.t("Amuseic.Settings.General.CastTvBitrate")
            value: Theme.castTvBitrateKbps
            from: 2500
            to: 16000
            stepSize: 500
            valueText: Strings.t("Amuseic.Settings.General.CastTvBitrateValue", { mbps: (Theme.castTvBitrateKbps / 1000.0).toFixed(1) })
            onMovedValue: (v) => Theme.castTvBitrateKbps = Math.max(2500, Math.min(16000, Math.round(v / 500) * 500))
        }
        SettingsRowSep {}
        SettingsSwitchRow {
            title: Strings.t("Amuseic.Settings.General.CastLocalScreen")
            subtitle: Strings.t("Amuseic.Settings.General.CastLocalScreenDesc")
            checked: Theme.castLocalScreen
            onToggled: (v) => Theme.castLocalScreen = v
        }
    }

    SettingsInsetGroup {
        visible: modal.activeSubPage === "shortcuts"
        ShortcutRow { label: Strings.t("Amuseic.Settings.General.ShortcutPlayPause"); keys: "Space" }
        SettingsRowSep {}
        ShortcutRow { label: Strings.t("Amuseic.Settings.General.ShortcutLyrics"); keys: "L" }
        SettingsRowSep {}
        ShortcutRow { label: Strings.t("Amuseic.Settings.General.ShortcutQueue"); keys: "Q" }
        SettingsRowSep {}
        ShortcutRow { label: Strings.t("Amuseic.Settings.General.ShortcutFullscreen"); keys: "F" }
        SettingsRowSep {}
        ShortcutRow { label: Strings.t("ASE.Web.Platform.Shared.AccountMenu.Settings"); keys: "⌘ ," }
    }

    component ShortcutRow: RowLayout {
        property string label: ""
        property string keys: ""
        Layout.fillWidth: true
        Layout.leftMargin: 14
        Layout.rightMargin: 14
        Layout.topMargin: 8
        Layout.bottomMargin: 8

        Text {
            Layout.fillWidth: true
            text: label
            font.family: Typography.fontFamily
            font.pixelSize: 13
            color: Theme.systemPrimary
        }

        Rectangle {
            Layout.preferredWidth: Math.max(26, keyTxt.implicitWidth + 14)
            Layout.preferredHeight: 22
            radius: 5
            color: Theme.isDark ? "#18ffffff" : "#0e000000"
            border.width: 1
            border.color: Theme.isDark ? "#16ffffff" : "#12000000"

            Text {
                id: keyTxt
                anchors.centerIn: parent
                text: keys
                font.family: Typography.fontFamily
                font.pixelSize: 11
                font.weight: Font.Medium
                color: Theme.systemSecondary
            }
        }
    }

    component AccountActionPill: Rectangle {
        property string label: ""
        property bool destructive: false
        signal clicked()

        width: pillTxt.implicitWidth + 20
        height: 26
        radius: 6
        color: destructive
            ? (pillMouse.containsMouse ? (Theme.isDark ? "#38ff453a" : "#26ff3b30") : (Theme.isDark ? "#22ff453a" : "#14ff3b30"))
            : (pillMouse.containsMouse ? Theme.systemQuaternary : Theme.systemQuinary)
        border.width: 1
        border.color: destructive
            ? (Theme.isDark ? "#44ff453a" : "#33ff3b30")
            : (Theme.isDark ? "#16ffffff" : "#12000000")

        Text {
            id: pillTxt
            anchors.centerIn: parent
            text: label
            font.family: Typography.fontFamily
            font.pixelSize: 12
            font.weight: Font.Medium
            color: destructive ? Theme.destructiveColor : Theme.systemPrimary
        }

        MouseArea {
            id: pillMouse
            anchors.fill: parent
            hoverEnabled: true
            onClicked: parent.clicked()
        }
    }
}
