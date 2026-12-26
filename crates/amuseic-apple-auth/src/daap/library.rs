use super::dmap;
use super::session::DaapSession;
use crate::client::AppleStoreError;
use crate::cloud_bag::resolve_cloud_bag_urls;
use crate::ffi::{aauth_client, aauth_store_session};
use std::collections::HashMap;

const DAAP_ITEMS_META: &str = "dmap.itemid,dmap.itemavailable,dmap.itemname,dmap.itemkind,dmap.itemdateadded,daap.songdatemodified,daap.songartist,daap.songalbum,daap.songalbumartist,daap.songgenre,daap.songcomposer,daap.songcompilation,daap.songtime,daap.songtracknumber,daap.songtrackcount,daap.songdiscnumber,daap.songdisccount,daap.songyear,daap.songcomment,daap.songuserrating,daap.songcontentrating,com.apple.itunes.cloud-id,com.apple.itunes.adam-id,com.apple.itunes.store.subscription-adam-id,com.apple.itunes.store.asset-adam-id,com.apple.itunes.store.reporting-adam-id,com.apple.itunes.store.universal-library-id,com.apple.itunes.extended-media-kind,com.apple.itunes.liked-state,com.apple.itunes.store.cloud-album-id,com.apple.itunes.store.cloud-artist-id,com.apple.itunes.store.is-playlist-only";
const DAAP_ITEMS_META_MINIMAL: &str = "dmap.itemid,dmap.itemavailable,dmap.itemname,dmap.itemkind,dmap.itemdateadded,daap.songdatemodified,daap.songartist,daap.songalbum,daap.songalbumartist,daap.songtime,daap.songtracknumber,daap.songdiscnumber,com.apple.itunes.adam-id,com.apple.itunes.store.subscription-adam-id,com.apple.itunes.store.universal-library-id,com.apple.itunes.extended-media-kind,com.apple.itunes.liked-state";
const DAAP_CONTAINERS_META_FALLBACK: &str = "dmap.itemid,dmap.itemname,dmap.itemhidden,dmap.parentcontainerid,dmap.itemdateadded,daap.baseplaylist,com.apple.itunes.cloud-id,com.apple.itunes.is-folder,com.apple.itunes.liked-state,com.apple.itunes.store.universal-library-id";

const DAAP_EXPORT_EXTRA_META: &str = "com.apple.itunes.cloud-status,daap.songformat,daap.songuserplaycount,daap.songdateplayed,daap.songuserskipcount,daap.songlastskipdate,daap.songbitrate,daap.songsamplerate,daap.songsize,daap.songdatereleased";

const FOLDER_PLAYLIST_KIND: u32 = 4;
const MAX_DAAP_ITEM_PAGES: usize = 200;

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct DaapTrack {
    pub daap_id: u32,
    pub cloud_id: i64,
    pub universal_library_id: String,
    pub artist_adam_id: u64,
    pub adam_id: u64,
    pub subscription_adam_id: u64,
    pub title: String,
    pub artist_name: String,
    pub album_name: String,
    pub album_artist: String,
    pub duration_ms: u64,
    pub track_number: u32,
    pub disc_number: u32,
    pub is_explicit: bool,
    pub is_compilation: bool,
    pub is_playlist_only: bool,
    /// Parsed from DAAP `mavl` (`dmap.itemavailable`); `Some(false)` means delisted/unavailable.
    pub item_available: Option<bool>,
    pub extended_media_kind: u32,
    pub item_kind: u8,
    pub has_video: bool,
    pub liked_state: u8,
    pub user_rating: u8,
    pub date_added_unix: u64,
    pub cloud_album_id: String,
    pub cloud_artist_id: String,
    pub genre: String,
    pub composer: String,
    pub contributor_id: String,
    pub contributor_name: String,
    pub contributor_handle: String,
    pub contributor_artwork_url: String,
    pub reactions: Vec<String>,
    /// What the Edit Info form shows. `None` when the request left some of the tags out.
    pub tags: Option<super::DaapSongTags>,
    pub artwork_colors: Vec<String>,
    pub date_modified_unix: u64,
    /// File extension, such as `mp3`.
    pub file_format: String,
    pub cloud_match: u32,
    // Only a library export asks for the fields below; 0 or empty means Apple sent none.
    pub play_count: u32,
    pub last_played_unix: u64,
    pub skip_count: u32,
    pub last_skipped_unix: u64,
    pub bit_rate: u32,
    pub sample_rate: u32,
    pub size_bytes: u64,
    pub release_date_unix: i64,
}

impl DaapTrack {
    /// Part of the subscription, and not a purchase or an upload that Apple matched to a song.
    pub fn is_apple_music(&self) -> bool {
        const SUBSCRIPTION: u32 = 8;
        self.cloud_match == SUBSCRIPTION
    }

    pub fn is_music_video(&self) -> bool {
        if (self.extended_media_kind & (32 | 2048)) != 0 {
            return true;
        }
        self.has_video && (self.extended_media_kind & (2 | 4 | 64)) == 0
    }

    pub fn effective_catalog_id(&self) -> String {
        if self.subscription_adam_id > 0 {
            self.subscription_adam_id.to_string()
        } else if self.adam_id > 0 {
            self.adam_id.to_string()
        } else {
            String::new()
        }
    }

