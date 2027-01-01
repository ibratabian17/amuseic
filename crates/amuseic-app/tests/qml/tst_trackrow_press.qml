import QtQuick
import QtTest
import "../../qml/components" as Components

Item {
    id: harness
    width: 900
    height: 200

    Components.TrackRow {
        id: row
        width: 900
        isPlaylist: true
        showNumber: false
        trackData: ({
            id: "track-1",
            title: "Track One",
            artist_name: "Artist",
            artists: [{ id: "artist-1", name: "Artist" }],
            album_name: "Album",
            duration_ms: 180000
        })
    }

    SignalSpy {
        id: playSpy
        target: row
        signalName: "playRequested"
    }
    SignalSpy {
        id: contextSpy
        target: row
        signalName: "contextMenuRequested"
    }
    SignalSpy {
        id: favoriteSpy
        target: row
        signalName: "toggleFavoriteRequested"
    }
    SignalSpy {
        id: artistSpy
        target: row
        signalName: "artistClicked"
    }
    SignalSpy {
        id: albumSpy
        target: row
        signalName: "albumClicked"
    }

    TestCase {
        name: "TrackRowPress"
        when: windowShown

        function init() {
            row.trackData = {
                id: "track-1",
                title: "Track One",
                artist_name: "Artist",
                artists: [{ id: "artist-1", name: "Artist" }],
                album_name: "Album",
                duration_ms: 180000,
                is_favorited: true
            }
            playSpy.clear()
            contextSpy.clear()
            favoriteSpy.clear()
            artistSpy.clear()
            albumSpy.clear()
        }

        function test_leftPressEmitsOnceBeforeRelease() {
            mousePress(row, 14, 27, Qt.LeftButton)
            compare(playSpy.count, 1, "playback should start on left press")
            mouseRelease(row, 14, 27, Qt.LeftButton)
            compare(playSpy.count, 1, "release must not start playback a second time")
        }

        function test_rightClickStaysContextMenuOnly() {
            mouseClick(row, 300, 27, Qt.RightButton)
            compare(playSpy.count, 0, "right click must not start playback")
            compare(contextSpy.count, 1, "right click should open the context menu")
        }

        function test_nestedArtistActionDoesNotPlay() {
            mouseClick(row, 400, 27, Qt.LeftButton)
            compare(playSpy.count, 0, "artist action must not start playback")
            compare(artistSpy.count, 1, "artist action should fire")
        }

        function test_linksCarryTheAppleMusicIds() {
            row.trackData = {
                id: "i.1", kind: "library-songs", title: "Track One",
                artist_name: "Artist", artist_id: "r.1", artist_catalog_id: "55",
                album_name: "Album", album_id: "l.1", album_catalog_id: "77"
            }
            mouseClick(row, 400, 27, Qt.LeftButton)
            compare(Array.from(artistSpy.signalArguments[0]), ["r.1", "Artist", "55"])
            for (let x = 420; x < 850 && albumSpy.count === 0; x += 20)
                mouseClick(row, x, 27, Qt.LeftButton)
            compare(Array.from(albumSpy.signalArguments[0]), ["l.1", "Album", "i.1", "library-songs", "77"])
            compare(row.artistCatalogId("another-credited-artist"), "")
        }

        function test_onlyVideosShowTheTvIcon_data() {
            return [
                { tag: "songs", video: false },
                { tag: "library-songs", video: false },
                { tag: "music-videos", video: true },
                { tag: "library-music-videos", video: true },
                { tag: "uploaded-videos", video: true }
            ]
        }

        function test_onlyVideosShowTheTvIcon(data) {
            row.trackData = { id: "track-1", kind: data.tag, title: "Track One" }
            compare(findChild(row, "videoIcon").visible, data.video)
        }

        function test_nestedFavoriteActionDoesNotPlay() {
            mouseMove(row, 853, 27)
            wait(150)
            mouseClick(row, 853, 27, Qt.LeftButton)
            compare(playSpy.count, 0, "favorite action must not start playback")
            compare(favoriteSpy.count, 1, "favorite action should fire")
        }
    }
}
