//! Background library synchronization coordinator.
//!
//! When an Apple Account Store session is signed in, sync uses 100% Apple Cloud
//! Library DAAP (`daap_check_revision` + `daap_sync_library`) for songs, music
//! videos, playlists, and locally derived albums, artists, and recently added.
//! Web OAuth / Media-User-Token sessions continue using AMP probe + collection sync.

use super::state::{
    app_support_dir, current_auth_bridge_thread, current_locale, log_error, log_info,
    shared_client, shared_hls_backend, shared_library_store, shared_runtime, wait_for_session_boot,
};
use amuseic_api::client::AmpClient;
use amuseic_api::endpoints;
use amuseic_apple_auth::{AppleMusicStore, DaapCollaborator, DaapContainer, DaapTrack};
use amuseic_core::models::{LockupItem, PageData, PlaylistCollaborator, TrackItem};
use amuseic_core::song_list::SongList;
use amuseic_musickit::library_db::{ContainerItemInput, StoredPin};
use amuseic_musickit::library_store::{
    LibraryCollection, LibraryDetailKind, LibraryProbeSnapshot, LibraryStore, LibrarySyncProgress,
    RECENTLY_ADDED_PROBE_LIMIT, now_unix_secs,
};
use cxx_qt_lib::QString;
use std::collections::{BTreeMap, HashMap, HashSet};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};

static LIBRARY_SYNC_IN_FLIGHT: AtomicBool = AtomicBool::new(false);
static LIBRARY_SYNC_PERIODIC_STARTED: AtomicBool = AtomicBool::new(false);
static DAAP_ARTWORK_HYDRATION_IN_FLIGHT: AtomicBool = AtomicBool::new(false);

/// Bumped on sign-out so a sync started by the previous account stops writing
/// its snapshot and state after the session has moved on.
static LIBRARY_SYNC_EPOCH: AtomicU64 = AtomicU64::new(0);

const PERIODIC_SYNC_INTERVAL_SECS: u64 = 15 * 60;

fn is_current_epoch(epoch: u64) -> bool {
    LIBRARY_SYNC_EPOCH.load(Ordering::Acquire) == epoch
}

pub(crate) fn library_sync_state() -> &'static str {
    let progress = shared_library_store().progress();
    if progress.active {
        "building"
    } else if progress.last_sync_unix > 0 && progress.error.is_empty() {
        "ready"
    } else {
        "idle"
    }
}

pub(super) fn reset_library_sync() {
    LIBRARY_SYNC_EPOCH.fetch_add(1, Ordering::AcqRel);
    LIBRARY_SYNC_IN_FLIGHT.store(false, Ordering::Release);
    LIBRARY_SYNC_PERIODIC_STARTED.store(false, Ordering::Release);
    DAAP_ARTWORK_HYDRATION_IN_FLIGHT.store(false, Ordering::Release);
    shared_library_store().clear_all();
    remove_old_song_snapshots();
    publish_progress(LibrarySyncProgress::default());
}

pub(super) fn spawn_library_sync(force_full: bool) {
    if LIBRARY_SYNC_IN_FLIGHT.swap(true, Ordering::AcqRel) {
        return;
    }
    let epoch = LIBRARY_SYNC_EPOCH.load(Ordering::Acquire);
    ensure_periodic_sync(epoch);
    shared_runtime().spawn(async move {
        run_library_sync(epoch, force_full).await;
        if is_current_epoch(epoch) {
            LIBRARY_SYNC_IN_FLIGHT.store(false, Ordering::Release);
        }
    });
}

/// Refreshes the library once Apple reflects an add or a tag edit. When signed in with an
/// Apple Account, polls DAAP `daap_check_revision` until the revision bumps and
/// runs a 100% DAAP delta sync (which also rebuilds Recently Added immediately).
/// Non-Apple-Account sessions poll AMP `/me/library/recently-added`.
pub(super) fn spawn_library_sync_after_change() {
    let epoch = LIBRARY_SYNC_EPOCH.load(Ordering::Acquire);
    shared_runtime().spawn(async move {
        let store = shared_library_store();
        let apple_store = Arc::clone(shared_hls_backend().apple_store());
        if apple_store.is_signed_in() {
            let before_rev = store.daap_revision().unwrap_or(0);
            for delay_ms in [500u64, 1000, 2000, 3000, 5000] {
                tokio::time::sleep(std::time::Duration::from_millis(delay_ms)).await;
                if !is_current_epoch(epoch) {
                    return;
                }
                let rev_store = Arc::clone(&apple_store);
                if let Ok(Ok(server_rev)) =
                    tokio::task::spawn_blocking(move || rev_store.daap_check_revision()).await
                    && server_rev != before_rev
                {
                    spawn_library_sync(false);
                    return;
                }
            }
            spawn_library_sync(false);
            return;
        }
        let (_, lang) = current_locale();
        let client = shared_client();
        let before = store.recent_top_ids();
        for delay_secs in [1, 2, 3, 5, 8, 13] {
            tokio::time::sleep(std::time::Duration::from_secs(delay_secs)).await;
            if !is_current_epoch(epoch) {
                return;
            }
            match endpoints::fetch_library_recently_added_top_ids(
                client,
                &lang,
                RECENTLY_ADDED_PROBE_LIMIT,
            )
            .await
            {
                Ok(ids) if ids != before => {
                    match endpoints::fetch_library_recently_added(client, &lang).await {
                        Ok(page) if is_current_epoch(epoch) => {
                            store.save_recently_added(
                                page.shelves.into_iter().flat_map(|s| s.items).collect(),
                            );
                            publish_refresh(None);
                        }
                        Ok(_) => return,
                        Err(err) => log_error(
                            "library-sync",
                            &format!("recently-added refresh failed: {err}"),
                        ),
                    }
                    break;
                }
                Ok(_) => {}
                Err(err) => {
                    log_error(
                        "library-sync",
                        &format!("recently-added probe failed: {err}"),
                    );
                    break;
                }
            }
        }
        spawn_library_sync(false);
    });
}

fn ensure_periodic_sync(epoch: u64) {
    if LIBRARY_SYNC_PERIODIC_STARTED.swap(true, Ordering::AcqRel) {
        return;
    }
    shared_runtime().spawn(async move {
        loop {
            tokio::time::sleep(std::time::Duration::from_secs(PERIODIC_SYNC_INTERVAL_SECS)).await;
            if !is_current_epoch(epoch) {
                return;
            }
            if shared_client().has_user_token().await {
                spawn_library_sync(false);
            }
        }
    });
}

fn publish_progress(progress: LibrarySyncProgress) {
    shared_library_store().set_progress(progress.clone());
    if let Some(qt_thread) = current_auth_bridge_thread() {
        let _ = qt_thread.queue(move |mut qobj| {
            qobj.as_mut().set_library_sync_active(progress.active);
            qobj.as_mut()
                .set_library_sync_stage(QString::from(&progress.stage));
            qobj.as_mut().set_library_sync_progress(progress.progress);
            qobj.as_mut()
                .set_library_sync_completed_steps(progress.completed_steps as i32);
            qobj.as_mut()
                .set_library_sync_total_steps(progress.total_steps as i32);
            qobj.as_mut()
                .set_library_sync_last_unix(progress.last_sync_unix as i64);
            qobj.as_mut()
                .set_library_sync_error(QString::from(&progress.error));
        });
    }
}

