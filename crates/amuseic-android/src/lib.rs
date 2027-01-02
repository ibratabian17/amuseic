use amuseic_api::endpoints;
use amuseic_api::extended_endpoints;
use amuseic_core::models::{LockupItem, PageData, ShelfSection, TrackItem};
use amuseic_core::router::Route;
use amuseic_engine::animated_artwork_cache;
use amuseic_engine::auth::{apple_account_2fa_sender, hydrate_session, resolve_local_file_path};
use amuseic_engine::events::{EngineCommand, EngineEvent, LogLevel, dispatch};
use amuseic_engine::external_lyrics::LyricsConfig;
use amuseic_engine::integrations::{IntegrationConfig, TrackSnapshot, shared_integrations};
use amuseic_engine::library_sync::{
    reset_library_sync, spawn_library_sync, spawn_library_sync_after_change,
};
use amuseic_engine::lyrics::{
    LyricsLoadOutcome, LyricsLoadRequest, apply_offline_romanization_to_parsed, load_lyrics,
    merge_translation, merge_transliteration, needs_transliteration_fetch,
    prefers_offline_romanization, romanize_track_lyrics, translate_track_lyrics,
};
use amuseic_engine::page::{LIBRARY_SONGS_WINDOW, load_route_page};
use amuseic_engine::platform::{PlatformContext, init_platform};
use amuseic_engine::player::{self, RESTRICT_MUSIC_VIDEOS, is_music_video_track};
use amuseic_engine::settings::CoreSettings;
use amuseic_engine::state::{
    current_locale, detect_system_locale, load_persisted_playback_state, mark_session_boot_ready,
    save_persisted_playback_state, search_history_file_path, set_shared_locale,
    set_shared_storefront, settings_file_path, shared_client, shared_controller,
    shared_hls_backend, shared_library_store, shared_runtime, shared_storekit,
    sync_storefront_supported_languages,
};
use amuseic_lyrics::youly::model::from_parsed_lyrics;
use amuseic_lyrics::{LyricsTiming, ParsedLyrics};
use amuseic_musickit::controller::PlaybackSnapshot;
use amuseic_musickit::library_store::{LibrarySyncProgress, SongSort};
use amuseic_musickit::storekit::{CredentialStore, StorageKey};
use amuseic_playback::{
    AudioQuality, CrossfadeConfig, CrossfadeMode, EQ_BAND_COUNT, MuseicEqConfig,
};
use jni::JNIEnv;
use jni::objects::{JClass, JFloatArray, JObject, JString};
use jni::sys::jboolean;
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, VecDeque};
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};

static LYRICS_LOAD_GEN: AtomicU64 = AtomicU64::new(0);

struct AndroidLyricsState {
    song_id: String,
    provider: String,
    parsed: ParsedLyrics,
}

static CURRENT_LYRICS: OnceLock<Mutex<Option<AndroidLyricsState>>> = OnceLock::new();

fn current_lyrics_store() -> &'static Mutex<Option<AndroidLyricsState>> {
    CURRENT_LYRICS.get_or_init(|| Mutex::new(None))
}
use std::sync::{Arc, Mutex, Once, OnceLock};
use tokio::sync::broadcast::error::RecvError;

const MAX_BUFFERED_EVENTS: usize = 256;

#[cfg(target_os = "android")]
#[link(name = "log")]
unsafe extern "C" {
    fn __android_log_write(
        prio: std::ffi::c_int,
        tag: *const std::ffi::c_char,
        text: *const std::ffi::c_char,
    ) -> std::ffi::c_int;
}

fn install_panic_hook() {
    static HOOK: Once = Once::new();
    HOOK.call_once(|| {
        #[cfg(target_os = "android")]
        std::panic::set_hook(Box::new(|info| {
            let msg = format!("{info}").replace('\0', " ");
            if let Ok(c_msg) = std::ffi::CString::new(msg) {
                // SAFETY: tag and c_msg are valid NUL-terminated C strings.
                unsafe {
                    __android_log_write(6, c"amuseic-rust".as_ptr(), c_msg.as_ptr());
                }
            }
        }));
    });
}

#[cfg(target_os = "android")]
fn init_android_ndk_context(env: &JNIEnv, context: &JObject) {
    static NDK_INIT: Once = Once::new();
    NDK_INIT.call_once(|| {
        let Ok(vm) = env.get_java_vm() else {
            return;
        };
        let Ok(global) = env.new_global_ref(context) else {
            return;
        };
        let raw = global.as_raw().cast::<std::ffi::c_void>();
        std::mem::forget(global);
        // SAFETY: `vm` and the leaked Application context global ref remain valid for the process lifetime.
        unsafe {
            ndk_context::initialize_android_context(vm.get_java_vm_pointer().cast(), raw);
        }
    });
}

fn panic_payload_message(payload: Box<dyn std::any::Any + Send>) -> String {
    if let Some(s) = payload.downcast_ref::<&str>() {
        (*s).to_owned()
    } else if let Some(s) = payload.downcast_ref::<String>() {
        s.clone()
    } else {
        "unknown panic".to_owned()
    }
}

fn storage_key_name(key: StorageKey) -> &'static str {
    match key {
        StorageKey::DefaultCid => "defaultCid",
        StorageKey::TvCid => "tvCid",
        StorageKey::RestrictionsEnabled => "restrictionsEnabled",
        StorageKey::StorefrontCountryCode => "storefrontCountryCode",
        StorageKey::UserToken => "userToken",
    }
}

#[cfg(target_os = "android")]
static KEYSTORE_CRYPTO: OnceLock<(jni::JavaVM, jni::objects::GlobalRef)> = OnceLock::new();

#[cfg(target_os = "android")]
fn init_keystore_crypto(env: &mut JNIEnv) {
    if KEYSTORE_CRYPTO.get().is_some() {
        return;
    }
    let Ok(vm) = env.get_java_vm() else {
        return;
    };
    let Ok(cls) = env.find_class("com/amuseic/app/bridge/AndroidKeystoreCrypto") else {
        let _ = env.exception_clear();
        return;
    };
    if let Ok(global) = env.new_global_ref(cls) {
        let _ = KEYSTORE_CRYPTO.set((vm, global));
    }
}

#[cfg(target_os = "android")]
fn call_keystore_crypto(method: &str, input: &str) -> Option<String> {
    let (vm, cls_ref) = KEYSTORE_CRYPTO.get()?;
    let mut env = vm.attach_current_thread().ok()?;
    let j_input = env.new_string(input).ok()?;
    let cls: &JClass = cls_ref.as_obj().into();
    let res = env.call_static_method(
        cls,
        method,
        "(Ljava/lang/String;)Ljava/lang/String;",
        &[jni::objects::JValue::Object(&j_input)],
    );
    let Ok(val) = res else {
        let _ = env.exception_clear();
        return None;
    };
    let Ok(obj) = val.l() else {
        return None;
    };
    if obj.is_null() {
        return None;
    }
    let jstr = JString::from(obj);
    env.get_string(&jstr).ok().map(Into::into)
}

fn android_saved_lyrics(song_id: &str) -> Option<String> {
    let store = shared_library_store();
    let daap_id = store.daap_id_for_song(song_id)?;
    let stored = store.song_lyrics(daap_id)?;
    if stored.text.is_some() {
        return stored.text;
    }
    let saved = shared_hls_backend()
        .apple_store()
        .daap_song_lyrics(daap_id)
        .ok()?
        .map(|text| text.replace("\r\n", "\n").replace('\r', "\n"));
    store.save_song_lyrics(daap_id, &stored.token, saved.as_deref().unwrap_or_default());
    saved
}

struct CredentialStoreState {
    map: HashMap<String, String>,
    /// True when an existing `credentials.enc` could not be decrypted at startup.
    /// Prevents incidental writes (like `storefrontCountryCode`) from overwriting
    /// and permanently corrupting the unreadable encrypted file with a partial map.
    encrypted_load_failed: bool,
}

pub struct AndroidFileCredentialStore {
    path: PathBuf,
    inner: Mutex<CredentialStoreState>,
}

impl AndroidFileCredentialStore {
    fn encrypted_path(&self) -> PathBuf {
        self.path.with_extension("enc")
    }

    pub fn new(path: PathBuf) -> Self {
        let enc_path = path.with_extension("enc");
        #[cfg(target_os = "android")]
        let (initial, migrated_from_plaintext, encrypted_load_failed) = {
            let enc_raw = std::fs::read_to_string(&enc_path)
                .ok()
                .filter(|s| !s.trim().is_empty());
            let from_enc = enc_raw
                .as_deref()
                .and_then(|cipher| call_keystore_crypto("decrypt", cipher))
                .and_then(|raw| serde_json::from_str::<HashMap<String, String>>(&raw).ok());
            if let Some(map) = from_enc {
                (map, false, false)
            } else if let Some(map) = std::fs::read_to_string(&path)
                .ok()
                .and_then(|raw| serde_json::from_str::<HashMap<String, String>>(&raw).ok())
            {
                let has_user_token = map
                    .get(storage_key_name(StorageKey::UserToken))
                    .is_some_and(|t| !t.trim().is_empty());
                let enc_unreadable = enc_raw.is_some() && !has_user_token;
                (map, !enc_unreadable, enc_unreadable)
            } else {
                (HashMap::new(), false, enc_raw.is_some())
            }
        };
        #[cfg(not(target_os = "android"))]
        let (initial, migrated_from_plaintext, encrypted_load_failed) = {
            let enc_raw = std::fs::read_to_string(&enc_path)
                .ok()
                .filter(|s| !s.trim().is_empty());
            let map = std::fs::read_to_string(&path)
                .ok()
                .and_then(|raw| serde_json::from_str::<HashMap<String, String>>(&raw).ok())
                .unwrap_or_default();
            let has_user_token = map
                .get(storage_key_name(StorageKey::UserToken))
                .is_some_and(|t| !t.trim().is_empty());
            (map, false, enc_raw.is_some() && !has_user_token)
        };
        let store = Self {
            path,
            inner: Mutex::new(CredentialStoreState {
                map: initial,
                encrypted_load_failed,
            }),
        };
        if migrated_from_plaintext {
            let mut guard = store.inner.lock().unwrap_or_else(|e| e.into_inner());
            store.persist(&mut guard);
        }
        store
    }

    fn persist(&self, state: &mut CredentialStoreState) {
        let has_user_token = state
            .map
            .get(storage_key_name(StorageKey::UserToken))
            .is_some_and(|t| !t.trim().is_empty());
        if state.encrypted_load_failed {
            if has_user_token {
                // User explicitly signed in with fresh credentials; safe to replace.
                state.encrypted_load_failed = false;
            } else {
                // Preserve existing encrypted file on disk rather than clobbering it
                // with a partial/empty map after a transient Keystore failure.
                return;
            }
        }
        if let Some(parent) = self.path.parent() {
            let _ = std::fs::create_dir_all(parent);
        }
        let enc_path = self.encrypted_path();
        #[cfg(target_os = "android")]
        {
            if let Ok(json_str) = serde_json::to_string(&state.map)
                && let Some(cipher) = call_keystore_crypto("encrypt", &json_str)
            {
                if amuseic_engine::external_lyrics::atomic_write(&enc_path, cipher.as_bytes())
                    .is_ok()
                {
                    use std::os::unix::fs::PermissionsExt;
                    let _ =
                        std::fs::set_permissions(&enc_path, std::fs::Permissions::from_mode(0o600));
                    let _ = std::fs::remove_file(&self.path);
                    return;
                }
            }
        }
        let Ok(bytes) = serde_json::to_vec(&state.map) else {
            return;
        };
        if amuseic_engine::external_lyrics::atomic_write(&self.path, &bytes).is_ok() {
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = std::fs::set_permissions(&self.path, std::fs::Permissions::from_mode(0o600));
            }
            // Avoid split-brain between a stale encrypted file and newer plaintext fallback.
            let _ = std::fs::remove_file(&enc_path);
        }
    }
}

impl CredentialStore for AndroidFileCredentialStore {
    fn get(&self, key: StorageKey) -> Option<String> {
        let guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        guard.map.get(storage_key_name(key)).cloned()
    }

    fn set(&self, key: StorageKey, value: &str) {
        let mut guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        guard
            .map
            .insert(storage_key_name(key).to_owned(), value.to_owned());
        self.persist(&mut guard);
    }

    fn remove(&self, key: StorageKey) {
        let mut guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        if key == StorageKey::UserToken {
            guard.encrypted_load_failed = false;
        }
        if guard.map.remove(storage_key_name(key)).is_some() {
            self.persist(&mut guard);
        }
    }
}

fn default_true() -> bool {
    true
}

#[derive(Debug, Clone, Deserialize)]
#[serde(tag = "type", rename_all = "camelCase")]
pub enum AndroidCommand {
    ClearLyricsCache,
    ClearAnimatedArtworkCache,
    SetLocale {
        storefront: String,
        language: String,
    },
    SetStorefront {
        storefront: String,
    },
    SyncLibrary {
        force_full: bool,
    },
    ResetLibrarySync,
    Play,
    TogglePlay,
    Pause,
    NextTrack,
    PreviousTrack,
    SeekMs {
        position_ms: u64,
    },
    SetVolume {
        volume: f64,
    },
    SavePlaybackState,
    SyncPlaybackSnapshot,
    ToggleShuffle,
    CycleRepeat,
    SignInAppleAccount {
        email: String,
        password: String,
        #[serde(default)]
        otp: Option<String>,
    },
    SubmitAppleAccount2fa {
        code: String,
    },
    CancelAppleAccount2fa,
    ImportUserToken {
        token: String,
        #[serde(default)]
        storefront: Option<String>,
    },
    SignOut,
    PlayTracks {
        tracks: Vec<TrackItem>,
        #[serde(default)]
        start_index: usize,
        #[serde(default)]
        shuffled: bool,
        #[serde(default)]
        context_title: Option<String>,
    },
    PlayQueueIndex {
        index: usize,
    },
    LoadLyrics {
        song_id: String,
    },
    RequestLyricsTranslation {
        #[serde(default)]
        force_reload: bool,
    },
    RequestLyricsTransliteration {
        #[serde(default)]
        force_reload: bool,
    },
    UpdateSettings {
        #[serde(default)]
        audio_quality: Option<String>,
        #[serde(default)]
        sound_check: Option<bool>,
        #[serde(default)]
        gapless_playback: Option<bool>,
        #[serde(default)]
        crossfade_mode: Option<String>,
        #[serde(default)]
        crossfade_duration_sec: Option<i32>,
        #[serde(default)]
        lyrics_external_enabled: Option<bool>,
        #[serde(default)]
        lyrics_offline_romanization: Option<bool>,
        #[serde(default)]
        color_mode: Option<String>,
        #[serde(default)]
        accent_preset: Option<String>,
        #[serde(default)]
        increased_contrast: Option<bool>,
        #[serde(default)]
        reduced_motion: Option<bool>,
        #[serde(default)]
        download_audio_quality: Option<String>,
        #[serde(default)]
        download_dolby_atmos: Option<bool>,
        #[serde(default)]
        app_language: Option<String>,
        #[serde(default)]
        storefront: Option<String>,
        #[serde(default)]
        eq_enabled: Option<bool>,
        #[serde(default)]
        eq_preset: Option<String>,
        #[serde(default)]
        eq_bands: Option<Vec<f64>>,
        #[serde(default)]
        eq_preamp_db: Option<f64>,
        #[serde(default)]
        eq_bass_boost: Option<f64>,
        #[serde(default)]
        eq_clarity: Option<f64>,
        #[serde(default)]
        eq_spatializer: Option<f64>,
        #[serde(default)]
        eq_mono_downmix: Option<bool>,
        #[serde(default)]
        eq_auto_preamp: Option<bool>,
        #[serde(default)]
        eq_limiter_enabled: Option<bool>,
        #[serde(default)]
        eq_limiter_ceiling_db: Option<f64>,
        #[serde(default)]
        eq_band_q: Option<f64>,
        #[serde(default)]
        eq_balance: Option<f64>,
        #[serde(default)]
        eq_subsonic_hpf_hz: Option<f64>,
        #[serde(default)]
        eq_crossfeed: Option<f64>,
        #[serde(default)]
        eq_bass_freq_hz: Option<f64>,
        #[serde(default)]
        eq_clarity_freq_hz: Option<f64>,
        #[serde(default)]
        use_listening_history: Option<bool>,
        #[serde(default)]
        animated_art: Option<bool>,
        #[serde(default)]
        lyrics_blur_inactive: Option<bool>,
        #[serde(default)]
        lyrics_font_size: Option<i32>,
        #[serde(default)]
        lyrics_prefer_external: Option<bool>,
        #[serde(default)]
        lyrics_preferred_provider: Option<String>,
        #[serde(default)]
        lyrics_provider_order: Option<String>,
        #[serde(default)]
        lyrics_cache_strategy: Option<String>,
        #[serde(default)]
        listenbrainz_enabled: Option<bool>,
        #[serde(default)]
        listenbrainz_token: Option<String>,
        #[serde(default)]
        listenbrainz_username: Option<String>,
        #[serde(default)]
        listenbrainz_scrobble_percent: Option<i32>,
        #[serde(default)]
        lastfm_enabled: Option<bool>,
        #[serde(default)]
        lastfm_api_key: Option<String>,
        #[serde(default)]
        lastfm_api_secret: Option<String>,
        #[serde(default)]
        lastfm_session_key: Option<String>,
        #[serde(default)]
        lastfm_username: Option<String>,
        #[serde(default)]
        lastfm_scrobble_percent: Option<i32>,
        #[serde(default)]
        song_cache_enabled: Option<bool>,
        #[serde(default)]
        song_cache_max_mb: Option<u64>,
        #[serde(default)]
        lyrics_show_translation: Option<bool>,
        #[serde(default)]
        lyrics_show_transliteration: Option<bool>,
        #[serde(default)]
        restrictions_restrict_music_videos: Option<bool>,
        #[serde(default)]
        startup_route: Option<String>,
        #[serde(default)]
        notify_artists_and_shows: Option<bool>,
        #[serde(default)]
        notify_friends: Option<bool>,
        #[serde(default)]
        lyrics_relax_scroll: Option<bool>,
        #[serde(default)]
        lyrics_larger_text_mode: Option<String>,
        #[serde(default)]
        lyrics_compact_pronunciation: Option<bool>,
        #[serde(default)]
        lyrics_pronounce_latin_words: Option<bool>,
        #[serde(default)]
        albums_sort_key: Option<String>,
        #[serde(default)]
        albums_sort_asc: Option<bool>,
        #[serde(default)]
        restrictions_movies_rating: Option<String>,
        #[serde(default)]
        restrictions_tv_rating: Option<String>,
        #[serde(default)]
        allow_explicit_content: Option<bool>,
        #[serde(default)]
        sing_backend: Option<String>,
        #[serde(default)]
        sing_model: Option<String>,
        #[serde(default)]
        lyrics_translation_provider: Option<String>,
        #[serde(default)]
        lyrics_romanization_provider: Option<String>,
        #[serde(default)]
        lyrics_transliteration_target_script: Option<String>,
        #[serde(default)]
        lyrics_override_translate_target: Option<bool>,
        #[serde(default)]
        lyrics_custom_translate_target: Option<String>,
        #[serde(default)]
        lyrics_custom_kpoe_url: Option<String>,
        #[serde(default)]
        lyrics_gemini_api_key: Option<String>,
        #[serde(default)]
        lyrics_gemini_model: Option<String>,
        #[serde(default)]
        lyrics_open_router_api_key: Option<String>,
        #[serde(default)]
        lyrics_open_router_model: Option<String>,
        #[serde(default)]
        lyrics_deepl_api_key: Option<String>,
        #[serde(default)]
        library_visible_sections: Option<Vec<String>>,
        #[serde(default)]
        library_section_order: Option<Vec<String>>,
        #[serde(default)]
        cast_tv_visuals: Option<bool>,
        #[serde(default)]
        cast_tv_preset: Option<String>,
        #[serde(default)]
        cast_tv_bitrate_kbps: Option<i32>,
        #[serde(default)]
        video_cc_language: Option<String>,
        #[serde(default)]
        dolby_passthrough: Option<bool>,
        #[serde(default)]
        cast_local_screen: Option<bool>,
        #[serde(default)]
        wrapper_enabled: Option<bool>,
        #[serde(default)]
        wrapper_url: Option<String>,
        #[serde(default)]
        lyrics_source_order: Option<String>,
        #[serde(default)]
        lyrics_prefer_unison_video: Option<bool>,
        #[serde(default)]
        lyrics_gemini_romanization_model: Option<String>,
        #[serde(default)]
        lyrics_override_gemini_prompt: Option<bool>,
        #[serde(default)]
        lyrics_custom_gemini_prompt: Option<String>,
        #[serde(default)]
        lyrics_override_gemini_romanize_prompt: Option<bool>,
        #[serde(default)]
        lyrics_custom_gemini_romanize_prompt: Option<String>,
    },
    PlayContainer {
        kind: String,
        id: String,
        #[serde(default)]
        shuffled: bool,
    },
    PlayNext {
        tracks: Vec<TrackItem>,
    },
    PlayLater {
        tracks: Vec<TrackItem>,
    },
    SetFavorite {
        kind: String,
        id: String,
        favorited: bool,
    },
    AddToLibrary {
        kind: String,
        id: String,
    },
    CreatePlaylist {
        name: String,
        #[serde(default)]
        description: String,
        #[serde(default)]
        is_public: bool,
    },
    UpdatePlaylist {
        playlist_id: String,
        #[serde(default)]
        name: Option<String>,
        #[serde(default)]
        description: Option<String>,
        #[serde(default)]
        is_public: Option<bool>,
    },
    DeletePlaylist {
        playlist_id: String,
    },
    AddToPlaylist {
        playlist_id: String,
        track_id: String,
        #[serde(default)]
        track_kind: String,
    },
    RemoveFromPlaylist {
        playlist_id: String,
        track_ids: Vec<String>,
    },
    RefreshPlaylistSuggestions {
        playlist_id: String,
        #[serde(default)]
        existing_tracks: Vec<TrackItem>,
    },
    RemoveFromLibrary {
        kind: String,
        id: String,
    },
    DownloadTracks {
        tracks: Vec<TrackItem>,
    },
    RemoveOfflineDownloads {
        track_ids: Vec<String>,
    },
    ClearSongCache,
    ClearAllOfflineDownloads,
    GetOfflineStatus,
    ResetSettingsDefaults,
    VerifyOfflineLease,
    ToggleAutoplay,
    SetRecentSearches {
        searches: Vec<String>,
    },
    SaveSearchHistory {
        history_json: String,
    },
    RemoveQueueItem {
        index: usize,
    },
    MoveQueueItems {
        indices: Vec<usize>,
        slot: usize,
    },
    ClearQueue,
    ClearHistory,
    CreateStation {
        seed_id: String,
        seed_kind: String,
    },
    FollowProfile {
        profile_id: String,
    },
    UnfollowProfile {
        profile_id: String,
    },
    ValidateListenbrainzToken {
        token: String,
    },
    DisconnectListenbrainz,
    StartLastfmAuth {
        api_key: String,
        api_secret: String,
    },
    CompleteLastfmAuth {
        api_key: String,
        api_secret: String,
        token: String,
    },
    DisconnectLastfm,
    GetPins,
    AddPin {
        id: String,
    },
    RemovePin {
        id: String,
    },
    LoadLibrarySongsWindow {
        offset: usize,
        #[serde(default)]
        sort_key: String,
        #[serde(default = "default_true")]
        ascending: bool,
    },
    LoadSocialProfileEditor,
    SaveSocialProfile {
        name: String,
        handle: String,
        is_private: bool,
        hide_listening_to: bool,
        #[serde(default)]
        shared_playlist_ids: Vec<String>,
        #[serde(default)]
        avatar_mode: String,
        #[serde(default)]
        avatar_image_path: String,
    },
    UploadPlaylistArtwork {
        playlist_id: String,
        #[serde(default)]
        playlist_name: String,
        image_path: String,
    },
    SetPlaylistCoverRecipe {
        playlist_id: String,
        #[serde(default)]
        playlist_name: String,
        recipe_id: i32,
        #[serde(default)]
        palette_json: String,
    },
    ReloadLyricsWithProvider {
        song_id: String,
        provider: String,
    },
    SetSuggestLess {
        kind: String,
        id: String,
        suggest_less: bool,
    },
    CreatePlaylistFolder {
        name: String,
    },
    MovePlaylistToFolder {
        playlist_id: String,
        folder_id: String,
    },
    ReorderPlaylistTracks {
        playlist_id: String,
        tracks: Vec<ReorderTrackRef>,
    },
    StartPlaylistCollaboration {
        playlist_id: String,
        #[serde(default)]
        playlist_name: String,
        #[serde(default)]
        require_approval: bool,
    },
    EndPlaylistCollaboration {
        playlist_id: String,
        #[serde(default)]
        playlist_name: String,
    },
    JoinPlaylistCollaboration {
        #[serde(default)]
        playlist_id: String,
        #[serde(default)]
        invite_url: String,
    },
    LeavePlaylistCollaboration {
        playlist_id: String,
    },
    RemovePlaylistCollaborator {
        playlist_id: String,
        social_profile_id: String,
    },
    ApprovePlaylistCollaborator {
        playlist_id: String,
        social_profile_id: String,
        approve: bool,
    },
    ChangePlaylistInviteType {
        playlist_id: String,
        #[serde(default)]
        playlist_name: String,
        require_approval: bool,
    },
    ResetPlaylistInviteLink {
        playlist_id: String,
    },
    ReactToPlaylistTrack {
        playlist_id: String,
        track_id: String,
        emoji: String,
    },
    SearchSocialProfiles {
        query: String,
    },
    CancelFollowRequest {
        profile_id: String,
    },
    AcceptFollowRequest {
        profile_id: String,
    },
    AcceptAllFollowRequests {
        profile_ids: Vec<String>,
    },
    RejectFollowRequest {
        profile_id: String,
    },
    RemoveFollower {
        profile_id: String,
    },
    BlockSocialProfile {
        profile_id: String,
        block: bool,
    },
    RemoveRecommendedFriend {
        profile_id: String,
    },
    RefreshSocialBadging,
    MovePin {
        id: String,
        #[serde(default)]
        after_id: String,
    },
    UpdatePinAction {
        id: String,
        action: String,
    },
    SetRestrictionsPin {
        pin: String,
    },
    VerifyRestrictionsPin {
        pin: String,
    },
    ScanCastDevices,
    ConnectCastDevice {
        device_id: String,
    },
    ConnectCastManual {
        protocol: String,
        host: String,
        #[serde(default)]
        port: u16,
        #[serde(default)]
        name: String,
    },
    DisconnectCast,
    SetCastVolume {
        volume: f32,
    },
    EnableSing,
    DisableSing {
        #[serde(default)]
        delete_cache: bool,
    },
    ToggleSingMode,
    SetSingVocalLevel {
        level: f32,
    },
    LoadSongTags {
        track_id: String,
    },
    SaveSongTags {
        track_id: String,
        daap_id: u32,
        original_json: String,
        edited_json: String,
    },
    ResolveTrackRoute {
        track_id: String,
        #[serde(default = "default_songs_kind")]
        track_kind: String,
        target: String,
        #[serde(default)]
        fallback_term: String,
    },
    ResolveArtistRoute {
        artist_name: String,
    },
    ResolveCatalogRoute {
        kind: String,
        id: String,
        #[serde(default)]
        name: String,
    },
    CloseVideo,
    ReportVideoEnded,
    SyncVideoProgress {
        position_ms: u64,
        duration_ms: u64,
    },
    SyncVideoPlaying {
        playing: bool,
    },
    FetchLyricsSnippet {
        song_id: String,
        ts_ms: u64,
        te_ms: u64,
        #[serde(default)]
        tk: String,
        #[serde(default)]
        fallback_lines: Vec<String>,
        #[serde(default)]
        title: String,
        #[serde(default)]
        artist: String,
        #[serde(default)]
        album: String,
        #[serde(default)]
        artwork_url: String,
    },
    SearchPlaylistAddTracks {
        query: String,
    },
    PlayLibrarySongsShuffled {
        #[serde(default)]
        context_title: String,
    },
    FindLibrarySongs {
        query: String,
    },
    FindLibraryArtists {
        query: String,
    },
    SearchConcertLocations {
        query: String,
    },
    DownloadContainer {
        kind: String,
        id: String,
    },
    RemoveContainerOfflineDownloads {
        track_ids: Vec<String>,
    },
    LoadSongLyrics {
        track_id: String,
        daap_id: u32,
    },
    SaveSongLyrics {
        track_id: String,
        daap_id: u32,
        lyrics: String,
    },
    UploadSongArtwork {
        track_id: String,
        daap_id: u32,
        image_path: String,
    },
}

