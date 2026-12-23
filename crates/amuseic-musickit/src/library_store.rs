use amuseic_core::artwork::signed_artwork_expiry_unix;
use amuseic_core::library_search::{LibraryQuery, SEARCH_RESULT_LIMIT};
use amuseic_core::lockup_list::LockupList;
use amuseic_core::models::{LockupItem, PageData, ShelfSection, TrackItem};
use amuseic_core::song_list::{Song, SongList, SongListBuilder};
use serde::{Deserialize, Serialize};
use std::borrow::Cow;
use std::collections::{HashMap, HashSet};
use std::io::Write;
use std::path::{Path, PathBuf};
use std::sync::{Arc, RwLock};
use std::time::{SystemTime, UNIX_EPOCH};

pub const LIBRARY_STORE_VERSION: u32 = 2;
pub const DAAP_CONTAINER_SCHEMA_VERSION: u32 = 12;
pub const DETAIL_STORE_VERSION: u32 = 9;
pub const FULL_RECONCILE_TTL_SECS: u64 = 24 * 3600;
pub const RECENTLY_ADDED_PROBE_LIMIT: usize = 15;
/// Longer than the periodic sync interval, so covers are renewed before they expire.
const ARTWORK_RENEWAL_MARGIN_SECS: u64 = 3600;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum LibraryCollection {
    Playlists,
    MadeForYou,
    RecentlyAdded,
    Albums,
    Artists,
    Songs,
    MusicVideos,
}

impl LibraryCollection {
    pub const ALL: [LibraryCollection; 7] = [
        LibraryCollection::Playlists,
        LibraryCollection::MadeForYou,
        LibraryCollection::RecentlyAdded,
        LibraryCollection::Albums,
        LibraryCollection::Artists,
        LibraryCollection::Songs,
        LibraryCollection::MusicVideos,
    ];

