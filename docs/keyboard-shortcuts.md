# Keyboard shortcuts

The following bindings are implemented in the app UI. A focused text field can
receive keystrokes instead of playback shortcuts.

| Action | Shortcut | Notes |
|---|---|---|
| Play or pause | `Space` | Requires a current track. |
| Seek backward / forward | `Left` / `Right` | Moves by 10 seconds. |
| Decrease / increase volume | `Down` / `Up` | Changes volume by 5%. |
| Mute or unmute | `M` | |
| Toggle lyrics | `L` | Requires a current track. |
| Toggle Up Next | `Q` | |
| Open fullscreen player | `F` | Requires a current track. |
| Focus search | System Find shortcut | Uses Qt's `StandardKey.Find`. |
| Switch search between Apple Music and Your Library | `Tab` or `Shift+Tab` | While typing in the search field. Your Library needs a signed-in account. |
| Select all songs | `Ctrl+A` (`⌘A` on macOS) | Selects the list you last clicked, or the main list of the page. For Up Next, click a song in it first. A long queue and the Songs page load as you scroll, and only the loaded songs are selected. |
| Edit info of the selected songs | `Ctrl+I` (`⌘I` on macOS) | Library songs, signed in with an Apple Account. |
| Navigate back / forward | `Alt+Left` / `Alt+Right` | |
| Navigate back / forward | `Ctrl+[` / `Ctrl+]` | Alternative bindings. |
| Close the topmost open panel or overlay | `Escape` | |
| Toggle appearance | `Ctrl+Shift+D` | This QML binding uses Ctrl. |
| Toggle MiniPlayer | `Ctrl+Shift+M` | The macOS menu uses `⇧⌘M`. |
| Open or close Settings | System Preferences shortcut; also `Ctrl+,` | The macOS menu uses `⌘,`. |
| Zoom UI in / out / reset | `Ctrl+` / `Ctrl-` / `Ctrl+0` | Adjusts UI scale (75%–150%); takes effect after restart. |

In text fields on macOS, `⌘⌫` deletes the selected text, or everything from the cursor back to the
start of the line.

`⌘←` and `⌘→` move the cursor to the start or end of the line, and `⌘↑` and `⌘↓` to the start or end
of the text. Outside text fields these keys change the track and the volume. `⌃←` and `⌃→` also move
to the start or end of the line, but only when macOS does not use them to switch Spaces.

## macOS menu shortcuts

The native macOS menu adds these bindings:

| Action | Shortcut |
|---|---|
| Home, New, Radio, Library, Search | `⌘1`, `⌘2`, `⌘3`, `⌘4`, `⌘5` |
| New playlist | `⌘N` |
| Favorite current item | `⇧⌘L` |
| Show or hide lyrics | `⌥⌘L` |
| Show or hide Up Next | `⌥⌘Q` |
| Toggle MiniPlayer | `⇧⌘M` |
| Open fullscreen player | `⇧⌘F` |
| Toggle appearance | `⇧⌘D` |
| Previous / next track | `⌘←` / `⌘→` |
| Decrease / increase volume | `⌘↓` / `⌘↑` |
| Mute | `⌥⌘M` |
| Toggle shuffle | `⇧⌘S` |
| Cycle repeat | `⇧⌘R` |
| Open Settings | `⌘,` |
| Close Settings if open, otherwise the window | `⌘W` |
| Navigate back / forward | `⌘[` / `⌘]` |

Some menu actions have no keyboard equivalent. The app's menus show the
currently available macOS commands.