#[derive(Debug, Clone, Deserialize)]
pub struct ReorderTrackRef {
    id: String,
    #[serde(default = "default_songs_kind")]
    kind: String,
}

fn default_songs_kind() -> String {
    "songs".to_owned()
}

#[derive(Debug, Clone, Serialize)]
pub struct LyricWordDto {
    pub begin_ms: u64,
    pub end_ms: u64,
    pub content: String,
    pub has_trailing_whitespace: bool,
}

#[derive(Debug, Clone, Serialize)]
pub struct LyricLineDto {
    pub begin_ms: u64,
    pub end_ms: u64,
    pub text: String,
    #[serde(default)]
    pub align_right: bool,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub words: Vec<LyricWordDto>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub translation: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub transliteration: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
#[serde(tag = "type", rename_all = "camelCase")]
pub enum AndroidEventDto {
    LocaleChanged {
        storefront: String,
        language: String,
    },
    SessionBootReady,
    AuthChanged {
        authenticated: bool,
        storefront: String,
        language: String,
    },
    AuthState {
        busy: bool,
        needs_2fa: bool,
        authenticated: bool,
        error: String,
        display_name: String,
        handle: String,
        avatar_url: String,
        has_subscription: bool,
        storefront: String,
        language: String,
    },
    PlaybackSnapshot {
        snapshot: Box<PlaybackSnapshot>,
    },
    PositionTick {
        position_ms: u64,
        duration_ms: u64,
        progress: f64,
        track_id: String,
    },
    LyricsData {
        song_id: String,
        provider: String,
        lyrics_source: String,
        lyrics_source_url: String,
        lyrics_curator: String,
        lyrics_curator_url: String,
        is_synced: bool,
        has_translations: bool,
        has_transliterations: bool,
        songwriters: Vec<String>,
        lines: Vec<LyricLineDto>,
        youly_payload_json: String,
    },
    SettingsState {
        audio_quality: String,
        sound_check: bool,
        gapless_playback: bool,
        crossfade_mode: String,
        crossfade_duration_sec: i32,
        lyrics_external_enabled: bool,
        lyrics_offline_romanization: bool,
        color_mode: String,
        accent_preset: String,
        increased_contrast: bool,
        reduced_motion: bool,
        download_audio_quality: String,
        download_dolby_atmos: bool,
        app_language: String,
        storefront: String,
        eq_enabled: bool,
        eq_preset: String,
        eq_bands: Vec<f64>,
        eq_preamp_db: f64,
        eq_bass_boost: f64,
        eq_clarity: f64,
        eq_spatializer: f64,
        eq_mono_downmix: bool,
        eq_auto_preamp: bool,
        eq_limiter_enabled: bool,
        eq_limiter_ceiling_db: f64,
        eq_band_q: f64,
        eq_balance: f64,
        eq_subsonic_hpf_hz: f64,
        eq_crossfeed: f64,
        eq_bass_freq_hz: f64,
        eq_clarity_freq_hz: f64,
        recent_searches: Vec<String>,
        use_listening_history: bool,
        animated_art: bool,
        lyrics_blur_inactive: bool,
        lyrics_font_size: i32,
        lyrics_prefer_external: bool,
        lyrics_preferred_provider: String,
        lyrics_provider_order: String,
        lyrics_cache_strategy: String,
        listenbrainz_enabled: bool,
        listenbrainz_token: String,
        listenbrainz_username: String,
        listenbrainz_scrobble_percent: i32,
        lastfm_enabled: bool,
        lastfm_api_key: String,
        lastfm_api_secret: String,
        lastfm_session_key: String,
        lastfm_username: String,
        lastfm_scrobble_percent: i32,
        song_cache_enabled: bool,
        song_cache_max_mb: u64,
        lyrics_show_translation: bool,
        lyrics_show_transliteration: bool,
        restrictions_restrict_music_videos: bool,
        startup_route: String,
        notify_artists_and_shows: bool,
        notify_friends: bool,
        lyrics_relax_scroll: bool,
        lyrics_larger_text_mode: String,
        lyrics_compact_pronunciation: bool,
        lyrics_pronounce_latin_words: bool,
        albums_sort_key: String,
        albums_sort_asc: bool,
        restrictions_pin_hash: String,
        restrictions_movies_rating: String,
        restrictions_tv_rating: String,
        allow_explicit_content: bool,
        sing_backend: String,
        sing_model: String,
        lyrics_translation_provider: String,
        lyrics_romanization_provider: String,
        lyrics_transliteration_target_script: String,
        lyrics_override_translate_target: bool,
        lyrics_custom_translate_target: String,
        lyrics_custom_kpoe_url: String,
        lyrics_gemini_api_key: String,
        lyrics_gemini_model: String,
        lyrics_open_router_api_key: String,
        lyrics_open_router_model: String,
        lyrics_deepl_api_key: String,
        library_visible_sections: Vec<String>,
        library_section_order: Vec<String>,
        cast_tv_visuals: bool,
        cast_tv_preset: String,
        cast_tv_bitrate_kbps: i32,
        video_cc_language: String,
        dolby_passthrough: bool,
        cast_local_screen: bool,
        wrapper_enabled: bool,
        wrapper_url: String,
        lyrics_source_order: String,
        lyrics_prefer_unison_video: bool,
        lyrics_gemini_romanization_model: String,
        lyrics_override_gemini_prompt: bool,
        lyrics_custom_gemini_prompt: String,
        lyrics_override_gemini_romanize_prompt: bool,
        lyrics_custom_gemini_romanize_prompt: String,
    },
    IntegrationStatus {
        lastfm: String,
        listenbrainz: String,
    },
    LastfmAuthPending {
        token: String,
        auth_url: String,
    },
    TrackEditorialMedia {
        track_id: String,
        square_video_url: String,
        tall_video_url: String,
        hero_artwork_url: String,
    },
    TrackFavoriteState {
        track_id: String,
        is_favorited: bool,
    },
    OfflineStatusUpdated {
        downloaded_ids: Vec<String>,
        downloading_ids: Vec<String>,
    },
    PlaylistSuggestionsUpdated {
        playlist_id: String,
        shelf: ShelfSection,
    },
    PinsUpdated {
        pins: Vec<amuseic_core::models::PinItem>,
    },
    SearchHistoryLoaded {
        history_json: String,
    },
    ActionResult {
        action: String,
        id: String,
        ok: bool,
        message: String,
    },
    LyricsLoaded {
        song_id: String,
        provider: String,
        has_lyrics: bool,
    },
    LibrarySyncProgress {
        progress: LibrarySyncProgress,
    },
    LibraryRefreshed {
        playlists: Option<Vec<LockupItem>>,
    },
    LibrarySongsWindow {
        offset: usize,
        sort_key: String,
        ascending: bool,
        tracks: Vec<TrackItem>,
        has_more: bool,
    },
    SocialProfileEditorData {
        data_json: String,
    },
    SocialSearchResults {
        query: String,
        profiles_json: String,
    },
    CastDevices {
        devices_json: String,
        scanning: bool,
    },
    CastStatus {
        active: bool,
        connecting: bool,
        device_id: String,
        device_name: String,
        protocol: String,
        error: String,
    },
    SingState {
        available: bool,
        enabled: bool,
        downloading: bool,
        download_progress: f32,
        vocal_level: f32,
        status: String,
    },
    SongTagsLoaded {
        track_id: String,
        daap_id: u32,
        tags_json: String,
        loading: bool,
        error: String,
    },
    ResolvedRoute {
        route: String,
    },
    LyricsSnippetLoaded {
        song_id: String,
        payload_json: String,
    },
    PlaylistAddSearchResults {
        query: String,
        tracks_json: String,
    },
    LibrarySongsFound {
        query: String,
        tracks_json: String,
    },
    LibraryArtistsFound {
        query: String,
        artist_ids: Vec<String>,
    },
    ConcertLocationsFound {
        query: String,
        locations_json: String,
    },
    SongCustomLyricsLoaded {
        track_id: String,
        daap_id: u32,
        lyrics: String,
        error: String,
    },
    ProfileUpdated {
        display_name: String,
        handle: String,
        avatar_url: String,
    },
    Log {
        level: &'static str,
        scope: String,
        message: String,
    },
}

impl AndroidEventDto {
    pub fn from_engine_event(event: EngineEvent) -> Option<Self> {
        match event {
            EngineEvent::LocaleChanged {
                storefront,
                language,
            } => Some(Self::LocaleChanged {
                storefront,
                language,
            }),
            EngineEvent::SessionBootReady => Some(Self::SessionBootReady),
            EngineEvent::AuthChanged {
                authenticated,
                storefront,
                language,
            } => Some(Self::AuthChanged {
                authenticated,
                storefront,
                language,
            }),
            EngineEvent::LyricsLoaded {
                song_id,
                provider,
                has_lyrics,
            } => Some(Self::LyricsLoaded {
                song_id,
                provider,
                has_lyrics,
            }),
            EngineEvent::LibrarySyncProgress(progress) => {
                Some(Self::LibrarySyncProgress { progress })
            }
            EngineEvent::LibraryRefreshed { playlists } => {
                Some(Self::LibraryRefreshed { playlists })
            }
            EngineEvent::Log {
                level,
                scope,
                message,
            } => Some(Self::Log {
                level: match level {
                    LogLevel::Info => "info",
                    LogLevel::Error => "error",
                },
                scope,
                message,
            }),
            EngineEvent::IntegrationStatusChanged {
                lastfm,
                listenbrainz,
                ..
            } => Some(Self::IntegrationStatus {
                lastfm,
                listenbrainz,
            }),
        }
    }
}

fn event_queue() -> &'static Mutex<VecDeque<AndroidEventDto>> {
    static Q: OnceLock<Mutex<VecDeque<AndroidEventDto>>> = OnceLock::new();
    Q.get_or_init(|| Mutex::new(VecDeque::new()))
}

fn shared_settings() -> &'static Mutex<CoreSettings> {
    static SETTINGS: OnceLock<Mutex<CoreSettings>> = OnceLock::new();
    SETTINGS.get_or_init(|| {
        let loaded = settings_file_path()
            .map(|p| CoreSettings::load_from_path(&p))
            .unwrap_or_default();
        Mutex::new(loaded)
    })
}

fn emit_settings_state(settings: &CoreSettings) {
    let (sf, _) = current_locale();
    push_android_event(AndroidEventDto::SettingsState {
        audio_quality: settings.audio_quality.clone(),
        sound_check: settings.sound_check,
        gapless_playback: settings.gapless_playback,
        crossfade_mode: settings.crossfade_mode.clone(),
        crossfade_duration_sec: settings.crossfade_duration_sec,
        lyrics_external_enabled: settings.lyrics_external_enabled,
        lyrics_offline_romanization: settings.lyrics_offline_romanization,
        color_mode: settings.color_mode.clone(),
        accent_preset: settings.accent_preset.clone(),
        increased_contrast: settings.increased_contrast,
        reduced_motion: settings.reduced_motion,
        download_audio_quality: settings.download_audio_quality.clone(),
        download_dolby_atmos: settings.download_dolby_atmos,
        app_language: settings.app_language.clone(),
        storefront: sf,
        eq_enabled: settings.eq_enabled,
        eq_preset: settings.eq_preset.clone(),
        eq_bands: settings.eq_bands.clone(),
        eq_preamp_db: settings.eq_preamp_db,
        eq_bass_boost: settings.eq_bass_boost,
        eq_clarity: settings.eq_clarity,
        eq_spatializer: settings.eq_spatializer,
        eq_mono_downmix: settings.eq_mono_downmix,
        eq_auto_preamp: settings.eq_auto_preamp,
        eq_limiter_enabled: settings.eq_limiter_enabled,
        eq_limiter_ceiling_db: settings.eq_limiter_ceiling_db,
        eq_band_q: settings.eq_band_q,
        eq_balance: settings.eq_balance,
        eq_subsonic_hpf_hz: settings.eq_subsonic_hpf_hz,
        eq_crossfeed: settings.eq_crossfeed,
        eq_bass_freq_hz: settings.eq_bass_freq_hz,
        eq_clarity_freq_hz: settings.eq_clarity_freq_hz,
        recent_searches: settings.recent_searches.clone(),
        use_listening_history: settings.use_listening_history,
        animated_art: settings.animated_art,
        lyrics_blur_inactive: settings.lyrics_blur_inactive,
        lyrics_font_size: settings.lyrics_font_size,
        lyrics_prefer_external: settings.lyrics_prefer_external,
        lyrics_preferred_provider: settings.lyrics_preferred_provider.clone(),
        lyrics_provider_order: settings.lyrics_provider_order.clone(),
        lyrics_cache_strategy: settings.lyrics_cache_strategy.clone(),
        listenbrainz_enabled: settings.listenbrainz_enabled,
        listenbrainz_token: settings.listenbrainz_token.clone(),
        listenbrainz_username: settings.listenbrainz_username.clone(),
        listenbrainz_scrobble_percent: settings.listenbrainz_scrobble_percent,
        lastfm_enabled: settings.lastfm_enabled,
        lastfm_api_key: settings.lastfm_api_key.clone(),
        lastfm_api_secret: settings.lastfm_api_secret.clone(),
        lastfm_session_key: settings.lastfm_session_key.clone(),
        lastfm_username: settings.lastfm_username.clone(),
        lastfm_scrobble_percent: settings.lastfm_scrobble_percent,
        song_cache_enabled: settings.song_cache_enabled,
        song_cache_max_mb: settings.song_cache_max_mb,
        lyrics_show_translation: settings.lyrics_show_translation,
        lyrics_show_transliteration: settings.lyrics_show_transliteration,
        restrictions_restrict_music_videos: settings.restrictions_restrict_music_videos,
        startup_route: settings.startup_route.clone(),
        notify_artists_and_shows: settings.notify_artists_and_shows,
        notify_friends: settings.notify_friends,
        lyrics_relax_scroll: settings.lyrics_relax_scroll,
        lyrics_larger_text_mode: settings.lyrics_larger_text_mode.clone(),
        lyrics_compact_pronunciation: settings.lyrics_compact_pronunciation,
        lyrics_pronounce_latin_words: settings.lyrics_pronounce_latin_words,
        albums_sort_key: settings.albums_sort_key.clone(),
        albums_sort_asc: settings.albums_sort_asc,
        restrictions_pin_hash: settings.restrictions_pin_hash.clone(),
        restrictions_movies_rating: settings.restrictions_movies_rating.clone(),
        restrictions_tv_rating: settings.restrictions_tv_rating.clone(),
        allow_explicit_content: shared_controller().allow_explicit_content(),
        sing_backend: settings.sing_backend.clone(),
        sing_model: settings.sing_model.clone(),
        lyrics_translation_provider: settings.lyrics_translation_provider.clone(),
        lyrics_romanization_provider: settings.lyrics_romanization_provider.clone(),
        lyrics_transliteration_target_script: settings.lyrics_transliteration_target_script.clone(),
        lyrics_override_translate_target: settings.lyrics_override_translate_target,
        lyrics_custom_translate_target: settings.lyrics_custom_translate_target.clone(),
        lyrics_custom_kpoe_url: settings.lyrics_custom_kpoe_url.clone(),
        lyrics_gemini_api_key: settings.lyrics_gemini_api_key.clone(),
        lyrics_gemini_model: settings.lyrics_gemini_model.clone(),
        lyrics_open_router_api_key: settings.lyrics_open_router_api_key.clone(),
        lyrics_open_router_model: settings.lyrics_open_router_model.clone(),
        lyrics_deepl_api_key: settings.lyrics_deepl_api_key.clone(),
        library_visible_sections: settings.library_visible_sections.clone(),
        library_section_order: settings.library_section_order.clone(),
        cast_tv_visuals: settings.cast_tv_visuals,
        cast_tv_preset: settings.cast_tv_preset.clone(),
        cast_tv_bitrate_kbps: settings.cast_tv_bitrate_kbps,
        video_cc_language: settings.video_cc_language.clone(),
        dolby_passthrough: settings.dolby_passthrough,
        cast_local_screen: settings.cast_local_screen,
        wrapper_enabled: settings.wrapper_enabled.unwrap_or(false),
        wrapper_url: settings.wrapper_url.clone(),
        lyrics_source_order: settings.lyrics_source_order.clone(),
        lyrics_prefer_unison_video: settings.lyrics_prefer_unison_video,
        lyrics_gemini_romanization_model: settings.lyrics_gemini_romanization_model.clone(),
        lyrics_override_gemini_prompt: settings.lyrics_override_gemini_prompt,
        lyrics_custom_gemini_prompt: settings.lyrics_custom_gemini_prompt.clone(),
        lyrics_override_gemini_romanize_prompt: settings.lyrics_override_gemini_romanize_prompt,
        lyrics_custom_gemini_romanize_prompt: settings.lyrics_custom_gemini_romanize_prompt.clone(),
    });
}

fn emit_offline_status() {
    let stats = shared_controller().offline_storage_stats();
    push_android_event(AndroidEventDto::OfflineStatusUpdated {
        downloaded_ids: stats.downloaded_ids,
        downloading_ids: stats.downloading_ids,
    });
}

fn emit_search_history() {
    let history_json = search_history_file_path()
        .and_then(|p| std::fs::read_to_string(&p).ok())
        .filter(|s| !s.trim().is_empty())
        .unwrap_or_else(|| "[]".to_owned());
    push_android_event(AndroidEventDto::SearchHistoryLoaded { history_json });
}

fn sync_integrations_from_settings(settings: &CoreSettings) {
    let cfg = IntegrationConfig {
        discord_rpc_enabled: false,
        lastfm_enabled: settings.lastfm_enabled,
        lastfm_api_key: settings.lastfm_api_key.clone(),
        lastfm_api_secret: settings.lastfm_api_secret.clone(),
        lastfm_session_key: settings.lastfm_session_key.clone(),
        lastfm_username: settings.lastfm_username.clone(),
        lastfm_scrobble_percent: settings.lastfm_scrobble_percent.clamp(25, 95) as u32,
        listenbrainz_enabled: settings.listenbrainz_enabled,
        listenbrainz_token: settings.listenbrainz_token.clone(),
        listenbrainz_username: settings.listenbrainz_username.clone(),
        listenbrainz_scrobble_percent: settings.listenbrainz_scrobble_percent.clamp(25, 95) as u32,
        ..Default::default()
    };
    shared_runtime().spawn_blocking(move || {
        let (_d, lastfm, listenbrainz) = shared_integrations().update_config(cfg);
        push_android_event(AndroidEventDto::IntegrationStatus {
            lastfm,
            listenbrainz,
        });
    });
}

fn apply_settings_to_controller(settings: &CoreSettings) {
    let quality = AudioQuality::from_str_key(&settings.audio_quality);
    let sound_check = settings.sound_check;
    let use_listening_history = settings.use_listening_history;
    let song_cache_enabled = settings.song_cache_enabled;
    let song_cache_max_bytes = settings.song_cache_max_mb.saturating_mul(1024 * 1024);
    RESTRICT_MUSIC_VIDEOS.store(
        settings.restrictions_restrict_music_videos,
        Ordering::Release,
    );
    let crossfade = CrossfadeConfig {
        mode: match settings.crossfade_mode.as_str() {
            "off" => CrossfadeMode::Off,
            "manual" => CrossfadeMode::Manual,
            _ => CrossfadeMode::Automatic,
        },
        manual_duration_ms: (settings.crossfade_duration_sec.clamp(1, 12) as u64) * 1000,
        gapless: settings.gapless_playback,
    };
    let mut bands = [0.0f32; EQ_BAND_COUNT];
    for (dst, src) in bands.iter_mut().zip(settings.eq_bands.iter()) {
        *dst = (*src as f32).clamp(-12.0, 12.0);
    }
    let eq_cfg = MuseicEqConfig {
        enabled: settings.eq_enabled,
        preset: settings.eq_preset.clone(),
        bands_db: bands,
        preamp_db: settings.eq_preamp_db as f32,
        spatializer: settings.eq_spatializer as f32,
        bass_boost: settings.eq_bass_boost as f32,
        clarity: settings.eq_clarity as f32,
        auto_preamp: settings.eq_auto_preamp,
        limiter_enabled: settings.eq_limiter_enabled,
        limiter_ceiling_db: settings.eq_limiter_ceiling_db as f32,
        band_q: settings.eq_band_q as f32,
        balance: settings.eq_balance as f32,
        mono_downmix: settings.eq_mono_downmix,
        subsonic_hpf_hz: settings.eq_subsonic_hpf_hz as f32,
        crossfeed: settings.eq_crossfeed as f32,
        bass_freq_hz: settings.eq_bass_freq_hz as f32,
        clarity_freq_hz: settings.eq_clarity_freq_hz as f32,
    };
    sync_integrations_from_settings(settings);
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        ctrl.set_audio_quality(quality).await;
        ctrl.set_sound_check_enabled(sound_check);
        ctrl.set_listening_history_enabled(use_listening_history);
        ctrl.set_song_cache_config(song_cache_enabled, song_cache_max_bytes);
        ctrl.set_crossfade_config(crossfade).await;
        ctrl.set_eq_config(eq_cfg);
    });
}

#[derive(Default)]
struct SettingsPatch {
    audio_quality: Option<String>,
    sound_check: Option<bool>,
    gapless_playback: Option<bool>,
    crossfade_mode: Option<String>,
    crossfade_duration_sec: Option<i32>,
    lyrics_external_enabled: Option<bool>,
    lyrics_offline_romanization: Option<bool>,
    color_mode: Option<String>,
    accent_preset: Option<String>,
    increased_contrast: Option<bool>,
    reduced_motion: Option<bool>,
    download_audio_quality: Option<String>,
    download_dolby_atmos: Option<bool>,
    app_language: Option<String>,
    storefront: Option<String>,
    eq_enabled: Option<bool>,
    eq_preset: Option<String>,
    eq_bands: Option<Vec<f64>>,
    eq_preamp_db: Option<f64>,
    eq_bass_boost: Option<f64>,
    eq_clarity: Option<f64>,
    eq_spatializer: Option<f64>,
    eq_mono_downmix: Option<bool>,
    eq_auto_preamp: Option<bool>,
    eq_limiter_enabled: Option<bool>,
    eq_limiter_ceiling_db: Option<f64>,
    eq_band_q: Option<f64>,
    eq_balance: Option<f64>,
    eq_subsonic_hpf_hz: Option<f64>,
    eq_crossfeed: Option<f64>,
    eq_bass_freq_hz: Option<f64>,
    eq_clarity_freq_hz: Option<f64>,
    use_listening_history: Option<bool>,
    animated_art: Option<bool>,
    lyrics_blur_inactive: Option<bool>,
    lyrics_font_size: Option<i32>,
    lyrics_prefer_external: Option<bool>,
    lyrics_preferred_provider: Option<String>,
    lyrics_provider_order: Option<String>,
    lyrics_cache_strategy: Option<String>,
    listenbrainz_enabled: Option<bool>,
    listenbrainz_token: Option<String>,
    listenbrainz_username: Option<String>,
    listenbrainz_scrobble_percent: Option<i32>,
    lastfm_enabled: Option<bool>,
    lastfm_api_key: Option<String>,
    lastfm_api_secret: Option<String>,
    lastfm_session_key: Option<String>,
    lastfm_username: Option<String>,
    lastfm_scrobble_percent: Option<i32>,
    song_cache_enabled: Option<bool>,
    song_cache_max_mb: Option<u64>,
    lyrics_show_translation: Option<bool>,
    lyrics_show_transliteration: Option<bool>,
    restrictions_restrict_music_videos: Option<bool>,
    startup_route: Option<String>,
    notify_artists_and_shows: Option<bool>,
    notify_friends: Option<bool>,
    lyrics_relax_scroll: Option<bool>,
    lyrics_larger_text_mode: Option<String>,
    lyrics_compact_pronunciation: Option<bool>,
    lyrics_pronounce_latin_words: Option<bool>,
    albums_sort_key: Option<String>,
    albums_sort_asc: Option<bool>,
    restrictions_movies_rating: Option<String>,
    restrictions_tv_rating: Option<String>,
    allow_explicit_content: Option<bool>,
    sing_backend: Option<String>,
    sing_model: Option<String>,
    lyrics_translation_provider: Option<String>,
    lyrics_romanization_provider: Option<String>,
    lyrics_transliteration_target_script: Option<String>,
    lyrics_override_translate_target: Option<bool>,
    lyrics_custom_translate_target: Option<String>,
    lyrics_custom_kpoe_url: Option<String>,
    lyrics_gemini_api_key: Option<String>,
    lyrics_gemini_model: Option<String>,
    lyrics_open_router_api_key: Option<String>,
    lyrics_open_router_model: Option<String>,
    lyrics_deepl_api_key: Option<String>,
    library_visible_sections: Option<Vec<String>>,
    library_section_order: Option<Vec<String>>,
    cast_tv_visuals: Option<bool>,
    cast_tv_preset: Option<String>,
    cast_tv_bitrate_kbps: Option<i32>,
    video_cc_language: Option<String>,
    dolby_passthrough: Option<bool>,
    cast_local_screen: Option<bool>,
    wrapper_enabled: Option<bool>,
    wrapper_url: Option<String>,
    lyrics_source_order: Option<String>,
    lyrics_prefer_unison_video: Option<bool>,
    lyrics_gemini_romanization_model: Option<String>,
    lyrics_override_gemini_prompt: Option<bool>,
    lyrics_custom_gemini_prompt: Option<String>,
    lyrics_override_gemini_romanize_prompt: Option<bool>,
    lyrics_custom_gemini_romanize_prompt: Option<String>,
}

