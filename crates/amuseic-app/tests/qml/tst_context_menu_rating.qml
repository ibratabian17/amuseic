import QtQuick
import QtTest
import "../../qml/components" as Components

Item {
    id: harness
    width: 900
    height: 900

    Components.ContextMenu {
        id: menu
        isAuthenticated: true
    }

    SignalSpy {
        id: lookupSpy
        target: menu
        signalName: "ratingLookupRequested"
    }

    TestCase {
        name: "ContextMenuRating"
        when: windowShown

        function ratingActions(item, ratings) {
            menu.itemRatings = ratings
            menu.openAt(item, 0, 0)
            return menu.menuItems.map(row => row.id)
                .filter(id => ["favorite", "unfavorite", "suggest_less", "undo_suggest_less"].indexOf(id) >= 0)
        }

        function init() {
            menu.close()
            menu.targetItem = ({})
            lookupSpy.clear()
        }

        function test_ratingEntriesToggle_data() {
            return [
                { tag: "unrated", item: { id: "1", kind: "albums" }, ratings: {}, expected: ["favorite", "suggest_less"] },
                { tag: "suggested less in payload", item: { id: "1", kind: "songs", rating: -1 }, ratings: {}, expected: ["favorite", "undo_suggest_less"] },
                { tag: "suggested less in session", item: { id: "1", kind: "albums", is_favorited: true }, ratings: { "1": -1 }, expected: ["favorite", "undo_suggest_less"] },
                { tag: "undone in session", item: { id: "1", kind: "songs", rating: -1 }, ratings: { "1": 0 }, expected: ["favorite", "suggest_less"] },
                { tag: "favorited in session", item: { id: "1", kind: "albums" }, ratings: { "1": 1 }, expected: ["unfavorite", "suggest_less"] },
                { tag: "rated under catalog id", item: { id: "i.1", catalog_id: "1", kind: "library-songs" }, ratings: { "1": -1 }, expected: ["favorite", "undo_suggest_less"] },
                { tag: "station", item: { id: "ra.1", kind: "stations" }, ratings: {}, expected: ["favorite"] }
            ]
        }

        function test_ratingEntriesToggle(data) {
            compare(ratingActions(data.item, data.ratings), data.expected)
        }

        function test_looksUpOnlyUnknownRatings() {
            ratingActions({ id: "1", kind: "albums" }, {})
            compare(lookupSpy.count, 1)
            compare(lookupSpy.signalArguments[0][0], "albums")
            compare(lookupSpy.signalArguments[0][1], "1")
            ratingActions({ id: "1", kind: "albums" }, { "1": 0 })
            ratingActions({ id: "ra.1", kind: "stations" }, {})
            compare(lookupSpy.count, 1)
        }
    }
}