    pub fn stage_key(self) -> &'static str {
        match self {
            Self::Playlists => "playlists",
            Self::MadeForYou => "made_for_you",
            Self::RecentlyAdded => "recently_added",
            Self::Albums => "albums",
            Self::Artists => "artists",
            Self::Songs => "songs",
            Self::MusicVideos => "music_videos",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
pub enum LibraryDetailKind {
    Album,
    Artist,
    Playlist,
    PlaylistFolder,
}

impl LibraryDetailKind {
    pub fn file_prefix(self) -> &'static str {
        match self {
            Self::Album => "album",
            Self::Artist => "artist",
            Self::Playlist => "playlist",
            Self::PlaylistFolder => "folder",
        }
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct LibrarySyncMeta {
    pub version: u32,
    pub lang: String,
    pub last_full_sync_unix: u64,
    pub last_probe_unix: u64,
    pub songs_total: Option<u64>,
    pub albums_total: Option<u64>,
    pub artists_total: Option<u64>,
    pub music_videos_total: Option<u64>,
    pub recent_top_ids: Vec<String>,
    pub playlist_fingerprints: Vec<(String, String)>,
    #[serde(default)]
    pub daap_revision: Option<u32>,
    #[serde(default)]
    pub daap_item_id_map: HashMap<u32, String>,
    #[serde(default)]
    pub daap_container_id_map: HashMap<u32, String>,
    #[serde(default)]
    pub daap_container_schema_version: u32,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct LibraryProbeSnapshot {
    pub songs_total: Option<u64>,
    pub albums_total: Option<u64>,
    pub artists_total: Option<u64>,
    pub music_videos_total: Option<u64>,
    pub recent_top_ids: Vec<String>,
    pub playlist_fingerprints: Vec<(String, String)>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
pub struct LibrarySyncProgress {
    pub active: bool,
    pub stage: String,
    pub progress: f64,
    pub completed_steps: u32,
    pub total_steps: u32,
    pub last_sync_unix: u64,
    pub error: String,
}

impl Default for LibrarySyncProgress {
    fn default() -> Self {
        Self {
            active: false,
            stage: "idle".into(),
            progress: 0.0,
            completed_steps: 0,
            total_steps: 0,
            last_sync_unix: 0,
            error: String::new(),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct SongsFile {
    version: u32,
    saved_at_unix: u64,
    tracks: Arc<SongList>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct LockupsFile {
    version: u32,
    saved_at_unix: u64,
    items: Vec<LockupItem>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct MusicVideosFile {
    version: u32,
    saved_at_unix: u64,
    items: Vec<LockupItem>,
    tracks: Vec<TrackItem>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct PlaylistOnlySongsFile {
    version: u32,
    saved_at_unix: u64,
    tracks: HashMap<u32, TrackItem>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
struct DetailPageFile {
    version: u32,
    saved_at_unix: u64,
    lang: String,
    page: PageData,
}

#[derive(Debug, Default)]
struct LibraryStoreInner {
    loaded_from_disk: bool,
    meta: LibrarySyncMeta,
    songs: Option<Arc<SongList>>,
    /// Songs in a playlist but not in the library, by DAAP id. Playlists list only DAAP ids, so
    /// without these their rows would have no title.
    playlist_only_songs: HashMap<u32, TrackItem>,
    albums: Option<LockupList>,
    artists: Option<LockupList>,
    playlists: Option<Vec<LockupItem>>,
    made_for_you: Option<Vec<LockupItem>>,
    recently_added: Option<Vec<LockupItem>>,
    music_videos: Option<(Vec<LockupItem>, Vec<TrackItem>)>,
    details: HashMap<(LibraryDetailKind, String), (String, PageData)>,
    progress: LibrarySyncProgress,
}

pub struct LibraryStore {
    root_dir: Option<PathBuf>,
    inner: RwLock<LibraryStoreInner>,
}

impl LibraryStore {
    pub fn new(base_app_support_dir: Option<PathBuf>) -> Self {
        Self {
            root_dir: base_app_support_dir.map(|d| d.join("library-cache")),
            inner: RwLock::new(LibraryStoreInner::default()),
        }
    }

    pub fn cache_dir(&self) -> Option<&Path> {
        self.root_dir.as_deref()
    }

    pub fn load_from_disk_if_needed(&self) -> bool {
        {
            let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
            if guard.loaded_from_disk {
                return guard.songs.is_some()
                    || guard.albums.is_some()
                    || guard.artists.is_some()
                    || guard.playlists.is_some()
                    || guard.made_for_you.is_some()
                    || guard.recently_added.is_some()
                    || guard.music_videos.is_some();
            }
        }

        let Some(dir) = self.root_dir.as_deref() else {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.loaded_from_disk = true;
            return false;
        };

        let meta = read_json::<LibrarySyncMeta>(&dir.join("sync_meta.json"))
            .filter(|m| m.version == LIBRARY_STORE_VERSION)
            .unwrap_or_default();
        let songs = read_json::<SongsFile>(&dir.join("songs.json"))
            .filter(|f| f.version == LIBRARY_STORE_VERSION)
            .map(|f| f.tracks);
        let playlist_only_songs =
            read_json::<PlaylistOnlySongsFile>(&dir.join("playlist_only_songs.json"))
                .filter(|f| f.version == LIBRARY_STORE_VERSION)
                .map(|f| f.tracks)
                .unwrap_or_default();
        let albums = read_json::<LockupsFile>(&dir.join("albums.json"))
            .filter(|f| f.version == LIBRARY_STORE_VERSION)
            .map(|f| LockupList::from(f.items.as_slice()));
        let artists = read_json::<LockupsFile>(&dir.join("artists.json"))
            .filter(|f| f.version == LIBRARY_STORE_VERSION)
            .map(|f| LockupList::from(f.items.as_slice()));
        let playlists = read_json::<LockupsFile>(&dir.join("playlists.json"))
            .filter(|f| f.version == LIBRARY_STORE_VERSION)
            .map(|f| f.items);
        let made_for_you = read_json::<LockupsFile>(&dir.join("made_for_you.json"))
            .filter(|f| f.version == LIBRARY_STORE_VERSION)
            .map(|f| f.items);
        let recently_added = read_json::<LockupsFile>(&dir.join("recently_added.json"))
            .filter(|f| f.version == LIBRARY_STORE_VERSION)
            .map(|f| f.items);
        let music_videos = read_json::<MusicVideosFile>(&dir.join("music_videos.json"))
            .filter(|f| f.version == LIBRARY_STORE_VERSION)
            .map(|f| (f.items, f.tracks));

        let has_any = songs.is_some()
            || albums.is_some()
            || artists.is_some()
            || playlists.is_some()
            || made_for_you.is_some()
            || recently_added.is_some()
            || music_videos.is_some();

        let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
        guard.loaded_from_disk = true;
        guard.progress.last_sync_unix = meta.last_full_sync_unix.max(meta.last_probe_unix);
        guard.meta = meta;
        guard.songs = songs;
        guard.playlist_only_songs = playlist_only_songs;
        guard.albums = albums;
        guard.artists = artists;
        guard.playlists = playlists;
        guard.made_for_you = made_for_you;
        guard.recently_added = recently_added;
        guard.music_videos = music_videos;
        has_any
    }

    pub fn progress(&self) -> LibrarySyncProgress {
        self.inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .progress
            .clone()
    }

    /// Top ids of the saved Recently Added list, the baseline an add is detected against.
    pub fn recent_top_ids(&self) -> Vec<String> {
        self.load_from_disk_if_needed();
        self.inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .recently_added
            .iter()
            .flatten()
            .take(RECENTLY_ADDED_PROBE_LIMIT)
            .map(|item| item.id.clone())
            .collect()
    }

    pub fn set_progress(&self, progress: LibrarySyncProgress) {
        let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
        guard.progress = progress;
    }

    pub fn collections_needing_sync(
        &self,
        probe: &LibraryProbeSnapshot,
        lang: &str,
        now_unix: u64,
        force_full: bool,
    ) -> Vec<LibraryCollection> {
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        if force_full
            || guard.meta.version != LIBRARY_STORE_VERSION
            || guard.meta.lang != lang
            || guard.meta.last_full_sync_unix == 0
            || now_unix.saturating_sub(guard.meta.last_full_sync_unix) >= FULL_RECONCILE_TTL_SECS
        {
            return LibraryCollection::ALL.to_vec();
        }

        let mut needed = [false; 7];
        let mut mark = |c: LibraryCollection| {
            let idx = match c {
                LibraryCollection::Playlists => 0,
                LibraryCollection::MadeForYou => 1,
                LibraryCollection::RecentlyAdded => 2,
                LibraryCollection::Albums => 3,
                LibraryCollection::Artists => 4,
                LibraryCollection::Songs => 5,
                LibraryCollection::MusicVideos => 6,
            };
            needed[idx] = true;
        };

        if guard.playlists.is_none() {
            mark(LibraryCollection::Playlists);
        }
        if guard.made_for_you.is_none() {
            mark(LibraryCollection::MadeForYou);
        }
        if guard.recently_added.is_none() {
            mark(LibraryCollection::RecentlyAdded);
        }
        if guard.albums.is_none() {
            mark(LibraryCollection::Albums);
        }
        if guard.artists.is_none() {
            mark(LibraryCollection::Artists);
        }
        if guard.songs.is_none() {
            mark(LibraryCollection::Songs);
        }
        if guard.music_videos.is_none() {
            mark(LibraryCollection::MusicVideos);
        }

        if probe.playlist_fingerprints != guard.meta.playlist_fingerprints {
            mark(LibraryCollection::Playlists);
            mark(LibraryCollection::MadeForYou);
        }

        // Top recently-added catches simultaneous delete+add swaps where meta.total stays unchanged.
        if probe.recent_top_ids != guard.meta.recent_top_ids {
            mark(LibraryCollection::RecentlyAdded);
            mark(LibraryCollection::Albums);
            mark(LibraryCollection::Artists);
            mark(LibraryCollection::Songs);
        }

        if probe.songs_total.is_some() && probe.songs_total != guard.meta.songs_total {
            mark(LibraryCollection::Songs);
            mark(LibraryCollection::RecentlyAdded);
        }
        if probe.albums_total.is_some() && probe.albums_total != guard.meta.albums_total {
            mark(LibraryCollection::Albums);
            mark(LibraryCollection::RecentlyAdded);
        }
        if probe.artists_total.is_some() && probe.artists_total != guard.meta.artists_total {
            mark(LibraryCollection::Artists);
        }
        if probe.music_videos_total.is_some()
            && probe.music_videos_total != guard.meta.music_videos_total
        {
            mark(LibraryCollection::MusicVideos);
        }

        LibraryCollection::ALL
            .into_iter()
            .enumerate()
            .filter_map(|(i, c)| needed[i].then_some(c))
            .collect()
    }

    pub fn record_probe_commit(
        &self,
        probe: &LibraryProbeSnapshot,
        lang: &str,
        now_unix: u64,
        full_sync_completed: bool,
    ) {
        let meta = {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.meta.version = LIBRARY_STORE_VERSION;
            guard.meta.lang = lang.to_owned();
            guard.meta.last_probe_unix = now_unix;
            if full_sync_completed || guard.meta.last_full_sync_unix == 0 {
                guard.meta.last_full_sync_unix = now_unix;
            }
            if probe.songs_total.is_some() {
                guard.meta.songs_total = probe.songs_total;
            }
            if probe.albums_total.is_some() {
                guard.meta.albums_total = probe.albums_total;
            }
            if probe.artists_total.is_some() {
                guard.meta.artists_total = probe.artists_total;
            }
            if probe.music_videos_total.is_some() {
                guard.meta.music_videos_total = probe.music_videos_total;
            }
            guard.meta.recent_top_ids = probe.recent_top_ids.clone();
            guard.meta.playlist_fingerprints = probe.playlist_fingerprints.clone();
            guard.meta.clone()
        };

        if let Some(dir) = self.root_dir.as_deref() {
            let _ = write_json_atomic(&dir.join("sync_meta.json"), &meta);
        }
    }

    pub fn daap_revision(&self) -> Option<u32> {
        self.inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .meta
            .daap_revision
    }

    pub fn daap_item_id_map_is_empty(&self) -> bool {
        self.inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .meta
            .daap_item_id_map
            .is_empty()
    }

    /// Resolves a track, catalog, or album reference ID into known DAAP `miid` values
    /// using the persisted `daap_item_id_map` and cached `songs` + `music_videos`.
    pub fn find_daap_ids_for_ref(&self, id: &str) -> Vec<u32> {
        let trimmed = id.trim();
        if trimmed.is_empty() {
            return Vec::new();
        }
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let mut matched_track_ids = HashSet::new();
        matched_track_ids.insert(trimmed.to_owned());

        let mut out = Vec::new();
        if let Some(rest) = trimmed.strip_prefix("daap.")
            && let Ok(parsed) = rest.parse::<u32>()
            && parsed > 0
        {
            out.push(parsed);
        }

        let mut add_match = |id: &str, catalog_id: &str| {
            if !id.is_empty() {
                matched_track_ids.insert(id.to_owned());
                if let Some(rest) = id.strip_prefix("daap.")
                    && let Ok(parsed) = rest.parse::<u32>()
                    && parsed > 0
                {
                    out.push(parsed);
                }
            }
            if !catalog_id.is_empty() {
                matched_track_ids.insert(catalog_id.to_owned());
            }
        };

        for song in guard.songs.iter().flat_map(|songs| songs.iter()) {
            if song.has_id(trimmed) || song_album_key(song) == trimmed {
                add_match(song.id(), song.catalog_id());
            }
        }
        for t in guard.music_videos.iter().flat_map(|(_, tracks)| tracks) {
            if t.id == trimmed || t.catalog_id == trimmed || track_album_key(t) == trimmed {
                add_match(&t.id, &t.catalog_id);
            }
        }

        for (&daap_id, t) in &guard.playlist_only_songs {
            if t.id == trimmed || t.catalog_id == trimmed {
                out.push(daap_id);
            }
        }
        for (&daap_id, track_id) in &guard.meta.daap_item_id_map {
            if daap_id > 0 && matched_track_ids.contains(track_id) {
                out.push(daap_id);
            }
        }

        out.sort_unstable();
        out.dedup();
        out
    }

    /// Returns true if the cached songs list contains legacy synthetic `daap.*` IDs
    /// that AMP API endpoints reject and must be re-synced from AMP.
    pub fn songs_have_synthetic_daap_ids(&self) -> bool {
        self.inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .songs
            .as_ref()
            .is_some_and(|songs| songs.iter().any(|t| t.id().starts_with("daap.")))
    }

    /// Returns true if cached playlists contain legacy unnamed DAAP containers,
    /// dropped curated `pl.*` playlists, or folder / favorite-songs entries
    /// missing required sidebar metadata.
    pub fn playlists_need_heal(&self) -> bool {
        fn item_needs_heal(item: &LockupItem) -> bool {
            if item.title.trim().is_empty() {
                return true;
            }
            if item.kind == "library-playlist-folders" && !item.is_folder {
                return true;
            }
            if !item.is_folder
                && !item.is_favorite_songs
                && matches!(
                    item.title.trim().to_ascii_lowercase().as_str(),
                    "favorite songs" | "favourite songs"
                )
            {
                return true;
            }
            item.children.iter().any(item_needs_heal)
        }
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        if guard.meta.daap_revision.is_some()
            && guard.meta.daap_container_schema_version < DAAP_CONTAINER_SCHEMA_VERSION
        {
            return true;
        }
        let Some(items) = guard.playlists.as_ref() else {
            return false;
        };
        if items.iter().any(item_needs_heal) {
            return true;
        }
        // Recover curated `pl.*` playlists that were recorded in `daap_container_id_map`
        // but previously dropped when DAAP returned them with empty titles.
        guard
            .meta
            .daap_container_id_map
            .values()
            .any(|id| id.starts_with("pl.") && find_playlist_recursive(items, id).is_none())
    }

    pub fn has_all_cached_collections(&self, lang: &str) -> bool {
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        guard.meta.version == LIBRARY_STORE_VERSION
            && guard.meta.lang == lang
            && guard.playlists.is_some()
            && guard.made_for_you.is_some()
            && guard.recently_added.is_some()
            && guard.albums.is_some()
            && guard.artists.is_some()
            && guard.songs.is_some()
            && guard.music_videos.is_some()
    }

    pub fn missing_collections(&self) -> Vec<LibraryCollection> {
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let mut out = Vec::new();
        if guard.playlists.is_none() {
            out.push(LibraryCollection::Playlists);
        }
        if guard.made_for_you.is_none() {
            out.push(LibraryCollection::MadeForYou);
        }
        if guard.recently_added.is_none() {
            out.push(LibraryCollection::RecentlyAdded);
        }
        if guard.albums.is_none() {
            out.push(LibraryCollection::Albums);
        }
        if guard.artists.is_none() {
            out.push(LibraryCollection::Artists);
        }
        if guard.songs.is_none() {
            out.push(LibraryCollection::Songs);
        }
        if guard.music_videos.is_none() {
            out.push(LibraryCollection::MusicVideos);
        }
        out
    }

    pub fn record_daap_commit(
        &self,
        daap_revision: u32,
        id_map: Option<HashMap<u32, String>>,
        container_id_map: Option<HashMap<u32, String>>,
        lang: &str,
        now_unix: u64,
        full_sync_completed: bool,
    ) {
        let meta = {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.meta.version = LIBRARY_STORE_VERSION;
            guard.meta.lang = lang.to_owned();
            guard.meta.last_probe_unix = now_unix;
            if full_sync_completed || guard.meta.last_full_sync_unix == 0 {
                guard.meta.last_full_sync_unix = now_unix;
            }
            guard.meta.daap_revision = Some(daap_revision);
            if let Some(map) = id_map {
                guard.meta.daap_item_id_map = map;
            }
            if let Some(cmap) = container_id_map {
                guard.meta.daap_container_id_map = cmap;
                guard.meta.daap_container_schema_version = DAAP_CONTAINER_SCHEMA_VERSION;
            } else if full_sync_completed {
                guard.meta.daap_container_schema_version = DAAP_CONTAINER_SCHEMA_VERSION;
            }
            if let Some(songs) = guard.songs.as_ref() {
                guard.meta.songs_total = Some(songs.len() as u64);
            }
            if let Some(albums) = guard.albums.as_ref() {
                guard.meta.albums_total = Some(albums.len() as u64);
            }
            if let Some(artists) = guard.artists.as_ref() {
                guard.meta.artists_total = Some(artists.len() as u64);
            }
            if let Some(mvs) = guard.music_videos.as_ref() {
                guard.meta.music_videos_total = Some(mvs.1.len() as u64);
            }
            guard.meta.clone()
        };

        if let Some(dir) = self.root_dir.as_deref() {
            let _ = write_json_atomic(&dir.join("sync_meta.json"), &meta);
        }
    }

    /// Updates the songs that are in a playlist but not in the library. `removed_daap_ids` are the
    /// songs deleted, or added to the library, since the last sync.
    pub fn apply_daap_playlist_only_sync(
        &self,
        incoming: HashMap<u32, TrackItem>,
        removed_daap_ids: impl IntoIterator<Item = u32>,
        is_full_snapshot: bool,
    ) {
        self.load_from_disk_if_needed();
        let file = {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            let songs = &mut guard.playlist_only_songs;
            if is_full_snapshot {
                songs.clear();
            }
            for daap_id in removed_daap_ids {
                songs.remove(&daap_id);
            }
            songs.extend(incoming);
            PlaylistOnlySongsFile {
                version: LIBRARY_STORE_VERSION,
                saved_at_unix: now_unix_secs(),
                tracks: songs.clone(),
            }
        };
        if let Some(dir) = self.root_dir.as_deref() {
            let _ = write_json_atomic(&dir.join("playlist_only_songs.json"), &file);
        }
    }

    pub fn apply_daap_songs_sync(
        &self,
        incoming: Vec<(u32, TrackItem)>,
        deleted_daap_ids: &[u32],
        is_full_snapshot: bool,
    ) -> (Arc<SongList>, HashMap<u32, String>) {
        let (existing_songs, existing_albums, mut id_map) = {
            let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
            (
                guard.songs.clone().unwrap_or_default(),
                guard
                    .albums
                    .as_ref()
                    .map(LockupList::to_vec)
                    .unwrap_or_default(),
                guard.meta.daap_item_id_map.clone(),
            )
        };

        let mut prev_by_id: HashMap<&str, Song> = HashMap::new();
        let mut prev_by_cat: HashMap<&str, Song> = HashMap::new();
        for song in existing_songs.iter() {
            if !song.id().is_empty() {
                prev_by_id.insert(song.id(), song);
            }
            if !song.catalog_id().is_empty() {
                prev_by_cat.insert(song.catalog_id(), song);
            }
        }

        let mut album_art_by_id: HashMap<String, String> = HashMap::new();
        let mut album_art_by_title: HashMap<String, String> = HashMap::new();
        for a in &existing_albums {
            if !a.artwork_url.is_empty() {
                if !a.id.is_empty() {
                    album_art_by_id.insert(a.id.clone(), a.artwork_url.clone());
                }
                let key = a.title.trim().to_ascii_lowercase();
                if !key.is_empty() {
                    album_art_by_title
                        .entry(key)
                        .or_insert_with(|| a.artwork_url.clone());
                }
            }
        }

        let enrich = |mut track: TrackItem| -> TrackItem {
            let prev = prev_by_id.get(track.id.as_str()).or_else(|| {
                (!track.catalog_id.is_empty())
                    .then(|| prev_by_cat.get(track.catalog_id.as_str()))
                    .flatten()
            });
            if let Some(prev) = prev {
                let prev = prev.to_track();
                if track.artwork_url.is_empty() {
                    track.artwork_url = prev.artwork_url;
                }
                if track.artwork_colors.is_empty() {
                    track.artwork_colors = prev.artwork_colors;
                }
                if track.artist_id.is_empty() {
                    track.artist_id = prev.artist_id;
                }
                if track.artists.is_empty() {
                    track.artists = prev.artists;
                }
                if track.album_id.is_empty() {
                    track.album_id = prev.album_id;
                }
                if track.preview_url.is_empty() {
                    track.preview_url = prev.preview_url;
                }
                if track.share_url.is_empty() {
                    track.share_url = prev.share_url;
                }
            }
            if track.artwork_url.is_empty() {
                if !track.album_id.is_empty()
                    && let Some(url) = album_art_by_id.get(&track.album_id)
                {
                    track.artwork_url = url.clone();
                } else {
                    let key = track.album_name.trim().to_ascii_lowercase();
                    if let Some(url) = album_art_by_title.get(&key) {
                        track.artwork_url = url.clone();
                    }
                }
            }
            track
        };

        let mut merged = SongListBuilder::default();
        if is_full_snapshot {
            id_map.clear();
            for (daap_id, track) in incoming {
                let track = enrich(track);
                if daap_id > 0 && !track.id.is_empty() {
                    id_map.insert(daap_id, track.id.clone());
                }
                merged.push(&track);
            }
        } else {
            let mut deleted_track_ids = HashSet::new();
            for daap_id in deleted_daap_ids {
                if let Some(tid) = id_map.remove(daap_id) {
                    deleted_track_ids.insert(tid);
                }
                deleted_track_ids.insert(format!("daap.{daap_id}"));
            }
            let mut changed: Vec<TrackItem> = Vec::new();
            let mut changed_pos: HashMap<String, usize> = HashMap::new();
            for (daap_id, track) in incoming {
                let track = enrich(track);
                if daap_id > 0 && !track.id.is_empty() {
                    id_map.insert(daap_id, track.id.clone());
                }
                if let Some(&idx) = changed_pos.get(&track.id) {
                    changed[idx] = track;
                } else {
                    changed_pos.insert(track.id.clone(), changed.len());
                    changed.push(track);
                }
            }
            let mut replaced = HashSet::new();
            for song in existing_songs.iter() {
                if deleted_track_ids.contains(song.id()) {
                    continue;
                }
                if let Some(&idx) = changed_pos.get(song.id()) {
                    merged.push(&changed[idx]);
                    replaced.insert(idx);
                } else {
                    merged.push(&song.to_track());
                }
            }
            for (idx, track) in changed.iter().enumerate() {
                if !replaced.contains(&idx) {
                    merged.push(track);
                }
            }
        }

        let shared = Arc::new(merged.finish());
        self.save_songs_shared(Arc::clone(&shared));
        (shared, id_map)
    }

    pub fn apply_daap_music_videos_sync(
        &self,
        incoming: Vec<(u32, TrackItem)>,
        deleted_daap_ids: &[u32],
        is_full_snapshot: bool,
        id_map: &mut HashMap<u32, String>,
    ) {
        let existing_tracks = {
            let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
            guard
                .music_videos
                .as_ref()
                .map(|(_, tracks)| tracks.clone())
                .unwrap_or_default()
        };

        let mut prev_by_id: HashMap<String, &TrackItem> = HashMap::new();
        let mut prev_by_cat: HashMap<String, &TrackItem> = HashMap::new();
        for t in &existing_tracks {
            if !t.id.is_empty() {
                prev_by_id.insert(t.id.clone(), t);
            }
            if !t.catalog_id.is_empty() {
                prev_by_cat.insert(t.catalog_id.clone(), t);
            }
        }

        let enrich = |mut track: TrackItem| -> TrackItem {
            let prev = prev_by_id.get(&track.id).copied().or_else(|| {
                (!track.catalog_id.is_empty())
                    .then(|| prev_by_cat.get(&track.catalog_id).copied())
                    .flatten()
            });
            if let Some(p) = prev {
                if track.artwork_url.is_empty() && !p.artwork_url.is_empty() {
                    track.artwork_url = p.artwork_url.clone();
                }
                if track.artwork_colors.is_empty() && !p.artwork_colors.is_empty() {
                    track.artwork_colors = p.artwork_colors.clone();
                }
                if track.artist_id.is_empty() && !p.artist_id.is_empty() {
                    track.artist_id = p.artist_id.clone();
                }
                if track.album_id.is_empty() && !p.album_id.is_empty() {
                    track.album_id = p.album_id.clone();
                }
                if track.preview_url.is_empty() && !p.preview_url.is_empty() {
                    track.preview_url = p.preview_url.clone();
                }
                if track.share_url.is_empty() && !p.share_url.is_empty() {
                    track.share_url = p.share_url.clone();
                }
            }
            track
        };

        let merged_tracks: Vec<TrackItem> = if is_full_snapshot {
            let mut out = Vec::with_capacity(incoming.len());
            for (daap_id, track) in incoming {
                let track = enrich(track);
                if daap_id > 0 && !track.id.is_empty() {
                    id_map.insert(daap_id, track.id.clone());
                }
                out.push(track);
            }
            out
        } else {
            let mut deleted_ids = HashSet::new();
            for daap_id in deleted_daap_ids {
                if let Some(tid) = id_map.remove(daap_id) {
                    deleted_ids.insert(tid);
                }
                deleted_ids.insert(format!("daap.{daap_id}"));
            }
            let mut out: Vec<TrackItem> = existing_tracks
                .iter()
                .filter(|t| !deleted_ids.contains(&t.id))
                .cloned()
                .collect();
            let mut pos_by_id: HashMap<String, usize> = out
                .iter()
                .enumerate()
                .map(|(i, t)| (t.id.clone(), i))
                .collect();
            for (daap_id, track) in incoming {
                let track = enrich(track);
                if daap_id > 0 && !track.id.is_empty() {
                    id_map.insert(daap_id, track.id.clone());
                }
                if let Some(&idx) = pos_by_id.get(&track.id) {
                    out[idx] = track;
                } else {
                    pos_by_id.insert(track.id.clone(), out.len());
                    out.push(track);
                }
            }
            out
        };

        let items: Vec<LockupItem> = merged_tracks
            .iter()
            .map(|t| {
                let target_id = if !t.catalog_id.is_empty() {
                    t.catalog_id.as_str()
                } else {
                    t.id.as_str()
                };
                LockupItem {
                    id: t.id.clone(),
                    kind: "library-music-videos".into(),
                    title: t.title.clone(),
                    subtitle: t.artist_name.clone(),
                    artwork_url: t.artwork_url.clone(),
                    route_path: format!("/music-video/{target_id}"),
                    is_explicit: t.is_explicit,
                    aspect_ratio: "wide".into(),
                    catalog_id: t.catalog_id.clone(),
                    in_library: true,
                    share_url: t.share_url.clone(),
                    date_added_unix: t.date_added_unix,
                    ..Default::default()
                }
            })
            .collect();

        self.save_music_videos(items, merged_tracks);
    }

    pub fn apply_daap_containers_sync(
        &self,
        incoming: Vec<(u32, u32, LockupItem)>,
        deleted_daap_ids: &[u32],
        is_full_snapshot: bool,
    ) -> (Vec<LockupItem>, HashMap<u32, String>) {
        let (existing_playlists, mut container_id_map) = {
            let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
            (
                guard.playlists.clone().unwrap_or_default(),
                guard.meta.daap_container_id_map.clone(),
            )
        };

        let mut prev_by_id: HashMap<String, &LockupItem> = HashMap::new();
        let mut prev_by_cat: HashMap<String, &LockupItem> = HashMap::new();
        let mut prev_by_title: HashMap<String, &LockupItem> = HashMap::new();
        fn index_prev<'a>(
            items: &'a [LockupItem],
            by_id: &mut HashMap<String, &'a LockupItem>,
            by_cat: &mut HashMap<String, &'a LockupItem>,
            by_title: &mut HashMap<String, &'a LockupItem>,
        ) {
            for p in items {
                if !p.id.is_empty() {
                    by_id.insert(p.id.clone(), p);
                }
                if !p.catalog_id.is_empty() {
                    by_cat.insert(p.catalog_id.clone(), p);
                }
                let key = p.title.trim().to_ascii_lowercase();
                if !key.is_empty() {
                    by_title.entry(key).or_insert(p);
                }
                if !p.children.is_empty() {
                    index_prev(&p.children, by_id, by_cat, by_title);
                }
            }
        }
        index_prev(
            &existing_playlists,
            &mut prev_by_id,
            &mut prev_by_cat,
            &mut prev_by_title,
        );

        let enrich = |mut item: LockupItem, preserve_children: bool| -> LockupItem {
            let prev = prev_by_id
                .get(&item.id)
                .copied()
                .or_else(|| {
                    (!item.catalog_id.is_empty())
                        .then(|| prev_by_cat.get(&item.catalog_id).copied())
                        .flatten()
                })
                .or_else(|| {
                    let key = item.title.trim().to_ascii_lowercase();
                    (!key.is_empty())
                        .then(|| prev_by_title.get(&key).copied())
                        .flatten()
                });
            if let Some(p) = prev {
                if item.title.trim().is_empty() && !p.title.trim().is_empty() {
                    item.title = p.title.clone();
                }
                if item.description.is_empty() && !p.description.is_empty() {
                    item.description = p.description.clone();
                }
                let same_or_missing_art =
                    item.artwork_url.is_empty() || item.artwork_url == p.artwork_url;
                if item.artwork_url.is_empty() && !p.artwork_url.is_empty() {
                    item.artwork_url = p.artwork_url.clone();
                }
                if item.bg_color.is_empty() && !p.bg_color.is_empty() && same_or_missing_art {
                    item.bg_color = p.bg_color.clone();
                }
                if item.has_collaboration {
                    if !item.is_collaborative_host && p.is_collaborative_host {
                        item.is_collaborative_host = true;
                    }
                    if item.collaboration_invite_url.is_empty()
                        && !p.collaboration_invite_url.is_empty()
                    {
                        item.collaboration_invite_url = p.collaboration_invite_url.clone();
                    }
                    if item.collaboration_invite_type == 0 && p.collaboration_invite_type > 0 {
                        item.collaboration_invite_type = p.collaboration_invite_type;
                    }
                    if item.collaboration_invite_expiration == 0
                        && p.collaboration_invite_expiration > 0
                    {
                        item.collaboration_invite_expiration = p.collaboration_invite_expiration;
                    }
                } else {
                    item.is_collaborative_host = false;
                    item.collaboration_invite_url.clear();
                    item.collaboration_invite_type = 0;
                    item.collaboration_invite_expiration = 0;
                }
                if !item.is_public && p.is_public {
                    item.is_public = true;
                }
                if !item.is_folder && p.is_folder {
                    item.is_folder = true;
                    item.kind = "library-playlist-folders".into();
                    item.route_path = format!("/library/playlist-folder/{}", item.id);
                    item.subtitle = "Folder".into();
                    item.can_edit = false;
                }
                if !item.is_favorite_songs && p.is_favorite_songs {
                    item.is_favorite_songs = true;
                    item.can_edit = false;
                }
                let is_curated_id =
                    item.id.starts_with("pl.") && !item.id.starts_with("pl.u-");
                if item.is_folder || item.is_favorite_songs || is_curated_id {
                    item.can_edit = false;
                }
                if item.share_url.is_empty() && !p.share_url.is_empty() {
                    item.share_url = p.share_url.clone();
                }
                if item.subtitle.is_empty() && !p.subtitle.is_empty() {
                    item.subtitle = p.subtitle.clone();
                }
                if preserve_children && item.children.is_empty() && !p.children.is_empty() {
                    item.children = p.children.clone();
                }
                if item.catalog_id.is_empty() && !p.catalog_id.is_empty() {
                    item.catalog_id = p.catalog_id.clone();
                }
                if item.date_added_unix == 0 && p.date_added_unix > 0 {
                    item.date_added_unix = p.date_added_unix;
                }
            }
            item
        };

        let merged: Vec<LockupItem> = if is_full_snapshot {
            container_id_map.clear();
            let mut flat: Vec<(u32, u32, LockupItem)> = Vec::with_capacity(incoming.len());
            let mut seen_ids = HashSet::with_capacity(incoming.len());
            for (daap_id, parent_id, item) in incoming {
                let mut item = enrich(item, false);
                item.children.clear();
                if item.title.trim().is_empty() {
                    continue;
                }
                if daap_id > 0 && !item.id.is_empty() {
                    container_id_map.insert(daap_id, item.id.clone());
                }
                if !item.id.is_empty() && !seen_ids.insert(item.id.clone()) {
                    continue;
                }
                flat.push((daap_id, parent_id, item));
            }

            let mut idx_by_daap_id: HashMap<u32, usize> = HashMap::with_capacity(flat.len());
            for (idx, (daap_id, _, _)) in flat.iter().enumerate() {
                if *daap_id > 0 {
                    idx_by_daap_id.entry(*daap_id).or_insert(idx);
                }
            }
            let mut children_by_parent: HashMap<usize, Vec<usize>> = HashMap::new();
            let mut root_indices: Vec<usize> = Vec::new();
            for (idx, (_, parent_id, _)) in flat.iter().enumerate() {
                if *parent_id > 0
                    && let Some(&parent_idx) = idx_by_daap_id.get(parent_id)
                    && parent_idx != idx
                {
                    children_by_parent.entry(parent_idx).or_default().push(idx);
                } else {
                    root_indices.push(idx);
                }
            }
            for &parent_idx in children_by_parent.keys() {
                let folder = &mut flat[parent_idx].2;
                if !folder.is_folder {
                    folder.is_folder = true;
                    folder.kind = "library-playlist-folders".into();
                    folder.route_path = format!("/library/playlist-folder/{}", folder.id);
                    folder.subtitle = "Folder".into();
                    folder.can_edit = false;
                }
            }

            fn build_node(
                idx: usize,
                flat: &[(u32, u32, LockupItem)],
                children_by_parent: &HashMap<usize, Vec<usize>>,
                visiting: &mut HashSet<usize>,
            ) -> LockupItem {
                let mut item = flat[idx].2.clone();
                if visiting.insert(idx) {
                    if let Some(child_indices) = children_by_parent.get(&idx) {
                        for &c_idx in child_indices {
                            if !visiting.contains(&c_idx) {
                                item.children.push(build_node(
                                    c_idx,
                                    flat,
                                    children_by_parent,
                                    visiting,
                                ));
                            }
                        }
                    }
                    visiting.remove(&idx);
                }
                item
            }

            let mut visiting = HashSet::new();
            root_indices
                .into_iter()
                .map(|idx| build_node(idx, &flat, &children_by_parent, &mut visiting))
                .collect()
        } else {
            let mut deleted_ids = HashSet::new();
            for daap_id in deleted_daap_ids {
                if let Some(pid) = container_id_map.remove(daap_id) {
                    deleted_ids.insert(pid);
                }
                deleted_ids.insert(format!("daap.pl.{daap_id}"));
            }

            fn prune_deleted(
                items: &[LockupItem],
                deleted_ids: &HashSet<String>,
            ) -> Vec<LockupItem> {
                items
                    .iter()
                    .filter(|p| !deleted_ids.contains(&p.id) && !p.title.trim().is_empty())
                    .map(|p| {
                        let mut cloned = p.clone();
                        if !cloned.children.is_empty() {
                            cloned.children = prune_deleted(&cloned.children, deleted_ids);
                        }
                        cloned
                    })
                    .collect()
            }
            fn update_in_place(items: &mut [LockupItem], updated: &LockupItem) -> bool {
                for item in items.iter_mut() {
                    if item.id == updated.id {
                        *item = updated.clone();
                        return true;
                    }
                    if !item.children.is_empty() && update_in_place(&mut item.children, updated) {
                        return true;
                    }
                }
                false
            }
            fn insert_into_folder(
                items: &mut [LockupItem],
                folder_id: &str,
                child: LockupItem,
            ) -> Result<(), LockupItem> {
                let mut pending = child;
                for item in items.iter_mut() {
                    if item.id == folder_id {
                        if !item.is_folder {
                            item.is_folder = true;
                            item.kind = "library-playlist-folders".into();
                            item.route_path = format!("/library/playlist-folder/{}", item.id);
                            item.subtitle = "Folder".into();
                            item.can_edit = false;
                        }
                        item.children.push(pending);
                        return Ok(());
                    }
                    if !item.children.is_empty() {
                        match insert_into_folder(&mut item.children, folder_id, pending) {
                            Ok(()) => return Ok(()),
                            Err(returned) => pending = returned,
                        }
                    }
                }
                Err(pending)
            }

            let mut out = prune_deleted(&existing_playlists, &deleted_ids);
            for (daap_id, parent_id, item) in incoming {
                let item = enrich(item, true);
                if item.title.trim().is_empty() {
                    continue;
                }
                if daap_id > 0 && !item.id.is_empty() {
                    container_id_map.insert(daap_id, item.id.clone());
                }
                if update_in_place(&mut out, &item) {
                    continue;
                }
                if parent_id > 0
                    && let Some(parent_item_id) = container_id_map.get(&parent_id).cloned()
                {
                    if let Err(unmatched) = insert_into_folder(&mut out, &parent_item_id, item) {
                        out.push(unmatched);
                    }
                } else {
                    out.push(item);
                }
            }
            out
        };

        self.save_playlists(merged.clone());
        (merged, container_id_map)
    }

    pub fn ensure_made_for_you_initialized(&self) {
        let needs_init = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .made_for_you
            .is_none();
        if needs_init {
            self.save_made_for_you(Vec::new());
        }
    }

    /// Derives `albums`, `artists`, and `recently_added` locally from cached DAAP
    /// `songs` and `playlists`, preserving any previously cached artwork URLs.
    pub fn rebuild_daap_derived_collections(&self) {
        let (songs, playlists, existing_albums, existing_artists) = {
            let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
            (
                guard.songs.clone().unwrap_or_default(),
                guard.playlists.clone().unwrap_or_default(),
                guard
                    .albums
                    .as_ref()
                    .map(LockupList::to_vec)
                    .unwrap_or_default(),
                guard
                    .artists
                    .as_ref()
                    .map(LockupList::to_vec)
                    .unwrap_or_default(),
            )
        };

        let mut album_art_by_id: HashMap<String, String> = HashMap::new();
        let mut album_art_by_title: HashMap<String, String> = HashMap::new();
        let mut album_bg_by_id: HashMap<String, String> = HashMap::new();
        let mut album_bg_by_title: HashMap<String, String> = HashMap::new();
        for a in &existing_albums {
            let key = a.title.trim().to_ascii_lowercase();
            if !a.artwork_url.is_empty() {
                if !a.id.is_empty() {
                    album_art_by_id.insert(a.id.clone(), a.artwork_url.clone());
                }
                if !key.is_empty() {
                    album_art_by_title
                        .entry(key.clone())
                        .or_insert_with(|| a.artwork_url.clone());
                }
            }
            if !a.bg_color.is_empty() {
                if !a.id.is_empty() {
                    album_bg_by_id.insert(a.id.clone(), a.bg_color.clone());
                }
                if !key.is_empty() {
                    album_bg_by_title
                        .entry(key)
                        .or_insert_with(|| a.bg_color.clone());
                }
            }
        }

        let mut artist_art_by_id: HashMap<String, String> = HashMap::new();
        let mut artist_art_by_name: HashMap<String, String> = HashMap::new();
        for a in &existing_artists {
            if !a.artwork_url.is_empty() {
                if !a.id.is_empty() {
                    artist_art_by_id.insert(a.id.clone(), a.artwork_url.clone());
                }
                let key = a.title.trim().to_ascii_lowercase();
                if !key.is_empty() {
                    artist_art_by_name
                        .entry(key)
                        .or_insert_with(|| a.artwork_url.clone());
                }
            }
        }

        // Group songs into albums
        let mut album_groups: HashMap<Cow<str>, Vec<Song>> = HashMap::new();
        for song in songs.iter() {
            album_groups
                .entry(song_album_key(song))
                .or_default()
                .push(song);
        }

        let mut albums: Vec<LockupItem> = Vec::with_capacity(album_groups.len());
        for (key, group) in album_groups {
            let key = key.into_owned();
            let Some(first) = group.first() else {
                continue;
            };
            let title = if !first.album_name().trim().is_empty() {
                first.album_name().trim().to_owned()
            } else {
                first.title().trim().to_owned()
            };
            let is_compilation = group.iter().any(|t| t.is_compilation());
            let subtitle = if is_compilation {
                "Various Artists".to_owned()
            } else {
                group
                    .iter()
                    .find(|t| !t.artist_name().trim().is_empty())
                    .map(|t| t.artist_name().trim().to_owned())
                    .unwrap_or_default()
            };
            let artwork_url = group
                .iter()
                .find(|t| !t.artwork_url().is_empty())
                .map(|t| t.artwork_url().to_owned())
                .or_else(|| album_art_by_id.get(&key).cloned())
                .or_else(|| {
                    let k = title.to_ascii_lowercase();
                    album_art_by_title.get(&k).cloned()
                })
                .unwrap_or_default();
            let bg_color = album_bg_by_id
                .get(&key)
                .cloned()
                .or_else(|| {
                    let k = title.to_ascii_lowercase();
                    album_bg_by_title.get(&k).cloned()
                })
                .or_else(|| {
                    group
                        .iter()
                        .find_map(|t| t.artwork_colors().next().map(str::to_owned))
                })
                .unwrap_or_default();
            let is_explicit = group.iter().any(|t| t.is_explicit());
            let date_added_unix = group.iter().map(|t| t.date_added_unix()).max().unwrap_or(0);
            albums.push(LockupItem {
                id: key.clone(),
                kind: "library-albums".into(),
                title,
                subtitle,
                artwork_url,
                bg_color,
                route_path: format!("/library/albums/{key}"),
                is_explicit,
                aspect_ratio: "square".into(),
                in_library: true,
                is_compilation,
                date_added_unix,
                ..Default::default()
            });
        }
        albums.sort_by_key(|a| a.title.to_lowercase());

        // Group songs into artists
        let mut artist_groups: HashMap<Cow<str>, Vec<Song>> = HashMap::new();
        for song in songs.iter() {
            if song.artist_name().trim().is_empty() && song.artist_id().trim().is_empty() {
                continue;
            }
            artist_groups
                .entry(song_artist_key(song))
                .or_default()
                .push(song);
        }

        let mut artists: Vec<LockupItem> = Vec::with_capacity(artist_groups.len());
        for (key, group) in artist_groups {
            let key = key.into_owned();
            let name = group
                .iter()
                .find(|t| !t.artist_name().trim().is_empty())
                .map(|t| t.artist_name().trim().to_owned())
                .unwrap_or_else(|| "Unknown Artist".into());
            let artwork_url = artist_art_by_id
                .get(&key)
                .cloned()
                .or_else(|| {
                    let k = name.to_ascii_lowercase();
                    artist_art_by_name.get(&k).cloned()
                })
                .or_else(|| {
                    group
                        .iter()
                        .find(|t| !t.artwork_url().is_empty())
                        .map(|t| t.artwork_url().to_owned())
                })
                .unwrap_or_default();
            let date_added_unix = group.iter().map(|t| t.date_added_unix()).max().unwrap_or(0);
            artists.push(LockupItem {
                id: key.clone(),
                kind: "library-artists".into(),
                title: name,
                subtitle: "Artist".into(),
                artwork_url,
                route_path: format!("/library/artist/{key}"),
                aspect_ratio: "circle".into(),
                in_library: true,
                date_added_unix,
                ..Default::default()
            });
        }
        artists.sort_by_key(|a| a.title.to_lowercase());

        // Recently Added: combine albums + non-folder playlists sorted by date_added_unix desc
        let mut recent: Vec<LockupItem> = Vec::with_capacity(albums.len() + playlists.len());
        recent.extend(albums.iter().cloned());
        for pl in &playlists {
            if pl.kind != "library-playlist-folders" {
                recent.push(pl.clone());
            }
        }
        recent.sort_by(|a, b| {
            b.date_added_unix
                .cmp(&a.date_added_unix)
                .then_with(|| a.title.to_lowercase().cmp(&b.title.to_lowercase()))
        });
        recent.truncate(200);

        self.save_albums(albums);
        self.save_artists(artists);
        self.save_recently_added(recent);
    }

    pub fn apply_daap_groups_metadata(
        &self,
        albums_meta: &[(String, String, bool, u64)],
        artists_meta: &[(String, String, bool)],
    ) {
        if albums_meta.is_empty() && artists_meta.is_empty() {
            return;
        }
        let mut album_by_id: HashMap<&str, (bool, u64)> = HashMap::new();
        let mut album_by_title: HashMap<String, (bool, u64)> = HashMap::new();
        for (cloud_id, name, is_fav, date_added) in albums_meta {
            if !cloud_id.trim().is_empty() {
                album_by_id.insert(cloud_id.trim(), (*is_fav, *date_added));
            }
            let key = name.trim().to_ascii_lowercase();
            if !key.is_empty() {
                album_by_title.entry(key).or_insert((*is_fav, *date_added));
            }
        }
        let mut artist_by_id: HashMap<&str, bool> = HashMap::new();
        let mut artist_by_name: HashMap<String, bool> = HashMap::new();
        for (cloud_id, name, is_fav) in artists_meta {
            if !cloud_id.trim().is_empty() {
                artist_by_id.insert(cloud_id.trim(), *is_fav);
            }
            let key = name.trim().to_ascii_lowercase();
            if !key.is_empty() {
                artist_by_name.entry(key).or_insert(*is_fav);
            }
        }

        let mut albums_to_write = None;
        let mut artists_to_write = None;
        let mut recent_to_write = None;
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            if let Some(list) = guard.albums.as_mut() {
                let mut albums = list.to_vec();
                let mut changed = false;
                for a in albums.iter_mut() {
                    let matched = album_by_id.get(a.id.as_str()).copied().or_else(|| {
                        album_by_title
                            .get(&a.title.trim().to_ascii_lowercase())
                            .copied()
                    });
                    if let Some((is_fav, date_added)) = matched {
                        if is_fav && !a.is_favorited {
                            a.is_favorited = true;
                            changed = true;
                        }
                        if date_added > a.date_added_unix {
                            a.date_added_unix = date_added;
                            changed = true;
                        }
                    }
                }
                if changed {
                    *list = LockupList::from(albums.as_slice());
                    albums_to_write = Some(albums);
                }
            }
            if let Some(list) = guard.artists.as_mut() {
                let mut artists = list.to_vec();
                let mut changed = false;
                for a in artists.iter_mut() {
                    let matched = artist_by_id.get(a.id.as_str()).copied().or_else(|| {
                        artist_by_name
                            .get(&a.title.trim().to_ascii_lowercase())
                            .copied()
                    });
                    if let Some(is_fav) = matched
                        && is_fav
                        && !a.is_favorited
                    {
                        a.is_favorited = true;
                        changed = true;
                    }
                }
                if changed {
                    *list = LockupList::from(artists.as_slice());
                    artists_to_write = Some(artists);
                }
            }
            if let Some(recent) = guard.recently_added.as_mut() {
                let mut changed = false;
                for item in recent.iter_mut() {
                    if item.kind != "library-albums" {
                        continue;
                    }
                    let matched = album_by_id.get(item.id.as_str()).copied().or_else(|| {
                        album_by_title
                            .get(&item.title.trim().to_ascii_lowercase())
                            .copied()
                    });
                    if let Some((is_fav, date_added)) = matched {
                        if is_fav && !item.is_favorited {
                            item.is_favorited = true;
                            changed = true;
                        }
                        if date_added > item.date_added_unix {
                            item.date_added_unix = date_added;
                            changed = true;
                        }
                    }
                }
                if changed {
                    recent.sort_by(|a, b| {
                        b.date_added_unix
                            .cmp(&a.date_added_unix)
                            .then_with(|| a.title.to_lowercase().cmp(&b.title.to_lowercase()))
                    });
                    recent_to_write = Some(recent.clone());
                }
            }
        }

        if let Some(dir) = self.root_dir.as_deref() {
            let now = now_unix_secs();
            if let Some(items) = albums_to_write {
                let _ = write_json_atomic(
                    &dir.join("albums.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            if let Some(items) = artists_to_write {
                let _ = write_json_atomic(
                    &dir.join("artists.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            if let Some(items) = recent_to_write {
                let _ = write_json_atomic(
                    &dir.join("recently_added.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
        }
    }

    pub fn local_album_detail(&self, id: &str) -> Option<PageData> {
        let trimmed = id.trim();
        if trimmed.is_empty() {
            return None;
        }
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let songs = guard.songs.as_ref()?;
        let mut tracks: Vec<TrackItem> = songs
            .iter()
            .filter(|song| song_album_key(*song) == trimmed)
            .map(|song| song.to_track())
            .collect();
        if tracks.is_empty() {
            return None;
        }
        tracks.sort_by(|a, b| {
            a.disc_number
                .cmp(&b.disc_number)
                .then_with(|| a.track_number.cmp(&b.track_number))
                .then_with(|| a.title.to_lowercase().cmp(&b.title.to_lowercase()))
        });
        let cached_album = guard
            .albums
            .as_ref()
            .and_then(|albs| albs.iter().find(|a| a.id() == trimmed));
        let first = tracks.first()?;
        let title = cached_album
            .map(|a| a.title().to_owned())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| {
                if !first.album_name.is_empty() {
                    first.album_name.clone()
                } else {
                    first.title.clone()
                }
            });
        let subtitle = cached_album
            .map(|a| a.subtitle().to_owned())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| first.artist_name.clone());
        let artwork_url = cached_album
            .map(|a| a.artwork_url().to_owned())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                tracks
                    .iter()
                    .find(|t| !t.artwork_url.is_empty())
                    .map(|t| t.artwork_url.clone())
            })
            .unwrap_or_default();
        let bg_color = cached_album
            .map(|a| a.bg_color().to_owned())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                tracks
                    .iter()
                    .find_map(|t| t.artwork_colors.first().cloned())
            })
            .unwrap_or_default();
        let is_dark_ambient = is_hex_color_dark(&bg_color);
        let genre = tracks
            .iter()
            .find_map(|t| t.genre_names.first().cloned())
            .unwrap_or_default();
        let artist_id = first.artist_id.clone();
        let artists = first.artists.clone();
        Some(PageData {
            title,
            subtitle,
            artist_id,
            artists,
            artwork_url,
            bg_color,
            is_dark_ambient,
            genre,
            resource_id: trimmed.to_owned(),
            resource_kind: "library-albums".into(),
            in_library: true,
            tracks,
            ..Default::default()
        })
    }

    /// Persists an album's ambient background hex color onto cached album lockups
    /// so subsequent opens render the exact ambient tint synchronously.
    pub fn update_album_bg_color(&self, id: &str, bg_color: &str) {
        let trimmed_id = id.trim();
        let trimmed_bg = bg_color.trim();
        if trimmed_id.is_empty() || trimmed_bg.is_empty() {
            return;
        }
        let mut albums_to_write = None;
        let mut recent_to_write = None;
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            if let Some(list) = guard.albums.as_mut() {
                let mut albums = list.to_vec();
                let mut changed = false;
                for a in albums.iter_mut() {
                    if (a.id == trimmed_id
                        || (!a.catalog_id.is_empty() && a.catalog_id == trimmed_id))
                        && a.bg_color != trimmed_bg
                    {
                        a.bg_color = trimmed_bg.to_owned();
                        changed = true;
                    }
                }
                if changed {
                    *list = LockupList::from(albums.as_slice());
                    albums_to_write = Some(albums);
                }
            }
            if let Some(recent) = guard.recently_added.as_mut() {
                let mut changed = false;
                for item in recent.iter_mut() {
                    if (item.id == trimmed_id
                        || (!item.catalog_id.is_empty() && item.catalog_id == trimmed_id))
                        && item.bg_color != trimmed_bg
                    {
                        item.bg_color = trimmed_bg.to_owned();
                        changed = true;
                    }
                }
                if changed {
                    recent_to_write = Some(recent.clone());
                }
            }
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let now = now_unix_secs();
            if let Some(items) = albums_to_write {
                let _ = write_json_atomic(
                    &dir.join("albums.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            if let Some(items) = recent_to_write {
                let _ = write_json_atomic(
                    &dir.join("recently_added.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
        }
    }

    pub fn update_playlist_bg_color(&self, id: &str, bg_color: &str) {
        let trimmed_id = id.trim();
        let trimmed_bg = bg_color.trim();
        if trimmed_id.is_empty() || trimmed_bg.is_empty() {
            return;
        }
        self.set_playlist_bg_color_inner(trimmed_id, trimmed_bg, false);
    }

    pub fn clear_playlist_bg_color(&self, id: &str) {
        let trimmed_id = id.trim();
        if trimmed_id.is_empty() {
            return;
        }
        self.set_playlist_bg_color_inner(trimmed_id, "", true);
    }

    fn set_playlist_bg_color_inner(&self, target_id: &str, bg_color: &str, invalidate_detail: bool) {
        fn update_tree(items: &mut [LockupItem], target_id: &str, bg_color: &str) -> bool {
            let mut changed = false;
            for item in items.iter_mut() {
                if (item.id == target_id
                    || (!item.catalog_id.is_empty() && item.catalog_id == target_id))
                    && item.bg_color != bg_color
                {
                    item.bg_color = bg_color.to_owned();
                    changed = true;
                }
                if !item.children.is_empty() && update_tree(&mut item.children, target_id, bg_color) {
                    changed = true;
                }
            }
            changed
        }

        let mut playlists_to_write = None;
        let mut recent_to_write = None;
        let mut details_to_write: Vec<(String, String, PageData)> = Vec::new();
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            if let Some(playlists) = guard.playlists.as_mut()
                && update_tree(playlists, target_id, bg_color)
            {
                playlists_to_write = Some(playlists.clone());
            }
            if let Some(recent) = guard.recently_added.as_mut() {
                let mut changed = false;
                for item in recent.iter_mut() {
                    if item.kind == "library-playlists"
                        && (item.id == target_id
                            || (!item.catalog_id.is_empty() && item.catalog_id == target_id))
                        && item.bg_color != bg_color
                    {
                        item.bg_color = bg_color.to_owned();
                        changed = true;
                    }
                }
                if changed {
                    recent_to_write = Some(recent.clone());
                }
            }
            if !invalidate_detail {
                let is_dark = is_hex_color_dark(bg_color);
                for ((kind, key_id), (lang, page)) in guard.details.iter_mut() {
                    if *kind == LibraryDetailKind::Playlist
                        && (key_id == target_id
                            || (!page.catalog_id.is_empty() && page.catalog_id == target_id))
                        && (page.bg_color != bg_color || page.is_dark_ambient != is_dark)
                    {
                        page.bg_color = bg_color.to_owned();
                        page.is_dark_ambient = is_dark;
                        details_to_write.push((key_id.clone(), lang.clone(), page.clone()));
                    }
                }
            }
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let now = now_unix_secs();
            if let Some(items) = playlists_to_write {
                let _ = write_json_atomic(
                    &dir.join("playlists.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            if let Some(items) = recent_to_write {
                let _ = write_json_atomic(
                    &dir.join("recently_added.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            for (detail_id, lang, page) in details_to_write {
                if let Some(path) = self.detail_file_path(LibraryDetailKind::Playlist, &detail_id) {
                    let _ = write_json_atomic(
                        &path,
                        &DetailPageFile {
                            version: DETAIL_STORE_VERSION,
                            saved_at_unix: now,
                            lang,
                            page,
                        },
                    );
                }
            }
        }
        if invalidate_detail {
            self.invalidate_detail(LibraryDetailKind::Playlist, target_id);
        }
    }

    /// Returns `(album_id, numeric_catalog_song_id)` pairs for cached albums
    /// that are missing either `artwork_url` or `bg_color` (e.g. after DAAP sync).
    pub fn albums_missing_artwork_or_bg(&self) -> Vec<(String, String)> {
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let (Some(albums), Some(songs)) = (guard.albums.as_ref(), guard.songs.as_ref()) else {
            return Vec::new();
        };
        let mut missing_ids: std::collections::HashSet<&str> = albums
            .iter()
            .filter(|a| a.artwork_url().is_empty() || a.bg_color().is_empty())
            .map(|a| a.id())
            .collect();
        if missing_ids.is_empty() {
            return Vec::new();
        }
        let mut out = Vec::with_capacity(missing_ids.len());
        for t in songs.iter() {
            if missing_ids.is_empty() {
                break;
            }
            let cat = t.catalog_id().trim();
            if cat.is_empty() || !cat.chars().all(|c| c.is_ascii_digit()) {
                continue;
            }
            let key = song_album_key(t);
            let matched_id = if !t.album_id().is_empty() && missing_ids.contains(t.album_id()) {
                Some(t.album_id().to_owned())
            } else if missing_ids.contains(key.as_ref()) {
                Some(key.into_owned())
            } else {
                None
            };
            if let Some(alb_id) = matched_id {
                missing_ids.remove(alb_id.as_str());
                out.push((alb_id, cat.to_owned()));
            }
        }
        out
    }

    /// IDs of cached library albums whose cover is missing or is a signed upload
    /// cover about to expire.
    pub fn uploaded_albums_needing_artwork(&self, now_unix: u64) -> Vec<String> {
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let Some(albums) = guard.albums.as_ref() else {
            return Vec::new();
        };
        albums
            .iter()
            .filter(|a| a.id().starts_with("l."))
            .filter(|a| {
                a.artwork_url().is_empty()
                    || signed_artwork_expiry_unix(a.artwork_url())
                        .is_some_and(|expiry| expiry <= now_unix + ARTWORK_RENEWAL_MARGIN_SECS)
            })
            .map(|a| a.id().to_owned())
            .collect()
    }

    /// Applies hydrated artwork URLs and `artwork_colors` onto cached songs, albums,
    /// and recently added. Keys are numeric catalog song IDs or library album IDs.
    /// Only missing and signed (expiring) covers are replaced.
    pub fn apply_hydrated_album_artworks(
        &self,
        updates: &HashMap<String, (String, Vec<String>)>,
    ) -> bool {
        if updates.is_empty() {
            return false;
        }
        let replaces = |current: &str, art: &str| {
            !art.is_empty()
                && current != art
                && (current.is_empty() || signed_artwork_expiry_unix(current).is_some())
        };
        let update_for = |catalog_id: &str, album_id: &str| {
            updates.get(catalog_id).or_else(|| updates.get(album_id))
        };
        let mut songs_to_write = None;
        let mut albums_to_write = None;
        let mut recent_to_write = None;
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            let mut album_art_map: HashMap<String, (String, String)> = updates
                .iter()
                .map(|(id, (art, colors))| {
                    let bg = colors.first().cloned().unwrap_or_default();
                    (id.clone(), (art.clone(), bg))
                })
                .collect();
            if let Some(songs) = guard.songs.as_mut() {
                let mut songs_changed = false;
                for t in songs.iter() {
                    let Some((art, colors)) = update_for(t.catalog_id(), t.album_id()) else {
                        continue;
                    };
                    if replaces(t.artwork_url(), art)
                        || (t.artwork_colors().next().is_none() && !colors.is_empty())
                    {
                        songs_changed = true;
                    }
                    let bg = colors.first().cloned().unwrap_or_default();
                    let key = song_album_key(t).into_owned();
                    album_art_map
                        .entry(key)
                        .or_insert_with(|| (art.clone(), bg.clone()));
                    if !t.album_id().is_empty() {
                        album_art_map
                            .entry(t.album_id().to_owned())
                            .or_insert_with(|| (art.clone(), bg));
                    }
                }
                if songs_changed {
                    let mut builder = SongListBuilder::default();
                    for t in songs.iter() {
                        let mut track = t.to_track();
                        if let Some((art, colors)) = update_for(&track.catalog_id, &track.album_id)
                        {
                            if replaces(&track.artwork_url, art) {
                                track.artwork_url = art.clone();
                            }
                            if track.artwork_colors.is_empty() && !colors.is_empty() {
                                track.artwork_colors = colors.clone();
                            }
                        }
                        builder.push(&track);
                    }
                    let updated = Arc::new(builder.finish());
                    *songs = Arc::clone(&updated);
                    songs_to_write = Some(updated);
                }
            }
            if !album_art_map.is_empty() {
                if let Some(list) = guard.albums.as_mut() {
                    let mut albums = list.to_vec();
                    let mut changed = false;
                    for a in albums.iter_mut() {
                        if let Some((art, bg)) = album_art_map.get(&a.id) {
                            if replaces(&a.artwork_url, art) {
                                a.artwork_url = art.clone();
                                changed = true;
                            }
                            if a.bg_color.is_empty() && !bg.is_empty() {
                                a.bg_color = bg.clone();
                                changed = true;
                            }
                        }
                    }
                    if changed {
                        *list = LockupList::from(albums.as_slice());
                        albums_to_write = Some(albums);
                    }
                }
                if let Some(recent) = guard.recently_added.as_mut() {
                    let mut changed = false;
                    for item in recent.iter_mut() {
                        if let Some((art, bg)) = album_art_map.get(&item.id) {
                            if replaces(&item.artwork_url, art) {
                                item.artwork_url = art.clone();
                                changed = true;
                            }
                            if item.bg_color.is_empty() && !bg.is_empty() {
                                item.bg_color = bg.clone();
                                changed = true;
                            }
                        }
                    }
                    if changed {
                        recent_to_write = Some(recent.clone());
                    }
                }
            }
        }
        let any_changed =
            songs_to_write.is_some() || albums_to_write.is_some() || recent_to_write.is_some();
        if let Some(dir) = self.root_dir.as_deref() {
            let now = now_unix_secs();
            if let Some(tracks) = songs_to_write {
                let _ = write_json_atomic(
                    &dir.join("songs.json"),
                    &SongsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        tracks,
                    },
                );
            }
            if let Some(items) = albums_to_write {
                let _ = write_json_atomic(
                    &dir.join("albums.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            if let Some(items) = recent_to_write {
                let _ = write_json_atomic(
                    &dir.join("recently_added.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
        }
        any_changed
    }

    pub fn local_artist_detail(&self, id: &str) -> Option<PageData> {
        let trimmed = id.trim();
        if trimmed.is_empty() {
            return None;
        }
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let songs = guard.songs.as_ref()?;
        let mut tracks: Vec<TrackItem> = songs
            .iter()
            .filter(|song| song_artist_key(*song) == trimmed)
            .map(|song| song.to_track())
            .collect();
        if tracks.is_empty() {
            return None;
        }
        tracks.sort_by(|a, b| {
            a.album_name
                .to_lowercase()
                .cmp(&b.album_name.to_lowercase())
                .then_with(|| a.disc_number.cmp(&b.disc_number))
                .then_with(|| a.track_number.cmp(&b.track_number))
                .then_with(|| a.title.to_lowercase().cmp(&b.title.to_lowercase()))
        });
        let matching_album_keys: HashSet<Cow<str>> = tracks.iter().map(track_album_key).collect();
        let mut artist_albums: Vec<LockupItem> = guard
            .albums
            .as_ref()
            .map(|albs| {
                albs.iter()
                    .filter(|a| matching_album_keys.contains(a.id()))
                    .map(|a| a.to_item())
                    .collect()
            })
            .unwrap_or_default();
        artist_albums.sort_by_key(|a| a.title.to_lowercase());

        let cached_artist = guard
            .artists
            .as_ref()
            .and_then(|arts| arts.iter().find(|a| a.id() == trimmed));
        let first = tracks.first()?;
        let title = cached_artist
            .map(|a| a.title().to_owned())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| first.artist_name.clone());
        let artwork_url = cached_artist
            .map(|a| a.artwork_url().to_owned())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                tracks
                    .iter()
                    .find(|t| !t.artwork_url.is_empty())
                    .map(|t| t.artwork_url.clone())
            })
            .unwrap_or_default();

        let mut shelves = Vec::new();
        if !artist_albums.is_empty() {
            shelves.push(ShelfSection {
                id: format!("library-artist-albums-{trimmed}"),
                title: "Albums".into(),
                kind: "lockup".into(),
                items: artist_albums,
                ..Default::default()
            });
        }
        Some(PageData {
            title,
            subtitle: "Artist".into(),
            artist_id: trimmed.to_owned(),
            artwork_url,
            resource_id: trimmed.to_owned(),
            resource_kind: "library-artists".into(),
            in_library: true,
            shelves,
            tracks,
            ..Default::default()
        })
    }

    pub fn find_daap_container_id(&self, id: &str) -> Option<u32> {
        let trimmed = id.trim();
        if trimmed.is_empty() {
            return None;
        }
        if let Some(rest) = trimmed.strip_prefix("daap.pl.")
            && let Ok(parsed) = rest.parse::<u32>()
            && parsed > 0
        {
            return Some(parsed);
        }
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        for (&daap_id, stored_id) in &guard.meta.daap_container_id_map {
            if daap_id > 0 && stored_id == trimmed {
                return Some(daap_id);
            }
        }
        if let Some(playlists) = guard.playlists.as_ref()
            && let Some(matched) = find_playlist_recursive(playlists, trimmed)
        {
            for (&daap_id, stored_id) in &guard.meta.daap_container_id_map {
                if daap_id > 0 && stored_id == &matched.id {
                    return Some(daap_id);
                }
            }
        }
        None
    }

    pub fn is_playlist_editable(&self, id: &str) -> Option<bool> {
        let trimmed = id.trim();
        if trimmed.is_empty() {
            return None;
        }
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        guard
            .playlists
            .as_ref()
            .and_then(|pls| find_playlist_recursive(pls, trimmed))
            .map(|p| p.can_edit)
    }

    /// Updates collaboration metadata (`has_collaboration`, `is_collaborative_host`,
    /// `catalog_id`) on a cached playlist (including inside nested folders) and
    /// persists `playlists.json` when changed.
    pub fn update_playlist_collaboration_meta(
        &self,
        id: &str,
        has_collaboration: bool,
        is_collaborative_host: bool,
        catalog_id: &str,
    ) {
        let trimmed = id.trim();
        if trimmed.is_empty() {
            return;
        }
        fn update_rec(
            items: &mut [LockupItem],
            id: &str,
            has_collaboration: bool,
            is_collaborative_host: bool,
            catalog_id: &str,
        ) -> bool {
            let mut changed = false;
            for item in items.iter_mut() {
                if item.id == id || (!item.catalog_id.is_empty() && item.catalog_id == id) {
                    if item.has_collaboration != has_collaboration {
                        item.has_collaboration = has_collaboration;
                        changed = true;
                    }
                    if item.is_collaborative_host != is_collaborative_host {
                        item.is_collaborative_host = is_collaborative_host;
                        changed = true;
                    }
                    if !has_collaboration {
                        if !item.collaboration_invite_url.is_empty() {
                            item.collaboration_invite_url.clear();
                            changed = true;
                        }
                        if item.collaboration_invite_type != 0 {
                            item.collaboration_invite_type = 0;
                            changed = true;
                        }
                        if item.collaboration_invite_expiration != 0 {
                            item.collaboration_invite_expiration = 0;
                            changed = true;
                        }
                    }
                    if !catalog_id.is_empty() && item.catalog_id != catalog_id {
                        item.catalog_id = catalog_id.to_owned();
                        changed = true;
                    }
                }
                if !item.children.is_empty()
                    && update_rec(
                        &mut item.children,
                        id,
                        has_collaboration,
                        is_collaborative_host,
                        catalog_id,
                    )
                {
                    changed = true;
                }
            }
            changed
        }
        let playlists_to_write = {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.playlists.as_mut().and_then(|pls| {
                update_rec(
                    pls,
                    trimmed,
                    has_collaboration,
                    is_collaborative_host,
                    catalog_id.trim(),
                )
                .then(|| pls.clone())
            })
        };
        if let Some(items) = playlists_to_write
            && let Some(dir) = self.root_dir.as_deref()
        {
            let _ = write_json_atomic(
                &dir.join("playlists.json"),
                &LockupsFile {
                    version: LIBRARY_STORE_VERSION,
                    saved_at_unix: now_unix_secs(),
                    items,
                },
            );
        }
    }

    /// Persists updated collaboration invite URL and/or invite type on a cached playlist
    /// (including inside nested folders) so reopening Manage Collaboration reuses the
    /// current invite link without regenerating it.
    pub fn update_playlist_collaboration_invite(
        &self,
        id: &str,
        invite_url: Option<&str>,
        invite_type: Option<u32>,
    ) {
        let trimmed = id.trim();
        if trimmed.is_empty() {
            return;
        }
        fn update_rec(
            items: &mut [LockupItem],
            id: &str,
            invite_url: Option<&str>,
            invite_type: Option<u32>,
        ) -> bool {
            let mut changed = false;
            for item in items.iter_mut() {
                if item.id == id || (!item.catalog_id.is_empty() && item.catalog_id == id) {
                    if let Some(url) = invite_url {
                        let u = url.trim();
                        if item.collaboration_invite_url != u {
                            item.collaboration_invite_url = u.to_owned();
                            changed = true;
                        }
                    }
                    if let Some(itype) = invite_type
                        && item.collaboration_invite_type != itype
                    {
                        item.collaboration_invite_type = itype;
                        changed = true;
                    }
                }
                if !item.children.is_empty()
                    && update_rec(&mut item.children, id, invite_url, invite_type)
                {
                    changed = true;
                }
            }
            changed
        }
        let playlists_to_write = {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.playlists.as_mut().and_then(|pls| {
                update_rec(pls, trimmed, invite_url, invite_type).then(|| pls.clone())
            })
        };
        if let Some(items) = playlists_to_write
            && let Some(dir) = self.root_dir.as_deref()
        {
            let _ = write_json_atomic(
                &dir.join("playlists.json"),
                &LockupsFile {
                    version: LIBRARY_STORE_VERSION,
                    saved_at_unix: now_unix_secs(),
                    items,
                },
            );
        }
    }

    pub fn local_playlist_detail(&self, id: &str, fetched_tracks: Vec<TrackItem>) -> PageData {
        let trimmed = id.trim();
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let cached_pl = guard
            .playlists
            .as_ref()
            .and_then(|pls| find_playlist_recursive(pls, trimmed));

        let parse_daap_id = |raw: &str| raw.strip_prefix("daap.")?.parse::<u32>().ok();
        let mapped_id = |raw: &str| {
            let daap_id = parse_daap_id(raw)?;
            guard.meta.daap_item_id_map.get(&daap_id)
        };
        let wanted: HashSet<&str> = fetched_tracks
            .iter()
            .flat_map(|t| {
                [
                    t.id.as_str(),
                    t.catalog_id.as_str(),
                    mapped_id(&t.id).map_or("", String::as_str),
                ]
            })
            .filter(|id| !id.is_empty())
            .collect();
        let mut by_id: HashMap<String, Arc<TrackItem>> = HashMap::new();
        let mut by_cat: HashMap<String, Arc<TrackItem>> = HashMap::new();
        let mut keep = |track: TrackItem| {
            let track = Arc::new(track);
            if !track.id.is_empty() {
                by_id.insert(track.id.clone(), Arc::clone(&track));
            }
            if !track.catalog_id.is_empty() {
                by_cat.insert(track.catalog_id.clone(), track);
            }
        };
        for song in guard.songs.iter().flat_map(|songs| songs.iter()) {
            if wanted.contains(song.id()) || wanted.contains(song.catalog_id()) {
                keep(song.to_track());
            }
        }
        for t in guard.music_videos.iter().flat_map(|(_, tracks)| tracks) {
            if wanted.contains(t.id.as_str()) || wanted.contains(t.catalog_id.as_str()) {
                keep(t.clone());
            }
        }
        let tracks: Vec<TrackItem> = fetched_tracks
            .into_iter()
            .map(|mut t| {
                let playlist_only =
                    parse_daap_id(&t.id).and_then(|did| guard.playlist_only_songs.get(&did));
                let cached = by_id
                    .get(&t.id)
                    .map(Arc::as_ref)
                    .or_else(|| by_id.get(mapped_id(&t.id)?).map(Arc::as_ref))
                    .or(playlist_only)
                    .or_else(|| by_cat.get(&t.catalog_id).map(Arc::as_ref));
                if let Some(c) = cached {
                    t.in_library = c.in_library;
                    if (t.id.is_empty() || t.id.starts_with("daap."))
                        && !c.id.is_empty()
                        && !c.id.starts_with("daap.")
                    {
                        t.id = c.id.clone();
                    }
                    if t.catalog_id.is_empty() && !c.catalog_id.is_empty() {
                        t.catalog_id = c.catalog_id.clone();
                    }
                    if t.title.is_empty() && !c.title.is_empty() {
                        t.title = c.title.clone();
                    }
                    if t.artist_name.is_empty() && !c.artist_name.is_empty() {
                        t.artist_name = c.artist_name.clone();
                    }
                    if t.album_name.is_empty() && !c.album_name.is_empty() {
                        t.album_name = c.album_name.clone();
                    }
                    if t.duration_ms == 0 && c.duration_ms > 0 {
                        t.duration_ms = c.duration_ms;
                    }
                    if t.artwork_url.is_empty() && !c.artwork_url.is_empty() {
                        t.artwork_url = c.artwork_url.clone();
                    }
                    if t.artwork_colors.is_empty() && !c.artwork_colors.is_empty() {
                        t.artwork_colors = c.artwork_colors.clone();
                    }
                    if t.artist_id.is_empty() && !c.artist_id.is_empty() {
                        t.artist_id = c.artist_id.clone();
                    }
                    if t.artists.is_empty() && !c.artists.is_empty() {
                        t.artists = c.artists.clone();
                    }
                    if t.album_id.is_empty() && !c.album_id.is_empty() {
                        t.album_id = c.album_id.clone();
                    }
                    if t.preview_url.is_empty() && !c.preview_url.is_empty() {
                        t.preview_url = c.preview_url.clone();
                    }
                    if t.share_url.is_empty() && !c.share_url.is_empty() {
                        t.share_url = c.share_url.clone();
                    }
                    if !t.is_favorited && c.is_favorited {
                        t.is_favorited = true;
                    }
                    if t.rating == 0 && c.rating != 0 {
                        t.rating = c.rating;
                    }
                    if !t.is_explicit && c.is_explicit {
                        t.is_explicit = true;
                    }
                    if t.composer_name.is_empty() && !c.composer_name.is_empty() {
                        t.composer_name = c.composer_name.clone();
                    }
                    if t.genre_names.is_empty() && !c.genre_names.is_empty() {
                        t.genre_names = c.genre_names.clone();
                    }
                    if t.date_added_unix == 0 && c.date_added_unix > 0 {
                        t.date_added_unix = c.date_added_unix;
                    }
                    if !t.is_compilation && c.is_compilation {
                        t.is_compilation = true;
                    }
                }
                t
            })
            .collect();

        let title = cached_pl
            .map(|p| p.title.clone())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| "Playlist".into());
        let subtitle = cached_pl
            .map(|p| p.subtitle.clone())
            .unwrap_or_else(|| "Playlist".into());
        let has_custom_artwork = cached_pl.is_some_and(|p| !p.artwork_url.is_empty());
        let artwork_url = cached_pl
            .map(|p| p.artwork_url.clone())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                tracks
                    .iter()
                    .find(|t| !t.artwork_url.is_empty())
                    .map(|t| t.artwork_url.clone())
            })
            .unwrap_or_default();
        let bg_color = cached_pl
            .map(|p| p.bg_color.clone())
            .filter(|s| !s.is_empty())
            .or_else(|| {
                if has_custom_artwork {
                    None
                } else {
                    tracks
                        .iter()
                        .find_map(|t| t.artwork_colors.first().cloned())
                }
            })
            .unwrap_or_default();
        let is_dark_ambient = is_hex_color_dark(&bg_color);
        let catalog_id = cached_pl.map(|p| p.catalog_id.clone()).unwrap_or_default();
        let editorial_notes = cached_pl.map(|p| p.description.clone()).unwrap_or_default();
        let is_favorited = cached_pl.map(|p| p.is_favorited).unwrap_or(false);
        let has_collaboration = cached_pl.map(|p| p.has_collaboration).unwrap_or(false);
        let is_collaborative_host = cached_pl
            .map(|p| p.is_collaborative_host)
            .unwrap_or(false);
        let collaboration_invite_url = cached_pl
            .map(|p| p.collaboration_invite_url.clone())
            .unwrap_or_default();
        let collaboration_invite_type = cached_pl
            .map(|p| p.collaboration_invite_type)
            .unwrap_or(0);
        let collaboration_invite_expiration = cached_pl
            .map(|p| p.collaboration_invite_expiration)
            .unwrap_or(0);
        let is_public = cached_pl.map(|p| p.is_public).unwrap_or(false);
        let share_url = cached_pl.map(|p| p.share_url.clone()).unwrap_or_default();
        let can_edit = cached_pl.map(|p| p.can_edit).unwrap_or(false);

        PageData {
            title,
            subtitle,
            artwork_url,
            bg_color,
            is_dark_ambient,
            editorial_notes,
            resource_id: trimmed.to_owned(),
            resource_kind: "library-playlists".into(),
            catalog_id,
            in_library: true,
            is_favorited,
            can_edit,
            is_public,
            has_collaboration,
            is_collaborative_host,
            collaboration_invite_url,
            collaboration_invite_type,
            collaboration_invite_expiration,
            share_url,
            tracks,
            ..Default::default()
        }
    }

    pub fn local_playlist_folder(&self, id: &str) -> Option<PageData> {
        let trimmed = id.trim();
        if trimmed.is_empty() {
            return None;
        }
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let playlists = guard.playlists.as_ref()?;
        fn find_folder<'a>(items: &'a [LockupItem], id: &str) -> Option<&'a LockupItem> {
            for item in items {
                if item.id == id {
                    return Some(item);
                }
                if let Some(found) = find_folder(&item.children, id) {
                    return Some(found);
                }
            }
            None
        }
        let folder = find_folder(playlists, trimmed)?;
        let shelves = if folder.children.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: format!("library-folder-{trimmed}"),
                title: folder.title.clone(),
                kind: "lockup".into(),
                items: folder.children.clone(),
                ..Default::default()
            }]
        };
        Some(PageData {
            title: folder.title.clone(),
            subtitle: "Folder".into(),
            resource_id: trimmed.to_owned(),
            resource_kind: "library-playlist-folders".into(),
            in_library: true,
            shelves,
            ..Default::default()
        })
    }

    pub fn save_songs_shared(&self, tracks: Arc<SongList>) {
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.songs = Some(Arc::clone(&tracks));
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let file = SongsFile {
                version: LIBRARY_STORE_VERSION,
                saved_at_unix: now_unix_secs(),
                tracks,
            };
            let _ = write_json_atomic(&dir.join("songs.json"), &file);
        }
    }

    pub fn save_albums(&self, mut items: Vec<LockupItem>) {
        self.fill_album_items_from_songs(&mut items);
        let list = LockupList::from(items.as_slice());
        let file = LockupsFile {
            version: LIBRARY_STORE_VERSION,
            saved_at_unix: now_unix_secs(),
            items,
        };
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.albums = Some(list);
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let _ = write_json_atomic(&dir.join("albums.json"), &file);
        }
    }

    fn fill_album_items_from_songs(&self, items: &mut [LockupItem]) {
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        if let Some(songs) = guard.songs.as_deref() {
            fill_album_metadata_from_songs(items, songs);
        }
    }

    pub fn save_artists(&self, items: Vec<LockupItem>) {
        let list = LockupList::from(items.as_slice());
        let file = LockupsFile {
            version: LIBRARY_STORE_VERSION,
            saved_at_unix: now_unix_secs(),
            items,
        };
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.artists = Some(list);
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let _ = write_json_atomic(&dir.join("artists.json"), &file);
        }
    }

    pub fn save_playlists(&self, items: Vec<LockupItem>) {
        let file = LockupsFile {
            version: LIBRARY_STORE_VERSION,
            saved_at_unix: now_unix_secs(),
            items: items.clone(),
        };
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.playlists = Some(items);
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let _ = write_json_atomic(&dir.join("playlists.json"), &file);
        }
    }

    pub fn save_made_for_you(&self, items: Vec<LockupItem>) {
        let file = LockupsFile {
            version: LIBRARY_STORE_VERSION,
            saved_at_unix: now_unix_secs(),
            items: items.clone(),
        };
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.made_for_you = Some(items);
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let _ = write_json_atomic(&dir.join("made_for_you.json"), &file);
        }
    }

    pub fn save_recently_added(&self, mut items: Vec<LockupItem>) {
        self.fill_album_items_from_songs(&mut items);
        let file = LockupsFile {
            version: LIBRARY_STORE_VERSION,
            saved_at_unix: now_unix_secs(),
            items: items.clone(),
        };
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.recently_added = Some(items);
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let _ = write_json_atomic(&dir.join("recently_added.json"), &file);
        }
    }

    pub fn save_music_videos(&self, items: Vec<LockupItem>, tracks: Vec<TrackItem>) {
        let file = MusicVideosFile {
            version: LIBRARY_STORE_VERSION,
            saved_at_unix: now_unix_secs(),
            items: items.clone(),
            tracks: tracks.clone(),
        };
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.music_videos = Some((items, tracks));
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let _ = write_json_atomic(&dir.join("music_videos.json"), &file);
        }
    }

    pub fn songs_all(&self) -> Option<Arc<SongList>> {
        self.load_from_disk_if_needed();
        self.inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .songs
            .clone()
    }

    pub fn songs_window(&self, offset: usize, limit: usize) -> Option<(Vec<TrackItem>, usize)> {
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let songs = guard.songs.as_ref()?;
        let window: Vec<TrackItem> = (offset..songs.len())
            .take(limit)
            .filter_map(|index| songs.get(index))
            .map(|song| song.to_track())
            .collect();
        let count = window.len();
        Some((window, count))
    }

    pub fn playlists_items(&self) -> Option<Vec<LockupItem>> {
        self.load_from_disk_if_needed();
        self.inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .playlists
            .as_deref()
            .map(filter_named_playlists)
    }

    pub fn recently_added_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let mut items = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .recently_added
            .clone()?;
        self.fill_album_items_from_songs(&mut items);
        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "library-recently-added".into(),
                title: "Recently Added".into(),
                kind: "lockup".into(),
                items,
                tracks: Vec::new(),
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "Recently Added".into(),
            shelves,
            ..Default::default()
        })
    }