fn update_settings(patch: SettingsPatch) {
    let mut locale_changed = false;
    let reload_lyrics = patch.lyrics_preferred_provider.is_some()
        || patch.lyrics_provider_order.is_some()
        || patch.lyrics_external_enabled.is_some()
        || patch.lyrics_prefer_external.is_some()
        || patch.lyrics_source_order.is_some()
        || patch.lyrics_custom_kpoe_url.is_some()
        || patch.lyrics_prefer_unison_video.is_some();
    let show_tr_enabled = patch.lyrics_show_translation == Some(true);
    let show_tl_enabled = patch.lyrics_show_transliteration == Some(true);
    let offline_rom_enabled = patch.lyrics_offline_romanization == Some(true);
    let offline_rom_disabled = patch.lyrics_offline_romanization == Some(false);
    let snapshot = {
        let mut guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        if let Some(q) = patch.audio_quality {
            guard.audio_quality = q;
        }
        if let Some(v) = patch.sound_check {
            guard.sound_check = v;
        }
        if let Some(v) = patch.gapless_playback {
            guard.gapless_playback = v;
        }
        if let Some(v) = patch.crossfade_mode {
            guard.crossfade_mode = v;
        }
        if let Some(v) = patch.crossfade_duration_sec {
            guard.crossfade_duration_sec = v;
        }
        if let Some(v) = patch.lyrics_external_enabled {
            guard.lyrics_external_enabled = v;
        }
        if let Some(v) = patch.lyrics_offline_romanization {
            guard.lyrics_offline_romanization = v;
        }
        if let Some(v) = patch.color_mode {
            guard.color_mode = v;
        }
        if let Some(v) = patch.accent_preset {
            guard.accent_preset = v;
        }
        if let Some(v) = patch.increased_contrast {
            guard.increased_contrast = v;
        }
        if let Some(v) = patch.reduced_motion {
            guard.reduced_motion = v;
        }
        if let Some(v) = patch.download_audio_quality {
            guard.download_audio_quality = v;
        }
        if let Some(v) = patch.download_dolby_atmos {
            guard.download_dolby_atmos = v;
        }
        if let Some(v) = patch.app_language {
            let trimmed = v.trim();
            let target = if trimmed.is_empty() || trimmed.eq_ignore_ascii_case("auto") {
                detect_system_locale()
            } else {
                trimmed.to_owned()
            };
            let (sf, _) = current_locale();
            set_shared_locale(&sf, &target);
            guard.app_language = v;
            locale_changed = true;
        }
        if let Some(sf) = patch.storefront {
            let clean = sf.trim().to_ascii_lowercase();
            if !clean.is_empty() {
                set_shared_storefront(&clean);
                guard.auth_storefront = clean;
                locale_changed = true;
            }
        }
        if let Some(v) = patch.eq_enabled {
            guard.eq_enabled = v;
        }
        if let Some(v) = patch.eq_preset {
            guard.eq_preset = v;
        }
        if let Some(v) = patch.eq_bands {
            guard.eq_bands = v;
        }
        if let Some(v) = patch.eq_preamp_db {
            guard.eq_preamp_db = v;
        }
        if let Some(v) = patch.eq_bass_boost {
            guard.eq_bass_boost = v;
        }
        if let Some(v) = patch.eq_clarity {
            guard.eq_clarity = v;
        }
        if let Some(v) = patch.eq_spatializer {
            guard.eq_spatializer = v;
        }
        if let Some(v) = patch.eq_mono_downmix {
            guard.eq_mono_downmix = v;
        }
        if let Some(v) = patch.eq_auto_preamp {
            guard.eq_auto_preamp = v;
        }
        if let Some(v) = patch.eq_limiter_enabled {
            guard.eq_limiter_enabled = v;
        }
        if let Some(v) = patch.eq_limiter_ceiling_db {
            guard.eq_limiter_ceiling_db = v;
        }
        if let Some(v) = patch.eq_band_q {
            guard.eq_band_q = v;
        }
        if let Some(v) = patch.eq_balance {
            guard.eq_balance = v;
        }
        if let Some(v) = patch.eq_subsonic_hpf_hz {
            guard.eq_subsonic_hpf_hz = v;
        }
        if let Some(v) = patch.eq_crossfeed {
            guard.eq_crossfeed = v;
        }
        if let Some(v) = patch.eq_bass_freq_hz {
            guard.eq_bass_freq_hz = v;
        }
        if let Some(v) = patch.eq_clarity_freq_hz {
            guard.eq_clarity_freq_hz = v;
        }
        if let Some(v) = patch.use_listening_history {
            guard.use_listening_history = v;
        }
        if let Some(v) = patch.animated_art {
            guard.animated_art = v;
        }
        if let Some(v) = patch.lyrics_blur_inactive {
            guard.lyrics_blur_inactive = v;
        }
        if let Some(v) = patch.lyrics_font_size {
            guard.lyrics_font_size = v;
        }
        if let Some(v) = patch.lyrics_prefer_external {
            guard.lyrics_prefer_external = v;
        }
        if let Some(v) = patch.lyrics_preferred_provider {
            guard.lyrics_preferred_provider = v;
        }
        if let Some(v) = patch.lyrics_provider_order {
            guard.lyrics_provider_order = v;
        }
        if let Some(v) = patch.lyrics_cache_strategy {
            guard.lyrics_cache_strategy = v;
        }
        if let Some(v) = patch.listenbrainz_enabled {
            guard.listenbrainz_enabled = v;
        }
        if let Some(v) = patch.listenbrainz_token {
            guard.listenbrainz_token = v;
        }
        if let Some(v) = patch.listenbrainz_username {
            guard.listenbrainz_username = v;
        }
        if let Some(v) = patch.listenbrainz_scrobble_percent {
            guard.listenbrainz_scrobble_percent = v;
        }
        if let Some(v) = patch.lastfm_enabled {
            guard.lastfm_enabled = v;
        }
        if let Some(v) = patch.lastfm_api_key {
            guard.lastfm_api_key = v;
        }
        if let Some(v) = patch.lastfm_api_secret {
            guard.lastfm_api_secret = v;
        }
        if let Some(v) = patch.lastfm_session_key {
            guard.lastfm_session_key = v;
        }
        if let Some(v) = patch.lastfm_username {
            guard.lastfm_username = v;
        }
        if let Some(v) = patch.lastfm_scrobble_percent {
            guard.lastfm_scrobble_percent = v;
        }
        if let Some(v) = patch.song_cache_enabled {
            guard.song_cache_enabled = v;
        }
        if let Some(v) = patch.song_cache_max_mb {
            guard.song_cache_max_mb = v;
        }
        if let Some(v) = patch.lyrics_show_translation {
            guard.lyrics_show_translation = v;
        }
        if let Some(v) = patch.lyrics_show_transliteration {
            guard.lyrics_show_transliteration = v;
        }
        if let Some(v) = patch.restrictions_restrict_music_videos {
            guard.restrictions_restrict_music_videos = v;
        }
        if let Some(v) = patch.startup_route {
            guard.startup_route = v;
        }
        let mut notif_changed = false;
        if let Some(v) = patch.notify_artists_and_shows
            && guard.notify_artists_and_shows != v
        {
            guard.notify_artists_and_shows = v;
            notif_changed = true;
        }
        if let Some(v) = patch.notify_friends
            && guard.notify_friends != v
        {
            guard.notify_friends = v;
            notif_changed = true;
        }
        if let Some(v) = patch.lyrics_relax_scroll {
            guard.lyrics_relax_scroll = v;
        }
        if let Some(v) = patch.lyrics_larger_text_mode {
            guard.lyrics_larger_text_mode = v;
        }
        if let Some(v) = patch.lyrics_compact_pronunciation {
            guard.lyrics_compact_pronunciation = v;
        }
        if let Some(v) = patch.lyrics_pronounce_latin_words {
            guard.lyrics_pronounce_latin_words = v;
        }
        if let Some(v) = patch.albums_sort_key {
            guard.albums_sort_key = v;
        }
        if let Some(v) = patch.albums_sort_asc {
            guard.albums_sort_asc = v;
        }
        if let Some(v) = patch.restrictions_movies_rating {
            guard.restrictions_movies_rating = v;
        }
        if let Some(v) = patch.restrictions_tv_rating {
            guard.restrictions_tv_rating = v;
        }
        if let Some(v) = patch.allow_explicit_content {
            shared_controller().set_allow_explicit_content(v);
        }
        if let Some(v) = patch.sing_backend {
            let mode = amuseic_playback::SingBackendMode::from_str_key(&v);
            shared_hls_backend().set_sing_backend_mode(mode);
            guard.sing_backend = v;
        }
        if let Some(v) = patch.sing_model {
            let kind = amuseic_playback::SingModelKind::from_str_key(&v);
            shared_hls_backend().set_sing_model_kind(kind);
            guard.sing_model = kind.as_str_key().to_owned();
        }
        if let Some(v) = patch.lyrics_translation_provider {
            guard.lyrics_translation_provider = v;
        }
        if let Some(v) = patch.lyrics_romanization_provider {
            guard.lyrics_romanization_provider = v;
        }
        if let Some(v) = patch.lyrics_transliteration_target_script {
            guard.lyrics_transliteration_target_script = v;
        }
        if let Some(v) = patch.lyrics_override_translate_target {
            guard.lyrics_override_translate_target = v;
        }
        if let Some(v) = patch.lyrics_custom_translate_target {
            guard.lyrics_custom_translate_target = v;
        }
        if let Some(v) = patch.lyrics_custom_kpoe_url {
            guard.lyrics_custom_kpoe_url = v;
        }
        if let Some(v) = patch.lyrics_gemini_api_key {
            guard.lyrics_gemini_api_key = v;
        }
        if let Some(v) = patch.lyrics_gemini_model {
            guard.lyrics_gemini_model = v;
        }
        if let Some(v) = patch.lyrics_open_router_api_key {
            guard.lyrics_open_router_api_key = v;
        }
        if let Some(v) = patch.lyrics_open_router_model {
            guard.lyrics_open_router_model = v;
        }
        if let Some(v) = patch.lyrics_deepl_api_key {
            guard.lyrics_deepl_api_key = v;
        }
        if let Some(v) = patch.library_visible_sections {
            guard.library_visible_sections = v;
        }
        if let Some(v) = patch.library_section_order {
            guard.library_section_order = v;
        }
        if let Some(v) = patch.cast_tv_visuals {
            guard.cast_tv_visuals = v;
            amuseic_engine::state::shared_cast_manager().set_tv_visuals_enabled(v);
        }
        let mut tv_video_changed = false;
        if let Some(v) = patch.cast_tv_preset {
            guard.cast_tv_preset = v;
            tv_video_changed = true;
        }
        if let Some(v) = patch.cast_tv_bitrate_kbps {
            guard.cast_tv_bitrate_kbps = v;
            tv_video_changed = true;
        }
        if tv_video_changed {
            let (w, h, fps) = match guard.cast_tv_preset.as_str() {
                "720p30" => (1280, 720, 30),
                "720p60" => (1280, 720, 60),
                "1080p30" => (1920, 1080, 30),
                _ => (1920, 1080, 60),
            };
            amuseic_engine::state::shared_cast_manager().set_tv_video_config(
                w,
                h,
                fps,
                guard.cast_tv_bitrate_kbps.clamp(2500, 16000) as u32,
            );
        }
        if let Some(v) = patch.video_cc_language {
            guard.video_cc_language = v;
        }
        if let Some(v) = patch.dolby_passthrough {
            guard.dolby_passthrough = v;
        }
        if let Some(v) = patch.cast_local_screen {
            guard.cast_local_screen = v;
        }
        if let Some(v) = patch.wrapper_enabled {
            guard.wrapper_enabled = Some(v);
        }
        if let Some(v) = patch.wrapper_url {
            guard.wrapper_url = v;
        }
        if let Some(v) = patch.lyrics_source_order {
            guard.lyrics_source_order = v;
        }
        if let Some(v) = patch.lyrics_prefer_unison_video {
            guard.lyrics_prefer_unison_video = v;
        }
        if let Some(v) = patch.lyrics_gemini_romanization_model {
            guard.lyrics_gemini_romanization_model = v;
        }
        if let Some(v) = patch.lyrics_override_gemini_prompt {
            guard.lyrics_override_gemini_prompt = v;
        }
        if let Some(v) = patch.lyrics_custom_gemini_prompt {
            guard.lyrics_custom_gemini_prompt = v;
        }
        if let Some(v) = patch.lyrics_override_gemini_romanize_prompt {
            guard.lyrics_override_gemini_romanize_prompt = v;
        }
        if let Some(v) = patch.lyrics_custom_gemini_romanize_prompt {
            guard.lyrics_custom_gemini_romanize_prompt = v;
        }
        guard.validate(None);
        if let Some(path) = settings_file_path() {
            let _ = guard.save_to_path(&path);
        }
        if notif_changed {
            let artists_and_shows = guard.notify_artists_and_shows;
            let friends = guard.notify_friends;
            let client = Arc::clone(shared_client());
            let (_, lang) = current_locale();
            shared_runtime().spawn(async move {
                let _ = amuseic_api::extended_endpoints::update_notification_settings(
                    &client,
                    &lang,
                    artists_and_shows,
                    friends,
                )
                .await;
            });
        }
        guard.clone()
    };
    if locale_changed {
        let (sf, lang) = current_locale();
        push_android_event(AndroidEventDto::LocaleChanged {
            storefront: sf.clone(),
            language: lang.clone(),
        });
        let client = Arc::clone(shared_client());
        let ctrl = Arc::clone(shared_controller());
        shared_runtime().spawn(async move {
            client.clear_cache().await;
            ctrl.set_locale(&sf, &lang).await;
        });
    }
    apply_settings_to_controller(&snapshot);
    emit_settings_state(&snapshot);
    if offline_rom_enabled {
        let cfg = current_lyrics_config(&snapshot);
        if prefers_offline_romanization(&cfg) {
            let updated = {
                let mut guard = current_lyrics_store()
                    .lock()
                    .unwrap_or_else(|e| e.into_inner());
                guard.as_mut().and_then(|st| {
                    apply_offline_romanization_to_parsed(&mut st.parsed)
                        .then(|| (st.song_id.clone(), st.provider.clone(), st.parsed.clone()))
                })
            };
            if let Some((sid, prov, parsed)) = updated {
                emit_parsed_lyrics(sid, prov, parsed);
            }
        }
    }
    let current_song_info = {
        let guard = current_lyrics_store()
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        guard.as_ref().map(|st| {
            let cfg = current_lyrics_config(&snapshot);
            (
                st.song_id.clone(),
                !st.parsed.lines.is_empty(),
                st.parsed.has_translations,
                needs_transliteration_fetch(&st.parsed, &cfg),
            )
        })
    };
    if let Some((song_id, has_lines, has_tr, needs_tl)) = current_song_info {
        if reload_lyrics || locale_changed || offline_rom_disabled {
            spawn_load_lyrics(song_id);
        } else if has_lines && snapshot.lyrics_offline_romanization {
            if snapshot.lyrics_show_translation
                && (show_tr_enabled || offline_rom_enabled)
                && (!has_tr || snapshot.lyrics_override_translate_target)
            {
                spawn_request_translation(false);
            }
            if snapshot.lyrics_show_transliteration
                && (show_tl_enabled || offline_rom_enabled)
                && needs_tl
            {
                spawn_request_transliteration(false);
            }
        }
    }
}

fn push_android_event(dto: AndroidEventDto) {
    let mut q = event_queue().lock().unwrap_or_else(|e| e.into_inner());
    if matches!(dto, AndroidEventDto::PositionTick { .. })
        && let Some(pos) = q
            .iter()
            .rposition(|e| matches!(e, AndroidEventDto::PositionTick { .. }))
    {
        q[pos] = dto;
        return;
    }
    if q.len() >= MAX_BUFFERED_EVENTS {
        q.pop_front();
    }
    q.push_back(dto);
}

#[allow(clippy::too_many_arguments)]
fn emit_auth_state(
    busy: bool,
    needs_2fa: bool,
    authenticated: bool,
    error: String,
    summary: Option<amuseic_core::models::AccountSummary>,
    storefront: String,
    language: String,
) {
    let (display_name, handle, avatar_url, has_subscription) = match summary {
        Some(s) => (
            s.display_name,
            s.handle,
            s.avatar_url,
            s.subscription_active,
        ),
        None => (String::new(), String::new(), String::new(), false),
    };
    push_android_event(AndroidEventDto::AuthState {
        busy,
        needs_2fa,
        authenticated,
        error,
        display_name,
        handle,
        avatar_url,
        has_subscription,
        storefront,
        language,
    });
}

fn start_event_pump() {
    static STARTED: AtomicBool = AtomicBool::new(false);
    if STARTED.swap(true, Ordering::AcqRel) {
        return;
    }
    let mut rx = amuseic_engine::subscribe_events();
    shared_runtime().spawn(async move {
        loop {
            match rx.recv().await {
                Ok(event) => {
                    if let Some(dto) = AndroidEventDto::from_engine_event(event) {
                        push_android_event(dto);
                    }
                }
                Err(RecvError::Lagged(_)) => continue,
                Err(RecvError::Closed) => break,
            }
        }
    });
}

fn spawn_track_metadata_hydration(track_id: String, track_kind: String, album_id: String) {
    if track_id.is_empty() || track_id.starts_with("daap.") {
        return;
    }
    let tid_fav = track_id.clone();
    let tkind_fav = track_kind.clone();
    let local_fav = shared_library_store()
        .song(&track_id)
        .map(|song| song.is_favorited);
    if let Some(fav) = local_fav {
        push_android_event(AndroidEventDto::TrackFavoriteState {
            track_id: tid_fav,
            is_favorited: fav,
        });
    } else {
        shared_runtime().spawn(async move {
            let client = Arc::clone(shared_client());
            let (sf, lang) = current_locale();
            let fav = endpoints::fetch_item_rating(&client, &sf, &lang, &tkind_fav, &tid_fav).await
                == Some(1);
            push_android_event(AndroidEventDto::TrackFavoriteState {
                track_id: tid_fav,
                is_favorited: fav,
            });
        });
    }

    shared_runtime().spawn(async move {
        let client = Arc::clone(shared_client());
        let (sf, lang) = current_locale();
        let (sq_url, tall_url, hero_url) = endpoints::fetch_track_editorial_media(
            &client,
            &sf,
            &lang,
            &track_id,
            &album_id,
            &track_kind,
        )
        .await;
        if !sq_url.is_empty() || !tall_url.is_empty() || !hero_url.is_empty() {
            let rt_handle = shared_runtime().handle();
            let cached_sq = if sq_url.is_empty() {
                String::new()
            } else {
                animated_artwork_cache::cached_url(&sq_url, 720, rt_handle)
            };
            let cached_tall = if tall_url.is_empty() {
                String::new()
            } else {
                animated_artwork_cache::cached_url(&tall_url, 720, rt_handle)
            };
            push_android_event(AndroidEventDto::TrackEditorialMedia {
                track_id,
                square_video_url: cached_sq,
                tall_video_url: cached_tall,
                hero_artwork_url: hero_url,
            });
        }
    });
}

fn emit_current_playback_snapshot() {
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        let snap = ctrl.snapshot().await;
        if snap.has_track {
            let tid = snap.track_id.clone();
            let kind = snap.track_kind.clone();
            let album_id = snap.track_album_id.clone();
            push_android_event(AndroidEventDto::PlaybackSnapshot {
                snapshot: Box::new(snap),
            });
            if !tid.is_empty() {
                spawn_load_lyrics(tid.clone());
                spawn_track_metadata_hydration(tid, kind, album_id);
            }
        }
    });
}

fn start_playback_pump() {
    static STARTED: AtomicBool = AtomicBool::new(false);
    if STARTED.swap(true, Ordering::AcqRel) {
        emit_current_playback_snapshot();
        return;
    }
    let persist_notify = Arc::new(tokio::sync::Notify::new());
    let persist_notify_snap = Arc::clone(&persist_notify);
    let persist_notify_tick = Arc::clone(&persist_notify);
    let ctrl_persist = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        loop {
            persist_notify.notified().await;
            let state = ctrl_persist.export_persisted_state().await;
            let _ = tokio::task::spawn_blocking(move || {
                save_persisted_playback_state(&state);
            })
            .await;
        }
    });

    let ctrl_snap = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        let mut last_track_id = String::new();
        if let Some(saved) = load_persisted_playback_state() {
            ctrl_snap.restore_persisted_state(saved).await;
            let restored_snap = ctrl_snap.snapshot().await;
            if restored_snap.has_track {
                let restored_tid = restored_snap.track_id.clone();
                let restored_kind = restored_snap.track_kind.clone();
                let restored_album_id = restored_snap.track_album_id.clone();
                push_android_event(AndroidEventDto::PlaybackSnapshot {
                    snapshot: Box::new(restored_snap),
                });
                if !restored_tid.is_empty() {
                    last_track_id = restored_tid.clone();
                    spawn_load_lyrics(restored_tid.clone());
                    spawn_track_metadata_hydration(restored_tid, restored_kind, restored_album_id);
                }
            }
        }
        let mut snap_rx = ctrl_snap.subscribe_snapshots();
        loop {
            match snap_rx.recv().await {
                Ok(snap) => {
                    let (sf, _) = current_locale();
                    let track_snap = TrackSnapshot {
                        has_track: snap.has_track,
                        is_playing: snap.is_playing,
                        track_id: snap.track_id.clone(),
                        title: snap.track_title.clone(),
                        artist: snap.track_artist.clone(),
                        album: snap.track_album.clone(),
                        artwork_url: snap.track_artwork_url.clone(),
                        position_ms: snap.position_ms,
                        duration_ms: snap.duration_ms,
                        storefront: sf,
                    };
                    shared_runtime().spawn(async move {
                        let (_d, l_st, lb_st) =
                            shared_integrations().on_playback_tick(track_snap).await;
                        if l_st.is_some() || lb_st.is_some() {
                            push_android_event(AndroidEventDto::IntegrationStatus {
                                lastfm: l_st.unwrap_or_default(),
                                listenbrainz: lb_st.unwrap_or_default(),
                            });
                        }
                    });
                    let track_changed = !snap.track_id.is_empty() && snap.track_id != last_track_id;
                    let next_tid = if track_changed {
                        snap.track_id.clone()
                    } else {
                        String::new()
                    };
                    let next_kind = if track_changed {
                        snap.track_kind.clone()
                    } else {
                        String::new()
                    };
                    let next_album_id = if track_changed {
                        snap.track_album_id.clone()
                    } else {
                        String::new()
                    };
                    let cast_snap = if amuseic_engine::state::shared_cast_manager().is_active() {
                        Some(snap.clone())
                    } else {
                        None
                    };
                    push_android_event(AndroidEventDto::PlaybackSnapshot {
                        snapshot: Box::new(snap),
                    });
                    if let Some(cs) = cast_snap {
                        shared_runtime().spawn(async move {
                            let cast = Arc::clone(amuseic_engine::state::shared_cast_manager());
                            if track_changed {
                                let (meta, direct_source, sing_on) =
                                    amuseic_engine::player::resolve_cast_inputs(&cs);
                                cast.update_track(meta, direct_source, sing_on, cs.position_ms)
                                    .await;
                            }
                            cast.set_playing(cs.is_playing).await;
                        });
                    }
                    if track_changed {
                        last_track_id = next_tid.clone();
                        spawn_load_lyrics(next_tid.clone());
                        spawn_track_metadata_hydration(next_tid, next_kind, next_album_id);
                    }
                    persist_notify_snap.notify_one();
                }
                Err(RecvError::Lagged(_)) => continue,
                Err(RecvError::Closed) => break,
            }
        }
    });

    let mut tick_rx = shared_controller().subscribe_position_ticks();
    shared_runtime().spawn(async move {
        let mut last_persisted = std::time::Instant::now();
        loop {
            match tick_rx.recv().await {
                Ok(tick) => {
                    let tid_scrobble = tick.track_id.clone();
                    let pos_scrobble = tick.position_ms;
                    let dur_scrobble = tick.duration_ms;
                    shared_runtime().spawn(async move {
                        let (l_st, lb_st) = shared_integrations()
                            .on_position_tick(&tid_scrobble, pos_scrobble, dur_scrobble)
                            .await;
                        if l_st.is_some() || lb_st.is_some() {
                            push_android_event(AndroidEventDto::IntegrationStatus {
                                lastfm: l_st.unwrap_or_default(),
                                listenbrainz: lb_st.unwrap_or_default(),
                            });
                        }
                    });
                    push_android_event(AndroidEventDto::PositionTick {
                        position_ms: tick.position_ms,
                        duration_ms: tick.duration_ms,
                        progress: tick.progress,
                        track_id: tick.track_id,
                    });
                    if last_persisted.elapsed() >= std::time::Duration::from_secs(5) {
                        last_persisted = std::time::Instant::now();
                        persist_notify_tick.notify_one();
                    }
                }
                Err(RecvError::Lagged(_)) => continue,
                Err(RecvError::Closed) => break,
            }
        }
    });
}

fn spawn_play_tracks(
    mut tracks: Vec<TrackItem>,
    start_index: usize,
    shuffled: bool,
    context_title: Option<String>,
) {
    if RESTRICT_MUSIC_VIDEOS.load(Ordering::Acquire) {
        let had_any = !tracks.is_empty();
        tracks.retain(|t| !is_music_video_track(t));
        if had_any && tracks.is_empty() {
            emit_action_result(
                "playTracks",
                String::new(),
                false,
                "Music videos are restricted in Content Restrictions.".to_owned(),
            );
            return;
        }
    }
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        if let Err(err) = ctrl
            .play_tracks_with_context(tracks, start_index, shuffled, None, context_title)
            .await
        {
            push_android_event(AndroidEventDto::Log {
                level: "error",
                scope: "playback".to_owned(),
                message: err.to_string(),
            });
        }
    });
}

fn spawn_play_queue_index(index: usize) {
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        if let Err(err) = ctrl.play_queue_index(index).await {
            push_android_event(AndroidEventDto::Log {
                level: "error",
                scope: "playback".to_owned(),
                message: err.to_string(),
            });
        }
    });
}

fn spawn_play_next(tracks: Vec<TrackItem>) {
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        ctrl.play_next_tracks(tracks, false).await;
    });
}

fn spawn_play_later(tracks: Vec<TrackItem>) {
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        ctrl.play_later_tracks(tracks).await;
    });
}

fn emit_action_result(action: &str, id: String, ok: bool, message: String) {
    push_android_event(AndroidEventDto::ActionResult {
        action: action.to_owned(),
        id,
        ok,
        message,
    });
}

fn spawn_set_favorite(kind: String, id: String, favorited: bool) {
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    let liked_state = if favorited { 2i64 } else { 1i64 };
    let revert_state = if favorited { 1i64 } else { 2i64 };
    shared_library_store().set_item_liked_state_locally(&kind, &id, liked_state, &lang);
    push_android_event(AndroidEventDto::TrackFavoriteState {
        track_id: id.clone(),
        is_favorited: favorited,
    });
    shared_runtime().spawn(async move {
        match endpoints::set_favorite(&client, &lang, &kind, &id, favorited).await {
            Ok(()) => {
                spawn_library_sync_after_change();
                emit_action_result("setFavorite", id, true, String::new());
            }
            Err(err) => {
                shared_library_store().set_item_liked_state_locally(
                    &kind,
                    &id,
                    revert_state,
                    &lang,
                );
                push_android_event(AndroidEventDto::TrackFavoriteState {
                    track_id: id.clone(),
                    is_favorited: !favorited,
                });
                emit_action_result("setFavorite", id, false, err.to_string());
            }
        }
    });
}

fn spawn_add_to_library(kind: String, id: String) {
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match endpoints::add_to_library(&client, &lang, &kind, &id).await {
            Ok(()) => {
                spawn_library_sync_after_change();
                emit_action_result("addToLibrary", id, true, "Added to Library".to_owned());
            }
            Err(err) => emit_action_result("addToLibrary", id, false, err.to_string()),
        }
    });
}

fn spawn_create_playlist(name: String, description: String, is_public: bool) {
    let trimmed = name.trim().to_owned();
    if trimmed.is_empty() {
        emit_action_result(
            "createPlaylist",
            String::new(),
            false,
            "Playlist name is required".to_owned(),
        );
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match endpoints::create_playlist(&client, &lang, &trimmed, description.trim(), is_public)
            .await
        {
            Ok(_) => {
                spawn_library_sync_after_change();
                emit_action_result(
                    "createPlaylist",
                    String::new(),
                    true,
                    format!("Created \"{trimmed}\""),
                );
            }
            Err(err) => emit_action_result("createPlaylist", String::new(), false, err.to_string()),
        }
    });
}

fn spawn_add_to_playlist(playlist_id: String, track_id: String, track_kind: String) {
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    let kind = if track_kind.trim().is_empty() {
        "songs".to_owned()
    } else {
        track_kind
    };
    shared_runtime().spawn(async move {
        match endpoints::add_to_playlist(&client, &lang, &playlist_id, &[&track_id], &kind).await {
            Ok(()) => {
                spawn_library_sync_after_change();
                emit_action_result(
                    "addToPlaylist",
                    track_id,
                    true,
                    "Added to playlist".to_owned(),
                );
            }
            Err(err) => emit_action_result("addToPlaylist", track_id, false, err.to_string()),
        }
    });
}

fn spawn_remove_from_library(kind: String, id: String) {
    let client = Arc::clone(shared_client());
    let (sf, lang) = current_locale();
    shared_runtime().spawn(async move {
        match endpoints::delete_from_library(&client, &sf, &lang, &kind, &id).await {
            Ok(()) => {
                spawn_library_sync_after_change();
                emit_action_result(
                    "removeFromLibrary",
                    id,
                    true,
                    "Removed from Library".to_owned(),
                );
            }
            Err(err) => emit_action_result("removeFromLibrary", id, false, err.to_string()),
        }
    });
}

fn resolve_download_quality(settings: &CoreSettings) -> Option<AudioQuality> {
    if settings.download_dolby_atmos {
        return Some(AudioQuality::DolbyAtmos);
    }
    match settings.download_audio_quality.as_str() {
        "alac_hires" => Some(AudioQuality::HiResLossless),
        "alac_lossless" => Some(AudioQuality::Lossless),
        _ => Some(AudioQuality::Aac),
    }
}

