use super::qobject;
use super::state::{
    current_locale, log_error, log_info, shared_client, shared_controller, shared_hls_backend,
    shared_library_store, shared_runtime,
};
use amuseic_api::endpoints;
use amuseic_apple_auth::{AppleStoreError, DaapSongTags, DaapSongTagsEdit, DaapTrack};
use amuseic_core::artwork::{ArtworkFormat, format_artwork_url_js, is_custom_artwork};
use amuseic_core::models::TrackItem;
use amuseic_core::song_list::SongList;
use amuseic_core::tag_suggestions;
use amuseic_core::title_tools::{self, SongTitle, TitleTool};
use cxx_qt::{CxxQtThread, CxxQtType, Threading};
use cxx_qt_lib::QString;
use serde_json::json;
use std::collections::{HashMap, HashSet};
use std::pin::Pin;
use std::sync::atomic::Ordering;
use std::sync::{Arc, Mutex};
use std::time::Duration;

const LOAD_FAILED: &str = "Amuseic.EditInfo.LoadFailed";
const SAVE_FAILED: &str = "Amuseic.EditInfo.SaveFailed";
const PARTLY_SAVED: &str = "Amuseic.EditInfo.PartlySaved";
const COVER_FAILED: &str = "Amuseic.EditInfo.CoverFailed";
/// Edge in pixels of an Apple Music cover that is put back.
const CATALOG_COVER_SIZE: u32 = 1500;
const COVER_ATTEMPTS: u32 = 5;
const COVER_RETRY_DELAY: Duration = Duration::from_secs(2);

/// The library that suggestions come from, kept while the form is open because reading it
/// takes too long for every key press.
static SUGGESTED_SONGS: Mutex<Option<Arc<SongList>>> = Mutex::new(None);

fn suggested_songs() -> Option<Arc<SongList>> {
    let mut songs = SUGGESTED_SONGS.lock().unwrap_or_else(|e| e.into_inner());
    if songs.is_none() {
        *songs = shared_library_store().songs_all();
    }
    songs.clone()
}

/// Tags as Apple last returned or saved them, by DAAP ID, so a form opens again without
/// asking Apple.
static KNOWN_TAGS: Mutex<Option<HashMap<u32, KnownTags>>> = Mutex::new(None);

struct KnownTags {
    tags: DaapSongTags,
    /// Saved from this app, so the next sync reports a change that is already here.
    saved_here: bool,
}

fn with_known_tags<T>(read: impl FnOnce(&mut HashMap<u32, KnownTags>) -> T) -> T {
    let mut known = KNOWN_TAGS.lock().unwrap_or_else(|e| e.into_inner());
    read(known.get_or_insert_default())
}

/// Call with the songs a sync reports as changed.
pub(super) fn forget_changed_tags(changed: &[DaapTrack]) {
    with_known_tags(|known| {
        for song in changed {
            if let Some(tags) = known.get_mut(&song.daap_id)
                && !std::mem::take(&mut tags.saved_here)
            {
                known.remove(&song.daap_id);
            }
        }
    });
}

/// A song open in the Edit Info form.
#[derive(Clone)]
pub(super) struct LoadedSongTags {
    id: String,
    daap_id: u32,
    tags: DaapSongTags,
    /// False while `tags` come from the library, which lacks some; see [`LIBRARY_LACKS`].
    complete: bool,
    /// Apple Music's own cover, when the song has another one.
    catalog_cover: Option<String>,
    /// Address of the image last uploaded from the form.
    uploaded_cover: Option<String>,
}

/// Tags the library does not keep. They stay out of the form until Apple returns them.
const LIBRARY_LACKS: [&str; 5] = [
    "album_artist",
    "comment",
    "year",
    "track_count",
    "disc_count",
];

/// The cover that a save puts on the open songs.
type BridgeChange = Box<dyn FnOnce(Pin<&mut qobject::AuthBridge>) + Send>;

