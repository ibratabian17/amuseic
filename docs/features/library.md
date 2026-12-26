# Your library

After sign-in, the sidebar exposes library destinations for:

- Recently Added
- Artists
- Albums
- Songs
- Music Videos
- Made for You
- Downloaded
- Playlists and pinned items, when present

Select an item to view its details. Track and collection context menus can
offer actions such as play, favorite, download for offline playback, remove from
library or add to a playlist. Sort preferences in library views are persisted
automatically across sessions. Available actions depend on the item type and
account authorization.

An item you delete from the library disappears at once. If Apple Music refuses the
deletion, the item comes back with a message.

A playlist can hold songs that are not in your library. Their menu offers **Add to
Library** instead of **Delete from Library**.

## Uploading songs

When you are signed in with an Apple Account, choose **Upload Songs…** on the Songs page, or
drop files on it, to add your own MP3 and AAC (M4A) files to your iCloud Music Library. The
title, artist, album, other tags and cover come from the file. A song without a title is
named after its file.

Songs upload one at a time, and the button shows which one is uploading. Keep AMuseic open
until it finishes. Files that could not be uploaded are listed with the reason.

Other formats, including lossless ones (ALAC, WAV, FLAC), are refused, and so are songs over
Apple's limit of 200 MB or 2 hours.

## Editing song info

When you are signed in with an Apple Account, right-click a library song and
choose **Edit Info** to change its title, artist, album, album artist, composer,
genre, year, track and disc numbers, compilation flag, comment or cover. Artist,
album, composer and genre fields suggest names from your library.

AMuseic shows the change right away and saves the fields you changed to your iCloud
Music Library in the background. If Apple rejects the save, the songs go back to how
they were and the form opens again with what you typed. Other apps, including Music,
can take several minutes to show the edit.

The form opens with every tag filled in, because the library sync stores them. The first sync
after updating AMuseic reads the whole library once to collect them. Until it finishes, year,
album artist, comment and the track and disc counts show **…** while they load from Apple. You
can edit and save before that.

A cover you set can be replaced but not removed. For a song from Apple Music,
**Restore Original Cover** uploads Apple Music's own cover in its place.

To edit several songs at once, select them, or choose **Edit Info** on an album. A
field that differs between the songs shows **Mixed** and stays as it is unless you type
in it. Under **Songs** you can edit each title and track number, or use a tool on all
of them. The old title stays visible under the new one until you save, and **Undo**
takes back the last tool.

| Tool | What it does |
|---|---|
| Number from Title | Moves a leading number from the title to the track number |
| Title Case | Capitalizes titles |
| Remove Download ID | Removes a number of 8 or more digits from the end |
| Find and Replace, Remove Word, Add to End | Change the text of every title |
| Paste Tracklist | Sets titles and track numbers from a pasted list |

### Edit tags from a terminal

While AMuseic is running and signed in with an Apple Account, the `tags` command
reads and edits the same tags. On macOS the program is
`/Applications/AMuseic.app/Contents/MacOS/AMuseic`.

```sh
AMuseic tags list --selected               # songs selected in the window
AMuseic tags list --album "Moon Safari"    # an album, in track order
AMuseic tags list --find sexy boy          # up to 50 matching songs
echo '[{"id": "i.abc", "title": "New title"}]' | AMuseic tags set
```

`list` prints a JSON array. `set` reads an array in the same shape: each song needs
its `id`, and tags you leave out keep their value. Reading takes
about half a second per song. All songs are saved together.

## Exporting your library

On macOS, **File > Export Library…** saves your songs, playlists and playlist folders to an XML
file laid out like the one Apple Music exports. You need to be signed in with an Apple Account.
AMuseic reads everything from Apple again, which can take a minute or two for a large library, and
shows a message when the file is ready.

The file has no paths to local files and no smart playlists. Its persistent IDs differ from the
ones in Apple Music's own export.

## Offline downloads and song cache

- **Downloaded tracks**: You can download supported tracks, albums, and
  playlists for offline playback. Downloaded audio and lyrics are encrypted
  locally and governed by a 30-day offline lease (which can be verified or
  cleared in Settings → Advanced). Active downloads appear in a status bar and
  activity popover in the sidebar.
- **Song cache**: AMuseic can also keep an encrypted temporary cache of recently
  streamed tracks (with configurable size limits in Settings → Advanced).
