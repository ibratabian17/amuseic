use amuseic_core::models::{LockupItem, PageData, PlaylistCollaborator, TrackItem};
use amuseic_core::song_list::{SongList, SongListBuilder};
use rusqlite::{Connection, OptionalExtension, Transaction, params};
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, HashSet};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};

use crate::library_store::{LibraryDetailKind, LibrarySyncMeta};

pub const ML3_SCHEMA_VERSION: u32 = 1;
const SOURCE_ID_CLOUD: i64 = 1;

const ENTITY_TYPE_ITEM: i64 = 0;
const ENTITY_TYPE_ALBUM: i64 = 1;
const ENTITY_TYPE_CONTAINER: i64 = 2;
const ENTITY_TYPE_ARTIST: i64 = 3;

const ARTWORK_TYPE_PRIMARY: i64 = 1;
const ARTWORK_SOURCE_CLOUD: i64 = 100;
const ARTWORK_VARIANT_DEFAULT: i64 = 0;

pub const ML3_SCHEMA_SQL: &str = r#"
CREATE TABLE IF NOT EXISTS source (
    source_id INTEGER PRIMARY KEY,
    client_reset_sync INTEGER NOT NULL DEFAULT 0,
    last_playback_data_sync_date INTEGER NOT NULL DEFAULT 0,
    source_features_versions TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS library_property (
    property_pid INTEGER PRIMARY KEY,
    source_id INTEGER NOT NULL DEFAULT 0,
    key TEXT NOT NULL DEFAULT '',
    value TEXT NOT NULL DEFAULT '',
    UNIQUE (source_id, key)
);

CREATE TABLE IF NOT EXISTS item (
    item_pid INTEGER PRIMARY KEY,
    media_type INTEGER NOT NULL DEFAULT 0,
    title_order INTEGER NOT NULL DEFAULT 0,
    title_order_section INTEGER NOT NULL DEFAULT 0,
    item_artist_pid INTEGER NOT NULL DEFAULT 0,
    item_artist_order INTEGER NOT NULL DEFAULT 0,
    item_artist_order_section INTEGER NOT NULL DEFAULT 0,
    series_name_order INTEGER NOT NULL DEFAULT 0,
    series_name_order_section INTEGER NOT NULL DEFAULT 0,
    album_pid INTEGER NOT NULL DEFAULT 0,
    album_order INTEGER NOT NULL DEFAULT 0,
    album_order_section INTEGER NOT NULL DEFAULT 0,
    album_artist_pid INTEGER NOT NULL DEFAULT 0,
    album_artist_order INTEGER NOT NULL DEFAULT 0,
    album_artist_order_section INTEGER NOT NULL DEFAULT 0,
    composer_pid INTEGER NOT NULL DEFAULT 0,
    composer_order INTEGER NOT NULL DEFAULT 0,
    composer_order_section INTEGER NOT NULL DEFAULT 0,
    genre_id INTEGER NOT NULL DEFAULT 0,
    genre_order INTEGER NOT NULL DEFAULT 0,
    genre_order_section INTEGER NOT NULL DEFAULT 0,
    disc_number INTEGER NOT NULL DEFAULT 0,
    track_number INTEGER NOT NULL DEFAULT 0,
    episode_sort_id INTEGER NOT NULL DEFAULT 0,
    base_location_id INTEGER NOT NULL DEFAULT 0,
    remote_location_id INTEGER NOT NULL DEFAULT 0,
    exclude_from_shuffle INTEGER NOT NULL DEFAULT 0,
    keep_local INTEGER NOT NULL DEFAULT 0,
    keep_local_status INTEGER NOT NULL DEFAULT 0,
    in_my_library INTEGER NOT NULL DEFAULT 0,
    is_compilation INTEGER NOT NULL DEFAULT 0,
    date_added INTEGER NOT NULL DEFAULT 0,
    show_composer INTEGER NOT NULL DEFAULT 0,
    is_music_show INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS item_extra (
    item_pid INTEGER PRIMARY KEY,
    title TEXT NOT NULL DEFAULT '',
    sort_title TEXT,
    disc_count INTEGER NOT NULL DEFAULT 0,
    track_count INTEGER NOT NULL DEFAULT 0,
    total_time_ms REAL NOT NULL DEFAULT 0,
    year INTEGER NOT NULL DEFAULT 0,
    location TEXT NOT NULL DEFAULT '',
    file_size INTEGER NOT NULL DEFAULT 0,
    integrity BLOB,
    is_audible_audio_book INTEGER NOT NULL DEFAULT 0,
    date_modified INTEGER NOT NULL DEFAULT 0,
    media_kind INTEGER NOT NULL DEFAULT 0,
    content_rating INTEGER NOT NULL DEFAULT 0,
    content_rating_level INTEGER NOT NULL DEFAULT 0,
    is_user_disabled INTEGER NOT NULL DEFAULT 0,
    bpm INTEGER NOT NULL DEFAULT 0,
    genius_id INTEGER NOT NULL DEFAULT 0,
    comment TEXT,
    grouping TEXT,
    description TEXT,
    description_long TEXT,
    collection_description TEXT,
    copyright TEXT,
    pending_genius_checksum INTEGER NOT NULL DEFAULT 0,
    category_id INTEGER NOT NULL DEFAULT 0,
    location_kind_id INTEGER NOT NULL DEFAULT 0,
    version TEXT NOT NULL DEFAULT '',
    display_version TEXT NOT NULL DEFAULT '',
    classical_work TEXT NOT NULL DEFAULT '',
    classical_movement TEXT NOT NULL DEFAULT '',
    classical_movement_count INTEGER NOT NULL DEFAULT 0,
    classical_movement_number INTEGER NOT NULL DEFAULT 0,
    classical_show_work_as_display_name INTEGER NOT NULL DEFAULT 0,
    artwork_joe_colors TEXT NOT NULL DEFAULT '',
    date_downloaded INTEGER NOT NULL DEFAULT 0,
    is_vocal_attenuation_allowed INTEGER NOT NULL DEFAULT 0,
    optimistically_available INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS item_store (
    item_pid INTEGER PRIMARY KEY,
    store_item_id INTEGER NOT NULL DEFAULT 0,
    subscription_store_item_id INTEGER NOT NULL DEFAULT 0,
    store_saga_id INTEGER NOT NULL DEFAULT 0,
    store_artist_id INTEGER NOT NULL DEFAULT 0,
    store_album_id INTEGER NOT NULL DEFAULT 0,
    store_composer_id INTEGER NOT NULL DEFAULT 0,
    store_genre_id INTEGER NOT NULL DEFAULT 0,
    store_playlist_id INTEGER NOT NULL DEFAULT 0,
    account_id INTEGER NOT NULL DEFAULT 0,
    purchase_history_id INTEGER NOT NULL DEFAULT 0,
    home_sharing_id INTEGER NOT NULL DEFAULT 0,
    sync_id INTEGER NOT NULL DEFAULT 0,
    is_subscription INTEGER NOT NULL DEFAULT 0,
    is_ota_purchased INTEGER NOT NULL DEFAULT 0,
    cloud_in_my_library INTEGER NOT NULL DEFAULT 0,
    sync_in_my_library INTEGER NOT NULL DEFAULT 0,
    cloud_asset_available INTEGER NOT NULL DEFAULT 1,
    cloud_album_id TEXT NOT NULL DEFAULT '',
    cloud_library_universal_id TEXT NOT NULL DEFAULT '',
    asset_adam_id INTEGER NOT NULL DEFAULT 0,
    reporting_adam_id TEXT NOT NULL DEFAULT '',
    audio_traits TEXT NOT NULL DEFAULT '',
    audio_traits_hls TEXT NOT NULL DEFAULT '',
    cached_asset INTEGER NOT NULL DEFAULT 0,
    cloud_playback_endpoint_type INTEGER NOT NULL DEFAULT 0,
    downloaded_audio_trait INTEGER NOT NULL DEFAULT 0,
    playlist_is_editorial_spatial INTEGER NOT NULL DEFAULT 0,
    preview_url TEXT NOT NULL DEFAULT '',
    share_url TEXT NOT NULL DEFAULT '',
    track_kind TEXT NOT NULL DEFAULT 'library-songs',
    artists_json TEXT NOT NULL DEFAULT '',
    catalog_id_text TEXT NOT NULL DEFAULT '',
    artist_id_text TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS item_stats (
    item_pid INTEGER PRIMARY KEY,
    user_rating INTEGER NOT NULL DEFAULT 0,
    user_rating_is_derived INTEGER NOT NULL DEFAULT 0,
    needs_restore INTEGER NOT NULL DEFAULT 0,
    download_identifier TEXT,
    play_count_user INTEGER NOT NULL DEFAULT 0,
    play_count_recent INTEGER NOT NULL DEFAULT 0,
    has_been_played INTEGER NOT NULL DEFAULT 0,
    date_played INTEGER NOT NULL DEFAULT 0,
    date_skipped INTEGER NOT NULL DEFAULT 0,
    date_accessed INTEGER NOT NULL DEFAULT 0,
    is_alarm INTEGER NOT NULL DEFAULT 0,
    skip_count_user INTEGER NOT NULL DEFAULT 0,
    skip_count_recent INTEGER NOT NULL DEFAULT 0,
    remember_bookmark INTEGER NOT NULL DEFAULT 0,
    bookmark_time_ms REAL NOT NULL DEFAULT 0,
    hidden INTEGER NOT NULL DEFAULT 0,
    chosen_by_auto_fill INTEGER NOT NULL DEFAULT 0,
    liked_state INTEGER NOT NULL DEFAULT 0,
    liked_state_changed INTEGER NOT NULL DEFAULT 0,
    liked_state_changed_date INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS item_playback (
    item_pid INTEGER PRIMARY KEY,
    audio_format INTEGER NOT NULL DEFAULT 0,
    bit_rate INTEGER NOT NULL DEFAULT 0,
    codec_type INTEGER NOT NULL DEFAULT 0,
    codec_subtype INTEGER NOT NULL DEFAULT 0,
    data_kind INTEGER NOT NULL DEFAULT 0,
    data_url TEXT,
    duration INTEGER NOT NULL DEFAULT 0,
    eq_preset TEXT,
    format TEXT,
    gapless_heuristic_info INTEGER NOT NULL DEFAULT 0,
    gapless_encoding_delay INTEGER NOT NULL DEFAULT 0,
    gapless_encoding_drain INTEGER NOT NULL DEFAULT 0,
    gapless_last_frame_resynch INTEGER NOT NULL DEFAULT 0,
    has_video INTEGER NOT NULL DEFAULT 0,
    relative_volume INTEGER,
    sample_rate REAL NOT NULL DEFAULT 0,
    start_time_ms REAL NOT NULL DEFAULT 0,
    stop_time_ms REAL NOT NULL DEFAULT 0,
    volume_normalization_energy INTEGER NOT NULL DEFAULT 0,
    progression_direction INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS item_video (
    item_pid INTEGER PRIMARY KEY,
    audio_track_locale TEXT NOT NULL DEFAULT '',
    episode_sub_sort_order INTEGER NOT NULL DEFAULT 0,
    episode_type INTEGER NOT NULL DEFAULT 0,
    episode_type_display_name TEXT NOT NULL DEFAULT '',
    has_hls INTEGER NOT NULL DEFAULT 0,
    show_sort_type INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS item_artist (
    item_artist_pid INTEGER PRIMARY KEY,
    item_artist TEXT NOT NULL DEFAULT '',
    sort_item_artist TEXT,
    series_name TEXT NOT NULL DEFAULT '',
    store_id INTEGER NOT NULL DEFAULT 0,
    cloud_library_id TEXT NOT NULL DEFAULT '',
    representative_item_pid INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS album_artist (
    album_artist_pid INTEGER PRIMARY KEY,
    album_artist TEXT NOT NULL DEFAULT '',
    sort_album_artist TEXT,
    album_artist_order INTEGER NOT NULL DEFAULT 0,
    order_section INTEGER NOT NULL DEFAULT 0,
    representative_item_pid INTEGER NOT NULL DEFAULT 0,
    store_id INTEGER NOT NULL DEFAULT 0,
    cloud_library_id TEXT NOT NULL DEFAULT '',
    liked_state INTEGER NOT NULL DEFAULT 0,
    date_favorited INTEGER NOT NULL DEFAULT 0,
    date_added INTEGER NOT NULL DEFAULT 0,
    subtitle_text TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS album (
    album_pid INTEGER PRIMARY KEY,
    album TEXT NOT NULL DEFAULT '',
    sort_album TEXT,
    album_artist_pid INTEGER NOT NULL DEFAULT 0,
    representative_item_pid INTEGER NOT NULL DEFAULT 0,
    grouping_key BLOB,
    cloud_status INTEGER NOT NULL DEFAULT 0,
    user_rating INTEGER NOT NULL DEFAULT 0,
    user_rating_is_derived INTEGER NOT NULL DEFAULT 0,
    liked_state INTEGER NOT NULL DEFAULT 0,
    all_compilations INTEGER NOT NULL DEFAULT 0,
    feed_url TEXT,
    season_number INTEGER NOT NULL DEFAULT 0,
    album_year INTEGER NOT NULL DEFAULT 0,
    keep_local INTEGER NOT NULL DEFAULT 0,
    keep_local_status INTEGER NOT NULL DEFAULT 0,
    app_data BLOB,
    contains_classical_work INTEGER NOT NULL DEFAULT 0,
    date_played_local INTEGER NOT NULL DEFAULT 0,
    store_id INTEGER NOT NULL DEFAULT 0,
    date_favorited INTEGER NOT NULL DEFAULT 0,
    cloud_library_id TEXT NOT NULL DEFAULT '',
    artwork_variants_info TEXT NOT NULL DEFAULT '',
    album_type INTEGER NOT NULL DEFAULT 0,
    is_prerelease INTEGER NOT NULL DEFAULT 0,
    expected_release_date INTEGER NOT NULL DEFAULT 0,
    display_countdown_timer INTEGER NOT NULL DEFAULT 0,
    channel_id TEXT NOT NULL DEFAULT '',
    has_all_tracks INTEGER NOT NULL DEFAULT 0,
    is_followed INTEGER NOT NULL DEFAULT 0,
    date_added INTEGER NOT NULL DEFAULT 0,
    subtitle_text TEXT NOT NULL DEFAULT '',
    is_explicit INTEGER NOT NULL DEFAULT 0,
    catalog_id_text TEXT NOT NULL DEFAULT '',
    share_url TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS composer (
    composer_pid INTEGER PRIMARY KEY,
    composer TEXT NOT NULL DEFAULT '',
    sort_composer TEXT,
    representative_item_pid INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS genre (
    genre_id INTEGER PRIMARY KEY,
    genre TEXT NOT NULL DEFAULT '',
    representative_item_pid INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS container (
    container_pid INTEGER PRIMARY KEY,
    distinguished_kind INTEGER NOT NULL DEFAULT 0,
    date_created INTEGER NOT NULL DEFAULT 0,
    date_modified INTEGER NOT NULL DEFAULT 0,
    date_played INTEGER NOT NULL DEFAULT 0,
    date_played_local INTEGER NOT NULL DEFAULT 0,
    date_downloaded INTEGER NOT NULL DEFAULT 0,
    name TEXT NOT NULL DEFAULT '',
    name_order INTEGER NOT NULL DEFAULT 0,
    order_section INTEGER NOT NULL DEFAULT -1,
    is_owner INTEGER NOT NULL DEFAULT 1,
    is_editable INTEGER NOT NULL DEFAULT 0,
    parent_pid INTEGER NOT NULL DEFAULT 0,
    contained_media_type INTEGER NOT NULL DEFAULT 0,
    workout_template_id INTEGER NOT NULL DEFAULT 0,
    is_hidden INTEGER NOT NULL DEFAULT 0,
    is_ignorable_itunes_playlist INTEGER NOT NULL DEFAULT 0,
    description TEXT,
    play_count_user INTEGER NOT NULL DEFAULT 0,
    play_count_recent INTEGER NOT NULL DEFAULT 0,
    liked_state INTEGER NOT NULL DEFAULT 0,
    smart_evaluation_order INTEGER NOT NULL DEFAULT 0,
    smart_is_folder INTEGER NOT NULL DEFAULT 0,
    smart_is_dynamic INTEGER NOT NULL DEFAULT 0,
    smart_is_filtered INTEGER NOT NULL DEFAULT 0,
    smart_is_genius INTEGER NOT NULL DEFAULT 0,
    smart_enabled_only INTEGER NOT NULL DEFAULT 0,
    smart_is_limited INTEGER NOT NULL DEFAULT 0,
    smart_limit_kind INTEGER NOT NULL DEFAULT 0,
    smart_limit_order INTEGER NOT NULL DEFAULT 0,
    smart_limit_value INTEGER NOT NULL DEFAULT 0,
    smart_reverse_limit_order INTEGER NOT NULL DEFAULT 0,
    smart_criteria BLOB,
    play_order INTEGER NOT NULL DEFAULT 0,
    is_reversed INTEGER NOT NULL DEFAULT 0,
    album_field_order INTEGER NOT NULL DEFAULT 0,
    repeat_mode INTEGER NOT NULL DEFAULT 0,
    shuffle_items INTEGER NOT NULL DEFAULT 0,
    has_been_shuffled INTEGER NOT NULL DEFAULT 0,
    filepath TEXT NOT NULL DEFAULT '',
    is_saveable INTEGER NOT NULL DEFAULT 0,
    is_src_remote INTEGER NOT NULL DEFAULT 0,
    is_ignored_syncing INTEGER NOT NULL DEFAULT 0,
    container_type INTEGER NOT NULL DEFAULT 0,
    container_kind INTEGER NOT NULL DEFAULT 0,
    container_sort_descriptor INTEGER NOT NULL DEFAULT 0,
    container_sort_order INTEGER NOT NULL DEFAULT 0,
    is_container_type_active_target INTEGER NOT NULL DEFAULT 0,
    orig_date_modified INTEGER NOT NULL DEFAULT 0,
    store_cloud_id INTEGER NOT NULL DEFAULT 0,
    has_cloud_play_order INTEGER NOT NULL DEFAULT 0,
    cloud_global_id TEXT NOT NULL DEFAULT '',
    cloud_library_universal_id TEXT NOT NULL DEFAULT '',
    cloud_share_url TEXT NOT NULL DEFAULT '',
    cloud_is_public INTEGER NOT NULL DEFAULT 0,
    cloud_is_visible INTEGER NOT NULL DEFAULT 0,
    cloud_is_subscribed INTEGER NOT NULL DEFAULT 0,
    cloud_is_curator_playlist INTEGER NOT NULL DEFAULT 0,
    cloud_is_sharing_disabled INTEGER NOT NULL DEFAULT 0,
    cloud_author_store_id INTEGER NOT NULL DEFAULT 0,
    cloud_author_display_name TEXT NOT NULL DEFAULT '',
    cloud_author_handle TEXT NOT NULL DEFAULT '',
    cloud_author_store_url TEXT NOT NULL DEFAULT '',
    cloud_min_refresh_interval INTEGER NOT NULL DEFAULT 0,
    cloud_last_update_time INTEGER NOT NULL DEFAULT 0,
    cloud_user_count INTEGER NOT NULL DEFAULT 0,
    cloud_global_play_count INTEGER NOT NULL DEFAULT 0,
    cloud_global_like_count INTEGER NOT NULL DEFAULT 0,
    cloud_version_hash TEXT NOT NULL DEFAULT '',
    keep_local INTEGER NOT NULL DEFAULT 0,
    keep_local_status INTEGER NOT NULL DEFAULT 0,
    external_vendor_identifier TEXT NOT NULL DEFAULT '',
    external_vendor_display_name TEXT NOT NULL DEFAULT '',
    external_vendor_container_tag TEXT NOT NULL DEFAULT '',
    is_external_vendor_playlist INTEGER NOT NULL DEFAULT 0,
    sync_id INTEGER NOT NULL DEFAULT 0,
    sync_to_cloud INTEGER NOT NULL DEFAULT 0,
    is_collaborative INTEGER NOT NULL DEFAULT 0,
    collaborator_status INTEGER NOT NULL DEFAULT 0,
    collaboration_invite_type INTEGER NOT NULL DEFAULT 0,
    collaboration_invite_link TEXT NOT NULL DEFAULT '',
    collaboration_invite_expiration INTEGER NOT NULL DEFAULT 0,
    collaboration_join_request_pending INTEGER NOT NULL DEFAULT 0,
    cover_artwork_recipe TEXT NOT NULL DEFAULT '',
    artwork_variants_info TEXT NOT NULL DEFAULT '',
    category_type_mask TEXT NOT NULL DEFAULT '',
    grouping_sort_key INTEGER NOT NULL DEFAULT 0,
    intelligence_session_id TEXT DEFAULT '',
    should_display_index INTEGER NOT NULL DEFAULT 0,
    is_favorite_songs INTEGER NOT NULL DEFAULT 0,
    subtitle_text TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS container_item (
    container_item_pid INTEGER PRIMARY KEY,
    container_pid INTEGER NOT NULL DEFAULT 0,
    item_pid INTEGER NOT NULL DEFAULT 0,
    position INTEGER NOT NULL DEFAULT 0,
    item_uuid TEXT NOT NULL DEFAULT '',
    item_position_uuid TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS person (
    person_pid INTEGER PRIMARY KEY,
    cloud_id TEXT NOT NULL UNIQUE,
    handle TEXT NOT NULL DEFAULT '',
    name TEXT NOT NULL DEFAULT '',
    image_url TEXT NOT NULL DEFAULT '',
    image_token TEXT NOT NULL DEFAULT '',
    is_light_profile INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS container_person (
    container_person_pid INTEGER PRIMARY KEY,
    container_pid INTEGER NOT NULL DEFAULT 0,
    person_pid INTEGER NOT NULL DEFAULT 0,
    person_role INTEGER NOT NULL DEFAULT 0,
    UNIQUE (container_pid, person_pid)
);

CREATE TABLE IF NOT EXISTS container_item_person (
    container_item_person_pid INTEGER PRIMARY KEY,
    container_item_pid INTEGER NOT NULL DEFAULT 0,
    person_pid INTEGER NOT NULL DEFAULT 0,
    UNIQUE (container_item_pid, person_pid)
);

CREATE TABLE IF NOT EXISTS container_item_reaction (
    container_item_reaction_pid INTEGER PRIMARY KEY,
    container_item_pid INTEGER NOT NULL DEFAULT 0,
    person_pid INTEGER NOT NULL DEFAULT 0,
    reaction_date INTEGER NOT NULL DEFAULT 0,
    reaction_data TEXT NOT NULL DEFAULT '',
    is_hidden INTEGER NOT NULL DEFAULT 0,
    UNIQUE (container_item_pid, person_pid, reaction_data)
);

CREATE TABLE IF NOT EXISTS pin (
    item_pid INTEGER PRIMARY KEY,
    entity_type INTEGER NOT NULL DEFAULT 0,
    position INTEGER NOT NULL DEFAULT 0,
    position_uuid TEXT NOT NULL DEFAULT '',
    action INTEGER NOT NULL DEFAULT 0,
    timestamp INTEGER NOT NULL DEFAULT 0,
    cloud_id TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS artwork (
    artwork_token TEXT NOT NULL DEFAULT '',
    artwork_source_type INTEGER NOT NULL DEFAULT 0,
    relative_path TEXT NOT NULL DEFAULT '',
    artwork_type INTEGER NOT NULL DEFAULT 0,
    interest_data BLOB,
    artwork_variant_type INTEGER NOT NULL DEFAULT 0,
    UNIQUE (artwork_token, artwork_source_type, artwork_variant_type)
);

CREATE TABLE IF NOT EXISTS artwork_token (
    artwork_token TEXT NOT NULL DEFAULT '',
    artwork_source_type INTEGER NOT NULL DEFAULT 0,
    artwork_type INTEGER NOT NULL DEFAULT 0,
    entity_pid INTEGER NOT NULL DEFAULT 0,
    entity_type INTEGER NOT NULL DEFAULT 0,
    artwork_variant_type INTEGER NOT NULL DEFAULT 0,
    UNIQUE (artwork_source_type, artwork_type, entity_pid, entity_type, artwork_variant_type)
);

CREATE TABLE IF NOT EXISTS best_artwork_token (
    entity_pid INTEGER NOT NULL DEFAULT 0,
    entity_type INTEGER NOT NULL DEFAULT 0,
    artwork_type INTEGER NOT NULL DEFAULT 0,
    available_artwork_token TEXT NOT NULL DEFAULT '',
    fetchable_artwork_token TEXT NOT NULL DEFAULT '',
    fetchable_artwork_source_type INTEGER NOT NULL DEFAULT 0,
    artwork_variant_type INTEGER NOT NULL DEFAULT 0,
    UNIQUE (entity_pid, entity_type, artwork_type, artwork_variant_type)
);

CREATE TABLE IF NOT EXISTS lyrics (
    item_pid INTEGER PRIMARY KEY,
    fetchable_lyrics_token TEXT NOT NULL DEFAULT '',
    offline_lyrics_expiration INTEGER NOT NULL DEFAULT 0,
    offline_lyrics_location TEXT NOT NULL DEFAULT '',
    store_lyrics_available INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS item_kvs (
    item_pid INTEGER PRIMARY KEY,
    key TEXT NOT NULL DEFAULT ''
);

CREATE TABLE IF NOT EXISTS cloud_kvs (
    key TEXT PRIMARY KEY,
    play_count_user INTEGER NOT NULL DEFAULT 0,
    has_been_played INTEGER NOT NULL DEFAULT 0,
    bookmark_time_ms REAL NOT NULL DEFAULT 0,
    bookmark_sync_timestamp INTEGER NOT NULL DEFAULT 0,
    bookmark_sync_revision INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS downloaded_item (
    downloaded_item_pid INTEGER PRIMARY KEY,
    item_pid INTEGER NOT NULL DEFAULT 0,
    container_pid INTEGER NOT NULL DEFAULT 0,
    album_pid INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS play_event (
    play_event_pid INTEGER PRIMARY KEY,
    date_played INTEGER NOT NULL DEFAULT 0,
    album_pid INTEGER NOT NULL DEFAULT 0,
    container_pid INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS entity_changes (
    class INTEGER NOT NULL DEFAULT 0,
    entity_pid INTEGER NOT NULL DEFAULT 0,
    source_pid INTEGER NOT NULL DEFAULT 0,
    change_type INTEGER NOT NULL DEFAULT 0,
    property_changes TEXT NOT NULL DEFAULT '',
    non_property_changes TEXT NOT NULL DEFAULT '',
    staged_for_flush INTEGER NOT NULL DEFAULT 0,
    timestamp INTEGER NOT NULL DEFAULT 0,
    UNIQUE (class, entity_pid, source_pid, change_type)
);

CREATE TABLE IF NOT EXISTS entity_changes_cloudCmd (
    pid INTEGER PRIMARY KEY NOT NULL DEFAULT 0,
    class INTEGER NOT NULL DEFAULT 0,
    entity_pid INTEGER NOT NULL DEFAULT 0,
    source_pid INTEGER NOT NULL DEFAULT 0,
    change_type INTEGER NOT NULL DEFAULT 0,
    property_changes TEXT NOT NULL DEFAULT '',
    non_property_changes TEXT NOT NULL DEFAULT '',
    timestamp INTEGER NOT NULL DEFAULT 0,
    UNIQUE (class, entity_pid, source_pid, change_type)
);

CREATE TABLE IF NOT EXISTS entity_command (
    command_pid INTEGER PRIMARY KEY,
    container_pid INTEGER NOT NULL DEFAULT 0,
    timestamp INTEGER NOT NULL DEFAULT 0,
    command_data TEXT NOT NULL DEFAULT '',
    feature INTEGER NOT NULL DEFAULT 0,
    UNIQUE (container_pid, timestamp)
);

CREATE TABLE IF NOT EXISTS collaborative_container_command (
    command_pid INTEGER PRIMARY KEY,
    container_pid INTEGER NOT NULL DEFAULT 0,
    timestamp INTEGER NOT NULL DEFAULT 0,
    command_data TEXT NOT NULL DEFAULT '',
    UNIQUE (container_pid, timestamp)
);

CREATE TABLE IF NOT EXISTS amuseic_detail_cache (
    kind TEXT NOT NULL,
    id TEXT NOT NULL,
    lang TEXT NOT NULL,
    version INTEGER NOT NULL DEFAULT 0,
    saved_at_unix INTEGER NOT NULL DEFAULT 0,
    page_json TEXT NOT NULL,
    PRIMARY KEY (kind, id)
);

CREATE TABLE IF NOT EXISTS amuseic_collection_cache (
    collection TEXT PRIMARY KEY,
    version INTEGER NOT NULL DEFAULT 0,
    saved_at_unix INTEGER NOT NULL DEFAULT 0,
    payload_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS amuseic_song_tags (
    daap_id INTEGER PRIMARY KEY,
    tags_json TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS ItemAlbumPid ON item (album_pid ASC);
CREATE INDEX IF NOT EXISTS ItemArtistPid ON item (item_artist_pid ASC);
CREATE INDEX IF NOT EXISTS ItemMediaType ON item (media_type ASC, title_order ASC);
CREATE INDEX IF NOT EXISTS ItemStoreUniversalId ON item_store (cloud_library_universal_id ASC);
CREATE INDEX IF NOT EXISTS ItemStoreSyncId ON item_store (sync_id ASC);
CREATE INDEX IF NOT EXISTS ItemStoreSubAdamId ON item_store (subscription_store_item_id ASC);
CREATE INDEX IF NOT EXISTS AlbumCloudLibraryID ON album (cloud_library_id ASC);
CREATE INDEX IF NOT EXISTS AlbumArtistCloudLibraryID ON album_artist (cloud_library_id ASC);
CREATE INDEX IF NOT EXISTS AlbumArtistStoreID ON album_artist (store_id ASC);
CREATE INDEX IF NOT EXISTS ContainerOrderSection ON container (order_section ASC);
CREATE INDEX IF NOT EXISTS ContainerCloudUniversalId ON container (cloud_library_universal_id ASC);
CREATE INDEX IF NOT EXISTS ContainerCloudGlobalId ON container (cloud_global_id ASC);
CREATE INDEX IF NOT EXISTS ContainerItemContainerPid ON container_item (container_pid ASC, position ASC);
CREATE INDEX IF NOT EXISTS PersonCloudID ON person (cloud_id ASC);
CREATE INDEX IF NOT EXISTS ContainerPersonContainerPersistentID ON container_person (container_pid ASC);
CREATE INDEX IF NOT EXISTS ContainerPersonPersonPersistentID ON container_person (person_pid ASC);
CREATE INDEX IF NOT EXISTS ContainerItemPerson ON container_item_person (container_item_pid ASC);
CREATE INDEX IF NOT EXISTS ContainerItemReactionItemPersistentID ON container_item_reaction (container_item_pid ASC);
CREATE INDEX IF NOT EXISTS ContainerItemReactionPersonPersistentID ON container_item_reaction (person_pid ASC);
"#;

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct StoredPin {
    pub item_pid: i64,
    pub entity_type: i64,
    pub position: i64,
    pub position_uuid: String,
    pub action: i64,
    pub timestamp: i64,
    pub cloud_id: String,
}

#[derive(Debug, Clone, Default)]
pub struct ContainerItemInput {
    pub track: TrackItem,
    pub daap_id: u32,
}

pub struct LibraryDb {
    path: Option<PathBuf>,
    conn: Mutex<Connection>,
}

impl std::fmt::Debug for LibraryDb {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("LibraryDb")
            .field("path", &self.path)
            .finish()
    }
}

impl LibraryDb {
    pub fn open(dir: Option<&Path>) -> rusqlite::Result<Self> {
        let (path, conn) = if let Some(root) = dir {
            let _ = std::fs::create_dir_all(root);
            let db_path = root.join("library.db");
            let c = Connection::open(&db_path)?;
            (Some(db_path), c)
        } else {
            (None, Connection::open_in_memory()?)
        };

        init_connection(&conn)?;
        Ok(Self {
            path,
            conn: Mutex::new(conn),
        })
    }

    pub fn db_path(&self) -> Option<&Path> {
        self.path.as_deref()
    }

    pub fn reset(&self) -> rusqlite::Result<()> {
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        for table in [
            "library_property",
            "item",
            "amuseic_song_tags",
            "item_extra",
            "item_store",
            "item_stats",
            "item_playback",
            "item_video",
            "item_artist",
            "album_artist",
            "album",
            "composer",
            "genre",
            "container",
            "container_item",
            "person",
            "container_person",
            "container_item_person",
            "container_item_reaction",
            "pin",
            "artwork",
            "artwork_token",
            "best_artwork_token",
            "lyrics",
            "item_kvs",
            "cloud_kvs",
            "downloaded_item",
            "play_event",
            "entity_changes",
            "entity_changes_cloudCmd",
            "entity_command",
            "collaborative_container_command",
            "amuseic_detail_cache",
            "amuseic_collection_cache",
        ] {
            tx.execute(&format!("DELETE FROM {table}"), [])?;
        }
        tx.commit()
    }

    pub fn load_sync_meta(&self) -> Option<LibrarySyncMeta> {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let raw: Option<String> = conn
            .query_row(
                "SELECT value FROM library_property WHERE source_id = ?1 AND key = 'sync_meta_json'",
                params![SOURCE_ID_CLOUD],
                |row| row.get(0),
            )
            .optional()
            .ok()
            .flatten();
        raw.and_then(|json| serde_json::from_str(&json).ok())
    }

    pub fn save_sync_meta(&self, meta: &LibrarySyncMeta) -> rusqlite::Result<()> {
        let json = serde_json::to_string(meta).unwrap_or_default();
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        set_property_tx(&tx, "sync_meta_json", &json)?;
        set_property_tx(&tx, "store_version", &meta.version.to_string())?;
        set_property_tx(&tx, "lang", &meta.lang)?;
        if let Some(rev) = meta.daap_revision {
            set_property_tx(&tx, "daap_revision", &rev.to_string())?;
        }
        set_property_tx(
            &tx,
            "last_full_sync_unix",
            &meta.last_full_sync_unix.to_string(),
        )?;
        set_property_tx(&tx, "last_probe_unix", &meta.last_probe_unix.to_string())?;
        tx.execute(
            "INSERT INTO source (source_id, last_playback_data_sync_date)
             VALUES (?1, ?2)
             ON CONFLICT(source_id) DO UPDATE SET last_playback_data_sync_date = excluded.last_playback_data_sync_date",
            params![SOURCE_ID_CLOUD, meta.last_probe_unix as i64],
        )?;
        tx.commit()
    }

    pub fn load_playlist_only_songs(&self) -> HashMap<u32, TrackItem> {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let raw: Option<String> = conn
            .query_row(
                "SELECT value FROM library_property WHERE source_id = ?1 AND key = 'playlist_only_songs_json'",
                params![SOURCE_ID_CLOUD],
                |row| row.get(0),
            )
            .optional()
            .ok()
            .flatten();
        raw.and_then(|json| serde_json::from_str(&json).ok())
            .unwrap_or_default()
    }

    pub fn save_playlist_only_songs(
        &self,
        songs: &HashMap<u32, TrackItem>,
    ) -> rusqlite::Result<()> {
        let json = serde_json::to_string(songs).unwrap_or_default();
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        set_property_tx(&tx, "playlist_only_songs_json", &json)?;
        tx.commit()
    }

    /// JSON of the tags of each of these songs that has any stored.
    pub fn load_song_tags(&self, daap_ids: &[u32]) -> rusqlite::Result<Vec<(u32, String)>> {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let mut stmt =
            conn.prepare("SELECT tags_json FROM amuseic_song_tags WHERE daap_id = ?1")?;
        let mut out = Vec::with_capacity(daap_ids.len());
        for &daap_id in daap_ids {
            let json = stmt.query_row(params![daap_id], |row| row.get(0));
            if let Some(json) = json.optional()? {
                out.push((daap_id, json));
            }
        }
        Ok(out)
    }

    /// Deletes the tags of `removed`, or of every song when `replace_all`, then stores `tags`.
    pub fn save_song_tags(
        &self,
        tags: &[(u32, String)],
        removed: &[u32],
        replace_all: bool,
    ) -> rusqlite::Result<()> {
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        if replace_all {
            tx.execute("DELETE FROM amuseic_song_tags", [])?;
        }
        {
            let mut delete = tx.prepare("DELETE FROM amuseic_song_tags WHERE daap_id = ?1")?;
            for daap_id in removed {
                delete.execute(params![daap_id])?;
            }
            let mut insert = tx.prepare(
                "INSERT OR REPLACE INTO amuseic_song_tags (daap_id, tags_json) VALUES (?1, ?2)",
            )?;
            for (daap_id, json) in tags {
                insert.execute(params![daap_id, json])?;
            }
        }
        tx.commit()
    }

    pub fn has_collection(&self, collection: &str) -> bool {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let flag: Option<String> = conn
            .query_row(
                "SELECT value FROM library_property WHERE source_id = ?1 AND key = ?2",
                params![SOURCE_ID_CLOUD, format!("has_collection:{collection}")],
                |row| row.get(0),
            )
            .optional()
            .ok()
            .flatten();
        flag.as_deref() == Some("1")
    }

    pub fn save_songs(
        &self,
        songs: &SongList,
        id_map: &HashMap<u32, String>,
    ) -> rusqlite::Result<()> {
        let mut daap_by_track_id: HashMap<&str, u32> = HashMap::with_capacity(id_map.len());
        for (&daap_id, tid) in id_map {
            if daap_id > 0 && !tid.is_empty() {
                daap_by_track_id.insert(tid.as_str(), daap_id);
            }
        }

        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;

        // Replace audio items (`media_type = 8`, ML3 music) while preserving music videos (`media_type = 2048`).
        delete_items_by_media_type_tx(&tx, 8)?;

        for (order_idx, song) in songs.iter().enumerate() {
            let track = song.to_track();
            let daap_id = daap_by_track_id
                .get(track.id.as_str())
                .copied()
                .or_else(|| parse_daap_prefix(&track.id))
                .unwrap_or(0);
            upsert_item_tx(&tx, &track, daap_id, 8, order_idx as i64)?;
        }

        set_property_tx(&tx, "has_collection:songs", "1")?;
        tx.commit()
    }

    pub fn load_songs(&self) -> Option<Arc<SongList>> {
        if !self.has_collection("songs") {
            return None;
        }
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tracks = query_items(&conn, 8, SongFilter::All).ok()?;
        let mut builder = SongListBuilder::default();
        for t in &tracks {
            builder.push(t);
        }
        Some(Arc::new(builder.finish()))
    }

    pub fn find_songs(&self, filter: SongFilter<'_>) -> rusqlite::Result<Vec<TrackItem>> {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        query_items(&conn, 8, filter)
    }

    /// The DAAP ID of the song with this library ID, or else this catalog ID.
    pub fn daap_id_of_song(&self, id: &str) -> rusqlite::Result<Option<u32>> {
        if id.is_empty() {
            return Ok(None);
        }
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        for column in ["cloud_library_universal_id", "catalog_id_text"] {
            let found = conn
                .query_row(
                    &format!(
                        "SELECT s.sync_id
                         FROM item_store s JOIN item i ON i.item_pid = s.item_pid
                         WHERE s.{column} = ?1 AND +i.media_type = 8 AND s.sync_id > 0
                         LIMIT 1"
                    ),
                    params![id],
                    |row| row.get(0),
                )
                .optional()?;
            if found.is_some() {
                return Ok(found);
            }
        }
        Ok(None)
    }

    /// Rewrites the saved songs that have the same IDs.
    pub fn update_songs(&self, tracks: &[TrackItem]) -> rusqlite::Result<()> {
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        for track in tracks {
            let Some((item_pid, title_order, daap_id)) = saved_song_tx(&tx, &track.id)? else {
                continue;
            };
            delete_entity_artwork_tx(&tx, item_pid, ENTITY_TYPE_ITEM)?;
            upsert_item_tx(&tx, track, daap_id, 8, title_order)?;
            // An artist row otherwise keeps its first name.
            tx.execute(
                "UPDATE item_artist SET item_artist = ?1, sort_item_artist = ?2
                 WHERE item_artist_pid = (SELECT item_artist_pid FROM item WHERE item_pid = ?3)",
                params![
                    track.artist_name,
                    track.artist_name.to_lowercase(),
                    item_pid
                ],
            )?;
        }
        tx.commit()
    }

    /// Deletes the songs with the IDs `removed`, then saves `changed` with their DAAP IDs. A
    /// song that was saved before keeps its place, and a new one goes last.
    pub fn change_songs(
        &self,
        removed: &HashSet<String>,
        changed: &[(u32, TrackItem)],
    ) -> rusqlite::Result<()> {
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        for id in removed {
            if let Some((item_pid, ..)) = saved_song_tx(&tx, id)? {
                delete_item_tx(&tx, item_pid)?;
            }
        }
        let mut last: i64 = tx.query_row(
            "SELECT COALESCE(MAX(title_order), -1) FROM item WHERE media_type = 8",
            [],
            |row| row.get(0),
        )?;
        for (daap_id, track) in changed {
            let order = if let Some((item_pid, order, _)) = saved_song_tx(&tx, &track.id)? {
                delete_item_tx(&tx, item_pid)?;
                order
            } else {
                last += 1;
                last
            };
            upsert_item_tx(&tx, track, *daap_id, 8, order)?;
        }
        set_property_tx(&tx, "has_collection:songs", "1")?;
        tx.commit()
    }

    /// Replaces the albums and artists with these IDs by `albums` and `artists`.
    pub fn update_albums_and_artists(
        &self,
        ids: &HashSet<String>,
        albums: &[LockupItem],
        artists: &[LockupItem],
    ) -> rusqlite::Result<()> {
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        for id in ids {
            let (album_pid, artist_pid) = (stable_pid("album", id), stable_pid("artist", id));
            tx.execute("DELETE FROM album WHERE album_pid = ?1", [album_pid])?;
            tx.execute(
                "DELETE FROM album_artist WHERE album_artist_pid = ?1",
                [artist_pid],
            )?;
            delete_entity_artwork_tx(&tx, album_pid, ENTITY_TYPE_ALBUM)?;
            delete_entity_artwork_tx(&tx, artist_pid, ENTITY_TYPE_ARTIST)?;
        }
        for album in albums {
            insert_album_tx(&tx, album)?;
        }
        for artist in artists {
            let order = tx.query_row(
                "SELECT COALESCE(
                    (SELECT MIN(album_artist_order) FROM album_artist WHERE LOWER(album_artist) >= ?1),
                    (SELECT MAX(album_artist_order) + 1 FROM album_artist),
                    0)",
                [artist.title.to_lowercase()],
                |row| row.get(0),
            )?;
            insert_artist_tx(&tx, artist, order)?;
        }
        tx.commit()
    }

    pub fn save_music_videos(
        &self,
        items: &[LockupItem],
        tracks: &[TrackItem],
        id_map: &HashMap<u32, String>,
    ) -> rusqlite::Result<()> {
        let mut daap_by_track_id: HashMap<&str, u32> = HashMap::with_capacity(id_map.len());
        for (&daap_id, tid) in id_map {
            if daap_id > 0 && !tid.is_empty() {
                daap_by_track_id.insert(tid.as_str(), daap_id);
            }
        }

        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;

        delete_items_by_media_type_tx(&tx, 2048)?;
        for (order_idx, track) in tracks.iter().enumerate() {
            let daap_id = daap_by_track_id
                .get(track.id.as_str())
                .copied()
                .or_else(|| parse_daap_prefix(&track.id))
                .unwrap_or(0);
            upsert_item_tx(&tx, track, daap_id, 2048, order_idx as i64)?;
        }

        let items_json = serde_json::to_string(items).unwrap_or_else(|_| "[]".into());
        tx.execute(
            "INSERT INTO amuseic_collection_cache (collection, version, saved_at_unix, payload_json)
             VALUES ('music_video_lockups', ?1, ?2, ?3)
             ON CONFLICT(collection) DO UPDATE SET
               version = excluded.version,
               saved_at_unix = excluded.saved_at_unix,
               payload_json = excluded.payload_json",
            params![ML3_SCHEMA_VERSION, now_unix(), items_json],
        )?;
        set_property_tx(&tx, "has_collection:music_videos", "1")?;
        tx.commit()
    }

    pub fn load_music_videos(&self) -> Option<(Vec<LockupItem>, Vec<TrackItem>)> {
        if !self.has_collection("music_videos") {
            return None;
        }
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tracks = query_items(&conn, 2048, SongFilter::All).ok()?;
        let items_json: Option<String> = conn
            .query_row(
                "SELECT payload_json FROM amuseic_collection_cache WHERE collection = 'music_video_lockups'",
                [],
                |row| row.get(0),
            )
            .optional()
            .ok()
            .flatten();
        let items: Vec<LockupItem> = items_json
            .and_then(|raw| serde_json::from_str(&raw).ok())
            .unwrap_or_else(|| {
                tracks
                    .iter()
                    .map(|t| {
                        let target = if !t.catalog_id.is_empty() {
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
                            route_path: format!("/music-video/{target}"),
                            is_explicit: t.is_explicit,
                            aspect_ratio: "wide".into(),
                            catalog_id: t.catalog_id.clone(),
                            in_library: true,
                            share_url: t.share_url.clone(),
                            date_added_unix: t.date_added_unix,
                            ..Default::default()
                        }
                    })
                    .collect()
            });
        Some((items, tracks))
    }

    pub fn save_albums(&self, albums: &[LockupItem]) -> rusqlite::Result<()> {
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        tx.execute("DELETE FROM album", [])?;
        delete_artwork_by_entity_type_tx(&tx, ENTITY_TYPE_ALBUM)?;

        for a in albums {
            insert_album_tx(&tx, a)?;
        }

        set_property_tx(&tx, "has_collection:albums", "1")?;
        tx.commit()
    }

    pub fn load_albums(&self) -> Option<Vec<LockupItem>> {
        if !self.has_collection("albums") {
            return None;
        }
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let mut stmt = conn
            .prepare(
                "SELECT
                    a.cloud_library_id,
                    a.album,
                    a.subtitle_text,
                    a.liked_state,
                    a.all_compilations,
                    a.is_explicit,
                    a.date_added,
                    a.catalog_id_text,
                    a.share_url,
                    COALESCE(aw.relative_path, ''),
                    COALESCE(CAST(aw.interest_data AS TEXT), '')
                 FROM album a
                 LEFT JOIN best_artwork_token bat
                   ON bat.entity_pid = a.album_pid
                  AND bat.entity_type = ?1
                  AND bat.artwork_type = ?2
                  AND bat.artwork_variant_type = ?3
                 LEFT JOIN artwork aw
                   ON aw.artwork_token = bat.available_artwork_token
                  AND aw.artwork_source_type = ?4
                  AND aw.artwork_variant_type = ?3
                 ORDER BY LOWER(a.album) ASC, a.album_pid ASC",
            )
            .ok()?;

        let rows = stmt
            .query_map(
                params![
                    ENTITY_TYPE_ALBUM,
                    ARTWORK_TYPE_PRIMARY,
                    ARTWORK_VARIANT_DEFAULT,
                    ARTWORK_SOURCE_CLOUD
                ],
                |row| {
                    let id: String = row.get(0)?;
                    let title: String = row.get(1)?;
                    let subtitle: String = row.get(2)?;
                    let liked_state: i64 = row.get(3)?;
                    let is_compilation: i64 = row.get(4)?;
                    let is_explicit: i64 = row.get(5)?;
                    let date_added: i64 = row.get(6)?;
                    let catalog_id: String = row.get(7)?;
                    let share_url: String = row.get(8)?;
                    let artwork_url: String = row.get(9)?;
                    let bg_color: String = row.get(10)?;
                    Ok(LockupItem {
                        id: id.clone(),
                        kind: "library-albums".into(),
                        title,
                        subtitle,
                        artwork_url,
                        bg_color,
                        route_path: format!("/library/albums/{id}"),
                        is_explicit: is_explicit != 0,
                        aspect_ratio: "square".into(),
                        catalog_id,
                        in_library: true,
                        is_favorited: liked_state == 2,
                        share_url,
                        is_compilation: is_compilation != 0,
                        date_added_unix: date_added.max(0) as u64,
                        ..Default::default()
                    })
                },
            )
            .ok()?;

        Some(rows.filter_map(Result::ok).collect())
    }

    pub fn save_artists(&self, artists: &[LockupItem]) -> rusqlite::Result<()> {
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        tx.execute("DELETE FROM album_artist", [])?;
        delete_artwork_by_entity_type_tx(&tx, ENTITY_TYPE_ARTIST)?;

        for (idx, a) in artists.iter().enumerate() {
            insert_artist_tx(&tx, a, idx as i64)?;
        }

        set_property_tx(&tx, "has_collection:artists", "1")?;
        tx.commit()
    }

    pub fn load_artists(&self) -> Option<Vec<LockupItem>> {
        if !self.has_collection("artists") {
            return None;
        }
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let mut stmt = conn
            .prepare(
                "SELECT
                    aa.cloud_library_id,
                    aa.album_artist,
                    aa.store_id,
                    aa.liked_state,
                    aa.date_added,
                    aa.subtitle_text,
                    COALESCE(aw.relative_path, ''),
                    COALESCE(CAST(aw.interest_data AS TEXT), '')
                 FROM album_artist aa
                 LEFT JOIN best_artwork_token bat
                   ON bat.entity_pid = aa.album_artist_pid
                  AND bat.entity_type = ?1
                  AND bat.artwork_type = ?2
                  AND bat.artwork_variant_type = ?3
                 LEFT JOIN artwork aw
                   ON aw.artwork_token = bat.available_artwork_token
                  AND aw.artwork_source_type = ?4
                  AND aw.artwork_variant_type = ?3
                 ORDER BY aa.album_artist_order ASC, LOWER(aa.album_artist) ASC",
            )
            .ok()?;

        let rows = stmt
            .query_map(
                params![
                    ENTITY_TYPE_ARTIST,
                    ARTWORK_TYPE_PRIMARY,
                    ARTWORK_VARIANT_DEFAULT,
                    ARTWORK_SOURCE_CLOUD
                ],
                |row| {
                    let id: String = row.get(0)?;
                    let title: String = row.get(1)?;
                    let store_id: i64 = row.get(2)?;
                    let liked_state: i64 = row.get(3)?;
                    let date_added: i64 = row.get(4)?;
                    let subtitle: String = row.get(5)?;
                    let artwork_url: String = row.get(6)?;
                    let bg_color: String = row.get(7)?;
                    Ok(LockupItem {
                        id: id.clone(),
                        kind: "library-artists".into(),
                        title,
                        subtitle: if !subtitle.is_empty() {
                            subtitle
                        } else {
                            "Artist".into()
                        },
                        artwork_url,
                        bg_color,
                        route_path: format!("/library/artist/{id}"),
                        aspect_ratio: "circle".into(),
                        catalog_id: if store_id > 0 {
                            store_id.to_string()
                        } else {
                            String::new()
                        },
                        in_library: true,
                        is_favorited: liked_state == 2,
                        date_added_unix: date_added.max(0) as u64,
                        ..Default::default()
                    })
                },
            )
            .ok()?;

        Some(rows.filter_map(Result::ok).collect())
    }

    pub fn save_playlists(
        &self,
        playlists: &[LockupItem],
        container_id_map: &HashMap<u32, String>,
    ) -> rusqlite::Result<()> {
        let mut daap_by_pl_id: HashMap<&str, u32> = HashMap::with_capacity(container_id_map.len());
        for (&daap_id, pid) in container_id_map {
            if daap_id > 0 && !pid.is_empty() {
                daap_by_pl_id.insert(pid.as_str(), daap_id);
            }
        }

        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        tx.execute("DELETE FROM container", [])?;
        delete_artwork_by_entity_type_tx(&tx, ENTITY_TYPE_CONTAINER)?;

        let mut order_counter = 0i64;
        fn insert_tree(
            tx: &Transaction<'_>,
            items: &[LockupItem],
            parent_pid: i64,
            daap_by_pl_id: &HashMap<&str, u32>,
            order_counter: &mut i64,
        ) -> rusqlite::Result<()> {
            for item in items {
                let daap_id = daap_by_pl_id
                    .get(item.id.as_str())
                    .copied()
                    .or_else(|| parse_daap_pl_prefix(&item.id))
                    .unwrap_or(0);
                let container_pid = if daap_id > 0 {
                    i64::from(daap_id)
                } else {
                    stable_pid("container", &item.id)
                };
                let order = *order_counter;
                *order_counter += 1;

                let cloud_global_id = if !item.catalog_id.is_empty() {
                    item.catalog_id.as_str()
                } else if item.id.starts_with("pl.") {
                    item.id.as_str()
                } else {
                    ""
                };
                let cloud_ulid = item.id.as_str();
                let collaborator_status = if item.has_collaboration {
                    if item.is_collaborative_host {
                        4i64
                    } else {
                        3i64
                    }
                } else {
                    0i64
                };

                tx.execute(
                    "INSERT OR REPLACE INTO container (
                        container_pid, date_created, name, name_order, is_owner, is_editable,
                        parent_pid, description, liked_state, smart_is_folder,
                        cloud_global_id, cloud_library_universal_id, cloud_share_url,
                        cloud_is_public, sync_id, is_collaborative, collaborator_status,
                        collaboration_invite_type, collaboration_invite_link,
                        collaboration_invite_expiration, is_favorite_songs, subtitle_text
                     ) VALUES (
                        ?1, ?2, ?3, ?4, ?5, ?6,
                        ?7, ?8, ?9, ?10,
                        ?11, ?12, ?13,
                        ?14, ?15, ?16, ?17,
                        ?18, ?19,
                        ?20, ?21, ?22
                     )",
                    params![
                        container_pid,
                        item.date_added_unix as i64,
                        item.title,
                        order,
                        i64::from(item.can_edit || item.is_collaborative_host),
                        i64::from(item.can_edit),
                        parent_pid,
                        item.description,
                        if item.is_favorited { 2i64 } else { 0i64 },
                        i64::from(item.is_folder || item.kind == "library-playlist-folders"),
                        cloud_global_id,
                        cloud_ulid,
                        item.share_url,
                        i64::from(item.is_public),
                        i64::from(daap_id),
                        i64::from(item.has_collaboration),
                        collaborator_status,
                        i64::from(item.collaboration_invite_type),
                        item.collaboration_invite_url,
                        item.collaboration_invite_expiration as i64,
                        i64::from(item.is_favorite_songs),
                        item.subtitle,
                    ],
                )?;

                upsert_entity_artwork_tx(
                    tx,
                    container_pid,
                    ENTITY_TYPE_CONTAINER,
                    &item.artwork_url,
                    &item.bg_color,
                )?;

                if !item.children.is_empty() {
                    insert_tree(
                        tx,
                        &item.children,
                        container_pid,
                        daap_by_pl_id,
                        order_counter,
                    )?;
                }
            }
            Ok(())
        }

        insert_tree(&tx, playlists, 0, &daap_by_pl_id, &mut order_counter)?;
        set_property_tx(&tx, "has_collection:playlists", "1")?;
        tx.commit()
    }

    pub fn load_playlists(&self) -> Option<Vec<LockupItem>> {
        if !self.has_collection("playlists") {
            return None;
        }
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let mut stmt = conn
            .prepare(
                "SELECT
                    c.container_pid,
                    c.parent_pid,
                    c.name,
                    c.subtitle_text,
                    COALESCE(c.description, ''),
                    c.date_created,
                    c.is_editable,
                    c.liked_state,
                    c.smart_is_folder,
                    c.cloud_global_id,
                    c.cloud_library_universal_id,
                    c.cloud_share_url,
                    c.cloud_is_public,
                    c.is_collaborative,
                    c.collaborator_status,
                    c.collaboration_invite_type,
                    c.collaboration_invite_link,
                    c.collaboration_invite_expiration,
                    c.is_favorite_songs,
                    COALESCE(aw.relative_path, ''),
                    COALESCE(CAST(aw.interest_data AS TEXT), '')
                 FROM container c
                 LEFT JOIN best_artwork_token bat
                   ON bat.entity_pid = c.container_pid
                  AND bat.entity_type = ?1
                  AND bat.artwork_type = ?2
                  AND bat.artwork_variant_type = ?3
                 LEFT JOIN artwork aw
                   ON aw.artwork_token = bat.available_artwork_token
                  AND aw.artwork_source_type = ?4
                  AND aw.artwork_variant_type = ?3
                 ORDER BY c.name_order ASC, c.container_pid ASC",
            )
            .ok()?;

        let rows: Vec<(i64, i64, LockupItem)> = stmt
            .query_map(
                params![
                    ENTITY_TYPE_CONTAINER,
                    ARTWORK_TYPE_PRIMARY,
                    ARTWORK_VARIANT_DEFAULT,
                    ARTWORK_SOURCE_CLOUD
                ],
                |row| {
                    let container_pid: i64 = row.get(0)?;
                    let parent_pid: i64 = row.get(1)?;
                    let title: String = row.get(2)?;
                    let subtitle: String = row.get(3)?;
                    let description: String = row.get(4)?;
                    let date_created: i64 = row.get(5)?;
                    let is_editable: i64 = row.get(6)?;
                    let liked_state: i64 = row.get(7)?;
                    let is_folder: i64 = row.get(8)?;
                    let cloud_global_id: String = row.get(9)?;
                    let cloud_ulid: String = row.get(10)?;
                    let share_url: String = row.get(11)?;
                    let is_public: i64 = row.get(12)?;
                    let is_collaborative: i64 = row.get(13)?;
                    let collaborator_status: i64 = row.get(14)?;
                    let invite_type: i64 = row.get(15)?;
                    let invite_link: String = row.get(16)?;
                    let invite_exp: i64 = row.get(17)?;
                    let is_fav_songs: i64 = row.get(18)?;
                    let artwork_url: String = row.get(19)?;
                    let bg_color: String = row.get(20)?;

                    let id = if !cloud_ulid.is_empty() {
                        cloud_ulid
                    } else if !cloud_global_id.is_empty() {
                        cloud_global_id.clone()
                    } else {
                        format!("daap.pl.{container_pid}")
                    };
                    let folder = is_folder != 0;
                    let (kind, route_path) = if folder {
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
                    let catalog_id = if cloud_global_id.starts_with("pl.") {
                        cloud_global_id
                    } else {
                        String::new()
                    };
                    Ok((
                        container_pid,
                        parent_pid,
                        LockupItem {
                            id,
                            kind,
                            title,
                            subtitle: if !subtitle.is_empty() {
                                subtitle
                            } else if folder {
                                "Folder".into()
                            } else {
                                "Playlist".into()
                            },
                            description,
                            artwork_url,
                            bg_color,
                            route_path,
                            aspect_ratio: "square".into(),
                            catalog_id,
                            in_library: true,
                            is_favorited: liked_state == 2,
                            can_edit: is_editable != 0,
                            is_public: is_public != 0,
                            has_collaboration: is_collaborative != 0,
                            is_collaborative_host: is_collaborative != 0
                                && collaborator_status == 4,
                            collaboration_invite_url: invite_link,
                            collaboration_invite_type: invite_type.max(0) as u32,
                            collaboration_invite_expiration: invite_exp.max(0) as u64,
                            share_url,
                            is_folder: folder,
                            is_favorite_songs: is_fav_songs != 0,
                            date_added_unix: date_created.max(0) as u64,
                            ..Default::default()
                        },
                    ))
                },
            )
            .ok()?
            .filter_map(Result::ok)
            .collect();

        let mut idx_by_pid: HashMap<i64, usize> = HashMap::with_capacity(rows.len());
        for (idx, (pid, _, _)) in rows.iter().enumerate() {
            idx_by_pid.insert(*pid, idx);
        }
        let mut children_by_parent: HashMap<usize, Vec<usize>> = HashMap::new();
        let mut root_indices: Vec<usize> = Vec::new();
        for (idx, (_, parent_pid, _)) in rows.iter().enumerate() {
            if *parent_pid > 0
                && let Some(&parent_idx) = idx_by_pid.get(parent_pid)
                && parent_idx != idx
            {
                children_by_parent.entry(parent_idx).or_default().push(idx);
            } else {
                root_indices.push(idx);
            }
        }

        fn build_node(
            idx: usize,
            rows: &[(i64, i64, LockupItem)],
            children_by_parent: &HashMap<usize, Vec<usize>>,
            visiting: &mut HashSet<usize>,
        ) -> LockupItem {
            let mut item = rows[idx].2.clone();
            if visiting.insert(idx) {
                if let Some(child_indices) = children_by_parent.get(&idx) {
                    for &c_idx in child_indices {
                        if !visiting.contains(&c_idx) {
                            item.children.push(build_node(
                                c_idx,
                                rows,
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
        Some(
            root_indices
                .into_iter()
                .map(|idx| build_node(idx, &rows, &children_by_parent, &mut visiting))
                .collect(),
        )
    }

    pub fn save_container_membership(
        &self,
        container_pid: i64,
        tracks: &[ContainerItemInput],
        collaborators: &[PlaylistCollaborator],
    ) -> rusqlite::Result<()> {
        if container_pid <= 0 {
            return Ok(());
        }
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;

        tx.execute(
            "DELETE FROM container_item_reaction WHERE container_item_pid IN (
                SELECT container_item_pid FROM container_item WHERE container_pid = ?1
             )",
            params![container_pid],
        )?;
        tx.execute(
            "DELETE FROM container_item_person WHERE container_item_pid IN (
                SELECT container_item_pid FROM container_item WHERE container_pid = ?1
             )",
            params![container_pid],
        )?;
        tx.execute(
            "DELETE FROM container_item WHERE container_pid = ?1",
            params![container_pid],
        )?;
        tx.execute(
            "DELETE FROM container_person WHERE container_pid = ?1",
            params![container_pid],
        )?;

        for col in collaborators {
            let cloud_id = if !col.id.trim().is_empty() {
                col.id.trim()
            } else if !col.handle.trim().is_empty() {
                col.handle.trim()
            } else {
                col.name.trim()
            };
            if cloud_id.is_empty() {
                continue;
            }
            let person_pid =
                upsert_person_tx(&tx, cloud_id, &col.handle, &col.name, &col.artwork_url)?;
            let role = if col.is_pending {
                3i64
            } else if col.is_host {
                1i64
            } else {
                2i64
            };
            tx.execute(
                "INSERT OR REPLACE INTO container_person (container_pid, person_pid, person_role)
                 VALUES (?1, ?2, ?3)",
                params![container_pid, person_pid, role],
            )?;
        }

        for (pos, entry) in tracks.iter().enumerate() {
            let item_pid = if entry.daap_id > 0 {
                i64::from(entry.daap_id)
            } else {
                stable_pid("item", &entry.track.id)
            };
            let ci_pid = stable_pid(
                "container_item",
                &format!("{container_pid}:{pos}:{item_pid}"),
            );
            tx.execute(
                "INSERT OR REPLACE INTO container_item (
                    container_item_pid, container_pid, item_pid, position, item_uuid
                 ) VALUES (?1, ?2, ?3, ?4, ?5)",
                params![ci_pid, container_pid, item_pid, pos as i64, entry.track.id],
            )?;

            if !entry.track.contributor_id.trim().is_empty()
                || !entry.track.contributor_name.trim().is_empty()
            {
                let cloud_id = if !entry.track.contributor_id.trim().is_empty() {
                    entry.track.contributor_id.trim()
                } else {
                    entry.track.contributor_name.trim()
                };
                let person_pid = upsert_person_tx(
                    &tx,
                    cloud_id,
                    &entry.track.contributor_handle,
                    &entry.track.contributor_name,
                    &entry.track.contributor_artwork_url,
                )?;
                tx.execute(
                    "INSERT OR IGNORE INTO container_item_person (container_item_pid, person_pid)
                     VALUES (?1, ?2)",
                    params![ci_pid, person_pid],
                )?;
            }

            for reaction in &entry.track.reactions {
                let r = reaction.trim();
                if r.is_empty() {
                    continue;
                }
                tx.execute(
                    "INSERT OR IGNORE INTO container_item_reaction (
                        container_item_pid, person_pid, reaction_date, reaction_data, is_hidden
                     ) VALUES (?1, 0, ?2, ?3, 0)",
                    params![ci_pid, now_unix(), r],
                )?;
            }
        }

        tx.commit()
    }

    pub fn save_pins(&self, pins: &[StoredPin]) -> rusqlite::Result<()> {
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        tx.execute("DELETE FROM pin", [])?;
        for pin in pins {
            tx.execute(
                "INSERT OR REPLACE INTO pin (
                    item_pid, entity_type, position, position_uuid, action, timestamp, cloud_id
                 ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7)",
                params![
                    pin.item_pid,
                    pin.entity_type,
                    pin.position,
                    pin.position_uuid,
                    pin.action,
                    pin.timestamp,
                    pin.cloud_id,
                ],
            )?;
        }
        tx.commit()
    }

    pub fn load_pins(&self) -> Vec<StoredPin> {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let Ok(mut stmt) = conn.prepare(
            "SELECT item_pid, entity_type, position, position_uuid, action, timestamp, cloud_id
             FROM pin ORDER BY position ASC, item_pid ASC",
        ) else {
            return Vec::new();
        };
        let Ok(rows) = stmt.query_map([], |row| {
            Ok(StoredPin {
                item_pid: row.get(0)?,
                entity_type: row.get(1)?,
                position: row.get(2)?,
                position_uuid: row.get(3)?,
                action: row.get(4)?,
                timestamp: row.get(5)?,
                cloud_id: row.get(6)?,
            })
        }) else {
            return Vec::new();
        };
        rows.filter_map(Result::ok).collect()
    }

    pub fn save_collection_lockups(
        &self,
        collection: &str,
        items: &[LockupItem],
    ) -> rusqlite::Result<()> {
        let payload = serde_json::to_string(items).unwrap_or_else(|_| "[]".into());
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let tx = conn.transaction()?;
        tx.execute(
            "INSERT INTO amuseic_collection_cache (collection, version, saved_at_unix, payload_json)
             VALUES (?1, ?2, ?3, ?4)
             ON CONFLICT(collection) DO UPDATE SET
               version = excluded.version,
               saved_at_unix = excluded.saved_at_unix,
               payload_json = excluded.payload_json",
            params![collection, ML3_SCHEMA_VERSION, now_unix(), payload],
        )?;
        set_property_tx(&tx, &format!("has_collection:{collection}"), "1")?;
        tx.commit()
    }

    pub fn load_collection_lockups(&self, collection: &str) -> Option<Vec<LockupItem>> {
        if !self.has_collection(collection) {
            return None;
        }
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let raw: Option<String> = conn
            .query_row(
                "SELECT payload_json FROM amuseic_collection_cache WHERE collection = ?1",
                params![collection],
                |row| row.get(0),
            )
            .optional()
            .ok()
            .flatten();
        raw.and_then(|json| serde_json::from_str(&json).ok())
    }

    pub fn get_detail(
        &self,
        kind: LibraryDetailKind,
        id: &str,
        lang: &str,
        expected_version: u32,
    ) -> Option<PageData> {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let raw: Option<String> = conn
            .query_row(
                "SELECT page_json FROM amuseic_detail_cache
                 WHERE kind = ?1 AND id = ?2 AND lang = ?3 AND version = ?4",
                params![kind.file_prefix(), id, lang, expected_version],
                |row| row.get(0),
            )
            .optional()
            .ok()
            .flatten();
        raw.and_then(|json| serde_json::from_str(&json).ok())
    }

    pub fn save_detail(
        &self,
        kind: LibraryDetailKind,
        id: &str,
        lang: &str,
        version: u32,
        page: &PageData,
    ) -> rusqlite::Result<()> {
        let json = serde_json::to_string(page).unwrap_or_default();
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        conn.execute(
            "INSERT INTO amuseic_detail_cache (kind, id, lang, version, saved_at_unix, page_json)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6)
             ON CONFLICT(kind, id) DO UPDATE SET
               lang = excluded.lang,
               version = excluded.version,
               saved_at_unix = excluded.saved_at_unix,
               page_json = excluded.page_json",
            params![kind.file_prefix(), id, lang, version, now_unix(), json],
        )?;
        Ok(())
    }

    pub fn invalidate_detail(&self, kind: LibraryDetailKind, id: &str) -> rusqlite::Result<()> {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        conn.execute(
            "DELETE FROM amuseic_detail_cache WHERE kind = ?1 AND id = ?2",
            params![kind.file_prefix(), id],
        )?;
        Ok(())
    }

    pub fn invalidate_details_of_kind(&self, kind: LibraryDetailKind) -> rusqlite::Result<()> {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        conn.execute(
            "DELETE FROM amuseic_detail_cache WHERE kind = ?1",
            params![kind.file_prefix()],
        )?;
        Ok(())
    }

    pub fn update_playlist_detail_bg_color(
        &self,
        target_id: &str,
        bg_color: &str,
        is_dark: bool,
        expected_version: u32,
    ) -> rusqlite::Result<()> {
        let mut conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        let rows: Vec<(String, String, String)> = {
            let mut stmt = conn.prepare(
                "SELECT id, lang, page_json FROM amuseic_detail_cache
                 WHERE kind = ?1 AND version = ?2",
            )?;
            let mapped = stmt.query_map(
                params![LibraryDetailKind::Playlist.file_prefix(), expected_version],
                |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?)),
            )?;
            mapped.filter_map(Result::ok).collect()
        };
        let mut updates: Vec<(String, String, String)> = Vec::new();
        for (key_id, lang, raw) in rows {
            let Ok(mut page) = serde_json::from_str::<PageData>(&raw) else {
                continue;
            };
            if (key_id == target_id
                || (!page.catalog_id.is_empty() && page.catalog_id == target_id))
                && (page.bg_color != bg_color || page.is_dark_ambient != is_dark)
            {
                page.bg_color = bg_color.to_owned();
                page.is_dark_ambient = is_dark;
                if let Ok(json) = serde_json::to_string(&page) {
                    updates.push((key_id, lang, json));
                }
            }
        }
        if updates.is_empty() {
            return Ok(());
        }
        let tx = conn.transaction()?;
        for (key_id, lang, json) in updates {
            tx.execute(
                "UPDATE amuseic_detail_cache SET page_json = ?1, saved_at_unix = ?2
                 WHERE kind = ?3 AND id = ?4 AND lang = ?5",
                params![
                    json,
                    now_unix(),
                    LibraryDetailKind::Playlist.file_prefix(),
                    key_id,
                    lang
                ],
            )?;
        }
        tx.commit()
    }

    pub fn has_any_collection(&self) -> bool {
        let conn = self.conn.lock().unwrap_or_else(|e| e.into_inner());
        conn.query_row(
            "SELECT 1 FROM library_property
             WHERE source_id = ?1 AND key LIKE 'has_collection:%' AND value = '1'
             LIMIT 1",
            params![SOURCE_ID_CLOUD],
            |_| Ok(()),
        )
        .optional()
        .ok()
        .flatten()
        .is_some()
    }
}

fn init_connection(conn: &Connection) -> rusqlite::Result<()> {
    conn.execute_batch(
        "PRAGMA journal_mode = WAL;
         PRAGMA synchronous = NORMAL;
         PRAGMA temp_store = MEMORY;
         PRAGMA busy_timeout = 5000;",
    )?;
    conn.execute_batch(ML3_SCHEMA_SQL)?;
    conn.execute(
        "INSERT OR IGNORE INTO source (source_id) VALUES (?1)",
        params![SOURCE_ID_CLOUD],
    )?;
    let migrated: Option<String> = conn
        .query_row(
            "SELECT value FROM library_property WHERE source_id = ?1 AND key = 'migrated_cloud_asset_available'",
            params![SOURCE_ID_CLOUD],
            |row| row.get(0),
        )
        .optional()
        .ok()
        .flatten();
    if migrated.as_deref() != Some("1") {
        conn.execute("UPDATE item_store SET cloud_asset_available = 1", [])?;
        conn.execute(
            "INSERT INTO library_property (source_id, key, value)
             VALUES (?1, 'migrated_cloud_asset_available', '1')
             ON CONFLICT(source_id, key) DO UPDATE SET value = '1'",
            params![SOURCE_ID_CLOUD],
        )?;
    }
    Ok(())
}

fn set_property_tx(tx: &Transaction<'_>, key: &str, value: &str) -> rusqlite::Result<()> {
    tx.execute(
        "INSERT INTO library_property (source_id, key, value)
         VALUES (?1, ?2, ?3)
         ON CONFLICT(source_id, key) DO UPDATE SET value = excluded.value",
        params![SOURCE_ID_CLOUD, key, value],
    )?;
    Ok(())
}

fn delete_items_by_media_type_tx(tx: &Transaction<'_>, media_type: i64) -> rusqlite::Result<()> {
    tx.execute(
        "DELETE FROM item_extra WHERE item_pid IN (SELECT item_pid FROM item WHERE media_type = ?1)",
        params![media_type],
    )?;
    tx.execute(
        "DELETE FROM item_store WHERE item_pid IN (SELECT item_pid FROM item WHERE media_type = ?1)",
        params![media_type],
    )?;
    tx.execute(
        "DELETE FROM item_stats WHERE item_pid IN (SELECT item_pid FROM item WHERE media_type = ?1)",
        params![media_type],
    )?;
    tx.execute(
        "DELETE FROM item_playback WHERE item_pid IN (SELECT item_pid FROM item WHERE media_type = ?1)",
        params![media_type],
    )?;
    tx.execute(
        "DELETE FROM item_video WHERE item_pid IN (SELECT item_pid FROM item WHERE media_type = ?1)",
        params![media_type],
    )?;
    tx.execute(
        "DELETE FROM best_artwork_token WHERE entity_type = ?1 AND entity_pid IN (SELECT item_pid FROM item WHERE media_type = ?2)",
        params![ENTITY_TYPE_ITEM, media_type],
    )?;
    tx.execute(
        "DELETE FROM artwork_token WHERE entity_type = ?1 AND entity_pid IN (SELECT item_pid FROM item WHERE media_type = ?2)",
        params![ENTITY_TYPE_ITEM, media_type],
    )?;
    tx.execute(
        "DELETE FROM item WHERE media_type = ?1",
        params![media_type],
    )?;
    Ok(())
}

fn delete_artwork_by_entity_type_tx(
    tx: &Transaction<'_>,
    entity_type: i64,
) -> rusqlite::Result<()> {
    tx.execute(
        "DELETE FROM best_artwork_token WHERE entity_type = ?1",
        params![entity_type],
    )?;
    tx.execute(
        "DELETE FROM artwork_token WHERE entity_type = ?1",
        params![entity_type],
    )?;
    Ok(())
}

/// The row, place and DAAP ID of the song with this library ID.
fn saved_song_tx(tx: &Transaction<'_>, id: &str) -> rusqlite::Result<Option<(i64, i64, u32)>> {
    tx.query_row(
        "SELECT i.item_pid, i.title_order, s.sync_id
         FROM item_store s JOIN item i ON i.item_pid = s.item_pid
         WHERE s.cloud_library_universal_id = ?1 AND +i.media_type = 8",
        params![id],
        |row| Ok((row.get(0)?, row.get(1)?, row.get(2)?)),
    )
    .optional()
}

fn delete_item_tx(tx: &Transaction<'_>, item_pid: i64) -> rusqlite::Result<()> {
    for table in [
        "item_extra",
        "item_store",
        "item_stats",
        "item_playback",
        "item_video",
        "item",
    ] {
        tx.execute(
            &format!("DELETE FROM {table} WHERE item_pid = ?1"),
            params![item_pid],
        )?;
    }
    delete_entity_artwork_tx(tx, item_pid, ENTITY_TYPE_ITEM)
}

fn delete_entity_artwork_tx(
    tx: &Transaction<'_>,
    entity_pid: i64,
    entity_type: i64,
) -> rusqlite::Result<()> {
    for table in ["best_artwork_token", "artwork_token"] {
        tx.execute(
            &format!("DELETE FROM {table} WHERE entity_pid = ?1 AND entity_type = ?2"),
            params![entity_pid, entity_type],
        )?;
    }
    Ok(())
}

fn insert_album_tx(tx: &Transaction<'_>, a: &LockupItem) -> rusqlite::Result<()> {
    let album_pid = stable_pid("album", &a.id);
    let artist_pid = if !a.subtitle.trim().is_empty() {
        stable_pid("artist_name", &a.subtitle.trim().to_ascii_lowercase())
    } else {
        0
    };
    let store_id = a.catalog_id.parse::<i64>().unwrap_or(0);
    tx.execute(
        "INSERT OR REPLACE INTO album (
            album_pid, album, sort_album, album_artist_pid, liked_state,
            all_compilations, store_id, cloud_library_id, date_added,
            subtitle_text, is_explicit, catalog_id_text, share_url
         ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13)",
        params![
            album_pid,
            a.title,
            a.title.to_lowercase(),
            artist_pid,
            if a.is_favorited { 2i64 } else { 0i64 },
            i64::from(a.is_compilation),
            store_id,
            a.id,
            a.date_added_unix as i64,
            a.subtitle,
            i64::from(a.is_explicit),
            a.catalog_id,
            a.share_url,
        ],
    )?;
    upsert_entity_artwork_tx(
        tx,
        album_pid,
        ENTITY_TYPE_ALBUM,
        &a.artwork_url,
        &a.bg_color,
    )?;
    Ok(())
}

fn insert_artist_tx(tx: &Transaction<'_>, a: &LockupItem, order: i64) -> rusqlite::Result<()> {
    let artist_pid = stable_pid("artist", &a.id);
    let store_id = a.catalog_id.parse::<i64>().unwrap_or(0);
    tx.execute(
        "INSERT OR REPLACE INTO album_artist (
            album_artist_pid, album_artist, sort_album_artist, album_artist_order,
            store_id, cloud_library_id, liked_state, date_added, subtitle_text
         ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)",
        params![
            artist_pid,
            a.title,
            a.title.to_lowercase(),
            order,
            store_id,
            a.id,
            if a.is_favorited { 2i64 } else { 0i64 },
            a.date_added_unix as i64,
            a.subtitle,
        ],
    )?;
    upsert_entity_artwork_tx(
        tx,
        artist_pid,
        ENTITY_TYPE_ARTIST,
        &a.artwork_url,
        &a.bg_color,
    )?;
    Ok(())
}

fn upsert_entity_artwork_tx(
    tx: &Transaction<'_>,
    entity_pid: i64,
    entity_type: i64,
    artwork_url: &str,
    bg_color: &str,
) -> rusqlite::Result<()> {
    if artwork_url.is_empty() && bg_color.is_empty() {
        return Ok(());
    }
    let token = format!("t:{entity_type}:{entity_pid}");
    tx.execute(
        "INSERT INTO artwork (
            artwork_token, artwork_source_type, relative_path, artwork_type,
            interest_data, artwork_variant_type
         ) VALUES (?1, ?2, ?3, ?4, ?5, ?6)
         ON CONFLICT(artwork_token, artwork_source_type, artwork_variant_type) DO UPDATE SET
            relative_path = excluded.relative_path,
            interest_data = excluded.interest_data",
        params![
            token,
            ARTWORK_SOURCE_CLOUD,
            artwork_url,
            ARTWORK_TYPE_PRIMARY,
            bg_color.as_bytes(),
            ARTWORK_VARIANT_DEFAULT,
        ],
    )?;
    tx.execute(
        "INSERT OR REPLACE INTO artwork_token (
            artwork_token, artwork_source_type, artwork_type, entity_pid, entity_type, artwork_variant_type
         ) VALUES (?1, ?2, ?3, ?4, ?5, ?6)",
        params![
            token,
            ARTWORK_SOURCE_CLOUD,
            ARTWORK_TYPE_PRIMARY,
            entity_pid,
            entity_type,
            ARTWORK_VARIANT_DEFAULT,
        ],
    )?;
    tx.execute(
        "INSERT OR REPLACE INTO best_artwork_token (
            entity_pid, entity_type, artwork_type, available_artwork_token,
            fetchable_artwork_token, fetchable_artwork_source_type, artwork_variant_type
         ) VALUES (?1, ?2, ?3, ?4, ?4, ?5, ?6)",
        params![
            entity_pid,
            entity_type,
            ARTWORK_TYPE_PRIMARY,
            token,
            ARTWORK_SOURCE_CLOUD,
            ARTWORK_VARIANT_DEFAULT,
        ],
    )?;
    Ok(())
}

fn upsert_person_tx(
    tx: &Transaction<'_>,
    cloud_id: &str,
    handle: &str,
    name: &str,
    image_url: &str,
) -> rusqlite::Result<i64> {
    let pid = stable_pid("person", cloud_id);
    tx.execute(
        "INSERT INTO person (person_pid, cloud_id, handle, name, image_url)
         VALUES (?1, ?2, ?3, ?4, ?5)
         ON CONFLICT(cloud_id) DO UPDATE SET
           handle = CASE WHEN excluded.handle != '' THEN excluded.handle ELSE person.handle END,
           name = CASE WHEN excluded.name != '' THEN excluded.name ELSE person.name END,
           image_url = CASE WHEN excluded.image_url != '' THEN excluded.image_url ELSE person.image_url END",
        params![pid, cloud_id, handle, name, image_url],
    )?;
    let actual_pid: i64 = tx.query_row(
        "SELECT person_pid FROM person WHERE cloud_id = ?1",
        params![cloud_id],
        |row| row.get(0),
    )?;
    Ok(actual_pid)
}

fn upsert_item_tx(
    tx: &Transaction<'_>,
    track: &TrackItem,
    daap_id: u32,
    media_type: i64,
    title_order: i64,
) -> rusqlite::Result<()> {
    let item_pid = if daap_id > 0 {
        i64::from(daap_id)
    } else {
        stable_pid("item", &track.id)
    };

    let artist_pid = if !track.artist_id.trim().is_empty() {
        stable_pid("artist", track.artist_id.trim())
    } else if !track.artist_name.trim().is_empty() {
        stable_pid(
            "artist_name",
            &track.artist_name.trim().to_ascii_lowercase(),
        )
    } else {
        0
    };
    if artist_pid != 0 {
        let store_artist_id = track.artist_id.parse::<i64>().unwrap_or(0);
        tx.execute(
            "INSERT INTO item_artist (
                item_artist_pid, item_artist, sort_item_artist, store_id, cloud_library_id, representative_item_pid
             ) VALUES (?1, ?2, ?3, ?4, ?5, ?6)
             ON CONFLICT(item_artist_pid) DO UPDATE SET
                item_artist = CASE WHEN item_artist.item_artist != '' THEN item_artist.item_artist ELSE excluded.item_artist END,
                cloud_library_id = CASE WHEN item_artist.cloud_library_id != '' THEN item_artist.cloud_library_id ELSE excluded.cloud_library_id END",
            params![
                artist_pid,
                track.artist_name,
                track.artist_name.to_lowercase(),
                store_artist_id,
                track.artist_id,
                item_pid,
            ],
        )?;
    }

    let album_pid = if !track.album_id.trim().is_empty() {
        stable_pid("album", track.album_id.trim())
    } else if !track.album_name.trim().is_empty() {
        stable_pid(
            "album_name",
            &format!(
                "{}::{}",
                track.album_name.trim().to_ascii_lowercase(),
                track.artist_name.trim().to_ascii_lowercase()
            ),
        )
    } else {
        0
    };

    let composer_pid = if !track.composer_name.trim().is_empty() {
        let pid = stable_pid("composer", &track.composer_name.trim().to_ascii_lowercase());
        tx.execute(
            "INSERT OR IGNORE INTO composer (composer_pid, composer, sort_composer, representative_item_pid)
             VALUES (?1, ?2, ?3, ?4)",
            params![
                pid,
                track.composer_name.trim(),
                track.composer_name.trim().to_lowercase(),
                item_pid,
            ],
        )?;
        pid
    } else {
        0
    };

    let primary_genre = track
        .genre_names
        .first()
        .map(String::as_str)
        .unwrap_or("")
        .trim();
    let genre_id = if !primary_genre.is_empty() {
        let gid = stable_pid("genre", &primary_genre.to_ascii_lowercase());
        tx.execute(
            "INSERT OR IGNORE INTO genre (genre_id, genre, representative_item_pid)
             VALUES (?1, ?2, ?3)",
            params![gid, primary_genre, item_pid],
        )?;
        gid
    } else {
        0
    };

    tx.execute(
        "INSERT OR REPLACE INTO item (
            item_pid, media_type, title_order, item_artist_pid, album_pid,
            album_artist_pid, composer_pid, genre_id, disc_number, track_number,
            in_my_library, is_compilation, date_added
         ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13)",
        params![
            item_pid,
            media_type,
            title_order,
            artist_pid,
            album_pid,
            artist_pid,
            composer_pid,
            genre_id,
            i64::from(track.disc_number),
            i64::from(track.track_number),
            i64::from(track.in_library),
            i64::from(track.is_compilation),
            track.date_added_unix as i64,
        ],
    )?;

    let colors_json = if track.artwork_colors.is_empty() {
        String::new()
    } else {
        serde_json::to_string(&track.artwork_colors).unwrap_or_default()
    };
    let genres_grouping = if track.genre_names.len() > 1 {
        serde_json::to_string(&track.genre_names).unwrap_or_default()
    } else {
        String::new()
    };

    tx.execute(
        "INSERT OR REPLACE INTO item_extra (
            item_pid, title, sort_title, total_time_ms, media_kind,
            content_rating, grouping, collection_description, artwork_joe_colors
         ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)",
        params![
            item_pid,
            track.title,
            track.title.to_lowercase(),
            track.duration_ms as f64,
            media_type,
            if track.is_explicit { 1i64 } else { 0i64 },
            genres_grouping,
            track.album_name,
            colors_json,
        ],
    )?;

    let sub_adam_id = track.catalog_id.parse::<i64>().unwrap_or(0);
    let store_artist_id = track.artist_id.parse::<i64>().unwrap_or(0);
    let artists_json = if track.artists.is_empty() {
        String::new()
    } else {
        serde_json::to_string(&track.artists).unwrap_or_default()
    };
    tx.execute(
        "INSERT OR REPLACE INTO item_store (
            item_pid, store_item_id, subscription_store_item_id, store_artist_id,
            sync_id, is_subscription, cloud_in_my_library, cloud_asset_available,
            cloud_album_id, cloud_library_universal_id, preview_url, share_url,
            track_kind, artists_json, catalog_id_text, artist_id_text
         ) VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15, ?16)",
        params![
            item_pid,
            sub_adam_id,
            sub_adam_id,
            store_artist_id,
            i64::from(daap_id),
            i64::from(sub_adam_id > 0),
            i64::from(track.in_library),
            i64::from(!track.is_unavailable),
            track.album_id,
            track.id,
            track.preview_url,
            track.share_url,
            track.kind.as_str(),
            artists_json,
            track.catalog_id,
            track.artist_id,
        ],
    )?;

    let liked_state = if track.is_favorited || track.rating > 0 {
        2i64
    } else if track.rating < 0 {
        3i64
    } else {
        0i64
    };
    tx.execute(
        "INSERT OR REPLACE INTO item_stats (item_pid, user_rating, liked_state)
         VALUES (?1, ?2, ?3)",
        params![item_pid, i64::from(track.rating), liked_state],
    )?;

    tx.execute(
        "INSERT OR REPLACE INTO item_playback (item_pid, duration, has_video)
         VALUES (?1, ?2, ?3)",
        params![
            item_pid,
            track.duration_ms as i64,
            i64::from(media_type == 2048)
        ],
    )?;

    if media_type == 2048 {
        tx.execute(
            "INSERT OR REPLACE INTO item_video (item_pid, has_hls) VALUES (?1, 1)",
            params![item_pid],
        )?;
    }

    let bg = track
        .artwork_colors
        .first()
        .map(String::as_str)
        .unwrap_or("");
    upsert_entity_artwork_tx(tx, item_pid, ENTITY_TYPE_ITEM, &track.artwork_url, bg)?;

    Ok(())
}

/// Picks songs by an indexed column, or by a name as it is spelled.
#[derive(Clone, Copy)]
pub enum SongFilter<'a> {
    All,
    Ids(&'a HashSet<String>),
    /// Songs with this library, catalog or album ID.
    Reference(&'a str),
    AlbumId(&'a str),
    ArtistId(&'a str),
    AlbumName(&'a str),
    ArtistName(&'a str),
}

impl SongFilter<'_> {
    fn condition(self) -> (&'static str, String) {
        match self {
            Self::All => ("i.media_type = ?5 AND ?6 = ''", String::new()),
            // The unary plus keeps SQLite on the index of the other column.
            Self::Ids(ids) => (
                "+i.media_type = ?5 AND s.cloud_library_universal_id IN (SELECT value FROM json_each(?6))",
                serde_json::json!(ids).to_string(),
            ),
            Self::Reference(id) => (
                "+i.media_type = ?5 AND ?6 IN (s.cloud_library_universal_id, s.catalog_id_text, s.cloud_album_id)",
                id.to_owned(),
            ),
            Self::AlbumId(id) => (
                "+i.media_type = ?5 AND i.album_pid = CAST(?6 AS INTEGER)",
                stable_pid("album", id).to_string(),
            ),
            Self::ArtistId(id) => (
                "+i.media_type = ?5 AND i.item_artist_pid = CAST(?6 AS INTEGER)",
                stable_pid("artist", id).to_string(),
            ),
            Self::AlbumName(name) => (
                "+i.media_type = ?5 AND e.collection_description = ?6",
                name.to_owned(),
            ),
            Self::ArtistName(name) => (
                "+i.media_type = ?5 AND ia.item_artist = ?6",
                name.to_owned(),
            ),
        }
    }
}

fn query_items(
    conn: &Connection,
    media_type: i64,
    filter: SongFilter<'_>,
) -> rusqlite::Result<Vec<TrackItem>> {
    let (condition, value) = filter.condition();
    let mut stmt = conn.prepare(&format!(
        "SELECT
            s.cloud_library_universal_id,
            i.track_number,
            i.disc_number,
            e.title,
            COALESCE(ia.item_artist, ''),
            COALESCE(e.collection_description, ''),
            e.total_time_ms,
            e.content_rating,
            s.track_kind,
            s.catalog_id_text,
            s.artist_id_text,
            s.cloud_album_id,
            i.in_my_library,
            st.liked_state,
            st.user_rating,
            COALESCE(c.composer, ''),
            COALESCE(g.genre, ''),
            COALESCE(e.grouping, ''),
            i.date_added,
            i.is_compilation,
            s.preview_url,
            s.share_url,
            s.artists_json,
            e.artwork_joe_colors,
            COALESCE(aw.relative_path, ''),
            s.cloud_asset_available
         FROM item i
         JOIN item_extra e ON e.item_pid = i.item_pid
         JOIN item_store s ON s.item_pid = i.item_pid
         LEFT JOIN item_stats st ON st.item_pid = i.item_pid
         LEFT JOIN item_artist ia ON ia.item_artist_pid = i.item_artist_pid
         LEFT JOIN composer c ON c.composer_pid = i.composer_pid
         LEFT JOIN genre g ON g.genre_id = i.genre_id
         LEFT JOIN best_artwork_token bat
           ON bat.entity_pid = i.item_pid
          AND bat.entity_type = ?1
          AND bat.artwork_type = ?2
          AND bat.artwork_variant_type = ?3
         LEFT JOIN artwork aw
           ON aw.artwork_token = bat.available_artwork_token
          AND aw.artwork_source_type = ?4
          AND aw.artwork_variant_type = ?3
         WHERE {condition}
         ORDER BY i.title_order ASC, i.item_pid ASC",
    ))?;

    let rows = stmt.query_map(
        params![
            ENTITY_TYPE_ITEM,
            ARTWORK_TYPE_PRIMARY,
            ARTWORK_VARIANT_DEFAULT,
            ARTWORK_SOURCE_CLOUD,
            media_type,
            value
        ],
        |row| {
            let id: String = row.get(0)?;
            let track_number: i64 = row.get(1)?;
            let disc_number: i64 = row.get(2)?;
            let title: String = row.get(3)?;
            let artist_name: String = row.get(4)?;
            let album_name: String = row.get(5)?;
            let duration_ms: f64 = row.get(6)?;
            let content_rating: i64 = row.get(7)?;
            let kind: String = row.get(8)?;
            let catalog_id: String = row.get(9)?;
            let artist_id: String = row.get(10)?;
            let album_id: String = row.get(11)?;
            let in_library: i64 = row.get(12)?;
            let liked_state: i64 = row.get(13).unwrap_or(0);
            let rating: i64 = row.get(14).unwrap_or(0);
            let composer_name: String = row.get(15)?;
            let primary_genre: String = row.get(16)?;
            let genres_grouping: String = row.get(17)?;
            let date_added: i64 = row.get(18)?;
            let is_compilation: i64 = row.get(19)?;
            let preview_url: String = row.get(20)?;
            let share_url: String = row.get(21)?;
            let artists_json: String = row.get(22)?;
            let colors_json: String = row.get(23)?;
            let artwork_url: String = row.get(24)?;
            let cloud_asset_available: i64 = row.get(25).unwrap_or(1);

            let genre_names: Vec<String> = if !genres_grouping.is_empty() {
                serde_json::from_str(&genres_grouping).unwrap_or_else(|_| {
                    if primary_genre.is_empty() {
                        Vec::new()
                    } else {
                        vec![primary_genre]
                    }
                })
            } else if !primary_genre.is_empty() {
                vec![primary_genre]
            } else {
                Vec::new()
            };

            let artists = if artists_json.is_empty() {
                Vec::new()
            } else {
                serde_json::from_str(&artists_json).unwrap_or_default()
            };

            let artwork_colors = if colors_json.is_empty() {
                Vec::new()
            } else {
                serde_json::from_str(&colors_json).unwrap_or_default()
            };

            Ok(TrackItem {
                id,
                track_number: track_number.max(0) as u32,
                disc_number: disc_number.max(0) as u32,
                title,
                artist_name,
                album_name,
                duration_ms: duration_ms.max(0.0) as u64,
                is_explicit: content_rating == 1,
                kind,
                catalog_id,
                artist_id,
                artists,
                album_id,
                artwork_url,
                artwork_colors,
                preview_url,
                share_url,
                in_library: in_library != 0,
                is_favorited: liked_state == 2,
                rating: rating as i8,
                composer_name,
                genre_names,
                date_added_unix: date_added.max(0) as u64,
                is_compilation: is_compilation != 0,
                is_unavailable: cloud_asset_available == 0,
                ..Default::default()
            })
        },
    )?;

    Ok(rows.filter_map(Result::ok).collect())
}

fn stable_pid(namespace: &str, key: &str) -> i64 {
    let mut h: u64 = 0xcbf29ce484222325;
    for b in namespace.as_bytes() {
        h ^= u64::from(*b);
        h = h.wrapping_mul(0x100000001b3);
    }
    h ^= 0xff;
    h = h.wrapping_mul(0x100000001b3);
    for b in key.as_bytes() {
        h ^= u64::from(*b);
        h = h.wrapping_mul(0x100000001b3);
    }
    let masked = (h & 0x7fff_ffff_ffff_ffff) as i64;
    if masked == 0 { 1 } else { masked }
}

fn parse_daap_prefix(id: &str) -> Option<u32> {
    id.trim()
        .strip_prefix("daap.")?
        .parse::<u32>()
        .ok()
        .filter(|&v| v > 0)
}

fn parse_daap_pl_prefix(id: &str) -> Option<u32> {
    id.trim()
        .strip_prefix("daap.pl.")?
        .parse::<u32>()
        .ok()
        .filter(|&v| v > 0)
}

fn now_unix() -> i64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or_default()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn initializes_full_ml3_schema_tables() {
        let db = LibraryDb::open(None).expect("open in-memory ML3 db");
        let conn = db.conn.lock().unwrap();
        let expected_tables = [
            "source",
            "library_property",
            "item",
            "item_extra",
            "item_store",
            "item_stats",
            "item_playback",
            "item_video",
            "item_artist",
            "album_artist",
            "album",
            "composer",
            "genre",
            "container",
            "container_item",
            "person",
            "container_person",
            "container_item_person",
            "container_item_reaction",
            "pin",
            "artwork",
            "artwork_token",
            "best_artwork_token",
            "lyrics",
            "item_kvs",
            "cloud_kvs",
            "downloaded_item",
            "play_event",
            "entity_changes",
            "entity_changes_cloudCmd",
            "entity_command",
            "collaborative_container_command",
        ];
        for tbl in expected_tables {
            let exists: i64 = conn
                .query_row(
                    "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name = ?1",
                    params![tbl],
                    |r| r.get(0),
                )
                .unwrap();
            assert_eq!(exists, 1, "expected ML3 table `{tbl}` to exist");
        }
    }

    #[test]
    fn persists_container_membership_persons_reactions_and_pins() {
        let db = LibraryDb::open(None).expect("open in-memory ML3 db");
        let track = TrackItem {
            id: "i.101".into(),
            title: "Collab Track".into(),
            contributor_id: "@host".into(),
            contributor_name: "Host User".into(),
            contributor_handle: "host".into(),
            reactions: vec!["🔥".into(), "❤️".into()],
            ..Default::default()
        };
        let collab = PlaylistCollaborator {
            id: "@host".into(),
            name: "Host User".into(),
            handle: "host".into(),
            is_host: true,
            ..Default::default()
        };
        db.save_container_membership(
            42,
            &[ContainerItemInput {
                track,
                daap_id: 9001,
            }],
            &[collab],
        )
        .expect("save container membership");

        db.save_pins(&[StoredPin {
            item_pid: 42,
            entity_type: 2,
            position: 0,
            position_uuid: "uuid-1".into(),
            action: 1,
            timestamp: 1_750_000_000,
            cloud_id: "pl.u-PIN1".into(),
        }])
        .expect("save pins");

        let pins = db.load_pins();
        assert_eq!(pins.len(), 1);
        assert_eq!(pins[0].cloud_id, "pl.u-PIN1");

        let conn = db.conn.lock().unwrap();
        let ci_count: i64 = conn
            .query_row(
                "SELECT COUNT(*) FROM container_item WHERE container_pid = 42",
                [],
                |r| r.get(0),
            )
            .unwrap();
        let cp_count: i64 = conn
            .query_row(
                "SELECT COUNT(*) FROM container_person WHERE container_pid = 42",
                [],
                |r| r.get(0),
            )
            .unwrap();
        let cip_count: i64 = conn
            .query_row("SELECT COUNT(*) FROM container_item_person", [], |r| {
                r.get(0)
            })
            .unwrap();
        let rx_count: i64 = conn
            .query_row("SELECT COUNT(*) FROM container_item_reaction", [], |r| {
                r.get(0)
            })
            .unwrap();
        assert_eq!(ci_count, 1);
        assert_eq!(cp_count, 1);
        assert_eq!(cip_count, 1);
        assert_eq!(rx_count, 2);
    }

    #[test]
    fn persists_and_loads_cloud_asset_available_flag() {
        let db = LibraryDb::open(None).expect("open in-memory ML3 db");
        let available = TrackItem {
            id: "i.avail".into(),
            title: "Manshola".into(),
            is_unavailable: false,
            ..Default::default()
        };
        let delisted = TrackItem {
            id: "i.delisted".into(),
            title: "Belajar Bahasa".into(),
            is_unavailable: true,
            ..Default::default()
        };
        let mut builder = SongListBuilder::default();
        builder.push(&available);
        builder.push(&delisted);
        let list = builder.finish();
        let id_map = HashMap::from([(10u32, "i.avail".into()), (11u32, "i.delisted".into())]);
        db.save_songs(&list, &id_map).expect("save songs");

        let loaded = db.load_songs().expect("load songs");
        assert_eq!(loaded.len(), 2);
        assert!(!loaded.get(0).unwrap().to_track().is_unavailable);
        assert!(loaded.get(1).unwrap().to_track().is_unavailable);
    }

    #[test]
    fn changing_a_song_writes_no_more_in_a_large_library() {
        let writes_for_library_of = |count: u32| {
            let db = LibraryDb::open(None).expect("open in-memory ML3 db");
            let song = |n: u32| TrackItem {
                id: format!("i.{n}"),
                title: format!("Song {n}"),
                ..Default::default()
            };
            let mut builder = SongListBuilder::default();
            (1..=count).for_each(|n| builder.push(&song(n)));
            let id_map = (1..=count).map(|n| (n, format!("i.{n}"))).collect();
            db.save_songs(&builder.finish(), &id_map)
                .expect("save songs");

            let total = || db.conn.lock().unwrap().total_changes();
            let before = total();
            db.change_songs(&HashSet::from(["i.1".into()]), &[(2, song(2))])
                .expect("change songs");
            let writes = total() - before;
            assert_eq!(db.load_songs().expect("load songs").len() as u32, count - 1);
            writes
        };
        assert_eq!(writes_for_library_of(3), writes_for_library_of(300));
    }
}