#[derive(Clone)]
enum NewCover {
    /// Address of a local image.
    Image(String),
    /// Apple Music's own cover of each song that has another one.
    Catalog,
}

impl LoadedSongTags {
    fn from_library(track: TrackItem, daap_id: u32) -> Self {
        let known = with_known_tags(|known| known.get(&daap_id).map(|known| known.tags.clone()));
        let number = |value: u32| u16::try_from(value).unwrap_or_default();
        Self {
            daap_id,
            complete: known.is_some(),
            tags: known.unwrap_or_else(|| DaapSongTags {
                title: track.title,
                artist: track.artist_name,
                album: track.album_name,
                composer: track.composer_name,
                genre: track.genre_names.into_iter().next().unwrap_or_default(),
                track_number: number(track.track_number),
                disc_number: number(track.disc_number),
                compilation: track.is_compilation,
                ..Default::default()
            }),
            id: track.id,
            catalog_cover: None,
            uploaded_cover: None,
        }
    }

    fn wanted_cover<'a>(&'a self, cover: Option<&'a NewCover>) -> Option<&'a str> {
        match cover? {
            NewCover::Image(url) => Some(url),
            NewCover::Catalog => self.catalog_cover.as_deref(),
        }
    }
}

fn form_json(songs: &[LoadedSongTags]) -> QString {
    let songs: Vec<_> = songs
        .iter()
        .map(|song| {
            let mut tags = json!(song.tags);
            if let Some(tags) = tags.as_object_mut().filter(|_| !song.complete) {
                tags.retain(|tag, _| !LIBRARY_LACKS.contains(&tag.as_str()));
            }
            tags
        })
        .collect();
    QString::from(&json!(songs).to_string())
}

impl qobject::AppBridge {
    /// Names from the library that complete `typed` in a tag field, as a JSON array.
    pub fn tag_suggestions(&self, field: &QString, typed: &QString) -> QString {
        let Some(songs) = suggested_songs() else {
            return QString::from("[]");
        };
        let names = tag_suggestions::suggest(&songs, &field.to_string(), &typed.to_string());
        QString::from(&json!(names).to_string())
    }

    /// Runs a [`TitleTool`] on `[{title, track_number}]`. Returns its `ToolResult`, or
    /// `{bad_line}` with the tracklist line it could not read.
    pub fn apply_title_tool(&self, tool_json: &QString, songs_json: &QString) -> QString {
        let tool = serde_json::from_str::<TitleTool>(&tool_json.to_string());
        let songs = serde_json::from_str::<Vec<SongTitle>>(&songs_json.to_string());
        let reply = match (tool, songs) {
            (Ok(tool), Ok(songs)) => match title_tools::apply(&tool, &songs) {
                Ok(result) => json!(result),
                Err(err) => json!({ "bad_line": err.0 }),
            },
            (Err(err), _) | (_, Err(err)) => {
                log_error("library", &format!("Invalid title tool request: {err}"));
                json!({ "bad_line": err.to_string() })
            }
        };
        QString::from(&reply.to_string())
    }
}