    pub fn effective_library_id(&self) -> String {
        if !self.universal_library_id.trim().is_empty() {
            self.universal_library_id.trim().to_owned()
        } else {
            self.effective_catalog_id()
        }
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct DaapCollaborator {
    pub social_profile_id: String,
    pub name: String,
    pub handle: String,
    pub artwork_url: String,
    /// Android `ajRc` role code (`1` = Host/Owner, `2` = Collaborator).
    pub role_code: u8,
    /// Android `spil` flag indicating this profile is the signed-in user.
    pub is_current_user: bool,
    /// True when parsed from `ajPl` (pending collaborator request).
    pub is_pending: bool,
}

impl DaapCollaborator {
    pub fn is_host(&self) -> bool {
        !self.is_pending && self.role_code == 1
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct DaapContainer {
    pub daap_id: u32,
    pub cloud_id: i64,
    pub universal_library_id: String,
    pub global_id: String,
    pub name: String,
    pub description: String,
    pub artwork_url: String,
    pub bg_color: String,
    pub cover_artwork_recipe: String,
    pub parent_id: u32,
    pub is_base_playlist: bool,
    pub is_hidden: bool,
    pub is_folder: bool,
    pub is_subscribed: bool,
    pub is_curator_owned: bool,
    pub is_shared: bool,
    pub is_owner: Option<bool>,
    pub is_collaborative: bool,
    pub is_collaborative_host: Option<bool>,
    /// Android `ajCs` (`B6.a`): 0=Undefined, 1=NotACollaborator, 2=PendingApproval, 3=ActiveCollaborator, 4=Host.
    pub collaborator_status: u8,
    /// Android `ajRP` (`collaboration_join_request_pending`).
    pub collaboration_join_request_pending: bool,
    pub collaboration_invite_url: String,
    pub collaboration_invite_expiration: u64,
    pub collaboration_invite_type: u32,
    pub collaborators: Vec<DaapCollaborator>,
    pub is_smart: bool,
    pub is_genius: bool,
    pub playlist_kind: u32,
    pub special_playlist: u32,
    pub container_type: u32,
    pub is_editable: Option<bool>,
    pub liked_state: u8,
    pub date_added_unix: u64,
    pub item_tracks: Vec<DaapTrack>,
}

impl DaapContainer {
    pub fn is_favorite_songs(&self) -> bool {
        !self.is_folder
            && matches!(
                self.name.trim().to_ascii_lowercase().as_str(),
                "favorite songs" | "favourite songs"
            )
    }

    /// Returns true for system, smart, or Genius containers that Apple Music
    /// hides from the regular playlists list while preserving user folders,
    /// subscribed/curated playlists, and Favourite Songs.
    pub fn is_system_or_smart(&self) -> bool {
        if self.is_folder || self.is_favorite_songs() || self.is_subscribed || self.is_curator_owned
        {
            return false;
        }
        self.is_base_playlist
            || self.is_smart
            || self.is_genius
            || self.playlist_kind == 5
            || self.playlist_kind == 6
            || self.special_playlist > 0
    }

    pub fn is_listed(&self) -> bool {
        !self.is_system_or_smart()
            && (!self.is_hidden
                || self.is_folder
                || self.is_subscribed
                || self.is_curator_owned
                || self.is_favorite_songs()
                || self.global_id.trim().starts_with("pl."))
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct DaapAlbum {
    pub daap_id: u32,
    pub cloud_album_id: String,
    pub name: String,
    pub artist_name: String,
    pub cloud_artist_id: String,
    pub liked_state: u8,
    pub item_count: u32,
    pub date_added_unix: u64,
    pub bg_color: String,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct DaapArtist {
    pub daap_id: u32,
    pub cloud_artist_id: String,
    pub artist_adam_id: u64,
    pub name: String,
    pub liked_state: u8,
    pub item_count: u32,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct DaapPin {
    pub daap_id: u32,
    pub item_kind: u8,
    pub cloud_album_id: String,
    pub cloud_artist_id: String,
    pub playlist_global_id: String,
    pub location_uuid: String,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct DaapSubscribedContainer {
    pub container: DaapContainer,
    pub tracks: Vec<DaapTrack>,
}

#[derive(Debug, Clone, Default)]
pub struct DaapLibrarySyncResult {
    pub server_revision: u32,
    pub delta_from_revision: u32,
    pub upserted_items: Vec<DaapTrack>,
    pub deleted_item_ids: Vec<u32>,
    pub upserted_albums: Vec<DaapAlbum>,
    pub deleted_album_cloud_ids: Vec<String>,
    pub upserted_artists: Vec<DaapArtist>,
    pub deleted_artist_cloud_ids: Vec<String>,
    pub upserted_containers: Vec<DaapContainer>,
    pub deleted_container_ids: Vec<u32>,
    pub pins: Vec<DaapPin>,
}

impl DaapLibrarySyncResult {
    pub fn is_full_snapshot(&self) -> bool {
        self.delta_from_revision == 0
    }

    pub fn items_changed(&self) -> bool {
        !self.upserted_items.is_empty() || !self.deleted_item_ids.is_empty()
    }

    pub fn albums_changed(&self) -> bool {
        !self.upserted_albums.is_empty() || !self.deleted_album_cloud_ids.is_empty()
    }

    pub fn artists_changed(&self) -> bool {
        !self.upserted_artists.is_empty() || !self.deleted_artist_cloud_ids.is_empty()
    }

    pub fn containers_changed(&self) -> bool {
        self.upserted_containers.iter().any(|c| !c.is_base_playlist)
            || !self.deleted_container_ids.is_empty()
    }
}

pub(crate) fn check_revision(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
) -> Result<u32, AppleStoreError> {
    let bag = resolve_cloud_bag_urls(client, session)?;
    let daap = DaapSession::open(client, session, &bag.daap_base_url)?;
    daap.update_revision()
}

pub(crate) fn sync_library(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    since_revision: u32,
) -> Result<DaapLibrarySyncResult, AppleStoreError> {
    let bag = resolve_cloud_bag_urls(client, session)?;
    let daap = DaapSession::open(client, session, &bag.daap_base_url)?;

    let update = daap.update_revision_since(since_revision)?;
    let server_revision = update.server_revision;
    if !update.reset_sync_required && since_revision > 0 && since_revision == server_revision {
        return Ok(DaapLibrarySyncResult {
            server_revision,
            delta_from_revision: since_revision,
            ..Default::default()
        });
    }

    let requested_delta = if update.reset_sync_required {
        0
    } else {
        since_revision
    };
    let db_id = daap.database_id_for_delta(server_revision, requested_delta)?;

    let (effective_delta, (upserted_items, deleted_item_ids)) =
        match fetch_items_all(&daap, db_id, server_revision, requested_delta) {
            Ok(parsed) => (requested_delta, parsed),
            Err(_) if requested_delta > 0 => {
                let parsed = fetch_items_all(&daap, db_id, server_revision, 0)?;
                (0, parsed)
            }
            Err(err) => return Err(err),
        };

    let containers_body = fetch_containers_raw(&daap, db_id, server_revision, effective_delta)
        .or_else(|err| {
            if effective_delta > 0 {
                fetch_containers_raw(&daap, db_id, server_revision, 0)
            } else {
                Err(err)
            }
        })?;

    let (mut upserted_containers, deleted_container_ids) =
        parse_containers_response(&containers_body);

    // Step 2 (matching Apple Music Android's `DAAPSubscribedContainersRequest`):
    // Subscribed/curated and friend-shared containers arrive from `/containers`
    // as stubs (often missing `minm` / description). Fetch their full metadata
    // via `POST /databases/{id}/subscribed-containers`.
    for chunk in subscribed_ids(&upserted_containers).chunks(50) {
        match fetch_subscribed_containers_raw(&daap, db_id, server_revision, chunk) {
            Ok(body) => {
                let hydrated = parse_subscribed_containers_response(&body);
                merge_subscribed_containers(&mut upserted_containers, &hydrated);
            }
            Err(err) => {
                eprintln!("[amuseic-daap] subscribed-containers batch failed: {err}");
            }
        }
    }

    let mut artwork_container_ids: Vec<u32> = upserted_containers
        .iter()
        .filter(|c| {
            c.daap_id > 0
                && !c.is_base_playlist
                && !c.is_folder
                && !c.is_system_or_smart()
                && c.artwork_url.is_empty()
        })
        .map(|c| c.daap_id)
        .collect();
    artwork_container_ids.sort_unstable();
    artwork_container_ids.dedup();
    for chunk in artwork_container_ids.chunks(50) {
        match fetch_cloud_artwork_info(&daap, db_id, 1, chunk, &[]) {
            Ok(art_map) => {
                for c in &mut upserted_containers {
                    if c.daap_id == 0 || !c.artwork_url.is_empty() {
                        continue;
                    }
                    let key = c.daap_id.to_string();
                    if let Some(entries) = art_map.get(&key) {
                        let (url, bg) = extract_artwork_url_and_bg(entries);
                        if c.artwork_url.is_empty() && !url.is_empty() {
                            c.artwork_url = url;
                        }
                        if c.bg_color.is_empty() && !bg.is_empty() {
                            c.bg_color = bg;
                        }
                    }
                }
            }
            Err(err) => {
                eprintln!("[amuseic-daap] playlist cloud-artwork-info batch failed: {err}");
            }
        }
    }

    let (upserted_albums, deleted_album_cloud_ids) =
        match fetch_albums_all(&daap, db_id, server_revision, effective_delta) {
            Ok(res) => res,
            Err(err) => {
                eprintln!("[amuseic-daap] albums group sync skipped: {err}");
                (Vec::new(), Vec::new())
            }
        };

    let (upserted_artists, deleted_artist_cloud_ids) =
        match fetch_artists_all(&daap, db_id, server_revision, effective_delta) {
            Ok(res) => res,
            Err(err) => {
                eprintln!("[amuseic-daap] artists group sync skipped: {err}");
                (Vec::new(), Vec::new())
            }
        };

    let pins = match fetch_pins(&daap, db_id, server_revision, effective_delta) {
        Ok(res) => res,
        Err(err) => {
            eprintln!("[amuseic-daap] pins sync skipped: {err}");
            Vec::new()
        }
    };

    Ok(DaapLibrarySyncResult {
        server_revision,
        delta_from_revision: effective_delta,
        upserted_items,
        deleted_item_ids,
        upserted_albums,
        deleted_album_cloud_ids,
        upserted_artists,
        deleted_artist_cloud_ids,
        upserted_containers,
        deleted_container_ids,
        pins,
    })
}

/// The containers that `/containers` sends as stubs.
fn subscribed_ids(containers: &[DaapContainer]) -> Vec<u32> {
    let mut ids: Vec<u32> = containers
        .iter()
        .filter(|c| {
            c.daap_id > 0
                && !c.is_base_playlist
                && !c.is_folder
                && (c.is_subscribed || c.is_curator_owned || c.name.trim().is_empty())
        })
        .map(|c| c.daap_id)
        .collect();
    ids.sort_unstable();
    ids.dedup();
    ids
}

/// The whole library with the play counts and file details that a sync leaves out.
///
/// It takes over a minute for a big library, so the store is free between requests: playback
/// needs it for song keys.
pub(crate) fn fetch_library_export(
    store: &crate::AppleMusicStore,
) -> Result<super::DaapLibraryExport, AppleStoreError> {
    let (base_url, revision, db_id) = store.with_session(|client, session| {
        let base_url = resolve_cloud_bag_urls(client, session)?.daap_base_url;
        let daap = DaapSession::open(client, session, &base_url)?;
        let revision = daap.update_revision()?;
        let db_id = daap.database_id(revision)?;
        Ok((base_url, revision, db_id))
    })?;
    // A login holds pointers that a sign-out frees, so none outlives the lock.
    let request = |send: &dyn Fn(&DaapSession) -> Result<Vec<u8>, AppleStoreError>| {
        store.with_session(|client, session| send(&DaapSession::open(client, session, &base_url)?))
    };

    let meta = format!("{DAAP_ITEMS_META},{DAAP_EXPORT_EXTRA_META}");
    let (tracks, _) = fetch_item_pages(&meta, |payload| {
        request(&|daap| {
            let url = build_items_url(daap.base_url(), db_id, daap.session_id(), revision, 0);
            daap.post_dmap(&url, payload, "DAAP items")
        })
    })?;

    let body = request(&|daap| fetch_containers_raw(daap, db_id, revision, 0))?;
    let (mut playlists, _) = parse_containers_response(&body);
    for playlist in &mut playlists {
        playlist.is_folder |= playlist.playlist_kind == FOLDER_PLAYLIST_KIND;
    }
    for chunk in subscribed_ids(&playlists).chunks(50) {
        let body = request(&|daap| fetch_subscribed_containers_raw(daap, db_id, revision, chunk))?;
        merge_subscribed_containers(&mut playlists, &parse_subscribed_containers_response(&body));
        fill_subscribed_songs(&mut playlists, &parse_subscribed_songs(&body));
    }
    // Apple sends neither name nor songs for a subscribed playlist that is gone.
    playlists.retain(|p| p.daap_id > 0 && p.is_listed() && !p.name.is_empty());
    Ok(super::DaapLibraryExport { tracks, playlists })
}

/// A subscribed playlist lists only store ids. The songs come beside it, in `adbs`.
fn parse_subscribed_songs(body: &[u8]) -> Vec<DaapTrack> {
    dmap::iter_atoms(body)
        .filter(|(tag, _)| tag == b"ajsR")
        .flat_map(|(_, response)| dmap::iter_atoms(response))
        .filter(|(tag, _)| tag == b"adbs")
        .flat_map(|(_, songs)| parse_items_response(songs).0)
        .collect()
}

fn fill_subscribed_songs(playlists: &mut [DaapContainer], songs: &[DaapTrack]) {
    let songs: HashMap<u64, &DaapTrack> = songs.iter().map(|s| (s.adam_id, s)).collect();
    for item in playlists.iter_mut().flat_map(|p| &mut p.item_tracks) {
        if item.daap_id == 0
            && item.title.is_empty()
            && let Some(song) = songs.get(&item.adam_id)
        {
            *item = (*song).clone();
        }
    }
}

/// Apple answers a whole batch with HTTP 500 when it refuses one of its songs, so a refused
/// batch is halved until only the refused songs are left out.
fn fetch_around_refused<T>(
    ids: &[u32],
    fetch: &mut impl FnMut(&[u32]) -> Result<HashMap<String, T>, AppleStoreError>,
) -> Result<HashMap<String, T>, AppleStoreError> {
    match fetch(ids) {
        Err(AppleStoreError::Store(reason)) if reason.contains("HTTP 500") => {
            if ids.len() < 2 {
                eprintln!("[amuseic-daap] Apple refused the cover of {ids:?}: {reason}");
                return Ok(HashMap::new());
            }
            let (left, right) = ids.split_at(ids.len() / 2);
            let mut found = fetch_around_refused(left, fetch)?;
            found.extend(fetch_around_refused(right, fetch)?);
            Ok(found)
        }
        result => result,
    }
}

pub(crate) fn fetch_items_artwork(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    item_daap_ids: &[u32],
    cloud_album_ids: &[String],
) -> Result<HashMap<String, (String, String)>, AppleStoreError> {
    let mut ids: Vec<u32> = item_daap_ids.iter().copied().filter(|&id| id > 0).collect();
    ids.sort_unstable();
    ids.dedup();

    let mut album_ids: Vec<String> = cloud_album_ids
        .iter()
        .map(|s| s.trim())
        .filter(|s| !s.is_empty())
        .map(ToOwned::to_owned)
        .collect();
    album_ids.sort_unstable();
    album_ids.dedup();

    if ids.is_empty() && album_ids.is_empty() {
        return Ok(HashMap::new());
    }

    let bag = resolve_cloud_bag_urls(client, session)?;
    let daap = DaapSession::open(client, session, &bag.daap_base_url)?;
    let server_revision = daap.update_revision()?;
    let db_id = daap.database_id(server_revision)?;

    let mut out: HashMap<String, (String, String)> = HashMap::new();

    for chunk in ids.chunks(50) {
        let art_map = fetch_around_refused(chunk, &mut |ids| {
            fetch_cloud_artwork_info(&daap, db_id, 2, ids, &[])
        })?;
        for (key, entries) in art_map {
            let (url, bg) = extract_artwork_url_and_bg(&entries);
            if !url.is_empty() || !bg.is_empty() {
                out.insert(key, (url, bg));
            }
        }
    }

    let remaining_albums: Vec<String> = album_ids
        .into_iter()
        .filter(|cid| !out.contains_key(cid))
        .collect();
    for chunk in remaining_albums.chunks(50) {
        match fetch_cloud_artwork_info(&daap, db_id, 7, &[], chunk) {
            Ok(art_map) => {
                for (key, entries) in art_map {
                    let (url, bg) = extract_artwork_url_and_bg(&entries);
                    if !url.is_empty() || !bg.is_empty() {
                        out.entry(key).or_insert((url, bg));
                    }
                }
            }
            Err(err) => {
                eprintln!("[amuseic-daap] album cloud-artwork-info batch failed: {err}");
            }
        }
    }

    Ok(out)
}

pub(crate) fn fetch_containers_artwork(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    container_daap_ids: &[u32],
) -> Result<HashMap<String, (String, String)>, AppleStoreError> {
    let mut ids: Vec<u32> = container_daap_ids
        .iter()
        .copied()
        .filter(|&id| id > 0)
        .collect();
    ids.sort_unstable();
    ids.dedup();
    if ids.is_empty() {
        return Ok(HashMap::new());
    }

    let bag = resolve_cloud_bag_urls(client, session)?;
    let daap = DaapSession::open(client, session, &bag.daap_base_url)?;
    let server_revision = daap.update_revision()?;
    let db_id = daap.database_id(server_revision)?;

    let mut out: HashMap<String, (String, String)> = HashMap::new();
    for chunk in ids.chunks(50) {
        match fetch_cloud_artwork_info(&daap, db_id, 1, chunk, &[]) {
            Ok(art_map) => {
                for (key, entries) in art_map {
                    let (url, bg) = extract_artwork_url_and_bg(&entries);
                    if !url.is_empty() || !bg.is_empty() {
                        out.insert(key, (url, bg));
                    }
                }
            }
            Err(err) => {
                eprintln!("[amuseic-daap] container cloud-artwork-info batch failed: {err}");
            }
        }
    }
    Ok(out)
}

pub(crate) fn fetch_container_items(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    container_id: u32,
    playlist_ref: &str,
) -> Result<Vec<DaapTrack>, AppleStoreError> {
    let bag = resolve_cloud_bag_urls(client, session)?;
    let daap = DaapSession::open(client, session, &bag.daap_base_url)?;
    let server_revision = daap.update_revision()?;
    let db_id = daap.database_id(server_revision)?;

    let resolved_cid = if container_id > 0 {
        container_id
    } else {
        let trimmed = playlist_ref.trim();
        let body = fetch_containers_raw(&daap, db_id, server_revision, 0)?;
        let (containers, _) = parse_containers_response(&body);
        containers
            .iter()
            .find(|c| {
                !c.is_base_playlist
                    && (!trimmed.is_empty()
                        && (c.universal_library_id == trimmed
                            || c.global_id == trimmed
                            || format!("daap.pl.{}", c.daap_id) == trimmed
                            || c.name.eq_ignore_ascii_case(trimmed)))
            })
            .map(|c| c.daap_id)
            .filter(|&cid| cid > 0)
            .ok_or_else(|| {
                AppleStoreError::Store(format!(
                    "DAAP playlist '{trimmed}' not found in cloud containers"
                ))
            })?
    };

    let url = format!(
        "{}/databases/{db_id}/containers/{resolved_cid}/items?session-id={}&revision-number={server_revision}&delta=0&meta={DAAP_ITEMS_META}",
        daap.base_url(),
        daap.session_id()
    );
    let items_res = match daap.get(&url, "DAAP container items") {
        Ok(b) => Ok(parse_items_response(&b).0),
        Err(first_err) => {
            eprintln!(
                "[amuseic-daap] primary container items meta failed ({first_err}); retrying with minimal meta"
            );
            let fallback_url = format!(
                "{}/databases/{db_id}/containers/{resolved_cid}/items?session-id={}&revision-number={server_revision}&delta=0&meta={DAAP_ITEMS_META_MINIMAL}",
                daap.base_url(),
                daap.session_id()
            );
            daap.get(&fallback_url, "DAAP container items")
                .map(|b| parse_items_response(&b).0)
        }
    };

    match items_res {
        Ok(items) if !items.is_empty() => Ok(items),
        Ok(empty) => {
            // Subscribed/curated and friend-shared playlists often return 0 items
            // from `/containers/{cid}/items` and serve their tracks (`aeAi`) via
            // `POST /databases/{id}/subscribed-containers`.
            if let Ok(sub_body) =
                fetch_subscribed_containers_raw(&daap, db_id, server_revision, &[resolved_cid])
            {
                let subs = parse_subscribed_containers_response(&sub_body);
                if let Some(matched) = subs
                    .into_iter()
                    .find(|s| s.container.daap_id == resolved_cid || !s.tracks.is_empty())
                    && !matched.tracks.is_empty()
                {
                    return Ok(matched.tracks);
                }
            }
            Ok(empty)
        }
        Err(items_err) => {
            if let Ok(sub_body) =
                fetch_subscribed_containers_raw(&daap, db_id, server_revision, &[resolved_cid])
            {
                let subs = parse_subscribed_containers_response(&sub_body);
                if let Some(matched) = subs
                    .into_iter()
                    .find(|s| s.container.daap_id == resolved_cid || !s.tracks.is_empty())
                {
                    return Ok(matched.tracks);
                }
            }
            Err(items_err)
        }
    }
}

fn build_items_request_payload(
    meta: &str,
    pagination_token: Option<&str>,
    query_filter: Option<&str>,
    include_hidden: Option<bool>,
) -> Vec<u8> {
    let mut inner = Vec::with_capacity(meta.len() + 96);
    if let Some(token) = pagination_token.filter(|t| !t.is_empty()) {
        dmap::push_atom(&mut inner, b"mpag", token.as_bytes());
    }
    dmap::push_atom(&mut inner, b"meta", meta.as_bytes());
    if let Some(query) = query_filter.filter(|q| !q.is_empty()) {
        dmap::push_atom(&mut inner, b"mque", query.as_bytes());
    }
    if let Some(hidden) = include_hidden {
        dmap::push_atom(&mut inner, b"mhid", &[u8::from(hidden)]);
    }
    let mut body = Vec::with_capacity(inner.len() + 8);
    dmap::push_atom(&mut body, b"adsr", &inner);
    body
}

fn build_items_url(
    daap_base_url: &str,
    db_id: u32,
    session_id: u32,
    revision: u32,
    delta: u32,
) -> String {
    if delta > 0 && revision > delta {
        format!(
            "{daap_base_url}/databases/{db_id}/items?session-id={session_id}&meta=all&revision-number={revision}&delta={delta}"
        )
    } else {
        format!("{daap_base_url}/databases/{db_id}/items?session-id={session_id}&meta=all")
    }
}

pub(crate) fn fetch_items_all(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    delta: u32,
) -> Result<(Vec<DaapTrack>, Vec<u32>), AppleStoreError> {
    match fetch_items_with_meta(daap, db_id, revision, delta, DAAP_ITEMS_META) {
        Ok(res) => Ok(res),
        Err(first_err) => {
            eprintln!(
                "[amuseic-daap] primary items meta failed ({first_err}); retrying with minimal meta"
            );
            let (mut items, deleted) =
                fetch_items_with_meta(daap, db_id, revision, delta, DAAP_ITEMS_META_MINIMAL)?;
            for item in &mut items {
                item.tags = None;
            }
            Ok((items, deleted))
        }
    }
}

fn fetch_items_with_meta(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    delta: u32,
    meta: &str,
) -> Result<(Vec<DaapTrack>, Vec<u32>), AppleStoreError> {
    let url = build_items_url(daap.base_url(), db_id, daap.session_id(), revision, delta);
    fetch_item_pages(meta, |payload| daap.post_dmap(&url, payload, "DAAP items"))
}

fn fetch_item_pages(
    meta: &str,
    post: impl Fn(&[u8]) -> Result<Vec<u8>, AppleStoreError>,
) -> Result<(Vec<DaapTrack>, Vec<u32>), AppleStoreError> {
    let mut all_items = Vec::new();
    let mut all_deleted = Vec::new();
    let mut next_token: Option<String> = None;

    for _ in 0..MAX_DAAP_ITEM_PAGES {
        let payload = build_items_request_payload(meta, next_token.as_deref(), None, Some(false));
        let body = post(&payload)?;
        let (mut items, mut deleted, page_token) = parse_items_response_page(&body);
        all_items.append(&mut items);
        all_deleted.append(&mut deleted);
        match page_token {
            Some(token) if Some(token.as_str()) != next_token.as_deref() => {
                next_token = Some(token);
            }
            _ => break,
        }
    }

    Ok((all_items, all_deleted))
}

fn build_containers_url(
    daap_base_url: &str,
    db_id: u32,
    session_id: u32,
    revision: u32,
    delta: u32,
    meta: &str,
    supported_features: bool,
) -> String {
    let mut url =
        format!("{daap_base_url}/databases/{db_id}/containers?session-id={session_id}&meta={meta}");
    if supported_features {
        url.push_str("&supportedFeatures=1");
    }
    if delta > 0 && revision > delta {
        url.push_str(&format!("&revision-number={revision}&delta={delta}"));
    }
    url
}

pub(crate) fn fetch_containers_raw(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    delta: u32,
) -> Result<Vec<u8>, AppleStoreError> {
    let candidates: &[(&str, bool)] = &[
        ("all,daap.playlistsongs", true),
        ("daap.playlistsongs", true),
        ("all", true),
        (DAAP_CONTAINERS_META_FALLBACK, false),
    ];
    let mut last_err = None;
    for &(meta, supported_features) in candidates {
        let url = build_containers_url(
            daap.base_url(),
            db_id,
            daap.session_id(),
            revision,
            delta,
            meta,
            supported_features,
        );
        match daap.get(&url, "DAAP containers") {
            Ok(body) => return Ok(body),
            Err(err) => {
                eprintln!(
                    "[amuseic-daap] containers meta={meta} failed ({err}); trying next fallback"
                );
                last_err = Some(err);
            }
        }
    }
    Err(last_err.unwrap_or_else(|| AppleStoreError::Store("DAAP containers failed".into())))
}

fn build_groups_url(
    daap_base_url: &str,
    db_id: u32,
    session_id: u32,
    group_type: &str,
    revision: u32,
    delta: u32,
    pagination_token: Option<&str>,
) -> String {
    let mut url = format!(
        "{daap_base_url}/databases/{db_id}/groups?session-id={session_id}&meta=all&groupType={group_type}"
    );
    if let Some(token) = pagination_token.filter(|t| !t.is_empty()) {
        url.push_str(&format!("&dmap.paginationtoken={token}"));
    }
    if delta > 0 && revision > delta {
        url.push_str(&format!("&revision-number={revision}&delta={delta}"));
    }
    url
}

pub(crate) fn fetch_albums_all(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    delta: u32,
) -> Result<(Vec<DaapAlbum>, Vec<String>), AppleStoreError> {
    let mut all_albums = Vec::new();
    let mut all_deleted = Vec::new();
    let mut next_token: Option<String> = None;
    for _ in 0..MAX_DAAP_ITEM_PAGES {
        let url = build_groups_url(
            daap.base_url(),
            db_id,
            daap.session_id(),
            "albums",
            revision,
            delta,
            next_token.as_deref(),
        );
        let body = daap.post_empty(&url, "DAAP albums")?;
        let (mut albums, mut deleted, page_token) = parse_albums_response_page(&body);
        all_albums.append(&mut albums);
        all_deleted.append(&mut deleted);
        match page_token {
            Some(token) if Some(token.as_str()) != next_token.as_deref() => {
                next_token = Some(token);
            }
            _ => break,
        }
    }
    Ok((all_albums, all_deleted))
}

pub(crate) fn fetch_artists_all(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    delta: u32,
) -> Result<(Vec<DaapArtist>, Vec<String>), AppleStoreError> {
    let mut all_artists = Vec::new();
    let mut all_deleted = Vec::new();
    let mut next_token: Option<String> = None;
    for _ in 0..MAX_DAAP_ITEM_PAGES {
        let url = build_groups_url(
            daap.base_url(),
            db_id,
            daap.session_id(),
            "artists",
            revision,
            delta,
            next_token.as_deref(),
        );
        let body = daap.post_empty(&url, "DAAP artists")?;
        let (mut artists, mut deleted, page_token) = parse_artists_response_page(&body);
        all_artists.append(&mut artists);
        all_deleted.append(&mut deleted);
        match page_token {
            Some(token) if Some(token.as_str()) != next_token.as_deref() => {
                next_token = Some(token);
            }
            _ => break,
        }
    }
    Ok((all_artists, all_deleted))
}

fn build_pins_payload(revision: u32, delta: u32) -> Vec<u8> {
    let mut inner = Vec::with_capacity(24);
    dmap::push_atom(&mut inner, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut inner, b"mder", &delta.to_be_bytes());
    let mut body = Vec::with_capacity(inner.len() + 8);
    dmap::push_atom(&mut body, b"ajng", &inner);
    body
}

pub(crate) fn fetch_pins(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    delta: u32,
) -> Result<Vec<DaapPin>, AppleStoreError> {
    let payload = build_pins_payload(revision, delta);
    let url = format!(
        "{}/databases/{db_id}/pins?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let body = daap.post_dmap(&url, &payload, "DAAP pins")?;
    Ok(parse_pins_response(&body))
}

fn build_artwork_info_payload(
    item_kind: u8,
    daap_ids: &[u32],
    cloud_album_ids: &[String],
) -> Vec<u8> {
    let mut mida = Vec::with_capacity(daap_ids.len() * 12 + cloud_album_ids.len() * 24);
    for &id in daap_ids {
        if id > 0 {
            dmap::push_atom(&mut mida, b"miid", &id.to_be_bytes());
        }
    }
    for cid in cloud_album_ids {
        if !cid.trim().is_empty() {
            dmap::push_atom(&mut mida, b"ajAi", cid.trim().as_bytes());
        }
    }
    let mut inner = Vec::with_capacity(mida.len() + 20);
    dmap::push_atom(&mut inner, b"mikd", &[item_kind]);
    dmap::push_atom(&mut inner, b"mida", &mida);
    let mut body = Vec::with_capacity(inner.len() + 8);
    dmap::push_atom(&mut body, b"aeBA", &inner);
    body
}

pub(crate) fn fetch_cloud_artwork_info(
    daap: &DaapSession,
    db_id: u32,
    item_kind: u8,
    daap_ids: &[u32],
    cloud_album_ids: &[String],
) -> Result<HashMap<String, HashMap<String, String>>, AppleStoreError> {
    let payload = build_artwork_info_payload(item_kind, daap_ids, cloud_album_ids);
    let url = format!(
        "{}/databases/{db_id}/extra_data/cloud-artwork-info?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let body = daap.post_dmap(&url, &payload, "DAAP cloud-artwork-info")?;
    Ok(parse_artwork_response(&body))
}

fn build_subscribed_containers_payload(revision: u32, container_ids: &[u32]) -> Vec<u8> {
    let mut mida_inner = Vec::with_capacity(container_ids.len() * 12);
    for &cid in container_ids {
        if cid > 0 {
            dmap::push_atom(&mut mida_inner, b"miid", &cid.to_be_bytes());
        }
    }
    let mut ajsc_inner = Vec::with_capacity(mida_inner.len() + 32);
    dmap::push_atom(&mut ajsc_inner, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut ajsc_inner, b"mikd", &[1u8]);
    dmap::push_atom(&mut ajsc_inner, b"mida", &mida_inner);
    let mut body = Vec::with_capacity(ajsc_inner.len() + 8);
    dmap::push_atom(&mut body, b"ajsC", &ajsc_inner);
    body
}

pub(crate) fn fetch_subscribed_containers_raw(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    container_ids: &[u32],
) -> Result<Vec<u8>, AppleStoreError> {
    let payload = build_subscribed_containers_payload(revision, container_ids);
    let url = format!(
        "{}/databases/{db_id}/subscribed-containers?session-id={}&supportedFeatures=1",
        daap.base_url(),
        daap.session_id()
    );
    daap.post_dmap(&url, &payload, "DAAP subscribed containers")
}

fn merge_subscribed_containers(
    containers: &mut [DaapContainer],
    hydrated: &[DaapSubscribedContainer],
) {
    for sub in hydrated {
        let sc = &sub.container;
        let target = containers.iter_mut().find(|c| {
            (sc.daap_id > 0 && c.daap_id == sc.daap_id)
                || (!sc.global_id.is_empty() && c.global_id == sc.global_id)
        });
        let Some(target) = target else {
            continue;
        };
        if target.name.trim().is_empty() && !sc.name.trim().is_empty() {
            target.name = sc.name.clone();
        }
        if target.description.trim().is_empty() && !sc.description.trim().is_empty() {
            target.description = sc.description.clone();
        }
        if target.artwork_url.trim().is_empty() && !sc.artwork_url.trim().is_empty() {
            target.artwork_url = sc.artwork_url.clone();
        }
        if target.bg_color.trim().is_empty() && !sc.bg_color.trim().is_empty() {
            target.bg_color = sc.bg_color.clone();
        }
        if target.cover_artwork_recipe.trim().is_empty()
            && !sc.cover_artwork_recipe.trim().is_empty()
        {
            target.cover_artwork_recipe = sc.cover_artwork_recipe.clone();
        }
        if target.global_id.trim().is_empty() && !sc.global_id.trim().is_empty() {
            target.global_id = sc.global_id.clone();
        }
        if target.universal_library_id.trim().is_empty()
            && !sc.universal_library_id.trim().is_empty()
        {
            target.universal_library_id = sc.universal_library_id.clone();
        }
        if sc.is_subscribed {
            target.is_subscribed = true;
        }
        if sc.is_curator_owned {
            target.is_curator_owned = true;
        }
        if sc.is_shared {
            target.is_shared = true;
        }
        if target.is_owner.is_none() && sc.is_owner.is_some() {
            target.is_owner = sc.is_owner;
        }
        if sc.is_collaborative {
            target.is_collaborative = true;
        }
        if target.collaborator_status == 0 && sc.collaborator_status > 0 {
            target.collaborator_status = sc.collaborator_status;
        }
        if sc.collaboration_join_request_pending {
            target.collaboration_join_request_pending = true;
        }
        if target.is_collaborative_host.is_none() && sc.is_collaborative_host.is_some() {
            target.is_collaborative_host = sc.is_collaborative_host;
        }
        if target.collaboration_invite_url.is_empty() && !sc.collaboration_invite_url.is_empty() {
            target.collaboration_invite_url = sc.collaboration_invite_url.clone();
        }
        if target.collaboration_invite_expiration == 0 && sc.collaboration_invite_expiration > 0 {
            target.collaboration_invite_expiration = sc.collaboration_invite_expiration;
        }
        if target.collaboration_invite_type == 0 && sc.collaboration_invite_type > 0 {
            target.collaboration_invite_type = sc.collaboration_invite_type;
        }
        if target.collaborators.is_empty() && !sc.collaborators.is_empty() {
            target.collaborators = sc.collaborators.clone();
        }
        if target.date_added_unix == 0 && sc.date_added_unix > 0 {
            target.date_added_unix = sc.date_added_unix;
        }
        if target.item_tracks.is_empty() && !sub.tracks.is_empty() {
            target.item_tracks = sub.tracks.clone();
        }
    }
}

fn collect_mudl_ids(buf: &[u8], out: &mut Vec<u32>) {
    for (tag, payload) in dmap::iter_atoms(buf) {
        if (&tag == b"mlid" || &tag == b"miid")
            && let Some(id) = dmap::decode_uint(payload)
        {
            out.push(id as u32);
        }
    }
}

pub fn parse_items_response(data: &[u8]) -> (Vec<DaapTrack>, Vec<u32>) {
    let (items, deleted, _) = parse_items_response_page(data);
    (items, deleted)
}

fn parse_items_response_page(data: &[u8]) -> (Vec<DaapTrack>, Vec<u32>, Option<String>) {
    let mut items = Vec::new();
    let mut deleted = Vec::new();
    let mut pagination_token = None;

    fn walk(
        buf: &[u8],
        items: &mut Vec<DaapTrack>,
        deleted: &mut Vec<u32>,
        pagination_token: &mut Option<String>,
    ) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                if let Some(track) = parse_track_mlit(payload) {
                    items.push(track);
                }
            } else if &tag == b"mudl" {
                collect_mudl_ids(payload, deleted);
            } else if &tag == b"mpag" {
                if let Some(token) = dmap::decode_str(payload) {
                    *pagination_token = Some(token);
                }
            } else if dmap::is_container(tag) {
                walk(payload, items, deleted, pagination_token);
            }
        }
    }

    walk(data, &mut items, &mut deleted, &mut pagination_token);
    (items, deleted, pagination_token)
}

fn parse_track_mlit(buf: &[u8]) -> Option<DaapTrack> {
    let mut track = DaapTrack {
        tags: super::DaapSongTags::from_item(buf).ok(),
        ..Default::default()
    };
    for (tag, val) in dmap::iter_atoms(buf) {
        match &tag {
            b"miid" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.daap_id = v as u32;
                }
            }
            b"mavl" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.item_available = Some(v != 0);
                }
            }
            b"aeCI" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.cloud_id = v as i64;
                }
            }
            b"ulid" | b"aeUL" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.universal_library_id = s;
                }
            }
            b"aeAi" | b"aeSI" | b"asai" => {
                if let Some(v) = dmap::decode_uint(val)
                    && v > 0
                {
                    track.adam_id = v;
                }
            }
            b"ajaa" | b"ajra" => {
                if track.adam_id == 0
                    && let Some(v) = dmap::decode_uint(val)
                    && v > 0
                {
                    track.adam_id = v;
                }
            }
            b"aeAI" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.artist_adam_id = v;
                }
            }
            b"ajsa" | b"aeS2" => {
                if let Some(v) = dmap::decode_uint(val)
                    && v > 0
                {
                    track.subscription_adam_id = v;
                }
            }
            b"minm" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.title = s;
                }
            }
            b"asar" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.artist_name = s;
                }
            }
            b"asal" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.album_name = s;
                }
            }
            b"asaa" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.album_artist = s;
                }
            }
            b"astm" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.duration_ms = v;
                }
            }
            b"astn" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.track_number = v as u32;
                }
            }
            b"asdn" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.disc_number = v as u32;
                }
            }
            b"ascr" | b"aeCR" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.is_explicit = v == 1;
                }
            }
            b"aeMk" | b"aeMK" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.extended_media_kind = v as u32;
                }
            }
            b"mikd" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.item_kind = v as u8;
                }
            }
            b"aeHV" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.has_video = v != 0;
                }
            }
            b"aels" | b"aeLS" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.liked_state = v as u8;
                }
            }
            b"asur" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.user_rating = v as u8;
                }
            }
            // libmedialibrarycore.so DAAPCodeForImportPropertyKey: 0x20 -> `meia` (`dmap.itemdateadded`).
            b"meia" | b"asda" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.date_added_unix = v;
                }
            }
            b"asdm" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.date_modified_unix = v;
                    if track.date_added_unix == 0 {
                        track.date_added_unix = v;
                    }
                }
            }
            b"aeCM" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.cloud_match = v as u32;
                }
            }
            b"aspc" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.play_count = v as u32;
                }
            }
            b"aspl" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.last_played_unix = v;
                }
            }
            b"askp" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.skip_count = v as u32;
                }
            }
            b"askd" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.last_skipped_unix = v;
                }
            }
            b"asbr" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.bit_rate = v as u32;
                }
            }
            b"assr" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.sample_rate = v as u32;
                }
            }
            b"assz" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.size_bytes = v;
                }
            }
            b"asdr" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.release_date_unix = i64::from(v as i32);
                }
            }
            b"asfm" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.file_format = s;
                }
            }
            b"arid" | b"aeCA" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.cloud_artist_id = s;
                }
            }
            b"ajAi" | b"aeCL" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.cloud_album_id = s;
                }
            }
            b"asgn" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.genre = s;
                }
            }
            b"ascp" => {
                if let Some(s) = dmap::decode_str(val) {
                    track.composer = s;
                }
            }
            b"asco" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.is_compilation = v != 0;
                }
            }
            b"ajpo" => {
                if let Some(v) = dmap::decode_uint(val) {
                    track.is_playlist_only = v != 0;
                }
            }
            b"spli" | b"spro" => {
                if let Some(profile) = parse_first_social_profile(val) {
                    if !profile.social_profile_id.is_empty() {
                        track.contributor_id = profile.social_profile_id;
                    }
                    if !profile.name.is_empty() {
                        track.contributor_name = profile.name;
                    }
                    if !profile.handle.is_empty() {
                        track.contributor_handle = profile.handle;
                    }
                    if !profile.artwork_url.is_empty() {
                        track.contributor_artwork_url = profile.artwork_url;
                    }
                }
            }
            b"ajcR" => {
                for reaction in parse_track_reactions(val) {
                    if !track.reactions.contains(&reaction) {
                        track.reactions.push(reaction);
                    }
                }
            }
            b"ajAC" => {
                let colors = parse_artwork_joe_colors(val);
                if !colors.is_empty() {
                    track.artwork_colors = colors;
                }
            }
            _ => {}
        }
    }

    if track.daap_id == 0
        && track.universal_library_id.is_empty()
        && track.title.is_empty()
        && track.adam_id == 0
        && track.subscription_adam_id == 0
    {
        return None;
    }
    Some(track)
}