    pub fn albums_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let mut items = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .albums
            .as_ref()?
            .to_vec();
        self.fill_album_items_from_songs(&mut items);
        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "library-albums".into(),
                title: "Albums".into(),
                kind: "lockup".into(),
                items,
                tracks: Vec::new(),
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "Albums".into(),
            shelves,
            ..Default::default()
        })
    }

    pub fn artists_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let items = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .artists
            .as_ref()?
            .to_vec();
        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "library-artists".into(),
                title: "Artists".into(),
                kind: "lockup".into(),
                items,
                tracks: Vec::new(),
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "Artists".into(),
            shelves,
            ..Default::default()
        })
    }

    pub fn playlists_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let items = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .playlists
            .as_deref()
            .map(filter_named_playlists)?;
        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "library-folder-p.playlistsroot".into(),
                title: "All Playlists".into(),
                kind: "lockup".into(),
                items,
                tracks: Vec::new(),
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "All Playlists".into(),
            shelves,
            ..Default::default()
        })
    }

    pub fn made_for_you_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let items = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .made_for_you
            .clone()?;
        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "library-made-for-you".into(),
                title: "Made for You".into(),
                kind: "lockup".into(),
                items,
                tracks: Vec::new(),
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "Made for You".into(),
            shelves,
            ..Default::default()
        })
    }

    pub fn music_videos_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let (items, tracks) = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .music_videos
            .clone()?;
        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "lib-music-videos".into(),
                title: "Music Videos".into(),
                kind: "lockup".into(),
                items,
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "Music Videos".into(),
            subtitle: if tracks.is_empty() {
                "Music videos you add to your library will appear here.".into()
            } else {
                format!("{} videos", tracks.len())
            },
            shelves,
            tracks,
            ..Default::default()
        })
    }

    pub fn composers_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let songs = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .songs
            .clone()?;
        let mut by_composer: HashMap<String, (usize, String)> = HashMap::new();
        for t in songs.iter() {
            let name = t.composer_name().trim();
            if name.is_empty() {
                continue;
            }
            let entry = by_composer
                .entry(name.to_owned())
                .or_insert_with(|| (0, String::new()));
            entry.0 += 1;
            if entry.1.is_empty() && !t.artwork_url().is_empty() {
                entry.1 = t.artwork_url().to_owned();
            }
        }
        let mut items: Vec<LockupItem> = by_composer
            .into_iter()
            .map(|(name, (count, artwork_url))| {
                let encoded: String =
                    url::form_urlencoded::byte_serialize(name.as_bytes()).collect();
                LockupItem {
                    id: format!("composer:{name}"),
                    kind: "library-composers".into(),
                    title: name,
                    subtitle: if count == 1 {
                        "1 song".into()
                    } else {
                        format!("{count} songs")
                    },
                    artwork_url,
                    route_path: format!("/search?term={encoded}"),
                    ..Default::default()
                }
            })
            .collect();
        items.sort_by_key(|a| a.title.to_lowercase());
        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "library-composers".into(),
                title: "Composers".into(),
                kind: "lockup".into(),
                items,
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "Composers".into(),
            shelves,
            ..Default::default()
        })
    }

    pub fn genres_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let songs = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .songs
            .clone()?;
        let mut by_genre: HashMap<String, (usize, String)> = HashMap::new();
        for t in songs.iter() {
            let Some(genre) = t
                .genre_names()
                .next()
                .map(str::trim)
                .filter(|g| !g.is_empty())
            else {
                continue;
            };
            let entry = by_genre
                .entry(genre.to_owned())
                .or_insert_with(|| (0, String::new()));
            entry.0 += 1;
            if entry.1.is_empty() && !t.artwork_url().is_empty() {
                entry.1 = t.artwork_url().to_owned();
            }
        }
        let mut items: Vec<LockupItem> = by_genre
            .into_iter()
            .map(|(name, (count, artwork_url))| {
                let encoded: String =
                    url::form_urlencoded::byte_serialize(name.as_bytes()).collect();
                LockupItem {
                    id: format!("genre:{name}"),
                    kind: "library-genres".into(),
                    title: name,
                    subtitle: if count == 1 {
                        "1 song".into()
                    } else {
                        format!("{count} songs")
                    },
                    artwork_url,
                    route_path: format!("/search?term={encoded}"),
                    ..Default::default()
                }
            })
            .collect();
        items.sort_by_key(|a| a.title.to_lowercase());
        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "library-genres".into(),
                title: "Genres".into(),
                kind: "lockup".into(),
                items,
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "Genres".into(),
            shelves,
            ..Default::default()
        })
    }

    pub fn compilations_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let mut albums = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .albums
            .as_ref()?
            .to_vec();
        self.fill_album_items_from_songs(&mut albums);
        let items: Vec<LockupItem> = albums
            .into_iter()
            .filter(|a| a.is_compilation || a.subtitle.eq_ignore_ascii_case("Various Artists"))
            .collect();
        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "library-compilations".into(),
                title: "Compilations".into(),
                kind: "lockup".into(),
                items,
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "Compilations".into(),
            shelves,
            ..Default::default()
        })
    }

    pub fn tv_and_movies_page(&self) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let (items, tracks) = self
            .inner
            .read()
            .unwrap_or_else(|e| e.into_inner())
            .music_videos
            .clone()
            .unwrap_or_default();
        let tv_items: Vec<LockupItem> = items
            .into_iter()
            .filter(|it| {
                matches!(
                    it.kind.as_str(),
                    "tv-episodes" | "tv-shows" | "music-movies" | "uploaded-videos"
                )
            })
            .collect();
        let tv_tracks: Vec<TrackItem> = tracks
            .into_iter()
            .filter(|t| {
                matches!(
                    t.kind.as_str(),
                    "tv-episodes" | "tv-shows" | "music-movies" | "uploaded-videos"
                )
            })
            .collect();
        let shelves = if tv_items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: "library-tv-and-movies".into(),
                title: "TV & Movies".into(),
                kind: "lockup".into(),
                items: tv_items,
                ..Default::default()
            }]
        };
        Some(PageData {
            title: "TV & Movies".into(),
            subtitle: if tv_tracks.is_empty() && shelves.is_empty() {
                "TV shows and movies you add to your library will appear here.".into()
            } else {
                String::new()
            },
            shelves,
            tracks: tv_tracks,
            ..Default::default()
        })
    }

    pub fn get_detail(&self, kind: LibraryDetailKind, id: &str, lang: &str) -> Option<PageData> {
        if id.is_empty() {
            return None;
        }
        {
            let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
            if let Some((cached_lang, page)) = guard.details.get(&(kind, id.to_owned()))
                && cached_lang == lang
            {
                return Some(page.clone());
            }
        }
        let path = self.detail_file_path(kind, id)?;
        let file = read_json::<DetailPageFile>(&path)
            .filter(|f| f.version == DETAIL_STORE_VERSION && f.lang == lang)?;
        let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
        guard
            .details
            .insert((kind, id.to_owned()), (file.lang, file.page.clone()));
        Some(file.page)
    }

    pub fn save_detail(&self, kind: LibraryDetailKind, id: &str, lang: &str, page: PageData) {
        if id.is_empty() {
            return;
        }
        let file = DetailPageFile {
            version: DETAIL_STORE_VERSION,
            saved_at_unix: now_unix_secs(),
            lang: lang.to_owned(),
            page: page.clone(),
        };
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard
                .details
                .insert((kind, id.to_owned()), (lang.to_owned(), page));
        }
        if let Some(path) = self.detail_file_path(kind, id) {
            let _ = write_json_atomic(&path, &file);
        }
    }

    pub fn invalidate_detail(&self, kind: LibraryDetailKind, id: &str) {
        if id.is_empty() {
            return;
        }
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.details.remove(&(kind, id.to_owned()));
        }
        if let Some(path) = self.detail_file_path(kind, id) {
            let _ = std::fs::remove_file(path);
        }
    }

    pub fn invalidate_details_of_kind(&self, kind: LibraryDetailKind) {
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            guard.details.retain(|(k, _), _| *k != kind);
        }
        let Some(details_dir) = self.root_dir.as_deref().map(|d| d.join("details")) else {
            return;
        };
        let prefix = format!("{}_", kind.file_prefix());
        if let Ok(entries) = std::fs::read_dir(&details_dir) {
            for entry in entries.flatten() {
                if let Some(name) = entry.file_name().to_str()
                    && name.starts_with(&prefix)
                {
                    let _ = std::fs::remove_file(entry.path());
                }
            }
        }
    }

    /// Called after a library sync with the collections that refetched successfully,
    /// so one failed collection doesn't leave the others' detail pages stale.
    pub fn invalidate_details_after_sync(
        &self,
        synced: &[LibraryCollection],
        playlist_fingerprints: &[(String, String)],
        force_full: bool,
    ) {
        if synced.contains(&LibraryCollection::Albums) {
            self.invalidate_details_of_kind(LibraryDetailKind::Album);
        }
        if synced.contains(&LibraryCollection::Artists) {
            self.invalidate_details_of_kind(LibraryDetailKind::Artist);
        }
        if synced.contains(&LibraryCollection::Playlists) {
            self.invalidate_details_of_kind(LibraryDetailKind::PlaylistFolder);
            if force_full {
                self.invalidate_details_of_kind(LibraryDetailKind::Playlist);
            }
        }
        self.invalidate_changed_playlist_details(playlist_fingerprints);
    }

    pub fn invalidate_changed_playlist_details(
        &self,
        new_fingerprints: &[(String, String)],
    ) -> Vec<String> {
        let old_map: HashMap<String, String> = {
            let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
            guard.meta.playlist_fingerprints.iter().cloned().collect()
        };
        let new_map: HashMap<&str, &str> = new_fingerprints
            .iter()
            .map(|(id, ts)| (id.as_str(), ts.as_str()))
            .collect();

        let mut changed = Vec::new();
        for (id, old_ts) in &old_map {
            match new_map.get(id.as_str()) {
                Some(new_ts) if *new_ts == old_ts.as_str() => {}
                _ => changed.push(id.clone()),
            }
        }
        for (id, _) in new_fingerprints {
            if !old_map.contains_key(id) {
                changed.push(id.clone());
            }
        }
        for id in &changed {
            self.invalidate_detail(LibraryDetailKind::Playlist, id);
        }
        changed
    }

    pub fn search_local(&self, term: &str) -> Option<PageData> {
        self.load_from_disk_if_needed();
        let guard = self.inner.read().unwrap_or_else(|e| e.into_inner());
        let has_any = guard.songs.is_some()
            || guard.albums.is_some()
            || guard.artists.is_some()
            || guard.playlists.is_some()
            || guard.music_videos.is_some();
        if !has_any {
            return None;
        }

        let mut query = LibraryQuery::new(term);
        let mut shelves = Vec::new();

        if !query.is_empty() {
            if let Some(songs) = guard.songs.as_ref() {
                let tracks = query.rank_songs(songs, SEARCH_RESULT_LIMIT);
                if !tracks.is_empty() {
                    shelves.push(ShelfSection {
                        id: "library-search-songs".into(),
                        title: "Songs".into(),
                        kind: "song_grid".into(),
                        items: Vec::new(),
                        tracks,
                        ..Default::default()
                    });
                }
            }

            if let Some(albums) = guard.albums.as_ref() {
                let items = query.rank_lockups(albums, SEARCH_RESULT_LIMIT);
                if !items.is_empty() {
                    shelves.push(ShelfSection {
                        id: "library-search-library-albums".into(),
                        title: "Albums".into(),
                        kind: "lockup".into(),
                        items,
                        tracks: Vec::new(),
                        ..Default::default()
                    });
                }
            }

            if let Some(artists) = guard.artists.as_ref() {
                let items = query.rank_lockups(artists, SEARCH_RESULT_LIMIT);
                if !items.is_empty() {
                    shelves.push(ShelfSection {
                        id: "library-search-library-artists".into(),
                        title: "Artists".into(),
                        kind: "lockup".into(),
                        items,
                        tracks: Vec::new(),
                        ..Default::default()
                    });
                }
            }

            if let Some((videos, _)) = guard.music_videos.as_ref() {
                let items: Vec<LockupItem> = query
                    .rank_items(videos, SEARCH_RESULT_LIMIT)
                    .into_iter()
                    .map(|mut l| {
                        l.aspect_ratio = "wide".into();
                        l
                    })
                    .collect();
                if !items.is_empty() {
                    shelves.push(ShelfSection {
                        id: "library-search-library-music-videos".into(),
                        title: "Music Videos".into(),
                        kind: "lockup".into(),
                        items,
                        tracks: Vec::new(),
                        ..Default::default()
                    });
                }
            }

            if let Some(playlists) = guard.playlists.as_ref() {
                let items = query.rank_items(playlists, SEARCH_RESULT_LIMIT);
                if !items.is_empty() {
                    shelves.push(ShelfSection {
                        id: "library-search-library-playlists".into(),
                        title: "Playlists".into(),
                        kind: "lockup".into(),
                        items,
                        tracks: Vec::new(),
                        ..Default::default()
                    });
                }
            }
        }

        Some(PageData {
            title: format!("Results for “{term}”"),
            subtitle: "Your Library".into(),
            shelves,
            ..Default::default()
        })
    }

    pub fn remove_item_locally(&self, id: &str) {
        if id.is_empty() {
            return;
        }
        let mut songs_to_write = None;
        let mut albums_to_write = None;
        let mut playlists_to_write = None;
        let mut made_for_you_to_write = None;
        let mut recent_to_write = None;
        let mut videos_to_write = None;
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            if let Some(songs) = guard.songs.as_mut() {
                let is_removed =
                    |song: &Song| [song.id(), song.catalog_id(), song.album_id()].contains(&id);
                if songs.iter().any(|song| is_removed(&song)) {
                    let kept = songs.iter().filter(|song| !is_removed(song));
                    *songs = Arc::new(kept.map(|song| song.to_track()).collect());
                    songs_to_write = Some(Arc::clone(songs));
                }
            }
            if let Some(list) = guard.albums.as_mut() {
                let mut albums = list.to_vec();
                albums.retain(|a| a.id != id && a.catalog_id != id);
                if albums.len() != list.len() {
                    *list = LockupList::from(albums.as_slice());
                    albums_to_write = Some(albums);
                }
            }
            if let Some(playlists) = guard.playlists.as_mut() {
                let before = playlists.len();
                playlists.retain(|p| p.id != id && p.catalog_id != id);
                if playlists.len() != before {
                    playlists_to_write = Some(playlists.clone());
                }
            }
            if let Some(mfy) = guard.made_for_you.as_mut() {
                let before = mfy.len();
                mfy.retain(|p| p.id != id && p.catalog_id != id);
                if mfy.len() != before {
                    made_for_you_to_write = Some(mfy.clone());
                }
            }
            if let Some(recent) = guard.recently_added.as_mut() {
                let before = recent.len();
                recent.retain(|r| r.id != id && r.catalog_id != id);
                if recent.len() != before {
                    recent_to_write = Some(recent.clone());
                }
            }
            if let Some((items, tracks)) = guard.music_videos.as_mut() {
                let before = items.len() + tracks.len();
                items.retain(|v| v.id != id && v.catalog_id != id);
                tracks.retain(|t| t.id != id && t.catalog_id != id);
                if items.len() + tracks.len() != before {
                    videos_to_write = Some((items.clone(), tracks.clone()));
                }
            }
        }
        self.invalidate_detail(LibraryDetailKind::Album, id);
        self.invalidate_detail(LibraryDetailKind::Artist, id);
        self.invalidate_detail(LibraryDetailKind::Playlist, id);
        self.invalidate_detail(LibraryDetailKind::PlaylistFolder, id);

        if let Some(dir) = self.root_dir.as_deref() {
            let now = now_unix_secs();
            if let Some(tracks) = songs_to_write {
                let _ = write_json_atomic(
                    &dir.join("songs.json"),
                    &SongsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        tracks,
                    },
                );
            }
            if let Some(items) = albums_to_write {
                let _ = write_json_atomic(
                    &dir.join("albums.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            if let Some(items) = playlists_to_write {
                let _ = write_json_atomic(
                    &dir.join("playlists.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            if let Some(items) = made_for_you_to_write {
                let _ = write_json_atomic(
                    &dir.join("made_for_you.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            if let Some(items) = recent_to_write {
                let _ = write_json_atomic(
                    &dir.join("recently_added.json"),
                    &LockupsFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                    },
                );
            }
            if let Some((items, tracks)) = videos_to_write {
                let _ = write_json_atomic(
                    &dir.join("music_videos.json"),
                    &MusicVideosFile {
                        version: LIBRARY_STORE_VERSION,
                        saved_at_unix: now,
                        items,
                        tracks,
                    },
                );
            }
        }
    }

    pub fn clear_all(&self) {
        {
            let mut guard = self.inner.write().unwrap_or_else(|e| e.into_inner());
            *guard = LibraryStoreInner {
                loaded_from_disk: true,
                ..Default::default()
            };
        }
        if let Some(dir) = self.root_dir.as_deref() {
            let _ = std::fs::remove_dir_all(dir);
        }
    }

    fn detail_file_path(&self, kind: LibraryDetailKind, id: &str) -> Option<PathBuf> {
        let dir = self.root_dir.as_deref()?;
        let safe_id: String = id
            .chars()
            .map(|c| {
                if c.is_ascii_alphanumeric() || c == '.' || c == '-' || c == '_' {
                    c
                } else {
                    '_'
                }
            })
            .collect();
        Some(
            dir.join("details")
                .join(format!("{}_{safe_id}.json", kind.file_prefix())),
        )
    }
}

fn filter_named_playlists(items: &[LockupItem]) -> Vec<LockupItem> {
    items
        .iter()
        .filter(|item| !item.title.trim().is_empty())
        .map(|item| {
            let mut cloned = item.clone();
            if !cloned.children.is_empty() {
                cloned.children = filter_named_playlists(&cloned.children);
            }
            cloned
        })
        .collect()
}

fn find_playlist_recursive<'a>(items: &'a [LockupItem], id: &str) -> Option<&'a LockupItem> {
    for item in items {
        if item.id == id || (!item.catalog_id.is_empty() && item.catalog_id == id) {
            return Some(item);
        }
        if !item.children.is_empty()
            && let Some(found) = find_playlist_recursive(&item.children, id)
        {
            return Some(found);
        }
    }
    None
}