impl qobject::AuthBridge {
    /// Opens library songs in `song_tags_json` with what the library knows about them, then
    /// adds the tags only Apple has, or sets `song_tags_error`. A library album ID in
    /// `ids_json` stands for its songs.
    pub fn load_song_tags(mut self: Pin<&mut Self>, ids_json: &QString) {
        let ids = ids_json.to_string();
        let current = Arc::clone(&self.song_tags_request);
        let request = current.fetch_add(1, Ordering::AcqRel).wrapping_add(1);
        self.as_mut().rust_mut().get_mut().song_tags_loaded.clear();
        self.as_mut().set_song_tags_json(QString::default());
        self.as_mut().set_song_tags_cover(QString::default());
        self.as_mut()
            .set_song_tags_catalog_cover(QString::default());
        self.as_mut().set_song_tags_error(QString::default());
        self.as_mut().set_song_tags_done(0);
        self.as_mut().set_song_tags_total(0);
        self.as_mut().set_song_tags_busy(false);
        self.as_mut().set_song_tags_loading(true);
        let qt_thread = self.qt_thread();
        shared_runtime().spawn_blocking(move || {
            let is_current = || current.load(Ordering::Acquire) == request;
            let update = |change: BridgeChange| {
                let _ = qt_thread.queue(move |qobj| {
                    if qobj.song_tags_request.load(Ordering::Acquire) == request {
                        change(qobj);
                    }
                });
            };
            let fail = |err: AppleStoreError| {
                if is_current() {
                    log_error("library", &format!("Could not load tags of {ids}: {err}"));
                }
                update(Box::new(|mut qobj| {
                    qobj.as_mut().set_song_tags_loading(false);
                    qobj.set_song_tags_error(QString::from(LOAD_FAILED));
                }));
            };
            let tracks = match library_songs(&ids) {
                Ok(tracks) => tracks,
                Err(err) => return fail(err),
            };
            let cover = QString::from(&tracks[0].0.artwork_url);
            let changed_covers = changed_catalog_covers(&tracks);
            let songs: Vec<_> = tracks
                .into_iter()
                .map(|(track, daap_id)| LoadedSongTags::from_library(track, daap_id))
                .collect();
            let missing: Vec<u32> = songs
                .iter()
                .filter(|song| !song.complete)
                .map(|song| song.daap_id)
                .collect();
            let total = i32::try_from(missing.len()).unwrap_or(i32::MAX);
            let loading = total > 0;
            update(Box::new(move |mut qobj| {
                qobj.as_mut().set_song_tags_cover(cover);
                qobj.as_mut().set_song_tags_total(total);
                qobj.as_mut().set_song_tags_loading(loading);
                let json = form_json(&songs);
                qobj.as_mut().rust_mut().get_mut().song_tags_loaded = songs;
                qobj.set_song_tags_json(json);
            }));
            if !changed_covers.is_empty() {
                offer_catalog_covers(qt_thread.clone(), request, changed_covers);
            }
            if is_current() {
                suggested_songs();
            }
            if !loading {
                return;
            }

            let mut done = 0;
            let result = shared_hls_backend().apple_store().daap_song_tags(
                &missing,
                &mut |daap_id, tags| {
                    let known = KnownTags {
                        tags: tags.clone(),
                        saved_here: false,
                    };
                    with_known_tags(|all| all.insert(daap_id, known));
                    done += 1;
                    let done = done;
                    update(Box::new(move |qobj| qobj.set_song_tags_done(done)));
                    is_current()
                },
            );
            match result {
                Ok(tags) => {
                    let tags: HashMap<u32, _> = missing.into_iter().zip(tags).collect();
                    update(Box::new(move |mut qobj| {
                        let songs = &mut qobj.as_mut().rust_mut().get_mut().song_tags_loaded;
                        for song in songs.iter_mut() {
                            if let Some(tags) = tags.get(&song.daap_id) {
                                song.tags = tags.clone();
                                song.complete = true;
                            }
                        }
                        let json = form_json(songs);
                        qobj.as_mut().set_song_tags_json(json);
                        qobj.set_song_tags_loading(false);
                    }));
                }
                Err(err) => fail(err),
            }
        });
    }

    /// Call when the form closes. Stops a running load, which holds up playback requests,
    /// but not a save.
    pub fn cancel_song_tags_load(mut self: Pin<&mut Self>) {
        *SUGGESTED_SONGS.lock().unwrap_or_else(|e| e.into_inner()) = None;
        if self.song_tags_loading {
            self.song_tags_request.fetch_add(1, Ordering::AcqRel);
            self.as_mut().set_song_tags_loading(false);
        }
    }