fn parse_social_profile_atoms(buf: &[u8], out: &mut DaapCollaborator) {
    for (tag, val) in dmap::iter_atoms(buf) {
        match &tag {
            b"spid" => {
                if let Some(s) = dmap::decode_str(val) {
                    let trimmed = s.trim();
                    if !trimmed.is_empty() {
                        out.social_profile_id = trimmed.to_owned();
                    }
                }
            }
            b"spna" => {
                if let Some(s) = dmap::decode_str(val) {
                    let trimmed = s.trim();
                    if !trimmed.is_empty() {
                        out.name = trimmed.to_owned();
                    }
                }
            }
            b"spha" => {
                if let Some(s) = dmap::decode_str(val) {
                    let trimmed = s.trim();
                    if !trimmed.is_empty() {
                        out.handle = trimmed.to_owned();
                    }
                }
            }
            b"sppu" => {
                if let Some(s) = dmap::decode_str(val) {
                    let trimmed = s.trim();
                    if is_static_image_url(trimmed) {
                        out.artwork_url = trimmed.to_owned();
                    }
                }
            }
            b"spil" => {
                if let Some(v) = dmap::decode_uint(val) {
                    out.is_current_user = v != 0;
                }
            }
            b"ajRc" => {
                if let Some(v) = dmap::decode_uint(val) {
                    out.role_code = v as u8;
                }
            }
            b"spro" => {
                parse_social_profile_atoms(val, out);
            }
            _ => {}
        }
    }
}