fn spawn_load_library_songs_window(offset: usize, sort_key: String, ascending: bool) {
    if !sort_key.trim().is_empty() {
        let mut guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        if guard.songs_sort_key != sort_key || guard.songs_sort_asc != ascending {
            guard.songs_sort_key = sort_key.clone();
            guard.songs_sort_asc = ascending;
            if let Some(path) = settings_file_path() {
                let _ = guard.save_to_path(&path);
            }
        }
    }
    let sort = SongSort::parse(&sort_key, ascending).unwrap_or_default();
    let client = Arc::clone(shared_client());
    let (sf, lang) = current_locale();
    shared_runtime().spawn(async move {
        if let Some((tracks, raw_count)) =
            shared_library_store().songs_window(offset, LIBRARY_SONGS_WINDOW, sort)
        {
            let has_more = raw_count >= LIBRARY_SONGS_WINDOW;
            push_android_event(AndroidEventDto::LibrarySongsWindow {
                offset,
                sort_key,
                ascending,
                tracks,
                has_more,
            });
            return;
        }
        match endpoints::fetch_library_songs_window_for_storefront(
            &client,
            &sf,
            &lang,
            sort.api_param(),
            offset,
            LIBRARY_SONGS_WINDOW,
        )
        .await
        {
            Ok((tracks, raw_count)) => {
                let has_more = raw_count >= LIBRARY_SONGS_WINDOW;
                push_android_event(AndroidEventDto::LibrarySongsWindow {
                    offset,
                    sort_key,
                    ascending,
                    tracks,
                    has_more,
                });
            }
            Err(err) => {
                emit_action_result(
                    "loadLibrarySongsWindow",
                    String::new(),
                    false,
                    err.to_string(),
                );
            }
        }
    });
}

fn spawn_play_container(kind: String, id: String, shuffled: bool) {
    if id.trim().is_empty() {
        return;
    }
    let kind = if kind == "music-video" {
        "music-videos".to_owned()
    } else {
        kind
    };
    let restrict_mv = RESTRICT_MUSIC_VIDEOS.load(Ordering::Acquire);
    if restrict_mv
        && matches!(
            kind.as_str(),
            "music-videos" | "library-music-videos" | "uploaded-videos"
        )
    {
        emit_action_result(
            "playContainer",
            id,
            false,
            "Music videos are restricted in Content Restrictions.".to_owned(),
        );
        return;
    }
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        if kind == "library-music-videos"
            && shared_hls_backend().apple_store().is_signed_in()
            && let Some(mv_page) = shared_library_store().music_videos_page()
            && let Some(found) = mv_page
                .tracks
                .iter()
                .find(|t| t.id == id || (!t.catalog_id.is_empty() && t.catalog_id == id))
        {
            if let Err(err) = ctrl.play_tracks(vec![found.clone()], 0, shuffled, None).await {
                push_android_event(AndroidEventDto::Log {
                    level: "error",
                    scope: "playback".to_owned(),
                    message: err.to_string(),
                });
            }
            return;
        }
        if restrict_mv && !matches!(kind.as_str(), "stations" | "station") {
            let client = Arc::clone(shared_client());
            let (sf, lang) = current_locale();
            if let Ok(mut tracks) =
                endpoints::fetch_container_tracks(&client, &sf, &lang, &kind, &id).await
            {
                let had_any = !tracks.is_empty();
                tracks.retain(|t| !is_music_video_track(t));
                if had_any && tracks.is_empty() {
                    emit_action_result(
                        "playContainer",
                        id,
                        false,
                        "Music videos are restricted in Content Restrictions.".to_owned(),
                    );
                    return;
                }
                if !tracks.is_empty() {
                    if let Err(err) = ctrl.play_tracks(tracks, 0, shuffled, None).await {
                        push_android_event(AndroidEventDto::Log {
                            level: "error",
                            scope: "playback".to_owned(),
                            message: err.to_string(),
                        });
                    }
                    return;
                }
            }
        }
        if let Err(err) = ctrl.play_container(&kind, &id, shuffled).await {
            push_android_event(AndroidEventDto::Log {
                level: "error",
                scope: "playback".to_owned(),
                message: err.to_string(),
            });
        }
    });
}

fn spawn_update_playlist(
    playlist_id: String,
    name: Option<String>,
    description: Option<String>,
    is_public: Option<bool>,
) {
    if playlist_id.trim().is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match extended_endpoints::update_library_playlist(
            &client,
            &lang,
            &playlist_id,
            name.as_deref(),
            description.as_deref(),
            is_public,
        )
        .await
        {
            Ok(_) => {
                spawn_library_sync_after_change();
                emit_action_result(
                    "updatePlaylist",
                    playlist_id,
                    true,
                    "Playlist updated".to_owned(),
                );
            }
            Err(err) => emit_action_result("updatePlaylist", playlist_id, false, err.to_string()),
        }
    });
}

fn spawn_delete_playlist(playlist_id: String) {
    if playlist_id.trim().is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match extended_endpoints::delete_library_playlist(&client, &lang, &playlist_id).await {
            Ok(()) => {
                spawn_library_sync_after_change();
                emit_action_result(
                    "deletePlaylist",
                    playlist_id,
                    true,
                    "Playlist deleted".to_owned(),
                );
            }
            Err(err) => emit_action_result("deletePlaylist", playlist_id, false, err.to_string()),
        }
    });
}

fn spawn_remove_from_playlist(playlist_id: String, track_ids: Vec<String>) {
    if playlist_id.trim().is_empty() || track_ids.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        let refs: Vec<&str> = track_ids.iter().map(String::as_str).collect();
        match extended_endpoints::remove_library_playlist_tracks(
            &client,
            &lang,
            &playlist_id,
            &refs,
        )
        .await
        {
            Ok(()) => {
                spawn_library_sync_after_change();
                emit_action_result(
                    "removeFromPlaylist",
                    playlist_id,
                    true,
                    if refs.len() == 1 {
                        "Removed from playlist".to_owned()
                    } else {
                        format!("Removed {} tracks from playlist", refs.len())
                    },
                );
            }
            Err(err) => {
                emit_action_result("removeFromPlaylist", playlist_id, false, err.to_string())
            }
        }
    });
}

fn spawn_refresh_playlist_suggestions(playlist_id: String, existing_tracks: Vec<TrackItem>) {
    if playlist_id.trim().is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match endpoints::fetch_playlist_suggested_songs_shelf(
            &client,
            &lang,
            &playlist_id,
            &existing_tracks,
        )
        .await
        {
            Ok(shelf) => {
                push_android_event(AndroidEventDto::PlaylistSuggestionsUpdated {
                    playlist_id,
                    shelf,
                });
            }
            Err(err) => {
                emit_action_result(
                    "refreshPlaylistSuggestions",
                    playlist_id,
                    false,
                    err.to_string(),
                );
            }
        }
    });
}

fn spawn_remove_offline_downloads(track_ids: Vec<String>) {
    if track_ids.is_empty() {
        return;
    }
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        let mut removed = 0usize;
        for tid in &track_ids {
            if ctrl.remove_offline_download(tid) {
                removed += 1;
            }
        }
        emit_offline_status();
        emit_action_result(
            "removeOfflineDownloads",
            String::new(),
            true,
            if removed == 1 {
                "Removed 1 download".to_owned()
            } else {
                format!("Removed {removed} downloads")
            },
        );
    });
}

fn spawn_download_tracks(tracks: Vec<TrackItem>) {
    if tracks.is_empty() {
        return;
    }
    let quality = {
        let guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        resolve_download_quality(&guard)
    };
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        let mut ok_count = 0usize;
        let mut last_err = String::new();
        for track in tracks {
            emit_offline_status();
            match ctrl
                .download_track_for_offline_with_quality(track, quality)
                .await
            {
                Ok(_) => ok_count += 1,
                Err(err) => last_err = err.to_string(),
            }
        }
        emit_offline_status();
        if ok_count > 0 {
            emit_action_result(
                "downloadTracks",
                String::new(),
                true,
                if ok_count == 1 {
                    "Downloaded 1 track".to_owned()
                } else {
                    format!("Downloaded {ok_count} tracks")
                },
            );
        } else {
            emit_action_result(
                "downloadTracks",
                String::new(),
                false,
                if last_err.is_empty() {
                    "Download failed".to_owned()
                } else {
                    last_err
                },
            );
        }
    });
}

fn build_youly_payload_json(parsed: &ParsedLyrics) -> String {
    let assembled = from_parsed_lyrics(parsed, parsed.timing == LyricsTiming::Word);
    serde_json::to_string(&assembled).unwrap_or_else(|_| "{}".to_owned())
}

fn current_lyrics_config(guard: &CoreSettings) -> LyricsConfig {
    LyricsConfig {
        lyrics_provider_order: guard.lyrics_provider_order.clone(),
        lyrics_source_order: guard.lyrics_source_order.clone(),
        custom_kpoe_url: guard.lyrics_custom_kpoe_url.clone(),
        prefer_unison_video: guard.lyrics_prefer_unison_video,
        cache_strategy: guard.lyrics_cache_strategy.clone(),
        translation_provider: guard.lyrics_translation_provider.clone(),
        romanization_provider: guard.lyrics_romanization_provider.clone(),
        transliteration_target_script: guard.lyrics_transliteration_target_script.clone(),
        override_translate_target: guard.lyrics_override_translate_target,
        custom_translate_target: guard.lyrics_custom_translate_target.clone(),
        gemini_api_key: guard.lyrics_gemini_api_key.clone(),
        gemini_model: guard.lyrics_gemini_model.clone(),
        gemini_romanization_model: guard.lyrics_gemini_romanization_model.clone(),
        open_router_api_key: guard.lyrics_open_router_api_key.clone(),
        open_router_model: guard.lyrics_open_router_model.clone(),
        deepl_api_key: guard.lyrics_deepl_api_key.clone(),
        override_gemini_prompt: guard.lyrics_override_gemini_prompt,
        custom_gemini_prompt: guard.lyrics_custom_gemini_prompt.clone(),
        override_gemini_romanize_prompt: guard.lyrics_override_gemini_romanize_prompt,
        custom_gemini_romanize_prompt: guard.lyrics_custom_gemini_romanize_prompt.clone(),
    }
}

fn emit_parsed_lyrics(song_id: String, provider: String, parsed: ParsedLyrics) {
    let youly_payload_json = build_youly_payload_json(&parsed);
    let is_synced = parsed.lines.iter().any(|l| l.end_ms > l.begin_ms);
    let has_translations = parsed.has_translations;
    let has_transliterations = parsed.has_transliterations;
    let songwriters = parsed.songwriters;
    let lyrics_source = parsed.source_name.unwrap_or_default();
    let lyrics_source_url = parsed.source_url.unwrap_or_default();
    let lyrics_curator = parsed.curator_name.unwrap_or_default();
    let lyrics_curator_url = parsed.curator_url.unwrap_or_default();
    let lines = parsed
        .lines
        .into_iter()
        .map(|l| LyricLineDto {
            begin_ms: l.begin_ms,
            end_ms: l.end_ms,
            text: l.content,
            align_right: l.align_right,
            words: l
                .words
                .into_iter()
                .map(|w| LyricWordDto {
                    begin_ms: w.begin_ms,
                    end_ms: w.end_ms,
                    content: w.content,
                    has_trailing_whitespace: w.has_trailing_whitespace,
                })
                .collect(),
            translation: l.translation,
            transliteration: l.transliteration_text,
        })
        .collect();
    push_android_event(AndroidEventDto::LyricsData {
        song_id,
        provider,
        lyrics_source,
        lyrics_source_url,
        lyrics_curator,
        lyrics_curator_url,
        is_synced,
        has_translations,
        has_transliterations,
        songwriters,
        lines,
        youly_payload_json,
    });
}

fn spawn_request_translation(force_reload: bool) {
    let snapshot = {
        let guard = current_lyrics_store()
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        guard
            .as_ref()
            .map(|st| (st.song_id.clone(), st.provider.clone(), st.parsed.clone()))
    };
    let Some((song_id, provider, parsed)) = snapshot else {
        return;
    };
    if parsed.lines.is_empty() {
        return;
    }
    let load_gen = LYRICS_LOAD_GEN.load(Ordering::Acquire);
    let (offline_rom, cfg) = {
        let guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        (
            guard.lyrics_offline_romanization,
            current_lyrics_config(&guard),
        )
    };
    if !offline_rom {
        return;
    }
    if !force_reload && parsed.has_translations && !cfg.override_translate_target {
        return;
    }
    shared_runtime().spawn(async move {
        let res = translate_track_lyrics(&parsed, &song_id, &provider, &cfg, force_reload).await;
        if LYRICS_LOAD_GEN.load(Ordering::Acquire) != load_gen {
            return;
        }
        if let Ok(translated) = res {
            let merged_to_emit = {
                let mut guard = current_lyrics_store()
                    .lock()
                    .unwrap_or_else(|e| e.into_inner());
                let Some(st) = guard.as_mut() else {
                    return;
                };
                if st.song_id != song_id {
                    return;
                }
                merge_translation(&mut st.parsed, translated);
                (st.provider.clone(), st.parsed.clone())
            };
            emit_parsed_lyrics(song_id, merged_to_emit.0, merged_to_emit.1);
        }
    });
}

fn spawn_request_transliteration(force_reload: bool) {
    let snapshot = {
        let guard = current_lyrics_store()
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        guard
            .as_ref()
            .map(|st| (st.song_id.clone(), st.provider.clone(), st.parsed.clone()))
    };
    let Some((song_id, provider, parsed)) = snapshot else {
        return;
    };
    if parsed.lines.is_empty() {
        return;
    }
    let load_gen = LYRICS_LOAD_GEN.load(Ordering::Acquire);
    let (offline_rom, cfg) = {
        let guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        (
            guard.lyrics_offline_romanization,
            current_lyrics_config(&guard),
        )
    };
    if !offline_rom {
        return;
    }
    if !force_reload && !needs_transliteration_fetch(&parsed, &cfg) {
        return;
    }
    shared_runtime().spawn(async move {
        let res = romanize_track_lyrics(&parsed, &song_id, &provider, &cfg, force_reload).await;
        if LYRICS_LOAD_GEN.load(Ordering::Acquire) != load_gen {
            return;
        }
        if let Ok(romanized) = res {
            let merged_to_emit = {
                let mut guard = current_lyrics_store()
                    .lock()
                    .unwrap_or_else(|e| e.into_inner());
                let Some(st) = guard.as_mut() else {
                    return;
                };
                if st.song_id != song_id {
                    return;
                }
                merge_transliteration(&mut st.parsed, romanized);
                (st.provider.clone(), st.parsed.clone())
            };
            emit_parsed_lyrics(song_id, merged_to_emit.0, merged_to_emit.1);
        }
    });
}

fn spawn_load_lyrics(song_id: String) {
    spawn_load_lyrics_inner(song_id, None);
}

fn spawn_reload_lyrics_with_provider(song_id: String, provider: String) {
    let trimmed = provider.trim().to_owned();
    let override_mode = if trimmed.is_empty() {
        None
    } else {
        Some(trimmed)
    };
    spawn_load_lyrics_inner(song_id, override_mode);
}

fn spawn_load_lyrics_inner(song_id: String, provider_override: Option<String>) {
    if song_id.trim().is_empty() {
        return;
    }
    let load_gen = LYRICS_LOAD_GEN.fetch_add(1, Ordering::AcqRel) + 1;
    {
        let mut guard = current_lyrics_store()
            .lock()
            .unwrap_or_else(|e| e.into_inner());
        *guard = None;
    }
    let requested_song_id = song_id.clone();
    let (source_mode, external_enabled, prefer_external, offline_romanization, lyrics_config) = {
        let guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        let cfg = current_lyrics_config(&guard);
        let mode = provider_override.unwrap_or_else(|| "auto".to_owned());
        let offline_rom = guard.lyrics_offline_romanization && prefers_offline_romanization(&cfg);
        (
            mode,
            guard.lyrics_external_enabled,
            guard.lyrics_prefer_external,
            offline_rom,
            cfg,
        )
    };
    shared_runtime().spawn(async move {
        let outcome = load_lyrics(LyricsLoadRequest {
            song_id: requested_song_id.clone(),
            source_mode,
            external_enabled,
            prefer_external,
            offline_romanization,
            force_reload: false,
            saved_first: false,
            lyrics_config,
        })
        .await;
        if LYRICS_LOAD_GEN.load(Ordering::Acquire) != load_gen {
            return;
        }
        match outcome {
            LyricsLoadOutcome::Found {
                song_id: _resolved_song_id,
                provider,
                parsed,
            } => {
                {
                    let mut guard = current_lyrics_store()
                        .lock()
                        .unwrap_or_else(|e| e.into_inner());
                    *guard = Some(AndroidLyricsState {
                        song_id: requested_song_id.clone(),
                        provider: provider.clone(),
                        parsed: parsed.clone(),
                    });
                }
                let has_lines = !parsed.lines.is_empty();
                let has_tr = parsed.has_translations;
                let (show_tr, show_tl, offline_rom, cfg) = {
                    let guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
                    (
                        guard.lyrics_show_translation,
                        guard.lyrics_show_transliteration,
                        guard.lyrics_offline_romanization,
                        current_lyrics_config(&guard),
                    )
                };
                let need_tl = has_lines
                    && offline_rom
                    && show_tl
                    && needs_transliteration_fetch(&parsed, &cfg);
                let need_tr = has_lines
                    && offline_rom
                    && show_tr
                    && (!has_tr || cfg.override_translate_target);
                emit_parsed_lyrics(requested_song_id, provider, parsed);
                if need_tr {
                    spawn_request_translation(false);
                }
                if need_tl {
                    spawn_request_transliteration(false);
                }
            }
            LyricsLoadOutcome::NotFound | LyricsLoadOutcome::Error(_) => {
                push_android_event(AndroidEventDto::LyricsData {
                    song_id: requested_song_id,
                    provider: String::new(),
                    lyrics_source: String::new(),
                    lyrics_source_url: String::new(),
                    lyrics_curator: String::new(),
                    lyrics_curator_url: String::new(),
                    is_synced: false,
                    has_translations: false,
                    has_transliterations: false,
                    songwriters: Vec::new(),
                    lines: Vec::new(),
                    youly_payload_json: String::new(),
                });
            }
        }
    });
}

fn restore_local_session_sync() -> bool {
    let saved_storefront = {
        let guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        guard.auth_storefront.trim().to_ascii_lowercase()
    };
    let client = Arc::clone(shared_client());
    let sk = Arc::clone(shared_storekit());
    shared_runtime().block_on(async move {
        let status = sk.authorization_status().await;
        let ut = sk.user_token().await;
        if let Some(tok) = ut.filter(|_| status.is_authorized()) {
            if saved_storefront.is_empty() {
                let sf = sk.storefront_country_code().await;
                set_shared_storefront(&sf);
            }
            client.set_user_token(Some(tok)).await;
            let (eff_sf, eff_lang) = current_locale();
            shared_controller().set_locale(&eff_sf, &eff_lang).await;
            mark_session_boot_ready();
            emit_auth_state(false, false, true, String::new(), None, eff_sf, eff_lang);
            true
        } else {
            mark_session_boot_ready();
            let (eff_sf, eff_lang) = current_locale();
            emit_auth_state(false, false, false, String::new(), None, eff_sf, eff_lang);
            false
        }
    })
}

fn spawn_session_restore(was_authorized: bool) {
    let client = Arc::clone(shared_client());
    let sk = Arc::clone(shared_storekit());
    shared_runtime().spawn(async move {
        if was_authorized {
            spawn_library_sync(false);
        }
        let Ok(dev) = client.developer_token(false).await else {
            return;
        };
        if dev.trim().is_empty() {
            return;
        }
        sk.set_developer_token(dev).await;
        shared_controller().record_online_checkin();

        let status = sk.authorization_status().await;
        let ut = sk.user_token().await;
        if ut.filter(|_| status.is_authorized()).is_some() {
            sync_storefront_supported_languages(&client).await;
            let (eff_sf, eff_lang) = current_locale();
            shared_controller().set_locale(&eff_sf, &eff_lang).await;
            let summary = match sk.me().await {
                Ok(s) => Some(s),
                Err(amuseic_musickit::storekit::StoreKitError::AccountError(401)) => {
                    // A 401 on /me/account can be caused by a stale developer token;
                    // force-refresh the developer token and retry once without logging out.
                    if let Ok(fresh_dev) = client.developer_token(true).await
                        && !fresh_dev.trim().is_empty()
                    {
                        sk.set_developer_token(fresh_dev).await;
                        sk.me().await.ok()
                    } else {
                        None
                    }
                }
                Err(_) => None,
            };
            // Keep the local session authenticated even if the remote account fetch failed
            // transiently (offline, 5xx, timeout, or stale token).
            if summary.is_some() || sk.authorization_status().await.is_authorized() {
                emit_auth_state(false, false, true, String::new(), summary, eff_sf, eff_lang);
            }
        }
    });
}

fn spawn_sign_in_apple_account(email: String, password: String, otp: Option<String>) {
    let (sf, lang) = current_locale();
    let mut initial_otp = otp.map(|s| s.trim().to_owned()).filter(|s| !s.is_empty());
    if email.trim().is_empty() || password.is_empty() {
        emit_auth_state(
            false,
            false,
            false,
            "Apple Account email and password are required.".to_owned(),
            None,
            sf,
            lang,
        );
        return;
    }

    emit_auth_state(true, false, false, String::new(), None, sf, lang);

    let (tx, rx) = std::sync::mpsc::channel::<String>();
    if let Ok(mut slot) = apple_account_2fa_sender().lock() {
        *slot = Some(tx);
    }

    let client = Arc::clone(shared_client());
    let sk = Arc::clone(shared_storekit());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        let store_login = Arc::clone(&store);
        let login_res = tokio::task::spawn_blocking(move || {
            store_login
                .login(&email, &password, move || {
                    if let Some(code) = initial_otp.take() {
                        return Some(code);
                    }
                    let (cur_sf, cur_lang) = current_locale();
                    emit_auth_state(true, true, false, String::new(), None, cur_sf, cur_lang);
                    rx.recv().ok()
                })
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Apple Account task panicked: {e}")));

        if let Ok(mut slot) = apple_account_2fa_sender().lock() {
            *slot = None;
        }

        let (_account_id, storefront) = match login_res {
            Ok(meta) => meta,
            Err(err) => {
                let (cur_sf, cur_lang) = current_locale();
                emit_auth_state(false, false, false, err, None, cur_sf, cur_lang);
                return;
            }
        };

        shared_hls_backend()
            .fairplay_cdm()
            .set_apple_store(Some(Arc::clone(&store)));

        let dev_tok = match client.developer_token(false).await {
            Ok(t) if !t.is_empty() => t,
            Ok(_) => {
                let (cur_sf, cur_lang) = current_locale();
                emit_auth_state(
                    false,
                    false,
                    false,
                    "Empty Apple Music developer token".to_owned(),
                    None,
                    cur_sf,
                    cur_lang,
                );
                return;
            }
            Err(e) => {
                let (cur_sf, cur_lang) = current_locale();
                emit_auth_state(
                    false,
                    false,
                    false,
                    format!("Developer token error: {e}"),
                    None,
                    cur_sf,
                    cur_lang,
                );
                return;
            }
        };
        sk.set_developer_token(&dev_tok).await;

        let store_tok = Arc::clone(&store);
        let dev_for_tok = dev_tok.clone();
        let token_res = tokio::task::spawn_blocking(move || {
            store_tok
                .exchange_music_token(&dev_for_tok)
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Music token exchange panicked: {e}")));

        let music_token = match token_res {
            Ok(t) => t,
            Err(err) => {
                let (cur_sf, cur_lang) = current_locale();
                emit_auth_state(false, false, false, err, None, cur_sf, cur_lang);
                return;
            }
        };

        let sf_opt = storefront.as_deref().map(str::to_ascii_lowercase);
        match sk
            .apply_credentials(&music_token, None, None, sf_opt.as_deref())
            .await
        {
            Ok(_) => {
                let hydrated = hydrate_session(&client, &sk).await;
                emit_auth_state(
                    false,
                    false,
                    hydrated.is_authenticated,
                    String::new(),
                    hydrated.summary,
                    hydrated.storefront,
                    hydrated.language,
                );
            }
            Err(e) => {
                let (cur_sf, cur_lang) = current_locale();
                emit_auth_state(false, false, false, e.to_string(), None, cur_sf, cur_lang);
            }
        }
    });
}

fn submit_apple_account_2fa(code: String) {
    let trimmed = code.trim().to_owned();
    if trimmed.is_empty() {
        return;
    }
    let (sf, lang) = current_locale();
    emit_auth_state(true, false, false, String::new(), None, sf, lang);
    if let Ok(mut slot) = apple_account_2fa_sender().lock()
        && let Some(tx) = slot.take()
    {
        let _ = tx.send(trimmed);
    }
}

fn cancel_apple_account_2fa() {
    if let Ok(mut slot) = apple_account_2fa_sender().lock() {
        slot.take();
    }
    let (sf, lang) = current_locale();
    emit_auth_state(false, false, false, String::new(), None, sf, lang);
}

fn spawn_import_user_token(token: String, storefront: Option<String>) {
    let (sf, lang) = current_locale();
    let tok_str = token.trim().to_owned();
    let sf_str = storefront
        .map(|s| s.trim().to_ascii_lowercase())
        .unwrap_or_default();
    if tok_str.is_empty() {
        emit_auth_state(
            false,
            false,
            false,
            "Please enter a valid Media User Token.".to_owned(),
            None,
            sf,
            lang,
        );
        return;
    }

    emit_auth_state(true, false, false, String::new(), None, sf, lang);
    let client = Arc::clone(shared_client());
    let sk = Arc::clone(shared_storekit());
    shared_runtime().spawn(async move {
        let dev_tok = client.developer_token(false).await.unwrap_or_default();
        sk.set_developer_token(&dev_tok).await;
        let sf_opt = (!sf_str.is_empty()).then_some(sf_str.as_str());
        match sk.apply_credentials(&tok_str, None, None, sf_opt).await {
            Ok(_) => {
                let hydrated = hydrate_session(&client, &sk).await;
                emit_auth_state(
                    false,
                    false,
                    hydrated.is_authenticated,
                    String::new(),
                    hydrated.summary,
                    hydrated.storefront,
                    hydrated.language,
                );
            }
            Err(e) => {
                let (cur_sf, cur_lang) = current_locale();
                emit_auth_state(false, false, false, e.to_string(), None, cur_sf, cur_lang);
            }
        }
    });
}

fn spawn_sign_out() {
    let client = Arc::clone(shared_client());
    let sk = Arc::clone(shared_storekit());
    shared_runtime().spawn(async move {
        let _ = shared_hls_backend().apple_store().logout();
        shared_hls_backend().fairplay_cdm().set_apple_store(None);
        sk.revoke_user_token().await;
        client.set_user_token(None).await;
        reset_library_sync();
        let (sf, lang) = current_locale();
        emit_auth_state(false, false, false, String::new(), None, sf, lang);
    });
}

fn spawn_play_resume() {
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        let _ = ctrl.play().await;
    });
}