/// Gives songs that are new in the library their catalog cover, so they do not show without
/// one until the covers of the whole library are checked. Songs of an album that already has
/// a cover are left for `apply_daap_songs_sync`, since that cover may be a custom one.
async fn fill_covers_of_new_songs(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    songs: &mut [(u32, TrackItem)],
) {
    let ids = songs.iter().map(|(_, song)| song.id.clone()).collect();
    let known = shared_library_store().songs_by_ids(&ids);
    let known: HashSet<String> = known.into_iter().map(|song| song.id).collect();
    let with_covers = shared_library_store().albums_with_covers();
    let mut new_songs: Vec<&mut TrackItem> = songs
        .iter_mut()
        .map(|(_, song)| song)
        .filter(|song| !known.contains(&song.id) && !with_covers.contains(&song.album_id))
        .collect();
    let song_of_album = one_song_per_coverless_album(&new_songs);
    let catalog_ids: Vec<String> = song_of_album.values().cloned().collect();
    let covers = endpoints::fetch_catalog_song_artworks(client, sf, lang, &catalog_ids).await;
    put_album_covers(&mut new_songs, &song_of_album, &covers);
}

/// The catalog ID of one song for each album that has songs without a cover.
fn one_song_per_coverless_album(songs: &[&mut TrackItem]) -> HashMap<String, String> {
    let mut song_of_album = HashMap::new();
    for song in songs {
        if song.artwork_url.is_empty() && !song.catalog_id.is_empty() && !song.album_id.is_empty() {
            song_of_album
                .entry(song.album_id.clone())
                .or_insert_with(|| song.catalog_id.clone());
        }
    }
    song_of_album
}

/// Gives songs without a cover the one in `covers` of their album's song in `song_of_album`.
fn put_album_covers(
    songs: &mut [&mut TrackItem],
    song_of_album: &HashMap<String, String>,
    covers: &HashMap<String, (String, Vec<String>)>,
) {
    for song in songs {
        if song.artwork_url.is_empty()
            && !song.catalog_id.is_empty()
            && let Some(catalog_id) = song_of_album.get(&song.album_id)
            && let Some((cover, colors)) = covers.get(catalog_id)
        {
            song.artwork_url.clone_from(cover);
            if song.artwork_colors.is_empty() {
                song.artwork_colors.clone_from(colors);
            }
        }
    }
}

fn publish_refresh(playlists: Option<Vec<LockupItem>>) {
    if let Some(qt_thread) = current_auth_bridge_thread() {
        let playlists_json = playlists.and_then(|items| serde_json::to_string(&items).ok());
        let _ = qt_thread.queue(move |mut qobj| {
            if let Some(json) = playlists_json {
                qobj.as_mut().set_playlists_json(QString::from(&json));
            }
            let next = qobj.as_ref().library_revision.wrapping_add(1);
            qobj.as_mut().set_library_revision(next);
        });
    }
}

struct CollectionSyncOutcome {
    any_updated: bool,
    synced: Vec<LibraryCollection>,
    updated_playlists: Option<Vec<LockupItem>>,
    first_error: Option<String>,
}

/// Fetches and persists each requested AMP library collection in order,
/// reporting progress with an optional `completed_offset` (used when DAAP
/// already completed the songs step).
#[allow(clippy::too_many_arguments)]
async fn sync_collections(
    epoch: u64,
    collections: &[LibraryCollection],
    completed_offset: u32,
    total_steps: u32,
    prev_last_sync: u64,
    client: &Arc<AmpClient>,
    store: &Arc<LibraryStore>,
    lang: &str,
) -> Option<CollectionSyncOutcome> {
    let mut outcome = CollectionSyncOutcome {
        any_updated: false,
        synced: Vec::new(),
        updated_playlists: None,
        first_error: None,
    };

    for (idx, collection) in collections.iter().copied().enumerate() {
        if !is_current_epoch(epoch) {
            return None;
        }
        let completed = completed_offset.saturating_add(idx as u32);
        publish_progress(LibrarySyncProgress {
            active: true,
            stage: collection.stage_key().into(),
            progress: (completed as f64 + 0.15) / (total_steps.max(1) as f64),
            completed_steps: completed,
            total_steps,
            last_sync_unix: prev_last_sync,
            error: String::new(),
        });

        match collection {
            LibraryCollection::Playlists => {
                match endpoints::fetch_library_all_playlists(client, lang).await {
                    Ok(page) => {
                        let items: Vec<LockupItem> =
                            page.shelves.into_iter().flat_map(|s| s.items).collect();
                        if is_current_epoch(epoch) {
                            store.save_playlists(items.clone());
                            outcome.updated_playlists = Some(items);
                            outcome.any_updated = true;
                            outcome.synced.push(collection);
                        }
                    }
                    Err(err) => {
                        log_error("library-sync", &format!("playlists sync failed: {err}"));
                        outcome.first_error.get_or_insert_with(|| err.to_string());
                    }
                }
            }
            LibraryCollection::MadeForYou => {
                match endpoints::fetch_library_made_for_you(client, lang, None).await {
                    Ok(page) => {
                        let items: Vec<LockupItem> =
                            page.shelves.into_iter().flat_map(|s| s.items).collect();
                        if is_current_epoch(epoch) {
                            store.save_made_for_you(items);
                            outcome.any_updated = true;
                            outcome.synced.push(collection);
                        }
                    }
                    Err(err) => {
                        log_error("library-sync", &format!("made-for-you sync failed: {err}"));
                        outcome.first_error.get_or_insert_with(|| err.to_string());
                    }
                }
            }
            LibraryCollection::RecentlyAdded => {
                match endpoints::fetch_library_recently_added(client, lang).await {
                    Ok(page) => {
                        let items: Vec<LockupItem> =
                            page.shelves.into_iter().flat_map(|s| s.items).collect();
                        if is_current_epoch(epoch) {
                            store.save_recently_added(items);
                            outcome.any_updated = true;
                            outcome.synced.push(collection);
                        }
                    }
                    Err(err) => {
                        log_error(
                            "library-sync",
                            &format!("recently-added sync failed: {err}"),
                        );
                        outcome.first_error.get_or_insert_with(|| err.to_string());
                    }
                }
            }
            LibraryCollection::Albums => {
                match endpoints::fetch_library_albums(client, lang, None).await {
                    Ok(page) => {
                        let items: Vec<LockupItem> =
                            page.shelves.into_iter().flat_map(|s| s.items).collect();
                        if is_current_epoch(epoch) {
                            store.save_albums(items);
                            outcome.any_updated = true;
                            outcome.synced.push(collection);
                        }
                    }
                    Err(err) => {
                        log_error("library-sync", &format!("albums sync failed: {err}"));
                        outcome.first_error.get_or_insert_with(|| err.to_string());
                    }
                }
            }
            LibraryCollection::Artists => {
                match endpoints::fetch_library_artists(client, lang, None).await {
                    Ok(page) => {
                        let items: Vec<LockupItem> =
                            page.shelves.into_iter().flat_map(|s| s.items).collect();
                        if is_current_epoch(epoch) {
                            store.save_artists(items);
                            outcome.any_updated = true;
                            outcome.synced.push(collection);
                        }
                    }
                    Err(err) => {
                        log_error("library-sync", &format!("artists sync failed: {err}"));
                        outcome.first_error.get_or_insert_with(|| err.to_string());
                    }
                }
            }
            LibraryCollection::Songs => {
                match endpoints::warm_library_song_snapshot(client, lang, None).await {
                    Ok(tracks) => {
                        if is_current_epoch(epoch) {
                            store.save_songs_shared(tracks);
                            outcome.any_updated = true;
                            outcome.synced.push(collection);
                        }
                    }
                    Err(err) => {
                        log_error("library-sync", &format!("songs sync failed: {err}"));
                        outcome.first_error.get_or_insert_with(|| err.to_string());
                    }
                }
            }
            LibraryCollection::MusicVideos => {
                match endpoints::fetch_library_music_videos(client, lang).await {
                    Ok(page) => {
                        let items: Vec<LockupItem> =
                            page.shelves.into_iter().flat_map(|s| s.items).collect();
                        if is_current_epoch(epoch) {
                            store.save_music_videos(items, page.tracks);
                            outcome.any_updated = true;
                            outcome.synced.push(collection);
                        }
                    }
                    Err(err) => {
                        log_error("library-sync", &format!("music-videos sync failed: {err}"));
                        outcome.first_error.get_or_insert_with(|| err.to_string());
                    }
                }
            }
        }
    }

    if !is_current_epoch(epoch) {
        return None;
    }
    Some(outcome)
}