fn srgb_to_linear(channel: u8) -> f64 {
    let v = f64::from(channel) / 255.0;
    if v <= 0.04045 {
        v / 12.92
    } else {
        ((v + 0.055) / 1.055).powf(2.4)
    }
}

pub fn is_hex_color_dark(hex: &str) -> bool {
    let h = hex.trim().trim_start_matches('#');
    if h.len() != 6 {
        return false;
    }
    let Ok(r) = u8::from_str_radix(&h[0..2], 16) else {
        return false;
    };
    let Ok(g) = u8::from_str_radix(&h[2..4], 16) else {
        return false;
    };
    let Ok(b) = u8::from_str_radix(&h[4..6], 16) else {
        return false;
    };
    let lum = 0.2224952 * srgb_to_linear(r)
        + 0.71689504 * srgb_to_linear(g)
        + 0.060609758 * srgb_to_linear(b);
    lum < 0.43
}

fn fnv1a_64(input: &str) -> u64 {
    let mut h: u64 = 0xcbf29ce484222325;
    for b in input.as_bytes() {
        h ^= u64::from(*b);
        h = h.wrapping_mul(0x100000001b3);
    }
    h
}

fn song_album_key<'a>(song: Song<'a>) -> Cow<'a, str> {
    daap_album_key(
        song.album_id(),
        song.album_name(),
        song.artist_name(),
        song.is_compilation(),
        song.id(),
    )
}