fn parse_first_social_profile(buf: &[u8]) -> Option<DaapCollaborator> {
    let mut direct = DaapCollaborator::default();
    parse_social_profile_atoms(buf, &mut direct);
    if !direct.social_profile_id.is_empty() || !direct.name.is_empty() || !direct.handle.is_empty()
    {
        return Some(direct);
    }
    for (tag, val) in dmap::iter_atoms(buf) {
        if matches!(&tag, b"mlcl" | b"mlit" | b"spro" | b"spli")
            && let Some(found) = parse_first_social_profile(val)
        {
            return Some(found);
        }
    }
    None
}

fn parse_track_reactions(buf: &[u8]) -> Vec<String> {
    let mut out = Vec::new();
    fn walk(buf: &[u8], out: &mut Vec<String>) {
        for (tag, val) in dmap::iter_atoms(buf) {
            if &tag == b"ajRU" {
                if let Some(s) = dmap::decode_str(val) {
                    let trimmed = s.trim();
                    if !trimmed.is_empty() && !out.iter().any(|r| r == trimmed) {
                        out.push(trimmed.to_owned());
                    }
                }
            } else if matches!(&tag, b"mlcl" | b"mlit" | b"ajcR") {
                walk(val, out);
            }
        }
    }
    walk(buf, &mut out);
    out
}

fn parse_collaborators_list(buf: &[u8], is_pending: bool) -> Vec<DaapCollaborator> {
    let mut out = Vec::new();
    fn walk(buf: &[u8], is_pending: bool, out: &mut Vec<DaapCollaborator>) {
        for (tag, val) in dmap::iter_atoms(buf) {
            match &tag {
                b"mlit" => {
                    let mut col = DaapCollaborator {
                        is_pending,
                        ..Default::default()
                    };
                    parse_social_profile_atoms(val, &mut col);
                    if !col.social_profile_id.is_empty()
                        || !col.name.is_empty()
                        || !col.handle.is_empty()
                    {
                        out.push(col);
                    }
                }
                b"spro" => {
                    let mut col = DaapCollaborator {
                        is_pending,
                        ..Default::default()
                    };
                    parse_social_profile_atoms(val, &mut col);
                    if !col.social_profile_id.is_empty()
                        || !col.name.is_empty()
                        || !col.handle.is_empty()
                    {
                        out.push(col);
                    }
                }
                b"mlcl" | b"ajAl" | b"ajPl" | b"spli" => {
                    walk(val, is_pending, out);
                }
                _ => {}
            }
        }
    }
    walk(buf, is_pending, &mut out);
    out
}

fn collect_mudk_cloud_ids(buf: &[u8], out: &mut Vec<String>) {
    for (tag, payload) in dmap::iter_atoms(buf) {
        if (&tag == b"ajAi" || &tag == b"arid" || &tag == b"ulid" || &tag == b"mlid")
            && let Some(s) = dmap::decode_str(payload)
        {
            out.push(s);
        }
    }
}

pub fn parse_albums_response(data: &[u8]) -> (Vec<DaapAlbum>, Vec<String>) {
    let (albums, deleted, _) = parse_albums_response_page(data);
    (albums, deleted)
}

fn parse_albums_response_page(data: &[u8]) -> (Vec<DaapAlbum>, Vec<String>, Option<String>) {
    let mut albums = Vec::new();
    let mut deleted = Vec::new();
    let mut pagination_token = None;

    fn walk(
        buf: &[u8],
        albums: &mut Vec<DaapAlbum>,
        deleted: &mut Vec<String>,
        pagination_token: &mut Option<String>,
    ) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                if let Some(a) = parse_album_mlit(payload) {
                    albums.push(a);
                }
            } else if &tag == b"mudk" {
                collect_mudk_cloud_ids(payload, deleted);
            } else if &tag == b"mpag" {
                if let Some(token) = dmap::decode_str(payload) {
                    *pagination_token = Some(token);
                }
            } else if dmap::is_container(tag) {
                walk(payload, albums, deleted, pagination_token);
            }
        }
    }

    walk(data, &mut albums, &mut deleted, &mut pagination_token);
    (albums, deleted, pagination_token)
}

fn parse_album_mlit(buf: &[u8]) -> Option<DaapAlbum> {
    let mut a = DaapAlbum::default();
    for (tag, val) in dmap::iter_atoms(buf) {
        match &tag {
            b"miid" => {
                if let Some(v) = dmap::decode_uint(val) {
                    a.daap_id = v as u32;
                }
            }
            b"ajAi" | b"aeCL" => {
                if let Some(s) = dmap::decode_str(val) {
                    a.cloud_album_id = s;
                }
            }
            b"minm" | b"asal" => {
                if let Some(s) = dmap::decode_str(val) {
                    a.name = s;
                }
            }
            b"asaa" | b"asar" => {
                if a.artist_name.is_empty()
                    && let Some(s) = dmap::decode_str(val)
                {
                    a.artist_name = s;
                }
            }
            b"arid" | b"aeCA" => {
                if let Some(s) = dmap::decode_str(val) {
                    a.cloud_artist_id = s;
                }
            }
            b"aels" | b"aeLS" | b"ajsL" => {
                if let Some(v) = dmap::decode_uint(val) {
                    a.liked_state = v as u8;
                }
            }
            b"mimc" => {
                if let Some(v) = dmap::decode_uint(val) {
                    a.item_count = v as u32;
                }
            }
            b"meia" | b"asda" | b"medc" => {
                if let Some(v) = dmap::decode_uint(val) {
                    a.date_added_unix = v;
                }
            }
            b"asdm" => {
                if a.date_added_unix == 0
                    && let Some(v) = dmap::decode_uint(val)
                {
                    a.date_added_unix = v;
                }
            }
            b"ajAv" => {
                if let Some(s) = dmap::decode_str(val) {
                    let bg = extract_bg_color_from_artwork_variants(&s);
                    if !bg.is_empty() {
                        a.bg_color = bg;
                    }
                }
            }
            _ => {}
        }
    }
    if a.daap_id == 0 && a.cloud_album_id.is_empty() && a.name.is_empty() {
        return None;
    }
    Some(a)
}

pub fn parse_artists_response(data: &[u8]) -> (Vec<DaapArtist>, Vec<String>) {
    let (artists, deleted, _) = parse_artists_response_page(data);
    (artists, deleted)
}

fn parse_artists_response_page(data: &[u8]) -> (Vec<DaapArtist>, Vec<String>, Option<String>) {
    let mut artists = Vec::new();
    let mut deleted = Vec::new();
    let mut pagination_token = None;

    fn walk(
        buf: &[u8],
        artists: &mut Vec<DaapArtist>,
        deleted: &mut Vec<String>,
        pagination_token: &mut Option<String>,
    ) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                if let Some(a) = parse_artist_mlit(payload) {
                    artists.push(a);
                }
            } else if &tag == b"mudk" {
                collect_mudk_cloud_ids(payload, deleted);
            } else if &tag == b"mpag" {
                if let Some(token) = dmap::decode_str(payload) {
                    *pagination_token = Some(token);
                }
            } else if dmap::is_container(tag) {
                walk(payload, artists, deleted, pagination_token);
            }
        }
    }

    walk(data, &mut artists, &mut deleted, &mut pagination_token);
    (artists, deleted, pagination_token)
}

fn parse_artist_mlit(buf: &[u8]) -> Option<DaapArtist> {
    let mut a = DaapArtist::default();
    for (tag, val) in dmap::iter_atoms(buf) {
        match &tag {
            b"miid" => {
                if let Some(v) = dmap::decode_uint(val) {
                    a.daap_id = v as u32;
                }
            }
            b"arid" | b"aeCA" => {
                if let Some(s) = dmap::decode_str(val) {
                    a.cloud_artist_id = s;
                }
            }
            b"aeAI" => {
                if let Some(v) = dmap::decode_uint(val) {
                    a.artist_adam_id = v;
                }
            }
            b"minm" | b"asar" | b"asaa" => {
                if a.name.is_empty()
                    && let Some(s) = dmap::decode_str(val)
                {
                    a.name = s;
                }
            }
            b"aels" | b"aeLS" => {
                if let Some(v) = dmap::decode_uint(val) {
                    a.liked_state = v as u8;
                }
            }
            b"mimc" => {
                if let Some(v) = dmap::decode_uint(val) {
                    a.item_count = v as u32;
                }
            }
            _ => {}
        }
    }
    if a.daap_id == 0 && a.cloud_artist_id.is_empty() && a.name.is_empty() {
        return None;
    }
    Some(a)
}

pub fn parse_pins_response(data: &[u8]) -> Vec<DaapPin> {
    let mut pins = Vec::new();
    fn walk(buf: &[u8], pins: &mut Vec<DaapPin>) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                let mut p = DaapPin::default();
                for (sub_tag, val) in dmap::iter_atoms(payload) {
                    match &sub_tag {
                        b"miid" => {
                            if let Some(v) = dmap::decode_uint(val) {
                                p.daap_id = v as u32;
                            }
                        }
                        b"mikd" => {
                            if let Some(v) = dmap::decode_uint(val) {
                                p.item_kind = v as u8;
                            }
                        }
                        b"ajAi" => {
                            if let Some(s) = dmap::decode_str(val) {
                                p.cloud_album_id = s;
                            }
                        }
                        b"arid" => {
                            if let Some(s) = dmap::decode_str(val) {
                                p.cloud_artist_id = s;
                            }
                        }
                        b"ajPG" => {
                            if let Some(s) = dmap::decode_str(val) {
                                p.playlist_global_id = s;
                            }
                        }
                        b"ajlo" => {
                            if let Some(s) = dmap::decode_str(val) {
                                p.location_uuid = s;
                            }
                        }
                        _ => {}
                    }
                }
                if p.daap_id > 0
                    || !p.cloud_album_id.is_empty()
                    || !p.cloud_artist_id.is_empty()
                    || !p.playlist_global_id.is_empty()
                {
                    pins.push(p);
                }
            } else if dmap::is_container(tag) {
                walk(payload, pins);
            }
        }
    }
    walk(data, &mut pins);
    pins
}

fn parse_artwork_mdcl(val: &[u8], entries: &mut HashMap<String, String>) {
    let mut k = String::new();
    let mut v = String::new();
    for (dt, dv) in dmap::iter_atoms(val) {
        if &dt == b"mdky" {
            if let Some(s) = dmap::decode_str(dv) {
                k = s;
            }
        } else if (&dt == b"mdvl" || &dt == b"mdvk")
            && let Some(s) = dmap::decode_str(dv)
        {
            v = s;
        }
    }
    if !k.is_empty() && !v.is_empty() {
        entries.insert(k, v);
    }
}

pub fn parse_artwork_response(data: &[u8]) -> HashMap<String, HashMap<String, String>> {
    let mut out = HashMap::new();
    fn walk(buf: &[u8], out: &mut HashMap<String, HashMap<String, String>>) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                let mut album_key = String::new();
                let mut miid_key = String::new();
                let mut entries = HashMap::new();
                for (sub_tag, val) in dmap::iter_atoms(payload) {
                    match &sub_tag {
                        b"ajAi" => {
                            if let Some(s) = dmap::decode_str(val)
                                && !s.trim().is_empty()
                            {
                                album_key = s.trim().to_owned();
                            }
                        }
                        b"miid" => {
                            if let Some(v) = dmap::decode_uint(val)
                                && v > 0
                            {
                                miid_key = v.to_string();
                            }
                        }
                        b"aeAU" | b"ajAU" => {
                            if let Some(s) = dmap::decode_str(val)
                                && !s.trim().is_empty()
                            {
                                entries.insert("artwork_url".into(), s.trim().to_owned());
                            }
                        }
                        b"mdcl" => parse_artwork_mdcl(val, &mut entries),
                        // Apple's DAAPArtworkResponse (`libmedialibrarycore.so`) wraps
                        // `mdcl` key/value pairs inside `mlck` inside `mlit`.
                        b"mlck" | b"mlcl" => {
                            for (inner_tag, inner_val) in dmap::iter_atoms(val) {
                                if &inner_tag == b"mdcl" {
                                    parse_artwork_mdcl(inner_val, &mut entries);
                                }
                            }
                        }
                        _ => {}
                    }
                }
                if !entries.is_empty() {
                    if !album_key.is_empty() && !miid_key.is_empty() {
                        out.insert(album_key, entries.clone());
                        out.insert(miid_key, entries);
                    } else if !album_key.is_empty() {
                        out.insert(album_key, entries);
                    } else if !miid_key.is_empty() {
                        out.insert(miid_key, entries);
                    }
                }
            } else if dmap::is_container(tag) {
                walk(payload, out);
            }
        }
    }
    walk(data, &mut out);
    out
}