    /// Shows the edited form of the loaded songs, given in the same order, everywhere at
    /// once, then saves it to Apple. `cover` is an image to put on all of them, the
    /// `song_tags_catalog_cover` to give each its Apple Music cover back, or empty. What
    /// could not be saved goes back to how it was, with `song_tags_error` set.
    /// `song_tags_revision` rises on both.
    pub fn save_song_tags(mut self: Pin<&mut Self>, edited_json: &QString, cover: &QString) {
        if self.song_tags_busy {
            return;
        }
        let edited = serde_json::from_str::<Vec<DaapSongTags>>(&edited_json.to_string())
            .ok()
            .filter(|edited| !edited.is_empty() && edited.len() == self.song_tags_loaded.len());
        let Some(edited) = edited else {
            log_error(
                "library",
                "Could not save tags: no song loaded or invalid form",
            );
            self.as_mut()
                .set_song_tags_error(QString::from(SAVE_FAILED));
            return;
        };
        let mut songs = self.song_tags_loaded.clone();
        let cover = if cover.is_empty() {
            None
        } else if *cover == self.song_tags_catalog_cover {
            Some(NewCover::Catalog)
        } else {
            let path = super::auth::resolve_local_file_path(&cover.to_string());
            let Ok(url) = reqwest::Url::from_file_path(&path) else {
                log_error("library", &format!("Not a cover image: {}", path.display()));
                self.set_song_tags_error(QString::from(COVER_FAILED));
                return;
            };
            Some(NewCover::Image(url.into()))
        };
        // Also stops a running load. Songs are saved without it, since only what the form
        // changed is sent.
        let request = self
            .song_tags_request
            .fetch_add(1, Ordering::AcqRel)
            .wrapping_add(1);
        self.as_mut().set_song_tags_loading(false);
        self.as_mut().set_song_tags_error(QString::default());
        self.as_mut().set_song_tags_busy(true);
        let qt_thread = self.qt_thread();
        shared_runtime().spawn_blocking(move || {
            let before = shared_library_store()
                .songs_by_ids(&songs.iter().map(|song| song.id.clone()).collect());
            let expected: Vec<_> = songs
                .iter()
                .zip(&edited)
                .map(|(song, tags)| LoadedSongTags {
                    tags: tags.clone(),
                    uploaded_cover: song
                        .wanted_cover(cover.as_ref())
                        .map(str::to_owned)
                        .or_else(|| song.uploaded_cover.clone()),
                    ..song.clone()
                })
                .collect();
            show(&before, &songs, &expected, cover.as_ref());
            publish(&qt_thread);

            let original = songs.clone();
            // A form opened during the save must not show the old tags.
            with_known_tags(|known| {
                for song in &songs {
                    known.remove(&song.daap_id);
                }
            });
            let (saved, mut result) = save_tags(&mut songs, &edited);
            let mut with_new_cover = Vec::new();
            if let (Ok(()), Some(cover)) = (&result, &cover) {
                (with_new_cover, result) = save_cover(&mut songs, cover);
            }
            if result.is_err() {
                shared_library_store().put_songs(&before);
                show(&before, &original, &songs, cover.as_ref());
            }
            with_known_tags(|known| {
                for (song, old) in songs.iter().zip(&original) {
                    // A load that the save stopped may have added the old tags.
                    known.remove(&song.daap_id);
                    if !song.complete {
                        continue;
                    }
                    let tags = KnownTags {
                        tags: song.tags.clone(),
                        saved_here: song.tags != old.tags
                            || song.uploaded_cover != old.uploaded_cover,
                    };
                    known.insert(song.daap_id, tags);
                }
            });
            if saved > 0 || !with_new_cover.is_empty() {
                log_info(
                    "library",
                    &format!(
                        "Saved tags of {saved} songs and covers of {}",
                        with_new_cover.len()
                    ),
                );
                super::library_sync::spawn_library_sync_after_change();
            }
            let count = |n: usize| i32::try_from(n).unwrap_or(i32::MAX);
            let total = count(songs.len());
            let done = songs.iter().zip(&edited);
            let done = count(done.filter(|(song, edited)| song.tags == **edited).count());
            let _ = qt_thread.queue(move |mut qobj| {
                let is_current = qobj.song_tags_request.load(Ordering::Acquire) == request;
                if is_current {
                    qobj.as_mut().rust_mut().get_mut().song_tags_loaded = songs;
                    qobj.as_mut().set_song_tags_busy(false);
                }
                match result {
                    Ok(()) => {}
                    Err(failure) if is_current => {
                        qobj.as_mut().set_song_tags_done(done);
                        qobj.as_mut().set_song_tags_total(total);
                        qobj.as_mut()
                            .set_song_tags_error(QString::from(failure.form_message(saved)));
                    }
                    Err(failure) => qobj
                        .as_mut()
                        .library_toast(QString::from(failure.form_message(0))),
                }
            });
            publish(&qt_thread);
            if !with_new_cover.is_empty() {
                show_new_covers(&before, &with_new_cover);
                publish(&qt_thread);
            }
        });
    }
}

