pragma Singleton
import QtQuick

QtObject {
    property var bridge: null
    // The TrackSelection whose songs the command line sees.
    property var selectionOwner: null
    property string currentPath: "/new"
    property var backStack: []
    property var forwardStack: []
    property var scrollMemory: ({})
    readonly property int maxBackStack: 32
    readonly property int maxScrollMemory: 64

    function _saveScroll(path, scrollY) {
        const mem = Object.assign({}, scrollMemory)
        if (Object.prototype.hasOwnProperty.call(mem, path)) {
            delete mem[path]
        }
        mem[path] = scrollY || 0
        const keys = Object.keys(mem)
        if (keys.length > maxScrollMemory) {
            for (let i = 0; i < keys.length - maxScrollMemory; i++) {
                delete mem[keys[i]]
            }
        }
        scrollMemory = mem
        return mem
    }

    readonly property bool canGoBack: backStack.length > 0
    readonly property bool canGoForward: forwardStack.length > 0

    signal stackPushed(string newPath)
    signal stackPopped(string targetPath)
    signal stackForwarded(string targetPath)
    signal stackReset(string newPath)
    signal routeChanged(string newPath, real restoredScrollY)
    signal sameRouteClicked(string path)

    function replaceInitial(rawPath) {
        const resolved = bridge ? bridge.resolve_route(rawPath) : rawPath
        backStack = []
        forwardStack = []
        currentPath = resolved
        stackReset(resolved)
        routeChanged(resolved, 0)
    }

    function switchRoot(rawPath) {
        const resolved = bridge ? bridge.resolve_route(rawPath) : rawPath
        const hadHistory = backStack.length > 0 || forwardStack.length > 0
        backStack = []
        forwardStack = []
        if (resolved === currentPath) {
            if (hadHistory) stackReset(resolved)
            sameRouteClicked(resolved)
            return
        }
        currentPath = resolved
        stackReset(resolved)
        routeChanged(resolved, 0)
    }

    function navigate(rawPath, currentScrollY) {
        const resolved = bridge ? bridge.resolve_route(rawPath) : rawPath
        if (resolved === currentPath) {
            sameRouteClicked(resolved)
            return
        }
        const mem = _saveScroll(currentPath, currentScrollY)

        const b = backStack.slice()
        b.push(currentPath)
        if (b.length > maxBackStack) {
            b.splice(0, b.length - maxBackStack)
        }
        backStack = b
        forwardStack = []
        currentPath = resolved
        stackPushed(resolved)
        routeChanged(resolved, mem[resolved] || 0)
    }

    function goBack(currentScrollY) {
        if (backStack.length === 0) return
        const mem = _saveScroll(currentPath, currentScrollY)

        const b = backStack.slice()
        const prev = b.pop()
        backStack = b

        const f = forwardStack.slice()
        f.push(currentPath)
        forwardStack = f

        currentPath = prev
        stackPopped(prev)
        routeChanged(prev, mem[prev] || 0)
    }

    function goForward(currentScrollY) {
        if (forwardStack.length === 0) return
        const mem = _saveScroll(currentPath, currentScrollY)

        const f = forwardStack.slice()
        const next = f.pop()
        forwardStack = f

        const b = backStack.slice()
        b.push(currentPath)
        backStack = b

        currentPath = next
        stackForwarded(next)
        routeChanged(next, mem[next] || 0)
    }
}