fn track_album_key(t: &TrackItem) -> Cow<'_, str> {
    daap_album_key(
        &t.album_id,
        &t.album_name,
        &t.artist_name,
        t.is_compilation,
        &t.id,
    )
}

fn daap_album_key<'a>(
    album_id: &'a str,
    album_name: &str,
    artist_name: &str,
    is_compilation: bool,
    track_id: &str,
) -> Cow<'a, str> {
    let raw = album_id.trim();
    if !raw.is_empty() {
        return Cow::Borrowed(raw);
    }
    let basis = if !album_name.trim().is_empty() {
        format!(
            "{}::{}",
            album_name.trim().to_ascii_lowercase(),
            if is_compilation {
                "various artists".to_owned()
            } else {
                artist_name.trim().to_ascii_lowercase()
            }
        )
    } else {
        format!("single::{track_id}")
    };
    Cow::Owned(format!("daap-alb.{:016x}", fnv1a_64(&basis)))
}

fn song_artist_key<'a>(song: Song<'a>) -> Cow<'a, str> {
    let raw = song.artist_id().trim();
    if !raw.is_empty() {
        return Cow::Borrowed(raw);
    }
    let basis = song.artist_name().trim().to_ascii_lowercase();
    Cow::Owned(format!("daap-art.{:016x}", fnv1a_64(&basis)))
}