#[derive(Clone, Copy)]
enum SaveFailure {
    Tags,
    Cover,
}

impl SaveFailure {
    fn form_message(self, saved: usize) -> &'static str {
        match self {
            Self::Tags if saved > 0 => PARTLY_SAVED,
            Self::Tags => SAVE_FAILED,
            Self::Cover => COVER_FAILED,
        }
    }
}

/// Reloads what is on screen from the library.
fn publish(qt_thread: &CxxQtThread<qobject::AuthBridge>) {
    let _ = qt_thread.queue(|mut qobj| {
        let next = qobj.song_tags_revision.wrapping_add(1);
        qobj.as_mut().set_song_tags_revision(next);
    });
}

/// Shows `songs`, edited from `original`, in the library and the player. `before` holds the
/// same songs as the library had them, and supplies the cover of those `cover` is not on.
fn show(
    before: &[TrackItem],
    original: &[LoadedSongTags],
    songs: &[LoadedSongTags],
    cover: Option<&NewCover>,
) {
    let library = shared_library_store();
    let mut tracks = before.to_vec();
    for track in &mut tracks {
        let Some(song) = songs.iter().find(|song| song.id == track.id) else {
            continue;
        };
        let tags = &song.tags;
        track.title = tags.title.clone();
        // The library may name the artist without the guests that Apple's tag has.
        if original
            .iter()
            .any(|old| old.id == song.id && old.tags.artist != tags.artist)
        {
            track.artist_name = tags.artist.clone();
        }
        track.album_name = tags.album.clone();
        track.composer_name = tags.composer.clone();
        track.genre_names = Some(tags.genre.clone())
            .filter(|genre| !genre.is_empty())
            .into_iter()
            .collect();
        track.track_number = tags.track_number.into();
        track.disc_number = tags.disc_number.into();
        track.is_compilation = tags.compilation;
        if let Some(url) = song.wanted_cover(cover)
            && song.uploaded_cover.as_deref() == Some(url)
        {
            track.artwork_url = url.to_owned();
            track.artwork_colors.clear();
        }
    }
    library.regroup_edited_songs(&mut tracks);
    library.put_songs(&tracks);
    if let Some(songs) = library.songs_all() {
        let (_, lang) = current_locale();
        shared_runtime().block_on(super::library_sync::install_song_snapshot(
            shared_client(),
            &lang,
            songs,
        ));
    }
    update_player(tracks);
}

fn update_player(tracks: Vec<TrackItem>) {
    shared_runtime().spawn(async move { shared_controller().update_song_tags(&tracks).await });
}

