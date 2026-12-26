import QtQuick
import QtTest
import "../../qml/overlays" as Overlays

Item {
    id: harness
    width: 1000
    height: 900

    Component {
        id: formComponent
        Overlays.EditSongInfoModal {}
    }

    SignalSpy {
        id: saveSpy
        signalName: "saveRequested"
    }

    TestCase {
        id: testCase
        name: "EditSongInfo"
        when: windowShown
        property var form: null

        // Without the tags that only Apple returns, as the bridge first sends them.
        readonly property string fromLibrary: JSON.stringify([
            { title: "Eraser", artist: "Ed Sheeran", album: "÷", composer: "", genre: "Pop", track_number: 1, disc_number: 1, compilation: false },
            { title: "Perfect", artist: "Ed Sheeran", album: "÷", composer: "", genre: "Pop", track_number: 5, disc_number: 1, compilation: false }
        ])

        function init() {
            form = createTemporaryObject(formComponent, harness)
            saveSpy.target = form
            saveSpy.clear()
            form.open()
        }

        function descendants(item, matches) {
            let found = matches(item) ? [item] : []
            for (const child of item.children) found = found.concat(descendants(child, matches))
            return found
        }

        function inputShowing(text) {
            const inputs = descendants(form, item => item.cursorPosition !== undefined && item.text === text)
            verify(inputs.length > 0, "no field shows " + text)
            return inputs[0]
        }

        function test_theFormAppearsOnceItsSongsAreThere() {
            compare(form.visible, false)
            form.tagsJson = fromLibrary
            tryCompare(form, "opacity", 1)
        }

        function test_aFailedLoadShowsItsError() {
            form.errorKey = "Amuseic.EditInfo.LoadFailed"
            tryCompare(form, "opacity", 1)
        }

        function test_songsCanBeSavedWhileTagsLoad() {
            form.loading = true
            form.tagsJson = fromLibrary
            inputShowing("Eraser").text = "Eraser (Live)"
            form.save()
            compare(saveSpy.count, 1)
            const saved = JSON.parse(saveSpy.signalArguments[0][0])
            compare(saved.map(song => song.title), ["Eraser (Live)", "Perfect"])
            compare(saved.map(song => song.track_number), [1, 5])
        }

        function test_aPastedTracklistDoesNotStayForTheNextAlbum() {
            form.tagsJson = fromLibrary
            inputShowing("Eraser")
            const tracklist = descendants(form, item => item.Accessible.name === "Amuseic.EditInfo.Tool.Tracklist" && item.cursorPosition !== undefined)[0]
            tracklist.text = "1. Old album"
            form.tagsJson = ""
            form.tagsJson = fromLibrary
            compare(tracklist.text, "")
        }

        function test_aTracklistOfAnotherLengthIsReported() {
            form.titleTool = (tool, songs) => JSON.stringify({ songs: JSON.parse(songs), unmatched: [], listed: 3 })
            form.tagsJson = fromLibrary
            form.runTool({ tool: "tracklist", tracklist: "a" })
            compare(form.toolMessage, "Amuseic.EditInfo.Tool.CountDiffers")
            form.runTool({ tool: "title_case" })
            compare(form.toolMessage, "")
        }
    }
}