fn normalize_hex_color(raw: &str) -> String {
    let trimmed = raw.trim().trim_start_matches('#');
    if trimmed.len() == 6 && trimmed.bytes().all(|b| b.is_ascii_hexdigit()) {
        format!("#{trimmed}")
    } else {
        String::new()
    }
}

fn is_static_image_url(url: &str) -> bool {
    let trimmed = url.trim();
    if !(trimmed.starts_with("https://") || trimmed.starts_with("http://")) {
        return false;
    }
    let lower = trimmed.to_ascii_lowercase();
    let path_part = lower.split('?').next().unwrap_or(&lower);
    !(path_part.ends_with(".m3u8")
        || path_part.ends_with(".mp4")
        || path_part.ends_with(".mov")
        || path_part.ends_with(".m4v")
        || lower.contains("/hlsmusic"))
}

fn is_preferred_image_url(url: &str) -> bool {
    let lower = url.to_ascii_lowercase();
    let path_part = lower.split('?').next().unwrap_or(&lower);
    lower.contains("/image/thumb/")
        || path_part.contains("{w}")
        || path_part.contains("{h}")
        || path_part.ends_with(".jpg")
        || path_part.ends_with(".jpeg")
        || path_part.ends_with(".png")
        || path_part.ends_with(".webp")
}

fn extract_artwork_url_and_bg(entries: &HashMap<String, String>) -> (String, String) {
    let mut url = [
        "template-url",
        "full-url",
        "artwork_url",
        "url",
        "aurl",
        "artwork-url",
        "artworkUrl",
        "template-url-3x4",
        "full-url-3x4",
    ]
    .iter()
    .find_map(|k| entries.get(*k))
    .map(|s| s.trim().to_owned())
    .filter(|s| is_static_image_url(s))
    .unwrap_or_default();
    if url.is_empty() {
        let mut keys: Vec<&String> = entries.keys().collect();
        keys.sort_unstable();
        url = keys
            .iter()
            .filter_map(|k| entries.get(*k))
            .map(|v| v.trim())
            .find(|v| is_static_image_url(v) && is_preferred_image_url(v))
            .or_else(|| {
                keys.iter()
                    .filter_map(|k| entries.get(*k))
                    .map(|v| v.trim())
                    .find(|v| is_static_image_url(v))
            })
            .map(str::to_owned)
            .unwrap_or_default();
    }
    let bg = ["bgColor", "bg_color", "background_color", "bg-color"]
        .iter()
        .find_map(|k| entries.get(*k))
        .map(|v| normalize_hex_color(v))
        .filter(|s| !s.is_empty())
        .unwrap_or_default();
    (url, bg)
}

fn extract_bg_color_from_recipe(recipe: &str) -> String {
    // Sesuai referensi Apple Music Android (E7/c.java), coverArtworkRecipe memakai color4 untuk latar.
    if let Ok(val) = serde_json::from_str::<serde_json::Value>(recipe) {
        for path in [
            val.pointer("/colorInfo/color4"),
            val.pointer("/color4"),
            val.pointer("/bgColor"),
            val.pointer("/colorInfo/color1"),
            val.pointer("/color1"),
        ] {
            if let Some(raw) = path.and_then(|v| v.as_str()) {
                let hex = normalize_hex_color(raw);
                if !hex.is_empty() {
                    return hex;
                }
            }
        }
    }
    String::new()
}

fn parse_artwork_joe_colors(buf: &[u8]) -> Vec<String> {
    let mut out = Vec::new();
    fn walk(buf: &[u8], out: &mut Vec<String>) {
        for (tag, val) in dmap::iter_atoms(buf) {
            if &tag == b"mdvl" {
                if let Some(s) = dmap::decode_str(val) {
                    let hex = normalize_hex_color(&s);
                    if !hex.is_empty() {
                        out.push(hex);
                    } else {
                        for part in s.split(',') {
                            let part_hex = normalize_hex_color(part);
                            if !part_hex.is_empty() {
                                out.push(part_hex);
                            }
                        }
                    }
                }
            } else if matches!(&tag, b"mdcl" | b"mlcl") {
                walk(val, out);
            }
        }
    }
    walk(buf, &mut out);
    out
}

fn extract_bg_color_from_artwork_variants(raw: &str) -> String {
    let Ok(val) = serde_json::from_str::<serde_json::Value>(raw) else {
        return String::new();
    };
    for ptr in [
        "/artworkContentMap/motion-square/joeColor/bgColor",
        "/artworkContentMap/static-square/joeColor/bgColor",
        "/artworkContentMap/motion-3x4/joeColor/bgColor",
        "/artworkContentMap/static-3x4/joeColor/bgColor",
        "/artworkContentMap/motionSquare/joeColor/bgColor",
        "/artworkContentMap/staticSquare/joeColor/bgColor",
        "/artworkContentMap/motion3x4/joeColor/bgColor",
        "/artworkContentMap/static3x4/joeColor/bgColor",
    ] {
        if let Some(s) = val.pointer(ptr).and_then(|v| v.as_str()) {
            let hex = normalize_hex_color(s);
            if !hex.is_empty() {
                return hex;
            }
        }
    }
    if let Some(map) = val.get("artworkContentMap").and_then(|v| v.as_object()) {
        for entry in map.values() {
            if let Some(s) = entry.pointer("/joeColor/bgColor").and_then(|v| v.as_str()) {
                let hex = normalize_hex_color(s);
                if !hex.is_empty() {
                    return hex;
                }
            }
        }
    }
    String::new()
}

pub fn parse_containers_response(data: &[u8]) -> (Vec<DaapContainer>, Vec<u32>) {
    let mut containers = Vec::new();
    let mut deleted = Vec::new();

    fn walk(buf: &[u8], containers: &mut Vec<DaapContainer>, deleted: &mut Vec<u32>) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                if let Some(c) = parse_container_mlit(payload) {
                    containers.push(c);
                }
            } else if &tag == b"mudl" {
                collect_mudl_ids(payload, deleted);
            } else if dmap::is_container(tag) && &tag != b"apso" && &tag != b"apsn" {
                walk(payload, containers, deleted);
            }
        }
    }

    walk(data, &mut containers, &mut deleted);
    (containers, deleted)
}

pub fn parse_subscribed_containers_response(data: &[u8]) -> Vec<DaapSubscribedContainer> {
    let mut out = Vec::new();

    fn walk(buf: &[u8], out: &mut Vec<DaapSubscribedContainer>) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                if let Some(container) = parse_container_mlit(payload) {
                    let tracks = container.item_tracks.clone();
                    out.push(DaapSubscribedContainer { container, tracks });
                }
            } else if dmap::is_container(tag) && &tag != b"apsn" && &tag != b"apso" {
                walk(payload, out);
            }
        }
    }

    walk(data, &mut out);
    out
}