/// Saves the songs whose tags changed. Returns how many songs were saved.
fn save_tags(
    songs: &mut [LoadedSongTags],
    edited: &[DaapSongTags],
) -> (usize, Result<(), SaveFailure>) {
    let edits: Vec<_> = songs
        .iter()
        .zip(edited)
        .filter(|(song, edited)| song.tags != **edited)
        .map(|(song, edited)| DaapSongTagsEdit {
            daap_id: song.daap_id,
            original: song.tags.clone(),
            edited: edited.clone(),
        })
        .collect();
    let mut saved = HashSet::new();
    let result = shared_hls_backend()
        .apple_store()
        .daap_edit_song_tags(&edits, &mut |daap_id| {
            saved.insert(daap_id);
        });
    for edit in edits.iter().filter(|edit| saved.contains(&edit.daap_id)) {
        for song in songs.iter_mut().filter(|s| s.daap_id == edit.daap_id) {
            song.tags = edit.edited.clone();
        }
    }
    let result = result.map(|_| ()).map_err(|err| {
        log_error("library", &format!("Could not save tags: {err}"));
        SaveFailure::Tags
    });
    (saved.len(), result)
}

/// The covers that songs still need, each with the positions of those songs.
fn missing_covers(songs: &[LoadedSongTags], cover: &NewCover) -> Vec<(String, Vec<usize>)> {
    let mut covers: Vec<(String, Vec<usize>)> = Vec::new();
    for (i, song) in songs.iter().enumerate() {
        let Some(url) = song.wanted_cover(Some(cover)) else {
            continue;
        };
        if song.uploaded_cover.as_deref() == Some(url) {
            continue;
        }
        match covers.iter_mut().find(|(known, _)| known == url) {
            Some((_, positions)) => positions.push(i),
            None => covers.push((url.to_owned(), vec![i])),
        }
    }
    covers
}

/// Uploads each missing cover once for all its songs. Returns the DAAP and library IDs of
/// the songs that got one.
fn save_cover(
    songs: &mut [LoadedSongTags],
    cover: &NewCover,
) -> (Vec<(u32, String)>, Result<(), SaveFailure>) {
    let store = shared_hls_backend().apple_store();
    let mut changed = Vec::new();
    for (url, positions) in missing_covers(songs, cover) {
        let daap_ids: Vec<u32> = positions.iter().map(|&i| songs[i].daap_id).collect();
        let result = read_cover(&url).and_then(|image| {
            store
                .upload_song_artwork(&daap_ids, &image)
                .map_err(|err| err.to_string())
        });
        if let Err(err) = result {
            log_error("library", &format!("Could not save song cover: {err}"));
            return (changed, Err(SaveFailure::Cover));
        }
        for i in positions {
            songs[i].uploaded_cover = Some(url.clone());
            changed.push((songs[i].daap_id, songs[i].id.clone()));
        }
    }
    (changed, Ok(()))
}

/// Reads a local image, or downloads a cover from the Apple Music catalog.
fn read_cover(url: &str) -> Result<Vec<u8>, String> {
    let address = reqwest::Url::parse(url).map_err(|err| err.to_string())?;
    if let Ok(path) = address.to_file_path() {
        return std::fs::read(&path).map_err(|err| format!("{}: {err}", path.display()));
    }
    let url = format_artwork_url_js(
        url,
        CATALOG_COVER_SIZE,
        CATALOG_COVER_SIZE,
        Some("bb"),
        None,
        ArtworkFormat::Jpeg,
        1.0,
    );
    let download = async {
        let reply = reqwest::get(&url).await?.error_for_status()?;
        reply.bytes().await
    };
    shared_runtime()
        .block_on(download)
        .map(|image| image.to_vec())
        .map_err(|err| err.to_string())
}

/// DAAP and catalog IDs of the Apple Music songs whose cover is not the catalog's.
fn changed_catalog_covers(songs: &[(TrackItem, u32)]) -> Vec<(u32, String)> {
    songs
        .iter()
        .filter(|(track, _)| !track.catalog_id.is_empty() && is_custom_artwork(&track.artwork_url))
        .map(|(track, daap_id)| (*daap_id, track.catalog_id.clone()))
        .collect()
}