fn spawn_create_station(seed_id: String, seed_kind: String) {
    if seed_id.trim().is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        let (sf, lang) = current_locale();
        ctrl.set_locale(&sf, &lang).await;
        let station_result: Result<(Option<String>, Vec<TrackItem>), String> =
            if matches!(seed_kind.as_str(), "artists" | "artist") {
                let st_id = endpoints::fetch_artist_station_id(&client, &sf, &lang, &seed_id)
                    .await
                    .ok()
                    .flatten()
                    .unwrap_or_else(|| format!("ra.{seed_id}"));
                match endpoints::fetch_station_next_tracks(&client, &lang, &st_id).await {
                    Ok(tracks) if !tracks.is_empty() => Ok((Some(st_id), tracks)),
                    _ => match endpoints::fetch_container_tracks(
                        &client, &sf, &lang, "artists", &seed_id,
                    )
                    .await
                    {
                        Ok(top_tracks) if !top_tracks.is_empty() => {
                            let first = &top_tracks[0];
                            let (sid, skind) = if !first.catalog_id.is_empty() {
                                (first.catalog_id.clone(), "songs".to_owned())
                            } else {
                                (first.id.clone(), first.kind.clone())
                            };
                            endpoints::create_continuous_station(
                                &client,
                                &lang,
                                &[(sid, skind, None)],
                            )
                            .await
                            .map_err(|e| e.to_string())
                        }
                        Ok(_) => Err(format!("No tracks available for artist/{seed_id}")),
                        Err(e) => Err(e.to_string()),
                    },
                }
            } else if !matches!(
                seed_kind.as_str(),
                "songs" | "library-songs" | "music-videos"
            ) {
                match endpoints::fetch_container_tracks(&client, &sf, &lang, &seed_kind, &seed_id)
                    .await
                {
                    Ok(container_tracks) if !container_tracks.is_empty() => {
                        let first = &container_tracks[0];
                        let (sid, skind) = if !first.catalog_id.is_empty() {
                            (first.catalog_id.clone(), "songs".to_owned())
                        } else {
                            (first.id.clone(), first.kind.clone())
                        };
                        endpoints::create_continuous_station(&client, &lang, &[(sid, skind, None)])
                            .await
                            .map_err(|e| e.to_string())
                    }
                    Ok(_) => Err(format!("No tracks available for {seed_kind}/{seed_id}")),
                    Err(e) => Err(e.to_string()),
                }
            } else {
                endpoints::create_continuous_station(
                    &client,
                    &lang,
                    &[(seed_id.clone(), seed_kind.clone(), None)],
                )
                .await
                .map_err(|e| e.to_string())
            };
        match station_result {
            Ok((station_id, mut tracks)) => {
                if tracks.is_empty()
                    && let Some(ref st_id) = station_id
                    && let Ok(next_tracks) =
                        endpoints::fetch_station_next_tracks(&client, &lang, st_id).await
                {
                    tracks = next_tracks;
                }
                if tracks.is_empty() {
                    emit_action_result(
                        "createStation",
                        seed_id,
                        false,
                        "No tracks returned for station".to_owned(),
                    );
                } else if let Err(err) = ctrl.play_tracks(tracks, 0, false, station_id).await {
                    emit_action_result("createStation", seed_id, false, err.to_string());
                } else {
                    emit_action_result(
                        "createStation",
                        seed_id,
                        true,
                        "Started station".to_owned(),
                    );
                }
            }
            Err(err) => emit_action_result("createStation", seed_id, false, err),
        }
    });
}

fn spawn_follow_profile(profile_id: String) {
    if profile_id.trim().is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match extended_endpoints::follow_social_profiles(&client, &lang, &[profile_id.as_str()])
            .await
        {
            Ok(()) => emit_action_result("followProfile", profile_id, true, "Following".to_owned()),
            Err(err) => emit_action_result("followProfile", profile_id, false, err.to_string()),
        }
    });
}

fn spawn_unfollow_profile(profile_id: String) {
    if profile_id.trim().is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match extended_endpoints::unfollow_social_profile(&client, &lang, &profile_id).await {
            Ok(()) => {
                emit_action_result("unfollowProfile", profile_id, true, "Unfollowed".to_owned())
            }
            Err(err) => emit_action_result("unfollowProfile", profile_id, false, err.to_string()),
        }
    });
}

fn spawn_load_social_profile_editor() {
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let (_, lang) = current_locale();
        match endpoints::fetch_social_profile_editor_data(&client, &lang).await {
            Ok(val) => {
                let data_json = serde_json::to_string(&val).unwrap_or_else(|_| "{}".to_owned());
                push_android_event(AndroidEventDto::SocialProfileEditorData { data_json });
            }
            Err(err) => emit_action_result(
                "loadSocialProfileEditor",
                String::new(),
                false,
                format!("Could not load profile editor: {err}"),
            ),
        }
    });
}

#[allow(clippy::too_many_arguments)]
fn spawn_save_social_profile(
    name: String,
    handle: String,
    is_private: bool,
    hide_listening_to: bool,
    shared_playlist_ids: Vec<String>,
    avatar_mode: String,
    avatar_image_path: String,
) {
    let clean_name = name.trim().to_owned();
    let clean_handle = handle.trim().trim_start_matches('@').to_owned();
    let mode = avatar_mode.trim().to_owned();
    let raw_avatar_path = avatar_image_path.trim().to_owned();
    let client = Arc::clone(shared_client());

    shared_runtime().spawn(async move {
        let (_, lang) = current_locale();
        let mut attrs = serde_json::Map::new();
        if !clean_name.is_empty() {
            attrs.insert("name".into(), serde_json::Value::String(clean_name.clone()));
        }
        if !clean_handle.is_empty() {
            attrs.insert(
                "handle".into(),
                serde_json::Value::String(clean_handle.clone()),
            );
        }
        attrs.insert("isPrivate".into(), serde_json::Value::Bool(is_private));

        if mode == "upload" && !raw_avatar_path.is_empty() {
            let local_path = resolve_local_file_path(&raw_avatar_path);
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                let _ = std::fs::remove_file(&local_path);
                emit_action_result(
                    "saveSocialProfile",
                    String::new(),
                    false,
                    "Profile photo upload requires an active Apple Account Store session"
                        .to_owned(),
                );
                return;
            }
            let path_for_upload = local_path.clone();
            let upload_res = tokio::task::spawn_blocking(move || {
                store
                    .upload_profile_artwork(&path_for_upload)
                    .map_err(|e| e.to_string())
            })
            .await
            .unwrap_or_else(|e| Err(format!("Profile photo upload task panicked: {e}")));
            let _ = std::fs::remove_file(&local_path);
            match upload_res {
                Ok(token) => {
                    attrs.insert("artworkToken".into(), serde_json::Value::String(token));
                }
                Err(err) => {
                    emit_action_result(
                        "saveSocialProfile",
                        String::new(),
                        false,
                        format!("Profile photo upload failed: {err}"),
                    );
                    return;
                }
            }
        } else if mode == "remove" {
            attrs.insert("artworkToken".into(), serde_json::Value::String(" ".into()));
        }

        if let Err(err) = extended_endpoints::update_me_social_profile(
            &client,
            &lang,
            serde_json::Value::Object(attrs),
            false,
        )
        .await
        {
            let raw_err = err.to_string();
            let mut err_msg = format!("Could not update profile: {raw_err}");
            if raw_err.to_ascii_lowercase().contains("handle")
                && let Ok(sug) = extended_endpoints::fetch_suggested_handles(&client, &lang).await
                && let Some(alt) = sug
                    .pointer("/results/suggestedHandles/0")
                    .and_then(serde_json::Value::as_str)
            {
                err_msg = format!("Handle unavailable. Try @{alt}");
            }
            emit_action_result("saveSocialProfile", String::new(), false, err_msg);
            return;
        }

        // Apple Music rejects `hideListeningTo` when bundled with other attributes (error 40007).
        if let Err(err) = extended_endpoints::update_me_social_profile(
            &client,
            &lang,
            serde_json::json!({ "hideListeningTo": hide_listening_to }),
            false,
        )
        .await
        {
            emit_action_result(
                "saveSocialProfile",
                String::new(),
                false,
                format!("Updated profile, but Listening To setting failed: {err}"),
            );
            return;
        }

        let id_refs: Vec<&str> = shared_playlist_ids.iter().map(String::as_str).collect();
        if let Err(err) =
            extended_endpoints::update_shared_playlists(&client, &lang, &id_refs).await
        {
            emit_action_result(
                "saveSocialProfile",
                String::new(),
                false,
                format!("Updated profile, but shared playlists failed: {err}"),
            );
            return;
        }

        client.invalidate_cache_containing("/social").await;
        let avatar_url = if mode == "remove" {
            String::new()
        } else {
            endpoints::fetch_social_profile_editor_data(&client, &lang)
                .await
                .ok()
                .and_then(|v| {
                    v.get("artwork_url")
                        .and_then(serde_json::Value::as_str)
                        .map(str::to_owned)
                })
                .unwrap_or_default()
        };

        push_android_event(AndroidEventDto::ProfileUpdated {
            display_name: clean_name,
            handle: clean_handle,
            avatar_url,
        });
        emit_action_result(
            "saveSocialProfile",
            String::new(),
            true,
            "Profile updated".to_owned(),
        );
    });
}

fn spawn_upload_playlist_artwork(playlist_id: String, playlist_name: String, image_path: String) {
    let pid = playlist_id.trim().to_owned();
    let pl_name = playlist_name.trim().to_owned();
    let raw_path = image_path.trim().to_owned();
    if pid.is_empty() || raw_path.is_empty() {
        return;
    }
    let local_path = resolve_local_file_path(&raw_path);
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            let _ = std::fs::remove_file(&local_path);
            emit_action_result(
                "uploadPlaylistArtwork",
                pid,
                false,
                "Playlist cover upload requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let pid_bg = pid.clone();
        let name_bg = pl_name.clone();
        let path_for_upload = local_path.clone();
        let upload_res = tokio::task::spawn_blocking(move || {
            store
                .upload_playlist_artwork(&pid_bg, &name_bg, &path_for_upload)
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Artwork upload task panicked: {e}")));
        let _ = std::fs::remove_file(&local_path);

        match upload_res {
            Ok(_token) => {
                shared_library_store().clear_playlist_bg_color(&pid);
                client
                    .invalidate_cache_containing("/me/library/playlist-folders")
                    .await;
                client
                    .invalidate_cache_containing("/me/library/playlists")
                    .await;
                client.invalidate_cache_containing(&pid).await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "uploadPlaylistArtwork",
                    pid,
                    true,
                    "Playlist artwork updated".to_owned(),
                );
            }
            Err(err) => emit_action_result(
                "uploadPlaylistArtwork",
                pid,
                false,
                format!("Playlist artwork upload failed: {err}"),
            ),
        }
    });
}

fn spawn_set_playlist_cover_recipe(
    playlist_id: String,
    playlist_name: String,
    recipe_id: i32,
    palette_json: String,
) {
    let pid = playlist_id.trim().to_owned();
    let pl_name = playlist_name.trim().to_owned();
    let palette_bg = palette_json.trim().to_owned();
    if pid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            emit_action_result(
                "setPlaylistCoverRecipe",
                pid,
                false,
                "Playlist cover preset requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let pid_bg = pid.clone();
        let name_bg = pl_name.clone();
        let res = tokio::task::spawn_blocking(move || {
            let palette_opt = (!palette_bg.is_empty()).then_some(palette_bg.as_str());
            store
                .set_playlist_cover_recipe(&pid_bg, &name_bg, recipe_id, palette_opt)
                .map_err(|e| e.to_string())
        })
        .await
        .map_err(|e| format!("Cover preset task failed: {e}"))
        .and_then(|r| r);

        match res {
            Ok(()) => {
                client.invalidate_cache_containing(&pid).await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "setPlaylistCoverRecipe",
                    pid,
                    true,
                    "Playlist cover updated".to_owned(),
                );
            }
            Err(err) => emit_action_result(
                "setPlaylistCoverRecipe",
                pid,
                false,
                format!("Playlist cover preset failed: {err}"),
            ),
        }
    });
}

fn spawn_validate_listenbrainz_token(token: String) {
    shared_runtime().spawn(async move {
        match shared_integrations()
            .validate_listenbrainz_token(&token)
            .await
        {
            Ok(user) => {
                update_settings(SettingsPatch {
                    listenbrainz_enabled: Some(true),
                    listenbrainz_token: Some(token.trim().to_owned()),
                    listenbrainz_username: Some(user.clone()),
                    ..Default::default()
                });
                emit_action_result(
                    "validateListenbrainz",
                    user.clone(),
                    true,
                    format!("Connected as {user}"),
                );
            }
            Err(err) => {
                push_android_event(AndroidEventDto::IntegrationStatus {
                    lastfm: String::new(),
                    listenbrainz: format!("Auth error: {err}"),
                });
                emit_action_result("validateListenbrainz", String::new(), false, err);
            }
        }
    });
}

fn disconnect_listenbrainz() {
    update_settings(SettingsPatch {
        listenbrainz_enabled: Some(false),
        listenbrainz_token: Some(String::new()),
        listenbrainz_username: Some(String::new()),
        ..Default::default()
    });
    emit_action_result(
        "disconnectListenbrainz",
        String::new(),
        true,
        "ListenBrainz disconnected".to_owned(),
    );
}

fn spawn_start_lastfm_auth(api_key: String, api_secret: String) {
    shared_runtime().spawn(async move {
        match shared_integrations()
            .start_lastfm_auth(&api_key, &api_secret)
            .await
        {
            Ok((token, auth_url)) => {
                update_settings(SettingsPatch {
                    lastfm_api_key: Some(api_key.trim().to_owned()),
                    lastfm_api_secret: Some(api_secret.trim().to_owned()),
                    ..Default::default()
                });
                push_android_event(AndroidEventDto::LastfmAuthPending { token, auth_url });
                push_android_event(AndroidEventDto::IntegrationStatus {
                    lastfm: "Approve in browser, then tap Complete Authorization".to_owned(),
                    listenbrainz: String::new(),
                });
            }
            Err(err) => {
                push_android_event(AndroidEventDto::IntegrationStatus {
                    lastfm: format!("Auth error: {err}"),
                    listenbrainz: String::new(),
                });
                emit_action_result("startLastfmAuth", String::new(), false, err);
            }
        }
    });
}

fn spawn_complete_lastfm_auth(api_key: String, api_secret: String, token: String) {
    shared_runtime().spawn(async move {
        match shared_integrations()
            .complete_lastfm_auth(&api_key, &api_secret, &token)
            .await
        {
            Ok((user, sk)) => {
                update_settings(SettingsPatch {
                    lastfm_enabled: Some(true),
                    lastfm_api_key: Some(api_key.trim().to_owned()),
                    lastfm_api_secret: Some(api_secret.trim().to_owned()),
                    lastfm_session_key: Some(sk),
                    lastfm_username: Some(user.clone()),
                    ..Default::default()
                });
                push_android_event(AndroidEventDto::LastfmAuthPending {
                    token: String::new(),
                    auth_url: String::new(),
                });
                emit_action_result(
                    "completeLastfmAuth",
                    user.clone(),
                    true,
                    format!("Connected to Last.fm as {user}"),
                );
            }
            Err(err) => {
                push_android_event(AndroidEventDto::IntegrationStatus {
                    lastfm: format!("Auth error: {err}"),
                    listenbrainz: String::new(),
                });
                emit_action_result("completeLastfmAuth", String::new(), false, err);
            }
        }
    });
}

fn disconnect_lastfm() {
    update_settings(SettingsPatch {
        lastfm_enabled: Some(false),
        lastfm_session_key: Some(String::new()),
        lastfm_username: Some(String::new()),
        ..Default::default()
    });
    push_android_event(AndroidEventDto::LastfmAuthPending {
        token: String::new(),
        auth_url: String::new(),
    });
    emit_action_result(
        "disconnectLastfm",
        String::new(),
        true,
        "Last.fm disconnected".to_owned(),
    );
}

fn hash_restrictions_pin(pin: &str) -> String {
    let trimmed = pin.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    let mut h1: u64 = 0xcbf2_9ce4_8422_2325;
    let mut h2: u64 = 0xaf63_dc4c_8601_ec8c;
    for (idx, b) in format!("amuseic-restrictions-v1:{trimmed}")
        .as_bytes()
        .iter()
        .enumerate()
    {
        h1 ^= u64::from(*b).wrapping_add(idx as u64);
        h1 = h1.wrapping_mul(0x0000_0100_0000_01b3);
        h2 ^= u64::from(*b).rotate_left((idx % 7) as u32);
        h2 = h2.wrapping_mul(0x9e37_79b9_7f4a_7c15);
    }
    format!("v1:{h1:016x}{h2:016x}")
}

fn handle_set_restrictions_pin(pin: String) {
    let hashed = hash_restrictions_pin(&pin);
    let snapshot = {
        let mut guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        guard.restrictions_pin_hash = hashed;
        if let Some(path) = settings_file_path() {
            let _ = guard.save_to_path(&path);
        }
        guard.clone()
    };
    emit_settings_state(&snapshot);
    emit_action_result(
        "setRestrictionsPin",
        String::new(),
        true,
        if snapshot.restrictions_pin_hash.is_empty() {
            "Restrictions PIN removed".to_owned()
        } else {
            "Restrictions PIN saved".to_owned()
        },
    );
}

fn handle_verify_restrictions_pin(pin: String) {
    let stored = {
        let guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        guard.restrictions_pin_hash.clone()
    };
    let ok = if stored.trim().is_empty() {
        true
    } else {
        let actual = hash_restrictions_pin(&pin);
        actual.len() == stored.len()
            && actual
                .bytes()
                .zip(stored.bytes())
                .fold(0u8, |acc, (a, b)| acc | (a ^ b))
                == 0
    };
    emit_action_result(
        "verifyRestrictionsPin",
        String::new(),
        ok,
        if ok {
            "PIN verified".to_owned()
        } else {
            "Incorrect PIN".to_owned()
        },
    );
}

fn spawn_set_suggest_less(kind: String, id: String, suggest_less: bool) {
    let id_trimmed = id.trim().to_owned();
    if id_trimmed.is_empty() {
        return;
    }
    let (_, lang) = current_locale();
    let liked_state = if suggest_less { 3i64 } else { 1i64 };
    let revert_state = if suggest_less { 1i64 } else { 3i64 };
    shared_library_store().set_item_liked_state_locally(&kind, &id_trimmed, liked_state, &lang);
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let value = suggest_less.then_some(-1i8);
        match endpoints::set_rating(&client, &lang, &kind, &id_trimmed, value).await {
            Ok(()) => {
                spawn_library_sync_after_change();
                emit_action_result(
                    "setSuggestLess",
                    id_trimmed,
                    true,
                    if suggest_less {
                        "We'll suggest less like this".to_owned()
                    } else {
                        "Cleared suggest-less preference".to_owned()
                    },
                );
            }
            Err(err) => {
                shared_library_store().set_item_liked_state_locally(
                    &kind,
                    &id_trimmed,
                    revert_state,
                    &lang,
                );
                emit_action_result("setSuggestLess", id_trimmed, false, err.to_string());
            }
        }
    });
}

fn spawn_create_playlist_folder(name: String) {
    let trimmed = name.trim().to_owned();
    if trimmed.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match amuseic_api::extended_endpoints::create_library_playlist_folder(
            &client, &lang, &trimmed,
        )
        .await
        {
            Ok(_) => {
                client
                    .invalidate_cache_containing("/me/library/playlist-folders")
                    .await;
                client
                    .invalidate_cache_containing("/me/library/playlists")
                    .await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "createPlaylistFolder",
                    trimmed.clone(),
                    true,
                    format!("Created folder \"{trimmed}\""),
                );
            }
            Err(err) => emit_action_result("createPlaylistFolder", trimmed, false, err.to_string()),
        }
    });
}

fn spawn_move_playlist_to_folder(playlist_id: String, folder_id: String) {
    let pid = playlist_id.trim().to_owned();
    let fid = folder_id.trim().to_owned();
    if pid.is_empty() || fid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match amuseic_api::extended_endpoints::move_library_playlist_to_folder(
            &client, &lang, &pid, &fid,
        )
        .await
        {
            Ok(_) => {
                client
                    .invalidate_cache_containing("/me/library/playlist-folders")
                    .await;
                client
                    .invalidate_cache_containing("/me/library/playlists")
                    .await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "movePlaylistToFolder",
                    pid,
                    true,
                    "Moved playlist to folder".to_owned(),
                );
            }
            Err(err) => emit_action_result("movePlaylistToFolder", pid, false, err.to_string()),
        }
    });
}

fn spawn_reorder_playlist_tracks(playlist_id: String, tracks: Vec<ReorderTrackRef>) {
    let pid = playlist_id.trim().to_owned();
    if pid.is_empty() || tracks.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        let refs: Vec<(&str, &str)> = tracks
            .iter()
            .map(|t| (t.id.as_str(), t.kind.as_str()))
            .collect();
        match amuseic_api::extended_endpoints::reorder_library_playlist_tracks(
            &client, &lang, &pid, &refs,
        )
        .await
        {
            Ok(_) => {
                client.invalidate_cache_containing(&pid).await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "reorderPlaylistTracks",
                    pid,
                    true,
                    "Playlist order updated".to_owned(),
                );
            }
            Err(err) => emit_action_result("reorderPlaylistTracks", pid, false, err.to_string()),
        }
    });
}

fn spawn_start_playlist_collaboration(
    playlist_id: String,
    playlist_name: String,
    require_approval: bool,
) {
    let pid = playlist_id.trim().to_owned();
    if pid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            emit_action_result(
                "startPlaylistCollaboration",
                pid,
                false,
                "Collaboration requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let invite_type = if require_approval {
            amuseic_apple_auth::daap::CollaboratorInviteType::ApprovalRequired
        } else {
            amuseic_apple_auth::daap::CollaboratorInviteType::Open
        };
        let pid_bg = pid.clone();
        let name_bg = playlist_name.clone();
        let res = tokio::task::spawn_blocking(move || {
            store
                .daap_start_collaboration(&pid_bg, &name_bg, invite_type)
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Collaboration task panicked: {e}")));
        match res {
            Ok(info) => {
                client.invalidate_cache_containing(&pid).await;
                spawn_library_sync_after_change();
                let msg = if info.invite_link.is_empty() {
                    "Collaboration started".to_owned()
                } else {
                    info.invite_link
                };
                emit_action_result("startPlaylistCollaboration", pid, true, msg);
            }
            Err(err) => emit_action_result("startPlaylistCollaboration", pid, false, err),
        }
    });
}

fn spawn_end_playlist_collaboration(playlist_id: String, playlist_name: String) {
    let pid = playlist_id.trim().to_owned();
    if pid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            emit_action_result(
                "endPlaylistCollaboration",
                pid,
                false,
                "Collaboration requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let pid_bg = pid.clone();
        let name_bg = playlist_name.clone();
        let res = tokio::task::spawn_blocking(move || {
            store
                .daap_end_collaboration(&pid_bg, &name_bg)
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("End collaboration task panicked: {e}")));
        match res {
            Ok(_) => {
                client.invalidate_cache_containing(&pid).await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "endPlaylistCollaboration",
                    pid,
                    true,
                    "Collaboration ended".to_owned(),
                );
            }
            Err(err) => emit_action_result("endPlaylistCollaboration", pid, false, err),
        }
    });
}

fn spawn_join_playlist_collaboration(playlist_id: String, invite_url: String) {
    let pid = playlist_id.trim().to_owned();
    let url = invite_url.trim().to_owned();
    if pid.is_empty() && url.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            emit_action_result(
                "joinPlaylistCollaboration",
                pid,
                false,
                "Collaboration requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let pid_bg = pid.clone();
        let url_bg = url.clone();
        let res = tokio::task::spawn_blocking(move || {
            store
                .daap_join_collaboration(&pid_bg, &url_bg)
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Join collaboration task panicked: {e}")));
        match res {
            Ok(_) => {
                if !pid.is_empty() {
                    client.invalidate_cache_containing(&pid).await;
                }
                spawn_library_sync_after_change();
                emit_action_result(
                    "joinPlaylistCollaboration",
                    pid,
                    true,
                    "Joined collaborative playlist".to_owned(),
                );
            }
            Err(err) => emit_action_result("joinPlaylistCollaboration", pid, false, err),
        }
    });
}

fn spawn_leave_playlist_collaboration(playlist_id: String) {
    let pid = playlist_id.trim().to_owned();
    if pid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            emit_action_result(
                "leavePlaylistCollaboration",
                pid,
                false,
                "Collaboration requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let pid_bg = pid.clone();
        let res = tokio::task::spawn_blocking(move || {
            store
                .daap_leave_collaboration(&pid_bg, &[])
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Leave collaboration task panicked: {e}")));
        match res {
            Ok(_) => {
                client.invalidate_cache_containing(&pid).await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "leavePlaylistCollaboration",
                    pid,
                    true,
                    "Left collaborative playlist".to_owned(),
                );
            }
            Err(err) => emit_action_result("leavePlaylistCollaboration", pid, false, err),
        }
    });
}

fn spawn_remove_playlist_collaborator(playlist_id: String, social_profile_id: String) {
    let pid = playlist_id.trim().to_owned();
    let spid = social_profile_id.trim().to_owned();
    if pid.is_empty() || spid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            emit_action_result(
                "removePlaylistCollaborator",
                pid,
                false,
                "Collaboration requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let pid_bg = pid.clone();
        let spid_bg = spid.clone();
        let res = tokio::task::spawn_blocking(move || {
            store
                .daap_leave_collaboration(&pid_bg, &[spid_bg.as_str()])
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Remove collaborator task panicked: {e}")));
        match res {
            Ok(_) => {
                client.invalidate_cache_containing(&pid).await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "removePlaylistCollaborator",
                    pid,
                    true,
                    "Collaborator removed".to_owned(),
                );
            }
            Err(err) => emit_action_result("removePlaylistCollaborator", pid, false, err),
        }
    });
}

fn spawn_approve_playlist_collaborator(
    playlist_id: String,
    social_profile_id: String,
    approve: bool,
) {
    let pid = playlist_id.trim().to_owned();
    let spid = social_profile_id.trim().to_owned();
    if pid.is_empty() || spid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            emit_action_result(
                "approvePlaylistCollaborator",
                pid,
                false,
                "Collaboration requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let pid_bg = pid.clone();
        let spid_bg = spid.clone();
        let res = tokio::task::spawn_blocking(move || {
            store
                .daap_approve_collaborator(&pid_bg, &spid_bg, approve)
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Approve collaborator task panicked: {e}")));
        match res {
            Ok(_) => {
                client.invalidate_cache_containing(&pid).await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "approvePlaylistCollaborator",
                    pid,
                    true,
                    if approve {
                        "Collaborator approved".to_owned()
                    } else {
                        "Collaborator request declined".to_owned()
                    },
                );
            }
            Err(err) => emit_action_result("approvePlaylistCollaborator", pid, false, err),
        }
    });
}

fn spawn_change_playlist_invite_type(
    playlist_id: String,
    playlist_name: String,
    require_approval: bool,
) {
    let pid = playlist_id.trim().to_owned();
    if pid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            emit_action_result(
                "changePlaylistInviteType",
                pid,
                false,
                "Collaboration requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let invite_type = if require_approval {
            amuseic_apple_auth::daap::CollaboratorInviteType::ApprovalRequired
        } else {
            amuseic_apple_auth::daap::CollaboratorInviteType::Open
        };
        let pid_bg = pid.clone();
        let name_bg = playlist_name.clone();
        let res = tokio::task::spawn_blocking(move || {
            store
                .daap_change_collaboration_invite_type(&pid_bg, &name_bg, invite_type)
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Change invite type task panicked: {e}")));
        match res {
            Ok(_) => {
                client.invalidate_cache_containing(&pid).await;
                spawn_library_sync_after_change();
                emit_action_result(
                    "changePlaylistInviteType",
                    pid,
                    true,
                    "Collaboration settings updated".to_owned(),
                );
            }
            Err(err) => emit_action_result("changePlaylistInviteType", pid, false, err),
        }
    });
}

fn spawn_reset_playlist_invite_link(playlist_id: String) {
    let pid = playlist_id.trim().to_owned();
    if pid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let store = Arc::clone(shared_hls_backend().apple_store());
        if !store.is_signed_in() {
            emit_action_result(
                "resetPlaylistInviteLink",
                pid,
                false,
                "Collaboration requires an active Apple Account Store session".to_owned(),
            );
            return;
        }
        let pid_bg = pid.clone();
        let res = tokio::task::spawn_blocking(move || {
            store
                .daap_refresh_collaboration_invite_link(&pid_bg)
                .map_err(|e| e.to_string())
        })
        .await
        .unwrap_or_else(|e| Err(format!("Reset invite link task panicked: {e}")));
        match res {
            Ok(info) => {
                client.invalidate_cache_containing(&pid).await;
                emit_action_result("resetPlaylistInviteLink", pid, true, info.invite_link);
            }
            Err(err) => emit_action_result("resetPlaylistInviteLink", pid, false, err),
        }
    });
}

fn spawn_react_to_playlist_track(playlist_id: String, track_id: String, emoji: String) {
    let pid = playlist_id.trim().to_owned();
    let tid = track_id.trim().to_owned();
    let emo = emoji.trim().to_owned();
    if pid.is_empty() || tid.is_empty() || emo.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (sf, lang) = current_locale();
    shared_runtime().spawn(async move {
        match amuseic_api::extended_endpoints::send_playlist_track_reaction(
            &client, &sf, &lang, &pid, &tid, &emo,
        )
        .await
        {
            Ok(_) => {
                client.invalidate_cache_containing(&pid).await;
                emit_action_result("reactToPlaylistTrack", tid, true, format!("Reacted {emo}"));
            }
            Err(err) => emit_action_result("reactToPlaylistTrack", tid, false, err.to_string()),
        }
    });
}