/// Earlier versions kept a second copy of every song beside the library cache.
fn remove_old_song_snapshots() {
    let Some(entries) = app_support_dir().and_then(|dir| std::fs::read_dir(dir).ok()) else {
        return;
    };
    for entry in entries.flatten() {
        if entry
            .file_name()
            .to_string_lossy()
            .starts_with("library-songs-")
        {
            let _ = std::fs::remove_file(entry.path());
        }
    }
}

/// Makes the Songs page and library search show `songs`.
pub(super) async fn install_song_snapshot(client: &AmpClient, lang: &str, songs: Arc<SongList>) {
    let expires_at = std::time::Instant::now() + std::time::Duration::from_secs(7 * 24 * 3600);
    client
        .install_library_song_snapshot(lang, None, songs, expires_at)
        .await;
}

async fn run_library_sync(epoch: u64, force_full: bool) {
    wait_for_session_boot().await;
    if !is_current_epoch(epoch) {
        return;
    }
    let client = shared_client();
    if !client.has_user_token().await {
        return;
    }
    remove_old_song_snapshots();
    let (sf, lang) = current_locale();
    let store = shared_library_store();
    let has_cached_data = store.load_from_disk_if_needed();

    if let Some(songs) = store.songs_all()
        && !songs.iter().any(|song| song.id().starts_with("daap."))
    {
        install_song_snapshot(client, &lang, songs).await;
    }

    let prev_last_sync = store.progress().last_sync_unix;
    if force_full || !has_cached_data {
        publish_progress(LibrarySyncProgress {
            active: true,
            stage: "checking".into(),
            progress: 0.05,
            completed_steps: 0,
            total_steps: LibraryCollection::ALL.len() as u32,
            last_sync_unix: prev_last_sync,
            error: String::new(),
        });
    }

    let apple_store = shared_hls_backend().apple_store();
    if apple_store.is_signed_in() {
        if let Err(err) = try_run_daap_sync(
            epoch,
            force_full,
            Arc::clone(apple_store),
            client,
            store,
            &sf,
            &lang,
            has_cached_data,
            prev_last_sync,
        )
        .await
        {
            log_error("library-sync", &format!("DAAP library sync failed: {err}"));
            publish_progress(LibrarySyncProgress {
                active: false,
                stage: "error".into(),
                progress: 0.0,
                completed_steps: 0,
                total_steps: 3,
                last_sync_unix: prev_last_sync,
                error: err,
            });
        }
        return;
    }

    run_amp_sync(epoch, force_full, client, store, &lang, prev_last_sync).await;
}

async fn run_amp_sync(
    epoch: u64,
    force_full: bool,
    client: &Arc<AmpClient>,
    store: &Arc<LibraryStore>,
    lang: &str,
    prev_last_sync: u64,
) {
    let (songs_total, albums_total, artists_total, mv_total, recent_ids, pl_fp) = tokio::join!(
        endpoints::fetch_library_collection_total(client, lang, "/v1/me/library/songs"),
        endpoints::fetch_library_collection_total(client, lang, "/v1/me/library/albums"),
        endpoints::fetch_library_collection_total(client, lang, "/v1/me/library/artists"),
        endpoints::fetch_library_collection_total(client, lang, "/v1/me/library/music-videos"),
        endpoints::fetch_library_recently_added_top_ids(client, lang, RECENTLY_ADDED_PROBE_LIMIT),
        endpoints::fetch_library_playlist_fingerprints(client, lang),
    );

    if !is_current_epoch(epoch) {
        return;
    }

    let probe = LibraryProbeSnapshot {
        songs_total: songs_total.ok().flatten(),
        albums_total: albums_total.ok().flatten(),
        artists_total: artists_total.ok().flatten(),
        music_videos_total: mv_total.ok().flatten(),
        recent_top_ids: recent_ids.unwrap_or_default(),
        playlist_fingerprints: pl_fp.unwrap_or_default(),
    };

    let now = now_unix_secs();
    let needed = store.collections_needing_sync(&probe, lang, now, force_full);
    if needed.is_empty() {
        store.record_probe_commit(&probe, lang, now, false);
        publish_progress(LibrarySyncProgress {
            active: false,
            stage: "ready".into(),
            progress: 1.0,
            completed_steps: 0,
            total_steps: 0,
            last_sync_unix: now,
            error: String::new(),
        });
        log_info("library-sync", "library up to date");
        return;
    }

    let total_steps = needed.len() as u32;
    let Some(outcome) = sync_collections(
        epoch,
        &needed,
        0,
        total_steps,
        prev_last_sync,
        client,
        store,
        lang,
    )
    .await
    else {
        return;
    };

    store.invalidate_details_after_sync(&outcome.synced, &probe.playlist_fingerprints, force_full);
    let finished_unix = now_unix_secs();
    if let Some(err) = outcome.first_error {
        publish_progress(LibrarySyncProgress {
            active: false,
            stage: "error".into(),
            progress: 0.0,
            completed_steps: 0,
            total_steps,
            last_sync_unix: prev_last_sync,
            error: err,
        });
    } else {
        let full_done = force_full || needed.len() == LibraryCollection::ALL.len();
        store.record_probe_commit(&probe, lang, finished_unix, full_done);
        publish_progress(LibrarySyncProgress {
            active: false,
            stage: "ready".into(),
            progress: 1.0,
            completed_steps: total_steps,
            total_steps,
            last_sync_unix: finished_unix,
            error: String::new(),
        });
        log_info("library-sync", "library sync completed");
    }

    if outcome.any_updated {
        publish_refresh(outcome.updated_playlists);
    }
}

