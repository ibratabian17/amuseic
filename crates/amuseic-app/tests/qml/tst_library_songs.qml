import QtQuick
import QtTest
import "../../qml/pages" as Pages

Item {
    id: host
    width: 1200
    height: 800

    Pages.LibraryPage {
        id: page
        width: host.width
        isAuthenticated: true
        viewportHeight: host.height
    }

    SignalSpy { id: findSpy; target: page; signalName: "findSongsRequested" }
    SignalSpy { id: playSpy; target: page; signalName: "playTrackListRequested" }
    SignalSpy { id: moreSpy; target: page; signalName: "loadMoreSongsRequested" }
    SignalSpy { id: dismissSpy; target: page; signalName: "uploadErrorsDismissed" }

    TestCase {
        name: "LibrarySongs"
        when: windowShown

        function song(i) {
            return { id: "i." + i, title: "Song " + String(9999 - i), artist_name: "Artist " + (i % 7), album_name: "Album", duration_ms: 1000 * i }
        }
        function songs(from, to) {
            const out = []
            for (let i = from; i < to; i++) out.push(song(i))
            return out
        }
        function rows(item, out) {
            for (const child of item.children) {
                if ("trackData" in child && "rowIndex" in child) out.push(child)
                else rows(child, out)
            }
            return out
        }
        function shownRow(index) {
            return rows(page, []).find(r => r.rowIndex === index && r.visible)
        }
        function rowY(index) {
            const row = shownRow(index)
            verify(row, "row " + index + " is rendered")
            return row.mapToItem(page, 0, 0).y
        }

        function init() {
            page.currentPath = "/library/songs"
            page.sortKey = "default"
            page.sortAsc = true
            page.scrollY = 0
            page.moreSongsAvailable = false
            page.moreSongsLoading = false
            page.tracks = songs(0, 500)
            wait(0)
            playSpy.clear()
            moreSpy.clear()
        }

        function test_rows_are_evenly_spaced_and_fill_the_page_height() {
            const top = rowY(0)
            compare(rowY(1) - top, 58)
            compare(rowY(9) - top, 9 * 58)
            verify(Math.abs(page.implicitHeight - (top + 500 * 58 - 2)) < 1)
        }

        function test_scrolling_shows_the_rows_at_that_position() {
            const top = rowY(0)
            page.scrollY = 16000
            wait(0)
            const first = Math.ceil((16000 - top) / 58)
            for (let i = first; i < first + 12; i++) {
                compare(shownRow(i).trackData.id, "i." + i)
                fuzzyCompare(rowY(i), top + i * 58, 0.5)
            }
        }

        function test_last_row_is_reachable() {
            page.scrollY = page.implicitHeight - host.height
            wait(0)
            compare(shownRow(499).trackData.id, "i.499")
        }

        function test_only_rows_near_the_viewport_are_created() {
            verify(rows(page, []).length < 60, "created " + rows(page, []).length)
            page.scrollY = 16000
            wait(0)
            verify(rows(page, []).length < 60, "created " + rows(page, []).length)
        }

        function test_appending_keeps_existing_rows() {
            const before = shownRow(3)
            page.tracks = page.tracks.concat(songs(500, 600))
            wait(0)
            verify(shownRow(3) === before, "row 3 was rebuilt")
            compare(page.sortedTracks.length, 600)
        }

        function test_short_list_renders_every_row() {
            page.tracks = songs(0, 3)
            wait(0)
            compare(rows(page, []).filter(r => r.visible).length, 3)
        }

        function test_sort_data() {
            return [
                { tag: "title", key: "title", asc: true, first: "i.499" },
                { tag: "title desc", key: "title", asc: false, first: "i.0" },
                { tag: "artist is stable", key: "artist", asc: true, first: "i.0", second: "i.7" },
                { tag: "artist desc is stable", key: "artist", asc: false, first: "i.6", second: "i.13" },
                { tag: "time", key: "time", asc: false, first: "i.499" },
            ]
        }
        function test_sort(data) {
            page.sortKey = data.key
            page.sortAsc = data.asc
            wait(0)
            compare(shownRow(0).trackData.id, data.first)
            if (data.second) compare(shownRow(1).trackData.id, data.second)
        }

        function test_double_click_plays_the_sorted_list_from_that_row() {
            page.sortKey = "title"
            wait(0)
            const row = shownRow(2)
            mouseDoubleClickSequence(row, row.width - 130, row.height / 2)
            compare(playSpy.count, 1)
            compare(playSpy.signalArguments[0][0].length, 500)
            compare(playSpy.signalArguments[0][0][0].id, "i.499")
            compare(playSpy.signalArguments[0][1], 2)
        }

        function test_search_finds_songs_that_are_not_loaded() {
            page.searchQuery = " Late "
            tryCompare(findSpy, "count", 1)
            compare(findSpy.signalArguments[0][0], "late")
            compare(page.sortedTracks.length, 0)
            page.foundSongs = { query: "late", songs: [{ id: "i.late", title: "Late Song" }] }
            compare(page.sortedTracks[0].id, "i.late")
            const loaded = page.tracks
            page.tracks = []
            compare(page.sortedTracks[0].id, "i.late")
            page.tracks = loaded
            page.foundSongs = { query: "other", songs: [{ id: "i.other", title: "Other" }] }
            compare(page.sortedTracks.length, 0)
            page.libraryRevision++
            compare(findSpy.count, 2)
            page.searchQuery = ""
            compare(page.sortedTracks.length, 500)
        }

        function test_nearing_the_end_asks_for_more() {
            page.moreSongsAvailable = true
            wait(0)
            compare(moreSpy.count, 0)
            page.scrollY = page.implicitHeight - host.height
            tryCompare(moreSpy, "count", 1)
        }

        function findText(item, text) {
            if (item.visible && item.text === text) return item
            for (const child of item.children) {
                const found = findText(child, text)
                if (found) return found
            }
            return null
        }

        function test_upload_needs_an_apple_account_but_no_songs() {
            page.tracks = []
            verify(!findText(page, "Amuseic.SongUpload.Button"))
            page.canUploadSongs = true
            verify(findText(page, "Amuseic.SongUpload.Button"))
            page.uploadTotal = 2
            verify(findText(page, "Amuseic.SongUpload.Progress"))
            page.uploadTotal = 0
            page.canUploadSongs = false
        }

        function test_failed_uploads_stay_listed_until_dismissed() {
            page.canUploadSongs = true
            page.uploadErrors = [{ file: "a.flac", key: "Amuseic.SongUpload.Unsupported" }]
            tryVerify(() => findText(page, "a.flac: Amuseic.SongUpload.Unsupported"))
            wait(50)
            const ok = findText(page, "ASE.Web.Music.OK")
            mouseClick(ok, ok.width / 2, ok.height / 2)
            compare(dismissSpy.count, 1)
            page.canUploadSongs = false
            page.uploadErrors = []
        }
    }
}