fn spawn_search_social_profiles(query: String) {
    let q = query.trim().to_owned();
    if q.is_empty() {
        push_android_event(AndroidEventDto::SocialSearchResults {
            query: String::new(),
            profiles_json: "[]".to_owned(),
        });
        return;
    }
    let client = Arc::clone(shared_client());
    let (sf, lang) = current_locale();
    shared_runtime().spawn(async move {
        match amuseic_api::extended_endpoints::search_social_profiles(&client, &sf, &lang, &q).await
        {
            Ok(val) => {
                let profiles_json = serde_json::to_string(&val).unwrap_or_else(|_| "[]".to_owned());
                push_android_event(AndroidEventDto::SocialSearchResults {
                    query: q,
                    profiles_json,
                });
            }
            Err(err) => {
                emit_action_result("searchSocialProfiles", q.clone(), false, err.to_string());
                push_android_event(AndroidEventDto::SocialSearchResults {
                    query: q,
                    profiles_json: "[]".to_owned(),
                });
            }
        }
    });
}

fn spawn_social_moderation<F, Fut, E>(action: &'static str, profile_id: String, op: F)
where
    F: FnOnce(Arc<amuseic_api::client::AmpClient>, String, String) -> Fut + Send + 'static,
    Fut: std::future::Future<Output = Result<(), E>> + Send + 'static,
    E: std::fmt::Display + Send,
{
    let pid = profile_id.trim().to_owned();
    if pid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match op(Arc::clone(&client), lang, pid.clone()).await {
            Ok(()) => {
                client.invalidate_cache_containing("/me/social").await;
                client.invalidate_cache_containing(&pid).await;
                emit_action_result(action, pid, true, "Updated".to_owned());
            }
            Err(err) => emit_action_result(action, pid, false, err.to_string()),
        }
    });
}

fn spawn_accept_all_follow_requests(profile_ids: Vec<String>) {
    let ids: Vec<String> = profile_ids
        .into_iter()
        .map(|s| s.trim().to_owned())
        .filter(|s| !s.is_empty())
        .collect();
    if ids.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        let refs: Vec<&str> = ids.iter().map(String::as_str).collect();
        match amuseic_api::extended_endpoints::accept_follow_requests_batch(&client, &lang, &refs)
            .await
        {
            Ok(()) => {
                client.invalidate_cache_containing("/me/social").await;
                emit_action_result(
                    "acceptAllFollowRequests",
                    String::new(),
                    true,
                    "Accepted all follow requests".to_owned(),
                );
            }
            Err(err) => emit_action_result(
                "acceptAllFollowRequests",
                String::new(),
                false,
                err.to_string(),
            ),
        }
    });
}

fn spawn_block_social_profile(profile_id: String, block: bool) {
    let pid = profile_id.trim().to_owned();
    if pid.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        let res = if block {
            amuseic_api::extended_endpoints::block_social_profile(&client, &lang, &pid).await
        } else {
            amuseic_api::extended_endpoints::unblock_social_profile(&client, &lang, &pid).await
        };
        match res {
            Ok(()) => {
                client.invalidate_cache_containing("/me/social").await;
                client.invalidate_cache_containing(&pid).await;
                emit_action_result(
                    "blockSocialProfile",
                    pid,
                    true,
                    if block {
                        "Profile blocked".to_owned()
                    } else {
                        "Profile unblocked".to_owned()
                    },
                );
            }
            Err(err) => emit_action_result("blockSocialProfile", pid, false, err.to_string()),
        }
    });
}

fn spawn_refresh_social_badging() {
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let _ = amuseic_api::extended_endpoints::fetch_social_badging_map(&client, true).await;
    });
}

fn spawn_move_pin(id: String, after_id: String) {
    let item_id = id.trim().to_owned();
    if item_id.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        let after_opt = (!after_id.trim().is_empty()).then_some(after_id.trim());
        match amuseic_api::pins::move_library_pin(
            &client,
            &lang,
            &item_id,
            after_opt,
            amuseic_api::pins::PollConfig::default(),
        )
        .await
        {
            Ok(res) => {
                push_android_event(AndroidEventDto::PinsUpdated { pins: res.pins });
                emit_action_result("movePin", item_id, true, "Pin order updated".to_owned());
            }
            Err(err) => emit_action_result("movePin", item_id, false, err.to_string()),
        }
    });
}

fn spawn_update_pin_action(id: String, action: String) {
    let item_id = id.trim().to_owned();
    let act = action.trim().to_owned();
    if item_id.is_empty() || act.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        match amuseic_api::pins::update_library_pin_action(
            &client,
            &lang,
            &item_id,
            &act,
            amuseic_api::pins::PollConfig::default(),
        )
        .await
        {
            Ok(res) => {
                push_android_event(AndroidEventDto::PinsUpdated { pins: res.pins });
                emit_action_result(
                    "updatePinAction",
                    item_id,
                    true,
                    "Pin action updated".to_owned(),
                );
            }
            Err(err) => emit_action_result("updatePinAction", item_id, false, err.to_string()),
        }
    });
}

pub fn handle_command(cmd: AndroidCommand) {
    match cmd {
        AndroidCommand::ClearLyricsCache => dispatch(EngineCommand::ClearLyricsCache),
        AndroidCommand::ClearAnimatedArtworkCache => {
            dispatch(EngineCommand::ClearAnimatedArtworkCache)
        }
        AndroidCommand::SetLocale {
            storefront,
            language,
        } => dispatch(EngineCommand::SetLocale {
            storefront,
            language,
        }),
        AndroidCommand::SetStorefront { storefront } => {
            dispatch(EngineCommand::SetStorefront(storefront))
        }
        AndroidCommand::SyncLibrary { force_full } => {
            dispatch(EngineCommand::SyncLibrary { force_full })
        }
        AndroidCommand::ResetLibrarySync => dispatch(EngineCommand::ResetLibrarySync),
        AndroidCommand::Play => spawn_play_resume(),
        AndroidCommand::TogglePlay => player::toggle_play(),
        AndroidCommand::Pause => player::pause_playback(),
        AndroidCommand::NextTrack => player::next_track(),
        AndroidCommand::PreviousTrack => player::previous_track(),
        AndroidCommand::SeekMs { position_ms } => {
            player::seek_ms(position_ms);
            if amuseic_engine::state::shared_cast_manager().is_active() {
                shared_runtime().spawn(async move {
                    amuseic_engine::state::shared_cast_manager()
                        .seek(position_ms)
                        .await;
                });
            }
        }
        AndroidCommand::SetVolume { volume } => player::set_volume_level(volume),
        AndroidCommand::SavePlaybackState => player::save_playback_state(),
        AndroidCommand::SyncPlaybackSnapshot => emit_current_playback_snapshot(),
        AndroidCommand::ToggleShuffle => player::toggle_shuffle(),
        AndroidCommand::CycleRepeat => player::cycle_repeat(),
        AndroidCommand::SignInAppleAccount {
            email,
            password,
            otp,
        } => spawn_sign_in_apple_account(email, password, otp),
        AndroidCommand::SubmitAppleAccount2fa { code } => submit_apple_account_2fa(code),
        AndroidCommand::CancelAppleAccount2fa => cancel_apple_account_2fa(),
        AndroidCommand::ImportUserToken { token, storefront } => {
            spawn_import_user_token(token, storefront)
        }
        AndroidCommand::SignOut => spawn_sign_out(),
        AndroidCommand::PlayTracks {
            tracks,
            start_index,
            shuffled,
            context_title,
        } => spawn_play_tracks(tracks, start_index, shuffled, context_title),
        AndroidCommand::PlayQueueIndex { index } => spawn_play_queue_index(index),
        AndroidCommand::LoadLyrics { song_id } => spawn_load_lyrics(song_id),
        AndroidCommand::RequestLyricsTranslation { force_reload } => {
            spawn_request_translation(force_reload);
        }
        AndroidCommand::RequestLyricsTransliteration { force_reload } => {
            spawn_request_transliteration(force_reload);
        }
        AndroidCommand::UpdateSettings {
            audio_quality,
            sound_check,
            gapless_playback,
            crossfade_mode,
            crossfade_duration_sec,
            lyrics_external_enabled,
            lyrics_offline_romanization,
            color_mode,
            accent_preset,
            increased_contrast,
            reduced_motion,
            download_audio_quality,
            download_dolby_atmos,
            app_language,
            storefront,
            eq_enabled,
            eq_preset,
            eq_bands,
            eq_preamp_db,
            eq_bass_boost,
            eq_clarity,
            eq_spatializer,
            eq_mono_downmix,
            eq_auto_preamp,
            eq_limiter_enabled,
            eq_limiter_ceiling_db,
            eq_band_q,
            eq_balance,
            eq_subsonic_hpf_hz,
            eq_crossfeed,
            eq_bass_freq_hz,
            eq_clarity_freq_hz,
            use_listening_history,
            animated_art,
            lyrics_blur_inactive,
            lyrics_font_size,
            lyrics_prefer_external,
            lyrics_preferred_provider,
            lyrics_provider_order,
            lyrics_cache_strategy,
            listenbrainz_enabled,
            listenbrainz_token,
            listenbrainz_username,
            listenbrainz_scrobble_percent,
            lastfm_enabled,
            lastfm_api_key,
            lastfm_api_secret,
            lastfm_session_key,
            lastfm_username,
            lastfm_scrobble_percent,
            song_cache_enabled,
            song_cache_max_mb,
            lyrics_show_translation,
            lyrics_show_transliteration,
            restrictions_restrict_music_videos,
            startup_route,
            notify_artists_and_shows,
            notify_friends,
            lyrics_relax_scroll,
            lyrics_larger_text_mode,
            lyrics_compact_pronunciation,
            lyrics_pronounce_latin_words,
            albums_sort_key,
            albums_sort_asc,
            restrictions_movies_rating,
            restrictions_tv_rating,
            allow_explicit_content,
            sing_backend,
            sing_model,
            lyrics_translation_provider,
            lyrics_romanization_provider,
            lyrics_transliteration_target_script,
            lyrics_override_translate_target,
            lyrics_custom_translate_target,
            lyrics_custom_kpoe_url,
            lyrics_gemini_api_key,
            lyrics_gemini_model,
            lyrics_open_router_api_key,
            lyrics_open_router_model,
            lyrics_deepl_api_key,
            library_visible_sections,
            library_section_order,
            cast_tv_visuals,
            cast_tv_preset,
            cast_tv_bitrate_kbps,
            video_cc_language,
            dolby_passthrough,
            cast_local_screen,
            wrapper_enabled,
            wrapper_url,
            lyrics_source_order,
            lyrics_prefer_unison_video,
            lyrics_gemini_romanization_model,
            lyrics_override_gemini_prompt,
            lyrics_custom_gemini_prompt,
            lyrics_override_gemini_romanize_prompt,
            lyrics_custom_gemini_romanize_prompt,
        } => update_settings(SettingsPatch {
            audio_quality,
            sound_check,
            gapless_playback,
            crossfade_mode,
            crossfade_duration_sec,
            lyrics_external_enabled,
            lyrics_offline_romanization,
            color_mode,
            accent_preset,
            increased_contrast,
            reduced_motion,
            download_audio_quality,
            download_dolby_atmos,
            app_language,
            storefront,
            eq_enabled,
            eq_preset,
            eq_bands,
            eq_preamp_db,
            eq_bass_boost,
            eq_clarity,
            eq_spatializer,
            eq_mono_downmix,
            eq_auto_preamp,
            eq_limiter_enabled,
            eq_limiter_ceiling_db,
            eq_band_q,
            eq_balance,
            eq_subsonic_hpf_hz,
            eq_crossfeed,
            eq_bass_freq_hz,
            eq_clarity_freq_hz,
            use_listening_history,
            animated_art,
            lyrics_blur_inactive,
            lyrics_font_size,
            lyrics_prefer_external,
            lyrics_preferred_provider,
            lyrics_provider_order,
            lyrics_cache_strategy,
            listenbrainz_enabled,
            listenbrainz_token,
            listenbrainz_username,
            listenbrainz_scrobble_percent,
            lastfm_enabled,
            lastfm_api_key,
            lastfm_api_secret,
            lastfm_session_key,
            lastfm_username,
            lastfm_scrobble_percent,
            song_cache_enabled,
            song_cache_max_mb,
            lyrics_show_translation,
            lyrics_show_transliteration,
            restrictions_restrict_music_videos,
            startup_route,
            notify_artists_and_shows,
            notify_friends,
            lyrics_relax_scroll,
            lyrics_larger_text_mode,
            lyrics_compact_pronunciation,
            lyrics_pronounce_latin_words,
            albums_sort_key,
            albums_sort_asc,
            restrictions_movies_rating,
            restrictions_tv_rating,
            allow_explicit_content,
            sing_backend,
            sing_model,
            lyrics_translation_provider,
            lyrics_romanization_provider,
            lyrics_transliteration_target_script,
            lyrics_override_translate_target,
            lyrics_custom_translate_target,
            lyrics_custom_kpoe_url,
            lyrics_gemini_api_key,
            lyrics_gemini_model,
            lyrics_open_router_api_key,
            lyrics_open_router_model,
            lyrics_deepl_api_key,
            library_visible_sections,
            library_section_order,
            cast_tv_visuals,
            cast_tv_preset,
            cast_tv_bitrate_kbps,
            video_cc_language,
            dolby_passthrough,
            cast_local_screen,
            wrapper_enabled,
            wrapper_url,
            lyrics_source_order,
            lyrics_prefer_unison_video,
            lyrics_gemini_romanization_model,
            lyrics_override_gemini_prompt,
            lyrics_custom_gemini_prompt,
            lyrics_override_gemini_romanize_prompt,
            lyrics_custom_gemini_romanize_prompt,
        }),
        AndroidCommand::PlayContainer { kind, id, shuffled } => {
            spawn_play_container(kind, id, shuffled)
        }
        AndroidCommand::PlayNext { tracks } => spawn_play_next(tracks),
        AndroidCommand::PlayLater { tracks } => spawn_play_later(tracks),
        AndroidCommand::SetFavorite {
            kind,
            id,
            favorited,
        } => spawn_set_favorite(kind, id, favorited),
        AndroidCommand::AddToLibrary { kind, id } => spawn_add_to_library(kind, id),
        AndroidCommand::CreatePlaylist {
            name,
            description,
            is_public,
        } => spawn_create_playlist(name, description, is_public),
        AndroidCommand::UpdatePlaylist {
            playlist_id,
            name,
            description,
            is_public,
        } => spawn_update_playlist(playlist_id, name, description, is_public),
        AndroidCommand::DeletePlaylist { playlist_id } => spawn_delete_playlist(playlist_id),
        AndroidCommand::AddToPlaylist {
            playlist_id,
            track_id,
            track_kind,
        } => spawn_add_to_playlist(playlist_id, track_id, track_kind),
        AndroidCommand::RemoveFromPlaylist {
            playlist_id,
            track_ids,
        } => spawn_remove_from_playlist(playlist_id, track_ids),
        AndroidCommand::RefreshPlaylistSuggestions {
            playlist_id,
            existing_tracks,
        } => spawn_refresh_playlist_suggestions(playlist_id, existing_tracks),
        AndroidCommand::RemoveFromLibrary { kind, id } => spawn_remove_from_library(kind, id),
        AndroidCommand::DownloadTracks { tracks } => spawn_download_tracks(tracks),
        AndroidCommand::RemoveOfflineDownloads { track_ids } => {
            spawn_remove_offline_downloads(track_ids)
        }
        AndroidCommand::ClearSongCache => {
            shared_controller().clear_song_cache();
            emit_action_result(
                "clearSongCache",
                String::new(),
                true,
                "Song cache cleared".to_owned(),
            );
        }
        AndroidCommand::ClearAllOfflineDownloads => {
            shared_controller().clear_all_offline_downloads();
            emit_offline_status();
            emit_action_result(
                "clearAllOfflineDownloads",
                String::new(),
                true,
                "All offline downloads cleared".to_owned(),
            );
        }
        AndroidCommand::GetOfflineStatus => emit_offline_status(),
        AndroidCommand::ResetSettingsDefaults => {
            let snapshot = {
                let mut guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
                let mut fresh = CoreSettings {
                    auth_storefront: guard.auth_storefront.clone(),
                    ..Default::default()
                };
                fresh.validate(None);
                if let Some(path) = settings_file_path() {
                    let _ = fresh.save_to_path(&path);
                }
                *guard = fresh.clone();
                fresh
            };
            apply_settings_to_controller(&snapshot);
            emit_settings_state(&snapshot);
            emit_action_result(
                "resetSettingsDefaults",
                String::new(),
                true,
                "Settings reset to defaults".to_owned(),
            );
        }
        AndroidCommand::VerifyOfflineLease => {
            shared_controller().record_online_checkin();
            let _ = shared_controller().enforce_offline_lease();
            emit_offline_status();
            emit_action_result(
                "verifyOfflineLease",
                String::new(),
                true,
                "Offline license verified".to_owned(),
            );
        }
        AndroidCommand::ToggleAutoplay => {
            let ctrl = Arc::clone(shared_controller());
            shared_runtime().spawn(async move {
                ctrl.toggle_autoplay().await;
            });
        }
        AndroidCommand::SetRecentSearches { searches } => {
            let snapshot = {
                let mut guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
                guard.recent_searches = searches;
                guard.validate(None);
                if let Some(path) = settings_file_path() {
                    let _ = guard.save_to_path(&path);
                }
                guard.clone()
            };
            emit_settings_state(&snapshot);
        }
        AndroidCommand::SaveSearchHistory { history_json } => {
            if let Some(path) = search_history_file_path() {
                let _ =
                    amuseic_engine::external_lyrics::atomic_write(&path, history_json.as_bytes());
            }
        }
        AndroidCommand::RemoveQueueItem { index } => {
            let ctrl = Arc::clone(shared_controller());
            shared_runtime().spawn(async move {
                ctrl.remove_queue_item(index).await;
            });
        }
        AndroidCommand::MoveQueueItems { indices, slot } => {
            player::move_queue_items(indices, slot);
        }
        AndroidCommand::ClearQueue => {
            let ctrl = Arc::clone(shared_controller());
            shared_runtime().spawn(async move {
                ctrl.clear_upcoming_queue().await;
            });
        }
        AndroidCommand::ClearHistory => {
            let ctrl = Arc::clone(shared_controller());
            shared_runtime().spawn(async move {
                ctrl.clear_history().await;
            });
        }
        AndroidCommand::CreateStation { seed_id, seed_kind } => {
            spawn_create_station(seed_id, seed_kind);
        }
        AndroidCommand::FollowProfile { profile_id } => spawn_follow_profile(profile_id),
        AndroidCommand::UnfollowProfile { profile_id } => spawn_unfollow_profile(profile_id),
        AndroidCommand::ValidateListenbrainzToken { token } => {
            spawn_validate_listenbrainz_token(token);
        }
        AndroidCommand::DisconnectListenbrainz => disconnect_listenbrainz(),
        AndroidCommand::StartLastfmAuth {
            api_key,
            api_secret,
        } => spawn_start_lastfm_auth(api_key, api_secret),
        AndroidCommand::CompleteLastfmAuth {
            api_key,
            api_secret,
            token,
        } => spawn_complete_lastfm_auth(api_key, api_secret, token),
        AndroidCommand::DisconnectLastfm => disconnect_lastfm(),
        AndroidCommand::GetPins => {
            let client = Arc::clone(shared_client());
            let (_, lang) = current_locale();
            shared_runtime().spawn(async move {
                if let Ok(pins) = amuseic_api::pins::get_library_pins(&client, &lang).await {
                    push_android_event(AndroidEventDto::PinsUpdated { pins });
                }
            });
        }
        AndroidCommand::AddPin { id } => {
            let client = Arc::clone(shared_client());
            let (_, lang) = current_locale();
            shared_runtime().spawn(async move {
                match amuseic_api::pins::add_library_pin(
                    &client,
                    &lang,
                    &id,
                    amuseic_api::pins::PollConfig::default(),
                )
                .await
                {
                    Ok(res) => {
                        let ok = matches!(res.status, amuseic_api::pins::PinResultStatus::Success);
                        push_android_event(AndroidEventDto::PinsUpdated { pins: res.pins });
                        emit_action_result(
                            "pin",
                            id,
                            ok,
                            if ok {
                                "Pinned to Library".to_owned()
                            } else {
                                "Maximum pins reached".to_owned()
                            },
                        );
                    }
                    Err(err) => emit_action_result("pin", id, false, err.to_string()),
                }
            });
        }
        AndroidCommand::RemovePin { id } => {
            let client = Arc::clone(shared_client());
            let (_, lang) = current_locale();
            shared_runtime().spawn(async move {
                match amuseic_api::pins::delete_library_pin(
                    &client,
                    &lang,
                    &id,
                    amuseic_api::pins::PollConfig::default(),
                )
                .await
                {
                    Ok(res) => {
                        push_android_event(AndroidEventDto::PinsUpdated { pins: res.pins });
                        emit_action_result("unpin", id, true, "Unpinned".to_owned());
                    }
                    Err(err) => emit_action_result("unpin", id, false, err.to_string()),
                }
            });
        }
        AndroidCommand::LoadLibrarySongsWindow {
            offset,
            sort_key,
            ascending,
        } => spawn_load_library_songs_window(offset, sort_key, ascending),
        AndroidCommand::LoadSocialProfileEditor => spawn_load_social_profile_editor(),
        AndroidCommand::SaveSocialProfile {
            name,
            handle,
            is_private,
            hide_listening_to,
            shared_playlist_ids,
            avatar_mode,
            avatar_image_path,
        } => spawn_save_social_profile(
            name,
            handle,
            is_private,
            hide_listening_to,
            shared_playlist_ids,
            avatar_mode,
            avatar_image_path,
        ),
        AndroidCommand::UploadPlaylistArtwork {
            playlist_id,
            playlist_name,
            image_path,
        } => spawn_upload_playlist_artwork(playlist_id, playlist_name, image_path),
        AndroidCommand::SetPlaylistCoverRecipe {
            playlist_id,
            playlist_name,
            recipe_id,
            palette_json,
        } => spawn_set_playlist_cover_recipe(playlist_id, playlist_name, recipe_id, palette_json),
        AndroidCommand::ReloadLyricsWithProvider { song_id, provider } => {
            spawn_reload_lyrics_with_provider(song_id, provider)
        }
        AndroidCommand::SetSuggestLess {
            kind,
            id,
            suggest_less,
        } => spawn_set_suggest_less(kind, id, suggest_less),
        AndroidCommand::CreatePlaylistFolder { name } => spawn_create_playlist_folder(name),
        AndroidCommand::MovePlaylistToFolder {
            playlist_id,
            folder_id,
        } => spawn_move_playlist_to_folder(playlist_id, folder_id),
        AndroidCommand::ReorderPlaylistTracks {
            playlist_id,
            tracks,
        } => spawn_reorder_playlist_tracks(playlist_id, tracks),
        AndroidCommand::StartPlaylistCollaboration {
            playlist_id,
            playlist_name,
            require_approval,
        } => spawn_start_playlist_collaboration(playlist_id, playlist_name, require_approval),
        AndroidCommand::EndPlaylistCollaboration {
            playlist_id,
            playlist_name,
        } => spawn_end_playlist_collaboration(playlist_id, playlist_name),
        AndroidCommand::JoinPlaylistCollaboration {
            playlist_id,
            invite_url,
        } => spawn_join_playlist_collaboration(playlist_id, invite_url),
        AndroidCommand::LeavePlaylistCollaboration { playlist_id } => {
            spawn_leave_playlist_collaboration(playlist_id)
        }
        AndroidCommand::RemovePlaylistCollaborator {
            playlist_id,
            social_profile_id,
        } => spawn_remove_playlist_collaborator(playlist_id, social_profile_id),
        AndroidCommand::ApprovePlaylistCollaborator {
            playlist_id,
            social_profile_id,
            approve,
        } => spawn_approve_playlist_collaborator(playlist_id, social_profile_id, approve),
        AndroidCommand::ChangePlaylistInviteType {
            playlist_id,
            playlist_name,
            require_approval,
        } => spawn_change_playlist_invite_type(playlist_id, playlist_name, require_approval),
        AndroidCommand::ResetPlaylistInviteLink { playlist_id } => {
            spawn_reset_playlist_invite_link(playlist_id)
        }
        AndroidCommand::ReactToPlaylistTrack {
            playlist_id,
            track_id,
            emoji,
        } => spawn_react_to_playlist_track(playlist_id, track_id, emoji),
        AndroidCommand::SearchSocialProfiles { query } => spawn_search_social_profiles(query),
        AndroidCommand::CancelFollowRequest { profile_id } => {
            spawn_social_moderation("cancelFollowRequest", profile_id, |c, l, p| async move {
                amuseic_api::extended_endpoints::cancel_follow_request(&c, &l, &p).await
            })
        }
        AndroidCommand::AcceptFollowRequest { profile_id } => {
            spawn_social_moderation("acceptFollowRequest", profile_id, |c, l, p| async move {
                amuseic_api::extended_endpoints::accept_follow_request(&c, &l, &p).await
            })
        }
        AndroidCommand::AcceptAllFollowRequests { profile_ids } => {
            spawn_accept_all_follow_requests(profile_ids)
        }
        AndroidCommand::RejectFollowRequest { profile_id } => {
            spawn_social_moderation("rejectFollowRequest", profile_id, |c, l, p| async move {
                amuseic_api::extended_endpoints::reject_follow_request(&c, &l, &p).await
            })
        }
        AndroidCommand::RemoveFollower { profile_id } => {
            spawn_social_moderation("removeFollower", profile_id, |c, l, p| async move {
                amuseic_api::extended_endpoints::remove_follower(&c, &l, &p).await
            })
        }
        AndroidCommand::BlockSocialProfile { profile_id, block } => {
            spawn_block_social_profile(profile_id, block)
        }
        AndroidCommand::RemoveRecommendedFriend { profile_id } => spawn_social_moderation(
            "removeRecommendedFriend",
            profile_id,
            |c, l, p| async move {
                amuseic_api::extended_endpoints::remove_recommended_friend(&c, &l, &p).await
            },
        ),
        AndroidCommand::RefreshSocialBadging => spawn_refresh_social_badging(),
        AndroidCommand::MovePin { id, after_id } => spawn_move_pin(id, after_id),
        AndroidCommand::UpdatePinAction { id, action } => spawn_update_pin_action(id, action),
        AndroidCommand::SetRestrictionsPin { pin } => handle_set_restrictions_pin(pin),
        AndroidCommand::VerifyRestrictionsPin { pin } => handle_verify_restrictions_pin(pin),
        AndroidCommand::ScanCastDevices => spawn_scan_cast_devices(),
        AndroidCommand::ConnectCastDevice { device_id } => spawn_connect_cast_device(device_id),
        AndroidCommand::ConnectCastManual {
            protocol,
            host,
            port,
            name,
        } => spawn_connect_cast_manual(protocol, host, port, name),
        AndroidCommand::DisconnectCast => spawn_disconnect_cast(),
        AndroidCommand::SetCastVolume { volume } => spawn_set_cast_volume(volume),
        AndroidCommand::EnableSing => spawn_enable_sing(),
        AndroidCommand::DisableSing { delete_cache } => handle_disable_sing(delete_cache),
        AndroidCommand::ToggleSingMode => spawn_toggle_sing_mode(),
        AndroidCommand::SetSingVocalLevel { level } => handle_set_sing_vocal_level(level),
        AndroidCommand::LoadSongTags { track_id } => spawn_load_song_tags(track_id),
        AndroidCommand::SaveSongTags {
            track_id,
            daap_id,
            original_json,
            edited_json,
        } => spawn_save_song_tags(track_id, daap_id, original_json, edited_json),
        AndroidCommand::ResolveTrackRoute {
            track_id,
            track_kind,
            target,
            fallback_term,
        } => spawn_resolve_track_route(track_id, track_kind, target, fallback_term),
        AndroidCommand::ResolveArtistRoute { artist_name } => {
            spawn_resolve_artist_route(artist_name)
        }
        AndroidCommand::ResolveCatalogRoute { kind, id, name } => {
            spawn_resolve_catalog_route(kind, id, name)
        }
        AndroidCommand::CloseVideo => {
            shared_runtime().spawn(async move {
                shared_controller().close_video().await;
            });
        }
        AndroidCommand::ReportVideoEnded => {
            shared_runtime().spawn(async move {
                shared_controller().report_video_ended().await;
            });
        }
        AndroidCommand::SyncVideoProgress {
            position_ms,
            duration_ms,
        } => {
            shared_runtime().spawn(async move {
                shared_controller()
                    .sync_video_progress(position_ms, duration_ms)
                    .await;
            });
        }
        AndroidCommand::SyncVideoPlaying { playing } => {
            shared_runtime().spawn(async move {
                shared_controller().sync_video_playing(playing).await;
            });
        }
        AndroidCommand::FetchLyricsSnippet {
            song_id,
            ts_ms,
            te_ms,
            tk,
            fallback_lines,
            title,
            artist,
            album,
            artwork_url,
        } => spawn_fetch_lyrics_snippet(
            song_id,
            ts_ms,
            te_ms,
            tk,
            fallback_lines,
            title,
            artist,
            album,
            artwork_url,
        ),
        AndroidCommand::SearchPlaylistAddTracks { query } => {
            spawn_search_playlist_add_tracks(query)
        }
        AndroidCommand::PlayLibrarySongsShuffled { context_title } => {
            spawn_play_library_songs_shuffled(context_title)
        }
        AndroidCommand::FindLibrarySongs { query } => spawn_find_library_songs(query),
        AndroidCommand::FindLibraryArtists { query } => spawn_find_library_artists(query),
        AndroidCommand::SearchConcertLocations { query } => spawn_search_concert_locations(query),
        AndroidCommand::DownloadContainer { kind, id } => spawn_download_container(kind, id),
        AndroidCommand::RemoveContainerOfflineDownloads { track_ids } => {
            spawn_remove_offline_downloads(track_ids)
        }
        AndroidCommand::LoadSongLyrics { track_id, daap_id } => {
            spawn_load_song_lyrics(track_id, daap_id)
        }
        AndroidCommand::SaveSongLyrics {
            track_id,
            daap_id,
            lyrics,
        } => spawn_save_song_lyrics(track_id, daap_id, lyrics),
        AndroidCommand::UploadSongArtwork {
            track_id,
            daap_id,
            image_path,
        } => spawn_upload_song_artwork(track_id, daap_id, image_path),
    }
}