pub(super) fn daap_track_to_track_item(t: &DaapTrack) -> TrackItem {
    let catalog_id = t.effective_catalog_id();
    let lib_id = t.effective_library_id();
    let id = if !lib_id.is_empty() {
        lib_id
    } else if t.daap_id > 0 {
        format!("daap.{}", t.daap_id)
    } else if !catalog_id.is_empty() {
        catalog_id.clone()
    } else {
        String::new()
    };
    let artist_id = if !t.cloud_artist_id.is_empty() {
        t.cloud_artist_id.clone()
    } else if t.artist_adam_id > 0 {
        t.artist_adam_id.to_string()
    } else {
        String::new()
    };
    let genre_names = if t.genre.trim().is_empty() {
        Vec::new()
    } else {
        vec![t.genre.trim().to_owned()]
    };
    let rating = match t.liked_state {
        2 => 1,
        3 => -1,
        _ => 0,
    };
    TrackItem {
        id,
        track_number: t.track_number,
        disc_number: t.disc_number,
        title: t.title.clone(),
        artist_name: t.artist_name.clone(),
        album_name: t.album_name.clone(),
        duration_ms: t.duration_ms,
        is_explicit: t.is_explicit,
        kind: if t.is_music_video() {
            "library-music-videos".into()
        } else {
            "library-songs".into()
        },
        catalog_id,
        artist_id,
        album_id: t.cloud_album_id.clone(),
        in_library: !t.is_playlist_only,
        is_favorited: t.liked_state == 2,
        rating,
        composer_name: t.composer.clone(),
        genre_names,
        date_added_unix: t.date_added_unix,
        is_compilation: t.is_compilation,
        is_unavailable: t.item_available == Some(false),
        contributor_id: t.contributor_id.clone(),
        contributor_name: t.contributor_name.clone(),
        contributor_handle: t.contributor_handle.clone(),
        contributor_artwork_url: t.contributor_artwork_url.clone(),
        reactions: t.reactions.clone(),
        artwork_colors: t.artwork_colors.clone(),
        ..Default::default()
    }
}

fn daap_collaborator_to_model(c: &DaapCollaborator) -> PlaylistCollaborator {
    let is_host = c.is_host();
    PlaylistCollaborator {
        id: c.social_profile_id.clone(),
        name: c.name.clone(),
        handle: c.handle.clone(),
        artwork_url: c.artwork_url.clone(),
        role: if c.is_pending {
            "Pending".into()
        } else if is_host {
            "Host".into()
        } else {
            "Collaborator".into()
        },
        social_profile_url: String::new(),
        is_host,
        is_pending: c.is_pending,
    }
}

fn is_curated_playlist_container(c: &DaapContainer) -> bool {
    if c.is_subscribed || c.is_curator_owned {
        return true;
    }
    let gid = c.global_id.trim();
    gid.starts_with("pl.") && !gid.starts_with("pl.u-") && c.universal_library_id.trim().is_empty()
}

fn daap_container_to_lockup_item(c: &DaapContainer) -> LockupItem {
    let ulid = c.universal_library_id.trim();
    let gid = c.global_id.trim();
    let is_curated = is_curated_playlist_container(c);
    let id = if is_curated {
        if !gid.is_empty() {
            gid.to_owned()
        } else if !ulid.is_empty() {
            ulid.to_owned()
        } else {
            format!("daap.pl.{}", c.daap_id)
        }
    } else if !ulid.is_empty() {
        ulid.to_owned()
    } else if !gid.is_empty() {
        gid.to_owned()
    } else {
        format!("daap.pl.{}", c.daap_id)
    };
    let title = c.name.trim().to_owned();
    let is_favorite_songs = !c.is_folder
        && matches!(
            title.to_ascii_lowercase().as_str(),
            "favorite songs" | "favourite songs"
        );
    let is_owner = c.is_owner.unwrap_or(!is_curated);
    let is_guest_collab = c.is_collaborative && c.is_collaborative_host == Some(false);
    let can_edit = !c.is_folder
        && !is_favorite_songs
        && !c.is_smart
        && !c.is_genius
        && !is_curated
        && is_owner
        && !is_guest_collab
        && c.is_editable.unwrap_or(true);
    let is_public = !c.is_folder && (c.is_shared || gid.starts_with("pl.u-"));
    let is_user_owned_id = !ulid.is_empty() || gid.starts_with("pl.u-");
    let is_collaborative_host = if c.is_collaborative {
        c.is_collaborative_host
            .unwrap_or(can_edit && (is_user_owned_id || !is_curated))
    } else {
        false
    };
    let (kind, route_path) = if c.is_folder {
        (
            "library-playlist-folders".to_owned(),
            format!("/library/playlist-folder/{id}"),
        )
    } else {
        (
            "library-playlists".to_owned(),
            format!("/library/playlist/{id}"),
        )
    };
    LockupItem {
        id: id.clone(),
        kind,
        title,
        subtitle: if c.is_folder {
            "Folder".into()
        } else {
            "Playlist".into()
        },
        description: c.description.trim().to_owned(),
        artwork_url: c.artwork_url.clone(),
        bg_color: c.bg_color.clone(),
        route_path,
        aspect_ratio: "square".into(),
        catalog_id: if gid.starts_with("pl.") {
            gid.to_owned()
        } else {
            String::new()
        },
        in_library: true,
        is_favorited: c.liked_state == 2,
        can_edit,
        is_public,
        has_collaboration: c.is_collaborative,
        is_collaborative_host,
        collaboration_invite_url: if c.is_collaborative {
            c.collaboration_invite_url.clone()
        } else {
            String::new()
        },
        collaboration_invite_type: if c.is_collaborative {
            c.collaboration_invite_type
        } else {
            0
        },
        collaboration_invite_expiration: if c.is_collaborative {
            c.collaboration_invite_expiration
        } else {
            0
        },
        is_folder: c.is_folder,
        is_favorite_songs,
        date_added_unix: c.date_added_unix,
        ..Default::default()
    }
}