/// Finds Apple Music's own covers and offers them in the form that made `request`.
fn offer_catalog_covers(
    qt_thread: CxxQtThread<qobject::AuthBridge>,
    request: u32,
    songs: Vec<(u32, String)>,
) {
    shared_runtime().spawn(async move {
        let (sf, lang) = current_locale();
        let ids: Vec<String> = songs.iter().map(|(_, id)| id.clone()).collect();
        let found = endpoints::fetch_catalog_song_artworks(shared_client(), &sf, &lang, &ids).await;
        let covers: HashMap<u32, String> = songs
            .into_iter()
            .filter_map(|(daap_id, id)| {
                let (url, _) = found.get(&id)?;
                (!url.is_empty()).then(|| (daap_id, url.clone()))
            })
            .collect();
        let _ = qt_thread.queue(move |mut qobj| {
            if qobj.song_tags_request.load(Ordering::Acquire) != request {
                return;
            }
            let songs = &mut qobj.as_mut().rust_mut().get_mut().song_tags_loaded;
            for song in songs.iter_mut() {
                song.catalog_cover = covers.get(&song.daap_id).cloned();
            }
            let first = songs.iter().find_map(|song| song.catalog_cover.clone());
            qobj.set_song_tags_catalog_cover(QString::from(&first.unwrap_or_default()));
        });
    });
}

/// Replaces the local image on just uploaded covers with Apple's address, once Apple
/// returns another than before. The library sync takes care of any it does not get.
fn show_new_covers(before: &[TrackItem], songs: &[(u32, String)]) {
    let library = shared_library_store();
    let address = |url: &str| url.split('?').next().unwrap_or_default().to_owned();
    let mut pending: HashMap<u32, String> = songs
        .iter()
        .map(|(daap_id, id)| {
            let old = before.iter().find(|track| track.id == *id);
            let old = old.map(|track| address(&track.artwork_url));
            (*daap_id, old.unwrap_or_default())
        })
        .collect();
    for _ in 0..COVER_ATTEMPTS {
        std::thread::sleep(COVER_RETRY_DELAY);
        let daap_ids: Vec<u32> = pending.keys().copied().collect();
        match shared_hls_backend()
            .apple_store()
            .daap_fetch_items_artwork(&daap_ids, &[])
        {
            Ok(found) => {
                let covers: HashMap<u32, _> = found
                    .into_iter()
                    .filter_map(|(id, cover)| Some((id.parse().ok()?, cover)))
                    .filter(|(id, (url, _))| {
                        !url.is_empty() && pending.get(id).is_some_and(|old| address(url) != *old)
                    })
                    .collect();
                library.replace_song_artworks(&covers);
                pending.retain(|id, _| !covers.contains_key(id));
            }
            Err(err) => log_error("library", &format!("Could not fetch new covers: {err}")),
        }
        if pending.is_empty() {
            break;
        }
    }
    if !pending.is_empty() {
        log_error(
            "library",
            &format!("Apple has not returned {} new covers yet", pending.len()),
        );
    }
    update_player(library.songs_by_ids(&songs.iter().map(|(_, id)| id.clone()).collect()));
}

