use amuseic_core::models::{LockupItem, PageData};
use amuseic_core::router::Route;
use amuseic_engine::events::{EngineCommand, EngineEvent, LogLevel, dispatch};
use amuseic_engine::page::load_route_page;
use amuseic_engine::platform::{PlatformContext, init_platform};
use amuseic_engine::player;
use amuseic_engine::state::{mark_session_boot_ready, shared_runtime};
use amuseic_musickit::library_store::{LibrarySyncProgress, SongSort};
use amuseic_musickit::storekit::{CredentialStore, StorageKey};
use jni::JNIEnv;
use jni::objects::{JClass, JString};
use jni::sys::jboolean;
use serde::{Deserialize, Serialize};
use std::collections::{HashMap, VecDeque};
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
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

pub struct AndroidFileCredentialStore {
    path: PathBuf,
    inner: Mutex<HashMap<String, String>>,
}

impl AndroidFileCredentialStore {
    pub fn new(path: PathBuf) -> Self {
        let initial = std::fs::read_to_string(&path)
            .ok()
            .and_then(|raw| serde_json::from_str::<HashMap<String, String>>(&raw).ok())
            .unwrap_or_default();
        Self {
            path,
            inner: Mutex::new(initial),
        }
    }

    fn persist(&self, map: &HashMap<String, String>) {
        if let Some(parent) = self.path.parent() {
            let _ = std::fs::create_dir_all(parent);
        }
        let Ok(bytes) = serde_json::to_vec(map) else {
            return;
        };
        let _ = amuseic_engine::external_lyrics::atomic_write(&self.path, &bytes);
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let _ = std::fs::set_permissions(&self.path, std::fs::Permissions::from_mode(0o600));
        }
    }
}

impl CredentialStore for AndroidFileCredentialStore {
    fn get(&self, key: StorageKey) -> Option<String> {
        let guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        guard.get(storage_key_name(key)).cloned()
    }

    fn set(&self, key: StorageKey, value: &str) {
        let mut guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        guard.insert(storage_key_name(key).to_owned(), value.to_owned());
        self.persist(&guard);
    }

    fn remove(&self, key: StorageKey) {
        let mut guard = self.inner.lock().unwrap_or_else(|e| e.into_inner());
        if guard.remove(storage_key_name(key)).is_some() {
            self.persist(&guard);
        }
    }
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
    TogglePlay,
    Pause,
    NextTrack,
    PreviousTrack,
    SeekMs {
        position_ms: u64,
    },
    ToggleShuffle,
    CycleRepeat,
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
            EngineEvent::IntegrationStatusChanged { .. } => None,
        }
    }
}

fn event_queue() -> &'static Mutex<VecDeque<AndroidEventDto>> {
    static Q: OnceLock<Mutex<VecDeque<AndroidEventDto>>> = OnceLock::new();
    Q.get_or_init(|| Mutex::new(VecDeque::new()))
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
                        let mut q = event_queue().lock().unwrap_or_else(|e| e.into_inner());
                        if q.len() >= MAX_BUFFERED_EVENTS {
                            q.pop_front();
                        }
                        q.push_back(dto);
                    }
                }
                Err(RecvError::Lagged(_)) => continue,
                Err(RecvError::Closed) => break,
            }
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
        AndroidCommand::TogglePlay => player::toggle_play(),
        AndroidCommand::Pause => player::pause_playback(),
        AndroidCommand::NextTrack => player::next_track(),
        AndroidCommand::PreviousTrack => player::previous_track(),
        AndroidCommand::SeekMs { position_ms } => player::seek_ms(position_ms),
        AndroidCommand::ToggleShuffle => player::toggle_shuffle(),
        AndroidCommand::CycleRepeat => player::cycle_repeat(),
    }
}

fn read_jstring(env: &mut JNIEnv, value: &JString) -> Option<String> {
    env.get_string(value).ok().map(Into::into)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_com_amuseic_app_bridge_AmuseicEngineNative_nativeInit(
    mut env: JNIEnv,
    _class: JClass,
    data_dir: JString,
    cache_dir: JString,
    preferred_lang: JString,
) -> jboolean {
    install_panic_hook();
    std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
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
            saved_lyrics_loader: None,
        };

        let _ = init_platform(ctx);
        mark_session_boot_ready();
        start_event_pump();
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
        let outcome = shared_runtime().block_on(load_route_page(route, SongSort::default()));
        encode_route_envelope(outcome.result)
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
        ];
        for raw in samples {
            assert!(
                serde_json::from_str::<AndroidCommand>(raw).is_ok(),
                "failed to parse {raw}"
            );
        }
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

        assert!(
            AndroidEventDto::from_engine_event(EngineEvent::IntegrationStatusChanged {
                discord: String::new(),
                lastfm: String::new(),
                listenbrainz: String::new(),
            })
            .is_none()
        );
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