fn spawn_daap_artwork_hydration(
    epoch: u64,
    apple_store: Arc<AppleMusicStore>,
    client: Arc<AmpClient>,
    store: Arc<LibraryStore>,
    sf: String,
    lang: String,
) {
    if DAAP_ARTWORK_HYDRATION_IN_FLIGHT.swap(true, Ordering::AcqRel) {
        return;
    }
    shared_runtime().spawn(async move {
        let daap_missing = store.albums_missing_daap_artwork();
        if !daap_missing.is_empty() && is_current_epoch(epoch) {
            let mut daap_ids: Vec<u32> = daap_missing
                .iter()
                .filter_map(|(_, did, _)| (*did > 0).then_some(*did))
                .collect();
            daap_ids.sort_unstable();
            daap_ids.dedup();
            let mut cloud_album_ids: Vec<String> = daap_missing
                .iter()
                .filter(|&(_, _, cid)| !cid.is_empty())
                .map(|(_, _, cid)| cid.clone())
                .collect();
            cloud_album_ids.sort_unstable();
            cloud_album_ids.dedup();
            let art_store = Arc::clone(&apple_store);
            match tokio::task::spawn_blocking(move || {
                art_store.daap_fetch_items_artwork(&daap_ids, &cloud_album_ids)
            })
            .await
            {
                Ok(Ok(fetched)) if !fetched.is_empty() && is_current_epoch(epoch) => {
                    log_info(
                        "library-sync",
                        &format!("hydrated {} DAAP item/album artworks", fetched.len()),
                    );
                    if store.apply_daap_hydrated_artworks(&fetched) {
                        publish_refresh(None);
                    }
                }
                Ok(Ok(_)) => {}
                Ok(Err(err)) => {
                    log_error(
                        "library-sync",
                        &format!("DAAP artwork hydration failed: {err}"),
                    );
                }
                Err(err) => {
                    log_error("library-sync", &format!("DAAP artwork task failed: {err}"));
                }
            }
        }

        let missing = store.albums_missing_artwork_or_bg();
        if !missing.is_empty() && is_current_epoch(epoch) {
            let mut song_ids: Vec<String> = missing.into_iter().map(|(_, sid)| sid).collect();
            song_ids.sort();
            song_ids.dedup();
            let fetched =
                endpoints::fetch_catalog_song_artworks(&client, &sf, &lang, &song_ids).await;
            if is_current_epoch(epoch)
                && !fetched.is_empty()
                && store.apply_hydrated_album_artworks(&fetched)
            {
                publish_refresh(None);
            }
        }

        // Step 3: AMP Library fallback for albums still missing artwork after
        // DAAP `cloud-artwork-info` and public catalog lookup (e.g. delisted
        // catalog albums whose artwork is still returned by `/v1/me/library/*`).
        if is_current_epoch(epoch) {
            let (lib_album_ids, _) = store.albums_missing_library_artwork();
            if !lib_album_ids.is_empty() {
                match endpoints::fetch_library_album_artworks(&client, &lang, &lib_album_ids).await
                {
                    Ok(fetched) if is_current_epoch(epoch) && !fetched.is_empty() => {
                        log_info(
                            "library-sync",
                            &format!("hydrated {} AMP library-album artworks", fetched.len()),
                        );
                        if store.apply_library_hydrated_artworks(&fetched) {
                            publish_refresh(None);
                        }
                    }
                    Ok(_) => {}
                    Err(err) => {
                        log_error(
                            "library-sync",
                            &format!("AMP library-album artworks failed: {err}"),
                        );
                    }
                }
            }
        }
        if is_current_epoch(epoch) {
            let (_, lib_song_ids) = store.albums_missing_library_artwork();
            if !lib_song_ids.is_empty() {
                let fetched =
                    endpoints::fetch_library_song_artworks(&client, &lang, &lib_song_ids).await;
                if is_current_epoch(epoch) && !fetched.is_empty() {
                    log_info(
                        "library-sync",
                        &format!("hydrated {} AMP library-song artworks", fetched.len()),
                    );
                    if store.apply_library_hydrated_artworks(&fetched) {
                        publish_refresh(None);
                    }
                }
            }
        }
        if is_current_epoch(epoch) {
            hydrate_uploaded_artwork(epoch, &client, &store, &lang).await;
            renew_song_covers(epoch, apple_store, &store).await;
        }
        if is_current_epoch(epoch) {
            DAAP_ARTWORK_HYDRATION_IN_FLIGHT.store(false, Ordering::Release);
        }
    });
}

const REFUSED_COVER_RETRY_SECS: u64 = 24 * 60 * 60;

/// Songs that Apple returned no cover for, by DAAP ID, with the time they were asked for.
/// Asking again at every sync would hold up playback and Edit Info.
static REFUSED_COVERS: Mutex<BTreeMap<u32, u64>> = Mutex::new(BTreeMap::new());

fn with_refused_covers(change: impl FnOnce(&mut BTreeMap<u32, u64>)) {
    change(&mut REFUSED_COVERS.lock().unwrap_or_else(|e| e.into_inner()));
}

/// Renews the signed covers that `hydrate_uploaded_artwork` left, such as a custom cover on
/// one song of a catalog album.
async fn renew_song_covers(
    epoch: u64,
    apple_store: Arc<amuseic_apple_auth::AppleMusicStore>,
    store: &LibraryStore,
) {
    let now = now_unix_secs();
    let mut daap_ids = store.songs_with_expiring_artwork(now);
    with_refused_covers(|refused| {
        refused.retain(|_, asked| now < *asked + REFUSED_COVER_RETRY_SECS);
        daap_ids.retain(|id| !refused.contains_key(id));
    });
    if daap_ids.is_empty() {
        return;
    }
    let asked = daap_ids.clone();
    let fetched =
        tokio::task::spawn_blocking(move || apple_store.daap_fetch_items_artwork(&daap_ids, &[]))
            .await;
    match fetched {
        Ok(Ok(covers)) if is_current_epoch(epoch) => {
            let covers: std::collections::HashMap<u32, _> = covers
                .into_iter()
                .filter_map(|(id, cover)| Some((id.parse().ok()?, cover)))
                .collect();
            with_refused_covers(|refused| {
                let missing = asked.into_iter().filter(|id| !covers.contains_key(id));
                refused.extend(missing.map(|id| (id, now)));
            });
            if store.replace_song_artworks(&covers) {
                publish_refresh(None);
            }
        }
        Ok(Ok(_)) => {}
        Ok(Err(err)) => log_error("library-sync", &format!("song covers failed: {err}")),
        Err(err) => log_error("library-sync", &format!("song covers task failed: {err}")),
    }
}

/// Uploads have no catalog song to take a cover from, and their signed covers expire
/// after a day, so both come from the library API.
async fn hydrate_uploaded_artwork(
    epoch: u64,
    client: &AmpClient,
    store: &LibraryStore,
    lang: &str,
) {
    let album_ids = store.uploaded_albums_needing_artwork(now_unix_secs());
    let mut fetched = std::collections::HashMap::new();
    for batch in album_ids.chunks(endpoints::LIBRARY_ALBUM_ARTWORK_BATCH) {
        match endpoints::fetch_library_album_artworks(client, lang, batch).await {
            Ok(covers) => fetched.extend(covers),
            Err(err) => {
                log_error("library-sync", &format!("upload covers failed: {err}"));
                break;
            }
        }
        if !is_current_epoch(epoch) {
            return;
        }
    }
    if store.apply_hydrated_album_artworks(&fetched) {
        log_info(
            "library-sync",
            &format!(
                "refreshed upload covers: {} of {} albums",
                fetched.len(),
                album_ids.len()
            ),
        );
        publish_refresh(None);
    }
}

