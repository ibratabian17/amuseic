import QtQuick
import QtQuick.Dialogs
import QtQuick.Layouts
import "../singletons"
import "../components"
import "settings"

// @slot EditSongInfoModal
Item {
    id: modal
    property bool isOpen: false
    property Item backdropSource: null
    property bool busy: false
    // Set while tags missing from tagsJson are on their way.
    property bool loading: false
    // Tags of the open songs as a JSON array. Songs lack some tags until those have loaded.
    property string tagsJson: ""
    property string currentCover: ""
    // Apple Music's own cover, when the open songs have another one.
    property string catalogCover: ""
    property string errorKey: ""
    // Songs loaded so far, or saved before an error, out of progressTotal.
    property int progressDone: 0
    property int progressTotal: 0
    // (field, typed) => names from the library
    property var suggest: (field, typed) => []
    // (toolJson, songsJson) => JSON of AppBridge.apply_title_tool
    property var titleTool: (tool, songs) => "{}"

    readonly property var songs: tagsJson.length > 0 ? JSON.parse(tagsJson) : []
    readonly property bool loaded: songs.length > 0
    readonly property bool several: songs.length > 1
    readonly property bool canSave: loaded && !busy && (several ? titlesFilled : titleField.text.trim().length > 0)
    property bool titlesFilled: true
    property bool compilation: false
    property bool compilationEdited: false
    // The new cover: a local image, or catalogCover to go back to it.
    property string pickedCover: ""
    readonly property bool restoresCover: pickedCover.length > 0 && pickedCover === catalogCover

    property string openTool: ""
    property string toolMessage: ""
    property var undoStack: []

    property Item suggestField: null
    property var suggestions: []
    property int suggestionIndex: -1

    signal saveRequested(string editedJson, string cover)
    signal closed()

    // Fills in what has loaded and keeps what was already edited.
    onSongsChanged: {
        if (songs.length === 0) {
            reset()
            return
        }
        for (const field of textFields.concat(numberFields)) {
            const values = songs.map(song => song[field.tag])
            const same = values.every(value => value === values[0])
            const value = numberFields.includes(field) ? numberText(values[0]) : values[0]
            field.load(same ? value : undefined, !values.includes(undefined))
        }
        if (!compilationEdited) compilation = songs.every(song => song.compilation)
        // `several` may not have followed `songs` yet.
        if (songs.length > 1) loadRows()
        checkTitles()
    }

    function reset() {
        pickedCover = ""
        openTool = ""
        toolMessage = ""
        undoStack = []
        tracklistInput.text = ""
        compilation = false
        compilationEdited = false
        rows.clear()
        for (const field of textFields.concat(numberFields)) field.clear()
    }

    function loadRows() {
        songs.forEach((song, i) => {
            const number = numberText(song.track_number)
            const row = rows.get(i)
            if (!row) {
                rows.append({ title: song.title, number: number, oldTitle: song.title, oldNumber: number })
                return
            }
            if (row.oldTitle === song.title && row.oldNumber === number) return
            undoStack = []
            rows.set(i, {
                title: row.title === row.oldTitle ? song.title : row.title,
                number: row.number === row.oldNumber ? number : row.number,
                oldTitle: song.title,
                oldNumber: number
            })
        })
    }

    readonly property var textFields: [titleField, artistField, albumField, albumArtistField, composerField, genreField, commentField]
    readonly property var numberFields: [yearField, trackNumberField, trackCountField, discNumberField, discCountField]
    readonly property var tools: [
        { id: "number_from_title", label: Strings.t("Amuseic.EditInfo.Tool.NumberFromTitle") },
        { id: "title_case", label: Strings.t("Amuseic.EditInfo.Tool.TitleCase") },
        { id: "remove_download_id", label: Strings.t("Amuseic.EditInfo.Tool.RemoveDownloadId") },
        { id: "find_replace", label: Strings.t("Amuseic.EditInfo.Tool.FindReplace"), asks: true },
        { id: "remove_word", label: Strings.t("Amuseic.EditInfo.Tool.RemoveWord"), asks: true },
        { id: "add_to_end", label: Strings.t("Amuseic.EditInfo.Tool.AddToEnd"), asks: true },
        { id: "tracklist", label: Strings.t("Amuseic.EditInfo.Tool.Tracklist"), asks: true }
    ]

    ListModel { id: rows }

    function numberText(value) {
        return value > 0 ? String(value) : ""
    }

    function checkTitles() {
        let filled = true
        for (let i = 0; i < rows.count; i++) filled = filled && rows.get(i).title.trim().length > 0
        titlesFilled = filled
    }

    function open() {
        isOpen = true
    }

    function close() {
        for (const field of textFields.concat(numberFields)) field.input.focus = false
        hideSuggestions()
        isOpen = false
        closed()
    }

    function save() {
        if (!canSave) return
        const shared = {}
        for (const field of textFields) if (field.edited) shared[field.tag] = field.text
        for (const field of numberFields) if (field.edited) shared[field.tag] = Number(field.text)
        if (compilationEdited) shared.compilation = compilation
        const edited = songs.map((song, i) => {
            if (!several) return Object.assign({}, song, shared)
            const row = rows.get(i)
            return Object.assign({}, song, shared, { title: row.title, track_number: Number(row.number) })
        })
        saveRequested(JSON.stringify(edited), pickedCover)
        close()
    }

    function setRows(values) {
        for (let i = 0; i < values.length; i++) rows.set(i, values[i])
        checkTitles()
    }

    function runTool(request) {
        const before = []
        for (let i = 0; i < rows.count; i++) before.push({ title: rows.get(i).title, number: rows.get(i).number })
        const input = before.map(row => ({ title: row.title, track_number: Number(row.number) }))
        const result = JSON.parse(titleTool(JSON.stringify(request), JSON.stringify(input)))
        if (result.bad_line !== undefined) {
            toolMessage = Strings.t("Amuseic.EditInfo.Tool.BadLine", { line: result.bad_line })
            return
        }
        const problems = []
        if (request.tool === "tracklist" && result.listed !== rows.count)
            problems.push(Strings.t("Amuseic.EditInfo.Tool.CountDiffers", { listed: result.listed, songs: rows.count }))
        if (result.unmatched.length > 0)
            problems.push(Strings.t("Amuseic.EditInfo.Tool.Unmatched", { titles: result.unmatched.join(", ") }))
        toolMessage = problems.join("\n")
        undoStack = undoStack.concat([before])
        setRows(result.songs.map(song => ({ title: song.title, number: numberText(song.track_number) })))
    }

    function undoTool() {
        toolMessage = ""
        setRows(undoStack[undoStack.length - 1])
        undoStack = undoStack.slice(0, -1)
    }

    function chooseTool(tool) {
        toolMessage = ""
        if (!tool.asks) {
            openTool = ""
            runTool({ tool: tool.id })
            return
        }
        openTool = openTool === tool.id ? "" : tool.id
        toolText.input.text = ""
        replaceText.input.text = ""
    }

    function applyTextTool() {
        const text = toolText.text
        if (text.length === 0) return
        if (openTool === "find_replace") runTool({ tool: openTool, find: text, replace: replaceText.text })
        else if (openTool === "remove_word") runTool({ tool: openTool, word: text })
        else if (openTool === "add_to_end") runTool({ tool: openTool, text: text })
    }

    function showSuggestions(field) {
        suggestions = suggest(field.tag, field.input.text)
        suggestionIndex = -1
        suggestField = field
    }

    function hideSuggestions() {
        suggestField = null
        suggestions = []
    }

    function acceptSuggestion(index) {
        suggestField.input.text = suggestions[index]
        hideSuggestions()
    }

    function suggestionKey(event) {
        const count = suggestions.length
        if (count === 0) return
        if (event.key === Qt.Key_Down) suggestionIndex = (suggestionIndex + 1) % count
        else if (event.key === Qt.Key_Up) suggestionIndex = suggestionIndex > 0 ? suggestionIndex - 1 : count - 1
        else if (event.key === Qt.Key_Escape) hideSuggestions()
        else if (suggestionIndex >= 0 && (event.key === Qt.Key_Return || event.key === Qt.Key_Enter || event.key === Qt.Key_Tab)) acceptSuggestion(suggestionIndex)
        else return
        event.accepted = event.key !== Qt.Key_Tab
    }

    function pickCover() {
        if (coverDialog.item) coverDialog.item.open()
        else coverDialog.active = true
    }

    Loader {
        id: coverDialog
        active: false
        sourceComponent: FileDialog {
            title: Strings.t("Amuseic.EditInfo.ChangeCover")
            nameFilters: ["PNG, JPEG (*.png *.jpg *.jpeg)"]
            onAccepted: modal.pickedCover = String(selectedFile)
        }
        onLoaded: item.open()
    }

    // The form gets its size from the songs, so it waits for them instead of growing on screen.
    readonly property bool showsForm: isOpen && (loaded || errorKey.length > 0)

    visible: opacity > 0.01
    opacity: showsForm ? 1.0 : 0.0
    enabled: isOpen
    anchors.fill: parent
    z: Theme.zModal + 3

    Behavior on opacity {
        NumberAnimation { duration: Theme.reducedMotion ? 0 : 150; easing.type: Easing.OutQuad }
    }

    component FieldLabel: Text {
        Layout.alignment: Qt.AlignRight | Qt.AlignVCenter
        Layout.maximumWidth: 130
        horizontalAlignment: Text.AlignRight
        wrapMode: Text.WordWrap
        font.family: Typography.fontFamily
        font.pixelSize: Typography.bodySize
        color: Theme.systemSecondary
    }

    component FieldBox: Rectangle {
        property string tag: ""
        property Item input: null
        property string loadedText: ""
        // Set when the open songs have different values; the field stays empty then.
        property bool mixed: false
        // Clear until the tag has loaded.
        property bool known: true
        readonly property string text: input.text
        readonly property bool edited: text !== loadedText

        function load(value, isKnown) {
            const typed = edited ? input.text : null
            const cursor = input.cursorPosition
            known = isKnown
            mixed = isKnown && value === undefined
            input.text = value === undefined || !isKnown ? "" : value
            // Read back, since the input may normalise what it was given.
            loadedText = input.text
            if (typed === null) return
            input.text = typed
            input.cursorPosition = cursor
        }

        function clear() {
            input.text = ""
            loadedText = ""
        }

        implicitHeight: 30
        radius: 8
        color: Theme.systemQuinary
        border.width: 1
        border.color: input.activeFocus ? Theme.systemRed : Theme.navigationBorderColor

        Text {
            x: 10
            y: 7
            visible: (parent.mixed || !parent.known) && !parent.edited
            text: parent.known ? Strings.t("Amuseic.EditInfo.Mixed") : "…"
            font.family: Typography.fontFamily
            font.pixelSize: Typography.bodySize
            color: Theme.systemTertiary
        }
    }

    component LineField: FieldBox {
        id: lineField
        property string label: ""
        property bool suggests: false
        property var submit: modal.save
        property alias value: lineInput.text
        property alias validator: lineInput.validator
        property alias horizontalAlignment: lineInput.horizontalAlignment
        input: lineInput
        Layout.fillWidth: true

        TextInput {
            id: lineInput
            anchors.fill: parent
            anchors.leftMargin: 10
            anchors.rightMargin: 10
            verticalAlignment: TextInput.AlignVCenter
            activeFocusOnTab: true
            selectByMouse: true
            enabled: !modal.busy
            font.family: Typography.fontFamily
            font.pixelSize: Typography.bodySize
            color: Theme.systemPrimary
            clip: true
            Accessible.name: lineField.label
            onAccepted: lineField.submit()
            onTextEdited: if (lineField.suggests) modal.showSuggestions(lineField)
            onActiveFocusChanged: if (!activeFocus && modal.suggestField === lineField) modal.hideSuggestions()
            Keys.onShortcutOverride: event => event.accepted = event.key === Qt.Key_Escape && modal.suggestions.length > 0
            Keys.onPressed: event => modal.suggestionKey(event)
        }
    }

    component NumberField: LineField {
        Layout.fillWidth: false
        Layout.preferredWidth: 64
        horizontalAlignment: TextInput.AlignHCenter
        validator: RegularExpressionValidator { regularExpression: /[0-9]{0,4}/ }
    }

    component DialogButton: Rectangle {
        id: dialogButton
        property string label: ""
        property bool primary: false
        signal clicked()
        implicitWidth: Math.max(84, buttonText.implicitWidth + 24)
        implicitHeight: 32
        radius: 8
        color: !primary ? Theme.systemQuinary : enabled ? Theme.systemRed : Theme.systemQuaternary
        Accessible.role: Accessible.Button
        Accessible.name: label

        Text {
            id: buttonText
            anchors.centerIn: parent
            text: dialogButton.label
            font.family: Typography.fontFamily
            font.pixelSize: Typography.bodySize
            font.weight: dialogButton.primary ? Font.DemiBold : Font.Normal
            color: dialogButton.primary ? "#ffffff" : Theme.systemPrimary
        }
        MouseArea {
            anchors.fill: parent
            onClicked: dialogButton.clicked()
        }
    }

    MouseArea {
        anchors.fill: parent
        acceptedButtons: Qt.AllButtons
        onWheel: wheel => wheel.accepted = true
    }

    Rectangle {
        anchors.fill: parent
        color: "#66000000"
    }

    Item {
        id: dialogCard
        anchors.centerIn: parent
        width: Math.min(modal.several ? 640 : 480, parent.width - 48)
        height: Math.min(header.height + form.implicitHeight + footer.implicitHeight + 72, parent.height - 48)
        scale: modal.showsForm ? 1.0 : 0.96

        Behavior on scale {
            enabled: !Theme.reducedMotion
            SpringAnimation { spring: Theme.springFast; damping: Theme.dampingFast }
        }

        RectShadow {
            radius: 14
            offsetY: 16
            blur: 44
            color: "#66000000"
            hollow: true
        }

        GlassBackdrop {
            anchors.fill: parent
            visible: modal.visible && !Theme.increasedContrast && modal.backdropSource !== null
            sourceItem: modal.backdropSource
            live: visible
            blurStrength: Theme.glassBlurStrength
            saturation: Theme.glassSaturation
            cornerRadius: 14
            sourceRect: {
                const _deps = dialogCard.x + dialogCard.y + dialogCard.width + dialogCard.height + modal.width + modal.height
                if (!modal.backdropSource || modal.backdropSource.width <= 0 || modal.backdropSource.height <= 0) return Qt.rect(0, 0, 1, 1)
                const pt = dialogCard.mapToItem(modal.backdropSource, 0, 0)
                return Qt.rect(pt.x, pt.y, Math.max(1, dialogCard.width), Math.max(1, dialogCard.height))
            }
        }

        Rectangle {
            anchors.fill: parent
            radius: 14
            color: Theme.increasedContrast
                ? Theme.glassMaterialBackground
                : (Theme.isDark ? "#c4242428" : "#d8f8f8fa")
            border.width: 1
            border.color: Theme.glassMaterialInnerStroke
        }

        Text {
            id: header
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: parent.top
            anchors.margins: 20
            text: Strings.t("Amuseic.EditInfo.Header") + (modal.several ? " · " + Strings.plural("Amuseic.Detail.Duration.Song", modal.songs.length) : "")
            font.family: Typography.fontFamily
            font.pixelSize: Typography.title2Size
            font.weight: Font.Bold
            color: Theme.systemPrimary
        }

        Spinner {
            anchors.right: parent.right
            anchors.rightMargin: 20
            anchors.verticalCenter: header.verticalCenter
            visible: modal.loading && !modal.several
            running: visible
            width: 16
            height: 16
        }

        Flickable {
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.top: header.bottom
            anchors.bottom: footer.top
            anchors.topMargin: 16
            anchors.bottomMargin: 16
            contentHeight: form.implicitHeight
            clip: true
            boundsBehavior: Flickable.StopAtBounds
            visible: modal.loaded
            onContentYChanged: modal.hideSuggestions()

            GridLayout {
                id: form
                x: 20
                width: parent.width - 40
                columns: 2
                columnSpacing: 12
                rowSpacing: 8

                RowLayout {
                    Layout.columnSpan: 2
                    Layout.bottomMargin: 8
                    spacing: 14

                    ArtworkImage {
                        Layout.preferredWidth: 88
                        Layout.preferredHeight: 88
                        sourceUrl: modal.restoresCover ? modal.catalogCover : modal.currentCover

                        Image {
                            anchors.fill: parent
                            visible: modal.pickedCover.length > 0 && !modal.restoresCover
                            source: visible ? modal.pickedCover : ""
                            sourceSize: Qt.size(352, 352)
                            fillMode: Image.PreserveAspectCrop
                            asynchronous: true
                        }
                    }
                    ColumnLayout {
                        spacing: 8

                        DialogButton {
                            label: Strings.t("Amuseic.EditInfo.ChangeCover")
                            enabled: !modal.busy
                            onClicked: modal.pickCover()
                        }
                        DialogButton {
                            label: Strings.t("Amuseic.EditInfo.RevertCover")
                            visible: modal.catalogCover.length > 0 && !modal.restoresCover
                            enabled: !modal.busy
                            onClicked: modal.pickedCover = modal.catalogCover
                        }
                    }
                }

                FieldLabel { visible: !modal.several; text: titleField.label }
                LineField { id: titleField; visible: !modal.several; tag: "title"; label: Strings.t("ASE.Web.Music.Sorts.Title") }
                FieldLabel { text: artistField.label }
                LineField { id: artistField; suggests: true; tag: "artist"; label: Strings.t("Amuseic.Search.Kind.Artist") }
                FieldLabel { text: albumField.label }
                LineField { id: albumField; suggests: true; tag: "album"; label: Strings.t("Amuseic.Search.Kind.Album") }
                FieldLabel { text: albumArtistField.label }
                LineField { id: albumArtistField; suggests: true; tag: "album_artist"; label: Strings.t("Amuseic.EditInfo.AlbumArtist") }
                FieldLabel { text: composerField.label }
                LineField { id: composerField; suggests: true; tag: "composer"; label: Strings.t("Amuseic.EditInfo.Composer") }
                FieldLabel { text: genreField.label }
                LineField { id: genreField; suggests: true; tag: "genre"; label: Strings.t("Amuseic.EditInfo.Genre") }

                FieldLabel { text: yearField.label }
                NumberField { id: yearField; tag: "year"; label: Strings.t("Amuseic.EditInfo.Year") }

                FieldLabel { text: modal.several ? trackCountField.label : trackNumberField.label }
                RowLayout {
                    spacing: 8
                    NumberField { id: trackNumberField; visible: !modal.several; tag: "track_number"; label: Strings.t("Amuseic.EditInfo.Track") }
                    FieldLabel { visible: !modal.several; text: "/" }
                    NumberField { id: trackCountField; tag: "track_count"; label: Strings.t("Amuseic.EditInfo.TrackCount") }
                }

                FieldLabel { text: discNumberField.label }
                RowLayout {
                    spacing: 8
                    NumberField { id: discNumberField; tag: "disc_number"; label: Strings.t("Amuseic.EditInfo.Disc") }
                    FieldLabel { text: "/" }
                    NumberField { id: discCountField; tag: "disc_count"; label: Strings.t("Amuseic.EditInfo.DiscCount") }
                }

                SettingsSwitchRow {
                    Layout.columnSpan: 2
                    Layout.leftMargin: 0
                    Layout.rightMargin: 0
                    Layout.topMargin: 4
                    Layout.bottomMargin: 4
                    title: Strings.t("Amuseic.EditInfo.Compilation")
                    checked: modal.compilation
                    enabled: !modal.busy
                    onToggled: value => {
                        modal.compilation = value
                        modal.compilationEdited = true
                    }
                }

                FieldLabel {
                    Layout.alignment: Qt.AlignRight | Qt.AlignTop
                    Layout.topMargin: 7
                    text: Strings.t("Amuseic.EditInfo.Comment")
                }
                FieldBox {
                    id: commentField
                    tag: "comment"
                    input: commentInput
                    implicitHeight: Math.max(64, commentInput.implicitHeight + 14)
                    Layout.fillWidth: true

                    TextEdit {
                        id: commentInput
                        anchors.fill: parent
                        anchors.leftMargin: 10
                        anchors.rightMargin: 10
                        anchors.topMargin: 7
                        anchors.bottomMargin: 7
                        activeFocusOnTab: true
                        selectByMouse: true
                        enabled: !modal.busy
                        textFormat: TextEdit.PlainText
                        wrapMode: TextEdit.Wrap
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        color: Theme.systemPrimary
                        clip: true
                        Accessible.name: Strings.t("Amuseic.EditInfo.Comment")
                    }
                }

                ColumnLayout {
                    Layout.columnSpan: 2
                    Layout.topMargin: 12
                    visible: modal.several
                    spacing: 8

                    RowLayout {
                        spacing: 8

                        Text {
                            text: Strings.t("ASE.Web.Music.SideBar.Songs")
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.title3Size
                            font.weight: Font.Bold
                            color: Theme.systemPrimary
                        }
                        Spinner {
                            visible: modal.loading
                            running: visible
                            Layout.preferredWidth: 16
                            Layout.preferredHeight: 16
                        }
                        Text {
                            visible: modal.loading
                            text: modal.progressDone + " / " + modal.progressTotal
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.bodySize
                            color: Theme.systemSecondary
                        }
                    }

                    Flow {
                        Layout.fillWidth: true
                        spacing: 8

                        Repeater {
                            model: modal.tools
                            DialogButton {
                                required property var modelData
                                label: modelData.label
                                primary: modal.openTool === modelData.id
                                enabled: !modal.busy
                                onClicked: modal.chooseTool(modelData)
                            }
                        }
                        DialogButton {
                            label: Strings.t("Amuseic.PlaylistEditor.Undo")
                            visible: modal.undoStack.length > 0
                            enabled: !modal.busy
                            onClicked: modal.undoTool()
                        }
                    }

                    RowLayout {
                        visible: modal.openTool.length > 0 && modal.openTool !== "tracklist"
                        spacing: 8

                        LineField {
                            id: toolText
                            label: (modal.tools.find(tool => tool.id === modal.openTool) || { label: "" }).label
                            submit: modal.applyTextTool
                        }
                        FieldLabel {
                            visible: replaceText.visible
                            text: "→"
                        }
                        LineField {
                            id: replaceText
                            visible: modal.openTool === "find_replace"
                            label: toolText.label
                            submit: modal.applyTextTool
                        }
                        DialogButton {
                            label: Strings.t("Amuseic.EditInfo.Tool.Apply")
                            enabled: !modal.busy && toolText.text.length > 0
                            onClicked: modal.applyTextTool()
                        }
                    }

                    ColumnLayout {
                        visible: modal.openTool === "tracklist"
                        spacing: 8

                        FieldLabel {
                            Layout.alignment: Qt.AlignLeft
                            Layout.maximumWidth: 560
                            horizontalAlignment: Text.AlignLeft
                            text: Strings.t("Amuseic.EditInfo.Tool.TracklistHint")
                        }
                        FieldBox {
                            id: tracklistField
                            input: tracklistInput
                            implicitHeight: Math.max(110, tracklistInput.implicitHeight + 14)
                            Layout.fillWidth: true

                            TextEdit {
                                id: tracklistInput
                                anchors.fill: parent
                                anchors.leftMargin: 10
                                anchors.rightMargin: 10
                                anchors.topMargin: 7
                                anchors.bottomMargin: 7
                                activeFocusOnTab: true
                                selectByMouse: true
                                enabled: !modal.busy
                                textFormat: TextEdit.PlainText
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.bodySize
                                color: Theme.systemPrimary
                                clip: true
                                Accessible.name: Strings.t("Amuseic.EditInfo.Tool.Tracklist")
                            }
                        }
                        DialogButton {
                            label: Strings.t("Amuseic.EditInfo.Tool.Apply")
                            enabled: !modal.busy && tracklistField.text.trim().length > 0
                            onClicked: modal.runTool({ tool: "tracklist", tracklist: tracklistField.text })
                        }
                    }

                    Text {
                        Layout.fillWidth: true
                        visible: text.length > 0
                        text: modal.toolMessage
                        textFormat: Text.PlainText
                        wrapMode: Text.WordWrap
                        font.family: Typography.fontFamily
                        font.pixelSize: Typography.bodySize
                        color: Theme.systemRed
                    }

                    Repeater {
                        model: rows
                        delegate: ColumnLayout {
                            id: songRow
                            required property int index
                            required property string title
                            required property string number
                            required property string oldTitle
                            required property string oldNumber
                            readonly property string oldText: (oldNumber !== number ? (oldNumber || "–") + "  " : "")
                                + (oldTitle !== title || oldNumber !== number ? oldTitle : "")
                            spacing: 2

                            RowLayout {
                                spacing: 8
                                NumberField {
                                    label: Strings.t("Amuseic.EditInfo.Track")
                                    value: songRow.number
                                    onTextChanged: if (text !== songRow.number) rows.setProperty(songRow.index, "number", text)
                                }
                                LineField {
                                    label: Strings.t("ASE.Web.Music.Sorts.Title")
                                    value: songRow.title
                                    onTextChanged: if (text !== songRow.title) {
                                        rows.setProperty(songRow.index, "title", text)
                                        modal.checkTitles()
                                    }
                                }
                            }
                            Text {
                                Layout.fillWidth: true
                                Layout.leftMargin: 82
                                visible: text.length > 0
                                text: songRow.oldText
                                textFormat: Text.PlainText
                                elide: Text.ElideRight
                                font.family: Typography.fontFamily
                                font.pixelSize: Typography.caption1Size
                                font.strikeout: true
                                color: Theme.systemSecondary
                            }
                        }
                    }
                }
            }
        }

        Rectangle {
            id: suggestionList
            readonly property point below: modal.suggestField
                ? modal.suggestField.mapToItem(dialogCard, 0, modal.suggestField.height + 4) : Qt.point(0, 0)
            visible: modal.suggestions.length > 0
            z: 2
            x: below.x
            y: below.y + height < dialogCard.height ? below.y : below.y - height - (modal.suggestField ? modal.suggestField.height : 0) - 8
            width: modal.suggestField ? modal.suggestField.width : 0
            height: suggestionColumn.implicitHeight + 8
            radius: 8
            color: Theme.isDark ? "#2c2c30" : "#ffffff"
            border.width: 1
            border.color: Theme.navigationBorderColor

            Column {
                id: suggestionColumn
                x: 4
                y: 4
                width: parent.width - 8

                Repeater {
                    model: modal.suggestions
                    Rectangle {
                        id: suggestion
                        required property int index
                        required property string modelData
                        width: suggestionColumn.width
                        height: 28
                        radius: 5
                        color: index === modal.suggestionIndex ? Theme.systemQuaternary : "transparent"
                        Accessible.role: Accessible.ListItem
                        Accessible.name: modelData

                        Text {
                            anchors.fill: parent
                            anchors.leftMargin: 6
                            anchors.rightMargin: 6
                            verticalAlignment: Text.AlignVCenter
                            text: suggestion.modelData
                            textFormat: Text.PlainText
                            elide: Text.ElideRight
                            font.family: Typography.fontFamily
                            font.pixelSize: Typography.bodySize
                            color: Theme.systemPrimary
                        }
                        MouseArea {
                            anchors.fill: parent
                            hoverEnabled: true
                            onEntered: modal.suggestionIndex = suggestion.index
                            onClicked: modal.acceptSuggestion(suggestion.index)
                        }
                    }
                }
            }
        }

        RowLayout {
            id: footer
            anchors.left: parent.left
            anchors.right: parent.right
            anchors.bottom: parent.bottom
            anchors.margins: 20
            spacing: 10

            Text {
                Layout.fillWidth: true
                text: modal.errorKey.length > 0 ? Strings.t(modal.errorKey, { done: String(modal.progressDone), total: String(modal.progressTotal) }) : ""
                wrapMode: Text.WordWrap
                font.family: Typography.fontFamily
                font.pixelSize: Typography.bodySize
                color: Theme.systemRed
            }

            Spinner {
                visible: modal.busy
                running: visible
                implicitWidth: 16
                implicitHeight: 16
            }

            DialogButton {
                label: Strings.t("ASE.Web.Music.Cancel")
                onClicked: modal.close()
            }

            DialogButton {
                label: Strings.t("Amuseic.Social.Save")
                primary: true
                enabled: modal.canSave
                onClicked: modal.save()
            }
        }
    }
}
