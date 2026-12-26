.pragma library

function isLibrarySong(item) {
    return /^library-(songs|music-videos)$/i.test(item.kind || "")
}

// A playlist can hold library-songs that were never added to the library.
function isInLibrary(item) {
    if (!item) return false
    const kind = String(item.kind || "").toLowerCase()
    if (item.in_library === false && isLibrarySong(item)) return false
    return !!item.in_library || kind.startsWith("library-")
}

// Apple only adds by catalog id. Empty when the item has none.
function addId(item) {
    if (!item) return ""
    const isLibraryKind = String(item.kind || "").toLowerCase().startsWith("library-")
    return String((isLibraryKind ? item.catalog_id : item.id) || "")
}

function canAdd(item) {
    return !!item && !item.is_unavailable && !isInLibrary(item) && addId(item).length > 0
}