/// The library songs, with DAAP IDs, that `ids_json` names.
fn library_songs(ids_json: &str) -> Result<Vec<(TrackItem, u32)>, AppleStoreError> {
    let fail = |reason: String| AppleStoreError::Store(reason);
    let ids: Vec<String> = serde_json::from_str(ids_json).map_err(|err| fail(err.to_string()))?;
    let store = shared_library_store();
    let found: HashMap<String, TrackItem> = store
        .songs_by_ids(&ids.iter().cloned().collect())
        .into_iter()
        .map(|track| (track.id.clone(), track))
        .collect();
    let mut songs: Vec<(TrackItem, u32)> = Vec::new();
    for id in ids {
        let tracks = match found.get(&id) {
            Some(track) => vec![track.clone()],
            None => store
                .local_album_detail(&id)
                .map(|album| album.tracks)
                .unwrap_or_default(),
        };
        if tracks.is_empty() {
            return Err(fail(format!("{id} is not in the synced library")));
        }
        for track in tracks {
            let daap_id = store
                .daap_id_for_song(&track.id)
                .ok_or_else(|| fail(format!("song {} is not in the synced library", track.id)))?;
            if songs.iter().all(|(_, other)| *other != daap_id) {
                songs.push((track, daap_id));
            }
        }
    }
    if songs.is_empty() {
        return Err(fail("no songs to load".into()));
    }
    Ok(songs)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn library_song(daap_id: u32) -> LoadedSongTags {
        let track = TrackItem {
            id: format!("i.{daap_id}"),
            title: "Azizam".into(),
            artist_name: "Ed Sheeran".into(),
            track_number: 3,
            ..Default::default()
        };
        LoadedSongTags::from_library(track, daap_id)
    }

    fn know(daap_id: u32, saved_here: bool) {
        let tags = DaapSongTags {
            title: "Azizam".into(),
            year: 2025,
            ..Default::default()
        };
        with_known_tags(|known| known.insert(daap_id, KnownTags { tags, saved_here }));
    }

    #[test]
    fn unloaded_tags_stay_out_of_the_form_and_the_save() {
        let song = library_song(1);
        let form = form_json(std::slice::from_ref(&song)).to_string();
        let form: serde_json::Value = serde_json::from_str(&form).unwrap();
        assert_eq!(form[0]["title"], "Azizam");
        assert_eq!(form[0]["track_number"], 3);
        for tag in LIBRARY_LACKS {
            assert!(form[0].get(tag).is_none(), "{tag}");
        }

        // Unedited, so nothing counts as changed.
        let saved: Vec<DaapSongTags> = serde_json::from_value(form).unwrap();
        assert_eq!(saved, [song.tags]);
    }

    #[test]
    fn known_tags_last_until_a_sync_reports_a_change_from_elsewhere() {
        let changed = |daap_id| {
            [DaapTrack {
                daap_id,
                ..Default::default()
            }]
        };
        know(2, false);
        let song = library_song(2);
        assert!(song.complete);
        assert_eq!(song.tags.year, 2025);
        forget_changed_tags(&changed(2));
        assert!(!library_song(2).complete);

        know(3, true);
        forget_changed_tags(&changed(3));
        assert!(library_song(3).complete);
        forget_changed_tags(&changed(3));
        assert!(!library_song(3).complete);
    }

    #[test]
    fn songs_that_need_the_same_cover_share_one_upload() {
        let mut songs = [11, 12, 13, 14].map(library_song);
        for (song, cover) in songs.iter_mut().zip(["a", "b", "a", "a"]) {
            song.catalog_cover = Some(cover.into());
        }
        songs[3].uploaded_cover = Some("a".into());
        assert_eq!(
            missing_covers(&songs, &NewCover::Catalog),
            [("a".into(), vec![0, 2]), ("b".into(), vec![1])]
        );
        assert_eq!(
            missing_covers(&songs, &NewCover::Image("c".into())),
            [("c".into(), vec![0, 1, 2, 3])]
        );
    }

    #[test]
    fn only_apple_music_songs_with_a_changed_cover_can_get_it_back() {
        let song = |catalog_id: &str, artwork_url: &str| TrackItem {
            catalog_id: catalog_id.into(),
            artwork_url: artwork_url.into(),
            ..Default::default()
        };
        let custom = "https://store-033.blobstore.apple.com/a/image?X-Amz-Signature=x";
        let songs = [
            (song("1803412611", custom), 1),
            (song("", custom), 2),
            (song("1803412612", "https://is1-ssl.mzstatic.com/a.jpg"), 3),
        ];
        assert_eq!(
            changed_catalog_covers(&songs),
            [(1, "1803412611".to_owned())]
        );
    }
}