fn parse_container_mlit(buf: &[u8]) -> Option<DaapContainer> {
    let mut c = DaapContainer::default();
    let mut has_variants_bg = false;
    for (tag, val) in dmap::iter_atoms(buf) {
        match &tag {
            b"miid" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.daap_id = v as u32;
                }
            }
            b"aeCI" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.cloud_id = v as i64;
                }
            }
            b"ajPG" | b"aePG" => {
                if let Some(s) = dmap::decode_str(val)
                    && !s.trim().is_empty()
                {
                    c.global_id = s;
                }
            }
            b"ulid" | b"aeUL" => {
                if let Some(s) = dmap::decode_str(val)
                    && !s.trim().is_empty()
                {
                    c.universal_library_id = s;
                }
            }
            b"minm" => {
                if let Some(s) = dmap::decode_str(val) {
                    c.name = s;
                }
            }
            b"aepd" | b"aeds" => {
                if let Some(s) = dmap::decode_str(val)
                    && !s.trim().is_empty()
                {
                    c.description = s;
                }
            }
            b"aeAU" | b"ajAU" => {
                if let Some(s) = dmap::decode_str(val)
                    && is_static_image_url(&s)
                {
                    c.artwork_url = s.trim().to_owned();
                }
            }
            b"ajAv" => {
                if let Some(s) = dmap::decode_str(val) {
                    let bg = extract_bg_color_from_artwork_variants(&s);
                    if !bg.is_empty() {
                        c.bg_color = bg;
                        has_variants_bg = true;
                    }
                }
            }
            b"ajAR" => {
                if let Some(s) = dmap::decode_str(val)
                    && !s.trim().is_empty()
                {
                    if !has_variants_bg && c.bg_color.is_empty() {
                        let bg = extract_bg_color_from_recipe(&s);
                        if !bg.is_empty() {
                            c.bg_color = bg;
                        }
                    }
                    c.cover_artwork_recipe = s;
                }
            }
            b"mpco" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.parent_id = v as u32;
                }
            }
            b"abpl" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.is_base_playlist = v != 0;
                }
            }
            b"mihd" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.is_hidden = v != 0;
                }
            }
            b"aeFP" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.is_folder = v != 0;
                }
            }
            b"aeSP" => {
                if let Some(v) = dmap::decode_uint(val)
                    && v != 0
                {
                    c.is_smart = true;
                }
            }
            b"aePD" => {
                if !val.is_empty() {
                    c.is_smart = true;
                }
            }
            b"aeGS" => {
                c.is_genius = true;
            }
            b"aePK" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.playlist_kind = v as u32;
                    if v == 5 {
                        c.is_genius = true;
                    }
                }
            }
            b"aePS" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.special_playlist = v as u32;
                }
            }
            b"aeCT" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.container_type = v as u32;
                }
            }
            b"ajPE" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.is_editable = Some(v != 0);
                }
            }
            b"apso" | b"apsn" => {
                let (mut parsed, _) = parse_items_response(val);
                c.item_tracks.append(&mut parsed);
            }
            b"ajSU" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.is_subscribed = v != 0;
                }
            }
            b"ajSH" | b"ajiv" => {
                if let Some(v) = dmap::decode_uint(val)
                    && v != 0
                {
                    c.is_shared = true;
                }
            }
            b"ajPO" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.is_owner = Some(v != 0);
                }
            }
            // libmedialibrarycore.so DAAPCodeForImportPropertyKey:
            // 0x15f -> ajCe (is_collaborative) is the ONLY tag that determines collaborative state.
            b"ajCe" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.is_collaborative = v != 0;
                }
            }
            // 0x162 -> ajCO (collaboration_invite_type: 0=Undefined, 1=AnyoneWithLink, 2=InviteOnly).
            b"ajCO" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.collaboration_invite_type = v as u32;
                }
            }
            // 0x160 -> ajCi (collaboration_invite_link).
            b"ajCi" => {
                if let Some(s) = dmap::decode_str(val) {
                    let trimmed = s.trim();
                    if !trimmed.is_empty() {
                        c.collaboration_invite_url = trimmed.to_owned();
                    }
                }
            }
            // 0x161 -> ajCx (collaboration_invite_expiration, unix seconds).
            b"ajCx" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.collaboration_invite_expiration = v;
                }
            }
            // 0x163 -> ajRP (collaboration_join_request_pending).
            b"ajRP" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.collaboration_join_request_pending = v != 0;
                }
            }
            // 0x164 -> ajCs (collaborator_status: 1=NotACollaborator, 2=PendingApproval, 3=ActiveCollaborator, 4=Host).
            b"ajCs" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.collaborator_status = v as u8;
                }
            }
            b"ajAl" => {
                let mut active = parse_collaborators_list(val, false);
                c.collaborators.append(&mut active);
            }
            b"ajPl" => {
                let mut pending = parse_collaborators_list(val, true);
                c.collaborators.append(&mut pending);
            }
            b"aels" | b"aeLS" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.liked_state = v as u8;
                }
            }
            // libmedialibrarycore.so DAAPContainerImportItem: 0x10f -> `meia` (date added), 0x110 -> `ajLU` (last updated).
            b"meia" | b"asda" | b"medc" => {
                if let Some(v) = dmap::decode_uint(val) {
                    c.date_added_unix = v;
                }
            }
            b"ajLU" | b"asdm"
                if c.date_added_unix == 0
                    && let Some(v) = dmap::decode_uint(val) =>
            {
                c.date_added_unix = v;
            }
            _ => {}
        }
    }

    if c.is_collaborative {
        if c.collaborator_status == 4 {
            c.is_collaborative_host = Some(true);
        } else if matches!(c.collaborator_status, 1..=3) {
            c.is_collaborative_host = Some(false);
        } else if let Some(me) = c
            .collaborators
            .iter()
            .find(|col| col.is_current_user && !col.is_pending)
        {
            c.is_collaborative_host = Some(me.is_host());
        } else if let Some(is_owner) = c.is_owner {
            c.is_collaborative_host = Some(is_owner);
        }
    } else {
        c.is_collaborative_host = None;
    }

    if c.daap_id == 0
        && c.universal_library_id.is_empty()
        && c.global_id.is_empty()
        && c.name.is_empty()
    {
        return None;
    }
    Some(c)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn atom(code: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let mut out = Vec::with_capacity(8 + payload.len());
        dmap::push_atom(&mut out, code, payload);
        out
    }

    #[test]
    fn a_synced_song_carries_the_tags_of_the_edit_form() {
        let mut song = Vec::new();
        dmap::push_atom(&mut song, b"miid", &7u32.to_be_bytes());
        dmap::push_atom(&mut song, b"minm", b"Azizam");
        dmap::push_atom(&mut song, b"asyr", &2025u16.to_be_bytes());
        dmap::push_atom(&mut song, b"astc", &13u16.to_be_bytes());
        let tags = parse_track_mlit(&song).unwrap().tags.unwrap();
        assert_eq!((tags.year, tags.track_count), (2025, 13));
        assert_eq!(tags.comment, "");
    }

    #[test]
    fn a_refused_song_does_not_cost_the_others_their_covers() {
        let mut fetch = |ids: &[u32]| {
            if ids.iter().any(|id| [3, 7].contains(id)) {
                return Err(AppleStoreError::Store("returned HTTP 500".into()));
            }
            Ok(ids.iter().map(|id| (id.to_string(), ())).collect())
        };
        let ids: Vec<u32> = (1..=8).collect();
        let mut found: Vec<_> = fetch_around_refused(&ids, &mut fetch)
            .unwrap()
            .into_keys()
            .collect();
        found.sort();
        assert_eq!(found, ["1", "2", "4", "5", "6", "8"]);
    }

    #[test]
    fn a_lost_connection_is_not_retried_song_by_song() {
        let mut requests = 0;
        let found = fetch_around_refused::<()>(&[1, 2, 3, 4], &mut |_| {
            requests += 1;
            Err(AppleStoreError::Transport("offline".into()))
        });
        assert!(found.is_err());
        assert_eq!(requests, 1);
    }

    #[test]
    fn parses_daap_items_and_deleted_ids() {
        let mut mlit = Vec::new();
        mlit.extend_from_slice(&atom(b"miid", &42u32.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"aeUL", b"i.ABC123"));
        mlit.extend_from_slice(&atom(b"aeAI", &655714856u64.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"aeSI", &1440857780u64.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"aeS2", &1440857781u64.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"minm", b"Sayang"));
        mlit.extend_from_slice(&atom(b"asar", b"Via Vallen"));
        mlit.extend_from_slice(&atom(b"asal", b"Sayang - Single"));
        mlit.extend_from_slice(&atom(b"astm", &306_000u32.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"astn", &1u16.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"asdn", &1u16.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"aels", &[2u8]));
        mlit.extend_from_slice(&atom(b"ascr", &[1u8]));

        let mlcl = atom(b"mlcl", &atom(b"mlit", &mlit));
        let mudl = atom(b"mudl", &atom(b"mlid", &99u32.to_be_bytes()));
        let mut adbs_body = Vec::new();
        adbs_body.extend_from_slice(&mlcl);
        adbs_body.extend_from_slice(&mudl);
        let adbs = atom(b"adbs", &adbs_body);

        let (items, deleted) = parse_items_response(&adbs);
        assert_eq!(items.len(), 1);
        assert_eq!(items[0].daap_id, 42);
        assert_eq!(items[0].artist_adam_id, 655714856);
        assert_eq!(items[0].adam_id, 1440857780);
        assert_eq!(items[0].effective_library_id(), "i.ABC123");
        assert_eq!(items[0].effective_catalog_id(), "1440857781");
        assert_eq!(items[0].title, "Sayang");
        assert_eq!(items[0].artist_name, "Via Vallen");
        assert_eq!(items[0].album_name, "Sayang - Single");
        assert_eq!(items[0].duration_ms, 306_000);
        assert_eq!(items[0].liked_state, 2);
        assert!(items[0].is_explicit);
        assert!(!items[0].is_music_video());
        assert_eq!(deleted, vec![99]);
    }

    #[test]
    fn reads_which_songs_are_only_in_a_playlist() {
        let song = |id: u32, flag: u8| {
            let mut mlit = atom(b"miid", &id.to_be_bytes());
            mlit.extend_from_slice(&atom(b"ajpo", &[flag]));
            atom(b"mlit", &mlit)
        };
        let body = [song(1, 0), song(2, 1)].concat();
        let (items, _) = parse_items_response(&atom(b"adbs", &atom(b"mlcl", &body)));
        let flags: Vec<bool> = items.iter().map(|t| t.is_playlist_only).collect();
        assert_eq!(flags, [false, true]);
    }

    #[test]
    fn parses_daap_containers_and_base_playlist_flag() {
        let mut base = Vec::new();
        base.extend_from_slice(&atom(b"miid", &1u32.to_be_bytes()));
        base.extend_from_slice(&atom(b"minm", b"Library"));
        base.extend_from_slice(&atom(b"abpl", &[1u8]));

        let mut pl = Vec::new();
        pl.extend_from_slice(&atom(b"miid", &7u32.to_be_bytes()));
        pl.extend_from_slice(&atom(b"aePG", b"p.nahjong"));
        pl.extend_from_slice(&atom(b"minm", b"Nahjong"));

        let mut hidden = Vec::new();
        hidden.extend_from_slice(&atom(b"miid", &8u32.to_be_bytes()));
        hidden.extend_from_slice(&atom(b"mihd", &[1u8]));

        let mut mlcl_body = Vec::new();
        mlcl_body.extend_from_slice(&atom(b"mlit", &base));
        mlcl_body.extend_from_slice(&atom(b"mlit", &pl));
        mlcl_body.extend_from_slice(&atom(b"mlit", &hidden));
        let aply = atom(b"aply", &atom(b"mlcl", &mlcl_body));

        let (containers, deleted) = parse_containers_response(&aply);
        assert!(deleted.is_empty());
        assert_eq!(containers.len(), 3);
        assert!(containers[0].is_base_playlist);
        assert!(!containers[0].is_hidden);
        assert!(!containers[1].is_base_playlist);
        assert!(!containers[1].is_hidden);
        assert_eq!(containers[1].global_id, "p.nahjong");
        assert_eq!(containers[1].name, "Nahjong");
        assert!(containers[2].is_hidden);
        assert!(containers[2].name.is_empty());
    }

    #[test]
    fn builds_adsr_items_request_payload_and_parses_pagination_token() {
        let payload = build_items_request_payload(
            "dmap.itemid,dmap.itemname",
            Some("page-2"),
            Some("'dmap.itemkind:2'"),
            Some(false),
        );
        assert_eq!(&payload[..4], b"adsr");
        let inner_len = u32::from_be_bytes(payload[4..8].try_into().unwrap()) as usize;
        assert_eq!(inner_len, payload.len() - 8);

        let atoms: Vec<([u8; 4], &[u8])> = dmap::iter_atoms(&payload[8..]).collect();
        assert_eq!(atoms.len(), 4);
        assert_eq!(&atoms[0].0, b"mpag");
        assert_eq!(atoms[0].1, b"page-2");
        assert_eq!(&atoms[1].0, b"meta");
        assert_eq!(atoms[1].1, b"dmap.itemid,dmap.itemname");
        assert_eq!(&atoms[2].0, b"mque");
        assert_eq!(atoms[2].1, b"'dmap.itemkind:2'");
        assert_eq!(&atoms[3].0, b"mhid");
        assert_eq!(atoms[3].1, &[0u8]);

        let full_url = build_items_url("https://example.test/daap", 1, 99, 500, 0);
        assert!(full_url.ends_with("/databases/1/items?session-id=99&meta=all"));
        let delta_url = build_items_url("https://example.test/daap", 1, 99, 500, 490);
        assert!(
            delta_url.ends_with(
                "/databases/1/items?session-id=99&meta=all&revision-number=500&delta=490"
            )
        );

        let mut adbs_body = Vec::new();
        adbs_body.extend_from_slice(&atom(b"mpag", b"next-cursor-token"));
        let adbs = atom(b"adbs", &adbs_body);
        let (items, deleted, token) = parse_items_response_page(&adbs);
        assert!(items.is_empty());
        assert!(deleted.is_empty());
        assert_eq!(token.as_deref(), Some("next-cursor-token"));
    }

    #[test]
    fn parses_android_mlcore_4cc_tags() {
        let mut mlit = Vec::new();
        mlit.extend_from_slice(&atom(b"miid", &182857738u32.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"ulid", b"i.REALULID99"));
        mlit.extend_from_slice(&atom(b"ajsa", &1615466793u64.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"aeAi", &1615466790u64.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"ajAi", b"l.ALBUM1"));
        mlit.extend_from_slice(&atom(b"arid", b"r.ARTIST1"));
        mlit.extend_from_slice(&atom(b"aels", &[2u8]));
        mlit.extend_from_slice(&atom(b"minm", b"Test Song"));
        let mlcl = atom(b"mlcl", &atom(b"mlit", &mlit));
        let resp = atom(b"adbs", &mlcl);
        let (tracks, _) = parse_items_response(&resp);
        assert_eq!(tracks.len(), 1);
        let t = &tracks[0];
        assert_eq!(t.universal_library_id, "i.REALULID99");
        assert_eq!(t.subscription_adam_id, 1615466793);
        assert_eq!(t.adam_id, 1615466790);
        assert_eq!(t.cloud_album_id, "l.ALBUM1");
        assert_eq!(t.cloud_artist_id, "r.ARTIST1");
        assert_eq!(t.liked_state, 2);
        assert_eq!(t.effective_library_id(), "i.REALULID99");
        assert_eq!(t.effective_catalog_id(), "1615466793");
    }

    #[test]
    fn parses_curated_subscribed_container_ajpg_and_flags() {
        let mut curated = Vec::new();
        curated.extend_from_slice(&atom(b"miid", &42u32.to_be_bytes()));
        curated.extend_from_slice(&atom(b"ajPG", b"pl.f4d106fed2bd41149aaacabb233eb5eb"));
        curated.extend_from_slice(&atom(b"ajSU", &[1u8]));

        let mut ulid_only = Vec::new();
        ulid_only.extend_from_slice(&atom(b"miid", &43u32.to_be_bytes()));
        ulid_only.extend_from_slice(&atom(b"ulid", b"p.USERPLAYLIST1"));
        ulid_only.extend_from_slice(&atom(b"minm", b"My Mix"));

        let mut published_user = Vec::new();
        published_user.extend_from_slice(&atom(b"miid", &44u32.to_be_bytes()));
        published_user.extend_from_slice(&atom(b"ulid", b"p.USERPUBLISHED"));
        published_user.extend_from_slice(&atom(b"ajPG", b"pl.u-USERPUBLISHED"));
        published_user.extend_from_slice(&atom(b"ajSH", &[1u8]));
        published_user.extend_from_slice(&atom(b"ajSU", &[0u8]));
        published_user.extend_from_slice(&atom(b"ajCO", &2u32.to_be_bytes()));
        published_user.extend_from_slice(&atom(b"minm", b"Shared Mix"));

        let mut mlcl_body = Vec::new();
        mlcl_body.extend_from_slice(&atom(b"mlit", &curated));
        mlcl_body.extend_from_slice(&atom(b"mlit", &ulid_only));
        mlcl_body.extend_from_slice(&atom(b"mlit", &published_user));
        let aply = atom(b"aply", &atom(b"mlcl", &mlcl_body));

        let (containers, _) = parse_containers_response(&aply);
        assert_eq!(containers.len(), 3);
        assert_eq!(
            containers[0].global_id,
            "pl.f4d106fed2bd41149aaacabb233eb5eb"
        );
        assert!(containers[0].universal_library_id.is_empty());
        assert!(containers[0].is_subscribed);
        assert!(!containers[0].is_curator_owned);
        assert!(!containers[0].is_collaborative);
        assert!(containers[0].name.is_empty());

        assert_eq!(containers[1].universal_library_id, "p.USERPLAYLIST1");
        assert!(containers[1].global_id.is_empty());
        assert!(!containers[1].is_subscribed);
        assert!(!containers[1].is_curator_owned);
        assert!(!containers[1].is_shared);
        assert_eq!(containers[1].name, "My Mix");

        assert_eq!(containers[2].universal_library_id, "p.USERPUBLISHED");
        assert_eq!(containers[2].global_id, "pl.u-USERPUBLISHED");
        assert!(containers[2].is_shared);
        assert!(!containers[2].is_collaborative);
        assert_eq!(containers[2].collaboration_invite_type, 2);
        assert!(!containers[2].is_subscribed);
        assert!(!containers[2].is_curator_owned);
        assert_eq!(containers[2].name, "Shared Mix");
    }

    #[test]
    fn reads_the_play_counts_and_file_details_of_an_export() {
        let mut song = atom(b"miid", &7u32.to_be_bytes());
        for (tag, value) in [
            (b"aspc", 3u32),
            (b"aspl", 1_724_587_286),
            (b"askp", 2),
            (b"askd", 1_724_587_300),
            (b"asbr", 256),
            (b"assr", 44_100),
            (b"assz", 6_792_565),
            (b"asdr", (-157_737_600i32) as u32),
        ] {
            song.extend(atom(tag, &value.to_be_bytes()));
        }
        song.extend(atom(b"aeCM", &[8]));
        song.extend(atom(b"asfm", b"m4a"));
        let (tracks, _) = parse_items_response(&atom(b"mlcl", &atom(b"mlit", &song)));
        assert_eq!(
            tracks,
            [DaapTrack {
                daap_id: 7,
                play_count: 3,
                last_played_unix: 1_724_587_286,
                skip_count: 2,
                last_skipped_unix: 1_724_587_300,
                bit_rate: 256,
                sample_rate: 44_100,
                size_bytes: 6_792_565,
                file_format: "m4a".into(),
                cloud_match: 8,
                release_date_unix: -157_737_600,
                ..Default::default()
            }]
        );
    }

    #[test]
    fn songs_of_a_subscribed_playlist_come_from_beside_it() {
        let listed = |id: u64| atom(b"mlit", &atom(b"aeAi", &id.to_be_bytes()));
        let song = [listed(5)[8..].to_vec(), atom(b"minm", b"Mad City")].concat();
        let playlist = [
            atom(b"miid", &70u32.to_be_bytes()),
            atom(b"apso", &atom(b"mlcl", &[listed(5), listed(6)].concat())),
        ];
        let songs = atom(b"adbs", &atom(b"mlcl", &atom(b"mlit", &song)));
        let lists = atom(b"aply", &atom(b"mlcl", &atom(b"mlit", &playlist.concat())));
        let body = atom(b"ajsR", &[songs, lists].concat());

        let mut playlists: Vec<_> = parse_subscribed_containers_response(&body)
            .into_iter()
            .map(|p| p.container)
            .filter(|p| p.daap_id == 70)
            .collect();
        fill_subscribed_songs(&mut playlists, &parse_subscribed_songs(&body));
        let titles: Vec<_> = playlists[0].item_tracks.iter().map(|t| &t.title).collect();
        assert_eq!(titles, ["Mad City", ""]);
    }

    #[test]
    fn builds_ajsc_subscribed_containers_payload_and_parses_ajsr_response() {
        let payload = build_subscribed_containers_payload(777, &[101, 202, 0]);
        assert_eq!(&payload[..4], b"ajsC");
        let ajsc_body = &payload[8..];
        let atoms: Vec<([u8; 4], &[u8])> = dmap::iter_atoms(ajsc_body).collect();
        assert_eq!(atoms.len(), 3);
        assert_eq!(&atoms[0].0, b"musr");
        assert_eq!(dmap::decode_uint(atoms[0].1), Some(777));
        assert_eq!(&atoms[1].0, b"mikd");
        assert_eq!(dmap::decode_uint(atoms[1].1), Some(1));
        assert_eq!(&atoms[2].0, b"mida");
        let ids: Vec<u32> = dmap::iter_atoms(atoms[2].1)
            .filter(|(t, _)| t == b"miid")
            .filter_map(|(_, v)| dmap::decode_uint(v).map(|n| n as u32))
            .collect();
        assert_eq!(ids, vec![101, 202]);

        let mut t1 = Vec::new();
        t1.extend_from_slice(&atom(b"aeAi", &1440857780u64.to_be_bytes()));
        let mut t2 = Vec::new();
        t2.extend_from_slice(&atom(b"aeAi", &1440857781u64.to_be_bytes()));
        let mut tracks_mlcl = Vec::new();
        tracks_mlcl.extend_from_slice(&atom(b"mlit", &t1));
        tracks_mlcl.extend_from_slice(&atom(b"mlit", &t2));
        let apsn = atom(b"apsn", &atom(b"mlcl", &tracks_mlcl));

        let mut pl_mlit = Vec::new();
        pl_mlit.extend_from_slice(&atom(b"miid", &101u32.to_be_bytes()));
        pl_mlit.extend_from_slice(&atom(b"ajPG", b"pl.u-friend123"));
        pl_mlit.extend_from_slice(&atom(b"minm", b"Friend Roadtrip"));
        pl_mlit.extend_from_slice(&atom(b"aeds", b"Shared with friends"));
        pl_mlit.extend_from_slice(&atom(b"ajSU", &[1u8]));
        pl_mlit.extend_from_slice(&apsn);

        let ajsr = atom(
            b"ajsR",
            &atom(b"aply", &atom(b"mlcl", &atom(b"mlit", &pl_mlit))),
        );
        let parsed = parse_subscribed_containers_response(&ajsr);
        assert_eq!(parsed.len(), 1);
        assert_eq!(parsed[0].container.daap_id, 101);
        assert_eq!(parsed[0].container.global_id, "pl.u-friend123");
        assert_eq!(parsed[0].container.name, "Friend Roadtrip");
        assert_eq!(parsed[0].container.description, "Shared with friends");
        assert!(parsed[0].container.is_subscribed);
        assert_eq!(parsed[0].tracks.len(), 2);
        assert_eq!(parsed[0].tracks[0].effective_catalog_id(), "1440857780");
        assert_eq!(parsed[0].tracks[1].effective_catalog_id(), "1440857781");

        let mut stubs = vec![DaapContainer {
            daap_id: 101,
            global_id: "pl.u-friend123".into(),
            is_subscribed: true,
            ..Default::default()
        }];
        merge_subscribed_containers(&mut stubs, &parsed);
        assert_eq!(stubs[0].name, "Friend Roadtrip");
        assert_eq!(stubs[0].description, "Shared with friends");
    }

    #[test]
    fn containers_url_omits_delta_on_full_sync_and_filters_smart_genius() {
        let full = build_containers_url("https://example.test/daap", 1, 99, 500, 0, "all", true);
        assert_eq!(
            full,
            "https://example.test/daap/databases/1/containers?session-id=99&meta=all&supportedFeatures=1"
        );
        let delta = build_containers_url("https://example.test/daap", 1, 99, 500, 490, "all", true);
        assert_eq!(
            delta,
            "https://example.test/daap/databases/1/containers?session-id=99&meta=all&supportedFeatures=1&revision-number=500&delta=490"
        );

        let mut smart = Vec::new();
        smart.extend_from_slice(&atom(b"miid", &50u32.to_be_bytes()));
        smart.extend_from_slice(&atom(b"minm", b"Recently Played"));
        smart.extend_from_slice(&atom(b"aeSP", &[1u8]));

        let mut fav = Vec::new();
        fav.extend_from_slice(&atom(b"miid", &51u32.to_be_bytes()));
        fav.extend_from_slice(&atom(b"minm", b"Favourite Songs"));
        fav.extend_from_slice(&atom(b"aeSP", &[1u8]));

        let mut genius = Vec::new();
        genius.extend_from_slice(&atom(b"miid", &52u32.to_be_bytes()));
        genius.extend_from_slice(&atom(b"minm", b"Genius Mix 1"));
        genius.extend_from_slice(&atom(b"aePK", &5u32.to_be_bytes()));

        let mut folder = Vec::new();
        folder.extend_from_slice(&atom(b"miid", &53u32.to_be_bytes()));
        folder.extend_from_slice(&atom(b"minm", b"Work"));
        folder.extend_from_slice(&atom(b"aeFP", &[1u8]));
        folder.extend_from_slice(&atom(b"aeSP", &[1u8]));

        let mut mlcl = Vec::new();
        mlcl.extend_from_slice(&atom(b"mlit", &smart));
        mlcl.extend_from_slice(&atom(b"mlit", &fav));
        mlcl.extend_from_slice(&atom(b"mlit", &genius));
        mlcl.extend_from_slice(&atom(b"mlit", &folder));
        let aply = atom(b"aply", &atom(b"mlcl", &mlcl));

        let (containers, _) = parse_containers_response(&aply);
        assert_eq!(containers.len(), 4);
        assert!(containers[0].is_system_or_smart());
        assert!(!containers[1].is_system_or_smart());
        assert!(containers[1].is_favorite_songs());
        assert!(containers[2].is_system_or_smart());
        assert!(containers[2].is_genius);
        assert!(!containers[3].is_system_or_smart());
        assert!(containers[3].is_folder);
    }

    #[test]
    fn parses_inline_playlistsongs_albums_artists_pins_and_artwork() {
        let mut song1 = Vec::new();
        song1.extend_from_slice(&atom(b"miid", &501u32.to_be_bytes()));
        song1.extend_from_slice(&atom(b"aeAi", &1440857780u64.to_be_bytes()));
        let apso = atom(b"apso", &atom(b"mlcl", &atom(b"mlit", &song1)));
        let mut pl = Vec::new();
        pl.extend_from_slice(&atom(b"miid", &77u32.to_be_bytes()));
        pl.extend_from_slice(&atom(b"ulid", b"p.INLINE1"));
        pl.extend_from_slice(&atom(b"minm", b"Inline Tracks"));
        pl.extend_from_slice(&atom(b"ajPE", &[1u8]));
        pl.extend_from_slice(&apso);
        let aply = atom(b"aply", &atom(b"mlcl", &atom(b"mlit", &pl)));
        let (containers, _) = parse_containers_response(&aply);
        assert_eq!(containers.len(), 1);
        assert_eq!(containers[0].is_editable, Some(true));
        assert_eq!(containers[0].item_tracks.len(), 1);
        assert_eq!(containers[0].item_tracks[0].daap_id, 501);
        assert_eq!(containers[0].item_tracks[0].adam_id, 1440857780);

        let albums_url = build_groups_url(
            "https://example.test/daap",
            1,
            9,
            "albums",
            50,
            40,
            Some("tok1"),
        );
        assert_eq!(
            albums_url,
            "https://example.test/daap/databases/1/groups?session-id=9&meta=all&groupType=albums&dmap.paginationtoken=tok1&revision-number=50&delta=40"
        );
        let mut alb_mlit = Vec::new();
        alb_mlit.extend_from_slice(&atom(b"miid", &11u32.to_be_bytes()));
        alb_mlit.extend_from_slice(&atom(b"ajAi", b"l.ALB99"));
        alb_mlit.extend_from_slice(&atom(b"minm", b"Discovery"));
        alb_mlit.extend_from_slice(&atom(b"asaa", b"Daft Punk"));
        alb_mlit.extend_from_slice(&atom(b"aels", &[2u8]));
        let mut agal_body = atom(b"mlcl", &atom(b"mlit", &alb_mlit));
        agal_body.extend_from_slice(&atom(b"mudk", &atom(b"ajAi", b"l.OLD1")));
        let (albums, del_albs) = parse_albums_response(&atom(b"agal", &agal_body));
        assert_eq!(albums.len(), 1);
        assert_eq!(albums[0].cloud_album_id, "l.ALB99");
        assert_eq!(albums[0].liked_state, 2);
        assert_eq!(del_albs, vec!["l.OLD1"]);

        let mut art_mlit = Vec::new();
        art_mlit.extend_from_slice(&atom(b"miid", &22u32.to_be_bytes()));
        art_mlit.extend_from_slice(&atom(b"arid", b"r.ART77"));
        art_mlit.extend_from_slice(&atom(b"minm", b"Daft Punk"));
        art_mlit.extend_from_slice(&atom(b"aels", &[2u8]));
        let (artists, _) =
            parse_artists_response(&atom(b"agar", &atom(b"mlcl", &atom(b"mlit", &art_mlit))));
        assert_eq!(artists.len(), 1);
        assert_eq!(artists[0].cloud_artist_id, "r.ART77");
        assert_eq!(artists[0].liked_state, 2);

        let pins_req = build_pins_payload(50, 0);
        assert_eq!(&pins_req[..4], b"ajng");
        let mut pin_mlit = Vec::new();
        pin_mlit.extend_from_slice(&atom(b"miid", &33u32.to_be_bytes()));
        pin_mlit.extend_from_slice(&atom(b"mikd", &[2u8]));
        pin_mlit.extend_from_slice(&atom(b"ajPG", b"pl.u-PINNED"));
        pin_mlit.extend_from_slice(&atom(b"ajlo", b"UUID-1"));
        let pins = parse_pins_response(&atom(b"ajnr", &atom(b"mlcl", &atom(b"mlit", &pin_mlit))));
        assert_eq!(pins.len(), 1);
        assert_eq!(pins[0].playlist_global_id, "pl.u-PINNED");
        assert_eq!(pins[0].location_uuid, "UUID-1");

        let art_req = build_artwork_info_payload(2, &[33], &["l.ALB99".into()]);
        assert_eq!(&art_req[..4], b"aeBA");
        let mut mdcl = Vec::new();
        mdcl.extend_from_slice(&atom(b"mdky", b"artwork_url"));
        mdcl.extend_from_slice(&atom(b"mdvl", b"https://example.test/art.jpg"));
        let mut aw_mlit = Vec::new();
        aw_mlit.extend_from_slice(&atom(b"ajAi", b"l.ALB99"));
        aw_mlit.extend_from_slice(&atom(b"mdcl", &mdcl));
        let aw = parse_artwork_response(&atom(b"aeBR", &atom(b"mlcl", &atom(b"mlit", &aw_mlit))));
        assert_eq!(
            aw.get("l.ALB99")
                .and_then(|m| m.get("artwork_url"))
                .map(String::as_str),
            Some("https://example.test/art.jpg")
        );
    }

    #[test]
    fn parses_playlist_description_collaboration_and_custom_artwork_metadata() {
        let mut pl = Vec::new();
        pl.extend_from_slice(&atom(b"miid", &88u32.to_be_bytes()));
        pl.extend_from_slice(&atom(b"ulid", b"p.NAHJONG"));
        pl.extend_from_slice(&atom(b"minm", b"Nahjong"));
        pl.extend_from_slice(&atom(b"aepd", b"nnn"));
        pl.extend_from_slice(&atom(b"ajCe", &[1u8]));
        pl.extend_from_slice(&atom(
            b"ajAR",
            br#"{"version":1,"colorInfo":{"color1":"1a2b3c"}}"#,
        ));

        let mut pl2 = Vec::new();
        pl2.extend_from_slice(&atom(b"miid", &89u32.to_be_bytes()));
        pl2.extend_from_slice(&atom(b"ulid", b"p.ADUH"));
        pl2.extend_from_slice(&atom(b"minm", b"aduh"));
        pl2.extend_from_slice(&atom(b"aepd", b"collab desc"));
        pl2.extend_from_slice(&atom(b"ajCi", b"https://example.test/collab/123"));

        let mut mlcl = Vec::new();
        mlcl.extend_from_slice(&atom(b"mlit", &pl));
        mlcl.extend_from_slice(&atom(b"mlit", &pl2));
        let aply = atom(b"aply", &atom(b"mlcl", &mlcl));

        let (containers, _) = parse_containers_response(&aply);
        assert_eq!(containers.len(), 2);
        assert_eq!(containers[0].description, "nnn");
        assert!(containers[0].is_collaborative);
        assert_eq!(containers[0].bg_color, "#1a2b3c");
        assert_eq!(containers[1].description, "collab desc");
        assert!(!containers[1].is_collaborative);
        assert_eq!(
            containers[1].collaboration_invite_url,
            "https://example.test/collab/123"
        );

        let mut aw_mlit = Vec::new();
        aw_mlit.extend_from_slice(&atom(b"miid", &88u32.to_be_bytes()));
        aw_mlit.extend_from_slice(&atom(b"aeAU", b"https://example.test/custom.jpg"));
        let mut bg_mdcl = Vec::new();
        bg_mdcl.extend_from_slice(&atom(b"mdky", b"bgColor"));
        bg_mdcl.extend_from_slice(&atom(b"mdvl", b"223344"));
        aw_mlit.extend_from_slice(&atom(b"mdcl", &bg_mdcl));
        let aw = parse_artwork_response(&atom(b"aeBR", &atom(b"mlcl", &atom(b"mlit", &aw_mlit))));
        let entries = aw.get("88").expect("playlist artwork entry by miid");
        let (url, bg) = extract_artwork_url_and_bg(entries);
        assert_eq!(url, "https://example.test/custom.jpg");
        assert_eq!(bg, "#223344");

        let mut mixed = HashMap::new();
        mixed.insert(
            "a_video_preview".into(),
            "http://example.test/us/r30/HLSMusic211/v4/clip/P1528538218_default.m3u8".into(),
        );
        mixed.insert(
            "z_cover".into(),
            "https://example.test/image/thumb/gen/{w}x{h}AM.PDCXT09.{f}?vkey=1".into(),
        );
        let (filtered_url, _) = extract_artwork_url_and_bg(&mixed);
        assert_eq!(
            filtered_url,
            "https://example.test/image/thumb/gen/{w}x{h}AM.PDCXT09.{f}?vkey=1"
        );

        let mut video_only = HashMap::new();
        video_only.insert(
            "artwork_url".into(),
            "http://example.test/us/r30/HLSMusic211/v4/clip/P1528538218_default.m3u8".into(),
        );
        let (empty_url, _) = extract_artwork_url_and_bg(&video_only);
        assert!(empty_url.is_empty());
    }

    #[test]
    fn detects_music_videos_via_aemk_bits_and_aehv() {
        let mv_bit32 = DaapTrack {
            extended_media_kind: 32,
            ..Default::default()
        };
        assert!(mv_bit32.is_music_video());

        let mv_bit2048 = DaapTrack {
            extended_media_kind: 2048,
            ..Default::default()
        };
        assert!(mv_bit2048.is_music_video());

        let mv_aehv = DaapTrack {
            has_video: true,
            extended_media_kind: 1,
            ..Default::default()
        };
        assert!(mv_aehv.is_music_video());

        let movie = DaapTrack {
            has_video: true,
            extended_media_kind: 2,
            ..Default::default()
        };
        assert!(!movie.is_music_video());

        let tv_show = DaapTrack {
            has_video: true,
            extended_media_kind: 64,
            ..Default::default()
        };
        assert!(!tv_show.is_music_video());
    }

    #[test]
    fn parses_android_ajce_ajcs_and_ajpo_collaborative_host_flags() {
        let mut host_payload = Vec::new();
        host_payload.extend_from_slice(&atom(b"miid", &42u32.to_be_bytes()));
        host_payload.extend_from_slice(&atom(b"ajCe", &[1u8]));
        host_payload.extend_from_slice(&atom(b"ajCs", &[4u8]));
        let host = parse_container_mlit(&host_payload).expect("host container");
        assert!(host.is_collaborative);
        assert_eq!(host.collaborator_status, 4);
        assert_eq!(host.is_collaborative_host, Some(true));

        let mut guest_payload = Vec::new();
        guest_payload.extend_from_slice(&atom(b"miid", &43u32.to_be_bytes()));
        guest_payload.extend_from_slice(&atom(b"ajCe", &[1u8]));
        guest_payload.extend_from_slice(&atom(b"ajCs", &[3u8]));
        let guest = parse_container_mlit(&guest_payload).expect("guest container");
        assert!(guest.is_collaborative);
        assert_eq!(guest.collaborator_status, 3);
        assert_eq!(guest.is_collaborative_host, Some(false));

        let mut owner_host_payload = Vec::new();
        owner_host_payload.extend_from_slice(&atom(b"miid", &44u32.to_be_bytes()));
        owner_host_payload.extend_from_slice(&atom(b"ajCe", &[1u8]));
        owner_host_payload.extend_from_slice(&atom(b"ajPO", &[1u8]));
        let owner_host = parse_container_mlit(&owner_host_payload).expect("owner host container");
        assert!(owner_host.is_collaborative);
        assert_eq!(owner_host.is_owner, Some(true));
        assert_eq!(owner_host.is_collaborative_host, Some(true));

        let mut non_collab_payload = Vec::new();
        non_collab_payload.extend_from_slice(&atom(b"miid", &45u32.to_be_bytes()));
        non_collab_payload.extend_from_slice(&atom(b"ajCO", &[1u8]));
        non_collab_payload.extend_from_slice(&atom(b"ajPO", &[1u8]));
        let non_collab = parse_container_mlit(&non_collab_payload).expect("non-collab container");
        assert!(!non_collab.is_collaborative);
        assert_eq!(non_collab.collaboration_invite_type, 1);
        assert_eq!(non_collab.is_collaborative_host, None);
    }

    #[test]
    fn parses_android_aemk_lowercase_and_native_daap_collaboration() {
        let mut mv_mlit = Vec::new();
        mv_mlit.extend_from_slice(&atom(b"miid", &700u32.to_be_bytes()));
        mv_mlit.extend_from_slice(&atom(b"minm", b"My Music Video"));
        mv_mlit.extend_from_slice(&atom(b"aeMk", &32u32.to_be_bytes()));
        let (tracks, _) =
            parse_items_response(&atom(b"adbs", &atom(b"mlcl", &atom(b"mlit", &mv_mlit))));
        assert_eq!(tracks.len(), 1);
        assert_eq!(tracks[0].extended_media_kind, 32);
        assert!(tracks[0].is_music_video());

        let mut host_spro = Vec::new();
        host_spro.extend_from_slice(&atom(b"spid", b"@host1"));
        host_spro.extend_from_slice(&atom(b"spna", b"Host User"));
        host_spro.extend_from_slice(&atom(b"spha", b"hosthandle"));
        host_spro.extend_from_slice(&atom(b"sppu", b"https://example.test/host.jpg"));
        host_spro.extend_from_slice(&atom(b"spil", &[0u8]));
        let mut host_entry = Vec::new();
        host_entry.extend_from_slice(&atom(b"spro", &host_spro));
        host_entry.extend_from_slice(&atom(b"ajRc", &[1u8]));

        let mut guest_spro = Vec::new();
        guest_spro.extend_from_slice(&atom(b"spid", b"@guest1"));
        guest_spro.extend_from_slice(&atom(b"spna", b"Guest User"));
        guest_spro.extend_from_slice(&atom(b"spha", b"guesthandle"));
        guest_spro.extend_from_slice(&atom(b"spil", &[1u8]));
        let mut guest_entry = Vec::new();
        guest_entry.extend_from_slice(&atom(b"spro", &guest_spro));
        guest_entry.extend_from_slice(&atom(b"ajRc", &[2u8]));

        let mut active_mlcl = Vec::new();
        active_mlcl.extend_from_slice(&atom(b"mlit", &host_entry));
        active_mlcl.extend_from_slice(&atom(b"mlit", &guest_entry));
        let ajal = atom(b"ajAl", &atom(b"mlcl", &active_mlcl));

        let mut pending_spro = Vec::new();
        pending_spro.extend_from_slice(&atom(b"spid", b"@pending1"));
        pending_spro.extend_from_slice(&atom(b"spna", b"Pending User"));
        let ajpl = atom(
            b"ajPl",
            &atom(b"mlcl", &atom(b"mlit", &atom(b"spro", &pending_spro))),
        );

        let mut track_mlit = Vec::new();
        track_mlit.extend_from_slice(&atom(b"miid", &800u32.to_be_bytes()));
        track_mlit.extend_from_slice(&atom(b"minm", b"Collab Song"));
        track_mlit.extend_from_slice(&atom(
            b"spli",
            &atom(b"mlcl", &atom(b"mlit", &atom(b"spro", &host_spro))),
        ));
        let mut react_mlit = Vec::new();
        react_mlit.extend_from_slice(&atom(b"spid", b"@guest1"));
        react_mlit.extend_from_slice(&atom(b"ajRU", "🔥".as_bytes()));
        track_mlit.extend_from_slice(&atom(b"ajcR", &atom(b"mlcl", &atom(b"mlit", &react_mlit))));
        let apso = atom(b"apso", &atom(b"mlcl", &atom(b"mlit", &track_mlit)));

        let mut pl = Vec::new();
        pl.extend_from_slice(&atom(b"miid", &91u32.to_be_bytes()));
        pl.extend_from_slice(&atom(b"minm", b"aduh"));
        pl.extend_from_slice(&atom(b"ajCe", &[1u8]));
        pl.extend_from_slice(&atom(b"ajCO", &[2u8]));
        pl.extend_from_slice(&atom(b"ajCi", b"https://example.test/collab/invite"));
        pl.extend_from_slice(&atom(b"ajCx", &1799999999u64.to_be_bytes()));
        pl.extend_from_slice(&ajal);
        pl.extend_from_slice(&ajpl);
        pl.extend_from_slice(&apso);

        let c = parse_container_mlit(&pl).expect("collab container");
        assert!(c.is_collaborative);
        assert_eq!(c.is_collaborative_host, Some(false));
        assert_eq!(c.collaboration_invite_type, 2);
        assert_eq!(
            c.collaboration_invite_url,
            "https://example.test/collab/invite"
        );
        assert_eq!(c.collaboration_invite_expiration, 1799999999);
        assert_eq!(c.collaborators.len(), 3);
        assert!(c.collaborators[0].is_host());
        assert_eq!(c.collaborators[0].name, "Host User");
        assert_eq!(
            c.collaborators[0].artwork_url,
            "https://example.test/host.jpg"
        );
        assert!(!c.collaborators[1].is_host());
        assert!(c.collaborators[1].is_current_user);
        assert!(c.collaborators[2].is_pending);
        assert_eq!(c.collaborators[2].name, "Pending User");
        assert_eq!(c.item_tracks.len(), 1);
        assert_eq!(c.item_tracks[0].contributor_id, "@host1");
        assert_eq!(c.item_tracks[0].contributor_name, "Host User");
        assert_eq!(c.item_tracks[0].contributor_handle, "hosthandle");
        assert_eq!(c.item_tracks[0].reactions, vec!["🔥"]);
    }

    #[test]
    fn parses_mlck_wrapped_artwork_entries_and_mavl_availability() {
        let mut mdcl_template = Vec::new();
        mdcl_template.extend_from_slice(&atom(b"mdky", b"template-url"));
        mdcl_template.extend_from_slice(&atom(
            b"mdvl",
            b"https://example.test/image/thumb/Music/{w}x{h}bb.{f}",
        ));
        let mut mdcl_full = Vec::new();
        mdcl_full.extend_from_slice(&atom(b"mdky", b"full-url"));
        mdcl_full.extend_from_slice(&atom(
            b"mdvl",
            b"https://example.test/image/thumb/Music/600x600bb.jpg",
        ));
        let mut mlck_body = Vec::new();
        mlck_body.extend_from_slice(&atom(b"mdcl", &mdcl_template));
        mlck_body.extend_from_slice(&atom(b"mdcl", &mdcl_full));

        let mut aw_mlit = Vec::new();
        aw_mlit.extend_from_slice(&atom(b"miid", &501u32.to_be_bytes()));
        aw_mlit.extend_from_slice(&atom(b"mlck", &mlck_body));
        let resp = atom(b"aeBR", &atom(b"mlcl", &atom(b"mlit", &aw_mlit)));

        let parsed = parse_artwork_response(&resp);
        let entries = parsed.get("501").expect("mlck-wrapped artwork entry");
        let (url, _) = extract_artwork_url_and_bg(entries);
        assert_eq!(url, "https://example.test/image/thumb/Music/{w}x{h}bb.{f}");

        let mut avail_mlit = Vec::new();
        avail_mlit.extend_from_slice(&atom(b"miid", &10u32.to_be_bytes()));
        avail_mlit.extend_from_slice(&atom(b"mavl", &[1u8]));
        avail_mlit.extend_from_slice(&atom(b"minm", b"Manshola"));

        let mut delisted_mlit = Vec::new();
        delisted_mlit.extend_from_slice(&atom(b"miid", &11u32.to_be_bytes()));
        delisted_mlit.extend_from_slice(&atom(b"mavl", &[0u8]));
        delisted_mlit.extend_from_slice(&atom(b"minm", b"Belajar Bahasa"));

        let mut items_mlcl = Vec::new();
        items_mlcl.extend_from_slice(&atom(b"mlit", &avail_mlit));
        items_mlcl.extend_from_slice(&atom(b"mlit", &delisted_mlit));
        let (tracks, _) = parse_items_response(&atom(b"adbs", &atom(b"mlcl", &items_mlcl)));
        assert_eq!(tracks.len(), 2);
        assert_eq!(tracks[0].item_available, Some(true));
        assert_eq!(tracks[1].item_available, Some(false));
    }

    #[test]
    fn daap_meta_requests_itemdateadded_and_parses_meia_timestamps() {
        for meta in [
            DAAP_ITEMS_META,
            DAAP_ITEMS_META_MINIMAL,
            DAAP_CONTAINERS_META_FALLBACK,
        ] {
            assert!(meta.contains("dmap.itemdateadded"));
            assert!(!meta.contains("daap.songdateadded"));
        }

        let mut mlit_meia = Vec::new();
        mlit_meia.extend_from_slice(&atom(b"miid", &1u32.to_be_bytes()));
        mlit_meia.extend_from_slice(&atom(b"minm", b"Newest"));
        mlit_meia.extend_from_slice(&atom(b"meia", &1_766_000_000u32.to_be_bytes()));
        mlit_meia.extend_from_slice(&atom(b"asdm", &1_765_000_000u32.to_be_bytes()));

        let mut mlit_asdm = Vec::new();
        mlit_asdm.extend_from_slice(&atom(b"miid", &2u32.to_be_bytes()));
        mlit_asdm.extend_from_slice(&atom(b"minm", b"Fallback"));
        mlit_asdm.extend_from_slice(&atom(b"asdm", &1_764_000_000u32.to_be_bytes()));

        let mut mlcl = Vec::new();
        mlcl.extend_from_slice(&atom(b"mlit", &mlit_meia));
        mlcl.extend_from_slice(&atom(b"mlit", &mlit_asdm));
        let (tracks, _) = parse_items_response(&atom(b"adbs", &atom(b"mlcl", &mlcl)));
        assert_eq!(tracks.len(), 2);
        assert_eq!(tracks[0].date_added_unix, 1_766_000_000);
        assert_eq!(tracks[1].date_added_unix, 1_764_000_000);

        let mut alb_mlit = Vec::new();
        alb_mlit.extend_from_slice(&atom(b"miid", &10u32.to_be_bytes()));
        alb_mlit.extend_from_slice(&atom(b"ajAi", b"l.ALB1"));
        alb_mlit.extend_from_slice(&atom(b"meia", &1_767_000_000u32.to_be_bytes()));
        let (albums, _) =
            parse_albums_response(&atom(b"agal", &atom(b"mlcl", &atom(b"mlit", &alb_mlit))));
        assert_eq!(albums.len(), 1);
        assert_eq!(albums[0].date_added_unix, 1_767_000_000);

        let mut pl_meia = Vec::new();
        pl_meia.extend_from_slice(&atom(b"miid", &20u32.to_be_bytes()));
        pl_meia.extend_from_slice(&atom(b"minm", b"Playlist A"));
        pl_meia.extend_from_slice(&atom(b"meia", &1_768_000_000u32.to_be_bytes()));
        pl_meia.extend_from_slice(&atom(b"ajLU", &1_767_500_000u32.to_be_bytes()));

        let mut pl_ajlu = Vec::new();
        pl_ajlu.extend_from_slice(&atom(b"miid", &21u32.to_be_bytes()));
        pl_ajlu.extend_from_slice(&atom(b"minm", b"Playlist B"));
        pl_ajlu.extend_from_slice(&atom(b"ajLU", &1_767_000_000u32.to_be_bytes()));

        let mut pl_mlcl = Vec::new();
        pl_mlcl.extend_from_slice(&atom(b"mlit", &pl_meia));
        pl_mlcl.extend_from_slice(&atom(b"mlit", &pl_ajlu));
        let (containers, _) = parse_containers_response(&atom(b"aply", &atom(b"mlcl", &pl_mlcl)));
        assert_eq!(containers.len(), 2);
        assert_eq!(containers[0].date_added_unix, 1_768_000_000);
        assert_eq!(containers[1].date_added_unix, 1_767_000_000);
    }

    #[test]
    fn extract_bg_color_from_recipe_prefers_color4_over_color1() {
        let recipe = r#"{"colorInfo":{"color1":"112233","color4":"aabbcc"}}"#;
        assert_eq!(extract_bg_color_from_recipe(recipe), "#aabbcc");

        let fallback = r#"{"colorInfo":{"color1":"112233"}}"#;
        assert_eq!(extract_bg_color_from_recipe(fallback), "#112233");
    }

    #[test]
    fn parses_ajav_variants_over_ajar_and_ajac_track_colors() {
        let variants = br#"{"artworkContentMap":{"static-square":{"joeColor":{"bgColor":"012345","textColor1":"ffffff"}}}}"#;
        let recipe = br#"{"colorInfo":{"color4":"abcdef"}}"#;

        let mut pl_ajar_first = Vec::new();
        pl_ajar_first.extend_from_slice(&atom(b"miid", &101u32.to_be_bytes()));
        pl_ajar_first.extend_from_slice(&atom(b"minm", b"Recipe First"));
        pl_ajar_first.extend_from_slice(&atom(b"ajAR", recipe));
        pl_ajar_first.extend_from_slice(&atom(b"ajAv", variants));

        let mut pl_ajav_first = Vec::new();
        pl_ajav_first.extend_from_slice(&atom(b"miid", &102u32.to_be_bytes()));
        pl_ajav_first.extend_from_slice(&atom(b"minm", b"Variants First"));
        pl_ajav_first.extend_from_slice(&atom(b"ajAv", variants));
        pl_ajav_first.extend_from_slice(&atom(b"ajAR", recipe));

        let mut mlcl = Vec::new();
        mlcl.extend_from_slice(&atom(b"mlit", &pl_ajar_first));
        mlcl.extend_from_slice(&atom(b"mlit", &pl_ajav_first));
        let (containers, _) = parse_containers_response(&atom(b"aply", &atom(b"mlcl", &mlcl)));
        assert_eq!(containers.len(), 2);
        assert_eq!(containers[0].bg_color, "#012345");
        assert_eq!(containers[1].bg_color, "#012345");

        let mut alb_mlit = Vec::new();
        alb_mlit.extend_from_slice(&atom(b"miid", &201u32.to_be_bytes()));
        alb_mlit.extend_from_slice(&atom(b"ajAi", b"l.ALB_VAR"));
        alb_mlit.extend_from_slice(&atom(b"ajAv", variants));
        let (albums, _) =
            parse_albums_response(&atom(b"agal", &atom(b"mlcl", &atom(b"mlit", &alb_mlit))));
        assert_eq!(albums.len(), 1);
        assert_eq!(albums[0].bg_color, "#012345");

        let mut mdcl = Vec::new();
        mdcl.extend_from_slice(&atom(b"mdvl", b"102030"));
        mdcl.extend_from_slice(&atom(b"mdvl", b"f0e0d0"));
        let mut track_mlit = Vec::new();
        track_mlit.extend_from_slice(&atom(b"miid", &301u32.to_be_bytes()));
        track_mlit.extend_from_slice(&atom(b"minm", b"Colored Track"));
        track_mlit.extend_from_slice(&atom(b"ajAC", &atom(b"mdcl", &mdcl)));
        let (tracks, _) =
            parse_items_response(&atom(b"adbs", &atom(b"mlcl", &atom(b"mlit", &track_mlit))));
        assert_eq!(tracks.len(), 1);
        assert_eq!(tracks[0].artwork_colors, vec!["#102030", "#f0e0d0"]);
    }
}