#[allow(clippy::too_many_arguments)]
async fn try_run_daap_sync(
    epoch: u64,
    force_full: bool,
    apple_store: Arc<AppleMusicStore>,
    client: &Arc<AmpClient>,
    store: &Arc<LibraryStore>,
    sf: &str,
    lang: &str,
    has_cached_data: bool,
    prev_last_sync: u64,
) -> Result<(), String> {
    let prev_rev = store.daap_revision().unwrap_or(0);
    let rev_store = Arc::clone(&apple_store);
    let server_rev = tokio::task::spawn_blocking(move || rev_store.daap_check_revision())
        .await
        .map_err(|e| format!("DAAP revision task failed: {e}"))?
        .map_err(|e| e.to_string())?;

    if !is_current_epoch(epoch) {
        return Ok(());
    }

    let now = now_unix_secs();
    let songs_need_heal = store.songs_have_synthetic_daap_ids() || store.song_tags_need_heal();
    let playlists_need_heal = store.playlists_need_heal();
    let id_map_empty = store.daap_item_id_map_is_empty();
    if !force_full
        && !songs_need_heal
        && !playlists_need_heal
        && !id_map_empty
        && has_cached_data
        && prev_rev == server_rev
        && store.has_all_cached_collections(lang)
    {
        store.record_daap_commit(server_rev, None, None, lang, now, false);
        publish_progress(LibrarySyncProgress {
            active: false,
            stage: "ready".into(),
            progress: 1.0,
            completed_steps: 0,
            total_steps: 0,
            last_sync_unix: now,
            error: String::new(),
        });
        log_info(
            "library-sync",
            &format!("library up to date via DAAP (rev {server_rev})"),
        );
        spawn_daap_artwork_hydration(
            epoch,
            Arc::clone(&apple_store),
            Arc::clone(client),
            Arc::clone(store),
            sf.to_owned(),
            lang.to_owned(),
        );
        return Ok(());
    }

    let need_daap_full = force_full
        || prev_rev == 0
        || store.songs_all().is_none()
        || songs_need_heal
        || playlists_need_heal
        || id_map_empty
        || store.playlists_items().is_none();
    let need_daap_fetch = need_daap_full || prev_rev != server_rev;

    let mut any_updated = false;
    let mut updated_playlists: Option<Vec<LockupItem>> = None;
    let mut daap_id_map: Option<std::collections::HashMap<u32, String>> = None;
    let mut daap_container_id_map: Option<std::collections::HashMap<u32, String>> = None;
    let mut synced_collections: Vec<LibraryCollection> = Vec::new();
    let mut prebuilt_playlist_details: Vec<(String, PageData)> = Vec::new();

    let (final_rev, is_full, containers_changed, delta_summary) = if need_daap_fetch {
        let since_rev = if need_daap_full { 0 } else { prev_rev };
        publish_progress(LibrarySyncProgress {
            active: true,
            stage: "songs".into(),
            progress: 0.2,
            completed_steps: 0,
            total_steps: 3,
            last_sync_unix: prev_last_sync,
            error: String::new(),
        });
        let sync_store = Arc::clone(&apple_store);
        let daap_res = tokio::task::spawn_blocking(move || sync_store.daap_sync_library(since_rev))
            .await
            .map_err(|e| format!("DAAP sync task failed: {e}"))?
            .map_err(|e| e.to_string())?;

        if !is_current_epoch(epoch) {
            return Ok(());
        }

        let is_full = daap_res.is_full_snapshot();
        let items_changed = daap_res.items_changed();
        let containers_changed = daap_res.containers_changed();
        let mut playlist_only_count = 0usize;
        let mut upserted_mv_count = 0usize;

        if is_full || items_changed {
            let mut incoming_songs = Vec::new();
            let mut incoming_mvs = Vec::new();
            let mut playlist_only = std::collections::HashMap::new();
            let mut without_tags = daap_res.deleted_item_ids.clone();
            let items = daap_res.upserted_items.iter();
            without_tags.extend(items.filter(|t| t.tags.is_none()).map(|t| t.daap_id));
            store.save_song_tags(
                daap_res
                    .upserted_items
                    .iter()
                    .filter_map(|t| Some((t.daap_id, t.tags.as_ref()?))),
                &without_tags,
                is_full,
            );
            with_refused_covers(|refused| {
                for t in &daap_res.upserted_items {
                    refused.remove(&t.daap_id);
                }
            });
            for t in &daap_res.upserted_items {
                let item = daap_track_to_track_item(t);
                if t.daap_id == 0 && item.id.is_empty() {
                    continue;
                }
                if t.is_playlist_only {
                    if t.daap_id > 0 {
                        playlist_only.insert(t.daap_id, item);
                    }
                    continue;
                }
                if t.is_music_video() {
                    incoming_mvs.push((t.daap_id, item));
                } else {
                    incoming_songs.push((t.daap_id, item));
                }
            }
            upserted_mv_count = incoming_mvs.len();
            // A song taken out of the library but kept in a playlist arrives as playlist-only.
            let mut removed_ids = daap_res.deleted_item_ids.clone();
            removed_ids.extend(playlist_only.keys());
            playlist_only_count = playlist_only.len();
            let no_longer_playlist_only = daap_res
                .deleted_item_ids
                .iter()
                .copied()
                .chain(incoming_songs.iter().map(|(daap_id, _)| *daap_id))
                .chain(incoming_mvs.iter().map(|(daap_id, _)| *daap_id));
            store.apply_daap_playlist_only_sync(playlist_only, no_longer_playlist_only, is_full);

            if !is_full {
                fill_covers_of_new_songs(client, sf, lang, &mut incoming_songs).await;
                if !is_current_epoch(epoch) {
                    return Ok(());
                }
            }
            let (songs, mut id_map) =
                store.apply_daap_songs_sync(incoming_songs, &removed_ids, is_full);
            store.apply_daap_music_videos_sync(incoming_mvs, &removed_ids, is_full, &mut id_map);
            install_song_snapshot(client, lang, songs).await;
            daap_id_map = Some(id_map);
            any_updated = true;
            synced_collections.push(LibraryCollection::Songs);
            synced_collections.push(LibraryCollection::MusicVideos);
            synced_collections.push(LibraryCollection::Albums);
            synced_collections.push(LibraryCollection::Artists);
            synced_collections.push(LibraryCollection::RecentlyAdded);
        }

        publish_progress(LibrarySyncProgress {
            active: true,
            stage: "playlists".into(),
            progress: 0.65,
            completed_steps: 1,
            total_steps: 3,
            last_sync_unix: prev_last_sync,
            error: String::new(),
        });

        if is_full || containers_changed {
            let mut incoming_containers: Vec<(u32, u32, LockupItem)> = daap_res
                .upserted_containers
                .iter()
                .filter(|c| {
                    !c.is_system_or_smart()
                        && (!c.is_hidden
                            || c.is_folder
                            || c.is_subscribed
                            || c.is_curator_owned
                            || c.is_favorite_songs()
                            || c.global_id.trim().starts_with("pl."))
                })
                .map(|c| (c.daap_id, c.parent_id, daap_container_to_lockup_item(c)))
                .filter(|(daap_id, _, item)| *daap_id > 0 || !item.id.is_empty())
                .collect();

            // Saved curated / subscribed playlists (`pl.*`) and published user playlists
            // (`catalog_id = pl.u-*`) arrive from DAAP without artwork (and curated ones
            // without titles); hydrate metadata from the catalog API without altering
            // ownership (`id` / `can_edit`).
            let mut lookup_ids: Vec<String> = incoming_containers
                .iter()
                .filter_map(|(_, _, item)| {
                    if item.is_folder
                        || (!item.title.trim().is_empty()
                            && !item.artwork_url.is_empty()
                            && !item.bg_color.is_empty())
                    {
                        return None;
                    }
                    let lookup = if item.catalog_id.starts_with("pl.") {
                        item.catalog_id.as_str()
                    } else {
                        item.id.as_str()
                    };
                    lookup.starts_with("pl.").then(|| lookup.to_owned())
                })
                .collect();
            lookup_ids.sort();
            lookup_ids.dedup();
            if !lookup_ids.is_empty() {
                let catalog_meta =
                    endpoints::fetch_catalog_playlists_metadata(client, sf, lang, &lookup_ids)
                        .await;
                if !is_current_epoch(epoch) {
                    return Ok(());
                }
                for (_, _, item) in &mut incoming_containers {
                    let lookup = if item.catalog_id.starts_with("pl.") {
                        item.catalog_id.as_str()
                    } else {
                        item.id.as_str()
                    };
                    if let Some(meta) = catalog_meta.get(lookup) {
                        if item.title.trim().is_empty() && !meta.title.trim().is_empty() {
                            item.title = meta.title.trim().to_owned();
                        }
                        if !meta.curator_name.trim().is_empty()
                            && (item.subtitle.is_empty() || item.subtitle == "Playlist")
                        {
                            item.subtitle = meta.curator_name.trim().to_owned();
                        }
                        if item.artwork_url.is_empty() && !meta.artwork_url.is_empty() {
                            item.artwork_url = meta.artwork_url.clone();
                        }
                        if item.bg_color.is_empty() && !meta.bg_color.is_empty() {
                            item.bg_color = meta.bg_color.clone();
                        }
                        if item.share_url.is_empty() && !meta.share_url.is_empty() {
                            item.share_url = meta.share_url.clone();
                        }
                    }
                }
            }

            let (playlists, cmap) = store.apply_daap_containers_sync(
                incoming_containers,
                &daap_res.deleted_container_ids,
                is_full,
            );
            updated_playlists = Some(playlists);
            daap_container_id_map = Some(cmap);
            any_updated = true;
            synced_collections.push(LibraryCollection::Playlists);
            if !synced_collections.contains(&LibraryCollection::RecentlyAdded) {
                synced_collections.push(LibraryCollection::RecentlyAdded);
            }
        }

        publish_progress(LibrarySyncProgress {
            active: true,
            stage: "albums".into(),
            progress: 0.88,
            completed_steps: 2,
            total_steps: 3,
            last_sync_unix: prev_last_sync,
            error: String::new(),
        });

        if is_full || items_changed || containers_changed {
            store.rebuild_daap_derived_collections();
        }
        if !daap_res.upserted_albums.is_empty() || !daap_res.upserted_artists.is_empty() {
            let albums_meta: Vec<(String, String, bool, u64, String)> = daap_res
                .upserted_albums
                .iter()
                .map(|a| {
                    (
                        a.cloud_album_id.clone(),
                        a.name.clone(),
                        a.liked_state == 2,
                        a.date_added_unix,
                        a.bg_color.clone(),
                    )
                })
                .collect();
            let artists_meta: Vec<(String, String, bool)> = daap_res
                .upserted_artists
                .iter()
                .map(|a| {
                    (
                        a.cloud_artist_id.clone(),
                        a.name.clone(),
                        a.liked_state == 2,
                    )
                })
                .collect();
            store.apply_daap_groups_metadata(&albums_meta, &artists_meta);
        }
        store.ensure_made_for_you_initialized();

        if is_full || !daap_res.pins.is_empty() {
            let pins: Vec<StoredPin> = daap_res
                .pins
                .iter()
                .enumerate()
                .map(|(idx, p)| {
                    let cloud_id = if !p.playlist_global_id.is_empty() {
                        p.playlist_global_id.clone()
                    } else if !p.cloud_album_id.is_empty() {
                        p.cloud_album_id.clone()
                    } else {
                        p.cloud_artist_id.clone()
                    };
                    StoredPin {
                        item_pid: i64::from(p.daap_id),
                        entity_type: i64::from(p.item_kind),
                        position: idx as i64,
                        position_uuid: p.location_uuid.clone(),
                        action: 1,
                        timestamp: now as i64,
                        cloud_id,
                    }
                })
                .collect();
            store.save_daap_pins(&pins);
        }

        if is_full || containers_changed {
            for c in &daap_res.upserted_containers {
                if c.is_folder
                    || c.is_system_or_smart()
                    || (c.item_tracks.is_empty() && c.collaborators.is_empty())
                {
                    continue;
                }
                let pl_id = daap_container_to_lockup_item(c).id;
                if pl_id.is_empty() {
                    continue;
                }
                let raw_tracks: Vec<TrackItem> =
                    c.item_tracks.iter().map(daap_track_to_track_item).collect();
                let membership_items: Vec<ContainerItemInput> = c
                    .item_tracks
                    .iter()
                    .zip(raw_tracks.iter())
                    .map(|(dt, track)| ContainerItemInput {
                        track: track.clone(),
                        daap_id: dt.daap_id,
                    })
                    .collect();
                let collabs: Vec<PlaylistCollaborator> = c
                    .collaborators
                    .iter()
                    .map(daap_collaborator_to_model)
                    .collect();
                if c.daap_id > 0 {
                    store.save_daap_container_membership(c.daap_id, &membership_items, &collabs);
                }
                let mut page = store.local_playlist_detail(&pl_id, raw_tracks);
                if !collabs.is_empty() {
                    page.collaborators = collabs;
                }
                if page.share_url.is_empty() && !c.collaboration_invite_url.is_empty() {
                    page.share_url = c.collaboration_invite_url.clone();
                }
                prebuilt_playlist_details.push((pl_id, page));
            }
        }

        let summary = format!(
            "delta_from={}, upserted_items={} (music_videos={}, playlist_only={}), deleted_items={}, upserted_albums={}, upserted_artists={}, upserted_containers={} (inline_tracks={}), deleted_containers={}, pins={}",
            daap_res.delta_from_revision,
            daap_res.upserted_items.len(),
            upserted_mv_count,
            playlist_only_count,
            daap_res.deleted_item_ids.len(),
            daap_res.upserted_albums.len(),
            daap_res.upserted_artists.len(),
            daap_res.upserted_containers.len(),
            prebuilt_playlist_details.len(),
            daap_res.deleted_container_ids.len(),
            daap_res.pins.len()
        );
        (
            daap_res.server_revision,
            is_full,
            containers_changed,
            summary,
        )
    } else {
        store.rebuild_daap_derived_collections();
        store.ensure_made_for_you_initialized();
        any_updated = true;
        (server_rev, false, false, "derived-rebuild".to_owned())
    };

    if !synced_collections.is_empty() {
        store.invalidate_details_after_sync(
            &synced_collections,
            &[],
            force_full || containers_changed,
        );
    }
    for (pl_id, page) in prebuilt_playlist_details {
        store.save_detail(LibraryDetailKind::Playlist, &pl_id, lang, page);
    }

    let finished_unix = now_unix_secs();
    store.record_daap_commit(
        final_rev,
        daap_id_map,
        daap_container_id_map,
        lang,
        finished_unix,
        is_full,
    );
    publish_progress(LibrarySyncProgress {
        active: false,
        stage: "ready".into(),
        progress: 1.0,
        completed_steps: 3,
        total_steps: 3,
        last_sync_unix: finished_unix,
        error: String::new(),
    });
    log_info(
        "library-sync",
        &format!("library sync completed 100% via DAAP (rev {final_rev}, {delta_summary})"),
    );

    if any_updated {
        publish_refresh(updated_playlists);
    }
    spawn_daap_artwork_hydration(
        epoch,
        Arc::clone(&apple_store),
        Arc::clone(client),
        Arc::clone(store),
        sf.to_owned(),
        lang.to_owned(),
    );
    Ok(())
}

