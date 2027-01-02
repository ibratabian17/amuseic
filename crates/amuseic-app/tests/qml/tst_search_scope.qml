import QtQuick
import QtTest
import "../../qml/chrome" as Chrome
import "../../qml/pages" as Pages

Item {
    id: host
    width: 800
    height: 600

    Pages.SearchPage {
        id: page
        width: host.width
    }

    Chrome.SearchBarOverlay {
        id: bar
        width: host.width
        searchPage: page
    }

    SignalSpy {
        id: scopeSpy
        target: page
        signalName: "scopeChanged"
    }

    TestCase {
        name: "SearchScope"
        when: windowShown

        function init() {
            page.isAuthenticated = true
            bar.isAuthenticated = true
            page.setScope("apple_music")
            page.setQuery("blur")
            page.focusInput()
            scopeSpy.clear()
        }

        function test_tab_switches_scope_data() {
            return [
                { tag: "tab to library", key: Qt.Key_Tab, from: "apple_music", to: "library" },
                { tag: "tab to apple music", key: Qt.Key_Tab, from: "library", to: "apple_music" },
                { tag: "shift+tab to library", key: Qt.Key_Backtab, from: "apple_music", to: "library" }
            ]
        }

        function test_tab_switches_scope(data) {
            page.setScope(data.from)
            keyClick(data.key)
            compare(page.searchScope, data.to)
            compare(scopeSpy.count, 1)
            compare(scopeSpy.signalArguments[0][0], data.to)
            compare(scopeSpy.signalArguments[0][1], "blur")
            verify(bar.inputActiveFocus)
        }

        function test_tab_keeps_scope_when_signed_out() {
            page.isAuthenticated = false
            bar.isAuthenticated = false
            keyClick(Qt.Key_Tab)
            compare(page.searchScope, "apple_music")
            compare(scopeSpy.count, 0)
        }
    }
}
