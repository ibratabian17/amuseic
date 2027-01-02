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

Select an item to view its details. A composer or
genre opens the list of your library songs under it. Track and collection context menus can
offer actions such as play, favorite, download for offline playback, remove from
library or add to a playlist. Sort preferences in library views are persisted
automatically across sessions. Available actions depend on the item type and
account authorization.

An item you delete from the library disappears at once, also from your playlists. If Apple Music refuses the
deletion, the item comes back with a message.

A playlist can hold songs that are not in your library. Their menu offers **Add to
Library** instead of **Delete from Library**. So does the menu of an Apple Music album
until your library has all of its songs.

The search field of a library page keeps the items that have every word you type, in any
order. Songs and Artists match like the [library search](search.md): they allow typos and list
the closest match first, until you pick a sort. Songs looks at the title, artist, album, album
artist and genre. Artists lists album artists, and finds them by their own name or by the name
of an artist on their songs.

## Uploading songs

When you are signed in with an Apple Account, choose **Upload Songs…** on the Songs page, or
drop files or folders on the Songs or Recently Added page, to add your own audio files to your
iCloud Music Library. The folder button next to **Upload Songs…** uploads every song in a folder
and its subfolders; other files, and names that start with a dot, are skipped. On macOS, **Upload Songs…**
and **Upload Folder…** are also in the File menu. The title, artist, album,
other tags and cover come from the file. A song without a title is named after its file.

Songs upload one at a time. The button on the Songs page shows which one is uploading, and
other pages show it in a short message. Keep AMuseic open until it finishes. Files that could
not be uploaded are listed with the reason on the Songs and Recently Added pages.

MP3 and AAC (M4A) files upload directly without re-encoding. Other audio formats, including
lossless ones (ALAC, FLAC, WAV, AIFF) and OGG/Opus, are automatically converted to high-quality
AAC (M4A) before uploading while preserving tags and cover art. On macOS, conversion uses
Apple's built-in CoreAudio encoder (`afconvert`) with Symphonia decoding when needed, so no
extra install is required. On Windows and Linux, `ffmpeg` on `PATH` is required to convert
formats other than MP3 and AAC. Video files and songs over Apple's limit of 200 MB or 2 hours
are refused.

On Android, **Upload Songs…** is in the three-dot menu at the top of the Songs page. It opens the
system file picker, where you can choose several songs, and the page shows the progress. It takes MP3 and AAC (M4A) files only, and has no folder upload. Keep AMuseic
in the foreground until it finishes, because Android can pause an app in the background.

## Editing song info

When you are signed in with an Apple Account, right-click a library song and
choose **Edit Info** to change its title, artist, album, album artist, composer,
genre, year, track and disc numbers, compilation flag, comment, cover or lyrics. Artist,
album, composer and genre fields suggest names from your library.

AMuseic shows the change right away and saves the fields you changed to your iCloud
Music Library in the background. If Apple rejects the save, the songs go back to how
they were and the form opens again with what you typed. Other apps, including Music,
can take several minutes to show the edit.

An album shows its album artist, if its songs name only one. Otherwise it shows the artist of its
first song, or **Various Artists** for a compilation whose songs have different artists.

A song that you give the album and album artist of another album in your library joins that album
right away, also when the song has other guest artists.

The form opens with every tag filled in, because the library sync stores them. The first sync
after updating AMuseic reads the whole library once to collect them. Until it finishes, year,
album artist, comment and the track and disc counts show **…** while they load from Apple. You
can edit and save before that.

To change the cover, choose **Change Cover…**, drop a PNG or JPEG file on the form, or copy an
image and choose **Paste Cover**. To save the cover, drag it from the form to a folder.

A cover you set can be replaced but not removed. For a song from Apple Music,
**Restore Original Cover** uploads Apple Music's own cover in its place.

The lyrics button to the right of the cover opens the song's lyrics in their own window, where
you can edit them or paste new ones. **Done** keeps the text, and **Save** in Edit Info saves
it with the other changes. For a song from Apple Music it starts with Apple
Music's own lyrics, and your version is saved to your library alongside them. To remove
your version, delete all the text and save. The player shows
[your own lyrics first](lyrics.md#your-own-lyrics).

To edit several songs at once, select them and press `Ctrl+I` (`⌘I` on macOS),
or choose **Edit Info** on an album. A
field that differs between the songs shows **Mixed** and stays as it is unless you type
in it. Under **Songs** you can edit each title and track number, or choose a tool
for all of them from the **⋯** menu next to the heading. The old title stays visible under the new one until you save, and **Undo**
takes back the last tool.

The songs open in track order, with songs that have no track number last. If they are
on more than one disc, each disc has its own heading. To move songs to another disc,
select only those songs and change **Disc** under **Details**.

| Tool | What it does |
|---|---|
| Number from Title | Moves a leading number from the title to the track number. For a song with no track number, a number of up to 3 digits at the end is copied instead, and the title stays the same |
| Title Case | Capitalizes titles |
| Remove Download ID | Removes a number of 8 or more digits from the end |
| Find and Replace, Remove Word, Add to End | Change the text of every title |
| Paste Tracklist | Sets titles and track numbers from a pasted list |

### Edit tags from a terminal

While AMuseic is running and signed in with an Apple Account, the `tags` command
reads and edits the same tags and lyrics. On macOS the program is
`/Applications/AMuseic.app/Contents/MacOS/AMuseic`.

```sh
AMuseic tags list --selected               # songs selected in the window
AMuseic tags list --album "Moon Safari"    # an album, in track order
AMuseic tags list --find sexy boy          # up to 50 matching songs
AMuseic tags list --lyrics --selected      # the same list with lyrics
echo '[{"id": "i.abc", "title": "New title"}]' | AMuseic tags set
```

`list` prints a JSON array. `set` reads an array in the same shape: each song needs
its `id`, and tags you leave out keep their value. Reading takes
about half a second per song. All songs are saved together.

`--lyrics` takes a few seconds more per song. It adds `lyrics`, and
`lyrics_from_apple_music`, which is `true` when they are Apple Music's own. `set` saves
changed `lyrics` as your own, one song after another. Empty text removes them.

## Exporting your library

On macOS, **File > Export Library…** saves your songs, playlists and playlist folders to an XML
file laid out like the one Apple Music exports. You need to be signed in with an Apple Account.
AMuseic reads everything from Apple again, which can take a minute or two for a large library, and
shows a message when the file is ready.

The file has no paths to local files and no smart playlists. Its persistent IDs differ from the
ones in Apple Music's own export.

### Export from a terminal

```sh
AMuseic library export ~/Desktop/Library.xml
```

This writes the songs AMuseic last synced, without asking Apple, so it takes seconds and works
whether or not AMuseic is running. On macOS the program is
`/Applications/AMuseic.app/Contents/MacOS/AMuseic`.

The synced library has fewer details than **Export Library…**. The file has no playlists, play and
skip counts, play dates, release dates, modification dates, file sizes, bit rates or sample rates,
and names the kind of file only for Apple Music songs.

## Offline downloads and song cache

- **Downloaded tracks**: You can download supported tracks, albums, and
  playlists for offline playback. Downloaded audio and lyrics are encrypted
  locally and governed by a 30-day offline lease (which can be verified or
  cleared in Settings → Advanced). Active downloads appear in a status bar and
  activity popover in the sidebar.
- **Song cache**: AMuseic can also keep an encrypted temporary cache of recently
  streamed tracks (with configurable size limits in Settings → Advanced).
