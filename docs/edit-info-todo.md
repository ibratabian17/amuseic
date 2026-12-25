# Edit Info: open problems

Found while trying the `feat/edit-song-info` branch on 2026-12-25. Nothing here is fixed
yet. Delete this file before the branch is merged.

Test album: ÷ (Deluxe) by Ed Sheeran, 16 songs, added to the library just before.

## 1. The song list stays empty while tags load, and Save does nothing

**Seen:** the list under Songs never appeared for ÷. Save did nothing. Find and Replace had
no songs to work on.

**Known:** the app log has this error, from `save()`:

    EditSongInfoModal.qml:143: TypeError: Cannot read property 'title' of undefined

`save()` reads a row for each song, so the rows were missing while the songs were there.
The error stops the function before it saves or closes the form.

**Likely cause, not proven:** `onSongsChanged` runs `if (several) loadRows()`. `several` is
a binding on `songs`, and it can still be `false` from the empty form when the handler runs.
The rows then appear only at the second change of `songs`, when Apple has sent every tag.

**Try first:** use `songs.length > 1` in that handler. Then open an album whose tags are not
cached and check that the rows are there before loading ends, that the tools change them,
and that Save works. Tags are cached until the app quits, so restart between tries.

**Also check:** why loading ÷ took so long or never ended. The log has no load error. A
10-song album took under 15 seconds once, and had 1 of 10 songs after about 14 seconds
another time. Tag loading and playback requests hold each other up, and music was playing.

## 2. Paste Tracklist does not show how to apply it

**Seen:** a pasted tracklist was not applied. Save ignored it without a message. It was a
made-up list with a different number of songs.

**Known:** the text is applied only by **Set Track Numbers** or **Set Titles** below the
box. Save does not look at the box. Problem 1 also left no rows to apply it to.

**To decide:** apply the list as it is pasted, or warn on Save when it was not applied. Also
show a clear message when the number of lines and songs differ.

## 3. Escape has to be pressed twice

**Known:** the first Escape closes the autocomplete list if it is open, by design
(`Keys.onShortcutOverride` in `LineField`). The second one closes the form.

**Unknown:** whether the list was open that time. If it was not, look at which item has the
focus and at the Escape `Shortcut` in `Main.qml`.

**To decide:** whether one Escape should close both.

## 4. The custom cover of Azizam went back to Apple's after a sync

**Known:** the library database had the custom cover (`blobstore.apple.com`) in the morning
and has Apple's catalog cover (`mzstatic.com`) now, on both the song and the album.

**Suspects, not proven:**

- The installed `/Applications/AMuseic.app` was running all day. It uses the same
  `library-cache/library.db` and does not have this branch's cover fixes, so its sync can
  write the catalog cover back. Quit it and repeat the test before anything else.
- Every sync logs `item cloud-artwork-info batch failed: ... HTTP 500`. That request returns
  the custom covers. Find out which songs are in the failing batch.
- A path in this branch that still puts the catalog cover over a custom one.

Also check in Apple's Music app whether Apple still has the custom cover. If it does, only
the local copy is wrong.

## 5. Added albums show up only after a sync

**Wanted:** an album appears in the library at once when added, and disappears at once when
removed, then goes back with an error if Apple refuses.

**Known:** `add_to_library` in `bridge/auth.rs` waits for Apple, shows the toast and starts
`spawn_library_sync_after_change`. That checks for a new revision after 0.5, 1, 2, 3 and 5
seconds, then syncs. The album is not put in the local library before that.

**Earlier work, all in this branch already:**

- `090e19f` (#38): refresh Recently Added after an add, fix Delete from Library
- `cace95d` (#63): show an added album in Recently Added, toasts for adds and removals
- `a4e2d03`: Recently Added on DAAP

The first two poll Apple's Recently Added list until it changes. No commit was found that
adds the album locally before Apple answers. When signed in to the Apple Store,
`spawn_library_sync_after_change` returns before it gets to that polling.

**Idea:** songs have no library ID until the sync, so show the album from catalog data and
let the sync replace it. Edit Info needs the DAAP ID, so it has to wait for the sync.

## Not tried yet

- Editing songs selected by hand
- A real tracklist with the right number of songs