fn emit_cast_status(st: amuseic_playback::CastStatus) {
    push_android_event(AndroidEventDto::CastStatus {
        active: st.connected,
        connecting: st.connecting,
        device_id: st.device_id,
        device_name: st.device_name,
        protocol: st.protocol,
        error: st.error,
    });
}

fn spawn_scan_cast_devices() {
    push_android_event(AndroidEventDto::CastDevices {
        devices_json: "[]".into(),
        scanning: true,
    });
    shared_runtime().spawn(async move {
        let cast = Arc::clone(amuseic_engine::state::shared_cast_manager());
        let devices = cast.discover(2600).await;
        let json = serde_json::to_string(&devices).unwrap_or_else(|_| "[]".into());
        push_android_event(AndroidEventDto::CastDevices {
            devices_json: json,
            scanning: false,
        });
    });
}

fn spawn_connect_cast_device(device_id: String) {
    push_android_event(AndroidEventDto::CastStatus {
        active: false,
        connecting: true,
        device_id: device_id.clone(),
        device_name: String::new(),
        protocol: String::new(),
        error: String::new(),
    });
    shared_runtime().spawn(async move {
        let cast = Arc::clone(amuseic_engine::state::shared_cast_manager());
        let snap = shared_controller().snapshot().await;
        let (meta, direct_source, sing_on) = amuseic_engine::player::resolve_cast_inputs(&snap);
        let _ = cast
            .connect_by_id(&device_id, meta, direct_source, sing_on, snap.position_ms)
            .await;
        emit_cast_status(cast.status().await);
    });
}

fn spawn_connect_cast_manual(protocol: String, host: String, port: u16, name: String) {
    let Some(proto) = amuseic_playback::CastProtocol::from_str_key(&protocol) else {
        push_android_event(AndroidEventDto::CastStatus {
            active: false,
            connecting: false,
            device_id: String::new(),
            device_name: String::new(),
            protocol,
            error: "Unsupported cast protocol".into(),
        });
        return;
    };
    push_android_event(AndroidEventDto::CastStatus {
        active: false,
        connecting: true,
        device_id: String::new(),
        device_name: name.clone(),
        protocol: proto.as_str_key().into(),
        error: String::new(),
    });
    shared_runtime().spawn(async move {
        let cast = Arc::clone(amuseic_engine::state::shared_cast_manager());
        let snap = shared_controller().snapshot().await;
        let (meta, direct_source, sing_on) = amuseic_engine::player::resolve_cast_inputs(&snap);
        let opt_name = if name.trim().is_empty() {
            None
        } else {
            Some(name)
        };
        let _ = cast
            .connect_manual(
                proto,
                host,
                port,
                opt_name,
                meta,
                direct_source,
                sing_on,
                snap.position_ms,
            )
            .await;
        let devices = cast.devices().await;
        let devices_json = serde_json::to_string(&devices).unwrap_or_else(|_| "[]".into());
        push_android_event(AndroidEventDto::CastDevices {
            devices_json,
            scanning: false,
        });
        emit_cast_status(cast.status().await);
    });
}

fn spawn_disconnect_cast() {
    shared_runtime().spawn(async move {
        let cast = Arc::clone(amuseic_engine::state::shared_cast_manager());
        let st = cast.disconnect().await;
        emit_cast_status(st);
    });
}

fn spawn_set_cast_volume(volume: f32) {
    shared_runtime().spawn(async move {
        amuseic_engine::state::shared_cast_manager()
            .set_volume(volume.clamp(0.0, 1.0))
            .await;
    });
}

fn emit_sing_state(downloading: bool, download_progress: f32, status: impl Into<String>) {
    let eng = shared_hls_backend().sing_engine();
    push_android_event(AndroidEventDto::SingState {
        available: eng.is_available(),
        enabled: eng.is_enabled(),
        downloading,
        download_progress,
        vocal_level: eng.vocal_level(),
        status: status.into(),
    });
}

fn spawn_enable_sing() {
    let (backend_key, model_key) = {
        let guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
        (guard.sing_backend.clone(), guard.sing_model.clone())
    };
    let model_kind = amuseic_playback::SingModelKind::from_str_key(&model_key);
    let backend_mode = amuseic_playback::SingBackendMode::from_str_key(&backend_key);
    shared_hls_backend().set_sing_model_kind(model_kind);
    shared_hls_backend().set_sing_backend_mode(backend_mode);
    let ready_label = amuseic_engine::player::friendly_sing_ready_label(model_kind);
    let eng = shared_hls_backend().sing_engine();
    if eng.is_available() {
        emit_sing_state(false, 1.0, ready_label);
        return;
    }
    let cache_dir = amuseic_engine::player::sing_cache_dir();
    let onnx_name = match model_kind {
        amuseic_playback::SingModelKind::UvrMdxNet => {
            amuseic_engine::player::SING_UVR_ONNX_FILENAME
        }
        amuseic_playback::SingModelKind::HtDemucs => "htdemucs_fp16_v2.onnx",
    };
    let onnx_path = cache_dir.join(onnx_name);
    if onnx_path.is_file() && eng.register_model_path(&onnx_path).is_ok() {
        emit_sing_state(false, 1.0, ready_label);
        return;
    }
    emit_sing_state(true, 0.0, "Downloading Sing model...");
    shared_runtime().spawn(async move {
        let res = amuseic_engine::player::download_sing_model(
            &cache_dir,
            model_kind,
            false,
            &move |frac, status| {
                emit_sing_state(true, frac as f32, status);
            },
        )
        .await;
        match res {
            Ok(_) => emit_sing_state(false, 1.0, ready_label),
            Err(err) => emit_sing_state(false, 0.0, format!("Download failed: {err}")),
        }
    });
}

fn handle_disable_sing(delete_cache: bool) {
    shared_hls_backend().clear_sing_model();
    amuseic_engine::player::spawn_cast_sing_refresh();
    if delete_cache {
        let cache_dir = amuseic_engine::player::sing_cache_dir();
        let _ = std::fs::remove_file(cache_dir.join("htdemucs_fp16_v2.onnx"));
        let _ =
            std::fs::remove_file(cache_dir.join(amuseic_engine::player::SING_UVR_ONNX_FILENAME));
        emit_sing_state(false, 0.0, "Off (model removed)");
    } else {
        emit_sing_state(false, 0.0, "Off");
    }
}

fn spawn_toggle_sing_mode() {
    let eng = Arc::clone(shared_hls_backend().sing_engine());
    if !eng.is_available() {
        spawn_enable_sing();
        return;
    }
    let next = !eng.is_enabled();
    if !next {
        shared_runtime().spawn(async move {
            let _ = tokio::task::spawn_blocking(move || {
                shared_hls_backend().set_sing_enabled(false);
            })
            .await;
            amuseic_engine::player::spawn_cast_sing_refresh();
            emit_sing_state(false, 1.0, "Ready");
        });
        return;
    }
    emit_sing_state(false, 1.0, "Turning on...");
    shared_runtime().spawn(async move {
        let eng_bg = Arc::clone(&eng);
        let active = tokio::task::spawn_blocking(move || {
            shared_hls_backend().set_sing_enabled(true);
            if eng_bg.is_enabled() {
                eng_bg.set_vocal_level(0.10);
                true
            } else {
                false
            }
        })
        .await
        .unwrap_or(false);
        amuseic_engine::player::spawn_cast_sing_refresh();
        emit_sing_state(false, 1.0, if active { "Sing Active" } else { "Ready" });
    });
}

fn handle_set_sing_vocal_level(level: f32) {
    let clamped = level.clamp(0.0, 1.0);
    shared_hls_backend().sing_engine().set_vocal_level(clamped);
    emit_sing_state(
        false,
        1.0,
        if shared_hls_backend().sing_engine().is_enabled() {
            "Sing Active"
        } else {
            "Ready"
        },
    );
}

fn spawn_load_song_tags(track_id: String) {
    let tid = track_id.trim().to_owned();
    if tid.is_empty() {
        push_android_event(AndroidEventDto::SongTagsLoaded {
            track_id: tid,
            daap_id: 0,
            tags_json: String::new(),
            loading: false,
            error: "Missing track ID".into(),
        });
        return;
    }
    push_android_event(AndroidEventDto::SongTagsLoaded {
        track_id: tid.clone(),
        daap_id: 0,
        tags_json: String::new(),
        loading: true,
        error: String::new(),
    });
    shared_runtime().spawn_blocking(move || {
        let store = shared_library_store();
        let Some(daap_id) = store.daap_id_for_song(&tid) else {
            push_android_event(AndroidEventDto::SongTagsLoaded {
                track_id: tid,
                daap_id: 0,
                tags_json: String::new(),
                loading: false,
                error: "Song must be in your synced Apple Music library to edit info.".into(),
            });
            return;
        };
        let mut cached: std::collections::HashMap<u32, amuseic_apple_auth::DaapSongTags> =
            store.song_tags(&[daap_id]);
        if let Some(tags) = cached.remove(&daap_id) {
            let json = serde_json::to_string(&tags).unwrap_or_default();
            push_android_event(AndroidEventDto::SongTagsLoaded {
                track_id: tid,
                daap_id,
                tags_json: json,
                loading: false,
                error: String::new(),
            });
            return;
        }
        let mut fetched: Option<amuseic_apple_auth::DaapSongTags> = None;
        let res = shared_hls_backend()
            .apple_store()
            .daap_song_tags(&[daap_id], &mut |id, tags| {
                store.save_song_tags([(id, tags)], &[], false);
                if id == daap_id {
                    fetched = Some(tags.clone());
                }
                true
            });
        match res {
            Ok(list) => {
                let tags = fetched.or_else(|| list.into_iter().next());
                if let Some(tags) = tags {
                    let json = serde_json::to_string(&tags).unwrap_or_default();
                    push_android_event(AndroidEventDto::SongTagsLoaded {
                        track_id: tid,
                        daap_id,
                        tags_json: json,
                        loading: false,
                        error: String::new(),
                    });
                } else {
                    push_android_event(AndroidEventDto::SongTagsLoaded {
                        track_id: tid,
                        daap_id,
                        tags_json: String::new(),
                        loading: false,
                        error: "Could not load song metadata from Apple Music.".into(),
                    });
                }
            }
            Err(err) => {
                push_android_event(AndroidEventDto::SongTagsLoaded {
                    track_id: tid,
                    daap_id,
                    tags_json: String::new(),
                    loading: false,
                    error: format!("Could not load song metadata: {err}"),
                });
            }
        }
    });
}

fn spawn_save_song_tags(
    track_id: String,
    daap_id: u32,
    original_json: String,
    edited_json: String,
) {
    shared_runtime().spawn_blocking(move || {
        let original: amuseic_apple_auth::DaapSongTags = match serde_json::from_str(&original_json)
        {
            Ok(v) => v,
            Err(err) => {
                emit_action_result(
                    "saveSongTags",
                    track_id,
                    false,
                    format!("Invalid original tags: {err}"),
                );
                return;
            }
        };
        let edited: amuseic_apple_auth::DaapSongTags = match serde_json::from_str(&edited_json) {
            Ok(v) => v,
            Err(err) => {
                emit_action_result(
                    "saveSongTags",
                    track_id,
                    false,
                    format!("Invalid edited tags: {err}"),
                );
                return;
            }
        };
        if original == edited {
            emit_action_result("saveSongTags", track_id, true, "No changes to save.".into());
            return;
        }
        let edits = [amuseic_apple_auth::DaapSongTagsEdit {
            daap_id,
            original,
            edited: edited.clone(),
        }];
        let mut saved = false;
        let res = shared_hls_backend()
            .apple_store()
            .daap_edit_song_tags(&edits, &mut |id| {
                if id == daap_id {
                    saved = true;
                }
            });
        match res {
            Ok(_) if saved => {
                shared_library_store().save_song_tags([(daap_id, &edited)], &[], false);
                emit_action_result("saveSongTags", track_id, true, "Song info updated.".into());
            }
            Ok(_) => {
                emit_action_result(
                    "saveSongTags",
                    track_id,
                    false,
                    "Apple Music did not confirm the edit.".into(),
                );
            }
            Err(err) => {
                emit_action_result(
                    "saveSongTags",
                    track_id,
                    false,
                    format!("Could not save song info: {err}"),
                );
            }
        }
    });
}

fn encode_query_component(input: &str) -> String {
    let mut out = String::with_capacity(input.len());
    for b in input.bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
            out.push(b as char);
        } else {
            out.push_str(&format!("%{b:02X}"));
        }
    }
    out
}

fn route_for_resolved_id(is_album: bool, id: &str) -> Option<String> {
    let id = id.trim();
    if id.is_empty() {
        return None;
    }
    let is_lib = id.starts_with("l.") || id.starts_with("r.");
    Some(match (is_album, is_lib) {
        (true, true) => format!("/library/album/{id}"),
        (true, false) => format!("/album/{id}"),
        (false, true) => format!("/library/artist/{id}"),
        (false, false) => format!("/artist/{id}"),
    })
}

fn spawn_resolve_track_route(
    track_id: String,
    track_kind: String,
    target: String,
    fallback_term: String,
) {
    let tid = track_id.trim().to_owned();
    let tkind = track_kind.trim().to_owned();
    let is_album = target.trim().eq_ignore_ascii_case("album");
    let fallback = fallback_term.trim().to_owned();
    if tid.is_empty() && fallback.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let (sf, lang) = current_locale();
        let mut route = if !tid.is_empty() {
            let (artist_id, album_id) =
                amuseic_api::endpoints::fetch_track_relations(&client, &sf, &lang, &tid, &tkind)
                    .await;
            let resolved_id = if is_album { album_id } else { artist_id };
            route_for_resolved_id(is_album, &resolved_id)
        } else {
            None
        };
        if route.is_none()
            && !is_album
            && !fallback.is_empty()
            && let Some(aid) =
                amuseic_api::endpoints::resolve_artist_id_by_name(&client, &sf, &lang, &fallback)
                    .await
        {
            route = route_for_resolved_id(false, &aid);
        }
        if route.is_none() && !fallback.is_empty() {
            route = Some(format!(
                "/search?term={}",
                encode_query_component(&fallback)
            ));
        }
        if let Some(route) = route {
            push_android_event(AndroidEventDto::ResolvedRoute { route });
        }
    });
}

fn spawn_resolve_artist_route(artist_name: String) {
    let name = artist_name.trim().to_owned();
    if name.is_empty() {
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let (sf, lang) = current_locale();
        let route = if let Some(aid) =
            amuseic_api::endpoints::resolve_artist_id_by_name(&client, &sf, &lang, &name).await
        {
            format!("/artist/{aid}")
        } else {
            format!("/search?term={}", encode_query_component(&name))
        };
        push_android_event(AndroidEventDto::ResolvedRoute { route });
    });
}

fn spawn_resolve_catalog_route(kind: String, id: String, name: String) {
    let is_album = kind.contains("album");
    let lib_kind = if is_album {
        amuseic_musickit::library_store::LibraryDetailKind::Album
    } else {
        amuseic_musickit::library_store::LibraryDetailKind::Artist
    };
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let (sf, lang) = current_locale();
        let store = shared_library_store();
        let saved = store.get_detail(lib_kind, &id, &lang);
        let saved_id = saved.as_ref().map_or("", |p| p.catalog_id.as_str());
        let mut route = if !saved_id.is_empty() {
            if is_album {
                format!("/album/{saved_id}")
            } else {
                format!("/artist/{saved_id}")
            }
        } else {
            String::new()
        };
        if route.is_empty() {
            let local = if is_album {
                store.local_album_detail(&id)
            } else {
                store.local_artist_detail(&id)
            };
            let songs = local.or(saved).map(|p| p.tracks).unwrap_or_default();
            for tr in &songs {
                let tid = if !tr.catalog_id.is_empty() {
                    tr.catalog_id.as_str()
                } else {
                    tr.id.as_str()
                };
                if tid.is_empty() {
                    continue;
                }
                let (aid, albid) = amuseic_api::endpoints::fetch_track_relations(
                    &client, &sf, &lang, tid, "songs",
                )
                .await;
                let resolved = if is_album { albid } else { aid };
                if let Some(r) = route_for_resolved_id(is_album, &resolved) {
                    route = r;
                    break;
                }
            }
        }
        if route.is_empty()
            && !is_album
            && !name.trim().is_empty()
            && let Some(aid) =
                amuseic_api::endpoints::resolve_artist_id_by_name(&client, &sf, &lang, name.trim())
                    .await
        {
            route = format!("/artist/{aid}");
        }
        if route.is_empty() && !name.trim().is_empty() {
            route = format!("/search?term={}", encode_query_component(name.trim()));
        }
        if !route.is_empty() {
            push_android_event(AndroidEventDto::ResolvedRoute { route });
        }
    });
}

#[allow(clippy::too_many_arguments)]
fn spawn_fetch_lyrics_snippet(
    song_id: String,
    ts_ms: u64,
    te_ms: u64,
    tk: String,
    fallback_lines: Vec<String>,
    title: String,
    artist: String,
    album: String,
    artwork_url: String,
) {
    shared_runtime().spawn(async move {
        let req = amuseic_engine::lyrics::LyricsSnippetRequest {
            song_id: song_id.clone(),
            ts_ms,
            te_ms: te_ms.max(ts_ms),
            tk,
            fallback_lines,
            title,
            artist,
            album,
            artwork_url,
        };
        let payload = amuseic_engine::lyrics::fetch_lyrics_snippet(req).await;
        let payload_json = serde_json::to_string(&payload).unwrap_or_else(|_| "{}".into());
        push_android_event(AndroidEventDto::LyricsSnippetLoaded {
            song_id,
            payload_json,
        });
    });
}

fn spawn_search_playlist_add_tracks(query: String) {
    let q = query.trim().to_owned();
    if q.is_empty() {
        push_android_event(AndroidEventDto::PlaylistAddSearchResults {
            query: q,
            tracks_json: "[]".into(),
        });
        return;
    }
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let (sf, lang) = current_locale();
        let tracks_json = match amuseic_api::extended_endpoints::search_songs_for_playlist(
            &client, &sf, &lang, &q,
        )
        .await
        {
            Ok(val) => serde_json::to_string(&val).unwrap_or_else(|_| "[]".into()),
            Err(_) => "[]".to_owned(),
        };
        push_android_event(AndroidEventDto::PlaylistAddSearchResults {
            query: q,
            tracks_json,
        });
    });
}

fn spawn_play_library_songs_shuffled(context_title: String) {
    let client = Arc::clone(shared_client());
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        let (sf, lang) = current_locale();
        ctrl.set_locale(&sf, &lang).await;
        let cached = shared_library_store().songs_all();
        let songs = match cached {
            Some(songs) => songs,
            None => {
                match amuseic_api::endpoints::fetch_library_song_tracks(&client, &lang, None).await
                {
                    Ok(songs) => {
                        shared_library_store().save_songs_shared(Arc::clone(&songs));
                        songs
                    }
                    Err(err) => {
                        emit_action_result(
                            "playLibrarySongsShuffled",
                            String::new(),
                            false,
                            err.to_string(),
                        );
                        return;
                    }
                }
            }
        };
        let skip_explicit =
            !ctrl.allow_explicit_content() && songs.iter().any(|song| !song.is_explicit());
        let items: Vec<TrackItem> = songs
            .iter()
            .filter(|song| !(skip_explicit && song.is_explicit()))
            .map(|song| song.to_track())
            .collect();
        if items.is_empty() {
            emit_action_result(
                "playLibrarySongsShuffled",
                String::new(),
                false,
                "No songs in library.".into(),
            );
            return;
        }
        let ctx = Some(context_title).filter(|s| !s.trim().is_empty());
        if let Err(err) = ctrl.play_tracks(items, 0, true, ctx).await {
            emit_action_result(
                "playLibrarySongsShuffled",
                String::new(),
                false,
                err.to_string(),
            );
        }
    });
}

fn spawn_find_library_songs(query: String) {
    shared_runtime().spawn_blocking(move || {
        let tracks_json = shared_library_store()
            .songs_containing(&query, 200)
            .and_then(|songs| serde_json::to_string(&songs).ok())
            .unwrap_or_else(|| "[]".into());
        push_android_event(AndroidEventDto::LibrarySongsFound { query, tracks_json });
    });
}

fn spawn_find_library_artists(query: String) {
    shared_runtime().spawn_blocking(move || {
        let artist_ids = shared_library_store()
            .artists_matching(&query)
            .unwrap_or_default();
        push_android_event(AndroidEventDto::LibraryArtistsFound { query, artist_ids });
    });
}

fn encode_geohash(lat: f64, lon: f64, precision: usize) -> String {
    const BASE32: &[u8] = b"0123456789bcdefghjkmnpqrstuvwxyz";
    let mut lat_min = -90.0_f64;
    let mut lat_max = 90.0_f64;
    let mut lon_min = -180.0_f64;
    let mut lon_max = 180.0_f64;
    let mut is_lon = true;
    let mut bit = 0u8;
    let mut ch = 0usize;
    let mut out = String::with_capacity(precision);
    while out.len() < precision {
        if is_lon {
            let mid = (lon_min + lon_max) * 0.5;
            if lon >= mid {
                ch = (ch << 1) | 1;
                lon_min = mid;
            } else {
                ch <<= 1;
                lon_max = mid;
            }
        } else {
            let mid = (lat_min + lat_max) * 0.5;
            if lat >= mid {
                ch = (ch << 1) | 1;
                lat_min = mid;
            } else {
                ch <<= 1;
                lat_max = mid;
            }
        }
        is_lon = !is_lon;
        bit += 1;
        if bit == 5 {
            out.push(BASE32[ch] as char);
            bit = 0;
            ch = 0;
        }
    }
    out
}

fn spawn_search_concert_locations(query: String) {
    let q = query.trim().to_owned();
    if q.len() < 2 {
        push_android_event(AndroidEventDto::ConcertLocationsFound {
            query: q,
            locations_json: "[]".into(),
        });
        return;
    }
    let http = shared_client().http().clone();
    let (_, lang) = current_locale();
    shared_runtime().spawn(async move {
        let mut results: Vec<serde_json::Value> = Vec::new();
        let resp = http
            .get("https://nominatim.openstreetmap.org/search")
            .header("User-Agent", "AMuseic/1.0 (Apple Music Android Client)")
            .header("Accept-Language", &lang)
            .query(&[
                ("format", "json"),
                ("addressdetails", "1"),
                ("limit", "6"),
                ("q", q.as_str()),
            ])
            .send()
            .await;
        if let Ok(r) = resp
            && let Ok(arr) = r.json::<Vec<serde_json::Value>>().await
        {
            for item in arr {
                let display_name = item
                    .get("display_name")
                    .and_then(|v| v.as_str())
                    .unwrap_or_default();
                let short_name = item
                    .get("name")
                    .and_then(|v| v.as_str())
                    .filter(|s| !s.is_empty())
                    .unwrap_or_else(|| display_name.split(',').next().unwrap_or(display_name));
                let lat = item
                    .get("lat")
                    .and_then(|v| v.as_str())
                    .and_then(|s| s.parse::<f64>().ok())
                    .unwrap_or(0.0);
                let lon = item
                    .get("lon")
                    .and_then(|v| v.as_str())
                    .and_then(|s| s.parse::<f64>().ok())
                    .unwrap_or(0.0);
                if !display_name.is_empty() {
                    let geohash = encode_geohash(lat, lon, 4);
                    results.push(serde_json::json!({
                        "name": short_name,
                        "display_name": display_name,
                        "lat": lat,
                        "lon": lon,
                        "geohash": geohash,
                    }));
                }
            }
        }
        let locations_json = serde_json::to_string(&results).unwrap_or_else(|_| "[]".into());
        push_android_event(AndroidEventDto::ConcertLocationsFound {
            query: q,
            locations_json,
        });
    });
}

fn spawn_download_container(kind: String, id: String) {
    let client = Arc::clone(shared_client());
    shared_runtime().spawn(async move {
        let (sf, lang) = current_locale();
        let tracks = match kind.as_str() {
            "albums" | "album" => amuseic_api::endpoints::fetch_album(&client, &sf, &lang, &id)
                .await
                .map(|p| p.tracks),
            "library-albums" => amuseic_api::endpoints::fetch_library_album_detail_for_storefront(
                &client, &sf, &lang, &id,
            )
            .await
            .map(|p| p.tracks),
            "playlists" | "playlist" => {
                amuseic_api::endpoints::fetch_playlist(&client, &sf, &lang, &id)
                    .await
                    .map(|p| p.tracks)
            }
            "library-playlists" => {
                amuseic_api::endpoints::fetch_library_playlist_detail(&client, &lang, &id)
                    .await
                    .map(|p| p.tracks)
            }
            _ => Ok(Vec::new()),
        };
        match tracks {
            Ok(list) if !list.is_empty() => {
                let count = list.len();
                spawn_download_tracks(list);
                emit_action_result(
                    "downloadContainer",
                    id,
                    true,
                    format!("Downloading {count} tracks..."),
                );
            }
            Ok(_) => emit_action_result(
                "downloadContainer",
                id,
                false,
                "No downloadable tracks found.".into(),
            ),
            Err(err) => emit_action_result(
                "downloadContainer",
                id,
                false,
                format!("Download failed: {err}"),
            ),
        }
    });
}

fn spawn_load_song_lyrics(track_id: String, daap_id: u32) {
    shared_runtime().spawn_blocking(move || {
        match shared_hls_backend().apple_store().daap_song_lyrics(daap_id) {
            Ok(text) => {
                let normalized = text
                    .unwrap_or_default()
                    .replace("\r\n", "\n")
                    .replace('\r', "\n");
                push_android_event(AndroidEventDto::SongCustomLyricsLoaded {
                    track_id,
                    daap_id,
                    lyrics: normalized,
                    error: String::new(),
                });
            }
            Err(err) => {
                push_android_event(AndroidEventDto::SongCustomLyricsLoaded {
                    track_id,
                    daap_id,
                    lyrics: String::new(),
                    error: format!("Could not load song lyrics: {err}"),
                });
            }
        }
    });
}

fn spawn_save_song_lyrics(track_id: String, daap_id: u32, lyrics: String) {
    shared_runtime().spawn_blocking(move || {
        match shared_hls_backend()
            .apple_store()
            .upload_song_lyrics(daap_id, &lyrics)
        {
            Ok(()) => {
                shared_library_store().save_song_lyrics(daap_id, "", &lyrics);
                emit_action_result(
                    "saveSongLyrics",
                    track_id,
                    true,
                    "Custom lyrics saved.".into(),
                );
            }
            Err(err) => emit_action_result(
                "saveSongLyrics",
                track_id,
                false,
                format!("Could not save lyrics: {err}"),
            ),
        }
    });
}