/// Songs only in a playlist have no library album to take a cover from.
fn needs_catalog_details(t: &TrackItem) -> bool {
    t.title.trim().is_empty() || (!t.in_library && t.artwork_url.is_empty())
}

async fn hydrate_daap_playlist_tracks(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    tracks: &mut [TrackItem],
) {
    let is_numeric = |s: &str| !s.is_empty() && s.bytes().all(|b| b.is_ascii_digit());
    let mut missing_ids: Vec<String> = tracks
        .iter()
        .filter_map(|t| {
            if !needs_catalog_details(t) {
                return None;
            }
            if is_numeric(&t.catalog_id) {
                Some(t.catalog_id.clone())
            } else if is_numeric(&t.id) {
                Some(t.id.clone())
            } else {
                None
            }
        })
        .collect();
    if missing_ids.is_empty() {
        return;
    }
    missing_ids.sort();
    missing_ids.dedup();

    let fetched = endpoints::fetch_catalog_songs_by_ids(client, sf, lang, &missing_ids).await;
    if fetched.is_empty() {
        return;
    }

    for (idx, t) in tracks.iter_mut().enumerate() {
        if !needs_catalog_details(t) {
            continue;
        }
        let key = if is_numeric(&t.catalog_id) {
            t.catalog_id.as_str()
        } else if is_numeric(&t.id) {
            t.id.as_str()
        } else {
            continue;
        };
        if let Some(cat) = fetched.get(key) {
            if !t.title.trim().is_empty() {
                t.artwork_url = cat.artwork_url.clone();
                t.artwork_colors = cat.artwork_colors.clone();
                continue;
            }
            let prev_track_number = if t.track_number > 0 {
                t.track_number
            } else {
                (idx + 1) as u32
            };
            let mut hydrated = cat.clone();
            hydrated.track_number = prev_track_number;
            hydrated.kind = "songs".into();
            hydrated.in_library = false;
            *t = hydrated;
        }
    }
}

