import QtQuick
import QtQuick.Layouts
import "../singletons"
import "../components"

// @slot CollaborationModal
Item {
    id: modal
    property bool isOpen: false
    property Item backdropSource: null
    property bool appleStoreSignedIn: false
    property bool busy: false
    property string errorText: ""

    property string playlistId: ""
    property string playlistTitle: ""
    property string playlistArtworkUrl: ""
    property bool canEdit: false
    property bool hasCollaboration: false
    property bool isHost: false
    property string collaboratorsJson: "[]"
    property string inviteLink: ""
    property int inviteType: 1
    property bool startRequireApproval: false
    property bool linkCopied: false
    property bool _pendingCopyLink: false
    readonly property bool isIndonesian: Strings.t("ASE.Web.Music.Shuffle") === "Acak"

    onInviteLinkChanged: {
        if (modal._pendingCopyLink && modal.inviteLink.length > 0) {
            modal._pendingCopyLink = false
            modal.copyLinkRequested(modal.inviteLink)
            modal.linkCopied = true
            copiedResetTimer.restart()
        }
    }

    readonly property var parsedCollaborators: {
        try {
            const arr = JSON.parse(modal.collaboratorsJson || "[]")
            return Array.isArray(arr) ? arr : []
        } catch (e) {
            return []
        }
    }

    readonly property var activeCollaborators: {
        return modal.parsedCollaborators.filter(function(c) { return !Boolean(c && c.is_pending) })
    }

    readonly property var pendingCollaborators: {
        return modal.parsedCollaborators.filter(function(c) { return Boolean(c && c.is_pending) })
    }

    readonly property bool approvalRequired: modal.inviteType === 2

    signal closed()
    signal clearErrorRequested()
    signal startCollaborationRequested(string playlistId, string playlistTitle, bool requireApproval)
    signal endCollaborationRequested(string playlistId, string playlistTitle)
    signal joinCollaborationRequested(string playlistId, string inviteUrl)
    signal leaveCollaborationRequested(string playlistId)
    signal removeCollaboratorRequested(string playlistId, string socialProfileId)
    signal approveCollaboratorRequested(string playlistId, string socialProfileId, bool approve)
    signal changeInviteTypeRequested(string playlistId, string playlistTitle, bool requireApproval)
    signal resetInviteLinkRequested(string playlistId)
    signal copyLinkRequested(string url)

    function openForPlaylist(payload) {
        modal.playlistId = (payload && payload.id) ? String(payload.id) : ""
        modal.playlistTitle = (payload && payload.title) ? String(payload.title) : ""
        modal.playlistArtworkUrl = (payload && payload.artwork_url) ? String(payload.artwork_url) : ""
        modal.canEdit = Boolean(payload && payload.can_edit)
        modal.hasCollaboration = Boolean(payload && payload.has_collaboration)
        modal.isHost = Boolean(payload && payload.is_host)
        modal.inviteLink = (payload && payload.invite_link) ? String(payload.invite_link) : ""
        modal.inviteType = (payload && Number(payload.invite_type) > 0) ? Number(payload.invite_type) : 1
        modal.collaboratorsJson = (payload && payload.collaborators_json) ? String(payload.collaborators_json) : "[]"
        modal.startRequireApproval = modal.approvalRequired
        modal.linkCopied = false
        modal._pendingCopyLink = false
        joinLinkInput.text = ""
        modal.clearErrorRequested()
        modal.isOpen = true
    }

    function syncFromPage(payload) {
        if (!payload || String(payload.id || "") !== modal.playlistId) return
        modal.playlistTitle = payload.title ? String(payload.title) : modal.playlistTitle
        if (payload.artwork_url) modal.playlistArtworkUrl = String(payload.artwork_url)
        modal.canEdit = Boolean(payload.can_edit)
        modal.hasCollaboration = Boolean(payload.has_collaboration)
        modal.isHost = Boolean(payload.is_host)
        if (payload.invite_link && String(payload.invite_link).length > 0) {
            modal.inviteLink = String(payload.invite_link)
        } else if (!modal.hasCollaboration) {
            modal.inviteLink = ""
        }
        if (Number(payload.invite_type) > 0) {
            modal.inviteType = Number(payload.invite_type)
        }
        modal.collaboratorsJson = payload.collaborators_json ? String(payload.collaborators_json) : "[]"
    }

    function requestClose() {
        if (modal.busy) return
        modal.isOpen = false
        modal.closed()
    }

    anchors.fill: parent
    z: Theme.zModal + 3
    visible: opacity > 0.01
    opacity: isOpen ? 1.0 : 0.0
    enabled: isOpen

    Behavior on opacity {
        NumberAnimation { duration: Theme.reducedMotion ? 0 : 150; easing.type: Easing.OutQuad }
    }

    Timer {
        id: copiedResetTimer
        interval: 2200
        repeat: false
        onTriggered: modal.linkCopied = false
    }

    // @style SettingsModal::backdrop
    Rectangle {
        anchors.fill: parent
        color: Theme.modalScrimColor
    }

    MouseArea {
        anchors.fill: parent
        acceptedButtons: Qt.AllButtons
        hoverEnabled: true
        preventStealing: true
        onClicked: modal.requestClose()
    }

    WheelHandler {
        acceptedDevices: PointerDevice.AllDevices
        onWheel: (wheel) => { wheel.accepted = true }
    }

    // Follows fragment_manage_collaborators.xml + AMuseic modal glass chrome
    Item {
        id: dialogCard
        anchors.centerIn: parent
        width: Math.min(440, parent.width - 40)
        height: Math.min(parent.height - 72, Math.max(300, headerBar.height + contentCol.implicitHeight + 36))
        scale: modal.isOpen ? 1.0 : 0.96

        Behavior on scale {
            enabled: !Theme.reducedMotion
            SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
        }

        // @style SettingsModal kind=shadow
        RectShadow {
            radius: Theme.radiusLg
            offsetY: 16
            blur: 44
            color: Theme.glassMaterialShadowColor
            hollow: true
        }

        // @style SettingsModal kind=backdrop
        GlassBackdrop {
            anchors.fill: parent
            visible: modal.visible && !Theme.increasedContrast && modal.backdropSource !== null
            sourceItem: modal.backdropSource
            live: modal.visible && !Theme.increasedContrast && modal.backdropSource !== null
            blurStrength: Theme.effectiveGlassBlurStrength
            saturation: Theme.effectiveGlassSaturation
            cornerRadius: Theme.radiusLg
            sourceRect: {
                const _deps = dialogCard.x + dialogCard.y + dialogCard.width + dialogCard.height + modal.width + modal.height
                if (!modal.backdropSource || modal.backdropSource.width <= 0 || modal.backdropSource.height <= 0) return Qt.rect(0, 0, 1, 1)
                const pt = dialogCard.mapToItem(modal.backdropSource, 0, 0)
                return Qt.rect(pt.x, pt.y, Math.max(1, dialogCard.width), Math.max(1, dialogCard.height))
            }
        }

        // @style SettingsModal
        Rectangle {
            anchors.fill: parent
            radius: Theme.radiusLg
            color: Theme.increasedContrast
                ? Theme.playerBackground
                : (Theme.isDark ? "#c41e1e23" : "#d8f8f8fa")
            border.width: 1
            border.color: Theme.glassMaterialInnerStroke
        }

        MouseArea {
            anchors.fill: parent
            acceptedButtons: Qt.AllButtons
            hoverEnabled: true
            preventStealing: true
        }

        // Toolbar matching fragment_manage_collaborators.xml: close icon left (keyAccentColor) + title
        Item {
            id: headerBar
            anchors.top: parent.top
            anchors.left: parent.left
            anchors.right: parent.right
            height: 52

            // @style Button.icon hover=closeMouse.containsMouse pressed=closeMouse.pressed morph
            Rectangle {
                id: btnClose
                anchors.left: parent.left
                anchors.leftMargin: 12
                anchors.verticalCenter: parent.verticalCenter
                width: 32
                height: 32
                radius: 16
                color: closeMouse.containsMouse ? Theme.tracklistHoverColor : "transparent"

                // @style Button.icon kind=icon hover=closeMouse.containsMouse pressed=closeMouse.pressed
                SvgIcon {
                    anchors.centerIn: parent
                    source: "qrc:/icons/ui/close.svg"
                    iconWidth: 16
                    iconHeight: 16
                    iconColor: Theme.keyAccentColor
                }

                MouseArea {
                    id: closeMouse
                    anchors.fill: parent
                    enabled: !modal.busy
                    hoverEnabled: true
                    onClicked: modal.requestClose()
                }
            }

            Text {
                anchors.left: btnClose.right
                anchors.leftMargin: 12
                anchors.right: parent.right
                anchors.rightMargin: 20
                anchors.verticalCenter: parent.verticalCenter
                text: modal.hasCollaboration ? "Manage Collaboration" : "Collaborate"
                font.family: Typography.fontFamily
                font.pixelSize: Typography.headlineSize
                font.weight: Font.DemiBold
                color: Theme.systemPrimary
                elide: Text.ElideRight
            }

            Rectangle {
                anchors.left: parent.left
                anchors.right: parent.right
                anchors.bottom: parent.bottom
                height: 1
                color: Theme.navigationBorderColor
            }
        }

        Flickable {
            anchors.top: headerBar.bottom
            anchors.bottom: parent.bottom
            anchors.left: parent.left
            anchors.right: parent.right
            contentWidth: width
            contentHeight: contentCol.implicitHeight + 32
            clip: true
            boundsBehavior: Flickable.StopAtBounds

            ColumnLayout {
                id: contentCol
                width: parent.width - 32
                x: 16
                y: 16
                spacing: 0

                // manage_collab_header.xml: 84dp centered artwork + Title1Emphasized playlist title
                Item {
                    Layout.alignment: Qt.AlignHCenter
                    width: 84
                    height: 84

                    ArtworkImage {
                        anchors.fill: parent
                        sourceUrl: modal.playlistArtworkUrl
                        lazyLoad: false
                        cornerRadius: 5
                    }

                    Rectangle {
                        anchors.fill: parent
                        radius: 5
                        color: "transparent"
                        border.width: 1
                        border.color: Theme.navigationBorderColor
                    }
                }

                Text {
                    Layout.fillWidth: true
                    Layout.topMargin: 12
                    Layout.bottomMargin: 20
                    horizontalAlignment: Text.AlignHCenter
                    text: modal.hasCollaboration
                        ? modal.playlistTitle
                        : (modal.canEdit ? "Invite People to Join" : "Join Playlist?")
                    font.family: Typography.fontFamily
                    font.pixelSize: Typography.title1Size
                    font.weight: Font.Bold
                    color: Theme.systemPrimary
                    wrapMode: Text.WordWrap
                }

                // Store sign-in notice
                Rectangle {
                    visible: !modal.appleStoreSignedIn
                    Layout.fillWidth: true
                    Layout.bottomMargin: 12
                    implicitHeight: storeWarnTxt.implicitHeight + 16
                    radius: Theme.radiusMd
                    color: Theme.systemQuinary
                    border.width: 1
                    border.color: Theme.navigationBorderColor

                    Text {
                        id: storeWarnTxt
                        anchors.fill: parent
                        anchors.margins: 8
                        text: "Sign in to your Apple Music store account in Settings to start or manage playlist collaborations."
                        wrapMode: Text.WordWrap
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.subheadSize
                        color: Theme.systemSecondary
                    }
                }

                // Error banner
                Rectangle {
                    visible: modal.errorText.length > 0
                    Layout.fillWidth: true
                    Layout.bottomMargin: 12
                    implicitHeight: errTxt.implicitHeight + 16
                    radius: Theme.radiusMd
                    color: Theme.systemQuinary
                    border.width: 1
                    border.color: Theme.destructiveColor

                    Text {
                        id: errTxt
                        anchors.fill: parent
                        anchors.margins: 8
                        text: modal.errorText
                        wrapMode: Text.WordWrap
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.subheadSize
                        color: Theme.destructiveColor
                    }
                }

                // === State 1: Not collaborating yet (host/editor) ===
                ColumnLayout {
                    visible: !modal.hasCollaboration && modal.canEdit
                    Layout.fillWidth: true
                    spacing: 12

                    Text {
                        Layout.fillWidth: true
                        horizontalAlignment: Text.AlignHCenter
                        text: "Anyone with the link will be able to edit and reorder songs."
                        wrapMode: Text.WordWrap
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.subheadSize
                        color: Theme.systemSecondary
                    }

                    // collab_upsell_insert_approve_switch.xml: 54dp height platter
                    Rectangle {
                        Layout.fillWidth: true
                        Layout.topMargin: 4
                        height: 54
                        radius: Theme.radiusMd
                        color: Theme.systemQuinary

                        RowLayout {
                            anchors.fill: parent
                            anchors.leftMargin: 16
                            anchors.rightMargin: 16
                            spacing: 12

                            Text {
                                Layout.fillWidth: true
                                text: "Approve Collaborators"
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.bodySize
                                font.weight: Font.DemiBold
                                color: Theme.systemPrimary
                            }

                            Rectangle {
                                width: 44
                                height: 26
                                radius: 13
                                color: modal.startRequireApproval ? Theme.keyAccentColor : Theme.navigationBorderColor
                                Behavior on color { ColorAnimation { duration: Theme.animFadeMs } }

                                Rectangle {
                                    width: 22
                                    height: 22
                                    radius: 11
                                    y: 2
                                    x: modal.startRequireApproval ? 20 : 2
                                    color: "#ffffff"
                                    Behavior on x { NumberAnimation { duration: Theme.animFadeMs; easing.type: Easing.OutCubic } }
                                }

                                MouseArea {
                                    anchors.fill: parent
                                    enabled: !modal.busy
                                    onClicked: modal.startRequireApproval = !modal.startRequireApproval
                                }
                            }
                        }
                    }

                    Text {
                        Layout.fillWidth: true
                        Layout.leftMargin: 16
                        Layout.rightMargin: 16
                        text: modal.startRequireApproval
                            ? "When turned on, you must approve anyone who wants to join this collaborative playlist."
                            : "When turned off, anyone with the link will be able to join."
                        wrapMode: Text.WordWrap
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        color: Theme.systemSecondary
                    }

                    // @style Button.primary hover=startBtnMouse.containsMouse pressed=startBtnMouse.pressed morph
                    Rectangle {
                        Layout.fillWidth: true
                        Layout.topMargin: 8
                        height: 46
                        radius: Theme.radiusMd
                        color: startBtnMouse.containsMouse
                            ? Qt.lighter(Theme.keyAccentColor, 1.08)
                            : Theme.keyAccentColor
                        opacity: (modal.busy || !modal.appleStoreSignedIn) ? 0.45 : 1.0

                        // @style Button.primary kind=text hover=startBtnMouse.containsMouse pressed=startBtnMouse.pressed
                        Text {
                            anchors.centerIn: parent
                            text: modal.busy ? "Starting Collaboration…" : "Start Collaborating"
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.bodySize
                            font.weight: Font.DemiBold
                            color: "#ffffff"
                        }

                        MouseArea {
                            id: startBtnMouse
                            anchors.fill: parent
                            enabled: !modal.busy && modal.appleStoreSignedIn && modal.playlistId.length > 0
                            hoverEnabled: true
                            onClicked: modal.startCollaborationRequested(modal.playlistId, modal.playlistTitle, modal.startRequireApproval)
                        }
                    }
                }

                // === State 2: Active collaboration (manage_collab_header.xml) ===
                ColumnLayout {
                    visible: modal.hasCollaboration
                    Layout.fillWidth: true
                    spacing: 0

                    // Action button (manage_collab_header.xml: Share Invite Link)
                    // 1:1 Android ManageCollabEpoxyController + ManageCollabViewModel:
                    // - Visible when isHost || inviteType == 1 (AnyoneWithLink)
                    // - Enabled only when collaborationInviteUrl (ajCi) is present
                    // - NEVER calls resetCollabInviteURL; only copies/shares the current link
                    // @style Button hover=copyLinkMouse.containsMouse pressed=copyLinkMouse.pressed morph
                    Rectangle {
                        visible: modal.isHost || modal.inviteType === 1
                        Layout.fillWidth: true
                        height: 60
                        radius: Theme.radiusMd
                        color: copyLinkMouse.containsMouse ? Theme.tracklistHoverColor : Theme.systemQuinary
                        opacity: (modal.busy || modal.inviteLink.length === 0) ? 0.45 : 1.0

                        ColumnLayout {
                            anchors.centerIn: parent
                            spacing: 4

                            SvgIcon {
                                Layout.alignment: Qt.AlignHCenter
                                source: modal.linkCopied ? "qrc:/icons/status/checkmark.svg" : "qrc:/icons/actions/share-link.svg"
                                iconWidth: 18
                                iconHeight: 18
                                iconColor: Theme.keyAccentColor
                            }

                            Text {
                                Layout.alignment: Qt.AlignHCenter
                                text: modal.linkCopied
                                    ? (modal.isIndonesian ? "Tautan Disalin" : "Link Copied")
                                    : (modal.isIndonesian ? "Bagikan Tautan Undangan" : "Share Invite Link")
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.caption2Size
                                font.weight: Font.Medium
                                color: Theme.keyAccentColor
                            }
                        }

                        MouseArea {
                            id: copyLinkMouse
                            anchors.fill: parent
                            enabled: !modal.busy && modal.inviteLink.length > 0
                            hoverEnabled: true
                            onClicked: {
                                modal.copyLinkRequested(modal.inviteLink)
                                modal.linkCopied = true
                                copiedResetTimer.restart()
                            }
                        }
                    }

                    // manage_collab_header.xml: link_expiry_text (Android strings: collab_link_expiry + reset_collaboration_subtext_replace)
                    Text {
                        visible: modal.isHost
                        Layout.fillWidth: true
                        Layout.topMargin: 12
                        Layout.bottomMargin: 8
                        textFormat: Text.RichText
                        wrapMode: Text.WordWrap
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        color: Theme.systemSecondary
                        linkColor: Theme.keyAccentColor
                        text: modal.isIndonesian
                            ? ("Tautan kedaluwarsa dalam 7 hari. Untuk mencegah orang bergabung dengan tautan saat ini, <a href='reset' style='color:" + Theme.keyAccentColor + ";text-decoration:none;'>buat tautan baru</a>.")
                            : ("Link expires in 7 days. To prevent people from joining with the current link, <a href='reset' style='color:" + Theme.keyAccentColor + ";text-decoration:none;'>generate new link</a>.")
                        onLinkActivated: {
                            if (!modal.busy && modal.appleStoreSignedIn && modal.playlistId.length > 0) {
                                modal._pendingCopyLink = true
                                modal.resetInviteLinkRequested(modal.playlistId)
                            }
                        }
                    }

                    // Approve Collaborators switch (Host only)
                    Rectangle {
                        visible: modal.isHost
                        Layout.fillWidth: true
                        Layout.topMargin: 8
                        height: 54
                        radius: Theme.radiusMd
                        color: Theme.systemQuinary

                        RowLayout {
                            anchors.fill: parent
                            anchors.leftMargin: 16
                            anchors.rightMargin: 16
                            spacing: 12

                            Text {
                                Layout.fillWidth: true
                                text: "Approve Collaborators"
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.bodySize
                                font.weight: Font.DemiBold
                                color: Theme.systemPrimary
                            }

                            Rectangle {
                                width: 44
                                height: 26
                                radius: 13
                                color: modal.approvalRequired ? Theme.keyAccentColor : Theme.navigationBorderColor
                                opacity: (modal.busy || !modal.appleStoreSignedIn) ? 0.45 : 1.0
                                Behavior on color { ColorAnimation { duration: Theme.animFadeMs } }

                                Rectangle {
                                    width: 22
                                    height: 22
                                    radius: 11
                                    y: 2
                                    x: modal.approvalRequired ? 20 : 2
                                    color: "#ffffff"
                                    Behavior on x { NumberAnimation { duration: Theme.animFadeMs; easing.type: Easing.OutCubic } }
                                }

                                MouseArea {
                                    anchors.fill: parent
                                    enabled: !modal.busy && modal.appleStoreSignedIn && modal.playlistId.length > 0
                                    onClicked: modal.changeInviteTypeRequested(modal.playlistId, modal.playlistTitle, !modal.approvalRequired)
                                }
                            }
                        }
                    }

                    Text {
                        visible: modal.isHost
                        Layout.fillWidth: true
                        Layout.topMargin: 6
                        Layout.leftMargin: 16
                        Layout.rightMargin: 16
                        text: modal.approvalRequired
                            ? "When turned on, you must approve anyone who wants to join the playlist."
                            : (modal.pendingCollaborators.length > 0
                                ? "When turned off, all pending requests will be approved automatically."
                                : "When turned off, anyone with the link will be able to join.")
                        wrapMode: Text.WordWrap
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        color: Theme.systemSecondary
                    }

                    // Pending Approval section (manage_collab_subheader.xml + list_item_collaborator.xml)
                    Text {
                        visible: modal.isHost && modal.pendingCollaborators.length > 0
                        Layout.fillWidth: true
                        Layout.topMargin: 18
                        Layout.bottomMargin: 6
                        text: "PENDING APPROVAL"
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        font.weight: Font.DemiBold
                        color: Theme.systemSecondary
                    }

                    Repeater {
                        model: modal.isHost ? modal.pendingCollaborators : []
                        delegate: Item {
                            required property var modelData
                            Layout.fillWidth: true
                            height: 64

                            RowLayout {
                                anchors.fill: parent
                                spacing: 12

                                // 48dp circular monogram/avatar (collab_badge_diameter)
                                Item {
                                    width: 48
                                    height: 48

                                    Rectangle {
                                        anchors.fill: parent
                                        radius: 24
                                        color: Theme.systemQuinary
                                        visible: !modelData.artwork_url || modelData.artwork_url.length === 0
                                        Text {
                                            anchors.centerIn: parent
                                            text: ((modelData.name || modelData.handle || "?").charAt(0) || "?").toUpperCase()
                                            font.family: Typography.fontFamily
                                            font.pixelSize: Typography.title3Size
                                            font.weight: Font.DemiBold
                                            color: Theme.systemPrimary
                                        }
                                    }

                                    ArtworkImage {
                                        anchors.fill: parent
                                        visible: Boolean(modelData.artwork_url && modelData.artwork_url.length > 0)
                                        sourceUrl: modelData.artwork_url || ""
                                        circular: true
                                        lazyLoad: false
                                        cornerRadius: 24
                                    }
                                }

                                ColumnLayout {
                                    Layout.fillWidth: true
                                    spacing: 2

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.name || modelData.handle || "Collaborator"
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.bodySize
                                        color: Theme.systemPrimary
                                        elide: Text.ElideRight
                                    }

                                    Text {
                                        Layout.fillWidth: true
                                        text: "Wants to Join"
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.subheadSize
                                        color: Theme.systemSecondary
                                        elide: Text.ElideRight
                                    }
                                }

                                RowLayout {
                                    spacing: 6

                                    Rectangle {
                                        implicitWidth: approveTxt.implicitWidth + 20
                                        height: 30
                                        radius: 15
                                        color: Theme.keyAccentColor
                                        opacity: (modal.busy || !modal.appleStoreSignedIn) ? 0.45 : 1.0

                                        Text {
                                            id: approveTxt
                                            anchors.centerIn: parent
                                            text: "Approve"
                                            font.family: Typography.fontFamily
                                            font.pixelSize: Typography.caption1Size
                                            font.weight: Font.DemiBold
                                            color: "#ffffff"
                                        }

                                        MouseArea {
                                            anchors.fill: parent
                                            enabled: !modal.busy && modal.appleStoreSignedIn && Boolean(modelData.id)
                                            onClicked: modal.approveCollaboratorRequested(modal.playlistId, String(modelData.id), true)
                                        }
                                    }

                                    Rectangle {
                                        implicitWidth: declineTxt.implicitWidth + 18
                                        height: 30
                                        radius: 15
                                        color: Theme.systemQuinary
                                        opacity: (modal.busy || !modal.appleStoreSignedIn) ? 0.45 : 1.0

                                        Text {
                                            id: declineTxt
                                            anchors.centerIn: parent
                                            text: "Decline"
                                            font.family: Typography.fontFamily
                                            font.pixelSize: Typography.caption1Size
                                            font.weight: Font.DemiBold
                                            color: Theme.systemPrimary
                                        }

                                        MouseArea {
                                            anchors.fill: parent
                                            enabled: !modal.busy && modal.appleStoreSignedIn && Boolean(modelData.id)
                                            onClicked: modal.approveCollaboratorRequested(modal.playlistId, String(modelData.id), false)
                                        }
                                    }
                                }
                            }

                            Rectangle {
                                anchors.left: parent.left
                                anchors.leftMargin: 60
                                anchors.right: parent.right
                                anchors.bottom: parent.bottom
                                height: 1
                                color: Theme.navigationBorderColor
                            }
                        }
                    }

                    // Active Collaborators section (manage_collab_subheader.xml + list_item_collaborator.xml)
                    Text {
                        Layout.fillWidth: true
                        Layout.topMargin: 18
                        Layout.bottomMargin: 6
                        text: "COLLABORATORS"
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        font.weight: Font.DemiBold
                        color: Theme.systemSecondary
                    }

                    Text {
                        visible: modal.activeCollaborators.length === 0
                        Layout.fillWidth: true
                        Layout.bottomMargin: 12
                        text: "No collaborators listed yet."
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.subheadSize
                        color: Theme.systemSecondary
                    }

                    Repeater {
                        model: modal.activeCollaborators
                        delegate: Item {
                            required property var modelData
                            Layout.fillWidth: true
                            height: 64

                            RowLayout {
                                anchors.fill: parent
                                spacing: 12

                                // 48dp circular monogram/avatar (collab_badge_diameter)
                                Item {
                                    width: 48
                                    height: 48

                                    Rectangle {
                                        anchors.fill: parent
                                        radius: 24
                                        color: Theme.systemQuinary
                                        visible: !modelData.artwork_url || modelData.artwork_url.length === 0
                                        Text {
                                            anchors.centerIn: parent
                                            text: ((modelData.name || modelData.handle || "?").charAt(0) || "?").toUpperCase()
                                            font.family: Typography.fontFamily
                                            font.pixelSize: Typography.title3Size
                                            font.weight: Font.DemiBold
                                            color: Theme.systemPrimary
                                        }
                                    }

                                    ArtworkImage {
                                        anchors.fill: parent
                                        visible: Boolean(modelData.artwork_url && modelData.artwork_url.length > 0)
                                        sourceUrl: modelData.artwork_url || ""
                                        circular: true
                                        lazyLoad: false
                                        cornerRadius: 24
                                    }
                                }

                                ColumnLayout {
                                    Layout.fillWidth: true
                                    spacing: 2

                                    Text {
                                        Layout.fillWidth: true
                                        text: modelData.is_host
                                            ? ((modelData.name || modelData.handle || "Collaborator") + " (Owner)")
                                            : (modelData.name || modelData.handle || "Collaborator")
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.bodySize
                                        color: Theme.systemPrimary
                                        elide: Text.ElideRight
                                    }

                                    Text {
                                        Layout.fillWidth: true
                                        visible: Boolean(modelData.handle && modelData.handle.length > 0)
                                        text: (modelData.handle || "").startsWith("@") ? modelData.handle : ("@" + modelData.handle)
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.subheadSize
                                        color: Theme.systemSecondary
                                        elide: Text.ElideRight
                                    }
                                }

                                Rectangle {
                                    visible: modal.isHost && !Boolean(modelData.is_host) && modal.activeCollaborators.length > 1 && Boolean(modelData.id)
                                    implicitWidth: removeCollabTxt.implicitWidth + 20
                                    height: 30
                                    radius: 15
                                    color: removeCollabMouse.containsMouse ? Theme.tracklistHoverColor : Theme.systemQuinary
                                    opacity: (modal.busy || !modal.appleStoreSignedIn) ? 0.45 : 1.0

                                    Text {
                                        id: removeCollabTxt
                                        anchors.centerIn: parent
                                        text: "Remove"
                                        font.family: Typography.fontFamily
                                        font.pixelSize: Typography.caption1Size
                                        font.weight: Font.DemiBold
                                        color: Theme.destructiveColor
                                    }

                                    MouseArea {
                                        id: removeCollabMouse
                                        anchors.fill: parent
                                        enabled: !modal.busy && modal.appleStoreSignedIn
                                        hoverEnabled: true
                                        onClicked: modal.removeCollaboratorRequested(modal.playlistId, String(modelData.id))
                                    }
                                }
                            }

                            Rectangle {
                                anchors.left: parent.left
                                anchors.leftMargin: 60
                                anchors.right: parent.right
                                anchors.bottom: parent.bottom
                                height: 1
                                color: Theme.navigationBorderColor
                            }
                        }
                    }

                    // Footer: Stop Collaboration (host) / Leave Collaboration (collaborator)
                    // @style Button:destructive hover=stopOrLeaveMouse.containsMouse pressed=stopOrLeaveMouse.pressed morph
                    Rectangle {
                        visible: modal.isHost || modal.canEdit
                        Layout.fillWidth: true
                        Layout.topMargin: 20
                        height: 44
                        radius: Theme.radiusMd
                        color: stopOrLeaveMouse.containsMouse ? Theme.tracklistHoverColor : Theme.systemQuinary
                        opacity: (modal.busy || !modal.appleStoreSignedIn) ? 0.45 : 1.0

                        // @style Button:destructive kind=text hover=stopOrLeaveMouse.containsMouse pressed=stopOrLeaveMouse.pressed
                        Text {
                            anchors.centerIn: parent
                            text: modal.busy
                                ? "Working…"
                                : (modal.isHost ? "Stop Collaboration" : "Leave Collaboration")
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.bodySize
                            font.weight: Font.DemiBold
                            color: Theme.destructiveColor
                        }

                        MouseArea {
                            id: stopOrLeaveMouse
                            anchors.fill: parent
                            enabled: !modal.busy && modal.appleStoreSignedIn && modal.playlistId.length > 0
                            hoverEnabled: true
                            onClicked: {
                                if (modal.isHost) {
                                    modal.endCollaborationRequested(modal.playlistId, modal.playlistTitle)
                                } else {
                                    modal.leaveCollaborationRequested(modal.playlistId)
                                }
                            }
                        }
                    }
                }

                // === State 3: Join via Invite Link (non-host who cannot yet edit) ===
                ColumnLayout {
                    visible: !modal.isHost && !modal.canEdit
                    Layout.fillWidth: true
                    Layout.topMargin: modal.hasCollaboration ? 16 : 0
                    spacing: 10

                    Text {
                        Layout.fillWidth: true
                        visible: !modal.hasCollaboration
                        horizontalAlignment: Text.AlignHCenter
                        text: "You'll be able to edit and reorder songs, and the playlist will be added to your library."
                        wrapMode: Text.WordWrap
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.subheadSize
                        color: Theme.systemSecondary
                    }

                    Text {
                        Layout.fillWidth: true
                        visible: modal.hasCollaboration
                        text: "JOIN WITH INVITE LINK"
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.caption1Size
                        font.weight: Font.DemiBold
                        color: Theme.systemSecondary
                    }

                    RowLayout {
                        Layout.fillWidth: true
                        spacing: 8

                        // @style "SettingsModal Input" focus=joinLinkInput.activeFocus
                        Rectangle {
                            Layout.fillWidth: true
                            height: 36
                            radius: Theme.radiusMd
                            color: Theme.systemQuinary
                            border.width: 1
                            border.color: joinLinkInput.activeFocus ? Theme.keyAccentColor : Theme.navigationBorderColor

                            // @style "SettingsModal Input" kind=text
                            TextInput {
                                id: joinLinkInput
                                anchors.fill: parent
                                anchors.leftMargin: 10
                                anchors.rightMargin: 10
                                verticalAlignment: TextInput.AlignVCenter
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.bodySize
                                color: Theme.systemPrimary
                                selectByMouse: true
                                clip: true

                                Text {
                                    anchors.fill: parent
                                    verticalAlignment: Text.AlignVCenter
                                    text: "Paste invite link…"
                                    font: joinLinkInput.font
                                    color: Theme.systemSecondary
                                    visible: joinLinkInput.text.length === 0
                                }
                            }
                        }

                        // @style Button.primary hover=joinBtnMouse.containsMouse pressed=joinBtnMouse.pressed morph
                        Rectangle {
                            implicitWidth: joinBtnTxt.implicitWidth + 24
                            height: 36
                            radius: Theme.radiusMd
                            color: joinBtnMouse.containsMouse
                                ? Qt.lighter(Theme.keyAccentColor, 1.08)
                                : Theme.keyAccentColor
                            opacity: (modal.busy || !modal.appleStoreSignedIn || joinLinkInput.text.trim().length === 0) ? 0.45 : 1.0

                            // @style Button.primary kind=text hover=joinBtnMouse.containsMouse pressed=joinBtnMouse.pressed
                            Text {
                                id: joinBtnTxt
                                anchors.centerIn: parent
                                text: "Join"
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.bodySize
                                font.weight: Font.DemiBold
                                color: "#ffffff"
                            }

                            MouseArea {
                                id: joinBtnMouse
                                anchors.fill: parent
                                enabled: !modal.busy && modal.appleStoreSignedIn && joinLinkInput.text.trim().length > 0 && modal.playlistId.length > 0
                                hoverEnabled: true
                                onClicked: modal.joinCollaborationRequested(modal.playlistId, joinLinkInput.text.trim())
                            }
                        }
                    }
                }
            }
        }

        // Loading overlay matching fragment_manage_collaborators.xml
        Rectangle {
            anchors.fill: parent
            radius: Theme.radiusLg
            color: Theme.modalScrimColor
            visible: modal.busy

            Spinner {
                anchors.centerIn: parent
                width: 28
                height: 28
                running: modal.busy
            }
        }
    }
}