fn spawn_upload_song_artwork(track_id: String, daap_id: u32, image_path: String) {
    shared_runtime().spawn_blocking(move || {
        let bytes = match std::fs::read(&image_path) {
            Ok(b) => b,
            Err(err) => {
                emit_action_result(
                    "uploadSongArtwork",
                    track_id,
                    false,
                    format!("Could not read image: {err}"),
                );
                return;
            }
        };
        match shared_hls_backend()
            .apple_store()
            .upload_song_artwork(&[daap_id], &bytes)
        {
            Ok(()) => emit_action_result(
                "uploadSongArtwork",
                track_id,
                true,
                "Song cover updated.".into(),
            ),
            Err(err) => emit_action_result(
                "uploadSongArtwork",
                track_id,
                false,
                format!("Could not upload song cover: {err}"),
            ),
        }
    });
}

fn read_jstring(env: &mut JNIEnv, value: &JString) -> Option<String> {
    env.get_string(value).ok().map(Into::into)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_amuseic_app_bridge_AmuseicEngineNative_nativeInit(
    mut env: JNIEnv,
    _class: JClass,
    context: JObject,
    data_dir: JString,
    cache_dir: JString,
    preferred_lang: JString,
) -> jboolean {
    install_panic_hook();
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        #[cfg(target_os = "android")]
        {
            init_android_ndk_context(&env, &context);
            init_keystore_crypto(&mut env);
        }
        #[cfg(not(target_os = "android"))]
        let _ = &context;

        let Some(data_dir_str) = read_jstring(&mut env, &data_dir) else {
            return 0;
        };
        let Some(cache_dir_str) = read_jstring(&mut env, &cache_dir) else {
            return 0;
        };
        let preferred_language = read_jstring(&mut env, &preferred_lang)
            .map(|s| s.trim().to_owned())
            .filter(|s| !s.is_empty());

        let data_path = PathBuf::from(data_dir_str);
        let cache_path = PathBuf::from(cache_dir_str);
        let _ = std::fs::create_dir_all(&data_path);
        let _ = std::fs::create_dir_all(&cache_path);

        let creds: Arc<dyn CredentialStore> = Arc::new(AndroidFileCredentialStore::new(
            data_path.join("credentials.json"),
        ));
        let ctx = PlatformContext {
            data_dir: Some(data_path.clone()),
            instance_data_dir: Some(data_path),
            cache_dir: cache_path,
            credential_store: creds,
            preferred_language,
            hidden_window_mode: false,
            saved_lyrics_loader: Some(Arc::new(android_saved_lyrics)),
        };

        let _ = init_platform(ctx);
        #[cfg(target_os = "android")]
        shared_controller().disable_os_media_controls();
        let initial_settings = {
            let mut guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
            if let Some(path) = settings_file_path() {
                *guard = CoreSettings::load_from_path(&path);
            }
            guard.clone()
        };
        if !initial_settings.auth_storefront.trim().is_empty() {
            set_shared_storefront(&initial_settings.auth_storefront.trim().to_ascii_lowercase());
        }
        let saved_lang = initial_settings.app_language.trim();
        if !saved_lang.is_empty() && !saved_lang.eq_ignore_ascii_case("auto") {
            let (sf, _) = current_locale();
            set_shared_locale(&sf, saved_lang);
        }
        apply_settings_to_controller(&initial_settings);
        let _ = shared_controller().enforce_offline_lease();
        let sing_kind = amuseic_playback::SingModelKind::from_str_key(&initial_settings.sing_model);
        let sing_backend =
            amuseic_playback::SingBackendMode::from_str_key(&initial_settings.sing_backend);
        shared_hls_backend().set_sing_model_kind(sing_kind);
        shared_hls_backend().set_sing_backend_mode(sing_backend);
        let sing_onnx_name = match sing_kind {
            amuseic_playback::SingModelKind::UvrMdxNet => {
                amuseic_engine::player::SING_UVR_ONNX_FILENAME
            }
            amuseic_playback::SingModelKind::HtDemucs => "htdemucs_fp16_v2.onnx",
        };
        let sing_onnx_path = amuseic_engine::player::sing_cache_dir().join(sing_onnx_name);
        if sing_onnx_path.is_file() {
            amuseic_engine::player::init_sing_model(&sing_onnx_path);
        }
        emit_settings_state(&initial_settings);
        emit_sing_state(
            false,
            if shared_hls_backend().sing_engine().is_available() {
                1.0
            } else {
                0.0
            },
            if shared_hls_backend().sing_engine().is_available() {
                "Ready"
            } else {
                "Off"
            },
        );
        emit_search_history();
        emit_offline_status();
        start_event_pump();
        start_playback_pump();
        let was_authorized = restore_local_session_sync();
        spawn_session_restore(was_authorized);
        1
    }))
    .unwrap_or(0)
}

#[derive(Debug, Serialize)]
struct RouteEnvelope {
    ok: bool,
    #[serde(skip_serializing_if = "Option::is_none")]
    page: Option<PageData>,
    #[serde(skip_serializing_if = "Option::is_none")]
    error: Option<String>,
}

fn encode_route_envelope(result: Result<PageData, String>) -> String {
    let envelope = match result {
        Ok(page) => RouteEnvelope {
            ok: true,
            page: Some(page),
            error: None,
        },
        Err(error) => RouteEnvelope {
            ok: false,
            page: None,
            error: Some(error),
        },
    };
    serde_json::to_string(&envelope).unwrap_or_else(|e| format!(r#"{{"ok":false,"error":"{e}"}}"#))
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_amuseic_app_bridge_AmuseicEngineNative_nativeLoadRouteJson<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    path: JString<'local>,
) -> JString<'local> {
    let json = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let Some(path_str) = read_jstring(&mut env, &path) else {
            return r#"{"ok":false,"error":"invalid route path"}"#.to_owned();
        };
        let route = Route::parse(&path_str);
        let song_sort = {
            let guard = shared_settings().lock().unwrap_or_else(|e| e.into_inner());
            SongSort::parse(&guard.songs_sort_key, guard.songs_sort_asc).unwrap_or_default()
        };
        let outcome = shared_runtime().block_on(load_route_page(route, song_sort));
        let rt_handle = shared_runtime().handle();
        let mapped = outcome.result.map(|mut page| {
            if !page.video_url.is_empty() {
                page.video_url =
                    animated_artwork_cache::cached_url(&page.video_url, 720, rt_handle);
            }
            if !page.video_url_mobile.is_empty() {
                page.video_url_mobile =
                    animated_artwork_cache::cached_url(&page.video_url_mobile, 720, rt_handle);
            }
            for shelf in &mut page.shelves {
                for item in &mut shelf.items {
                    if !item.video_url.is_empty() {
                        item.video_url =
                            animated_artwork_cache::cached_url(&item.video_url, 720, rt_handle);
                    }
                    if !item.video_url_mobile.is_empty() {
                        item.video_url_mobile = animated_artwork_cache::cached_url(
                            &item.video_url_mobile,
                            720,
                            rt_handle,
                        );
                    }
                }
            }
            page
        });
        encode_route_envelope(mapped)
    }))
    .unwrap_or_else(|payload| {
        let msg = panic_payload_message(payload);
        encode_route_envelope(Err(format!("native panic: {msg}")))
    });
    env.new_string(json).unwrap_or_else(|_| JString::default())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_amuseic_app_bridge_AmuseicEngineNative_nativeDispatchCommand(
    mut env: JNIEnv,
    _class: JClass,
    command_json: JString,
) -> jboolean {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let Some(raw) = read_jstring(&mut env, &command_json) else {
            return 0;
        };
        let Ok(cmd) = serde_json::from_str::<AndroidCommand>(&raw) else {
            return 0;
        };
        handle_command(cmd);
        1
    }))
    .unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_amuseic_app_bridge_AmuseicEngineNative_nativePollEventsJson<
    'local,
>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    let json = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let drained: Vec<AndroidEventDto> = {
            let mut q = event_queue().lock().unwrap_or_else(|e| e.into_inner());
            q.drain(..).collect()
        };
        serde_json::to_string(&drained).unwrap_or_else(|_| "[]".to_owned())
    }))
    .unwrap_or_else(|_| "[]".to_owned());
    env.new_string(json).unwrap_or_else(|_| JString::default())
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_amuseic_app_bridge_AmuseicEngineNative_nativeSearchSuggestionsJson<
    'local,
>(
    mut env: JNIEnv<'local>,
    _class: JClass<'local>,
    query: JString<'local>,
    scope: JString<'local>,
) -> JString<'local> {
    let json = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let q = read_jstring(&mut env, &query).unwrap_or_default();
        let trimmed = q.trim();
        if trimmed.is_empty() {
            return "[]".to_owned();
        }
        let sc = read_jstring(&mut env, &scope).unwrap_or_else(|| "apple_music".to_owned());
        if sc == "library" {
            let mut items: Vec<amuseic_api::endpoints::SearchSuggestionItem> = Vec::new();
            let mut seen = std::collections::HashSet::new();
            if let Some(page) = shared_library_store().search_local(trimmed) {
                for shelf in page.shelves {
                    for l in shelf.items {
                        if items.len() >= 10 {
                            break;
                        }
                        if !seen.insert((l.kind.clone(), l.id.clone())) {
                            continue;
                        }
                        items.push(amuseic_api::endpoints::SearchSuggestionItem {
                            kind: l.kind,
                            id: l.id,
                            title: l.title.clone(),
                            subtitle: l.subtitle,
                            artwork_url: l.artwork_url,
                            route: l.route_path,
                            search_term: l.title,
                        });
                    }
                    for t in shelf.tracks {
                        if items.len() >= 10 {
                            break;
                        }
                        let kind = if t.kind.is_empty() {
                            "library-songs".to_owned()
                        } else {
                            t.kind
                        };
                        if !seen.insert((kind.clone(), t.id.clone())) {
                            continue;
                        }
                        let route = if !t.album_id.is_empty() {
                            format!("/library/album/{}", t.album_id)
                        } else {
                            format!("/song/{}", t.id)
                        };
                        let subtitle = if !t.artist_name.is_empty() {
                            format!("Song \u{00B7} {}", t.artist_name)
                        } else {
                            "Song".to_owned()
                        };
                        items.push(amuseic_api::endpoints::SearchSuggestionItem {
                            kind,
                            id: t.id,
                            title: t.title.clone(),
                            subtitle,
                            artwork_url: t.artwork_url,
                            route,
                            search_term: t.title,
                        });
                    }
                }
            }
            return serde_json::to_string(&items).unwrap_or_else(|_| "[]".to_owned());
        }
        let client = Arc::clone(shared_client());
        let (sf, lang) = current_locale();
        let list = shared_runtime()
            .block_on(amuseic_api::endpoints::fetch_search_suggestion_items(
                &client, &sf, &lang, trimmed,
            ))
            .unwrap_or_default();
        serde_json::to_string(&list).unwrap_or_else(|_| "[]".to_owned())
    }))
    .unwrap_or_else(|_| "[]".to_owned());
    env.new_string(json).unwrap_or_else(|_| JString::default())
}

const AUDIO_RELEASE_TAU: f64 = 0.28;
const AUDIO_BASELINE_TAU: f64 = 0.65;

struct AudioEnergyState {
    env: [f64; 4],
    base: [f64; 4],
    last_time: Option<std::time::Instant>,
}

fn poll_audio_energy() -> [f32; 4] {
    static STATE: OnceLock<Mutex<AudioEnergyState>> = OnceLock::new();
    let raw = amuseic_playback::loudness::current_backdrop_energy();
    let mut st = STATE
        .get_or_init(|| {
            Mutex::new(AudioEnergyState {
                env: [0.0; 4],
                base: [0.0; 4],
                last_time: None,
            })
        })
        .lock()
        .unwrap_or_else(|e| e.into_inner());
    let now = std::time::Instant::now();
    let dt = st
        .last_time
        .map(|prev| now.duration_since(prev).as_secs_f64().clamp(0.0, 0.1))
        .unwrap_or(1.0 / 30.0);
    st.last_time = Some(now);
    let release = (-dt / AUDIO_RELEASE_TAU).exp();
    let base_alpha = 1.0 - (-dt / AUDIO_BASELINE_TAU).exp();
    let mut out = [0.0f32; 4];
    for i in 0..4 {
        let level = if raw[i].is_finite() {
            raw[i].clamp(0.0, 1.0)
        } else {
            0.0
        };
        let base = st.base[i] + (level - st.base[i]) * base_alpha;
        st.base[i] = base;
        let flux = if level > base {
            (level - base) * 2.2
        } else {
            0.0
        };
        let driven = (level * 0.6 + flux).min(1.0);
        let prev = st.env[i];
        let next = if driven > prev {
            driven
        } else {
            prev * release + driven * (1.0 - release)
        };
        let clamped = if next > 0.0001 { next } else { 0.0 };
        st.env[i] = clamped;
        out[i] = clamped as f32;
    }
    out
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_amuseic_app_bridge_AmuseicEngineNative_nativePollAudioEnergy(
    env: JNIEnv,
    _class: JClass,
    out: JFloatArray,
) -> jboolean {
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
        let energy = poll_audio_energy();
        if env.set_float_array_region(&out, 0, &energy).is_ok() {
            1
        } else {
            0
        }
    }))
    .unwrap_or(0)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_amuseic_app_bridge_AmuseicEngineNative_nativeVersion<'local>(
    env: JNIEnv<'local>,
    _class: JClass<'local>,
) -> JString<'local> {
    env.new_string(env!("CARGO_PKG_VERSION"))
        .unwrap_or_else(|_| JString::default())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn credential_store_round_trips_on_disk() {
        let dir =
            std::env::temp_dir().join(format!("amuseic-android-creds-test-{}", std::process::id()));
        let path = dir.join("credentials.json");
        let _ = std::fs::remove_dir_all(&dir);

        let store = AndroidFileCredentialStore::new(path.clone());
        store.set(StorageKey::UserToken, "tok-123");
        store.set(StorageKey::StorefrontCountryCode, "us");
        assert_eq!(store.get(StorageKey::UserToken).as_deref(), Some("tok-123"));

        let reloaded = AndroidFileCredentialStore::new(path.clone());
        assert_eq!(
            reloaded.get(StorageKey::UserToken).as_deref(),
            Some("tok-123")
        );
        assert_eq!(
            reloaded.get(StorageKey::StorefrontCountryCode).as_deref(),
            Some("us")
        );

        reloaded.remove(StorageKey::UserToken);
        let reloaded_after_remove = AndroidFileCredentialStore::new(path);
        assert_eq!(reloaded_after_remove.get(StorageKey::UserToken), None);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn android_command_json_parses_all_variants() {
        let samples = [
            r#"{"type":"clearLyricsCache"}"#,
            r#"{"type":"clearAnimatedArtworkCache"}"#,
            r#"{"type":"setLocale","storefront":"us","language":"en-US"}"#,
            r#"{"type":"setStorefront","storefront":"jp"}"#,
            r#"{"type":"syncLibrary","force_full":true}"#,
            r#"{"type":"resetLibrarySync"}"#,
            r#"{"type":"togglePlay"}"#,
            r#"{"type":"pause"}"#,
            r#"{"type":"nextTrack"}"#,
            r#"{"type":"previousTrack"}"#,
            r#"{"type":"seekMs","position_ms":42000}"#,
            r#"{"type":"toggleShuffle"}"#,
            r#"{"type":"cycleRepeat"}"#,
            r#"{"type":"signInAppleAccount","email":"user@example.com","password":"secret"}"#,
            r#"{"type":"signInAppleAccount","email":"user@example.com","password":"secret","otp":"123456"}"#,
            r#"{"type":"submitAppleAccount2fa","code":"654321"}"#,
            r#"{"type":"cancelAppleAccount2fa"}"#,
            r#"{"type":"importUserToken","token":"mut-tok","storefront":"id"}"#,
            r#"{"type":"importUserToken","token":"mut-tok"}"#,
            r#"{"type":"signOut"}"#,
            r#"{"type":"playTracks","tracks":[],"start_index":0,"shuffled":false}"#,
            r#"{"type":"playQueueIndex","index":2}"#,
            r#"{"type":"loadLyrics","song_id":"123456"}"#,
            r#"{"type":"updateSettings","audio_quality":"hires_lossless","sound_check":true,"crossfade_mode":"manual","crossfade_duration_sec":6}"#,
            r#"{"type":"playNext","tracks":[]}"#,
            r#"{"type":"playLater","tracks":[]}"#,
            r#"{"type":"setFavorite","kind":"songs","id":"123","favorited":true}"#,
            r#"{"type":"addToLibrary","kind":"albums","id":"456"}"#,
            r#"{"type":"createPlaylist","name":"Roadtrip","description":"Favorites","is_public":true}"#,
            r#"{"type":"addToPlaylist","playlist_id":"p.123","track_id":"456","track_kind":"songs"}"#,
            r#"{"type":"removeFromLibrary","kind":"albums","id":"456"}"#,
            r#"{"type":"downloadTracks","tracks":[]}"#,
            r#"{"type":"updateSettings","color_mode":"dark","eq_enabled":true,"eq_preset":"Bass Booster","eq_bands":[4,3,2,0,0,0,0,1,2,2],"storefront":"id"}"#,
            r#"{"type":"toggleAutoplay"}"#,
            r#"{"type":"setRecentSearches","searches":["lofi","jazz"]}"#,
            r#"{"type":"saveSearchHistory","history_json":"[]"}"#,
            r#"{"type":"removeQueueItem","index":1}"#,
            r#"{"type":"clearQueue"}"#,
            r#"{"type":"getPins"}"#,
            r#"{"type":"addPin","id":"l.123"}"#,
            r#"{"type":"removePin","id":"l.123"}"#,
            r#"{"type":"loadLibrarySongsWindow","offset":100,"sort_key":"dateAdded","ascending":false}"#,
            r#"{"type":"loadSocialProfileEditor"}"#,
            r#"{"type":"saveSocialProfile","name":"Alice","handle":"alice","is_private":false,"hide_listening_to":false,"shared_playlist_ids":["p.1"],"avatar_mode":"keep","avatar_image_path":""}"#,
            r#"{"type":"uploadPlaylistArtwork","playlist_id":"p.1","playlist_name":"Roadtrip","image_path":"/tmp/cover.jpg"}"#,
            r#"{"type":"setPlaylistCoverRecipe","playlist_id":"p.1","playlist_name":"Roadtrip","recipe_id":9,"palette_json":"{\"color1\":\"F5F5F5\",\"color2\":\"FF33BF\",\"color3\":\"FA233B\",\"color4\":\"990006\",\"textColor\":\"FFFFFF\"}"}"#,
            r#"{"type":"syncPlaybackSnapshot"}"#,
        ];
        for raw in samples {
            assert!(
                serde_json::from_str::<AndroidCommand>(raw).is_ok(),
                "failed to parse {raw}"
            );
        }
    }

    #[test]
    fn lyrics_and_position_dtos_serialize_cleanly() {
        let lyrics = AndroidEventDto::LyricsData {
            song_id: "123".into(),
            provider: "apple".into(),
            lyrics_source: "Apple Music".into(),
            lyrics_source_url: String::new(),
            lyrics_curator: String::new(),
            lyrics_curator_url: String::new(),
            is_synced: true,
            has_translations: true,
            has_transliterations: true,
            songwriters: vec!["Writer A".into()],
            lines: vec![LyricLineDto {
                begin_ms: 1000,
                end_ms: 3000,
                text: "Hello".into(),
                align_right: false,
                words: vec![LyricWordDto {
                    begin_ms: 1000,
                    end_ms: 1800,
                    content: "Hello".into(),
                    has_trailing_whitespace: false,
                }],
                translation: Some("Halo".into()),
                transliteration: Some("he-lo".into()),
            }],
            youly_payload_json: "{}".into(),
        };
        let val = serde_json::to_value(&lyrics).expect("serialize lyricsData DTO");
        assert_eq!(val["type"], "lyricsData");
        assert_eq!(val["is_synced"], true);
        assert_eq!(val["lines"][0]["text"], "Hello");
        assert_eq!(val["lines"][0]["translation"], "Halo");

        let tick = AndroidEventDto::PositionTick {
            position_ms: 5000,
            duration_ms: 180000,
            progress: 0.027,
            track_id: "123".into(),
        };
        let tval = serde_json::to_value(&tick).expect("serialize positionTick DTO");
        assert_eq!(tval["type"], "positionTick");
        assert_eq!(tval["position_ms"], 5000);

        let settings = AndroidEventDto::SettingsState {
            audio_quality: "lossless".into(),
            sound_check: true,
            gapless_playback: true,
            crossfade_mode: "automatic".into(),
            crossfade_duration_sec: 5,
            lyrics_external_enabled: true,
            lyrics_offline_romanization: false,
            color_mode: "dark".into(),
            accent_preset: "blue".into(),
            increased_contrast: false,
            reduced_motion: false,
            download_audio_quality: "alac_lossless".into(),
            download_dolby_atmos: false,
            app_language: "auto".into(),
            storefront: "id".into(),
            eq_enabled: true,
            eq_preset: "Flat".into(),
            eq_bands: vec![0.0; 10],
            eq_preamp_db: 0.0,
            eq_bass_boost: 0.25,
            eq_clarity: 0.1,
            eq_spatializer: 0.0,
            eq_mono_downmix: false,
            eq_auto_preamp: true,
            eq_limiter_enabled: true,
            eq_limiter_ceiling_db: -0.5,
            eq_band_q: 1.41,
            eq_balance: 0.0,
            eq_subsonic_hpf_hz: 0.0,
            eq_crossfeed: 0.0,
            eq_bass_freq_hz: 85.0,
            eq_clarity_freq_hz: 3500.0,
            recent_searches: vec!["city pop".into()],
            use_listening_history: true,
            animated_art: true,
            lyrics_blur_inactive: true,
            lyrics_font_size: 34,
            lyrics_prefer_external: false,
            lyrics_preferred_provider: "auto".into(),
            lyrics_provider_order: "kpoe,lrcred,unison,lrclib".into(),
            lyrics_cache_strategy: "aggressive".into(),
            listenbrainz_enabled: false,
            listenbrainz_token: String::new(),
            listenbrainz_username: String::new(),
            listenbrainz_scrobble_percent: 50,
            lastfm_enabled: false,
            lastfm_api_key: String::new(),
            lastfm_api_secret: String::new(),
            lastfm_session_key: String::new(),
            lastfm_username: String::new(),
            lastfm_scrobble_percent: 50,
            song_cache_enabled: true,
            song_cache_max_mb: 2048,
            lyrics_show_translation: false,
            lyrics_show_transliteration: false,
            restrictions_restrict_music_videos: false,
            startup_route: "/home".into(),
            notify_artists_and_shows: true,
            notify_friends: true,
            lyrics_relax_scroll: false,
            lyrics_larger_text_mode: "lyrics".into(),
            lyrics_compact_pronunciation: true,
            lyrics_pronounce_latin_words: true,
            albums_sort_key: "title".into(),
            albums_sort_asc: true,
            restrictions_pin_hash: String::new(),
            restrictions_movies_rating: "allow_all".into(),
            restrictions_tv_rating: "allow_all".into(),
            allow_explicit_content: true,
            sing_backend: "auto".into(),
            sing_model: String::new(),
            lyrics_translation_provider: "google".into(),
            lyrics_romanization_provider: "google".into(),
            lyrics_transliteration_target_script: "latin".into(),
            lyrics_override_translate_target: false,
            lyrics_custom_translate_target: String::new(),
            lyrics_custom_kpoe_url: String::new(),
            lyrics_gemini_api_key: String::new(),
            lyrics_gemini_model: String::new(),
            lyrics_open_router_api_key: String::new(),
            lyrics_open_router_model: String::new(),
            lyrics_deepl_api_key: String::new(),
            library_visible_sections: Vec::new(),
            library_section_order: Vec::new(),
            cast_tv_visuals: true,
            cast_tv_preset: "1080p30".into(),
            cast_tv_bitrate_kbps: 4000,
            video_cc_language: "off".into(),
            dolby_passthrough: false,
            cast_local_screen: false,
            wrapper_enabled: false,
            wrapper_url: String::new(),
            lyrics_source_order: "lyricsplus,qq".into(),
            lyrics_prefer_unison_video: false,
            lyrics_gemini_romanization_model: "gemini-2.5-flash".into(),
            lyrics_override_gemini_prompt: false,
            lyrics_custom_gemini_prompt: String::new(),
            lyrics_override_gemini_romanize_prompt: false,
            lyrics_custom_gemini_romanize_prompt: String::new(),
        };
        let sval = serde_json::to_value(&settings).expect("serialize settingsState DTO");
        assert_eq!(sval["type"], "settingsState");
        assert_eq!(sval["audio_quality"], "lossless");
        assert_eq!(sval["sound_check"], true);
        assert_eq!(sval["eq_enabled"], true);
        assert_eq!(sval["color_mode"], "dark");

        let action = AndroidEventDto::ActionResult {
            action: "addToLibrary".into(),
            id: "456".into(),
            ok: true,
            message: "Added to Library".into(),
        };
        let aval = serde_json::to_value(&action).expect("serialize actionResult DTO");
        assert_eq!(aval["type"], "actionResult");
        assert_eq!(aval["action"], "addToLibrary");
        assert_eq!(aval["ok"], true);
    }

    #[test]
    fn auth_state_dto_serializes_cleanly() {
        let dto = AndroidEventDto::AuthState {
            busy: true,
            needs_2fa: true,
            authenticated: false,
            error: String::new(),
            display_name: "Alice".into(),
            handle: "@alice".into(),
            avatar_url: "https://example.com/a.jpg".into(),
            has_subscription: true,
            storefront: "id".into(),
            language: "id".into(),
        };
        let val = serde_json::to_value(&dto).expect("serialize authState DTO");
        assert_eq!(val["type"], "authState");
        assert_eq!(val["busy"], true);
        assert_eq!(val["needs_2fa"], true);
        assert_eq!(val["authenticated"], false);
        assert_eq!(val["display_name"], "Alice");
        assert_eq!(val["handle"], "@alice");
        assert_eq!(val["has_subscription"], true);
    }

    #[test]
    fn engine_event_dto_serializes_cleanly() {
        let dto = AndroidEventDto::from_engine_event(EngineEvent::AuthChanged {
            authenticated: true,
            storefront: "id".into(),
            language: "id".into(),
        })
        .expect("AuthChanged should map to DTO");
        let val = serde_json::to_value(&dto).expect("serialize DTO");
        assert_eq!(val["type"], "authChanged");
        assert_eq!(val["authenticated"], true);
        assert_eq!(val["storefront"], "id");

        let int_dto = AndroidEventDto::from_engine_event(EngineEvent::IntegrationStatusChanged {
            discord: String::new(),
            lastfm: "Connected".into(),
            listenbrainz: "Ready".into(),
        })
        .expect("IntegrationStatusChanged should map to DTO");
        let ival = serde_json::to_value(&int_dto).expect("serialize integration DTO");
        assert_eq!(ival["type"], "integrationStatus");
        assert_eq!(ival["lastfm"], "Connected");
        assert_eq!(ival["listenbrainz"], "Ready");
    }

    #[test]
    fn route_envelope_encodes_ok_and_error() {
        let ok_json = encode_route_envelope(Ok(PageData {
            title: "New".into(),
            ..Default::default()
        }));
        let ok_val: serde_json::Value = serde_json::from_str(&ok_json).expect("parse ok envelope");
        assert_eq!(ok_val["ok"], true);
        assert_eq!(ok_val["page"]["title"], "New");
        assert!(ok_val.get("error").is_none());

        let err_json = encode_route_envelope(Err("offline".into()));
        let err_val: serde_json::Value =
            serde_json::from_str(&err_json).expect("parse err envelope");
        assert_eq!(err_val["ok"], false);
        assert_eq!(err_val["error"], "offline");
        assert!(err_val.get("page").is_none());
    }

    #[test]
    fn shared_client_initializes_inside_runtime_block_on() {
        shared_runtime().block_on(async {
            let _ = amuseic_engine::state::shared_client();
        });
    }
}