fn fill_album_metadata_from_songs(items: &mut [LockupItem], songs: &SongList) {
    let mut wanted: HashMap<String, usize> = HashMap::new();
    for (idx, item) in items.iter().enumerate() {
        if item.kind != "library-albums"
            || (!item.subtitle.is_empty()
                && !item.artwork_url.is_empty()
                && !item.bg_color.is_empty())
        {
            continue;
        }
        if !item.id.is_empty() {
            wanted.entry(item.id.clone()).or_insert(idx);
        }
        if !item.catalog_id.is_empty() {
            wanted.entry(item.catalog_id.clone()).or_insert(idx);
        }
    }
    if wanted.is_empty() {
        return;
    }
    for song in songs.iter() {
        let idx = (!song.album_id().is_empty())
            .then(|| wanted.get(song.album_id()).copied())
            .flatten()
            .or_else(|| wanted.get(song_album_key(song).as_ref()).copied());
        let Some(idx) = idx else {
            continue;
        };
        let item = &mut items[idx];
        if item.subtitle.is_empty() {
            item.subtitle = song.artist_name().to_owned();
        }
        if item.artwork_url.is_empty() {
            item.artwork_url = song.artwork_url().to_owned();
        }
        if item.bg_color.is_empty()
            && let Some(bg) = song.artwork_colors().next()
        {
            item.bg_color = bg.to_owned();
        }
    }
}

pub fn now_unix_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or_default()
}

pub(crate) fn read_json<T: for<'de> Deserialize<'de>>(path: &Path) -> Option<T> {
    let raw = std::fs::read(path).ok()?;
    serde_json::from_slice(&raw).ok()
}