pub(super) async fn load_daap_playlist_detail(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    id: &str,
) -> Result<PageData, String> {
    let store = shared_library_store();
    if let Some(mut cached) = store.get_detail(LibraryDetailKind::Playlist, id, lang) {
        let mut dirty = false;
        if cached.tracks.iter().any(needs_catalog_details) {
            let had_artwork = !cached.artwork_url.is_empty();
            let resolved = store.local_playlist_detail(id, std::mem::take(&mut cached.tracks));
            cached.tracks = resolved.tracks;
            hydrate_daap_playlist_tracks(client, sf, lang, &mut cached.tracks).await;
            if cached.artwork_url.is_empty()
                && let Some(art) = cached
                    .tracks
                    .iter()
                    .find(|t| !t.artwork_url.is_empty())
                    .map(|t| t.artwork_url.clone())
            {
                cached.artwork_url = art;
            }
            if cached.bg_color.is_empty()
                && !had_artwork
                && let Some(bg) = cached
                    .tracks
                    .iter()
                    .find_map(|t| t.artwork_colors.first().cloned())
            {
                cached.is_dark_ambient = amuseic_musickit::library_store::is_hex_color_dark(&bg);
                cached.bg_color = bg;
            }
            dirty = true;
        }
        let has_unresolved_daap = cached
            .tracks
            .iter()
            .any(|t| t.title.trim().is_empty() && t.id.starts_with("daap."));
        if !has_unresolved_daap {
            if cached.has_collaboration && cached.collaborators.is_empty() {
                endpoints::hydrate_daap_playlist_collaboration(client, sf, lang, id, &mut cached)
                    .await;
                store.update_playlist_collaboration_meta(
                    id,
                    cached.has_collaboration,
                    cached.is_collaborative_host,
                    &cached.catalog_id,
                );
                if !cached.bg_color.is_empty() {
                    store.update_playlist_bg_color(id, &cached.bg_color);
                }
                dirty = true;
            }
            if dirty {
                store.save_detail(LibraryDetailKind::Playlist, id, lang, cached.clone());
            }
            return Ok(cached);
        }
    }

    let cid = store.find_daap_container_id(id).unwrap_or(0);
    let pid = id.to_owned();
    let apple_store = Arc::clone(shared_hls_backend().apple_store());
    let daap_result =
        tokio::task::spawn_blocking(move || apple_store.daap_fetch_playlist_items(cid, &pid))
            .await
            .map_err(|e| format!("DAAP playlist task failed: {e}"))?
            .map_err(|e| format!("DAAP playlist items failed: {e}"));

    let is_curated_catalog = id.starts_with("pl.")
        && !id.starts_with("pl.u-")
        && !matches!(store.is_playlist_editable(id), Some(true));

    match daap_result {
        Ok(daap_tracks) if !daap_tracks.is_empty() => {
            let tracks: Vec<TrackItem> = daap_tracks.iter().map(daap_track_to_track_item).collect();
            let mut page = store.local_playlist_detail(id, tracks);
            hydrate_daap_playlist_tracks(client, sf, lang, &mut page.tracks).await;
            if page.has_collaboration {
                endpoints::hydrate_daap_playlist_collaboration(client, sf, lang, id, &mut page)
                    .await;
                store.update_playlist_collaboration_meta(
                    id,
                    page.has_collaboration,
                    page.is_collaborative_host,
                    &page.catalog_id,
                );
                if !page.bg_color.is_empty() {
                    store.update_playlist_bg_color(id, &page.bg_color);
                }
            }
            store.save_detail(LibraryDetailKind::Playlist, id, lang, page.clone());
            Ok(page)
        }
        Ok(_) if is_curated_catalog => {
            let mut page = endpoints::fetch_playlist(client, sf, lang, id)
                .await
                .map_err(|e| e.to_string())?;
            page.in_library = true;
            store.save_detail(LibraryDetailKind::Playlist, id, lang, page.clone());
            Ok(page)
        }
        Ok(_) => {
            let mut page = store.local_playlist_detail(id, Vec::new());
            if page.has_collaboration {
                endpoints::hydrate_daap_playlist_collaboration(client, sf, lang, id, &mut page)
                    .await;
                store.update_playlist_collaboration_meta(
                    id,
                    page.has_collaboration,
                    page.is_collaborative_host,
                    &page.catalog_id,
                );
                if !page.bg_color.is_empty() {
                    store.update_playlist_bg_color(id, &page.bg_color);
                }
            }
            store.save_detail(LibraryDetailKind::Playlist, id, lang, page.clone());
            Ok(page)
        }
        Err(_) if is_curated_catalog => {
            let mut page = endpoints::fetch_playlist(client, sf, lang, id)
                .await
                .map_err(|e| e.to_string())?;
            page.in_library = true;
            store.save_detail(LibraryDetailKind::Playlist, id, lang, page.clone());
            Ok(page)
        }
        Err(err) => Err(err),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_new_album_gets_its_cover_from_one_song() {
        let song = |catalog_id: &str, album_id: &str, artwork_url: &str| TrackItem {
            catalog_id: catalog_id.into(),
            album_id: album_id.into(),
            artwork_url: artwork_url.into(),
            ..Default::default()
        };
        let mut songs = [
            song("1", "l.1", ""),
            song("2", "l.1", ""),
            song("3", "l.1", "uploaded.jpg"),
            song("", "l.1", ""),
            song("5", "l.2", ""),
        ];
        let mut songs: Vec<&mut TrackItem> = songs.iter_mut().collect();

        let song_of_album = one_song_per_coverless_album(&songs);
        assert_eq!(
            song_of_album,
            HashMap::from([("l.1".into(), "1".into()), ("l.2".into(), "5".into())])
        );
        let covers = HashMap::from([("1".into(), ("catalog.webp".into(), Vec::new()))]);
        put_album_covers(&mut songs, &song_of_album, &covers);

        let shown: Vec<_> = songs.iter().map(|song| song.artwork_url.as_str()).collect();
        assert_eq!(
            shown,
            ["catalog.webp", "catalog.webp", "uploaded.jpg", "", ""]
        );
    }
}
