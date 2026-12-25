# Edit Info: what is left

Delete this file before the branch is merged.

## Custom covers

- **Test on a real album.** A cover that was about to expire was replaced by Apple's catalog
  cover. That is fixed and has a store test, but the library had no custom cover left to try
  it on. Quit the installed app first: it shares `library-cache/library.db` and does not have
  this fix. Set a cover, then sync a day later.
- **One bad song loses a whole batch.** `item cloud-artwork-info batch failed: ... HTTP 500`
  was one batch of 16 songs. Asked one at a time, 4 failed, 11 returned a cover and 1
  returned none. Those 11 covers are dropped at each sync. Retrying a failed batch song by
  song in `daap/library.rs` would keep them.

## Escape pressed twice

Not reproduced. With real key events in the full app, one Escape closed the form right after
it opened, and one Escape in the tracklist box reached the handler that closes it. If it
happens again, note which field had the focus.

## Not tried yet

- Why the tags of ÷ (Deluxe) loaded so slowly, or never finished. Tag loading and playback
  requests hold each other up, and music was playing.
- Saving while tags still load, against Apple. Only the QML test covers it.
- Editing songs selected by hand
- A real tracklist with the right number of songs