pub(crate) fn write_json_atomic<T: Serialize>(path: &Path, value: &T) -> bool {
    let Some(parent) = path.parent() else {
        return false;
    };
    if std::fs::create_dir_all(parent).is_err() {
        return false;
    }
    let tmp = path.with_extension("json.tmp");
    let write = || -> std::io::Result<()> {
        let mut file = std::io::BufWriter::with_capacity(1 << 16, std::fs::File::create(&tmp)?);
        serde_json::to_writer(&mut file, value)?;
        file.flush()
    };
    if write().is_err() {
        let _ = std::fs::remove_file(&tmp);
        return false;
    }
    if std::fs::rename(&tmp, path).is_err() {
        let _ = std::fs::remove_file(&tmp);
        return false;
    }
    true
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_base(tag: &str) -> PathBuf {
        let unique = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or_default();
        std::env::temp_dir().join(format!(
            "amuseic-lib-store-{tag}-{}-{unique}",
            std::process::id()
        ))
    }

    fn sample_track(id: &str) -> TrackItem {
        TrackItem {
            id: id.into(),
            title: format!("Track {id}"),
            artist_name: "Daft Punk".into(),
            album_name: "Discovery".into(),
            ..Default::default()
        }
    }

    fn sample_lockup(id: &str, kind: &str) -> LockupItem {
        LockupItem {
            id: id.into(),
            kind: kind.into(),
            title: format!("Item {id}"),
            subtitle: "Daft Punk".into(),
            ..Default::default()
        }
    }

    fn seed_complete_store(base: &Path, now: u64) -> (LibraryStore, LibraryProbeSnapshot) {
        let store = LibraryStore::new(Some(base.to_path_buf()));
        store.save_songs_shared(Arc::new(
            ["i.1", "i.2"].map(sample_track).into_iter().collect(),
        ));
        store.save_albums(vec![sample_lockup("l.1", "library-albums")]);
        store.save_artists(vec![sample_lockup("r.1", "library-artists")]);
        store.save_playlists(vec![sample_lockup("p.1", "library-playlists")]);
        store.save_made_for_you(vec![sample_lockup("p.mfy1", "library-playlists")]);
        store.save_recently_added(vec![sample_lockup("l.1", "library-albums")]);
        store.save_music_videos(
            vec![sample_lockup("i.mv1", "library-music-videos")],
            vec![sample_track("i.mv1")],
        );
        let probe = LibraryProbeSnapshot {
            songs_total: Some(2),
            albums_total: Some(1),
            artists_total: Some(1),
            music_videos_total: Some(1),
            recent_top_ids: vec!["l.1".into()],
            playlist_fingerprints: vec![
                ("p.1".into(), "2026-12-01T00:00:00Z".into()),
                ("p.2".into(), "2026-12-01T00:00:00Z".into()),
            ],
        };
        store.record_probe_commit(&probe, "en-GB", now, true);
        (store, probe)
    }

    #[test]
    fn round_trip_persists_all_partitions() {
        let base = temp_base("roundtrip");
        let now = 1_750_000_000;
        let (_store, probe) = seed_complete_store(&base, now);

        let reloaded = LibraryStore::new(Some(base.clone()));
        assert!(reloaded.load_from_disk_if_needed());
        assert_eq!(reloaded.songs_all().unwrap().len(), 2);
        assert_eq!(reloaded.albums_page().unwrap().shelves[0].items.len(), 1);
        assert_eq!(reloaded.artists_page().unwrap().shelves[0].items.len(), 1);
        assert_eq!(reloaded.playlists_page().unwrap().shelves[0].items.len(), 1);
        assert_eq!(
            reloaded.made_for_you_page().unwrap().shelves[0].items.len(),
            1
        );
        assert_eq!(
            reloaded.recently_added_page().unwrap().shelves[0]
                .items
                .len(),
            1
        );
        assert_eq!(reloaded.music_videos_page().unwrap().tracks.len(), 1);
        assert!(
            reloaded
                .collections_needing_sync(&probe, "en-GB", now + 60, false)
                .is_empty()
        );

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn probe_detects_remote_deletion_via_total() {
        let base = temp_base("delete-total");
        let now = 1_750_000_000;
        let (store, mut probe) = seed_complete_store(&base, now);

        probe.songs_total = Some(1);
        let needed = store.collections_needing_sync(&probe, "en-GB", now + 120, false);
        assert!(needed.contains(&LibraryCollection::Songs));
        assert!(needed.contains(&LibraryCollection::RecentlyAdded));
        assert!(!needed.contains(&LibraryCollection::Playlists));

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn recent_top_ids_follow_the_saved_list_not_the_last_probe() {
        let base = temp_base("recent-baseline");
        let now = 1_750_000_000;
        let (store, _) = seed_complete_store(&base, now);

        store.save_recently_added(vec![
            sample_lockup("l.new", "library-albums"),
            sample_lockup("l.1", "library-albums"),
        ]);
        assert_eq!(store.recent_top_ids(), vec!["l.new", "l.1"]);

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn probe_detects_same_total_swap_via_recently_added() {
        let base = temp_base("swap-recent");
        let now = 1_750_000_000;
        let (store, mut probe) = seed_complete_store(&base, now);

        probe.recent_top_ids = vec!["l.2".into()];
        let needed = store.collections_needing_sync(&probe, "en-GB", now + 120, false);
        assert!(needed.contains(&LibraryCollection::RecentlyAdded));
        assert!(needed.contains(&LibraryCollection::Albums));
        assert!(needed.contains(&LibraryCollection::Artists));
        assert!(needed.contains(&LibraryCollection::Songs));

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn probe_detects_playlist_edit_and_ttl_expiry() {
        let base = temp_base("playlist-ttl");
        let now = 1_750_000_000;
        let (store, mut probe) = seed_complete_store(&base, now);

        probe.playlist_fingerprints = vec![
            ("p.1".into(), "2026-12-02T10:00:00Z".into()),
            ("p.2".into(), "2026-12-01T00:00:00Z".into()),
        ];
        let needed = store.collections_needing_sync(&probe, "en-GB", now + 120, false);
        assert_eq!(
            needed,
            vec![LibraryCollection::Playlists, LibraryCollection::MadeForYou]
        );

        let expired = store.collections_needing_sync(
            &probe,
            "en-GB",
            now + FULL_RECONCILE_TTL_SECS + 1,
            false,
        );
        assert_eq!(expired, LibraryCollection::ALL.to_vec());

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn detail_cache_persists_and_invalidates_changed_playlists_only() {
        let base = temp_base("detail-cache");
        let now = 1_750_000_000;
        let (store, _probe) = seed_complete_store(&base, now);

        let p1 = PageData {
            title: "Playlist 1".into(),
            ..Default::default()
        };
        let p2 = PageData {
            title: "Playlist 2".into(),
            ..Default::default()
        };
        store.save_detail(LibraryDetailKind::Playlist, "p.1", "en-GB", p1);
        store.save_detail(LibraryDetailKind::Playlist, "p.2", "en-GB", p2);

        let reloaded = LibraryStore::new(Some(base.clone()));
        assert_eq!(
            reloaded
                .get_detail(LibraryDetailKind::Playlist, "p.1", "en-GB")
                .unwrap()
                .title,
            "Playlist 1"
        );
        assert!(
            reloaded
                .get_detail(LibraryDetailKind::Playlist, "p.1", "id-ID")
                .is_none()
        );

        let changed = store.invalidate_changed_playlist_details(&[
            ("p.1".into(), "2026-12-03T00:00:00Z".into()),
            ("p.2".into(), "2026-12-01T00:00:00Z".into()),
        ]);
        assert_eq!(changed, vec!["p.1".to_owned()]);
        assert!(
            store
                .get_detail(LibraryDetailKind::Playlist, "p.1", "en-GB")
                .is_none()
        );
        assert!(
            store
                .get_detail(LibraryDetailKind::Playlist, "p.2", "en-GB")
                .is_some()
        );

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn synced_collections_drop_their_detail_pages_even_when_others_failed() {
        let base = temp_base("synced-details");
        let store = LibraryStore::new(Some(base.clone()));
        for (kind, id) in [
            (LibraryDetailKind::Album, "l.1"),
            (LibraryDetailKind::Artist, "r.1"),
            (LibraryDetailKind::Playlist, "p.1"),
            (LibraryDetailKind::PlaylistFolder, "p.f1"),
        ] {
            store.save_detail(kind, id, "en-GB", PageData::default());
        }

        // Songs failed, so only Albums is reported as synced.
        store.invalidate_details_after_sync(&[LibraryCollection::Albums], &[], false);

        let reloaded = LibraryStore::new(Some(base.clone()));
        for s in [&store, &reloaded] {
            assert!(
                s.get_detail(LibraryDetailKind::Album, "l.1", "en-GB")
                    .is_none()
            );
            assert!(
                s.get_detail(LibraryDetailKind::Artist, "r.1", "en-GB")
                    .is_some()
            );
            assert!(
                s.get_detail(LibraryDetailKind::Playlist, "p.1", "en-GB")
                    .is_some()
            );
        }

        store.invalidate_details_after_sync(&[LibraryCollection::Playlists], &[], true);
        assert!(
            store
                .get_detail(LibraryDetailKind::Playlist, "p.1", "en-GB")
                .is_none()
        );
        assert!(
            store
                .get_detail(LibraryDetailKind::PlaylistFolder, "p.f1", "en-GB")
                .is_none()
        );
        assert!(
            store
                .get_detail(LibraryDetailKind::Artist, "r.1", "en-GB")
                .is_some()
        );

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn albums_page_fills_missing_artist_and_artwork_from_songs() {
        let base = temp_base("album-fallback");
        let store = LibraryStore::new(Some(base.clone()));
        let mut album = sample_lockup("l.RTexEG7", "library-albums");
        album.subtitle.clear();
        album.artwork_url.clear();
        store.save_albums(vec![album]);

        let mut track = sample_track("i.1");
        track.album_id = "l.RTexEG7".into();
        track.album_name = "Eusa Kills".into();
        track.artist_name = "The Dead C".into();
        track.artwork_url =
            "https://store-033.blobstore.apple.com/eusa/image?X-Amz-Signature=x".into();
        store.save_songs_shared(Arc::new([track].into_iter().collect()));

        let reloaded = LibraryStore::new(Some(base.clone()));
        assert!(reloaded.load_from_disk_if_needed());
        let page = reloaded.albums_page().unwrap();
        let item = &page.shelves[0].items[0];
        assert_eq!(item.subtitle, "The Dead C");
        assert_eq!(
            item.artwork_url,
            "https://store-033.blobstore.apple.com/eusa/image?X-Amz-Signature=x"
        );

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn uploaded_album_covers_are_filled_and_renewed() {
        let base = temp_base("upload-covers");
        let store = LibraryStore::new(Some(base.clone()));
        let signed = |name: &str, date: &str| {
            format!("https://blob/{name}?X-Amz-Date={date}&X-Amz-Expires=86400&X-Amz-Signature=x")
        };
        let now = 1_798_024_441; // 2026-12-23T11:14:01Z
        let covers = [
            ("l.new", String::new()),
            ("l.expired", signed("old", "20261222T111401Z")),
            ("l.fresh", signed("fresh", "20261223T100000Z")),
            (
                "l.catalog",
                "https://is1-ssl.mzstatic.com/a.webp".to_owned(),
            ),
        ];
        let albums: Vec<LockupItem> = covers
            .iter()
            .map(|(id, art)| {
                let mut album = sample_lockup(id, "library-albums");
                album.artwork_url = art.clone();
                album
            })
            .collect();
        store.save_albums(albums.clone());
        store.save_recently_added(albums);
        let songs = [
            ("i.1", "l.new", String::new()),
            ("i.2", "l.new", String::new()),
            ("i.3", "l.expired", signed("old", "20261222T111401Z")),
            (
                "i.4",
                "l.catalog",
                "https://is1-ssl.mzstatic.com/a.webp".to_owned(),
            ),
        ]
        .map(|(id, album_id, art)| {
            let mut track = sample_track(id);
            track.album_id = album_id.into();
            track.artwork_url = art;
            track
        });
        store.save_songs_shared(Arc::new(songs.into_iter().collect()));

        assert_eq!(
            store.uploaded_albums_needing_artwork(now),
            ["l.new", "l.expired"]
        );

        let updates = [
            ("l.new", "new-album"),
            ("l.expired", "renewed"),
            ("l.catalog", "unwanted"),
        ]
        .map(|(id, art)| (id.to_owned(), (art.to_owned(), Vec::new())))
        .into_iter()
        .collect();
        assert!(store.apply_hydrated_album_artworks(&updates));

        let reloaded = LibraryStore::new(Some(base.clone()));
        assert!(reloaded.load_from_disk_if_needed());
        let song_art: Vec<String> = reloaded
            .songs_all()
            .unwrap()
            .iter()
            .map(|t| t.artwork_url().to_owned())
            .collect();
        assert_eq!(
            song_art,
            [
                "new-album",
                "new-album",
                "renewed",
                "https://is1-ssl.mzstatic.com/a.webp"
            ]
        );
        let expected = [
            "new-album".to_owned(),
            "renewed".to_owned(),
            signed("fresh", "20261223T100000Z"),
            "https://is1-ssl.mzstatic.com/a.webp".to_owned(),
        ];
        for page in [
            reloaded.albums_page().unwrap(),
            reloaded.recently_added_page().unwrap(),
        ] {
            let art: Vec<&str> = page
                .shelves
                .iter()
                .flat_map(|s| &s.items)
                .map(|i| i.artwork_url.as_str())
                .collect();
            assert_eq!(art, expected);
        }

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn local_search_filters_cached_collections() {
        let base = temp_base("local-search");
        let empty = LibraryStore::new(Some(base.clone()));
        assert!(empty.search_local("daft").is_none());

        let (store, _probe) = seed_complete_store(&base, 1_750_000_000);
        let page = store.search_local("daft discovery").unwrap();
        assert_eq!(page.shelves.len(), 1);
        assert_eq!(page.shelves[0].id, "library-search-songs");
        assert_eq!(page.shelves[0].tracks.len(), 2);

        let broad = store.search_local("daft").unwrap();
        assert_eq!(broad.shelves.len(), 5);

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn local_search_matches_skipped_letters() {
        let base = temp_base("local-search-fuzzy");
        let (store, _probe) = seed_complete_store(&base, 1_750_000_000);
        let page = store.search_local("dfpnk").unwrap();
        assert_eq!(page.shelves[0].id, "library-search-songs");
        assert_eq!(page.shelves[0].tracks.len(), 2);

        let _ = std::fs::remove_dir_all(&base);
    }

    fn search_song_titles(store: &LibraryStore, term: &str) -> Vec<String> {
        let page = store.search_local(term).unwrap();
        page.shelves
            .iter()
            .find(|shelf| shelf.id == "library-search-songs")
            .map(|shelf| shelf.tracks.iter().map(|t| t.title.clone()).collect())
            .unwrap_or_default()
    }

    fn store_with_titles(tag: &str, titles: &[&str]) -> (LibraryStore, PathBuf) {
        let base = temp_base(tag);
        let store = LibraryStore::new(Some(base.clone()));
        store.save_songs_shared(Arc::new(
            titles
                .iter()
                .enumerate()
                .map(|(i, title)| TrackItem {
                    id: format!("i.{i}"),
                    title: (*title).into(),
                    ..Default::default()
                })
                .collect(),
        ));
        (store, base)
    }

    #[test]
    fn local_search_keeps_only_the_best_matches() {
        let mut titles = vec!["Gloves"; SEARCH_RESULT_LIMIT + 50];
        titles.push("Love");
        let (store, base) = store_with_titles("search-limit", &titles);
        let found = search_song_titles(&store, "love");
        assert_eq!(found.len(), SEARCH_RESULT_LIMIT);
        assert_eq!(found[0], "Love");
        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn local_search_ignores_accents() {
        let (store, base) = store_with_titles("local-search-accents", &["Déjà Vu", "Halo"]);
        assert_eq!(search_song_titles(&store, "deja vu"), ["Déjà Vu"]);

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn local_search_ranks_closest_match_first() {
        let (store, base) = store_with_titles("local-search-rank", &["Spunky", "Punk"]);
        assert_eq!(search_song_titles(&store, "punk"), ["Punk", "Spunky"]);

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn local_search_drops_scattered_matches() {
        let (store, base) = store_with_titles(
            "local-search-scattered",
            &[
                "Also Frightened Animal Collective Live At Arena",
                "Accelera 1 & 2 Autechre Cavity Job",
            ],
        );
        assert_eq!(
            search_song_titles(&store, "accel"),
            ["Accelera 1 & 2 Autechre Cavity Job"]
        );
        assert_eq!(
            search_song_titles(&store, "accelarea"),
            ["Accelera 1 & 2 Autechre Cavity Job"]
        );

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn local_search_tolerates_typos() {
        let (store, base) = store_with_titles(
            "local-search-typos",
            &["Aerodynamic", "Digital Love", "One More Time"],
        );
        assert_eq!(search_song_titles(&store, "aerodinamic"), ["Aerodynamic"]);
        assert_eq!(search_song_titles(&store, "digtial"), ["Digital Love"]);

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn local_search_ranks_exact_spelling_above_typos() {
        let (store, base) =
            store_with_titles("local-search-typo-rank", &["Verdis Quo", "Veridis Quo"]);
        assert_eq!(
            search_song_titles(&store, "veridis"),
            ["Veridis Quo", "Verdis Quo"]
        );

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn local_search_skips_typos_in_short_words() {
        let (store, base) = store_with_titles("local-search-short", &["Car"]);
        assert!(search_song_titles(&store, "cat").is_empty());

        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn clear_all_removes_disk_and_memory() {
        let base = temp_base("clear");
        let now = 1_750_000_000;
        let (store, _probe) = seed_complete_store(&base, now);
        assert!(store.cache_dir().unwrap().exists());

        store.clear_all();
        assert!(!store.cache_dir().unwrap().exists());
        assert!(store.songs_all().is_none());
        assert!(store.albums_page().is_none());

        let _ = std::fs::remove_dir_all(&base);
    }

    fn song_ids(store: &LibraryStore) -> Vec<String> {
        let (tracks, _) = store.songs_window(0, 1000).expect("songs are saved");
        tracks.into_iter().map(|t| t.id).collect()
    }

    fn daap_track(id: &str, title: &str) -> TrackItem {
        TrackItem {
            title: title.into(),
            ..sample_track(id)
        }
    }

    #[test]
    fn songs_window_returns_the_requested_range() {
        let store = LibraryStore::new(None);
        assert!(store.songs_window(0, 2).is_none());
        store.save_songs_shared(Arc::new(
            ["i.0", "i.1", "i.2"]
                .map(sample_track)
                .into_iter()
                .collect(),
        ));
        assert_eq!(
            store.songs_window(1, 5).unwrap(),
            (vec![sample_track("i.1"), sample_track("i.2")], 2)
        );
        assert_eq!(store.songs_window(3, 5).unwrap(), (Vec::new(), 0));
    }

    #[test]
    fn removing_a_song_or_its_album_is_saved_to_disk() {
        let base = temp_base("remove-songs");
        let store = LibraryStore::new(Some(base.clone()));
        let on_album = TrackItem {
            album_id: "l.album".into(),
            ..sample_track("i.1")
        };
        let by_catalog_id = TrackItem {
            catalog_id: "555".into(),
            ..sample_track("i.2")
        };
        store.save_songs_shared(Arc::new(
            [
                sample_track("i.0"),
                on_album,
                by_catalog_id,
                sample_track("i.3"),
            ]
            .into_iter()
            .collect(),
        ));

        store.remove_item_locally("l.album");
        store.remove_item_locally("555");
        store.remove_item_locally("i.3");
        store.remove_item_locally("missing");

        assert_eq!(song_ids(&store), ["i.0"]);
        assert_eq!(song_ids(&LibraryStore::new(Some(base.clone()))), ["i.0"]);
        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn daap_delta_updates_songs_in_place_and_appends_new_ones() {
        let store = LibraryStore::new(None);
        let first = ["i.1", "i.2", "i.3"].map(|id| daap_track(id, "old"));
        let (_, id_map) = store.apply_daap_songs_sync((1..).zip(first).collect(), &[], true);
        store.record_daap_commit(1, Some(id_map), None, "en", 1, true);

        let delta = vec![
            (5, daap_track("i.5", "new")),
            (2, daap_track("i.2", "changed")),
            (4, daap_track("i.4", "new")),
            (5, daap_track("i.5", "newer")),
        ];
        let (_, id_map) = store.apply_daap_songs_sync(delta, &[1], false);

        let (tracks, _) = store.songs_window(0, 10).unwrap();
        let got: Vec<(&str, &str)> = tracks
            .iter()
            .map(|t| (t.id.as_str(), t.title.as_str()))
            .collect();
        assert_eq!(
            got,
            [
                ("i.2", "changed"),
                ("i.3", "old"),
                ("i.5", "newer"),
                ("i.4", "new")
            ]
        );
        assert_eq!(id_map.get(&5).map(String::as_str), Some("i.5"));
    }

    #[test]
    fn daap_songs_sync_preserves_artwork_and_applies_deltas() {
        let base = temp_base("daap-sync");
        let store = LibraryStore::new(Some(base.clone()));

        let mut existing = sample_track("i.1");
        existing.catalog_id = "1001".into();
        existing.artwork_url = "cached-art-1.jpg".into();
        existing.album_id = "l.1".into();
        store.save_songs_shared(Arc::new([existing].into_iter().collect()));

        let mut album = sample_lockup("l.2", "library-albums");
        album.title = "Homework".into();
        album.artwork_url = "cached-album-art-2.jpg".into();
        store.save_albums(vec![album]);

        // Full DAAP snapshot updates track 1 (preserving artwork) and adds track 2 (filling art from album).
        let mut incoming_1 = sample_track("i.1");
        incoming_1.catalog_id = "1001".into();
        incoming_1.title = "One More Time".into();
        let mut incoming_2 = sample_track("i.2");
        incoming_2.album_name = "Homework".into();
        let (songs, id_map) =
            store.apply_daap_songs_sync(vec![(101, incoming_1), (102, incoming_2)], &[], true);
        assert_eq!(songs.len(), 2);
        let song = |index| songs.get(index).unwrap().to_track();
        assert_eq!(song(0).title, "One More Time");
        assert_eq!(song(0).artwork_url, "cached-art-1.jpg");
        assert_eq!(song(1).artwork_url, "cached-album-art-2.jpg");
        store.record_daap_commit(42, Some(id_map), None, "en-GB", 1_750_000_000, true);
        assert_eq!(store.daap_revision(), Some(42));

        // Incremental DAAP delta removes track 2 (daap id 102) and adds track 3.
        let incoming_3 = sample_track("i.3");
        let (songs2, id_map2) = store.apply_daap_songs_sync(vec![(103, incoming_3)], &[102], false);
        assert_eq!(songs2.len(), 2);
        assert!(songs2.iter().any(|t| t.id() == "i.1"));
        assert!(songs2.iter().any(|t| t.id() == "i.3"));
        assert!(!songs2.iter().any(|t| t.id() == "i.2"));
        store.record_daap_commit(43, Some(id_map2), None, "en-GB", 1_750_000_060, false);

        let reloaded = LibraryStore::new(Some(base.clone()));
        assert!(reloaded.load_from_disk_if_needed());
        assert_eq!(reloaded.daap_revision(), Some(43));
        assert_eq!(reloaded.songs_all().unwrap().len(), 2);

        let _ = std::fs::remove_dir_all(&base);
    }

    /// Two songs with Apple ids, two uploads of one album without them, and a compilation.
    fn daap_library() -> (LibraryStore, PathBuf) {
        static NEXT: std::sync::atomic::AtomicU32 = std::sync::atomic::AtomicU32::new(0);
        let n = NEXT.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
        let base =
            std::env::temp_dir().join(format!("amuseic-daap-derived-{}-{n}", std::process::id()));
        let store = LibraryStore::new(Some(base.clone()));
        let song = |daap_id: u32, id: &str, title: &str, artist: &str, album: &str| {
            let track = TrackItem {
                id: id.into(),
                title: title.into(),
                artist_name: artist.into(),
                album_name: album.into(),
                date_added_unix: u64::from(daap_id),
                ..Default::default()
            };
            (daap_id, track)
        };
        let mut songs = vec![
            song(1, "i.1", "Second", "Air", "Moon"),
            song(2, "i.2", "First", "Air", "Moon"),
            song(3, "daap.3", "Tape B", "Zed", "Tapes"),
            song(4, "daap.4", "Tape A", "zed ", "tapes"),
            song(5, "i.5", "Mixed", "Bee", "Hits"),
            song(6, "i.6", "Loose", "Bee", ""),
        ];
        for (index, track_number) in [(0, 2), (1, 1)] {
            let track = &mut songs[index].1;
            track.album_id = "l.moon".into();
            track.artist_id = "r.air".into();
            track.catalog_id = format!("90{index}");
            track.track_number = track_number;
            track.artwork_url = "moon.jpg".into();
        }
        songs[4].1.is_compilation = true;
        songs[4].1.is_explicit = true;
        let (_, id_map) = store.apply_daap_songs_sync(songs, &[], true);
        store.record_daap_commit(1, Some(id_map), None, "en-GB", 1_750_000_000, true);
        store.rebuild_daap_derived_collections();
        (store, base)
    }

    fn titles<T>(items: &[T], title: impl Fn(&T) -> &str) -> Vec<String> {
        items.iter().map(|item| title(item).to_owned()).collect()
    }

    #[test]
    fn daap_songs_are_grouped_into_albums_and_artists() {
        let (store, base) = daap_library();

        let albums = store.albums_page().unwrap().shelves.remove(0).items;
        let shown: Vec<_> = albums
            .iter()
            .map(|a| (a.title.as_str(), a.subtitle.as_str(), a.date_added_unix))
            .collect();
        assert_eq!(
            shown,
            [
                ("Hits", "Various Artists", 5),
                ("Loose", "Bee", 6),
                ("Moon", "Air", 2),
                ("Tapes", "Zed", 4),
            ]
        );
        assert!(albums[0].is_compilation && albums[0].is_explicit);
        assert_eq!(albums[2].id, "l.moon");
        assert_eq!(albums[2].artwork_url, "moon.jpg");

        let artists = store.artists_page().unwrap().shelves.remove(0).items;
        assert_eq!(titles(&artists, |a| &a.title), ["Air", "Bee", "Zed"]);
        assert_eq!(artists[0].id, "r.air");

        let recent = store.recently_added_page().unwrap().shelves.remove(0).items;
        assert_eq!(
            titles(&recent, |a| &a.title),
            ["Loose", "Hits", "Tapes", "Moon"]
        );
        let _ = std::fs::remove_dir_all(base);
    }

    #[test]
    fn daap_album_and_artist_pages_open_with_and_without_apple_ids() {
        let (store, base) = daap_library();
        let albums = store.albums_page().unwrap().shelves.remove(0).items;
        let artists = store.artists_page().unwrap().shelves.remove(0).items;

        let moon = store.local_album_detail("l.moon").unwrap();
        assert_eq!(titles(&moon.tracks, |t| &t.title), ["First", "Second"]);
        let tapes = store.local_album_detail(&albums[3].id).unwrap();
        assert_eq!(titles(&tapes.tracks, |t| &t.title), ["Tape A", "Tape B"]);
        assert!(store.local_album_detail("l.none").is_none());

        let air = store.local_artist_detail("r.air").unwrap();
        assert_eq!(titles(&air.tracks, |t| &t.title), ["First", "Second"]);
        let zed = store.local_artist_detail(&artists[2].id).unwrap();
        assert_eq!(titles(&zed.tracks, |t| &t.title), ["Tape A", "Tape B"]);
        assert_eq!(titles(&zed.shelves[0].items, |a| &a.title), ["Tapes"]);
        assert!(store.local_artist_detail("r.none").is_none());
        let _ = std::fs::remove_dir_all(base);
    }

    #[test]
    fn daap_ids_are_found_by_song_catalog_and_album() {
        let (store, base) = daap_library();
        let albums = store.albums_page().unwrap().shelves.remove(0).items;
        assert_eq!(store.find_daap_ids_for_ref("i.1"), [1]);
        assert_eq!(store.find_daap_ids_for_ref("901"), [2]);
        assert_eq!(store.find_daap_ids_for_ref("l.moon"), [1, 2]);
        assert_eq!(store.find_daap_ids_for_ref(&albums[3].id), [3, 4]);
        assert_eq!(store.find_daap_ids_for_ref("daap.3"), [3]);
        assert!(store.find_daap_ids_for_ref("missing").is_empty());
        let _ = std::fs::remove_dir_all(base);
    }

    #[test]
    fn playlist_tracks_are_filled_in_from_library_songs_and_videos() {
        let (store, base) = daap_library();
        store.save_music_videos(
            Vec::new(),
            vec![TrackItem {
                id: "i.video".into(),
                catalog_id: "777".into(),
                title: "Clip".into(),
                ..Default::default()
            }],
        );
        let entry = |id: &str, catalog_id: &str| TrackItem {
            id: id.into(),
            catalog_id: catalog_id.into(),
            ..Default::default()
        };
        let page = store.local_playlist_detail(
            "p.1",
            vec![
                entry("i.5", ""),
                entry("daap.1", ""),
                entry("", "901"),
                entry("", "777"),
                entry("i.gone", ""),
            ],
        );
        let shown: Vec<_> = page
            .tracks
            .iter()
            .map(|t| (t.id.as_str(), t.title.as_str()))
            .collect();
        assert_eq!(
            shown,
            [
                ("i.5", "Mixed"),
                ("i.1", "Second"),
                ("i.2", "First"),
                ("i.video", "Clip"),
                ("i.gone", ""),
            ]
        );
        assert_eq!(page.artwork_url, "moon.jpg");
        let _ = std::fs::remove_dir_all(base);
    }

    #[test]
    fn a_song_listed_twice_is_saved_once() {
        let base = std::env::temp_dir().join(format!("amuseic-dup-songs-{}", std::process::id()));
        let store = LibraryStore::new(Some(base.clone()));
        let tracks = [
            sample_track("i.1"),
            sample_track("i.2"),
            sample_track("i.1"),
        ];
        store.save_songs_shared(Arc::new(tracks.into_iter().collect()));
        assert_eq!(store.songs_all().unwrap().len(), 2);
        let _ = std::fs::remove_dir_all(base);
    }

    #[test]
    fn daap_containers_filter_unnamed_nest_folders_and_preserve_delta_titles() {
        let store = LibraryStore::new(None);

        let mut folder = sample_lockup("daap.pl.10", "library-playlist-folders");
        folder.title = "Folodeler".into();
        folder.is_folder = false; // auto-promoted because child references parent_id 10

        let mut child = sample_lockup("p.child", "library-playlists");
        child.title = "Inside Folder".into();
        child.can_edit = true;

        let mut unnamed = sample_lockup("daap.pl.99", "library-playlists");
        unnamed.title = "   ".into();

        let mut fav = sample_lockup("p.fav", "library-playlists");
        fav.title = "Favourite Songs".into();
        fav.is_favorite_songs = true;

        let (merged, cmap) = store.apply_daap_containers_sync(
            vec![(10, 0, folder), (11, 10, child), (99, 0, unnamed), (12, 0, fav)],
            &[],
            true,
        );
        store.record_daap_commit(1, None, Some(cmap), "id-ID", 1, true);

        assert_eq!(merged.len(), 2);
        assert_eq!(merged[0].title, "Folodeler");
        assert!(merged[0].is_folder);
        assert_eq!(merged[0].children.len(), 1);
        assert_eq!(merged[0].children[0].title, "Inside Folder");
        assert_eq!(merged[1].title, "Favourite Songs");
        assert!(merged[1].is_favorite_songs);
        assert!(!store.playlists_need_heal());
        assert_eq!(store.find_daap_container_id("p.child"), Some(11));

        // Delta update with empty title preserves existing title and stays nested.
        let mut delta_child = sample_lockup("p.child", "library-playlists");
        delta_child.title.clear();
        let (after_delta, _) = store.apply_daap_containers_sync(vec![(11, 10, delta_child)], &[], false);
        assert_eq!(after_delta.len(), 2);
        assert_eq!(after_delta[0].children[0].title, "Inside Folder");

        // Cached playlists with unnamed entries or missing is_folder trigger heal.
        let mut broken = sample_lockup("daap.pl.77", "library-playlists");
        broken.title.clear();
        store.save_playlists(vec![broken]);
        assert!(store.playlists_need_heal());
        assert!(store.playlists_items().unwrap().is_empty());
    }

    #[test]
    fn playlist_only_songs_show_in_their_playlist_as_not_in_the_library() {
        let base = temp_base("playlist-only");
        let store = LibraryStore::new(Some(base.clone()));
        let owned = TrackItem {
            in_library: true,
            ..daap_track("i.1", "Owned")
        };
        let (_, id_map) = store.apply_daap_songs_sync(vec![(1, owned)], &[], true);
        store.record_daap_commit(1, Some(id_map), None, "en-GB", 1, true);
        let extra = TrackItem {
            in_library: false,
            ..daap_track("i.2", "Playlist only")
        };
        let bare = |id: &str| TrackItem {
            id: id.into(),
            in_library: true,
            ..Default::default()
        };

        store.apply_daap_playlist_only_sync(HashMap::from([(2, extra)]), [], true);

        let reopened = LibraryStore::new(Some(base.clone()));
        let rows = |store: &LibraryStore| -> Vec<(String, bool)> {
            store
                .local_playlist_detail("p.1", vec![bare("daap.1"), bare("daap.2")])
                .tracks
                .into_iter()
                .map(|t| (t.title, t.in_library))
                .collect()
        };
        assert_eq!(
            rows(&reopened),
            [("Owned".into(), true), ("Playlist only".into(), false)]
        );
        assert_eq!(reopened.find_daap_ids_for_ref("i.2"), [2]);
        assert_eq!(reopened.songs_window(0, 9).unwrap().1, 1);

        reopened.apply_daap_playlist_only_sync(HashMap::new(), [2], false);
        assert_eq!(rows(&reopened)[1], (String::new(), true));
        let _ = std::fs::remove_dir_all(base);
    }

    #[test]
    fn daap_containers_propagate_collaborative_host_to_detail() {
        let store = LibraryStore::new(None);
        let mut collab = sample_lockup("p.aduh", "library-playlists");
        collab.title = "aduh".into();
        collab.catalog_id = "pl.u-ADUH123".into();
        collab.has_collaboration = true;
        collab.is_collaborative_host = true;
        collab.can_edit = true;

        let (merged, cmap) = store.apply_daap_containers_sync(vec![(55, 0, collab)], &[], true);
        store.record_daap_commit(1, None, Some(cmap), "id-ID", 1, true);
        assert_eq!(merged.len(), 1);
        assert!(merged[0].has_collaboration);
        assert!(merged[0].is_collaborative_host);

        let detail = store.local_playlist_detail("p.aduh", Vec::new());
        assert!(detail.has_collaboration);
        assert!(detail.is_collaborative_host);
        assert_eq!(detail.catalog_id, "pl.u-ADUH123");
    }

    #[test]
    fn update_playlist_collaboration_meta_updates_nested_folder_playlist() {
        let store = LibraryStore::new(None);
        let mut folder = sample_lockup("daap.pl.10", "library-playlist-folders");
        folder.title = "Folodeler".into();
        folder.is_folder = true;

        let mut child = sample_lockup("p.aduh", "library-playlists");
        child.title = "aduh".into();
        child.has_collaboration = true;
        child.is_collaborative_host = false;
        child.can_edit = true;

        let (_, cmap) = store.apply_daap_containers_sync(vec![(10, 0, folder), (11, 10, child)], &[], true);
        store.record_daap_commit(1, None, Some(cmap), "id-ID", 1, true);

        store.update_playlist_collaboration_meta("p.aduh", true, true, "pl.u-ADUH999");

        let detail = store.local_playlist_detail("p.aduh", Vec::new());
        assert!(detail.has_collaboration);
        assert!(detail.is_collaborative_host);
        assert_eq!(detail.catalog_id, "pl.u-ADUH999");
    }

    #[test]
    fn custom_playlist_artwork_does_not_fallback_to_first_track_bg_color() {
        let store = LibraryStore::new(None);
        let mut pl = sample_lockup("p.custom1", "library-playlists");
        pl.title = "Kesurupan".into();
        pl.artwork_url = "/custom/cover-1.jpg".into();
        pl.bg_color.clear();
        store.save_playlists(vec![pl]);

        let mut track = TrackItem::default();
        track.id = "i.t1".into();
        track.title = "Rock N Roll".into();
        track.artwork_url = "/track/cover.jpg".into();
        track.artwork_colors = vec!["#090909".into()];

        let detail = store.local_playlist_detail("p.custom1", vec![track.clone()]);
        assert_eq!(detail.artwork_url, "/custom/cover-1.jpg");
        assert!(detail.bg_color.is_empty());

        let mut pl_no_art = sample_lockup("p.noart", "library-playlists");
        pl_no_art.title = "No Art".into();
        pl_no_art.artwork_url.clear();
        pl_no_art.bg_color.clear();
        store.save_playlists(vec![pl_no_art]);

        let detail_no_art = store.local_playlist_detail("p.noart", vec![track]);
        assert_eq!(detail_no_art.bg_color, "#090909");
    }

    #[test]
    fn update_and_clear_playlist_bg_color_updates_nested_and_detail() {
        let store = LibraryStore::new(None);
        let mut folder = sample_lockup("daap.pl.10", "library-playlist-folders");
        folder.is_folder = true;
        let mut child = sample_lockup("p.nested1", "library-playlists");
        child.artwork_url = "/custom/art1.jpg".into();
        folder.children = vec![child];
        store.save_playlists(vec![folder]);

        let detail = store.local_playlist_detail("p.nested1", Vec::new());
        store.save_detail(LibraryDetailKind::Playlist, "p.nested1", "en-US", detail);

        store.update_playlist_bg_color("p.nested1", "#4884e0");
        let updated = store
            .get_detail(LibraryDetailKind::Playlist, "p.nested1", "en-US")
            .expect("detail");
        assert_eq!(updated.bg_color, "#4884e0");
        assert!(updated.is_dark_ambient);

        let items = store.playlists_items().expect("playlists");
        assert_eq!(items[0].children[0].bg_color, "#4884e0");

        store.clear_playlist_bg_color("p.nested1");
        assert!(store.get_detail(LibraryDetailKind::Playlist, "p.nested1", "en-US").is_none());
        let items_after = store.playlists_items().expect("playlists");
        assert!(items_after[0].children[0].bg_color.is_empty());
    }

    #[test]
    fn daap_containers_sync_drops_stale_bg_color_when_artwork_url_changes() {
        let store = LibraryStore::new(None);
        let mut initial = sample_lockup("p.artchange", "library-playlists");
        initial.artwork_url = "/custom/v1.jpg".into();
        initial.bg_color = "#4884e0".into();
        store.apply_daap_containers_sync(vec![(42, 0, initial)], &[], true);

        let mut same_art = sample_lockup("p.artchange", "library-playlists");
        same_art.artwork_url = "/custom/v1.jpg".into();
        same_art.bg_color.clear();
        let (merged_same, _) = store.apply_daap_containers_sync(vec![(42, 0, same_art)], &[], false);
        assert_eq!(merged_same[0].bg_color, "#4884e0");

        let mut new_art = sample_lockup("p.artchange", "library-playlists");
        new_art.artwork_url = "/custom/v2.jpg".into();
        new_art.bg_color.clear();
        let (merged_new, _) = store.apply_daap_containers_sync(vec![(42, 0, new_art)], &[], false);
        assert!(merged_new[0].bg_color.is_empty());
    }
}
